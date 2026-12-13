// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.api

import com.remaply.maps.RemaplyConfig
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.http.takeFrom
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * An error from remaply-platform-api: `{"error": {"code": ..., "message": ...}}`.
 * [code] is stable, for code to check (`scope_not_allowed`, `route_not_found`...). [message] is
 * written for developers: map [code] to copy before showing it.
 */
class RemaplyApiException(val status: Int, val code: String, message: String) : Exception(message) {
    /** Copy fit to show to a user. */
    val userMessage: String get() = apiKeyErrorMessage(this) ?: "Something went wrong. Please try again."
}

/**
 * Client for remaply-platform-api, the mobile counterpart of the web app's `apiGet`. The key
 * goes in `X-Api-Key`, together with the app identity headers for keys restricted to apps.
 * Feature repositories (search, directions, map style, hazards) build on [get] and [post].
 */
internal class RemaplyClient(
    private val httpClient: HttpClient,
    private val maxResponseBytes: Long = MAX_RESPONSE_BYTES,
) {
    val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    val baseUrl: String get() = RemaplyConfig.remaplyApiBaseUrl.trimEnd('/')

    /** The API's host name, for adding [requestHeaders] to the map's own requests and only those. */
    val host: String? get() = runCatching { Url(baseUrl).host.lowercase() }.getOrNull()?.takeIf { it.isNotEmpty() }

    /**
     * True when [url] is on the API's origin (scheme, host and port): the only requests that get
     * [requestHeaders]. See [isSameApiOrigin].
     */
    fun isApiUrl(url: String): Boolean = isSameApiOrigin(baseUrl, url)

    /**
     * Headers for every request to the API, including the map's style, tile and sprite requests.
     * A secret key is left out: it must never leave the device.
     */
    val requestHeaders: Map<String, String>
        get() {
            val key = RemaplyConfig.remaplyApiKey
            val identity = RemaplyConfig.appIdentityHeaders
            return if (key.isEmpty() || isSecretKey(key)) identity else identity + ("X-Api-Key" to key)
        }

    /**
     * GET [path] (`/v1/search`) with [params]. Null and empty values are dropped; a list repeats
     * the parameter (`category=a&category=b`). Throws [RemaplyApiException] for API errors.
     */
    @Throws(Exception::class)
    suspend fun <T> get(path: String, params: Map<String, Any?>, deserializer: DeserializationStrategy<T>): T =
        json.decodeFromString(deserializer, getText(url(path, params)))

    /**
     * GET [path] with [params] and [headers] added to this request only (the hazards' user token).
     * Throws [RemaplyApiException] for API errors.
     */
    @Throws(Exception::class)
    suspend fun <T> get(
        path: String,
        params: Map<String, Any?>,
        headers: Map<String, String>,
        deserializer: DeserializationStrategy<T>,
    ): T = json.decodeFromString(deserializer, fetch(url(path, params), headers).readCapped().decodeToString())

    /**
     * POST [body] as JSON to [path], with [headers] added to this request only. Throws
     * [RemaplyApiException] for API errors.
     */
    @Throws(Exception::class)
    suspend fun <T> post(
        path: String,
        body: JsonElement,
        headers: Map<String, String>,
        deserializer: DeserializationStrategy<T>,
    ): T {
        val response = fetch(url(path), headers, post = body.toString())
        return json.decodeFromString(deserializer, response.readCapped().decodeToString())
    }

    /** GET an absolute URL and return the body. The API headers are only sent to the API's origin. */
    @Throws(Exception::class)
    suspend fun getText(url: String): String = getBytes(url).decodeToString()

    /** GET an absolute URL and return the body as bytes, for binary files (glyphs, tiles). */
    @Throws(Exception::class)
    suspend fun getBytes(url: String): ByteArray = fetch(url).readCapped()

    private suspend fun fetch(url: String, extraHeaders: Map<String, String> = emptyMap(), post: String? = null): HttpResponse {
        val toApi = isApiUrl(url)
        if (toApi) {
            val key = RemaplyConfig.remaplyApiKey
            if (isSecretKey(key)) {
                throw RemaplyApiException(0, "secret_api_key", "A secret key (rmp_sk_) is set: apps need a publishable rmp_pk_ key. $API_KEY_HELP")
            }
            if (key.isEmpty()) {
                throw RemaplyApiException(0, "missing_api_key", "No Remaply API key: set REMAPLY_API_KEY. $API_KEY_HELP")
            }
        }
        val configure: HttpRequestBuilder.() -> Unit = {
            header("Accept", "application/json")
            // Extra headers (a user token) are as sensitive as the key: API origin only.
            if (toApi) (requestHeaders + extraHeaders).forEach { (name, value) -> header(name, value) }
            if (post != null) {
                header("Content-Type", "application/json")
                setBody(post)
            }
        }
        val response = if (post != null) httpClient.post(url, configure) else httpClient.get(url, configure)
        ensureSuccess(response)
        return response
    }

    /** The body, at most [maxResponseBytes]: a larger one fails with `response_too_large`. */
    private suspend fun HttpResponse.readCapped(): ByteArray {
        fun tooLarge() = RemaplyApiException(status.value, "response_too_large", "Response larger than $maxResponseBytes bytes")
        contentLength()?.let { if (it > maxResponseBytes) throw tooLarge() }
        val bytes = bodyAsChannel().readRemaining(maxResponseBytes + 1).readByteArray()
        if (bytes.size > maxResponseBytes) throw tooLarge()
        return bytes
    }

    fun url(path: String, params: Map<String, Any?> = emptyMap()): String =
        URLBuilder().takeFrom("$baseUrl$path").apply {
            for ((key, value) in params) {
                val values = if (value is Iterable<*>) value.toList() else listOf(value)
                for (item in values) {
                    val text = item?.toString()
                    if (!text.isNullOrEmpty()) parameters.append(key, text)
                }
            }
        }.buildString()

    private suspend fun ensureSuccess(response: HttpResponse) {
        if (response.status.isSuccess()) return
        val body = runCatching { json.parseToJsonElement(response.readCapped().decodeToString()).jsonObject["error"]?.jsonObject }
            .getOrNull()
        val code = body?.get("code")?.jsonPrimitive?.contentOrNull
        val message = body?.get("message")?.jsonPrimitive?.contentOrNull
        throw if (code != null) {
            RemaplyApiException(response.status.value, code, message.orEmpty())
        } else {
            RemaplyApiException(response.status.value, "http_error", "HTTP ${response.status.value}")
        }
    }
}

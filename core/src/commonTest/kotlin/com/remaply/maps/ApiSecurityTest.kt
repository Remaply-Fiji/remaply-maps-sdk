// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps

import com.remaply.maps.api.RemaplyApiException
import com.remaply.maps.api.RemaplyClient
import com.remaply.maps.api.isSameApiOrigin
import com.remaply.maps.api.validatedApiBaseUrl
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val API = "https://api.example.com"

/** A client on [API] that records the `X-Api-Key` of each request, by URL. */
private fun recordingClient(
    body: String = "{}",
    maxResponseBytes: Long = 1024,
    sent: MutableMap<String, String?>,
): RemaplyClient {
    val http = HttpClient(MockEngine) {
        engine {
            addHandler { request ->
                sent[request.url.toString()] = request.headers["X-Api-Key"]
                respond(body, HttpStatusCode.OK, headersOf("Content-Type", "application/json"))
            }
        }
    }
    return RemaplyClient(http, maxResponseBytes)
}

class ApiSecurityTest {
    @AfterTest
    fun reset() {
        RemaplyConfig.explicitApiKey = null
        RemaplyConfig.remaplyApiBaseUrl = Remaply.DEFAULT_API_BASE_URL
    }

    @Test
    fun theKeyOnlyGoesToTheExactApiOrigin() {
        assertTrue(isSameApiOrigin(API, "https://api.example.com/v1/tiles/remaply/1/2/3.mvt"))
        assertTrue(isSameApiOrigin(API, "https://API.example.com:443/v1/search"))
        // Same host over plain HTTP, or on another port: no key.
        assertFalse(isSameApiOrigin(API, "http://api.example.com/v1/search"))
        assertFalse(isSameApiOrigin(API, "https://api.example.com:8443/v1/search"))
        // Lookalike hosts.
        assertFalse(isSameApiOrigin(API, "https://api.example.com.evil.io/v1/search"))
        assertFalse(isSameApiOrigin(API, "https://evil.io/api.example.com/v1/search"))
        assertFalse(isSameApiOrigin(API, "https://evil.io/?u=https://api.example.com"))
        // Not a URL (Ktor would read it as http://localhost/...).
        assertFalse(isSameApiOrigin("http://localhost:8000", "v1/search"))
    }

    @Test
    fun anHttpApiOnlyCountsOnALocalHost() {
        assertTrue(isSameApiOrigin("http://localhost:8000", "http://localhost:8000/v1/search"))
        assertTrue(isSameApiOrigin("http://10.0.2.2:8000", "http://10.0.2.2:8000/v1/search"))
        assertFalse(isSameApiOrigin("http://api.example.com", "http://api.example.com/v1/search"))
    }

    @Test
    fun configureOnlyAcceptsHttpsOrALocalHttpApi() {
        assertEquals("https://staging.example.com", validatedApiBaseUrl(" https://staging.example.com/ "))
        assertEquals("http://localhost:8000", validatedApiBaseUrl("http://localhost:8000"))
        assertEquals("http://10.0.2.2:8000", validatedApiBaseUrl("http://10.0.2.2:8000"))
        for (bad in listOf("http://staging.example.com", "ftp://example.com", "api.example.com", "", "https://")) {
            assertFailsWith<IllegalArgumentException>(bad) { Remaply.configure("rmp_pk_test", bad) }
        }
        // A rejected URL leaves the previous settings in place.
        assertEquals(Remaply.DEFAULT_API_BASE_URL, RemaplyConfig.remaplyApiBaseUrl)
    }

    @Test
    fun requestsToOtherHostsNeverCarryTheKey() = runTest {
        RemaplyConfig.remaplyApiBaseUrl = API
        RemaplyConfig.explicitApiKey = "rmp_pk_test"
        val sent = mutableMapOf<String, String?>()
        val client = recordingClient(sent = sent)
        client.getText("https://api.example.com/v1/styles/default.json")
        client.getText("http://api.example.com/v1/styles/default.json")
        client.getText("https://api.example.com:8443/v1/styles/default.json")
        client.getText("https://styles.thirdparty.io/style.json")
        assertEquals("rmp_pk_test", sent["https://api.example.com/v1/styles/default.json"])
        assertNull(sent["http://api.example.com/v1/styles/default.json"])
        assertNull(sent["https://api.example.com:8443/v1/styles/default.json"])
        assertNull(sent["https://styles.thirdparty.io/style.json"])
    }

    @Test
    fun aSecretKeyIsNeverSent() = runTest {
        RemaplyConfig.remaplyApiBaseUrl = API
        RemaplyConfig.explicitApiKey = "rmp_sk_live_abc"
        val sent = mutableMapOf<String, String?>()
        val client = recordingClient(sent = sent)
        val error = assertFailsWith<RemaplyApiException> { client.getText("$API/v1/search") }
        assertEquals("secret_api_key", error.code)
        assertTrue(sent.isEmpty(), "no request may leave the device with a secret key")
        // Nor through the map views' headers.
        assertNull(client.requestHeaders["X-Api-Key"])
        assertFalse(Remaply.isConfigured)
        assertTrue(error.userMessage.contains("publishable"))
    }

    @Test
    fun responsesLargerThanTheCapFail() = runTest {
        RemaplyConfig.remaplyApiBaseUrl = API
        RemaplyConfig.explicitApiKey = "rmp_pk_test"
        val sent = mutableMapOf<String, String?>()
        val big = recordingClient(body = "x".repeat(2048), maxResponseBytes = 1024, sent = sent)
        val error = assertFailsWith<RemaplyApiException> { big.getText("https://styles.thirdparty.io/huge.json") }
        assertEquals("response_too_large", error.code)
        val small = recordingClient(body = "x".repeat(1024), maxResponseBytes = 1024, sent = sent)
        assertEquals(1024, small.getText("https://styles.thirdparty.io/ok.json").length)
    }
}

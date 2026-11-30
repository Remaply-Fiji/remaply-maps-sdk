package com.remaply.maps.api

import io.ktor.http.URLProtocol
import io.ktor.http.Url

/** Prefix of secret keys. They must never ship in an app, so the SDK never sends them. */
internal const val SECRET_KEY_PREFIX = "rmp_sk_"

/**
 * Largest response the SDK reads, in bytes. Styles, TileJSON, glyph ranges and search or route
 * answers are far smaller; the cap keeps a broken or hostile `mapStyleUrl` from exhausting memory.
 */
internal const val MAX_RESPONSE_BYTES: Long = 8L * 1024 * 1024

/** Hosts where an `http://` API is allowed, for an API running on the developer's machine. */
private val LOCAL_HOSTS = setOf("localhost", "127.0.0.1", "::1", "[::1]", "10.0.2.2")

internal fun isSecretKey(key: String): Boolean = key.startsWith(SECRET_KEY_PREFIX)

/**
 * [baseUrl] trimmed and without a trailing slash, when it is an `https://` URL (or `http://` on a
 * local host). Throws [IllegalArgumentException] otherwise: over plain HTTP the API key would travel
 * in clear text.
 */
internal fun validatedApiBaseUrl(baseUrl: String): String {
    val trimmed = baseUrl.trim().trimEnd('/')
    val url = runCatching { Url(trimmed) }.getOrNull()
    val host = url?.host?.lowercase().orEmpty()
    val ok = url != null && host.isNotEmpty() && trimmed.contains("://") &&
        (url.protocol == URLProtocol.HTTPS || (url.protocol == URLProtocol.HTTP && host in LOCAL_HOSTS))
    require(ok) {
        "Remaply apiBaseUrl must be an https:// URL (http:// only for localhost), not \"$trimmed\"."
    }
    return trimmed
}

/**
 * True when [url] is on the same origin as [apiBaseUrl] (scheme, host and port), the only requests
 * that get the API key. Comparing the host alone would also send the key to `http://` or another
 * port of the same host. An `http://` origin only counts on a local host.
 */
internal fun isSameApiOrigin(apiBaseUrl: String, url: String): Boolean {
    val api = runCatching { Url(apiBaseUrl) }.getOrNull() ?: return false
    val target = runCatching { Url(url) }.getOrNull() ?: return false
    if (api.host.isEmpty() || !url.contains("://")) return false
    val secure = api.protocol == URLProtocol.HTTPS || api.host.lowercase() in LOCAL_HOSTS
    return secure &&
        target.protocol == api.protocol &&
        target.host.equals(api.host, ignoreCase = true) &&
        target.port == api.port
}

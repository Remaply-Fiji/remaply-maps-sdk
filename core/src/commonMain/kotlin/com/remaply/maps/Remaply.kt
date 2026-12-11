// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps

import com.remaply.maps.api.RemaplyClient
import com.remaply.maps.api.createHttpClient
import com.remaply.maps.api.isSecretKey
import com.remaply.maps.api.validatedApiBaseUrl
import com.remaply.maps.directions.DirectionsController
import com.remaply.maps.directions.RemaplyDirections
import com.remaply.maps.hazards.HazardMapController
import com.remaply.maps.hazards.RemaplyHazards
import com.remaply.maps.map.MapStyleController
import com.remaply.maps.map.MapSettings
import com.remaply.maps.map.MapStyleLoader
import com.remaply.maps.navigation.RemaplyNavigator
import com.remaply.maps.search.RemaplySearch
import com.remaply.maps.search.SearchController

/**
 * Entry point of the Remaply Maps SDK.
 *
 * The SDK finds your API key by itself: on Android from `REMAPLY_API_KEY` in your app's manifest
 * placeholders, on iOS from `REMAPLY_API_KEY` in Info.plist or the environment. Call [configure] only
 * to set the key in code instead.
 *
 * ```kotlin
 * val places = Remaply.search.search("hospital", near = LatLon(-18.1416, 178.4419))
 * val routes = Remaply.directions.route(listOf(start, end), TravelProfile.CAR)
 * ```
 *
 * Swift: `Remaply.shared.search`, or the Swift helpers of the RemaplyMaps package.
 */
object Remaply {
    /** The Remaply Platform API. */
    const val DEFAULT_API_BASE_URL: String = "https://api.remaply.com"

    /** The SDK version, e.g. `0.1.0`. */
    val version: String get() = RemaplyBuild.VERSION

    /** Use [apiKey] (a publishable `rmp_pk_...` key) instead of the one from the app's configuration. */
    fun configure(apiKey: String) = configure(apiKey, DEFAULT_API_BASE_URL)

    /**
     * Use [apiKey] with another Remaply API, such as a staging environment.
     *
     * [apiBaseUrl] must be `https://` (`http://` only for localhost or the Android emulator's
     * `10.0.2.2`): over plain HTTP the key would travel in clear text. Another URL is a programming
     * error and throws [IllegalArgumentException].
     */
    fun configure(apiKey: String, apiBaseUrl: String) {
        val baseUrl = validatedApiBaseUrl(apiBaseUrl)
        RemaplyConfig.explicitApiKey = apiKey.trim()
        RemaplyConfig.remaplyApiBaseUrl = baseUrl
    }

    /**
     * True when a publishable API key was found or set. Without one, every request fails with
     * `missing_api_key`. A secret key (`rmp_sk_...`) does not count: the SDK never sends it, and
     * requests fail with `secret_api_key`.
     */
    val isConfigured: Boolean get() = RemaplyConfig.isRemaplyConfigured

    /**
     * A MapLibre style file to show instead of Remaply's default style. It needs a vector source
     * named `remaply`; the SDK points it at the Remaply tiles. Empty: the default style.
     */
    var mapStyleUrl: String
        get() = RemaplyConfig.mapStyleUrl
        set(value) {
            RemaplyConfig.mapStyleUrl = value.trim()
        }

    /**
     * Zoom from which the map shows buildings, so they are there when the map opens. Default
     * [com.remaply.maps.map.MapSettings.BUILDING_MIN_ZOOM] (15, the first zoom the tiles have
     * buildings in; lower shows nothing more). A building the tiles show earlier still shows from
     * its own zoom. Null: the tiles' own zooms (17 for most buildings). Read when the style loads.
     */
    var buildingMinZoom: Double?
        get() = RemaplyConfig.buildingMinZoom
        set(value) {
            RemaplyConfig.buildingMinZoom = value
        }

    /**
     * Zoom from which the map shows building numbers. Default
     * [com.remaply.maps.map.MapSettings.ADDRESS_NUMBER_MIN_ZOOM] (15). Crowded numbers are thinned
     * out by label collision. Null: the tiles' own zooms (18 for most numbers). Read when the style loads.
     */
    var addressNumberMinZoom: Double?
        get() = RemaplyConfig.addressNumberMinZoom
        set(value) {
            RemaplyConfig.addressNumberMinZoom = value
        }

    /**
     * Whether navigation mode shows buildings in 3D, raised to their height under the tilted
     * navigation camera. Default true. False: flat buildings while navigating, as on the map.
     * Navigation mode is `RemaplyMap(navigating = true)` / `RemaplyMapView(navigating:)`, or
     * `setNavigationLabels(true)` on your own MapLibre map. Read when the style loads.
     */
    var navigationBuildings3D: Boolean
        get() = RemaplyConfig.navigationBuildings3D
        set(value) {
            RemaplyConfig.navigationBuildings3D = value
        }

    /** Places, addresses and areas: text search, suggestions, nearby search and area outlines. */
    val search: RemaplySearch by lazy { RemaplySearch(client) }

    /** Routes between places, with turn-by-turn steps. */
    val directions: RemaplyDirections by lazy { RemaplyDirections(client) }

    /**
     * Hazards drivers report: nearby, report and vote. Set `hazards.userTokenProvider` to report
     * as the signed-in user. The key needs the `hazards` scope (and `hazards_write` to report).
     */
    val hazards: RemaplyHazards by lazy { RemaplyHazards(client) }

    /** Loads the map style for map views. */
    val mapStyle: MapStyleLoader by lazy { MapStyleLoader(client) }

    /** A new turn-by-turn navigation session. Call `close()` on it when done. */
    fun createNavigator(): RemaplyNavigator = RemaplyNavigator(directions, search, hazards)

    /** Hazards for a browse map, fetched as the camera moves. Call `close()` on it when done. */
    fun createHazardMapController(): HazardMapController {
        val start = kotlin.time.TimeSource.Monotonic.markNow()
        return HazardMapController(hazards) { start.elapsedNow().inWholeMilliseconds }
    }

    /** A search box's state: debounced search as the user types. Call `close()` on it when done. */
    fun createSearchController(limit: Int): SearchController = SearchController(search, limit)

    /**
     * A search box that shows [suggestions] (categories and places) while the user types, instead of
     * results. The key needs the `autocomplete` scope. See [SearchController].
     */
    fun createSearchController(limit: Int, suggestions: Boolean): SearchController =
        SearchController(search, limit, suggestions = suggestions)

    /** A directions panel's state: start, stops, destination and their routes. Call `close()` on it when done. */
    fun createDirectionsController(): DirectionsController = DirectionsController(directions)

    /** Loads the map style once, for a map view. Call `close()` on it when done. */
    fun createMapStyleController(): MapStyleController = MapStyleController(mapStyle)

    /**
     * Host of the Remaply API. Internal to the SDK's map views; use [isMapRequestToApi], which also
     * checks the scheme and port.
     */
    @InternalRemaplyApi
    @Deprecated("Matches the host only. Use isMapRequestToApi(url).", ReplaceWith("isMapRequestToApi(url)"))
    val mapRequestHost: String? get() = client.host

    /**
     * True when [url] is on the Remaply API's origin (scheme, host and port): the only map
     * requests the map views add [mapRequestHeaders] to.
     */
    @InternalRemaplyApi
    fun isMapRequestToApi(url: String): Boolean = client.isApiUrl(url)

    /**
     * The API key and app identity headers, for MapLibre's requests that [isMapRequestToApi].
     * Internal to the SDK's map views: never log these or send them anywhere else.
     */
    @InternalRemaplyApi
    val mapRequestHeaders: Map<String, String> get() = client.requestHeaders

    internal val client: RemaplyClient by lazy { RemaplyClient(createHttpClient()) }
}

/** Settings read by the SDK's internals. */
internal object RemaplyConfig {
    var explicitApiKey: String? = null
    var remaplyApiBaseUrl: String = Remaply.DEFAULT_API_BASE_URL
    var mapTileset: String = "remaply"
    var mapStyleUrl: String = ""
    var buildingMinZoom: Double? = MapSettings.BUILDING_MIN_ZOOM
    var addressNumberMinZoom: Double? = MapSettings.ADDRESS_NUMBER_MIN_ZOOM
    var navigationBuildings3D: Boolean = true

    /** The key set in code, else the one from the app's configuration (see [PlatformEnvironment]). */
    val remaplyApiKey: String
        get() = explicitApiKey?.takeIf { it.isNotEmpty() } ?: PlatformEnvironment.apiKey()?.trim().orEmpty()

    /** For keys restricted to apps: `X-Android-Package` and `X-Android-Cert`, or `X-Ios-Bundle-Identifier`. */
    val appIdentityHeaders: Map<String, String>
        get() = PlatformEnvironment.identityHeaders() + ("X-Remaply-Sdk" to "${PlatformEnvironment.platformName}/${RemaplyBuild.VERSION}")

    val isRemaplyConfigured: Boolean get() = remaplyApiKey.let { it.isNotEmpty() && !isSecretKey(it) }

    /** True when the key found or set is a secret one, which the SDK refuses to send. */
    val hasSecretKey: Boolean get() = isSecretKey(remaplyApiKey)
}

/**
 * Plumbing between the SDK's own modules (the map views add the API key to MapLibre's requests).
 * Not part of the public API: it may change in any release, and it exposes the API key.
 */
@RequiresOptIn(level = RequiresOptIn.Level.ERROR, message = "Internal to the Remaply Maps SDK. It may change in any release.")
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS, AnnotationTarget.PROPERTY, AnnotationTarget.FUNCTION)
annotation class InternalRemaplyApi

/** What only the platform knows: where the app keeps its API key, and who the app is. */
internal expect object PlatformEnvironment {
    val platformName: String

    /** The API key from the app's configuration, or null. */
    fun apiKey(): String?

    fun identityHeaders(): Map<String, String>

    /** A small value the SDK keeps across launches (the hazards' device ID). Null if none. */
    fun storedString(key: String): String?

    fun storeString(key: String, value: String)
}

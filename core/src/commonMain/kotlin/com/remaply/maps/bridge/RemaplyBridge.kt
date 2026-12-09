// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.bridge

import com.remaply.maps.InternalRemaplyApi
import com.remaply.maps.Remaply
import com.remaply.maps.api.RemaplyApiException
import com.remaply.maps.directions.Route
import com.remaply.maps.directions.TravelProfile
import com.remaply.maps.directions.Waypoint
import com.remaply.maps.geo.LatLon
import com.remaply.maps.map.MapMarker
import com.remaply.maps.map.MapRoute
import com.remaply.maps.map.MarkerVariant
import com.remaply.maps.navigation.NavigationState
import com.remaply.maps.search.AreaOutlineFeature
import com.remaply.maps.search.NearbyCategories
import com.remaply.maps.search.Place
import com.remaply.maps.search.PlaceCategories
import com.remaply.maps.search.RemaplySearch
import com.remaply.maps.search.SearchFilter
import com.remaply.maps.search.Suggestion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * JSON in and out of the SDK, for wrappers that talk to another language: the React Native package
 * (`react-native/`) passes markers, routes and results across the bridge as JSON strings, and both
 * of its native sides (Kotlin and Swift) use this object, so the conversions live in one tested
 * place.
 *
 * Results use the Remaply API's own JSON (`distance_m`, `road_names`...), as the web package does.
 * Not for apps: it may change in any release, together with the wrappers that use it.
 */
@InternalRemaplyApi
object RemaplyBridge {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = true
    }

    /**
     * Text search. [request]: `{query, near?: {lat, lon}, limit?, area?, categories?, radius_m?, country?}`. Returns `[Place]` as JSON.
     * Throws what [Remaply.search] throws; see [errorCode] and [searchErrorMessage].
     */
    @Throws(Exception::class)
    suspend fun search(request: String): String {
        val r = json.decodeFromString(SearchRequest.serializer(), request)
        return encodePlaces(Remaply.search.search(r.query, r.near, SearchFilter(r.area, r.categories, r.radiusM, r.country), r.limit))
    }

    /**
     * Places around a point, nearest first (also reverse geocoding, with no categories).
     * [request]: `{near: {lat, lon}, categories?, radius_m?, limit?}`, or `{area, near?, categories?, limit?}`
     * for the places in an area. Returns `[Place]` as JSON.
     */
    @Throws(Exception::class)
    suspend fun nearby(request: String): String {
        val r = json.decodeFromString(NearbyRequest.serializer(), request)
        if (r.area != null) return encodePlaces(Remaply.search.nearbyInArea(r.area, r.categories, r.near, r.limit))
        val near = requireNotNull(r.near) { "near or area is needed" }
        return encodePlaces(Remaply.search.nearby(near, r.categories, r.radiusM, r.limit))
    }

    /** Suggestions. [request]: `{query, near?: {lat, lon}, country?, limit?}`. Returns `[Suggestion]` as JSON. */
    @Throws(Exception::class)
    suspend fun autocomplete(request: String): String {
        val r = json.decodeFromString(AutocompleteRequest.serializer(), request)
        return encodeSuggestions(Remaply.search.autocomplete(r.query, r.near, r.country, r.limit))
    }

    /** The categories of places: `{categories: [{code, name, poi_count}], aliases: [{name, categories}]}`. */
    @Throws(Exception::class)
    suspend fun categories(): String = json.encodeToString(PlaceCategories.serializer(), Remaply.search.categories())

    /** The outline of the area [areaId] as a GeoJSON Feature, or `null` (the JSON value) when it has none. */
    @Throws(Exception::class)
    suspend fun areaOutline(areaId: String): String =
        Remaply.search.areaOutlineFeature(areaId)?.let { json.encodeToString(AreaOutlineFeature.serializer(), it) } ?: "null"

    /**
     * Routes, the best first. [request]: `{points: [{lat, lon}], profile?, alternatives?}`.
     * Returns `[Route]` as JSON. See [directionsErrorMessage] for failures.
     */
    @Throws(Exception::class)
    suspend fun route(request: String): String {
        val r = json.decodeFromString(RouteRequest.serializer(), request)
        return encodeRoutes(Remaply.directions.route(r.points, travelProfile(r.profile), r.alternatives))
    }

    /** [search] for callers without coroutines (Java). The callback runs on the main thread. */
    fun search(request: String, callback: BridgeCallback) = call(callback, ::searchErrorMessage) { search(request) }

    /** [nearby] for callers without coroutines (Java). The callback runs on the main thread. */
    fun nearby(request: String, callback: BridgeCallback) =
        call(callback, { com.remaply.maps.search.searchErrorMessage(it, "geocode") }) { nearby(request) }

    /** [autocomplete] for callers without coroutines (Java). The callback runs on the main thread. */
    fun autocomplete(request: String, callback: BridgeCallback) =
        call(callback, { com.remaply.maps.search.searchErrorMessage(it, "autocomplete") }) { autocomplete(request) }

    /** [categories] for callers without coroutines (Java). The callback runs on the main thread. */
    fun categories(callback: BridgeCallback) = call(callback, ::searchErrorMessage) { categories() }

    /** [areaOutline] for callers without coroutines (Java). The callback runs on the main thread. */
    fun areaOutline(areaId: String, callback: BridgeCallback) = call(callback, ::searchErrorMessage) { areaOutline(areaId) }

    /** [route] for callers without coroutines (Java). The callback runs on the main thread. */
    fun route(request: String, callback: BridgeCallback) = call(callback, ::directionsErrorMessage) { route(request) }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private fun call(callback: BridgeCallback, message: (Throwable) -> String, block: suspend () -> String) {
        scope.launch {
            val result = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: SerializationException) {
                callback.onError("invalid_request", "The request is not valid.")
                return@launch
            } catch (e: IllegalArgumentException) {
                callback.onError("invalid_request", "The request is not valid.")
                return@launch
            } catch (e: Exception) {
                callback.onError(errorCode(e) ?: "request_failed", message(e))
                return@launch
            }
            callback.onSuccess(result)
        }
    }

    /** `[Place]` as the API sends it. */
    fun encodePlaces(places: List<Place>): String = json.encodeToString(ListSerializer(Place.serializer()), places)

    /** `[Suggestion]` as the API sends it. */
    fun encodeSuggestions(suggestions: List<Suggestion>): String = json.encodeToString(ListSerializer(Suggestion.serializer()), suggestions)

    /** `[Route]` as the API sends it. */
    fun encodeRoutes(routes: List<Route>): String = json.encodeToString(ListSerializer(Route.serializer()), routes)

    /** A route a wrapper got from [encodeRoutes], to navigate along it. */
    @Throws(Exception::class)
    fun decodeRoute(text: String): Route = json.decodeFromString(Route.serializer(), text)

    /** `[{label, location: {lat, lon}}]`: the start, then the stops and destination. */
    @Throws(Exception::class)
    fun decodeWaypoints(text: String): List<Waypoint> =
        json.decodeFromString(ListSerializer(BridgeWaypoint.serializer()), text).map { Waypoint(it.label, it.location) }

    /** `[{id, location: {lat, lon}, title?, active?, variant?}]`. An empty or invalid string draws none. */
    fun decodeMarkers(text: String?): List<MapMarker> = decodeList(text, BridgeMarker.serializer()).map {
        MapMarker(it.id, it.location, it.title, it.active, markerVariant(it.variant))
    }

    /** `[{id, points: [{lat, lon}], active?}]`. An empty or invalid string draws none. */
    fun decodeMapRoutes(text: String?): List<MapRoute> = decodeList(text, BridgeMapRoute.serializer()).map {
        MapRoute(it.id, it.points, it.active)
    }

    /** `car`, `motorcycle`, `foot`, `bicycle`, `truck`; anything else is the default, a car. */
    fun travelProfile(wire: String?): TravelProfile = TravelProfile.fromWire(wire) ?: TravelProfile.DEFAULT

    /** The direction options, in order: `[{profile, label}]`, as `TRAVEL_PROFILES` in JavaScript. */
    fun travelProfiles(): String = json.encodeToString(
        ListSerializer(BridgeTravelProfile.serializer()),
        TravelProfile.options.map { BridgeTravelProfile(it.wire, it.label) },
    )

    /** What JavaScript sees of a navigation session, for progress events. */
    fun encodeNavigationState(state: NavigationState): String = json.encodeToString(BridgeNavigationState.serializer(), BridgeNavigationState.of(state))

    /** The API's error code, such as `route_not_found`; null for other failures (offline, timeout). */
    fun errorCode(error: Throwable): String? = (error as? RemaplyApiException)?.code

    /** Copy fit to show a user, for a failed search. */
    fun searchErrorMessage(error: Throwable): String = com.remaply.maps.search.searchErrorMessage(error)

    /** Copy fit to show a user, for a failed route request. */
    fun directionsErrorMessage(error: Throwable): String = com.remaply.maps.directions.directionsErrorMessage(error)

    private fun <T> decodeList(text: String?, serializer: kotlinx.serialization.KSerializer<T>): List<T> {
        if (text.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString(ListSerializer(serializer), text) }.getOrDefault(emptyList())
    }

    private fun markerVariant(name: String?): MarkerVariant = when (name) {
        "origin" -> MarkerVariant.ORIGIN
        "stop" -> MarkerVariant.STOP
        else -> MarkerVariant.PIN
    }
}

/** The answer of a [RemaplyBridge] call, on the main thread: JSON, or an error code and copy for users. */
interface BridgeCallback {
    fun onSuccess(json: String)

    /** [code]: the API's error code, `request_failed` (offline, timeout) or `invalid_request`. */
    fun onError(code: String, message: String)
}

@Serializable
private class SearchRequest(
    val query: String,
    val near: LatLon? = null,
    val limit: Int = 10,
    val area: String? = null,
    val categories: List<String> = emptyList(),
    @SerialName("radius_m") val radiusM: Int? = null,
    val country: String? = null,
)

@Serializable
private class AutocompleteRequest(
    val query: String,
    val near: LatLon? = null,
    val country: String? = null,
    val limit: Int = RemaplySearch.AUTOCOMPLETE_LIMIT,
)

@Serializable
private class NearbyRequest(
    /** Needed unless [area] is given. */
    val near: LatLon? = null,
    val area: String? = null,
    val categories: List<String> = emptyList(),
    @SerialName("radius_m") val radiusM: Int = NearbyCategories.RADIUS_M,
    val limit: Int = NearbyCategories.LIMIT,
)

@Serializable
private class RouteRequest(val points: List<LatLon>, val profile: String? = null, val alternatives: Int = 0)

@Serializable
private class BridgeTravelProfile(val profile: String, val label: String)

@Serializable
private class BridgeWaypoint(val label: String, val location: LatLon)

@Serializable
private class BridgeMarker(
    val id: String,
    val location: LatLon,
    val title: String? = null,
    val active: Boolean = false,
    val variant: String? = null,
)

@Serializable
private class BridgeMapRoute(val id: String, val points: List<LatLon>, val active: Boolean = true)

/** A step without its geometry, as the progress events send it. */
@Serializable
private class BridgeStep(
    val type: String,
    val instruction: String,
    @SerialName("distance_m") val distanceM: Double,
    @SerialName("road_names") val roadNames: List<String>,
    val location: LatLon,
)

@Serializable
private class BridgeNavigationState(
    /** `idle`, `navigating`, `rerouting`, `arrived`. */
    val status: String,
    val profile: String,
    val destinations: List<BridgeWaypoint>,
    @SerialName("banner_title") val bannerTitle: String,
    @SerialName("next_step") val nextStep: BridgeStep?,
    @SerialName("then_step") val thenStep: BridgeStep?,
    @SerialName("distance_to_next_step_m") val distanceToNextStepM: Double,
    @SerialName("distance_remaining_m") val distanceRemainingM: Double,
    @SerialName("duration_remaining_s") val durationRemainingS: Double,
    /** Null when unknown. */
    @SerialName("speed_kmh") val speedKmh: Double?,
    /** Null until the first position. */
    val location: LatLon?,
    /** Degrees clockwise from north; null when unknown. */
    val bearing: Double?,
    @SerialName("is_off_route") val isOffRoute: Boolean,
    @SerialName("is_simulating") val isSimulating: Boolean,
    @SerialName("is_muted") val isMuted: Boolean,
    @SerialName("reached_stop") val reachedStop: BridgeWaypoint?,
    @SerialName("error_message") val errorMessage: String?,
) {
    companion object {
        fun of(state: NavigationState) = BridgeNavigationState(
            status = state.status.name.lowercase(),
            profile = state.profile.wire,
            destinations = state.destinations.map { BridgeWaypoint(it.label, it.location) },
            bannerTitle = state.bannerTitle,
            nextStep = state.nextStep?.let { BridgeStep(it.type, it.instruction, it.distanceM, it.roadNames, it.location) },
            thenStep = state.thenStep?.let { BridgeStep(it.type, it.instruction, it.distanceM, it.roadNames, it.location) },
            distanceToNextStepM = state.distanceToNextStepM,
            distanceRemainingM = state.distanceRemainingM,
            durationRemainingS = state.durationRemainingS,
            speedKmh = state.speedKmh.takeIf { it >= 0 },
            location = state.puck?.location,
            bearing = state.puck?.bearing?.takeIf { it >= 0 },
            isOffRoute = state.isOffRoute,
            isSimulating = state.isSimulating,
            isMuted = state.isMuted,
            reachedStop = state.reachedStop?.let { BridgeWaypoint(it.label, it.location) },
            errorMessage = state.errorMessage,
        )
    }
}

// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.search

import com.remaply.maps.geo.Geo
import com.remaply.maps.geo.LatLon
import com.remaply.maps.api.RemaplyApiException
import com.remaply.maps.api.RemaplyClient
import com.remaply.maps.api.apiKeyErrorMessage
import com.remaply.maps.util.Cancellable
import com.remaply.maps.util.toUserMessage
import com.remaply.maps.util.watchState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Copy of the GET /v1/search and /v1/reverse contracts (app/features/search/schemas.py in the API).
// Suggestions, categories and area outlines are in Suggestions.kt.
// Change both together when the contract changes.

@Serializable
data class Address(
    @SerialName("road_name") val roadName: String? = null,
    @SerialName("building_number") val buildingNumber: String? = null,
    val settlement: String? = null,
    val province: String? = null,
    @SerialName("country_code") val countryCode: String? = null,
    val country: String? = null,
)

@Serializable
data class Place(
    val id: String,
    val name: String,
    /** `poi`, `address`, `administrative_area`, `road`... A string so that new values do not break the app. */
    val type: String = "",
    val category: String = "",
    val categories: List<String> = emptyList(),
    val address: Address = Address(),
    @SerialName("virtual_address_code") val virtualAddressCode: String? = null,
    val location: LatLon,
    /** From the point the search was biased to; null when none was sent. */
    @SerialName("distance_m") val distanceM: Double? = null,
    @SerialName("is_verified") val isVerified: Boolean = false,
    val phone: String? = null,
    val website: String? = null,
    val brand: String? = null,
) {
    /**
     * True for an area: a province, an island, a town. Pass its [id] to the map to draw its outline,
     * and to [RemaplySearch.areaOutline] to fit it on screen.
     */
    val isArea: Boolean get() = type == AREA_TYPE

    /** `12 Victoria Parade, Suva, Fiji`. */
    val formattedAddress: String
        get() {
            val street = listOfNotNull(address.buildingNumber, address.roadName).filter { it.isNotBlank() }.joinToString(" ")
            // Many records have no settlement yet; province is the fallback.
            val area = address.settlement ?: address.province
            return listOfNotNull(street, area, address.country ?: address.countryCode).filter { it.isNotBlank() }.joinToString(", ")
        }

    /** `fast_food` → `Fast food`. */
    val formattedCategory: String
        get() = category.replace('_', ' ').replaceFirstChar { it.uppercase() }

    companion object {
        private const val AREA_TYPE = "administrative_area"

        /** A point picked on the map, which is not a place in the search data. */
        fun droppedPin(location: LatLon): Place = Place(
            id = "pin:${location.lat},${location.lon}",
            name = com.remaply.maps.util.Format.coordinates(location.lat, location.lon),
            type = "pin",
            category = "dropped_pin",
            location = location,
        )
    }
}

@Serializable
internal data class SearchResponse(val results: List<Place>)

/** Categories for "search nearby": Overture category codes, which also match their children. */
data class NearbyCategory(val id: String, val label: String, val categories: List<String>)

object NearbyCategories {
    val all = listOf(
        NearbyCategory("restaurant", "Restaurants", listOf("restaurant")),
        NearbyCategory("cafe", "Cafes", listOf("cafe")),
        NearbyCategory("hotel", "Hotels", listOf("hotel")),
        NearbyCategory("atm", "ATMs", listOf("atm")),
        NearbyCategory("gas_station", "Gas stations", listOf("gas_station")),
        NearbyCategory("pharmacy", "Pharmacies", listOf("pharmacy")),
        NearbyCategory("hospital", "Health", listOf("hospital")),
    )

    /** Defaults of [RemaplySearch.nearby]. */
    const val RADIUS_M = 5000
    const val LIMIT = 20

    /** The most the API takes (/v1/reverse). */
    const val MAX_RADIUS_M = 150_000
    const val MAX_LIMIT = 50
}

/** Narrows a text search. Everything is optional. */
data class SearchFilter(
    /** Only results in this area: the [Place.id] of an area ([Place.isArea]). */
    val area: String? = null,
    /** Only these categories and their children, e.g. `hotel`. */
    val categories: List<String> = emptyList(),
    /** Only results within this many metres of `near` (1–100,000). Needs `near`. */
    val radiusM: Int? = null,
    /** Only results in this country: an ISO 3166-1 alpha-2 code, e.g. `FJ`. */
    val country: String? = null,
)

class RemaplySearch internal constructor(private val client: RemaplyClient) {
    /** Places matching [query], nearest to [near] first when given. The key needs the `search` scope. */
    @Throws(Exception::class)
    suspend fun search(query: String, near: LatLon?, limit: Int = 10): List<Place> = search(query, near, SearchFilter(), limit)

    /** Places matching [query] and [filter], nearest to [near] first when given. The key needs the `search` scope. */
    @Throws(Exception::class)
    suspend fun search(query: String, near: LatLon?, filter: SearchFilter, limit: Int = 10): List<Place> =
        client.get(
            "/v1/search",
            mapOf(
                "q" to query.trim(),
                "lat" to near?.lat,
                "lon" to near?.lon,
                "radius_m" to filter.radiusM,
                "country" to filter.country,
                "category" to filter.categories,
                "area" to filter.area,
                "limit" to limit,
            ),
            SearchResponse.serializer(),
        ).results

    /**
     * Suggestions while the user types: categories to search ("Japanese restaurant", "Pharmacy in
     * Labasa"), then places. Call it when typing pauses; [SearchController] does, with
     * `suggestions` on. At most 10. The key needs the `autocomplete` scope.
     */
    @Throws(Exception::class)
    suspend fun autocomplete(query: String, near: LatLon?, country: String? = null, limit: Int = AUTOCOMPLETE_LIMIT): List<Suggestion> =
        client.get(
            "/v1/autocomplete",
            mapOf("q" to query.trim(), "lat" to near?.lat, "lon" to near?.lon, "country" to country, "limit" to limit),
            AutocompleteResponse.serializer(),
        ).suggestions

    /** Places nearest to a point, nearest first. The key needs the `geocode` scope. */
    @Throws(Exception::class)
    suspend fun nearby(near: LatLon, categories: List<String>, radiusM: Int = NearbyCategories.RADIUS_M, limit: Int = NearbyCategories.LIMIT): List<Place> =
        client.get(
            "/v1/reverse",
            mapOf("lat" to near.lat, "lon" to near.lon, "category" to categories, "radius_m" to radiusM, "limit" to limit),
            SearchResponse.serializer(),
        ).results

    /**
     * Places in an area ("pharmacies in Labasa"): [areaId] is the [Place.id] of an area or the
     * [Suggestion.area] of a suggestion. Nearest to [near] first, else nearest to the area's centre.
     * Throws `area_not_found` for an unknown area. The key needs the `geocode` scope.
     */
    @Throws(Exception::class)
    suspend fun nearbyInArea(areaId: String, categories: List<String>, near: LatLon? = null, limit: Int = NearbyCategories.LIMIT): List<Place> =
        client.get(
            "/v1/reverse",
            mapOf("area" to areaId, "lat" to near?.lat, "lon" to near?.lon, "category" to categories, "limit" to limit),
            SearchResponse.serializer(),
        ).results

    /** The categories nearby search takes, most places first, and their other names. The key needs the `search` scope. */
    @Throws(Exception::class)
    suspend fun categories(): PlaceCategories = client.get("/v1/categories", emptyMap(), PlaceCategories.serializer())

    /**
     * The boundary of an area ([Place.isArea]), to fit it on screen. Null when it has none: most
     * towns and villages are known only by a point. The key needs the `search` scope.
     */
    @Throws(Exception::class)
    suspend fun areaOutline(areaId: String): AreaOutline? = areaOutlineFeature(areaId)?.toOutline()

    internal suspend fun areaOutlineFeature(areaId: String): AreaOutlineFeature? {
        // Not an id of the search data (a dropped pin): nothing to ask for, and not safe in a path.
        if (!AREA_ID.matches(areaId)) return null
        return try {
            client.get("/v1/areas/$areaId/outline", emptyMap(), AreaOutlineFeature.serializer())
        } catch (e: RemaplyApiException) {
            // No outline, no such area, or an API from before outlines.
            if (e.status == 404) null else throw e
        }
    }

    companion object {
        /** Default number of suggestions, categories and places together. */
        const val AUTOCOMPLETE_LIMIT = 6

        /** The most suggestions the API gives. */
        const val MAX_AUTOCOMPLETE_LIMIT = 10

        private val AREA_ID = Regex("[A-Za-z0-9-]{1,64}")
    }
}

/** What a search box shows. */
enum class SearchMode {
    /** Suggestions for the text typed so far ([SearchState.suggestions]). Only with `suggestions` on. */
    SUGGEST,

    /** Results of the text. */
    SEARCH,

    /** Results of one category, around the map centre or in an area. */
    NEARBY,
}

data class SearchState(
    val text: String = "",
    /** The active nearby search; null when searching by text. */
    val nearby: NearbyCategory? = null,
    val results: List<Place> = emptyList(),
    val isFetching: Boolean = false,
    val errorMessage: String? = null,
    /** True once the map has moved far enough from where the nearby search was made. */
    val canSearchThisArea: Boolean = false,
    val mode: SearchMode = SearchMode.SEARCH,
    /**
     * Categories and places for the text typed so far, in [SearchMode.SUGGEST]; [results] then holds
     * the places among them, for the map. Handle a tap with [SearchController.pick].
     */
    val suggestions: List<Suggestion> = emptyList(),
    /** The id of the area the nearby search is in ("Pharmacy in Labasa"); null around the map centre. */
    val nearbyArea: String? = null,
) {
    val hasSearch: Boolean get() = nearby != null || text.isNotBlank()
}

/**
 * Search box state, as `useSearchBox` in the web app: debounced text search biased to the map
 * centre, or a nearby search for one category. Also used for the start and destination fields of
 * directions, with a smaller [limit].
 *
 * With [suggestions], typing shows suggestions from /v1/autocomplete instead of results (the key
 * needs the `autocomplete` scope): call [pick] when one is tapped, and [submit] when the user presses
 * the keyboard's search key, to search the text itself.
 */
class SearchController(
    private val repository: RemaplySearch,
    private val limit: Int = 10,
    private val debounceMs: Long = 250,
    private val suggestions: Boolean = false,
) {
    private val typingMode = if (suggestions) SearchMode.SUGGEST else SearchMode.SEARCH
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _state = MutableStateFlow(SearchState(mode = typingMode))
    val state: StateFlow<SearchState> = _state.asStateFlow()
    private var job: Job? = null
    private var mapCenter: LatLon? = null
    private var nearbyCenter: LatLon? = null

    /** The map centre: biases text searches and is where nearby searches look. */
    fun setMapCenter(center: LatLon?) {
        mapCenter = center
        val from = nearbyCenter
        val moved = from != null && center != null && Geo.distanceM(from, center) > SEARCH_AREA_MIN_MOVE_M
        if (moved != _state.value.canSearchThisArea) _state.value = _state.value.copy(canSearchThisArea = moved)
    }

    fun setText(text: String) {
        val current = _state.value
        // Text fields also report cursor moves with the same text: not a new search.
        if (text == current.text && current.nearby == null) return
        // The bias location is taken when the user types, not every time the map moves: otherwise
        // picking a result (the map flies there) would search again and reorder the results.
        val near = mapCenter
        nearbyCenter = null
        // Fetching from the first key press, so "no results" does not flash during the debounce.
        _state.value = current.copy(
            text = text, nearby = null, nearbyArea = null, mode = typingMode, canSearchThisArea = false,
            errorMessage = null, isFetching = text.isNotBlank(),
        )
        job?.cancel()
        if (text.isBlank()) {
            _state.value = _state.value.copy(results = emptyList(), suggestions = emptyList(), isFetching = false)
            return
        }
        job = scope.launch {
            delay(debounceMs)
            if (suggestions) fetchSuggestions(text, near) else fetch("search") { repository.search(text, near, limit) }
        }
    }

    /** Search the text itself now, when no suggestion is picked: the keyboard's search key. */
    fun submit() {
        val text = _state.value.text
        // During a nearby search the text is the category's name: not text to search for.
        if (text.isBlank() || _state.value.nearby != null) return
        val near = mapCenter
        _state.value = _state.value.copy(mode = SearchMode.SEARCH, suggestions = emptyList(), errorMessage = null)
        job?.cancel()
        job = scope.launch { fetch("search") { repository.search(text, near, limit) } }
    }

    /**
     * A suggestion was tapped. A category is searched, in its area or around the map centre, and
     * null is returned; a place is returned, for the app to show.
     */
    fun pick(suggestion: Suggestion): Place? {
        val code = suggestion.category ?: return suggestion.place
        val category = NearbyCategory("suggestion:$code", suggestion.text, listOf(code))
        val area = suggestion.area
        if (area != null) searchInArea(category, area) else searchNearby(category)
        return null
    }

    /** Search one category in an area: [areaId] is the [Place.id] of an area ([Place.isArea]). */
    fun searchInArea(category: NearbyCategory, areaId: String) {
        nearbyCenter = null
        startNearby(category, areaId) { repository.nearbyInArea(areaId, category.categories) }
    }

    /** Search one category around the map centre. Does nothing while there is no centre yet. */
    fun searchNearby(category: NearbyCategory) {
        val near = mapCenter ?: return
        searchNearbyAt(category, near)
    }

    /** Repeat the nearby search from the current map centre. */
    fun searchThisArea() {
        val category = _state.value.nearby ?: return
        // An area does not move with the map.
        if (_state.value.nearbyArea == null) searchNearby(category)
    }

    fun clear() {
        job?.cancel()
        nearbyCenter = null
        _state.value = SearchState(mode = typingMode)
    }

    fun watch(block: (SearchState) -> Unit): Cancellable = watchState(scope, state, block)

    fun close() = scope.cancel()

    private fun searchNearbyAt(category: NearbyCategory, near: LatLon) {
        nearbyCenter = near
        startNearby(category, null) { repository.nearby(near, category.categories, NEARBY_RADIUS_M) }
    }

    private fun startNearby(category: NearbyCategory, area: String?, request: suspend () -> List<Place>) {
        _state.value = _state.value.copy(
            text = category.label, nearby = category, nearbyArea = area, mode = SearchMode.NEARBY, suggestions = emptyList(),
            canSearchThisArea = false, errorMessage = null,
        )
        job?.cancel()
        job = scope.launch { fetch("geocode", request) }
    }

    private suspend fun fetchSuggestions(text: String, near: LatLon?) {
        var found = emptyList<Suggestion>()
        fetch("autocomplete") {
            found = repository.autocomplete(text, near, limit = limit.coerceIn(1, RemaplySearch.MAX_AUTOCOMPLETE_LIMIT))
            found.mapNotNull { it.place }
        }
        _state.value = _state.value.copy(suggestions = found)
    }

    // Not named `run`: inside `launch {}` that would resolve to the stdlib `CoroutineScope.run {}`.
    // [scope]: the API key scope the request needs, for the error message.
    private suspend fun fetch(scope: String, request: suspend () -> List<Place>) {
        _state.value = _state.value.copy(isFetching = true)
        _state.value = try {
            _state.value.copy(results = request(), isFetching = false, errorMessage = null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value.copy(results = emptyList(), isFetching = false, errorMessage = searchErrorMessage(e, scope))
        }
    }

    private companion object {
        /** How far the map must move before "Search this area" shows. */
        const val SEARCH_AREA_MIN_MOVE_M = 500.0

        /** As the web app: wide enough to find something outside the towns. Results are nearest first. */
        const val NEARBY_RADIUS_M = 20_000
    }
}

fun searchErrorMessage(error: Throwable): String = searchErrorMessage(error, "search")

/** [scope]: the API key scope the failed request needs: `search`, `geocode` (nearby) or `autocomplete`. */
fun searchErrorMessage(error: Throwable, scope: String): String = when (error) {
    is RemaplyApiException -> when (error.code) {
        "scope_not_allowed" -> "The API key has no $scope scope. Add it in Remaply Console."
        "area_not_found" -> "This area is no longer available. Search for it again."
        "search_unavailable" -> "Search is unavailable right now. Try again shortly."
        else -> apiKeyErrorMessage(error) ?: "Search failed. Please try again."
    }
    else -> error.toUserMessage("Search failed. Please try again.")
}

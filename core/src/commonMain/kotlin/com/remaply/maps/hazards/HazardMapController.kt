// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.hazards

import com.remaply.maps.api.RemaplyApiException
import com.remaply.maps.geo.Geo
import com.remaply.maps.geo.LatLon
import com.remaply.maps.util.Cancellable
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * When the browse map needs to ask for hazards. Moved from the Remaply app's MapReportsLoader.
 *
 * The map is panned and zoomed freely, so every camera stop is a candidate fetch. Most must not
 * reach the API:
 * - below [MIN_ZOOM] nothing is shown or fetched: the area would be a whole island and the icons
 *   clutter;
 * - each fetch covers [OVERFETCH_FACTOR]× the visible radius, so moving within that circle is
 *   answered from the last result until it is [FRESH_MS] old;
 * - only one request at a time.
 *
 * Traffic is left out: it belongs on a route, and there is none here.
 */
internal class HazardMapLoader(
    private val fetch: suspend (center: LatLon, radiusKm: Double) -> List<Hazard>?,
    private val nowMs: () -> Long,
) {
    private data class Coverage(val center: LatLon, val radiusKm: Double, val fetchedAtMs: Long)

    private var coverage: Coverage? = null
    private var inFlight = false

    fun isVisibleAtZoom(zoom: Double): Boolean = zoom >= MIN_ZOOM

    /**
     * Hazards for the view centred on [center] whose corners are [visibleRadiusKm] away, or null
     * when nothing changed: skipped, already loading, or failed. Null means "keep what is shown",
     * never "no hazards here".
     */
    suspend fun refresh(center: LatLon, visibleRadiusKm: Double, zoom: Double): List<Hazard>? {
        if (!isVisibleAtZoom(zoom) || inFlight) return null
        val now = nowMs()
        // On a tablet at MIN_ZOOM the screen can be wider than one fetch reaches; cap what must be
        // covered, or every stop there would fetch again.
        val needed = visibleRadiusKm.coerceAtMost(MAX_FETCH_RADIUS_KM / OVERFETCH_FACTOR)
        if (isCovered(center, needed, now)) return null

        val radiusKm = (visibleRadiusKm * OVERFETCH_FACTOR).coerceIn(MIN_FETCH_RADIUS_KM, MAX_FETCH_RADIUS_KM)
        inFlight = true
        try {
            val hazards = fetch(center, radiusKm) ?: return null
            coverage = Coverage(center, radiusKm, now)
            return hazards.filter { it.type != null && it.type != HazardType.TRAFFIC }
        } finally {
            inFlight = false
        }
    }

    /** Forget the last result, so the next [refresh] fetches (after the user reports one). */
    fun invalidate() {
        coverage = null
    }

    private fun isCovered(center: LatLon, neededKm: Double, now: Long): Boolean {
        val last = coverage ?: return false
        if (now - last.fetchedAtMs >= FRESH_MS) return false
        return Geo.distanceM(last.center, center) / 1000.0 + neededKm <= last.radiusKm
    }

    companion object {
        const val MIN_ZOOM = 12.0
        const val FRESH_MS = 60_000L
        const val OVERFETCH_FACTOR = 1.5
        const val MIN_FETCH_RADIUS_KM = 2.0
        const val MAX_FETCH_RADIUS_KM = 15.0
        const val FETCH_LIMIT = 200
    }
}

data class HazardMapState(
    /** The hazards to draw. Kept while a refresh fails. */
    val hazards: List<Hazard> = emptyList(),
    /** False below the zoom hazards show from: draw none. */
    val isVisible: Boolean = false,
    /** True once the key turned out not to allow hazards: the map stops asking. */
    val isUnavailable: Boolean = false,
)

/**
 * Hazards for a browse map: tell it where the camera stopped with [onCameraIdle], draw [state].
 * It fetches only when needed (see the rules above), refreshes every minute so hazards come and
 * go while the user looks, and keeps what is shown when a request fails.
 *
 * Used by the SDK's map views (`showsHazards`); for your own map, create one with
 * `Remaply.createHazardMapController()` and call `close()` when done.
 */
class HazardMapController internal constructor(
    private val hazards: RemaplyHazards,
    nowMs: () -> Long,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _state = MutableStateFlow(HazardMapState())
    val state: StateFlow<HazardMapState> = _state.asStateFlow()

    private val loader = HazardMapLoader(::fetch, nowMs)
    private var camera: Triple<LatLon, Double, Double>? = null
    private var debounce: Job? = null
    private var timer: Job? = null

    /** Starts the minute timer. The SDK's map views call it when shown. */
    fun start() {
        if (timer?.isActive == true) return
        timer = scope.launch {
            while (isActive) {
                delay(HazardMapLoader.FRESH_MS)
                refreshNow()
            }
        }
    }

    /** Stops the timer while the map is hidden. */
    fun stop() {
        timer?.cancel()
        debounce?.cancel()
    }

    /**
     * The camera stopped at [center], [zoom], with the screen's corners [visibleRadiusKm] away.
     * Stops come in bursts (tiles landing, eased moves): only the last one counts.
     */
    fun onCameraIdle(center: LatLon, zoom: Double, visibleRadiusKm: Double) {
        camera = Triple(center, zoom, visibleRadiusKm)
        _state.value = _state.value.copy(isVisible = loader.isVisibleAtZoom(zoom) && !_state.value.isUnavailable)
        debounce?.cancel()
        debounce = scope.launch {
            delay(DEBOUNCE_MS)
            refreshNow()
        }
    }

    /** Shows a hazard the user just reported, without waiting for the next refresh. */
    fun addOwn(hazard: Hazard) {
        _state.value = _state.value.copy(hazards = _state.value.hazards.filterNot { it.id == hazard.id } + hazard)
    }

    /** Replaces a hazard after a vote, or drops it when [hazard] is null for [id]. */
    fun update(id: String, hazard: Hazard?) {
        val rest = _state.value.hazards.filterNot { it.id == id }
        _state.value = _state.value.copy(hazards = if (hazard != null) rest + hazard else rest)
    }

    fun watch(block: (HazardMapState) -> Unit): Cancellable = watchState(scope, state, block)

    fun close() = scope.cancel()

    private suspend fun refreshNow() {
        val (center, zoom, radius) = camera ?: return
        if (_state.value.isUnavailable) return
        val found = loader.refresh(center, radius, zoom) ?: return
        _state.value = _state.value.copy(hazards = found)
    }

    private suspend fun fetch(center: LatLon, radiusKm: Double): List<Hazard>? = try {
        hazards.nearby(center, radiusKm, limit = HazardMapLoader.FETCH_LIMIT)
    } catch (e: CancellationException) {
        throw e
    } catch (e: RemaplyApiException) {
        if (e.isHazardsNotAllowed) _state.value = HazardMapState(isUnavailable = true)
        null
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val DEBOUNCE_MS = 500L
    }
}

/** The key cannot use hazards (no scope, no key): stop asking for this session. */
internal val RemaplyApiException.isHazardsNotAllowed: Boolean
    get() = code in setOf("scope_not_allowed", "missing_api_key", "secret_api_key", "invalid_api_key", "api_key_restricted")

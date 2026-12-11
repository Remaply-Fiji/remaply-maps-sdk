// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.hazards

import com.remaply.maps.directions.Route
import com.remaply.maps.geo.Geo
import com.remaply.maps.geo.LatLon
import com.remaply.maps.navigation.RoutePath

/** A hazard on the route ahead of the driver. */
data class HazardAhead(
    val hazard: Hazard,
    /** Along the road from the driver. Slightly negative just after passing it. */
    val distanceM: Double,
)

/**
 * A warning to give once: when the driver first comes within [thresholdM] of [hazard] along the
 * route. Speed cameras warn at 200, 100 and 50 m; other hazards once, at 500 m.
 */
data class HazardAlert(
    val hazard: HazardAhead,
    val thresholdM: Double,
) {
    /** "Speed camera in 200 metres", "Police reported ahead": what navigation says. */
    val spokenText: String
        get() = when (hazard.hazard.type) {
            HazardType.SPEED_CAMERA -> "Speed camera in ${thresholdM.toInt()} metres"
            HazardType.ROAD_CLOSURE -> "Road closure reported ahead"
            null -> "Hazard reported ahead"
            else -> "${hazard.hazard.label} reported ahead"
        }
}

/**
 * Which hazards matter along a route. Pure geometry: [RemaplyNavigator][com.remaply.maps.navigation.RemaplyNavigator]
 * feeds it the hazards it fetched and the driver's progress.
 *
 * The rules are the Remaply app's: hazards further than 75 m from the route are on another road;
 * a hazard stays "ahead" until the driver is 80 m past it; each (hazard, threshold) warns once,
 * and a hazard that leaves the list (passed, rerouted away) warns again if it comes back.
 */
internal class HazardsAheadTracker {
    // Hazard ID to the thresholds already announced on this approach.
    private val announced = mutableMapOf<String, MutableSet<Double>>()

    /** The hazards ahead on [path] from [along] metres, nearest first. */
    fun ahead(path: RoutePath, hazards: List<Hazard>, along: Double): List<HazardAhead> =
        hazards.distinctBy { it.id }
            .mapNotNull { hazard ->
                val snap = path.snap(hazard.location, hint = null)
                val distance = snap.along - along
                if (snap.distanceM <= MAX_LATERAL_M && distance >= -PASSED_BUFFER_M) HazardAhead(hazard, distance) else null
            }
            .sortedBy { it.distanceM }

    /** The warnings due now, for hazards from [ahead]. Each is returned once. */
    fun alerts(ahead: List<HazardAhead>): List<HazardAlert> {
        val alerts = mutableListOf<HazardAlert>()
        val live = HashSet<String>()
        for (item in ahead) {
            if (item.distanceM < 0) continue
            live += item.hazard.id
            val crossed = thresholdsFor(item.hazard).filter { item.distanceM <= it }
            if (crossed.isEmpty()) continue
            val done = announced.getOrPut(item.hazard.id) { mutableSetOf() }
            if (crossed.any { it !in done }) {
                done += crossed
                // Only the tightest band just crossed, so two warnings never come at once.
                alerts += HazardAlert(item, crossed.min())
            }
        }
        announced.keys.retainAll(live)
        return alerts
    }

    fun reset() = announced.clear()

    private fun thresholdsFor(hazard: Hazard): List<Double> = when (hazard.type) {
        HazardType.SPEED_CAMERA -> SPEED_CAMERA_THRESHOLDS_M
        // Traffic shows on the map; a spoken warning for every slow patch would be noise.
        HazardType.TRAFFIC, null -> emptyList()
        else -> listOf(OTHER_THRESHOLD_M)
    }

    companion object {
        const val MAX_LATERAL_M = 75.0
        const val PASSED_BUFFER_M = 80.0
        val SPEED_CAMERA_THRESHOLDS_M = listOf(200.0, 100.0, 50.0)
        const val OTHER_THRESHOLD_M = 500.0
    }
}

/** Hazards on a route before setting off, for a route picker. */
object RouteHazards {
    /** Closer than this to the line counts as on the route. */
    const val ON_ROUTE_M = 30.0

    /** Most important first. Speed cameras are left out: they are not a reason to pick another route. */
    val PRIORITY: List<HazardType> = listOf(
        HazardType.ROAD_CLOSURE,
        HazardType.ACCIDENT,
        HazardType.POLICE,
        HazardType.FLOODING,
        HazardType.BLOCKED_LANE,
        HazardType.HAZARD,
        HazardType.TRAFFIC,
    )

    /** The hazards on [route], most important first. */
    fun onRoute(route: Route, hazards: List<Hazard>): List<Hazard> {
        val points = route.points
        if (points.size < 2) return emptyList()
        return hazards.filter { hazard ->
            val type = hazard.type ?: return@filter false
            type in PRIORITY && distanceToLineM(points, hazard.location) <= ON_ROUTE_M
        }.sortedBy { PRIORITY.indexOf(it.type) }
    }

    /** "Police reported on this route", for the most important hazard on [route]; null if none. */
    fun summary(route: Route, hazards: List<Hazard>): String? =
        onRoute(route, hazards).firstOrNull()?.let { "${it.type?.label ?: it.label} reported on this route" }

    private fun distanceToLineM(points: List<LatLon>, p: LatLon): Double {
        var best = Double.MAX_VALUE
        for (i in 0 until points.lastIndex) {
            best = minOf(best, Geo.projectOnSegment(p, points[i], points[i + 1]).distanceM)
        }
        return best
    }
}

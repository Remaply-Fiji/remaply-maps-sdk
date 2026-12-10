// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.navigation

import com.remaply.maps.directions.Route
import com.remaply.maps.directions.RouteStep
import com.remaply.maps.directions.TravelProfile
import com.remaply.maps.geo.Geo
import com.remaply.maps.geo.LatLon
import kotlin.math.abs

/**
 * A position from the device (or the simulator). Unknown values are negative, as in CoreLocation,
 * so Swift can pass plain numbers.
 */
data class LocationFix(
    val lat: Double,
    val lon: Double,
    /** Horizontal accuracy radius in metres; negative when unknown. */
    val accuracyM: Double = -1.0,
    /** Direction of travel, degrees clockwise from north; negative when unknown. */
    val courseDeg: Double = -1.0,
    /** Metres per second; negative when unknown. */
    val speedMps: Double = -1.0,
    val timestampMs: Long = 0,
) {
    val location: LatLon get() = LatLon(lat, lon)
}

/** Progress along a route after one [LocationFix]. */
data class RouteProgress(
    /** The fix moved onto the route line, or the fix itself while off the route. */
    val position: LatLon,
    /** Direction to draw the puck and point the camera: the route's, or the device's while off it. */
    val bearing: Double,
    /** Metres travelled along the route. */
    val along: Double,
    val distanceFromRouteM: Double,
    /** Index of the step being driven, in all the route's steps (legs one after the other). */
    val stepIndex: Int,
    val legIndex: Int,
    /** Metres to the start of the next step (the next maneuver). */
    val distanceToNextStepM: Double,
    val distanceRemainingM: Double,
    val durationRemainingS: Double,
    /** Off the route for long enough that a new route is needed. */
    val isOffRoute: Boolean,
    /** Within arrival distance of the last destination. */
    val hasArrived: Boolean,
)

/**
 * Follows a [Route] from location fixes: snaps each fix to the route line, works out the current
 * step, leg and what is left, and decides when the user has left the route or arrived. Pure logic,
 * no timers or I/O, so it is tested with plain fixes (see RouteTrackerTest).
 *
 * Real GPS is noisy, so the tracker is careful about what it believes:
 * - Fixes that arrive out of order, are very inaccurate, or are further from the last good fix
 *   than a car could go in the time between them are left out: the last progress stands. After
 *   [MAX_REJECTED_IN_A_ROW] such fixes in a row, the GPS really is somewhere else and is followed.
 * - Progress moves within a window just behind and ahead of where the user was. A match on another
 *   part of the route (a GPS gap, or a road that comes back close to itself) is taken only when
 *   [JUMP_CONFIRM_FIXES] fixes in a row agree on it, and so is moving further ahead than the
 *   user's speed allows.
 * - While off the route, progress (step, distance and time left) stays where the user left it.
 */
class RouteTracker(val route: Route, private val profile: TravelProfile) {
    internal val path = RoutePath(route)
    private var segment: Int? = null
    private var lastAlong = 0.0
    private var lastOnRouteMs = 0L
    private var offRouteFixes = 0
    private var offRouteSinceMs = 0L
    private var lastProgress: RouteProgress? = null
    private var rejectedInARow = 0
    private var jumpCandidate: PathSnap? = null
    private var jumpVotes = 0

    /** The last fix progress was worked out from; fixes left out as bad are not. Null before the first. */
    var lastGoodFix: LocationFix? = null
        private set

    val steps: List<RouteStep> get() = path.steps

    fun update(fix: LocationFix): RouteProgress {
        val previous = lastProgress
        if (previous != null && isBad(fix)) {
            rejectedInARow++
            return previous
        }
        rejectedInARow = 0
        val course = if (fix.speedMps > MIN_SPEED_FOR_COURSE) fix.courseDeg else -1.0
        val threshold = offRouteThreshold(fix.accuracyM)
        val (snap, distanceFromRoute) = match(fix, course, threshold)
        val onRoute = snap != null
        // Very rough fixes say little about where the user is: do not count them either way.
        val trustworthy = fix.accuracyM < 0 || fix.accuracyM <= MAX_TRUSTED_ACCURACY_M
        if (onRoute) {
            offRouteFixes = 0
        } else if (trustworthy) {
            if (offRouteFixes == 0) offRouteSinceMs = fix.timestampMs
            offRouteFixes++
        }
        val offRoute = offRouteFixes >= OFF_ROUTE_FIXES && fix.timestampMs - offRouteSinceMs >= OFF_ROUTE_MIN_MS

        var along = snap?.along ?: lastAlong
        // GPS jitter can move a stationary user back a few metres; do not step back for that.
        if (along < lastAlong && lastAlong - along < JITTER_BACK_M) along = lastAlong
        if (snap != null) {
            segment = snap.segment
            lastAlong = along
            lastOnRouteMs = fix.timestampMs
        }

        val stepIndex = path.stepIndexAt(along)
        val nextStart = path.stepStart.getOrNull(stepIndex + 1) ?: path.length
        val distanceToNext = (nextStart - along).coerceAtLeast(0.0)
        val remaining = (path.length - along).coerceAtLeast(0.0)
        val hasArrived = onRoute && remaining <= arrivalDistanceM ||
            Geo.distanceM(fix.location, path.points.lastOrNull() ?: fix.location) <= arrivalDistanceM && remaining < 2 * arrivalDistanceM

        val position = if (onRoute) path.pointAt(along) else fix.location
        val bearing = when {
            onRoute -> path.bearingAt(along)
            fix.courseDeg >= 0 -> fix.courseDeg
            else -> path.bearingAt(along)
        }
        val progress = RouteProgress(
            position = position,
            bearing = bearing,
            along = along,
            distanceFromRouteM = distanceFromRoute,
            stepIndex = stepIndex,
            legIndex = path.legIndexAt(along, arrivalDistanceM),
            distanceToNextStepM = distanceToNext,
            distanceRemainingM = remaining,
            durationRemainingS = durationRemaining(stepIndex, along),
            isOffRoute = offRoute && !hasArrived,
            hasArrived = hasArrived,
        )
        lastGoodFix = fix
        lastProgress = progress
        return progress
    }

    /**
     * A fix to leave out: older than the last good one, very inaccurate, or further from it than
     * [MAX_SPEED_MPS] allows in the time between them. Never more than [MAX_REJECTED_IN_A_ROW] in a
     * row. Fixes without a time (0) are only judged on accuracy.
     */
    private fun isBad(fix: LocationFix): Boolean {
        val last = lastGoodFix ?: return false
        val timed = fix.timestampMs > 0 && last.timestampMs > 0
        if (rejectedInARow >= MAX_REJECTED_IN_A_ROW) return false
        if (timed && fix.timestampMs < last.timestampMs) return true
        if (fix.accuracyM > MAX_TRUSTED_ACCURACY_M) return true
        if (!timed) return false
        val seconds = (fix.timestampMs - last.timestampMs) / 1000.0
        if (seconds <= 0) return false
        val allowed = MAX_SPEED_MPS * seconds + fix.accuracyM.coerceAtLeast(0.0) + last.accuracyM.coerceAtLeast(0.0) + JUMP_SLACK_M
        if (Geo.distanceM(fix.location, last.location) <= allowed) return false
        // Far from the last fix, but back near where the user was on the route: the last fixes were
        // the odd ones out, not this one.
        if (segment == null) return true
        if (lastOnRouteMs <= 0 || fix.timestampMs < lastOnRouteMs) return false
        val sinceOnRoute = (fix.timestampMs - lastOnRouteMs) / 1000.0
        val allowedFromRoute = MAX_SPEED_MPS * sinceOnRoute + fix.accuracyM.coerceAtLeast(0.0) + JUMP_SLACK_M
        return Geo.distanceM(fix.location, path.pointAt(lastAlong)) > allowedFromRoute
    }

    /**
     * Where [fix] is on the route, or null while it is off the route (or a jump elsewhere on the
     * route is not confirmed yet); with the distance from the fix to the route.
     */
    private fun match(fix: LocationFix, course: Double, threshold: Double): Pair<PathSnap?, Double> {
        val hint = segment
        if (hint == null) {
            val first = path.snapAnywhere(fix.location, course)
            return (first.takeIf { it.distanceM <= threshold }) to first.distanceM
        }
        val near = path.snapNear(fix.location, hint, course)
        if (near.distanceM <= threshold && near.along - lastAlong <= maxAdvance(fix)) {
            clearJump()
            return near to near.distanceM
        }
        // Not where the user should be next: maybe somewhere else on the route.
        val anywhere = if (near.distanceM <= threshold) near else path.snapAnywhere(fix.location, course)
        if (anywhere.distanceM > threshold) {
            clearJump()
            return null to anywhere.distanceM
        }
        val candidate = jumpCandidate
        jumpVotes = if (candidate != null && abs(anywhere.along - candidate.along) <= maxAdvance(fix)) jumpVotes + 1 else 1
        jumpCandidate = anywhere
        if (jumpVotes < JUMP_CONFIRM_FIXES) return null to anywhere.distanceM
        clearJump()
        return anywhere to anywhere.distanceM
    }

    /** How far ahead along the route the user can have got since the last fix on the route. */
    private fun maxAdvance(fix: LocationFix): Double {
        if (fix.timestampMs <= 0 || lastOnRouteMs <= 0 || fix.timestampMs < lastOnRouteMs) return Double.MAX_VALUE
        val seconds = (fix.timestampMs - lastOnRouteMs) / 1000.0
        return MAX_SPEED_MPS * seconds + fix.accuracyM.coerceAtLeast(0.0) + JUMP_SLACK_M
    }

    private fun clearJump() {
        jumpCandidate = null
        jumpVotes = 0
    }

    /** The line still to drive from [along]. */
    fun remainingLine(along: Double): List<LatLon> = path.remainingFrom(along)

    /** Distance along the route where the leg [legIndex] ends. */
    fun legEnd(legIndex: Int): Double = path.legEnd.getOrElse(legIndex) { path.length }

    /** The current step's time scaled to what is left of it, plus every step after it. */
    private fun durationRemaining(stepIndex: Int, along: Double): Double {
        val steps = path.steps
        if (steps.isEmpty()) return route.durationS * (1 - along / path.length.coerceAtLeast(1.0))
        val start = path.stepStart[stepIndex]
        val end = path.stepStart.getOrNull(stepIndex + 1) ?: path.length
        val leftOfStep = if (end > start) ((end - along) / (end - start)).coerceIn(0.0, 1.0) else 0.0
        var total = steps[stepIndex].durationS * leftOfStep
        for (i in stepIndex + 1 until steps.size) total += steps[i].durationS
        return total
    }

    private val arrivalDistanceM: Double
        get() = if (profile == TravelProfile.FOOT) 10.0 else ARRIVAL_M

    private fun offRouteThreshold(accuracyM: Double): Double {
        val base = when (profile) {
            TravelProfile.FOOT, TravelProfile.BICYCLE -> 25.0
            else -> 40.0
        }
        return base + if (accuracyM > 0) accuracyM.coerceAtMost(40.0) else 10.0
    }

    private companion object {
        const val OFF_ROUTE_FIXES = 3
        const val OFF_ROUTE_MIN_MS = 2_000L
        const val MAX_TRUSTED_ACCURACY_M = 100.0
        const val JITTER_BACK_M = 20.0
        const val ARRIVAL_M = 25.0
        const val MIN_SPEED_FOR_COURSE = 2.0

        /** Faster than any car on the road (250 km/h): further than this between fixes is a GPS jump. */
        const val MAX_SPEED_MPS = 70.0
        const val JUMP_SLACK_M = 30.0
        const val MAX_REJECTED_IN_A_ROW = 5
        const val JUMP_CONFIRM_FIXES = 3
    }
}

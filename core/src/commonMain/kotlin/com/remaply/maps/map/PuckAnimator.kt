// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.map

import com.remaply.maps.geo.Geo

/**
 * Moves the puck smoothly from one location fix to the next, so it glides instead of hopping
 * once a second. `RemaplyMap` (Android) and `RemaplyMapView` (iOS) use it; an app that draws its
 * own puck can too.
 *
 * Give it each new puck with [update], then on every frame draw [puckAt]. Each update starts a
 * linear glide from where the puck is drawn now to the new puck, lasting as long as the time since
 * the previous fix ([durationMs]), so the puck reaches a fix about when the next one arrives. A fix that arrives
 * mid-glide starts the next glide from where the puck is drawn, so it never jumps. Move the follow
 * camera linearly over the same [durationMs], and the puck stays still on screen.
 *
 * It jumps instead of gliding on the first fix, after [reset], and when the new fix is more than
 * [snapDistanceM] away (a reroute or a GPS jump). The arrow turns the short way round, and jumps to
 * the new bearing on a turn sharper than [snapTurnDeg] (a U-turn).
 *
 * Times are in milliseconds from any fixed start (a frame clock, `SystemClock.uptimeMillis`,
 * `CACurrentMediaTime() * 1000`). Not thread-safe: use it from the main thread.
 */
class PuckAnimator(
    /** Shortest glide, for fixes that arrive faster than this. */
    val minDurationMs: Long = MIN_DURATION_MS,
    /** Longest glide, so the puck does not trail a slow or paused GPS. */
    val maxDurationMs: Long = MAX_DURATION_MS,
    /** A new fix further than this (metres) from the drawn puck jumps there. */
    val snapDistanceM: Double = SNAP_DISTANCE_M,
    /** A turn sharper than this (degrees) jumps to the new bearing. */
    val snapTurnDeg: Double = SNAP_TURN_DEG,
) {
    private var from: MapPuck? = null
    private var to: MapPuck? = null
    private var startMs = 0L
    private var lastUpdateMs: Long? = null

    /** Length of the current glide; 0 when the last update jumped. */
    var durationMs: Long = 0L
        private set

    /** The puck the current glide ends at: the last one given to [update]. */
    val target: MapPuck? get() = to

    /**
     * Start gliding to [puck] at [nowMs]. Returns the glide's length in milliseconds, or 0 when the
     * puck jumps there (or [puck] is null, which hides the puck). The same puck again changes nothing.
     */
    fun update(puck: MapPuck?, nowMs: Long): Long {
        if (puck == to) return remainingMs(nowMs)
        val drawn = puckAt(nowMs)
        val interval = nowMs - (lastUpdateMs ?: nowMs)
        lastUpdateMs = nowMs
        to = puck
        startMs = nowMs
        if (puck == null || drawn == null || Geo.distanceM(drawn.location, puck.location) > snapDistanceM) {
            from = puck
            durationMs = 0L
            return 0L
        }
        val turn = if (drawn.bearing >= 0 && puck.bearing >= 0) Geo.angleDifferenceDeg(drawn.bearing, puck.bearing) else 0.0
        from = if (turn > snapTurnDeg) drawn.copy(bearing = puck.bearing) else drawn
        durationMs = interval.coerceIn(minDurationMs, maxDurationMs)
        return durationMs
    }

    /** Where to draw the puck at [nowMs]; null when there is none. */
    fun puckAt(nowMs: Long): MapPuck? {
        val end = to ?: return null
        val start = from ?: return end
        if (durationMs <= 0L) return end
        val t = ((nowMs - startMs).toDouble() / durationMs).coerceIn(0.0, 1.0)
        if (t >= 1.0) return end
        if (t <= 0.0) return start
        return MapPuck(
            location = Geo.interpolate(start.location, end.location, t),
            bearing = interpolateBearing(start.bearing, end.bearing, t),
            accuracyM = start.accuracyM + (end.accuracyM - start.accuracyM) * t,
            speedMps = end.speedMps,
        )
    }

    /** True while a glide is under way at [nowMs]: keep drawing frames until it is false. */
    fun isAnimating(nowMs: Long): Boolean = remainingMs(nowMs) > 0L

    /** Forget the puck: the next [update] jumps. Call it when navigation starts or ends. */
    fun reset() {
        from = null
        to = null
        lastUpdateMs = null
        durationMs = 0L
    }

    private fun remainingMs(nowMs: Long): Long =
        if (to == null || durationMs <= 0L) 0L else (startMs + durationMs - nowMs).coerceAtLeast(0L)

    companion object {
        const val MIN_DURATION_MS = 250L
        const val MAX_DURATION_MS = 1_500L
        const val SNAP_DISTANCE_M = 100.0
        const val SNAP_TURN_DEG = 150.0

        /**
         * The bearing [t] (0..1) of the way from [from] to [to], turning the short way round
         * (350° to 10° passes through 0°). Degrees clockwise from north, 0 until 360. A negative
         * (unknown) bearing at either end gives [to].
         */
        fun interpolateBearing(from: Double, to: Double, t: Double): Double {
            if (from < 0 || to < 0) return to
            val delta = Geo.normalizeDeg(to - from + 180) - 180
            return Geo.normalizeDeg(from + delta * t.coerceIn(0.0, 1.0))
        }
    }
}

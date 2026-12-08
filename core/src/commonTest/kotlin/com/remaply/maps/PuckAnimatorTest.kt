// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps

import com.remaply.maps.geo.Geo
import com.remaply.maps.geo.LatLon
import com.remaply.maps.map.MapPuck
import com.remaply.maps.map.PuckAnimator
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PuckAnimatorTest {
    // About 11 m apart, in Suva.
    private val a = LatLon(-18.1416, 178.4419)
    private val b = LatLon(-18.1415, 178.4419)

    private fun assertNear(expected: Double, actual: Double, tolerance: Double = 1e-6) =
        assertTrue(abs(expected - actual) <= tolerance, "expected $expected, got $actual")

    @Test
    fun firstFixJumpsThere() {
        val animator = PuckAnimator()
        assertEquals(0L, animator.update(MapPuck(a, 90.0, 5.0), nowMs = 0))
        assertEquals(MapPuck(a, 90.0, 5.0), animator.puckAt(0))
        assertFalse(animator.isAnimating(0))
    }

    @Test
    fun glidesLinearlyToTheNextFix() {
        val animator = PuckAnimator()
        animator.update(MapPuck(a, 0.0, 4.0), nowMs = 0)
        assertEquals(1_000L, animator.update(MapPuck(b, 0.0, 8.0), nowMs = 1_000))

        assertNear(a.lat, animator.puckAt(1_000)!!.location.lat)
        val half = animator.puckAt(1_500)!!
        assertNear((a.lat + b.lat) / 2, half.location.lat)
        assertNear(6.0, half.accuracyM)
        assertTrue(animator.isAnimating(1_500))

        assertEquals(b, animator.puckAt(2_000)!!.location)
        assertEquals(b, animator.puckAt(9_000)!!.location)
        assertFalse(animator.isAnimating(2_000))
    }

    @Test
    fun glideLastsAboutOneFixInterval() {
        val animator = PuckAnimator()
        animator.update(MapPuck(a), nowMs = 0)
        // Fixes 800 ms apart: the glide lasts 800 ms.
        assertEquals(800L, animator.update(MapPuck(b), nowMs = 800))
        // Very fast and very slow fixes are clamped.
        assertEquals(PuckAnimator.MIN_DURATION_MS, animator.update(MapPuck(a), nowMs = 850))
        assertEquals(PuckAnimator.MAX_DURATION_MS, animator.update(MapPuck(b), nowMs = 10_000))
    }

    @Test
    fun fixMidGlideStartsFromWhereThePuckIsDrawn() {
        val animator = PuckAnimator()
        animator.update(MapPuck(a, 0.0, 0.0), nowMs = 0)
        animator.update(MapPuck(b, 0.0, 0.0), nowMs = 1_000)
        val drawn = animator.puckAt(1_400)!!
        val c = LatLon(-18.1414, 178.4419)
        // The next fix comes early, 400 ms into the glide: no jump at that moment.
        assertEquals(400L, animator.update(MapPuck(c, 0.0, 0.0), nowMs = 1_400))
        assertEquals(drawn.location, animator.puckAt(1_400)!!.location)
        assertEquals(c, animator.puckAt(1_800)!!.location)
    }

    @Test
    fun farFixJumpsThere() {
        val animator = PuckAnimator()
        animator.update(MapPuck(a), nowMs = 0)
        val far = LatLon(-18.1300, 178.4419) // about 1.3 km away
        assertEquals(0L, animator.update(MapPuck(far), nowMs = 1_000))
        assertEquals(far, animator.puckAt(1_000)!!.location)
    }

    @Test
    fun arrowTurnsTheShortWayRound() {
        assertNear(0.0, PuckAnimator.interpolateBearing(350.0, 10.0, 0.5))
        assertNear(355.0, PuckAnimator.interpolateBearing(10.0, 340.0, 0.5))
        assertNear(45.0, PuckAnimator.interpolateBearing(0.0, 90.0, 0.5))
        assertEquals(-1.0, PuckAnimator.interpolateBearing(90.0, -1.0, 0.5))

        val animator = PuckAnimator()
        animator.update(MapPuck(a, 350.0, 0.0), nowMs = 0)
        animator.update(MapPuck(b, 10.0, 0.0), nowMs = 1_000)
        val bearing = animator.puckAt(1_250)!!.bearing
        assertTrue(Geo.angleDifferenceDeg(bearing, 355.0) < 1e-6, "bearing $bearing")
    }

    @Test
    fun uTurnJumpsToTheNewBearing() {
        val animator = PuckAnimator()
        animator.update(MapPuck(a, 0.0, 0.0), nowMs = 0)
        animator.update(MapPuck(b, 180.0, 0.0), nowMs = 1_000)
        assertNear(180.0, animator.puckAt(1_100)!!.bearing)
        // The position still glides.
        assertTrue(animator.puckAt(1_100)!!.location != b)
    }

    @Test
    fun unknownBearingShowsTheDot() {
        val animator = PuckAnimator()
        animator.update(MapPuck(a, 90.0, 0.0), nowMs = 0)
        animator.update(MapPuck(b, -1.0, 0.0), nowMs = 1_000)
        assertEquals(-1.0, animator.puckAt(1_500)!!.bearing)
    }

    @Test
    fun samePuckAgainChangesNothing() {
        val animator = PuckAnimator()
        animator.update(MapPuck(a), nowMs = 0)
        animator.update(MapPuck(b), nowMs = 1_000)
        // Redrawing with the same puck neither restarts nor stretches the glide.
        assertEquals(600L, animator.update(MapPuck(b), nowMs = 1_400))
        assertEquals(b, animator.puckAt(2_000)!!.location)
        assertFalse(animator.isAnimating(2_000))
    }

    @Test
    fun nullHidesThePuckAndResetJumps() {
        val animator = PuckAnimator()
        animator.update(MapPuck(a), nowMs = 0)
        animator.update(null, nowMs = 100)
        assertNull(animator.puckAt(100))

        animator.update(MapPuck(a), nowMs = 200)
        animator.reset()
        assertNull(animator.puckAt(200))
        assertEquals(0L, animator.update(MapPuck(b), nowMs = 300))
    }

    @Test
    fun crossesTheAntimeridianTheShortWay() {
        val animator = PuckAnimator()
        val east = LatLon(-16.8, 179.9998)
        val west = LatLon(-16.8, -179.9998)
        animator.update(MapPuck(east), nowMs = 0)
        animator.update(MapPuck(west), nowMs = 1_000)
        val mid = animator.puckAt(1_500)!!.location
        assertTrue(abs(abs(mid.lon) - 180.0) < 1e-3, "lon ${mid.lon}")
    }
}

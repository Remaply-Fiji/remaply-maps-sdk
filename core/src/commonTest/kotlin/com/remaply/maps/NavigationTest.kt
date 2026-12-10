// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps

import com.remaply.maps.directions.Route
import com.remaply.maps.directions.RouteResponse
import com.remaply.maps.directions.TravelProfile
import com.remaply.maps.geo.Geo
import com.remaply.maps.geo.LatLon
import com.remaply.maps.navigation.LocationFix
import com.remaply.maps.navigation.RouteSimulator
import com.remaply.maps.navigation.RouteTracker
import com.remaply.maps.navigation.VoicePrompts
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val json = Json { ignoreUnknownKeys = true }
private fun suvaRoute(): Route = json.decodeFromString(RouteResponse.serializer(), Fixtures.SUVA_ROUTE_JSON).routes.single()

class RouteTest {
    @Test
    fun decodesTheApiContract() {
        val route = suvaRoute()
        assertEquals(3323.0, route.distanceM)
        assertEquals(8, route.legs.single().steps.size)
        assertEquals("Milverton Road", route.mainRoad)
        assertEquals(LatLon(-18.140893, 178.441453), route.points.first())
    }
}

class RouteTrackerTest {
    @Test
    fun atTheStartTheNextManeuverIsTheFirstTurn() {
        val route = suvaRoute()
        val tracker = RouteTracker(route, TravelProfile.CAR)
        val start = route.points.first()
        val progress = tracker.update(LocationFix(start.lat, start.lon, accuracyM = 5.0, timestampMs = 0))
        assertEquals(0, progress.stepIndex)
        // The depart step is 254 m long (from the API); the geometry agrees within a few metres.
        assertTrue(abs(progress.distanceToNextStepM - 254) < 15, "distance to next ${progress.distanceToNextStepM}")
        assertTrue(abs(progress.distanceRemainingM - route.distanceM) / route.distanceM < 0.05)
        assertTrue(abs(progress.durationRemainingS - route.durationS) < 1)
        assertFalse(progress.isOffRoute)
        assertFalse(progress.hasArrived)
    }

    @Test
    fun aSimulatedDriveFollowsEveryStepInOrderAndArrives() {
        val route = suvaRoute()
        val tracker = RouteTracker(route, TravelProfile.CAR)
        val simulator = RouteSimulator(route)
        val seen = mutableListOf<Int>()
        var arrived = false
        var lastRemaining = Double.MAX_VALUE
        var fixes = 0
        tracker.update(simulator.start())
        while (!simulator.isFinished && fixes < 2000) {
            val progress = tracker.update(simulator.next())
            fixes++
            assertFalse(progress.isOffRoute, "off route at fix $fixes")
            assertTrue(progress.distanceRemainingM <= lastRemaining + 0.01)
            lastRemaining = progress.distanceRemainingM
            if (seen.lastOrNull() != progress.stepIndex) seen += progress.stepIndex
            if (progress.hasArrived) arrived = true
        }
        assertTrue(arrived)
        assertEquals(seen.sorted(), seen, "steps went backwards: $seen")
        // Every turn is passed (the 3 m roundabout step may be skipped between two fixes).
        assertTrue(seen.containsAll(listOf(0, 1, 2, 3, 6)), "steps $seen")
        // About as long as the API says the drive takes.
        assertTrue(fixes in 400..600, "fixes $fixes")
    }

    @Test
    fun leavingTheRouteNeedsSeveralFixesAwayFromIt() {
        val route = suvaRoute()
        val tracker = RouteTracker(route, TravelProfile.CAR)
        val start = route.points.first()
        tracker.update(LocationFix(start.lat, start.lon, accuracyM = 5.0, timestampMs = 0))
        // ~330 m north of the start, away from every road of the route.
        val away = LocationFix(start.lat + 0.003, start.lon + 0.002, accuracyM = 5.0)
        assertFalse(tracker.update(away.copy(timestampMs = 1_000)).isOffRoute)
        assertFalse(tracker.update(away.copy(timestampMs = 2_000)).isOffRoute)
        assertTrue(tracker.update(away.copy(timestampMs = 3_000)).isOffRoute)
        // Back on the route.
        assertFalse(tracker.update(LocationFix(start.lat, start.lon, accuracyM = 5.0, timestampMs = 4_000)).isOffRoute)
    }

    @Test
    fun gpsJitterDoesNotMoveBackwards() {
        val route = suvaRoute()
        val tracker = RouteTracker(route, TravelProfile.CAR)
        val simulator = RouteSimulator(route)
        repeat(30) { tracker.update(simulator.next()) }
        val ahead = tracker.update(simulator.next())
        val back = route.points.let { tracker.path.pointAt(ahead.along - 8) }
        val jittered = tracker.update(LocationFix(back.lat, back.lon, accuracyM = 8.0, timestampMs = 999_000))
        assertEquals(ahead.along, jittered.along)
        assertTrue(Geo.distanceM(ahead.position, jittered.position) < 0.5)
    }

    /** 40 simulated fixes along the Suva route, one a second: the tracker and the last progress. */
    private fun driving(): Triple<RouteTracker, RouteSimulator, com.remaply.maps.navigation.RouteProgress> {
        val tracker = RouteTracker(suvaRoute(), TravelProfile.CAR)
        val simulator = RouteSimulator(suvaRoute())
        tracker.update(simulator.start())
        var last = tracker.update(simulator.next())
        repeat(39) { last = tracker.update(simulator.next()) }
        return Triple(tracker, simulator, last)
    }

    @Test
    fun aGpsJumpFarFromTheLastFixIsIgnored() {
        val (tracker, simulator, before) = driving()
        val good = tracker.lastGoodFix!!
        // 1 s later, 600 m away: no car does that.
        val jump = tracker.update(good.copy(lat = good.lat + 0.0055, timestampMs = good.timestampMs + 1_000))
        assertEquals(before, jump)
        assertEquals(good, tracker.lastGoodFix)
        // The next real fix carries on from where the user was.
        val next = tracker.update(simulator.next())
        assertTrue(next.along > before.along && next.along - before.along < 40, "along ${before.along} -> ${next.along}")
    }

    @Test
    fun aVeryInaccurateFixIsIgnored() {
        val (tracker, _, before) = driving()
        val good = tracker.lastGoodFix!!
        val rough = tracker.update(good.copy(lat = good.lat + 0.001, accuracyM = 350.0, timestampMs = good.timestampMs + 1_000))
        assertEquals(before, rough)
    }

    @Test
    fun anOlderFixArrivingLateIsIgnored() {
        val (tracker, _, before) = driving()
        val good = tracker.lastGoodFix!!
        val behind = tracker.path.pointAt(before.along - 60)
        val stale = tracker.update(LocationFix(behind.lat, behind.lon, accuracyM = 5.0, timestampMs = good.timestampMs - 5_000))
        assertEquals(before, stale)
    }

    @Test
    fun aRunOfFixesSomewhereElseIsFollowedInTheEnd() {
        val (tracker, _, before) = driving()
        val good = tracker.lastGoodFix!!
        var last = before
        // The GPS insists, fix after fix: after a few it is believed (and the route left).
        repeat(8) { i ->
            last = tracker.update(good.copy(lat = good.lat + 0.0055, timestampMs = good.timestampMs + 1_000L * (i + 1)))
        }
        assertTrue(Geo.distanceM(last.position, LatLon(good.lat + 0.0055, good.lon)) < 1)
        assertTrue(last.isOffRoute)
    }

    @Test
    fun whileOffTheRouteProgressStaysWhereTheUserLeftIt() {
        val (tracker, _, before) = driving()
        val good = tracker.lastGoodFix!!
        // ~150 m beside the road, away from every part of the route.
        repeat(4) { i ->
            val off = tracker.update(good.copy(lat = good.lat + 0.0014, lon = good.lon + 0.0008, timestampMs = good.timestampMs + 3_000L * (i + 1)))
            if (off.distanceFromRouteM > 60) {
                assertEquals(before.along, off.along)
                assertEquals(before.stepIndex, off.stepIndex)
            }
        }
    }

    @Test
    fun aMatchFurtherAlongTheRouteAfterAGpsGapNeedsSeveralFixes() {
        val (tracker, _, before) = driving()
        val good = tracker.lastGoodFix!!
        // A minute without GPS (a tunnel, a car park), then fixes 1.2 km further along the route.
        val target = before.along + 1_200
        val first = tracker.path.pointAt(target)
        val gapEnd = good.timestampMs + 60_000
        val one = tracker.update(LocationFix(first.lat, first.lon, accuracyM = 5.0, speedMps = 10.0, timestampMs = gapEnd))
        assertEquals(before.along, one.along, "one fix does not move progress 1.2 km")
        var last = one
        for (i in 1..2) {
            val p = tracker.path.pointAt(target + 10.0 * i)
            last = tracker.update(LocationFix(p.lat, p.lon, accuracyM = 5.0, speedMps = 10.0, timestampMs = gapEnd + 1_000L * i))
        }
        assertTrue(abs(last.along - (target + 20)) < 5, "along ${last.along}, want ${target + 20}")
        assertFalse(last.isOffRoute)
    }
}

class VoicePromptsTest {
    @Test
    fun eachTurnIsAnnouncedOnceAndLongStepsGetAnEarlyPrompt() {
        val route = suvaRoute()
        val tracker = RouteTracker(route, TravelProfile.CAR)
        val prompts = VoicePrompts(TravelProfile.CAR)
        val simulator = RouteSimulator(route)
        val first = tracker.update(simulator.start())
        val said = mutableListOf(prompts.departure(tracker.steps, first.distanceToNextStepM)!!)
        while (!simulator.isFinished) {
            val fix = simulator.next()
            val progress = tracker.update(fix)
            prompts.promptFor(progress, tracker.steps, { length(tracker, it) }, fix.speedMps)?.let { said += it }
        }
        assertTrue(said.first().startsWith("Drive west on Nacuva Street. Then, in"), said.first())
        assertEquals(1, said.count { it == "Turn right onto Rewa Street." }, said.toString())
        // Rewa Street is 588 m: an early prompt for the turn onto Milverton Road.
        assertTrue(said.any { it.startsWith("In 400 meters, turn right onto Milverton Road") }, said.toString())
        assertEquals(said.distinct(), said, "said twice: $said")
    }

    private fun length(tracker: RouteTracker, index: Int): Double {
        val starts = tracker.path.stepStart
        return (starts.getOrNull(index + 1) ?: tracker.path.length) - starts[index]
    }
}

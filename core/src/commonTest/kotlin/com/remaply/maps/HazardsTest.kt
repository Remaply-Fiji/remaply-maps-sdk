// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps

import com.remaply.maps.api.RemaplyApiException
import com.remaply.maps.api.RemaplyClient
import com.remaply.maps.directions.RemaplyDirections
import com.remaply.maps.directions.Route
import com.remaply.maps.directions.RouteResponse
import com.remaply.maps.directions.TravelProfile
import com.remaply.maps.directions.Waypoint
import com.remaply.maps.geo.LatLon
import com.remaply.maps.hazards.Hazard
import com.remaply.maps.hazards.HazardAlert
import com.remaply.maps.hazards.HazardMapController
import com.remaply.maps.hazards.HazardMapLoader
import com.remaply.maps.hazards.HazardSubtype
import com.remaply.maps.hazards.HazardType
import com.remaply.maps.hazards.HazardVote
import com.remaply.maps.hazards.HazardsAheadTracker
import com.remaply.maps.hazards.RemaplyHazards
import com.remaply.maps.hazards.RouteHazards
import com.remaply.maps.hazards.hazardErrorMessage
import com.remaply.maps.navigation.LocationFix
import com.remaply.maps.navigation.RemaplyNavigator
import com.remaply.maps.navigation.RoutePath
import com.remaply.maps.navigation.RouteSimulator
import com.remaply.maps.search.RemaplySearch
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val json = Json { ignoreUnknownKeys = true }
private val route: Route = json.decodeFromString(RouteResponse.serializer(), Fixtures.SUVA_ROUTE_JSON).routes.single()

private fun hazardJson(id: String, type: String, at: LatLon, subtype: String? = null, extra: String = "") =
    """{"id":"$id","type":"$type","subtype":${subtype?.let { "\"$it\"" } ?: "null"},"lat":${at.lat},"lng":${at.lon},
       "heading":null,"created_at":"2026-12-11T09:00:00Z","expires_at":"2026-12-12T09:00:00Z","source":"remaply",
       "confirmed":true,"confirm_count":2,"refute_count":0,"my_vote":null,"mine":false$extra}"""

private fun hazard(id: String, type: HazardType, at: LatLon) = Hazard(
    id = id, typeValue = type.value, lat = at.lat, lng = at.lon,
    createdAt = "2026-12-11T09:00:00Z", expiresAt = "2026-12-12T09:00:00Z",
)

private class Recorded(val method: HttpMethod, val path: String, val query: String, val headers: Map<String, String>, val body: String?)

/** The API as [answer] gives it, by method and path. Runs on Dispatchers.Main, like the controllers. */
@OptIn(ExperimentalCoroutinesApi::class)
private fun withHazards(
    answer: (HttpRequestData) -> Pair<HttpStatusCode, String>,
    test: suspend TestScope.(RemaplyClient, RemaplyHazards, MutableList<Recorded>) -> Unit,
) = runTest {
    val main = StandardTestDispatcher(testScheduler)
    Dispatchers.setMain(main)
    RemaplyConfig.explicitApiKey = "rmp_pk_test"
    val requests = mutableListOf<Recorded>()
    try {
        val http = HttpClient(MockEngine) {
            engine {
                dispatcher = main
                addHandler { request ->
                    requests += Recorded(
                        request.method,
                        request.url.encodedPath,
                        request.url.encodedQuery,
                        request.headers.entries().associate { it.key to it.value.first() },
                        (request.body as? TextContent)?.text,
                    )
                    val (status, body) = answer(request)
                    respond(body, status, headersOf("Content-Type", "application/json"))
                }
            }
        }
        val client = RemaplyClient(http)
        val hazards = RemaplyHazards(client).apply { deviceId = "test-device-1" }
        test(client, hazards, requests)
    } finally {
        Dispatchers.resetMain()
    }
}

class HazardsApiTest {
    private val suva = LatLon(-18.1416, 178.4419)

    @Test
    fun nearbyReadsHazardsAndSendsTheDevice() = withHazards({
        HttpStatusCode.OK to """{"hazards":[${hazardJson("h1", "hazard", suva, "pothole", ""","future_field":1""")},
            ${hazardJson("h2", "something_new", suva)}]}"""
    }) { _, hazards, requests ->
        val found = hazards.nearby(suva, radiusKm = 3.0)
        val request = requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/v1/hazards", request.path)
        assertTrue("device_id=test-device-1" in request.query, request.query)
        assertTrue("radius_km=3.0" in request.query, request.query)
        assertFalse("include_unconfirmed" in request.query)
        assertEquals("rmp_pk_test", request.headers["X-Api-Key"])
        assertNull(request.headers["X-Remaply-User-Token"])

        val pothole = found.first()
        assertEquals(HazardType.HAZARD, pothole.type)
        assertEquals(HazardSubtype.POTHOLE, pothole.subtype)
        assertEquals("Pothole", pothole.label)
        assertEquals(0.75, pothole.reliability)
        // A type this SDK version does not know still decodes.
        assertNull(found[1].type)
        assertEquals("Something new", found[1].label)
    }

    @Test
    fun theUserTokenIsAskedForEachRequestAndSentOnlyWithHazards() = withHazards({
        HttpStatusCode.OK to """{"hazards":[]}"""
    }) { client, hazards, requests ->
        var asked = 0
        hazards.userTokenProvider = com.remaply.maps.hazards.UserTokenProvider { asked++; "token-$asked" }
        hazards.nearby(suva)
        hazards.nearby(suva)
        assertEquals(listOf("token-1", "token-2"), requests.map { it.headers["X-Remaply-User-Token"] })

        // Other API requests never carry it.
        client.getText(client.url("/v1/styles/default.json"))
        assertNull(requests.last().headers["X-Remaply-User-Token"])

        hazards.userTokenProvider = com.remaply.maps.hazards.UserTokenProvider { null }
        hazards.nearby(suva)
        assertNull(requests.last().headers["X-Remaply-User-Token"])
    }

    @Test
    fun reportPostsTheHazard() = withHazards({
        HttpStatusCode.Created to hazardJson("new", "traffic", suva, "standstill", ""","mine":true""").replace(""""mine":false,""", "")
    }) { _, hazards, requests ->
        val made = hazards.report(HazardType.TRAFFIC, HazardSubtype.TRAFFIC_STANDSTILL, suva, headingDeg = 450.0)
        assertEquals("new", made.id)
        val request = requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/v1/hazards", request.path)
        val body = json.parseToJsonElement(request.body!!).jsonObject
        assertEquals("traffic", body["type"]!!.jsonPrimitive.content)
        assertEquals("standstill", body["subtype"]!!.jsonPrimitive.content)
        assertEquals(90.0, body["heading"]!!.jsonPrimitive.content.toDouble())
        assertEquals("test-device-1", body["device_id"]!!.jsonPrimitive.content)
        assertTrue(body.containsKey("platform"))
    }

    @Test
    fun reportChecksTheSubtypeBeforeSending() = withHazards({ HttpStatusCode.OK to "{}" }) { _, hazards, requests ->
        assertFailsWith<IllegalArgumentException> { hazards.report(HazardType.TRAFFIC, null, suva) }
        assertFailsWith<IllegalArgumentException> { hazards.report(HazardType.POLICE, HazardSubtype.POTHOLE, suva) }
        assertTrue(requests.isEmpty())
    }

    @Test
    fun voteReturnsTheNewCounts() = withHazards({
        HttpStatusCode.OK to """{"confirm_count":4,"refute_count":1,"my_vote":-1}"""
    }) { _, hazards, requests ->
        val result = hazards.vote("abc", HazardVote.NOT_THERE)
        assertEquals(4, result.confirmCount)
        assertEquals(HazardVote.NOT_THERE, result.myVote)
        assertEquals("/v1/hazards/abc/votes", requests.single().path)
        assertEquals(-1, json.parseToJsonElement(requests.single().body!!).jsonObject["vote"]!!.jsonPrimitive.int)

        val updated = hazard("abc", HazardType.POLICE, suva).withVote(result)
        assertEquals(HazardVote.NOT_THERE, updated.myVote)
        assertEquals(1, updated.refuteCount)
    }

    @Test
    fun errorsBecomeCopy() = withHazards({
        HttpStatusCode.TooManyRequests to """{"error":{"code":"too_many_reports","message":"x"}}"""
    }) { _, hazards, _ ->
        val error = assertFailsWith<RemaplyApiException> { hazards.report(HazardType.POLICE, null, suva) }
        assertEquals("too_many_reports", error.code)
        assertEquals("You've reported a lot recently. Try again a bit later.", hazardErrorMessage(error))
    }

    @Test
    fun deviceIdMustBeReasonable() = withHazards({ HttpStatusCode.OK to "{}" }) { _, hazards, _ ->
        assertFailsWith<IllegalArgumentException> { hazards.deviceId = "short" }
        hazards.deviceId = "  app-device-123  "
        assertEquals("app-device-123", hazards.deviceId)
    }
}

class HazardMapLoaderTest {
    private val center = LatLon(-18.14, 178.44)
    private var now = 0L
    private val fetches = mutableListOf<Double>()
    private var answer: List<Hazard>? = listOf(hazard("p", HazardType.POLICE, center), hazard("t", HazardType.TRAFFIC, center))
    private val loader = HazardMapLoader({ _, radius -> fetches += radius; answer }, { now })

    @Test
    fun nothingBelowZoom12() = runTest {
        assertNull(loader.refresh(center, 3.0, zoom = 11.9))
        assertTrue(fetches.isEmpty())
    }

    @Test
    fun fetchesOneAndAHalfTimesTheViewAndLeavesTrafficOut() = runTest {
        val found = loader.refresh(center, 4.0, zoom = 13.0)!!
        assertEquals(listOf(6.0), fetches)
        assertEquals(listOf("p"), found.map { it.id })
    }

    @Test
    fun movingInsideTheLastResultDoesNotFetchUntilItIsAMinuteOld() = runTest {
        loader.refresh(center, 2.0, 13.0)
        now = 30_000
        assertNull(loader.refresh(LatLon(center.lat + 0.005, center.lon), 2.0, 13.0))
        assertEquals(1, fetches.size)
        now = 60_000
        loader.refresh(center, 2.0, 13.0)
        assertEquals(2, fetches.size)
    }

    @Test
    fun aFailureKeepsWhatIsShownAndTriesAgain() = runTest {
        answer = null
        assertNull(loader.refresh(center, 2.0, 13.0))
        answer = emptyList()
        assertEquals(emptyList(), loader.refresh(center, 2.0, 13.0))
        assertEquals(2, fetches.size)
    }

    @Test
    fun radiusIsCapped() = runTest {
        loader.refresh(center, 40.0, 12.0)
        assertEquals(listOf(15.0), fetches)
    }
}

class HazardsAheadTest {
    private val path = RoutePath(route)
    private fun pointAt(along: Double, northM: Double = 0.0): LatLon =
        path.pointAt(along).let { LatLon(it.lat + northM / 111_000.0, it.lon) }

    @Test
    fun keepsHazardsOnTheRouteAheadNearestFirst() {
        val tracker = HazardsAheadTracker()
        val hazards = listOf(
            hazard("far-ahead", HazardType.POLICE, pointAt(2500.0)),
            hazard("near-ahead", HazardType.ACCIDENT, pointAt(1200.0)),
            hazard("other-road", HazardType.POLICE, pointAt(1500.0, northM = 300.0)),
            hazard("behind", HazardType.POLICE, pointAt(800.0)),
            hazard("just-passed", HazardType.POLICE, pointAt(950.0)),
        )
        val ahead = tracker.ahead(path, hazards, along = 1000.0)
        assertEquals(listOf("just-passed", "near-ahead", "far-ahead"), ahead.map { it.hazard.id })
        assertTrue(ahead[1].distanceM in 190.0..210.0, "${ahead[1].distanceM}")
    }

    @Test
    fun speedCamerasWarnAt200_100And50MetresOnceEach() {
        val tracker = HazardsAheadTracker()
        val camera = listOf(hazard("cam", HazardType.SPEED_CAMERA, pointAt(2000.0)))
        val said = mutableListOf<HazardAlert>()
        for (along in 1500..2100 step 10) said += tracker.alerts(tracker.ahead(path, camera, along.toDouble()))
        assertEquals(listOf(200.0, 100.0, 50.0), said.map { it.thresholdM })
        assertEquals("Speed camera in 200 metres", said.first().spokenText)
    }

    @Test
    fun otherHazardsWarnOnceAt500MetresAndTrafficNever() {
        val tracker = HazardsAheadTracker()
        val hazards = listOf(hazard("police", HazardType.POLICE, pointAt(2000.0)), hazard("jam", HazardType.TRAFFIC, pointAt(1900.0)))
        val said = mutableListOf<HazardAlert>()
        for (along in 1000..2000 step 20) said += tracker.alerts(tracker.ahead(path, hazards, along.toDouble()))
        assertEquals(listOf("police"), said.map { it.hazard.hazard.id })
        assertEquals("Police reported ahead", said.single().spokenText)
    }

    @Test
    fun aHazardThatComesBackWarnsAgain() {
        val tracker = HazardsAheadTracker()
        val police = listOf(hazard("police", HazardType.POLICE, pointAt(2000.0)))
        assertEquals(1, tracker.alerts(tracker.ahead(path, police, 1600.0)).size)
        assertEquals(0, tracker.alerts(tracker.ahead(path, police, 1700.0)).size)
        // Rerouted away: it leaves the list...
        tracker.alerts(emptyList())
        // ...and warns again when the new route passes it.
        assertEquals(1, tracker.alerts(tracker.ahead(path, police, 1700.0)).size)
    }

    @Test
    fun routeSummaryPicksTheMostImportantHazardOnTheLine() {
        val hazards = listOf(
            hazard("p", HazardType.POLICE, pointAt(1000.0)),
            hazard("c", HazardType.ROAD_CLOSURE, pointAt(2000.0)),
            hazard("x", HazardType.ACCIDENT, pointAt(1500.0, northM = 200.0)),
            hazard("cam", HazardType.SPEED_CAMERA, pointAt(500.0)),
        )
        assertEquals(listOf("c", "p"), RouteHazards.onRoute(route, hazards).map { it.id })
        assertEquals("Road closed reported on this route", RouteHazards.summary(route, hazards))
        assertNull(RouteHazards.summary(route, hazards.filter { it.id == "cam" }))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class NavigationHazardsTest {
    private val path = RoutePath(route)
    private val camera = path.pointAt(1500.0)

    private fun navigate(
        answer: (HttpRequestData) -> Pair<HttpStatusCode, String>,
        test: suspend TestScope.(RemaplyNavigator, MutableList<Recorded>, MutableList<String>) -> Unit,
    ) = withHazards(answer) { client, hazards, requests ->
        val navigator = RemaplyNavigator(RemaplyDirections(client), RemaplySearch(client), hazards)
        val said = mutableListOf<String>()
        navigator.speechListener = { said += it }
        navigator.start(route, listOf(Waypoint("Start", route.points.first()), Waypoint("End", route.points.last())), TravelProfile.CAR, simulate = false)
        try {
            test(navigator, requests, said)
        } finally {
            navigator.close()
        }
    }

    /** Drives the route with the simulator's fixes, one per second. */
    private suspend fun TestScope.drive(navigator: RemaplyNavigator, untilAlongM: Double) {
        val simulator = RouteSimulator(route)
        navigator.onLocation(simulator.start())
        advanceUntilIdle()
        while (!simulator.isFinished) {
            val fix = simulator.next()
            navigator.onLocation(fix)
            advanceUntilIdle()
            if (path.snap(fix.location, hint = null).along >= untilAlongM) break
        }
    }

    private val withCamera: (HttpRequestData) -> Pair<HttpStatusCode, String> = {
        HttpStatusCode.OK to """{"hazards":[${hazardJson("cam", "speed_camera", camera)}]}"""
    }

    @Test
    fun warnsAboutASpeedCameraOnTheRoute() = navigate(withCamera) { navigator, requests, said ->
        val alerts = mutableListOf<HazardAlert>()
        navigator.hazardListener = { alerts += it }
        drive(navigator, untilAlongM = 1480.0)
        assertTrue(requests.first().path == "/v1/hazards")
        assertEquals(listOf(200.0, 100.0, 50.0), alerts.map { it.thresholdM })
        assertTrue("Speed camera in 200 metres" in said, "$said")
        val state = navigator.state.value
        assertEquals("cam", state.hazardsAhead.first().hazard.id)
        assertEquals("cam", state.hazardAlert?.hazard?.hazard?.id)
    }

    @Test
    fun refetchesOnlyAfterDriving300Metres() = navigate(withCamera) { navigator, requests, _ ->
        drive(navigator, untilAlongM = 1000.0)
        val fetches = requests.count { it.path == "/v1/hazards" }
        // 1 km in about 2 minutes of simulated driving: a few fetches, never one per fix.
        assertTrue(fetches in 2..5, "fetches $fetches")
    }

    @Test
    fun mutedOrSilentHazardsAreNotSpokenButStillReported() = navigate(withCamera) { navigator, _, said ->
        navigator.speaksHazards = false
        val alerts = mutableListOf<HazardAlert>()
        navigator.hazardListener = { alerts += it }
        drive(navigator, untilAlongM = 1480.0)
        assertTrue(said.none { "Speed camera" in it })
        assertEquals(3, alerts.size)
    }

    @Test
    fun aKeyWithoutTheHazardsScopeStopsAskingQuietly() = navigate({
        HttpStatusCode.Forbidden to """{"error":{"code":"scope_not_allowed","message":"x"}}"""
    }) { navigator, requests, _ ->
        drive(navigator, untilAlongM = 1500.0)
        assertEquals(1, requests.count { it.path == "/v1/hazards" })
        assertNull(navigator.state.value.errorMessage)
        assertTrue(navigator.state.value.hazardsAhead.isEmpty())
    }

    @Test
    fun aFailedFetchKeepsTheHazardsAlreadyKnown() {
        var fail = false
        navigate({ if (fail) HttpStatusCode.BadGateway to "{}" else withCamera(it) }) { navigator, _, _ ->
            drive(navigator, untilAlongM = 600.0)
            assertEquals("cam", navigator.state.value.hazardsAhead.firstOrNull()?.hazard?.id)
            fail = true
            drive(navigator, untilAlongM = 1200.0)
            assertEquals("cam", navigator.state.value.hazardsAhead.firstOrNull()?.hazard?.id)
        }
    }

    @Test
    fun showsHazardsOffClearsThem() = navigate(withCamera) { navigator, _, _ ->
        drive(navigator, untilAlongM = 600.0)
        assertTrue(navigator.state.value.hazardsAhead.isNotEmpty())
        navigator.showsHazards = false
        assertTrue(navigator.state.value.hazardsAhead.isEmpty())
    }

    @Test
    fun aReportedHazardShowsAtOnce() = navigate({ HttpStatusCode.OK to """{"hazards":[]}""" }) { navigator, _, _ ->
        drive(navigator, untilAlongM = 300.0)
        navigator.updateHazard("mine", hazard("mine", HazardType.ACCIDENT, path.pointAt(900.0)))
        assertEquals("mine", navigator.state.value.hazardsAhead.single().hazard.id)
        navigator.updateHazard("mine", null)
        assertTrue(navigator.state.value.hazardsAhead.isEmpty())
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class HazardMapControllerTest {
    @Test
    fun debouncesCameraStopsAndShowsOwnReports() = withHazards({
        HttpStatusCode.OK to """{"hazards":[${hazardJson("a", "police", LatLon(-18.14, 178.44))}]}"""
    }) { _, hazards, requests ->
        var now = 0L
        val controller = HazardMapController(hazards) { now }
        controller.onCameraIdle(LatLon(-18.14, 178.44), zoom = 14.0, visibleRadiusKm = 1.0)
        controller.onCameraIdle(LatLon(-18.141, 178.44), zoom = 14.0, visibleRadiusKm = 1.0)
        advanceTimeBy(600)
        assertEquals(1, requests.size)
        assertEquals(listOf("a"), controller.state.value.hazards.map { it.id })
        assertTrue(controller.state.value.isVisible)

        controller.addOwn(hazard("b", HazardType.FLOODING, LatLon(-18.14, 178.44)))
        assertEquals(listOf("a", "b"), controller.state.value.hazards.map { it.id })

        controller.onCameraIdle(LatLon(-18.14, 178.44), zoom = 10.0, visibleRadiusKm = 30.0)
        assertFalse(controller.state.value.isVisible)
        controller.close()
    }

    @Test
    fun stopsAskingWhenTheKeyCannotUseHazards() = withHazards({
        HttpStatusCode.Forbidden to """{"error":{"code":"scope_not_allowed","message":"x"}}"""
    }) { _, hazards, requests ->
        var now = 0L
        val controller = HazardMapController(hazards) { now }
        controller.onCameraIdle(LatLon(-18.14, 178.44), 14.0, 1.0)
        advanceTimeBy(600)
        assertTrue(controller.state.value.isUnavailable)
        now = 120_000
        controller.onCameraIdle(LatLon(-18.0, 178.0), 14.0, 1.0)
        advanceTimeBy(600)
        assertEquals(1, requests.size)
        assertFalse(controller.state.value.isVisible)
        controller.close()
    }
}

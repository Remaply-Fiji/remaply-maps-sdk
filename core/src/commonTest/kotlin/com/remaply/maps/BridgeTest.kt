// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps

import com.remaply.maps.api.RemaplyApiException
import com.remaply.maps.bridge.RemaplyBridge
import com.remaply.maps.directions.Route
import com.remaply.maps.directions.TravelProfile
import com.remaply.maps.directions.Waypoint
import com.remaply.maps.geo.LatLon
import com.remaply.maps.map.MapPuck
import com.remaply.maps.map.MarkerVariant
import com.remaply.maps.navigation.NavigationState
import com.remaply.maps.navigation.NavigationStatus
import com.remaply.maps.search.Place
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(InternalRemaplyApi::class)
class BridgeTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun suvaRoute(): Route {
        val routes = json.parseToJsonElement(Fixtures.SUVA_ROUTE_JSON).jsonObject["routes"]!!.jsonArray
        return json.decodeFromJsonElement(Route.serializer(), routes[0])
    }

    @Test
    fun routesRoundTripInTheApiShape() {
        val route = suvaRoute()
        val text = RemaplyBridge.encodeRoutes(listOf(route))
        val first = json.parseToJsonElement(text).jsonArray[0].jsonObject
        // The API's own field names, as the web package and JS types expect.
        assertEquals("3323.0", first["distance_m"]!!.jsonPrimitive.content)
        assertEquals("LineString", first["geometry"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        val step = first["legs"]!!.jsonArray[0].jsonObject["steps"]!!.jsonArray[1].jsonObject
        assertEquals("Rewa Street", step["road_names"]!!.jsonArray[0].jsonPrimitive.content)

        val back = RemaplyBridge.decodeRoute(first.toString())
        assertEquals(route, back)
    }

    @Test
    fun placesKeepEveryFieldWithNulls() {
        val place = Place(id = "p1", name = "CWM Hospital", location = LatLon(-18.1351, 178.4351), category = "hospital")
        val obj = json.parseToJsonElement(RemaplyBridge.encodePlaces(listOf(place))).jsonArray[0].jsonObject
        assertEquals("CWM Hospital", obj["name"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, obj["distance_m"])
        assertEquals(JsonArray(emptyList()), obj["categories"])
        assertEquals(-18.1351, obj["location"]!!.jsonObject["lat"]!!.jsonPrimitive.content.toDouble())
    }

    @Test
    fun markersAndMapRoutesFromJs() {
        val markers = RemaplyBridge.decodeMarkers(
            """[{"id":"a","location":{"lat":-18.1,"lon":178.4},"title":"A","active":true},
               {"id":"b","location":{"lat":-18.2,"lon":178.5},"variant":"stop","extra":1}]""",
        )
        assertEquals(2, markers.size)
        assertEquals("A", markers[0].label)
        assertTrue(markers[0].active)
        assertEquals(MarkerVariant.PIN, markers[0].variant)
        assertEquals(MarkerVariant.STOP, markers[1].variant)

        val routes = RemaplyBridge.decodeMapRoutes("""[{"id":"r","points":[{"lat":1,"lon":2},{"lat":3,"lon":4}]}]""")
        assertEquals(1, routes.size)
        assertTrue(routes[0].active)
        assertEquals(LatLon(3.0, 4.0), routes[0].points[1])
    }

    @Test
    fun invalidOrEmptyInputDrawsNothing() {
        assertEquals(emptyList(), RemaplyBridge.decodeMarkers(null))
        assertEquals(emptyList(), RemaplyBridge.decodeMarkers(""))
        assertEquals(emptyList(), RemaplyBridge.decodeMarkers("not json"))
        assertEquals(emptyList(), RemaplyBridge.decodeMapRoutes("""{"id":"x"}"""))
    }

    @Test
    fun waypointsAndProfiles() {
        val waypoints = RemaplyBridge.decodeWaypoints("""[{"label":"Start","location":{"lat":1,"lon":2}},{"label":"End","location":{"lat":3,"lon":4}}]""")
        assertEquals(listOf(Waypoint("Start", LatLon(1.0, 2.0)), Waypoint("End", LatLon(3.0, 4.0))), waypoints)
        assertEquals(TravelProfile.FOOT, RemaplyBridge.travelProfile("foot"))
        assertEquals(TravelProfile.TRUCK, RemaplyBridge.travelProfile("truck"))
        assertEquals(TravelProfile.CAR, RemaplyBridge.travelProfile("boat"))
        assertEquals(TravelProfile.CAR, RemaplyBridge.travelProfile(null))
    }

    @Test
    fun directionOptions() {
        assertEquals(listOf(TravelProfile.CAR, TravelProfile.MOTORCYCLE, TravelProfile.FOOT, TravelProfile.BICYCLE), TravelProfile.options)
        assertEquals(listOf("Drive", "Motorcycle", "Walk", "Cycle"), TravelProfile.options.map { it.label })
        assertEquals(TravelProfile.CAR, TravelProfile.DEFAULT)
        assertTrue(TravelProfile.DEFAULT.isOption)
        assertFalse(TravelProfile.TRUCK.isOption)
        assertEquals(TravelProfile.BICYCLE, TravelProfile.fromWire("bicycle"))
        assertNull(TravelProfile.fromWire("boat"))
        // What the React Native and web TRAVEL_PROFILES lists must match.
        assertEquals(
            """[{"profile":"car","label":"Drive"},{"profile":"motorcycle","label":"Motorcycle"},""" +
                """{"profile":"foot","label":"Walk"},{"profile":"bicycle","label":"Cycle"}]""",
            RemaplyBridge.travelProfiles(),
        )
    }

    @Test
    fun navigationStateForProgressEvents() {
        val route = suvaRoute()
        val steps = route.legs[0].steps
        val state = NavigationState(
            status = NavigationStatus.REROUTING,
            route = route,
            profile = TravelProfile.MOTORCYCLE,
            destinations = listOf(Waypoint("Lagilagi", LatLon(-18.124675, 178.450752))),
            currentStep = steps[0],
            nextStep = steps[1],
            thenStep = steps[2],
            distanceToNextStepM = 120.0,
            distanceRemainingM = 3000.0,
            durationRemainingS = 400.0,
            speedKmh = -1.0,
            puck = MapPuck(LatLon(-18.14, 178.44), 270.0, 5.0),
        )
        val obj: JsonObject = json.parseToJsonElement(RemaplyBridge.encodeNavigationState(state)).jsonObject
        assertEquals("rerouting", obj["status"]!!.jsonPrimitive.content)
        assertEquals("motorcycle", obj["profile"]!!.jsonPrimitive.content)
        assertEquals("Rewa Street", obj["banner_title"]!!.jsonPrimitive.content)
        assertEquals("turn_right", obj["next_step"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, obj["speed_kmh"])
        assertEquals(270.0, obj["bearing"]!!.jsonPrimitive.content.toDouble())
        assertEquals("Lagilagi", obj["destinations"]!!.jsonArray[0].jsonObject["label"]!!.jsonPrimitive.content)

        val idle = json.parseToJsonElement(RemaplyBridge.encodeNavigationState(NavigationState())).jsonObject
        assertEquals("idle", idle["status"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, idle["location"])
        assertEquals(JsonNull, idle["next_step"])
    }

    @Test
    fun errorsBecomeCodesAndCopy() {
        val error = RemaplyApiException(404, "route_not_found", "No route")
        assertEquals("route_not_found", RemaplyBridge.errorCode(error))
        assertEquals("No route connects these places for this way of travelling.", RemaplyBridge.directionsErrorMessage(error))
        assertNull(RemaplyBridge.errorCode(IllegalStateException("x")))
        assertEquals("Search failed. Please try again.", RemaplyBridge.searchErrorMessage(IllegalStateException("socket closed")))
    }
}

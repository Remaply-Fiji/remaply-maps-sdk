// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps

import com.remaply.maps.RemaplyConfig
import com.remaply.maps.directions.Maneuver
import com.remaply.maps.geo.Geo
import com.remaply.maps.geo.LatLon
import com.remaply.maps.map.AreaOutlineLayers
import com.remaply.maps.map.MapBounds
import com.remaply.maps.map.MapGeometry
import com.remaply.maps.map.MapSettings
import com.remaply.maps.map.NavigationCamera
import com.remaply.maps.map.MapStyleException
import com.remaply.maps.map.MapStyleLoader
import com.remaply.maps.map.TileJson
import com.remaply.maps.api.RemaplyClient
import com.remaply.maps.search.Address
import com.remaply.maps.search.Place
import com.remaply.maps.util.Format
import io.ktor.client.HttpClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FormatTest {
    @Test
    fun durationRoundsToMinutesAndAddsHours() {
        assertEquals("1 min", Format.duration(20.0))
        assertEquals("2 min", Format.duration(90.0))
        assertEquals("1 h", Format.duration(3600.0))
        assertEquals("1 h 2 min", Format.duration(3720.0))
    }

    @Test
    fun distanceAsTheWebApp() {
        assertEquals("850 m", Format.distance(850.0))
        assertEquals("1.2 km", Format.distance(1234.0))
        assertEquals("2 km", Format.distance(2000.0))
    }

    @Test
    fun maneuverDistanceRoundsForDrivers() {
        assertEquals("80 m", Format.maneuverDistance(83.0))
        assertEquals("450 m", Format.maneuverDistance(437.0))
        assertEquals("1 km", Format.maneuverDistance(990.0))
        assertEquals("1.2 km", Format.maneuverDistance(1234.0))
        assertEquals("12 km", Format.maneuverDistance(12_345.0))
    }

    @Test
    fun spokenDistance() {
        assertEquals("400 meters", Format.spokenDistance(398.0))
        assertEquals("10 meters", Format.spokenDistance(2.0))
        assertEquals("1.5 kilometers", Format.spokenDistance(1500.0))
        assertEquals("1 kilometer", Format.spokenDistance(990.0))
    }

    @Test
    fun coordinatesWithFixedDecimals() {
        assertEquals("-18.14160, 178.44190", Format.coordinates(-18.1416, 178.4419))
        assertEquals("0.00000, -0.50000", Format.coordinates(0.0, -0.5))
    }

    @Test
    fun placeAddressAndCategory() {
        val place = Place(
            id = "1", name = "x", category = "fast_food", location = LatLon(0.0, 0.0),
            address = Address(roadName = "Victoria Parade", buildingNumber = "12", province = "Central", country = "Fiji"),
        )
        assertEquals("12 Victoria Parade, Central, Fiji", place.formattedAddress)
        assertEquals("Fast food", place.formattedCategory)
    }

    @Test
    fun maneuverFromStepType() {
        assertEquals(Maneuver.RIGHT, Maneuver.of("turn_right"))
        assertEquals(Maneuver.ROUNDABOUT, Maneuver.of("roundabout_exit"))
        assertEquals(Maneuver.OTHER, Maneuver.of("something_new"))
    }
}

class GeoTest {
    @Test
    fun distanceAndBearing() {
        val a = LatLon(-18.0, 178.0)
        val b = LatLon(-18.0, 178.01)
        assertTrue(Geo.distanceM(a, b) in 1050.0..1060.0)
        assertTrue(Geo.bearingDeg(a, b) in 89.0..91.0)
    }

    @Test
    fun projectionOnASegment() {
        val a = LatLon(-18.0, 178.0)
        val b = LatLon(-18.0, 178.01)
        val p = LatLon(-18.001, 178.005)
        val projection = Geo.projectOnSegment(p, a, b)
        assertTrue(projection.fraction in 0.49..0.51)
        assertTrue(projection.distanceM in 105.0..117.0)
    }

    @Test
    fun distanceAcrossTheAntimeridian() {
        assertTrue(Geo.distanceM(LatLon(-16.8, 179.999), LatLon(-16.8, -179.999)) < 300)
    }
}

class MapGeometryTest {
    @Test
    fun unwrapsAcrossTheAntimeridian() {
        val line = listOf(LatLon(-16.8, 179.9), LatLon(-16.8, -179.9), LatLon(-16.7, -179.8))
        assertEquals(listOf(179.9, 180.1, 180.2), MapGeometry.unwrapLongitudes(line).map { (it.lon * 10).toLong() / 10.0 })
    }

    @Test
    fun boundsStayNarrowAcrossTheAntimeridian() {
        val bounds = MapGeometry.boundsOf(listOf(listOf(LatLon(-16.8, 179.9), LatLon(-16.7, -179.9))))!!
        assertEquals(179.9, bounds.west)
        assertTrue(bounds.east in 180.09..180.11)
    }

    @Test
    fun boundsOfNothingIsNull() {
        assertNull(MapGeometry.boundsOf(emptyList()))
        assertEquals(MapBounds(1.0, 2.0, 1.0, 2.0), MapGeometry.boundsOf(listOf(listOf(LatLon(2.0, 1.0)))))
    }
}

class MapStyleTest {
    private val repository = MapStyleLoader(RemaplyClient(HttpClient()))
    private val tileJson = TileJson(
        tiles = listOf("https://other.host/v1/tiles/remaply/{z}/{x}/{y}.mvt?v=remaply_1"),
        minzoom = 0,
        maxzoom = 15,
        bounds = listOf(-180.0, -85.0, 180.0, 85.0),
        attribution = "© Remaply",
    )

    @Test
    fun pointsTheSourceAndSpriteAtTheApiAndFixesGlyphs() {
        RemaplyConfig.remaplyApiBaseUrl = "https://api.example.com"
        val style = """
            {"version":8,"glyphs":"mapbox://fonts/remaply/{fontstack}/{range}.pbf",
             "sprite":"https://elsewhere.test/v1/sprites/remaply",
             "sources":{"remaply":{"type":"vector","url":"https://api.remaply.com/v1/tiles/remaply.json"}},
             "layers":[]}
        """.trimIndent()
        val prepared = Json.parseToJsonElement(repository.prepareStyle(style, tileJson, "remaply")).jsonObject
        val source = prepared["sources"]!!.jsonObject[MapSettings.SOURCE]!!.jsonObject
        assertEquals(
            "https://api.example.com/v1/tiles/remaply/{z}/{x}/{y}.mvt?v=remaply_1",
            source["tiles"]!!.jsonArray.single().jsonPrimitive.content,
        )
        assertNull(source["url"])
        assertEquals("https://api.example.com/v1/sprites/remaply", prepared["sprite"]!!.jsonPrimitive.content)
        assertEquals(MapSettings.FALLBACK_GLYPHS, prepared["glyphs"]!!.jsonPrimitive.content)
    }

    @Test
    fun addsAHiddenNavigationCopyOfTheBuildingNumbersOneZoomEarlier() {
        // The address-numbers layer of Remaply's default style.
        val style = """
            {"version":8,"sources":{"remaply":{"type":"vector"}},"layers":[
             {"id":"roads","type":"line","source":"remaply","source-layer":"roads"},
             {"id":"address-numbers","type":"symbol","source":"remaply","source-layer":"addresses",
              "filter":["all",["has","number"],[">=",["zoom"],["coalesce",["get","min_zoom"],0]]],
              "layout":{"text-field":["get","number"]}},
             {"id":"pois","type":"symbol","source":"remaply","source-layer":"pois"}]}
        """.trimIndent()
        val layers = Json.parseToJsonElement(repository.prepareStyle(style, tileJson, "remaply", buildingMinZoom = null, addressNumberMinZoom = null)).jsonObject["layers"]!!.jsonArray
        assertEquals(
            listOf("roads") + AreaOutlineLayers.ids + listOf("address-numbers", "address-numbers" + MapSettings.NAVIGATION_LAYER_SUFFIX, "pois"),
            layers.map { it.jsonObject["id"]!!.jsonPrimitive.content },
        )
        val copy = layers[4].jsonObject
        assertEquals("none", copy["layout"]!!.jsonObject["visibility"]!!.jsonPrimitive.content)
        assertEquals("[\"get\",\"number\"]", copy["layout"]!!.jsonObject["text-field"].toString())
        assertEquals(
            """["all",["has","number"],[">=",["zoom"],["coalesce",["-",["to-number",["get","min_zoom"],1],1],0]]]""",
            copy["filter"].toString(),
        )
        // The original is unchanged.
        assertNull(layers[3].jsonObject["layout"]!!.jsonObject["visibility"])
    }

    @Test
    fun addsAHiddenNavigationCopyOfTheBuildingsOneZoomEarlier() {
        val style = """
            {"version":8,"sources":{"remaply":{"type":"vector"},"other":{"type":"vector"}},"layers":[
             {"id":"buildings","type":"fill","source":"remaply","source-layer":"buildings",
              "filter":[">=",["zoom"],["coalesce",["get","min_zoom"],0]]},
             {"id":"other-buildings","type":"fill","source":"other","source-layer":"buildings"}]}
        """.trimIndent()
        val layers = Json.parseToJsonElement(
            repository.prepareStyle(style, tileJson, "remaply", buildingMinZoom = null, addressNumberMinZoom = null, navigationBuildings3D = false),
        ).jsonObject["layers"]!!.jsonArray
        assertEquals(
            listOf("buildings", "buildings" + MapSettings.NAVIGATION_LAYER_SUFFIX, "other-buildings") + AreaOutlineLayers.ids,
            layers.map { it.jsonObject["id"]!!.jsonPrimitive.content },
        )
        val copy = layers[1].jsonObject
        assertEquals("none", copy["layout"]!!.jsonObject["visibility"]!!.jsonPrimitive.content)
        assertEquals(
            """[">=",["zoom"],["coalesce",["-",["to-number",["get","min_zoom"],1],1],0]]""",
            copy["filter"].toString(),
        )
    }

    // Remaply's default style: flat buildings under the roads, labels on top.
    private val styleWithFlatBuildings = """
        {"version":8,"sources":{"remaply":{"type":"vector"}},"layers":[
         {"id":"water","type":"fill","source":"remaply","source-layer":"water"},
         {"id":"buildings","type":"fill","source":"remaply","source-layer":"buildings",
          "paint":{"fill-color":"#dcdfeb","fill-outline-color":"#9fa0a3"},
          "filter":[">=",["zoom"],["coalesce",["get","min_zoom"],0]]},
         {"id":"road","type":"line","source":"remaply","source-layer":"roads"},
         {"id":"road-labels","type":"symbol","source":"remaply","source-layer":"roads"},
         {"id":"pois","type":"symbol","source":"remaply","source-layer":"pois"}]}
    """.trimIndent()

    @Test
    fun navigationCopyOfTheBuildingsIs3DAboveTheRoadsAndUnderTheLabels() {
        val layers = Json.parseToJsonElement(
            repository.prepareStyle(styleWithFlatBuildings, tileJson, "remaply", buildingMinZoom = null, addressNumberMinZoom = null),
        ).jsonObject["layers"]!!.jsonArray
        val suffix = MapSettings.NAVIGATION_LAYER_SUFFIX
        assertEquals(
            listOf("water", "buildings", "road", "buildings$suffix") + AreaOutlineLayers.ids + listOf("road-labels", "pois"),
            layers.map { it.jsonObject["id"]!!.jsonPrimitive.content },
        )
        val copy = layers[3].jsonObject
        assertEquals("fill-extrusion", copy["type"]!!.jsonPrimitive.content)
        assertEquals("buildings", copy["source-layer"]!!.jsonPrimitive.content)
        assertEquals("""{"visibility":"none"}""", copy["layout"].toString())
        assertEquals(
            """[">=",["zoom"],["coalesce",["-",["to-number",["get","min_zoom"],1],1],0]]""",
            copy["filter"].toString(),
        )
        val paint = copy["paint"]!!.jsonObject
        assertEquals(setOf("fill-extrusion-color", "fill-extrusion-height", "fill-extrusion-base", "fill-extrusion-opacity"), paint.keys)
        // The flat layer's colour, so the 3D buildings match the style.
        assertEquals("#dcdfeb", paint["fill-extrusion-color"]!!.jsonPrimitive.content)
        assertEquals(MapSettings.BUILDING_3D_OPACITY, paint["fill-extrusion-opacity"]!!.jsonPrimitive.content.toDouble())
        assertEquals("""["*",["to-number",["get","min_floors"],0],3.0]""", paint["fill-extrusion-base"].toString())
        assertEquals(
            """["max",["case",[">",["to-number",["get","height_m"],0],0],["to-number",["get","height_m"],0],""" +
                """[">",["to-number",["get","num_floors"],0],0],["*",["to-number",["get","num_floors"],0],3.0],6.0],""" +
                """["+",["*",["to-number",["get","min_floors"],0],3.0],3.0]]""",
            paint["fill-extrusion-height"].toString(),
        )
        // The flat layer is unchanged: the map shows it, navigation mode swaps in the 3D copy.
        assertEquals("fill", layers[1].jsonObject["type"]!!.jsonPrimitive.content)
        assertNull(layers[1].jsonObject["layout"])
        assertEquals(
            mapOf("buildings" to false, "buildings$suffix" to true),
            NavigationCamera.visibleLayers(layers.map { it.jsonObject["id"]!!.jsonPrimitive.content }, navigating = true),
        )
    }

    @Test
    fun buildings3DWithoutLabelLayersGoOnTopAndWithoutAColourTakeTheDefault() {
        val style = """
            {"version":8,"sources":{"remaply":{"type":"vector"}},"layers":[
             {"id":"buildings","type":"fill","source":"remaply","source-layer":"buildings"},
             {"id":"road","type":"line","source":"remaply","source-layer":"roads"}]}
        """.trimIndent()
        val layers = Json.parseToJsonElement(repository.prepareStyle(style, tileJson, "remaply")).jsonObject["layers"]!!.jsonArray
        assertEquals(
            listOf("buildings", "road", "buildings" + MapSettings.NAVIGATION_LAYER_SUFFIX) + AreaOutlineLayers.ids,
            layers.map { it.jsonObject["id"]!!.jsonPrimitive.content },
        )
        assertEquals(
            MapSettings.BUILDING_3D_COLOR,
            layers[2].jsonObject["paint"]!!.jsonObject["fill-extrusion-color"]!!.jsonPrimitive.content,
        )
    }

    @Test
    fun addsTheAreaOutlineUnderTheLabelsShowingNoArea() {
        val layers = Json.parseToJsonElement(repository.prepareStyle(styleWithFlatBuildings, tileJson, "remaply"))
            .jsonObject["layers"]!!.jsonArray.map { it.jsonObject }
        val outline = layers.filter { it["source-layer"]?.jsonPrimitive?.content == "area_outlines" }
        assertEquals(listOf("fill", "line"), outline.map { it["type"]!!.jsonPrimitive.content })
        assertTrue(outline.all { it["source"]!!.jsonPrimitive.content == MapSettings.SOURCE })
        assertTrue(outline.all { it["filter"].toString() == """["==",["get","id"],""]""" })
        assertEquals("[2,1.5]", outline[1]["paint"]!!.jsonObject["line-dasharray"].toString())
        assertEquals("symbol", layers[layers.indexOf(outline[1]) + 1]["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun buildings3DCanBeTurnedOff() {
        val layers = Json.parseToJsonElement(
            repository.prepareStyle(styleWithFlatBuildings, tileJson, "remaply", navigationBuildings3D = false),
        ).jsonObject["layers"]!!.jsonArray
        val copy = layers.single { it.jsonObject["id"]!!.jsonPrimitive.content == "buildings" + MapSettings.NAVIGATION_LAYER_SUFFIX }.jsonObject
        assertEquals("fill", copy["type"]!!.jsonPrimitive.content)
        assertEquals(2, layers.indexOf(copy))
        // The setting is on unless an app turns it off.
        assertTrue(RemaplyConfig.navigationBuildings3D)
    }

    @Test
    fun showsBuildingsAndNumbersFromTheDefaultZoomWhenTheMapOpens() {
        val style = """
            {"version":8,"sources":{"remaply":{"type":"vector"}},"layers":[
             {"id":"buildings","type":"fill","source":"remaply","source-layer":"buildings","minzoom":17,
              "filter":[">=",["zoom"],["coalesce",["get","min_zoom"],0]]},
             {"id":"address-numbers","type":"symbol","source":"remaply","source-layer":"addresses",
              "filter":["all",["has","number"],[">=",["zoom"],["coalesce",["get","min_zoom"],0]]]},
             {"id":"roads","type":"line","source":"remaply","source-layer":"roads",
              "filter":[">=",["zoom"],["coalesce",["get","min_zoom"],0]]}]}
        """.trimIndent()
        val layers = Json.parseToJsonElement(repository.prepareStyle(style, tileJson, "remaply")).jsonObject["layers"]!!
            .jsonArray.associateBy { it.jsonObject["id"]!!.jsonPrimitive.content }
        assertEquals(15.0, MapSettings.initialCamera.zoom)
        val buildings = layers.getValue("buildings").jsonObject
        assertEquals(
            """[">=",["zoom"],["coalesce",["min",["number",["get","min_zoom"],15.0],15.0],0]]""",
            buildings["filter"].toString(),
        )
        assertEquals(15.0, buildings["minzoom"]!!.jsonPrimitive.content.toDouble())
        assertEquals(
            """["all",["has","number"],[">=",["zoom"],["coalesce",["min",["number",["get","min_zoom"],15.0],15.0],0]]]""",
            layers.getValue("address-numbers").jsonObject["filter"].toString(),
        )
        // Other layers keep their zooms.
        assertEquals(
            """[">=",["zoom"],["coalesce",["get","min_zoom"],0]]""",
            layers.getValue("roads").jsonObject["filter"].toString(),
        )
        // The navigation copies are made from the new zooms.
        assertTrue("buildings" + MapSettings.NAVIGATION_LAYER_SUFFIX in layers)
    }

    @Test
    fun navigationCameraStaysAtBuildingZoomInTown() {
        assertEquals(17.0, NavigationCamera.zoom(null))
        assertEquals(17.0, NavigationCamera.zoom(-1.0))
        assertEquals(17.0, NavigationCamera.zoom(59.0 / 3.6))
        assertEquals(16.0, NavigationCamera.zoom(60.0 / 3.6))
        assertEquals(15.5, NavigationCamera.zoom(100.0 / 3.6))
    }

    @Test
    fun navigationLabelsSwapTheCopiesAndTheirOriginals() {
        val suffix = MapSettings.NAVIGATION_LAYER_SUFFIX
        val ids = listOf("roads", "buildings", "buildings$suffix", "address-numbers", "address-numbers$suffix", "pois")
        assertEquals(
            mapOf("buildings" to false, "buildings$suffix" to true, "address-numbers" to false, "address-numbers$suffix" to true),
            NavigationCamera.visibleLayers(ids, navigating = true),
        )
        assertEquals(
            mapOf("buildings" to true, "buildings$suffix" to false, "address-numbers" to true, "address-numbers$suffix" to false),
            NavigationCamera.visibleLayers(ids, navigating = false),
        )
    }

    @Test
    fun rejectsAStyleWithoutTheSource() {
        assertFailsWith<MapStyleException> {
            repository.prepareStyle("""{"version":8,"sources":{},"layers":[]}""", tileJson, "remaply")
        }
    }
}

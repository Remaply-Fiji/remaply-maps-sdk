// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps

import com.remaply.maps.api.RemaplyApiException
import com.remaply.maps.api.RemaplyClient
import com.remaply.maps.bridge.RemaplyBridge
import com.remaply.maps.geo.LatLon
import com.remaply.maps.map.MapBounds
import com.remaply.maps.search.Place
import com.remaply.maps.search.RemaplySearch
import com.remaply.maps.search.SearchController
import com.remaply.maps.search.SearchFilter
import com.remaply.maps.search.SearchMode
import com.remaply.maps.search.Suggestion
import com.remaply.maps.search.SuggestionPart
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SUGGESTIONS = """{"suggestions":[
    {"type":"query","text":"Pharmacy in Labasa","highlight":[[0,8],[9,11],[12,15]],"category":"pharmacy","area":"labasa-id","place":null},
    {"type":"query","text":"Pharmacy","highlight":[[0,8]],"category":"pharmacy","place":null},
    {"type":"place","text":"My Pharmacy","highlight":[],"category":null,"area":null,
     "place":{"id":"p1","name":"My Pharmacy","type":"poi","location":{"lat":-16.43,"lon":179.36}}}]}"""
private const val PLACES = """{"results":[{"id":"1","name":"Labasa Pharmacy","location":{"lat":-16.43,"lon":179.36}}]}"""

// Taveuni, as the API sends it: split at 180° into two parts.
private const val TAVEUNI = """{"type":"Feature","id":"taveuni","properties":{"name":"Taveuni","type":"island"},
    "geometry":{"type":"MultiPolygon","coordinates":[
      [[[179.8,-17.0],[180.0,-17.0],[180.0,-16.7],[179.8,-17.0]]],
      [[[-180.0,-17.0],[-179.7,-16.8],[-180.0,-16.7],[-180.0,-17.0]]]]}}"""

/** The API as [answer] gives it, by path; requests are recorded as path and query. */
@OptIn(ExperimentalCoroutinesApi::class)
private fun withSearch(answer: (String) -> Pair<Int, String>, test: suspend TestScope.(RemaplySearch, List<String>) -> Unit) = runTest {
    val main = StandardTestDispatcher(testScheduler)
    Dispatchers.setMain(main)
    RemaplyConfig.explicitApiKey = "rmp_pk_test"
    val requests = mutableListOf<String>()
    try {
        val http = HttpClient(MockEngine) {
            engine {
                dispatcher = main
                addHandler { request ->
                    requests += request.url.encodedPathAndQuery
                    val (status, body) = answer(request.url.encodedPath)
                    respond(body, HttpStatusCode.fromValue(status), headersOf("Content-Type", "application/json"))
                }
            }
        }
        test(RemaplySearch(RemaplyClient(http)), requests)
    } finally {
        Dispatchers.resetMain()
    }
}

private fun error(code: String) = """{"error":{"code":"$code","message":"x"}}"""

class SearchApiTest {
    @Test
    fun autocompleteReadsCategoriesAreasAndPlaces() = withSearch({ 200 to SUGGESTIONS }) { search, requests ->
        val found = search.autocomplete(" pharmacy in lab ", LatLon(-18.5, 178.5))
        assertEquals(listOf("/v1/autocomplete?q=pharmacy+in+lab&lat=-18.5&lon=178.5&limit=6"), requests)
        assertEquals(listOf("labasa-id", null, null), found.map { it.area })
        assertEquals("My Pharmacy", found[2].place?.name)
        assertEquals(
            listOf(
                SuggestionPart("Pharmacy", true), SuggestionPart(" ", false), SuggestionPart("in", true),
                SuggestionPart(" ", false), SuggestionPart("Lab", true), SuggestionPart("asa", false),
            ),
            found[0].parts,
        )
    }

    @Test
    fun badHighlightRangesAreIgnored() {
        val suggestion = Suggestion("place", "Suva", highlight = listOf(listOf(0, 2), listOf(1, 3), listOf(3, 9), listOf(2)))
        assertEquals(listOf(SuggestionPart("Su", true), SuggestionPart("va", false)), suggestion.parts)
    }

    @Test
    fun searchSendsOnlyTheFiltersThatAreSet() = withSearch({ 200 to PLACES }) { search, requests ->
        search.search("inn", null)
        search.search("inn", LatLon(1.5, 2.5), SearchFilter(area = "a-1", categories = listOf("hotel", "resort"), radiusM = 500, country = "FJ"), 5)
        assertEquals(
            listOf(
                "/v1/search?q=inn&limit=10",
                "/v1/search?q=inn&lat=1.5&lon=2.5&radius_m=500&country=FJ&category=hotel&category=resort&area=a-1&limit=5",
            ),
            requests,
        )
    }

    @Test
    fun nearbyInAnAreaNeedsNoPoint() = withSearch({ 200 to PLACES }) { search, requests ->
        assertEquals("Labasa Pharmacy", search.nearbyInArea("labasa-id", listOf("pharmacy")).single().name)
        assertEquals(listOf("/v1/reverse?area=labasa-id&category=pharmacy&limit=20"), requests)
    }

    @Test
    fun categoriesWithTheirOtherNames() = withSearch({
        200 to """{"categories":[{"code":"fueling_station","name":"Fueling station","poi_count":53}],"aliases":[{"name":"fuel","categories":["fueling_station"]}]}"""
    }) { search, _ ->
        val found = search.categories()
        assertEquals(53, found.categories.single().poiCount)
        assertEquals(listOf("fueling_station"), found.aliases.single().categories)
    }

    @Test
    fun anOutlineAcrossTheAntimeridianIsInOnePiece() = withSearch({ 200 to TAVEUNI }) { search, requests ->
        val outline = search.areaOutline("taveuni")!!
        assertEquals(listOf("/v1/areas/taveuni/outline"), requests)
        assertEquals("Taveuni" to "island", outline.name to outline.type)
        assertEquals(2, outline.polygons.size)
        val bounds = outline.bounds!!
        assertEquals(MapBounds(179.8, -17.0, bounds.east, -16.7), bounds)
        assertEquals(180.3, bounds.east, 1e-9)
    }

    @Test
    fun aSinglePolygonAlsoWorks() = withSearch({
        200 to """{"type":"Feature","id":"m","properties":{"name":"M","type":"province"},"geometry":{"type":"Polygon","coordinates":[[[1,2],[3,2],[3,4],[1,2]]]}}"""
    }) { search, _ -> assertEquals(MapBounds(1.0, 2.0, 3.0, 4.0), search.areaOutline("m")!!.bounds) }

    @Test
    fun anAreaWithoutAnOutlineIsNullAndOtherFailuresAreNot() = withSearch({ path ->
        if ("suva" in path) 404 to error("outline_not_found") else 503 to error("search_unavailable")
    }) { search, requests ->
        assertNull(search.areaOutline("suva"))
        assertFailsWith<RemaplyApiException> { search.areaOutline("macuata") }
        // A dropped pin is not an area: not asked for.
        assertNull(search.areaOutline(Place.droppedPin(LatLon(1.0, 2.0)).id))
        assertEquals(2, requests.size)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SuggestingSearchControllerTest {
    private fun answer(path: String) = 200 to if (path == "/v1/autocomplete") SUGGESTIONS else PLACES

    @Test
    fun typingSuggestsAndThePlacesGoOnTheMap() = withSearch(::answer) { search, requests ->
        val controller = SearchController(search, limit = 20, suggestions = true)
        controller.setText("pharm")
        controller.setText("pharmacy")
        advanceUntilIdle()
        // Once, after the debounce, and no more than the API gives.
        assertEquals(listOf("/v1/autocomplete?q=pharmacy&limit=10"), requests)
        val state = controller.state.value
        assertEquals(SearchMode.SUGGEST, state.mode)
        assertEquals(3, state.suggestions.size)
        assertEquals(listOf("p1"), state.results.map { it.id })
        assertEquals("p1", controller.pick(state.suggestions[2])?.id)
        controller.setText("")
        assertTrue(controller.state.value.suggestions.isEmpty())
        controller.close()
    }

    @Test
    fun aCategoryIsSearchedInItsAreaOrAroundTheMap() = withSearch(::answer) { search, requests ->
        val controller = SearchController(search, suggestions = true)
        controller.setMapCenter(LatLon(-18.5, 178.5))
        controller.setText("pharmacy in lab")
        advanceUntilIdle()
        val (inLabasa, around) = controller.state.value.suggestions

        assertNull(controller.pick(inLabasa))
        advanceUntilIdle()
        assertEquals("/v1/reverse?area=labasa-id&category=pharmacy&limit=20", requests.last())
        val state = controller.state.value
        assertEquals(SearchMode.NEARBY, state.mode)
        assertEquals("labasa-id", state.nearbyArea)
        assertEquals("Pharmacy in Labasa", state.text)
        assertTrue(state.suggestions.isEmpty())
        assertEquals(listOf("Labasa Pharmacy"), state.results.map { it.name })
        // An area does not move with the map.
        controller.setMapCenter(LatLon(-17.0, 178.5))
        assertFalse(controller.state.value.canSearchThisArea)

        assertNull(controller.pick(around))
        advanceUntilIdle()
        assertEquals("/v1/reverse?lat=-17.0&lon=178.5&category=pharmacy&radius_m=20000&limit=20", requests.last())
        assertNull(controller.state.value.nearbyArea)
        controller.close()
    }

    @Test
    fun submitSearchesTheTextAtOnce() = withSearch(::answer) { search, requests ->
        val controller = SearchController(search, suggestions = true)
        controller.setText("labasa")
        controller.submit()
        advanceUntilIdle()
        assertEquals(listOf("/v1/search?q=labasa&limit=10"), requests)
        assertEquals(SearchMode.SEARCH, controller.state.value.mode)
        controller.setText("labasa t")
        assertEquals(SearchMode.SUGGEST, controller.state.value.mode)
        controller.close()
    }

    @Test
    fun aMissingScopeIsNamed() = withSearch({ 403 to error("scope_not_allowed") }) { search, _ ->
        val controller = SearchController(search, suggestions = true)
        controller.setText("suva")
        advanceUntilIdle()
        assertEquals("The API key has no autocomplete scope. Add it in Remaply Console.", controller.state.value.errorMessage)
        controller.close()
    }
}

@OptIn(InternalRemaplyApi::class)
class SuggestionBridgeTest {
    @Test
    fun suggestionsKeepTheApiShape() {
        val text = RemaplyBridge.encodeSuggestions(listOf(Suggestion("query", "Atm", listOf(listOf(0, 2)), category = "atm")))
        assertEquals("""[{"type":"query","text":"Atm","highlight":[[0,2]],"category":"atm","area":null,"place":null}]""", text)
    }
}

// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.search

import com.remaply.maps.geo.LatLon
import com.remaply.maps.map.MapBounds
import com.remaply.maps.map.MapGeometry
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

// Copy of the GET /v1/autocomplete, /v1/categories and /v1/areas/{id}/outline contracts
// (app/features/search/schemas.py in the API). Change both together when the contract changes.

/** A suggestion while the user types: a category to search ([category]) or one place ([place]). */
@Serializable
data class Suggestion(
    /** `query` (a category to search) or `place`. A string so that new values do not break the app. */
    val type: String,
    /** What to show: `Japanese restaurant`, `Pharmacy in Labasa`, or the place's name. */
    val text: String,
    /** `[start, end)` character ranges of [text] that match what was typed. See [parts]. */
    val highlight: List<List<Int>> = emptyList(),
    /** For a category: its code, for [RemaplySearch.nearby] or [RemaplySearch.nearbyInArea]. */
    val category: String? = null,
    /** For a category typed with a place ("pharmacy in Labasa"): the id of the area to search it in. */
    val area: String? = null,
    /** For a place: the place, as [RemaplySearch.search] gives it. */
    val place: Place? = null,
) {
    /**
     * [text] cut at [highlight], to show the matching parts in bold. Ranges that are out of order,
     * overlapping or outside the text are ignored.
     */
    val parts: List<SuggestionPart>
        get() {
            val parts = mutableListOf<SuggestionPart>()
            var at = 0
            for (range in highlight) {
                if (range.size != 2) continue
                val (start, end) = range
                if (start < at || end <= start || end > text.length) continue
                if (start > at) parts += SuggestionPart(text.substring(at, start), false)
                parts += SuggestionPart(text.substring(start, end), true)
                at = end
            }
            if (at < text.length) parts += SuggestionPart(text.substring(at), false)
            return parts
        }
}

/** A piece of a suggestion's text; [isMatch] when it matches what was typed. */
data class SuggestionPart(val text: String, val isMatch: Boolean)

@Serializable
internal data class AutocompleteResponse(val suggestions: List<Suggestion>)

/** A category of places in the search data. */
@Serializable
data class PlaceCategory(
    /** What nearby search takes, e.g. `japanese_restaurant`. */
    val code: String,
    /** To show, e.g. `Japanese restaurant`. */
    val name: String,
    /** How many places have it. */
    @SerialName("poi_count") val poiCount: Int = 0,
)

/** Another name nearby search takes for some categories: `fuel` for `fueling_station`. */
@Serializable
data class PlaceCategoryAlias(val name: String, val categories: List<String> = emptyList())

/** The categories nearby search takes: the codes, most places first, and their other names. */
@Serializable
data class PlaceCategories(
    val categories: List<PlaceCategory> = emptyList(),
    val aliases: List<PlaceCategoryAlias> = emptyList(),
)

/**
 * The boundary of an area: a province, an island. The map draws it from its own tiles (pass the
 * area's id to the map); use this for its [bounds], to fit the whole area on screen.
 */
data class AreaOutline(
    val id: String,
    val name: String,
    /** The area's category: `province`, `island`, `country`... */
    val type: String,
    /**
     * Polygons of rings, the outer ring first, then its holes. In one piece across the antimeridian:
     * longitudes may be over 180 (Taveuni, in Fiji, straddles it).
     */
    val polygons: List<List<List<LatLon>>>,
) {
    /** Box around the whole area, for `MapFocus.Area`. Null when the outline is empty. */
    val bounds: MapBounds? get() = MapGeometry.boundsOf(polygons.mapNotNull { it.firstOrNull() })
}

/** The outline as the API sends it: a GeoJSON Feature. */
@Serializable
internal data class AreaOutlineFeature(
    val type: String = "Feature",
    val id: String,
    val properties: Properties,
    val geometry: JsonObject,
) {
    @Serializable
    data class Properties(val name: String = "", val type: String = "")

    fun toOutline(): AreaOutline {
        val coordinates = geometry["coordinates"] as? JsonArray ?: JsonArray(emptyList())
        val polygons = when ((geometry["type"] as? JsonPrimitive)?.contentOrNull) {
            "Polygon" -> listOf(rings(coordinates))
            "MultiPolygon" -> coordinates.map(::rings)
            else -> emptyList()
        }
        return AreaOutline(id, properties.name, properties.type, MapGeometry.unwrapPolygons(polygons.filter { it.isNotEmpty() }))
    }

    private fun rings(polygon: JsonElement): List<List<LatLon>> =
        (polygon as? JsonArray).orEmpty().map { ring -> (ring as? JsonArray).orEmpty().mapNotNull(::point) }.filter { it.isNotEmpty() }

    /** GeoJSON order: `[lon, lat]`. */
    private fun point(position: JsonElement): LatLon? {
        val pair = position as? JsonArray ?: return null
        val lon = (pair.getOrNull(0) as? JsonPrimitive)?.doubleOrNull ?: return null
        val lat = (pair.getOrNull(1) as? JsonPrimitive)?.doubleOrNull ?: return null
        return LatLon(lat, lon)
    }
}

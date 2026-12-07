// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.map

import com.remaply.maps.geo.LatLon

/**
 * What the map view draws, decided by the screen, as `MapViewProps` in the web app. The map views
 * (Compose `RemaplyMap`, SwiftUI `RemaplyMapView`) know nothing about search or directions.
 */
data class MapMarker(
    val id: String,
    val location: LatLon,
    val label: String? = null,
    /** Drawn differently: the selected place, the destination. */
    val active: Boolean = false,
    val variant: MarkerVariant = MarkerVariant.PIN,
)

enum class MarkerVariant {
    PIN,

    /** A ring, for the start of a route. */
    ORIGIN,

    /** A small ring, for a stop on a route. */
    STOP,
}

/** A line on the map, such as a route. */
data class MapRoute(
    val id: String,
    val points: List<LatLon>,
    /** Drawn in front and in colour; the others are drawn grey behind it. */
    val active: Boolean = false,
)

/** West, south, east, north. East may be over 180 for a box across the antimeridian. */
data class MapBounds(val west: Double, val south: Double, val east: Double, val north: Double)

/**
 * Move the camera: fly to a point, or fit a box on screen. Not data classes on purpose: each new
 * object moves the camera, even to the same place again.
 */
sealed class MapFocus {
    class Point(val location: LatLon, val zoom: Double? = null) : MapFocus()
    class Area(val bounds: MapBounds) : MapFocus()
}

/** Where the map camera is. */
data class MapCamera(
    val center: LatLon,
    val zoom: Double,
    val bearing: Double = 0.0,
    val pitch: Double = 0.0,
)

/** The user's position on the map, drawn as a puck pointing along [bearing] when known. */
data class MapPuck(
    val location: LatLon,
    /** Degrees clockwise from north; negative when unknown. */
    val bearing: Double = -1.0,
    val accuracyM: Double = 0.0,
    /** Metres per second; null when unknown. Sets the follow camera's zoom ([NavigationCamera.zoom]). */
    val speedMps: Double? = null,
) {
    constructor(location: LatLon, bearing: Double, accuracyM: Double) : this(location, bearing, accuracyM, null)
}

object MapGeometry {
    /**
     * Shift longitudes by 360° where a line crosses the antimeridian (Taveuni, in Fiji, straddles
     * it), so -179.9 after 179.9 becomes 180.1. Otherwise the line goes the long way round.
     */
    fun unwrapLongitudes(points: List<LatLon>): List<LatLon> {
        var offset = 0.0
        return points.mapIndexed { index, point ->
            if (index > 0) {
                val previous = points[index - 1].lon
                if (point.lon - previous > 180) offset -= 360 else if (previous - point.lon > 180) offset += 360
            }
            if (offset == 0.0) point else point.copy(lon = point.lon + offset)
        }
    }

    /**
     * The polygons of one area (each a list of rings) in one piece where it crosses the antimeridian.
     * The API splits an island such as Taveuni at 180°, into parts at 179.x and at -179.x: when
     * there are parts on both sides, the ones west of 0° move east by 360°.
     */
    fun unwrapPolygons(polygons: List<List<List<LatLon>>>): List<List<List<LatLon>>> {
        val unwrapped = polygons.map { rings -> rings.map(::unwrapLongitudes) }
        val middles = unwrapped.map { rings ->
            val outer = rings.firstOrNull().orEmpty()
            if (outer.isEmpty()) 0.0 else (outer.minOf { it.lon } + outer.maxOf { it.lon }) / 2
        }
        if (middles.none { it > 90 } || middles.none { it < -90 }) return unwrapped
        return unwrapped.mapIndexed { index, rings ->
            if (middles[index] >= 0) rings else rings.map { ring -> ring.map { it.copy(lon = it.lon + 360) } }
        }
    }

    /** Box around every line, narrow across the antimeridian. Null when there are no points. */
    fun boundsOf(lines: List<List<LatLon>>): MapBounds? {
        val points = lines.flatMap { unwrapLongitudes(it) }
        if (points.isEmpty()) return null
        return MapBounds(
            west = points.minOf { it.lon },
            south = points.minOf { it.lat },
            east = points.maxOf { it.lon },
            north = points.maxOf { it.lat },
        )
    }
}

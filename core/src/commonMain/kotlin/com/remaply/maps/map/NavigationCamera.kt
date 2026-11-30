// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.map

/**
 * The navigation camera, the same in every app on the Remaply map: `RemaplyMap` and
 * `RemaplyMapView` use it, and an app that drives MapLibre itself should too, so a drive looks the
 * same everywhere and buildings and their numbers stay visible.
 *
 * Buildings and their numbers show from `Remaply.buildingMinZoom` and `Remaply.addressNumberMinZoom`
 * (15 by default). With the navigation labels on (see [visibleLayers]), both show one zoom level
 * earlier, so at [ZOOM] the driver sees them even with the tiles' own zooms (17 and 18).
 */
object NavigationCamera {
    /** Zoom of the follow camera in town: buildings and building numbers are visible. */
    const val ZOOM = 17.0

    /** Zoom from [FAST_KMH]: a longer view of the road ahead, buildings still visible. */
    const val FAST_ZOOM = 16.0

    /** Zoom from [HIGHWAY_KMH]. */
    const val HIGHWAY_ZOOM = 15.5

    /** Speed (km/h) from which the camera zooms out to [FAST_ZOOM]. */
    const val FAST_KMH = 60.0

    /** Speed (km/h) from which the camera zooms out to [HIGHWAY_ZOOM]. */
    const val HIGHWAY_KMH = 90.0

    /** Tilt of the follow camera, in degrees. */
    const val TILT = 50.0

    /**
     * Share of the free map height (between the screen's panels) added above the puck, so the puck
     * sits low on the screen and the road ahead is visible.
     */
    const val PUCK_OFFSET = 0.45

    /** Follow camera zoom at [speedMps] (metres per second; null or negative when unknown). */
    fun zoom(speedMps: Double?): Double {
        val kmh = (speedMps ?: 0.0).coerceAtLeast(0.0) * 3.6
        return when {
            kmh < FAST_KMH -> ZOOM
            kmh < HIGHWAY_KMH -> FAST_ZOOM
            else -> HIGHWAY_ZOOM
        }
    }

    /**
     * Which of [layerIds] (the style's layers, in any order) to show and hide for navigation mode
     * on or off: the navigation copies made by the style loader (ending in
     * [MapSettings.NAVIGATION_LAYER_SUFFIX]) and the layers they copy. Other layers are not in the
     * result. On Android `Style.setNavigationLabels` and on iOS `MLNStyle.setNavigationLabels` apply it.
     */
    fun visibleLayers(layerIds: List<String>, navigating: Boolean): Map<String, Boolean> {
        val suffix = MapSettings.NAVIGATION_LAYER_SUFFIX
        val ids = layerIds.toSet()
        val result = LinkedHashMap<String, Boolean>()
        for (id in layerIds) {
            when {
                id.endsWith(suffix) -> result[id] = navigating
                (id + suffix) in ids -> result[id] = !navigating
            }
        }
        return result
    }
}

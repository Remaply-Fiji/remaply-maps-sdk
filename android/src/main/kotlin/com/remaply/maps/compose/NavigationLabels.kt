// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.compose

import com.remaply.maps.map.NavigationCamera
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory

/**
 * Navigation mode on or off for a Remaply style loaded into your own MapLibre map: shows buildings
 * and building numbers from the [NavigationCamera] zooms, or puts the normal layers back. Call it
 * when the style has loaded and whenever navigation starts or ends. `RemaplyMap` does this itself
 * through its `navigating` parameter.
 */
fun Style.setNavigationLabels(navigating: Boolean) {
    val visible = NavigationCamera.visibleLayers(layers.map { it.id }, navigating)
    for ((id, on) in visible) {
        getLayer(id)?.setProperties(PropertyFactory.visibility(if (on) Property.VISIBLE else Property.NONE))
    }
}

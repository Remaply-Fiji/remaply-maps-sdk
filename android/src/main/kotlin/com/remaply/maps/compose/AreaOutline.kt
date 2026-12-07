// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.compose

import com.remaply.maps.map.AreaOutlineLayers
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.eq
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.literal
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer

/**
 * Draws the outline of the area [areaId] (the `id` of a `Place` with `isArea`) on a Remaply style
 * loaded into your own MapLibre map; null draws none. Call it when the style has loaded and
 * whenever the area changes. `RemaplyMap` does this itself through its `areaOutlineId` parameter.
 */
fun Style.setAreaOutline(areaId: String?) {
    val filter = eq(get("id"), literal(areaId.orEmpty()))
    (getLayer(AreaOutlineLayers.FILL) as? FillLayer)?.setFilter(filter)
    (getLayer(AreaOutlineLayers.LINE) as? LineLayer)?.setFilter(filter)
}

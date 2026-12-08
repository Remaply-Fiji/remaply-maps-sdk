// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.compose

import android.graphics.Bitmap
import com.remaply.maps.compose.internal.MapImages

/**
 * The puck images `RemaplyMap` draws, for an app that draws the user on its own MapLibre map: a
 * raised blue disc in a white rim, with a shadow. Add them to the style and draw them with
 * `iconRotationAlignment(MAP)` and `iconPitchAlignment(VIEWPORT)`, so the arrow points along the
 * road and the puck stands up when the map is tilted. Move them with `PuckAnimator`.
 */
object PuckImages {
    /** With an arrow pointing up (north before rotation): turn it by the bearing. 52 dp square. */
    fun arrow(density: Float): Bitmap = MapImages.puckArrow(density)

    /** Without a direction. 30 dp square. */
    fun dot(density: Float): Bitmap = MapImages.puckDot(density)
}

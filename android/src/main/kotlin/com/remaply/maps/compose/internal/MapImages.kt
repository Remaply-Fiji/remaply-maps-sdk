// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.compose.internal

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader

/** Marker and puck images, drawn in code so the style needs no sprite of its own. */
internal object MapImages {
    const val PIN = "app-pin"
    const val PIN_ACTIVE = "app-pin-active"
    const val PUCK_ARROW = "app-puck-arrow"
    const val PUCK_DOT = "app-puck-dot"

    const val MARKER_COLOR = 0xFF1A73E8.toInt()
    const val ACTIVE_MARKER_COLOR = 0xFFD93025.toInt()
    private const val PUCK_COLOR = 0xFF1A73E8.toInt()

    /** A map pin: a circle with a point at the bottom, the anchor. */
    fun pin(color: Int, density: Float): Bitmap {
        val w = 28 * density
        val h = 40 * density
        val bitmap = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val r = w / 2 - density
        val path = Path().apply {
            addArc(RectF(w / 2 - r, density, w / 2 + r, density + 2 * r), 150f, 240f)
            lineTo(w / 2, h - density)
            close()
        }
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = 0x33000000
            style = Paint.Style.STROKE
            strokeWidth = density
        })
        canvas.drawCircle(w / 2, density + r, r * 0.38f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = 0xFFFFFFFF.toInt() })
        return bitmap
    }

    /**
     * The navigation puck: a raised blue disc in a white rim with a white arrow pointing up (north
     * before rotation). Shaded as if lit from above, with a soft shadow and a visible edge, so it
     * reads as standing on the map rather than painted on it.
     */
    fun puckArrow(density: Float): Bitmap {
        val size = 52 * density
        val bitmap = Bitmap.createBitmap(size.toInt(), size.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val c = size / 2
        drawPuckDisc(canvas, c, ringRadius = 20 * density, discRadius = 16.5f * density, density)
        // A raised chevron: the left face lit, the right face in shade, split along the ridge.
        val d = density
        val tip = PointF(c, c - 11 * d)
        val right = PointF(c + 8.5f * d, c + 9 * d)
        val notch = PointF(c, c + 4.5f * d)
        val left = PointF(c - 8.5f * d, c + 9 * d)
        val outline = Path().apply {
            moveTo(tip.x, tip.y); lineTo(right.x, right.y); lineTo(notch.x, notch.y); lineTo(left.x, left.y); close()
        }
        canvas.drawPath(outline, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            setShadowLayer(1.5f * d, 0f, 1f * d, 0x55000000)
        })
        canvas.drawPath(
            Path().apply { moveTo(tip.x, tip.y); lineTo(right.x, right.y); lineTo(notch.x, notch.y); close() },
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ARROW_SHADE },
        )
        return bitmap
    }

    /** The user's position without a direction: the same raised blue dot in a white rim. */
    fun puckDot(density: Float): Bitmap {
        val size = 30 * density
        val bitmap = Bitmap.createBitmap(size.toInt(), size.toInt(), Bitmap.Config.ARGB_8888)
        drawPuckDisc(Canvas(bitmap), size / 2, ringRadius = 11 * density, discRadius = 7.5f * density, density)
        return bitmap
    }

    /** Shadow, edge, rim and disc, centred at ([c], [c]); the same on iOS (`MapImages.swift`). */
    private fun drawPuckDisc(canvas: Canvas, c: Float, ringRadius: Float, discRadius: Float, density: Float) {
        // The edge: the rim seen from the side, 1.5 dp below it, casting a soft shadow.
        canvas.drawCircle(c, c + 1.5f * density, ringRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = EDGE_COLOR
            setShadowLayer(3.5f * density, 0f, 2f * density, 0x66000000)
        })
        // The rim, a little darker towards the bottom.
        canvas.drawCircle(c, c, ringRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, c - ringRadius, 0f, c + ringRadius, Color.WHITE, RIM_SHADE, Shader.TileMode.CLAMP)
        })
        // The disc, lit from above.
        canvas.drawCircle(c, c, discRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                c, c - discRadius * 0.6f, discRadius * 1.6f,
                intArrayOf(PUCK_LIGHT, PUCK_COLOR, PUCK_DARK), floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
        })
    }

    private const val PUCK_LIGHT = 0xFF5B9CF2.toInt()
    private const val PUCK_DARK = 0xFF1557B0.toInt()
    private const val RIM_SHADE = 0xFFDCE3EC.toInt()
    private const val EDGE_COLOR = 0xFFAEB9C7.toInt()
    private const val ARROW_SHADE = 0xFFCFDCEE.toInt()
}

// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.compose

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.remaply.maps.Remaply
import com.remaply.maps.compose.internal.MapColors
import com.remaply.maps.hazards.Hazard
import com.remaply.maps.hazards.HazardMapController
import com.remaply.maps.hazards.HazardSubtype
import com.remaply.maps.hazards.HazardType
import com.remaply.maps.hazards.HazardVote
import com.remaply.maps.util.Format
import java.time.Duration
import java.time.Instant

/** The badge for a hazard of [type] (and [subtype]): the same artwork the map pins use. */
@DrawableRes
fun hazardIconRes(type: HazardType?, subtype: HazardSubtype? = null): Int = when (subtype) {
    HazardSubtype.TRAFFIC_LIGHT -> R.drawable.remaply_hazard_traffic_light
    HazardSubtype.TRAFFIC_HIGH -> R.drawable.remaply_hazard_traffic_high
    HazardSubtype.TRAFFIC_STANDSTILL -> R.drawable.remaply_hazard_traffic_standstill
    HazardSubtype.ROADWORK -> R.drawable.remaply_hazard_roadwork
    HazardSubtype.POTHOLE -> R.drawable.remaply_hazard_pothole
    HazardSubtype.FALLEN_TREE -> R.drawable.remaply_hazard_fallen_tree
    null -> when (type) {
        HazardType.POLICE -> R.drawable.remaply_hazard_police
        HazardType.FLOODING -> R.drawable.remaply_hazard_flooding
        HazardType.TRAFFIC -> R.drawable.remaply_hazard_traffic
        HazardType.ACCIDENT -> R.drawable.remaply_hazard_accident
        HazardType.ROAD_CLOSURE -> R.drawable.remaply_hazard_road_closure
        HazardType.BLOCKED_LANE -> R.drawable.remaply_hazard_blocked_lane
        HazardType.SPEED_CAMERA -> R.drawable.remaply_hazard_speed_camera
        HazardType.HAZARD, null -> R.drawable.remaply_hazard_hazard
    }
}

/** The badge for [hazard]. */
@get:DrawableRes
val Hazard.iconRes: Int get() = hazardIconRes(type, subtype)

/**
 * A [HazardMapController] for a [RemaplyMap]: pass it as `hazards`, and keep it to show a hazard
 * the user reported ([HazardMapController.addOwn]) or voted on ([HazardMapController.update]).
 * It refreshes while the screen is shown and is closed with the composition.
 */
@Composable
fun rememberHazardMapController(): HazardMapController {
    val controller = remember { Remaply.createHazardMapController() }
    DisposableEffect(controller) {
        controller.start()
        onDispose { controller.close() }
    }
    return controller
}

/**
 * Picks what to report: big tiles for each [HazardType], then a subtype when the type has them,
 * and a confirm step for a speed camera, which stays on the map until drivers say it's gone.
 * Calls [onReport] with the choice; sending it (`Remaply.hazards.report`) is up to the caller.
 * Put it in your own sheet or dialog.
 */
@Composable
fun HazardReportPicker(
    onReport: (HazardType, HazardSubtype?) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Report",
) {
    var picked by remember { mutableStateOf<HazardType?>(null) }
    Column(modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (picked != null) {
                IconButton(onClick = { picked = null }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            }
            Text(picked?.label ?: title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Close") }
        }
        val type = picked
        when {
            type == null -> TileGrid(HazardType.entries.map { Tile(it.label, hazardIconRes(it)) { if (it.requiresSubtype || it == HazardType.SPEED_CAMERA) picked = it else onReport(it, null) } })
            type == HazardType.SPEED_CAMERA -> Column(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Image(painterResource(hazardIconRes(type)), contentDescription = null, modifier = Modifier.size(88.dp))
                Text(
                    "Report a fixed speed camera here? It stays on the map until drivers say it's gone.",
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { picked = null }) { Text("Cancel") }
                    Button(
                        onClick = { onReport(type, null) },
                        colors = ButtonDefaults.buttonColors(containerColor = MapColors.NavigationBanner),
                    ) { Text("Report speed camera") }
                }
            }
            else -> TileGrid(type.subtypes.map { Tile(it.label, hazardIconRes(type, it)) { onReport(type, it) } })
        }
    }
}

private class Tile(val label: String, @param:DrawableRes val icon: Int, val onClick: () -> Unit)

@Composable
private fun TileGrid(tiles: List<Tile>) {
    LazyVerticalGrid(GridCells.Fixed(3), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(tiles, key = { it.label }) { tile ->
            Surface(onClick = tile.onClick, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
                Column(Modifier.padding(vertical = 14.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(painterResource(tile.icon), contentDescription = null, modifier = Modifier.size(64.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(tile.label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 2)
                }
            }
        }
    }
}

/**
 * A hazard's details: what, when, how many drivers confirmed it, and "Still there? / Not there"
 * buttons ([onVote]). No buttons on the user's own report.
 */
@Composable
fun HazardDetailCard(
    hazard: Hazard,
    onVote: ((HazardVote) -> Unit)?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    distanceM: Double? = null,
) {
    Surface(shape = RoundedCornerShape(20.dp), shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surface, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(hazard.iconRes), contentDescription = null, modifier = Modifier.size(52.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(hazard.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(hazardSubtitle(hazard, distanceM), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                }
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close") }
            }
            if (onVote != null && !hazard.mine) {
                VoteButtons(hazard.myVote, onVote, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
internal fun VoteButtons(current: HazardVote?, onVote: (HazardVote) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        VoteButton("Still there", Icons.Filled.ThumbUp, current == HazardVote.STILL_THERE, Modifier.weight(1f)) { onVote(HazardVote.STILL_THERE) }
        VoteButton("Not there", Icons.Filled.ThumbDown, current == HazardVote.NOT_THERE, Modifier.weight(1f)) { onVote(HazardVote.NOT_THERE) }
    }
}

@Composable
private fun VoteButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = if (selected) {
        ButtonDefaults.filledTonalButtonColors(containerColor = MapColors.NavigationBanner, contentColor = Color.White)
    } else {
        ButtonDefaults.filledTonalButtonColors()
    }
    FilledTonalButton(onClick = onClick, colors = colors, modifier = modifier) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

/** "Reported 12 min ago · 3 confirmed", with the distance ahead first when known. */
internal fun hazardSubtitle(hazard: Hazard, distanceM: Double? = null): String = buildList {
    distanceM?.let { add("${Format.maneuverDistance(it.coerceAtLeast(0.0))} ahead") }
    add(reportedAgo(hazard.createdAt))
    if (hazard.confirmCount > 0) add("${hazard.confirmCount} confirmed")
    if (!hazard.confirmed) add("Not confirmed yet")
}.joinToString(" · ")

private fun reportedAgo(iso: String): String {
    val at = runCatching { Instant.parse(iso) }.getOrNull() ?: return "Reported"
    val minutes = Duration.between(at, Instant.now()).toMinutes().coerceAtLeast(0)
    return when {
        minutes < 1 -> "Reported just now"
        minutes < 60 -> "Reported $minutes min ago"
        minutes < 48 * 60 -> "Reported ${minutes / 60} h ago"
        else -> "Reported ${minutes / (24 * 60)} days ago"
    }
}

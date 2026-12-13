// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.compose.internal

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.remaply.maps.compose.VoteButtons
import com.remaply.maps.compose.iconRes
import com.remaply.maps.hazards.HazardAhead
import com.remaply.maps.hazards.HazardType
import com.remaply.maps.hazards.HazardVote
import com.remaply.maps.util.Format

/**
 * The hazard the driver was just warned about: badge, what, how far. Except for speed cameras,
 * which are fixed, it asks whether it is still there, which is how partner reports get confirmed.
 */
@Composable
internal fun HazardAlertCard(
    ahead: HazardAhead,
    onVote: (HazardVote) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hazard = ahead.hazard
    Surface(shape = RoundedCornerShape(20.dp), shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surface, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(hazard.iconRes), contentDescription = null, modifier = Modifier.size(44.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(hazard.label, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(
                        "${Format.maneuverDistance(ahead.distanceM.coerceAtLeast(0.0))} ahead",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium,
                    )
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Dismiss") }
            }
            if (hazard.type != HazardType.SPEED_CAMERA && !hazard.mine) {
                VoteButtons(hazard.myVote, onVote, Modifier.fillMaxWidth().padding(top = 8.dp, end = 10.dp))
            }
        }
    }
}

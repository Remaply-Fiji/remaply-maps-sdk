// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material3.Icon
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.remaply.maps.directions.TravelProfile

/** The icon of a way of travelling, as in the Remaply apps' direction options. */
val TravelProfile.icon: ImageVector
    get() = when (this) {
        TravelProfile.CAR -> Icons.Filled.DirectionsCar
        TravelProfile.MOTORCYCLE -> Icons.Filled.TwoWheeler
        TravelProfile.FOOT -> Icons.AutoMirrored.Filled.DirectionsWalk
        TravelProfile.BICYCLE -> Icons.AutoMirrored.Filled.DirectionsBike
        TravelProfile.TRUCK -> Icons.Filled.LocalShipping
    }

/**
 * The direction options as a row of segmented buttons: Drive, Motorcycle, Walk and Cycle
 * ([TravelProfile.options]), the same on every Remaply platform.
 *
 * ```
 * val directions by controller.state.collectAsState()
 * TravelProfilePicker(directions.profile, onSelect = controller::setProfile)
 * ```
 *
 * @param selected the profile shown as chosen.
 * @param onSelect a profile was tapped. Not called for the one already chosen.
 * @param showLabels the labels under the icons; false for icons only, as on a narrow screen. The
 *   label is then read out by screen readers.
 */
@Composable
fun TravelProfilePicker(
    selected: TravelProfile,
    onSelect: (TravelProfile) -> Unit,
    modifier: Modifier = Modifier,
    showLabels: Boolean = true,
) {
    val options = TravelProfile.options
    SingleChoiceSegmentedButtonRow(modifier) {
        options.forEachIndexed { index, profile ->
            SegmentedButton(
                selected = profile == selected,
                onClick = { if (profile != selected) onSelect(profile) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                icon = {},
                modifier = if (showLabels) Modifier else Modifier.semantics { contentDescription = profile.label },
            ) {
                if (showLabels) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(profile.icon, contentDescription = null)
                        Text(profile.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Icon(profile.icon, contentDescription = null)
                }
            }
        }
    }
}

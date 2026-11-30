// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import MapLibre
import RemaplyCore

public extension MLNStyle {
    /// Navigation mode on or off for a Remaply style loaded into your own `MLNMapView`: shows
    /// buildings and building numbers from the `NavigationCamera` zooms, or puts the normal layers
    /// back. Call it when the style has loaded and whenever navigation starts or ends.
    /// `RemaplyMapView` does this itself while navigating.
    func setNavigationLabels(_ navigating: Bool) {
        let visible = NavigationCamera.shared.visibleLayers(layerIds: layers.map(\.identifier), navigating: navigating)
        for (id, on) in visible {
            layer(withIdentifier: id)?.isVisible = on.boolValue
        }
    }
}

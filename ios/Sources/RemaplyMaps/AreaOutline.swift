// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import MapLibre
import RemaplyCore

public extension MLNStyle {
    /// Draws the outline of the area `areaId` (the `id` of a `Place` with `isArea`) on a Remaply style
    /// loaded into your own `MLNMapView`; nil draws none. Call it when the style has loaded and
    /// whenever the area changes. `RemaplyMapView` does this itself through `areaOutlineId`.
    func setAreaOutline(_ areaId: String?) {
        for id in AreaOutlineLayers.shared.ids {
            (layer(withIdentifier: id) as? MLNVectorStyleLayer)?.predicate = NSPredicate(format: "id == %@", areaId ?? "")
        }
    }
}

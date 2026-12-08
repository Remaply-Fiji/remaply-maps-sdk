// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import UIKit

/// The puck images `RemaplyMapView` draws, for an app that draws the user on its own `MLNMapView`:
/// a raised blue disc in a white rim, with a shadow. Add them to the style and draw them with
/// `iconRotationAlignment` "map" and `iconPitchAlignment` "viewport", so the arrow points along the
/// road and the puck stands up when the map is tilted. Move them with `PuckAnimator`.
public enum PuckImages {
    /// With an arrow pointing up (north before rotation): turn it by the bearing. 52 pt square.
    public static func arrow() -> UIImage { MapImages.puckArrow() }

    /// Without a direction. 30 pt square.
    public static func dot() -> UIImage { MapImages.puckDot() }
}

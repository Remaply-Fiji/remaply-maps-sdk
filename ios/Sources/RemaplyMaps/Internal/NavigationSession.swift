// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import RemaplyCore

/// The app's one navigation trip, kept outside the navigation screen: the navigator, the device
/// location that feeds it, and the voice that says its instructions. The screen shows it and ends
/// it; it keeps going while the app is in the background.
final class NavigationSession {
    static let shared = NavigationSession()

    /// Created once and never closed: it lives as long as the app.
    let navigator = Remaply.shared.createNavigator()
    let location = DeviceLocation()
    private let speech = Speech()
    private var trip = 0

    /// Each device position, for the screen (to find where a trip starts). The navigator gets them too.
    var onFix: ((LocationFix) -> Void)?
    var onAuthorizationChange: ((Bool) -> Void)?

    private init() {
        navigator.speechListener = { [weak self] text in self?.speech.say(text) }
        location.onFix = { [weak self] fix in
            guard let self else { return }
            onFix?(fix)
            // Ignored by the navigator before a trip starts and while it simulates.
            navigator.onLocation(fix: fix)
        }
        location.onAuthorizationChange = { [weak self] granted in self?.onAuthorizationChange?(granted) }
    }

    var state: NavigationState { navigator.state.value as! NavigationState }

    /// Start a trip along `route`, replacing the current one. Returns its number: a screen keeps it,
    /// so it only ends its own trip.
    ///
    /// With `background`, guidance carries on while the app is in the background, when the app
    /// declares the `location` background mode. Core Location keeps the app running then, so a
    /// simulated drive follows the device too (its positions are ignored), once permission is granted.
    func start(route: Route, waypoints: [Waypoint], profile: TravelProfile, simulate: Bool, background: Bool) -> Int {
        navigator.start(route: route, waypoints: waypoints, profile: profile, simulate: simulate)
        location.background = background
        if simulate {
            if background && DeviceLocation.declaresBackgroundLocation { location.start() } else { location.stop() }
        }
        trip += 1
        return trip
    }

    func setMuted(_ muted: Bool) {
        navigator.setMuted(muted: muted)
        if muted { speech.stop() }
    }

    /// End trip number `trip`, if it is still the one on.
    func stop(trip: Int) {
        guard trip == self.trip else { return }
        location.stop()
        speech.stop()
        navigator.stop()
    }
}

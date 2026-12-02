// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import CoreLocation
import SwiftUI
import UIKit

/// The SDK's `RemaplyNavigationView` (SwiftUI) in a UIView that React Native lays out. It starts
/// once, when it is on screen with its trip, and reports through the `on...` blocks.
@objc(RNRemaplyNavigationHostView)
public final class RNRemaplyNavigationHostView: UIView {
    /// `{destination, origin?}` or `{route, waypoints}`, as JSON. See RemaplyNavigationView.tsx.
    @objc public var tripJson: String = "" { didSet { startIfReady() } }
    @objc public var profile: String = "car"
    @objc public var simulate: Bool = false
    @objc public var backgroundNavigation: Bool = true

    @objc public var onExit: (([String: Any]) -> Void)?
    @objc public var onArrive: (([String: Any]) -> Void)?
    @objc public var onStateChange: (([String: Any]) -> Void)?

    private var hosting: UIHostingController<AnyView>?

    public override func didMoveToWindow() {
        super.didMoveToWindow()
        startIfReady()
    }

    public override func layoutSubviews() {
        super.layoutSubviews()
        hosting?.view.frame = bounds
    }

    private func startIfReady() {
        guard hosting == nil, window != nil, !tripJson.isEmpty else { return }
        guard let screen = makeScreen() else {
            // The JS component builds the trip, so this is a bug, not something a user can fix.
            NSLog("[RemaplyMaps] RemaplyNavigationView: invalid trip")
            return
        }
        let controller = UIHostingController(rootView: screen)
        remaplyEmbed(controller)
        hosting = controller
    }

    deinit {
        hosting?.remaplyUnembed()
    }

    private func makeScreen() -> AnyView? {
        guard
            let data = tripJson.data(using: .utf8),
            let trip = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        else { return nil }
        let bridge = RemaplyBridge.shared
        let travel = bridge.travelProfile(wire: profile)
        let onExit: () -> Void = { [weak self] in self?.onExit?([:]) }
        let onArrive: () -> Void = { [weak self] in self?.onArrive?([:]) }
        let onStateChange: (NavigationState) -> Void = { [weak self] state in
            self?.onStateChange?(["stateJson": bridge.encodeNavigationState(state: state)])
        }

        if let route = trip["route"] as? [String: Any], let waypoints = trip["waypoints"] as? [Any] {
            guard
                let routeText = Self.json(route),
                let waypointsText = Self.json(waypoints),
                let decodedRoute = try? bridge.decodeRoute(text: routeText),
                let decodedWaypoints = try? bridge.decodeWaypoints(text: waypointsText)
            else { return nil }
            return AnyView(RemaplyNavigationView(
                route: decodedRoute,
                waypoints: decodedWaypoints,
                profile: travel,
                simulate: simulate,
                backgroundNavigation: backgroundNavigation,
                onExit: onExit,
                onArrive: onArrive,
                onStateChange: onStateChange
            ))
        }

        guard
            let destination = trip["destination"],
            let destinationText = Self.json([destination]),
            let waypoint = (try? bridge.decodeWaypoints(text: destinationText))?.first
        else { return nil }
        var origin: CLLocationCoordinate2D?
        if let o = trip["origin"] as? [String: Any], let lat = o["lat"] as? Double, let lon = o["lon"] as? Double {
            origin = CLLocationCoordinate2D(latitude: lat, longitude: lon)
        }
        return AnyView(RemaplyNavigationView(
            destination: waypoint,
            origin: origin,
            profile: travel,
            simulate: simulate,
            backgroundNavigation: backgroundNavigation,
            onExit: onExit,
            onArrive: onArrive,
            onStateChange: onStateChange
        ))
    }

    private static func json(_ value: Any) -> String? {
        guard JSONSerialization.isValidJSONObject(value),
              let data = try? JSONSerialization.data(withJSONObject: value) else { return nil }
        return String(data: data, encoding: .utf8)
    }
}

// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import CoreLocation
import RemaplyCore
import SwiftUI

/// The Remaply map: MapLibre Native showing Remaply's map style and tiles, plus what you pass in:
/// markers, route lines and the user's position. It loads the style by itself, with the API key the
/// SDK found (see docs/api-key.md).
///
/// ```swift
/// RemaplyMapView(
///     markers: [MapMarker(id: "cwm", coordinate: hospital, title: "CWM Hospital")],
///     showsUserLocation: true,
///     onMarkerTap: { id in selected = id }
/// )
/// .ignoresSafeArea()
/// ```
public struct RemaplyMapView: View {
    private let initialCamera: MapCamera?
    private let markers: [MapMarker]
    private let routes: [MapRoute]
    private let puck: MapPuck?
    private let showsUserLocation: Bool
    private let focus: MapFocus?
    private let follow: Bool
    private let navigating: Bool
    private let insets: UIEdgeInsets
    private let areaOutlineId: String?
    private let onMapTap: ((LatLon) -> Void)?
    private let onMapLongPress: ((LatLon) -> Void)?
    private let onMarkerTap: ((String) -> Void)?
    private let onRouteTap: ((String) -> Void)?
    private let onCameraIdle: ((MapCamera) -> Void)?
    private let onUserGesture: (() -> Void)?
    private let showsHazards: Bool
    private let onHazardTap: ((Hazard) -> Void)?

    @StateObject private var style = MapStyleModel()
    @ObservedObject private var hazards: HazardMapModel
    @StateObject private var location = UserLocationModel()

    /// - Parameters:
    ///   - initialCamera: where the map opens; nil: Suva, Fiji (`MapSettings.initialCamera`). Only
    ///     read once.
    ///   - markers: pins (and start/stop rings) to draw. The `active` one is drawn red, on top.
    ///   - routes: lines to draw, such as routes from ``RemaplySDK/routes(from:to:via:profile:alternatives:)``.
    ///   - puck: the user's position to draw. Nil: none, unless `showsUserLocation`.
    ///   - showsUserLocation: draw the device's position as a blue dot when the app has location
    ///     permission (the map does not ask for it). Ignored when `puck` is given.
    ///   - focus: move the camera: a new `MapFocus` object flies to a point or fits an area.
    ///   - follow: keep the camera on `puck`, rotated and tilted along its bearing (navigation).
    ///   - navigating: navigation mode: building numbers from the navigation zoom, no compass, and the
    ///     attribution moved clear of a speed badge at the bottom left.
    ///   - insets: space covered by your own panels: fitted areas and the follow camera keep clear of it.
    ///   - areaOutlineId: the id of an area to outline, such as a province or island the user picked
    ///     (`Place.isArea`). Nil: none. An area known only by a point draws nothing.
    ///   - onCameraIdle: called when the camera stops moving, also once after the map has loaded.
    ///   - onUserGesture: the user moved the map by hand, e.g. to leave a follow camera.
    ///   - hazards: show drivers' hazard reports (police, speed cameras, accidents...) around what
    ///     the map shows. Keep the ``HazardMapModel`` to add or update hazards. Nil: none. The key
    ///     needs the `hazards` scope.
    ///   - onHazardTap: the user tapped a hazard, e.g. to show a ``HazardDetailCard``.
    public init(
        initialCamera: MapCamera? = nil,
        markers: [MapMarker] = [],
        routes: [MapRoute] = [],
        puck: MapPuck? = nil,
        showsUserLocation: Bool = false,
        focus: MapFocus? = nil,
        follow: Bool = false,
        navigating: Bool = false,
        insets: UIEdgeInsets = .zero,
        areaOutlineId: String? = nil,
        onMapTap: ((LatLon) -> Void)? = nil,
        onMapLongPress: ((LatLon) -> Void)? = nil,
        onMarkerTap: ((String) -> Void)? = nil,
        onRouteTap: ((String) -> Void)? = nil,
        onCameraIdle: ((MapCamera) -> Void)? = nil,
        onUserGesture: (() -> Void)? = nil,
        hazards: HazardMapModel? = nil,
        onHazardTap: ((Hazard) -> Void)? = nil
    ) {
        self.showsHazards = hazards != nil
        self.hazards = hazards ?? HazardMapModel.unused
        self.onHazardTap = onHazardTap
        self.initialCamera = initialCamera
        self.markers = markers
        self.routes = routes
        self.puck = puck
        self.showsUserLocation = showsUserLocation
        self.focus = focus
        self.follow = follow
        self.navigating = navigating
        self.insets = insets
        self.areaOutlineId = areaOutlineId
        self.onMapTap = onMapTap
        self.onMapLongPress = onMapLongPress
        self.onMarkerTap = onMarkerTap
        self.onRouteTap = onRouteTap
        self.onCameraIdle = onCameraIdle
        self.onUserGesture = onUserGesture
    }

    private var hazardViewportIdle: (LatLon, Double, Double) -> Void {
        let model = hazards
        return { center, zoom, radiusKm in model.cameraIdle(center: center, zoom: zoom, visibleRadiusKm: radiusKm) }
    }

    public var body: some View {
        ZStack {
            MapRepresentable(
                styleJSON: style.state.styleJson,
                initialCamera: initialCamera,
                markers: markers,
                routes: routes,
                puck: puck ?? (showsUserLocation ? location.puck : nil),
                focus: focus,
                follow: follow,
                navigating: navigating,
                insets: insets,
                areaOutlineId: areaOutlineId,
                onMapTap: onMapTap,
                onMapLongPress: onMapLongPress,
                onMarkerTap: onMarkerTap,
                onRouteTap: onRouteTap,
                onCameraIdle: onCameraIdle,
                onUserGesture: onUserGesture,
                hazards: showsHazards && hazards.isVisible ? hazards.hazards : [],
                onHazardTap: onHazardTap,
                onViewportIdle: showsHazards ? hazardViewportIdle : nil
            )
            if let message = style.state.errorMessage {
                MapErrorCard(message: message)
            }
        }
        .onAppear {
            style.load()
            if showsUserLocation { location.start() }
            if showsHazards { hazards.start() }
        }
        .onDisappear {
            location.stop()
            if showsHazards { hazards.stop() }
        }
    }
}

/// The map style, loaded once.
final class MapStyleModel: ObservableObject {
    @Published private(set) var state: MapStyleState
    private let controller = Remaply.shared.createMapStyleController()
    private var watcher: RemaplyCore.Cancellable?

    init() {
        state = controller.state.value as! MapStyleState
        watcher = controller.watch { [weak self] in self?.state = $0 }
    }

    func load() { controller.load() }

    deinit {
        watcher?.cancel()
        controller.close()
    }
}

/// The device position for the blue dot, while the map is on screen.
final class UserLocationModel: ObservableObject {
    @Published private(set) var puck: MapPuck?
    private let location = DeviceLocation()

    init() {
        location.onFix = { [weak self] fix in
            self?.puck = MapPuck(location: fix.location, bearing: -1, accuracyM: fix.accuracyM)
        }
        location.onAuthorizationChange = { [weak self] granted in
            if granted { self?.location.start() }
        }
    }

    func start() { location.start() }
    func stop() { location.stop() }
}

struct MapErrorCard: View {
    let message: String

    var body: some View {
        Text(message)
            .foregroundStyle(.white)
            .padding(16)
            .background(Color(white: 0.2), in: RoundedRectangle(cornerRadius: 12))
            .padding(24)
    }
}

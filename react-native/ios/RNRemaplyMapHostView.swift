// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import SwiftUI
import UIKit

/// The SDK's `RemaplyMapView` (SwiftUI) in a UIView that React Native lays out. Props arrive as
/// properties, events leave through the `on...` blocks; used by both the Fabric component
/// (RNRemaplyMapViewComponentView.mm) and the old architecture's view manager.
@objc(RNRemaplyMapHostView)
public final class RNRemaplyMapHostView: UIView {
    @objc public var markersJson: String = "" {
        didSet { if markersJson != oldValue { model.markers = RemaplyBridge.shared.decodeMarkers(text: markersJson) } }
    }

    @objc public var routesJson: String = "" {
        didSet { if routesJson != oldValue { model.routes = RemaplyBridge.shared.decodeMapRoutes(text: routesJson) } }
    }

    /// The area to outline; empty: none.
    @objc public var areaOutlineId: String = "" {
        didSet { model.areaOutlineId = areaOutlineId.isEmpty ? nil : areaOutlineId }
    }

    @objc public var showsUserLocation: Bool = false {
        didSet { model.showsUserLocation = showsUserLocation }
    }

    /// Where the map opens; read when it first appears. A negative zoom keeps the SDK's default.
    @objc public var initialLat: Double = 0
    @objc public var initialLon: Double = 0
    @objc public var initialZoom: Double = -1

    @objc public var insetTop: Double = 0 { didSet { updateInsets() } }
    @objc public var insetRight: Double = 0 { didSet { updateInsets() } }
    @objc public var insetBottom: Double = 0 { didSet { updateInsets() } }
    @objc public var insetLeft: Double = 0 { didSet { updateInsets() } }

    @objc public var onMapPress: (([String: Any]) -> Void)?
    @objc public var onMapLongPress: (([String: Any]) -> Void)?
    @objc public var onMarkerPress: (([String: Any]) -> Void)?
    @objc public var onRoutePress: (([String: Any]) -> Void)?
    @objc public var onCameraIdle: (([String: Any]) -> Void)?
    @objc public var onUserGesture: (([String: Any]) -> Void)?

    private let model = HostedMapModel()
    private var hosting: UIHostingController<HostedMap>?

    @objc(flyToLat:lon:zoom:)
    public func flyTo(lat: Double, lon: Double, zoom: Double) {
        model.focus = MapFocus.Point(location: LatLon(lat: lat, lon: lon), zoom: zoom < 0 ? nil : KotlinDouble(value: zoom))
    }

    @objc(fitBoundsWithWest:south:east:north:)
    public func fitBounds(west: Double, south: Double, east: Double, north: Double) {
        model.focus = MapFocus.Area(bounds: MapBounds(west: west, south: south, east: east, north: north))
    }

    public override func didMoveToWindow() {
        super.didMoveToWindow()
        // Created once, when the props have arrived and the view is on screen.
        guard window != nil, hosting == nil else { return }
        if initialZoom >= 0 {
            model.initialCamera = MapCamera(center: LatLon(lat: initialLat, lon: initialLon), zoom: initialZoom, bearing: 0, pitch: 0)
        }
        let controller = UIHostingController(rootView: HostedMap(model: model, host: self))
        controller.view.backgroundColor = .clear
        remaplyEmbed(controller)
        hosting = controller
    }

    deinit {
        hosting?.remaplyUnembed()
    }

    public override func layoutSubviews() {
        super.layoutSubviews()
        hosting?.view.frame = bounds
    }

    private func updateInsets() {
        model.insets = UIEdgeInsets(top: insetTop, left: insetLeft, bottom: insetBottom, right: insetRight)
    }

    fileprivate static func coordinate(_ location: LatLon) -> [String: Any] {
        ["lat": location.lat, "lon": location.lon]
    }
}

final class HostedMapModel: ObservableObject {
    @Published var markers: [MapMarker] = []
    @Published var routes: [MapRoute] = []
    @Published var areaOutlineId: String?
    @Published var showsUserLocation = false
    @Published var focus: MapFocus?
    @Published var insets = UIEdgeInsets.zero
    var initialCamera: MapCamera?
}

struct HostedMap: View {
    @ObservedObject var model: HostedMapModel
    weak var host: RNRemaplyMapHostView?

    var body: some View {
        RemaplyMapView(
            initialCamera: model.initialCamera,
            markers: model.markers,
            routes: model.routes,
            showsUserLocation: model.showsUserLocation,
            focus: model.focus,
            insets: model.insets,
            areaOutlineId: model.areaOutlineId,
            onMapTap: { [weak host] in host?.onMapPress?(RNRemaplyMapHostView.coordinate($0)) },
            onMapLongPress: { [weak host] in host?.onMapLongPress?(RNRemaplyMapHostView.coordinate($0)) },
            onMarkerTap: { [weak host] in host?.onMarkerPress?(["id": $0]) },
            onRouteTap: { [weak host] in host?.onRoutePress?(["id": $0]) },
            onCameraIdle: { [weak host] camera in
                host?.onCameraIdle?([
                    "lat": camera.center.lat,
                    "lon": camera.center.lon,
                    "zoom": camera.zoom,
                    "bearing": camera.bearing,
                    "pitch": camera.pitch,
                ])
            },
            onUserGesture: { [weak host] in host?.onUserGesture?([:]) }
        )
        .ignoresSafeArea()
    }
}

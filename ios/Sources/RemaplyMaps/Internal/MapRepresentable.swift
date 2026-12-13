// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import MapLibre
import RemaplyCore
import SwiftUI
import UIKit

/// MapLibre's map view with the Remaply style and the SDK's sources and layers. The public view is
/// `RemaplyMapView`, which loads the style.
struct MapRepresentable: UIViewRepresentable {
    var styleJSON: String?
    /// Where the map opens; nil: `MapSettings.initialCamera`. Only read when the map is created.
    var initialCamera: MapCamera?
    var markers: [MapMarker] = []
    var routes: [MapRoute] = []
    var puck: MapPuck?
    var focus: MapFocus?
    /// Keep the camera on `puck`, rotated and tilted along its bearing (navigation).
    var follow = false
    /// Navigation mode: building numbers from the navigation camera's zoom
    /// (`MapSettings.NAVIGATION_LAYER_SUFFIX`), no compass, and the attribution moved clear of the
    /// speed badge.
    var navigating = false
    /// Space covered by the screen's panels: the map centres and fits routes in what is left.
    var insets = UIEdgeInsets.zero
    /// The area to outline (the `id` of a `Place` with `isArea`); nil: none.
    var areaOutlineId: String?
    var onMapTap: ((LatLon) -> Void)?
    var onMapLongPress: ((LatLon) -> Void)?
    var onMarkerTap: ((String) -> Void)?
    var onRouteTap: ((String) -> Void)?
    var onCameraIdle: ((MapCamera) -> Void)?
    /// The user moved the map by hand: for leaving the follow camera.
    var onUserGesture: (() -> Void)?
    var hazards: [Hazard] = []
    var onHazardTap: ((Hazard) -> Void)?
    /// The camera stopped: its centre, zoom, and how far (km) the screen's corners reach.
    var onViewportIdle: ((LatLon, Double, Double) -> Void)?

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> MLNMapView {
        MapLibreSetup.ensure()
        // An empty style until the Remaply style has loaded, instead of MapLibre's demo style.
        let view = MLNMapView(frame: .zero, styleJSON: Coordinator.placeholderStyle)
        let initial = initialCamera ?? MapSettings.shared.initialCamera
        view.setCenter(
            CLLocationCoordinate2D(latitude: initial.center.lat, longitude: initial.center.lon),
            zoomLevel: initial.zoom,
            animated: false
        )
        view.delegate = context.coordinator
        view.logoView.isHidden = true
        view.automaticallyAdjustsContentInset = false
        view.compassViewPosition = .topRight
        context.coordinator.attach(to: view)
        return view
    }

    func updateUIView(_ view: MLNMapView, context: Context) {
        context.coordinator.update(self)
    }

    final class Coordinator: NSObject, MLNMapViewDelegate {
        static let followPitch = CGFloat(NavigationCamera.shared.TILT)

        static let placeholderStyle =
            ##"{"version":8,"sources":{},"layers":[{"id":"background","type":"background","paint":{"background-color":"#e9eef0"}}]}"##

        private weak var mapView: MLNMapView?
        private var props: MapRepresentable?
        private var loadedStyleJSON: String?
        private var styleReady = false
        private var lastFocus: MapFocus?
        private var lastFocusAt = Date.distantPast
        private var lastInsets = UIEdgeInsets.zero
        private var following = false
        private var appliedMarkers: [MapMarker] = []
        private var appliedRoutes: [MapRoute] = []
        private var appliedHazards: [Hazard] = []
        private var appliedPuck: MapPuck?
        // The puck glides between fixes (see `PuckAnimator`), drawn by a display link while it moves.
        private let puckAnimator = PuckAnimator(
            minDurationMs: PuckAnimator.companion.MIN_DURATION_MS,
            maxDurationMs: PuckAnimator.companion.MAX_DURATION_MS,
            snapDistanceM: PuckAnimator.companion.SNAP_DISTANCE_M,
            snapTurnDeg: PuckAnimator.companion.SNAP_TURN_DEG
        )
        private var drawnPuck: MapPuck?
        private var puckNeedsDraw = true
        private var displayLink: CADisplayLink?

        deinit { displayLink?.invalidate() }
        private var appliedAreaOutlineId: String?
        private var appliedNavigating: Bool?

        func attach(to view: MLNMapView) {
            mapView = view
            let tap = UITapGestureRecognizer(target: self, action: #selector(handleTap(_:)))
            for recognizer in view.gestureRecognizers ?? [] {
                if let other = recognizer as? UITapGestureRecognizer, other.numberOfTapsRequired == 2 {
                    tap.require(toFail: other)
                }
            }
            view.addGestureRecognizer(tap)
            view.addGestureRecognizer(UILongPressGestureRecognizer(target: self, action: #selector(handleLongPress(_:))))
        }

        func update(_ props: MapRepresentable) {
            self.props = props
            guard let view = mapView else { return }
            if let json = props.styleJSON, json != loadedStyleJSON {
                loadedStyleJSON = json
                styleReady = false
                view.styleJSON = json
            }
            guard styleReady else { return }
            apply(props, to: view)
        }

        private func apply(_ props: MapRepresentable, to view: MLNMapView) {
            if props.markers != appliedMarkers { setMarkers(props.markers); appliedMarkers = props.markers }
            if props.routes != appliedRoutes { setRoutes(props.routes); appliedRoutes = props.routes }
            if props.hazards != appliedHazards { setHazards(props.hazards); appliedHazards = props.hazards }
            // For a new puck, the length of its glide; for the same one, what is left of it.
            let glideMs = puckAnimator.update(puck: props.puck, nowMs: Self.nowMs())
            let puckChanged = props.puck != appliedPuck
            if puckChanged { appliedPuck = props.puck; drawPuckFrame() }
            if props.areaOutlineId != appliedAreaOutlineId {
                view.style?.setAreaOutline(props.areaOutlineId)
                appliedAreaOutlineId = props.areaOutlineId
            }
            if props.navigating != appliedNavigating {
                setNavigationLabels(props.navigating, in: view)
                view.compassView.compassVisibility = props.navigating ? .hidden : .adaptive
                // While navigating, beside the speed badge at the bottom left.
                view.attributionButtonMargins = CGPoint(x: props.navigating ? 108 : 8, y: 8)
                appliedNavigating = props.navigating
            }
            let insetsChanged = props.insets != lastInsets
            let followChanged = following != (props.follow && props.puck != nil)
            if insetsChanged || followChanged {
                lastInsets = props.insets
                view.setContentInset(contentInset(props, view), animated: false, completionHandler: nil)
                view.compassViewMargins = CGPoint(x: 8, y: 8)
            }
            // Only for a new fix or a new layout: another update would restart the camera's glide.
            if puckChanged || insetsChanged || followChanged {
                follow(props.follow ? props.puck : nil, glideMs: glideMs, in: view)
            }
            if let focus = props.focus {
                // A point is flown to once; an area is fitted again when the panels change size. A
                // new inset also cancels a fly-to still running (a card appears with the place it
                // flies to), so a point focused just before is flown to again.
                let recent = Date().timeIntervalSince(lastFocusAt) < 1.5
                if focus !== lastFocus || (insetsChanged && (focus is MapFocus.Area || recent)) {
                    if focus !== lastFocus { lastFocusAt = Date() }
                    lastFocus = focus
                    apply(focus, to: view)
                }
            }
        }

        /// While following, the puck sits low on the screen so the road ahead is visible.
        private func contentInset(_ props: MapRepresentable, _ view: MLNMapView) -> UIEdgeInsets {
            var insets = props.insets
            if props.follow && props.puck != nil {
                let free = view.bounds.height - insets.top - insets.bottom
                insets.top += max(0, free * CGFloat(NavigationCamera.shared.PUCK_OFFSET))
            }
            return insets
        }

        private func apply(_ focus: MapFocus, to view: MLNMapView) {
            if following { return }
            if let point = focus as? MapFocus.Point {
                let zoom = point.zoom?.doubleValue ?? max(view.zoomLevel, 15)
                view.setCenter(point.location.coordinate, zoomLevel: zoom, direction: view.direction, animated: true)
            } else if let area = focus as? MapFocus.Area {
                let b = area.bounds
                if b.east - b.west < 1e-6 && b.north - b.south < 1e-6 {
                    view.setCenter(CLLocationCoordinate2D(latitude: b.south, longitude: b.west), zoomLevel: 15, animated: true)
                    return
                }
                let bounds = MLNCoordinateBounds(
                    sw: CLLocationCoordinate2D(latitude: b.south, longitude: b.west),
                    ne: CLLocationCoordinate2D(latitude: b.north, longitude: b.east)
                )
                // Fitted for a flat, north-up map: fitted for the current (maybe tilted, rotated
                // navigation) camera it would not fit once flattened.
                let flat = MLNMapCamera(lookingAtCenter: view.centerCoordinate, altitude: view.camera.altitude, pitch: 0, heading: 0)
                let camera = view.camera(flat, fitting: bounds, edgePadding: UIEdgeInsets(top: 32, left: 32, bottom: 32, right: 32))
                // Not closer than street level, as `maxZoom: 16` in the web app. Clamped in the camera
                // itself, not in a completion handler: an interrupted animation still runs its
                // handler, which would then cancel the fit that interrupted it.
                let streetLevel = MLNAltitudeForZoomLevel(16, 0, camera.centerCoordinate.latitude, view.bounds.size)
                camera.altitude = max(camera.altitude, streetLevel)
                view.setCamera(camera, withDuration: 0.8, animationTimingFunction: nil)
            }
        }

        /// Keep the camera on `puck`, gliding over `glideMs` like the puck; nil leaves the follow camera.
        private func follow(_ puck: MapPuck?, glideMs: Int64, in view: MLNMapView) {
            guard let puck else {
                if following {
                    following = false
                    let camera = view.camera
                    camera.pitch = 0
                    camera.heading = 0
                    view.setCamera(camera, animated: true)
                }
                return
            }
            let heading = puck.bearing >= 0 ? puck.bearing : view.direction
            let first = !following
            following = true
            // On iOS the camera's altitude sets the zoom; work it out for the navigation zoom at this tilt.
            let coordinate = puck.location.coordinate
            let zoom = NavigationCamera.shared.zoom(speedMps: puck.speedMps)
            let camera = MLNMapCamera(
                lookingAtCenter: coordinate,
                altitude: MLNAltitudeForZoomLevel(zoom, Self.followPitch, coordinate.latitude, view.bounds.size),
                pitch: Self.followPitch,
                heading: heading
            )
            // Linear and as long as the puck's glide, so the two move together and the puck stays
            // still on screen. A puck that jumped (a reroute) still gets a short camera glide.
            let glide = glideMs > 0 ? Double(glideMs) / 1000 : 1.0
            view.setCamera(camera, withDuration: first ? 0.8 : glide, animationTimingFunction: CAMediaTimingFunction(name: first ? .easeInEaseOut : .linear))
        }

        // MARK: Sources and layers

        private func source(_ id: String) -> MLNShapeSource? {
            mapView?.style?.source(withIdentifier: id) as? MLNShapeSource
        }

        private func setMarkers(_ markers: [MapMarker]) {
            // The active marker last, so it is drawn above the others.
            let features: [MLNPointFeature] = markers.sorted { !$0.active && $1.active }.map { marker in
                let feature = MLNPointFeature()
                feature.coordinate = marker.location.coordinate
                feature.attributes = ["id": marker.id, "active": marker.active, "variant": marker.variant.name.lowercased()]
                return feature
            }
            source(Ids.markers)?.shape = MLNShapeCollectionFeature(shapes: features)
        }

        private func setRoutes(_ routes: [MapRoute]) {
            // The active route last, so it is drawn on top.
            let features: [MLNPolylineFeature] = routes.sorted { !$0.active && $1.active }.compactMap { route in
                var coordinates = MapGeometry.shared.unwrapLongitudes(points: route.points).map(\.coordinate)
                guard coordinates.count >= 2 else { return nil }
                let feature = MLNPolylineFeature(coordinates: &coordinates, count: UInt(coordinates.count))
                feature.attributes = ["id": route.id, "active": route.active]
                return feature
            }
            source(Ids.routes)?.shape = MLNShapeCollectionFeature(shapes: features)
        }

        /// Hazard pins: each type's badge, faded while a partner report is unconfirmed.
        private func setHazards(_ hazards: [Hazard]) {
            guard let style = mapView?.style else { return }
            let features: [MLNPointFeature] = hazards.map { hazard in
                let image = Ids.hazardImagePrefix + hazardIconName(type: hazard.type, subtype: hazard.subtype)
                if style.image(forName: image) == nil {
                    style.setImage(MapImages.hazard(hazard.icon), forName: image)
                }
                let feature = MLNPointFeature()
                feature.coordinate = hazard.location.coordinate
                feature.attributes = ["id": hazard.id, "image": image, "confirmed": hazard.confirmed]
                return feature
            }
            source(Ids.hazards)?.shape = MLNShapeCollectionFeature(shapes: features)
        }

        private static func nowMs() -> Int64 { Int64(CACurrentMediaTime() * 1000) }

        /// Draw the puck where its glide is now, and keep the display link running while it moves.
        fileprivate func drawPuckFrame() {
            let now = Self.nowMs()
            // Not on screen: no frames, the puck goes straight to the latest fix.
            let visible = mapView?.window != nil
            let puck = visible ? puckAnimator.puckAt(nowMs: now) : puckAnimator.target
            if puckNeedsDraw || puck != drawnPuck {
                puckNeedsDraw = false
                drawnPuck = puck
                drawPuck(puck)
            }
            let moving = visible && puckAnimator.isAnimating(nowMs: now)
            if moving && displayLink == nil {
                let link = CADisplayLink(target: DisplayLinkTarget(self), selector: #selector(DisplayLinkTarget.tick))
                link.add(to: .main, forMode: .common)
                displayLink = link
            }
            displayLink?.isPaused = !moving
        }

        private func drawPuck(_ puck: MapPuck?) {
            var features: [MLNPointFeature] = []
            if let puck {
                let feature = MLNPointFeature()
                feature.coordinate = puck.location.coordinate
                feature.attributes = [
                    "image": puck.bearing >= 0 ? Ids.puckArrow : Ids.puckDot,
                    "bearing": max(puck.bearing, 0),
                ]
                features.append(feature)
            }
            source(Ids.puck)?.shape = MLNShapeCollectionFeature(shapes: features)
        }

        /// Swap the building and building-number layers for their navigation copies, or back.
        private func setNavigationLabels(_ on: Bool, in view: MLNMapView) {
            view.style?.setNavigationLabels(on)
        }

        private func addAppLayers(to style: MLNStyle) {
            style.setImage(MapImages.pin(color: MapImages.markerColor), forName: Ids.pin)
            style.setImage(MapImages.pin(color: MapImages.activeMarkerColor), forName: Ids.pinActive)
            style.setImage(MapImages.puckArrow(), forName: Ids.puckArrow)
            style.setImage(MapImages.puckDot(), forName: Ids.puckDot)
            let routes = MLNShapeSource(identifier: Ids.routes, shape: nil, options: nil)
            let markers = MLNShapeSource(identifier: Ids.markers, shape: nil, options: nil)
            let puck = MLNShapeSource(identifier: Ids.puck, shape: nil, options: nil)
            style.addSource(routes)
            style.addSource(markers)
            style.addSource(puck)
            let hazards = MLNShapeSource(identifier: Ids.hazards, shape: nil, options: nil)
            style.addSource(hazards)

            // Route lines under the first label layer, so street names stay readable, as in the web app.
            let casing = MLNLineStyleLayer(identifier: Ids.routeCasing, source: routes)
            casing.lineColor = NSExpression(format: "TERNARY(active == YES, %@, %@)", UIColor(rgb: 0x0B57D0), UIColor(rgb: 0x8F9DB3))
            casing.lineWidth = NSExpression(format: "mgl_interpolate:withCurveType:parameters:stops:($zoomLevel, 'linear', nil, %@)", [8: 5, 12: 8, 16: 14])
            let line = MLNLineStyleLayer(identifier: Ids.routeLine, source: routes)
            line.lineColor = NSExpression(format: "TERNARY(active == YES, %@, %@)", UIColor(rgb: 0x1A73E8), UIColor(rgb: 0xC5D2E6))
            line.lineWidth = NSExpression(format: "mgl_interpolate:withCurveType:parameters:stops:($zoomLevel, 'linear', nil, %@)", [8: 3, 12: 5.5, 16: 10])
            for layer in [casing, line] {
                layer.lineCap = NSExpression(forConstantValue: "round")
                layer.lineJoin = NSExpression(forConstantValue: "round")
                if let firstSymbol = style.layers.first(where: { $0 is MLNSymbolStyleLayer }) {
                    style.insertLayer(layer, below: firstSymbol)
                } else {
                    style.addLayer(layer)
                }
            }

            // Hazards above the route, below the trip's own markers and the puck.
            let hazardPins = MLNSymbolStyleLayer(identifier: Ids.hazardPins, source: hazards)
            hazardPins.iconImageName = NSExpression(forKeyPath: "image")
            hazardPins.iconOpacity = NSExpression(format: "TERNARY(confirmed == YES, 1, 0.55)")
            hazardPins.iconPitchAlignment = NSExpression(forConstantValue: "viewport")
            hazardPins.iconAllowsOverlap = NSExpression(forConstantValue: true)
            hazardPins.iconIgnoresPlacement = NSExpression(forConstantValue: true)
            style.addLayer(hazardPins)

            // Start and stops: rings, so they read differently from the destination pin.
            let rings = MLNCircleStyleLayer(identifier: Ids.markerRings, source: markers)
            rings.predicate = NSPredicate(format: "variant != 'pin'")
            rings.circleRadius = NSExpression(format: "TERNARY(variant == 'origin', 7, 5)")
            rings.circleColor = NSExpression(forConstantValue: UIColor.white)
            rings.circleStrokeWidth = NSExpression(forConstantValue: 3)
            rings.circleStrokeColor = NSExpression(format: "TERNARY(variant == 'origin', %@, %@)", UIColor(rgb: 0x1F1F1F), UIColor(rgb: 0x5F6670))
            style.addLayer(rings)

            let pins = MLNSymbolStyleLayer(identifier: Ids.markerPins, source: markers)
            pins.predicate = NSPredicate(format: "variant == 'pin'")
            pins.iconImageName = NSExpression(format: "TERNARY(active == YES, %@, %@)", Ids.pinActive, Ids.pin)
            pins.iconAnchor = NSExpression(forConstantValue: "bottom")
            pins.iconAllowsOverlap = NSExpression(forConstantValue: true)
            pins.iconIgnoresPlacement = NSExpression(forConstantValue: true)
            style.addLayer(pins)

            let puckLayer = MLNSymbolStyleLayer(identifier: Ids.puckLayer, source: puck)
            puckLayer.iconImageName = NSExpression(forKeyPath: "image")
            puckLayer.iconRotation = NSExpression(forKeyPath: "bearing")
            puckLayer.iconRotationAlignment = NSExpression(forConstantValue: "map")
            // Turned with the map, so the arrow points along the road, but facing the screen when
            // the map is tilted, so the puck stands up instead of lying flat on the road.
            puckLayer.iconPitchAlignment = NSExpression(forConstantValue: "viewport")
            puckLayer.iconAllowsOverlap = NSExpression(forConstantValue: true)
            puckLayer.iconIgnoresPlacement = NSExpression(forConstantValue: true)
            style.addLayer(puckLayer)
        }

        // MARK: MLNMapViewDelegate

        func mapView(_ mapView: MLNMapView, didFinishLoading style: MLNStyle) {
            // The placeholder style also finishes loading: only the real one gets the app's layers.
            guard loadedStyleJSON != nil else { return }
            addAppLayers(to: style)
            styleReady = true
            appliedMarkers = []
            appliedRoutes = []
            appliedHazards = []
            appliedPuck = nil
            puckNeedsDraw = true
            appliedAreaOutlineId = nil
            appliedNavigating = nil
            lastInsets = .zero
            if let props { apply(props, to: mapView) }
        }

        func mapView(_ mapView: MLNMapView, regionWillChangeWith reason: MLNCameraChangeReason, animated: Bool) {
            let gestures: MLNCameraChangeReason = [.gesturePan, .gesturePinch, .gestureRotate, .gestureZoomIn, .gestureZoomOut, .gestureTilt, .gestureOneFingerZoom]
            if !reason.intersection(gestures).isEmpty { props?.onUserGesture?() }
        }

        func mapView(_ mapView: MLNMapView, regionDidChangeAnimated animated: Bool) {
            let center = mapView.centerCoordinate
            let centre = LatLon(lat: center.latitude, lon: Geo.shared.wrapLon(lon: center.longitude))
            props?.onCameraIdle?(MapCamera(
                center: centre,
                zoom: mapView.zoomLevel,
                bearing: mapView.direction,
                pitch: Double(mapView.camera.pitch)
            ))
            if let onViewportIdle = props?.onViewportIdle {
                // How far the screen's corners reach: what a hazard fetch must cover.
                let corner = mapView.convert(CGPoint.zero, toCoordinateFrom: mapView)
                let radiusKm = Geo.shared.distanceM(a: centre, b: LatLon(corner)) / 1000
                onViewportIdle(centre, mapView.zoomLevel, radiusKm)
            }
        }

        // MARK: Gestures

        @objc private func handleTap(_ gesture: UITapGestureRecognizer) {
            guard let view = mapView, gesture.state == .ended, styleReady else { return }
            let point = gesture.location(in: view)
            if let id = featureId(at: point, in: view, layers: [Ids.markerPins, Ids.markerRings]) {
                props?.onMarkerTap?(id)
                return
            }
            if let onHazardTap = props?.onHazardTap,
               let id = featureId(at: point, in: view, layers: [Ids.hazardPins]),
               let hazard = props?.hazards.first(where: { $0.id == id }) {
                onHazardTap(hazard)
                return
            }
            if let onRouteTap = props?.onRouteTap, let id = featureId(at: point, in: view, layers: [Ids.routeCasing, Ids.routeLine]) {
                onRouteTap(id)
                return
            }
            props?.onMapTap?(latLon(at: point, in: view))
        }

        @objc private func handleLongPress(_ gesture: UILongPressGestureRecognizer) {
            guard let view = mapView, gesture.state == .began else { return }
            props?.onMapLongPress?(latLon(at: gesture.location(in: view), in: view))
        }

        private func featureId(at point: CGPoint, in view: MLNMapView, layers: Set<String>) -> String? {
            let rect = CGRect(x: point.x - 14, y: point.y - 14, width: 28, height: 28)
            return view.visibleFeatures(in: rect, styleLayerIdentifiers: layers)
                .lazy.compactMap { $0.attribute(forKey: "id") as? String }.first
        }

        private func latLon(at point: CGPoint, in view: MLNMapView) -> LatLon {
            let coordinate = view.convert(point, toCoordinateFrom: view)
            return LatLon(lat: coordinate.latitude, lon: Geo.shared.wrapLon(lon: coordinate.longitude))
        }
    }

    private enum Ids {
        static let routes = "app-routes"
        static let markers = "app-markers"
        static let puck = "app-puck"
        static let routeCasing = "app-route-casing"
        static let routeLine = "app-route-line"
        static let markerRings = "app-marker-rings"
        static let markerPins = "app-marker-pins"
        static let puckLayer = "app-puck-layer"
        static let pin = "app-pin"
        static let pinActive = "app-pin-active"
        static let puckArrow = "app-puck-arrow"
        static let puckDot = "app-puck-dot"
        static let hazards = "app-hazards"
        static let hazardPins = "app-hazard-pins"
        static let hazardImagePrefix = "app-hazard-"
    }
}

public extension LatLon {
    /// This point for Core Location and MapKit.
    var coordinate: CLLocationCoordinate2D { CLLocationCoordinate2D(latitude: lat, longitude: lon) }

    /// A point from Core Location or MapKit.
    convenience init(_ coordinate: CLLocationCoordinate2D) {
        self.init(lat: coordinate.latitude, lon: coordinate.longitude)
    }
}

extension UIColor {
    convenience init(rgb: UInt32) {
        self.init(
            red: CGFloat((rgb >> 16) & 0xFF) / 255,
            green: CGFloat((rgb >> 8) & 0xFF) / 255,
            blue: CGFloat(rgb & 0xFF) / 255,
            alpha: 1
        )
    }
}

/// Marker and puck images, drawn in code so the style needs no sprite of its own.
enum MapImages {
    static let markerColor = UIColor(rgb: 0x1A73E8)
    static let activeMarkerColor = UIColor(rgb: 0xD93025)

    /// A map pin: a circle with a point at the bottom, the anchor.
    static func pin(color: UIColor) -> UIImage {
        let size = CGSize(width: 28, height: 40)
        return UIGraphicsImageRenderer(size: size).image { _ in
            let r: CGFloat = 13
            let center = CGPoint(x: size.width / 2, y: 1 + r)
            let path = UIBezierPath()
            path.addArc(withCenter: center, radius: r, startAngle: .pi * 150 / 180, endAngle: .pi * 30 / 180, clockwise: true)
            path.addLine(to: CGPoint(x: size.width / 2, y: size.height - 1))
            path.close()
            color.setFill()
            path.fill()
            UIColor.black.withAlphaComponent(0.2).setStroke()
            path.lineWidth = 1
            path.stroke()
            UIColor.white.setFill()
            UIBezierPath(ovalIn: CGRect(x: center.x - r * 0.38, y: center.y - r * 0.38, width: r * 0.76, height: r * 0.76)).fill()
        }
    }

    /// The navigation puck: a raised blue disc in a white rim with a white arrow pointing up (north
    /// before rotation). Shaded as if lit from above, with a soft shadow and a visible edge, so it
    /// reads as standing on the map rather than painted on it. The same as on Android (`MapImages.kt`).
    static func puckArrow() -> UIImage {
        let size: CGFloat = 52
        return UIGraphicsImageRenderer(size: CGSize(width: size, height: size)).image { context in
            let cg = context.cgContext
            let c = size / 2
            puckDisc(cg, center: c, ring: 20, disc: 16.5)
            // A raised chevron: the left face lit, the right face in shade, split along the ridge.
            let tip = CGPoint(x: c, y: c - 11), right = CGPoint(x: c + 8.5, y: c + 9)
            let notch = CGPoint(x: c, y: c + 4.5), left = CGPoint(x: c - 8.5, y: c + 9)
            let outline = UIBezierPath()
            outline.move(to: tip); outline.addLine(to: right); outline.addLine(to: notch); outline.addLine(to: left); outline.close()
            cg.saveGState()
            cg.setShadow(offset: CGSize(width: 0, height: 1), blur: 1.5, color: UIColor.black.withAlphaComponent(0.33).cgColor)
            UIColor.white.setFill()
            outline.fill()
            cg.restoreGState()
            let shade = UIBezierPath()
            shade.move(to: tip); shade.addLine(to: right); shade.addLine(to: notch); shade.close()
            arrowShade.setFill()
            shade.fill()
        }
    }

    /// A hazard badge at map size, 34 pt like the Remaply app's pins.
    static func hazard(_ badge: UIImage) -> UIImage {
        let size = CGSize(width: 34, height: 34)
        return UIGraphicsImageRenderer(size: size).image { _ in badge.draw(in: CGRect(origin: .zero, size: size)) }
    }

    /// The user's position without a direction: the same raised blue dot in a white rim.
    static func puckDot() -> UIImage {
        let size: CGFloat = 30
        return UIGraphicsImageRenderer(size: CGSize(width: size, height: size)).image { context in
            puckDisc(context.cgContext, center: size / 2, ring: 11, disc: 7.5)
        }
    }

    private static let puckLight = UIColor(rgb: 0x5B9CF2)
    private static let puckDark = UIColor(rgb: 0x1557B0)
    private static let rimShade = UIColor(rgb: 0xDCE3EC)
    private static let edgeColor = UIColor(rgb: 0xAEB9C7)
    private static let arrowShade = UIColor(rgb: 0xCFDCEE)

    /// Shadow, edge, rim and disc, centred at (`center`, `center`).
    private static func puckDisc(_ cg: CGContext, center c: CGFloat, ring: CGFloat, disc: CGFloat) {
        let space = CGColorSpaceCreateDeviceRGB()
        func circle(_ cy: CGFloat, _ r: CGFloat) -> CGRect { CGRect(x: c - r, y: cy - r, width: 2 * r, height: 2 * r) }
        // The edge: the rim seen from the side, 1.5 pt below it, casting a soft shadow.
        cg.saveGState()
        cg.setShadow(offset: CGSize(width: 0, height: 2), blur: 3.5, color: UIColor.black.withAlphaComponent(0.4).cgColor)
        cg.setFillColor(edgeColor.cgColor)
        cg.fillEllipse(in: circle(c + 1.5, ring))
        cg.restoreGState()
        // The rim, a little darker towards the bottom.
        cg.saveGState()
        cg.addEllipse(in: circle(c, ring))
        cg.clip()
        let rim = CGGradient(colorsSpace: space, colors: [UIColor.white.cgColor, rimShade.cgColor] as CFArray, locations: [0, 1])!
        cg.drawLinearGradient(rim, start: CGPoint(x: c, y: c - ring), end: CGPoint(x: c, y: c + ring), options: [])
        cg.restoreGState()
        // The disc, lit from above.
        cg.saveGState()
        cg.addEllipse(in: circle(c, disc))
        cg.clip()
        let lit = CGGradient(
            colorsSpace: space,
            colors: [puckLight.cgColor, markerColor.cgColor, puckDark.cgColor] as CFArray,
            locations: [0, 0.5, 1]
        )!
        let light = CGPoint(x: c, y: c - disc * 0.6)
        cg.drawRadialGradient(lit, startCenter: light, startRadius: 0, endCenter: light, endRadius: disc * 1.6, options: [.drawsAfterEndLocation])
        cg.restoreGState()
    }
}

/// The display link's target: it holds the coordinator weakly, as a display link retains its target.
private final class DisplayLinkTarget: NSObject {
    private weak var coordinator: MapRepresentable.Coordinator?
    init(_ coordinator: MapRepresentable.Coordinator) { self.coordinator = coordinator }
    @objc func tick() { coordinator?.drawPuckFrame() }
}

// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import CoreLocation
import RemaplyCore
import SwiftUI

/// A full-screen turn-by-turn navigation screen: maneuver banner, voice instructions, a camera that
/// follows the user, automatic rerouting and an arrival card.
///
/// ```swift
/// .fullScreenCover(isPresented: $navigating) {
///     RemaplyNavigationView(
///         destination: Waypoint(name: "CWM Hospital", coordinate: hospital),
///         onExit: { navigating = false }
///     )
/// }
/// ```
///
/// The app needs `NSLocationWhenInUseUsageDescription` in Info.plist (except for simulated drives
/// with an `origin`). The view asks for permission when needed. For guidance in the background, add
/// `location` and `audio` to `UIBackgroundModes`.
public struct RemaplyNavigationView: View {
    @StateObject private var model: NavigationModel

    /// Navigate to `destination`, routing from the user's position (or `origin`).
    ///
    /// - Parameters:
    ///   - origin: start here instead of the user's position. With `simulate`, no location permission
    ///     is needed at all.
    ///   - simulate: drive the route by itself instead of following GPS: for demos and testing.
    ///   - onExit: the user closed navigation (the X button, or Done after arriving).
    ///   - onArrive: the user reached `destination`.
    ///   - onStateChange: each change of the navigation session: progress along the route,
    ///     rerouting, arrival. For apps that show or record progress outside the screen.
    ///   - backgroundNavigation: keep guiding while the app is in the background (screen locked,
    ///     another app open). Needs `location` and `audio` in the app's `UIBackgroundModes`;
    ///     without them, guidance pauses in the background as before.
    ///   - hazards: show drivers' hazard reports on the route and warn about them (speed cameras,
    ///     police...). The key needs the `hazards` scope; without it the screen carries on without.
    ///   - hazardReporting: a button to report a hazard where the driver is. Needs `hazards_write`.
    ///   - onHazardReported: the user reported a hazard: for apps that thank or reward them.
    public init(
        destination: Waypoint,
        origin: CLLocationCoordinate2D? = nil,
        profile: TravelProfile = .default,
        simulate: Bool = false,
        backgroundNavigation: Bool = true,
        hazards: Bool = true,
        hazardReporting: Bool = true,
        onExit: @escaping () -> Void,
        onArrive: (() -> Void)? = nil,
        onStateChange: ((NavigationState) -> Void)? = nil,
        onHazardReported: ((Hazard) -> Void)? = nil
    ) {
        _model = StateObject(wrappedValue: NavigationModel(
            plan: .destination(destination, origin: origin.map(LatLon.init)),
            profile: profile,
            simulate: simulate,
            background: backgroundNavigation,
            onExit: onExit,
            onArrive: onArrive,
            onStateChange: onStateChange,
            hazards: NavigationModel.HazardOptions(shown: hazards, reporting: hazardReporting, onReported: onHazardReported)
        ))
    }

    /// Navigate along `route`, for example one picked from ``RemaplySDK/routes(from:to:via:profile:alternatives:)``.
    /// `waypoints` are the start, then the stops and destination of the route, in order.
    /// `onStateChange` reports each change of the session, as in the other initializer.
    public init(
        route: Route,
        waypoints: [Waypoint],
        profile: TravelProfile = .default,
        simulate: Bool = false,
        backgroundNavigation: Bool = true,
        hazards: Bool = true,
        hazardReporting: Bool = true,
        onExit: @escaping () -> Void,
        onArrive: (() -> Void)? = nil,
        onStateChange: ((NavigationState) -> Void)? = nil,
        onHazardReported: ((Hazard) -> Void)? = nil
    ) {
        _model = StateObject(wrappedValue: NavigationModel(
            plan: .route(route, waypoints: waypoints),
            profile: profile,
            simulate: simulate,
            background: backgroundNavigation,
            onExit: onExit,
            onArrive: onArrive,
            onStateChange: onStateChange,
            hazards: NavigationModel.HazardOptions(shown: hazards, reporting: hazardReporting, onReported: onHazardReported)
        ))
    }

    @StateObject private var style = MapStyleModel()
    @State private var topInset: CGFloat = 0
    @State private var bottomPanelTop: CGFloat = 0
    @State private var mapHeight: CGFloat = 0
    @State private var overlayBottom: CGFloat = 0

    public var body: some View {
        let state = model.state
        let arrived = state.status == .arrived
        ZStack {
            MapRepresentable(
                styleJSON: style.state.styleJson,
                markers: markers(state),
                routes: state.remainingLine.count >= 2 ? [MapRoute(id: "navigation", points: state.remainingLine, active: true)] : [],
                puck: state.puck,
                follow: model.following && state.puck != nil,
                navigating: true,
                insets: UIEdgeInsets(top: topInset, left: 0, bottom: max(0, mapHeight - bottomPanelTop), right: 0),
                onUserGesture: { if !arrived { model.following = false } },
                hazards: model.hazards.shown ? state.hazardsAhead.map(\.hazard) : [],
                onHazardTap: { model.selectedHazard = $0.id }
            )
            .ignoresSafeArea()
            .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { mapHeight = $0 }

            switch model.setup {
            case .ready:
                VStack(spacing: 0) {
                    ManeuverBanner(state: state)
                        .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { topInset = $0 }
                    // Below the banner, not counted in its size, so a warning does not move the camera.
                    if !arrived {
                        HStack(alignment: .top, spacing: 12) {
                            if let alert = model.shownAlert(state) {
                                HazardAlertCard(
                                    ahead: alert.hazard,
                                    onVote: { model.vote(alert.hazard.hazard, $0); model.dismissedAlert = alert.hazard.hazard.id },
                                    onDismiss: { model.dismissedAlert = alert.hazard.hazard.id }
                                )
                            } else {
                                Spacer(minLength: 0)
                            }
                            VStack(spacing: 12) {
                                MapRoundButton(
                                    symbol: state.isMuted ? "speaker.slash.fill" : "speaker.wave.2.fill",
                                    label: state.isMuted ? "Unmute" : "Mute"
                                ) { model.setMuted(!state.isMuted) }
                                if model.hazards.reporting && state.puck != nil {
                                    MapRoundButton(symbol: "exclamationmark.triangle.fill", label: "Report a hazard") { model.reporting = true }
                                }
                            }
                        }
                        .padding(.leading, 12)
                        .padding(.trailing, 16)
                        .padding(.top, 16)
                    }
                    Spacer(minLength: 0)
                    NavigationSheet(state: state, onExit: model.exit)
                        .overlay(alignment: .top) {
                            if !arrived {
                                // On top of the sheet: the badge's height plus a gap above its top edge.
                                HStack(alignment: .bottom) {
                                    if state.speedKmh >= 0 { SpeedBadge(speedKmh: state.speedKmh) }
                                    Spacer()
                                    if !model.following { RecenterButton { model.following = true } }
                                }
                                .padding(.horizontal, 12)
                                .frame(height: 88, alignment: .bottom)
                                .offset(y: -(88 + 16))
                            }
                        }
                        .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).minY } action: { bottomPanelTop = $0 }
                }
                .sheet(isPresented: $model.reporting) {
                    HazardReportPicker(onReport: model.report, onDismiss: { model.reporting = false })
                        .presentationDetents([.medium, .large])
                }
                // Above the sheet and the speed badge: a tapped hazard, and short notices.
                VStack(spacing: 10) {
                    Spacer(minLength: 0)
                    if let id = model.selectedHazard, let ahead = state.hazardsAhead.first(where: { $0.hazard.id == id }) {
                        HazardDetailCard(
                            hazard: ahead.hazard,
                            distanceM: ahead.distanceM,
                            onVote: { model.vote(ahead.hazard, $0); model.selectedHazard = nil },
                            onClose: { model.selectedHazard = nil }
                        )
                    }
                    if let notice = model.notice {
                        Text(notice)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Color(.systemBackground))
                            .padding(.horizontal, 18)
                            .padding(.vertical, 10)
                            .background(Color(.label), in: Capsule())
                    }
                }
                .padding(.horizontal, 12)
                // Measured from this layer's own bottom edge (the safe area's), not the screen's.
                .padding(.bottom, max(0, overlayBottom - bottomPanelTop) + 12)
                .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { overlayBottom = $0 }
            case .locating, .routing, .failed:
                SetupCard(setup: model.setup, onRetry: model.retry, onExit: model.exit)
            }

            if let message = style.state.errorMessage { MapErrorCard(message: message) }
        }
        .onAppear {
            style.load()
            model.begin()
            UIApplication.shared.isIdleTimerDisabled = true
        }
        .onDisappear {
            UIApplication.shared.isIdleTimerDisabled = false
            model.end()
        }
    }

    private func markers(_ state: NavigationState) -> [MapMarker] {
        let destinations = state.destinations
        return destinations.enumerated().map { index, waypoint in
            let last = index == destinations.count - 1
            return MapMarker(id: "destination-\(index)", location: waypoint.location, label: waypoint.label, active: last, variant: last ? .pin : .stop)
        }
    }
}

/// Before guidance starts: finding the user, finding the route, or why it could not.
private struct SetupCard: View {
    let setup: NavigationModel.Setup
    let onRetry: () -> Void
    let onExit: () -> Void

    var body: some View {
        VStack(spacing: 16) {
            switch setup {
            case .failed(let message):
                Text(message).multilineTextAlignment(.center)
                HStack(spacing: 12) {
                    Button("Close", action: onExit).buttonStyle(.bordered)
                    Button("Try again", action: onRetry).buttonStyle(.borderedProminent).tint(MapColors.navigationBanner)
                }
            default:
                ProgressView().controlSize(.large).tint(MapColors.navigationBanner)
                Text(setup == .routing ? "Finding the route…" : "Finding your location…").font(.headline)
                Button("Cancel", action: onExit).buttonStyle(.bordered)
            }
        }
        .padding(24)
        .background(Color(.systemBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .shadow(color: .black.opacity(0.2), radius: 8, y: 2)
        .padding(24)
    }
}

/// What ``RemaplyNavigationView`` shows: finding the start and the route, then the trip in
/// ``NavigationSession``, which is fed by Core Location (or its own simulation) and speaks.
final class NavigationModel: ObservableObject {
    enum Plan {
        case destination(Waypoint, origin: LatLon?)
        case route(Route, waypoints: [Waypoint])
    }

    enum Setup: Equatable {
        case locating, routing, ready
        case failed(String)
    }

    @Published private(set) var state: NavigationState
    @Published private(set) var setup: Setup = .locating
    @Published var following = true

    struct HazardOptions {
        let shown: Bool
        let reporting: Bool
        let onReported: ((Hazard) -> Void)?
    }

    let hazards: HazardOptions
    @Published var reporting = false
    @Published var selectedHazard: String?
    @Published var dismissedAlert: String?
    @Published private(set) var notice: String?

    private let plan: Plan
    private let profile: TravelProfile
    private let simulate: Bool
    private let background: Bool
    private let onExit: () -> Void
    private let onArrive: (() -> Void)?
    private let onStateChange: ((NavigationState) -> Void)?
    private let session = NavigationSession.shared
    private var watcher: RemaplyCore.Cancellable?
    private var lastFix: LocationFix?
    private var started = false
    private var arrived = false
    /// The number of this screen's trip in the session, 0 before it starts.
    private var trip = 0

    init(
        plan: Plan,
        profile: TravelProfile,
        simulate: Bool,
        background: Bool,
        onExit: @escaping () -> Void,
        onArrive: (() -> Void)?,
        onStateChange: ((NavigationState) -> Void)? = nil,
        hazards: HazardOptions = HazardOptions(shown: true, reporting: true, onReported: nil)
    ) {
        self.hazards = hazards
        self.plan = plan
        self.profile = profile
        self.simulate = simulate
        self.background = background
        self.onExit = onExit
        self.onArrive = onArrive
        self.onStateChange = onStateChange
        state = session.state
        watcher = session.navigator.watch { [weak self] state in self?.update(state) }
        session.onFix = { [weak self] fix in self?.received(fix) }
        session.onAuthorizationChange = { [weak self] granted in self?.authorizationChanged(granted) }
    }

    deinit {
        watcher?.cancel()
    }

    func begin() {
        guard !started else { return }
        started = true
        session.navigator.showsHazards = hazards.shown
        switch plan {
        case let .route(route, waypoints):
            trip = session.start(route: route, waypoints: waypoints, profile: profile, simulate: simulate, background: background)
            setup = .ready
            if !simulate { startLocation() }
        case let .destination(_, origin):
            if let origin, simulate {
                routeFrom(origin)
            } else {
                setup = .locating
                startLocation()
            }
        }
    }

    func end() {
        if trip != 0 {
            session.stop(trip: trip)
        } else if !session.state.isActive {
            // Left while finding the start: stop looking.
            session.location.stop()
        }
    }

    func exit() {
        end()
        onExit()
    }

    func retry() {
        if let start = startPoint { routeFrom(start) } else { setup = .locating; startLocation() }
    }

    func setMuted(_ muted: Bool) {
        session.setMuted(muted)
    }

    /// The warning to show under the banner, unless the user closed it.
    func shownAlert(_ state: NavigationState) -> HazardAlert? {
        guard hazards.shown, let alert = state.hazardAlert, alert.hazard.hazard.id != dismissedAlert else { return nil }
        return alert
    }

    /// Reports a hazard where the driver is now.
    func report(_ type: HazardType, _ subtype: HazardSubtype?) {
        reporting = false
        guard let puck = state.puck else { return }
        let heading = puck.bearing >= 0 ? KotlinDouble(value: puck.bearing) : nil
        Task { @MainActor in
            do {
                let hazard = try await Remaply.shared.hazards.report(type: type, subtype: subtype, location: puck.location, headingDeg: heading)
                session.navigator.updateHazard(id: hazard.id, hazard: hazard)
                hazards.onReported?(hazard)
                show("Reported. Thanks for keeping drivers safe.")
            } catch {
                show(RemaplySDK.hazardMessage(for: error))
            }
        }
    }

    func vote(_ hazard: Hazard, _ vote: HazardVote) {
        Task { @MainActor in
            do {
                let result = try await Remaply.shared.hazards.vote(hazardId: hazard.id, vote: vote)
                // "Not there" from enough drivers clears it on the server; here it goes at once.
                session.navigator.updateHazard(id: hazard.id, hazard: vote == .notThere ? nil : hazard.withVote(result: result))
                show("Thanks!")
            } catch {
                show(RemaplySDK.hazardMessage(for: error))
            }
        }
    }

    private func show(_ text: String) {
        notice = text
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: 3_000_000_000)
            if notice == text { notice = nil }
        }
    }

    private var startPoint: LatLon? {
        if case let .destination(_, origin) = plan, let origin { return origin }
        return lastFix?.location
    }

    private func update(_ state: NavigationState) {
        self.state = state
        onStateChange?(state)
        if state.status == .arrived && !arrived {
            arrived = true
            following = true
            onArrive?()
        }
    }

    private func startLocation() {
        let location = session.location
        if location.isDenied {
            setup = .failed("Navigation needs your location. Allow location access in Settings.")
        } else if location.hasPermission {
            location.start()
        } else {
            location.requestPermission()
        }
    }

    private func authorizationChanged(_ granted: Bool) {
        if granted {
            session.location.start()
        } else if setup == .locating {
            setup = .failed("Navigation needs your location. Allow location access in Settings.")
        }
    }

    private func received(_ fix: LocationFix) {
        lastFix = fix
        if setup == .locating, case .destination = plan {
            routeFrom(fix.location)
        }
    }

    private func routeFrom(_ start: LatLon) {
        guard case let .destination(destination, _) = plan else { return }
        setup = .routing
        Task { @MainActor in
            do {
                let routes = try await Remaply.shared.directions.route(points: [start, destination.location], profile: profile, alternatives: 0)
                guard let route = routes.first else { throw NSError(domain: "Remaply", code: 0) }
                trip = session.start(route: route, waypoints: [Waypoint(label: "Start", location: start), destination], profile: profile, simulate: simulate, background: background)
                if !simulate, let fix = lastFix { session.navigator.onLocation(fix: fix) }
                setup = .ready
            } catch {
                setup = .failed(RemaplySDK.message(for: error))
            }
        }
    }
}

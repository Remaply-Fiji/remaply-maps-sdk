// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import RemaplyMaps
import SwiftUI

@main
struct SampleApp: App {
    init() {
        // Development only: point the sample at another API (REMAPLY_API_BASE_URL in Secrets.xcconfig).
        let info = Bundle.main.infoDictionary
        if let base = (info?["REMAPLY_API_BASE_URL"] as? String).flatMap(URL.init(string:)), base.scheme != nil,
           let key = info?["REMAPLY_API_KEY"] as? String {
            RemaplySDK.configure(apiKey: key, apiBaseURL: base)
        }
    }

    var body: some Scene {
        WindowGroup { SampleScreen() }
    }
}

/// The Remaply Maps SDK in one screen: the map, place search, and navigation to the picked place by
/// car, motorcycle, on foot or by bicycle.
/// Everything Remaply comes from the SDK; this file is only the screen around it.
struct SampleScreen: View {
    private struct Trip: Identifiable {
        let id = UUID()
        let destination: Waypoint
        let origin: CLLocationCoordinate2D?
        let profile: TravelProfile
        let simulate: Bool
    }

    @State private var query = ""
    @FocusState private var typing: Bool
    @State private var suggestions: [Suggestion] = []
    @State private var results: [Place] = []
    @State private var selected: Place?
    @State private var focus: MapFocus?
    @State private var center: CLLocationCoordinate2D?
    @State private var errorMessage: String?
    @State private var trip: Trip?
    /// The direction option, kept between trips. The SDK gives the options, labels and icons.
    @State private var profile = TravelProfile.default
    @State private var searchTask: Task<Void, Never>?
    // Drivers' hazard reports around what the map shows. Tap one to see it and vote.
    @StateObject private var hazards = HazardMapModel()
    @State private var hazard: Hazard?

    var body: some View {
        ZStack {
            RemaplyMapView(
                markers: (selected.map { [$0] } ?? results).map {
                    MapMarker(id: $0.id, coordinate: $0.location.coordinate, title: $0.name, active: $0.id == selected?.id)
                },
                showsUserLocation: true,
                focus: focus,
                // A province or island: the map draws its outline.
                areaOutlineId: selected.flatMap { $0.isArea ? $0.id : nil },
                onMarkerTap: { id in
                    if let place = results.first(where: { $0.id == id }) { select(place) }
                },
                onCameraIdle: { camera in center = camera.center.coordinate },
                hazards: hazards,
                onHazardTap: { hazard = $0 }
            )
            .ignoresSafeArea()

            VStack(spacing: 8) {
                TextField("Search places", text: $query)
                    .textFieldStyle(.plain)
                    .focused($typing)
                    .padding(14)
                    .background(.background, in: RoundedRectangle(cornerRadius: 14))
                    .shadow(color: .black.opacity(0.15), radius: 6, y: 2)
                    .onChange(of: query) { suggest($0) }
                    .submitLabel(.search)
                    .onSubmit { let text = query; load { try await RemaplySDK.search(text, near: center) } }
                if selected == nil && !suggestions.isEmpty {
                    List(Array(suggestions.enumerated()), id: \.offset) { _, suggestion in
                        Button { pick(suggestion) } label: {
                            VStack(alignment: .leading) {
                                // What matches the typed text in bold.
                                suggestion.parts.reduce(Text("")) { $0 + Text($1.text).fontWeight($1.isMatch ? .bold : .regular) }
                                Text(detail(of: suggestion)).font(.caption).foregroundStyle(.secondary)
                            }
                        }
                    }
                    .listStyle(.plain)
                    .frame(maxHeight: 280)
                    .clipShape(RoundedRectangle(cornerRadius: 14))
                } else if selected == nil && !results.isEmpty {
                    List(results, id: \.id) { place in
                        Button { select(place) } label: {
                            VStack(alignment: .leading) {
                                Text(place.name).font(.headline)
                                Text(place.formattedAddress).font(.caption).foregroundStyle(.secondary)
                            }
                        }
                    }
                    .listStyle(.plain)
                    .frame(maxHeight: 280)
                    .clipShape(RoundedRectangle(cornerRadius: 14))
                }
                if let errorMessage { Text(errorMessage).foregroundStyle(.red) }
                Spacer()
                if let shown = hazard {
                    HazardDetailCard(hazard: shown, onVote: { vote in
                        Task { @MainActor in
                            if let result = try? await Remaply.shared.hazards.vote(hazardId: shown.id, vote: vote) {
                                hazards.update(id: shown.id, hazard: shown.withVote(result: result))
                            }
                            hazard = nil
                        }
                    }, onClose: { hazard = nil })
                } else if let place = selected { card(for: place) }
            }
            .padding(12)
        }
        .onAppear { RemaplySDK.requestLocationPermission() }
        .fullScreenCover(item: $trip) { trip in
            RemaplyNavigationView(
                destination: trip.destination,
                origin: trip.origin,
                profile: trip.profile,
                simulate: trip.simulate,
                onExit: { self.trip = nil }
            )
        }
    }

    private func card(for place: Place) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(place.name).font(.title2.bold())
            Text(place.formattedAddress).foregroundStyle(.secondary)
            TravelProfilePicker(selection: $profile)
            HStack {
                let destination = Waypoint(name: place.name, coordinate: place.location.coordinate)
                Button("Navigate") { trip = Trip(destination: destination, origin: nil, profile: profile, simulate: false) }
                    .buttonStyle(.borderedProminent)
                // A simulated trip from the user's position (no origin): moves by itself, no GPS needed after the start.
                Button("Simulate") { trip = Trip(destination: destination, origin: nil, profile: profile, simulate: true) }
                    .buttonStyle(.bordered)
                Button("Close") { selected = nil }.buttonStyle(.bordered)
            }
        }
        .padding(20)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(.background, in: RoundedRectangle(cornerRadius: 20))
        .shadow(color: .black.opacity(0.15), radius: 8, y: 2)
    }

    private func detail(of suggestion: Suggestion) -> String {
        if let place = suggestion.place {
            return [place.formattedCategory, place.formattedAddress].filter { !$0.isEmpty }.joined(separator: " · ")
        }
        return suggestion.area != nil ? "Search in this area" : "Search nearby"
    }

    private func select(_ place: Place) {
        searchTask?.cancel()
        typing = false
        selected = place
        // An area further out, until its outline says how large it is.
        focus = MapFocus.Point(location: place.location, zoom: place.isArea ? KotlinDouble(value: 10) : nil)
        guard place.isArea else { return }
        Task { @MainActor in
            // Without an outline (most towns), the area stays a pin.
            guard let bounds = try? await RemaplySDK.areaOutline(place.id)?.bounds, selected?.id == place.id else { return }
            focus = MapFocus.Area(bounds: bounds)
        }
    }

    /// A category is searched, in its area or around the map centre; a place is shown.
    private func pick(_ suggestion: Suggestion) {
        if let place = suggestion.place { return select(place) }
        guard let category = suggestion.category else { return }
        load {
            if let area = suggestion.area { return try await RemaplySDK.nearby(inArea: area, categories: [category]) }
            guard let center else { return [] }
            return try await RemaplySDK.nearby(center, categories: [category], radiusMeters: 20_000, limit: 20)
        }
    }

    /// Suggestions as the user types, a moment after they stop.
    private func suggest(_ text: String) {
        selected = nil
        searchTask?.cancel()
        guard !text.trimmingCharacters(in: .whitespaces).isEmpty else { suggestions = []; results = []; return }
        searchTask = Task { @MainActor in
            try? await Task.sleep(nanoseconds: 250_000_000)
            guard !Task.isCancelled else { return }
            do {
                let found = try await RemaplySDK.autocomplete(text, near: center, limit: 8)
                guard !Task.isCancelled else { return }
                suggestions = found
                results = found.compactMap(\.place)
                errorMessage = nil
            } catch {
                if !Task.isCancelled { errorMessage = RemaplySDK.message(for: error) }
            }
        }
    }

    /// Results of a search, in place of the suggestions.
    private func load(_ request: @escaping @MainActor () async throws -> [Place]) {
        searchTask?.cancel()
        suggestions = []
        searchTask = Task { @MainActor in
            do {
                let found = try await request()
                guard !Task.isCancelled else { return }
                results = found
                errorMessage = found.isEmpty ? "No results." : nil
            } catch {
                if !Task.isCancelled { errorMessage = RemaplySDK.message(for: error) }
            }
        }
    }
}

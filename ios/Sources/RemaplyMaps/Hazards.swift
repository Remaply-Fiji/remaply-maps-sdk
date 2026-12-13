// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import RemaplyCore
import SwiftUI
import UIKit

// MARK: Badges

/// The badge for a hazard of `type` (and `subtype`): the same artwork the map pins use.
public func hazardIcon(type: HazardType?, subtype: HazardSubtype? = nil) -> UIImage {
    UIImage(named: "remaply_hazard_" + hazardIconName(type: type, subtype: subtype), in: .module, compatibleWith: nil) ?? UIImage()
}

func hazardIconName(type: HazardType?, subtype: HazardSubtype?) -> String {
    switch subtype {
    case .trafficLight: return "traffic_light"
    case .trafficHigh: return "traffic_high"
    case .trafficStandstill: return "traffic_standstill"
    case .roadwork: return "roadwork"
    case .pothole: return "pothole"
    case .fallenTree: return "fallen_tree"
    default: break
    }
    switch type {
    case .police: return "police"
    case .flooding: return "flooding"
    case .traffic: return "traffic"
    case .accident: return "accident"
    case .roadClosure: return "road_closure"
    case .blockedLane: return "blocked_lane"
    case .speedCamera: return "speed_camera"
    default: return "hazard"
    }
}

public extension Hazard {
    /// This hazard's badge.
    var icon: UIImage { hazardIcon(type: type, subtype: subtype) }
}

// MARK: Browse map

/// Hazards for a ``RemaplyMapView``: pass it as `hazards`, and keep it to show a hazard the user
/// reported (``addOwn(_:)``) or voted on (``update(id:hazard:)``). The map tells it where the camera
/// stops; it asks the API only when needed. The key needs the `hazards` scope.
///
/// ```swift
/// @StateObject private var hazards = HazardMapModel()
/// RemaplyMapView(hazards: hazards, onHazardTap: { selected = $0 })
/// ```
public final class HazardMapModel: ObservableObject {
    /// What the map draws: empty below the zoom hazards show from.
    @Published public private(set) var hazards: [Hazard] = []
    @Published public private(set) var isVisible = false

    private let controller: HazardMapController
    private var watcher: RemaplyCore.Cancellable?

    public init() {
        controller = Remaply.shared.createHazardMapController()
        watcher = controller.watch { [weak self] state in
            self?.hazards = state.hazards
            self?.isVisible = state.isVisible
        }
    }

    deinit {
        watcher?.cancel()
        controller.close()
    }

    /// Shows a hazard the user just reported, without waiting for the next refresh.
    public func addOwn(_ hazard: Hazard) { controller.addOwn(hazard: hazard) }

    /// Replaces a hazard after a vote, or drops it when `hazard` is nil.
    public func update(id: String, hazard: Hazard?) { controller.update(id: id, hazard: hazard) }

    /// Stands in when a map shows no hazards; never started, so it never asks the API.
    static let unused = HazardMapModel()

    func start() { controller.start() }
    func stop() { controller.stop() }

    func cameraIdle(center: LatLon, zoom: Double, visibleRadiusKm: Double) {
        controller.onCameraIdle(center: center, zoom: zoom, visibleRadiusKm: visibleRadiusKm)
    }
}

// MARK: Report picker

/// Picks what to report: big tiles for each type, then a subtype when the type has them, and a
/// confirm step for a speed camera, which stays on the map until drivers say it's gone. Calls
/// `onReport` with the choice; sending it (`Remaply.shared.hazards.report`) is up to the caller.
/// Show it in a sheet.
public struct HazardReportPicker: View {
    private let title: String
    private let onReport: (HazardType, HazardSubtype?) -> Void
    private let onDismiss: () -> Void
    @State private var picked: HazardType?

    public init(title: String = "Report", onReport: @escaping (HazardType, HazardSubtype?) -> Void, onDismiss: @escaping () -> Void) {
        self.title = title
        self.onReport = onReport
        self.onDismiss = onDismiss
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                if picked != nil {
                    Button { picked = nil } label: { Image(systemName: "chevron.left").font(.headline) }
                        .accessibilityLabel("Back")
                }
                Text(picked?.label ?? title).font(.title2.bold())
                Spacer()
                Button(action: onDismiss) { Image(systemName: "xmark").font(.headline) }
                    .accessibilityLabel("Close")
            }
            .foregroundStyle(.primary)
            if let type = picked {
                if type == .speedCamera {
                    speedCameraConfirm
                } else {
                    tiles(type.subtypes.map { sub in Tile(label: sub.label, image: hazardIcon(type: type, subtype: sub)) { onReport(type, sub) } })
                }
            } else {
                tiles(HazardType.entries.map { type in
                    Tile(label: type.label, image: hazardIcon(type: type)) {
                        if type.requiresSubtype || type == .speedCamera { picked = type } else { onReport(type, nil) }
                    }
                })
            }
            Spacer(minLength: 0)
        }
        .padding(20)
    }

    private var speedCameraConfirm: some View {
        VStack(spacing: 14) {
            Image(uiImage: hazardIcon(type: .speedCamera)).resizable().frame(width: 88, height: 88)
            Text("Report a fixed speed camera here? It stays on the map until drivers say it's gone.")
                .multilineTextAlignment(.center)
                .foregroundStyle(.secondary)
            HStack(spacing: 12) {
                Button("Cancel") { picked = nil }.buttonStyle(.bordered)
                Button("Report speed camera") { onReport(.speedCamera, nil) }
                    .buttonStyle(.borderedProminent)
                    .tint(MapColors.navigationBanner)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 12)
    }

    private struct Tile: Identifiable {
        let label: String
        let image: UIImage
        let action: () -> Void
        var id: String { label }
    }

    private func tiles(_ tiles: [Tile]) -> some View {
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 3), spacing: 8) {
            ForEach(tiles) { tile in
                Button(action: tile.action) {
                    VStack(spacing: 6) {
                        Image(uiImage: tile.image).resizable().frame(width: 64, height: 64)
                        Text(tile.label).font(.subheadline.weight(.semibold)).multilineTextAlignment(.center).lineLimit(2)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 14)
                    .padding(.horizontal, 6)
                    .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                }
                .buttonStyle(.plain)
                .accessibilityLabel(tile.label)
            }
        }
    }
}

// MARK: Details

/// A hazard's details: what, when, how many drivers confirmed it, and "Still there / Not there"
/// buttons (`onVote`). No buttons on the user's own report.
public struct HazardDetailCard: View {
    private let hazard: Hazard
    private let distanceM: Double?
    private let onVote: ((HazardVote) -> Void)?
    private let onClose: () -> Void

    public init(hazard: Hazard, distanceM: Double? = nil, onVote: ((HazardVote) -> Void)?, onClose: @escaping () -> Void) {
        self.hazard = hazard
        self.distanceM = distanceM
        self.onVote = onVote
        self.onClose = onClose
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                Image(uiImage: hazard.icon).resizable().frame(width: 52, height: 52)
                VStack(alignment: .leading, spacing: 2) {
                    Text(hazard.label).font(.headline)
                    Text(hazardSubtitle(hazard, distanceM: distanceM)).font(.subheadline).foregroundStyle(.secondary)
                }
                Spacer()
                Button(action: onClose) { Image(systemName: "xmark").font(.headline).foregroundStyle(.secondary) }
                    .accessibilityLabel("Close")
            }
            if let onVote, !hazard.mine {
                VoteButtons(current: hazard.myVote, onVote: onVote)
            }
        }
        .padding(16)
        .background(Color(.systemBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .shadow(color: .black.opacity(0.2), radius: 8, y: 2)
    }
}

struct VoteButtons: View {
    let current: HazardVote?
    let onVote: (HazardVote) -> Void

    var body: some View {
        HStack(spacing: 10) {
            button("Still there", symbol: "hand.thumbsup.fill", vote: .stillThere)
            button("Not there", symbol: "hand.thumbsdown.fill", vote: .notThere)
        }
    }

    private func button(_ label: String, symbol: String, vote: HazardVote) -> some View {
        let selected = current == vote
        return Button { onVote(vote) } label: {
            Label(label, systemImage: symbol)
                .font(.subheadline.weight(.semibold))
                .frame(maxWidth: .infinity)
                .padding(.vertical, 10)
                .foregroundStyle(selected ? Color.white : Color.primary)
                .background(selected ? MapColors.navigationBanner : Color(.secondarySystemBackground), in: Capsule())
        }
        .buttonStyle(.plain)
    }
}

/// The hazard the driver was just warned about, under the maneuver banner. Except for speed
/// cameras, which are fixed, it asks whether it is still there: how partner reports get confirmed.
struct HazardAlertCard: View {
    let ahead: HazardAhead
    let onVote: (HazardVote) -> Void
    let onDismiss: () -> Void

    var body: some View {
        let hazard = ahead.hazard
        VStack(spacing: 8) {
            HStack(spacing: 12) {
                Image(uiImage: hazard.icon).resizable().frame(width: 44, height: 44)
                VStack(alignment: .leading, spacing: 2) {
                    Text(hazard.label).font(.headline)
                    Text("\(Fmt.maneuverDistance(max(ahead.distanceM, 0))) ahead").font(.subheadline.weight(.medium)).foregroundStyle(.secondary)
                }
                Spacer()
                Button(action: onDismiss) { Image(systemName: "xmark").font(.headline).foregroundStyle(.secondary) }
                    .accessibilityLabel("Dismiss")
            }
            if hazard.type != .speedCamera && !hazard.mine {
                VoteButtons(current: hazard.myVote, onVote: onVote)
            }
        }
        .padding(14)
        .background(Color(.systemBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .shadow(color: .black.opacity(0.2), radius: 8, y: 2)
    }
}

/// "Reported 12 min ago · 3 confirmed", with the distance ahead first when known.
func hazardSubtitle(_ hazard: Hazard, distanceM: Double? = nil) -> String {
    var parts: [String] = []
    if let distanceM { parts.append("\(Fmt.maneuverDistance(max(distanceM, 0))) ahead") }
    parts.append(reportedAgo(hazard.createdAt))
    if hazard.confirmCount > 0 { parts.append("\(hazard.confirmCount) confirmed") }
    if !hazard.confirmed { parts.append("Not confirmed yet") }
    return parts.joined(separator: " · ")
}

private func reportedAgo(_ iso: String) -> String {
    let precise = ISO8601DateFormatter()
    precise.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
    // The API sends microseconds, which ISO8601DateFormatter does not read: keep milliseconds.
    let trimmed = iso.replacingOccurrences(of: #"(\.\d{3})\d+"#, with: "$1", options: .regularExpression)
    guard let date = precise.date(from: trimmed) ?? ISO8601DateFormatter().date(from: iso) else { return "Reported" }
    let minutes = max(0, Int(Date().timeIntervalSince(date) / 60))
    switch minutes {
    case ..<1: return "Reported just now"
    case ..<60: return "Reported \(minutes) min ago"
    case ..<(48 * 60): return "Reported \(minutes / 60) h ago"
    default: return "Reported \(minutes / (24 * 60)) days ago"
    }
}

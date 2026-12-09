// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import SwiftUI
import UIKit

public extension TravelProfile {
    /// The direction options, in the order a picker shows them: Drive, Motorcycle, Walk and Cycle.
    /// The same list on every Remaply platform (`TravelProfile.options` in the shared core).
    static var options: [TravelProfile] { TravelProfile.companion.options }

    /// The profile chosen until the user picks another: `.car`.
    static var `default`: TravelProfile { TravelProfile.companion.DEFAULT }

    /// The SF Symbol of this way of travelling, as in the Remaply apps' direction options. Falls
    /// back to an older symbol where the system lacks the newer one (`motorcycle` needs iOS 17).
    var systemImage: String {
        let names: [String]
        switch self {
        case .car: names = ["car.fill"]
        case .motorcycle: names = ["motorcycle", "scooter", "bicycle"]
        case .foot: names = ["figure.walk"]
        case .bicycle: names = ["bicycle"]
        default: names = ["box.truck.fill", "shippingbox.fill"]
        }
        return names.first { UIImage(systemName: $0) != nil } ?? names[names.count - 1]
    }
}

/// The direction options as a segmented row: Drive, Motorcycle, Walk and Cycle
/// (``TravelProfile/options``), the same on every Remaply platform.
///
/// ```swift
/// @State private var profile = TravelProfile.default
/// TravelProfilePicker(selection: $profile)
/// ```
public struct TravelProfilePicker: View {
    @Binding private var selection: TravelProfile
    private let showsLabels: Bool

    /// - Parameters:
    ///   - selection: the profile shown as chosen, set when the user taps another.
    ///   - showsLabels: the labels under the icons; false for icons only, as on a narrow screen.
    ///     VoiceOver reads the label either way.
    public init(selection: Binding<TravelProfile>, showsLabels: Bool = true) {
        _selection = selection
        self.showsLabels = showsLabels
    }

    public var body: some View {
        HStack(spacing: 2) {
            ForEach(TravelProfile.options, id: \.wire) { profile in
                let chosen = profile == selection
                Button { selection = profile } label: {
                    VStack(spacing: 2) {
                        Image(systemName: profile.systemImage).font(.system(size: 17, weight: .semibold))
                        if showsLabels {
                            Text(profile.label).font(.caption.weight(.medium)).lineLimit(1).minimumScaleFactor(0.8)
                        }
                    }
                    .frame(maxWidth: .infinity, minHeight: showsLabels ? 48 : 36)
                    .foregroundStyle(chosen ? Color.white : Color.primary)
                    .background(chosen ? Color.accentColor : Color.clear, in: RoundedRectangle(cornerRadius: 10))
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(profile.label)
                .accessibilityAddTraits(chosen ? .isSelected : [])
            }
        }
        .padding(3)
        .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 13))
        .animation(.easeOut(duration: 0.15), value: selection)
    }
}

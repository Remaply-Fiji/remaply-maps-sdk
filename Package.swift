// swift-tools-version: 5.9
// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0
//
// Remaply Maps SDK for iOS. Lives at the repository root so apps can add the package by its git URL:
// https://github.com/Remaply-Fiji/remaply-maps-sdk
//
// RemaplyCore is the shared Kotlin core (search, directions, navigation), built as an XCFramework
// and attached to each GitHub release. scripts/release.sh updates `coreVersion` and `coreChecksum`.

import Foundation
import PackageDescription

let coreVersion = "0.7.1"
let coreChecksum = "7019b3d2c13915cd9cf380661eddbca78a7bf8993fc27168a18b58b3196d5db4"

// SDK development: scripts/build-xcframework.sh builds the core into ios/Frameworks (git-ignored),
// and the package then uses that copy instead of the released one.
let localCore = "ios/Frameworks/RemaplyCore.xcframework"
let useLocalCore = FileManager.default.fileExists(atPath: Context.packageDirectory + "/" + localCore)

let core: Target = useLocalCore
    ? .binaryTarget(name: "RemaplyCore", path: localCore)
    : .binaryTarget(
        name: "RemaplyCore",
        url: "https://github.com/Remaply-Fiji/remaply-maps-sdk/releases/download/\(coreVersion)/RemaplyCore.xcframework.zip",
        checksum: coreChecksum
    )

let package = Package(
    name: "RemaplyMaps",
    platforms: [.iOS(.v16)],
    products: [
        /// SwiftUI map view and turn-by-turn navigation screen, with the core API re-exported.
        .library(name: "RemaplyMaps", targets: ["RemaplyMaps"]),
    ],
    dependencies: [
        .package(url: "https://github.com/maplibre/maplibre-gl-native-distribution", .upToNextMajor(from: "7.0.0")),
    ],
    targets: [
        core,
        .target(
            name: "RemaplyMaps",
            dependencies: [
                "RemaplyCore",
                .product(name: "MapLibre", package: "maplibre-gl-native-distribution"),
            ],
            path: "ios/Sources/RemaplyMaps",
            // What the SDK collects, for the app's privacy report. See the file.
            resources: [
                .copy("PrivacyInfo.xcprivacy"),
                // Hazard badges, the same artwork as the Android library's.
                .process("Resources"),
            ]
        ),
    ]
)

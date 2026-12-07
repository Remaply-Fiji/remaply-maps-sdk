// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import CoreLocation
import Foundation

/// The native module's work, called from RNRemaplyMaps.mm. The SDK's RemaplyBridge decodes the JSON
/// requests and encodes the answers, the same as on Android.
@objc(RNRemaplyMapsImpl)
public final class RNRemaplyMapsImpl: NSObject {
    @objc public static func sdkVersion() -> String {
        Remaply.shared.version
    }

    @objc public static func isConfigured() -> Bool {
        Remaply.shared.isConfigured
    }

    /// Nil when done, else why `apiBaseUrl` is refused (the same rule as `RemaplySDK.configure`).
    @objc public static func configure(apiKey: String, apiBaseUrl: String) -> String? {
        if apiBaseUrl.isEmpty {
            Remaply.shared.configure(apiKey: apiKey)
            return nil
        }
        guard let url = URL(string: apiBaseUrl) else { return "apiBaseUrl is not a URL." }
        let scheme = url.scheme?.lowercased()
        let host = url.host?.lowercased() ?? ""
        guard scheme == "https" || (scheme == "http" && ["localhost", "127.0.0.1", "::1"].contains(host)) else {
            return "apiBaseUrl must be an https:// URL (http:// only for localhost)."
        }
        Remaply.shared.configure(apiKey: apiKey, apiBaseUrl: url.absoluteString)
        return nil
    }

    @objc public static func search(_ request: String, resolve: @escaping (String) -> Void, reject: @escaping (String, String) -> Void) {
        RemaplyBridge.shared.search(request: request, callback: Callback(resolve, reject))
    }

    @objc public static func nearby(_ request: String, resolve: @escaping (String) -> Void, reject: @escaping (String, String) -> Void) {
        RemaplyBridge.shared.nearby(request: request, callback: Callback(resolve, reject))
    }

    @objc public static func autocomplete(_ request: String, resolve: @escaping (String) -> Void, reject: @escaping (String, String) -> Void) {
        RemaplyBridge.shared.autocomplete(request: request, callback: Callback(resolve, reject))
    }

    @objc public static func categories(resolve: @escaping (String) -> Void, reject: @escaping (String, String) -> Void) {
        RemaplyBridge.shared.categories(callback: Callback(resolve, reject))
    }

    @objc public static func areaOutline(_ areaId: String, resolve: @escaping (String) -> Void, reject: @escaping (String, String) -> Void) {
        RemaplyBridge.shared.areaOutline(areaId: areaId, callback: Callback(resolve, reject))
    }

    @objc public static func route(_ request: String, resolve: @escaping (String) -> Void, reject: @escaping (String, String) -> Void) {
        RemaplyBridge.shared.route(request: request, callback: Callback(resolve, reject))
    }

    /// Asks for "when in use" permission if not asked yet; calls back with whether the app has it.
    @objc public static func requestLocationPermission(_ completion: @escaping (Bool) -> Void) {
        LocationPermission.shared.request(completion)
    }

    private final class Callback: NSObject, BridgeCallback {
        private let resolve: (String) -> Void
        private let reject: (String, String) -> Void

        init(_ resolve: @escaping (String) -> Void, _ reject: @escaping (String, String) -> Void) {
            self.resolve = resolve
            self.reject = reject
        }

        func onSuccess(json: String) { resolve(json) }
        func onError(code: String, message: String) { reject(code, message) }
    }
}

/// One permission request at a time, answered when the user decides.
private final class LocationPermission: NSObject, CLLocationManagerDelegate {
    static let shared = LocationPermission()
    private let manager = CLLocationManager()
    private var waiting: [(Bool) -> Void] = []

    override init() {
        super.init()
        manager.delegate = self
    }

    private var granted: Bool {
        let status = manager.authorizationStatus
        return status == .authorizedWhenInUse || status == .authorizedAlways
    }

    func request(_ completion: @escaping (Bool) -> Void) {
        guard manager.authorizationStatus == .notDetermined else {
            completion(granted)
            return
        }
        waiting.append(completion)
        if waiting.count == 1 { manager.requestWhenInUseAuthorization() }
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        guard manager.authorizationStatus != .notDetermined else { return }
        let answer = granted
        let callbacks = waiting
        waiting = []
        callbacks.forEach { $0(answer) }
    }
}

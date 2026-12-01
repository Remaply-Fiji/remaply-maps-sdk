# Architecture

```
                 ┌──────────────────────────── remaply-maps-core (Kotlin Multiplatform) ─┐
                 │ Remaply          configuration, API key, entry points                │
                 │ api/             HTTP client for the Remaply Platform API (Ktor)       │
                 │ map/             style loading, map models (markers, routes, camera)   │
                 │ search/          /v1/search, /v1/reverse, SearchController             │
                 │ directions/      /v1/route, DirectionsController                        │
                 │ navigation/      RemaplyNavigator: route tracking, rerouting, voice     │
                 └───────────────┬───────────────────────────────────┬────────────────────┘
                                 │ Android AAR                       │ RemaplyCore.xcframework
              ┌──────────────────┴─────────────┐        ┌────────────┴──────────────────────┐
              │ remaply-maps-android (Compose) │        │ RemaplyMaps (SwiftUI, SwiftPM)     │
              │ RemaplyMap, RemaplyNavigation- │        │ RemaplyMapView, RemaplyNavigation- │
              │ View, location, text-to-speech │        │ View, RemaplySDK, Core Location,   │
              │ MapLibre Native Android        │        │ AVSpeech, MapLibre Native iOS      │
              └────────────────────────────────┘        └────────────────────────────────────┘
```

**Shared logic, native UI.** Everything that is not drawing (API calls, search and directions
state, the navigation engine, map style preparation, formatting) is Kotlin in `core/` and runs
unchanged on both platforms, tested once (`core/src/commonTest`). The map views and screens are
native: Jetpack Compose in `android/`, SwiftUI in `ios/Sources/RemaplyMaps`.

**One API key, found by itself.** `PlatformEnvironment` reads it from the Android manifest (filled
from the app's `REMAPLY_API_KEY` placeholder) or the iOS Info.plist / environment. On Android,
`RemaplyInitializer`, a no-op ContentProvider in the core's manifest, gives the SDK the application
context at startup, so apps write no setup code.

**The map's own requests.** MapLibre fetches tiles and sprites itself, outside the SDK's HTTP
client. Each platform installs MapLibre's process-wide HTTP hook once, which adds the key and app
identity headers to requests for the API host only, never to other hosts in the style.

**Style preparation** (`map/MapStyle.kt`): the style from the API, with its `remaply` source pointed
at the tiles of the API in use (keeping the tileset version), the sprite moved to that API, a
fallback font server when the style's fonts are unreachable, and hidden copies of the building and
building-number layers that show them one zoom level earlier, which the map switches on while
navigating. The buildings' copy is a `fill-extrusion` (3D buildings, unless
`Remaply.navigationBuildings3D` is off), placed under the first label layer rather than under the roads.

**Navigation** (`navigation/`): `RoutePath` indexes a route's line (distance along it, where each
step and leg starts); `RouteTracker` matches fixes to it and decides off-route and arrival;
`VoicePrompts` decides what to say when; `RemaplyNavigator` ties these together with rerouting and
simulation, and exposes one `NavigationState`. Routes come from `GET /v1/route` with steps.

**Threads.** The controllers run on the main thread (`Dispatchers.Main`) and publish their state as
`StateFlow` (Kotlin) or through `watch {}` callbacks (Swift).

## React Native

`react-native/` is the npm package `@remaply/maps-react-native`. Unlike the web package it ports
nothing: it puts the native SDK behind a TypeScript API, so React Native apps get the same map,
navigation screen and core as native apps.

```
 TypeScript (src/)            RemaplyMapView, RemaplyNavigationView, search(), route(), hooks
   │ codegen specs (src/specs): one TurboModule, two native components; JSON strings across
   ▼
 Android (android/, Java)     view managers → RemaplyMapAndroidView / RemaplyNavigationAndroidView
 iOS (ios/, Obj-C++ + Swift)  Fabric components and old-architecture managers → RemaplyMapView /
                              RemaplyNavigationView (SwiftUI) in a UIHostingController
   │ both: RemaplyBridge (core, bridge/) decodes the JSON in, encodes results and progress out
   ▼
 the native SDK, as above
```

- **JSON across the bridge.** Markers, routes, requests, results and navigation progress cross as
  JSON strings in the API's own shape. The core's `RemaplyBridge` does every conversion for both
  platforms (tested in `commonTest`), so the old and New Architecture behave the same and the native
  sides stay thin.
- **Java on Android.** React Native 0.76–0.81 apps compile with Kotlin 1.9–2.1, which cannot read
  the SDK's Kotlin 2.3 metadata, so the module is Java. The Compose views are wrapped as plain
  Android views in the SDK (`RemaplyMapAndroidView`, `RemaplyNavigationAndroidView`), compiled with
  the SDK. The module depends on `remaply-maps-android` from JitPack.
- **The iOS pod builds the SDK.** React Native apps use CocoaPods and the SDK is a Swift package, so
  the pod compiles the RemaplyMaps Swift sources (copied into the npm package by
  `scripts/sync-native.js`) with `RemaplyCore.xcframework`, which the podspec downloads from the
  GitHub release and checks against `Package.swift`'s SHA-256. MapLibre comes from its pod. Nothing
  is published to CocoaPods trunk.
- **Expo.** `app.plugin.js` (`plugin/src`) sets the API key, the location text and the minimum
  versions on `expo prebuild`.

## Web

`web/` is the npm package `@remaply/maps`, in TypeScript. It does not use the Kotlin core: a
Kotlin/JS build would add a large runtime to every page, and the web needs no navigation engine. It
ports the parts the web needs and keeps them in step with the core:

| Web (`web/src`) | Core (`core/src/commonMain`) |
|---|---|
| `client.ts`, `security.ts` | `api/RemaplyClient.kt`, `api/ApiSecurity.kt` |
| `style.ts` | `map/MapStyle.kt` (without the navigation layers) |
| `search.ts`, `directions.ts` | `search/Search.kt`, `directions/Route.kt` |
| `map.ts` (`RemaplyMap`) | the Compose and SwiftUI map views, on MapLibre GL JS |

When an API contract or a style rule changes, change both; the web tests use the same fixtures as
`commonTest`.

Two things differ in the browser. The map's tile, sprite and font requests carry the key as
`?key=` instead of `X-Api-Key`: a custom header would make the browser send a CORS preflight for
every tile. And there are no app identity headers: browsers send the page's `Origin`, which the API
checks against the key's allowed origins (the API's CORS rules allow only `X-Api-Key` and
`Content-Type`, so the SDK sends no other headers).

## Repository

```
core/                      remaply-maps-core (KMP): commonMain, androidMain, iosMain, commonTest
android/                   remaply-maps-android: Compose views
ios/Sources/RemaplyMaps/   Swift package sources
Package.swift              Swift package (at the root, for SwiftPM)
web/                       @remaply/maps: the web package (TypeScript, npm)
react-native/              @remaply/maps-react-native: the React Native package (npm)
samples/android, samples/ios, samples/react-native, samples/web
scripts/                   build-xcframework.sh, release.sh
jitpack.yml                Android publishing
docs/
```

# Remaply Maps SDK

Maps, place search, directions and turn-by-turn navigation for **Android** and **iOS**, on the
[Remaply](https://remaply.com) map. Add the SDK, set `REMAPLY_API_KEY`, and show a map or start
navigation in a few lines. For **React Native** and Expo apps, the [React Native package](#react-native)
`@remaply/maps-react-native` wraps the same native SDK. For websites, the [web package](#web)
`@remaply/maps` gives the map, search and directions on MapLibre GL JS.

```kotlin
// Android (Jetpack Compose)
RemaplyMap(modifier = Modifier.fillMaxSize(), showUserLocation = true)

RemaplyNavigationView(
    destination = Waypoint("CWM Hospital", LatLon(-18.1351, 178.4351)),
    onExit = { /* close the screen */ },
)
```

```swift
// iOS (SwiftUI)
RemaplyMapView(showsUserLocation: true)

RemaplyNavigationView(
    destination: Waypoint(name: "CWM Hospital", coordinate: .init(latitude: -18.1351, longitude: 178.4351)),
    onExit: { /* close the screen */ }
)
```

## What's included

| | |
|---|---|
| **Map** | The Remaply map style and vector tiles (roads, buildings, building numbers, places), with markers, route lines, the user's position and camera control |
| **Search** | Places and addresses as you type, biased to a location; nearby search by category |
| **Directions** | Routes for car, motorcycle, walking, cycling and truck, with alternatives, stops and turn-by-turn steps. The four [direction options](docs/search-and-directions.md#direction-options) (Drive, Motorcycle, Walk, Cycle) and a ready-made picker, the same on every platform |
| **Navigation** | A complete navigation screen: maneuver banner with the next road and the turn after it, spoken instructions, a camera that follows the user, speed, automatic rerouting, multi-stop trips, arrival, and guidance in the background (screen locked, another app open). Or the navigation engine alone, to build your own UI |
| **Hazards** | Police, speed cameras, accidents and other hazards drivers report: read, report and vote, with warnings on the route during navigation ([docs](docs/hazards.md)). Needs the `hazards` scope |
| **Simulation** | Drive any route without GPS, for demos and testing |

The map, search, directions and navigation logic is written once in Kotlin Multiplatform and shared
by both platforms; the UI is native (Jetpack Compose and SwiftUI) on top of MapLibre Native.

## Install

You need a **publishable** Remaply API key (`rmp_pk_...`) from Remaply Console with the `tiles`,
`styles`, `search`, `autocomplete`, `geocode` and `routing` scopes.

### Android

Android 8.0 (API 26) or later, Jetpack Compose.

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}
```

```kotlin
// app/build.gradle.kts
android {
    defaultConfig {
        // The SDK reads its key from here. Set REMAPLY_API_KEY in your environment.
        manifestPlaceholders["REMAPLY_API_KEY"] = System.getenv("REMAPLY_API_KEY") ?: ""
    }
}

dependencies {
    implementation("com.github.Remaply-Fiji.remaply-maps-sdk:remaply-maps-android:0.7.1")
}
```

That is all the setup: the SDK starts with your app. See
[Getting started on Android](docs/getting-started-android.md).

### React Native

React Native 0.76 or later (New or old architecture), or Expo with a development build.

```sh
npm install @remaply/maps-react-native
```

```tsx
import { RemaplyMapView, RemaplyNavigationView } from '@remaply/maps-react-native';

<RemaplyMapView style={{ flex: 1 }} showsUserLocation />
<RemaplyNavigationView destination={{ label: 'CWM Hospital', location: { lat: -18.1351, lon: 178.4351 } }} onExit={close} />
```

With Expo, add `["@remaply/maps-react-native", { "apiKey": "rmp_pk_..." }]` to the plugins in
`app.json`. See [Getting started on React Native](docs/getting-started-react-native.md).

### Web

```sh
npm install @remaply/maps maplibre-gl
```

```ts
import "maplibre-gl/dist/maplibre-gl.css";
import { configure, RemaplyMap } from "@remaply/maps";

configure({ apiKey: "rmp_pk_..." }); // restrict the key to your site's origins in Remaply Console
const map = new RemaplyMap({ container: "map", showUserLocation: true });
```

Map, search and directions (no navigation screen). See the [web package README](web/README.md),
including the one line MapLibre 6 needs with bundlers.

### iOS

iOS 16 or later, SwiftUI. In Xcode: *File › Add Package Dependencies…*, enter
`https://github.com/Remaply-Fiji/remaply-maps-sdk` and add the **RemaplyMaps** product.

Then add the key to your app's **Info.plist**:

```xml
<key>REMAPLY_API_KEY</key>
<string>$(REMAPLY_API_KEY)</string>
<key>NSLocationWhenInUseUsageDescription</key>
<string>Your location is shown on the map and used for navigation.</string>
<!-- Navigation in the background: positions, and the voice while locked. -->
<key>UIBackgroundModes</key>
<array>
    <string>location</string>
    <string>audio</string>
</array>
```

and set `REMAPLY_API_KEY` as a build setting (or in an `.xcconfig`). See
[Getting started on iOS](docs/getting-started-ios.md).

## Documentation

- [API key](docs/api-key.md): where the SDK finds it, keeping it out of git, restricting it to your app
- [Getting started on Android](docs/getting-started-android.md)
- [Getting started on iOS](docs/getting-started-ios.md)
- [Getting started on React Native](docs/getting-started-react-native.md), and
  [React Native](docs/react-native.md): the map, search, directions and navigation from JavaScript
- [Map](docs/map.md): markers, routes, the user's position, the camera, your own style
- [Search and directions](docs/search-and-directions.md)
- [Navigation](docs/navigation.md): the navigation screen, simulation, building your own UI
- [Web package](web/README.md): `@remaply/maps` for websites
- [Troubleshooting](docs/troubleshooting.md)
- [Architecture](docs/architecture.md): how the SDK is built
- [Licensing and attribution](docs/licensing.md): what your app must include
- [Releasing](docs/releasing.md): for maintainers

## Samples

- **Android:** [`samples/android`](samples/android). Put `REMAPLY_API_KEY=rmp_pk_...` in
  `local.properties` at the repository root, open the repository in Android Studio and run `sample`.
- **iOS:** [`samples/ios`](samples/ios). Copy `Configuration/Secrets.example.xcconfig` to
  `Configuration/Secrets.xcconfig` and set your key, run `scripts/build-xcframework.sh` once, then
  open `RemaplyMapsSample.xcodeproj` and run.

- **React Native:** [`samples/react-native`](samples/react-native). See its README: the SDK built from
  this repository, then `npm install` and `npm run android` / `npm run ios`.
- **Web:** [`samples/web`](samples/web). Build the package (`cd web && npm ci && npm run build`),
  then in `samples/web` copy `.env.example` to `.env.local`, set your key, `npm install` and
  `npm run dev`.

The mobile and React Native samples show a map with place search, and navigation (real or simulated)
to the place you pick; the web sample shows directions to it.

## License

Copyright 2026 Remaply. The SDK source code is licensed under [Apache-2.0](LICENSE); see
[NOTICE](NOTICE).

The licence covers the code only. Using the Remaply API, tiles and data needs an API key and is
governed by the Remaply Terms of Service, and the licence grants no rights to the Remaply name or
logo.

Map data © Remaply, © OpenStreetMap contributors (ODbL), © Overture Maps Foundation,
© ESA WorldCover project 2021 / Contains modified Copernicus Sentinel data (2021) processed by ESA
WorldCover consortium (CC BY 4.0). The map keeps its attribution button visible; do not hide it.

What your app must include: [Licensing and attribution](docs/licensing.md). Third-party software:
[THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).

# @remaply/maps-react-native

The [Remaply](https://remaply.com) map, place search, directions and turn-by-turn navigation for
**React Native** apps on Android and iOS. It is the native
[Remaply Maps SDK](https://github.com/Remaply-Fiji/remaply-maps-sdk) (Jetpack Compose and SwiftUI on
a shared Kotlin core) behind a TypeScript API: the same map and the same navigation screen as native
apps get, not a JavaScript copy.

```tsx
import { RemaplyMapView, RemaplyNavigationView, search } from '@remaply/maps-react-native';

<RemaplyMapView style={{ flex: 1 }} showsUserLocation />

<RemaplyNavigationView
  style={{ flex: 1 }}
  destination={{ label: 'CWM Hospital', location: { lat: -18.1351, lon: 178.4351 } }}
  onExit={() => setNavigating(false)}
/>

const places = await search('hospital', { near: { lat: -18.1416, lon: 178.4419 } });
```

## Requirements

- React Native 0.76 or later, New Architecture or the old one. Expo SDK 52 or later (with a
  development build: Expo Go cannot load native code).
- Android 8.0 (API 26) or later, built with Kotlin 2.2 or later (React Native 0.82+ does; see the
  guide for 0.76–0.81). iOS 16 or later.
- A **publishable** Remaply API key (`rmp_pk_...`) with the `tiles`, `styles`, `search`,
  `autocomplete`, `geocode` and `routing` scopes, from Remaply Console.

## Install

```sh
npm install @remaply/maps-react-native
```

**Expo:** add the plugin to `app.json`, then `npx expo prebuild` (or build with EAS):

```json
{
  "expo": {
    "plugins": [["@remaply/maps-react-native", { "apiKey": "rmp_pk_..." }]]
  }
}
```

Leave `apiKey` out to take `REMAPLY_API_KEY` from the build environment (e.g. an EAS secret).

**Bare React Native:** set the key and the minimum versions yourself:

- Android, `android/app/build.gradle`:

  ```groovy
  android {
      defaultConfig {
          manifestPlaceholders = [REMAPLY_API_KEY: System.getenv("REMAPLY_API_KEY") ?: ""]
      }
  }
  ```

  and `minSdkVersion = 26` in `android/build.gradle`.

- iOS, `ios/<App>/Info.plist`:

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

  `platform :ios, '16.0'` in the Podfile, then `cd ios && pod install`.

The full guide: [Getting started on React Native](https://github.com/Remaply-Fiji/remaply-maps-sdk/blob/main/docs/getting-started-react-native.md).

## What's included

| | |
|---|---|
| `RemaplyMapView` | The Remaply map with markers, route lines, area outlines, the user's position, camera control (`flyTo`, `fitBounds`, `fitPoints` through a ref) and tap events |
| `search`, `nearby`, `reverseGeocode` | Places and addresses, biased to a location; nearby search by category |
| `autocomplete`, `nearbyInArea`, `categories` | Suggestions while typing; a category in a town, island or province; the category codes |
| `areaOutline`, `outlineBounds` | Fit a province or island on screen |
| `route` | Routes for car, motorcycle, walking, cycling and truck, with alternatives, stops and turn-by-turn steps |
| `TRAVEL_PROFILES`, `DEFAULT_TRAVEL_PROFILE` | The direction options of every Remaply app (Drive, Motorcycle, Walk, Cycle) with labels and icon names, for your picker |
| `useSearch`, `useAutocomplete`, `useDirections` | React hooks over them: debounced search and suggestions as the user types, routes that follow the trip |
| `RemaplyNavigationView` | The complete navigation screen: maneuver banner, voice, follow camera, speed, rerouting, stops, arrival; progress and rerouting events; simulation |

Types follow the Remaply API (`distance_m`, `road_names`...), as in the web package
[`@remaply/maps`](https://www.npmjs.com/package/@remaply/maps).

## Documentation

- [Getting started on React Native](https://github.com/Remaply-Fiji/remaply-maps-sdk/blob/main/docs/getting-started-react-native.md)
- [Map, search, directions and navigation in React Native](https://github.com/Remaply-Fiji/remaply-maps-sdk/blob/main/docs/react-native.md)
- [API key](https://github.com/Remaply-Fiji/remaply-maps-sdk/blob/main/docs/api-key.md)
- [Troubleshooting](https://github.com/Remaply-Fiji/remaply-maps-sdk/blob/main/docs/troubleshooting.md)
- [Licensing and attribution](https://github.com/Remaply-Fiji/remaply-maps-sdk/blob/main/docs/licensing.md): what your app must include

## Versions

This package's version is the native SDK version it uses: `@remaply/maps-react-native` 0.4.0 uses
the Remaply Maps SDK 0.4.0 on both platforms.

## License

Copyright 2026 Remaply. The SDK source code is licensed under Apache-2.0; see `LICENSE` and `NOTICE`.
Using the Remaply API, tiles and data needs an API key and is governed by the Remaply Terms of
Service. Map data © Remaply, © OpenStreetMap contributors (ODbL), © Overture Maps Foundation,
© ESA WorldCover; the map keeps its attribution button visible, do not hide it.

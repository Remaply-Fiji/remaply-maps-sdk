# Changelog

All notable changes to the Remaply Maps SDK. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the SDK uses
[semantic versioning](https://semver.org).

## [Unreleased]

## [0.1.2] - 2026-11-27

### Added

- `Remaply.buildingMinZoom` and `Remaply.addressNumberMinZoom`: the zoom from which the map shows
  buildings and building numbers. Both default to 15, the first zoom the tiles have them in, so they
  show when the map opens. Null keeps the tiles' own zooms (17 and 18).

### Changed

- The map opens at zoom 15 over Suva (`MapSettings.initialCamera`), with buildings and numbers.

## [0.1.1] - 2026-11-27

### Added

- `NavigationCamera`: the standard navigation camera for every app on the Remaply map (zoom 17 in
  town, 16 from 60 km/h, 15.5 from 90 km/h; tilt 50°; puck low on the screen), with
  `visibleLayers` for navigation mode.
- `Style.setNavigationLabels` (Android) and `MLNStyle.setNavigationLabels` (iOS), for apps that
  drive MapLibre themselves: buildings and building numbers at the navigation camera's zoom.
- `MapPuck.speedMps`. `RemaplyNavigator` fills it, and the follow camera zooms out with it.

### Changed

- The style loader also adds a navigation copy of the building layers, so buildings stay visible
  when the navigation camera zooms out at speed.

### Fixed

- iOS: the map style never loaded when the style's host serves its own fonts. The font check read
  a binary glyph file as text, which throws on Kotlin/Native.

## [0.1.0] - 2026-11-26

First release, for Android (Jetpack Compose) and iOS (SwiftUI).

### Added

- `RemaplyMap` / `RemaplyMapView`: the Remaply map with markers, route lines, the user's position,
  camera focus and follow, and building numbers while navigating.
- `RemaplyNavigationView`: a complete turn-by-turn screen to a destination or along a route, with a
  maneuver banner and the turn after it, voice instructions, follow camera, speed, rerouting, stops,
  arrival, and simulated drives.
- Search (`Remaply.search`, `RemaplySDK.search`), nearby search, and a debounced `SearchController`.
- Directions (`Remaply.directions`, `RemaplySDK.routes`) with alternatives, stops and steps, and a
  `DirectionsController`.
- `RemaplyNavigator`: the navigation engine on its own, for custom UIs.
- The API key read from `REMAPLY_API_KEY` (Android manifest placeholder; iOS Info.plist or
  environment), and app identity headers for keys restricted to apps.

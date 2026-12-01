# Third-party notices

The Remaply Maps SDK source code is Copyright 2026 Remaply and licensed under the
[Apache License 2.0](LICENSE). It uses the third-party software and map data below, each under its
own licence.

## Compiled into RemaplyCore.xcframework (iOS)

The iOS core framework is a static Kotlin/Native binary. It contains compiled code from these
libraries, all under the [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0):

| Library | Copyright |
|---|---|
| Kotlin standard library and Kotlin/Native runtime | JetBrains s.r.o. and Kotlin Programming Language contributors |
| kotlinx.coroutines | JetBrains s.r.o. and contributors |
| kotlinx.serialization | JetBrains s.r.o. and contributors |
| kotlinx-io, kotlinx-atomicfu | JetBrains s.r.o. and contributors |
| Ktor client (core, Darwin engine) | JetBrains s.r.o. and contributors |

## Dependencies resolved by your build (Android and iOS)

These are not bundled in the SDK's own artifacts; Gradle or SwiftPM downloads them into your app.

| Library | Licence |
|---|---|
| MapLibre Native (Android `org.maplibre.gl:android-sdk`, iOS `maplibre-gl-native-distribution`) | [BSD 2-Clause](https://github.com/maplibre/maplibre-native/blob/main/LICENSE.md), plus the third-party licences listed there |
| Kotlin, kotlinx.coroutines, kotlinx.serialization, Ktor | Apache 2.0 |
| OkHttp | Apache 2.0 |
| AndroidX and Jetpack Compose (including Material icons) | Apache 2.0 |

## Web package (`@remaply/maps`)

The npm package bundles no third-party code. Your app installs its one peer dependency:

| Library | Licence |
|---|---|
| MapLibre GL JS (`maplibre-gl`) | [BSD 3-Clause](https://github.com/maplibre/maplibre-gl-js/blob/main/LICENSE.txt), plus the third-party licences listed there |

## Map data

The map, search and directions use data served by the Remaply API. The data is not covered by the
SDK's Apache licence; each source has its own licence and requires the attribution shown in the
map's ⓘ button:

| Source | Licence | Required attribution |
|---|---|---|
| Remaply | Remaply Terms of Service | © Remaply |
| OpenStreetMap | [ODbL 1.0](https://opendatacommons.org/licenses/odbl/1-0/) | © OpenStreetMap contributors |
| Overture Maps Foundation | [CDLA-Permissive-2.0](https://cdla.dev/permissive-2-0/) and ODbL 1.0, depending on the theme | © Overture Maps Foundation |
| ESA WorldCover | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) | © ESA WorldCover project 2021 / Contains modified Copernicus Sentinel data (2021) processed by ESA WorldCover consortium |

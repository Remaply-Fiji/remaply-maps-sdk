# Licensing and attribution

## The SDK

The SDK source code is Copyright 2026 Remaply and licensed under the
[Apache License 2.0](../LICENSE). You may use it in free and commercial, open and closed-source
apps. If you redistribute the SDK itself (its source, or a modified copy), include the
[LICENSE](../LICENSE) and [NOTICE](../NOTICE) files and mark the files you changed.

The licence covers the code only. It does not cover:

- **The Remaply API, tiles and data.** Using them needs an API key and is governed by the Remaply
  Terms of Service.
- **The Remaply name and logo.** The licence grants no trademark rights.

## What your app must include

Your app's licences or acknowledgements screen (or its documentation) should list:

- **Remaply Maps SDK:** Apache 2.0, with the text of [NOTICE](../NOTICE).
- **MapLibre GL JS** (websites using `@remaply/maps`): BSD 3-Clause.
- **MapLibre Native:** BSD 2-Clause. Its licence asks you to reproduce its copyright notice in the
  documentation or other materials shipped with your app.
- **The Apache 2.0 libraries** the SDK brings in: Kotlin, kotlinx.coroutines, kotlinx.serialization,
  Ktor, and on Android OkHttp, AndroidX and Jetpack Compose.

On Android, the [OSS Licenses Gradle plugin](https://developers.google.com/android/guides/opensource)
or [AboutLibraries](https://github.com/mikepenz/AboutLibraries) can generate that screen. The full
list is in [THIRD-PARTY-NOTICES.md](../THIRD-PARTY-NOTICES.md).

## Map data attribution

The map shows an ⓘ button with the data attribution. The data licences (ODbL, CDLA, CC BY) require
it: keep it visible, and do not cover it with your own UI. If you show map data without the map
(for example search results), credit the sources in your app's about screen:

© Remaply · © OpenStreetMap contributors · © Overture Maps Foundation · © ESA WorldCover project
2021 / Contains modified Copernicus Sentinel data (2021) processed by ESA WorldCover consortium

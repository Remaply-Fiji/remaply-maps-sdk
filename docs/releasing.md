# Releasing

For the people who maintain the SDK. App developers only need the
[getting started guides](../README.md#documentation).

Both platforms are released together, from one git tag:

```
scripts/release.sh 0.2.0
  ├─ builds RemaplyCore.xcframework.zip and writes its checksum into Package.swift
  ├─ commits, tags 0.2.0, pushes
  ├─ creates the GitHub release 0.2.0 with the zip attached ─► SwiftPM (iOS)
  └─ asks JitPack to build the tag ─────────────────────────► Gradle (Android)
```

There is no artifact repository to run and no signing keys.

## Requirements

- macOS with Xcode (to build the iOS framework), JDK 17, the Android SDK.
- [`gh`](https://cli.github.com), signed in with push access to the repository.
- A clean working tree on `main`.

## Versioning

[Semantic versioning](https://semver.org), tags **without** a `v` (`0.2.0`), because SwiftPM resolves
plain version tags. Pre-releases: `0.2.0-beta.1` (marked as pre-release on GitHub; SwiftPM does not
pick them for `from:` requirements).

Before 1.0.0, a minor version (0.x.0) may change the API.

## Releasing a version

1. Make sure CI is green on `main`.
2. In `CHANGELOG.md`, move the *Unreleased* entries under `## [0.2.0] - YYYY-MM-DD`.
3. If the install snippets in `README.md` and `docs/getting-started-*.md` should show the new version,
   update them.
4. Run:

   ```bash
   scripts/release.sh 0.2.0
   ```

   It sets `sdkVersion` in `gradle.properties`, builds and tests, builds the iOS framework, writes
   `coreVersion` and `coreChecksum` in `Package.swift`, commits, tags, pushes, creates the GitHub
   release with `RemaplyCore.xcframework.zip`, and triggers the JitPack build.

5. Check:
   - JitPack: https://jitpack.io/#Remaply-Fiji/remaply-maps-sdk shows the tag with a green build.
   - SwiftPM: a new project can add the package at the new version.

## If something goes wrong

- **JitPack build failed:** open the log from the JitPack page. Fix on `main`, then release a new
  patch version; JitPack caches each tag's result.
- **Wrong checksum in Package.swift:** never replace the zip of a published release (SwiftPM caches
  checksums). Release a new patch version.

## Releasing the web package

`@remaply/maps` (in `web/`) is versioned on its own, because it has its own API and release
cadence. Its tags are `web-0.1.0`, so they never clash with the Android and iOS tags.

1. Make sure CI is green on `main`.
2. In `CHANGELOG.md`, move the web entries under `## [web-0.1.0] - YYYY-MM-DD`.
3. Set the version in `web/package.json` and `web/src/version.ts` (a test checks they match).
4. Publish from `web/` with an npm account that can publish to the `@remaply` scope:

   ```bash
   cd web
   npm ci && npm test
   npm publish --access public --provenance   # prepack copies LICENSE and NOTICE and builds dist/
   git tag web-0.1.0 && git push origin web-0.1.0
   ```

   `--provenance` needs to run from GitHub Actions; from a laptop, leave it out.

5. Check: `npm view @remaply/maps version`, and a new Vite app can install and show the map.

A published npm version can never be republished: fix forward with a patch version.

## Releasing the React Native package

`@remaply/maps-react-native` (in `react-native/`) has the SDK's version, and `scripts/release.sh`
sets it. Publish it **after** the SDK release: its Android module asks JitPack for that version, and
its podspec downloads that release's `RemaplyCore.xcframework.zip` and checks it against the
checksum in `Package.swift`.

1. Release the SDK (above) and check that JitPack built the tag.
2. Publish from `react-native/` with an npm account that can publish to the `@remaply` scope:

   ```bash
   cd react-native
   npm ci && npm test && npm run typecheck && npm run lint
   npm publish --access public --provenance   # prepack copies the iOS sources and the core's checksum, then builds
   git tag react-native-0.4.0 && git push origin react-native-0.4.0
   ```

   `prepack` runs `scripts/sync-native.js`, which copies `ios/Sources/RemaplyMaps` into the package
   and reads `coreVersion` and `coreChecksum` from `Package.swift`: publish from the release commit.
   `--provenance` needs to run from GitHub Actions; from a laptop, leave it out.

3. Check: `npm view @remaply/maps-react-native version`; a new React Native app (and an Expo app
   with the plugin) installs it, builds for Android and iOS, and shows the map.

## Local development

- Android: open the repository in Android Studio; `sample` uses the libraries from source.
- iOS: `scripts/build-xcframework.sh` builds the core into `ios/Frameworks/` (git-ignored);
  `Package.swift` uses that copy instead of the released one whenever it exists. Rebuild it after
  changing Kotlin code. Delete `ios/Frameworks/` to test against the released binary.
- Tests: `./gradlew :remaply-maps-core:testDebugUnitTest` (and `iosSimulatorArm64Test` for the iOS
  side of the core).
- Web: in `web/`, `npm ci`, then `npm test`, `npm run typecheck` and `npm run build`.
- React Native: in `react-native/`, `npm ci`, then `npm test`, `npm run typecheck` and `npm run lint`.
  `samples/react-native` uses the package from `react-native/` and the SDK from this repository; its
  README says how (Maven local for Android, `ios/Frameworks` and `npm run sync-native` for iOS).
  `samples/web` uses the package from `web/` (`file:../../web`): run `npm run build` in `web/` first.

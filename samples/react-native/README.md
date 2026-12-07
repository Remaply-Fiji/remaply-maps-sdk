# Remaply Maps React Native sample

A map with place search, and navigation (real or simulated) to the place you pick, on Android and
iOS, with [`@remaply/maps-react-native`](../../react-native). Everything Remaply in it is in
[`App.tsx`](App.tsx).

It uses the package from this repository (`file:../../react-native`, its TypeScript source through
Metro) and the native SDK built from this repository, so it shows the code as it is now.

You need a **publishable** Remaply API key (`rmp_pk_...`) with the `tiles`, `styles`, `search`,
`autocomplete`, `geocode` and `routing` scopes, and the React Native toolchain
([Set up your environment](https://reactnative.dev/docs/set-up-your-environment)).

```sh
npm install
```

## Android

1. Put the key in `local.properties` at the **repository root** (git-ignored), as for
   `samples/android`:

   ```properties
   REMAPLY_API_KEY=rmp_pk_...
   ```

   or set `REMAPLY_API_KEY` in your environment.

2. Publish the SDK from this repository to your local Maven repository, at the package's version
   (again after changing the Kotlin code):

   ```sh
   cd ../..
   VERSION=$(node -p "require('./react-native/package.json').version") JITPACK=true \
     ./gradlew :remaply-maps-core:publishToMavenLocal :remaply-maps-android:publishToMavenLocal
   cd samples/react-native
   ```

3. `npm run android`

## iOS

1. Build the SDK's core and copy the iOS sources into the package (again after changing the Kotlin
   or Swift code):

   ```sh
   ../../scripts/build-xcframework.sh
   (cd ../../react-native && npm run sync-native)
   cd ios && pod install && cd ..
   ```

2. Run with the key in the environment, which Xcode reads into `$(REMAPLY_API_KEY)` in Info.plist:

   ```sh
   REMAPLY_API_KEY=rmp_pk_... npm run ios
   ```

   From Xcode instead: add a user-defined build setting `REMAPLY_API_KEY` to the app target (keep it
   out of git).

## What to try

- Search ("hospital", "cafe"), pick a suggestion: the map flies to a place, or lists a category.
- Search "Taveuni" or "Macuata": the map outlines the island or province and fits it on screen.
- Type "pharmacy in labasa": a category in an area.
- **Simulate** drives there from Suva without GPS: banner, voice, rerouting, arrival. In debug builds
  a small label shows what `onProgress` reports.
- **Navigate** uses your position (the app asks for location permission).

# Getting started on React Native

Requirements: React Native 0.76 or later (the New Architecture or the old one), or Expo SDK 52 or
later with a [development build](https://docs.expo.dev/develop/development-builds/introduction/)
(Expo Go cannot load the SDK's native code). Android 8.0 (API 26) or later, iOS 16 or later.

`@remaply/maps-react-native` is the native SDK behind a TypeScript API: the map and the navigation
screen are the same Compose and SwiftUI views native apps get. On Android it brings
`remaply-maps-android` from JitPack; on iOS its pod builds the SDK, downloading the core
(`RemaplyCore.xcframework`) from the GitHub release. Nothing else to add to Gradle or the Podfile.

You need a **publishable** API key (`rmp_pk_...`) from Remaply Console with the `tiles`, `styles`,
`search`, `autocomplete`, `geocode` and `routing` scopes. See [API key](api-key.md).

## Expo

### 1. Install

```sh
npx expo install @remaply/maps-react-native
```

### 2. Add the plugin

In `app.json` (or `app.config.js`):

```json
{
  "expo": {
    "plugins": [
      [
        "@remaply/maps-react-native",
        {
          "apiKey": "rmp_pk_...",
          "locationWhenInUsePermission": "Your location is shown on the map and used for navigation."
        }
      ]
    ]
  }
}
```

| Option | |
|---|---|
| `apiKey` | Your publishable key. Leave it out to keep it out of `app.json`: the build then reads `REMAPLY_API_KEY` from its environment, e.g. an [EAS environment variable](https://docs.expo.dev/eas/environment-variables/). |
| `locationWhenInUsePermission` | Why the app uses the location, shown by iOS when it asks. Optional. |

On `npx expo prebuild` and in EAS Build the plugin sets the key (Android manifest placeholder, iOS
Info.plist), the iOS location text, Android `minSdkVersion` 26 and the iOS deployment target 16.0.
A secret key (`rmp_sk_`) is refused.

**Expo SDK 52–54** build Android with Kotlin 1.9–2.1, older than the SDK needs (see
[Kotlin](#kotlin-on-react-native-076081)); set it with
[`expo-build-properties`](https://docs.expo.dev/versions/latest/sdk/build-properties/):
`["expo-build-properties", { "android": { "kotlinVersion": "2.2.0" } }]`. Expo SDK 55 and later
need nothing.

### 3. Build

```sh
npx expo prebuild
npx expo run:android   # or run:ios
```

or `eas build --profile development`. Then go on with [Show the map](#show-the-map).

## Bare React Native

### 1. Install

```sh
npm install @remaply/maps-react-native
cd ios && pod install
```

### 2. Android

In `android/build.gradle`, raise the minimum to Android 8.0:

```groovy
buildscript {
    ext {
        minSdkVersion = 26
    }
}
```

In `android/app/build.gradle`, give the SDK its key. The SDK's manifest reads `${REMAPLY_API_KEY}`,
so this line is needed even if you set the key from JavaScript (use `""` then):

```groovy
android {
    defaultConfig {
        // From the environment, or local.properties, so it stays out of git.
        manifestPlaceholders = [REMAPLY_API_KEY: System.getenv("REMAPLY_API_KEY") ?: ""]
    }
}
```

#### Kotlin on React Native 0.76–0.81

The Android SDK is built with Kotlin 2.3, which apps compile against with Kotlin 2.2 or later. React
Native 0.82 and later use Kotlin 2.2 already. On 0.76–0.81, set it in `android/build.gradle`:

```groovy
buildscript {
    ext {
        kotlinVersion = "2.2.0"
    }
    dependencies {
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.2.0")
    }
}
```

Otherwise the build stops with "Module was compiled with an incompatible version of Kotlin. The
binary version of its metadata is 2.3.0".

The location permissions come with the SDK's manifest. The SDK comes from JitPack, which React
Native adds to every project unless you turned it off (`includeJitpackRepository=false`); then add
`maven { url "https://jitpack.io" }` to your repositories.

### 3. iOS

In `ios/Podfile`:

```ruby
platform :ios, '16.0'
```

In `ios/<App>/Info.plist`:

```xml
<key>REMAPLY_API_KEY</key>
<string>$(REMAPLY_API_KEY)</string>
<key>NSLocationWhenInUseUsageDescription</key>
<string>Your location is shown on the map and used for navigation.</string>
```

and define `REMAPLY_API_KEY` as a build setting, e.g. in a git-ignored xcconfig, or in the
environment of `xcodebuild` / `npx react-native run-ios`. Then `cd ios && pod install`.

The first `pod install` downloads `RemaplyCore.xcframework.zip` (about 10 MB) from the SDK's GitHub
release and checks its SHA-256 before using it.

### Setting the key in code instead

```ts
import { configure } from '@remaply/maps-react-native';

await configure({ apiKey: 'rmp_pk_...' }); // before the first map, search or route
```

## Show the map

```tsx
import { RemaplyMapView, requestLocationPermission } from '@remaply/maps-react-native';

export function MapScreen() {
  useEffect(() => {
    requestLocationPermission(); // for the blue dot
  }, []);

  return (
    <RemaplyMapView
      style={{ flex: 1 }}
      showsUserLocation
      markers={[{ id: 'cwm', location: { lat: -18.1351, lon: 178.4351 }, title: 'CWM Hospital' }]}
      onMarkerPress={(id) => console.log('tapped', id)}
    />
  );
}
```

## Search and navigate

```tsx
import { RemaplyNavigationView, search } from '@remaply/maps-react-native';

const [place] = await search('CWM Hospital');

// Full screen, e.g. as its own screen or in a modal:
<RemaplyNavigationView
  style={StyleSheet.absoluteFill}
  destination={{ label: place.name, location: place.location }}
  onExit={() => navigation.goBack()}
/>
```

The navigation screen asks for location permission, routes from the user's position and guides them
there. `simulate` drives the route without GPS, for demos and testing.

More in [React Native](react-native.md). A complete app: [`samples/react-native`](../samples/react-native).

## What your app must include

The map shows its attribution button; keep it visible. See [Licensing and attribution](licensing.md).

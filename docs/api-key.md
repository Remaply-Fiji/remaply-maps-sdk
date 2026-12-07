# API key

Every request the SDK makes (map style, tiles, search, routes) carries your Remaply API key. Use a
**publishable** key (`rmp_pk_...`), never a secret one (`rmp_sk_...`): it ships inside your app.
The SDK refuses to send a secret key: requests fail with `secret_api_key`, and
`Remaply.isConfigured` is false. If that happens, rotate the secret key in Remaply Console, because
it may already be in a build you shipped.

The key goes in the `X-Api-Key` header, only to the Remaply API's exact origin (scheme, host and
port) over HTTPS. Font servers, third-party style hosts and anything else never get it.

The key needs these scopes, set in Remaply Console:

| Scope | Used for |
|---|---|
| `styles` | The map style |
| `tiles` | Map tiles and icons |
| `search` | Text search, categories and area outlines |
| `autocomplete` | Suggestions while the user types |
| `geocode` | Nearby search, also in an area |
| `routing` | Directions and navigation |

## Where the SDK finds the key

You do not pass the key to the SDK in code. It looks for `REMAPLY_API_KEY` in your app's
configuration when it first needs it.

### Android

The SDK's manifest declares the key as a placeholder that your app fills in. One line in
`app/build.gradle.kts`:

```kotlin
android {
    defaultConfig {
        manifestPlaceholders["REMAPLY_API_KEY"] = System.getenv("REMAPLY_API_KEY") ?: ""
    }
}
```

Android Studio does not always see variables from your shell. To keep the key in the git-ignored
`local.properties` instead (`REMAPLY_API_KEY=rmp_pk_...`), read both:

```kotlin
import java.util.Properties

val remaplyApiKey: String = System.getenv("REMAPLY_API_KEY")
    ?: rootProject.file("local.properties").takeIf { it.exists() }
        ?.let { file -> Properties().apply { file.inputStream().use(::load) }.getProperty("REMAPLY_API_KEY") }
    ?: ""

android {
    defaultConfig {
        manifestPlaceholders["REMAPLY_API_KEY"] = remaplyApiKey
    }
}
```

On CI, set `REMAPLY_API_KEY` as a secret environment variable of the build.

If the placeholder is missing, the build stops with *"requires a placeholder substitution but no
value for <REMAPLY_API_KEY> is provided"*: add the line above (it may be `""` if you set the key in
code).

### iOS

The SDK reads `REMAPLY_API_KEY` from the app's **Info.plist**, then from the **environment**.

1. In Info.plist, add `REMAPLY_API_KEY` with the value `$(REMAPLY_API_KEY)`.
2. Define the build setting, best in an `.xcconfig` file that git ignores:

   ```
   // Secrets.xcconfig (add it to .gitignore)
   REMAPLY_API_KEY = rmp_pk_live_...
   ```

   and include it from the configuration file your target uses (`#include? "Secrets.xcconfig"`),
   or set it under the target's *Build Settings › User-Defined*.

For quick experiments, an environment variable in the Xcode scheme (*Edit Scheme › Run ›
Arguments › Environment Variables*: `REMAPLY_API_KEY`) also works, but only when the app is launched
from Xcode. Release builds need the Info.plist entry.

## Setting the key in code

To fetch the key from your own backend or remote config, set it before the first map or request:

```kotlin
Remaply.configure(apiKey = key)                                   // Android
```

```swift
RemaplySDK.configure(apiKey: key)                                 // iOS
```

`configure(apiKey, apiBaseUrl)` points the SDK at another Remaply API, such as a staging
environment. The URL must be `https://`. `http://` is accepted only for an API on your own
machine (`localhost`, `127.0.0.1`, or `10.0.2.2` from the Android emulator). Any other URL is a
programming error: Android throws `IllegalArgumentException`, and iOS stops at a precondition.

## Restricting the key to your app

Publishable keys can be extracted from an app, so restrict them in Remaply Console to your apps. The
SDK identifies your app on every request, including the map's own tile requests:

| Platform | Headers | Allow in Remaply Console |
|---|---|---|
| Android | `X-Android-Package`, `X-Android-Cert` | The package name and the SHA-1 of the signing certificate (debug and release keys differ) |
| iOS | `X-Ios-Bundle-Identifier` | The bundle id |

The SHA-1 of a keystore: `keytool -list -v -keystore my.keystore -alias my-alias`. For Play App
Signing, use the app signing key's SHA-1 from Play Console.

Restrictions stop casual reuse of your key, not a determined attacker: the app identity headers can be
copied from your app. Also give every key **only the scopes it needs** and a **quota** in Remaply
Console, and rotate it if you see traffic you do not expect.

## Checking

`Remaply.isConfigured` (Android) or `RemaplySDK.isConfigured` (iOS) is true once a key is found.
Without a key, the map shows *"The Remaply API key is missing"*, and requests fail with the error
code `missing_api_key`.

// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps

import platform.Foundation.NSBundle
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSUserDefaults

internal actual object PlatformEnvironment {
    actual val platformName: String = "ios"

    /**
     * `REMAPLY_API_KEY` from Info.plist (usually `$(REMAPLY_API_KEY)`, filled from a build setting
     * or xcconfig), else from the process environment (an Xcode scheme's environment variable, for
     * development). An unresolved `$(...)` counts as no key.
     */
    actual fun apiKey(): String? {
        val plist = (NSBundle.mainBundle.objectForInfoDictionaryKey(KEY) as? String)?.clean()
        if (!plist.isNullOrEmpty()) return plist
        return (NSProcessInfo.processInfo.environment[KEY] as? String)?.clean()?.takeIf { it.isNotEmpty() }
    }

    actual fun identityHeaders(): Map<String, String> =
        NSBundle.mainBundle.bundleIdentifier?.let { mapOf("X-Ios-Bundle-Identifier" to it) } ?: emptyMap()

    actual fun storedString(key: String): String? =
        NSUserDefaults.standardUserDefaults.stringForKey("$DEFAULTS_PREFIX$key")

    actual fun storeString(key: String, value: String) {
        NSUserDefaults.standardUserDefaults.setObject(value, forKey = "$DEFAULTS_PREFIX$key")
    }

    private const val DEFAULTS_PREFIX = "com.remaply.maps."

    private fun String.clean(): String? = trim().trim('"').takeUnless { it.isEmpty() || it.startsWith("$(") }

    private const val KEY = "REMAPLY_API_KEY"
}

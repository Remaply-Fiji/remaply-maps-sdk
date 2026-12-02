// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

/**
 * Expo config plugin for @remaply/maps-react-native. In app.json:
 *
 * ```json
 * { "expo": { "plugins": [["@remaply/maps-react-native", { "apiKey": "rmp_pk_..." }]] } }
 * ```
 *
 * On `expo prebuild` (and EAS Build) it sets what a bare app sets by hand:
 *  - the API key: Android's `REMAPLY_API_KEY` manifest placeholder and iOS's Info.plist entry. Without
 *    `apiKey`, both take `REMAPLY_API_KEY` from the build's environment (e.g. an EAS secret);
 *  - the iOS location permission text (`NSLocationWhenInUseUsageDescription`);
 *  - the iOS background modes for navigation in the background (`location`, `audio`), unless
 *    `backgroundNavigation` is false;
 *  - the minimum versions the SDK needs: Android 8.0 (API 26) and iOS 16.
 */

import type { ConfigPlugin } from '@expo/config-plugins';
import {
  addBackgroundModes,
  apiKeyPlaceholderBlock,
  NAVIGATION_BACKGROUND_MODES,
  MIN_ANDROID_SDK,
  MIN_IOS_VERSION,
  raiseVersion,
  setApiKeyPlaceholder,
} from './helpers';

// Expo projects resolve the plugin API through `expo`, so it matches the project's Expo version.

const plugins: typeof import('@expo/config-plugins') = (() => {
  try {
    return require('expo/config-plugins');
  } catch {
    return require('@expo/config-plugins');
  }
})();

export interface RemaplyMapsPluginProps {
  /**
   * A publishable Remaply API key (`rmp_pk_...`). It ends up in the app, as all mobile keys do;
   * restrict it to your app in Remaply Console. Leave it out to take `REMAPLY_API_KEY` from the
   * build environment instead, keeping it out of app.json.
   */
  apiKey?: string;
  /** Why the app uses the location, shown by iOS when it asks. */
  locationWhenInUsePermission?: string;
  /**
   * Add the iOS background modes (`location`, `audio`) that keep navigation going while the app
   * is in the background. Default true. Android needs nothing: the SDK's manifest declares it.
   */
  backgroundNavigation?: boolean;
}

const DEFAULT_LOCATION_TEXT = 'Your location is shown on the map and used for navigation.';

const withRemaplyMaps: ConfigPlugin<RemaplyMapsPluginProps | void> = (config, props) => {
  const { apiKey, locationWhenInUsePermission, backgroundNavigation = true } = props ?? {};
  if (apiKey !== undefined && /^rmp_sk_/.test(apiKey.trim())) {
    throw new Error(
      '@remaply/maps-react-native: apiKey is a secret key (rmp_sk_). Apps must use a publishable rmp_pk_ key.'
    );
  }

  config = plugins.withAppBuildGradle(config, (c) => {
    if (c.modResults.language !== 'groovy') {
      throw new Error(
        '@remaply/maps-react-native: app/build.gradle.kts is not supported yet. Add manifestPlaceholders["REMAPLY_API_KEY"] by hand.'
      );
    }
    c.modResults.contents = setApiKeyPlaceholder(
      c.modResults.contents,
      apiKeyPlaceholderBlock(apiKey)
    );
    return c;
  });

  config = plugins.withGradleProperties(config, (c) => {
    const current = c.modResults.find(
      (item): item is { type: 'property'; key: string; value: string } =>
        item.type === 'property' && item.key === 'android.minSdkVersion'
    );
    const value = raiseVersion(current?.value, String(MIN_ANDROID_SDK));
    if (current) current.value = value;
    else c.modResults.push({ type: 'property', key: 'android.minSdkVersion', value });
    return c;
  });

  config = plugins.withInfoPlist(config, (c) => {
    c.modResults.REMAPLY_API_KEY = apiKey?.trim() || '$(REMAPLY_API_KEY)';
    c.modResults.NSLocationWhenInUseUsageDescription =
      locationWhenInUsePermission ??
      (c.modResults.NSLocationWhenInUseUsageDescription as string | undefined) ??
      DEFAULT_LOCATION_TEXT;
    if (backgroundNavigation) {
      c.modResults.UIBackgroundModes = addBackgroundModes(
        c.modResults.UIBackgroundModes,
        NAVIGATION_BACKGROUND_MODES
      );
    }
    return c;
  });

  config = plugins.withPodfileProperties(config, (c) => {
    const current = c.modResults['ios.deploymentTarget'] as string | undefined;
    c.modResults['ios.deploymentTarget'] = raiseVersion(current, MIN_IOS_VERSION);
    return c;
  });

  return config;
};

export default plugins.createRunOncePlugin(
  withRemaplyMaps,
  '@remaply/maps-react-native',

  require('../../package.json').version
);

// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import { TurboModuleRegistry, type TurboModule } from 'react-native';

/**
 * The native module. Requests and results cross the bridge as JSON strings in the Remaply API's
 * own shape, decoded on the native side by the SDK's `RemaplyBridge`, so the old and New
 * Architecture behave the same. Use the typed functions in `sdk.ts`, not this.
 */
export interface Spec extends TurboModule {
  /** The native SDK version, e.g. `0.4.0`. */
  getVersion(): string;
  /** True when a publishable API key was found or set. */
  isConfigured(): boolean;
  /** Use `apiKey` (and another API, when `apiBaseUrl` is not empty). Rejects an invalid URL. */
  configure(apiKey: string, apiBaseUrl: string): Promise<void>;
  /** `{query, near?, limit?, area?, categories?, radius_m?, country?}` → `[Place]`. */
  search(requestJson: string): Promise<string>;
  /** `{near, categories?, radius_m?, limit?}` or `{area, near?, categories?, limit?}` → `[Place]`. */
  nearby(requestJson: string): Promise<string>;
  /** `{query, near?, country?, limit?}` → `[Suggestion]`. */
  autocomplete(requestJson: string): Promise<string>;
  /** → `PlaceCategories`. */
  categories(): Promise<string>;
  /** → `AreaOutline`, or `null`. */
  areaOutline(areaId: string): Promise<string>;
  /** `{points, profile?, alternatives?}` → `[Route]`. */
  route(requestJson: string): Promise<string>;
  /** Asks for "when in use" location permission; resolves whether it is granted. */
  requestLocationPermission(): Promise<boolean>;
}

export default TurboModuleRegistry.getEnforcing<Spec>('RNRemaplyMaps');

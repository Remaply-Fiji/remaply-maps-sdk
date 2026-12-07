// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import { isSecretKey, validatedApiBaseUrl } from "./security.js";
import { VERSION } from "./version.js";

/** The Remaply Platform API. */
export const DEFAULT_API_BASE_URL = "https://api.remaply.com";

/** Default of `buildingMinZoom`: the first zoom the tiles have buildings in. */
export const BUILDING_MIN_ZOOM = 15;

/** Default of `addressNumberMinZoom`: the first zoom the tiles have building numbers in. */
export const ADDRESS_NUMBER_MIN_ZOOM = 15;

export interface RemaplyOptions {
  /**
   * A publishable key (`rmp_pk_...`) from Remaply Console with the `styles`, `tiles`, `search`,
   * `autocomplete`, `geocode` and `routing` scopes. Restrict it to your website's origins in Remaply Console: it
   * ships in your page. A secret key (`rmp_sk_...`) is refused.
   */
  apiKey: string;
  /**
   * Another Remaply API, such as staging. Must be `https://` (`http://` only for localhost).
   * Default `https://api.remaply.com`.
   */
  apiBaseUrl?: string;
  /**
   * A MapLibre style URL to show instead of Remaply's default style. It needs a vector source
   * named `remaply`; the SDK points it at the Remaply tiles. Empty: the default style.
   */
  mapStyleUrl?: string;
  /**
   * Zoom from which the map shows buildings. Default 15, the first zoom the tiles have buildings
   * in. Null: the tiles' own zooms (17 for most buildings).
   */
  buildingMinZoom?: number | null;
  /** Zoom from which the map shows building numbers. Default 15. Null: the tiles' own zooms (18 for most). */
  addressNumberMinZoom?: number | null;
  /**
   * Whether navigation mode (`setNavigationMode`, `RemaplyMap.setNavigating`) shows buildings in 3D,
   * raised to their height. Default true. False: flat buildings while navigating, as on the map.
   */
  navigationBuildings3D?: boolean;
}

interface Settings {
  apiKey: string;
  apiBaseUrl: string;
  mapStyleUrl: string;
  tileset: string;
  buildingMinZoom: number | null;
  addressNumberMinZoom: number | null;
  navigationBuildings3D: boolean;
}

const settings: Settings = {
  apiKey: "",
  apiBaseUrl: DEFAULT_API_BASE_URL,
  mapStyleUrl: "",
  tileset: "remaply",
  buildingMinZoom: BUILDING_MIN_ZOOM,
  addressNumberMinZoom: ADDRESS_NUMBER_MIN_ZOOM,
  navigationBuildings3D: true,
};

/**
 * Set the API key, once, before the first map or request.
 *
 * ```ts
 * configure({ apiKey: import.meta.env.VITE_REMAPLY_API_KEY });
 * ```
 *
 * Throws when `apiBaseUrl` is not `https://` (a programming error).
 */
export function configure(options: RemaplyOptions): void {
  const apiBaseUrl = validatedApiBaseUrl(options.apiBaseUrl ?? DEFAULT_API_BASE_URL);
  settings.apiKey = (options.apiKey ?? "").trim();
  settings.apiBaseUrl = apiBaseUrl;
  if (options.mapStyleUrl !== undefined) settings.mapStyleUrl = options.mapStyleUrl.trim();
  if (options.buildingMinZoom !== undefined) settings.buildingMinZoom = options.buildingMinZoom;
  if (options.addressNumberMinZoom !== undefined) settings.addressNumberMinZoom = options.addressNumberMinZoom;
  if (options.navigationBuildings3D !== undefined) settings.navigationBuildings3D = options.navigationBuildings3D;
  if (isSecretKey(settings.apiKey) && typeof console !== "undefined") {
    console.error(
      "[Remaply] A secret API key (rmp_sk_) was passed to configure(). It is never sent from a browser: " +
        "use a publishable rmp_pk_ key, and rotate this secret key in Remaply Console.",
    );
  }
}

/**
 * True when a publishable API key is set. Without one, every request fails with
 * `missing_api_key`. A secret key does not count: requests fail with `secret_api_key`.
 */
export function isConfigured(): boolean {
  return settings.apiKey !== "" && !isSecretKey(settings.apiKey);
}

/** The SDK version, e.g. `0.1.0`. */
export const version: string = VERSION;

/** Internal: read by the SDK's modules. Not exported from the package. */
export function currentSettings(): Readonly<Settings> {
  return settings;
}

/** Internal, for tests: back to the defaults. */
export function resetForTests(): void {
  settings.apiKey = "";
  settings.apiBaseUrl = DEFAULT_API_BASE_URL;
  settings.mapStyleUrl = "";
  settings.tileset = "remaply";
  settings.buildingMinZoom = BUILDING_MIN_ZOOM;
  settings.addressNumberMinZoom = ADDRESS_NUMBER_MIN_ZOOM;
  settings.navigationBuildings3D = true;
}

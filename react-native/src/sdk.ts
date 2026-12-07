// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import { toRemaplyError } from './errors';
import {
  autocompleteRequest,
  nearbyInAreaRequest,
  nearbyRequest,
  parseList,
  routeRequest,
  searchRequest,
  type AutocompleteOptions,
  type NearbyInAreaOptions,
  type NearbyOptions,
  type RouteOptions,
  type SearchOptions,
} from './requests';
import NativeRemaplyMaps from './specs/NativeRemaplyMaps';
import type { AreaOutline, LatLon, Place, PlaceCategories, Route, Suggestion } from './types';

const SEARCH_FAILED = 'Search failed. Please try again.';
const DIRECTIONS_FAILED = 'Could not get directions. Please try again.';

/**
 * Use `apiKey` (a publishable `rmp_pk_...` key) instead of the one from the app's configuration
 * (`REMAPLY_API_KEY` in the Android manifest placeholder or iOS Info.plist; see the Expo plugin).
 * `apiBaseUrl` points the SDK at another Remaply API, such as staging; it must be `https://`.
 */
export async function configure(options: { apiKey: string; apiBaseUrl?: string }): Promise<void> {
  try {
    await NativeRemaplyMaps.configure(options.apiKey, options.apiBaseUrl ?? '');
  } catch (e) {
    throw toRemaplyError(e, 'The Remaply configuration is not valid.');
  }
}

/** True when a publishable API key was found or set. Without one, every request fails. */
export function isConfigured(): boolean {
  return NativeRemaplyMaps.isConfigured();
}

/** The native SDK version, e.g. `0.4.0`. */
export function sdkVersion(): string {
  return NativeRemaplyMaps.getVersion();
}

/**
 * Places and addresses matching `query`, nearest to `near` first. The key needs the `search` scope.
 *
 * ```ts
 * const places = await search('hospital', { near: { lat: -18.1416, lon: 178.4419 } });
 * ```
 */
export async function search(query: string, options?: SearchOptions): Promise<Place[]> {
  const request = searchRequest(query, options);
  if (JSON.parse(request).query === '') return [];
  try {
    return parseList<Place>(await NativeRemaplyMaps.search(request));
  } catch (e) {
    throw toRemaplyError(e, SEARCH_FAILED);
  }
}

/**
 * Suggestions while the user types: categories to search ("Japanese restaurant", "Pharmacy in
 * Labasa"), then places. `useAutocomplete()` calls it when typing pauses. The key needs the
 * `autocomplete` scope.
 *
 * ```ts
 * // When a suggestion is tapped:
 * if (s.place) show(s.place);
 * else if (s.category && s.area) await nearbyInArea(s.area, { categories: [s.category] });
 * else if (s.category) await nearby(mapCenter, { categories: [s.category], radiusM: 20_000 });
 * ```
 */
export async function autocomplete(
  query: string,
  options?: AutocompleteOptions
): Promise<Suggestion[]> {
  const request = autocompleteRequest(query, options);
  if (query.trim() === '') return [];
  try {
    return parseList<Suggestion>(await NativeRemaplyMaps.autocomplete(request));
  } catch (e) {
    throw toRemaplyError(e, SEARCH_FAILED);
  }
}

/**
 * Places in an area ("pharmacies in Labasa"): `areaId` is the `id` of an area (`isArea(place)`) or the
 * `area` of a suggestion. Rejects with `area_not_found` for an unknown area. The key needs the
 * `geocode` scope.
 */
export async function nearbyInArea(
  areaId: string,
  options?: NearbyInAreaOptions
): Promise<Place[]> {
  const request = nearbyInAreaRequest(areaId, options);
  try {
    return parseList<Place>(await NativeRemaplyMaps.nearby(request));
  } catch (e) {
    throw toRemaplyError(e, SEARCH_FAILED);
  }
}

/**
 * The categories nearby search takes, most places first, and their other names. The key needs the
 * `search` scope.
 */
export async function categories(): Promise<PlaceCategories> {
  try {
    return JSON.parse(await NativeRemaplyMaps.categories()) as PlaceCategories;
  } catch (e) {
    throw toRemaplyError(e, SEARCH_FAILED);
  }
}

/**
 * The boundary of an area, to fit it on screen with `outlineBounds()`; the map draws it itself
 * (`areaOutlineId`). Null when it has none: most towns and villages are known only by a point. The
 * key needs the `search` scope.
 */
export async function areaOutline(areaId: string): Promise<AreaOutline | null> {
  try {
    return JSON.parse(await NativeRemaplyMaps.areaOutline(areaId)) as AreaOutline | null;
  } catch (e) {
    throw toRemaplyError(e, SEARCH_FAILED);
  }
}

/**
 * Places around a point, nearest first, optionally of some categories (`['hospital']`,
 * `['gas_station']`). The key needs the `geocode` scope.
 */
export async function nearby(near: LatLon, options?: NearbyOptions): Promise<Place[]> {
  const request = nearbyRequest(near, options);
  try {
    return parseList<Place>(await NativeRemaplyMaps.nearby(request));
  } catch (e) {
    throw toRemaplyError(e, SEARCH_FAILED);
  }
}

/**
 * The place or address at a point (reverse geocoding): the nearest place within `radiusM`
 * (default 100 m), or null. The key needs the `geocode` scope.
 */
export async function reverseGeocode(
  location: LatLon,
  options: { radiusM?: number } = {}
): Promise<Place | null> {
  const [place] = await nearby(location, { radiusM: options.radiusM ?? 100, limit: 1 });
  return place ?? null;
}

/**
 * Routes through `points` in order (start, stops, destination), the best first, with turn-by-turn
 * steps. The key needs the `routing` scope.
 *
 * ```ts
 * const [best, ...others] = await route([start, destination], { profile: 'car', alternatives: 2 });
 * ```
 */
export async function route(points: readonly LatLon[], options?: RouteOptions): Promise<Route[]> {
  const request = routeRequest(points, options);
  try {
    return parseList<Route>(await NativeRemaplyMaps.route(request));
  } catch (e) {
    throw toRemaplyError(e, DIRECTIONS_FAILED);
  }
}

/**
 * Ask for "when in use" location permission, if not asked yet; resolves whether the app has it.
 * For the blue dot of `RemaplyMapView` (`showsUserLocation`); `RemaplyNavigationView` asks by itself.
 */
export function requestLocationPermission(): Promise<boolean> {
  return NativeRemaplyMaps.requestLocationPermission();
}

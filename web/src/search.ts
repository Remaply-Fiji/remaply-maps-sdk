// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import { apiGet } from "./client.js";
import type { LatLon } from "./geo.js";

// Copy of the GET /v1/search, /v1/reverse, /v1/autocomplete and /v1/categories contracts
// (app/features/search/schemas.py in the API), as core/src/commonMain/.../search/ in the mobile SDK.
// Area outlines are in areas.ts. Change them together when the contract changes.

export interface Address {
  road_name?: string | null;
  building_number?: string | null;
  settlement?: string | null;
  province?: string | null;
  country_code?: string | null;
  country?: string | null;
}

export interface Place {
  id: string;
  name: string;
  /** `poi`, `address`, `administrative_area` (see `isArea()`), `road`... A string so that new values do not break your code. */
  type: string;
  category: string;
  categories: string[];
  address: Address;
  virtual_address_code?: string | null;
  location: LatLon;
  /** Metres from the point the search was biased to; null when none was sent. */
  distance_m?: number | null;
  is_verified: boolean;
  phone?: string | null;
  website?: string | null;
  brand?: string | null;
}

export interface SearchOptions {
  /** Nearest to this point first, e.g. the map centre. */
  near?: LatLon;
  /** Only results in this area: the `id` of an area (`isArea(place)`). */
  area?: string;
  /** Only these categories and their children, e.g. `["hotel"]`. */
  categories?: readonly string[];
  /** Only results within this many metres of `near` (1–100,000). Needs `near`. */
  radiusM?: number;
  /** Only results in this country: an ISO 3166-1 alpha-2 code, e.g. `FJ`. */
  country?: string;
  /** At most this many results, at most 20. Default 10. */
  limit?: number;
  /** Cancel the request, e.g. when the user types again. */
  signal?: AbortSignal;
}

export interface NearbyOptions {
  /** Overture category codes, which also match their children (`restaurant`, `atm`...). Empty: any place. */
  categories?: readonly string[];
  /** Search radius in metres, at most 150,000. Default 5000. */
  radiusM?: number;
  /** At most this many results, at most 50. Default 20. */
  limit?: number;
  signal?: AbortSignal;
}

export interface NearbyInAreaOptions extends Omit<NearbyOptions, "radiusM"> {
  /** Nearest to this point first. Default: nearest to the area's centre. */
  near?: LatLon;
}

export interface AutocompleteOptions {
  /** Places near this point first, e.g. the map centre. */
  near?: LatLon;
  /** Only places in this country: an ISO 3166-1 alpha-2 code, e.g. `FJ`. */
  country?: string;
  /** Categories and places together, at most 10. Default 6. */
  limit?: number;
  /** Cancel the request, e.g. when the user types again. */
  signal?: AbortSignal;
}

/** A suggestion while the user types: a category to search (`category`) or one place (`place`). */
export interface Suggestion {
  /** `query` (a category to search) or `place`. */
  type: "query" | "place";
  /** What to show: `Japanese restaurant`, `Pharmacy in Labasa`, or the place's name. */
  text: string;
  /** `[start, end)` character ranges of `text` that match what was typed; see `splitHighlight()`. */
  highlight: [start: number, end: number][];
  /** For a category: its code, for `nearby()`, or `nearbyInArea()` when `area` is set. */
  category: string | null;
  /** For a category typed with a place ("pharmacy in Labasa"): the id of the area to search it in. */
  area: string | null;
  /** For a place: the place, as `search()` gives it. */
  place: Place | null;
}

/** The categories nearby search takes. */
export interface PlaceCategories {
  /** The codes, most places first: `{ code: "japanese_restaurant", name: "Japanese restaurant", poi_count: 12 }`. */
  categories: { code: string; name: string; poi_count: number }[];
  /** Other names it takes: `{ name: "fuel", categories: ["fueling_station"] }`. */
  aliases: { name: string; categories: string[] }[];
}

/** A category for "search nearby". */
export interface NearbyCategory {
  id: string;
  label: string;
  categories: readonly string[];
}

/** The categories the Remaply apps offer for "search nearby". */
export const NEARBY_CATEGORIES: readonly NearbyCategory[] = [
  { id: "restaurant", label: "Restaurants", categories: ["restaurant"] },
  { id: "cafe", label: "Cafes", categories: ["cafe"] },
  { id: "hotel", label: "Hotels", categories: ["hotel"] },
  { id: "atm", label: "ATMs", categories: ["atm"] },
  { id: "gas_station", label: "Gas stations", categories: ["gas_station"] },
  { id: "pharmacy", label: "Pharmacies", categories: ["pharmacy"] },
  { id: "hospital", label: "Health", categories: ["hospital"] },
];

/** Defaults of `nearby()`. */
export const NEARBY_RADIUS_M = 5000;
export const NEARBY_LIMIT = 20;
/** The most `nearby()` takes. */
export const MAX_NEARBY_RADIUS_M = 150_000;
export const MAX_NEARBY_LIMIT = 50;

interface RawPlace extends Partial<Omit<Place, "location">> {
  id: string;
  name: string;
  location: LatLon;
}

/** Fills in what the API may leave out, so `Place` fields are always there. */
function normalize(raw: RawPlace): Place {
  return {
    ...raw,
    type: raw.type ?? "",
    category: raw.category ?? "",
    categories: raw.categories ?? [],
    address: raw.address ?? {},
    is_verified: raw.is_verified ?? false,
  };
}

/**
 * Places and addresses matching [query], nearest to `near` first when given. The key needs the
 * `search` scope.
 *
 * ```ts
 * const places = await search("hospital", { near: { lat: -18.1416, lon: 178.4419 } });
 * ```
 */
export async function search(query: string, options: SearchOptions = {}): Promise<Place[]> {
  const { near, area, categories, radiusM, country, limit = 10, signal } = options;
  const body = await apiGet<{ results: RawPlace[] }>(
    "/v1/search",
    { q: query.trim(), lat: near?.lat, lon: near?.lon, radius_m: radiusM, country, category: categories, area, limit },
    signal,
  );
  return body.results.map(normalize);
}

/**
 * Suggestions while the user types: categories to search ("Japanese restaurant", "Pharmacy in
 * Labasa"), then places. Call it when typing pauses (about 250 ms) and abort the one before. The key
 * needs the `autocomplete` scope.
 *
 * ```ts
 * const suggestions = await autocomplete("pharmacy in lab", { near: map.getCenter() });
 * // When one is picked:
 * if (s.place) show(s.place);
 * else if (s.category && s.area) await nearbyInArea(s.area, { categories: [s.category] });
 * else if (s.category) await nearby(map.getCenter(), { categories: [s.category], radiusM: 20_000 });
 * ```
 */
export async function autocomplete(query: string, options: AutocompleteOptions = {}): Promise<Suggestion[]> {
  const { near, country, limit = 6, signal } = options;
  const body = await apiGet<{ suggestions: (Partial<Omit<Suggestion, "place">> & Pick<Suggestion, "type" | "text"> & { place?: RawPlace | null })[] }>(
    "/v1/autocomplete",
    { q: query.trim(), lat: near?.lat, lon: near?.lon, country, limit },
    signal,
  );
  return body.suggestions.map((s) => ({
    type: s.type,
    text: s.text,
    highlight: s.highlight ?? [],
    category: s.category ?? null,
    area: s.area ?? null,
    place: s.place ? normalize(s.place) : null,
  }));
}

/** Places nearest to a point, nearest first. The key needs the `geocode` scope. */
export async function nearby(near: LatLon, options: NearbyOptions = {}): Promise<Place[]> {
  const { categories = [], radiusM = NEARBY_RADIUS_M, limit = NEARBY_LIMIT, signal } = options;
  const body = await apiGet<{ results: RawPlace[] }>(
    "/v1/reverse",
    { lat: near.lat, lon: near.lon, category: categories, radius_m: radiusM, limit },
    signal,
  );
  return body.results.map(normalize);
}

/**
 * Places in an area ("pharmacies in Labasa"): [areaId] is the `id` of an area (`isArea(place)`) or the
 * `area` of a suggestion. Throws `area_not_found` for an unknown area. The key needs the `geocode` scope.
 */
export async function nearbyInArea(areaId: string, options: NearbyInAreaOptions = {}): Promise<Place[]> {
  const { near, categories = [], limit = NEARBY_LIMIT, signal } = options;
  const body = await apiGet<{ results: RawPlace[] }>(
    "/v1/reverse",
    { area: areaId, lat: near?.lat, lon: near?.lon, category: categories, limit },
    signal,
  );
  return body.results.map(normalize);
}

/** The categories nearby search takes, most places first, and their other names. The key needs the `search` scope. */
export async function categories(options: { signal?: AbortSignal } = {}): Promise<PlaceCategories> {
  return apiGet<PlaceCategories>("/v1/categories", {}, options.signal);
}

/**
 * A suggestion's text cut at its `highlight`, to show the matching parts in bold. Ranges that are out
 * of order, overlapping or outside the text are ignored.
 */
export function splitHighlight(suggestion: Pick<Suggestion, "text" | "highlight">): { text: string; match: boolean }[] {
  const { text, highlight } = suggestion;
  const parts: { text: string; match: boolean }[] = [];
  let at = 0;
  for (const [start, end] of highlight) {
    if (start < at || end <= start || end > text.length) continue;
    if (start > at) parts.push({ text: text.slice(at, start), match: false });
    parts.push({ text: text.slice(start, end), match: true });
    at = end;
  }
  if (at < text.length) parts.push({ text: text.slice(at), match: false });
  return parts;
}

/** `12 Victoria Parade, Suva, Fiji`. */
export function formatAddress(place: Pick<Place, "address">): string {
  const a = place.address;
  const street = [a.building_number, a.road_name].filter((s): s is string => !!s && s.trim() !== "").join(" ");
  // Many records have no settlement yet; province is the fallback.
  const area = a.settlement ?? a.province;
  return [street, area, a.country ?? a.country_code].filter((s): s is string => !!s && s.trim() !== "").join(", ");
}

/** `fast_food` → `Fast food`. */
export function formatCategory(category: string): string {
  const text = category.replace(/_/g, " ");
  return text.charAt(0).toUpperCase() + text.slice(1);
}

// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import { apiGet } from "./client.js";
import type { LatLon } from "./geo.js";

// Copy of the GET /v1/search and /v1/reverse contracts (app/features/search/schemas.py in the API),
// as core/src/commonMain/.../search/Search.kt. Change them together when the contract changes.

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
  /** `poi`, `building`, `administrative_area`... A string so that new values do not break your code. */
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
  /** At most this many results. Default 10. */
  limit?: number;
  /** Cancel the request, e.g. when the user types again. */
  signal?: AbortSignal;
}

export interface NearbyOptions {
  /** Overture category codes, which also match their children (`restaurant`, `atm`...). Empty: any place. */
  categories?: readonly string[];
  /** Search radius in metres, at most 5000. Default 5000. */
  radiusM?: number;
  /** At most this many results, at most 20. Default 20. */
  limit?: number;
  signal?: AbortSignal;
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

/** Limits of /v1/reverse. */
export const NEARBY_RADIUS_M = 5000;
export const NEARBY_LIMIT = 20;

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
  const { near, limit = 10, signal } = options;
  const body = await apiGet<{ results: RawPlace[] }>(
    "/v1/search",
    { q: query.trim(), lat: near?.lat, lon: near?.lon, limit },
    signal,
  );
  return body.results.map(normalize);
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

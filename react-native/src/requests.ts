// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

// What the JS functions send to the native module: checked here, so mistakes fail with a clear
// message in JavaScript instead of deep in native code. No React Native imports, for the tests.

import { RemaplyError } from './errors';
import { DEFAULT_TRAVEL_PROFILE, ROUTABLE_PROFILES } from './travelProfiles';
import type { LatLon, TravelProfile } from './types';

/** Points per route allowed by the API. */
export const MAX_ROUTE_POINTS = 10;
/** Other routes besides the best one (the API maximum). Only for two points. */
export const MAX_ALTERNATIVES = 2;
/** Defaults of nearby search. */
export const NEARBY_RADIUS_M = 5000;
export const NEARBY_LIMIT = 20;
/** The most nearby search takes (/v1/reverse). */
export const MAX_NEARBY_RADIUS_M = 150_000;
export const MAX_NEARBY_LIMIT = 50;
/** The most suggestions the API gives. */
const MAX_AUTOCOMPLETE_LIMIT = 10;
const MAX_SEARCH_RADIUS_M = 100_000;

export interface SearchOptions {
  /** Nearest to this point first, e.g. the map centre or the user's position. */
  near?: LatLon;
  /** Only results in this area: the `id` of an area (`isArea(place)`). */
  area?: string;
  /** Only these categories and their children, e.g. `['hotel']`. */
  categories?: readonly string[];
  /** Only results within this many metres of `near` (1–100,000). Needs `near`. */
  radiusM?: number;
  /** Only results in this country: an ISO 3166-1 alpha-2 code, e.g. `FJ`. */
  country?: string;
  /** At most this many results. Default 10. */
  limit?: number;
}

export interface AutocompleteOptions {
  /** Places near this point first, e.g. the map centre or the user's position. */
  near?: LatLon;
  /** Only places in this country: an ISO 3166-1 alpha-2 code, e.g. `FJ`. */
  country?: string;
  /** Categories and places together, at most 10. Default 6. */
  limit?: number;
}

export interface NearbyOptions {
  /** Category codes, which also match their children (`restaurant`, `atm`...). Empty: any place. */
  categories?: readonly string[];
  /** Search radius in metres, at most 150,000. Default 5000. */
  radiusM?: number;
  /** At most this many results, at most 50. Default 20. */
  limit?: number;
}

export interface NearbyInAreaOptions {
  /** Category codes, which also match their children (`restaurant`, `atm`...). Empty: any place. */
  categories?: readonly string[];
  /** Nearest to this point first. Default: nearest to the area's centre. */
  near?: LatLon;
  /** At most this many results, at most 50. Default 20. */
  limit?: number;
}

export interface RouteOptions {
  /** Default `car`. */
  profile?: TravelProfile;
  /** Other routes besides the best one, 0–2. Only for two points. */
  alternatives?: number;
}

function invalid(message: string): RemaplyError {
  return new RemaplyError('invalid_request', message);
}

function checkPoint(point: LatLon | undefined, what: string): LatLon {
  if (
    !point ||
    !Number.isFinite(point.lat) ||
    !Number.isFinite(point.lon) ||
    Math.abs(point.lat) > 90 ||
    Math.abs(point.lon) > 180
  ) {
    throw invalid(`${what} must be a {lat, lon} point.`);
  }
  return { lat: point.lat, lon: point.lon };
}

function checkCount(value: number, what: string, max: number): number {
  if (!Number.isInteger(value) || value < 1 || value > max) {
    throw invalid(`${what} must be a whole number from 1 to ${max}.`);
  }
  return value;
}

export function searchRequest(query: string, options: SearchOptions = {}): string {
  const { near, area, categories, radiusM, country, limit = 10 } = options;
  if (radiusM !== undefined && !near) throw invalid('radiusM needs near.');
  return JSON.stringify({
    query: query.trim(),
    near: near ? checkPoint(near, 'near') : null,
    limit: checkCount(limit, 'limit', 50),
    // Left out when not set.
    area,
    categories: categories && [...categories],
    radius_m:
      radiusM === undefined ? undefined : checkCount(radiusM, 'radiusM', MAX_SEARCH_RADIUS_M),
    country,
  });
}

export function autocompleteRequest(query: string, options: AutocompleteOptions = {}): string {
  const { near, country, limit = 6 } = options;
  return JSON.stringify({
    query: query.trim(),
    near: near ? checkPoint(near, 'near') : null,
    country: country ?? null,
    limit: checkCount(limit, 'limit', MAX_AUTOCOMPLETE_LIMIT),
  });
}

export function nearbyRequest(near: LatLon, options: NearbyOptions = {}): string {
  const { categories = [], radiusM = NEARBY_RADIUS_M, limit = NEARBY_LIMIT } = options;
  return JSON.stringify({
    near: checkPoint(near, 'near'),
    categories: [...categories],
    radius_m: checkCount(radiusM, 'radiusM', MAX_NEARBY_RADIUS_M),
    limit: checkCount(limit, 'limit', MAX_NEARBY_LIMIT),
  });
}

export function nearbyInAreaRequest(areaId: string, options: NearbyInAreaOptions = {}): string {
  const { near, categories = [], limit = NEARBY_LIMIT } = options;
  if (!areaId) throw invalid('areaId must be the id of an area.');
  return JSON.stringify({
    area: areaId,
    near: near ? checkPoint(near, 'near') : null,
    categories: [...categories],
    limit: checkCount(limit, 'limit', MAX_NEARBY_LIMIT),
  });
}

export function routeRequest(points: readonly LatLon[], options: RouteOptions = {}): string {
  const { profile = DEFAULT_TRAVEL_PROFILE, alternatives = 0 } = options;
  if (points.length < 2 || points.length > MAX_ROUTE_POINTS) {
    throw invalid(`A route needs 2 to ${MAX_ROUTE_POINTS} points, not ${points.length}.`);
  }
  if (!ROUTABLE_PROFILES.includes(profile)) {
    throw invalid(`profile must be one of ${ROUTABLE_PROFILES.join(', ')}.`);
  }
  if (!Number.isInteger(alternatives) || alternatives < 0) {
    throw invalid('alternatives must be 0, 1 or 2.');
  }
  return JSON.stringify({
    points: points.map((p, i) => checkPoint(p, `points[${i}]`)),
    profile,
    // The API only gives alternatives between two points.
    alternatives: points.length === 2 ? Math.min(alternatives, MAX_ALTERNATIVES) : 0,
  });
}

/** A JSON array from the native module; an unexpected answer is an error, not a crash later. */
export function parseList<T>(text: string): T[] {
  const value: unknown = JSON.parse(text);
  if (!Array.isArray(value))
    throw new RemaplyError('request_failed', 'Unexpected answer from the SDK.');
  return value as T[];
}

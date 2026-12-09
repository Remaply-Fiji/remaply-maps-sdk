// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import { apiGet } from "./client.js";
import type { LatLon } from "./geo.js";

// Copy of the GET /v1/route contract (app/features/routing/schemas.py in the API), as
// core/src/commonMain/.../directions/Route.kt. Change them together when the contract changes.

/** How you travel: the API's `profile`. */
export type TravelProfile = "car" | "motorcycle" | "foot" | "bicycle" | "truck";

/** One direction option: what a picker shows for a way of travelling. */
export interface TravelOption {
  profile: TravelProfile;
  /** "Drive", "Motorcycle", "Walk", "Cycle". */
  label: string;
  /** Its Material Symbols name, the icon the Android SDK draws: `directions_car`... */
  icon: string;
}

/**
 * The direction options every Remaply app offers, in the order a picker shows them: Drive,
 * Motorcycle, Walk and Cycle. The same list as `TravelProfile.options` in the Kotlin core and the
 * React Native package (a test checks they match). `truck` is routed but is not an option.
 */
export const TRAVEL_PROFILES: ReadonlyArray<Readonly<TravelOption>> = Object.freeze([
  Object.freeze({ profile: "car", label: "Drive", icon: "directions_car" }),
  Object.freeze({ profile: "motorcycle", label: "Motorcycle", icon: "two_wheeler" }),
  Object.freeze({ profile: "foot", label: "Walk", icon: "directions_walk" }),
  Object.freeze({ profile: "bicycle", label: "Cycle", icon: "directions_bike" }),
] as const);

/** The profile chosen until the user picks another. */
export const DEFAULT_TRAVEL_PROFILE: TravelProfile = "car";

/** Points per route allowed by the API (MAX_POINTS in routing/schemas.py). */
export const MAX_ROUTE_POINTS = 10;

/** Other routes besides the best one (the API maximum). Only for two points. */
export const MAX_ALTERNATIVES = 2;

export interface RouteStep {
  /** `depart`, `turn_left`, `roundabout_enter`, `arrive`... A string so new values do not break your code. */
  type: string;
  /** "Turn left onto Queens Road". */
  instruction: string;
  distance_m: number;
  duration_s: number;
  road_names: string[];
  /** Where the step starts. */
  location: LatLon;
}

export interface RouteLeg {
  distance_m: number;
  duration_s: number;
  steps: RouteStep[];
}

export interface Route {
  distance_m: number;
  duration_s: number;
  /** A GeoJSON LineString: `[lon, lat]` pairs. */
  geometry: { type: "LineString"; coordinates: Array<[number, number]> };
  /** One per pair of consecutive points. */
  legs: RouteLeg[];
}

export interface RouteOptions {
  /** Default `car` ({@link DEFAULT_TRAVEL_PROFILE}). */
  profile?: TravelProfile;
  /** Other routes besides the best one, 0–2. Only for two points. */
  alternatives?: number;
  signal?: AbortSignal;
}

/**
 * Routes through [points] in order (start, stops, destination), the best first, with turn-by-turn
 * steps. The key needs the `routing` scope.
 *
 * ```ts
 * const [best] = await route([from, to], { profile: "car" });
 * ```
 */
export async function route(points: readonly LatLon[], options: RouteOptions = {}): Promise<Route[]> {
  const { profile = DEFAULT_TRAVEL_PROFILE, alternatives = 0, signal } = options;
  if (points.length < 2 || points.length > MAX_ROUTE_POINTS) {
    throw new RangeError(`A route needs 2 to ${MAX_ROUTE_POINTS} points, not ${points.length}.`);
  }
  const body = await apiGet<{ routes: Route[] }>(
    "/v1/route",
    {
      points: points.map((p) => `${p.lat},${p.lon}`).join(";"),
      profile,
      alternatives: alternatives > 0 && points.length === 2 ? Math.min(alternatives, MAX_ALTERNATIVES) : null,
      steps: true,
      geometry: "geojson",
    },
    signal,
  );
  return body.routes.map((r) => ({
    ...r,
    legs: r.legs.map((leg) => ({ ...leg, steps: (leg.steps ?? []).map((s) => ({ ...s, road_names: s.road_names ?? [] })) })),
  }));
}

/** The line of a route as points. */
export function routePoints(route: Pick<Route, "geometry">): LatLon[] {
  return route.geometry.coordinates.filter((c) => c.length >= 2).map(([lon, lat]) => ({ lat, lon }));
}

/** The road the route spends the longest distance on, for "via Queens Road". Null without steps. */
export function mainRoad(route: Pick<Route, "legs">): string | null {
  const byRoad = new Map<string, number>();
  for (const step of route.legs.flatMap((leg) => leg.steps)) {
    const name = step.road_names[0];
    if (!name) continue;
    byRoad.set(name, (byRoad.get(name) ?? 0) + step.distance_m);
  }
  let best: string | null = null;
  let bestDistance = -1;
  for (const [name, distance] of byRoad) {
    if (distance > bestDistance) {
      best = name;
      bestDistance = distance;
    }
  }
  return best;
}

/** The kind of turn of a step, for its icon. */
export type Maneuver =
  | "depart" | "arrive" | "straight" | "slight_right" | "right" | "sharp_right" | "uturn" | "sharp_left"
  | "left" | "slight_left" | "ramp_right" | "ramp_left" | "keep_right" | "keep_left" | "merge"
  | "roundabout" | "ferry" | "other";

const MANEUVERS: Record<string, Maneuver> = {
  depart: "depart",
  arrive: "arrive",
  continue: "straight",
  keep_straight: "straight",
  turn_slight_right: "slight_right",
  turn_right: "right",
  turn_sharp_right: "sharp_right",
  uturn: "uturn",
  turn_sharp_left: "sharp_left",
  turn_left: "left",
  turn_slight_left: "slight_left",
  ramp: "ramp_right",
  ramp_right: "ramp_right",
  exit_right: "ramp_right",
  ramp_left: "ramp_left",
  exit_left: "ramp_left",
  keep_right: "keep_right",
  keep_left: "keep_left",
  merge: "merge",
  merge_right: "merge",
  merge_left: "merge",
  roundabout_enter: "roundabout",
  roundabout_exit: "roundabout",
  ferry_enter: "ferry",
  ferry_exit: "ferry",
};

/** The maneuver of a step type (`turn_left` → `left`); `other` for types this version does not know. */
export function maneuverOf(type: string): Maneuver {
  return Object.prototype.hasOwnProperty.call(MANEUVERS, type) ? MANEUVERS[type]! : "other";
}

// Formatting as the apps do it (core/.../util/Format.kt).

/** `1.25` → `1.3`, `2.0` → `2`. */
function oneDecimal(value: number): string {
  const tenths = Math.round(value * 10);
  return tenths % 10 === 0 ? `${tenths / 10}` : `${Math.trunc(tenths / 10)}.${Math.abs(tenths % 10)}`;
}

/** `850` → `850 m`, `1234` → `1.2 km`. */
export function formatDistance(metres: number): string {
  const m = Math.max(0, metres);
  return m < 1000 ? `${Math.round(m)} m` : `${oneDecimal(m / 1000)} km`;
}

/** `3720` → `1 h 2 min`, `90` → `2 min` (at least `1 min`). */
export function formatDuration(seconds: number): string {
  const minutes = Math.max(1, Math.round(seconds / 60));
  if (minutes < 60) return `${minutes} min`;
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  return rest > 0 ? `${hours} h ${rest} min` : `${hours} h`;
}

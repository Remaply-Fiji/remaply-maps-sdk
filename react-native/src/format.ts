// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

// Helpers as in the web package and the native SDK (core/.../util/Format.kt), so the React Native
// apps show the same text.

import type { LatLon, Place, Route, Suggestion } from './types';

/** `12 Victoria Parade, Suva, Fiji`. */
export function formatAddress(place: Pick<Place, 'address'>): string {
  const a = place.address;
  const street = [a.building_number, a.road_name]
    .filter((s): s is string => !!s && s.trim() !== '')
    .join(' ');
  // Many records have no settlement yet; province is the fallback.
  const area = a.settlement ?? a.province;
  return [street, area, a.country ?? a.country_code]
    .filter((s): s is string => !!s && s.trim() !== '')
    .join(', ');
}

/** True for an area (a province, an island, a town): the map can outline it by its `id`. */
export function isArea(place: Pick<Place, 'type'>): boolean {
  return place.type === 'administrative_area';
}

/**
 * A suggestion's text cut at its `highlight`, to show the matching parts in bold. Ranges that are
 * out of order, overlapping or outside the text are ignored.
 */
export function splitHighlight(
  suggestion: Pick<Suggestion, 'text' | 'highlight'>
): Array<{ text: string; match: boolean }> {
  const { text, highlight } = suggestion;
  const parts: Array<{ text: string; match: boolean }> = [];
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

/** `fast_food` → `Fast food`. */
export function formatCategory(category: string): string {
  const text = category.replace(/_/g, ' ');
  return text.charAt(0).toUpperCase() + text.slice(1);
}

/** `1.25` → `1.3`, `2.0` → `2`. */
function oneDecimal(value: number): string {
  const tenths = Math.round(value * 10);
  return tenths % 10 === 0
    ? `${tenths / 10}`
    : `${Math.trunc(tenths / 10)}.${Math.abs(tenths % 10)}`;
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

/** The line of a route as points, e.g. for a `MapRoute`. */
export function routePoints(route: Pick<Route, 'geometry'>): LatLon[] {
  return route.geometry.coordinates
    .filter((c) => c.length >= 2)
    .map(([lon, lat]) => ({ lat, lon }));
}

/** The road the route spends the longest distance on, for "via Queens Road". Null without steps. */
export function mainRoad(route: Pick<Route, 'legs'>): string | null {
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
  | 'depart'
  | 'arrive'
  | 'straight'
  | 'slight_right'
  | 'right'
  | 'sharp_right'
  | 'uturn'
  | 'sharp_left'
  | 'left'
  | 'slight_left'
  | 'ramp_right'
  | 'ramp_left'
  | 'keep_right'
  | 'keep_left'
  | 'merge'
  | 'roundabout'
  | 'ferry'
  | 'other';

const MANEUVERS: Record<string, Maneuver> = {
  depart: 'depart',
  arrive: 'arrive',
  continue: 'straight',
  keep_straight: 'straight',
  turn_slight_right: 'slight_right',
  turn_right: 'right',
  turn_sharp_right: 'sharp_right',
  uturn: 'uturn',
  turn_sharp_left: 'sharp_left',
  turn_left: 'left',
  turn_slight_left: 'slight_left',
  ramp: 'ramp_right',
  ramp_right: 'ramp_right',
  exit_right: 'ramp_right',
  ramp_left: 'ramp_left',
  exit_left: 'ramp_left',
  keep_right: 'keep_right',
  keep_left: 'keep_left',
  merge: 'merge',
  merge_right: 'merge',
  merge_left: 'merge',
  roundabout_enter: 'roundabout',
  roundabout_exit: 'roundabout',
  ferry_enter: 'ferry',
  ferry_exit: 'ferry',
};

/** The maneuver of a step type (`turn_left` → `left`); `other` for types this version does not know. */
export function maneuverOf(type: string): Maneuver {
  return Object.prototype.hasOwnProperty.call(MANEUVERS, type) ? MANEUVERS[type]! : 'other';
}

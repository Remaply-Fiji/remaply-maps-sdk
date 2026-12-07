// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

// The Remaply API's JSON, as the SDK's RemaplyBridge passes it from the native side. The same
// shapes as the web package (@remaply/maps), so code and types move between the two.

/** A point on Earth, as the Remaply API sends it. */
export interface LatLon {
  lat: number;
  lon: number;
}

/** West, south, east, north. East may be over 180 for a box across the antimeridian. */
export type Bounds = [west: number, south: number, east: number, north: number];

export interface Address {
  road_name: string | null;
  building_number: string | null;
  settlement: string | null;
  province: string | null;
  country_code: string | null;
  country: string | null;
}

export interface Place {
  id: string;
  name: string;
  /** `poi`, `address`, `administrative_area` (see `isArea()`), `road`... A string so that new values do not break your code. */
  type: string;
  category: string;
  categories: string[];
  address: Address;
  virtual_address_code: string | null;
  location: LatLon;
  /** Metres from the point the search was biased to; null when none was sent. */
  distance_m: number | null;
  is_verified: boolean;
  phone: string | null;
  website: string | null;
  brand: string | null;
}

/** A suggestion while the user types: a category to search (`category`) or one place (`place`). */
export interface Suggestion {
  /** `query` (a category to search) or `place`. */
  type: 'query' | 'place';
  /** What to show: `Japanese restaurant`, `Pharmacy in Labasa`, or the place's name. */
  text: string;
  /** `[start, end)` character ranges of `text` that match what was typed; see `splitHighlight()`. */
  highlight: Array<[start: number, end: number]>;
  /** For a category: its code, for `nearby()`, or `nearbyInArea()` when `area` is set. */
  category: string | null;
  /** For a category typed with a place ("pharmacy in Labasa"): the id of the area to search it in. */
  area: string | null;
  /** For a place: the place, as `search()` gives it. */
  place: Place | null;
}

/** The categories nearby search takes. */
export interface PlaceCategories {
  /** The codes, most places first: `{ code: 'japanese_restaurant', name: 'Japanese restaurant', poi_count: 12 }`. */
  categories: Array<{ code: string; name: string; poi_count: number }>;
  /** Other names it takes: `{ name: 'fuel', categories: ['fueling_station'] }`. */
  aliases: Array<{ name: string; categories: string[] }>;
}

/**
 * The boundary of an area, as a GeoJSON Feature (`[lon, lat]`). An island across the antimeridian
 * (Taveuni, in Fiji) is split there, into parts at 179.x and -179.x.
 */
export interface AreaOutline {
  type: 'Feature';
  id: string;
  properties: {
    name: string;
    /** The area's category: `province`, `island`, `country`... */
    type: string;
  };
  geometry:
    | { type: 'Polygon'; coordinates: Array<Array<[number, number]>> }
    | { type: 'MultiPolygon'; coordinates: Array<Array<Array<[number, number]>>> };
}

/** How you travel: the API's `profile`. */
export type TravelProfile = 'car' | 'motorcycle' | 'foot' | 'bicycle' | 'truck';

export interface RouteStep {
  /** `depart`, `turn_left`, `roundabout_enter`, `arrive`... A string so new values do not break your code. */
  type: string;
  /** "Turn left onto Queens Road." */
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
  geometry: { type: 'LineString'; coordinates: Array<[number, number]> };
  /** One per pair of consecutive points. */
  legs: RouteLeg[];
}

/** A start, stop or destination. */
export interface Waypoint {
  /** Shown on the navigation screen, e.g. "CWM Hospital". */
  label: string;
  location: LatLon;
}

/** A pin on the map. */
export interface MapMarker {
  id: string;
  location: LatLon;
  title?: string;
  /** Drawn red and on top: the selected place, the destination. */
  active?: boolean;
  /** `pin` (default), or a ring: `origin` for a start, `stop` for a stop on a route. */
  variant?: 'pin' | 'origin' | 'stop';
}

/** A line on the map, such as a route. */
export interface MapRoute {
  id: string;
  /** The line's points, e.g. `routePoints(route)`. */
  points: LatLon[];
  /** Drawn blue and in front. Default true; the others are drawn grey behind it. */
  active?: boolean;
}

/** Where the map camera is. */
export interface MapCamera {
  center: LatLon;
  zoom: number;
  /** Degrees clockwise from north. */
  bearing: number;
  /** Tilt in degrees. */
  pitch: number;
}

export type NavigationStatus = 'idle' | 'navigating' | 'rerouting' | 'arrived';

/** A step of the route, as the navigation progress reports it. */
export interface NavigationStep {
  type: string;
  instruction: string;
  distance_m: number;
  road_names: string[];
  location: LatLon;
}

/** The state of a navigation session, reported by `RemaplyNavigationView` as it changes. */
export interface NavigationProgress {
  status: NavigationStatus;
  profile: TravelProfile;
  /** The stops and destination still ahead, in order. */
  destinations: Waypoint[];
  /** What the banner shows: the road of the next turn, or the destination when arriving. */
  banner_title: string;
  /** The next maneuver. */
  next_step: NavigationStep | null;
  /** The maneuver after it. */
  then_step: NavigationStep | null;
  distance_to_next_step_m: number;
  distance_remaining_m: number;
  duration_remaining_s: number;
  /** Null when unknown. */
  speed_kmh: number | null;
  /** The user's position on the route; null until the first fix. */
  location: LatLon | null;
  /** Degrees clockwise from north; null when unknown. */
  bearing: number | null;
  is_off_route: boolean;
  is_simulating: boolean;
  is_muted: boolean;
  /** A stop just reached on the way, until the user drives on. */
  reached_stop: Waypoint | null;
  /** Copy to show, e.g. when a new route could not be found. */
  error_message: string | null;
}

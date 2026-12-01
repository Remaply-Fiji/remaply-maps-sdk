// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

/**
 * Remaply Maps for the web.
 *
 * ```ts
 * import "maplibre-gl/dist/maplibre-gl.css";
 * import { configure, RemaplyMap, search, route, routePoints } from "@remaply/maps";
 *
 * configure({ apiKey: "rmp_pk_..." });
 * const map = new RemaplyMap({ container: "map" });
 * const [place] = await search("CWM Hospital", { near: map.getCenter() });
 * ```
 */

export {
  configure,
  isConfigured,
  version,
  DEFAULT_API_BASE_URL,
  BUILDING_MIN_ZOOM,
  ADDRESS_NUMBER_MIN_ZOOM,
  type RemaplyOptions,
} from "./config.js";
export {
  RemaplyApiError,
  apiKeyErrorMessage,
  searchErrorMessage,
  directionsErrorMessage,
  isCancelled,
} from "./errors.js";
export { distanceM, unwrapLongitudes, boundsOf, type LatLon, type Bounds } from "./geo.js";
export {
  search,
  nearby,
  formatAddress,
  formatCategory,
  NEARBY_CATEGORIES,
  NEARBY_RADIUS_M,
  NEARBY_LIMIT,
  type Place,
  type Address,
  type SearchOptions,
  type NearbyOptions,
  type NearbyCategory,
} from "./search.js";
export {
  route,
  routePoints,
  mainRoad,
  maneuverOf,
  formatDistance,
  formatDuration,
  TRAVEL_PROFILES,
  MAX_ROUTE_POINTS,
  MAX_ALTERNATIVES,
  type Route,
  type RouteLeg,
  type RouteStep,
  type RouteOptions,
  type TravelProfile,
  type Maneuver,
} from "./directions.js";
export { loadStyle, MapStyleError, REMAPLY_SOURCE, NAVIGATION_LAYER_SUFFIX } from "./style.js";
export { NAVIGATION_CAMERA, navigationZoom, navigationVisibleLayers, setNavigationMode } from "./navigation.js";
export {
  RemaplyMap,
  transformRequest,
  mapErrorMessage,
  DEFAULT_CENTER,
  DEFAULT_ZOOM,
  type RemaplyMapOptions,
  type MapMarker,
  type MapRoute,
} from "./map.js";

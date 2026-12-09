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
  autocomplete,
  nearby,
  nearbyInArea,
  categories,
  splitHighlight,
  formatAddress,
  formatCategory,
  NEARBY_CATEGORIES,
  NEARBY_RADIUS_M,
  NEARBY_LIMIT,
  MAX_NEARBY_RADIUS_M,
  MAX_NEARBY_LIMIT,
  type Place,
  type Address,
  type SearchOptions,
  type NearbyOptions,
  type NearbyInAreaOptions,
  type NearbyCategory,
  type AutocompleteOptions,
  type Suggestion,
  type PlaceCategories,
} from "./search.js";
export { areaOutline, isArea, outlineBounds, setAreaOutline, type AreaOutline } from "./areas.js";
export {
  route,
  routePoints,
  mainRoad,
  maneuverOf,
  formatDistance,
  formatDuration,
  TRAVEL_PROFILES,
  DEFAULT_TRAVEL_PROFILE,
  MAX_ROUTE_POINTS,
  MAX_ALTERNATIVES,
  type Route,
  type RouteLeg,
  type RouteStep,
  type RouteOptions,
  type TravelProfile,
  type TravelOption,
  type Maneuver,
} from "./directions.js";
export { loadStyle, MapStyleError, REMAPLY_SOURCE, NAVIGATION_LAYER_SUFFIX, BUILDING_3D_COLOR, BUILDING_3D_OPACITY, AREA_OUTLINE_LAYERS, AREA_OUTLINE_COLOR } from "./style.js";
export { setNavigationMode, navigationVisibleLayers } from "./navigation.js";
export { RoutePreview, routePreviewGeoJson, ROUTE_COLORS, ROUTE_PREVIEW_LAYERS, type RoutePreviewData } from "./routePreview.js";
export {
  StepPreview,
  previewSteps,
  bearingAlong,
  bearingBetween,
  STEP_PREVIEW_ZOOM,
  STEP_PREVIEW_PITCH,
  STEP_PREVIEW_LAYER,
  type PreviewStep,
  type StepPreviewState,
  type StepPreviewOptions,
} from "./stepPreview.js";
export { maneuverIconSvg, STEP_PREVIEW_COLORS, type StepPreviewTheme } from "./stepPreviewPanel.js";
export {
  RemaplyMap,
  transformRequest,
  mapErrorMessage,
  DEFAULT_CENTER,
  DEFAULT_ZOOM,
  type RemaplyMapOptions,
  type MapMarker,
  type MapRoute,
  type RouteEnd,
} from "./map.js";

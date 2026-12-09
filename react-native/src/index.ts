// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

/**
 * Remaply Maps for React Native: the native Remaply Maps SDK (Jetpack Compose on Android, SwiftUI
 * on iOS) from JavaScript.
 *
 * ```tsx
 * import { RemaplyMapView, RemaplyNavigationView, search, route } from '@remaply/maps-react-native';
 * ```
 */

export {
  configure,
  isConfigured,
  sdkVersion,
  search,
  autocomplete,
  nearby,
  nearbyInArea,
  reverseGeocode,
  categories,
  areaOutline,
  route,
  requestLocationPermission,
} from './sdk';
export {
  useSearch,
  useAutocomplete,
  useDirections,
  type SearchResult,
  type AutocompleteResult,
  type DirectionsResult,
} from './hooks';
export {
  RemaplyMapView,
  type RemaplyMapViewProps,
  type RemaplyMapViewHandle,
} from './RemaplyMapView';
export {
  RemaplyNavigationView,
  type RemaplyNavigationViewProps,
  type DestinationNavigationProps,
  type RouteNavigationProps,
} from './RemaplyNavigationView';
export { RemaplyError } from './errors';
export { TRAVEL_PROFILES, DEFAULT_TRAVEL_PROFILE, type TravelOption } from './travelProfiles';
export {
  MAX_ROUTE_POINTS,
  MAX_ALTERNATIVES,
  NEARBY_RADIUS_M,
  NEARBY_LIMIT,
  MAX_NEARBY_RADIUS_M,
  MAX_NEARBY_LIMIT,
  type SearchOptions,
  type AutocompleteOptions,
  type NearbyInAreaOptions,
  type NearbyOptions,
  type RouteOptions,
} from './requests';
export {
  formatAddress,
  formatCategory,
  isArea,
  splitHighlight,
  formatDistance,
  formatDuration,
  routePoints,
  mainRoad,
  maneuverOf,
  type Maneuver,
} from './format';
export { distanceM, unwrapLongitudes, boundsOf, outlineBounds } from './geo';
export type {
  LatLon,
  Bounds,
  Address,
  Place,
  Suggestion,
  PlaceCategories,
  AreaOutline,
  TravelProfile,
  Route,
  RouteLeg,
  RouteStep,
  Waypoint,
  MapMarker,
  MapRoute,
  MapCamera,
  NavigationStatus,
  NavigationStep,
  NavigationProgress,
} from './types';

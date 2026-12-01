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
  nearby,
  reverseGeocode,
  route,
  requestLocationPermission,
} from './sdk';
export { useSearch, useDirections, type SearchResult, type DirectionsResult } from './hooks';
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
export {
  MAX_ROUTE_POINTS,
  MAX_ALTERNATIVES,
  NEARBY_RADIUS_M,
  NEARBY_LIMIT,
  type SearchOptions,
  type NearbyOptions,
  type RouteOptions,
} from './requests';
export {
  formatAddress,
  formatCategory,
  formatDistance,
  formatDuration,
  routePoints,
  mainRoad,
  maneuverOf,
  type Maneuver,
} from './format';
export { distanceM, unwrapLongitudes, boundsOf } from './geo';
export type {
  LatLon,
  Bounds,
  Address,
  Place,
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

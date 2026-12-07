// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import { forwardRef, useImperativeHandle, useMemo, useRef, type ElementRef } from 'react';
import type { NativeSyntheticEvent, StyleProp, ViewStyle } from 'react-native';
import { boundsOf } from './geo';
import NativeMapView, {
  Commands,
  type CameraEvent,
  type CoordinateEvent,
  type IdEvent,
} from './specs/RemaplyMapViewNativeComponent';
import type { Bounds, LatLon, MapCamera, MapMarker, MapRoute } from './types';

export interface RemaplyMapViewProps {
  style?: StyleProp<ViewStyle>;
  /** Where the map opens. Read once. Default: Suva, Fiji. */
  initialCamera?: { center: LatLon; zoom: number };
  /** Pins (and start/stop rings) to draw. The `active` one is drawn red, on top. */
  markers?: readonly MapMarker[];
  /** Lines to draw, such as routes (`routePoints(route)`). The `active` one is drawn blue. */
  routes?: readonly MapRoute[];
  /**
   * The `id` of an area to outline, such as a province or island the user picked (`isArea(place)`).
   * An area known only by a point draws nothing. Fit it on screen with `areaOutline()` and
   * `outlineBounds()`.
   */
  areaOutlineId?: string | null;
  /**
   * Draw the device's position as a blue dot when the app has location permission. The map does
   * not ask for it: call `requestLocationPermission()` first.
   */
  showsUserLocation?: boolean;
  /** Space covered by your own panels, in points: fitted areas keep clear of it. */
  contentInset?: { top?: number; right?: number; bottom?: number; left?: number };
  onPress?: (location: LatLon) => void;
  onLongPress?: (location: LatLon) => void;
  /** A marker was tapped, with its `id`. */
  onMarkerPress?: (id: string) => void;
  /** A route line was tapped, with its `id`. */
  onRoutePress?: (id: string) => void;
  /** The camera stopped moving, also once after the map has loaded. */
  onCameraIdle?: (camera: MapCamera) => void;
  /** The user moved the map by hand. */
  onUserGesture?: () => void;
}

/** Move the map's camera, through a ref: `mapRef.current?.flyTo(place.location)`. */
export interface RemaplyMapViewHandle {
  /** Fly to a point, at `zoom` (default: at least street level). */
  flyTo(location: LatLon, zoom?: number): void;
  /** Fit a box (west, south, east, north) on screen. */
  fitBounds(bounds: Bounds): void;
  /** Fit points or lines on screen, e.g. a route's points and the destination. */
  fitPoints(points: readonly LatLon[]): void;
}

/**
 * The Remaply map: the native SDK's map view (Jetpack Compose on Android, SwiftUI on iOS), with
 * Remaply's map style and tiles, plus what you pass in: markers, route lines and the user's position.
 *
 * ```tsx
 * <RemaplyMapView
 *   style={{ flex: 1 }}
 *   markers={[{ id: 'cwm', location: { lat: -18.1351, lon: 178.4351 }, title: 'CWM Hospital' }]}
 *   onMarkerPress={(id) => setSelected(id)}
 * />
 * ```
 */
export const RemaplyMapView = forwardRef<RemaplyMapViewHandle, RemaplyMapViewProps>(
  function RemaplyMapViewInner(props, ref) {
    const {
      style,
      initialCamera,
      markers,
      routes,
      areaOutlineId,
      showsUserLocation = false,
      contentInset,
      onPress,
      onLongPress,
      onMarkerPress,
      onRoutePress,
      onCameraIdle,
      onUserGesture,
    } = props;
    const native = useRef<ElementRef<typeof NativeMapView>>(null);

    useImperativeHandle(
      ref,
      () => ({
        flyTo(location, zoom) {
          if (native.current)
            Commands.flyTo(native.current, location.lat, location.lon, zoom ?? -1);
        },
        fitBounds([west, south, east, north]) {
          if (native.current) Commands.fitBounds(native.current, west, south, east, north);
        },
        fitPoints(points) {
          const bounds = boundsOf([points]);
          if (bounds && native.current) Commands.fitBounds(native.current, ...bounds);
        },
      }),
      []
    );

    const markersJson = useMemo(() => JSON.stringify(markers ?? []), [markers]);
    const routesJson = useMemo(
      () => JSON.stringify((routes ?? []).map((r) => ({ ...r, active: r.active ?? true }))),
      [routes]
    );
    // Read once, like the native views.
    const initial = useRef(initialCamera).current;

    const coordinate =
      (handler?: (location: LatLon) => void) => (e: NativeSyntheticEvent<CoordinateEvent>) =>
        handler?.({ lat: e.nativeEvent.lat, lon: e.nativeEvent.lon });
    const id = (handler?: (id: string) => void) => (e: NativeSyntheticEvent<IdEvent>) =>
      handler?.(e.nativeEvent.id);

    return (
      <NativeMapView
        ref={native}
        style={style}
        markersJson={markersJson}
        routesJson={routesJson}
        areaOutlineId={areaOutlineId ?? ''}
        showsUserLocation={showsUserLocation}
        initialLat={initial?.center.lat ?? 0}
        initialLon={initial?.center.lon ?? 0}
        initialZoom={initial?.zoom ?? -1}
        insetTop={contentInset?.top ?? 0}
        insetRight={contentInset?.right ?? 0}
        insetBottom={contentInset?.bottom ?? 0}
        insetLeft={contentInset?.left ?? 0}
        onMapPress={onPress ? coordinate(onPress) : undefined}
        onMapLongPress={onLongPress ? coordinate(onLongPress) : undefined}
        onMarkerPress={onMarkerPress ? id(onMarkerPress) : undefined}
        onRoutePress={onRoutePress ? id(onRoutePress) : undefined}
        onCameraIdle={
          onCameraIdle
            ? (e: NativeSyntheticEvent<CameraEvent>) => {
                const c = e.nativeEvent;
                onCameraIdle({
                  center: { lat: c.lat, lon: c.lon },
                  zoom: c.zoom,
                  bearing: c.bearing,
                  pitch: c.pitch,
                });
              }
            : undefined
        }
        onUserGesture={onUserGesture ? () => onUserGesture() : undefined}
      />
    );
  }
);

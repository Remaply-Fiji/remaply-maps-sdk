// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

/// <reference path="./codegen-types.d.ts" />
import type * as React from 'react';
import type { HostComponent, ViewProps } from 'react-native';
import { codegenNativeCommands, codegenNativeComponent } from 'react-native';
import type {
  BubblingEventHandler,
  DirectEventHandler,
  Double,
  WithDefault,
} from 'react-native/Libraries/Types/CodegenTypes';

export type CoordinateEvent = Readonly<{ lat: Double; lon: Double }>;
export type IdEvent = Readonly<{ id: string }>;
export type CameraEvent = Readonly<{
  lat: Double;
  lon: Double;
  zoom: Double;
  bearing: Double;
  pitch: Double;
}>;

export interface NativeProps extends ViewProps {
  /** `[{id, location, title?, active?, variant?}]` as JSON. */
  markersJson?: string;
  /** `[{id, points, active?}]` as JSON. */
  routesJson?: string;
  /** The area to outline; empty: none. */
  areaOutlineId?: string;
  showsUserLocation?: WithDefault<boolean, false>;
  /** Where the map opens. Read once. A negative zoom: the SDK's default camera. */
  initialLat?: WithDefault<Double, 0>;
  initialLon?: WithDefault<Double, 0>;
  initialZoom?: WithDefault<Double, -1>;
  /** Space covered by the app's own panels, in points. */
  insetTop?: WithDefault<Double, 0>;
  insetRight?: WithDefault<Double, 0>;
  insetBottom?: WithDefault<Double, 0>;
  insetLeft?: WithDefault<Double, 0>;
  onMapPress?: BubblingEventHandler<CoordinateEvent>;
  onMapLongPress?: DirectEventHandler<CoordinateEvent>;
  onMarkerPress?: DirectEventHandler<IdEvent>;
  onRoutePress?: DirectEventHandler<IdEvent>;
  onCameraIdle?: DirectEventHandler<CameraEvent>;
  onUserGesture?: DirectEventHandler<Readonly<{}>>;
}

type ComponentType = HostComponent<NativeProps>;

interface NativeCommands {
  /** Fly to a point. `zoom` < 0 keeps the zoom (at least street level). */
  flyTo: (viewRef: React.ElementRef<ComponentType>, lat: Double, lon: Double, zoom: Double) => void;
  /** Fit a box on screen. */
  fitBounds: (
    viewRef: React.ElementRef<ComponentType>,
    west: Double,
    south: Double,
    east: Double,
    north: Double
  ) => void;
}

export const Commands: NativeCommands = codegenNativeCommands<NativeCommands>({
  supportedCommands: ['flyTo', 'fitBounds'],
});

export default codegenNativeComponent<NativeProps>('RNRemaplyMapView') as ComponentType;

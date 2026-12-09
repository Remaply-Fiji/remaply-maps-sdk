// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import { useMemo, useRef } from 'react';
import type { NativeSyntheticEvent, StyleProp, ViewStyle } from 'react-native';
import { parseProgress, startedRerouting } from './progress';
import NativeNavigationView from './specs/RemaplyNavigationViewNativeComponent';
import { DEFAULT_TRAVEL_PROFILE } from './travelProfiles';
import type { LatLon, NavigationProgress, Route, TravelProfile, Waypoint } from './types';

interface CommonProps {
  style?: StyleProp<ViewStyle>;
  /** How you travel: one of `TRAVEL_PROFILES` (or `truck`). Default `car`. */
  profile?: TravelProfile;
  /** Drive the route by itself instead of following GPS: for demos and testing. */
  simulate?: boolean;
  /**
   * Keep guiding while the app is in the background (screen locked, another app open). Default
   * true. Android shows a notification with the next turn. iOS needs `location` and `audio` in
   * `UIBackgroundModes` (the Expo plugin adds them); without them, guidance pauses in the background.
   */
  backgroundNavigation?: boolean;
  /** The user closed navigation (the X button, Back on Android, or Done after arriving). Remove the view then. */
  onExit: () => void;
  /** The user reached the destination. */
  onArrive?: () => void;
  /** Each change of the session: progress along the route, rerouting, arrival. */
  onProgress?: (progress: NavigationProgress) => void;
  /** The user left the route and a new one is being found. */
  onReroute?: (progress: NavigationProgress) => void;
}

/** Navigate to a destination, routing from the user's position (or `origin`). */
export interface DestinationNavigationProps extends CommonProps {
  destination: Waypoint;
  /** Start here instead of the user's position. With `simulate`, no location permission is needed. */
  origin?: LatLon;
  route?: never;
  waypoints?: never;
}

/** Navigate along a route you got from `route()`, e.g. an alternative the user picked. */
export interface RouteNavigationProps extends CommonProps {
  route: Route;
  /** The start, then the stops and destination of the route, in order. */
  waypoints: readonly Waypoint[];
  destination?: never;
  origin?: never;
}

export type RemaplyNavigationViewProps = DestinationNavigationProps | RouteNavigationProps;

/**
 * The native SDK's full-screen turn-by-turn navigation: maneuver banner, voice instructions, a
 * camera that follows the user, automatic rerouting, stops and an arrival card. It asks for
 * location permission when needed, and keeps the screen on.
 *
 * Show it full screen (its own screen or a modal) and remove it in `onExit`. The trip is read when
 * the view appears: to navigate somewhere else, show a new view (e.g. with another `key`).
 *
 * ```tsx
 * <RemaplyNavigationView
 *   style={StyleSheet.absoluteFill}
 *   destination={{ label: 'CWM Hospital', location: { lat: -18.1351, lon: 178.4351 } }}
 *   onExit={() => setNavigating(false)}
 * />
 * ```
 */
export function RemaplyNavigationView(props: RemaplyNavigationViewProps) {
  const {
    style,
    profile = DEFAULT_TRAVEL_PROFILE,
    simulate = false,
    backgroundNavigation = true,
    onExit,
    onArrive,
    onProgress,
    onReroute,
  } = props;
  const last = useRef<NavigationProgress | null>(null);

  const tripJson = useMemo(
    () =>
      props.route
        ? JSON.stringify({ route: props.route, waypoints: props.waypoints })
        : JSON.stringify({ destination: props.destination, origin: props.origin ?? null }),
    // Only read when the view appears; see the doc comment.
    // eslint-disable-next-line react-hooks/exhaustive-deps
    []
  );

  const onStateChange = (e: NativeSyntheticEvent<{ stateJson: string }>) => {
    const progress = parseProgress(e.nativeEvent.stateJson);
    if (!progress) return;
    const previous = last.current;
    last.current = progress;
    onProgress?.(progress);
    if (startedRerouting(previous, progress)) onReroute?.(progress);
  };

  return (
    <NativeNavigationView
      style={style}
      tripJson={tripJson}
      profile={profile}
      simulate={simulate}
      backgroundNavigation={backgroundNavigation}
      onExit={() => onExit()}
      onArrive={onArrive ? () => onArrive() : undefined}
      onStateChange={onProgress || onReroute ? onStateChange : undefined}
    />
  );
}

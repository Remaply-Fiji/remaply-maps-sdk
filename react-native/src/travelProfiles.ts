// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

// No React Native imports, for the tests.

import type { TravelProfile } from './types';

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
 * Motorcycle, Walk and Cycle. The same list as `TravelProfile.options` in the native SDKs and
 * `TRAVEL_PROFILES` in `@remaply/maps` (a test checks they match). `truck` is routed but is not an
 * option.
 *
 * ```tsx
 * {TRAVEL_PROFILES.map((o) => (
 *   <Pressable key={o.profile} onPress={() => setProfile(o.profile)}>
 *     <Text>{o.label}</Text>
 *   </Pressable>
 * ))}
 * ```
 */
export const TRAVEL_PROFILES: ReadonlyArray<Readonly<TravelOption>> = Object.freeze([
  Object.freeze({ profile: 'car', label: 'Drive', icon: 'directions_car' }),
  Object.freeze({ profile: 'motorcycle', label: 'Motorcycle', icon: 'two_wheeler' }),
  Object.freeze({ profile: 'foot', label: 'Walk', icon: 'directions_walk' }),
  Object.freeze({ profile: 'bicycle', label: 'Cycle', icon: 'directions_bike' }),
] as const);

/** The profile chosen until the user picks another. */
export const DEFAULT_TRAVEL_PROFILE: TravelProfile = 'car';

/** Every profile the API routes: the options, and `truck`. */
export const ROUTABLE_PROFILES: readonly TravelProfile[] = [
  ...TRAVEL_PROFILES.map((o) => o.profile),
  'truck',
];

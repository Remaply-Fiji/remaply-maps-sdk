// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import { describe, expect, it } from 'vitest';
import { DEFAULT_TRAVEL_PROFILE, ROUTABLE_PROFILES, TRAVEL_PROFILES } from '../src/travelProfiles';
// The Kotlin core is the source of the direction options: every platform must offer the same ones.
import source from '../../core/src/commonMain/kotlin/com/remaply/maps/directions/Route.kt?raw';

/** `[{profile, label}]` of TravelProfile.options, and the DEFAULT's wire, read from Route.kt. */
function coreOptions(): {
  options: Array<{ profile: string; label: string }>;
  defaultProfile: string;
} {
  const entries = new Map<string, { profile: string; label: string }>();
  for (const [, name, profile, label] of source.matchAll(
    /^\s*([A-Z_]+)\("([a-z_]+)", "([^"]+)"\),$/gm
  )) {
    if (name && profile && label) entries.set(name, { profile, label });
  }
  const list = /val options: List<TravelProfile> = listOf\(([^)]*)\)/.exec(source);
  const def = /val DEFAULT: TravelProfile = ([A-Z_]+)/.exec(source);
  if (!list || !def) throw new Error('TravelProfile.options or DEFAULT not found in Route.kt');
  const options = (list[1] ?? '').split(',').map((name) => {
    const entry = entries.get(name.trim());
    if (!entry) throw new Error(`Unknown TravelProfile ${name.trim()}`);
    return entry;
  });
  return { options, defaultProfile: entries.get(def[1] ?? '')?.profile ?? '' };
}

describe('TRAVEL_PROFILES', () => {
  it("are the Kotlin core's TravelProfile.options, in order, with the same labels", () => {
    const core = coreOptions();
    expect(TRAVEL_PROFILES.map(({ profile, label }) => ({ profile, label }))).toEqual(core.options);
    expect(DEFAULT_TRAVEL_PROFILE).toBe(core.defaultProfile);
  });

  it('are Drive, Motorcycle, Walk and Cycle, each with an icon', () => {
    expect(TRAVEL_PROFILES.map((o) => o.label)).toEqual(['Drive', 'Motorcycle', 'Walk', 'Cycle']);
    expect(TRAVEL_PROFILES.map((o) => o.icon)).toEqual([
      'directions_car',
      'two_wheeler',
      'directions_walk',
      'directions_bike',
    ]);
    expect(Object.isFrozen(TRAVEL_PROFILES) && Object.isFrozen(TRAVEL_PROFILES[0])).toBe(true);
  });
});

describe('ROUTABLE_PROFILES', () => {
  it('are the options and truck, which is routed but not offered', () => {
    expect(ROUTABLE_PROFILES).toEqual(['car', 'motorcycle', 'foot', 'bicycle', 'truck']);
  });
});

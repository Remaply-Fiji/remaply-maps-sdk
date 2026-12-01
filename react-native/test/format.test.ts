// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import { describe, expect, it } from 'vitest';
import {
  formatAddress,
  formatCategory,
  formatDistance,
  formatDuration,
  mainRoad,
  maneuverOf,
  routePoints,
} from '../src/format';
import { boundsOf, distanceM, unwrapLongitudes } from '../src/geo';
import { parseProgress, startedRerouting } from '../src/progress';
import type { NavigationProgress, Route } from '../src/types';

const route: Route = {
  distance_m: 900,
  duration_s: 120,
  geometry: {
    type: 'LineString',
    coordinates: [
      [178.44, -18.14],
      [178.45, -18.13],
    ],
  },
  legs: [
    {
      distance_m: 900,
      duration_s: 120,
      steps: [
        {
          type: 'depart',
          instruction: 'Drive west on Nacuva Street.',
          distance_m: 200,
          duration_s: 30,
          road_names: ['Nacuva Street'],
          location: { lat: -18.14, lon: 178.44 },
        },
        {
          type: 'turn_right',
          instruction: 'Turn right onto Milverton Road.',
          distance_m: 700,
          duration_s: 90,
          road_names: ['Milverton Road'],
          location: { lat: -18.135, lon: 178.445 },
        },
      ],
    },
  ],
};

describe('format', () => {
  it('formats addresses as the apps do', () => {
    const address = {
      road_name: 'Victoria Parade',
      building_number: '12',
      settlement: null,
      province: 'Central',
      country_code: 'FJ',
      country: 'Fiji',
    };
    expect(formatAddress({ address })).toBe('12 Victoria Parade, Central, Fiji');
    expect(formatCategory('fast_food')).toBe('Fast food');
  });

  it('formats distances and durations', () => {
    expect(formatDistance(850)).toBe('850 m');
    expect(formatDistance(1234)).toBe('1.2 km');
    expect(formatDistance(2000)).toBe('2 km');
    expect(formatDuration(90)).toBe('2 min');
    expect(formatDuration(3720)).toBe('1 h 2 min');
    expect(formatDuration(3600)).toBe('1 h');
  });

  it('reads routes', () => {
    expect(routePoints(route)).toEqual([
      { lat: -18.14, lon: 178.44 },
      { lat: -18.13, lon: 178.45 },
    ]);
    expect(mainRoad(route)).toBe('Milverton Road');
    expect(maneuverOf('turn_right')).toBe('right');
    expect(maneuverOf('roundabout_exit')).toBe('roundabout');
    expect(maneuverOf('teleport')).toBe('other');
  });
});

describe('geo', () => {
  it('measures distances', () => {
    expect(distanceM({ lat: -18.14, lon: 178.44 }, { lat: -18.14, lon: 178.44 })).toBe(0);
    expect(distanceM({ lat: 0, lon: 0 }, { lat: 0, lon: 1 })).toBeCloseTo(111_195, -1);
  });

  it('keeps lines across the antimeridian narrow', () => {
    const line = [
      { lat: -16.8, lon: 179.9 },
      { lat: -16.8, lon: -179.9 },
    ];
    expect(unwrapLongitudes(line)[1]!.lon).toBeCloseTo(180.1);
    expect(boundsOf([line])).toEqual([179.9, -16.8, expect.closeTo(180.1), -16.8]);
    expect(boundsOf([])).toBeNull();
  });
});

describe('progress', () => {
  const base = { status: 'navigating', profile: 'car' } as NavigationProgress;

  it('parses the native state', () => {
    expect(parseProgress(JSON.stringify(base))?.status).toBe('navigating');
    expect(parseProgress('not json')).toBeNull();
    expect(parseProgress('{}')).toBeNull();
  });

  it('reports the start of a reroute once', () => {
    const rerouting = { ...base, status: 'rerouting' } as NavigationProgress;
    expect(startedRerouting(base, rerouting)).toBe(true);
    expect(startedRerouting(null, rerouting)).toBe(true);
    expect(startedRerouting(rerouting, rerouting)).toBe(false);
    expect(startedRerouting(rerouting, base)).toBe(false);
  });
});

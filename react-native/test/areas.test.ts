// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import { describe, expect, it } from 'vitest';
import { isArea, splitHighlight } from '../src/format';
import { outlineBounds } from '../src/geo';

describe('outlineBounds', () => {
  it('fits an island across the antimeridian in one piece', () => {
    // Taveuni, as the API sends it: split at 180° into two parts.
    const [west, south, east, north] = outlineBounds({
      geometry: {
        type: 'MultiPolygon',
        coordinates: [
          [
            [
              [179.8, -17],
              [180, -17],
              [180, -16.7],
              [179.8, -17],
            ],
          ],
          [
            [
              [-180, -17],
              [-179.7, -16.8],
              [-180, -16.7],
              [-180, -17],
            ],
          ],
        ],
      },
    })!;
    expect([west, south, north]).toEqual([179.8, -17, -16.7]);
    expect(east).toBeCloseTo(180.3);
  });

  it('fits a single polygon, and nothing for an empty outline', () => {
    const coordinates: Array<Array<[number, number]>> = [
      [
        [1, 2],
        [3, 2],
        [3, 4],
        [1, 2],
      ],
    ];
    expect(outlineBounds({ geometry: { type: 'Polygon', coordinates } })).toEqual([1, 2, 3, 4]);
    expect(outlineBounds({ geometry: { type: 'MultiPolygon', coordinates: [] } })).toBeNull();
  });
});

describe('suggestions', () => {
  it('cuts the text at the matches and ignores bad ranges', () => {
    expect(
      splitHighlight({
        text: 'Suva',
        highlight: [
          [0, 2],
          [1, 3],
          [3, 9],
        ],
      })
    ).toEqual([
      { text: 'Su', match: true },
      { text: 'va', match: false },
    ]);
  });

  it('knows an area from a place', () => {
    expect(isArea({ type: 'administrative_area' })).toBe(true);
    expect(isArea({ type: 'poi' })).toBe(false);
  });
});

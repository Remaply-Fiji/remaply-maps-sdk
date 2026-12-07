// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import type { AreaOutline, Bounds, LatLon } from './types';

const EARTH_RADIUS_M = 6_371_000;
const RAD = Math.PI / 180;

/** Great-circle distance in metres (haversine). */
export function distanceM(a: LatLon, b: LatLon): number {
  const dLat = (b.lat - a.lat) * RAD;
  const dLon = (b.lon - a.lon) * RAD;
  const h =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(a.lat * RAD) * Math.cos(b.lat * RAD) * Math.sin(dLon / 2) ** 2;
  return 2 * EARTH_RADIUS_M * Math.asin(Math.sqrt(Math.min(1, Math.max(0, h))));
}

/**
 * Shift longitudes by 360° where a line crosses the antimeridian (Taveuni, in Fiji, straddles it),
 * so -179.9 after 179.9 becomes 180.1. Otherwise the line goes the long way round the world.
 */
export function unwrapLongitudes(points: readonly LatLon[]): LatLon[] {
  let offset = 0;
  return points.map((point, index) => {
    if (index > 0) {
      const previous = points[index - 1]!.lon;
      if (point.lon - previous > 180) offset -= 360;
      else if (previous - point.lon > 180) offset += 360;
    }
    return offset === 0 ? point : { lat: point.lat, lon: point.lon + offset };
  });
}

/** Box around every line, narrow across the antimeridian. Null when there are no points. */
export function boundsOf(lines: ReadonlyArray<readonly LatLon[]>): Bounds | null {
  const points = lines.flatMap((line) => unwrapLongitudes(line));
  if (points.length === 0) return null;
  let west = Infinity;
  let south = Infinity;
  let east = -Infinity;
  let north = -Infinity;
  for (const p of points) {
    west = Math.min(west, p.lon);
    east = Math.max(east, p.lon);
    south = Math.min(south, p.lat);
    north = Math.max(north, p.lat);
  }
  return [west, south, east, north];
}

/**
 * Box around an area's outline, in one piece across the antimeridian, for
 * `RemaplyMapViewHandle.fitBounds`. Null when it is empty.
 */
export function outlineBounds(outline: Pick<AreaOutline, 'geometry'>): Bounds | null {
  const { geometry } = outline;
  const polygons = geometry.type === 'Polygon' ? [geometry.coordinates] : geometry.coordinates;
  const rings = polygons
    .map((polygon) => unwrapLongitudes((polygon[0] ?? []).map(([lon, lat]) => ({ lat, lon }))))
    .filter((ring) => ring.length > 0);
  const middles = rings.map((ring) => {
    const [west, , east] = boundsOf([ring])!;
    return (west + east) / 2;
  });
  // Parts on both sides of 180°: the ones west of 0° move east by 360°.
  const split = middles.some((lon) => lon > 90) && middles.some((lon) => lon < -90);
  return boundsOf(
    rings.map((ring, i) =>
      split && middles[i]! < 0 ? ring.map((p) => ({ lat: p.lat, lon: p.lon + 360 })) : ring
    )
  );
}

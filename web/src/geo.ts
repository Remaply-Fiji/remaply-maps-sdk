// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

/** A point on Earth, as the Remaply API sends it (`{"lat": ..., "lon": ...}`). */
export interface LatLon {
  lat: number;
  lon: number;
}

/** West, south, east, north. East may be over 180 for a box across the antimeridian. */
export type Bounds = [west: number, south: number, east: number, north: number];

const EARTH_RADIUS_M = 6_371_000;
const RAD = Math.PI / 180;

/** Great-circle distance in metres (haversine). */
export function distanceM(a: LatLon, b: LatLon): number {
  const dLat = (b.lat - a.lat) * RAD;
  const dLon = (b.lon - a.lon) * RAD;
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(a.lat * RAD) * Math.cos(b.lat * RAD) * Math.sin(dLon / 2) ** 2;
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
  let west = Infinity, south = Infinity, east = -Infinity, north = -Infinity;
  for (const p of points) {
    west = Math.min(west, p.lon);
    east = Math.max(east, p.lon);
    south = Math.min(south, p.lat);
    north = Math.max(north, p.lat);
  }
  return [west, south, east, north];
}

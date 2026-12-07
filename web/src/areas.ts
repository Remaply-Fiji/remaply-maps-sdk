// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import type { Map as MaplibreMap } from "maplibre-gl";
import { apiGet } from "./client.js";
import { RemaplyApiError } from "./errors.js";
import { boundsOf, type Bounds, type LatLon, unwrapLongitudes } from "./geo.js";
import type { Place } from "./search.js";
import { AREA_OUTLINE_LAYERS } from "./style.js";

/**
 * The boundary of an area, as a GeoJSON Feature (copy of the GET /v1/areas/{id}/outline contract).
 * An island across the antimeridian (Taveuni, in Fiji) is split there, into parts at 179.x and -179.x.
 */
export interface AreaOutline {
  type: "Feature";
  id: string;
  properties: {
    name: string;
    /** The area's category: `province`, `island`, `country`... */
    type: string;
  };
  geometry:
    | { type: "Polygon"; coordinates: [number, number][][] }
    | { type: "MultiPolygon"; coordinates: [number, number][][][] };
}

/** True for an area (a province, an island, a town): its `id` works with the functions here. */
export function isArea(place: Pick<Place, "type">): boolean {
  return place.type === "administrative_area";
}

/**
 * The boundary of an area, to fit it on screen with {@link outlineBounds}; the map draws it from
 * its own tiles (`RemaplyMap.setAreaOutline`). Null when it has none: most towns and villages are
 * known only by a point. The key needs the `search` scope.
 */
export async function areaOutline(areaId: string, options: { signal?: AbortSignal } = {}): Promise<AreaOutline | null> {
  // Not an id of the search data (a dropped pin): nothing to ask for, and not safe in a path.
  if (!/^[A-Za-z0-9-]{1,64}$/.test(areaId)) return null;
  try {
    return await apiGet<AreaOutline>(`/v1/areas/${areaId}/outline`, {}, options.signal);
  } catch (error) {
    // No outline, no such area, or an API from before outlines.
    if (error instanceof RemaplyApiError && error.status === 404) return null;
    throw error;
  }
}

/** Box around an outline, in one piece across the antimeridian, for `RemaplyMap.fitBounds`. Null when it is empty. */
export function outlineBounds(outline: Pick<AreaOutline, "geometry">): Bounds | null {
  const { geometry } = outline;
  const polygons = geometry.type === "Polygon" ? [geometry.coordinates] : geometry.coordinates;
  const rings = polygons
    .map((polygon) => unwrapLongitudes((polygon[0] ?? []).map(([lon, lat]): LatLon => ({ lat, lon }))))
    .filter((ring) => ring.length > 0);
  const middles = rings.map((ring) => {
    const [west, , east] = boundsOf([ring])!;
    return (west + east) / 2;
  });
  // Parts on both sides of 180°: the ones west of 0° move east by 360°.
  const split = middles.some((lon) => lon > 90) && middles.some((lon) => lon < -90);
  return boundsOf(rings.map((ring, i) => (split && middles[i]! < 0 ? ring.map((p) => ({ lat: p.lat, lon: p.lon + 360 })) : ring)));
}

/**
 * Draw the outline of an area (a {@link Place} for which {@link isArea} is true) on a map showing the
 * Remaply style (from `loadStyle`); null draws none. Call it again after the style changes;
 * `RemaplyMap.setAreaOutline` does that by itself. Returns false, and changes nothing, on a style
 * without the outline layers (not from `loadStyle`, or not loaded yet).
 */
export function setAreaOutline(map: MaplibreMap, areaId: string | null): boolean {
  const layers = Object.values(AREA_OUTLINE_LAYERS).filter((id) => map.getLayer(id));
  for (const id of layers) map.setFilter(id, ["==", ["get", "id"], areaId ?? ""]);
  return layers.length > 0;
}

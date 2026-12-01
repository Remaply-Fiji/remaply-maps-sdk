// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import type { Map as MaplibreMap } from "maplibre-gl";
import { NAVIGATION_LAYER_SUFFIX } from "./style.js";

/**
 * The navigation camera, the same as in the Android and iOS SDKs (NavigationCamera.kt), so a
 * drive looks the same everywhere: buildings and their numbers stay visible, the road ahead shows.
 */
export const NAVIGATION_CAMERA = {
  /** Zoom of the follow camera in town: buildings and building numbers are visible. */
  ZOOM: 17,
  /** Zoom from FAST_KMH: a longer view of the road ahead. */
  FAST_ZOOM: 16,
  /** Zoom from HIGHWAY_KMH. */
  HIGHWAY_ZOOM: 15.5,
  FAST_KMH: 60,
  HIGHWAY_KMH: 90,
  /** Tilt of the follow camera, in degrees. */
  TILT: 50,
  /** Share of the free map height added above the position, so it sits low and the road ahead shows. */
  PUCK_OFFSET: 0.45,
} as const;

/** Follow camera zoom at [speedMps] (metres per second; null or negative when unknown). */
export function navigationZoom(speedMps: number | null | undefined): number {
  const kmh = Math.max(0, speedMps ?? 0) * 3.6;
  if (kmh < NAVIGATION_CAMERA.FAST_KMH) return NAVIGATION_CAMERA.ZOOM;
  if (kmh < NAVIGATION_CAMERA.HIGHWAY_KMH) return NAVIGATION_CAMERA.FAST_ZOOM;
  return NAVIGATION_CAMERA.HIGHWAY_ZOOM;
}

/**
 * Which of [layerIds] to show (true) and hide (false) for navigation mode on or off: the
 * navigation copies made by `loadStyle` and the layers they copy. Other layers are not in the result.
 */
export function navigationVisibleLayers(layerIds: readonly string[], navigating: boolean): Map<string, boolean> {
  const ids = new Set(layerIds);
  const result = new Map<string, boolean>();
  for (const id of layerIds) {
    if (id.endsWith(NAVIGATION_LAYER_SUFFIX)) result.set(id, navigating);
    else if (ids.has(id + NAVIGATION_LAYER_SUFFIX)) result.set(id, !navigating);
  }
  return result;
}

/**
 * Navigation mode on a map showing the Remaply style (from `loadStyle`): 3D buildings, and
 * buildings and building numbers one zoom level earlier, as in the apps while driving. Pair it
 * with the follow camera (NAVIGATION_CAMERA, navigationZoom). Off: the normal map.
 */
export function setNavigationMode(map: MaplibreMap, on: boolean): void {
  const ids = (map.getStyle()?.layers ?? []).map((l) => l.id);
  for (const [id, visible] of navigationVisibleLayers(ids, on)) {
    map.setLayoutProperty(id, "visibility", visible ? "visible" : "none");
  }
}

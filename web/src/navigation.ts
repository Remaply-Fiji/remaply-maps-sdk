// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import type { Map as MaplibreMap } from "maplibre-gl";
import { NAVIGATION_LAYER_SUFFIX } from "./style.js";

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
 * Navigation mode on a map showing the Remaply style (from `loadStyle`), as the apps while driving:
 * buildings in 3D, raised to their height (unless `configure({ navigationBuildings3D: false })`),
 * and buildings and building numbers one zoom level earlier. `StepPreview` turns it on while it
 * previews a route's turns. Off: the normal, flat map. Returns false, and changes nothing, on a
 * style without navigation layers (not from `loadStyle`, or not loaded yet).
 */
export function setNavigationMode(map: MaplibreMap, on: boolean): boolean {
  const ids = (map.getStyle()?.layers ?? []).map((l) => l.id);
  const visible = navigationVisibleLayers(ids, on);
  for (const [id, show] of visible) {
    map.setLayoutProperty(id, "visibility", show ? "visible" : "none");
  }
  return visible.size > 0;
}

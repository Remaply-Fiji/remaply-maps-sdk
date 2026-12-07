// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import type { StyleSpecification } from "maplibre-gl";
import { apiBaseUrl, apiGet, apiUrl, getText, isReachable } from "./client.js";
import { currentSettings } from "./config.js";

// Style preparation, as core/src/commonMain/.../map/MapStyle.kt in the mobile SDK.

/** Id of the vector tile source in the style. Its URL is replaced with the tiles of the API in use. */
export const REMAPLY_SOURCE = "remaply";

/** Label fonts for styles whose `glyphs` cannot be loaded (Remaply's default style may name `mapbox://fonts/...`). */
export const FALLBACK_GLYPHS = "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf";

/**
 * Suffix of the navigation copies of the building and building-number layers: each shows its
 * features one zoom level before their own `min_zoom`, and the buildings' copy is 3D. Navigation
 * mode shows them and hides the originals (see `setNavigationMode`).
 */
export const NAVIGATION_LAYER_SUFFIX = "-app-navigation";

/** Height of one storey (metres): buildings with a floor count but no height, and the base of raised ones. */
const BUILDING_FLOOR_HEIGHT_M = 3;
/** Height of a building with neither a height nor a floor count: two storeys. */
const BUILDING_DEFAULT_HEIGHT_M = 6;
/** Colour of the 3D buildings when the style's building layer has no `fill-color`. */
export const BUILDING_3D_COLOR = "#dcdfeb";
/** Opacity of the 3D buildings: solid enough to read as blocks, the street behind still shows. */
export const BUILDING_3D_OPACITY = 0.85;

/** Tile layers of building numbers and buildings. Each feature has a `min_zoom` (18 and 17 in the current tiles). */
const ADDRESS_SOURCE_LAYER = "addresses";
const BUILDING_SOURCE_LAYER = "buildings";

/**
 * The layers that outline one area, as AreaOutlineLayers in the mobile SDK: a light fill and a dashed
 * border, filtered to no area until `setAreaOutline()`.
 */
export const AREA_OUTLINE_LAYERS = {
  fill: "remaply-sdk-area-outline-fill",
  line: "remaply-sdk-area-outline-line",
} as const;
export const AREA_OUTLINE_COLOR = "#d93025";
/** Tile layer of the boundaries of areas and islands, by the id search gives them. Map styles do not draw it. */
const AREA_OUTLINE_SOURCE_LAYER = "area_outlines";

/** Copy of the GET /v1/tiles/{tileset}.json contract (app/features/tiles/schemas.py in the API). */
export interface TileJson {
  tiles: string[];
  minzoom?: number;
  maxzoom?: number;
  bounds?: number[] | null;
  attribution?: string | null;
}

/** The style is not a MapLibre style with a `remaply` source. */
export class MapStyleError extends Error {
  override readonly name = "MapStyleError";
}

type Json = unknown;
type JsonObject = Record<string, Json>;

function isObject(value: Json): value is JsonObject {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

/**
 * The Remaply map style, ready for `new maplibregl.Map({ style })`: the style from the API (or
 * `mapStyleUrl`), with its `remaply` source pointed at the tiles of the API in use, the sprite on that
 * API, reachable fonts, and buildings and building numbers from `buildingMinZoom` /
 * `addressNumberMinZoom`.
 *
 * The key is not written into the style: pass {@link transformRequest} to the map, which adds it to
 * requests for the API's origin only. `RemaplyMap` does both for you.
 */
export async function loadStyle(options: { signal?: AbortSignal } = {}): Promise<StyleSpecification> {
  const { signal } = options;
  const s = currentSettings();
  const tileset = s.tileset || "remaply";
  const [styleText, tileJson] = await Promise.all([
    getText(s.mapStyleUrl || apiUrl("/v1/styles/default.json"), signal),
    apiGet<TileJson>(`/v1/tiles/${encodePath(tileset)}.json`, {}, signal),
  ]);
  const prepared = prepareStyle(styleText, tileJson, {
    tileset,
    buildingMinZoom: s.buildingMinZoom,
    addressNumberMinZoom: s.addressNumberMinZoom,
    navigationBuildings3D: s.navigationBuildings3D,
  });
  return withReachableGlyphs(prepared, signal);
}

/**
 * The style's fonts when its host serves them, else {@link FALLBACK_GLYPHS}: an API environment can
 * name its own fonts before it serves them, and without fonts the map has no labels at all.
 */
async function withReachableGlyphs(style: StyleSpecification, signal?: AbortSignal): Promise<StyleSpecification> {
  const glyphs = style.glyphs;
  if (!glyphs || glyphs === FALLBACK_GLYPHS) return style;
  const font = firstFont(style);
  if (!font) return style;
  const probe = glyphs.replace("{fontstack}", encodeURIComponent(font)).replace("{range}", "0-255");
  return (await isReachable(probe, signal)) ? style : { ...style, glyphs: FALLBACK_GLYPHS };
}

/** The first font named literally in a symbol layer, for the glyph check and for marker labels. */
export function firstFont(style: Pick<StyleSpecification, "layers">): string | null {
  for (const layer of style.layers ?? []) {
    const layout = (layer as { layout?: JsonObject }).layout;
    const fonts = layout?.["text-font"];
    if (Array.isArray(fonts) && typeof fonts[0] === "string" && fonts[0] !== "literal") return fonts[0];
    // ["literal", ["Noto Sans Regular"]]
    if (Array.isArray(fonts) && fonts[0] === "literal" && Array.isArray(fonts[1]) && typeof fonts[1][0] === "string") return fonts[1][0];
  }
  return null;
}

export interface PrepareStyleOptions {
  tileset: string;
  buildingMinZoom: number | null;
  addressNumberMinZoom: number | null;
  /** Default true. */
  navigationBuildings3D?: boolean;
}

/** Exported for tests. See {@link loadStyle}. */
export function prepareStyle(styleText: string, tileJson: TileJson, options: PrepareStyleOptions): StyleSpecification {
  let style: Json;
  try {
    style = JSON.parse(styleText);
  } catch {
    style = null;
  }
  const sources = isObject(style) ? style.sources : undefined;
  if (!isObject(style) || style.version !== 8 || !isObject(sources) || sources[REMAPLY_SOURCE] === undefined) {
    throw new MapStyleError(`not a MapLibre style with a "${REMAPLY_SOURCE}" source.`);
  }
  const source: JsonObject = {
    type: "vector",
    tiles: [tileUrl(options.tileset, tileJson)],
    minzoom: tileJson.minzoom ?? 0,
    maxzoom: tileJson.maxzoom ?? 15,
  };
  if (tileJson.bounds?.length === 4) source.bounds = tileJson.bounds;
  if (tileJson.attribution) source.attribution = tileJson.attribution;

  const updated: JsonObject = { ...style, sources: { ...sources, [REMAPLY_SOURCE]: source } };
  if (style.sprite !== undefined) updated.sprite = spriteOnApi(style.sprite);
  const glyphs = style.glyphs;
  if (typeof glyphs !== "string" || !glyphs.startsWith("http")) updated.glyphs = FALLBACK_GLYPHS;
  if (Array.isArray(style.layers)) {
    const earlier = withMinZooms(style.layers, {
      [BUILDING_SOURCE_LAYER]: options.buildingMinZoom,
      [ADDRESS_SOURCE_LAYER]: options.addressNumberMinZoom,
    });
    updated.layers = withAreaOutlineLayers(withNavigationLayers(earlier, options.navigationBuildings3D ?? true));
  }
  return updated as unknown as StyleSpecification;
}

/**
 * Building and building-number layers from at most the zoom set for their tile layer (null:
 * unchanged): each feature shows from the lower of its own `min_zoom` and that zoom, and a layer
 * `minzoom` above it is lowered to it.
 */
function withMinZooms(layers: Json[], zooms: Record<string, number | null>): Json[] {
  return layers.map((layer) => {
    if (!isObject(layer) || layer.source !== REMAPLY_SOURCE) return layer;
    const sourceLayer = layer["source-layer"];
    if (typeof sourceLayer !== "string") return layer;
    const zoom = zooms[sourceLayer];
    if (zoom === null || zoom === undefined) return layer;
    const updated: JsonObject = { ...layer };
    if (layer.filter !== undefined) updated.filter = capMinZoom(layer.filter, zoom);
    if (typeof layer.minzoom === "number" && layer.minzoom > zoom) updated.minzoom = zoom;
    return updated;
  });
}

/** Every `["get", "min_zoom"]` becomes `min(min_zoom, zoom)` ([zoom] when the feature has none). */
function capMinZoom(expression: Json, zoom: number): Json {
  if (!Array.isArray(expression)) return expression;
  if (expression.length === 2 && expression[0] === "get" && expression[1] === "min_zoom") {
    return ["min", ["number", expression, zoom], zoom];
  }
  return expression.map((item) => capMinZoom(item, zoom));
}

/**
 * After each building and building-number layer, a hidden copy that shows its features one zoom
 * level before their `min_zoom`, for navigation. Found by source layer, not by id, so a restyled
 * map keeps working. With [buildings3D], the copy of a flat building layer is a 3D one instead,
 * placed just under the first label layer (under the roads, the roads would cover it).
 * As MapStyle.kt withNavigationLayers in the mobile SDK.
 */
function withNavigationLayers(layers: Json[], buildings3D: boolean): Json[] {
  const extrusions: Json[] = [];
  const withCopies = layers.flatMap((layer): Json[] => {
    if (!isObject(layer)) return [layer];
    const sourceLayer = layer["source-layer"];
    const id = layer.id;
    const copied =
      layer.source === REMAPLY_SOURCE &&
      (sourceLayer === BUILDING_SOURCE_LAYER || sourceLayer === ADDRESS_SOURCE_LAYER) &&
      typeof id === "string" &&
      !id.endsWith(NAVIGATION_LAYER_SUFFIX);
    if (!copied) return [layer];
    const copy: JsonObject = { ...layer, id: `${id}${NAVIGATION_LAYER_SUFFIX}` };
    if (layer.filter !== undefined) copy.filter = oneZoomEarlier(layer.filter);
    if (typeof layer.minzoom === "number") copy.minzoom = layer.minzoom - 1;
    copy.layout = { ...(isObject(layer.layout) ? layer.layout : {}), visibility: "none" };
    if (buildings3D && sourceLayer === BUILDING_SOURCE_LAYER && layer.type === "fill") {
      extrusions.push(extruded(copy, layer));
      return [layer];
    }
    return [layer, copy];
  });
  if (extrusions.length === 0) return withCopies;
  let firstLabel = withCopies.findIndex((l) => isObject(l) && l.type === "symbol");
  if (firstLabel < 0) firstLabel = withCopies.length;
  return [...withCopies.slice(0, firstLabel), ...extrusions, ...withCopies.slice(firstLabel)];
}

/** The area outline, under the first label layer so names stay readable. Tiles without the layer draw nothing. */
function withAreaOutlineLayers(layers: Json[]): Json[] {
  const source = { source: REMAPLY_SOURCE, "source-layer": AREA_OUTLINE_SOURCE_LAYER, filter: ["==", ["get", "id"], ""] };
  const outline: Json[] = [
    { id: AREA_OUTLINE_LAYERS.fill, type: "fill", ...source, paint: { "fill-color": AREA_OUTLINE_COLOR, "fill-opacity": 0.06 } },
    {
      id: AREA_OUTLINE_LAYERS.line,
      type: "line",
      ...source,
      layout: { "line-join": "round" },
      paint: {
        "line-color": AREA_OUTLINE_COLOR,
        "line-width": ["interpolate", ["linear"], ["zoom"], 6, 1.5, 14, 2.5],
        "line-dasharray": [2, 1.5],
      },
    },
  ];
  let firstLabel = layers.findIndex((l) => isObject(l) && l.type === "symbol");
  if (firstLabel < 0) firstLabel = layers.length;
  return [...layers.slice(0, firstLabel), ...outline, ...layers.slice(firstLabel)];
}

/** The navigation copy of a flat building layer as a hidden `fill-extrusion` in the flat layer's colour. */
function extruded(copy: JsonObject, flat: JsonObject): JsonObject {
  const floor = BUILDING_FLOOR_HEIGHT_M;
  const property = (name: string): Json => ["to-number", ["get", name], 0];
  const base: Json = ["*", property("min_floors"), floor];
  const height: Json = [
    "case",
    [">", property("height_m"), 0], property("height_m"),
    [">", property("num_floors"), 0], ["*", property("num_floors"), floor],
    BUILDING_DEFAULT_HEIGHT_M,
  ];
  const paint = isObject(flat.paint) ? flat.paint : {};
  return {
    ...copy,
    type: "fill-extrusion",
    // A fill's layout properties (fill-sort-key) do not exist on an extrusion.
    layout: { visibility: "none" },
    paint: {
      "fill-extrusion-color": paint["fill-color"] ?? BUILDING_3D_COLOR,
      // At least a storey above its base, so a bad height never turns a building inside out.
      "fill-extrusion-height": ["max", height, ["+", base, floor]],
      "fill-extrusion-base": base,
      "fill-extrusion-opacity": BUILDING_3D_OPACITY,
    },
  };
}

/** Every `["get", "min_zoom"]` becomes `min_zoom - 1` (0 when the feature has none). */
function oneZoomEarlier(expression: Json): Json {
  if (!Array.isArray(expression)) return expression;
  if (expression.length === 2 && expression[0] === "get" && expression[1] === "min_zoom") {
    return ["-", ["to-number", expression, 1], 1];
  }
  return expression.map(oneZoomEarlier);
}

/**
 * Tile URL template on the API in use. Keeps the query of the TileJSON URL (`?v=`, the tileset
 * version): without it a rebuilt tileset would show a mix of old and new cached tiles. A `key` in
 * that query is dropped: {@link transformRequest} adds the current one.
 */
export function tileUrl(tileset: string, tileJson: TileJson): string {
  const first = tileJson.tiles[0] ?? "";
  const queryStart = first.indexOf("?");
  const params = new URLSearchParams(queryStart >= 0 ? first.slice(queryStart + 1) : "");
  params.delete("key");
  const query = params.toString();
  // Template braces must stay literal, so the URL is built as text, not with URL().
  return `${apiBaseUrl()}/v1/tiles/${encodePath(tileset)}/{z}/{x}/{y}.mvt${query ? `?${query}` : ""}`;
}

/** The style's sprite (POI icons) on the API in use. */
function spriteOnApi(sprite: Json): Json {
  const onApi = (url: string) => {
    const path = /\/v1\/sprites\/[a-z0-9_-]+(?=[?#]|$)/.exec(url)?.[0];
    return path ? `${apiBaseUrl()}${path}` : url;
  };
  if (typeof sprite === "string") return onApi(sprite);
  if (Array.isArray(sprite)) {
    return sprite.map((item) => (isObject(item) && typeof item.url === "string" ? { ...item, url: onApi(item.url) } : item));
  }
  return sprite;
}

function encodePath(value: string): string {
  return value.replace(/[^A-Za-z0-9_-]/g, "");
}

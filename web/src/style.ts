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

/** Tile layers of building numbers and buildings. Each feature has a `min_zoom` (18 and 17 in the current tiles). */
const ADDRESS_SOURCE_LAYER = "addresses";
const BUILDING_SOURCE_LAYER = "buildings";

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
    updated.layers = withMinZooms(style.layers, {
      [BUILDING_SOURCE_LAYER]: options.buildingMinZoom,
      [ADDRESS_SOURCE_LAYER]: options.addressNumberMinZoom,
    });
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

// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import type { ExpressionSpecification, GeoJSONSource, LineLayerSpecification, LngLatBoundsLike, Map as MaplibreMap } from "maplibre-gl";
import { boundsOf, type LatLon, unwrapLongitudes } from "./geo.js";
import { firstFont } from "./style.js";

/** A line on the map, such as a route. */
export interface MapRoute {
  id: string;
  points: readonly LatLon[];
  /** Drawn in front, in blue; the others are drawn grey behind it. */
  active?: boolean;
}

/** One end of a route: a point and the label drawn above it ("From: Your location"). */
export interface RouteEnd {
  location: LatLon;
  label?: string;
}

export interface RoutePreviewData {
  routes: readonly MapRoute[];
  /** The start: a white dot ringed in blue. */
  from?: RouteEnd | null;
  /** The destination: a red dot. */
  to?: RouteEnd | null;
}

/** The route colours, as in the Android and iOS SDKs: the chosen route blue, alternatives grey. */
export const ROUTE_COLORS = {
  line: "#1A73E8",
  casing: "#0B57D0",
  alternativeLine: "#C5D2E6",
  alternativeCasing: "#8F9DB3",
  from: "#0B57D0",
  to: "#D93025",
} as const;

const SOURCE = "remaply-sdk-route-preview";
/** Layer ids, bottom to top. Routes go under the map's labels, the ends on top of everything. */
export const ROUTE_PREVIEW_LAYERS = {
  casing: "remaply-sdk-route-casing",
  line: "remaply-sdk-route-line",
  links: "remaply-sdk-route-end-links",
  ends: "remaply-sdk-route-ends",
  labels: "remaply-sdk-route-end-labels",
} as const;

const EMPTY: RoutePreviewData = { routes: [] };

/**
 * The route preview, as GeoJSON: each route (longitudes unwrapped across the antimeridian), the
 * From and To points with their labels, and a dotted link from each to where the route line begins
 * or ends (a router starts and ends on the nearest road, which can be a little way off).
 * Exported for tests and for maps drawn another way.
 */
export function routePreviewGeoJson(data: RoutePreviewData): GeoJSON.FeatureCollection {
  const features: GeoJSON.Feature[] = [];
  const lines = data.routes.filter((r) => r.points.length >= 2);
  for (const r of lines) {
    features.push({
      type: "Feature",
      geometry: { type: "LineString", coordinates: unwrapLongitudes(r.points).map((p) => [p.lon, p.lat]) },
      properties: { kind: "route", id: r.id, active: r.active ?? false },
    });
  }
  const main = lines.find((r) => r.active) ?? lines[0];
  const ends = [
    ["from", data.from, main?.points[0]],
    ["to", data.to, main?.points[main.points.length - 1]],
  ] as const;
  for (const [kind, end, onRoute] of ends) {
    if (!end) continue;
    const at = [end.location.lon, end.location.lat];
    if (onRoute) {
      features.push({ type: "Feature", geometry: { type: "LineString", coordinates: [at, [onRoute.lon, onRoute.lat]] }, properties: { kind: "link" } });
    }
    features.push({
      type: "Feature",
      geometry: { type: "Point", coordinates: at },
      properties: { kind, label: end.label ? `${kind === "from" ? "From" : "To"}: ${end.label}` : "" },
    });
  }
  return { type: "FeatureCollection", features };
}

const isKind = (kind: string): ExpressionSpecification => ["==", ["get", "kind"], kind];

/**
 * Routes and their From and To on a MapLibre map showing the Remaply style (from `loadStyle`):
 * the chosen route blue, alternatives grey, the ends labelled. Survives style changes.
 * `RemaplyMap` uses it; use it directly on your own MapLibre map.
 *
 * ```ts
 * const preview = new RoutePreview(map);
 * const routes = await route([from, to], { alternatives: 2 });
 * preview.set({
 *   routes: routes.map((r, i) => ({ id: `r${i}`, points: routePoints(r), active: i === 0 })),
 *   from: { location: from, label: "Your location" },
 *   to: { location: to, label: "CWM Hospital" },
 * });
 * preview.fit();
 * ```
 */
export class RoutePreview {
  private data: RoutePreviewData = EMPTY;
  private readonly onStyleLoad = () => this.add();

  constructor(private readonly map: MaplibreMap) {
    map.on("style.load", this.onStyleLoad);
    this.add();
  }

  /** Show these routes and ends (replacing what was shown). */
  set(data: RoutePreviewData): void {
    this.data = data;
    const source = this.map.getSource(SOURCE) as GeoJSONSource | undefined;
    if (source) {
      source.setData(routePreviewGeoJson(data));
      this.bringEndsToFront();
    } else {
      this.add();
    }
  }

  /** Remove the routes and ends from view. */
  clear(): void {
    this.set(EMPTY);
  }

  /** Fit the routes and ends on screen. [padding] in pixels, a number or per side. */
  fit(padding: number | { top: number; bottom: number; left: number; right: number } = 64, maxZoom = 16): void {
    const ends = [this.data.from, this.data.to].filter((e): e is RouteEnd => !!e).map((e) => e.location);
    const box = boundsOf([...this.data.routes.map((r) => r.points), ends].filter((l) => l.length > 0));
    if (!box) return;
    const [west, south, east, north] = box;
    this.map.fitBounds([[west, south], [east, north]] as LngLatBoundsLike, { padding, maxZoom, duration: 800 });
  }

  /** Remove the layers and stop following style changes. */
  remove(): void {
    this.map.off("style.load", this.onStyleLoad);
    for (const id of Object.values(ROUTE_PREVIEW_LAYERS).reverse()) if (this.map.getLayer(id)) this.map.removeLayer(id);
    if (this.map.getSource(SOURCE)) this.map.removeSource(SOURCE);
  }

  private add(): void {
    const map = this.map;
    if (map.getSource(SOURCE)) return;
    // Not isStyleLoaded(): it is also false while tiles load (just after the map moved), which is
    // no reason to wait, and nothing would call this again. Only a style still loading refuses the
    // source, and then style.load brings us back, as in StepPreview.
    try {
      map.addSource(SOURCE, { type: "geojson", data: routePreviewGeoJson(this.data) });
    } catch {
      return;
    }
    const style = map.getStyle();
    const font = firstFont(style);
    // Routes under the first label layer, so road names stay readable over them.
    const firstSymbol = style.layers?.find((l) => l.type === "symbol")?.id;
    const active: ExpressionSpecification = ["get", "active"];
    const lineLayout: LineLayerSpecification["layout"] = { "line-cap": "round", "line-join": "round", "line-sort-key": ["case", active, 1, 0] };
    map.addLayer(
      {
        id: ROUTE_PREVIEW_LAYERS.casing,
        type: "line",
        source: SOURCE,
        filter: isKind("route"),
        layout: lineLayout,
        paint: {
          "line-color": ["case", active, ROUTE_COLORS.casing, ROUTE_COLORS.alternativeCasing],
          "line-width": ["interpolate", ["linear"], ["zoom"], 8, 5, 12, 8, 16, 14],
        },
      },
      firstSymbol,
    );
    map.addLayer(
      {
        id: ROUTE_PREVIEW_LAYERS.line,
        type: "line",
        source: SOURCE,
        filter: isKind("route"),
        layout: lineLayout,
        paint: {
          "line-color": ["case", active, ROUTE_COLORS.line, ROUTE_COLORS.alternativeLine],
          "line-width": ["interpolate", ["linear"], ["zoom"], 8, 3, 12, 5.5, 16, 10],
        },
      },
      firstSymbol,
    );
    map.addLayer({
      id: ROUTE_PREVIEW_LAYERS.links,
      type: "line",
      source: SOURCE,
      filter: isKind("link"),
      layout: { "line-cap": "round" },
      paint: { "line-color": ROUTE_COLORS.casing, "line-width": 3, "line-dasharray": [0.1, 2], "line-opacity": 0.8 },
    });
    const isTo = isKind("to");
    map.addLayer({
      id: ROUTE_PREVIEW_LAYERS.ends,
      type: "circle",
      source: SOURCE,
      filter: ["any", isKind("from"), isTo],
      paint: {
        "circle-radius": ["case", isTo, 8, 7],
        "circle-color": ["case", isTo, ROUTE_COLORS.to, "#FFFFFF"],
        "circle-stroke-width": 3,
        "circle-stroke-color": ["case", isTo, "#FFFFFF", ROUTE_COLORS.from],
      },
    });
    if (font) {
      map.addLayer({
        id: ROUTE_PREVIEW_LAYERS.labels,
        type: "symbol",
        source: SOURCE,
        filter: ["all", ["any", isKind("from"), isTo], ["!=", ["get", "label"], ""]],
        layout: {
          "text-field": ["get", "label"],
          "text-font": [font],
          "text-size": 13,
          "text-anchor": "bottom",
          "text-offset": [0, -1],
          "text-max-width": 14,
          "text-allow-overlap": true,
          "text-ignore-placement": true,
        },
        paint: {
          "text-color": ["case", isTo, "#B3261E", ROUTE_COLORS.casing],
          "text-halo-color": "#FFFFFF",
          "text-halo-width": 2,
        },
      });
    }
  }

  /** Keep the ends above layers added after the preview (an app's own pins), so they're never hidden. */
  bringEndsToFront(): void {
    for (const id of [ROUTE_PREVIEW_LAYERS.links, ROUTE_PREVIEW_LAYERS.ends, ROUTE_PREVIEW_LAYERS.labels]) {
      if (this.map.getLayer(id)) this.map.moveLayer(id);
    }
  }
}

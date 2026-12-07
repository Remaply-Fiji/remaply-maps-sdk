// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import { GeolocateControl, Map as MaplibreMapClass, NavigationControl, ScaleControl } from "maplibre-gl";
import type {
  FilterSpecification,
  GeoJSONSource,
  LngLatBoundsLike,
  Map as MaplibreMap,
  MapGeoJSONFeature,
  MapMouseEvent,
  MapOptions,
  RequestParameters,
  ResourceType,
  StyleSpecification,
} from "maplibre-gl";
import { setAreaOutline } from "./areas.js";
import { isApiUrl, withKeyParam } from "./client.js";
import { currentSettings, isConfigured } from "./config.js";
import { RemaplyApiError, apiKeyErrorMessage, isCancelled } from "./errors.js";
import { boundsOf, type Bounds, type LatLon, unwrapLongitudes } from "./geo.js";
import { isSecretKey } from "./security.js";
import { MapStyleError, firstFont, loadStyle } from "./style.js";
import { RoutePreview, type MapRoute, type RouteEnd } from "./routePreview.js";
import { StepPreview, type StepPreviewOptions } from "./stepPreview.js";
import type { Route } from "./directions.js";

/** Where the map opens before anything else is known: Suva, Fiji, at the zoom buildings show from. */
export const DEFAULT_CENTER: LatLon = { lat: -18.1416, lon: 178.4419 };
export const DEFAULT_ZOOM = 15;

/** A place on the map. */
export interface MapMarker {
  id: string;
  location: LatLon;
  /** Shown under the pin. */
  label?: string;
  /** Drawn in red, in front: the selected place, the destination. */
  active?: boolean;
  /** `pin` (default); `origin`, a ring for the start of a route; `stop`, a small ring for a stop. */
  variant?: "pin" | "origin" | "stop";
}

export type { MapRoute, RouteEnd } from "./routePreview.js";

export interface RemaplyMapOptions {
  /** The element (or its id) the map fills. Give it a size. */
  container: HTMLElement | string;
  /** Default Suva, Fiji. */
  center?: LatLon;
  /** Default 15. */
  zoom?: number;
  bearing?: number;
  pitch?: number;
  /** A button that shows the user's position (asks for location permission when pressed). Default false. */
  showUserLocation?: boolean;
  /** Zoom buttons. Default true. */
  showZoomControls?: boolean;
  markers?: readonly MapMarker[];
  routes?: readonly MapRoute[];
  /** The id of an area to outline; see `setAreaOutline()`. */
  areaOutlineId?: string | null;
  /** A marker was clicked. */
  onMarkerClick?: (marker: MapMarker) => void;
  /** The map was clicked somewhere other than a marker. */
  onMapClick?: (location: LatLon) => void;
  /**
   * The map style could not load. The map shows `message` itself; use this to report or retry.
   * Not called for a cancelled load.
   */
  onError?: (message: string, error: unknown) => void;
  /**
   * More MapLibre options (`maxZoom`, `hash`, `cooperativeGestures`...). The style, the container and
   * the attribution are the SDK's: the data licences require the attribution to stay visible.
   */
  mapOptions?: Omit<Partial<MapOptions>, "container" | "style" | "attributionControl" | "center" | "zoom">;
  /** How `previewSteps()` steps through a route: its panel, camera and `onChange`. */
  stepPreview?: StepPreviewOptions;
}

const MARKER_SOURCE = "remaply-sdk-markers";
const MARKER_RINGS = "remaply-sdk-marker-rings";
const MARKER_PINS = "remaply-sdk-marker-pins";
const PIN_IMAGE = "remaply-sdk-pin";
const PIN_ACTIVE_IMAGE = "remaply-sdk-pin-active";

/** The apps' colours (android/.../compose/internal/Common.kt and MapImages.kt). */
const COLORS = {
  pin: "#1A73E8",
  pinActive: "#D93025",
  originRing: "#1F1F1F",
  stopRing: "#5F6670",
};

/** Shown when MapLibre cannot start its worker (see "Bundlers" in the README). */
export const WORKER_ERROR_MESSAGE =
  "The map could not start: MapLibre's worker file did not load. Call setWorkerUrl() from maplibre-gl " +
  "with the URL of maplibre-gl/dist/maplibre-gl-worker.mjs (see Bundlers in the @remaply/maps README).";

/** An empty style, shown while the Remaply style loads, so MapLibre can start at once. */
const LOADING_STYLE: StyleSpecification = {
  version: 8,
  sources: {},
  layers: [{ id: "background", type: "background", paint: { "background-color": "#f2f3f0" } }],
};

/**
 * A MapLibre `transformRequest` that adds the API key to the map's requests for the Remaply API's
 * origin (tiles, sprite, fonts), and only those. Use it when you create your own MapLibre map with
 * {@link loadStyle}; `RemaplyMap` already does.
 */
export function transformRequest(url: string, _resourceType?: ResourceType): RequestParameters {
  // MapLibre's default credentials ("same-origin") already keep cookies away from the API's origin.
  return isApiUrl(url) ? { url: withKeyParam(url) } : { url };
}

/** Copy for a map style that cannot load. */
export function mapErrorMessage(error: unknown): string {
  if (isSecretKey(currentSettings().apiKey)) {
    return "A secret Remaply API key (rmp_sk_) cannot be used on a website. Use a publishable rmp_pk_ key.";
  }
  if (!isConfigured()) return "The Remaply API key is missing. Call configure({ apiKey }) first.";
  if (error instanceof MapStyleError) return `Could not load the map style: ${error.message}`;
  if (error instanceof RemaplyApiError) {
    switch (error.code) {
      case "scope_not_allowed":
        return "The API key needs the styles and tiles scopes. Add them in Remaply Console.";
      case "style_not_found":
        return "There is no default map style in this environment. Activate one in Remaply Console, or set mapStyleUrl.";
      case "tileset_not_found":
        return `Tileset "${currentSettings().tileset}" does not exist in the API.`;
      default:
        return apiKeyErrorMessage(error) ?? "Could not load the map. Please try again.";
    }
  }
  return "Could not load the map. Please try again.";
}

/**
 * The Remaply map: the Remaply style and tiles on MapLibre GL JS, with markers and routes.
 *
 * ```ts
 * configure({ apiKey: "rmp_pk_..." });
 * const map = new RemaplyMap({ container: "map", showUserLocation: true });
 * map.setMarkers([{ id: "cwm", location: { lat: -18.1351, lon: 178.4351 }, label: "CWM Hospital" }]);
 * ```
 *
 * `map.maplibre` is the MapLibre map underneath, for anything the SDK does not cover. Call
 * `remove()` when the map goes away.
 */
export class RemaplyMap {
  /** The MapLibre map. Layers you add to it are gone after `reloadStyle()`: add them again on `style.load`. */
  readonly maplibre: MaplibreMap;
  /** Resolves once the Remaply style has loaded; rejects if it cannot load. */
  readonly ready: Promise<void>;

  private markers: readonly MapMarker[];
  private routes: readonly MapRoute[];
  private areaOutlineId: string | null;
  private readonly options: RemaplyMapOptions;
  private readonly container: HTMLElement;
  private errorBox: HTMLElement | null = null;
  private loadController: AbortController | null = null;
  private labelFont: string | null = null;
  private resolveReady!: () => void;
  private rejectReady!: (error: unknown) => void;
  private removed = false;
  private readonly preview: RoutePreview;
  private ends: { from: RouteEnd | null; to: RouteEnd | null } = { from: null, to: null };
  /**
   * Stepping through a route's turns, as the apps' route planner Preview: `next()`, `back()`,
   * `goTo()`, `exit()`, `state`. Start it with `previewSteps(route)`.
   */
  readonly stepPreview: StepPreview;

  constructor(options: RemaplyMapOptions) {
    this.options = options;
    this.markers = options.markers ?? [];
    this.routes = options.routes ?? [];
    this.areaOutlineId = options.areaOutlineId ?? null;
    const center = options.center ?? DEFAULT_CENTER;
    this.maplibre = new MaplibreMapClass({
      ...options.mapOptions,
      container: options.container,
      style: LOADING_STYLE,
      center: [center.lon, center.lat],
      zoom: options.zoom ?? DEFAULT_ZOOM,
      bearing: options.bearing ?? 0,
      pitch: options.pitch ?? 0,
      // The data licences (ODbL, CC BY) require the attribution: always shown.
      attributionControl: { compact: true },
      transformRequest: (url: string, type?: ResourceType) => {
        const mine = transformRequest(url, type);
        return options.mapOptions?.transformRequest?.(mine.url, type) ?? mine;
      },
    });
    this.container = this.maplibre.getContainer();
    if (options.showZoomControls ?? true) {
      this.maplibre.addControl(new NavigationControl({ showCompass: false }), "bottom-right");
    }
    if (options.showUserLocation) {
      this.maplibre.addControl(
        new GeolocateControl({ positionOptions: { enableHighAccuracy: true }, trackUserLocation: true }),
        "bottom-right",
      );
    }
    this.maplibre.addControl(new ScaleControl({ unit: "metric" }), "bottom-left");

    // MapLibre 6 loads its worker from a file next to its own; a bundler that does not copy that
    // file leaves the map without tiles and no visible error. Say what to do instead.
    this.maplibre.on("error", (e) => {
      const text = String((e.error as Error | undefined)?.message ?? e.error ?? "");
      if (!/worker failed to load|failed to fetch worker script/i.test(text)) return;
      const message = WORKER_ERROR_MESSAGE;
      this.showError(message);
      this.options.onError?.(message, e.error);
    });

    // Custom layers go with every style change: add them again each time a style loads. The
    // routes first (under the labels), then the markers, with the route's ends kept on top.
    this.preview = new RoutePreview(this.maplibre);
    this.preview.set({ routes: this.routes });
    this.stepPreview = new StepPreview(this.maplibre, options.stepPreview);
    this.maplibre.on("style.load", () => this.addOverlays());
    this.maplibre.on("click", (e) => this.handleClick(e));
    this.maplibre.on("mousemove", (e) => {
      const hit = this.markerAt(e.point);
      this.maplibre.getCanvas().style.cursor = hit ? "pointer" : "";
    });

    this.ready = new Promise<void>((resolve, reject) => {
      this.resolveReady = resolve;
      this.rejectReady = reject;
    });
    // Callers that never await `ready` should not see an unhandled rejection: errors also go to onError.
    this.ready.catch(() => undefined);
    void this.reloadStyle();
  }

  /** Load the style again, e.g. after a failure or after `configure()` changed the key or style. */
  async reloadStyle(): Promise<void> {
    this.loadController?.abort();
    const controller = new AbortController();
    this.loadController = controller;
    this.showError(null);
    try {
      const style = await loadStyle({ signal: controller.signal });
      if (controller.signal.aborted || this.removed) return;
      this.labelFont = firstFont(style);
      this.maplibre.once("style.load", () => this.resolveReady());
      this.maplibre.setStyle(style);
    } catch (error) {
      if (controller.signal.aborted || this.removed || isCancelled(error)) return;
      const message = mapErrorMessage(error);
      this.showError(message);
      this.rejectReady(error);
      this.options.onError?.(message, error);
    }
  }

  /** Replace the markers. */
  setMarkers(markers: readonly MapMarker[]): void {
    this.markers = markers;
    (this.maplibre.getSource(MARKER_SOURCE) as GeoJSONSource | undefined)?.setData(markersGeoJson(markers));
  }

  /**
   * Replace the routes: the active one blue, the others grey behind it. Draw a route from
   * `route()` with `{ id, points: routePoints(r), active }`.
   */
  setRoutes(routes: readonly MapRoute[]): void {
    this.routes = routes;
    this.preview.set({ routes, ...this.ends });
  }

  /**
   * Outline an area, such as a province or island the user picked (`isArea(place)`), by its `id`;
   * null removes the outline. An area known only by a point draws nothing. To fit it on screen:
   *
   * ```ts
   * map.setAreaOutline(place.id);
   * const outline = await areaOutline(place.id);
   * const bounds = outline && outlineBounds(outline);
   * if (bounds) map.fitBounds(bounds);
   * ```
   */
  setAreaOutline(areaId: string | null): void {
    this.areaOutlineId = areaId;
    setAreaOutline(this.maplibre, areaId);
  }

  /** The route's start and destination, labelled "From: …" and "To: …" (null removes one). */
  setRouteEnds(from: RouteEnd | null, to: RouteEnd | null): void {
    this.ends = { from, to };
    this.preview.set({ routes: this.routes, ...this.ends });
  }

  /**
   * Step through [route]'s turns (from `route()`), starting at step [at]: the camera goes to each
   * turn, tilted and facing the way you will travel, with a panel to go Back, Next or exit. A
   * preview only, not navigation. False for a route without steps. Draw the route itself with
   * `setRoutes()`.
   */
  previewSteps(route: Pick<Route, "geometry" | "legs">, at = 0): boolean {
    return this.stepPreview.start(route, at);
  }

  /** Fly to a point, at `zoom` or the current zoom. */
  flyTo(location: LatLon, zoom?: number): void {
    this.maplibre.flyTo({ center: [location.lon, location.lat], zoom: zoom ?? this.maplibre.getZoom(), duration: 800 });
  }

  /** Fit a box, or every route and marker when none is given, on screen. */
  fitBounds(bounds?: Bounds, padding = 64): void {
    const ends = [this.ends.from, this.ends.to].filter((e): e is RouteEnd => !!e).map((e) => e.location);
    const box =
      bounds ??
      boundsOf([...this.routes.map((r) => r.points), this.markers.map((m) => m.location), ends].filter((l) => l.length > 0));
    if (!box) return;
    const [west, south, east, north] = box;
    // A single point has no area: fly there instead.
    if (west === east && south === north) return this.flyTo({ lat: south, lon: west });
    this.maplibre.fitBounds([[west, south], [east, north]] as LngLatBoundsLike, { padding, duration: 800, maxZoom: 17 });
  }

  /** The map's centre. */
  getCenter(): LatLon {
    const c = this.maplibre.getCenter();
    return { lat: c.lat, lon: c.lng };
  }

  /** Remove the map and free its WebGL context. */
  remove(): void {
    this.removed = true;
    this.stepPreview.remove();
    this.loadController?.abort();
    this.errorBox?.remove();
    this.maplibre.remove();
  }

  private addOverlays(): void {
    const map = this.maplibre;
    if (map.getSource(MARKER_SOURCE)) return;
    if (this.areaOutlineId) setAreaOutline(map, this.areaOutlineId);
    ensurePinImages(map);
    map.addSource(MARKER_SOURCE, { type: "geojson", data: markersGeoJson(this.markers) });
    const isRing: FilterSpecification = ["in", ["get", "variant"], ["literal", ["origin", "stop"]]];
    map.addLayer({
      id: MARKER_RINGS,
      type: "circle",
      source: MARKER_SOURCE,
      filter: isRing,
      paint: {
        "circle-radius": ["case", ["==", ["get", "variant"], "origin"], 7, 5],
        "circle-color": "#FFFFFF",
        "circle-stroke-width": 3,
        "circle-stroke-color": ["case", ["==", ["get", "variant"], "origin"], COLORS.originRing, COLORS.stopRing],
      },
    });
    map.addLayer({
      id: MARKER_PINS,
      type: "symbol",
      source: MARKER_SOURCE,
      filter: ["!", isRing],
      layout: {
        "icon-image": ["case", ["get", "active"], PIN_ACTIVE_IMAGE, PIN_IMAGE],
        "icon-anchor": "bottom",
        "icon-allow-overlap": true,
        "symbol-sort-key": ["case", ["get", "active"], 0, 1],
        ...(this.labelFont
          ? {
              "text-field": ["get", "label"],
              "text-font": [this.labelFont],
              "text-size": 13,
              "text-anchor": "top",
              "text-offset": [0, 0.3],
              "text-optional": true,
            }
          : {}),
      },
      paint: { "text-color": "#202124", "text-halo-color": "#FFFFFF", "text-halo-width": 1.5 },
    });
    this.preview.bringEndsToFront();
  }

  private markerAt(point: { x: number; y: number }): MapMarker | null {
    const map = this.maplibre;
    const layers = [MARKER_PINS, MARKER_RINGS].filter((id) => map.getLayer(id));
    if (layers.length === 0) return null;
    const hit: MapGeoJSONFeature | undefined = map.queryRenderedFeatures([point.x, point.y], { layers })[0];
    const id = hit?.properties?.id;
    return id === undefined ? null : (this.markers.find((m) => m.id === String(id)) ?? null);
  }

  private handleClick(e: MapMouseEvent): void {
    const marker = this.markerAt(e.point);
    if (marker) this.options.onMarkerClick?.(marker);
    else this.options.onMapClick?.({ lat: e.lngLat.lat, lon: e.lngLat.lng });
  }

  private showError(message: string | null): void {
    if (message === null) {
      this.errorBox?.remove();
      this.errorBox = null;
      return;
    }
    if (!this.errorBox) {
      const box = document.createElement("div");
      box.setAttribute("role", "alert");
      box.className = "remaply-map-error";
      box.style.cssText =
        "position:absolute;left:50%;top:50%;transform:translate(-50%,-50%);max-width:min(360px,calc(100% - 32px));" +
        "padding:12px 16px;border-radius:8px;background:#fff;color:#202124;font:14px/1.4 system-ui,sans-serif;" +
        "box-shadow:0 1px 4px rgba(0,0,0,.3);text-align:center;z-index:2;";
      this.container.appendChild(box);
      this.errorBox = box;
    }
    this.errorBox.textContent = message;
  }
}

/** Exported for tests. */
export function markersGeoJson(markers: readonly MapMarker[]): GeoJSON.FeatureCollection<GeoJSON.Point> {
  return {
    type: "FeatureCollection",
    features: markers.map((m) => ({
      type: "Feature",
      geometry: { type: "Point", coordinates: [m.location.lon, m.location.lat] },
      properties: { id: m.id, label: m.label ?? "", active: m.active ?? false, variant: m.variant ?? "pin" },
    })),
  };
}

/** Exported for tests. Longitudes unwrapped, so a route across the antimeridian is not drawn round the world. */
export function routesGeoJson(routes: readonly MapRoute[]): GeoJSON.FeatureCollection<GeoJSON.LineString> {
  return {
    type: "FeatureCollection",
    features: routes
      .filter((r) => r.points.length >= 2)
      .map((r) => ({
        type: "Feature",
        geometry: { type: "LineString", coordinates: unwrapLongitudes(r.points).map((p) => [p.lon, p.lat]) },
        properties: { id: r.id, active: r.active ?? false },
      })),
  };
}

/** The pin images: a circle with a point at the bottom, the anchor, as the apps draw them. */
function ensurePinImages(map: MaplibreMap): void {
  const ratio = Math.max(1, Math.min(3, Math.round(globalThis.devicePixelRatio || 1)));
  for (const [id, color] of [[PIN_IMAGE, COLORS.pin], [PIN_ACTIVE_IMAGE, COLORS.pinActive]] as const) {
    if (map.hasImage(id)) continue;
    const image = drawPin(color, ratio);
    if (image) map.addImage(id, image, { pixelRatio: ratio });
  }
}

function drawPin(color: string, ratio: number): ImageData | null {
  const w = 28, h = 38;
  const canvas = document.createElement("canvas");
  canvas.width = w * ratio;
  canvas.height = h * ratio;
  const ctx = canvas.getContext("2d");
  if (!ctx) return null;
  ctx.scale(ratio, ratio);
  const r = 12, cx = w / 2, cy = r + 2;
  ctx.beginPath();
  ctx.moveTo(cx, h - 1);
  ctx.bezierCurveTo(cx - 4, h - 10, cx - r, cy + 8, cx - r, cy);
  ctx.arc(cx, cy, r, Math.PI, 0);
  ctx.bezierCurveTo(cx + r, cy + 8, cx + 4, h - 10, cx, h - 1);
  ctx.closePath();
  ctx.shadowColor = "rgba(0,0,0,0.3)";
  ctx.shadowBlur = 2;
  ctx.shadowOffsetY = 1;
  ctx.fillStyle = color;
  ctx.fill();
  ctx.shadowColor = "transparent";
  ctx.lineWidth = 2;
  ctx.strokeStyle = "#FFFFFF";
  ctx.stroke();
  ctx.beginPath();
  ctx.arc(cx, cy, 4.5, 0, Math.PI * 2);
  ctx.fillStyle = "#FFFFFF";
  ctx.fill();
  return ctx.getImageData(0, 0, canvas.width, canvas.height);
}

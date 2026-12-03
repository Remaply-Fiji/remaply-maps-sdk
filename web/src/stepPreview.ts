// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import type { GeoJSONSource, LngLatBoundsLike, Map as MaplibreMap, PaddingOptions } from "maplibre-gl";
import { formatDistance, maneuverOf, routePoints, type Maneuver, type Route, type RouteStep } from "./directions.js";
import { boundsOf, distanceM, type LatLon, unwrapLongitudes } from "./geo.js";
import { setNavigationMode } from "./navigation.js";
import { ROUTE_COLORS, ROUTE_PREVIEW_LAYERS } from "./routePreview.js";
import { StepPreviewPanel, type StepPreviewTheme } from "./stepPreviewPanel.js";

/** Close-in zoom on a turn, as in the Android and iOS route planner Preview. */
export const STEP_PREVIEW_ZOOM = 16.5;
/** Camera tilt on a turn, in degrees, as in the apps. A crossing is shown flat. */
export const STEP_PREVIEW_PITCH = 45;
/** How far along the route the direction of travel is read, in metres. */
const BEARING_LOOKAHEAD_M = 25;

/** One turn of a route, ready to show while stepping through it. */
export interface PreviewStep {
  /** The step as `route()` returned it. */
  step: RouteStep;
  /** The kind of turn, for its icon. */
  maneuver: Maneuver;
  /** "Turn right onto Milverton Road". */
  instruction: string;
  /** How far the step runs ("400 m", shown as "for 400 m"); null when it has no length, such as the arrival. */
  distance: string | null;
  /** Where the turn is. */
  location: LatLon;
  /** The direction of travel out of the turn (into it, for an arrival), degrees clockwise from north. Null when unknown. */
  bearing: number | null;
  /**
   * For a crossing (a ferry): its two ends, framed together instead of a close-in view, because a
   * 10 km and a 100 km crossing need very different zooms. Empty for a turn.
   */
  frame: LatLon[];
}

/** Initial great-circle bearing from [a] to [b], degrees clockwise from north, 0–360. */
export function bearingBetween(a: LatLon, b: LatLon): number {
  const rad = Math.PI / 180;
  const φ1 = a.lat * rad;
  const φ2 = b.lat * rad;
  const Δλ = (b.lon - a.lon) * rad;
  const y = Math.sin(Δλ) * Math.cos(φ2);
  const x = Math.cos(φ1) * Math.sin(φ2) - Math.sin(φ1) * Math.cos(φ2) * Math.cos(Δλ);
  return ((Math.atan2(y, x) / rad) % 360 + 360) % 360;
}

/** Index of the point of [line] nearest [location], looking from [from] on (the first of equals). */
function nearestIndex(line: readonly LatLon[], location: LatLon, from: number): number {
  let best = from;
  let bestDistance = Infinity;
  for (let i = from; i < line.length; i++) {
    const d = distanceM(line[i]!, location);
    if (d < bestDistance) {
      best = i;
      bestDistance = d;
    }
  }
  return best;
}

/**
 * The direction of travel at point [index] of [line]: towards the point about 25 m further on, or,
 * at the end of the line, from the point about 25 m before. Null for a line of one point.
 */
export function bearingAlong(line: readonly LatLon[], index: number): number | null {
  if (line.length < 2) return null;
  const at = line[Math.min(Math.max(index, 0), line.length - 1)]!;
  if (index < line.length - 1) {
    let travelled = 0;
    let i = index;
    while (i < line.length - 1 && travelled < BEARING_LOOKAHEAD_M) {
      travelled += distanceM(line[i]!, line[i + 1]!);
      i++;
    }
    const ahead = line[i]!;
    if (ahead.lat !== at.lat || ahead.lon !== at.lon) return bearingBetween(at, ahead);
  }
  let travelled = 0;
  let i = Math.min(index, line.length - 1);
  while (i > 0 && travelled < BEARING_LOOKAHEAD_M) {
    travelled += distanceM(line[i - 1]!, line[i]!);
    i--;
  }
  const behind = line[i]!;
  return behind.lat === at.lat && behind.lon === at.lon ? null : bearingBetween(behind, at);
}

/**
 * The steps of [route] to step through, in order: each with its instruction, icon, length,
 * where it is and the direction of travel there. On a route with stops, a leg's departure
 * from a stop is left out: the arrival at that stop already shows it.
 */
export function previewSteps(route: Pick<Route, "geometry" | "legs">): PreviewStep[] {
  const line = unwrapLongitudes(routePoints(route));
  const raw = route.legs.flatMap((leg, legIndex) =>
    leg.steps.filter((s, i) => !(legIndex > 0 && i === 0 && maneuverOf(s.type) === "depart")),
  );
  let cursor = 0;
  return raw.map((step, i) => {
    const maneuver = maneuverOf(step.type);
    const index = line.length > 0 ? nearestIndex(line, step.location, cursor) : 0;
    cursor = index;
    const next = raw[i + 1];
    const crossing = maneuver === "ferry" && step.type !== "ferry_exit" && next != null;
    return {
      step,
      maneuver,
      instruction: step.instruction,
      distance: step.distance_m >= 1 ? formatDistance(step.distance_m) : null,
      location: step.location,
      bearing: bearingAlong(line, index),
      frame: crossing ? [step.location, next.location] : [],
    };
  });
}

/** Where the stepper is. */
export interface StepPreviewState {
  /** The step shown, from 0. */
  index: number;
  /** How many steps there are. */
  count: number;
  step: PreviewStep;
  isFirst: boolean;
  isLast: boolean;
}

export interface StepPreviewOptions {
  /** Close-in zoom on a turn. Default 16.5. */
  zoom?: number;
  /** Camera tilt on a turn, degrees. Default 45. */
  pitch?: number;
  /**
   * Space kept clear of the camera's target, in pixels: the turn is centred in what is left.
   * Default: room for the built-in panel at the bottom when it is shown.
   */
  padding?: number | Partial<PaddingOptions>;
  /** Show the built-in panel (PREVIEW, the turn, `n / total`, Back, Next, Exit preview) on the map. Default true. */
  panel?: boolean;
  /** Panel colours: `auto` follows the system's light or dark setting. Default `auto`. */
  theme?: StepPreviewTheme;
  /** Left and Right arrow keys go back and forward, Escape exits. Default true. */
  keyboard?: boolean;
  /**
   * Buildings in 3D, raised to their height, while previewing, as the apps under a tilted camera
   * (the style's navigation mode, see `setNavigationMode`). Back to flat on exit. Needs the map to
   * show the Remaply style from `loadStyle`; on another style the buildings stay as they are.
   * Default true.
   */
  buildings3D?: boolean;
  /** Called on every step shown, and with null when the preview ends. */
  onChange?: (state: StepPreviewState | null) => void;
}

const SOURCE = "remaply-sdk-step-preview";
/** The layer marking the turn being shown. */
export const STEP_PREVIEW_LAYER = "remaply-sdk-step-preview-turn";

const NO_STEP: GeoJSON.FeatureCollection = { type: "FeatureCollection", features: [] };

/**
 * Step through a route's turns before setting off, as the apps' route planner Preview does: each
 * Next or Back moves the camera to that turn, tilted and facing the way you will travel, with the
 * buildings in 3D, marks the turn on the route, and shows it in a panel. This is a preview only: it does not follow your
 * location, speak, or re-route.
 *
 * ```ts
 * const steps = new StepPreview(map.maplibre); // or any MapLibre map
 * const [best] = await route([from, to]);
 * steps.start(best);       // the first step; Next, Back and Exit preview in the panel
 * steps.next();            // or drive it yourself
 * steps.exit();            // back to where the camera was
 * ```
 *
 * Use `panel: false` to draw your own panel from `onChange`.
 */
export class StepPreview {
  private steps: PreviewStep[] = [];
  private index = 0;
  private saved: { center: [number, number]; zoom: number; bearing: number; pitch: number } | null = null;
  private panel: StepPreviewPanel | null = null;
  private listening = false;
  /** Navigation mode (3D buildings) was turned on by this preview, so exit turns it off. */
  private buildingsRaised = false;
  private readonly options: StepPreviewOptions;
  private readonly onStyleLoad = () => {
    this.addLayer();
    // A new style starts with its navigation layers hidden: raise the buildings again.
    if (this.buildingsRaised) setNavigationMode(this.map, true);
  };
  private readonly onKey = (e: KeyboardEvent) => this.handleKey(e);

  constructor(
    private readonly map: MaplibreMap,
    options: StepPreviewOptions = {},
  ) {
    this.options = options;
    map.on("style.load", this.onStyleLoad);
    this.addLayer();
  }

  /** Whether a route is being stepped through. */
  get active(): boolean {
    return this.saved !== null;
  }

  /** The step shown and where it is in the route; null when not previewing. */
  get state(): StepPreviewState | null {
    const step = this.steps[this.index];
    if (!this.active || !step) return null;
    return { index: this.index, count: this.steps.length, step, isFirst: this.index === 0, isLast: this.index === this.steps.length - 1 };
  }

  /**
   * Start stepping through [route] (from `route()`) at step [at], default the first. Returns false,
   * and does nothing, for a route without steps. Starting again replaces the route but keeps the
   * camera to go back to on exit.
   */
  start(route: Pick<Route, "geometry" | "legs">, at = 0): boolean {
    const steps = previewSteps(route);
    if (steps.length === 0) return false;
    if (!this.saved) {
      const c = this.map.getCenter();
      this.saved = { center: [c.lng, c.lat], zoom: this.map.getZoom(), bearing: this.map.getBearing(), pitch: this.map.getPitch() };
      if (this.options.buildings3D ?? true) this.buildingsRaised = setNavigationMode(this.map, true);
      if ((this.options.keyboard ?? true) && typeof document !== "undefined") {
        document.addEventListener("keydown", this.onKey);
        this.listening = true;
      }
    }
    this.steps = steps;
    if ((this.options.panel ?? true) && !this.panel) {
      this.panel = new StepPreviewPanel(this.map.getContainer(), {
        theme: this.options.theme ?? "auto",
        onBack: () => this.back(),
        onNext: () => this.next(),
        onExit: () => this.exit(),
      });
    }
    this.goTo(at);
    return true;
  }

  /** Show step [index] (clamped to the route's steps). */
  goTo(index: number): void {
    if (!this.active) return;
    this.index = Math.min(Math.max(Math.trunc(index), 0), this.steps.length - 1);
    const state = this.state!;
    // The panel first: its height decides where the camera puts the turn.
    this.panel?.show(state);
    this.mark(state.step);
    this.moveCamera(state.step);
    this.options.onChange?.(state);
  }

  /** The next step; nothing on the last. */
  next(): void {
    if (this.active && this.index < this.steps.length - 1) this.goTo(this.index + 1);
  }

  /** The step before; nothing on the first. */
  back(): void {
    if (this.active && this.index > 0) this.goTo(this.index - 1);
  }

  /** Stop previewing: the panel and the turn's mark go, and the camera goes back to where it was. */
  exit(): void {
    const saved = this.saved;
    if (!saved) return;
    this.saved = null;
    this.steps = [];
    this.index = 0;
    if (this.listening) document.removeEventListener("keydown", this.onKey);
    this.listening = false;
    this.panel?.remove();
    this.panel = null;
    if (this.buildingsRaised) setNavigationMode(this.map, false);
    this.buildingsRaised = false;
    this.setData(NO_STEP);
    this.map.easeTo({ ...saved, padding: { top: 0, bottom: 0, left: 0, right: 0 }, duration: 800 });
    this.options.onChange?.(null);
  }

  /** Exit, remove the layer and stop following style changes. */
  remove(): void {
    if (this.active) this.exit();
    this.map.off("style.load", this.onStyleLoad);
    if (this.map.getLayer(STEP_PREVIEW_LAYER)) this.map.removeLayer(STEP_PREVIEW_LAYER);
    if (this.map.getSource(SOURCE)) this.map.removeSource(SOURCE);
  }

  private padding(): PaddingOptions {
    const p = this.options.padding;
    if (typeof p === "number") return { top: p, bottom: p, left: p, right: p };
    if (p) return { top: 0, bottom: 0, left: 0, right: 0, ...p };
    // Room for the built-in panel, so the turn is centred in the map above it.
    return this.panel ? { top: 40, bottom: this.panel.height() + 24, left: 24, right: 24 } : { top: 40, bottom: 40, left: 40, right: 40 };
  }

  private moveCamera(step: PreviewStep): void {
    const padding = this.padding();
    if (step.frame.length >= 2) {
      const box = boundsOf([step.frame]);
      if (box) {
        const [west, south, east, north] = box;
        // The zoom that fits both ends in the padded area; the centre is the box's, which the
        // padding then places in the middle of that area.
        const camera = this.map.cameraForBounds([[west, south], [east, north]] as LngLatBoundsLike, {
          padding,
          bearing: 0,
          maxZoom: 14,
        });
        if (camera?.zoom !== undefined) {
          // A crossing has no turn to line up with: flat and north up.
          this.map.flyTo({ center: [(west + east) / 2, (south + north) / 2], zoom: camera.zoom, bearing: 0, pitch: 0, padding, duration: 900 });
          return;
        }
      }
    }
    this.map.flyTo({
      center: [step.location.lon, step.location.lat],
      zoom: this.options.zoom ?? STEP_PREVIEW_ZOOM,
      bearing: step.bearing ?? this.map.getBearing(),
      pitch: this.options.pitch ?? STEP_PREVIEW_PITCH,
      padding,
      duration: 900,
      maxDuration: 2000,
    });
  }

  private mark(step: PreviewStep): void {
    this.setData({
      type: "FeatureCollection",
      features: [{ type: "Feature", geometry: { type: "Point", coordinates: [step.location.lon, step.location.lat] }, properties: {} }],
    });
  }

  private setData(data: GeoJSON.FeatureCollection): void {
    const source = this.map.getSource(SOURCE) as GeoJSONSource | undefined;
    // Not added yet (the map was still loading when the preview was made): add it now, with the data.
    if (!source) return this.addLayer();
    source.setData(data);
    if (this.map.getLayer(STEP_PREVIEW_LAYER)) this.map.moveLayer(STEP_PREVIEW_LAYER);
  }

  private addLayer(): void {
    const map = this.map;
    if (map.getSource(SOURCE)) return;
    const step = this.state?.step;
    // isStyleLoaded() is also false while tiles load, which is no reason to wait: only a style
    // still loading refuses the source, and then style.load brings us back.
    try {
      map.addSource(SOURCE, {
        type: "geojson",
        data: step
          ? { type: "FeatureCollection", features: [{ type: "Feature", geometry: { type: "Point", coordinates: [step.location.lon, step.location.lat] }, properties: {} }] }
          : NO_STEP,
      });
    } catch {
      return;
    }
    // Over the route line, under the route's From and To when they are drawn.
    const before = map.getLayer(ROUTE_PREVIEW_LAYERS.links) ? ROUTE_PREVIEW_LAYERS.links : undefined;
    map.addLayer(
      {
        id: STEP_PREVIEW_LAYER,
        type: "circle",
        source: SOURCE,
        paint: {
          "circle-radius": 9,
          "circle-color": "#FFFFFF",
          "circle-stroke-width": 4,
          "circle-stroke-color": ROUTE_COLORS.casing,
          "circle-pitch-alignment": "map",
        },
      },
      before,
    );
  }

  private handleKey(e: KeyboardEvent): void {
    if (e.defaultPrevented || e.altKey || e.ctrlKey || e.metaKey) return;
    const target = e.target as HTMLElement | null;
    if (target && (target.isContentEditable || /^(INPUT|TEXTAREA|SELECT)$/.test(target.tagName))) return;
    if (e.key === "ArrowRight") this.next();
    else if (e.key === "ArrowLeft") this.back();
    else if (e.key === "Escape") this.exit();
    else return;
    e.preventDefault();
  }
}

import { describe, expect, it } from "vitest";
import type { Route, RouteStep } from "../src/directions";
import { STEP_PREVIEW_LAYER, StepPreview, bearingAlong, bearingBetween, previewSteps, type StepPreviewState } from "../src/stepPreview";

const step = (type: string, lat: number, lon: number, distance_m = 100, instruction = type): RouteStep => ({
  type,
  instruction,
  distance_m,
  duration_s: 10,
  road_names: [],
  location: { lat, lon },
});

/** North along one street, then east: depart, turn right, arrive. */
const line: Array<[number, number]> = [
  [178.44, -18.14],
  [178.44, -18.1395],
  [178.44, -18.139],
  [178.4405, -18.139],
  [178.441, -18.139],
];
const simple: Pick<Route, "geometry" | "legs"> = {
  geometry: { type: "LineString", coordinates: line },
  legs: [
    {
      distance_m: 200,
      duration_s: 20,
      steps: [
        step("depart", -18.14, 178.44, 111, "Head north on Victoria Parade"),
        step("turn_right", -18.139, 178.44, 105, "Turn right onto Gordon Street"),
        step("arrive", -18.139, 178.441, 0, "You have arrived"),
      ],
    },
  ],
};

describe("bearingBetween", () => {
  it("is degrees clockwise from north", () => {
    expect(bearingBetween({ lat: 0, lon: 0 }, { lat: 1, lon: 0 })).toBeCloseTo(0);
    expect(bearingBetween({ lat: 0, lon: 0 }, { lat: 0, lon: 1 })).toBeCloseTo(90);
    expect(bearingBetween({ lat: 0, lon: 0 }, { lat: -1, lon: 0 })).toBeCloseTo(180);
    expect(bearingBetween({ lat: 0, lon: 0 }, { lat: 0, lon: -1 })).toBeCloseTo(270);
  });
});

describe("bearingAlong", () => {
  const points = line.map(([lon, lat]) => ({ lat, lon }));
  it("looks ahead along the line, and back at its end", () => {
    expect(bearingAlong(points, 0)).toBeCloseTo(0, 0);
    expect(bearingAlong(points, 2)).toBeCloseTo(90, 0);
    expect(bearingAlong(points, 4)).toBeCloseTo(90, 0);
  });
  it("is null without a line", () => {
    expect(bearingAlong([points[0]!], 0)).toBeNull();
  });
});

describe("previewSteps", () => {
  it("gives each step its icon, length and the direction of travel there", () => {
    const steps = previewSteps(simple);
    expect(steps.map((s) => s.maneuver)).toEqual(["depart", "right", "arrive"]);
    expect(steps.map((s) => s.distance)).toEqual(["111 m", "105 m", null]);
    expect(steps[0]!.bearing).toBeCloseTo(0, 0);
    expect(steps[1]!.bearing).toBeCloseTo(90, 0);
    expect(steps[2]!.bearing).toBeCloseTo(90, 0);
    expect(steps.every((s) => s.frame.length === 0)).toBe(true);
    expect(steps[1]!.instruction).toBe("Turn right onto Gordon Street");
  });

  it("leaves out a leg's departure from a stop, and frames a ferry crossing", () => {
    const steps = previewSteps({
      geometry: { type: "LineString", coordinates: [[178.44, -18.14], [178.44, -18.139], [178.6, -18.0], [178.61, -18.0]] },
      legs: [
        { distance_m: 1, duration_s: 1, steps: [step("depart", -18.14, 178.44), step("arrive", -18.139, 178.44, 0)] },
        {
          distance_m: 1,
          duration_s: 1,
          steps: [step("depart", -18.139, 178.44), step("ferry_enter", -18.139, 178.44, 20000), step("ferry_exit", -18.0, 178.6), step("arrive", -18.0, 178.61, 0)],
        },
      ],
    });
    expect(steps.map((s) => s.step.type)).toEqual(["depart", "arrive", "ferry_enter", "ferry_exit", "arrive"]);
    expect(steps[2]!.frame).toEqual([{ lat: -18.139, lon: 178.44 }, { lat: -18.0, lon: 178.6 }]);
    expect(steps[3]!.frame).toEqual([]);
  });

  it("is empty for a route without steps", () => {
    expect(previewSteps({ geometry: { type: "LineString", coordinates: line }, legs: [{ distance_m: 1, duration_s: 1, steps: [] }] })).toEqual([]);
  });
});

describe("StepPreview", () => {
  /** Enough of a MapLibre map to see where the camera goes. */
  function fakeMap() {
    const moves: Array<{ kind: string; options: Record<string, unknown> }> = [];
    const data: unknown[] = [];
    const layers: string[] = [];
    const sources = new Set<string>();
    /** Visibility set on the style's navigation layers (3D buildings), by layer id. */
    const visibility = new Map<string, string>();
    const handlers = new Map<string, () => void>();
    return {
      visibility,
      /** Fire a style change, as setStyle() does. */
      reloadStyle: () => handlers.get("style.load")?.(),
      moves,
      data,
      layers,
      on: (event: string, handler: () => void) => handlers.set(event, handler),
      off() {},
      isStyleLoaded: () => true,
      getContainer: () => ({}),
      getCenter: () => ({ lng: 178.4, lat: -18.1 }),
      getZoom: () => 12,
      getBearing: () => 0,
      getPitch: () => 0,
      getSource: (id: string) => (sources.has(id) ? { setData: (d: unknown) => data.push(d) } : undefined),
      getLayer: (id: string) => (layers.includes(id) ? {} : undefined),
      addSource: (id: string) => sources.add(id),
      addLayer: (layer: { id: string }) => layers.push(layer.id),
      moveLayer() {},
      removeLayer() {},
      removeSource() {},
      flyTo: (options: Record<string, unknown>) => moves.push({ kind: "fly", options }),
      easeTo: (options: Record<string, unknown>) => moves.push({ kind: "ease", options }),
      cameraForBounds: () => ({ zoom: 10 }),
      getStyle: () => ({ layers: [{ id: "buildings" }, { id: "buildings-app-navigation" }, { id: "road" }] }),
      setLayoutProperty: (id: string, _property: string, value: string) => visibility.set(id, value),
    };
  }

  it("steps through the turns and goes back to where the camera was on exit", () => {
    const map = fakeMap();
    const states: Array<StepPreviewState | null> = [];
    const preview = new StepPreview(map as never, { panel: false, keyboard: false, onChange: (s) => states.push(s) });
    expect(map.layers).toEqual([STEP_PREVIEW_LAYER]);

    expect(preview.start(simple)).toBe(true);
    expect(preview.active).toBe(true);
    expect(preview.state).toMatchObject({ index: 0, count: 3, isFirst: true, isLast: false });
    expect(map.moves[0]).toMatchObject({ kind: "fly", options: { center: [178.44, -18.14], zoom: 16.5, pitch: 45 } });

    preview.back(); // nothing before the first step
    expect(preview.state!.index).toBe(0);
    preview.next();
    expect(map.moves[1]!.options.center).toEqual([178.44, -18.139]);
    expect(map.moves[1]!.options.bearing as number).toBeCloseTo(90, 0);
    preview.next();
    expect(preview.state).toMatchObject({ index: 2, isLast: true });
    preview.next(); // nothing after the last
    expect(map.moves).toHaveLength(3);
    preview.goTo(-5);
    expect(preview.state!.index).toBe(0);

    preview.exit();
    expect(preview.active).toBe(false);
    expect(preview.state).toBeNull();
    expect(map.moves.at(-1)).toMatchObject({ kind: "ease", options: { center: [178.4, -18.1], zoom: 12, bearing: 0, pitch: 0 } });
    expect(states.map((s) => s?.index ?? null)).toEqual([0, 1, 2, 0, null]);
    // The turn's mark is cleared.
    expect(map.data.at(-1)).toEqual({ type: "FeatureCollection", features: [] });
  });

  it("frames a crossing flat and north up", () => {
    const map = fakeMap();
    const preview = new StepPreview(map as never, { panel: false, keyboard: false });
    preview.start({
      geometry: { type: "LineString", coordinates: [[178.44, -18.14], [178.6, -18.0]] },
      legs: [{ distance_m: 1, duration_s: 1, steps: [step("ferry_enter", -18.14, 178.44, 20000), step("ferry_exit", -18.0, 178.6)] }],
    });
    expect(map.moves[0]!.options).toMatchObject({ zoom: 10, bearing: 0, pitch: 0 });
    expect((map.moves[0]!.options.center as number[])[0]).toBeCloseTo(178.52);
  });

  it("does nothing for a route without steps", () => {
    const map = fakeMap();
    const preview = new StepPreview(map as never, { panel: false, keyboard: false });
    expect(preview.start({ geometry: { type: "LineString", coordinates: line }, legs: [] })).toBe(false);
    expect(preview.active).toBe(false);
    expect(map.moves).toEqual([]);
  });

  it("shows the buildings in 3D while previewing, also after a style change, and flat again on exit", () => {
    const map = fakeMap();
    const preview = new StepPreview(map as never, { panel: false, keyboard: false });
    preview.start(simple);
    expect(Object.fromEntries(map.visibility)).toEqual({ buildings: "none", "buildings-app-navigation": "visible" });
    map.visibility.clear();
    map.reloadStyle();
    expect(map.visibility.get("buildings-app-navigation")).toBe("visible");
    preview.exit();
    expect(Object.fromEntries(map.visibility)).toEqual({ buildings: "visible", "buildings-app-navigation": "none" });
    map.visibility.clear();
    map.reloadStyle(); // not previewing: left alone
    expect(map.visibility.size).toBe(0);
  });

  it("keeps the buildings flat with buildings3D off", () => {
    const map = fakeMap();
    const preview = new StepPreview(map as never, { panel: false, keyboard: false, buildings3D: false });
    preview.start(simple);
    preview.exit();
    expect(map.visibility.size).toBe(0);
  });
});

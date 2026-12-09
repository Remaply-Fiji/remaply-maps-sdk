import { describe, expect, it } from "vitest";
import { ROUTE_COLORS, ROUTE_PREVIEW_LAYERS, RoutePreview, routePreviewGeoJson } from "../src/routePreview";

const a = { lat: -18.1416, lon: 178.4419 };
const b = { lat: -18.1351, lon: 178.4351 };
const mid = { lat: -18.139, lon: 178.44 };

describe("routePreviewGeoJson", () => {
  it("draws the routes, the ends with their labels, and links from the ends to the route", () => {
    const fc = routePreviewGeoJson({
      routes: [
        { id: "best", points: [{ lat: -18.1415, lon: 178.4418 }, mid, { lat: -18.1352, lon: 178.4352 }], active: true },
        { id: "alt", points: [a, b] },
      ],
      from: { location: a, label: "Your location" },
      to: { location: b, label: "CWM Hospital" },
    });
    const kinds = fc.features.map((f) => f.properties!.kind);
    expect(kinds).toEqual(["route", "route", "link", "from", "link", "to"]);
    expect(fc.features[0]!.properties).toEqual({ kind: "route", id: "best", active: true });
    expect(fc.features[1]!.properties).toEqual({ kind: "route", id: "alt", active: false });
    expect(fc.features[3]!.properties!.label).toBe("From: Your location");
    expect(fc.features[5]!.properties!.label).toBe("To: CWM Hospital");
    // The links join each end to the active route's first and last points.
    expect((fc.features[2]!.geometry as GeoJSON.LineString).coordinates).toEqual([[a.lon, a.lat], [178.4418, -18.1415]]);
    expect((fc.features[4]!.geometry as GeoJSON.LineString).coordinates).toEqual([[b.lon, b.lat], [178.4352, -18.1352]]);
  });

  it("draws a route across the antimeridian the short way, skips single points, and works without ends", () => {
    const fc = routePreviewGeoJson({ routes: [{ id: "r", points: [{ lat: -16.8, lon: 179.9 }, { lat: -16.7, lon: -179.9 }] }, { id: "dot", points: [a] }] });
    expect(fc.features).toHaveLength(1);
    expect((fc.features[0]!.geometry as GeoJSON.LineString).coordinates[1]![0]).toBeCloseTo(180.1);
  });

  it("shows an end without a route, with no link", () => {
    const fc = routePreviewGeoJson({ routes: [], to: { location: b } });
    expect(fc.features.map((f) => f.properties)).toEqual([{ kind: "to", label: "" }]);
  });
});

describe("RoutePreview", () => {
  /** Enough of a MapLibre map to see what the preview adds. */
  function fakeMap() {
    const layers: Array<{ id: string; before?: string }> = [];
    const sources = new Map<string, { data: unknown; setData(d: unknown): void }>();
    return {
      layers,
      sources,
      /** False as MapLibre says while tiles load; the preview must not wait for it. */
      isStyleLoaded: () => false,
      /** True while the style itself is still loading: MapLibre then refuses new sources. */
      styleLoading: false,
      onStyleLoad: undefined as undefined | (() => void),
      on(event: string, f: () => void) {
        if (event === "style.load") this.onStyleLoad = f;
      },
      off() {},
      getStyle: () => ({ layers: [{ id: "road", type: "line" }, { id: "road-labels", type: "symbol", layout: { "text-font": ["Noto Sans Regular"] } }] }),
      getSource: (id: string) => sources.get(id),
      addSource(id: string, s: { data: unknown }) {
        if (this.styleLoading) throw new Error("Style is not done loading.");
        sources.set(id, { data: s.data, setData(d) { this.data = d; } });
      },
      addLayer(l: { id: string; paint?: Record<string, unknown> }, before?: string) {
        layers.push({ id: l.id, before, ...(l.paint ? { paint: l.paint } : {}) } as never);
      },
      getLayer: (id: string) => layers.find((l) => l.id === id),
      moveLayer() {},
      removeLayer(id: string) {
        layers.splice(layers.findIndex((l) => l.id === id), 1);
      },
      removeSource(id: string) {
        sources.delete(id);
      },
    };
  }

  it("puts the routes under the labels in blue and the ends on top", () => {
    const map = fakeMap();
    const preview = new RoutePreview(map as never);
    expect(map.layers.map((l) => [l.id, l.before])).toEqual([
      [ROUTE_PREVIEW_LAYERS.casing, "road-labels"],
      [ROUTE_PREVIEW_LAYERS.line, "road-labels"],
      [ROUTE_PREVIEW_LAYERS.links, undefined],
      [ROUTE_PREVIEW_LAYERS.ends, undefined],
      [ROUTE_PREVIEW_LAYERS.labels, undefined],
    ]);
    const line = map.layers[1] as unknown as { paint: Record<string, unknown> };
    expect(line.paint["line-color"]).toEqual(["case", ["get", "active"], ROUTE_COLORS.line, ROUTE_COLORS.alternativeLine]);
    expect(ROUTE_COLORS.line).toBe("#1A73E8");

    preview.set({ routes: [{ id: "r", points: [a, b], active: true }] });
    const data = map.sources.values().next().value!.data as GeoJSON.FeatureCollection;
    expect(data.features).toHaveLength(1);

    preview.remove();
    expect(map.layers).toHaveLength(0);
    expect(map.sources.size).toBe(0);
  });

  it("draws the routes while tiles load, and after the style loads when made before it", () => {
    // Tiles loading (isStyleLoaded() false): the routes still go on at once.
    const loading = fakeMap();
    new RoutePreview(loading as never).set({ routes: [{ id: "r", points: [a, b], active: true }] });
    expect(loading.layers.map((l) => l.id)).toContain(ROUTE_PREVIEW_LAYERS.line);

    // Style still loading: nothing yet, then everything once it has loaded, with the latest routes.
    const early = fakeMap();
    early.styleLoading = true;
    const preview = new RoutePreview(early as never);
    preview.set({ routes: [{ id: "r", points: [a, b], active: true }] });
    expect(early.layers).toHaveLength(0);
    early.styleLoading = false;
    early.onStyleLoad?.();
    expect(early.layers.map((l) => l.id)).toContain(ROUTE_PREVIEW_LAYERS.line);
    const data = early.sources.values().next().value!.data as GeoJSON.FeatureCollection;
    expect(data.features).toHaveLength(1);
  });
});

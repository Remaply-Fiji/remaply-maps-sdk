import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { vi } from "vitest";
import { configure, resetForTests } from "../src/config";
import { FALLBACK_GLYPHS, MapStyleError, firstFont, loadStyle, prepareStyle, type TileJson } from "../src/style";
import { json, mockFetch } from "./helpers";

// The same fixtures as MapStyleTest in core/src/commonTest.
const tileJson: TileJson = {
  tiles: ["https://other.host/v1/tiles/remaply/{z}/{x}/{y}.mvt?v=remaply_1"],
  minzoom: 0,
  maxzoom: 15,
  bounds: [-180, -85, 180, 85],
  attribution: "© Remaply",
};
const zooms = { tileset: "remaply", buildingMinZoom: 15, addressNumberMinZoom: 15 };

beforeEach(() => {
  resetForTests();
  configure({ apiKey: "rmp_pk_test", apiBaseUrl: "https://api.example.com" });
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("prepareStyle", () => {
  it("points the source and sprite at the API and fixes glyphs", () => {
    const style = JSON.stringify({
      version: 8,
      glyphs: "mapbox://fonts/remaply/{fontstack}/{range}.pbf",
      sprite: "https://elsewhere.test/v1/sprites/remaply",
      sources: { remaply: { type: "vector", url: "https://api.remaply.com/v1/tiles/remaply.json" } },
      layers: [],
    });
    const prepared = prepareStyle(style, tileJson, zooms) as unknown as Record<string, any>;
    const source = prepared.sources.remaply;
    expect(source.tiles).toEqual(["https://api.example.com/v1/tiles/remaply/{z}/{x}/{y}.mvt?v=remaply_1"]);
    expect(source.url).toBeUndefined();
    expect(source.attribution).toBe("© Remaply");
    expect(source.bounds).toEqual([-180, -85, 180, 85]);
    expect(prepared.sprite).toBe("https://api.example.com/v1/sprites/remaply");
    expect(prepared.glyphs).toBe(FALLBACK_GLYPHS);
  });

  it("drops a key baked into the TileJSON tile URL", () => {
    const prepared = prepareStyle(
      JSON.stringify({ version: 8, sources: { remaply: { type: "vector" } }, layers: [] }),
      { tiles: ["https://api.remaply.com/v1/tiles/remaply/{z}/{x}/{y}.mvt?v=remaply_2&key=rmp_pk_other"] },
      zooms,
    ) as unknown as Record<string, any>;
    expect(prepared.sources.remaply.tiles).toEqual(["https://api.example.com/v1/tiles/remaply/{z}/{x}/{y}.mvt?v=remaply_2"]);
  });

  it("shows buildings and building numbers from the configured zoom", () => {
    const style = JSON.stringify({
      version: 8,
      sources: { remaply: { type: "vector" } },
      layers: [
        { id: "buildings", type: "fill", source: "remaply", "source-layer": "buildings", minzoom: 17, filter: [">=", ["zoom"], ["coalesce", ["get", "min_zoom"], 0]] },
        { id: "address-numbers", type: "symbol", source: "remaply", "source-layer": "addresses", filter: ["all", ["has", "number"], [">=", ["zoom"], ["coalesce", ["get", "min_zoom"], 0]]] },
        { id: "roads", type: "line", source: "remaply", "source-layer": "roads", filter: [">=", ["zoom"], ["coalesce", ["get", "min_zoom"], 0]] },
      ],
    });
    const layers = Object.fromEntries((prepareStyle(style, tileJson, zooms).layers as any[]).map((l) => [l.id, l]));
    expect(layers.buildings.filter).toEqual([">=", ["zoom"], ["coalesce", ["min", ["number", ["get", "min_zoom"], 15], 15], 0]]);
    expect(layers.buildings.minzoom).toBe(15);
    expect(layers["address-numbers"].filter).toEqual(["all", ["has", "number"], [">=", ["zoom"], ["coalesce", ["min", ["number", ["get", "min_zoom"], 15], 15], 0]]]);
    // Other layers keep their zooms.
    expect(layers.roads.filter).toEqual([">=", ["zoom"], ["coalesce", ["get", "min_zoom"], 0]]);
  });

  it("leaves the zooms alone when set to null", () => {
    const layer = { id: "buildings", type: "fill", source: "remaply", "source-layer": "buildings", minzoom: 17, filter: ["get", "min_zoom"] };
    const style = JSON.stringify({ version: 8, sources: { remaply: { type: "vector" } }, layers: [layer] });
    const prepared = prepareStyle(style, tileJson, { tileset: "remaply", buildingMinZoom: null, addressNumberMinZoom: null });
    expect(prepared.layers[0]).toEqual(layer);
  });

  it("rejects a style without a remaply source", () => {
    expect(() => prepareStyle(JSON.stringify({ version: 8, sources: {}, layers: [] }), tileJson, zooms)).toThrow(MapStyleError);
    expect(() => prepareStyle("<html>", tileJson, zooms)).toThrow(MapStyleError);
  });
});

describe("firstFont", () => {
  it("finds the first literal font", () => {
    expect(firstFont({ layers: [{ id: "a", type: "symbol", source: "s", layout: { "text-font": ["Noto Sans Regular"] } } as any] })).toBe("Noto Sans Regular");
    expect(firstFont({ layers: [{ id: "a", type: "symbol", source: "s", layout: { "text-font": ["literal", ["Open Sans"]] } } as any] })).toBe("Open Sans");
    expect(firstFont({ layers: [] })).toBeNull();
  });
});

describe("loadStyle", () => {
  const style = {
    version: 8,
    glyphs: "https://api.example.com/v1/fonts/{fontstack}/{range}.pbf",
    sources: { remaply: { type: "vector" } },
    layers: [{ id: "labels", type: "symbol", source: "remaply", "source-layer": "pois", layout: { "text-font": ["Noto Sans Regular"] } }],
  };

  it("loads the default style and TileJSON with the key, and keeps reachable fonts", async () => {
    const calls = mockFetch((url) => {
      if (url.includes("/v1/styles/default.json")) return json(style);
      if (url.includes("/v1/tiles/remaply.json")) return json(tileJson);
      if (url.includes("/v1/fonts/")) return new Response(new Uint8Array([1, 2, 3]));
      return new Response(null, { status: 404 });
    });
    const loaded = await loadStyle();
    expect(loaded.glyphs).toBe(style.glyphs);
    const apiCalls = calls.filter((c) => !c.url.includes("/v1/fonts/"));
    expect(apiCalls.map((c) => c.headers["X-Api-Key"])).toEqual(["rmp_pk_test", "rmp_pk_test"]);
    // The font probe goes through the URL key, as the map's own requests do.
    const probe = calls.find((c) => c.url.includes("/v1/fonts/"))!;
    expect(probe.url).toContain("Noto%20Sans%20Regular/0-255.pbf?key=rmp_pk_test");
  });

  it("falls back to other fonts when the style's fonts are not served", async () => {
    mockFetch((url) => {
      if (url.includes("/v1/styles/default.json")) return json(style);
      if (url.includes("/v1/tiles/remaply.json")) return json(tileJson);
      return new Response(null, { status: 404 });
    });
    expect((await loadStyle()).glyphs).toBe(FALLBACK_GLYPHS);
  });

  it("loads mapStyleUrl without the key when it is on another host", async () => {
    configure({ apiKey: "rmp_pk_test", apiBaseUrl: "https://api.example.com", mapStyleUrl: "https://partner.example/style.json" });
    const calls = mockFetch((url) => {
      if (url.startsWith("https://partner.example/")) return json({ ...style, glyphs: FALLBACK_GLYPHS });
      return json(tileJson);
    });
    await loadStyle();
    const partner = calls.find((c) => c.url.startsWith("https://partner.example/"))!;
    expect(partner.headers["X-Api-Key"]).toBeUndefined();
  });
});

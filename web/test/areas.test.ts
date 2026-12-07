import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { areaOutline, isArea, outlineBounds, setAreaOutline, type AreaOutline } from "../src/areas";
import { configure, resetForTests } from "../src/config";
import { RemaplyApiError, searchErrorMessage } from "../src/errors";
import { autocomplete, categories, nearbyInArea, search, splitHighlight } from "../src/search";
import { AREA_OUTLINE_LAYERS, prepareStyle } from "../src/style";
import { json, mockFetch } from "./helpers";

beforeEach(() => {
  resetForTests();
  configure({ apiKey: "rmp_pk_test" });
});

afterEach(() => {
  vi.unstubAllGlobals();
});

const API = "https://api.remaply.com/v1";
// Taveuni, as the API sends it: split at 180° into two parts.
const taveuni: AreaOutline = {
  type: "Feature",
  id: "taveuni",
  properties: { name: "Taveuni", type: "island" },
  geometry: {
    type: "MultiPolygon",
    coordinates: [
      [[[179.8, -17], [180, -17], [180, -16.7], [179.8, -17]]],
      [[[-180, -17], [-179.7, -16.8], [-180, -16.7], [-180, -17]]],
    ],
  },
};

describe("autocomplete", () => {
  it("reads categories, areas and places, also from an API without areas", async () => {
    const calls = mockFetch(() =>
      json({
        suggestions: [
          { type: "query", text: "Pharmacy in Labasa", highlight: [[0, 8], [9, 11], [12, 15]], category: "pharmacy", area: "labasa-id", place: null },
          { type: "query", text: "Pharmacy", highlight: [[0, 8]], category: "pharmacy", place: null },
          { type: "place", text: "My Pharmacy", highlight: [], category: null, place: { id: "p1", name: "My Pharmacy", location: { lat: 1, lon: 2 } } },
        ],
      }),
    );
    const found = await autocomplete(" pharmacy in lab ", { near: { lat: -18.1, lon: 178.4 } });
    expect(calls[0]!.url).toBe(`${API}/autocomplete?q=pharmacy+in+lab&lat=-18.1&lon=178.4&limit=6`);
    expect(found.map((s) => s.area)).toEqual(["labasa-id", null, null]);
    expect(found[2]!.place).toMatchObject({ id: "p1", categories: [], address: {} });
    expect(splitHighlight(found[0]!).map((p) => (p.match ? `<${p.text}>` : p.text)).join("")).toBe("<Pharmacy> <in> <Lab>asa");
  });

  it("ignores bad highlight ranges", () => {
    expect(splitHighlight({ text: "Suva", highlight: [[0, 2], [1, 3], [3, 9]] })).toEqual([{ text: "Su", match: true }, { text: "va", match: false }]);
  });

  it("names the missing scope", () => {
    expect(searchErrorMessage(new RemaplyApiError(403, "scope_not_allowed", ""), "autocomplete")).toMatch(/no autocomplete scope/);
  });
});

describe("search in an area", () => {
  it("sends the filters that are set", async () => {
    const calls = mockFetch(() => json({ results: [], categories: [], aliases: [] }));
    await search("inn", { near: { lat: 1, lon: 2 }, area: "a-1", categories: ["hotel", "resort"], radiusM: 500, country: "FJ", limit: 5 });
    await nearbyInArea("labasa-id", { categories: ["pharmacy"] });
    await categories();
    expect(calls.map((c) => c.url)).toEqual([
      `${API}/search?q=inn&lat=1&lon=2&radius_m=500&country=FJ&category=hotel&category=resort&area=a-1&limit=5`,
      `${API}/reverse?area=labasa-id&category=pharmacy&limit=20`,
      `${API}/categories`,
    ]);
  });
});

describe("area outlines", () => {
  it("fits an island across the antimeridian in one piece", async () => {
    const calls = mockFetch(() => json(taveuni));
    const [west, south, east, north] = outlineBounds((await areaOutline("taveuni"))!)!;
    expect(calls[0]!.url).toBe(`${API}/areas/taveuni/outline`);
    expect([west, south, north]).toEqual([179.8, -17, -16.7]);
    expect(east).toBeCloseTo(180.3);
  });

  it("fits a single polygon, and nothing for an empty one", () => {
    expect(outlineBounds({ geometry: { type: "Polygon", coordinates: [[[1, 2], [3, 2], [3, 4], [1, 2]]] } })).toEqual([1, 2, 3, 4]);
    expect(outlineBounds({ geometry: { type: "MultiPolygon", coordinates: [] } })).toBeNull();
  });

  it("is null for an area without one, and throws for other failures", async () => {
    const calls = mockFetch((url) =>
      url.includes("suva") ? json({ error: { code: "outline_not_found", message: "" } }, 404) : json({ error: { code: "scope_not_allowed", message: "" } }, 403),
    );
    expect(await areaOutline("suva")).toBeNull();
    await expect(areaOutline("macuata")).rejects.toThrow(RemaplyApiError);
    expect(await areaOutline("pin:1.0,2.0")).toBeNull();
    expect(calls).toHaveLength(2);
    expect(isArea({ type: "administrative_area" })).toBe(true);
    expect(isArea({ type: "poi" })).toBe(false);
  });

  it("is drawn from the tiles, under the labels, for the area set", () => {
    const style = JSON.stringify({
      version: 8,
      sources: { remaply: { type: "vector" } },
      layers: [{ id: "road", type: "line" }, { id: "labels", type: "symbol" }],
    });
    const layers = prepareStyle(style, { tiles: [] }, { tileset: "remaply", buildingMinZoom: null, addressNumberMinZoom: null }).layers as any[];
    expect(layers.map((l) => l.id)).toEqual(["road", AREA_OUTLINE_LAYERS.fill, AREA_OUTLINE_LAYERS.line, "labels"]);
    expect(layers[1]).toMatchObject({ source: "remaply", "source-layer": "area_outlines", filter: ["==", ["get", "id"], ""] });

    const filters: Record<string, unknown> = {};
    const map = { getLayer: (id: string) => layers.find((l) => l.id === id), setFilter: (id: string, f: unknown) => (filters[id] = f) } as any;
    expect(setAreaOutline(map, "taveuni")).toBe(true);
    expect(Object.values(filters)).toEqual([["==", ["get", "id"], "taveuni"], ["==", ["get", "id"], "taveuni"]]);
    setAreaOutline(map, null);
    expect(filters[AREA_OUTLINE_LAYERS.line]).toEqual(["==", ["get", "id"], ""]);
    expect(setAreaOutline({ getLayer: () => undefined } as any, "x")).toBe(false);
  });
});

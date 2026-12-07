import { describe, expect, it } from "vitest";
import { navigationVisibleLayers, setNavigationMode } from "../src/navigation";
import { BUILDING_3D_COLOR, BUILDING_3D_OPACITY, NAVIGATION_LAYER_SUFFIX, prepareStyle, type TileJson } from "../src/style";

// The same fixtures as MapStyleTest in core/src/commonTest.
const tileJson: TileJson = { tiles: ["https://api.remaply.com/v1/tiles/remaply/{z}/{x}/{y}.mvt?v=1"] };
const noZooms = { tileset: "remaply", buildingMinZoom: null, addressNumberMinZoom: null };
const ids = (layers: any[]) => layers.map((l) => l.id);
const s = NAVIGATION_LAYER_SUFFIX;
// The area outline is tested in areas.test.ts.
const withoutOutline = (layers: any[]) => layers.filter((l) => l["source-layer"] !== "area_outlines");

describe("navigation layers", () => {
  it("adds a hidden copy of the building numbers one zoom earlier", () => {
    const style = JSON.stringify({
      version: 8,
      sources: { remaply: { type: "vector" } },
      layers: [
        { id: "roads", type: "line", source: "remaply", "source-layer": "roads" },
        { id: "address-numbers", type: "symbol", source: "remaply", "source-layer": "addresses", filter: ["all", ["has", "number"], [">=", ["zoom"], ["coalesce", ["get", "min_zoom"], 0]]], layout: { "text-field": ["get", "number"] } },
        { id: "pois", type: "symbol", source: "remaply", "source-layer": "pois" },
      ],
    });
    const layers = withoutOutline(prepareStyle(style, tileJson, noZooms).layers);
    expect(ids(layers)).toEqual(["roads", "address-numbers", `address-numbers${s}`, "pois"]);
    expect(layers[2].layout).toEqual({ "text-field": ["get", "number"], visibility: "none" });
    expect(layers[2].filter).toEqual(["all", ["has", "number"], [">=", ["zoom"], ["coalesce", ["-", ["to-number", ["get", "min_zoom"], 1], 1], 0]]]);
    expect(layers[1].layout.visibility).toBeUndefined();
  });

  // Remaply's default style: flat buildings under the roads, labels on top.
  const flat = JSON.stringify({
    version: 8,
    sources: { remaply: { type: "vector" } },
    layers: [
      { id: "water", type: "fill", source: "remaply", "source-layer": "water" },
      { id: "buildings", type: "fill", source: "remaply", "source-layer": "buildings", paint: { "fill-color": "#dcdfeb", "fill-outline-color": "#9fa0a3" }, filter: [">=", ["zoom"], ["coalesce", ["get", "min_zoom"], 0]] },
      { id: "road", type: "line", source: "remaply", "source-layer": "roads" },
      { id: "road-labels", type: "symbol", source: "remaply", "source-layer": "roads" },
      { id: "pois", type: "symbol", source: "remaply", "source-layer": "pois" },
    ],
  });

  it("makes the buildings' copy 3D, above the roads and under the labels", () => {
    const layers = withoutOutline(prepareStyle(flat, tileJson, noZooms).layers);
    expect(ids(layers)).toEqual(["water", "buildings", "road", `buildings${s}`, "road-labels", "pois"]);
    const copy = layers[3];
    expect(copy.type).toBe("fill-extrusion");
    expect(copy.layout).toEqual({ visibility: "none" });
    expect(copy.filter).toEqual([">=", ["zoom"], ["coalesce", ["-", ["to-number", ["get", "min_zoom"], 1], 1], 0]]);
    expect(copy.paint["fill-extrusion-color"]).toBe("#dcdfeb");
    expect(copy.paint["fill-extrusion-opacity"]).toBe(BUILDING_3D_OPACITY);
    expect(copy.paint["fill-extrusion-base"]).toEqual(["*", ["to-number", ["get", "min_floors"], 0], 3]);
    expect(copy.paint["fill-extrusion-height"]).toEqual([
      "max",
      ["case", [">", ["to-number", ["get", "height_m"], 0], 0], ["to-number", ["get", "height_m"], 0], [">", ["to-number", ["get", "num_floors"], 0], 0], ["*", ["to-number", ["get", "num_floors"], 0], 3], 6],
      ["+", ["*", ["to-number", ["get", "min_floors"], 0], 3], 3],
    ]);
    // The flat layer is unchanged: navigation mode swaps in the 3D copy.
    expect(layers[1].type).toBe("fill");
    expect(layers[1].layout).toBeUndefined();
    expect(Object.fromEntries(navigationVisibleLayers(ids(layers), true))).toEqual({ buildings: false, [`buildings${s}`]: true });
  });

  it("puts 3D buildings on top without label layers, in the default colour without a fill-color", () => {
    const style = JSON.stringify({ version: 8, sources: { remaply: { type: "vector" } }, layers: [
      { id: "buildings", type: "fill", source: "remaply", "source-layer": "buildings" },
      { id: "road", type: "line", source: "remaply", "source-layer": "roads" },
    ] });
    const layers = withoutOutline(prepareStyle(style, tileJson, noZooms).layers);
    expect(ids(layers)).toEqual(["buildings", "road", `buildings${s}`]);
    expect(layers[2].paint["fill-extrusion-color"]).toBe(BUILDING_3D_COLOR);
  });

  it("keeps the buildings' copy flat with navigationBuildings3D off", () => {
    const layers = withoutOutline(prepareStyle(flat, tileJson, { ...noZooms, navigationBuildings3D: false }).layers);
    expect(ids(layers)).toEqual(["water", "buildings", `buildings${s}`, "road", "road-labels", "pois"]);
    expect(layers[2].type).toBe("fill");
  });
});

describe("setNavigationMode", () => {
  it("swaps the copies in and out of view", () => {
    const calls: Array<[string, string]> = [];
    const map = {
      getStyle: () => ({ layers: [{ id: "buildings" }, { id: `buildings${s}` }, { id: "address-numbers" }, { id: `address-numbers${s}` }, { id: "road" }] }),
      setLayoutProperty: (id: string, _p: string, v: string) => calls.push([id, v]),
    } as any;
    expect(setNavigationMode(map, true)).toBe(true);
    expect(calls).toEqual([["buildings", "none"], [`buildings${s}`, "visible"], ["address-numbers", "none"], [`address-numbers${s}`, "visible"]]);
    calls.length = 0;
    setNavigationMode(map, false);
    expect(calls).toEqual([["buildings", "visible"], [`buildings${s}`, "none"], ["address-numbers", "visible"], [`address-numbers${s}`, "none"]]);
  });

  it("changes nothing on a style without navigation layers", () => {
    const calls: unknown[] = [];
    const map = { getStyle: () => ({ layers: [{ id: "buildings" }, { id: "road" }] }), setLayoutProperty: () => calls.push(1) } as any;
    expect(setNavigationMode(map, true)).toBe(false);
    expect(calls).toEqual([]);
  });
});

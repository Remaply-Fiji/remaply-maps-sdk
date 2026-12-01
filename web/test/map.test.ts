import { beforeEach, describe, expect, it } from "vitest";
import { configure, resetForTests } from "../src/config";
import { RemaplyApiError } from "../src/errors";
import { mapErrorMessage, markersGeoJson, routesGeoJson, transformRequest } from "../src/map";
import { MapStyleError } from "../src/style";

beforeEach(() => {
  resetForTests();
  configure({ apiKey: "rmp_pk_test" });
});

describe("transformRequest", () => {
  it("adds the key to the map's requests for the API only", () => {
    expect(transformRequest("https://api.remaply.com/v1/tiles/remaply/14/1/2.mvt?v=1")).toEqual({
      url: "https://api.remaply.com/v1/tiles/remaply/14/1/2.mvt?v=1&key=rmp_pk_test",
    });
    expect(transformRequest("https://tiles.openfreemap.org/fonts/Noto/0-255.pbf")).toEqual({
      url: "https://tiles.openfreemap.org/fonts/Noto/0-255.pbf",
    });
  });
});

describe("overlays", () => {
  it("draws markers as points with their look", () => {
    const fc = markersGeoJson([
      { id: "a", location: { lat: -18.1, lon: 178.4 }, label: "A", active: true },
      { id: "b", location: { lat: -18.2, lon: 178.5 }, variant: "origin" },
    ]);
    expect(fc.features.map((f) => f.geometry.coordinates)).toEqual([[178.4, -18.1], [178.5, -18.2]]);
    expect(fc.features.map((f) => f.properties)).toEqual([
      { id: "a", label: "A", active: true, variant: "pin" },
      { id: "b", label: "", active: false, variant: "origin" },
    ]);
  });

  it("draws routes across the antimeridian the short way and skips single points", () => {
    const fc = routesGeoJson([
      { id: "r", points: [{ lat: -16.8, lon: 179.9 }, { lat: -16.7, lon: -179.9 }], active: true },
      { id: "dot", points: [{ lat: 0, lon: 0 }] },
    ]);
    expect(fc.features).toHaveLength(1);
    expect(fc.features[0]!.geometry.coordinates[1]![0]).toBeCloseTo(180.1);
  });
});

describe("mapErrorMessage", () => {
  it("explains key and style problems", () => {
    expect(mapErrorMessage(new RemaplyApiError(403, "scope_not_allowed", ""))).toMatch(/styles and tiles scopes/);
    expect(mapErrorMessage(new RemaplyApiError(403, "api_key_restricted", ""))).toMatch(/website is not allowed/);
    expect(mapErrorMessage(new MapStyleError("bad"))).toBe("Could not load the map style: bad");
    resetForTests();
    expect(mapErrorMessage(new Error())).toMatch(/key is missing/);
    configure({ apiKey: "rmp_sk_live_x" });
    expect(mapErrorMessage(new Error())).toMatch(/secret/);
  });
});

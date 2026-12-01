import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { configure, resetForTests } from "../src/config";
import {
  formatDistance,
  formatDuration,
  mainRoad,
  maneuverOf,
  route,
  routePoints,
  type Route,
} from "../src/directions";
import { RemaplyApiError, directionsErrorMessage, searchErrorMessage } from "../src/errors";
import { boundsOf, unwrapLongitudes } from "../src/geo";
import { formatAddress, formatCategory, nearby, search } from "../src/search";
import { json, mockFetch } from "./helpers";

beforeEach(() => {
  resetForTests();
  configure({ apiKey: "rmp_pk_test" });
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("search", () => {
  it("calls /v1/search biased to a point and fills in missing fields", async () => {
    const calls = mockFetch(() => json({ results: [{ id: "p1", name: "CWM Hospital", location: { lat: -18.1351, lon: 178.4351 } }] }));
    const places = await search("  hospital ", { near: { lat: -18.14, lon: 178.44 }, limit: 5 });
    expect(calls[0]!.url).toBe("https://api.remaply.com/v1/search?q=hospital&lat=-18.14&lon=178.44&limit=5");
    expect(places[0]).toMatchObject({ id: "p1", type: "", category: "", categories: [], address: {}, is_verified: false });
  });

  it("calls /v1/reverse for nearby places with repeated categories", async () => {
    const calls = mockFetch(() => json({ results: [] }));
    await nearby({ lat: -18.1, lon: 178.4 }, { categories: ["atm", "bank"] });
    expect(calls[0]!.url).toBe(
      "https://api.remaply.com/v1/reverse?lat=-18.1&lon=178.4&category=atm&category=bank&radius_m=5000&limit=20",
    );
  });

  it("formats addresses and categories as the apps do", () => {
    expect(formatAddress({ address: { building_number: "12", road_name: "Victoria Parade", settlement: "Suva", country: "Fiji" } })).toBe(
      "12 Victoria Parade, Suva, Fiji",
    );
    expect(formatAddress({ address: { road_name: "Queens Road", province: "Nadroga-Navosa", country_code: "FJ" } })).toBe(
      "Queens Road, Nadroga-Navosa, FJ",
    );
    expect(formatCategory("fast_food")).toBe("Fast food");
  });
});

describe("route", () => {
  const apiRoute = {
    distance_m: 1200,
    duration_s: 180,
    geometry: { type: "LineString", coordinates: [[178.44, -18.14], [178.45, -18.13]] },
    legs: [
      {
        distance_m: 1200,
        duration_s: 180,
        steps: [
          { type: "depart", instruction: "Head north", distance_m: 200, duration_s: 30, road_names: ["Victoria Parade"], location: { lat: -18.14, lon: 178.44 } },
          { type: "turn_left", instruction: "Turn left onto Queens Road", distance_m: 1000, duration_s: 150, location: { lat: -18.13, lon: 178.45 } },
        ],
      },
    ],
  };

  it("calls /v1/route with steps and GeoJSON, lat,lon pairs", async () => {
    const calls = mockFetch(() => json({ routes: [apiRoute] }));
    const routes = await route([{ lat: -18.14, lon: 178.44 }, { lat: -18.13, lon: 178.45 }], { profile: "foot", alternatives: 5 });
    const url = new URL(calls[0]!.url);
    expect(url.pathname).toBe("/v1/route");
    expect(url.searchParams.get("points")).toBe("-18.14,178.44;-18.13,178.45");
    expect(url.searchParams.get("profile")).toBe("foot");
    expect(url.searchParams.get("alternatives")).toBe("2");
    expect(url.searchParams.get("steps")).toBe("true");
    expect(url.searchParams.get("geometry")).toBe("geojson");
    expect(routes[0]!.legs[0]!.steps[1]!.road_names).toEqual([]);
  });

  it("asks for no alternatives with stops", async () => {
    const calls = mockFetch(() => json({ routes: [] }));
    await route([{ lat: 1, lon: 1 }, { lat: 2, lon: 2 }, { lat: 3, lon: 3 }], { alternatives: 2 });
    expect(new URL(calls[0]!.url).searchParams.has("alternatives")).toBe(false);
  });

  it("refuses fewer than 2 or more than 10 points", async () => {
    await expect(route([{ lat: 1, lon: 1 }])).rejects.toThrow(RangeError);
    await expect(route(Array.from({ length: 11 }, () => ({ lat: 1, lon: 1 })))).rejects.toThrow(RangeError);
  });

  it("gives the points, the main road and the maneuvers", () => {
    const r = { ...apiRoute, legs: [{ ...apiRoute.legs[0]!, steps: apiRoute.legs[0]!.steps.map((s) => ({ road_names: ["Queens Road"], ...s })) }] } as Route;
    expect(routePoints(r)).toEqual([{ lat: -18.14, lon: 178.44 }, { lat: -18.13, lon: 178.45 }]);
    expect(mainRoad(r)).toBe("Queens Road");
    expect(maneuverOf("turn_left")).toBe("left");
    expect(maneuverOf("roundabout_exit")).toBe("roundabout");
    expect(maneuverOf("something_new")).toBe("other");
    expect(maneuverOf("constructor")).toBe("other");
  });

  it("formats like the apps (Format.kt)", () => {
    expect(formatDistance(850)).toBe("850 m");
    expect(formatDistance(1234)).toBe("1.2 km");
    expect(formatDistance(2000)).toBe("2 km");
    expect(formatDuration(3720)).toBe("1 h 2 min");
    expect(formatDuration(90)).toBe("2 min");
    expect(formatDuration(10)).toBe("1 min");
    expect(formatDuration(7200)).toBe("2 h");
  });
});

describe("error copy", () => {
  it("maps codes to copy", () => {
    expect(directionsErrorMessage(new RemaplyApiError(404, "route_not_found", ""))).toMatch(/No route/);
    expect(searchErrorMessage(new RemaplyApiError(403, "scope_not_allowed", ""))).toMatch(/search scope/);
    expect(searchErrorMessage(new RemaplyApiError(403, "api_key_restricted", ""))).toMatch(/website is not allowed/);
    expect(searchErrorMessage(new TypeError("Failed to fetch"))).toMatch(/connection/);
  });
});

describe("geometry", () => {
  it("keeps a line across the antimeridian short", () => {
    expect(unwrapLongitudes([{ lat: -16.8, lon: 179.9 }, { lat: -16.7, lon: -179.9 }])[1]!.lon).toBeCloseTo(180.1);
    const bounds = boundsOf([[{ lat: -16.8, lon: 179.9 }, { lat: -16.7, lon: -179.9 }]])!;
    expect(bounds[0]).toBe(179.9);
    expect(bounds[2]).toBeCloseTo(180.1);
    expect(boundsOf([])).toBeNull();
  });
});

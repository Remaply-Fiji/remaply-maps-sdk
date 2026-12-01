import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { apiGet, apiUrl, getText, withKeyParam } from "../src/client";
import { configure, isConfigured, resetForTests } from "../src/config";
import { RemaplyApiError } from "../src/errors";
import { json, mockFetch } from "./helpers";

const KEY = "rmp_pk_test_123";

beforeEach(() => {
  resetForTests();
  vi.spyOn(console, "error").mockImplementation(() => undefined);
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe("configure", () => {
  it("is configured only with a publishable key", () => {
    expect(isConfigured()).toBe(false);
    configure({ apiKey: ` ${KEY} ` });
    expect(isConfigured()).toBe(true);
    configure({ apiKey: "rmp_sk_live_secret" });
    expect(isConfigured()).toBe(false);
    expect(console.error).toHaveBeenCalled();
  });

  it("refuses a plain-http API", () => {
    expect(() => configure({ apiKey: KEY, apiBaseUrl: "http://api.remaply.com" })).toThrow();
  });
});

describe("apiUrl", () => {
  it("drops empty values and repeats arrays", () => {
    configure({ apiKey: KEY });
    expect(apiUrl("/v1/reverse", { lat: -18.1, lon: 178.4, category: ["atm", "cafe"], q: "", x: null, y: undefined })).toBe(
      "https://api.remaply.com/v1/reverse?lat=-18.1&lon=178.4&category=atm&category=cafe",
    );
  });
});

describe("requests", () => {
  it("sends the key in X-Api-Key to the API", async () => {
    configure({ apiKey: KEY });
    const calls = mockFetch(() => json({ ok: true }));
    await apiGet("/v1/search", { q: "x" });
    expect(calls[0]!.headers["X-Api-Key"]).toBe(KEY);
    // Only headers the API's CORS rules allow: anything else would fail the preflight.
    expect(Object.keys(calls[0]!.headers).sort()).toEqual(["Accept", "X-Api-Key"]);
  });

  it("never sends the key to another origin", async () => {
    configure({ apiKey: KEY });
    const calls = mockFetch(() => json({ version: 8 }));
    await getText("https://styles.example.com/style.json");
    await getText("http://api.remaply.com/v1/styles/default.json");
    for (const call of calls) expect(call.headers["X-Api-Key"]).toBeUndefined();
  });

  it("fails with missing_api_key and sends nothing without a key", async () => {
    const calls = mockFetch(() => json({}));
    await expect(apiGet("/v1/search", {})).rejects.toMatchObject({ code: "missing_api_key", status: 0 });
    expect(calls).toHaveLength(0);
  });

  it("never sends a secret key", async () => {
    configure({ apiKey: "rmp_sk_live_secret" });
    const calls = mockFetch(() => json({}));
    await expect(apiGet("/v1/search", {})).rejects.toMatchObject({ code: "secret_api_key" });
    expect(calls).toHaveLength(0);
  });

  it("turns API errors into RemaplyApiError", async () => {
    configure({ apiKey: KEY });
    mockFetch(() => json({ error: { code: "scope_not_allowed", message: "This API key cannot use search." } }, 403));
    const error = await apiGet("/v1/search", {}).catch((e: unknown) => e);
    expect(error).toBeInstanceOf(RemaplyApiError);
    expect(error).toMatchObject({ status: 403, code: "scope_not_allowed", message: "This API key cannot use search." });
  });

  it("reports a body that is not an API error as http_error", async () => {
    configure({ apiKey: KEY });
    mockFetch(() => new Response("<html>Bad gateway</html>", { status: 404 }));
    await expect(apiGet("/v1/search", {})).rejects.toMatchObject({ code: "http_error", status: 404 });
  });

  it("retries 503 and 429, then succeeds", async () => {
    vi.useFakeTimers();
    configure({ apiKey: KEY });
    const answers = [json({}, 503), json({}, 429), json({ ok: 1 })];
    const calls = mockFetch(() => answers.shift()!);
    const result = apiGet<{ ok: number }>("/v1/search", {});
    await vi.runAllTimersAsync();
    await expect(result).resolves.toEqual({ ok: 1 });
    expect(calls).toHaveLength(3);
  });

  it("does not retry a 4xx", async () => {
    configure({ apiKey: KEY });
    const calls = mockFetch(() => json({ error: { code: "route_not_found", message: "" } }, 404));
    await expect(apiGet("/v1/route", {})).rejects.toMatchObject({ code: "route_not_found" });
    expect(calls).toHaveLength(1);
  });

  it("refuses a response over 8 MB", async () => {
    configure({ apiKey: KEY });
    mockFetch(() => json({}, 200, { "Content-Length": String(9 * 1024 * 1024) }));
    await expect(getText("https://api.remaply.com/v1/styles/default.json")).rejects.toMatchObject({ code: "response_too_large" });
  });

  it("stops at once when aborted", async () => {
    configure({ apiKey: KEY });
    const controller = new AbortController();
    controller.abort();
    const calls = mockFetch(() => json({}));
    await expect(apiGet("/v1/search", {}, controller.signal)).rejects.toBeDefined();
    expect(calls.length).toBeLessThanOrEqual(1);
  });
});

describe("withKeyParam", () => {
  it("adds the key to API URLs only, keeping the query", () => {
    configure({ apiKey: KEY });
    expect(withKeyParam("https://api.remaply.com/v1/tiles/remaply/14/1/2.mvt?v=remaply_1")).toBe(
      `https://api.remaply.com/v1/tiles/remaply/14/1/2.mvt?v=remaply_1&key=${KEY}`,
    );
    expect(withKeyParam("https://tiles.openfreemap.org/fonts/a/0-255.pbf")).toBe("https://tiles.openfreemap.org/fonts/a/0-255.pbf");
    expect(withKeyParam("http://api.remaply.com/v1/x")).toBe("http://api.remaply.com/v1/x");
  });

  it("never adds a secret key", () => {
    configure({ apiKey: "rmp_sk_live_secret" });
    expect(withKeyParam("https://api.remaply.com/v1/sprites/remaply.png")).toBe("https://api.remaply.com/v1/sprites/remaply.png");
  });
});

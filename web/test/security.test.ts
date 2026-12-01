import { describe, expect, it } from "vitest";
import { isSameApiOrigin, isSecretKey, validatedApiBaseUrl } from "../src/security";

describe("validatedApiBaseUrl", () => {
  it("accepts https and trims the trailing slash", () => {
    expect(validatedApiBaseUrl(" https://api.remaply.com/ ")).toBe("https://api.remaply.com");
    expect(validatedApiBaseUrl("https://staging-api.remaply.com")).toBe("https://staging-api.remaply.com");
  });

  it("accepts http only on a local host", () => {
    expect(validatedApiBaseUrl("http://localhost:8000")).toBe("http://localhost:8000");
    expect(validatedApiBaseUrl("http://127.0.0.1:8000")).toBe("http://127.0.0.1:8000");
    expect(() => validatedApiBaseUrl("http://api.remaply.com")).toThrow(/https/);
  });

  it("rejects what is not a URL", () => {
    expect(() => validatedApiBaseUrl("api.remaply.com")).toThrow();
    expect(() => validatedApiBaseUrl("ftp://api.remaply.com")).toThrow();
    expect(() => validatedApiBaseUrl("")).toThrow();
  });
});

describe("isSameApiOrigin", () => {
  const api = "https://api.remaply.com";

  it("matches the API's exact origin", () => {
    expect(isSameApiOrigin(api, "https://api.remaply.com/v1/tiles/remaply/1/2/3.mvt")).toBe(true);
    expect(isSameApiOrigin(api, "https://API.remaply.com:443/v1/search")).toBe(true);
  });

  it("does not match another scheme, port or host", () => {
    expect(isSameApiOrigin(api, "http://api.remaply.com/v1/search")).toBe(false);
    expect(isSameApiOrigin(api, "https://api.remaply.com:8443/v1/search")).toBe(false);
    expect(isSameApiOrigin(api, "https://api.remaply.com.evil.example/v1/search")).toBe(false);
    expect(isSameApiOrigin(api, "https://tiles.openfreemap.org/fonts/a/0-255.pbf")).toBe(false);
    expect(isSameApiOrigin(api, "/v1/search")).toBe(false);
  });

  it("never matches a plain-http API that is not local", () => {
    expect(isSameApiOrigin("http://api.remaply.com", "http://api.remaply.com/v1/search")).toBe(false);
    expect(isSameApiOrigin("http://localhost:8000", "http://localhost:8000/v1/search")).toBe(true);
  });
});

describe("isSecretKey", () => {
  it("knows secret keys by prefix", () => {
    expect(isSecretKey("rmp_sk_live_abc")).toBe(true);
    expect(isSecretKey("rmp_pk_live_abc")).toBe(false);
  });
});

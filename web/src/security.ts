// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

/** Prefix of secret keys. They must never reach a browser, so the SDK never sends them. */
export const SECRET_KEY_PREFIX = "rmp_sk_";

/**
 * Largest response the SDK reads, in bytes. Styles, TileJSON and search or route answers are far
 * smaller; the cap keeps a broken or hostile `mapStyleUrl` from exhausting memory.
 */
export const MAX_RESPONSE_BYTES = 8 * 1024 * 1024;

/** Hosts where an `http://` API is allowed, for an API running on the developer's machine. */
const LOCAL_HOSTS = new Set(["localhost", "127.0.0.1", "[::1]"]);

export function isSecretKey(key: string): boolean {
  return key.startsWith(SECRET_KEY_PREFIX);
}

function parse(url: string): URL | null {
  try {
    return new URL(url);
  } catch {
    return null;
  }
}

/**
 * [baseUrl] trimmed and without a trailing slash, when it is an `https://` URL (or `http://` on a
 * local host). Throws otherwise: over plain HTTP the API key would travel in clear text.
 */
export function validatedApiBaseUrl(baseUrl: string): string {
  const trimmed = baseUrl.trim().replace(/\/+$/, "");
  const url = parse(trimmed);
  const host = url?.hostname.toLowerCase() ?? "";
  const ok =
    url !== null &&
    host !== "" &&
    (url.protocol === "https:" || (url.protocol === "http:" && LOCAL_HOSTS.has(host)));
  if (!ok) {
    throw new Error(`Remaply apiBaseUrl must be an https:// URL (http:// only for localhost), not "${trimmed}".`);
  }
  return trimmed;
}

/**
 * True when [url] is on the same origin as [apiBaseUrl] (scheme, host and port), the only requests
 * that get the API key. Comparing the host alone would also send the key to `http://` or another
 * port of the same host. An `http://` origin only counts on a local host.
 */
export function isSameApiOrigin(apiBaseUrl: string, url: string): boolean {
  const api = parse(apiBaseUrl);
  const target = parse(url);
  if (!api || !target || api.hostname === "") return false;
  const secure = api.protocol === "https:" || LOCAL_HOSTS.has(api.hostname.toLowerCase());
  // URL.origin normalises case and default ports (https://x:443 is https://x).
  return secure && api.origin === target.origin;
}

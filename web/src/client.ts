// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import { currentSettings } from "./config.js";
import { RemaplyApiError } from "./errors.js";
import { MAX_RESPONSE_BYTES, isSameApiOrigin, isSecretKey } from "./security.js";

/** Where the docs explain how to set the API key. */
export const API_KEY_HELP = "https://github.com/Remaply-Fiji/remaply-maps-sdk/blob/main/web/README.md#api-key";

/** Header the API reads the key from. The API's CORS rules allow only this one and Content-Type. */
export const API_KEY_HEADER = "X-Api-Key";

/** Query parameter the API also reads publishable keys from, for map clients that can only set a URL. */
export const API_KEY_QUERY_PARAM = "key";

const REQUEST_TIMEOUT_MS = 20_000;
const MAX_RETRIES = 2;
const MAX_RETRY_DELAY_MS = 4_000;

export type QueryValue = string | number | boolean | null | undefined | ReadonlyArray<string | number>;

export function apiBaseUrl(): string {
  return currentSettings().apiBaseUrl;
}

/** True when [url] is on the Remaply API's origin: the only requests that carry the key. */
export function isApiUrl(url: string): boolean {
  return isSameApiOrigin(apiBaseUrl(), url);
}

/**
 * `${apiBaseUrl}${path}` with [params]. Null and empty values are dropped; an array repeats the
 * parameter (`category=a&category=b`).
 */
export function apiUrl(path: string, params: Record<string, QueryValue> = {}): string {
  const url = new URL(apiBaseUrl() + path);
  for (const [name, value] of Object.entries(params)) {
    const values = Array.isArray(value) ? value : [value];
    for (const item of values) {
      if (item === null || item === undefined) continue;
      const text = String(item);
      if (text !== "") url.searchParams.append(name, text);
    }
  }
  return url.toString();
}

/** Throws `missing_api_key` or `secret_api_key` before anything is sent. */
function requireUsableKey(): string {
  const key = currentSettings().apiKey;
  if (isSecretKey(key)) {
    throw new RemaplyApiError(0, "secret_api_key", `A secret key (rmp_sk_) is set: websites need a publishable rmp_pk_ key. ${API_KEY_HELP}`);
  }
  if (key === "") {
    throw new RemaplyApiError(0, "missing_api_key", `No Remaply API key: call configure({ apiKey }). ${API_KEY_HELP}`);
  }
  return key;
}

/**
 * [url] with the publishable key as `?key=`, for the map's own tile, sprite and glyph requests on the
 * API origin. In the URL, not a header, so the browser sends them without a CORS preflight per tile.
 * Any other URL is returned unchanged. Never adds a secret key.
 */
export function withKeyParam(url: string): string {
  if (!isApiUrl(url)) return url;
  const key = currentSettings().apiKey;
  if (key === "" || isSecretKey(key)) return url;
  const parsed = new URL(url);
  parsed.searchParams.set(API_KEY_QUERY_PARAM, key);
  return parsed.toString();
}

/** GET [path] on the API and parse the JSON. Throws [RemaplyApiError] for API errors. */
export async function apiGet<T>(path: string, params: Record<string, QueryValue>, signal?: AbortSignal): Promise<T> {
  return JSON.parse(await getText(apiUrl(path, params), signal)) as T;
}

/**
 * GET an absolute URL and return the body. The key goes only to the API's origin. Retries network
 * errors, 5xx and 429 twice with backoff; never retries after [signal] aborts.
 */
export async function getText(url: string, signal?: AbortSignal): Promise<string> {
  const toApi = isApiUrl(url);
  const headers: Record<string, string> = { Accept: "application/json" };
  if (toApi) headers[API_KEY_HEADER] = requireUsableKey();

  for (let attempt = 0; ; attempt++) {
    let response: Response;
    try {
      response = await fetchWithTimeout(url, headers, signal);
    } catch (error) {
      if (isAbort(error, signal) || attempt >= MAX_RETRIES) throw error;
      await delay(retryDelay(attempt), signal);
      continue;
    }
    if (response.ok) return readCapped(response);
    if ((response.status >= 500 || response.status === 429) && attempt < MAX_RETRIES) {
      await response.body?.cancel().catch(() => undefined);
      await delay(retryDelay(attempt), signal);
      continue;
    }
    throw await toApiError(response);
  }
}

/** GET [url] and report only whether it answered with success, for the glyph check. */
export async function isReachable(url: string, signal?: AbortSignal): Promise<boolean> {
  try {
    const response = await fetchWithTimeout(withKeyParam(url), {}, signal);
    await response.body?.cancel().catch(() => undefined);
    return response.ok;
  } catch (error) {
    if (isAbort(error, signal)) throw error;
    return false;
  }
}

async function fetchWithTimeout(url: string, headers: Record<string, string>, signal?: AbortSignal): Promise<Response> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(new DOMException("The request timed out.", "TimeoutError")), REQUEST_TIMEOUT_MS);
  const onAbort = () => controller.abort(signal?.reason);
  if (signal?.aborted) onAbort();
  else signal?.addEventListener("abort", onAbort, { once: true });
  try {
    return await fetch(url, {
      headers,
      signal: controller.signal,
      // No cookies or HTTP auth: the API key is the only credential.
      credentials: "omit",
      // Partner pages should not leak their path to the API.
      referrerPolicy: "strict-origin-when-cross-origin",
    });
  } finally {
    clearTimeout(timer);
    signal?.removeEventListener("abort", onAbort);
  }
}

/** The body, at most MAX_RESPONSE_BYTES: a larger one fails with `response_too_large`. */
async function readCapped(response: Response): Promise<string> {
  const tooLarge = () => new RemaplyApiError(response.status, "response_too_large", `Response larger than ${MAX_RESPONSE_BYTES} bytes`);
  const length = Number(response.headers.get("Content-Length"));
  if (Number.isFinite(length) && length > MAX_RESPONSE_BYTES) {
    await response.body?.cancel().catch(() => undefined);
    throw tooLarge();
  }
  if (!response.body) {
    const text = await response.text();
    if (text.length > MAX_RESPONSE_BYTES) throw tooLarge();
    return text;
  }
  const reader = response.body.getReader();
  const chunks: Uint8Array[] = [];
  let total = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.byteLength;
    if (total > MAX_RESPONSE_BYTES) {
      await reader.cancel().catch(() => undefined);
      throw tooLarge();
    }
    chunks.push(value);
  }
  const bytes = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return new TextDecoder().decode(bytes);
}

/** `{"error": {"code": ..., "message": ...}}`, else `http_error`. */
async function toApiError(response: Response): Promise<RemaplyApiError> {
  try {
    const body = JSON.parse(await readCapped(response)) as { error?: { code?: unknown; message?: unknown } };
    const code = body.error?.code;
    if (typeof code === "string") {
      const message = typeof body.error?.message === "string" ? body.error.message : "";
      return new RemaplyApiError(response.status, code, message);
    }
  } catch {
    // Not JSON: fall through.
  }
  return new RemaplyApiError(response.status, "http_error", `HTTP ${response.status}`);
}

function retryDelay(attempt: number): number {
  return Math.min(1000 * 2 ** attempt, MAX_RETRY_DELAY_MS);
}

function isAbort(error: unknown, signal?: AbortSignal): boolean {
  return signal?.aborted === true || (error instanceof DOMException && error.name === "AbortError");
}

function delay(ms: number, signal?: AbortSignal): Promise<void> {
  return new Promise((resolve, reject) => {
    if (signal?.aborted) return reject(signal.reason);
    const timer = setTimeout(() => {
      signal?.removeEventListener("abort", onAbort);
      resolve();
    }, ms);
    const onAbort = () => {
      clearTimeout(timer);
      reject(signal?.reason);
    };
    signal?.addEventListener("abort", onAbort, { once: true });
  });
}

// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

/**
 * An error from the Remaply API: `{"error": {"code": ..., "message": ...}}`.
 *
 * `code` is stable, for code to check (`scope_not_allowed`, `route_not_found`...). `message` is
 * written for developers: show `userMessage`, or your own copy for the code, to users.
 */
export class RemaplyApiError extends Error {
  override readonly name = "RemaplyApiError";

  constructor(
    /** HTTP status; 0 when the SDK refused to send the request (`missing_api_key`, `secret_api_key`). */
    readonly status: number,
    readonly code: string,
    message: string,
  ) {
    super(message);
  }

  /** Copy fit to show to a user. */
  get userMessage(): string {
    return apiKeyErrorMessage(this) ?? "Something went wrong. Please try again.";
  }
}

/** Copy for the key errors every endpoint can return. Null for any other error. */
export function apiKeyErrorMessage(error: unknown): string | null {
  if (!(error instanceof RemaplyApiError)) return null;
  switch (error.code) {
    case "missing_api_key":
      return "The Remaply API key is missing. Call configure({ apiKey }) first.";
    case "secret_api_key":
      return "A secret Remaply API key (rmp_sk_) cannot be used on a website. Use a publishable rmp_pk_ key.";
    case "invalid_api_key":
      return "The Remaply API key is not valid.";
    case "api_key_restricted":
      return "This website is not allowed to use the API key. Add its origin to the key in Remaply Console.";
    default:
      return null;
  }
}

function isAbortError(error: unknown): boolean {
  return error instanceof DOMException && (error.name === "AbortError" || error.name === "TimeoutError");
}

function genericMessage(error: unknown, fallback: string): string {
  if (error instanceof DOMException && error.name === "TimeoutError") return "The request took too long. Check your connection and try again.";
  if (error instanceof TypeError) return "Could not reach Remaply. Check your connection and try again.";
  return fallback;
}

/**
 * Copy for a failed search. [scope]: the API key scope the request needs: `search` (default),
 * `geocode` for `nearby()` and `nearbyInArea()`, `autocomplete` for `autocomplete()`.
 */
export function searchErrorMessage(error: unknown, scope: "search" | "geocode" | "autocomplete" = "search"): string {
  if (error instanceof RemaplyApiError) {
    if (error.code === "scope_not_allowed") return `The API key has no ${scope} scope. Add it in Remaply Console.`;
    if (error.code === "area_not_found") return "This area is no longer available. Search for it again.";
    if (error.code === "search_unavailable") return "Search is unavailable right now. Try again shortly.";
    return apiKeyErrorMessage(error) ?? "Search failed. Please try again.";
  }
  return genericMessage(error, "Search failed. Please try again.");
}

/** Copy for a failed route request. */
export function directionsErrorMessage(error: unknown): string {
  if (error instanceof RemaplyApiError) {
    switch (error.code) {
      case "scope_not_allowed":
        return "The API key has no routing scope. Add it in Remaply Console.";
      case "route_not_found":
        return "No route connects these places for this way of travelling.";
      case "point_not_on_road":
        return "A start or destination is too far from a road. Pick a point closer to one.";
      case "route_too_long":
        return "This route is too long for this way of travelling.";
      case "routing_unavailable":
        return "Directions are unavailable right now. Try again shortly.";
      default:
        return apiKeyErrorMessage(error) ?? "Could not get directions. Please try again.";
    }
  }
  return genericMessage(error, "Could not get directions. Please try again.");
}

/** True for a request cancelled through its AbortSignal: not an error to show. */
export function isCancelled(error: unknown): boolean {
  return isAbortError(error) && !(error instanceof DOMException && error.name === "TimeoutError");
}

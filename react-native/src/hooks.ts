// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import { useCallback, useEffect, useRef, useState } from 'react';
import { RemaplyError } from './errors';
import type { AutocompleteOptions, RouteOptions, SearchOptions } from './requests';
import { autocomplete, route, search } from './sdk';
import type { LatLon, Place, Route, Suggestion } from './types';
import { DEFAULT_TRAVEL_PROFILE } from './travelProfiles';

export interface SearchResult {
  results: Place[];
  isLoading: boolean;
  /** Null when the last search worked. Show `error.message`. */
  error: RemaplyError | null;
}

/**
 * Search as the user types: waits `debounceMs` (default 250) after the last change, and drops
 * answers to older queries. An empty query clears the results.
 *
 * ```tsx
 * const [query, setQuery] = useState('');
 * const { results, isLoading } = useSearch(query, { near: mapCenter });
 * ```
 *
 * `near` is read when the query changes, so moving the map does not search again.
 */
export function useSearch(
  query: string,
  options: SearchOptions & { debounceMs?: number } = {}
): SearchResult {
  const { debounceMs, near, ...filter } = options;
  return useTyped(query, debounceMs, JSON.stringify(filter), (text) =>
    search(text, { ...filter, near })
  );
}

export interface AutocompleteResult {
  suggestions: Suggestion[];
  isLoading: boolean;
  /** Null when the last request worked. Show `error.message`. */
  error: RemaplyError | null;
}

/**
 * Suggestions (categories and places) as the user types; debounced like `useSearch`. The key needs
 * the `autocomplete` scope. See `autocomplete()` for what to do when one is tapped.
 *
 * ```tsx
 * const { suggestions } = useAutocomplete(query, { near: mapCenter });
 * ```
 *
 * `near` is read when the query changes, so moving the map does not ask again.
 */
export function useAutocomplete(
  query: string,
  options: AutocompleteOptions & { debounceMs?: number } = {}
): AutocompleteResult {
  const { debounceMs, near, ...filter } = options;
  const { results, isLoading, error } = useTyped(
    query,
    debounceMs,
    JSON.stringify(filter),
    (text) => autocomplete(text, { ...filter, near })
  );
  return { suggestions: results, isLoading, error };
}

/** `request` for `query` once typing pauses, and again when `key` changes. The latest `request` is used. */
function useTyped<T>(
  query: string,
  debounceMs: number = 250,
  key: string,
  request: (text: string) => Promise<T[]>
): { results: T[]; isLoading: boolean; error: RemaplyError | null } {
  const latest = useRef(request);
  latest.current = request;
  const [state, setState] = useState<{
    results: T[];
    isLoading: boolean;
    error: RemaplyError | null;
  }>({ results: [], isLoading: false, error: null });

  useEffect(() => {
    const text = query.trim();
    if (text === '') {
      setState({ results: [], isLoading: false, error: null });
      return undefined;
    }
    let current = true;
    // Loading from the first key press, so "no results" does not flash during the debounce.
    setState((s) => ({ ...s, isLoading: true, error: null }));
    const timer = setTimeout(() => {
      latest
        .current(text)
        .then((results) => current && setState({ results, isLoading: false, error: null }))
        .catch(
          (e: unknown) =>
            current &&
            setState({
              results: [],
              isLoading: false,
              error: e instanceof RemaplyError ? e : new RemaplyError('request_failed', String(e)),
            })
        );
    }, debounceMs);
    return () => {
      current = false;
      clearTimeout(timer);
    };
  }, [query, key, debounceMs]);

  return state;
}

export interface DirectionsResult {
  /** The best route first, then alternatives. */
  routes: Route[];
  isLoading: boolean;
  error: RemaplyError | null;
  /** Ask again, e.g. after an error. */
  retry: () => void;
}

/**
 * Routes through `points` (start, stops, destination), fetched again whenever they or the options
 * change. Null or fewer than two points: no routes.
 *
 * ```tsx
 * const { routes } = useDirections(start && place ? [start, place.location] : null, { alternatives: 2 });
 * ```
 */
export function useDirections(
  points: readonly LatLon[] | null,
  options: RouteOptions = {}
): DirectionsResult {
  const { profile = DEFAULT_TRAVEL_PROFILE, alternatives = 0 } = options;
  const key = points && points.length >= 2 ? JSON.stringify(points) : null;
  const [attempt, setAttempt] = useState(0);
  const [state, setState] = useState<Omit<DirectionsResult, 'retry'>>({
    routes: [],
    isLoading: false,
    error: null,
  });

  useEffect(() => {
    if (key === null) {
      setState({ routes: [], isLoading: false, error: null });
      return undefined;
    }
    let current = true;
    // The old routes stay while the new ones load, instead of flashing an empty map.
    setState((s) => ({ ...s, isLoading: true, error: null }));
    route(JSON.parse(key) as LatLon[], { profile, alternatives })
      .then((routes) => current && setState({ routes, isLoading: false, error: null }))
      .catch(
        (e: unknown) =>
          current &&
          setState({
            routes: [],
            isLoading: false,
            error: e instanceof RemaplyError ? e : new RemaplyError('request_failed', String(e)),
          })
      );
    return () => {
      current = false;
    };
  }, [key, profile, alternatives, attempt]);

  const retry = useCallback(() => setAttempt((n) => n + 1), []);
  return { ...state, retry };
}

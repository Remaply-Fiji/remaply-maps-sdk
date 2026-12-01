// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import type { NavigationProgress } from './types';

/** The navigation state from a native event; null when the JSON is not one. */
export function parseProgress(json: string): NavigationProgress | null {
  try {
    const value = JSON.parse(json) as Partial<NavigationProgress> | null;
    if (!value || typeof value.status !== 'string') return null;
    return value as NavigationProgress;
  } catch {
    return null;
  }
}

/** True when the session has just started looking for a new route. */
export function startedRerouting(
  previous: NavigationProgress | null,
  next: NavigationProgress
): boolean {
  return next.status === 'rerouting' && previous?.status !== 'rerouting';
}

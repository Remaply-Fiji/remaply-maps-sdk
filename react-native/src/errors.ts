// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

/**
 * A failed SDK call. `code` is the Remaply API's error code when the API answered
 * (`scope_not_allowed`, `route_not_found`, `missing_api_key`...), else `request_failed` (offline,
 * timeout) or `invalid_request`. `message` is copy fit to show to a user.
 */
export class RemaplyError extends Error {
  override readonly name = 'RemaplyError';

  constructor(
    readonly code: string,
    message: string
  ) {
    super(message);
  }

  /** Copy fit to show to a user (the same as `message`). */
  get userMessage(): string {
    return this.message;
  }
}

/** The native module rejects with `{code, message}`; this turns that into a RemaplyError. */
export function toRemaplyError(error: unknown, fallback: string): RemaplyError {
  if (error instanceof RemaplyError) return error;
  const e = error as { code?: unknown; message?: unknown } | null;
  const code = typeof e?.code === 'string' && e.code !== '' ? e.code : 'request_failed';
  const message = typeof e?.message === 'string' && e.message !== '' ? e.message : fallback;
  return new RemaplyError(code, message);
}

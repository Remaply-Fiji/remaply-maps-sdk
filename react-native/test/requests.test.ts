// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import { describe, expect, it } from 'vitest';
import { RemaplyError, toRemaplyError } from '../src/errors';
import {
  autocompleteRequest,
  nearbyInAreaRequest,
  nearbyRequest,
  parseList,
  routeRequest,
  searchRequest,
} from '../src/requests';

const suva = { lat: -18.1416, lon: 178.4419 };
const cwm = { lat: -18.1351, lon: 178.4351 };

describe('searchRequest', () => {
  it('trims the query and keeps the bias point', () => {
    expect(JSON.parse(searchRequest('  hospital ', { near: suva, limit: 5 }))).toEqual({
      query: 'hospital',
      near: suva,
      limit: 5,
    });
  });

  it('defaults to 10 results and no bias', () => {
    expect(JSON.parse(searchRequest('cafe'))).toEqual({ query: 'cafe', near: null, limit: 10 });
  });

  it('sends the filters that are set', () => {
    const options = { near: suva, area: 'a-1', categories: ['hotel'], radiusM: 500, country: 'FJ' };
    expect(JSON.parse(searchRequest('inn', options))).toEqual({
      query: 'inn',
      near: suva,
      limit: 10,
      area: 'a-1',
      categories: ['hotel'],
      radius_m: 500,
      country: 'FJ',
    });
    expect(() => searchRequest('inn', { radiusM: 500 })).toThrow(/radiusM needs near/);
  });

  it('rejects a bad point or limit before reaching native code', () => {
    expect(() => searchRequest('x', { near: { lat: 120, lon: 0 } })).toThrow(RemaplyError);
    expect(() => searchRequest('x', { limit: 0 })).toThrow(/limit/);
    expect(() => searchRequest('x', { near: { lat: NaN, lon: 1 } })).toThrow(/near/);
  });
});

describe('nearbyRequest', () => {
  it('uses the API defaults', () => {
    expect(JSON.parse(nearbyRequest(suva))).toEqual({
      near: suva,
      categories: [],
      radius_m: 5000,
      limit: 20,
    });
  });

  it('enforces the API limits', () => {
    expect(() => nearbyRequest(suva, { radiusM: 150_001 })).toThrow(/radiusM/);
    expect(() => nearbyRequest(suva, { limit: 51 })).toThrow(/limit/);
    const r = JSON.parse(nearbyRequest(suva, { categories: ['atm'], radiusM: 100, limit: 1 }));
    expect(r).toMatchObject({ categories: ['atm'], radius_m: 100, limit: 1 });
  });
});

describe('autocompleteRequest', () => {
  it('trims the text and gives at most 10 suggestions', () => {
    expect(JSON.parse(autocompleteRequest(' pharmacy in lab ', { near: suva }))).toEqual({
      query: 'pharmacy in lab',
      near: suva,
      country: null,
      limit: 6,
    });
    expect(() => autocompleteRequest('x', { limit: 11 })).toThrow(/limit/);
  });
});

describe('nearbyInAreaRequest', () => {
  it('needs an area, not a point', () => {
    expect(JSON.parse(nearbyInAreaRequest('labasa-id', { categories: ['pharmacy'] }))).toEqual({
      area: 'labasa-id',
      near: null,
      categories: ['pharmacy'],
      limit: 20,
    });
    expect(() => nearbyInAreaRequest('')).toThrow(/areaId/);
  });
});

describe('routeRequest', () => {
  it('sends points, profile and alternatives', () => {
    expect(JSON.parse(routeRequest([suva, cwm], { profile: 'foot', alternatives: 5 }))).toEqual({
      points: [suva, cwm],
      profile: 'foot',
      alternatives: 2,
    });
  });

  it('drops alternatives with stops, as the API only gives them between two points', () => {
    const r = JSON.parse(routeRequest([suva, cwm, suva], { alternatives: 2 }));
    expect(r.alternatives).toBe(0);
    expect(r.profile).toBe('car');
  });

  it('needs 2 to 10 valid points and a known profile', () => {
    expect(() => routeRequest([suva])).toThrow(/2 to 10 points/);
    expect(() => routeRequest(Array(11).fill(suva))).toThrow(/2 to 10 points/);
    expect(() => routeRequest([suva, { lat: 0, lon: 200 }])).toThrow(/points\[1\]/);
    // @ts-expect-error: not a profile
    expect(() => routeRequest([suva, cwm], { profile: 'boat' })).toThrow(/profile/);
    try {
      routeRequest([suva]);
    } catch (e) {
      expect((e as RemaplyError).code).toBe('invalid_request');
    }
  });
});

describe('errors', () => {
  it('turns a native rejection into a RemaplyError with its code and copy', () => {
    const e = toRemaplyError(
      { code: 'route_not_found', message: 'No route connects these places.' },
      'fallback'
    );
    expect(e).toBeInstanceOf(RemaplyError);
    expect(e.code).toBe('route_not_found');
    expect(e.userMessage).toBe('No route connects these places.');
  });

  it('falls back for unknown errors', () => {
    const e = toRemaplyError(new Error(''), 'Search failed. Please try again.');
    expect(e.code).toBe('request_failed');
    expect(e.message).toBe('Search failed. Please try again.');
    expect(toRemaplyError(null, 'x').message).toBe('x');
  });

  it('rejects answers that are not lists', () => {
    expect(parseList('[1,2]')).toEqual([1, 2]);
    expect(() => parseList('{}')).toThrow(RemaplyError);
  });
});

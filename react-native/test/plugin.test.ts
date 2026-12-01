// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

import { describe, expect, it } from 'vitest';
import { apiKeyPlaceholderBlock, raiseVersion, setApiKeyPlaceholder } from '../plugin/src/helpers';

const gradle = `android {
    namespace "com.example"
    defaultConfig {
        applicationId "com.example"
        minSdkVersion rootProject.ext.minSdkVersion
    }
}
`;

describe('setApiKeyPlaceholder', () => {
  it('adds the placeholder at the top of defaultConfig, from the environment first', () => {
    const out = setApiKeyPlaceholder(gradle, apiKeyPlaceholderBlock('rmp_pk_abc'));
    expect(out).toContain(
      'manifestPlaceholders += [REMAPLY_API_KEY: (System.getenv("REMAPLY_API_KEY") ?: "rmp_pk_abc")]'
    );
    expect(out.indexOf('manifestPlaceholders')).toBeGreaterThan(out.indexOf('defaultConfig {'));
    expect(out.indexOf('manifestPlaceholders')).toBeLessThan(out.indexOf('applicationId'));
  });

  it('replaces its own block when run again', () => {
    const once = setApiKeyPlaceholder(gradle, apiKeyPlaceholderBlock('rmp_pk_old'));
    const twice = setApiKeyPlaceholder(once, apiKeyPlaceholderBlock('rmp_pk_new'));
    expect(twice).not.toContain('rmp_pk_old');
    expect(twice.match(/manifestPlaceholders/g)).toHaveLength(1);
  });

  it('uses an empty key without one, so the build still works', () => {
    expect(apiKeyPlaceholderBlock(undefined)).toContain('?: "")]');
  });

  it('escapes the key for Groovy', () => {
    expect(apiKeyPlaceholderBlock('a"b')).toContain('?: "a\\"b")]');
  });

  it('fails clearly without defaultConfig', () => {
    expect(() => setApiKeyPlaceholder('android {}', apiKeyPlaceholderBlock('x'))).toThrow(
      /defaultConfig/
    );
  });
});

describe('raiseVersion', () => {
  it('keeps the higher version', () => {
    expect(raiseVersion('24', '26')).toBe('26');
    expect(raiseVersion('28', '26')).toBe('28');
    expect(raiseVersion(undefined, '26')).toBe('26');
    expect(raiseVersion('15.1', '16.0')).toBe('16.0');
    expect(raiseVersion('16.4', '16.0')).toBe('16.4');
    expect(raiseVersion('17', '16.0')).toBe('17');
    expect(raiseVersion('16', '16.0')).toBe('16');
    expect(raiseVersion('latest', '16.0')).toBe('16.0');
  });
});

// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.reactnative;

import com.facebook.react.bridge.Promise;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.bridge.ReactContextBaseJavaModule;

/**
 * The old architecture's stand-in for the class codegen generates from src/specs/NativeRemaplyMaps.ts
 * under the New Architecture. Keep the two in step.
 */
public abstract class NativeRemaplyMapsSpec extends ReactContextBaseJavaModule {
  public NativeRemaplyMapsSpec(ReactApplicationContext context) {
    super(context);
  }

  public abstract String getVersion();

  public abstract boolean isConfigured();

  public abstract void configure(String apiKey, String apiBaseUrl, Promise promise);

  public abstract void search(String requestJson, Promise promise);

  public abstract void nearby(String requestJson, Promise promise);

  public abstract void autocomplete(String requestJson, Promise promise);

  public abstract void categories(Promise promise);

  public abstract void areaOutline(String areaId, Promise promise);

  public abstract void route(String requestJson, Promise promise);

  public abstract void requestLocationPermission(Promise promise);
}

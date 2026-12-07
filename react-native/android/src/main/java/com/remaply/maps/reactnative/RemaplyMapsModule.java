// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.reactnative;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import com.facebook.react.bridge.Promise;
import com.facebook.react.bridge.ReactApplicationContext;
import com.facebook.react.bridge.ReactMethod;
import com.facebook.react.modules.core.PermissionAwareActivity;
import com.remaply.maps.Remaply;
import com.remaply.maps.bridge.BridgeCallback;
import com.remaply.maps.bridge.RemaplyBridge;

/**
 * Search, directions and configuration. The SDK's RemaplyBridge decodes the JSON requests and
 * encodes the answers, the same on Android and iOS.
 */
public class RemaplyMapsModule extends NativeRemaplyMapsSpec {
  public static final String NAME = "RNRemaplyMaps";
  private static final int PERMISSION_REQUEST_CODE = 0x524d; // "RM"
  private static final String[] LOCATION_PERMISSIONS = {
    Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
  };

  public RemaplyMapsModule(ReactApplicationContext context) {
    super(context);
  }

  @NonNull
  @Override
  public String getName() {
    return NAME;
  }

  @ReactMethod(isBlockingSynchronousMethod = true)
  @Override
  public String getVersion() {
    return Remaply.INSTANCE.getVersion();
  }

  @ReactMethod(isBlockingSynchronousMethod = true)
  @Override
  public boolean isConfigured() {
    return Remaply.INSTANCE.isConfigured();
  }

  @ReactMethod
  @Override
  public void configure(String apiKey, String apiBaseUrl, Promise promise) {
    try {
      String base = apiBaseUrl == null || apiBaseUrl.isEmpty() ? Remaply.DEFAULT_API_BASE_URL : apiBaseUrl;
      Remaply.INSTANCE.configure(apiKey, base);
      promise.resolve(null);
    } catch (IllegalArgumentException e) {
      // The SDK's own message: "apiBaseUrl must be https://..." Written for developers, which this is.
      promise.reject("invalid_request", e.getMessage());
    }
  }

  @ReactMethod
  @Override
  public void search(String requestJson, Promise promise) {
    RemaplyBridge.INSTANCE.search(requestJson, callback(promise));
  }

  @ReactMethod
  @Override
  public void nearby(String requestJson, Promise promise) {
    RemaplyBridge.INSTANCE.nearby(requestJson, callback(promise));
  }

  @ReactMethod
  @Override
  public void autocomplete(String requestJson, Promise promise) {
    RemaplyBridge.INSTANCE.autocomplete(requestJson, callback(promise));
  }

  @ReactMethod
  @Override
  public void categories(Promise promise) {
    RemaplyBridge.INSTANCE.categories(callback(promise));
  }

  @ReactMethod
  @Override
  public void areaOutline(String areaId, Promise promise) {
    RemaplyBridge.INSTANCE.areaOutline(areaId, callback(promise));
  }

  @ReactMethod
  @Override
  public void route(String requestJson, Promise promise) {
    RemaplyBridge.INSTANCE.route(requestJson, callback(promise));
  }

  @ReactMethod
  @Override
  public void requestLocationPermission(Promise promise) {
    ReactApplicationContext context = getReactApplicationContext();
    if (hasLocationPermission()) {
      promise.resolve(true);
      return;
    }
    Activity activity = context.getCurrentActivity();
    if (!(activity instanceof PermissionAwareActivity)) {
      promise.resolve(false);
      return;
    }
    ((PermissionAwareActivity) activity)
        .requestPermissions(
            LOCATION_PERMISSIONS,
            PERMISSION_REQUEST_CODE,
            (requestCode, permissions, results) -> {
              if (requestCode != PERMISSION_REQUEST_CODE) return false;
              promise.resolve(hasLocationPermission());
              return true;
            });
  }

  private boolean hasLocationPermission() {
    for (String permission : LOCATION_PERMISSIONS) {
      if (ContextCompat.checkSelfPermission(getReactApplicationContext(), permission)
          == PackageManager.PERMISSION_GRANTED) {
        return true;
      }
    }
    return false;
  }

  private static BridgeCallback callback(Promise promise) {
    return new BridgeCallback() {
      @Override
      public void onSuccess(@NonNull String json) {
        promise.resolve(json);
      }

      @Override
      public void onError(@NonNull String code, @NonNull String message) {
        promise.reject(code, message);
      }
    };
  }
}

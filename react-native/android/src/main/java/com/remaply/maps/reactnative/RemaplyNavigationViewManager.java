// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.reactnative;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.facebook.react.common.MapBuilder;
import com.facebook.react.uimanager.SimpleViewManager;
import com.facebook.react.uimanager.ThemedReactContext;
import com.facebook.react.uimanager.annotations.ReactProp;
import java.util.HashMap;
import java.util.Map;

/** `RNRemaplyNavigationView`: see src/specs/RemaplyNavigationViewNativeComponent.ts. */
public class RemaplyNavigationViewManager extends SimpleViewManager<RemaplyNavigationHostView> {
  static final String NAME = "RNRemaplyNavigationView";

  @NonNull
  @Override
  public String getName() {
    return NAME;
  }

  @NonNull
  @Override
  protected RemaplyNavigationHostView createViewInstance(@NonNull ThemedReactContext context) {
    return new RemaplyNavigationHostView(context);
  }

  @Override
  public void onDropViewInstance(@NonNull RemaplyNavigationHostView view) {
    super.onDropViewInstance(view);
    view.dispose();
  }

  @ReactProp(name = "tripJson")
  public void setTripJson(RemaplyNavigationHostView view, @Nullable String json) {
    view.tripJson = json;
  }

  @ReactProp(name = "profile")
  public void setProfile(RemaplyNavigationHostView view, @Nullable String profile) {
    view.profile = profile;
  }

  @ReactProp(name = "simulate", defaultBoolean = false)
  public void setSimulate(RemaplyNavigationHostView view, boolean simulate) {
    view.simulate = simulate;
  }

  @ReactProp(name = "backgroundNavigation", defaultBoolean = true)
  public void setBackgroundNavigation(RemaplyNavigationHostView view, boolean background) {
    // Read when navigation starts, after this update's props.
    view.setBackgroundNavigation(background);
  }

  @Override
  protected void onAfterUpdateTransaction(@NonNull RemaplyNavigationHostView view) {
    super.onAfterUpdateTransaction(view);
    view.startIfReady();
  }

  @Nullable
  @Override
  public Map<String, Object> getExportedCustomDirectEventTypeConstants() {
    Map<String, Object> events = new HashMap<>();
    events.put("topExit", MapBuilder.of("registrationName", "onExit"));
    events.put("topArrive", MapBuilder.of("registrationName", "onArrive"));
    events.put("topStateChange", MapBuilder.of("registrationName", "onStateChange"));
    return events;
  }
}

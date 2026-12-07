// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.reactnative;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.facebook.react.bridge.ReadableArray;
import com.facebook.react.common.MapBuilder;
import com.facebook.react.uimanager.SimpleViewManager;
import com.facebook.react.uimanager.ThemedReactContext;
import com.facebook.react.uimanager.annotations.ReactProp;
import com.remaply.maps.bridge.RemaplyBridge;
import com.remaply.maps.geo.LatLon;
import com.remaply.maps.map.MapBounds;
import java.util.HashMap;
import java.util.Map;

/** `RNRemaplyMapView`: see src/specs/RemaplyMapViewNativeComponent.ts. */
public class RemaplyMapViewManager extends SimpleViewManager<RemaplyMapHostView> {
  static final String NAME = "RNRemaplyMapView";

  @NonNull
  @Override
  public String getName() {
    return NAME;
  }

  @NonNull
  @Override
  protected RemaplyMapHostView createViewInstance(@NonNull ThemedReactContext context) {
    return new RemaplyMapHostView(context);
  }

  @Override
  public void onDropViewInstance(@NonNull RemaplyMapHostView view) {
    super.onDropViewInstance(view);
    view.dispose();
  }

  @ReactProp(name = "markersJson")
  public void setMarkersJson(RemaplyMapHostView view, @Nullable String json) {
    view.setMarkers(RemaplyBridge.INSTANCE.decodeMarkers(json));
  }

  @ReactProp(name = "routesJson")
  public void setRoutesJson(RemaplyMapHostView view, @Nullable String json) {
    view.setRoutes(RemaplyBridge.INSTANCE.decodeMapRoutes(json));
  }

  @ReactProp(name = "areaOutlineId")
  public void setAreaOutlineId(RemaplyMapHostView view, @Nullable String areaId) {
    view.setAreaOutlineId(areaId);
  }

  @ReactProp(name = "showsUserLocation", defaultBoolean = false)
  public void setShowsUserLocation(RemaplyMapHostView view, boolean shows) {
    view.setShowsUserLocation(shows);
  }

  @ReactProp(name = "initialLat", defaultDouble = 0)
  public void setInitialLat(RemaplyMapHostView view, double value) {
    view.setInitialCamera(value, Double.NaN, Double.NaN);
  }

  @ReactProp(name = "initialLon", defaultDouble = 0)
  public void setInitialLon(RemaplyMapHostView view, double value) {
    view.setInitialCamera(Double.NaN, value, Double.NaN);
  }

  @ReactProp(name = "initialZoom", defaultDouble = -1)
  public void setInitialZoom(RemaplyMapHostView view, double value) {
    view.setInitialCamera(Double.NaN, Double.NaN, value);
  }

  @ReactProp(name = "insetLeft", defaultDouble = 0)
  public void setInsetLeft(RemaplyMapHostView view, double value) {
    view.setInset(0, (float) value);
  }

  @ReactProp(name = "insetTop", defaultDouble = 0)
  public void setInsetTop(RemaplyMapHostView view, double value) {
    view.setInset(1, (float) value);
  }

  @ReactProp(name = "insetRight", defaultDouble = 0)
  public void setInsetRight(RemaplyMapHostView view, double value) {
    view.setInset(2, (float) value);
  }

  @ReactProp(name = "insetBottom", defaultDouble = 0)
  public void setInsetBottom(RemaplyMapHostView view, double value) {
    view.setInset(3, (float) value);
  }

  @Override
  public void receiveCommand(
      @NonNull RemaplyMapHostView view, @NonNull String command, @Nullable ReadableArray args) {
    if (args == null) return;
    switch (command) {
      case "flyTo":
        double zoom = args.getDouble(2);
        view.flyTo(new LatLon(args.getDouble(0), args.getDouble(1)), zoom < 0 ? null : zoom);
        break;
      case "fitBounds":
        view.fitBounds(new MapBounds(args.getDouble(0), args.getDouble(1), args.getDouble(2), args.getDouble(3)));
        break;
      default:
        break;
    }
  }

  @Nullable
  @Override
  public Map<String, Object> getExportedCustomBubblingEventTypeConstants() {
    Map<String, Object> events = new HashMap<>();
    events.put(
        "topMapPress",
        MapBuilder.of("phasedRegistrationNames", MapBuilder.of("bubbled", "onMapPress", "captured", "onMapPressCapture")));
    return events;
  }

  @Nullable
  @Override
  public Map<String, Object> getExportedCustomDirectEventTypeConstants() {
    Map<String, Object> events = new HashMap<>();
    events.put("topMapLongPress", MapBuilder.of("registrationName", "onMapLongPress"));
    events.put("topMarkerPress", MapBuilder.of("registrationName", "onMarkerPress"));
    events.put("topRoutePress", MapBuilder.of("registrationName", "onRoutePress"));
    events.put("topCameraIdle", MapBuilder.of("registrationName", "onCameraIdle"));
    events.put("topUserGesture", MapBuilder.of("registrationName", "onUserGesture"));
    return events;
  }
}

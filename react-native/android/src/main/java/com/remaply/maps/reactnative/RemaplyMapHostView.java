// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.reactnative;

import android.annotation.SuppressLint;
import androidx.annotation.NonNull;
import com.facebook.react.bridge.Arguments;
import com.facebook.react.bridge.WritableMap;
import com.facebook.react.uimanager.ThemedReactContext;
import com.remaply.maps.compose.RemaplyMapAndroidView;
import com.remaply.maps.geo.LatLon;
import com.remaply.maps.map.MapCamera;

/** The SDK's map view, laid out by React Native and reporting to JavaScript. */
@SuppressLint("ViewConstructor")
public class RemaplyMapHostView extends RemaplyMapAndroidView implements RemaplyMapAndroidView.Listener {
  private double initialLat;
  private double initialLon;
  private double initialZoom = -1;
  private final float[] insets = new float[4]; // left, top, right, bottom

  public RemaplyMapHostView(ThemedReactContext context) {
    super(context, null, RemaplyEvent.activityOf(context));
    setListener(this);
  }

  void setInitialCamera(double lat, double lon, double zoom) {
    initialLat = Double.isNaN(lat) ? initialLat : lat;
    initialLon = Double.isNaN(lon) ? initialLon : lon;
    initialZoom = Double.isNaN(zoom) ? initialZoom : zoom;
    // A negative zoom keeps the SDK's default camera.
    if (initialZoom >= 0) {
      setInitialCamera(new MapCamera(new LatLon(initialLat, initialLon), initialZoom, 0.0, 0.0));
    }
  }

  void setInset(int edge, float value) {
    insets[edge] = value;
    setContentPadding(insets[0], insets[1], insets[2], insets[3]);
  }

  @Override
  public void onMapClick(@NonNull LatLon location) {
    RemaplyEvent.dispatch(this, "topMapPress", coordinate(location));
  }

  @Override
  public void onMapLongClick(@NonNull LatLon location) {
    RemaplyEvent.dispatch(this, "topMapLongPress", coordinate(location));
  }

  @Override
  public void onMarkerClick(@NonNull String id) {
    RemaplyEvent.dispatch(this, "topMarkerPress", idMap(id));
  }

  @Override
  public void onRouteClick(@NonNull String id) {
    RemaplyEvent.dispatch(this, "topRoutePress", idMap(id));
  }

  @Override
  public void onCameraIdle(@NonNull MapCamera camera) {
    WritableMap data = Arguments.createMap();
    data.putDouble("lat", camera.getCenter().getLat());
    data.putDouble("lon", camera.getCenter().getLon());
    data.putDouble("zoom", camera.getZoom());
    data.putDouble("bearing", camera.getBearing());
    data.putDouble("pitch", camera.getPitch());
    RemaplyEvent.dispatch(this, "topCameraIdle", data);
  }

  @Override
  public void onUserGesture() {
    RemaplyEvent.dispatch(this, "topUserGesture", Arguments.createMap());
  }

  private static WritableMap coordinate(LatLon location) {
    WritableMap data = Arguments.createMap();
    data.putDouble("lat", location.getLat());
    data.putDouble("lon", location.getLon());
    return data;
  }

  private static WritableMap idMap(String id) {
    WritableMap data = Arguments.createMap();
    data.putString("id", id);
    return data;
  }

  // React Native lays out its views itself and ignores layout requests from inside them, so the
  // map (added by Compose after the first layout) would never get a size. Lay out again here.
  private final Runnable measureAndLayout =
      () -> {
        measure(
            MeasureSpec.makeMeasureSpec(getWidth(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(getHeight(), MeasureSpec.EXACTLY));
        layout(getLeft(), getTop(), getRight(), getBottom());
      };

  @Override
  public void requestLayout() {
    super.requestLayout();
    post(measureAndLayout);
  }
}

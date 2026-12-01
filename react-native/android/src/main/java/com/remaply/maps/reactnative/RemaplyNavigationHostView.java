// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.reactnative;

import android.annotation.SuppressLint;
import android.util.Log;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.facebook.react.bridge.Arguments;
import com.facebook.react.bridge.WritableMap;
import com.facebook.react.uimanager.ThemedReactContext;
import com.remaply.maps.bridge.RemaplyBridge;
import com.remaply.maps.compose.RemaplyNavigationAndroidView;
import com.remaply.maps.directions.Route;
import com.remaply.maps.directions.TravelProfile;
import com.remaply.maps.directions.Waypoint;
import com.remaply.maps.geo.LatLon;
import com.remaply.maps.navigation.NavigationState;
import java.util.List;
import org.json.JSONObject;

/** The SDK's navigation screen, started once its props have arrived, reporting to JavaScript. */
@SuppressLint("ViewConstructor")
public class RemaplyNavigationHostView extends RemaplyNavigationAndroidView
    implements RemaplyNavigationAndroidView.Listener {
  private static final String TAG = "RemaplyMaps";

  @Nullable String tripJson;
  @Nullable String profile;
  boolean simulate;
  private boolean started;

  public RemaplyNavigationHostView(ThemedReactContext context) {
    super(context, null, RemaplyEvent.activityOf(context));
    setListener(this);
  }

  /** After the props of an update: the first time the trip is there, navigation starts. */
  void startIfReady() {
    if (started || tripJson == null || tripJson.isEmpty()) return;
    started = true;
    RemaplyBridge bridge = RemaplyBridge.INSTANCE;
    TravelProfile travel = bridge.travelProfile(profile);
    try {
      JSONObject trip = new JSONObject(tripJson);
      if (trip.has("route") && !trip.isNull("route")) {
        Route route = bridge.decodeRoute(trip.getJSONObject("route").toString());
        List<Waypoint> waypoints = bridge.decodeWaypoints(trip.getJSONArray("waypoints").toString());
        start(route, waypoints, travel, simulate);
      } else {
        JSONObject destination = trip.getJSONObject("destination");
        Waypoint waypoint = bridge.decodeWaypoints("[" + destination + "]").get(0);
        LatLon origin = null;
        if (trip.has("origin") && !trip.isNull("origin")) {
          JSONObject o = trip.getJSONObject("origin");
          origin = new LatLon(o.getDouble("lat"), o.getDouble("lon"));
        }
        start(waypoint, origin, travel, simulate);
      }
    } catch (Exception e) {
      // The JS component builds the trip, so this is a bug, not something a user can fix.
      Log.e(TAG, "RemaplyNavigationView: invalid trip", e);
    }
  }

  @Override
  public void onExit() {
    RemaplyEvent.dispatch(this, "topExit", Arguments.createMap());
  }

  @Override
  public void onArrive() {
    RemaplyEvent.dispatch(this, "topArrive", Arguments.createMap());
  }

  @Override
  public void onStateChange(@NonNull NavigationState state) {
    WritableMap data = Arguments.createMap();
    data.putString("stateJson", RemaplyBridge.INSTANCE.encodeNavigationState(state));
    RemaplyEvent.dispatch(this, "topStateChange", data);
  }

  // As RemaplyMapHostView: React Native ignores layout requests from inside its views.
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

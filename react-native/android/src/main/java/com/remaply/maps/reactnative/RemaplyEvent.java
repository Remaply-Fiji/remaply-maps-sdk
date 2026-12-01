// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.reactnative;

import android.app.Activity;
import android.view.View;
import androidx.activity.ComponentActivity;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.facebook.react.bridge.ReactContext;
import com.facebook.react.bridge.WritableMap;
import com.facebook.react.uimanager.UIManagerHelper;
import com.facebook.react.uimanager.events.Event;
import com.facebook.react.uimanager.events.EventDispatcher;

/** An event from a view to JavaScript, e.g. `topMarkerPress` for `onMarkerPress`. */
final class RemaplyEvent extends Event<RemaplyEvent> {
  private final String name;
  @Nullable private final WritableMap data;

  private RemaplyEvent(int surfaceId, int viewTag, String name, @Nullable WritableMap data) {
    super(surfaceId, viewTag);
    this.name = name;
    this.data = data;
  }

  @NonNull
  @Override
  public String getEventName() {
    return name;
  }

  @Nullable
  @Override
  protected WritableMap getEventData() {
    return data;
  }

  // Every tap and progress update counts: none is merged into a later one.
  @Override
  public boolean canCoalesce() {
    return false;
  }

  static void dispatch(View view, String name, @Nullable WritableMap data) {
    if (!(view.getContext() instanceof ReactContext)) return;
    ReactContext context = (ReactContext) view.getContext();
    EventDispatcher dispatcher = UIManagerHelper.getEventDispatcherForReactTag(context, view.getId());
    if (dispatcher == null) return;
    dispatcher.dispatchEvent(new RemaplyEvent(UIManagerHelper.getSurfaceId(view), view.getId(), name, data));
  }

  /** The activity, for the views' back and permission handling. */
  @Nullable
  static ComponentActivity activityOf(ReactContext context) {
    Activity activity = context.getCurrentActivity();
    return activity instanceof ComponentActivity ? (ComponentActivity) activity : null;
  }
}

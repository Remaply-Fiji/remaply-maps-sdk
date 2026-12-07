// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.compose

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import com.remaply.maps.geo.LatLon
import com.remaply.maps.map.MapBounds
import com.remaply.maps.map.MapCamera
import com.remaply.maps.map.MapFocus
import com.remaply.maps.map.MapMarker
import com.remaply.maps.map.MapRoute
import com.remaply.maps.map.MapSettings

/**
 * [RemaplyMap] as a classic Android [android.view.View], for apps and frameworks that do not use
 * Compose (XML layouts, Java, React Native). The same map: set what to draw with the setters and
 * listen with [listener].
 *
 * ```java
 * RemaplyMapAndroidView map = new RemaplyMapAndroidView(context);
 * map.setMarkers(markers);
 * map.setListener(new RemaplyMapAndroidView.Listener() { ... });
 * ```
 *
 * The composition lives until the window's lifecycle is destroyed, so the map survives being
 * detached and attached again; call [dispose] to release it earlier.
 */
open class RemaplyMapAndroidView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    /** Hosts the activity's back and permission handling when [context] is not the activity itself. */
    activity: ComponentActivity? = null,
) : FrameLayout(context, attrs) {

    /** What the map reports. Every method has a default, so implement only what you need. */
    interface Listener {
        fun onMapClick(location: LatLon) {}
        fun onMapLongClick(location: LatLon) {}
        fun onMarkerClick(id: String) {}
        fun onRouteClick(id: String) {}
        fun onCameraIdle(camera: MapCamera) {}
        fun onUserGesture() {}
    }

    var listener: Listener? = null

    private var markersState by mutableStateOf<List<MapMarker>>(emptyList())
    private var routesState by mutableStateOf<List<MapRoute>>(emptyList())
    private var showsUserLocationState by mutableStateOf(false)
    private var initialCameraState by mutableStateOf(MapSettings.initialCamera)
    private var paddingState by mutableStateOf(PaddingValues())
    private var areaOutlineIdState by mutableStateOf<String?>(null)
    private var focusState by mutableStateOf<MapFocus?>(null)

    private val composeView = ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            HostedActivity(activity) {
                RemaplyMap(
                    modifier = Modifier.fillMaxSize(),
                    initialCamera = initialCameraState,
                    markers = markersState,
                    routes = routesState,
                    showUserLocation = showsUserLocationState,
                    focus = focusState,
                    contentPadding = paddingState,
                    areaOutlineId = areaOutlineIdState,
                    onMapClick = { listener?.onMapClick(it) },
                    onMapLongClick = { listener?.onMapLongClick(it) },
                    onMarkerClick = { listener?.onMarkerClick(it) },
                    onRouteClick = { listener?.onRouteClick(it) },
                    onCameraIdle = { listener?.onCameraIdle(it) },
                    onUserGesture = { listener?.onUserGesture() },
                )
            }
        }
    }

    init {
        addView(composeView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun setMarkers(markers: List<MapMarker>) {
        markersState = markers
    }

    fun setRoutes(routes: List<MapRoute>) {
        routesState = routes
    }

    /** Outline the area with this id (a `Place` with `isArea`); null or empty: none. */
    fun setAreaOutlineId(areaId: String?) {
        areaOutlineIdState = areaId?.takeIf { it.isNotEmpty() }
    }

    /** Draw the device's position when the app has location permission (the map does not ask). */
    fun setShowsUserLocation(shows: Boolean) {
        showsUserLocationState = shows
    }

    /** Where the map opens. Only read before the map first appears. */
    fun setInitialCamera(camera: MapCamera) {
        initialCameraState = camera
    }

    /** Space covered by your own panels, in dp: fitted areas keep clear of it. */
    fun setContentPadding(left: Float, top: Float, right: Float, bottom: Float) {
        paddingState = PaddingValues(left.dp, top.dp, right.dp, bottom.dp)
    }

    /** Fly to [location], at [zoom] (null: at least street level). */
    fun flyTo(location: LatLon, zoom: Double?) {
        focusState = MapFocus.Point(location, zoom)
    }

    /** Fit [bounds] on screen, clear of the content padding. */
    fun fitBounds(bounds: MapBounds) {
        focusState = MapFocus.Area(bounds)
    }

    /** Release the map now instead of when the window's lifecycle ends. The view is unusable afterwards. */
    fun dispose() {
        composeView.disposeComposition()
    }
}

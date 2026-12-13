// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.compose

import android.graphics.PointF
import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import android.graphics.RectF
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.remaply.maps.Remaply
import com.remaply.maps.compose.internal.MapImages
import com.remaply.maps.compose.internal.MapLibreSetup
import com.remaply.maps.geo.Geo
import com.remaply.maps.geo.LatLon
import com.remaply.maps.hazards.Hazard
import com.remaply.maps.hazards.HazardMapController
import com.remaply.maps.map.MapCamera
import com.remaply.maps.map.MapFocus
import com.remaply.maps.map.MapGeometry
import com.remaply.maps.map.MapMarker
import com.remaply.maps.map.MapPuck
import com.remaply.maps.map.MapRoute
import com.remaply.maps.map.MapSettings
import com.remaply.maps.map.NavigationCamera
import com.remaply.maps.map.PuckAnimator
import com.remaply.maps.map.MapStyleState
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.expressions.Expression.color
import org.maplibre.android.style.expressions.Expression.eq
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.interpolate
import org.maplibre.android.style.expressions.Expression.linear
import org.maplibre.android.style.expressions.Expression.literal
import org.maplibre.android.style.expressions.Expression.stop
import org.maplibre.android.style.expressions.Expression.switchCase
import org.maplibre.android.style.expressions.Expression.toBool
import org.maplibre.android.style.expressions.Expression.zoom
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/**
 * The Remaply map: MapLibre Native showing Remaply's map style and tiles, plus what you pass in:
 * markers, route lines and the user's position. It loads the style by itself, with the API key the
 * SDK found (see docs/api-key.md).
 *
 * ```kotlin
 * RemaplyMap(
 *     modifier = Modifier.fillMaxSize(),
 *     markers = listOf(MapMarker("hospital", LatLon(-18.1351, 178.4351), "CWM Hospital")),
 *     onMarkerClick = { id -> ... },
 * )
 * ```
 *
 * @param initialCamera where the map opens. Only read once.
 * @param markers pins (and start/stop rings) to draw. The `active` one is drawn red, on top.
 * @param routes lines to draw, such as routes from [com.remaply.maps.Remaply.directions]. The
 *   `active` one is drawn blue, the others grey behind it.
 * @param puck the user's position to draw. Null: none, unless [showUserLocation].
 * @param showUserLocation draw the device's position as a blue dot when the app has location
 *   permission (the map does not ask for it). Ignored when [puck] is given.
 * @param focus move the camera: a new [MapFocus] object flies to a point or fits an area.
 * @param follow keep the camera on [puck], rotated and tilted along its bearing (navigation).
 * @param navigating navigation mode: building numbers from the navigation camera's zoom, no compass,
 *   and the attribution moved clear of a speed badge at the bottom left.
 * @param contentPadding space covered by your own panels: fitted areas and the follow camera keep
 *   clear of it.
 * @param areaOutlineId the id of an area to outline, such as a province or island the user picked
 *   ([com.remaply.maps.search.Place.isArea]). Null: none. An area known only by a point draws nothing.
 * @param onCameraIdle called when the camera stops moving, also once after the map has loaded.
 * @param onUserGesture the user moved the map by hand, e.g. to leave a follow camera.
 * @param hazards show drivers' hazard reports (police, speed cameras, accidents...) around what the
 *   map shows, from [rememberHazardMapController]. Null: none. The key needs the `hazards` scope.
 * @param onHazardClick the user tapped a hazard, e.g. to show a [HazardDetailCard].
 */
@Composable
fun RemaplyMap(
    modifier: Modifier = Modifier,
    initialCamera: MapCamera = MapSettings.initialCamera,
    markers: List<MapMarker> = emptyList(),
    routes: List<MapRoute> = emptyList(),
    puck: MapPuck? = null,
    showUserLocation: Boolean = false,
    focus: MapFocus? = null,
    follow: Boolean = false,
    navigating: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(),
    areaOutlineId: String? = null,
    onMapClick: ((LatLon) -> Unit)? = null,
    onMapLongClick: ((LatLon) -> Unit)? = null,
    onMarkerClick: ((String) -> Unit)? = null,
    onRouteClick: ((String) -> Unit)? = null,
    onCameraIdle: ((MapCamera) -> Unit)? = null,
    onUserGesture: (() -> Unit)? = null,
    hazards: HazardMapController? = null,
    onHazardClick: ((Hazard) -> Unit)? = null,
) {
    val style = rememberMapStyle()
    val hazardState = hazards?.state?.collectAsState()?.value
    val userLocation = if (showUserLocation && puck == null) rememberDeviceLocation() else null
    Box(modifier) {
        RemaplyMapView(
            styleJson = style.styleJson,
            modifier = Modifier.matchParentSize(),
            initialCamera = initialCamera,
            markers = markers,
            routes = routes,
            puck = puck ?: userLocation?.let { MapPuck(it.location, -1.0, it.accuracyM) },
            focus = focus,
            follow = follow,
            navigating = navigating,
            contentPadding = contentPadding,
            areaOutlineId = areaOutlineId,
            onMapClick = onMapClick,
            onMapLongClick = onMapLongClick,
            onMarkerClick = onMarkerClick,
            onRouteClick = onRouteClick,
            onCameraIdle = onCameraIdle,
            onUserGesture = onUserGesture,
            hazards = if (hazardState?.isVisible == true) hazardState.hazards else emptyList(),
            onHazardClick = onHazardClick,
            onViewportIdle = hazards?.let { controller -> { center, zoom, radiusKm -> controller.onCameraIdle(center, zoom, radiusKm) } },
        )
        style.errorMessage?.let { message -> MapErrorCard(message, Modifier.align(Alignment.Center)) }
    }
}

/** The map style, loaded once per composition and kept across recompositions. */
@Composable
internal fun rememberMapStyle(): MapStyleState {
    val controller = remember { Remaply.createMapStyleController() }
    DisposableEffect(controller) {
        controller.load()
        onDispose { controller.close() }
    }
    return controller.state.collectAsState().value
}

@Composable
internal fun MapErrorCard(message: String, modifier: Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        shadowElevation = 6.dp,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        modifier = modifier.padding(24.dp),
    ) {
        Text(message, Modifier.padding(16.dp))
    }
}

/** The map without style loading, for screens that load the style themselves. */
@Composable
internal fun RemaplyMapView(
    styleJson: String?,
    modifier: Modifier = Modifier,
    initialCamera: MapCamera = MapSettings.initialCamera,
    markers: List<MapMarker> = emptyList(),
    routes: List<MapRoute> = emptyList(),
    puck: MapPuck? = null,
    focus: MapFocus? = null,
    follow: Boolean = false,
    navigating: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(),
    areaOutlineId: String? = null,
    onMapClick: ((LatLon) -> Unit)? = null,
    onMapLongClick: ((LatLon) -> Unit)? = null,
    onMarkerClick: ((String) -> Unit)? = null,
    onRouteClick: ((String) -> Unit)? = null,
    onCameraIdle: ((MapCamera) -> Unit)? = null,
    onUserGesture: (() -> Unit)? = null,
    hazards: List<Hazard> = emptyList(),
    onHazardClick: ((Hazard) -> Unit)? = null,
    onViewportIdle: ((center: LatLon, zoom: Double, visibleRadiusKm: Double) -> Unit)? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val shownHazards = rememberUpdatedState(hazards)
    val callbacks = rememberUpdatedState(
        MapCallbacks(
            onMapClick, onMapLongClick, onMarkerClick, onRouteClick, onCameraIdle, onUserGesture,
            onHazardClick = onHazardClick?.let { click -> { id: String -> shownHazards.value.firstOrNull { it.id == id }?.let(click) } },
            onViewportIdle = onViewportIdle,
        ),
    )
    val renderer = remember {
        MapLibreSetup.ensure(context)
        val options = MapLibreMapOptions.createFromAttributes(context)
            .camera(initialCamera.toCameraPosition())
            .logoEnabled(false)
        MapRenderer(MapView(context, options), context.resources) { callbacks.value }
    }

    DisposableEffect(lifecycle, renderer) {
        val view = renderer.mapView
        view.onCreate(null)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            renderer.stopPuckFrames()
            view.onStop()
            view.onDestroy()
        }
    }

    val padding = with(density) {
        intArrayOf(
            contentPadding.calculateLeftPadding(layoutDirection).roundToPx(),
            contentPadding.calculateTopPadding().roundToPx(),
            contentPadding.calculateRightPadding(layoutDirection).roundToPx(),
            contentPadding.calculateBottomPadding().roundToPx(),
        )
    }

    LaunchedEffect(styleJson) { styleJson?.let(renderer::setStyle) }
    val style = renderer.style
    LaunchedEffect(style, markers) { if (style != null) renderer.setMarkers(markers) }
    LaunchedEffect(style, routes) { if (style != null) renderer.setRoutes(routes) }
    LaunchedEffect(style, hazards) { if (style != null) renderer.setHazards(hazards) }
    LaunchedEffect(style, areaOutlineId) { style?.setAreaOutline(areaOutlineId) }
    // Before follow: the follow camera glides over the same time as the puck.
    LaunchedEffect(style, puck) { if (style != null) renderer.setPuck(puck) }
    LaunchedEffect(style, navigating) { if (style != null) renderer.setNavigating(navigating, padding) }
    LaunchedEffect(style, padding.toList()) { if (style != null) renderer.setOrnamentPadding(padding) }
    // Before focus: leaving navigation turns the follow camera off, then the route is fitted.
    LaunchedEffect(style, follow, puck) { if (style != null) renderer.follow(if (follow) puck else null, padding) }
    // Again when the panels change size: a route fitted before its sheet appeared would end up under it.
    LaunchedEffect(style, focus, padding.toList()) { if (style != null && focus != null) renderer.focus(focus, padding) }

    AndroidView(factory = { renderer.mapView }, modifier = modifier)
}

private data class MapCallbacks(
    val onMapClick: ((LatLon) -> Unit)?,
    val onMapLongClick: ((LatLon) -> Unit)?,
    val onMarkerClick: ((String) -> Unit)?,
    val onRouteClick: ((String) -> Unit)?,
    val onCameraIdle: ((MapCamera) -> Unit)?,
    val onUserGesture: (() -> Unit)?,
    val onHazardClick: ((String) -> Unit)? = null,
    val onViewportIdle: ((LatLon, Double, Double) -> Unit)? = null,
)

/** Owns the MapLibre map and the app's sources and layers on top of the style. */
private class MapRenderer(
    val mapView: MapView,
    private val resources: Resources,
    private val callbacks: () -> MapCallbacks,
) {
    private val density: Float = resources.displayMetrics.density
    var style by mutableStateOf<Style?>(null)
        private set
    private var map: MapLibreMap? = null
    private var pendingStyle: String? = null
    private var loadedStyle: String? = null
    private var following = false
    private var lastFocus: MapFocus? = null
    private var navigating = false

    // The puck glides between fixes: each new puck starts a glide, drawn frame by frame.
    private val puckAnimator = PuckAnimator()
    private var drawnPuck: MapPuck? = null
    private var frameScheduled = false
    private val puckFrame = Choreographer.FrameCallback {
        frameScheduled = false
        drawPuckFrame()
    }

    init {
        mapView.getMapAsync { map ->
            this.map = map
            map.uiSettings.isAttributionEnabled = true
            map.uiSettings.isRotateGesturesEnabled = true
            map.addOnMapClickListener { handleClick(map, it) }
            map.addOnMapLongClickListener { latLng ->
                callbacks().onMapLongClick?.let { it(latLng.toLatLon()); true } ?: false
            }
            map.addOnCameraIdleListener {
                val camera = map.cameraPosition
                val target = camera.target ?: return@addOnCameraIdleListener
                callbacks().onCameraIdle?.invoke(MapCamera(target.toLatLon(), camera.zoom, camera.bearing, camera.tilt))
                callbacks().onViewportIdle?.let { idle ->
                    // How far the screen's corners reach: what a hazard fetch must cover.
                    val corner = map.projection.visibleRegion.farLeft ?: target
                    idle(target.toLatLon(), camera.zoom, Geo.distanceM(target.toLatLon(), corner.toLatLon()) / 1000.0)
                }
            }
            map.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) callbacks().onUserGesture?.invoke()
            }
            pendingStyle?.let(::setStyle)
        }
    }

    fun setStyle(json: String) {
        val map = map ?: run { pendingStyle = json; return }
        if (json == loadedStyle) return
        loadedStyle = json
        map.setStyle(Style.Builder().fromJson(json)) { loaded ->
            addAppLayers(loaded)
            style = loaded
        }
    }

    fun setMarkers(markers: List<MapMarker>) {
        // The active marker last, so it is drawn above the others.
        val features = markers.sortedBy { it.active }.map { marker ->
            Feature.fromGeometry(Point.fromLngLat(marker.location.lon, marker.location.lat)).apply {
                addStringProperty("id", marker.id)
                addBooleanProperty("active", marker.active)
                addStringProperty("variant", marker.variant.name.lowercase())
            }
        }
        source(MARKERS)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    fun setRoutes(routes: List<MapRoute>) {
        // The active route last, so it is drawn on top.
        val features = routes.sortedBy { it.active }.filter { it.points.size >= 2 }.map { route ->
            val line = LineString.fromLngLats(MapGeometry.unwrapLongitudes(route.points).map { Point.fromLngLat(it.lon, it.lat) })
            Feature.fromGeometry(line).apply {
                addStringProperty("id", route.id)
                addBooleanProperty("active", route.active)
            }
        }
        source(ROUTES)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    /** Hazard pins: each type's badge, faded while a partner report is unconfirmed. */
    fun setHazards(hazards: List<Hazard>) {
        val style = style ?: return
        val features = hazards.map { hazard ->
            val image = HAZARD_IMAGE_PREFIX + hazard.iconRes
            if (style.getImage(image) == null) hazardBitmap(hazard.iconRes)?.let { style.addImage(image, it) }
            Feature.fromGeometry(Point.fromLngLat(hazard.lng, hazard.lat)).apply {
                addStringProperty("id", hazard.id)
                addStringProperty("image", image)
                addBooleanProperty("confirmed", hazard.confirmed)
            }
        }
        source(HAZARDS)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    private fun hazardBitmap(res: Int): Bitmap? {
        val raw = BitmapFactory.decodeResource(resources, res) ?: return null
        val size = (HAZARD_SIZE_DP * density).toInt()
        return Bitmap.createScaledBitmap(raw, size, size, true)
    }

    /** Glide the puck to [puck]: see [PuckAnimator]. Frames are drawn only while it moves. */
    fun setPuck(puck: MapPuck?) {
        puckAnimator.update(puck, SystemClock.uptimeMillis())
        drawPuckFrame()
    }

    fun stopPuckFrames() {
        Choreographer.getInstance().removeFrameCallback(puckFrame)
        frameScheduled = false
    }

    private fun drawPuckFrame() {
        val now = SystemClock.uptimeMillis()
        // Not on screen (in the background while navigating, or a hidden map): no frames, the
        // puck goes straight to the latest fix.
        val visible = mapView.isAttachedToWindow && mapView.windowVisibility == View.VISIBLE
        val puck = if (visible) puckAnimator.puckAt(now) else puckAnimator.target
        if (puck != drawnPuck) {
            drawnPuck = puck
            drawPuck(puck)
        }
        if (visible && puckAnimator.isAnimating(now) && !frameScheduled) {
            frameScheduled = true
            Choreographer.getInstance().postFrameCallback(puckFrame)
        }
    }

    private fun drawPuck(puck: MapPuck?) {
        val features = listOfNotNull(
            puck?.let {
                Feature.fromGeometry(Point.fromLngLat(it.location.lon, it.location.lat)).apply {
                    addStringProperty("image", if (it.bearing >= 0) MapImages.PUCK_ARROW else MapImages.PUCK_DOT)
                    addNumberProperty("bearing", it.bearing.coerceAtLeast(0.0))
                }
            },
        )
        source(PUCK)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    /** Navigation mode on or off: see the `navigating` parameter of [RemaplyMap]. */
    fun setNavigating(on: Boolean, padding: IntArray) {
        navigating = on
        map?.uiSettings?.isCompassEnabled = !on
        setOrnamentPadding(padding)
        style?.setNavigationLabels(on)
    }

    fun setOrnamentPadding(padding: IntArray) {
        val ui = map?.uiSettings ?: return
        val gap = (8 * density).toInt()
        // While navigating, beside the speed badge at the bottom left.
        val start = if (navigating) (108 * density).toInt() else gap
        ui.setAttributionMargins(padding[0] + start, 0, 0, padding[3] + gap)
        ui.setCompassMargins(0, padding[1] + gap, padding[2] + gap, 0)
    }

    fun focus(focus: MapFocus, padding: IntArray) {
        val map = map ?: return
        if (following) return
        // A point is flown to once; an area is fitted again when the panels change size.
        if (focus === lastFocus && focus is MapFocus.Point) return
        lastFocus = focus
        when (focus) {
            is MapFocus.Point -> {
                // Centred in the part of the map not covered by panels.
                val camera = CameraPosition.Builder()
                    .target(focus.location.toLatLng())
                    .zoom(focus.zoom ?: maxOf(map.cameraPosition.zoom, 15.0))
                    .padding(padding[0].toDouble(), padding[1].toDouble(), padding[2].toDouble(), padding[3].toDouble())
                    .build()
                map.animateCamera(CameraUpdateFactory.newCameraPosition(camera), FLY_MS)
            }
            is MapFocus.Area -> {
                val b = focus.bounds
                if (b.east - b.west < 1e-6 && b.north - b.south < 1e-6) {
                    map.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(b.south, b.west), 15.0), FLY_MS)
                    return
                }
                val gap = (32 * density).toInt()
                // Fitted for a flat, north-up map: computed for the current (maybe tilted, rotated
                // navigation) camera it would not fit once flattened.
                val fitted = map.getCameraForLatLngBounds(
                    LatLngBounds.from(b.north, b.east, b.south, b.west),
                    intArrayOf(padding[0] + gap, padding[1] + gap, padding[2] + gap, padding[3] + gap),
                    0.0,
                    0.0,
                ) ?: return
                // Not closer than street level, as `maxZoom: 16` in the web app.
                val camera = CameraPosition.Builder(fitted).zoom(minOf(fitted.zoom, 16.0)).build()
                map.animateCamera(CameraUpdateFactory.newCameraPosition(camera), FLY_MS)
            }
        }
    }

    /** Keep the camera on [puck] while navigating; null leaves the follow camera, back to a flat map. */
    fun follow(puck: MapPuck?, padding: IntArray) {
        val map = map ?: return
        if (puck == null) {
            if (following) {
                following = false
                val current = map.cameraPosition
                map.animateCamera(
                    CameraUpdateFactory.newCameraPosition(
                        CameraPosition.Builder(current).tilt(0.0).bearing(0.0).padding(0.0, 0.0, 0.0, 0.0).build(),
                    ),
                    FLY_MS,
                )
            }
            return
        }
        val first = !following
        following = true
        // The puck sits low on the screen, so the road ahead is visible.
        val height = mapView.height.toDouble()
        val top = (padding[1] + (height - padding[1] - padding[3]) * NavigationCamera.PUCK_OFFSET).coerceAtLeast(0.0)
        val position = CameraPosition.Builder()
            .target(puck.location.toLatLng())
            .zoom(NavigationCamera.zoom(puck.speedMps))
            .tilt(NavigationCamera.TILT)
            .bearing(if (puck.bearing >= 0) puck.bearing else map.cameraPosition.bearing)
            .padding(padding[0].toDouble(), top, padding[2].toDouble(), padding[3].toDouble())
            .build()
        // Linear and as long as the puck's glide, so the two move together and the puck stays
        // still on screen. A puck that jumped (a reroute) still gets a short camera glide.
        val glideMs = puckAnimator.durationMs.toInt().takeIf { it > 0 } ?: FOLLOW_MS
        map.easeCamera(CameraUpdateFactory.newCameraPosition(position), if (first) FLY_MS else glideMs, false)
    }

    private fun handleClick(map: MapLibreMap, latLng: LatLng): Boolean {
        val point = map.projection.toScreenLocation(latLng)
        val callbacks = callbacks()
        val markerId = idAt(map, point, MARKER_PINS, MARKER_RINGS)
        if (markerId != null) {
            callbacks.onMarkerClick?.invoke(markerId)
            return true
        }
        val hazardId = idAt(map, point, HAZARD_LAYER)
        if (hazardId != null && callbacks.onHazardClick != null) {
            callbacks.onHazardClick.invoke(hazardId)
            return true
        }
        val routeId = idAt(map, point, ROUTE_CASING, ROUTE_LINE)
        if (routeId != null && callbacks.onRouteClick != null) {
            callbacks.onRouteClick.invoke(routeId)
            return true
        }
        callbacks.onMapClick?.invoke(latLng.toLatLon())
        return callbacks.onMapClick != null
    }

    private fun idAt(map: MapLibreMap, point: PointF, vararg layers: String): String? {
        val r = 14 * density
        val box = RectF(point.x - r, point.y - r, point.x + r, point.y + r)
        return map.queryRenderedFeatures(box, *layers).firstNotNullOfOrNull { it.getStringProperty("id") }
    }

    private fun source(id: String): GeoJsonSource? = style?.getSourceAs(id)

    private fun addAppLayers(style: Style) {
        style.addImage(MapImages.PIN, MapImages.pin(MapImages.MARKER_COLOR, density))
        style.addImage(MapImages.PIN_ACTIVE, MapImages.pin(MapImages.ACTIVE_MARKER_COLOR, density))
        style.addImage(MapImages.PUCK_ARROW, MapImages.puckArrow(density))
        style.addImage(MapImages.PUCK_DOT, MapImages.puckDot(density))
        val empty = FeatureCollection.fromFeatures(emptyList())
        style.addSource(GeoJsonSource(ROUTES, empty))
        style.addSource(GeoJsonSource(MARKERS, empty))
        style.addSource(GeoJsonSource(PUCK, empty))
        style.addSource(GeoJsonSource(HAZARDS, empty))

        // Route lines under the first label layer, so street names stay readable, as in the web app.
        val active: Expression = toBool(get("active"))
        val casing = LineLayer(ROUTE_CASING, ROUTES).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor(switchCase(active, color(0xFF0B57D0.toInt()), color(0xFF8F9DB3.toInt()))),
            PropertyFactory.lineWidth(interpolate(linear(), zoom(), stop(8, 5), stop(12, 8), stop(16, 14))),
        )
        val line = LineLayer(ROUTE_LINE, ROUTES).withProperties(
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineColor(switchCase(active, color(0xFF1A73E8.toInt()), color(0xFFC5D2E6.toInt()))),
            PropertyFactory.lineWidth(interpolate(linear(), zoom(), stop(8, 3), stop(12, 5.5), stop(16, 10))),
        )
        val firstSymbol = style.layers.firstOrNull { it is SymbolLayer }?.id
        if (firstSymbol != null) {
            style.addLayerBelow(casing, firstSymbol)
            style.addLayerBelow(line, firstSymbol)
        } else {
            style.addLayer(casing)
            style.addLayer(line)
        }

        // Hazards above the route, below the trip's own markers and the puck.
        style.addLayer(
            SymbolLayer(HAZARD_LAYER, HAZARDS).withProperties(
                PropertyFactory.iconImage(get("image")),
                PropertyFactory.iconOpacity(switchCase(toBool(get("confirmed")), literal(1f), literal(0.55f))),
                PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_VIEWPORT),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            ),
        )

        // Start and stops: rings, so they read differently from the destination pin.
        val isOrigin = eq(get("variant"), literal("origin"))
        style.addLayer(
            CircleLayer(MARKER_RINGS, MARKERS).withFilter(Expression.neq(get("variant"), literal("pin"))).withProperties(
                PropertyFactory.circleRadius(switchCase(isOrigin, literal(7f), literal(5f))),
                PropertyFactory.circleColor(color(0xFFFFFFFF.toInt())),
                PropertyFactory.circleStrokeWidth(3f),
                PropertyFactory.circleStrokeColor(switchCase(isOrigin, color(0xFF1F1F1F.toInt()), color(0xFF5F6670.toInt()))),
            ),
        )
        style.addLayer(
            SymbolLayer(MARKER_PINS, MARKERS).withFilter(eq(get("variant"), literal("pin"))).withProperties(
                PropertyFactory.iconImage(switchCase(active, literal(MapImages.PIN_ACTIVE), literal(MapImages.PIN))),
                PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            ),
        )
        style.addLayer(
            SymbolLayer(PUCK_LAYER, PUCK).withProperties(
                PropertyFactory.iconImage(get("image")),
                PropertyFactory.iconRotate(get("bearing")),
                // Turned with the map, so the arrow points along the road, but facing the screen when
                // the map is tilted, so the puck stands up instead of lying flat on the road.
                PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_VIEWPORT),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            ),
        )
    }

    companion object {
        const val ROUTES = "app-routes"
        const val MARKERS = "app-markers"
        const val PUCK = "app-puck"
        const val ROUTE_CASING = "app-route-casing"
        const val ROUTE_LINE = "app-route-line"
        const val MARKER_RINGS = "app-marker-rings"
        const val MARKER_PINS = "app-marker-pins"
        const val PUCK_LAYER = "app-puck-layer"
        const val HAZARDS = "app-hazards"
        const val HAZARD_LAYER = "app-hazard-pins"
        const val HAZARD_IMAGE_PREFIX = "app-hazard-"
        const val HAZARD_SIZE_DP = 34
        const val FLY_MS = 800
        const val FOLLOW_MS = 1_000
    }
}

private fun MapCamera.toCameraPosition(): CameraPosition =
    CameraPosition.Builder().target(center.toLatLng()).zoom(zoom).bearing(bearing).tilt(pitch).build()

private fun LatLon.toLatLng() = LatLng(lat, lon)

private fun LatLng.toLatLon() = LatLon(latitude, Geo.wrapLon(longitude))

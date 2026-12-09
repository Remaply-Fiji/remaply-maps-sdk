// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.compose

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.remaply.maps.Remaply
import com.remaply.maps.compose.internal.ManeuverBanner
import com.remaply.maps.compose.internal.MapColors
import com.remaply.maps.compose.internal.MuteButton
import com.remaply.maps.compose.internal.NavigationSheet
import com.remaply.maps.compose.internal.RecenterButton
import com.remaply.maps.compose.internal.SpeedBadge
import com.remaply.maps.directions.Route
import com.remaply.maps.directions.TravelProfile
import com.remaply.maps.directions.Waypoint
import com.remaply.maps.directions.directionsErrorMessage
import com.remaply.maps.geo.LatLon
import com.remaply.maps.map.MapMarker
import com.remaply.maps.map.MapRoute
import com.remaply.maps.map.MarkerVariant
import com.remaply.maps.navigation.NavigationState
import com.remaply.maps.navigation.NavigationStatus
import com.remaply.maps.navigation.RemaplyNavigator
import kotlinx.coroutines.CancellationException

/**
 * A full-screen turn-by-turn navigation screen to [destination]: it asks for location permission
 * if needed, routes from the user's position (or [origin]), then guides with a maneuver banner,
 * voice instructions, a camera that follows the user, and automatic rerouting.
 *
 * ```kotlin
 * RemaplyNavigationView(
 *     destination = Waypoint("CWM Hospital", LatLon(-18.1351, 178.4351)),
 *     onExit = { navController.popBackStack() },
 * )
 * ```
 *
 * @param origin start here instead of the user's position. With [simulate], no location
 *   permission is needed at all.
 * @param simulate drive the route by itself instead of following GPS: for demos and testing.
 * @param onExit the user closed navigation (the X button, Back, or Done after arriving).
 * @param onArrive the user reached [destination].
 * @param onStateChange each change of the navigation session: progress along the route, rerouting,
 *   arrival. For apps that show or record progress outside the screen.
 * @param backgroundNavigation keep guiding while the app is in the background (screen off, another
 *   app open), with a notification showing the next turn. Needs location permission; on Android
 *   13+ the screen also asks to show notifications.
 */
@Composable
fun RemaplyNavigationView(
    destination: Waypoint,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    origin: LatLon? = null,
    profile: TravelProfile = TravelProfile.DEFAULT,
    simulate: Boolean = false,
    onArrive: () -> Unit = {},
    onStateChange: ((NavigationState) -> Unit)? = null,
    backgroundNavigation: Boolean = true,
) {
    val context = LocalContext.current
    val needsLocation = !(simulate && origin != null)
    var granted by remember { mutableStateOf(hasLocationPermission(context)) }
    var denied by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        granted = hasLocationPermission(context)
        denied = !granted && needsLocation
    }
    LaunchedEffect(Unit) {
        val wanted = permissionsToAsk(context, location = needsLocation, notifications = backgroundNavigation)
        if (wanted.isNotEmpty()) launcher.launch(wanted)
    }

    val navigator = NavigationSession.navigator
    val state by navigator.state.collectAsState()
    ReportState(state, onStateChange)
    var trip by rememberTrip()
    // This screen's trip outlived the previous one (the activity was recreated): show it.
    var setup by remember { mutableStateOf(if (trip != 0) Setup.Ready else Setup.Locating) }
    var attempt by remember { mutableIntStateOf(0) }
    // Only to find the start: once the trip is on, the session follows the device itself.
    val fix = if (granted && !state.isActive) rememberDeviceLocation(granted) else null
    val start = origin ?: fix?.location

    LaunchedEffect(start != null, profile, attempt) {
        if (start == null || state.isActive) return@LaunchedEffect
        setup = Setup.Routing
        setup = try {
            val route = Remaply.directions.route(listOf(start, destination.location), profile).first()
            trip = NavigationSession.start(context, route, listOf(Waypoint("Start", start), destination), profile, simulate, backgroundNavigation)
            Setup.Ready
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Setup.Failed(directionsErrorMessage(e))
        }
    }
    LaunchedEffect(granted) { if (granted) NavigationSession.startLocation(context) }

    val current = when {
        needsLocation && denied -> Setup.Failed("Navigation needs your location. Allow location access in Settings.")
        else -> setup
    }
    NavigationScreen(navigator, state, trip, current, modifier, onExit, onArrive, onRetry = { attempt++ })
}

/**
 * A full-screen turn-by-turn navigation screen along [route], for example one picked from
 * [Remaply.directions] alternatives. [waypoints] are the start, then the stops and destination of
 * the route, in order. [onStateChange] reports each change of the session, as in the other overload.
 */
@Composable
fun RemaplyNavigationView(
    route: Route,
    waypoints: List<Waypoint>,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    profile: TravelProfile = TravelProfile.DEFAULT,
    simulate: Boolean = false,
    onArrive: () -> Unit = {},
    onStateChange: ((NavigationState) -> Unit)? = null,
    backgroundNavigation: Boolean = true,
) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasLocationPermission(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasLocationPermission(context)
    }
    val navigator = NavigationSession.navigator
    val state by navigator.state.collectAsState()
    ReportState(state, onStateChange)
    var trip by rememberTrip()
    // This screen's trip outlived the previous one (the activity was recreated): carry on with it.
    var resume by remember { mutableStateOf(trip != 0) }
    LaunchedEffect(route) {
        if (resume) resume = false else trip = NavigationSession.start(context, route, waypoints, profile, simulate, backgroundNavigation)
        val wanted = permissionsToAsk(context, location = !simulate, notifications = backgroundNavigation)
        if (wanted.isNotEmpty()) launcher.launch(wanted)
    }
    LaunchedEffect(granted) { if (granted) NavigationSession.startLocation(context) }
    NavigationScreen(navigator, state, trip, Setup.Ready, modifier, onExit, onArrive, onRetry = {})
}

/** Calls [onStateChange] with each new state, from the composition. */
@Composable
private fun ReportState(state: NavigationState, onStateChange: ((NavigationState) -> Unit)?) {
    val latest = rememberUpdatedState(onStateChange)
    LaunchedEffect(state) { latest.value?.invoke(state) }
}

private sealed interface Setup {
    data object Locating : Setup
    data object Routing : Setup
    data object Ready : Setup
    data class Failed(val message: String) : Setup
}

private fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

/**
 * The permissions to ask for in one prompt: location, if the trip follows the device, and on
 * Android 13+ notifications, for the background navigation notification. Navigation works
 * without the notification; Android then only lists the trip in its task manager.
 */
private fun permissionsToAsk(context: Context, location: Boolean, notifications: Boolean): Array<String> = buildList {
    if (location && !hasLocationPermission(context)) {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
    }
    if (notifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
        add(Manifest.permission.POST_NOTIFICATIONS)
    }
}.toTypedArray()

/**
 * The number of this screen's trip in [NavigationSession], 0 before it starts. Saved, so the screen
 * Android recreates with the activity (rotation, or reclaiming it while in the background) finds
 * its trip still on. The trip ends when the screen goes away for good: the app removed it, or the
 * user left the activity (see [NavigationSession.hidden]).
 */
@Composable
private fun rememberTrip(): MutableIntState {
    val trip = rememberSaveable(saver = TripSaver) { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val activity = LocalHostActivity.current ?: LocalContext.current.findActivity()
    DisposableEffect(Unit) {
        NavigationSession.shown()
        onDispose {
            val gone = when {
                lifecycle.currentState != Lifecycle.State.DESTROYED || activity == null || activity.isFinishing -> NavigationSession.Gone.FOR_GOOD
                activity.isChangingConfigurations -> NavigationSession.Gone.RECREATING
                else -> NavigationSession.Gone.RECLAIMED
            }
            NavigationSession.hidden(trip.intValue, gone)
        }
    }
    return trip
}

/** A restored number whose trip has ended since (or a new app process) is 0: start afresh. */
private val TripSaver = Saver<MutableIntState, Int>(
    save = { it.intValue },
    restore = { mutableIntStateOf(if (it == NavigationSession.currentTrip) it else 0) },
)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun NavigationScreen(
    navigator: RemaplyNavigator,
    state: NavigationState,
    trip: Int,
    setup: Setup,
    modifier: Modifier,
    onExit: () -> Unit,
    onArrive: () -> Unit,
    onRetry: () -> Unit,
) {
    val style = rememberMapStyle()
    var following by remember { mutableStateOf(true) }
    var exited by remember { mutableStateOf(false) }
    val exit = rememberUpdatedState {
        exited = true
        NavigationSession.stop(trip)
        onExit()
    }
    // Ended outside the screen (the notification's End): close it as if the user had.
    LaunchedEffect(trip, state.isActive) {
        if (trip != 0 && !state.isActive && !exited) {
            exited = true
            onExit()
        }
    }
    val arrived = state.status == NavigationStatus.ARRIVED
    LaunchedEffect(arrived) { if (arrived) onArrive() }
    BackHandler { exit.value() }
    KeepScreenOn()

    val density = LocalDensity.current
    var topPx by remember { mutableIntStateOf(0) }
    var bottomPx by remember { mutableIntStateOf(0) }
    val top = with(density) { topPx.toDp() }
    val bottom = with(density) { bottomPx.toDp() }

    Box(modifier.fillMaxSize()) {
        RemaplyMapView(
            styleJson = style.styleJson,
            modifier = Modifier.fillMaxSize(),
            markers = state.destinations.mapIndexed { index, waypoint ->
                val last = index == state.destinations.lastIndex
                MapMarker("destination-$index", waypoint.location, waypoint.label, active = last, variant = if (last) MarkerVariant.PIN else MarkerVariant.STOP)
            },
            routes = if (state.remainingLine.size >= 2) listOf(MapRoute("navigation", state.remainingLine, active = true)) else emptyList(),
            puck = state.puck,
            follow = following && state.puck != null,
            navigating = true,
            contentPadding = PaddingValues(top = top, bottom = bottom),
            onUserGesture = { if (!arrived) following = false },
        )

        if (setup !is Setup.Ready) {
            SetupCard(setup, onRetry = onRetry, onExit = exit.value, modifier = Modifier.align(Alignment.Center))
            return@Box
        }

        // Measured with the status bar, so the map keeps clear of both.
        Box(Modifier.align(Alignment.TopCenter).onSizeChanged { topPx = it.height }.windowInsetsPadding(WindowInsets.statusBars)) {
            ManeuverBanner(state)
        }
        Box(Modifier.align(Alignment.BottomCenter).onSizeChanged { bottomPx = it.height }) {
            NavigationSheet(state, onExit = exit.value)
        }
        // Beside the panels, not counted in their size, so they do not move the follow camera.
        if (!arrived) {
            MuteButton(state.isMuted, navigator::setMuted, Modifier.align(Alignment.TopEnd).padding(top = top + 16.dp, end = 16.dp))
            if (state.speedKmh >= 0) {
                SpeedBadge(state.speedKmh, Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = bottom + 16.dp))
            }
            if (!following) {
                RecenterButton({ following = true }, Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = bottom + 28.dp))
            }
        }
        style.errorMessage?.let { MapErrorCard(it, Modifier.align(Alignment.Center)) }
    }
}

/** Before guidance starts: finding the user, finding the route, or why it could not. */
@Composable
private fun SetupCard(setup: Setup, onRetry: () -> Unit, onExit: () -> Unit, modifier: Modifier) {
    Surface(shape = RoundedCornerShape(20.dp), shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surface, modifier = modifier.padding(24.dp)) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            when (setup) {
                is Setup.Failed -> {
                    Text(setup.message, style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onClick = onExit) { Text("Close") }
                        Button(onClick = onRetry, colors = ButtonDefaults.buttonColors(containerColor = MapColors.NavigationBanner)) { Text("Try again") }
                    }
                }
                else -> {
                    CircularProgressIndicator(color = MapColors.NavigationBanner)
                    Text(if (setup == Setup.Routing) "Finding the route…" else "Finding your location…", fontWeight = FontWeight.SemiBold)
                    OutlinedButton(onClick = onExit, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
                }
            }
        }
    }
}

@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

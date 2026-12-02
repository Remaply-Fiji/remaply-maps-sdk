// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.compose

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.remaply.maps.directions.Route
import com.remaply.maps.directions.TravelProfile
import com.remaply.maps.directions.Waypoint
import com.remaply.maps.geo.LatLon
import com.remaply.maps.navigation.NavigationState

/**
 * [RemaplyNavigationView] as a classic Android [android.view.View], for apps and frameworks that do
 * not use Compose (XML layouts, Java, React Native). Call one of the `start` methods once, and
 * remove the view in [Listener.onExit].
 *
 * The session lives until the window's lifecycle is destroyed, so it survives the view being
 * detached and attached again; call [dispose] to end it earlier.
 */
open class RemaplyNavigationAndroidView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    /** Hosts the activity's back and permission handling when [context] is not the activity itself. */
    activity: ComponentActivity? = null,
) : FrameLayout(context, attrs) {

    /** What the navigation screen reports. Implement [onExit]; the others are optional. */
    interface Listener {
        /** The user closed navigation (the X button, Back, or Done after arriving). */
        fun onExit()
        fun onArrive() {}

        /** Each change of the session: progress along the route, rerouting, arrival. */
        fun onStateChange(state: NavigationState) {}
    }

    var listener: Listener? = null

    /**
     * Keep guiding while the app is in the background, with a notification showing the next turn
     * (see `RemaplyNavigationView`'s `backgroundNavigation`). Default true. Set it before `start`.
     */
    var backgroundNavigation: Boolean = true

    private sealed interface Trip {
        class ToDestination(val destination: Waypoint, val origin: LatLon?) : Trip
        class AlongRoute(val route: Route, val waypoints: List<Waypoint>) : Trip
    }

    private class Session(val trip: Trip, val profile: TravelProfile, val simulate: Boolean, val background: Boolean)

    private var session by mutableStateOf<Session?>(null)

    private val composeView = ComposeView(context).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            val current = session ?: return@setContent
            HostedActivity(activity) {
                val onExit = { listener?.onExit(); Unit }
                val onArrive = { listener?.onArrive(); Unit }
                val onStateChange = { state: NavigationState -> listener?.onStateChange(state); Unit }
                when (val trip = current.trip) {
                    is Trip.ToDestination -> RemaplyNavigationView(
                        destination = trip.destination,
                        onExit = onExit,
                        modifier = Modifier.fillMaxSize(),
                        origin = trip.origin,
                        profile = current.profile,
                        simulate = current.simulate,
                        onArrive = onArrive,
                        onStateChange = onStateChange,
                        backgroundNavigation = current.background,
                    )
                    is Trip.AlongRoute -> RemaplyNavigationView(
                        route = trip.route,
                        waypoints = trip.waypoints,
                        onExit = onExit,
                        modifier = Modifier.fillMaxSize(),
                        profile = current.profile,
                        simulate = current.simulate,
                        onArrive = onArrive,
                        onStateChange = onStateChange,
                        backgroundNavigation = current.background,
                    )
                }
            }
        }
    }

    init {
        addView(composeView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    /** Navigate to [destination], routing from the user's position (or [origin]). Only the first start counts. */
    fun start(destination: Waypoint, origin: LatLon?, profile: TravelProfile, simulate: Boolean) {
        if (session == null) session = Session(Trip.ToDestination(destination, origin), profile, simulate, backgroundNavigation)
    }

    /** Navigate along [route]; [waypoints] are the start, then the stops and destination. Only the first start counts. */
    fun start(route: Route, waypoints: List<Waypoint>, profile: TravelProfile, simulate: Boolean) {
        if (session == null) session = Session(Trip.AlongRoute(route, waypoints), profile, simulate, backgroundNavigation)
    }

    /** End the session and release the screen now. The view is unusable afterwards. */
    fun dispose() {
        composeView.disposeComposition()
    }
}

/**
 * Gives the content the activity's back and permission handling when the view's context is not
 * the activity (React Native's views have their own context), so `BackHandler` and permission
 * requests work.
 */
@Composable
internal fun HostedActivity(activity: ComponentActivity?, content: @Composable () -> Unit) {
    if (activity == null) {
        content()
    } else {
        CompositionLocalProvider(
            LocalActivityResultRegistryOwner provides activity,
            LocalOnBackPressedDispatcherOwner provides activity,
            LocalHostActivity provides activity,
            content = content,
        )
    }
}

/** The activity given to [HostedActivity], when the composition's context is not that activity. */
internal val LocalHostActivity = staticCompositionLocalOf<ComponentActivity?> { null }

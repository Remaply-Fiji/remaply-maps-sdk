// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.compose

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.remaply.maps.Remaply
import com.remaply.maps.compose.internal.Speech
import com.remaply.maps.directions.Route
import com.remaply.maps.directions.TravelProfile
import com.remaply.maps.directions.Waypoint
import com.remaply.maps.navigation.RemaplyNavigator

/**
 * The app's one navigation trip, kept outside the navigation screen: the navigator, the device
 * location that feeds it, and the voice that says its instructions. The screen shows it and ends
 * it; it outlives the screen when Android recreates the activity, and it keeps going while the
 * app is in the background.
 */
internal object NavigationSession {
    /** Created once and never closed: it lives as long as the app. */
    val navigator: RemaplyNavigator by lazy { Remaply.createNavigator() }

    private var appContext: Context? = null
    private var speech: Speech? = null
    private var location: DeviceLocation? = null
    private var background = false
    private var serviceRunning = false
    private var trip = 0
    private var screens = 0
    private val main = Handler(Looper.getMainLooper())

    /**
     * The number of the trip on now, or 0 when there is none. A trip is on from its start until
     * [stop]; arrival still counts, until the user leaves. A screen keeps the number of the trip it
     * started, so it only shows and ends its own.
     */
    val currentTrip: Int get() = if (navigator.state.value.isActive) trip else 0

    /**
     * Start a trip along [route], replacing the current one. Returns its number. With [background],
     * guidance carries on while the app is in the background (see [NavigationService]).
     */
    fun start(
        context: Context,
        route: Route,
        waypoints: List<Waypoint>,
        profile: TravelProfile,
        simulate: Boolean,
        background: Boolean,
    ): Int {
        val app = context.applicationContext
        appContext = app
        stopDevices()
        navigator.start(route, waypoints, profile, simulate)
        this.background = background
        val voice = Speech(app)
        speech = voice
        navigator.speechListener = { voice.say(it) }
        if (simulate) startService(app) else startLocation(app)
        return ++trip
    }

    /**
     * Follow the device's position, if the trip needs it and the app has location permission.
     * Call again after the user grants it; it does nothing when already following.
     */
    fun startLocation(context: Context) {
        val state = navigator.state.value
        if (!state.isActive || state.isSimulating) return
        val device = location ?: DeviceLocation(context.applicationContext).also { location = it }
        device.start(navigator::onLocation)
        startService(context.applicationContext)
    }

    /** End trip number [trip], if it is still the one on: no more location, voice or guidance. */
    fun stop(trip: Int) {
        if (trip != this.trip) return
        stopDevices()
        navigator.stop()
    }

    /** A navigation screen is showing; [hidden] when it goes away. */
    fun shown() {
        screens++
    }

    /**
     * A navigation screen went away. [Gone.FOR_GOOD]: its trip ends. [Gone.RECREATING]: Android is
     * recreating the activity (rotation); the trip ends unless a screen shows it again soon, as an
     * app that keeps its trip in plain `remember` does not. [Gone.RECLAIMED]: the activity was
     * reclaimed while in the background; the trip carries on until the user comes back.
     */
    fun hidden(trip: Int, gone: Gone) {
        screens--
        when (gone) {
            Gone.FOR_GOOD -> stop(trip)
            Gone.RECREATING -> main.postDelayed({ if (screens == 0) stop(trip) }, RECREATE_GRACE_MS)
            Gone.RECLAIMED -> Unit
        }
    }

    enum class Gone { FOR_GOOD, RECREATING, RECLAIMED }

    private const val RECREATE_GRACE_MS = 3_000L

    /** End the trip on now, whichever screen shows it (the notification's *End*). */
    fun end() = stop(trip)

    /**
     * The foreground service needs location permission (Android 14 checks it for the `location`
     * type), so it starts once the user has granted it, simulated drives included.
     */
    private fun startService(context: Context) {
        if (!background || serviceRunning || !hasLocationPermission(context)) return
        serviceRunning = NavigationService.start(context)
    }

    private fun hasLocationPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun stopDevices() {
        if (serviceRunning) appContext?.let(NavigationService::stop)
        serviceRunning = false
        location?.stop()
        location = null
        navigator.speechListener = null
        speech?.shutdown()
        speech = null
    }
}

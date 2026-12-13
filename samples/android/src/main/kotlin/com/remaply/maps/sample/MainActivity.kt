// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.sample

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.remaply.maps.Remaply
import com.remaply.maps.compose.HazardDetailCard
import com.remaply.maps.compose.RemaplyMap
import com.remaply.maps.compose.rememberHazardMapController
import com.remaply.maps.hazards.Hazard
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.remaply.maps.compose.RemaplyNavigationView
import com.remaply.maps.compose.TravelProfilePicker
import com.remaply.maps.compose.rememberDeviceLocation
import com.remaply.maps.directions.TravelProfile
import com.remaply.maps.directions.Waypoint
import com.remaply.maps.geo.LatLon
import com.remaply.maps.map.MapFocus
import com.remaply.maps.map.MapMarker
import com.remaply.maps.search.Place
import com.remaply.maps.search.SearchMode
import kotlinx.coroutines.CancellationException

/**
 * The Remaply Maps SDK in one screen: the map, place search, and navigation to the picked place by
 * car, motorcycle, on foot or by bicycle.
 * Everything Remaply comes from the SDK; this file is only the screen around it.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Development only: point the sample at another API (REMAPLY_API_BASE_URL in local.properties).
        if (BuildConfig.REMAPLY_API_BASE_URL.isNotBlank()) {
            Remaply.configure(BuildConfig.REMAPLY_API_KEY, BuildConfig.REMAPLY_API_BASE_URL)
        }
        enableEdgeToEdge()
        setContent { MaterialTheme { SampleScreen() } }
    }
}

private data class Trip(val destination: Waypoint, val origin: LatLon?, val profile: TravelProfile, val simulate: Boolean)

@Composable
private fun SampleScreen() {
    var trip by remember { mutableStateOf<Trip?>(null) }
    // The direction option, kept between trips. The SDK gives the options, labels and icons.
    var profile by remember { mutableStateOf(TravelProfile.DEFAULT) }
    trip?.let { current ->
        RemaplyNavigationView(
            destination = current.destination,
            origin = current.origin,
            profile = current.profile,
            simulate = current.simulate,
            onExit = { trip = null },
        )
        return
    }

    // Location, for the blue dot and for searching near the user.
    var permissionAsked by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permissionAsked++ }
    LaunchedEffect(Unit) {
        launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }
    val myLocation = rememberDeviceLocation(permissionAsked)

    // Suggestions as you type (categories and places), from the SDK. Closed when the screen goes away.
    val search = remember { Remaply.createSearchController(limit = 8, suggestions = true) }
    DisposableEffect(search) { onDispose { search.close() } }
    val results by search.state.collectAsState()

    var selected by remember { mutableStateOf<Place?>(null) }
    var focus by remember { mutableStateOf<MapFocus?>(null) }

    // Drivers' hazard reports around what the map shows. Tap one to see it and vote.
    val hazards = rememberHazardMapController()
    var hazard by remember { mutableStateOf<Hazard?>(null) }
    val scope = rememberCoroutineScope()

    val focusManager = LocalFocusManager.current
    fun select(place: Place) {
        focusManager.clearFocus() // Closes the keyboard.
        selected = place
        // An area further out, until its outline says how large it is.
        focus = MapFocus.Point(place.location, if (place.isArea) 10.0 else null)
    }

    // A province or island: fit all of it on screen. The map draws the outline itself (areaOutlineId).
    val area = selected?.takeIf { it.isArea }
    LaunchedEffect(area) {
        if (area == null) return@LaunchedEffect
        val outline = try {
            Remaply.search.areaOutline(area.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null // The area stays a pin.
        }
        outline?.bounds?.let { focus = MapFocus.Area(it) }
    }

    Box(Modifier.fillMaxSize()) {
        RemaplyMap(
            modifier = Modifier.fillMaxSize(),
            markers = (selected?.let { listOf(it) } ?: results.results).map { MapMarker(it.id, it.location, it.name, active = it.id == selected?.id) },
            showUserLocation = true,
            focus = focus,
            areaOutlineId = area?.id,
            onMarkerClick = { id -> results.results.firstOrNull { it.id == id }?.let(::select) },
            onCameraIdle = { camera -> search.setMapCenter(camera.center) },
            hazards = hazards,
            onHazardClick = { hazard = it },
        )

        Column(Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBars).padding(12.dp)) {
            Surface(shape = RoundedCornerShape(16.dp), shadowElevation = 4.dp) {
                OutlinedTextField(
                    value = results.text,
                    onValueChange = { selected = null; search.setText(it) },
                    placeholder = { Text("Search places") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search.submit() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (selected == null && results.suggestions.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(16.dp), shadowElevation = 4.dp, modifier = Modifier.padding(top = 8.dp)) {
                    LazyColumn(Modifier.heightIn(max = 280.dp)) {
                        items(results.suggestions) { suggestion ->
                            // A category is searched by the controller; a place is ours to show.
                            Column(Modifier.fillMaxWidth().clickable { search.pick(suggestion)?.let(::select) }.padding(16.dp)) {
                                Text(
                                    buildAnnotatedString {
                                        suggestion.parts.forEach { part ->
                                            if (part.isMatch) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part.text) } else append(part.text)
                                        }
                                    },
                                )
                                val place = suggestion.place
                                Text(
                                    when {
                                        place != null -> listOf(place.formattedCategory, place.formattedAddress).filter { it.isNotEmpty() }.joinToString(" · ")
                                        suggestion.area != null -> "Search in this area"
                                        else -> "Search nearby"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            } else if (selected == null && results.mode != SearchMode.SUGGEST && results.results.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(16.dp), shadowElevation = 4.dp, modifier = Modifier.padding(top = 8.dp)) {
                    LazyColumn(Modifier.heightIn(max = 280.dp)) {
                        itemsIndexed(results.results) { _, place ->
                            Column(
                                Modifier.fillMaxWidth().clickable { select(place) }.padding(16.dp),
                            ) {
                                Text(place.name, fontWeight = FontWeight.SemiBold)
                                Text(place.formattedAddress, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            results.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(8.dp)) }
        }

        hazard?.let { shown ->
            HazardDetailCard(
                shown,
                onVote = { vote ->
                    scope.launch {
                        runCatching { Remaply.hazards.vote(shown.id, vote) }.onSuccess { hazards.update(shown.id, shown.withVote(it)) }
                        hazard = null
                    }
                },
                onClose = { hazard = null },
                modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(12.dp),
            )
        }

        selected?.let { place ->
            Surface(
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                shadowElevation = 8.dp,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            ) {
                Column(Modifier.windowInsetsPadding(WindowInsets.navigationBars).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(place.name, style = MaterialTheme.typography.titleLarge)
                    Text(place.formattedAddress, style = MaterialTheme.typography.bodyMedium)
                    TravelProfilePicker(profile, onSelect = { profile = it }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val destination = Waypoint(place.name, place.location)
                        Button(onClick = { trip = Trip(destination, origin = null, profile, simulate = false) }) { Text("Navigate") }
                        // A simulated trip from the user's position: it moves by itself, no GPS needed after the start.
                        OutlinedButton(onClick = { trip = Trip(destination, origin = myLocation?.location, profile, simulate = true) }) { Text("Simulate") }
                        OutlinedButton(onClick = { selected = null }) { Text("Close") }
                    }
                }
            }
        }
    }
}

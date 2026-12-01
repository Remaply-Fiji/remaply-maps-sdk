// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

/**
 * The Remaply Maps SDK for React Native in one screen: the map, place search, and navigation (real
 * or simulated) to the picked place. Everything Remaply comes from @remaply/maps-react-native; this
 * file is only the screen around it.
 */

import { useEffect, useRef, useState } from 'react';
import {
  FlatList,
  Keyboard,
  Pressable,
  StatusBar,
  StyleSheet,
  Text,
  TextInput,
  View,
} from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';
import {
  RemaplyMapView,
  RemaplyNavigationView,
  formatAddress,
  formatCategory,
  formatDistance,
  isConfigured,
  requestLocationPermission,
  useSearch,
  type LatLon,
  type NavigationProgress,
  type Place,
  type RemaplyMapViewHandle,
} from '@remaply/maps-react-native';

/** Suva, for simulated drives without a location. */
const SUVA: LatLon = { lat: -18.1416, lon: 178.4419 };

interface Trip {
  place: Place;
  simulate: boolean;
}

export default function App() {
  return (
    <SafeAreaProvider>
      <StatusBar barStyle="dark-content" />
      <SampleScreen />
    </SafeAreaProvider>
  );
}

function SampleScreen() {
  const map = useRef<RemaplyMapViewHandle>(null);
  const [query, setQuery] = useState('');
  const [center, setCenter] = useState<LatLon | undefined>();
  const [selected, setSelected] = useState<Place | null>(null);
  const [trip, setTrip] = useState<Trip | null>(null);
  const [progress, setProgress] = useState<NavigationProgress | null>(null);
  const { results, isLoading, error } = useSearch(query, { near: center });

  useEffect(() => {
    // For the blue dot. The navigation screen asks by itself.
    requestLocationPermission().catch(() => {});
  }, []);

  const select = (place: Place) => {
    Keyboard.dismiss();
    setSelected(place);
    map.current?.flyTo(place.location, 16);
  };

  if (trip) {
    return (
      <View style={styles.fill}>
        <RemaplyNavigationView
          style={styles.fill}
          destination={{ label: trip.place.name, location: trip.place.location }}
          // A simulated drive starts in Suva, so it needs no location permission.
          origin={trip.simulate ? SUVA : undefined}
          simulate={trip.simulate}
          onProgress={setProgress}
          onReroute={() => console.log('Remaply: rerouting')}
          onArrive={() => console.log('Remaply: arrived')}
          onExit={() => {
            setTrip(null);
            setProgress(null);
          }}
        />
        {__DEV__ && progress ? (
          // What onProgress reports, for checking the events while developing.
          <Text style={styles.debug} pointerEvents="none">
            {progress.status} · {formatDistance(progress.distance_remaining_m)} left
          </Text>
        ) : null}
      </View>
    );
  }

  const shown = selected ? [selected] : results;

  return (
    <View style={styles.fill}>
      <RemaplyMapView
        ref={map}
        style={StyleSheet.absoluteFill}
        showsUserLocation
        markers={shown.map((place) => ({
          id: place.id,
          location: place.location,
          title: place.name,
          active: place.id === selected?.id,
        }))}
        onMarkerPress={(id) => {
          const place = results.find((p) => p.id === id);
          if (place) select(place);
        }}
        onCameraIdle={(camera) => setCenter(camera.center)}
      />

      <SafeAreaView edges={['top']} style={styles.top} pointerEvents="box-none">
        <TextInput
          style={styles.search}
          placeholder="Search places"
          value={query}
          onChangeText={(text) => {
            setQuery(text);
            setSelected(null);
          }}
          autoCorrect={false}
          clearButtonMode="while-editing"
        />
        {!isConfigured() ? (
          <Text style={styles.message}>
            Set REMAPLY_API_KEY (see samples/react-native/README.md) to show the map.
          </Text>
        ) : null}
        {error ? <Text style={styles.message}>{error.message}</Text> : null}
        {!selected && query.trim() !== '' && (results.length > 0 || isLoading) ? (
          <FlatList
            style={styles.results}
            keyboardShouldPersistTaps="handled"
            data={results}
            keyExtractor={(place) => place.id}
            ListEmptyComponent={<Text style={styles.row}>Searching…</Text>}
            renderItem={({ item }) => (
              <Pressable style={styles.row} onPress={() => select(item)}>
                <Text style={styles.title}>{item.name}</Text>
                <Text style={styles.subtitle} numberOfLines={1}>
                  {formatAddress(item) || formatCategory(item.category)}
                </Text>
              </Pressable>
            )}
          />
        ) : null}
      </SafeAreaView>

      {selected ? (
        <SafeAreaView edges={['bottom']} style={styles.card}>
          <Text style={styles.title}>{selected.name}</Text>
          <Text style={styles.subtitle}>
            {formatAddress(selected) || formatCategory(selected.category)}
          </Text>
          <View style={styles.buttons}>
            <Pressable
              style={[styles.button, styles.primary]}
              onPress={() => setTrip({ place: selected, simulate: false })}
            >
              <Text style={styles.primaryText}>Navigate</Text>
            </Pressable>
            <Pressable
              style={styles.button}
              onPress={() => setTrip({ place: selected, simulate: true })}
            >
              <Text>Simulate</Text>
            </Pressable>
            <Pressable style={styles.button} onPress={() => setSelected(null)}>
              <Text>Close</Text>
            </Pressable>
          </View>
        </SafeAreaView>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  fill: { flex: 1 },
  top: { position: 'absolute', top: 0, left: 12, right: 12, gap: 8 },
  search: {
    marginTop: 8,
    padding: 14,
    borderRadius: 14,
    backgroundColor: 'white',
    fontSize: 16,
    shadowColor: '#000',
    shadowOpacity: 0.15,
    shadowRadius: 6,
    shadowOffset: { width: 0, height: 2 },
    elevation: 4,
  },
  results: { maxHeight: 320, borderRadius: 14, backgroundColor: 'white', elevation: 4 },
  row: { paddingHorizontal: 14, paddingVertical: 10 },
  title: { fontSize: 16, fontWeight: '600' },
  subtitle: { color: '#5f6670', marginTop: 2 },
  message: { padding: 12, borderRadius: 12, backgroundColor: '#333', color: 'white' },
  card: {
    position: 'absolute',
    left: 0,
    right: 0,
    bottom: 0,
    padding: 16,
    borderTopLeftRadius: 20,
    borderTopRightRadius: 20,
    backgroundColor: 'white',
    elevation: 8,
  },
  buttons: { flexDirection: 'row', gap: 8, marginTop: 12 },
  button: {
    paddingVertical: 10,
    paddingHorizontal: 16,
    borderRadius: 20,
    backgroundColor: '#eef1f5',
  },
  primary: { backgroundColor: '#1a73e8' },
  primaryText: { color: 'white', fontWeight: '600' },
  debug: {
    position: 'absolute',
    top: 260,
    alignSelf: 'center',
    padding: 6,
    borderRadius: 8,
    backgroundColor: 'rgba(0,0,0,0.6)',
    color: 'white',
    fontSize: 12,
  },
});

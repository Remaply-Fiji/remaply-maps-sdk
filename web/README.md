# Remaply Maps for the web

The [Remaply](https://remaply.com) map, place search and directions for websites, on
[MapLibre GL JS](https://maplibre.org). The web counterpart of the Remaply Maps SDK for Android and
iOS, on the same Remaply API.

```ts
import "maplibre-gl/dist/maplibre-gl.css";
import { configure, RemaplyMap, search, route, routePoints } from "@remaply/maps";

configure({ apiKey: "rmp_pk_..." });

const map = new RemaplyMap({ container: "map", showUserLocation: true });

const [hospital] = await search("CWM Hospital", { near: map.getCenter() });
const [best] = await route([map.getCenter(), hospital.location], { profile: "car" });

map.setMarkers([{ id: hospital.id, location: hospital.location, label: hospital.name, active: true }]);
map.setRoutes([{ id: "best", points: routePoints(best), active: true }]);
map.fitBounds();
```

## What's included

| | |
|---|---|
| **Map** | `RemaplyMap`: the Remaply style and vector tiles (roads, buildings, building numbers, places) with markers, routes, zoom and location buttons, camera control. Or `loadStyle()` + `transformRequest` for your own MapLibre map |
| **Search** | `search()`: places and addresses as you type, biased to a point. `nearby()`: places around a point, by category |
| **Directions** | `route()`: routes for car, motorcycle, walking, cycling and truck, with alternatives, stops and turn-by-turn steps |
| **API key** | `configure()`: one publishable key; it goes only to the Remaply API, never to other hosts |

The navigation screen (guidance, voice, rerouting) is in the Android and iOS SDKs; the web package
has the navigation map mode and camera (see [Navigation mode](#navigation-mode)).

## Install

```sh
npm install @remaply/maps maplibre-gl
```

`maplibre-gl` 5 or 6 is a peer dependency, so your app controls its version. Import its CSS once
(`maplibre-gl/dist/maplibre-gl.css`).

### Bundlers (MapLibre 6)

MapLibre 6 runs its worker from a separate file, `maplibre-gl-worker.mjs`, next to its own module.
Bundlers that merge MapLibre into your bundle do not copy that file, and the map stays empty. Tell
MapLibre where the file is, once, before creating a map:

```ts
// Vite
import { setWorkerUrl } from "maplibre-gl";
import workerUrl from "maplibre-gl/dist/maplibre-gl-worker.mjs?url";
setWorkerUrl(workerUrl);
```

```ts
// webpack 5, Rspack, Parcel
import { setWorkerUrl } from "maplibre-gl";
setWorkerUrl(new URL("maplibre-gl/dist/maplibre-gl-worker.mjs", import.meta.url).href);
```

If you forget, `RemaplyMap` shows a message saying so. MapLibre 5 needs none of this.

## API key

Every request (style, tiles, search, routes) carries your Remaply API key. Use a **publishable**
key (`rmp_pk_...`) from Remaply Console with the scopes you use:

| Scope | Used for |
|---|---|
| `styles` | The map style |
| `tiles` | Map tiles and icons |
| `search` | `search()` |
| `geocode` | `nearby()` |
| `routing` | `route()` |

```ts
configure({ apiKey: import.meta.env.VITE_REMAPLY_API_KEY });
```

A key in a web page is public: anyone can read it from your site. So:

- **Restrict it to your website's origins** in Remaply Console (`https://www.example.com`,
  `https://*.example.com`). Browsers send the page's origin with every request, and the API
  refuses the key from other sites (`api_key_restricted`). Add `http://localhost:5173` (or your dev
  server) to a separate development key.
- Give it **only the scopes it needs** and a **quota**.
- **Never use a secret key** (`rmp_sk_...`). The SDK refuses to send one: requests fail with
  `secret_api_key`, `isConfigured()` is false, and the console says to rotate it.

How the key is sent: the SDK's own requests (style, TileJSON, search, routes) put it in the
`X-Api-Key` header. The map's tile, sprite and font requests put it in the URL (`?key=`), so the
browser does not send a CORS preflight for every tile. Either way it goes only to the API's exact
origin (scheme, host and port) over HTTPS: font servers and other hosts in a style never get it.

`configure({ apiKey, apiBaseUrl })` points the SDK at another Remaply API, such as staging. The URL
must be `https://` (`http://` only for `localhost`); anything else throws.

## Map

```ts
const map = new RemaplyMap({
  container: "map",                 // an element or its id; give it a size
  center: { lat: -17.8, lon: 177.4 },
  zoom: 12,
  showUserLocation: true,           // a button that shows the user's position
  onMarkerClick: (marker) => console.log(marker.id),
  onMapClick: (location) => console.log(location),
  onError: (message, error) => report(error),
});

await map.ready;                    // the Remaply style has loaded

map.setMarkers([
  { id: "start", location: a, variant: "origin" },          // a ring
  { id: "stop", location: b, variant: "stop" },              // a small ring
  { id: "end", location: c, label: "CWM Hospital", active: true }, // a red pin with a label
]);
map.setRoutes(routes.map((r, i) => ({ id: `r${i}`, points: routePoints(r), active: i === 0 })));
map.fitBounds();                    // every route and marker on screen
map.flyTo({ lat: -18.1416, lon: 178.4419 }, 16);
map.remove();                       // when the map goes away
```

If the style cannot load (no key, a missing scope, a key not allowed on this site), the map shows
the reason itself and `ready` rejects. `map.reloadStyle()` tries again.

`map.maplibre` is the MapLibre map underneath, for anything else (layers, events, camera).
`mapOptions` passes more MapLibre options (`maxZoom`, `hash`, `cooperativeGestures`...). The
attribution control is always on: the data licences require it.

### Navigation mode

While someone drives along a route, switch the map to navigation mode, as the apps do: buildings
in 3D, and buildings and building numbers one zoom level earlier. Follow the driver with the apps'
camera:

```ts
import { NAVIGATION_CAMERA, navigationZoom } from "@remaply/maps";

map.setNavigating(true); // or setNavigationMode(maplibreMap, true) on your own MapLibre map
map.maplibre.easeTo({
  center: [lon, lat],
  bearing: heading,
  zoom: navigationZoom(speedMps), // 17 in town, 16 from 60 km/h, 15.5 from 90 km/h
  pitch: NAVIGATION_CAMERA.TILT, // 50°
});
map.setNavigating(false); // back to the normal map
```

`configure({ navigationBuildings3D: false })` keeps the buildings flat while navigating.
Turn-by-turn guidance itself (the navigation screen, voice, rerouting) is in the Android and iOS SDKs.

### Your own MapLibre map

```ts
import { Map } from "maplibre-gl";
import { loadStyle, transformRequest } from "@remaply/maps";

const map = new Map({ container: "map", style: await loadStyle(), transformRequest });
```

`transformRequest` adds the key to requests for the Remaply API only.

### Your own style

`configure({ apiKey, mapStyleUrl: "https://example.com/style.json" })` shows your MapLibre style
instead of Remaply's. It needs a vector source named `remaply`; the SDK points it at the Remaply
tiles. The tile layers are `buildings`, `roads`, `addresses`, `pois`, `admin_boundaries` and
`admin_labels`.

`buildingMinZoom` and `addressNumberMinZoom` (default 15) set the zoom from which buildings and
building numbers show; `null` keeps the tiles' own zooms.

## Search

```ts
const controller = new AbortController();
const places = await search("hospital", {
  near: map.getCenter(),  // nearest first
  limit: 8,
  signal: controller.signal, // cancel when the user types again
});

const atms = await nearby(map.getCenter(), { categories: ["atm"], radiusM: 2000 });

formatAddress(places[0]);       // "12 Victoria Parade, Suva, Fiji"
formatCategory("fast_food");    // "Fast food"
NEARBY_CATEGORIES;              // the categories the Remaply apps offer
```

## Directions

```ts
const routes = await route([start, stop, destination], {
  profile: "car",       // "car" | "motorcycle" | "foot" | "bicycle" | "truck"
  alternatives: 2,      // only for two points
});

const best = routes[0];
formatDuration(best.duration_s);   // "1 h 2 min"
formatDistance(best.distance_m);   // "12.4 km"
mainRoad(best);                    // "Queens Road", for "via Queens Road"
best.legs[0].steps.map((s) => [maneuverOf(s.type), s.instruction]);
```

Up to 10 points per route.

## Errors

API errors are `RemaplyApiError` with a stable `code` (`scope_not_allowed`, `route_not_found`,
`api_key_restricted`...) and an HTTP `status`. For copy to show users:

```ts
try {
  await route(points);
} catch (error) {
  if (isCancelled(error)) return;
  showMessage(directionsErrorMessage(error)); // or searchErrorMessage, mapErrorMessage
}
```

Requests time out after 20 seconds, and network errors, `5xx` and `429` are retried twice.

## Licence and attribution

Copyright 2026 Remaply. The SDK source code is licensed under Apache-2.0; see `LICENSE` and
`NOTICE`. The licence covers the code only. Using the Remaply API, tiles and data needs an API key
and is governed by the Remaply Terms of Service.

Map data © Remaply, © OpenStreetMap contributors (ODbL), © Overture Maps Foundation, © ESA
WorldCover project 2021 / Contains modified Copernicus Sentinel data (2021) processed by ESA
WorldCover consortium (CC BY 4.0). The map keeps its attribution visible; do not hide it. If you
show search results without the map, credit these sources on your site. MapLibre GL JS is
BSD-3-Clause.

## Sample

[`samples/web`](https://github.com/Remaply-Fiji/remaply-maps-sdk/tree/main/samples/web): a map
with place search and directions to the place you pick.

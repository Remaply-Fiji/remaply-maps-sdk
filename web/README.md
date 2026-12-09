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
| **Turn-by-turn preview** | `previewSteps()` / `StepPreview`: step through a route's turns before setting off, with Back, Next and Exit preview, as in the apps' route planner |
| **API key** | `configure()`: one publishable key; it goes only to the Remaply API, never to other hosts |

Live turn-by-turn navigation (following your location, voice, re-routing) is in the Android and
iOS SDKs only. The web previews the turns.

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
| `search` | `search()`, `categories()`, `areaOutline()` |
| `autocomplete` | `autocomplete()` |
| `geocode` | `nearby()`, `nearbyInArea()` |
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

### Area outlines

When the user picks a province or an island, outline it and fit it on screen, as Remaply's web app:

```ts
if (isArea(place)) {
  map.setAreaOutline(place.id);                  // drawn from the map's tiles; null removes it
  const outline = await areaOutline(place.id);   // null for most towns: known only by a point
  const bounds = outline && outlineBounds(outline);
  if (bounds) map.fitBounds(bounds);
  else map.flyTo(place.location, 10);
}
```

On your own MapLibre map with `loadStyle()`, call `setAreaOutline(maplibreMap, areaId)`.

### Route preview

Plan a route and show it before anyone sets off: the chosen route in blue, alternatives grey, the
start and destination labelled.

```ts
const routes = await route([from, to], { alternatives: 2 });
map.setRoutes(routes.map((r, i) => ({ id: `r${i}`, points: routePoints(r), active: i === 0 })));
map.setRouteEnds({ location: from, label: "Your location" }, { location: to, label: "CWM Hospital" });
map.fitBounds();
```

On your own MapLibre map, `RoutePreview` draws the same:

```ts
const preview = new RoutePreview(maplibreMap);
preview.set({ routes: [...], from: { location: from, label: "Your location" }, to: { location: to, label: "CWM Hospital" } });
preview.fit();
```

Show a route's turn-by-turn steps from `route()` (`legs[].steps[].instruction`, `maneuverOf(type)`)
as a list, or step through them on the map (below).

### Turn-by-turn preview

Step through a route's turns before setting off, as the Preview in the apps' route planner: each
step flies the camera to that turn, zoomed in (16.5), tilted (45°) and facing the way you will
travel, with the buildings in 3D, and marks it on the route. A panel at the bottom of the map shows the turn's icon, its
instruction ("Turn right onto Milverton Road", "for 400 m"), progress (`3 / 12`), **Back**,
**Next** (**Arrived** on the last step) and **Exit preview**, which puts the camera back where it
was. The Left and Right arrow keys go back and forward; Escape exits.

```ts
const [best] = await route([from, to]);
map.setRoutes([{ id: "best", points: routePoints(best), active: true }]);
map.previewSteps(best);         // false for a route without steps

map.stepPreview.next();         // or back(), goTo(4), exit()
map.stepPreview.state;          // { index, count, step, isFirst, isLast }, null when not previewing
```

A ferry crossing is framed whole, flat and north up, rather than zoomed in on its start. On a
route with stops, the departure from each stop is left out: the arrival there shows it.

Options, as `new RemaplyMap({ stepPreview: { ... } })` or on your own MapLibre map with
`new StepPreview(maplibreMap, { ... })` and `start(route)`:

| | |
|---|---|
| `panel` | The built-in panel. Default `true`; `false` to draw your own from `onChange` |
| `theme` | `"light"`, `"dark"` or `"auto"` (the system setting). Default `"auto"` |
| `onChange` | `(state) => ...` on every step shown, and `null` when the preview ends |
| `keyboard` | Arrow keys and Escape. Default `true` |
| `buildings3D` | Buildings in 3D while previewing, flat again on exit. Default `true` |
| `zoom`, `pitch` | The close-in camera on a turn. Default 16.5 and 45 |
| `padding` | Space kept clear of the turn, in pixels. Default: room for the panel |

For your own panel, `previewSteps(route)` gives the steps (`instruction`, `distance`, `maneuver`,
`location`, `bearing`) and `maneuverIconSvg(maneuver)` the icon the built-in panel draws.

This is a preview: it does not follow your location, speak, or re-route.

The 3D buildings are the style's navigation mode, as in the Android and iOS apps while driving:
each building raised to its height (`height_m`, else 3 m a floor, else 6 m; based `min_floors`
up), in the map's building colour at 85% opacity, under the labels, and buildings and their numbers
one zoom level earlier. They need the Remaply style from `loadStyle()` (as `RemaplyMap` and your own
MapLibre map with `loadStyle()` use). `setNavigationMode(maplibreMap, on)` switches it yourself;
`configure({ navigationBuildings3D: false })` keeps buildings flat in it everywhere.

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

`search()` also takes `area`, `categories`, `radiusM` (with `near`) and `country`. `nearby()` takes a
radius of up to 150 km and up to 50 results.

### Suggestions

Categories and places while the user types. Wait until typing pauses (about 250 ms) and abort the
request before.

```ts
const suggestions = await autocomplete("pharmacy in lab", { near: map.getCenter(), signal });

splitHighlight(suggestions[0]); // [{ text: "Pharmacy", match: true }, ...]: show matches in bold

// When one is picked:
if (s.place) show(s.place);
else if (s.category && s.area) await nearbyInArea(s.area, { categories: [s.category] }); // "Pharmacy in Labasa"
else if (s.category) await nearby(map.getCenter(), { categories: [s.category], radiusM: 20_000 });
```

`categories()` lists every category code with its name and number of places, and the other names
`categories` takes (`fuel` for `fueling_station`). For errors, `searchErrorMessage(error, "autocomplete")`
names the scope that is missing.

## Directions

```ts
const routes = await route([start, stop, destination], {
  profile: "car",       // a TRAVEL_PROFILES profile ("car" | "motorcycle" | "foot" | "bicycle"), or "truck"
  alternatives: 2,      // only for two points
});

const best = routes[0];
formatDuration(best.duration_s);   // "1 h 2 min"
formatDistance(best.distance_m);   // "12.4 km"
mainRoad(best);                    // "Queens Road", for "via Queens Road"
best.legs[0].steps.map((s) => [maneuverOf(s.type), s.instruction]);
```

Up to 10 points per route.

The direction options of every Remaply app are `TRAVEL_PROFILES`: Drive, Motorcycle, Walk and
Cycle, in that order, each `{ profile, label, icon }` (`icon` is a Material Symbols name), with
`DEFAULT_TRAVEL_PROFILE` (`"car"`) chosen first. Build your picker from it:

```ts
for (const { profile, label } of TRAVEL_PROFILES) {
  const button = document.createElement("button");
  button.textContent = label;
  button.onclick = () => showRoutes(profile);
  picker.append(button);
}
```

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

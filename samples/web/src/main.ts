import "maplibre-gl/dist/maplibre-gl.css";
import { setWorkerUrl } from "maplibre-gl";
// MapLibre 6 runs its worker from a separate file: let Vite copy it and tell MapLibre where it is.
import maplibreWorkerUrl from "maplibre-gl/dist/maplibre-gl-worker.mjs?url";
import {
  RemaplyMap,
  configure,
  directionsErrorMessage,
  formatAddress,
  formatDistance,
  formatDuration,
  isCancelled,
  mainRoad,
  route,
  routePoints,
  search,
  searchErrorMessage,
  type LatLon,
  type Place,
  type Route,
} from "@remaply/maps";

setWorkerUrl(maplibreWorkerUrl);

configure({
  apiKey: import.meta.env.VITE_REMAPLY_API_KEY ?? "",
  apiBaseUrl: import.meta.env.VITE_REMAPLY_API_BASE_URL || undefined,
});

const input = document.querySelector<HTMLInputElement>("#q")!;
const list = document.querySelector<HTMLUListElement>("#results")!;
const status = document.querySelector<HTMLDivElement>("#status")!;
const previewButton = document.querySelector<HTMLButtonElement>("#preview")!;

const map = new RemaplyMap({
  container: "map",
  showUserLocation: true,
  onMapClick: (location) => {
    if (!map.stepPreview.active) void directionsTo({ id: "pin", name: "Dropped pin", location } as Place);
  },
  // The search panel steps aside while the turns are previewed.
  stepPreview: { onChange: (state) => document.body.classList.toggle("previewing", state !== null) },
});

/** The route shown, to step through its turns. */
let shown: Route | undefined;
previewButton.addEventListener("click", () => {
  if (shown) map.previewSteps(shown);
});

// Search as you type: debounced, and each new search cancels the one before.
let timer: ReturnType<typeof setTimeout> | undefined;
let pending: AbortController | undefined;
input.addEventListener("input", () => {
  clearTimeout(timer);
  pending?.abort();
  const query = input.value.trim();
  if (query.length < 2) {
    list.replaceChildren();
    status.textContent = "";
    return;
  }
  timer = setTimeout(async () => {
    pending = new AbortController();
    try {
      const places = await search(query, { near: map.getCenter(), limit: 8, signal: pending.signal });
      showResults(places);
      status.textContent = places.length ? "" : "No results.";
    } catch (error) {
      if (!isCancelled(error)) status.textContent = searchErrorMessage(error);
    }
  }, 250);
});

function showResults(places: Place[]) {
  list.replaceChildren(
    ...places.map((place) => {
      const item = document.createElement("li");
      item.tabIndex = 0;
      const name = document.createElement("strong");
      name.textContent = place.name;
      const address = document.createElement("small");
      address.textContent = formatAddress(place);
      item.append(name, address);
      const pick = () => void directionsTo(place);
      item.addEventListener("click", pick);
      item.addEventListener("keydown", (e) => e.key === "Enter" && pick());
      return item;
    }),
  );
}

/** Driving directions from where the map is (or the user is) to [place]. */
async function directionsTo(place: Place) {
  list.replaceChildren();
  input.value = place.name;
  const from: LatLon = await currentPosition().catch(() => map.getCenter());
  map.setMarkers([
    { id: "from", location: from, variant: "origin" },
    { id: place.id, location: place.location, label: place.name, active: true },
  ]);
  status.textContent = "Finding a route…";
  map.stepPreview.exit();
  shown = undefined;
  previewButton.hidden = true;
  try {
    const routes = await route([from, place.location], { profile: "car", alternatives: 1 });
    map.setRoutes(routes.map((r, i) => ({ id: `route-${i}`, points: routePoints(r), active: i === 0 })));
    map.fitBounds();
    const best = routes[0];
    shown = best;
    previewButton.hidden = !best?.legs.some((leg) => leg.steps.length > 0);
    if (best) {
      const via = mainRoad(best);
      status.textContent = `${formatDuration(best.duration_s)} · ${formatDistance(best.distance_m)}${via ? ` · via ${via}` : ""}`;
    }
  } catch (error) {
    map.setRoutes([]);
    map.flyTo(place.location, 16);
    status.textContent = directionsErrorMessage(error);
  }
}

function currentPosition(): Promise<LatLon> {
  return new Promise((resolve, reject) => {
    if (!navigator.geolocation) return reject(new Error("no geolocation"));
    navigator.geolocation.getCurrentPosition(
      (p) => resolve({ lat: p.coords.latitude, lon: p.coords.longitude }),
      reject,
      { timeout: 5000, maximumAge: 60_000 },
    );
  });
}

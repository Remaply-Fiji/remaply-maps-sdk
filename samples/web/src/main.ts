import "maplibre-gl/dist/maplibre-gl.css";
import { setWorkerUrl } from "maplibre-gl";
// MapLibre 6 runs its worker from a separate file: let Vite copy it and tell MapLibre where it is.
import maplibreWorkerUrl from "maplibre-gl/dist/maplibre-gl-worker.mjs?url";
import {
  RemaplyMap,
  areaOutline,
  autocomplete,
  configure,
  directionsErrorMessage,
  formatAddress,
  formatCategory,
  formatDistance,
  formatDuration,
  isArea,
  isCancelled,
  mainRoad,
  nearby,
  nearbyInArea,
  outlineBounds,
  route,
  routePoints,
  search,
  searchErrorMessage,
  splitHighlight,
  type LatLon,
  type Place,
  type Route,
  type Suggestion,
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

// Suggestions as you type: debounced, and each new request cancels the one before. Enter searches the text.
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
      const suggestions = await autocomplete(query, { near: map.getCenter(), limit: 8, signal: pending.signal });
      list.replaceChildren(...suggestions.map(suggestionItem));
      status.textContent = suggestions.length ? "" : "No suggestions.";
    } catch (error) {
      if (!isCancelled(error)) status.textContent = searchErrorMessage(error, "autocomplete");
    }
  }, 250);
});
input.addEventListener("keydown", (e) => {
  const query = input.value.trim();
  if (e.key === "Enter" && query) void showResults("search", (signal) => search(query, { near: map.getCenter(), signal }));
});

function suggestionItem(suggestion: Suggestion): HTMLLIElement {
  const { place } = suggestion;
  const title = document.createElement("span");
  // What matches the typed text in bold.
  title.append(
    ...splitHighlight(suggestion).map((part) => {
      const node = document.createElement(part.match ? "strong" : "span");
      node.textContent = part.text;
      return node;
    }),
  );
  const detail = place
    ? [formatCategory(place.category), formatAddress(place)].filter(Boolean).join(" · ")
    : suggestion.area ? "Search in this area" : "Search nearby";
  return listItem(title, detail, () => pickSuggestion(suggestion));
}

/** A category is searched, in its area or around the map centre; a place is shown. */
function pickSuggestion({ text, place, category, area }: Suggestion) {
  if (place) return pickPlace(place);
  if (!category) return;
  input.value = text;
  void showResults("geocode", (signal) =>
    area
      ? nearbyInArea(area, { categories: [category], signal })
      : nearby(map.getCenter(), { categories: [category], radiusM: 20_000, signal }),
  );
}

async function showResults(scope: "search" | "geocode", request: (signal: AbortSignal) => Promise<Place[]>) {
  clearTimeout(timer);
  pending?.abort();
  pending = new AbortController();
  try {
    const places = await request(pending.signal);
    list.replaceChildren(
      ...places.map((place) => {
        const name = document.createElement("strong");
        name.textContent = place.name;
        return listItem(name, formatAddress(place), () => pickPlace(place));
      }),
    );
    status.textContent = places.length ? "" : "No results.";
  } catch (error) {
    if (!isCancelled(error)) status.textContent = searchErrorMessage(error, scope);
  }
}

function listItem(title: HTMLElement, detail: string, pick: () => void): HTMLLIElement {
  const item = document.createElement("li");
  item.tabIndex = 0;
  const small = document.createElement("small");
  small.textContent = detail;
  item.append(title, small);
  item.addEventListener("click", pick);
  item.addEventListener("keydown", (e) => e.key === "Enter" && pick());
  return item;
}

function pickPlace(place: Place) {
  clearTimeout(timer);
  pending?.abort();
  if (isArea(place)) void showArea(place);
  else void directionsTo(place);
}

/** The area last picked, so a slow outline does not move the map after another pick. */
let shownArea: string | null = null;

/** A province, an island, a town: its outline, fitted on screen. Most towns have none: a pin. */
async function showArea(place: Place) {
  list.replaceChildren();
  input.value = place.name;
  status.textContent = formatAddress(place);
  map.stepPreview.exit();
  shown = undefined;
  previewButton.hidden = true;
  map.setRoutes([]);
  map.setMarkers([{ id: place.id, location: place.location, label: place.name, active: true }]);
  map.setAreaOutline(place.id);
  shownArea = place.id;
  const outline = await areaOutline(place.id).catch(() => null);
  if (shownArea !== place.id) return;
  const bounds = outline && outlineBounds(outline);
  if (bounds) map.fitBounds(bounds);
  else map.flyTo(place.location, 10);
}

/** Driving directions from where the map is (or the user is) to [place]. */
async function directionsTo(place: Place) {
  list.replaceChildren();
  shownArea = null;
  map.setAreaOutline(null);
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

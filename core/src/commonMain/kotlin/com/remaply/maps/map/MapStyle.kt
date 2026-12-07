// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.map

import com.remaply.maps.RemaplyConfig
import com.remaply.maps.geo.LatLon
import com.remaply.maps.api.RemaplyApiException
import com.remaply.maps.api.RemaplyClient
import com.remaply.maps.api.apiKeyErrorMessage
import com.remaply.maps.util.Cancellable
import com.remaply.maps.util.toUserMessage
import com.remaply.maps.util.watchState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Settings of the map, as `features/map/config.ts` in the web app. */
object MapSettings {
    /** Id of the vector tile source in the style file. Its URL is replaced with the API this app uses. */
    const val SOURCE = "remaply"

    /**
     * Start position before the user's location is known. Suva, Fiji: the data covers Fiji first.
     * At [BUILDING_MIN_ZOOM], so buildings and their numbers show when the map opens.
     */
    val initialCamera = MapCamera(center = LatLon(-18.1416, 178.4419), zoom = 15.0)

    /** Default of `Remaply.buildingMinZoom`: the first zoom the tiles have buildings in. */
    const val BUILDING_MIN_ZOOM = 15.0

    /** Default of `Remaply.addressNumberMinZoom`: the first zoom the tiles have building numbers in. */
    const val ADDRESS_NUMBER_MIN_ZOOM = 15.0

    /**
     * Label fonts, for styles whose `glyphs` MapLibre Native cannot load (Remaply's default style
     * names `mapbox://fonts/...`). The web app also takes its fonts from OpenFreeMap for now,
     * because the production API does not serve glyphs yet.
     */
    const val FALLBACK_GLYPHS = "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf"

    /** Tile layer of building numbers (addresses). Each feature has a `min_zoom`, 18 in the current tiles. */
    const val ADDRESS_SOURCE_LAYER = "addresses"

    /** Tile layer of buildings. Each feature has a `min_zoom`, 17 in the current tiles. */
    const val BUILDING_SOURCE_LAYER = "buildings"

    /**
     * Suffix of the navigation copies of the building and building-number layers (see
     * [MapStyleLoader.prepareStyle]): each shows its features one zoom level before their own
     * `min_zoom`. The map views show them, and hide the originals, while navigating, so buildings
     * and their numbers are visible from the [NavigationCamera] zooms. See
     * [NavigationCamera.visibleLayers].
     */
    const val NAVIGATION_LAYER_SUFFIX = "-app-navigation"

    /**
     * Height of one storey, in metres: buildings with a floor count but no measured height
     * (`num_floors`), and the base of those that start above the ground (`min_floors`).
     */
    const val BUILDING_FLOOR_HEIGHT_M = 3.0

    /** Height of a building with neither a measured height nor a floor count: two storeys. */
    const val BUILDING_DEFAULT_HEIGHT_M = 6.0

    /** Colour of the 3D buildings when the style's building layer has no `fill-color`. */
    const val BUILDING_3D_COLOR = "#dcdfeb"

    /**
     * Tile layer of the boundaries of areas and islands, by the id search gives them. Map styles do
     * not draw it: the SDK adds two layers that show one area ([AreaOutlineLayers]).
     */
    const val AREA_OUTLINE_SOURCE_LAYER = "area_outlines"

    /** Opacity of the 3D buildings: solid enough to read as blocks, the street behind still shows. */
    const val BUILDING_3D_OPACITY = 0.85
}

/**
 * The outline of one area on the map: a light fill and a dashed border, as in the web app. The style
 * from [MapStyleLoader] has both layers, filtered to no area; the map views set the filter to
 * `["==", ["get", "id"], <area id>]`.
 */
object AreaOutlineLayers {
    const val FILL = "remaply-sdk-area-outline-fill"
    const val LINE = "remaply-sdk-area-outline-line"
    const val COLOR = "#d93025"
    val ids: List<String> = listOf(FILL, LINE)
}

/** Tile layers whose style layers get a navigation copy (see [MapSettings.NAVIGATION_LAYER_SUFFIX]). */
private val NAVIGATION_SOURCE_LAYERS = setOf(MapSettings.ADDRESS_SOURCE_LAYER, MapSettings.BUILDING_SOURCE_LAYER)

// Copy of the GET /v1/tiles/{tileset}.json contract (app/features/tiles/schemas.py in the API).
@Serializable
internal data class TileJson(
    val tiles: List<String>,
    val minzoom: Int = 0,
    val maxzoom: Int = 15,
    val bounds: List<Double>? = null,
    val attribution: String? = null,
)

class MapStyleException(message: String) : Exception(message)

/**
 * Loads the MapLibre style as JSON text, ready for `Style.Builder().fromJson()` (Android) or
 * `MLNMapView.styleJSON` (iOS): the style file, with its `remaply` source pointed at the tiles of
 * the API this app uses, as `MapView.tsx` does in the web app.
 *
 * The key is not written into the style. The map views add [RemaplyClient.requestHeaders] to the
 * map's requests to the API host, so keys restricted to apps work for tiles too.
 */
class MapStyleLoader internal constructor(private val client: RemaplyClient) {

    @Throws(Exception::class)
    suspend fun loadStyleJson(): String = coroutineScope {
        val styleUrl = RemaplyConfig.mapStyleUrl.trim()
        val tileset = RemaplyConfig.mapTileset.ifBlank { "remaply" }
        val styleText = async {
            if (styleUrl.isNotEmpty()) client.getText(styleUrl) else client.getText(client.url("/v1/styles/default.json"))
        }
        val tileJson = async {
            client.get("/v1/tiles/${tileset.encodePath()}.json", emptyMap(), TileJson.serializer())
        }
        val prepared = prepareStyle(styleText.await(), tileJson.await(), tileset)
        withReachableGlyphs(prepared)
    }

    /**
     * Fonts of the style when its host serves them, else [MapSettings.FALLBACK_GLYPHS]: an API
     * environment can name its own `/v1/fonts` before it serves them, and without fonts the map
     * has no labels at all. One small request per style load.
     */
    private suspend fun withReachableGlyphs(styleJson: String): String {
        val style = client.json.parseToJsonElement(styleJson).jsonObject
        val glyphs = style["glyphs"]?.jsonPrimitive?.contentOrNull ?: return styleJson
        if (glyphs == MapSettings.FALLBACK_GLYPHS) return styleJson
        val font = firstFont(style) ?: return styleJson
        val probe = glyphs.replace("{fontstack}", font.replace(" ", "%20")).replace("{range}", "0-255")
        val reachable = try {
            // Glyphs are binary: read as bytes. As text, Kotlin/Native (iOS) throws on the
            // invalid UTF-8 and every style load failed.
            client.getBytes(probe)
            true
        } catch (e: RemaplyApiException) {
            false
        }
        if (reachable) return styleJson
        return JsonObject(style.toMutableMap().apply { put("glyphs", JsonPrimitive(MapSettings.FALLBACK_GLYPHS)) }).toString()
    }

    /** The first font named literally in a symbol layer, for the glyph check. */
    private fun firstFont(style: JsonObject): String? {
        val layers = style["layers"] as? JsonArray ?: return null
        for (layer in layers) {
            val fonts = (layer as? JsonObject)?.get("layout")?.let { it as? JsonObject }?.get("text-font") as? JsonArray ?: continue
            val first = fonts.firstOrNull() as? JsonPrimitive ?: continue
            if (first.isString) return first.content
        }
        return null
    }

    internal fun prepareStyle(
        styleText: String,
        tileJson: TileJson,
        tileset: String,
        buildingMinZoom: Double? = RemaplyConfig.buildingMinZoom,
        addressNumberMinZoom: Double? = RemaplyConfig.addressNumberMinZoom,
        navigationBuildings3D: Boolean = RemaplyConfig.navigationBuildings3D,
    ): String {
        val style = runCatching { client.json.parseToJsonElement(styleText).jsonObject }.getOrNull()
        val sources = style?.get("sources") as? JsonObject
        if (style == null || style["version"]?.jsonPrimitive?.intOrNull != 8 || sources?.get(MapSettings.SOURCE) == null) {
            throw MapStyleException("not a MapLibre style with a \"${MapSettings.SOURCE}\" source.")
        }
        val source = buildJsonObject {
            put("type", "vector")
            put("tiles", buildJsonArray { add(JsonPrimitive(tileUrl(tileset, tileJson))) })
            put("minzoom", tileJson.minzoom)
            put("maxzoom", tileJson.maxzoom)
            tileJson.bounds?.takeIf { it.size == 4 }?.let { b -> put("bounds", buildJsonArray { b.forEach { add(JsonPrimitive(it)) } }) }
            tileJson.attribution?.let { put("attribution", it) }
        }
        val updated = style.toMutableMap()
        updated["sources"] = JsonObject(sources.toMutableMap().apply { put(MapSettings.SOURCE, source) })
        style["sprite"]?.let { updated["sprite"] = spriteOnApi(it) }
        val glyphs = style["glyphs"]?.jsonPrimitive?.contentOrNull
        if (glyphs == null || !glyphs.startsWith("http")) updated["glyphs"] = JsonPrimitive(MapSettings.FALLBACK_GLYPHS)
        (style["layers"] as? JsonArray)?.let { layers ->
            val earlier = withMinZooms(layers, mapOf(MapSettings.BUILDING_SOURCE_LAYER to buildingMinZoom, MapSettings.ADDRESS_SOURCE_LAYER to addressNumberMinZoom))
            updated["layers"] = withAreaOutlineLayers(withNavigationLayers(earlier, navigationBuildings3D))
        }
        return JsonObject(updated).toString()
    }

    /**
     * Building and building-number layers from at most the zoom set for their tile layer
     * ([zooms], null: unchanged): each feature shows from the lower of its own `min_zoom` and that
     * zoom, and a layer `minzoom` above it is lowered to it.
     */
    private fun withMinZooms(layers: JsonArray, zooms: Map<String, Double?>): JsonArray = JsonArray(
        layers.map { layer ->
            val obj = layer as? JsonObject ?: return@map layer
            if ((obj["source"] as? JsonPrimitive)?.contentOrNull != MapSettings.SOURCE) return@map layer
            val sourceLayer = (obj["source-layer"] as? JsonPrimitive)?.contentOrNull ?: return@map layer
            val zoom = zooms[sourceLayer] ?: return@map layer
            val updated = obj.toMutableMap()
            obj["filter"]?.let { updated["filter"] = capMinZoom(it, zoom) }
            (obj["minzoom"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it > zoom }?.let { updated["minzoom"] = JsonPrimitive(zoom) }
            JsonObject(updated)
        },
    )

    /** Every `["get", "min_zoom"]` in [expression] becomes `min(min_zoom, zoom)` ([zoom] when the feature has none). */
    private fun capMinZoom(expression: JsonElement, zoom: Double): JsonElement {
        if (expression !is JsonArray) return expression
        if (isGetMinZoom(expression)) {
            return buildJsonArray {
                add(JsonPrimitive("min"))
                add(buildJsonArray { add(JsonPrimitive("number")); add(expression); add(JsonPrimitive(zoom)) })
                add(JsonPrimitive(zoom))
            }
        }
        return JsonArray(expression.map { capMinZoom(it, zoom) })
    }

    private fun isGetMinZoom(expression: JsonArray): Boolean = expression.size == 2 &&
        (expression[0] as? JsonPrimitive)?.contentOrNull == "get" &&
        (expression[1] as? JsonPrimitive)?.contentOrNull == "min_zoom"

    /**
     * After each building and building-number layer, a hidden copy that shows its features one
     * zoom level before their `min_zoom`, for navigation (see [MapSettings.NAVIGATION_LAYER_SUFFIX]).
     * Found by source layer, not by id, so a restyled map keeps working. Symbol collision still
     * thins out crowded numbers.
     *
     * With [buildings3D], the copy of a flat building layer is a 3D one ([extruded]) instead, so a
     * drive shows buildings standing up under the tilted camera. It goes just under the first label
     * layer rather than next to the flat one: under the roads, the roads would be drawn over it.
     */
    private fun withNavigationLayers(layers: JsonArray, buildings3D: Boolean): JsonArray {
        val extrusions = mutableListOf<JsonElement>()
        val withCopies = layers.flatMap { layer ->
            val obj = layer as? JsonObject
            val sourceLayer = (obj?.get("source-layer") as? JsonPrimitive)?.contentOrNull
            val isCopied = obj != null && (obj["source"] as? JsonPrimitive)?.contentOrNull == MapSettings.SOURCE &&
                sourceLayer in NAVIGATION_SOURCE_LAYERS
            val id = (obj?.get("id") as? JsonPrimitive)?.contentOrNull
            if (!isCopied || id == null || id.endsWith(MapSettings.NAVIGATION_LAYER_SUFFIX)) return@flatMap listOf(layer)
            val copy = obj.toMutableMap()
            copy["id"] = JsonPrimitive(id + MapSettings.NAVIGATION_LAYER_SUFFIX)
            obj["filter"]?.let { copy["filter"] = oneZoomEarlier(it) }
            (obj["minzoom"] as? JsonPrimitive)?.doubleOrNull?.let { copy["minzoom"] = JsonPrimitive(it - 1) }
            val layout = (obj["layout"] as? JsonObject)?.toMutableMap() ?: mutableMapOf()
            layout["visibility"] = JsonPrimitive("none")
            copy["layout"] = JsonObject(layout)
            if (buildings3D && sourceLayer == MapSettings.BUILDING_SOURCE_LAYER && obj.type == "fill") {
                extrusions += extruded(copy, obj)
                return@flatMap listOf(layer)
            }
            listOf(layer, JsonObject(copy))
        }
        if (extrusions.isEmpty()) return JsonArray(withCopies)
        val firstLabel = withCopies.indexOfFirst { (it as? JsonObject)?.type == "symbol" }.takeIf { it >= 0 } ?: withCopies.size
        return JsonArray(withCopies.subList(0, firstLabel) + extrusions + withCopies.subList(firstLabel, withCopies.size))
    }

    /**
     * The [AreaOutlineLayers], under the first label layer so names stay readable, showing no area.
     * In the tiles the coast is as detailed as the zoom; tiles without the layer draw nothing.
     */
    private fun withAreaOutlineLayers(layers: JsonArray): JsonArray {
        fun layer(id: String, type: String, rest: String) = client.json.parseToJsonElement(
            """{"id":"$id","type":"$type","source":"${MapSettings.SOURCE}","source-layer":"${MapSettings.AREA_OUTLINE_SOURCE_LAYER}",""" +
                """"filter":["==",["get","id"],""],$rest}""",
        )
        val outline = listOf(
            layer(AreaOutlineLayers.FILL, "fill", """"paint":{"fill-color":"${AreaOutlineLayers.COLOR}","fill-opacity":0.06}"""),
            layer(
                AreaOutlineLayers.LINE,
                "line",
                """"layout":{"line-join":"round"},"paint":{"line-color":"${AreaOutlineLayers.COLOR}",""" +
                    """"line-width":["interpolate",["linear"],["zoom"],6,1.5,14,2.5],"line-dasharray":[2,1.5]}""",
            ),
        )
        val firstLabel = layers.indexOfFirst { (it as? JsonObject)?.type == "symbol" }.takeIf { it >= 0 } ?: layers.size
        return JsonArray(layers.subList(0, firstLabel) + outline + layers.subList(firstLabel, layers.size))
    }

    private val JsonObject.type: String? get() = (this["type"] as? JsonPrimitive)?.contentOrNull

    /**
     * The navigation copy [copy] of the flat building layer [flat] as a `fill-extrusion`: the
     * flat layer's colour, raised to the building's height. Height from the tiles' `height_m`, else
     * `num_floors` storeys of [MapSettings.BUILDING_FLOOR_HEIGHT_M], else
     * [MapSettings.BUILDING_DEFAULT_HEIGHT_M]; base `min_floors` storeys up. Hidden, like the other copies.
     */
    private fun extruded(copy: Map<String, JsonElement>, flat: JsonObject): JsonObject {
        val floor = MapSettings.BUILDING_FLOOR_HEIGHT_M
        fun property(name: String) = buildJsonArray {
            add(JsonPrimitive("to-number"))
            add(buildJsonArray { add(JsonPrimitive("get")); add(JsonPrimitive(name)) })
            add(JsonPrimitive(0))
        }
        fun op(name: String, vararg args: JsonElement) = buildJsonArray { add(JsonPrimitive(name)); args.forEach(::add) }
        val base = op("*", property("min_floors"), JsonPrimitive(floor))
        val height = op(
            "case",
            op(">", property("height_m"), JsonPrimitive(0)), property("height_m"),
            op(">", property("num_floors"), JsonPrimitive(0)), op("*", property("num_floors"), JsonPrimitive(floor)),
            JsonPrimitive(MapSettings.BUILDING_DEFAULT_HEIGHT_M),
        )
        val color = (flat["paint"] as? JsonObject)?.get("fill-color") ?: JsonPrimitive(MapSettings.BUILDING_3D_COLOR)
        val layer = copy.toMutableMap()
        layer["type"] = JsonPrimitive("fill-extrusion")
        // A fill's layout properties (fill-sort-key) do not exist on an extrusion.
        layer["layout"] = buildJsonObject { put("visibility", "none") }
        layer["paint"] = buildJsonObject {
            put("fill-extrusion-color", color)
            // At least a storey above its base, so a bad height never turns a building inside out.
            put("fill-extrusion-height", op("max", height, op("+", base, JsonPrimitive(floor))))
            put("fill-extrusion-base", base)
            put("fill-extrusion-opacity", MapSettings.BUILDING_3D_OPACITY)
        }
        return JsonObject(layer)
    }

    /** Every `["get", "min_zoom"]` in [expression] becomes `min_zoom - 1` (0 when the feature has none). */
    private fun oneZoomEarlier(expression: JsonElement): JsonElement {
        if (expression !is JsonArray) return expression
        if (isGetMinZoom(expression)) {
            return buildJsonArray {
                add(JsonPrimitive("-"))
                add(buildJsonArray { add(JsonPrimitive("to-number")); add(expression); add(JsonPrimitive(1)) })
                add(JsonPrimitive(1))
            }
        }
        return JsonArray(expression.map(::oneZoomEarlier))
    }

    /**
     * Tile URL template on the API this app uses. Keeps the query of the TileJSON URL (`?v=`, the
     * tileset version): without it a rebuilt tileset would show a mix of old and new cached tiles.
     */
    internal fun tileUrl(tileset: String, tileJson: TileJson): String {
        val query = tileJson.tiles.firstOrNull()?.substringAfter('?', "").orEmpty()
        return "${client.baseUrl}/v1/tiles/${tileset.encodePath()}/{z}/{x}/{y}.mvt" + if (query.isNotEmpty()) "?$query" else ""
    }

    /** The style's sprite (POI icons) on the API this app uses, as `spriteUrl` in the web app. */
    private fun spriteOnApi(sprite: JsonElement): JsonElement {
        fun onApi(url: String): String {
            val path = Regex("/v1/sprites/[a-z0-9_-]+(?=[?#]|$)").find(url)?.value ?: return url
            return "${client.baseUrl}$path"
        }
        return when (sprite) {
            is JsonPrimitive -> sprite.contentOrNull?.let { JsonPrimitive(onApi(it)) } ?: sprite
            is JsonArray -> JsonArray(
                sprite.map { item ->
                    val obj = item as? JsonObject ?: return@map item
                    val url = obj["url"]?.jsonPrimitive?.contentOrNull ?: return@map item
                    JsonObject(obj.toMutableMap().apply { put("url", JsonPrimitive(onApi(url))) })
                },
            )
            else -> sprite
        }
    }

    private fun String.encodePath(): String = filter { it.isLetterOrDigit() || it == '_' || it == '-' }
}

/** State of the map style, for the map screen. */
data class MapStyleState(
    val styleJson: String? = null,
    val isLoading: Boolean = false,
    /** Copy to show when the style could not be loaded. */
    val errorMessage: String? = null,
)

/** Loads the style once, and again on [retry]. */
class MapStyleController(private val repository: MapStyleLoader) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _state = MutableStateFlow(MapStyleState())
    val state: StateFlow<MapStyleState> = _state.asStateFlow()
    private var job: Job? = null

    fun load() {
        if (_state.value.styleJson != null || job?.isActive == true) return
        retry()
    }

    fun retry() {
        job?.cancel()
        _state.value = _state.value.copy(isLoading = true, errorMessage = null)
        job = scope.launch {
            _state.value = try {
                MapStyleState(styleJson = repository.loadStyleJson())
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                MapStyleState(errorMessage = mapErrorMessage(e))
            }
        }
    }

    fun watch(block: (MapStyleState) -> Unit): Cancellable = watchState(scope, state, block)

    fun close() = scope.cancel()
}

/** Copy for a style that cannot load, as `errorMessage` in the web app's MapView. */
fun mapErrorMessage(error: Throwable): String = when {
    RemaplyConfig.hasSecretKey -> "A secret Remaply API key (rmp_sk_) cannot be used in an app. Use a publishable rmp_pk_ key."
    !RemaplyConfig.isRemaplyConfigured -> "The Remaply API key is missing. Set REMAPLY_API_KEY (see docs/api-key.md)."
    error is MapStyleException -> "Could not load the map style: ${error.message}"
    error is RemaplyApiException -> when (error.code) {
        "scope_not_allowed" -> "The API key needs the styles and tiles scopes. Add them in Remaply Console."
        "style_not_found" -> "There is no default map style in this environment. Activate one in Remaply Console, or set Remaply.mapStyleUrl."
        "tileset_not_found" -> "Tileset \"${RemaplyConfig.mapTileset}\" does not exist in the API."
        else -> apiKeyErrorMessage(error) ?: "Could not load the map. Please try again."
    }
    else -> error.toUserMessage("Could not load the map. Please try again.")
}

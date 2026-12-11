// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.hazards

import com.remaply.maps.PlatformEnvironment
import com.remaply.maps.api.RemaplyApiException
import com.remaply.maps.api.RemaplyClient
import com.remaply.maps.api.apiKeyErrorMessage
import com.remaply.maps.geo.LatLon
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Gives the signed-in user's session token, for hazards reported and voted as that user. Called
 * before each hazards request, so return a fresh token (session tokens can expire within a
 * minute). Return null when nobody is signed in: requests are then anonymous, by device.
 */
fun interface UserTokenProvider {
    @Throws(Exception::class)
    suspend fun userToken(): String?
}

/**
 * Hazards drivers report: police, speed cameras, accidents, flooding, traffic, road closures and
 * road hazards. Reading needs an API key with the `hazards` scope; reporting and voting need
 * `hazards_write`.
 *
 * Requests carry a device ID (kept across launches) so anonymous drivers keep their votes, and
 * the user's token from [userTokenProvider] when one is set.
 */
class RemaplyHazards internal constructor(private val client: RemaplyClient) {
    /** Signed-in user, for reports tied to the person. Null: anonymous, by device. */
    var userTokenProvider: UserTokenProvider? = null

    private var explicitDeviceId: String? = null

    // Used when there is nowhere to store one (no Android context yet).
    private var sessionDeviceId: String? = null

    /**
     * A stable ID for this install, sent with anonymous reports and votes. The SDK makes one and
     * keeps it; set your own to keep votes made before (8–128 characters).
     */
    @OptIn(ExperimentalUuidApi::class)
    var deviceId: String
        get() = explicitDeviceId
            ?: PlatformEnvironment.storedString(DEVICE_ID_KEY)
            ?: sessionDeviceId
            ?: Uuid.random().toString().also {
                sessionDeviceId = it
                PlatformEnvironment.storeString(DEVICE_ID_KEY, it)
            }
        set(value) {
            require(value.trim().length in 8..128) { "deviceId must be 8–128 characters" }
            explicitDeviceId = value.trim()
        }

    /**
     * Active hazards within [radiusKm] (at most 15) of [center], newest first. Partner reports
     * nobody has confirmed are left out unless [includeUnconfirmed].
     */
    @Throws(Exception::class)
    suspend fun nearby(
        center: LatLon,
        radiusKm: Double = DEFAULT_RADIUS_KM,
        limit: Int = DEFAULT_LIMIT,
        includeUnconfirmed: Boolean = false,
    ): List<Hazard> = client.get(
        "/v1/hazards",
        mapOf(
            "lat" to center.lat,
            "lng" to center.lon,
            "radius_km" to radiusKm.coerceIn(0.1, MAX_RADIUS_KM),
            "limit" to limit.coerceIn(1, MAX_LIMIT),
            "device_id" to deviceId,
            "include_unconfirmed" to includeUnconfirmed.takeIf { it },
        ),
        userHeaders(),
        NearbyHazardsResponse.serializer(),
    ).hazards

    /**
     * Reports a [type] hazard at [location]. [subtype] is required for types that have them
     * ([HazardType.requiresSubtype]). [headingDeg]: the driver's direction of travel, when known.
     * The server decides how long it lasts. Returns the new hazard.
     */
    @Throws(Exception::class)
    suspend fun report(
        type: HazardType,
        subtype: HazardSubtype?,
        location: LatLon,
        headingDeg: Double? = null,
    ): Hazard {
        require(subtype == null || subtype.type == type) { "$subtype is not a kind of $type" }
        require(!type.requiresSubtype || subtype != null) { "$type needs a subtype" }
        val body = buildJsonObject {
            put("type", type.value)
            subtype?.let { put("subtype", it.value) }
            put("lat", location.lat)
            put("lng", location.lon)
            headingDeg?.takeIf { it >= 0 }?.let { put("heading", it % 360) }
            put("device_id", deviceId)
            put("platform", PlatformEnvironment.platformName)
        }
        return client.post("/v1/hazards", body, userHeaders(), Hazard.serializer())
    }

    /** Says whether [hazardId] is still there. A new vote replaces this user's or device's last one. */
    @Throws(Exception::class)
    suspend fun vote(hazardId: String, vote: HazardVote): HazardVoteResult {
        val body = buildJsonObject {
            put("vote", vote.score)
            put("device_id", deviceId)
        }
        val result = client.post("/v1/hazards/$hazardId/votes", body, userHeaders(), VoteResponse.serializer())
        return HazardVoteResult(result.confirmCount, result.refuteCount, HazardVote.fromScore(result.myVote) ?: vote)
    }

    private suspend fun userHeaders(): Map<String, String> {
        val token = userTokenProvider?.userToken()?.trim()
        return if (token.isNullOrEmpty()) emptyMap() else mapOf(USER_TOKEN_HEADER to token)
    }

    companion object {
        const val DEFAULT_RADIUS_KM = 5.0
        const val MAX_RADIUS_KM = 15.0
        const val DEFAULT_LIMIT = 100
        const val MAX_LIMIT = 200

        internal const val USER_TOKEN_HEADER = "X-Remaply-User-Token"
        private const val DEVICE_ID_KEY = "hazards.device_id"
    }
}

/** Copy for a failed hazards request, fit to show to a user. */
fun hazardErrorMessage(error: Throwable): String {
    if (error !is RemaplyApiException) return "Couldn't reach Remaply. Check your connection and try again."
    apiKeyErrorMessage(error)?.let { return it }
    return when (error.code) {
        "scope_not_allowed" -> "This app cannot use hazards. Its API key needs the hazards scope."
        "too_many_reports" -> "You've reported a lot recently. Try again a bit later."
        "hazard_not_found" -> "This hazard has cleared."
        "own_hazard" -> "You reported this one."
        "invalid_user_token" -> "Your session has expired. Sign in again."
        "hazards_unavailable", "user_token_unverifiable" -> "Hazards aren't available right now. Try again soon."
        else -> "Something went wrong. Please try again."
    }
}

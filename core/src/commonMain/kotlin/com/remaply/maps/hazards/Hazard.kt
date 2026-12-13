// Copyright 2026 Remaply
// SPDX-License-Identifier: Apache-2.0

package com.remaply.maps.hazards

import com.remaply.maps.geo.LatLon
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Copy of the /v1/hazards contract (app/features/hazards/schemas.py in remaply-platform-api).
// Change both together when the contract changes.

/** What drivers can report. [value] is what the API sends. */
enum class HazardType(val value: String, val label: String) {
    POLICE("police", "Police"),
    FLOODING("flooding", "Flooding"),
    TRAFFIC("traffic", "Traffic"),
    ACCIDENT("accident", "Accident"),
    HAZARD("hazard", "Hazard"),
    ROAD_CLOSURE("road_closure", "Road closed"),
    BLOCKED_LANE("blocked_lane", "Blocked lane"),
    SPEED_CAMERA("speed_camera", "Speed camera");

    /** The subtypes to pick from; a report of this type needs one when not empty. */
    val subtypes: List<HazardSubtype> get() = HazardSubtype.entries.filter { it.type == this }

    val requiresSubtype: Boolean get() = subtypes.isNotEmpty()

    companion object {
        fun fromValue(value: String?): HazardType? = entries.firstOrNull { it.value == value }
    }
}

/** Kinds of [HazardType.TRAFFIC] and [HazardType.HAZARD]. */
enum class HazardSubtype(val value: String, val type: HazardType, val label: String) {
    TRAFFIC_LIGHT("light", HazardType.TRAFFIC, "Light traffic"),
    TRAFFIC_HIGH("high", HazardType.TRAFFIC, "Heavy traffic"),
    TRAFFIC_STANDSTILL("standstill", HazardType.TRAFFIC, "Standstill"),
    ROADWORK("roadwork", HazardType.HAZARD, "Roadwork"),
    POTHOLE("pothole", HazardType.HAZARD, "Pothole"),
    FALLEN_TREE("fallen_tree", HazardType.HAZARD, "Fallen tree");

    companion object {
        fun fromValue(type: HazardType?, value: String?): HazardSubtype? =
            entries.firstOrNull { it.type == type && it.value == value }
    }
}

/**
 * A driver's answer to "is it still there?". [score] is what the API sends: 1 or -1. (Not named
 * `value`: an Int `value` would make Kotlin/Native rename `StateFlow.value` for Swift.)
 */
enum class HazardVote(val score: Int) {
    STILL_THERE(1),
    NOT_THERE(-1);

    companion object {
        fun fromScore(score: Int?): HazardVote? = entries.firstOrNull { it.score == score }
    }
}

/** A hazard reported by drivers. */
@Serializable
data class Hazard(
    val id: String,
    /** A [HazardType] value; a string so that types added later do not break older apps. */
    @SerialName("type") val typeValue: String,
    @SerialName("subtype") val subtypeValue: String? = null,
    val lat: Double,
    val lng: Double,
    /** Direction of travel of the driver who reported it, in degrees; null when unknown. */
    val heading: Double? = null,
    /** ISO 8601. */
    @SerialName("created_at") val createdAt: String,
    /** ISO 8601. Speed cameras are years away: they do not expire. */
    @SerialName("expires_at") val expiresAt: String,
    /** `remaply` or `partner`. */
    val source: String = "remaply",
    /** False only for a partner report nobody has backed up yet. */
    val confirmed: Boolean = true,
    @SerialName("confirm_count") val confirmCount: Int = 0,
    @SerialName("refute_count") val refuteCount: Int = 0,
    @SerialName("my_vote") val myVoteValue: Int? = null,
    /** Reported by the signed-in user ([com.remaply.maps.Remaply.userTokenProvider]). */
    val mine: Boolean = false,
) {
    val type: HazardType? get() = HazardType.fromValue(typeValue)

    val subtype: HazardSubtype? get() = HazardSubtype.fromValue(type, subtypeValue)

    val location: LatLon get() = LatLon(lat, lng)

    val myVote: HazardVote? get() = HazardVote.fromScore(myVoteValue)

    val isFromPartner: Boolean get() = source == "partner"

    /** "Pothole", "Police", "Standstill": the subtype's label when it has one. */
    val label: String
        get() = subtype?.label ?: type?.label ?: typeValue.replace('_', ' ').replaceFirstChar { it.uppercase() }

    /** 0–1, how much drivers agree it is there; null before anyone votes. */
    val reliability: Double?
        get() {
            val total = confirmCount + refuteCount
            return if (total == 0) null else (confirmCount + 1.0) / (total + 2.0)
        }

    /** A copy with the counts and the caller's vote from [result]. */
    fun withVote(result: HazardVoteResult): Hazard =
        copy(confirmCount = result.confirmCount, refuteCount = result.refuteCount, myVoteValue = result.myVote.score)
}

/** The counts after a vote. */
data class HazardVoteResult(val confirmCount: Int, val refuteCount: Int, val myVote: HazardVote)

@Serializable
internal data class NearbyHazardsResponse(val hazards: List<Hazard>)

@Serializable
internal data class VoteResponse(
    @SerialName("confirm_count") val confirmCount: Int,
    @SerialName("refute_count") val refuteCount: Int,
    @SerialName("my_vote") val myVote: Int,
)

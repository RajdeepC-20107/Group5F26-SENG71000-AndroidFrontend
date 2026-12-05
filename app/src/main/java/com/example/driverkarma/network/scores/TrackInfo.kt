package com.example.driverkarma.network.scores

import com.google.gson.annotations.SerializedName

/**
 * The track a past drive was recorded on, as returned by GET /users/{user_id}/scores.
 *
 * @param startTime     When the drive started (ISO 8601, UTC)
 * @param endTime       When the drive ended (ISO 8601, UTC)
 * @param trackObject   Where the backend stored the drive's GPX file
 * @param distanceM     How far the drive went in metres, or null for drives saved before distance was recorded
 *
 * @author  Farah Lariani
 */
data class TrackInfo(
    @SerializedName("start_time") val startTime: String?,
    @SerializedName("end_time") val endTime: String?,
    @SerializedName("track_object") val trackObject: String?,
    @SerializedName("distance_m") val distanceM: Double?
)
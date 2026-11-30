package com.example.driverkarma.network.drive

import com.google.gson.annotations.SerializedName

/**
 * Response body returned by POST /users/{user_id}/drives after the backend scores a drive.
 *
 * @param scoreId       The ID of the new score
 * @param trackId       The ID of the saved track
 * @param score         The drive's score out of 100
 * @param startTime     When the drive started, read from the GPX file
 * @param endTime       When the drive ended, read from the GPX file
 * @param profileScore  The user's new average across all drives, or null if it couldn't be updated
 *
 * @author  Farah Lariani
 */
data class DriveUploadResponse(
    @SerializedName("score_id") val scoreId: Int,
    @SerializedName("track_id") val trackId: Int,
    @SerializedName("score") val score: Int,
    @SerializedName("start_time") val startTime: String,
    @SerializedName("end_time") val endTime: String,
    @SerializedName("profile_score") val profileScore: Int?
)
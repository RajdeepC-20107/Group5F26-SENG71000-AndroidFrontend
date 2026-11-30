package com.example.driverkarma.network.scores

import com.google.gson.annotations.SerializedName

/**
 * One past drive and its score, as returned by GET /users/{user_id}/scores.
 *
 * @param scoreId       The score's ID
 * @param score         The drive's score out of 100
 * @param scoringNotes  Notes added if the score was appealed, or null
 * @param track         The drive's track, or null if it couldn't be found
 * @param penalties     The penalty events recorded during the drive
 *
 * @author  Farah Lariani
 */
data class ScoreHistoryItem(
    @SerializedName("score_id") val scoreId: Int,
    @SerializedName("score") val score: Int,
    @SerializedName("scoring_notes") val scoringNotes: String?,
    @SerializedName("Tracks") val track: TrackInfo?,
    @SerializedName("Penalties") val penalties: List<PenaltyInfo>?
)
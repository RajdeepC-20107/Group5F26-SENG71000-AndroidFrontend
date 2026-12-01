package com.example.driverkarma.network.scores

import com.google.gson.annotations.SerializedName

/**
 * One penalty event from a past drive, as returned by GET /users/{user_id}/scores.
 *
 * @param occurredAt    When the penalty happened (ISO 8601, UTC)
 * @param penaltyType   The kind of penalty, e.g. "hard_brake" or "speeding"
 *
 * @author  Farah Lariani
 */
data class PenaltyInfo(
    @SerializedName("occurred_at") val occurredAt: String,
    @SerializedName("penalty_type") val penaltyType: String
)
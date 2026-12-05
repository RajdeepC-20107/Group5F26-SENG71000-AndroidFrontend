package com.example.driverkarma.data

/**
 * Everything the score screen shows for one drive.
 *
 * @param score         The drive's score from 0 to 100, matching the DriverScores table
 * @param date          When the drive ended, already formatted for display
 * @param distanceKm    How far the drive went, or null for drives saved without a distance
 * @param durationMin   How long the drive lasted, or null if its times are missing
 * @param factors       The events that lowered the score
 *
 * @author  Sifan Terefe
 * @author  Farah Lariani
 */
data class DrivingScore(
    val score: Int,
    val date: String,
    val distanceKm: Double?,
    val durationMin: Int?,
    val factors: List<ScoreFactor>
)
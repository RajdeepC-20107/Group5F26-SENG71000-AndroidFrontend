package com.example.driverkarma.network.scores

import android.util.Log
import com.example.driverkarma.network.ApiClient
import com.example.driverkarma.network.ApiService
import retrofit2.HttpException
import java.io.IOException

/**
 * Gets a user's past drives from the FastAPI backend.
 *
 * @author  Farah Lariani
 */
class ScoreHistoryRepository(private val api: ApiService = ApiClient.api) {

    /**
     * Gets the user's past drives, newest first.
     *
     * @param userId    The signed-in user's ID
     * @return          The drives, or null if the request failed
     */
    suspend fun getScoreHistory(userId: Int): List<ScoreHistoryItem>? {
        return try {
            api.getScores(userId).sortedByDescending { it.track?.endTime }
        } catch (e: HttpException) {
            Log.e("DriverKarma", "Score history request rejected with code ${e.code()}", e)
            null
        } catch (e: IOException) {
            Log.e("DriverKarma", "Score history request failed", e)
            null
        }
    }
}
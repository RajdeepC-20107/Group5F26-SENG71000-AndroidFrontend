package com.example.driverkarma.network

import com.example.driverkarma.network.drive.DriveUploadResponse
import com.example.driverkarma.network.login.LoginRequest
import com.example.driverkarma.network.login.LoginResponse
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import com.example.driverkarma.network.scores.ScoreHistoryItem
import retrofit2.http.GET

/**
 * Every FastAPI backend endpoint the app calls.
 *
 * @author  Farah Lariani
 */
interface ApiService {

    /**
     * Checks the user's login details against the backend.
     *
     * @param body  The identifier and password the user typed
     * @return      The signed-in user's info, or throws an HttpException 401 if the details are wrong
     */
    @POST("login")
    suspend fun login(@Body body: LoginRequest): LoginResponse

    /**
     * Uploads a finished drive's GPX file so the backend can score and save it.
     *
     * @param userId    The signed-in user's ID
     * @param file      The drive's GPX file, sent as the "file" form field
     * @param penalties A JSON list of penalty events, or null when the app detected none
     * @param distanceM How far the drive went in metres, sent as the "distance_m" form field
     * @return          The new score and the user's updated profile score
     */
    @Multipart
    @POST("users/{userId}/drives")
    suspend fun uploadDrive(
        @Path("userId") userId: Int,
        @Part file: MultipartBody.Part,
        @Part("penalties") penalties: RequestBody?,
        @Part("distance_m") distanceM: RequestBody?
    ): DriveUploadResponse

    /**
     * Gets every past drive and score for a user.
     *
     * @param userId    The signed-in user's ID
     * @return          The user's drives, or throws an HttpException 404 if the user doesn't exist
     */
    @GET("users/{userId}/scores")
    suspend fun getScores(@Path("userId") userId: Int): List<ScoreHistoryItem>
}
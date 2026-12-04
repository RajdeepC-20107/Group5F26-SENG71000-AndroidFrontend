package com.example.driverkarma.network.drive

import android.util.Log
import com.example.driverkarma.network.ApiClient
import com.example.driverkarma.network.ApiService
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File
import java.io.IOException

/**
 * Sends finished drives to the FastAPI backend.
 *
 * @author  Farah Lariani
 */
class DriveRepository(private val api: ApiService = ApiClient.api) {

    /**
     * Uploads a drive's GPX file. The app doesn't detect penalties yet, so none are sent.
     *
     * @param userId    The signed-in user's ID
     * @param gpxFile   The GPX file created when the drive ended
     * @param distanceMeters    How far the drive went, from the location tracker
     * @return          The backend's response, or null if the upload failed
     */
    suspend fun uploadDrive(userId: Int, gpxFile: File, distanceMeters: Float): DriveUploadResponse? {
        val filePart = MultipartBody.Part.createFormData(
            "file",
            gpxFile.name,
            gpxFile.asRequestBody("application/gpx+xml".toMediaType())
        )
        val distancePart = distanceMeters.toString().toRequestBody("text/plain".toMediaType())

        return try {
            api.uploadDrive(userId, filePart, null, distancePart)
        } catch (e: HttpException) {
            Log.e("DriverKarma", "Drive upload rejected with code ${e.code()}", e)
            null
        } catch (e: IOException) {
            Log.e("DriverKarma", "Drive upload failed", e)
            null
        }
    }
}
package com.example.driverkarma.data

import android.content.Context
import androidx.core.content.edit

/**
 * The signed-in driver, filled in after a successful login and saved to the device
 * so the driver stays signed in between launches.
 *
 * @author  Farah Lariani
 * @author  Rajdeep Chowdhury
 */
object UserSession {
    private const val PREF_NAME = "driver_karma_session"
    private const val KEY_LOGGED_IN = "logged_in"
    private const val KEY_USER_ID = "user_id"
    private const val KEY_FULL_NAME = "full_name"
    private const val KEY_PROFILE_SCORE = "profile_score"

    var userId: Int? = null
    var fullName: String? = null
    var profileScore: Int? = null

    /**
     * Whether a driver was signed in the last time the session was saved.
     */
    var isLoggedIn: Boolean = false
        private set

    /**
     * Restores the signed-in driver from device storage.
     */
    fun restore(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(
            PREF_NAME,
            Context.MODE_PRIVATE
        )

        isLoggedIn = prefs.getBoolean(KEY_LOGGED_IN, false)
        userId = if (prefs.contains(KEY_USER_ID)) {
            prefs.getInt(KEY_USER_ID, 0)
        } else {
            null
        }
        fullName = prefs.getString(KEY_FULL_NAME, null)
        profileScore = if (prefs.contains(KEY_PROFILE_SCORE)) {
            prefs.getInt(KEY_PROFILE_SCORE, 0)
        } else {
            null
        }
    }

    /**
     * Persists the current driver so a voice command can reach the home screen
     * without forcing another login after the app is relaunched.
     */
    fun save(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(
            PREF_NAME,
            Context.MODE_PRIVATE
        )

        prefs.edit().apply {
            putBoolean(KEY_LOGGED_IN, true)

            if (userId != null) {
                putInt(KEY_USER_ID, userId!!)
            } else {
                remove(KEY_USER_ID)
            }

            if (fullName != null) {
                putString(KEY_FULL_NAME, fullName)
            } else {
                remove(KEY_FULL_NAME)
            }

            if (profileScore != null) {
                putInt(KEY_PROFILE_SCORE, profileScore!!)
            } else {
                remove(KEY_PROFILE_SCORE)
            }

            apply()
        }

        isLoggedIn = true
    }

    /**
     * Clears the in-memory driver only.
     */
    fun clear() {
        userId = null
        fullName = null
        profileScore = null
        isLoggedIn = false
    }

    /**
     * Clears the driver from both memory and device storage.
     */
    fun clear(context: Context) {
        clear()
        context.applicationContext.getSharedPreferences(
            PREF_NAME,
            Context.MODE_PRIVATE
        ).edit { clear() }
    }
}

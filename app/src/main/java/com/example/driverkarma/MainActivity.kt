package com.example.driverkarma

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.driverkarma.classes.VoiceActions
import com.example.driverkarma.data.DrivingScore
import com.example.driverkarma.data.ScoreFactor
import com.example.driverkarma.data.UserSession
import com.example.driverkarma.ui.home.HomeScreen
import com.example.driverkarma.ui.login.LoginScreen
import com.example.driverkarma.ui.score.ScoreScreen
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.driverkarma.ui.viewScores.ViewScoresScreen

class MainActivity : ComponentActivity() {

    /**
     * The most recent voice action. Cleared once the home screen has handled it.
     */
    private val voiceAction = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        getLocalNetworkPermission(this)

        //Restore the driver so an App Action can reach the home screen directly.
        UserSession.restore(applicationContext)

        voiceAction.value = intent.getStringExtra(VoiceActions.EXTRA_FEATURE)

        setContent {
            MaterialTheme {
                AppNavController(
                    startDestination = if (UserSession.isLoggedIn) "home" else "login",
                    voiceAction = voiceAction.value,
                    onVoiceActionHandled = { voiceAction.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        voiceAction.value = intent.getStringExtra(VoiceActions.EXTRA_FEATURE)
    }
}

/**
 * The navigation controller composable used by the entire app.
 *
 * @param startDestination  "home" when a driver is already signed in, otherwise "login"
 * @param voiceAction   The App Action feature requested by the user's voice command
 * @param onVoiceActionHandled  Called after the home screen has applied the command
 *
 * @author  Rajdeep Chowdhury
 * @author  Sifan Terefe
 */
@Composable
private fun AppNavController(
    startDestination: String,
    voiceAction: String?,
    onVoiceActionHandled: () -> Unit
) {
    val nav = rememberNavController()
    val context = LocalContext.current

    NavHost(
        nav,
        startDestination = startDestination
    ) {
        //Login Screen
        composable("login") {
            LoginScreen(onLoggedIn = {
                UserSession.save(context)
                nav.navigate("home") {
                    popUpTo("login") {
                        inclusive = true
                    }
                }
            })
        }

        //Home Screen
        composable("home") {
            HomeScreen(
                navController = nav,
                voiceAction = voiceAction,
                onVoiceActionHandled = onVoiceActionHandled
            )
        }

        //Score Screen
        //Requires a score integer passed into it
        //TODO: This will eventually need more than just a score number
        composable(
            "score/{score}",
            arguments = listOf(
                navArgument("score") {
                    type = NavType.IntType
                }
            )
        ) { params ->
            ScoreScreen(
                nav,
                DrivingScore(
                    score = params.arguments?.getInt("score") ?: 0,
                    date = "",
                    distanceKm = 0.0,
                    durationMin = 0,
                    factors = listOf(
                        ScoreFactor(
                            "Speed Limit",
                            "Two instances of driving over speed limit",
                            -6.0
                        ),
                        ScoreFactor(
                            "Braking Events",
                            "One harsh braking event detected.",
                            -4.0
                        ),
                        ScoreFactor(
                            "Weather",
                            "Dry conditions",
                            0.0
                        )
                    )
                )
            )
        }

        composable("viewScores") {
            ViewScoresScreen(
                nav
            )
        }
    }
}

/**
 * Android 17+ blocks the local network unless the user allows it.
 * Needed so the app can reach the dev backend.
 *
 * @param mainActivity  The main activity component running the app.
 *
 * @author  Farah Lariani
 * @author  Rajdeep Chowdhury
 */
private fun getLocalNetworkPermission(mainActivity: MainActivity) {
    if (Build.VERSION.SDK_INT >= 37 &&
        ContextCompat.checkSelfPermission(mainActivity, "android.permission.ACCESS_LOCAL_NETWORK")
        != PackageManager.PERMISSION_GRANTED
    ) {
        ActivityCompat.requestPermissions(
            mainActivity, arrayOf("android.permission.ACCESS_LOCAL_NETWORK"), 1
        )
    }
}

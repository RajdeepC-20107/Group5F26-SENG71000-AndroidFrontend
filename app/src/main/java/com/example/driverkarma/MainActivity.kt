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
import com.example.driverkarma.classes.DriveActions
import com.example.driverkarma.ui.score.LATEST_SCORE
import com.example.driverkarma.data.UserSession
import com.example.driverkarma.ui.home.HomeScreen
import com.example.driverkarma.ui.login.LoginScreen
import com.example.driverkarma.ui.score.ScoreScreen
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.driverkarma.ui.viewScores.ViewScoresScreen

class MainActivity : ComponentActivity() {

    /**
     * The most recent start/end command from a notification. Cleared once the home screen has handled it.
     */
    private val driveAction = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        getLocalNetworkPermission(this)

        //Restore the driver so a notification can reach the home screen directly.
        UserSession.restore(applicationContext)

        driveAction.value = intent.getStringExtra(DriveActions.EXTRA_FEATURE)

        setContent {
            MaterialTheme {
                AppNavController(
                    startDestination = if (UserSession.isLoggedIn) "home" else "login",
                    driveAction = driveAction.value,
                    onDriveActionHandled = { driveAction.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        driveAction.value = intent.getStringExtra(DriveActions.EXTRA_FEATURE)
    }
}

/**
 * The navigation controller composable used by the entire app.
 *
 * @param startDestination  "home" when a driver is already signed in, otherwise "login"
 * @param driveAction   The start/end command sent by a notification, if any
 * @param onDriveActionHandled  Called after the home screen has applied the command
 *
 * @author  Rajdeep Chowdhury
 * @author  Sifan Terefe
 */
@Composable
private fun AppNavController(
    startDestination: String,
    driveAction: String?,
    onDriveActionHandled: () -> Unit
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
                driveAction = driveAction,
                onDriveActionHandled = onDriveActionHandled
            )
        }

        //Score Screen
        //Requires the ID of the score to show, or LATEST_SCORE for the user's newest drive
        composable(
            "score/{scoreId}",
            arguments = listOf(
                navArgument("scoreId") {
                    type = NavType.IntType
                }
            )
        ) { params ->
            ScoreScreen(
                nav,
                params.arguments?.getInt("scoreId") ?: LATEST_SCORE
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

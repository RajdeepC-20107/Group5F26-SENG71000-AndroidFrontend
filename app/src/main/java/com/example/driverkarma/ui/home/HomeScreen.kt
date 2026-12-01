package com.example.driverkarma.ui.home

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import com.example.driverkarma.classes.GpxFileManager
import com.example.driverkarma.classes.LocationTracker
import com.example.driverkarma.classes.VoiceActions
import com.example.driverkarma.data.UserSession
import com.example.driverkarma.network.drive.DriveRepository
import com.example.driverkarma.functions.getScoreHue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton

/**
 * Minimum travel, in metres, needed before a drive produces a saved score.
 */
private const val MIN_DISTANCE_METERS = 150f

/**
 * The app's home screen.
 *
 * @param navController The navigation controller used to navigate to other screens.
 * @param voiceAction   The App Action feature requested through a voice command, if any
 * @param onVoiceActionHandled  Called after the command has been applied
 *
 * @author  Rajdeep Chowdhury
 */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun HomeScreen(
    navController: NavController,
    voiceAction: String? = null,
    onVoiceActionHandled: () -> Unit = {}
) {
    //The score of the user's most recent driving session
    val score = remember {
        mutableIntStateOf(0)
    }

    //The current local Compose application context
    val context = LocalContext.current

    //The location tracker object instance used for location tracking.
    //A single instance is shared so voice commands can control an active session.
    val locationTracker = remember {
        LocationTracker.getInstance(context)
    }

    //Whether the drive is being tracked or not
    val isDriving by locationTracker.isDriving.collectAsState()

    //Whether the "Sign out?" confirmation is showing
    var showSignOutDialog by remember {
        mutableStateOf(false)
    }

    if (showSignOutDialog) {
        SignOutDialog(
            onConfirm = {
                showSignOutDialog = false
                signOut(context, navController)
            },
            onDismiss = {
                showSignOutDialog = false
            }
        )
    }
    //The gpx file manager object instance used to create .gpx files
    val gpxFileManager = remember {
        GpxFileManager()
    }

    //Coroutine that is launched upon ending a drive session
    val coroutineScope = rememberCoroutineScope()

    //Whether a voice start command is waiting on location permission.
    var pendingVoiceStart by remember { mutableStateOf(false) }

    //The permission launcher that asks for precise location permission
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->

        val fineLocationGranted =
            (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true)

        if (fineLocationGranted && pendingVoiceStart) {
            locationTracker.startTracking()
        }

        pendingVoiceStart = false

        if (!fineLocationGranted) {
            Toast.makeText(
                context,
                "Precise location permission is required.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    //Apply a start/stop command received from Gemini / Google Assistant.
    LaunchedEffect(voiceAction) {
        if (voiceAction == null) {
            return@LaunchedEffect
        }

        when (voiceAction) {
            VoiceActions.START_DRIVING -> {
                val fineLocationGranted =
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_FINE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED

                if (fineLocationGranted) {
                    locationTracker.startTracking()
                    Toast.makeText(
                        context,
                        "Driving session started by voice command.",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    pendingVoiceStart = true
                    locationPermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                }
            }

            VoiceActions.END_DRIVING -> {
                if (locationTracker.isDriving.value) {
                    endDriving(
                        score,
                        locationTracker,
                        gpxFileManager,
                        coroutineScope,
                        context
                    )
                    Toast.makeText(
                        context,
                        "Driving session stopped by voice command.",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        context,
                        "No driving session is active.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        onVoiceActionHandled()
    }

    //The scaffold which the visual application lives on.
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Driver Karma") },
                actions = {
                    ViewScoresButton(navController)
                    SignOutButton(
                        enabled = !isDriving,
                        onClick = {
                            showSignOutDialog = true
                        }
                    )
                }
            )
        },
        bottomBar = {
            NavigationBar {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StartAndEndDrivingButton(
                        isDriving = isDriving,
                        onStartDriving = {
                            startDriving(
                                context,
                                locationPermissionLauncher,
                                locationTracker
                            )
                        },
                        onEndDriving = {
                            endDriving(
                                score,
                                locationTracker,
                                gpxFileManager,
                                coroutineScope,
                                context
                            )
                        }
                    )
                }
            }
        },
        content = { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(Modifier.padding(0.dp, 8.dp)) {
                    MutableScoreRing(score)
                }
                Row {
                    ViewScoringButton(score, navController)
                }
            }
        },
    )
}

/**
 * The score ring displayed big and centered on the home screen.
 *
 * @param score The score to be displayed
 *
 * @author  Rajdeep Chowdhury
 */
@Composable
private fun MutableScoreRing(score: MutableIntState) {
    Box(
        modifier = Modifier
            .size(240.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier.matchParentSize()
        ) {
            val strokeWidth = 8.dp.toPx()

            drawCircle(
                color = Color.Black.copy(alpha = 0.35f),
                style = Stroke(width = strokeWidth)
            )

            drawArc(
                color = Color.hsv(
                    getScoreHue(score.intValue),
                    1f,
                    1f
                ),
                startAngle = -90f,
                sweepAngle = -score.intValue / 100f * 360f,
                useCenter = false,
                style = Stroke(
                    width = strokeWidth,
                    cap = StrokeCap.Round
                )
            )
        }

        Text(text = score.intValue.toString())
    }
}

/**
 * The button used to start and end driving sessions. Voice commands can
 * perform the same actions through Gemini / Google Assistant.
 *
 * @param isDriving Whether a driving session is currently being tracked
 * @param onStartDriving    The function that must run upon pressing the button to start driving.
 * @param onEndDriving      The function that must run upon pressing the button to end driving.
 *
 * @author  Rajdeep Chowdhury
 */
@Composable
private fun StartAndEndDrivingButton(
    isDriving: Boolean,
    onStartDriving: () -> Unit,
    onEndDriving: () -> Unit
) {
    Button(
        onClick = {
            if (!isDriving) {
                onStartDriving()
            } else {
                onEndDriving()
            }
        },
        colors = ButtonDefaults.buttonColors(
            containerColor =
                if (!isDriving) MaterialTheme.colorScheme.primary
                else Color.Red
        )
    ) {
        Text(
            text =
                if (!isDriving) "Start Driving Session"
                else "End Driving Session"
        )
    }
}

/**
 * The button used to navigate to the score screen.
 *
 * @param score The score most recently achieved by the user and is being displayed
 * @param navController The navigation controller used to switch between screens
 *
 * @author  Rajdeep Chowdhury
 */
@Composable
private fun ViewScoringButton(
    score: MutableIntState,
    navController: NavController
) {
    Button(
        onClick = {
            goToScoreScreen(score.intValue, navController)
        }
    ) {
        Text("View Scoring")
    }
}


/**
 * The button used to sign out of the app.
 *
 * @param enabled   Whether the button can be pressed (false while a drive is being recorded)
 * @param onClick   What happens when the button is pressed
 *
 * @author  Farah Lariani
 */
@Composable
private fun SignOutButton(
    enabled: Boolean,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        enabled = enabled
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.Logout,
            contentDescription = "Sign out"
        )
    }
}

/**
 * Asks the user to confirm before signing out.
 *
 * @param onConfirm What happens when the user chooses to sign out
 * @param onDismiss What happens when the user cancels
 *
 * @author  Farah Lariani
 */
@Composable
private fun SignOutDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sign out?") },
        text = { Text("You'll need to sign in again to record and save drives.") },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Sign out")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

/**
 * Clears the signed-in driver from memory and device storage, then returns to the login screen.
 * Clears the back stack so the back button can't return to the home screen.
 *
 * @param context       The current Compose application context
 * @param navController The navigation controller used to switch screens
 *
 * @author  Farah Lariani
 */
private fun signOut(
    context: Context,
    navController: NavController
) {
    UserSession.clear(context)

    navController.navigate("login") {
        popUpTo(navController.graph.id) {
            inclusive = true
        }
    }
}

/**
 * The button used to view all previously acquired scores.
 *
 * @param navController The navigation controller used to switch between screens.
 *
 * @author  Rajdeep Chowdhury
 */
@Composable
private fun ViewScoresButton(
    navController: NavController
) {
    IconButton(
        onClick = {
            goToViewScoresScreen(navController)
        }
    ) {
        Icon(
            imageVector = Icons.Default.AccessTime,
            contentDescription = "History"
        )
    }
}

/**
 * TODO: This is not actually implemented yet, and may not get implemented.
 * The profile icon button used to go to the profile section.
 *
 * @author  Rajdeep Chowdhury
 */
@Composable
private fun ProfileButton() {
    IconButton(
        onClick = {

        },
    ) {
        Icon(
            imageVector = Icons.Default.AccountCircle,
            contentDescription = "Profile"
        )
    }
}


/**
 * TODO: This still need to make a call to the backend.
 * The function used to navigate to the score screen.
 *
 * @param score The most recent score achieved by the user.
 * @param navController The navigation controller used to switch through the app.
 *
 * @author  Rajdeep Chowdhury
 */
private fun goToScoreScreen(
    score: Int,
    navController: NavController
) {
    navController.navigate(
        "score/$score"
    )
}

/**
 * The function used to navigate to the View Scores screen.
 *
 * @param navController The navigation controller used to navigate through the app.
 *
 * @author  Rajdeep Chowdhury
 */
private fun goToViewScoresScreen(navController: NavController) {
    navController.navigate(
        "viewScores"
    )
}

/**
 * Checks for required permissions and starts a driving session if permissions are granted.
 *
 * @param context   The context instance
 * @param locationPermissionLauncher    The way that location permissions are gotten
 * @param locationTracker   The location tracker object being used to track location
 *
 * @author  Rajdeep Chowdhury
 */
private fun startDriving(
    context: Context,
    locationPermissionLauncher: ActivityResultLauncher<Array<String>>,
    locationTracker: LocationTracker
) {
    val fineLocationGranted =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    if (fineLocationGranted) {
        locationTracker.startTracking()
    } else {
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }
}

/**
 * Ends a driving session, assuming one was initially started. A score is only
 * generated and saved when the session actually covered some distance; an
 * accidental start/stop with no movement leaves the previous score untouched
 * and creates no GPX file.
 *
 * @param score The score that is being display on the home page
 * @param locationTracker   The location tracker object being used to track location
 * @param gpxFileManager    The gpx file manager object being used to write .gpx files
 * @param coroutineScope    The coroutine that will be launched upon the drive ending
 * @param context   The current Compose application context
 *
 * @author  Rajdeep Chowdhury
 */
private fun endDriving(
    score: MutableIntState,
    locationTracker: LocationTracker,
    gpxFileManager: GpxFileManager,
    coroutineScope: CoroutineScope,
    context: Context
) {
    locationTracker.stopTracking()

    val distanceMeters = locationTracker.getTotalDistanceMeters()

    if (distanceMeters < MIN_DISTANCE_METERS) {
        Toast.makeText(
            context,
            "No distance travelled. No score was generated.",
            Toast.LENGTH_SHORT
        ).show()
        return
    }

    coroutineScope.launch {
        val gpxFile = gpxFileManager.createGpxFile(
            context,
            locationTracker.getLocations()
        )

        val userId = UserSession.userId
        if (userId == null) {
            Toast.makeText(
                context,
                "Sign in again to save this drive.",
                Toast.LENGTH_SHORT
            ).show()
            return@launch
        }

        val result = DriveRepository().uploadDrive(userId, gpxFile)

        if (result != null) {
            score.intValue = result.score
            UserSession.profileScore = result.profileScore ?: UserSession.profileScore
            UserSession.save(context)

            Toast.makeText(
                context,
                "Drive saved. Your score is ${result.score}.",
                Toast.LENGTH_SHORT
            ).show()
        } else {
            Toast.makeText(
                context,
                "Couldn't upload the drive. It's still saved on your phone.",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}

package com.example.driverkarma.ui.home

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavController
import com.example.driverkarma.classes.AutoDriveDetector
import com.example.driverkarma.classes.DriveFinisher
import com.example.driverkarma.classes.DriveRecordingService
import com.example.driverkarma.classes.LocationTracker
import com.example.driverkarma.classes.DriveActions
import com.example.driverkarma.data.UserSession
import com.example.driverkarma.functions.formatElapsed
import com.example.driverkarma.functions.getScoreHue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import com.example.driverkarma.classes.VoiceCommand
import com.example.driverkarma.classes.VoiceCommandListener
import com.example.driverkarma.ui.score.LATEST_SCORE
import kotlin.time.Duration.Companion.milliseconds

/**
 * The app's home screen.
 *
 * @param navController The navigation controller used to navigate to other screens.
 * @param driveAction   The start/end command sent by a notification, if any
 * @param onDriveActionHandled  Called after the command has been applied
 *
 * @author  Rajdeep Chowdhury
 */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun HomeScreen(
    navController: NavController,
    driveAction: String? = null,
    onDriveActionHandled: () -> Unit = {}
) {
    //The score of the user's most recent driving session
    val score = remember {
        mutableIntStateOf(0)
    }

    //The current local Compose application context
    val context = LocalContext.current

    //The location tracker object instance used for location tracking.
    //A single instance is shared so notifications and auto-detect can control an active session.
    val locationTracker = remember {
        LocationTracker.getInstance(context)
    }

    //Whether the drive is being tracked or not
    val isDriving = locationTracker.isDriving.collectAsState()

    //Whether the "Sign out?" confirmation is showing
    val showSignOutDialog = remember {
        mutableStateOf(false)
    }

    if (showSignOutDialog.value) {
        SignOutDialog(
            onConfirm = {
                showSignOutDialog.value = false
                signOut(context, navController)
            },
            onDismiss = {
                showSignOutDialog.value = false
            }
        )
    }
    //Coroutine that is launched upon ending a drive session
    val coroutineScope = rememberCoroutineScope()

    //Whether a start from a notification is waiting on location permission.
    var pendingStart by remember { mutableStateOf(false) }

    //The permission launcher that asks for precise location permission
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->

        //Checked directly, because sometimes only the notification permission was asked for
        val fineLocationGranted =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

        if (fineLocationGranted && pendingStart) {
            locationTracker.startTracking()
        }

        pendingStart = false

        //The drive started before or during this request, so get out of the driver's way now
        if (locationTracker.isDriving.value) {
            minimizeApp(context, coroutineScope)
        }

        if (Manifest.permission.ACCESS_FINE_LOCATION in permissions && !fineLocationGranted) {
            Toast.makeText(
                context,
                "Precise location permission is required.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    //Whether "Auto-detect drives" is switched on
    val autoDetect by AutoDriveDetector.enabled.collectAsState()

    //Load the saved setting. With auto-detect on, renew the vehicle updates in case the
    //phone restarted, and start watching for a drive in the background.
    LaunchedEffect(Unit) {
        AutoDriveDetector.load(context)
        if (AutoDriveDetector.enabled.value) {
            AutoDriveDetector.registerVehicleUpdates(context)
            DriveRecordingService.start(context)
        }
    }

    //Show the score of a drive that ended by itself while the app was in the background
    val lastSaved by DriveFinisher.lastSaved.collectAsState()
    LaunchedEffect(lastSaved) {
        lastSaved?.let { score.intValue = it.score }
    }

    //Asks for what auto-detect needs: location for the speed check,
    //and physical activity for knowing when the phone is in a vehicle
    val autoDetectPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val fineLocationGranted =
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

        if (!fineLocationGranted) {
            Toast.makeText(
                context,
                "Auto-detect needs precise location.",
                Toast.LENGTH_LONG
            ).show()
            return@rememberLauncherForActivityResult
        }

        AutoDriveDetector.setEnabled(context, true)
        DriveRecordingService.start(context)

        Toast.makeText(
            context,
            if (AutoDriveDetector.hasActivityPermission(context)) {
                "Auto-detect on"
            } else {
                "Auto-detect on, using speed only"
            },
            Toast.LENGTH_SHORT
        ).show()
    }

    //The background service starts the drive when auto-detect sees one.
    //If the app happens to be open, say so and get out of the driver's way.
    LaunchedEffect(Unit) {
        AutoDriveDetector.startRequests.collect {
            Toast.makeText(
                context,
                "Drive detected. Recording started.",
                Toast.LENGTH_SHORT
            ).show()
            minimizeApp(context, coroutineScope)
        }
    }

    //Push-to-talk: the mic button listens once for "start driving" or "stop"
    val voiceListener = remember {
        VoiceCommandListener(
            context,
            onCommand = { command ->
                val driving = locationTracker.isDriving.value
                when (command) {
                    VoiceCommand.START if !driving -> {
                        Toast.makeText(context, "Starting your drive.", Toast.LENGTH_SHORT).show()
                        startDriving(
                            context,
                            locationPermissionLauncher,
                            locationTracker,
                            coroutineScope
                        )
                    }
                    VoiceCommand.STOP if driving -> {
                        endDriving(score, coroutineScope, context)
                        Toast.makeText(context, "Driving session ended.", Toast.LENGTH_SHORT).show()
                    }
                    else -> {
                        Toast.makeText(
                            context,
                            if (driving) "A drive is already recording." else "No driving session is active.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            onNotUnderstood = {
                Toast.makeText(
                    context,
                    "Didn't catch that. Say \"start driving\" or \"stop\".",
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
    }
    val voiceListening by voiceListener.listening.collectAsState()

    //Free the microphone when the screen goes away
    DisposableEffect(Unit) {
        onDispose { voiceListener.release() }
    }

    //Asks for the microphone the first time the mic button is tapped
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceListener.listenOnce()
        } else {
            Toast.makeText(
                context,
                "Voice commands need the microphone.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    //Apply a start/end command from one of the app's notifications
    LaunchedEffect(driveAction) {
        if (driveAction == null) {
            return@LaunchedEffect
        }

        when (driveAction) {
            //Tapping "Looks like you're driving" starts the drive
            DriveActions.START_DRIVING_FROM_DETECTION -> {
                val fineLocationGranted =
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.ACCESS_FINE_LOCATION
                    ) == PackageManager.PERMISSION_GRANTED

                if (fineLocationGranted) {
                    locationTracker.startTracking()
                    Toast.makeText(
                        context,
                        "Driving session started.",
                        Toast.LENGTH_SHORT
                    ).show()
                    minimizeApp(context, coroutineScope)
                } else {
                    pendingStart = true
                    locationPermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                    )
                }
            }

            //The recording notification's End drive button ends the drive
            DriveActions.END_DRIVING_FROM_NOTIFICATION -> {
                if (locationTracker.isDriving.value) {
                    endDriving(
                        score,
                        coroutineScope,
                        context
                    )
                    Toast.makeText(
                        context,
                        "Driving session ended.",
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

        onDriveActionHandled()
    }

    //The scaffold which the visual application lives on.
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Driver Karma") },
                actions = {
                    VoiceButton(
                        listening = voiceListening,
                        onClick = {
                            if (!VoiceCommandListener.hasMicPermission(context)) {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else if (!voiceListener.listenOnce()) {
                                Toast.makeText(
                                    context,
                                    "Speech recognition isn't available on this phone.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    )
                    ViewScoresButton(navController)
                    OptionsMenu(
                        autoDetect = autoDetect,
                        isDriving = isDriving as MutableState<Boolean>,
                        showSignOutDialog = showSignOutDialog,
                        onAutoDetectChange = { on ->
                            if (!on) {
                                AutoDriveDetector.setEnabled(context, false)
                                //Keep the service if a drive is recording, it stops when the drive ends
                                if (!locationTracker.isDriving.value) {
                                    DriveRecordingService.stop(context)
                                }
                                Toast.makeText(
                                    context,
                                    "Auto-detect off",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                val missing = missingAutoDetectPermissions(context)
                                if (missing.isEmpty()) {
                                    AutoDriveDetector.setEnabled(context, true)
                                    DriveRecordingService.start(context)
                                    Toast.makeText(
                                        context,
                                        "Auto-detect on",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    autoDetectPermissionLauncher.launch(missing)
                                }
                            }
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
                        isDriving = isDriving.value,
                        onStartDriving = {
                            startDriving(
                                context,
                                locationPermissionLauncher,
                                locationTracker,
                                coroutineScope
                            )
                        },
                        onEndDriving = {
                            endDriving(
                                score,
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
                if (isDriving.value) {
                    //Shown until the drive is stopped by the button, the notification or auto-detect
                    RecordingPulse(locationTracker)
                } else {
                    Row(Modifier.padding(0.dp, 8.dp)) {
                        MutableScoreRing(score)
                    }
                    Row {
                        ViewScoringButton(navController)
                    }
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
 * The red used while a drive is being recorded. Matches the notification's progress bar.
 */
private val RecordingRed = Color(0xFFD32F2F)

/**
 * Shown in place of the score ring while a drive is being recorded: a red circle that
 * pulses outwards, with the running time and distance inside, and a moving progress line.
 *
 * @param locationTracker   The tracker recording the drive
 *
 * @author  Farah Lariani
 */
@Composable
private fun RecordingPulse(locationTracker: LocationTracker) {
    val startedAt by locationTracker.driveStartedAt.collectAsState()

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var distanceMeters by remember { mutableFloatStateOf(0f) }

    //Refresh the timer and distance every second while recording
    LaunchedEffect(startedAt) {
        while (true) {
            now = System.currentTimeMillis()
            distanceMeters = locationTracker.getTotalDistanceMeters()
            delay(1000.milliseconds)
        }
    }

    val pulse = rememberInfiniteTransition(label = "recordingPulse")

    //A ring that grows out of the circle and fades away, over and over
    val ringScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200),
            repeatMode = RepeatMode.Restart
        ),
        label = "ringScale"
    )
    val ringAlpha by pulse.animateFloat(
        initialValue = 0.6f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200),
            repeatMode = RepeatMode.Restart
        ),
        label = "ringAlpha"
    )

    //"REC" blinks slowly
    val recAlpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "recAlpha"
    )

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier.size(240.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(180.dp)
                    .scale(ringScale)
                    .alpha(ringAlpha)
                    .background(RecordingRed, CircleShape)
            )
            Box(
                modifier = Modifier
                    .size(180.dp)
                    .background(RecordingRed, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "REC",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.alpha(recAlpha)
                    )
                    Text(
                        text = formatElapsed(now - (startedAt ?: now)),
                        color = Color.White,
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = "%.1f km".format(distanceMeters / 1000f),
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }

        Text(
            text = "Recording drive",
            style = MaterialTheme.typography.titleMedium
        )

        Spacer(modifier = Modifier.height(12.dp))

        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth(0.7f),
            color = RecordingRed
        )
    }
}

/**
 * The mic button in the top bar. Tap it and say "start driving" or "stop".
 * Turns red while it's listening.
 *
 * @param listening Whether it's listening right now
 * @param onClick   Called when the button is tapped
 *
 * @author  Farah Lariani
 */
@Composable
private fun VoiceButton(listening: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            imageVector = Icons.Default.Mic,
            contentDescription = if (listening) "Listening" else "Voice command",
            tint = if (listening) RecordingRed else LocalContentColor.current
        )
    }
}

/**
 * The ⋮ menu at the end of the top bar. Holds the "Auto-detect drives" switch,
 * so it's out of the way on the home screen.
 *
 * @param autoDetect    Whether auto-detect is on
 * @param onAutoDetectChange    Called with the new value when the switch is flipped
 *
 * @author  Farah Lariani
 */
@Composable
private fun OptionsMenu(
    autoDetect: Boolean,
    onAutoDetectChange: (Boolean) -> Unit,
    isDriving: MutableState<Boolean>,
    showSignOutDialog: MutableState<Boolean>
) {
    var expanded by remember { mutableStateOf(false) }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = Icons.Default.MoreVert,
                contentDescription = "More options"
            )
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            DropdownMenuItem(
                text = { Text("Auto-detect drives") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.DirectionsCar,
                        contentDescription = null
                    )
                },
                trailingIcon = {
                    //The whole row is tappable, so the switch only shows the state
                    Switch(checked = autoDetect, onCheckedChange = null)
                },
                onClick = {
                    expanded = false
                    onAutoDetectChange(!autoDetect)
                }
            )
            DropdownMenuItem(
                text = { Text("Sign out") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Logout,
                        contentDescription = "Sign out"
                    )
                },
                enabled = !isDriving.value,
                onClick = {
                    showSignOutDialog.value = true
                }
            )
        }
    }
}

/**
 * The button used to start and end driving sessions.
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
 * The button used to open the score screen for the user's newest drive.
 *
 * @param navController The navigation controller used to switch between screens
 *
 * @author  Rajdeep Chowdhury
 * @author  Farah Lariani
 */
@Composable
private fun ViewScoringButton(
    navController: NavController
) {
    Button(
        onClick = {
            goToScoreScreen(navController)
        }
    ) {
        Text("View Scoring")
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
 * The function used to navigate to the score screen for the user's newest drive.
 * The score screen loads the drive from the backend itself.
 *
 * @param navController The navigation controller used to switch through the app.
 *
 * @author  Rajdeep Chowdhury
 * @author  Farah Lariani
 */
private fun goToScoreScreen(
    navController: NavController
) {
    navController.navigate(
        "score/$LATEST_SCORE"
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
 * Also asks to show notifications, so the recording notification appears on Android 13+.
 * The drive records either way. Once it's recording the app goes to the background,
 * and the notification and status bar chip show the drive is still running.
 *
 * @param context   The context instance
 * @param locationPermissionLauncher    The way that location and notification permissions are gotten
 * @param locationTracker   The location tracker object being used to track location
 * @param coroutineScope    Used to wait for the recording service before minimizing
 *
 * @author  Rajdeep Chowdhury
 * @author  Farah Lariani
 */
private fun startDriving(
    context: Context,
    locationPermissionLauncher: ActivityResultLauncher<Array<String>>,
    locationTracker: LocationTracker,
    coroutineScope: CoroutineScope
) {
    val fineLocationGranted =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

    if (fineLocationGranted) {
        locationTracker.startTracking()

        val missingNotificationPermission = missingNotificationPermission(context)
        if (missingNotificationPermission.isNotEmpty()) {
            //The app is minimized once the driver answers, in the permission callback
            locationPermissionLauncher.launch(missingNotificationPermission)
        } else {
            minimizeApp(context, coroutineScope)
        }
    } else {
        locationPermissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) + missingNotificationPermission(context)
        )
    }
}

/**
 * Sends the app to the background, like pressing Home. The app keeps running,
 * so the drive keeps recording in DriveRecordingService.
 * Waits (up to 3 seconds) for the service to be running first, since Android only
 * keeps location coming to it if it started while the app was on screen.
 *
 * @param context   The context instance, normally the activity
 * @param coroutineScope    Used to wait for the service without blocking the screen
 *
 * @author  Farah Lariani
 */
private fun minimizeApp(context: Context, coroutineScope: CoroutineScope) {
    coroutineScope.launch {
        withTimeoutOrNull(3_000.milliseconds) {
            DriveRecordingService.isRunning.first { it }
        }
        moveTaskToBack(context)
    }
}

/**
 * Finds the activity behind a Compose context and moves its task to the back.
 *
 * @param context   The context instance, normally the activity
 *
 * @author  Farah Lariani
 */
private fun moveTaskToBack(context: Context) {
    findActivity(context)?.moveTaskToBack(true)
}

/**
 * Finds the activity behind a Compose context.
 *
 * @param context   The context instance
 * @return          The activity, or null if there isn't one
 *
 * @author  Farah Lariani
 */
private fun findActivity(context: Context): Activity? {
    var current: Context? = context
    while (current is ContextWrapper) {
        if (current is Activity) {
            return current
        }
        current = current.baseContext
    }
    return null
}

/**
 * Permissions auto-detect still needs: precise location for the speed check,
 * on Android 10+ physical activity for knowing when the phone is in a vehicle,
 * and on Android 13+ notifications, so the driver can see a drive has started.
 *
 * @param context   The context instance
 * @return          The permissions that haven't been granted yet
 *
 * @author  Farah Lariani
 */
private fun missingAutoDetectPermissions(context: Context): Array<String> {
    val needed = mutableListOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        needed += Manifest.permission.ACTIVITY_RECOGNITION
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        needed += Manifest.permission.POST_NOTIFICATIONS
    }

    return needed.filter {
        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
    }.toTypedArray()
}

/**
 * Android 13+ needs permission before the app can show notifications.
 *
 * @param context   The context instance
 * @return          The notification permission if it still has to be asked for, otherwise nothing
 *
 * @author  Farah Lariani
 */
private fun missingNotificationPermission(context: Context): Array<String> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return emptyArray()
    }

    val granted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
    ) == PackageManager.PERMISSION_GRANTED

    return if (granted) emptyArray() else arrayOf(Manifest.permission.POST_NOTIFICATIONS)
}

/**
 * Ends the driving session and uploads it, then shows how it went.
 * The saving itself is in [DriveFinisher], which auto-detect also uses.
 *
 * @param score The score shown on the home screen
 * @param coroutineScope    The coroutine scope the upload runs in
 * @param context   The context instance
 *
 * @author  Rajdeep Chowdhury
 * @author  Farah Lariani
 */
private fun endDriving(
    score: MutableIntState,
    coroutineScope: CoroutineScope,
    context: Context
) {
    coroutineScope.launch {
        when (val result = DriveFinisher.finish(context)) {
            DriveFinisher.Result.NotDriving -> Unit

            DriveFinisher.Result.NoDistance -> Toast.makeText(
                context,
                "Not enough distance travelled (${DriveFinisher.MIN_DISTANCE_METERS.toInt()}m). No score was generated.",
                Toast.LENGTH_SHORT
            ).show()

            DriveFinisher.Result.NotSignedIn -> Toast.makeText(
                context,
                "Sign in again to save this drive.",
                Toast.LENGTH_SHORT
            ).show()

            DriveFinisher.Result.UploadFailed -> Toast.makeText(
                context,
                "Couldn't upload the drive. It's still saved on your phone.",
                Toast.LENGTH_LONG
            ).show()

            is DriveFinisher.Result.Saved -> {
                score.intValue = result.response.score
                Toast.makeText(
                    context,
                    "Drive saved. Your score is ${result.response.score}.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
}

package com.example.driverkarma.ui.score

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBackIosNew
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.example.driverkarma.data.DrivingScore
import com.example.driverkarma.data.ScoreFactor
import com.example.driverkarma.data.UserSession
import com.example.driverkarma.functions.driveDurationMinutes
import com.example.driverkarma.functions.formatDriveEnd
import com.example.driverkarma.functions.getScoreHue
import com.example.driverkarma.network.scores.ScoreHistoryItem
import com.example.driverkarma.network.scores.ScoreHistoryRepository

/**
 * Pass this as the score ID to show the user's newest drive.
 *
 * @author  Farah Lariani
 */
const val LATEST_SCORE = -1

/**
 * The screen used to display a score and its associated data.
 * Loads the drive from the backend, so the date, duration and events are real.
 *
 * @param navController The navigation controller used to navigate through the app
 * @param scoreId The ID of the score to show, or LATEST_SCORE for the user's newest drive
 *
 * @author  Sifan Terefe
 * @author  Rajdeep Chowdhury
 * @author  Farah Lariani
 */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun ScoreScreen(
    navController: NavController,
    scoreId: Int
) {
    //The drive being shown, or null while it's loading or if it couldn't be found
    val drive = remember {
        mutableStateOf<DrivingScore?>(null)
    }

    //A message to show in place of the drive, or null while loading
    val message = remember {
        mutableStateOf<String?>(null)
    }

    LaunchedEffect(scoreId) {
        val userId = UserSession.userId
        val history = if (userId != null) {
            ScoreHistoryRepository().getScoreHistory(userId)
        } else {
            null
        }

        when {
            history == null -> message.value =
                "Couldn't load this score. Check your connection and try again."

            history.isEmpty() -> message.value =
                "No drives yet. Your score will show up here after your first drive."

            else -> {
                val item = if (scoreId == LATEST_SCORE) {
                    history.first()
                } else {
                    history.firstOrNull { it.scoreId == scoreId }
                }

                if (item == null) {
                    message.value = "This score couldn't be found."
                } else {
                    drive.value = item.toDrivingScore()
                }
            }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    BackButton(navController)
                }
            )
        },
        content = { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                val score = drive.value
                val note = message.value

                when {
                    score != null -> LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        contentPadding = PaddingValues(top = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        item {
                            ScoreRing(score.score)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                score.date,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Spacer(Modifier.height(16.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                Stat(
                                    "Distance",
                                    score.distanceKm?.let { "%.1f km".format(it) } ?: "—"
                                )
                                Stat(
                                    "Duration",
                                    score.durationMin?.let { "$it min" } ?: "—"
                                )
                            }
                            Spacer(Modifier.height(24.dp))
                            Text(
                                "Events",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (score.factors.isEmpty()) {
                            item {
                                Text(
                                    "No events recorded on this drive.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 6.dp)
                                )
                            }
                        } else {
                            items(score.factors) { factor ->
                                FactorCard(factor = factor)
                            }
                        }
                    }

                    note != null -> Text(
                        text = note,
                        modifier = Modifier.padding(16.dp)
                    )

                    else -> CircularProgressIndicator()
                }
            }
        },
    )
}

/**
 * Turns a drive from the backend into what the score screen shows.
 * Older drives have no distance saved, so it stays null and shows as a dash.
 *
 * @return  The drive's score, date, duration and events
 *
 * @author  Farah Lariani
 */
private fun ScoreHistoryItem.toDrivingScore(): DrivingScore {
    return DrivingScore(
        score = score,
        date = formatDriveEnd(track?.endTime),
        distanceKm = track?.distanceM?.let { it / 1000 },
        durationMin = driveDurationMinutes(track?.startTime, track?.endTime),
        factors = (penalties ?: emptyList()).map { penalty ->
            ScoreFactor(
                penalty.penaltyType.replace('_', ' ').replaceFirstChar { it.uppercase() },
                formatDriveEnd(penalty.occurredAt),
                0.0
            )
        }
    )
}

/**
 * Displays a contributing factor to the driver score going down.
 *
 * @param factor    Represents a factor that caused score to go down.
 *
 * @author  Sifan Terefe
 */
@Composable
private fun FactorCard(factor: ScoreFactor) {
    Card(Modifier
        .fillMaxWidth()
        .padding(vertical = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(factor.name, fontWeight = FontWeight.Bold)
                Text(if (factor.impact == 0.0) "—" else "${factor.impact}")
            }
            Text(factor.note, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/**
 * Formatted text used for representing a statistic.
 * Currently used to show distance travelled and drive duration.
 *
 * @param label The name of the statistic
 * @param value The value of the statistic
 *
 * @author  Sifan Terefe
 */
@Composable
private fun Stat(label: String, value: String) = Column(
    horizontalAlignment = Alignment.CenterHorizontally
) {
    Text(
        value,
        style = MaterialTheme.typography.titleLarge
    )
    Text(
        label,
        style = MaterialTheme.typography.bodySmall
    )
}

/**
 * The coloured ring that visualizes the score.
 *
 * @param score The score the user got.
 *
 * @author  Sifan Terefe
 * @author  Rajdeep Chowdhury
 */
@Composable
fun ScoreRing(score: Int) {
    val color = Color.hsv(
        getScoreHue(score),
        1F,
        1F
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(180.dp)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = Stroke(
                width = 18.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawArc(
                Color.LightGray,
                0f,
                360f,
                false,
                style = stroke
            )
            drawArc(
                color,
                -90f,
                -(360f * score) / 100f,
                false,
                style = stroke
            )
        }
        Text(
            "$score",
            fontSize = 52.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * The back button to return to the home screen or view scores screen.
 *
 * @param navController The navigation controller used to navigate through the app.
 *
 * @author  Rajdeep Chowdhury
 */
@Composable
private fun BackButton(navController: NavController) {
    IconButton(
        onClick = {
            navController.popBackStack()
        },
    ) {
        Icon(
            imageVector = Icons.Outlined.ArrowBackIosNew,
            contentDescription = "Back"
        )
    }
}
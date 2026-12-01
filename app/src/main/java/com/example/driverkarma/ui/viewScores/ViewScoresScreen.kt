package com.example.driverkarma.ui.viewScores

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBackIosNew
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.example.driverkarma.data.UserSession
import com.example.driverkarma.network.scores.ScoreHistoryItem
import com.example.driverkarma.network.scores.ScoreHistoryRepository
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * The screen used to view a history of all scores a user has accumulated over sessions.
 *
 * @param navController The navigation controller used to navigate through the app.
 *
 * @author  Rajdeep Chowdhury
 * @author  Farah Lariani
 */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun ViewScoresScreen(
    navController: NavController
) {
    //The user's past drives, or null while they're still loading
    val history = remember {
        mutableStateOf<List<ScoreHistoryItem>?>(null)
    }

    //Whether the drives couldn't be loaded from the backend
    val failed = remember {
        mutableStateOf(false)
    }

    LaunchedEffect(Unit) {
        val userId = UserSession.userId
        val result = if (userId != null) {
            ScoreHistoryRepository().getScoreHistory(userId)
        } else {
            null
        }

        if (result == null) {
            failed.value = true
        } else {
            history.value = result
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BackButton(navController)
                    Text("View scores history")

                }},
            )
        },
        content = { paddingValues -> Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Top
        ) {
            val drives = history.value

            when {
                failed.value -> Text(
                    text = "Couldn't load your scores. Check your connection and try again.",
                    modifier = Modifier.padding(16.dp)
                )

                drives == null -> CircularProgressIndicator(
                    modifier = Modifier.padding(16.dp)
                )

                drives.isEmpty() -> Text(
                    text = "No drives yet. Your scores will show up here after your first drive.",
                    modifier = Modifier.padding(16.dp)
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    items(drives) { drive ->
                        ScoreCard(drive, navController)
                    }
                }
            }
        }}
    )
}

/**
 * A card showing a score achieved in the past.
 *
 * @param drive The past drive whose score is shown
 * @param navController The navigation controller used to open the score screen
 *
 * @author  Rajdeep Chowdhury
 * @author  Farah Lariani
 */
@Composable
    private fun ScoreCard(drive: ScoreHistoryItem, navController: NavController) {
    Box(
        modifier = Modifier
            .fillMaxWidth(0.9f)
            .padding(12.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(
                color = Color.LightGray,
            )
    ) {
        Column {
            Text(
                text = formatDriveEnd(drive.track?.endTime),
                modifier = Modifier
                    .padding(4.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(0.dp, 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = drive.score.toString(),
                    fontSize = 48.sp,
                    modifier = Modifier
                        .padding(4.dp, 0.dp)
                )
                Button(
                    onClick = {
                        navController.navigate("score/${drive.score}")
                    },
                    modifier = Modifier
                        .padding(8.dp, 0.dp)
                ) {
                    Text("See Score")
                }
            }
        }
    }
}

/**
 * Turns the backend's end time into "At HH:MM:SS on YYYY/MM/DD" in the phone's time zone.
 *
 * @param endTime   The drive's end time from the backend, e.g. "2026-11-30T19:06:00+00:00"
 * @return          The formatted time, or a fallback if it's missing or can't be read
 *
 * @author  Farah Lariani
 */
private fun formatDriveEnd(endTime: String?): String {
    if (endTime == null) return "Unknown time"

    //Fractional seconds aren't always there, so drop them before parsing
    val trimmed = endTime.replace(Regex("\\.\\d+"), "")

    return try {
        val parsed = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).parse(trimmed)
        if (parsed == null) {
            "Unknown time"
        } else {
            SimpleDateFormat("'At' HH:mm:ss 'on' yyyy/MM/dd", Locale.getDefault()).format(parsed)
        }
    } catch (e: ParseException) {
        "Unknown time"
    }
}

/**
 * The back button to return to the home screen.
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
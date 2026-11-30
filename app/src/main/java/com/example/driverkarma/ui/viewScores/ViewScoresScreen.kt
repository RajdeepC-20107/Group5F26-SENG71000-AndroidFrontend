package com.example.driverkarma.ui.viewScores

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBackIosNew
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController

/**
 * The screen used to view a history of all scores a user has accumulated over sessions.
 *
 * @param navController The navigation controller used to navigate through the app.
 *
 * @author  Rajdeep Chowdhury
 */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun ViewScoresScreen(
    navController: NavController
) {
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
            ScoreCard()
            ScoreCard()
            ScoreCard()
        }}
    )
}

/**
 * A card showing a score achieved in the past.
 *
 * @author  Rajdeep Chowdhury
 */
@Composable
private fun ScoreCard() {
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
                text = "At HH:MM:SS on YYYY/MM/DD", //TODO: Replace for date and time ended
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
                    text = "100", //TODO: Replace for score
                    fontSize = 48.sp,
                    modifier = Modifier
                        .padding(4.dp, 0.dp)
                )
                Button(
                    onClick = {
                        //TODO: Add navigation to the score screen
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
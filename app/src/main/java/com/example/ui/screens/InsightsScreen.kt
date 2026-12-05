package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.IgReelInsight
import com.example.model.MoodPerformanceStat
import com.example.model.UserSettings
import com.example.ui.components.CinematicCard
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ErrorBanner
import com.example.ui.components.MoodBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.ShimmerSkeletonCard
import com.example.ui.theme.AmberGold
import com.example.ui.theme.AmberGoldSoft
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VelvetSurfaceElevated
import com.example.ui.theme.VioletMood

@Composable
fun InsightsScreen(
    settings: UserSettings,
    insights: List<IgReelInsight>,
    moodStats: List<MoodPerformanceStat>,
    isLoading: Boolean,
    error: String?,
    onRefresh: () -> Unit,
    onGoToSettings: () -> Unit
) {
    val hasCredentials = settings.igUserId.isNotBlank() && settings.igAccessToken.isNotBlank()

    LaunchedEffect(hasCredentials) {
        if (hasCredentials && insights.isEmpty() && !isLoading && error == null) {
            onRefresh()
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "INSTAGRAM GRAPH INSIGHTS",
                        style = MaterialTheme.typography.labelSmall,
                        color = CrimsonPrimary
                    )
                    Text(
                        text = "Reel Retention & Mood Winner",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                }
                if (hasCredentials) {
                    IconButton(
                        onClick = onRefresh,
                        enabled = !isLoading,
                        modifier = Modifier.testTag("refresh_insights_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh insights",
                            tint = AmberGold
                        )
                    }
                }
            }
        }

        if (!hasCredentials) {
            item {
                EmptyStatePanel(
                    icon = Icons.Rounded.AutoGraph,
                    title = "Connect Instagram Graph API",
                    subtitle = "Add your Instagram Business User ID and Access Token in Settings to read live Plays, Reach, Likes, Saves, Shares, and discover which shayari mood performs best.",
                    actionLabel = "Open Settings",
                    onAction = onGoToSettings,
                    testTag = "insights_go_settings_button"
                )
            }
            return@LazyColumn
        }

        if (!error.isNullOrBlank()) {
            item {
                ErrorBanner(
                    message = error,
                    onRetry = onRefresh,
                    testTag = "insights_retry_button"
                )
            }
        }

        if (isLoading) {
            item { ShimmerSkeletonCard(lines = 4, cardHeight = 160.dp) }
            item { ShimmerSkeletonCard(lines = 3, cardHeight = 140.dp) }
            return@LazyColumn
        }

        if (insights.isEmpty() && error == null) {
            item {
                EmptyStatePanel(
                    icon = Icons.Rounded.AutoGraph,
                    title = "No Reels Found Yet",
                    subtitle = "Your connected Instagram account doesn't have any Reels yet, or metrics are still syncing.",
                    actionLabel = "Refresh Insights",
                    onAction = onRefresh,
                    testTag = "insights_empty_refresh"
                )
            }
            return@LazyColumn
        }

        // Best Performing Mood Highlight
        val bestMood = moodStats.firstOrNull()
        if (bestMood != null) {
            item {
                CinematicCard(borderColor = AmberGold.copy(alpha = 0.48f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(AmberGoldSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.EmojiEvents,
                                contentDescription = "Best performing mood",
                                tint = AmberGold,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "TOP PERFORMING MOOD",
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberGold
                            )
                            Text(
                                text = "${bestMood.mood.title} (${bestMood.mood.subtitle})",
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Averaging ${bestMood.avgPlays} plays, ${bestMood.avgSaves} saves & ${bestMood.avgShares} shares across ${bestMood.reelCount} Reel(s).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }

            item {
                SectionHeader(title = "Mood Performance Breakdown")
            }

            item {
                val maxScore = moodStats.maxOfOrNull { it.avgPlays + 1 }?.coerceAtLeast(1) ?: 1
                CinematicCard {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        moodStats.forEach { stat ->
                            val accent = Color(0xFF000000L or (stat.mood.accentColorHex and 0xFFFFFFL))
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${stat.mood.title} (${stat.reelCount})",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "${stat.avgPlays} plays • ${stat.avgSaves} saves",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = accent
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { (stat.avgPlays.toFloat() / maxScore.toFloat()).coerceIn(0.08f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(CircleShape),
                                    color = accent,
                                    trackColor = VelvetSurfaceElevated
                                )
                            }
                        }
                    }
                }
            }
        }

        // Individual Reels Metrics
        item {
            SectionHeader(
                title = "Published Reels",
                trailing = "${insights.size} Reels"
            )
        }

        items(insights.size) { index ->
            val reel = insights[index]
            CinematicCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (reel.matchedMood != null) {
                        MoodBadge(mood = reel.matchedMood)
                    } else {
                        Surface(
                            color = VelvetSurfaceElevated,
                            shape = CircleShape
                        ) {
                            Text(
                                text = "Instagram Reel",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                    Text(
                        text = reel.timestamp.take(10),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }

                if (reel.caption.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = reel.caption,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                        maxLines = 2
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MetricChip(Icons.Rounded.PlayArrow, "${reel.plays}", "Plays", AmberGold)
                    MetricChip(Icons.Rounded.Visibility, "${reel.reach}", "Reach", SkyAccent)
                    MetricChip(Icons.Rounded.Favorite, "${reel.likes}", "Likes", CrimsonPrimary)
                    MetricChip(Icons.Rounded.Bookmark, "${reel.saves}", "Saves", EmeraldSuccess)
                    MetricChip(Icons.Rounded.Share, "${reel.shares}", "Shares", VioletMood)
                }
            }
        }
    }
}

@Composable
private fun MetricChip(
    icon: ImageVector,
    value: String,
    label: String,
    tint: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
    }
}

package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.DailyReelRecord
import com.example.model.ModelAttemptLog
import com.example.model.ShayariMood
import com.example.model.ViralCoachReview
import com.example.ui.components.CinematicCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.ModelAttemptLogsExpander
import com.example.ui.components.MoodBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.ShimmerSkeletonCard
import com.example.ui.theme.AmberGold
import com.example.ui.theme.AmberGoldSoft
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SkyAccent
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VelvetSurface
import com.example.ui.theme.VelvetSurfaceElevated
import com.example.ui.theme.VioletMood
import com.example.util.IstClockUtils

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodayScreen(
    todayIstDate: String,
    istClockDisplay: String,
    countdownToTomorrow: String,
    nextMood: ShayariMood,
    todayRecord: DailyReelRecord?,
    history: List<DailyReelRecord>,
    strictDailyLock: Boolean,
    isGeneratingScript: Boolean,
    scriptError: String?,
    scriptAttemptLogs: List<ModelAttemptLog> = emptyList(),
    isCoaching: Boolean,
    coachError: String?,
    coachAttemptLogs: List<ModelAttemptLog> = emptyList(),
    onCreateTodaysReel: () -> Unit,
    onOpenStudio: () -> Unit,
    onRunViralCoach: () -> Unit,
    onApplyAlternativeHook: (String) -> Unit
) {
    val isLockedToday = todayRecord != null && strictDailyLock

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Header Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .border(1.dp, HairlineBorder, RoundedCornerShape(24.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_cinematic_hero_1796459201437),
                    contentDescription = "Cinematic midnight rain backdrop",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xB30A0B10),
                                    Color(0xE60A0B10),
                                    ObsidianBg
                                )
                            )
                        )
                )

                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "REELBOT STUDIO",
                                style = MaterialTheme.typography.labelSmall,
                                color = CrimsonPrimary
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = IstClockUtils.currentIstFriendlyDate(),
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary
                            )
                        }
                        Surface(
                            color = VelvetSurface.copy(alpha = 0.85f),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, HairlineBorder)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = "IST Time",
                                    tint = AmberGold,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = istClockDisplay,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    MoodBadge(mood = todayRecord?.script?.mood ?: nextMood)

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = if (isLockedToday) {
                            "Aaj ki kahani ban chuki hai."
                        } else {
                            "One emotional Hinglish Reel, crafted for tonight."
                        },
                        style = MaterialTheme.typography.displayMedium,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (isLockedToday) {
                            "Daily Rule active: 1 Reel per IST day prevents burnout & keeps audience retention sharp."
                        } else {
                            "Rotated daily mood • Zero-repeat script memory • 720x1280 H.264 + Am-F-C-G piano"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    if (isLockedToday) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(VelvetSurfaceElevated.copy(alpha = 0.92f))
                                .border(1.dp, AmberGold.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(AmberGoldSoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lock,
                                        contentDescription = "Daily lock active",
                                        tint = AmberGold,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "CREATE LOCKED UNTIL TOMORROW",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AmberGold
                                    )
                                    Text(
                                        text = "Next slot opens in $countdownToTomorrow",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onOpenStudio,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("open_studio_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.MovieCreation, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (todayRecord?.renderedMp4Path != null) "Open Studio • Preview & Publish" else "Open Studio • Voice & Render MP4",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    } else {
                        Button(
                            onClick = onCreateTodaysReel,
                            enabled = !isGeneratingScript,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("create_todays_reel_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (isGeneratingScript) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = TextPrimary,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Writing Hinglish Shayari...", style = MaterialTheme.typography.labelLarge)
                            } else {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Create Today's Reel", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        // Script Error Banner
        if (!scriptError.isNullOrBlank()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ErrorBanner(
                        message = scriptError,
                        onRetry = onCreateTodaysReel,
                        testTag = "retry_script_button"
                    )
                    ModelAttemptLogsExpander(
                        attemptLogs = scriptAttemptLogs,
                        defaultExpanded = false,
                        testTagPrefix = "script_attempts"
                    )
                }
            }
        }

        // Loading Skeleton while Gemini writes
        if (isGeneratingScript) {
            item {
                ShimmerSkeletonCard(lines = 6, cardHeight = 220.dp)
            }
        }

        // Today's Generated Script Card
        if (todayRecord != null && !isGeneratingScript) {
            val script = todayRecord.script
            item {
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn() + slideInVertically { it / 8 }
                ) {
                    CinematicCard(borderColor = CrimsonPrimary.copy(alpha = 0.38f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "TODAY'S SHAYARI SCRIPT",
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberGold
                            )
                            val statusLabel = when {
                                todayRecord.igReelMediaId != null -> "Published"
                                todayRecord.renderedMp4Path != null -> "MP4 Ready"
                                else -> "Draft"
                            }
                            Surface(
                                color = if (todayRecord.igReelMediaId != null) EmeraldSoft else VelvetSurfaceElevated,
                                shape = CircleShape
                            ) {
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (todayRecord.igReelMediaId != null) EmeraldSuccess else TextSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "BLOCK 1 • PERSONAL HOOK",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "“${script.hook}”",
                            style = MaterialTheme.typography.displayMedium.copy(fontStyle = FontStyle.Italic),
                            color = AmberGold
                        )

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = HairlineBorder)
                        Spacer(modifier = Modifier.height(14.dp))

                        val arcTags = listOf(
                            "HOOK",
                            "MEMORY",
                            "MEMORY",
                            "HELPLESSNESS",
                            "ACCEPTANCE",
                            "FINAL HIT"
                        )
                        script.lines.forEachIndexed { idx, couplet ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                            ) {
                                Text(
                                    text = "0${idx + 1} • ${arcTags.getOrElse(idx) { "BLOCK" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (idx == 0) AmberGold else CrimsonPrimary
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = couplet,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                    color = TextPrimary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = HairlineBorder)
                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = "INSTAGRAM CAPTION",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = script.caption,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "10 TIERED HASHTAGS (3 BIG • 4 MED • 3 NICHE)",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            script.hashtagsBig.forEach { HashtagPill(it, CrimsonPrimary) }
                            script.hashtagsMedium.forEach { HashtagPill(it, SkyAccent) }
                            script.hashtagsNiche.forEach { HashtagPill(it, VioletMood) }
                        }
                    }
                }
            }

            // Viral Coach Card
            item {
                ViralCoachCard(
                    coachReview = todayRecord.coachReview,
                    isCoaching = isCoaching,
                    coachError = coachError,
                    coachAttemptLogs = coachAttemptLogs,
                    onRunCoach = onRunViralCoach,
                    onApplyHook = onApplyAlternativeHook
                )
            }
        }

        // Recent Shayari Archive (anti-repeat memory)
        val pastRecords = history.filter { it.istDate != todayIstDate }
        item {
            SectionHeader(
                title = "Anti-Repeat Story History",
                trailing = "${pastRecords.size} stored"
            )
        }
        if (pastRecords.isEmpty()) {
            item {
                CinematicCard(containerColor = VelvetSurfaceElevated) {
                    Text(
                        text = "No previous reels in memory yet. Every generated story is saved locally so Gemini never repeats themes or hooks.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
        } else {
            items(pastRecords.size) { index ->
                val itemRec = pastRecords[index]
                CinematicCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MoodBadge(mood = itemRec.script.mood)
                        Text(
                            text = itemRec.istDate,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = itemRec.script.hook,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    if (itemRec.igReelMediaId != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Published",
                                tint = EmeraldSuccess,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Published Reel & Story",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldSuccess
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HashtagPill(tag: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.12f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Text(
            text = tag,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun ViralCoachCard(
    coachReview: ViralCoachReview?,
    isCoaching: Boolean,
    coachError: String?,
    coachAttemptLogs: List<ModelAttemptLog> = emptyList(),
    onRunCoach: () -> Unit,
    onApplyHook: (String) -> Unit
) {
    CinematicCard(borderColor = AmberGold.copy(alpha = 0.38f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(AmberGoldSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = "Viral Coach",
                        tint = AmberGold,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "AI VIRAL COACH",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberGold
                    )
                    Text(
                        text = "3-Second Hook Retention Audit",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
            }

            if (coachReview != null) {
                Surface(
                    color = if (coachReview.score >= 8) EmeraldSoft else AmberGoldSoft,
                    shape = CircleShape
                ) {
                    Text(
                        text = "${coachReview.score}/10",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (coachReview.score >= 8) EmeraldSuccess else AmberGold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (!coachError.isNullOrBlank()) {
            ErrorBanner(message = coachError, onRetry = onRunCoach, testTag = "retry_coach_button")
            if (coachAttemptLogs.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                ModelAttemptLogsExpander(
                    attemptLogs = coachAttemptLogs,
                    defaultExpanded = false,
                    testTagPrefix = "coach_attempts"
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (isCoaching) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = AmberGold,
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text("Scoring hook & crafting punchier scroll-stoppers...", color = TextSecondary)
            }
        } else if (coachReview == null) {
            Text(
                text = "Before rendering & publishing, let Gemini audit your hook out of 10 and suggest higher-retention openers.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = onRunCoach,
                border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("run_viral_coach_button")
            ) {
                Icon(Icons.Rounded.Bolt, contentDescription = null, tint = AmberGold)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Score My Hook", color = AmberGold)
            }
        } else {
            Text(
                text = coachReview.verdict,
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))
            coachReview.improvements.forEach { tip ->
                Text(
                    text = "• $tip",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }

            if (coachReview.alternativeHooks.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "TAP TO SWAP STRONGER HOOK",
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberGold
                )
                Spacer(modifier = Modifier.height(8.dp))
                coachReview.alternativeHooks.forEachIndexed { idx, alt ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(VelvetSurfaceElevated)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                            .clickable { onApplyHook(alt) }
                            .padding(12.dp)
                            .testTag("alt_hook_$idx"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = alt,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = "Use this hook",
                            tint = AmberGold,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            OutlinedButton(
                onClick = onRunCoach,
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier.testTag("re_run_viral_coach_button")
            ) {
                Text("Re-score Hook", color = TextSecondary)
            }
        }
    }
}

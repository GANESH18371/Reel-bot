package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Publish
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.model.DailyReelRecord
import com.example.model.PublishStage
import com.example.model.UserSettings
import com.example.model.VoiceMode
import com.example.model.VoiceSegment
import com.example.ui.components.CinematicCard
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ErrorBanner
import com.example.ui.components.MoodBadge
import com.example.ui.components.SectionHeader
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VelvetSurfaceElevated
import java.io.File

@Composable
fun StudioScreen(
    todayRecord: DailyReelRecord?,
    settings: UserSettings,
    isSynthesizingVoice: Boolean,
    voiceProgressLabel: String,
    recordingSegmentIndex: Int?,
    playingSegmentIndex: Int?,
    micAmplitude: Float,
    isRenderingVideo: Boolean,
    renderProgress: Float,
    renderStatusText: String,
    studioError: String?,
    publishStage: PublishStage,
    publishError: String?,
    onVoiceModeSelected: (VoiceMode) -> Unit,
    onGenerateVoicesAndRender: () -> Unit,
    onRenderFromExistingVoices: () -> Unit,
    onToggleMicRecord: (Int) -> Unit,
    onPlayOrStopSegment: (VoiceSegment) -> Unit,
    onSaveToGallery: () -> Unit,
    onShareMp4: () -> Unit,
    onPublishNow: () -> Unit,
    onUploadForSchedule: () -> Unit,
    onUpdateCaption: (String) -> Unit,
    onGoToToday: () -> Unit
) {
    val context = LocalContext.current
    var pendingRecordIndex by remember { mutableStateOf<Int?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val idx = pendingRecordIndex
        pendingRecordIndex = null
        if (granted && idx != null) {
            onToggleMicRecord(idx)
        }
    }

    if (todayRecord == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBg)
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            EmptyStatePanel(
                icon = Icons.Rounded.Movie,
                title = "No Shayari Script Yet",
                subtitle = "Create today's Hinglish shayari on the Today tab first, then come back here to record voice, mix Am-F-C-G piano, render 720x1280 MP4, and publish.",
                actionLabel = "Go to Today Tab",
                onAction = onGoToToday,
                testTag = "studio_empty_go_today"
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header + Voice Mode Selector
        item {
            CinematicCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "REEL STUDIO",
                            style = MaterialTheme.typography.labelSmall,
                            color = CrimsonPrimary
                        )
                        Text(
                            text = "Voice • Piano • 720x1280 MP4",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                    }
                    MoodBadge(mood = todayRecord.script.mood)
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "VOICE ENGINE",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VoiceMode.entries.forEach { mode ->
                        val selected = settings.voiceMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = { onVoiceModeSelected(mode) },
                            label = {
                                Text(
                                    text = mode.shortLabel,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CrimsonPrimary.copy(alpha = 0.22f),
                                selectedLabelColor = TextPrimary
                            ),
                            modifier = Modifier.testTag("voice_mode_${mode.name.lowercase()}")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(VelvetSurfaceElevated)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = "Procedural music",
                        tint = AmberGold,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Original Am–F–C–G felt piano & rain pad auto-ducks whenever voice plays.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
        }

        // Studio Error Banner
        if (!studioError.isNullOrBlank()) {
            item {
                ErrorBanner(
                    message = studioError,
                    onRetry = onGenerateVoicesAndRender,
                    testTag = "studio_retry_button"
                )
            }
        }

        // Per-Line Voice Segments (Interactive Mic Recorder or Voice Status)
        item {
            SectionHeader(
                title = "Couplet Voice Tracks (+1.5s hold)",
                trailing = "${todayRecord.voiceSegments.count { !it.wavFilePath.isNullOrBlank() }}/${todayRecord.voiceSegments.size} ready"
            )
        }

        items(todayRecord.voiceSegments.size) { index ->
            val seg = todayRecord.voiceSegments[index]
            val isRecordingThis = recordingSegmentIndex == seg.index
            val isPlayingThis = playingSegmentIndex == seg.index
            val hasAudio = !seg.wavFilePath.isNullOrBlank() && File(seg.wavFilePath).exists()

            CinematicCard(
                borderColor = when {
                    isRecordingThis -> CrimsonPrimary
                    hasAudio -> EmeraldSuccess.copy(alpha = 0.4f)
                    else -> HairlineBorder
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = seg.label.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (seg.index == 0) AmberGold else CrimsonPrimary
                            )
                            if (hasAudio && seg.durationMs > 0) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${String.format("%.1f", seg.durationMs / 1000f)}s",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldSuccess
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = seg.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (hasAudio) {
                            IconButton(
                                onClick = { onPlayOrStopSegment(seg) },
                                modifier = Modifier.testTag("play_segment_${seg.index}")
                            ) {
                                Icon(
                                    imageVector = if (isPlayingThis) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlayingThis) "Stop preview" else "Play preview",
                                    tint = AmberGold
                                )
                            }
                        }
                        if (settings.voiceMode == VoiceMode.MIC_RECORD) {
                            IconButton(
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        onToggleMicRecord(seg.index)
                                    } else {
                                        pendingRecordIndex = seg.index
                                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (isRecordingThis) CrimsonPrimary else VelvetSurfaceElevated)
                                    .testTag("record_segment_${seg.index}")
                            ) {
                                Icon(
                                    imageVector = if (isRecordingThis) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                    contentDescription = if (isRecordingThis) "Stop recording" else "Record line",
                                    tint = TextPrimary
                                )
                            }
                        }
                    }
                }

                if (isRecordingThis) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { micAmplitude.coerceIn(0.05f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape),
                        color = CrimsonPrimary,
                        trackColor = VelvetSurfaceElevated
                    )
                }
            }
        }

        // Render Action Card
        item {
            CinematicCard(borderColor = CrimsonPrimary.copy(alpha = 0.4f)) {
                if (isSynthesizingVoice || isRenderingVideo) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = CrimsonPrimary,
                            strokeWidth = 2.5.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isSynthesizingVoice) voiceProgressLabel.ifBlank { "Synthesizing voice..." } else renderStatusText,
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            if (isRenderingVideo) {
                                LinearProgressIndicator(
                                    progress = { renderProgress.coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape),
                                    color = CrimsonPrimary,
                                    trackColor = VelvetSurfaceElevated
                                )
                            }
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            if (settings.voiceMode == VoiceMode.MIC_RECORD) {
                                onRenderFromExistingVoices()
                            } else {
                                onGenerateVoicesAndRender()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("render_mp4_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (settings.voiceMode == VoiceMode.MIC_RECORD) {
                                "Mix Piano & Render 720x1280 MP4"
                            } else {
                                "Generate Voice + Render 720x1280 MP4"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        // Video Preview Player & Publish Pipeline
        val mp4Path = todayRecord.renderedMp4Path
        if (!mp4Path.isNullOrBlank() && File(mp4Path).exists()) {
            item {
                Mp4PreviewCard(
                    mp4Path = mp4Path,
                    durationMs = todayRecord.renderedDurationMs,
                    onSaveToGallery = onSaveToGallery,
                    onShareMp4 = onShareMp4
                )
            }

            item {
                PublishInstagramCard(
                    todayRecord = todayRecord,
                    publishStage = publishStage,
                    publishError = publishError,
                    onUpdateCaption = onUpdateCaption,
                    onUploadForSchedule = onUploadForSchedule,
                    onPublishNow = onPublishNow
                )
            }
        }
    }
}

@Composable
private fun Mp4PreviewCard(
    mp4Path: String,
    durationMs: Long,
    onSaveToGallery: () -> Unit,
    onShareMp4: () -> Unit
) {
    var isPlaying by remember { mutableStateOf(false) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }

    DisposableEffect(mp4Path) {
        onDispose {
            videoViewRef?.stopPlayback()
        }
    }

    CinematicCard(borderColor = EmeraldSuccess.copy(alpha = 0.4f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "REEL PREVIEW (720×1280 • 30FPS H.264/AAC)",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldSuccess
                )
                Text(
                    text = "Duration: ${durationMs / 1000}s • Ready for Reels & Stories",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth(0.74f)
                .aspectRatio(9f / 16f)
                .align(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.Black)
                .border(1.dp, HairlineBorder, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setVideoPath(mp4Path)
                        setOnPreparedListener { mp ->
                            mp.isLooping = true
                            seekTo(100)
                        }
                        videoViewRef = this
                    }
                },
                update = { view ->
                    videoViewRef = view
                },
                modifier = Modifier.fillMaxSize()
            )

            IconButton(
                onClick = {
                    val v = videoViewRef ?: return@IconButton
                    if (isPlaying) {
                        v.pause()
                        isPlaying = false
                    } else {
                        v.start()
                        isPlaying = true
                    }
                },
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(ObsidianBg.copy(alpha = 0.65f))
                    .testTag("preview_play_pause_button")
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                    tint = TextPrimary,
                    modifier = Modifier.size(30.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onSaveToGallery,
                modifier = Modifier
                    .weight(1f)
                    .testTag("download_mp4_button"),
                border = BorderStroke(1.dp, HairlineBorder)
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Save MP4")
            }
            OutlinedButton(
                onClick = onShareMp4,
                modifier = Modifier
                    .weight(1f)
                    .testTag("share_mp4_button"),
                border = BorderStroke(1.dp, HairlineBorder)
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Share")
            }
        }
    }
}

@Composable
private fun PublishInstagramCard(
    todayRecord: DailyReelRecord,
    publishStage: PublishStage,
    publishError: String?,
    onUpdateCaption: (String) -> Unit,
    onUploadForSchedule: () -> Unit,
    onPublishNow: () -> Unit
) {
    var captionDraft by remember(todayRecord.script.caption) {
        mutableStateOf(todayRecord.script.caption)
    }
    val isPublishing = publishStage != PublishStage.IDLE &&
        publishStage != PublishStage.COMPLETED &&
        publishStage != PublishStage.FAILED

    CinematicCard(borderColor = CrimsonPrimary.copy(alpha = 0.45f)) {
        Text(
            text = "PUBLISH TO INSTAGRAM (REEL + STORY)",
            style = MaterialTheme.typography.labelSmall,
            color = AmberGold
        )
        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = captionDraft,
            onValueChange = {
                captionDraft = it
                onUpdateCaption(it)
            },
            label = { Text("Caption") },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("publish_caption_input"),
            minLines = 2,
            maxLines = 4
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Live Stepper Status
        AnimatedVisibility(visible = publishStage != PublishStage.IDLE || todayRecord.cloudinaryUrl != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(VelvetSurfaceElevated)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StepStatusRow(
                    label = "1. Cloudinary Unsigned Upload",
                    done = !todayRecord.cloudinaryUrl.isNullOrBlank(),
                    active = publishStage == PublishStage.UPLOADING_CLOUDINARY
                )
                StepStatusRow(
                    label = "2. Instagram Reel (Feed + Reels)",
                    done = !todayRecord.igReelMediaId.isNullOrBlank(),
                    active = publishStage in listOf(
                        PublishStage.CREATING_REEL,
                        PublishStage.POLLING_REEL,
                        PublishStage.PUBLISHING_REEL
                    )
                )
                StepStatusRow(
                    label = "3. Instagram Story (Same Video)",
                    done = !todayRecord.igStoryMediaId.isNullOrBlank(),
                    active = publishStage in listOf(
                        PublishStage.CREATING_STORY,
                        PublishStage.POLLING_STORY,
                        PublishStage.PUBLISHING_STORY
                    )
                )
            }
        }

        if (!publishError.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            ErrorBanner(
                message = publishError,
                onRetry = onPublishNow,
                retryLabel = "Retry Publish",
                testTag = "retry_publish_button"
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (todayRecord.igReelMediaId != null && todayRecord.igStoryMediaId != null) {
            Surface(
                color = EmeraldSoft,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = EmeraldSuccess)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Published Reel (${todayRecord.igReelMediaId}) & Story (${todayRecord.igStoryMediaId})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EmeraldSuccess
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onUploadForSchedule,
                    enabled = !isPublishing,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("upload_cloudinary_only_button"),
                    border = BorderStroke(1.dp, HairlineBorder)
                ) {
                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Upload URL")
                }

                Button(
                    onClick = onPublishNow,
                    enabled = !isPublishing,
                    modifier = Modifier
                        .weight(1.3f)
                        .height(48.dp)
                        .testTag("publish_now_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary)
                ) {
                    if (isPublishing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = TextPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(publishStage.label, maxLines = 1)
                    } else {
                        Icon(Icons.Rounded.Publish, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Publish Reel + Story")
                    }
                }
            }
        }
    }
}

@Composable
private fun StepStatusRow(label: String, done: Boolean, active: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        when {
            done -> Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Done",
                tint = EmeraldSuccess,
                modifier = Modifier.size(16.dp)
            )
            active -> CircularProgressIndicator(
                modifier = Modifier.size(15.dp),
                color = AmberGold,
                strokeWidth = 2.dp
            )
            else -> Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, TextMuted, CircleShape)
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = when {
                done -> EmeraldSuccess
                active -> AmberGold
                else -> TextSecondary
            }
        )
    }
}

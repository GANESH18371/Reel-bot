package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ai.GEMINI_FALLBACK_MODEL
import com.example.model.ConnectionTestResult
import com.example.model.UserSettings
import com.example.model.VoiceMode
import com.example.ui.components.CinematicCard
import com.example.ui.components.ModelAttemptLogsExpander
import com.example.ui.components.SectionHeader
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.EmeraldSoft
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VelvetSurfaceElevated

@Composable
fun SettingsScreen(
    settings: UserSettings,
    geminiTest: ConnectionTestResult,
    elevenLabsTest: ConnectionTestResult,
    cloudinaryTest: ConnectionTestResult,
    instagramTest: ConnectionTestResult,
    workerTest: ConnectionTestResult,
    onUpdateSettings: ((UserSettings) -> UserSettings) -> Unit,
    onSetVoiceMode: (VoiceMode) -> Unit,
    onTestGemini: () -> Unit,
    onRedetectGemini: () -> Unit,
    onTestElevenLabs: () -> Unit,
    onTestCloudinary: () -> Unit,
    onTestInstagram: () -> Unit,
    onTestWorker: () -> Unit,
    onResetTodayLock: () -> Unit
) {
    var checklistExpanded by remember { mutableStateOf(true) }

    val voiceReady = when (settings.voiceMode) {
        VoiceMode.ELEVEN_LABS -> settings.elevenLabsApiKey.isNotBlank() && settings.elevenLabsVoiceId.isNotBlank()
        VoiceMode.MIC_RECORD, VoiceMode.GEMINI_TTS -> true
    }
    val cloudinaryReady = settings.cloudinaryCloudName.isNotBlank() && settings.cloudinaryUploadPreset.isNotBlank()
    val instagramReady = settings.igUserId.isNotBlank() && settings.igAccessToken.isNotBlank()
    val workerReady = settings.cloudflareWorkerUrl.isNotBlank()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text(
                    text = "LOCAL KEYS & SETUP",
                    style = MaterialTheme.typography.labelSmall,
                    color = CrimsonPrimary
                )
                Text(
                    text = "Credentials stored on-device only",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
            }
        }

        // Step-by-step Setup Checklist Screen / Card
        item {
            CinematicCard(borderColor = AmberGold.copy(alpha = 0.42f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { checklistExpanded = !checklistExpanded }
                        .testTag("setup_checklist_toggle"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Checklist,
                            contentDescription = "Setup checklist",
                            tint = AmberGold,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "STEP-BY-STEP SETUP CHECKLIST",
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberGold
                            )
                            val doneCount = listOf(true, voiceReady, cloudinaryReady, instagramReady, workerReady).count { it }
                            Text(
                                text = "$doneCount of 5 steps configured",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                        }
                    }
                    Icon(
                        imageVector = if (checklistExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = "Toggle checklist",
                        tint = TextSecondary
                    )
                }

                AnimatedVisibility(visible = checklistExpanded) {
                    Column(
                        modifier = Modifier.padding(top = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ChecklistRow(
                            step = "1. Gemini AI Shayari & Coach",
                            detail = if (settings.geminiApiKey.isBlank()) "Ready via Firebase AI Logic (or enter custom key below)" else "Using your custom Gemini API key",
                            done = true
                        )
                        ChecklistRow(
                            step = "2. Voice Source (${settings.voiceMode.shortLabel})",
                            detail = if (voiceReady) "Voice engine ready" else "Enter ElevenLabs API Key + Voice ID below",
                            done = voiceReady
                        )
                        ChecklistRow(
                            step = "3. Cloudinary Unsigned Preset",
                            detail = "Create an Unsigned video upload preset in Cloudinary Settings -> Upload",
                            done = cloudinaryReady
                        )
                        ChecklistRow(
                            step = "4. Instagram Business Graph API",
                            detail = "Link IG Professional account to FB Page & generate token with instagram_content_publish + instagram_manage_insights",
                            done = instagramReady
                        )
                        ChecklistRow(
                            step = "5. Cloudflare Worker (Optional 24/7 Cron)",
                            detail = "Deploy worker.js from Schedule tab with KV binding REELBOT_KV for phone-closed publishing",
                            done = workerReady
                        )
                    }
                }
            }
        }

        // Voice Choice
        item {
            SectionHeader(title = "Default Voice Mode")
            Spacer(modifier = Modifier.height(6.dp))
            CinematicCard {
                VoiceMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSetVoiceMode(mode) }
                            .padding(vertical = 8.dp, horizontal = 4.dp)
                            .testTag("settings_voice_${mode.name.lowercase()}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = settings.voiceMode == mode,
                            onClick = { onSetVoiceMode(mode) }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(mode.label, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            val desc = when (mode) {
                                VoiceMode.ELEVEN_LABS -> "eleven_v3 (if supported) / multilingual_v2 • 0.9x speed • 1 request per block"
                                VoiceMode.MIC_RECORD -> "Record each 2-line Hinglish block directly with your microphone"
                                VoiceMode.GEMINI_TTS -> "Zero-setup AI voice fallback (slow emotional delivery)"
                            }
                            Text(desc, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                    }
                }
            }
        }

        // 1. Gemini API Key (optional override)
        item {
            ServiceKeysCard(
                title = "Gemini AI (Script & Viral Coach)",
                subtitle = "Auto-selects the best Flash model (refreshes every 24h or on failure). Leave blank for Firebase AI Logic.",
                testResult = geminiTest,
                onTest = onTestGemini,
                testTag = "test_gemini_button"
            ) {
                SecretTextField(
                    value = settings.geminiApiKey,
                    onValueChange = { v -> onUpdateSettings { it.copy(geminiApiKey = v) } },
                    label = "Gemini API Key (Optional Override)",
                    testTag = "input_gemini_key"
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(VelvetSurfaceElevated)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        val activeModelText = settings.activeGeminiModel.ifBlank {
                            if (settings.geminiApiKey.isBlank()) "$GEMINI_FALLBACK_MODEL (Firebase AI)" else "Auto-detect on first use"
                        }
                        Text(
                            text = "Active model: $activeModelText",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            modifier = Modifier.testTag("gemini_active_model_text")
                        )
                        Text(
                            text = "Automatic selection (24h cache)",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onRedetectGemini,
                        enabled = !geminiTest.isTesting,
                        border = BorderStroke(1.dp, AmberGold.copy(alpha = 0.5f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("redetect_gemini_model_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Re-detect Gemini model",
                            tint = AmberGold,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Re-detect",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberGold
                        )
                    }
                }
            }
        }

        // 2. ElevenLabs
        item {
            ServiceKeysCard(
                title = "ElevenLabs Cloned Voice",
                subtitle = "Uses eleven_v3 (with [sighs]/[softly] tags) if supported, else eleven_multilingual_v2 • stability 0.35 • 0.9x speed.",
                testResult = elevenLabsTest,
                onTest = onTestElevenLabs,
                testTag = "test_elevenlabs_button"
            ) {
                SecretTextField(
                    value = settings.elevenLabsApiKey,
                    onValueChange = { v -> onUpdateSettings { it.copy(elevenLabsApiKey = v) } },
                    label = "ElevenLabs API Key",
                    testTag = "input_elevenlabs_key"
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = settings.elevenLabsVoiceId,
                    onValueChange = { v -> onUpdateSettings { it.copy(elevenLabsVoiceId = v) } },
                    label = { Text("Cloned Voice ID") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_elevenlabs_voice_id")
                )
            }
        }

        // 3. Cloudinary
        item {
            ServiceKeysCard(
                title = "Cloudinary Video Hosting",
                subtitle = "Unsigned preset provides a public HTTPS MP4 URL for Instagram Graph API.",
                testResult = cloudinaryTest,
                onTest = onTestCloudinary,
                testTag = "test_cloudinary_button"
            ) {
                OutlinedTextField(
                    value = settings.cloudinaryCloudName,
                    onValueChange = { v -> onUpdateSettings { it.copy(cloudinaryCloudName = v) } },
                    label = { Text("Cloudinary Cloud Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_cloudinary_cloud")
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = settings.cloudinaryUploadPreset,
                    onValueChange = { v -> onUpdateSettings { it.copy(cloudinaryUploadPreset = v) } },
                    label = { Text("Unsigned Upload Preset") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_cloudinary_preset")
                )
            }
        }

        // 4. Instagram Graph API
        item {
            ServiceKeysCard(
                title = "Instagram Graph API (Reels, Stories & Insights)",
                subtitle = "Requires Business/Creator IG Account ID & Graph Access Token.",
                testResult = instagramTest,
                onTest = onTestInstagram,
                testTag = "test_instagram_button"
            ) {
                OutlinedTextField(
                    value = settings.igUserId,
                    onValueChange = { v -> onUpdateSettings { it.copy(igUserId = v) } },
                    label = { Text("Instagram User ID") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_ig_user_id")
                )
                Spacer(modifier = Modifier.height(10.dp))
                SecretTextField(
                    value = settings.igAccessToken,
                    onValueChange = { v -> onUpdateSettings { it.copy(igAccessToken = v) } },
                    label = "IG Graph Access Token",
                    testTag = "input_ig_token"
                )
            }
        }

        // 5. Cloudflare Worker
        item {
            ServiceKeysCard(
                title = "Cloudflare Worker Scheduler",
                subtitle = "Publishes scheduled Reel & Story remotely even when phone is closed.",
                testResult = workerTest,
                onTest = onTestWorker,
                testTag = "test_worker_button"
            ) {
                OutlinedTextField(
                    value = settings.cloudflareWorkerUrl,
                    onValueChange = { v -> onUpdateSettings { it.copy(cloudflareWorkerUrl = v) } },
                    label = { Text("Worker Base URL (https://...workers.dev)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("input_worker_url")
                )
                Spacer(modifier = Modifier.height(10.dp))
                SecretTextField(
                    value = settings.cloudflareWorkerSecret,
                    onValueChange = { v -> onUpdateSettings { it.copy(cloudflareWorkerSecret = v) } },
                    label = "Worker Bearer Secret (Optional)",
                    testTag = "input_worker_secret"
                )
            }
        }

        // Daily Rule Lock Controls
        item {
            CinematicCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Enforce 1 Reel / Day (IST)", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            "Locks Create after today's reel until midnight IST.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    Switch(
                        checked = settings.strictDailyLock,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(strictDailyLock = checked) } },
                        modifier = Modifier.testTag("strict_daily_lock_switch")
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onResetTodayLock,
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reset_daily_lock_button")
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reset Today's Slot (Test Mode)")
                }
            }
        }
    }
}

@Composable
private fun ChecklistRow(step: String, detail: String, done: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(VelvetSurfaceElevated)
            .padding(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = if (done) "Completed" else "Pending",
            tint = if (done) EmeraldSuccess else TextMuted,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(step, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Spacer(modifier = Modifier.height(2.dp))
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
    }
}

@Composable
private fun ServiceKeysCard(
    title: String,
    subtitle: String,
    testResult: ConnectionTestResult,
    onTest: () -> Unit,
    testTag: String,
    fields: @Composable () -> Unit
) {
    CinematicCard {
        Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        Spacer(modifier = Modifier.height(4.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        Spacer(modifier = Modifier.height(12.dp))

        fields()

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onTest,
                enabled = !testResult.isTesting,
                colors = ButtonDefaults.buttonColors(containerColor = VelvetSurfaceElevated),
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier.testTag(testTag)
            ) {
                if (testResult.isTesting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = AmberGold,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Testing...", color = TextPrimary)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.WifiTethering,
                        contentDescription = null,
                        tint = AmberGold,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Test Connection", color = TextPrimary)
                }
            }

            if (testResult.latencyMs > 0 && testResult.success != null) {
                Text(
                    text = "${testResult.latencyMs}ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
        }

        if (testResult.message.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            val color = if (testResult.success == true) EmeraldSuccess else ErrorCrimson
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(color.copy(alpha = 0.12f))
                    .border(1.dp, color.copy(alpha = 0.38f), RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = testResult.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = color,
                    modifier = Modifier.weight(1f)
                )
                if (testResult.success == false) {
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        onClick = onTest,
                        enabled = !testResult.isTesting,
                        modifier = Modifier.testTag("${testTag}_retry")
                    ) {
                        Text("Retry", color = color)
                    }
                }
            }
        }
        if (testResult.attemptLogs.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            ModelAttemptLogsExpander(
                attemptLogs = testResult.attemptLogs,
                defaultExpanded = false,
                testTagPrefix = "${testTag}_attempts"
            )
        }
    }
}

@Composable
private fun SecretTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    testTag: String
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (visible) "Hide secret" else "Show secret",
                    tint = TextSecondary
                )
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    )
}

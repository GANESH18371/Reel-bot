package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ScreenLockPortrait
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.model.DailyReelRecord
import com.example.model.ScheduledJobState
import com.example.model.UserSettings
import com.example.ui.components.CinematicCard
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
import com.example.util.IstClockUtils

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScheduleScreen(
    settings: UserSettings,
    todayRecord: DailyReelRecord?,
    scheduledJob: ScheduledJobState,
    countdownToSchedule: String,
    isRegisteringWorker: Boolean,
    workerJsCode: String,
    wranglerTomlCode: String,
    onSelectScheduleTime: (String) -> Unit,
    onToggleWakeLockArmed: (Boolean) -> Unit,
    onRegisterCloudflareJob: () -> Unit,
    onCopiedToast: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var showToml by remember { mutableStateOf(false) }

    val istPresets = listOf("19:00", "20:00", "20:30", "21:00", "21:30", "22:00")

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // IST Time Picker Card
        item {
            CinematicCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "PRIME IST SLOT",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberGold
                        )
                        Text(
                            text = IstClockUtils.formatHhMmTo12Hour(settings.scheduleTimeIst),
                            style = MaterialTheme.typography.displayMedium,
                            color = TextPrimary
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "COUNTDOWN",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        Text(
                            text = countdownToSchedule,
                            style = MaterialTheme.typography.titleLarge,
                            color = CrimsonPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Pick Daily Publish Time (IST)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    istPresets.forEach { slot ->
                        FilterChip(
                            selected = settings.scheduleTimeIst == slot,
                            onClick = { onSelectScheduleTime(slot) },
                            label = {
                                Text(
                                    text = IstClockUtils.formatHhMmTo12Hour(slot).replace(" IST", ""),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AmberGold.copy(alpha = 0.22f),
                                selectedLabelColor = AmberGold
                            ),
                            modifier = Modifier.testTag("schedule_slot_${slot.replace(":", "")}")
                        )
                    }
                }
            }
        }

        // Foreground Screen Wake Lock Auto-Publisher
        item {
            CinematicCard(
                borderColor = if (scheduledJob.wakeLockArmed) EmeraldSuccess.copy(alpha = 0.5f) else HairlineBorder
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ScreenLockPortrait,
                            contentDescription = "Screen Wake Lock",
                            tint = if (scheduledJob.wakeLockArmed) EmeraldSuccess else AmberGold,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Screen Wake Lock Auto-Publish",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary
                            )
                            Text(
                                text = "Keeps screen & CPU awake while ReelBot is open and publishes automatically at ${IstClockUtils.formatHhMmTo12Hour(settings.scheduleTimeIst)}.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = scheduledJob.wakeLockArmed,
                        onCheckedChange = onToggleWakeLockArmed,
                        colors = SwitchDefaults.colors(checkedThumbColor = EmeraldSuccess),
                        modifier = Modifier.testTag("wake_lock_switch")
                    )
                }

                if (scheduledJob.wakeLockArmed) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(EmeraldSoft)
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = EmeraldSuccess,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (todayRecord?.renderedMp4Path != null) {
                                "Armed! Publishing Reel & Story in $countdownToSchedule"
                            } else {
                                "Armed — render today's MP4 in Studio before timer hits 00:00:00"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldSuccess
                        )
                    }
                }
            }
        }

        // Cloudflare Worker Remote Cron Registration (Phone can be closed!)
        item {
            CinematicCard(borderColor = CrimsonPrimary.copy(alpha = 0.4f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (scheduledJob.registeredWithWorker) Icons.Rounded.CloudDone else Icons.Rounded.CloudQueue,
                        contentDescription = "Cloudflare Worker",
                        tint = if (scheduledJob.registeredWithWorker) EmeraldSuccess else CrimsonPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "CLOUDFLARE WORKER (PHONE CLOSED MODE)",
                            style = MaterialTheme.typography.labelSmall,
                            color = CrimsonPrimary
                        )
                        Text(
                            text = "Cron Trigger + KV Remote Publisher",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Register the already-uploaded Cloudinary MP4 with your Cloudflare Worker so your Reel & Story publish at ${IstClockUtils.formatHhMmTo12Hour(settings.scheduleTimeIst)} even when your phone is locked or offline.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(VelvetSurfaceElevated)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "VIDEO URL STATUS",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        Text(
                            text = todayRecord?.cloudinaryUrl ?: "Not uploaded yet (auto-uploads on register if MP4 is rendered)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (todayRecord?.cloudinaryUrl != null) EmeraldSuccess else TextSecondary,
                            maxLines = 2
                        )
                    }
                }

                if (scheduledJob.workerStatusMessage.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (scheduledJob.registeredWithWorker) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = scheduledJob.workerStatusMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (scheduledJob.registeredWithWorker) EmeraldSuccess else CrimsonPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Button(
                    onClick = onRegisterCloudflareJob,
                    enabled = !isRegisteringWorker,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("register_worker_job_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary)
                ) {
                    if (isRegisteringWorker) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = TextPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Registering with Cloudflare Worker...")
                    } else {
                        Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Register Job with Worker")
                    }
                }
            }
        }

        // Ready-to-Deploy Worker Code Generator
        item {
            CinematicCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "READY-TO-DEPLOY WORKER CODE",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberGold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !showToml,
                            onClick = { showToml = false },
                            label = { Text("worker.js", style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = showToml,
                            onClick = { showToml = true },
                            label = { Text("wrangler.toml", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                val displayedCode = if (showToml) wranglerTomlCode else workerJsCode
                Text(
                    text = displayedCode,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ObsidianBg)
                        .border(1.dp, HairlineBorder, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                )

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(displayedCode))
                        onCopiedToast(if (showToml) "Copied wrangler.toml!" else "Copied worker.js!")
                    },
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("copy_worker_code_button")
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (showToml) "Copy wrangler.toml" else "Copy worker.js")
                }
            }
        }
    }
}

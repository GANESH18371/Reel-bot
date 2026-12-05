package com.example

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.MovieCreation
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.configureAppCheck
import com.example.ui.screens.InsightsScreen
import com.example.ui.screens.ScheduleScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.screens.TodayScreen
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ReelBotTheme
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.VelvetSurface
import com.example.viewmodel.ReelBotViewModel

private enum class ReelBotTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    TODAY("today", "Today", Icons.Rounded.Today, Icons.Outlined.Today),
    STUDIO("studio", "Studio", Icons.Rounded.MovieCreation, Icons.Outlined.MovieCreation),
    SCHEDULE("schedule", "Schedule", Icons.Rounded.Schedule, Icons.Outlined.Schedule),
    INSIGHTS("insights", "Insights", Icons.Rounded.AutoGraph, Icons.Outlined.AutoGraph),
    SETTINGS("settings", "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before setContent / ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            ReelBotTheme {
                ReelBotApp(activity = this)
            }
        }
    }
}

@Composable
private fun ReelBotApp(
    activity: ComponentActivity,
    viewModel: ReelBotViewModel = viewModel()
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val scheduledJob by viewModel.scheduledJob.collectAsStateWithLifecycle()
    val todayIstDate by viewModel.todayIstDate.collectAsStateWithLifecycle()
    val istClockDisplay by viewModel.istClockDisplay.collectAsStateWithLifecycle()
    val countdownToTomorrow by viewModel.countdownToTomorrow.collectAsStateWithLifecycle()
    val countdownToSchedule by viewModel.countdownToSchedule.collectAsStateWithLifecycle()
    val todayRecord by viewModel.todayRecord.collectAsStateWithLifecycle()
    val nextMood by viewModel.nextSuggestedMood.collectAsStateWithLifecycle()

    val isGeneratingScript by viewModel.isGeneratingScript.collectAsStateWithLifecycle()
    val scriptError by viewModel.scriptError.collectAsStateWithLifecycle()
    val scriptAttemptLogs by viewModel.scriptAttemptLogs.collectAsStateWithLifecycle()
    val isCoaching by viewModel.isCoaching.collectAsStateWithLifecycle()
    val coachError by viewModel.coachError.collectAsStateWithLifecycle()
    val coachAttemptLogs by viewModel.coachAttemptLogs.collectAsStateWithLifecycle()

    val isSynthesizingVoice by viewModel.isSynthesizingVoice.collectAsStateWithLifecycle()
    val voiceProgressLabel by viewModel.voiceProgressLabel.collectAsStateWithLifecycle()
    val recordingSegmentIndex by viewModel.recordingSegmentIndex.collectAsStateWithLifecycle()
    val playingSegmentIndex by viewModel.playingSegmentIndex.collectAsStateWithLifecycle()
    val micAmplitude by viewModel.micAmplitude.collectAsStateWithLifecycle()
    val isRenderingVideo by viewModel.isRenderingVideo.collectAsStateWithLifecycle()
    val renderProgress by viewModel.renderProgress.collectAsStateWithLifecycle()
    val renderStatusText by viewModel.renderStatusText.collectAsStateWithLifecycle()
    val studioError by viewModel.studioError.collectAsStateWithLifecycle()

    val publishStage by viewModel.publishStage.collectAsStateWithLifecycle()
    val publishError by viewModel.publishError.collectAsStateWithLifecycle()

    val isRegisteringWorker by viewModel.isRegisteringWorker.collectAsStateWithLifecycle()
    val isLoadingInsights by viewModel.isLoadingInsights.collectAsStateWithLifecycle()
    val insightsError by viewModel.insightsError.collectAsStateWithLifecycle()
    val insights by viewModel.insights.collectAsStateWithLifecycle()
    val moodStats by viewModel.moodStats.collectAsStateWithLifecycle()

    val geminiTest by viewModel.geminiTest.collectAsStateWithLifecycle()
    val elevenLabsTest by viewModel.elevenLabsTest.collectAsStateWithLifecycle()
    val cloudinaryTest by viewModel.cloudinaryTest.collectAsStateWithLifecycle()
    val instagramTest by viewModel.instagramTest.collectAsStateWithLifecycle()
    val workerTest by viewModel.workerTest.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.toastMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    // Screen Wake Lock management while armed on Schedule tab or while recording/rendering a Reel
    val keepAwake = scheduledJob.wakeLockArmed ||
        recordingSegmentIndex != null ||
        isRenderingVideo ||
        isSynthesizingVoice
    DisposableEffect(keepAwake, scheduledJob.wakeLockArmed) {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        var wakeLock: PowerManager.WakeLock? = null
        if (keepAwake) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (scheduledJob.wakeLockArmed) {
                wakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "ReelBot::ScheduleAutoPublish"
                ).apply {
                    acquire(12 * 60 * 60 * 1000L)
                }
            }
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (wakeLock?.isHeld == true) {
                wakeLock.release()
            }
        }
    }

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets.statusBars,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val currentDestination = navBackStackEntry?.destination
            NavigationBar(
                containerColor = VelvetSurface,
                windowInsets = WindowInsets.navigationBars
            ) {
                ReelBotTab.entries.forEach { tab ->
                    val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = { navigateToTab(tab.route) },
                        icon = {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tab.label
                            )
                        },
                        label = {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = CrimsonPrimary,
                            selectedTextColor = TextPrimary,
                            indicatorColor = CrimsonPrimary.copy(alpha = 0.16f),
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted
                        ),
                        modifier = Modifier.testTag("tab_${tab.route}")
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBg)
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            NavHost(
                navController = navController,
                startDestination = ReelBotTab.TODAY.route,
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxSize()
            ) {
                composable(ReelBotTab.TODAY.route) {
                    TodayScreen(
                        todayIstDate = todayIstDate,
                        istClockDisplay = istClockDisplay,
                        countdownToTomorrow = countdownToTomorrow,
                        nextMood = nextMood,
                        todayRecord = todayRecord,
                        history = history,
                        strictDailyLock = settings.strictDailyLock,
                        isGeneratingScript = isGeneratingScript,
                        scriptError = scriptError,
                        scriptAttemptLogs = scriptAttemptLogs,
                        isCoaching = isCoaching,
                        coachError = coachError,
                        coachAttemptLogs = coachAttemptLogs,
                        onCreateTodaysReel = { viewModel.generateTodaysReelScript() },
                        onOpenStudio = { navigateToTab(ReelBotTab.STUDIO.route) },
                        onRunViralCoach = { viewModel.runViralCoach() },
                        onApplyAlternativeHook = { viewModel.applyAlternativeHook(it) }
                    )
                }

                composable(ReelBotTab.STUDIO.route) {
                    StudioScreen(
                        todayRecord = todayRecord,
                        settings = settings,
                        isSynthesizingVoice = isSynthesizingVoice,
                        voiceProgressLabel = voiceProgressLabel,
                        recordingSegmentIndex = recordingSegmentIndex,
                        playingSegmentIndex = playingSegmentIndex,
                        micAmplitude = micAmplitude,
                        isRenderingVideo = isRenderingVideo,
                        renderProgress = renderProgress,
                        renderStatusText = renderStatusText,
                        studioError = studioError,
                        publishStage = publishStage,
                        publishError = publishError,
                        onVoiceModeSelected = { viewModel.setVoiceMode(it) },
                        onGenerateVoicesAndRender = { viewModel.generateVoicesAndRenderMp4() },
                        onRenderFromExistingVoices = { viewModel.renderMp4FromExistingVoices() },
                        onToggleMicRecord = { viewModel.toggleMicRecordingForLine(it) },
                        onPlayOrStopSegment = { viewModel.playOrStopSegmentPreview(it) },
                        onSaveToGallery = { viewModel.saveMp4ToDeviceGallery() },
                        onShareMp4 = {
                            viewModel.createShareMp4Intent()?.let { shareIntent ->
                                context.startActivity(Intent.createChooser(shareIntent, "Share Reel MP4"))
                            }
                        },
                        onPublishNow = { viewModel.publishTodayReelAndStory() },
                        onUploadForSchedule = { viewModel.uploadOnlyForSchedule() },
                        onUpdateCaption = { viewModel.updateCaptionText(it) },
                        onGoToToday = { navigateToTab(ReelBotTab.TODAY.route) }
                    )
                }

                composable(ReelBotTab.SCHEDULE.route) {
                    ScheduleScreen(
                        settings = settings,
                        todayRecord = todayRecord,
                        scheduledJob = scheduledJob,
                        countdownToSchedule = countdownToSchedule,
                        isRegisteringWorker = isRegisteringWorker,
                        workerJsCode = viewModel.getWorkerJsCode(),
                        wranglerTomlCode = viewModel.getWranglerTomlCode(),
                        onSelectScheduleTime = { viewModel.updateScheduleTimeIst(it) },
                        onToggleWakeLockArmed = { viewModel.toggleWakeLockArmed(it) },
                        onRegisterCloudflareJob = { viewModel.registerCloudflareJob() },
                        onCopiedToast = { viewModel.emitToast(it) }
                    )
                }

                composable(ReelBotTab.INSIGHTS.route) {
                    InsightsScreen(
                        settings = settings,
                        insights = insights,
                        moodStats = moodStats,
                        isLoading = isLoadingInsights,
                        error = insightsError,
                        onRefresh = { viewModel.loadInstagramInsights() },
                        onGoToSettings = { navigateToTab(ReelBotTab.SETTINGS.route) }
                    )
                }

                composable(ReelBotTab.SETTINGS.route) {
                    SettingsScreen(
                        settings = settings,
                        geminiTest = geminiTest,
                        elevenLabsTest = elevenLabsTest,
                        cloudinaryTest = cloudinaryTest,
                        instagramTest = instagramTest,
                        workerTest = workerTest,
                        onUpdateSettings = { viewModel.updateSettings(it) },
                        onSetVoiceMode = { viewModel.setVoiceMode(it) },
                        onTestGemini = { viewModel.testGeminiConnection() },
                        onRedetectGemini = { viewModel.redetectGeminiModel() },
                        onTestElevenLabs = { viewModel.testElevenLabsConnection() },
                        onTestCloudinary = { viewModel.testCloudinaryConnection() },
                        onTestInstagram = { viewModel.testInstagramConnection() },
                        onTestWorker = { viewModel.testWorkerConnection() },
                        onResetTodayLock = { viewModel.resetTodayLockForTesting() }
                    )
                }
            }
        }
    }
}

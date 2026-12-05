package com.example.viewmodel

import android.app.Application
import android.content.ContentValues
import android.content.Intent
import android.media.MediaPlayer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiMultiAttemptException
import com.example.ai.GeminiShayariService
import com.example.ai.ResolvedModelSelection
import com.example.data.ReelBotStorage
import com.example.media.ReelVideoRenderer
import com.example.media.VoiceService
import com.example.model.ConnectionTestResult
import com.example.model.DailyReelRecord
import com.example.model.IgReelInsight
import com.example.model.ModelAttemptLog
import com.example.model.MoodPerformanceStat
import com.example.model.PublishStage
import com.example.model.ScheduledJobState
import com.example.model.ShayariMood
import com.example.model.UserSettings
import com.example.model.VoiceMode
import com.example.model.VoiceSegment
import com.example.network.CloudflareWorkerService
import com.example.network.PublishAndInsightsService
import com.example.util.IstClockUtils
import com.example.util.NetworkUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "ReelBotViewModel"

class ReelBotViewModel(application: Application) : AndroidViewModel(application) {

    private val storage = ReelBotStorage(application)
    private val geminiService = GeminiShayariService(
        isOnlineCheck = { NetworkUtils.isOnline(application) }
    )
    private val voiceService = VoiceService(application)
    private val videoRenderer = ReelVideoRenderer(application, voiceService)
    private val publishService = PublishAndInsightsService()
    private val workerService = CloudflareWorkerService()

    val settings: StateFlow<UserSettings> = storage.settings
    val history: StateFlow<List<DailyReelRecord>> = storage.history
    val scheduledJob: StateFlow<ScheduledJobState> = storage.scheduledJob
    val micAmplitude: StateFlow<Float> = voiceService.micAmplitude

    private val _todayIstDate = MutableStateFlow(IstClockUtils.todayIstDateString())
    val todayIstDate: StateFlow<String> = _todayIstDate.asStateFlow()

    private val _istClockDisplay = MutableStateFlow(IstClockUtils.currentIstDisplayTime())
    val istClockDisplay: StateFlow<String> = _istClockDisplay.asStateFlow()

    private val _countdownToTomorrow = MutableStateFlow(
        IstClockUtils.formatCountdown(IstClockUtils.millisUntilTomorrowIst())
    )
    val countdownToTomorrow: StateFlow<String> = _countdownToTomorrow.asStateFlow()

    private val _countdownToSchedule = MutableStateFlow("")
    val countdownToSchedule: StateFlow<String> = _countdownToSchedule.asStateFlow()

    val todayRecord: StateFlow<DailyReelRecord?> = combine(history, todayIstDate) { list, date ->
        list.firstOrNull { it.istDate == date }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val nextSuggestedMood: StateFlow<ShayariMood> = combine(history, todayIstDate) { _, date ->
        storage.nextMoodForToday(date)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ShayariMood.LOVE_BETRAYAL)

    // Script + Coach states
    private val _isGeneratingScript = MutableStateFlow(false)
    val isGeneratingScript: StateFlow<Boolean> = _isGeneratingScript.asStateFlow()

    private val _scriptError = MutableStateFlow<String?>(null)
    val scriptError: StateFlow<String?> = _scriptError.asStateFlow()

    private val _scriptAttemptLogs = MutableStateFlow<List<ModelAttemptLog>>(emptyList())
    val scriptAttemptLogs: StateFlow<List<ModelAttemptLog>> = _scriptAttemptLogs.asStateFlow()

    private val _isCoaching = MutableStateFlow(false)
    val isCoaching: StateFlow<Boolean> = _isCoaching.asStateFlow()

    private val _coachError = MutableStateFlow<String?>(null)
    val coachError: StateFlow<String?> = _coachError.asStateFlow()

    private val _coachAttemptLogs = MutableStateFlow<List<ModelAttemptLog>>(emptyList())
    val coachAttemptLogs: StateFlow<List<ModelAttemptLog>> = _coachAttemptLogs.asStateFlow()

    // Studio Voice + Render states
    private val _isSynthesizingVoice = MutableStateFlow(false)
    val isSynthesizingVoice: StateFlow<Boolean> = _isSynthesizingVoice.asStateFlow()

    private val _voiceProgressLabel = MutableStateFlow("")
    val voiceProgressLabel: StateFlow<String> = _voiceProgressLabel.asStateFlow()

    private val _recordingSegmentIndex = MutableStateFlow<Int?>(null)
    val recordingSegmentIndex: StateFlow<Int?> = _recordingSegmentIndex.asStateFlow()
    private var recordingJob: Job? = null

    private val _playingSegmentIndex = MutableStateFlow<Int?>(null)
    val playingSegmentIndex: StateFlow<Int?> = _playingSegmentIndex.asStateFlow()
    private var segmentPlayer: MediaPlayer? = null

    private val _isRenderingVideo = MutableStateFlow(false)
    val isRenderingVideo: StateFlow<Boolean> = _isRenderingVideo.asStateFlow()

    private val _renderProgress = MutableStateFlow(0f)
    val renderProgress: StateFlow<Float> = _renderProgress.asStateFlow()

    private val _renderStatusText = MutableStateFlow("")
    val renderStatusText: StateFlow<String> = _renderStatusText.asStateFlow()

    private val _studioError = MutableStateFlow<String?>(null)
    val studioError: StateFlow<String?> = _studioError.asStateFlow()

    // Publishing state
    private val _publishStage = MutableStateFlow(PublishStage.IDLE)
    val publishStage: StateFlow<PublishStage> = _publishStage.asStateFlow()

    private val _publishError = MutableStateFlow<String?>(null)
    val publishError: StateFlow<String?> = _publishError.asStateFlow()

    // Schedule & Worker
    private val _isRegisteringWorker = MutableStateFlow(false)
    val isRegisteringWorker: StateFlow<Boolean> = _isRegisteringWorker.asStateFlow()

    // Insights
    private val _isLoadingInsights = MutableStateFlow(false)
    val isLoadingInsights: StateFlow<Boolean> = _isLoadingInsights.asStateFlow()

    private val _insightsError = MutableStateFlow<String?>(null)
    val insightsError: StateFlow<String?> = _insightsError.asStateFlow()

    private val _insights = MutableStateFlow<List<IgReelInsight>>(emptyList())
    val insights: StateFlow<List<IgReelInsight>> = _insights.asStateFlow()

    private val _moodStats = MutableStateFlow<List<MoodPerformanceStat>>(emptyList())
    val moodStats: StateFlow<List<MoodPerformanceStat>> = _moodStats.asStateFlow()

    // Settings Test Results
    private val _geminiTest = MutableStateFlow(ConnectionTestResult())
    val geminiTest: StateFlow<ConnectionTestResult> = _geminiTest.asStateFlow()

    private val _elevenLabsTest = MutableStateFlow(ConnectionTestResult())
    val elevenLabsTest: StateFlow<ConnectionTestResult> = _elevenLabsTest.asStateFlow()

    private val _cloudinaryTest = MutableStateFlow(ConnectionTestResult())
    val cloudinaryTest: StateFlow<ConnectionTestResult> = _cloudinaryTest.asStateFlow()

    private val _instagramTest = MutableStateFlow(ConnectionTestResult())
    val instagramTest: StateFlow<ConnectionTestResult> = _instagramTest.asStateFlow()

    private val _workerTest = MutableStateFlow(ConnectionTestResult())
    val workerTest: StateFlow<ConnectionTestResult> = _workerTest.asStateFlow()

    private val _toastMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastMessages: SharedFlow<String> = _toastMessages.asSharedFlow()

    init {
        startIstClockAndSchedulerLoop()
    }

    private fun startIstClockAndSchedulerLoop() {
        viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                val istDate = IstClockUtils.todayIstDateString(now)
                if (_todayIstDate.value != istDate) {
                    _todayIstDate.value = istDate
                }
                _istClockDisplay.value = IstClockUtils.currentIstDisplayTime(now)
                _countdownToTomorrow.value = IstClockUtils.formatCountdown(
                    IstClockUtils.millisUntilTomorrowIst(now)
                )

                val schedTime = settings.value.scheduleTimeIst
                val (_, remainingMs) = IstClockUtils.nextScheduledOccurrenceIst(schedTime, now)
                _countdownToSchedule.value = IstClockUtils.formatCountdown(remainingMs)

                // If Wake Lock Armed mode is active and scheduled time arrives (< 2000ms), auto-publish!
                val job = scheduledJob.value
                val rec = todayRecord.value
                if (job.wakeLockArmed &&
                    !job.autoPublishedToday &&
                    remainingMs <= 1_500L &&
                    rec?.renderedMp4Path != null &&
                    rec.igReelMediaId == null &&
                    _publishStage.value == PublishStage.IDLE
                ) {
                    storage.updateScheduledJob { it.copy(autoPublishedToday = true, wakeLockArmed = false) }
                    emitToast("Scheduled IST time reached! Auto-publishing Reel & Story...")
                    publishTodayReelAndStory()
                }

                delay(1_000L)
            }
        }
    }

    fun emitToast(msg: String) {
        _toastMessages.tryEmit(msg)
    }

    fun generateTodaysReelScript(onCreated: () -> Unit = {}) {
        val date = _todayIstDate.value
        val existing = storage.getRecordForDate(date)
        if (existing != null && settings.value.strictDailyLock) {
            emitToast("Daily rule: Today's Reel is already created. Next unlock at midnight IST.")
            return
        }

        viewModelScope.launch {
            _isGeneratingScript.value = true
            _scriptError.value = null
            _scriptAttemptLogs.value = emptyList()
            try {
                val mood = storage.nextMoodForToday(date)
                val script = geminiService.generateDailyScript(
                    istDate = date,
                    mood = mood,
                    previousHistory = storage.history.value.filter { it.istDate != date },
                    settings = settings.value,
                    onModelResolved = ::persistResolvedGeminiModel
                )
                val segments = voiceService.buildInitialSegments(script)
                val record = DailyReelRecord(
                    istDate = date,
                    script = script,
                    voiceSegments = segments
                )
                storage.upsertDailyRecord(record)
                emitToast("Today's ${mood.title} shayari ready!")
                onCreated()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Script generation failed", e)
                _scriptError.value = e.localizedMessage ?: "Failed to generate script."
                if (e is GeminiMultiAttemptException) {
                    _scriptAttemptLogs.value = e.attemptLogs
                }
            } finally {
                _isGeneratingScript.value = false
            }
        }
    }

    fun runViralCoach() {
        val rec = todayRecord.value ?: return
        viewModelScope.launch {
            _isCoaching.value = true
            _coachError.value = null
            _coachAttemptLogs.value = emptyList()
            try {
                val review = geminiService.evaluateViralCoach(
                    script = rec.script,
                    settings = settings.value,
                    onModelResolved = ::persistResolvedGeminiModel
                )
                storage.upsertDailyRecord(rec.copy(coachReview = review))
                emitToast("Viral Coach scored your hook ${review.score}/10")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Viral coach failed", e)
                _coachError.value = e.localizedMessage ?: "Viral Coach failed."
                if (e is GeminiMultiAttemptException) {
                    _coachAttemptLogs.value = e.attemptLogs
                }
            } finally {
                _isCoaching.value = false
            }
        }
    }

    fun applyAlternativeHook(newHook: String) {
        val rec = todayRecord.value ?: return
        val updatedLines = rec.script.lines.toMutableList()
        if (updatedLines.isNotEmpty()) {
            updatedLines[0] = newHook
        } else {
            updatedLines.add(newHook)
        }
        val updatedScript = rec.script.copy(hook = newHook, lines = updatedLines)
        val updatedSegments = rec.voiceSegments.map { seg ->
            if (seg.index == 0) seg.copy(text = newHook, wavFilePath = null, durationMs = 0L) else seg
        }
        storage.upsertDailyRecord(
            rec.copy(
                script = updatedScript,
                voiceSegments = updatedSegments,
                renderedMp4Path = null
            )
        )
        emitToast("Block 1 hook updated! Re-generate voice & render when ready.")
    }

    fun updateCaptionText(newCaption: String) {
        val rec = todayRecord.value ?: return
        storage.upsertDailyRecord(rec.copy(script = rec.script.copy(caption = newCaption)))
    }

    fun generateVoicesAndRenderMp4() {
        val rec = todayRecord.value ?: return
        val currentSettings = settings.value
        val baseSegments = rec.voiceSegments.ifEmpty { voiceService.buildInitialSegments(rec.script) }

        viewModelScope.launch {
            _studioError.value = null
            _isSynthesizingVoice.value = true
            _renderProgress.value = 0f
            try {
                val voicedSegments = voiceService.generateAllVoiceSegments(
                    segments = baseSegments,
                    settings = currentSettings
                ) { done, total ->
                    _voiceProgressLabel.value = "${currentSettings.voiceMode.shortLabel}: line $done of $total"
                }
                val afterVoice = rec.copy(voiceSegments = voicedSegments)
                storage.upsertDailyRecord(afterVoice)
                _isSynthesizingVoice.value = false

                _isRenderingVideo.value = true
                val (mp4File, durationMs) = videoRenderer.renderReelMp4(
                    script = afterVoice.script,
                    segments = voicedSegments
                ) { frac, status ->
                    _renderProgress.value = frac
                    _renderStatusText.value = status
                }

                storage.upsertDailyRecord(
                    afterVoice.copy(
                        renderedMp4Path = mp4File.absolutePath,
                        renderedDurationMs = durationMs
                    )
                )
                emitToast("720x1280 MP4 rendered (${durationMs / 1000}s)!")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voice/Video pipeline failed", e)
                _studioError.value = e.localizedMessage ?: "Failed to build Reel."
            } finally {
                _isSynthesizingVoice.value = false
                _isRenderingVideo.value = false
                _voiceProgressLabel.value = ""
            }
        }
    }

    fun renderMp4FromExistingVoices() {
        val rec = todayRecord.value ?: return
        if (rec.voiceSegments.any { it.wavFilePath.isNullOrBlank() || !File(it.wavFilePath).exists() }) {
            generateVoicesAndRenderMp4()
            return
        }
        viewModelScope.launch {
            _studioError.value = null
            _isRenderingVideo.value = true
            _renderProgress.value = 0f
            try {
                val (mp4File, durationMs) = videoRenderer.renderReelMp4(
                    script = rec.script,
                    segments = rec.voiceSegments
                ) { frac, status ->
                    _renderProgress.value = frac
                    _renderStatusText.value = status
                }
                storage.upsertDailyRecord(
                    rec.copy(
                        renderedMp4Path = mp4File.absolutePath,
                        renderedDurationMs = durationMs
                    )
                )
                emitToast("720x1280 MP4 rendered (${durationMs / 1000}s)!")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Render failed", e)
                _studioError.value = e.localizedMessage ?: "MP4 render failed."
            } finally {
                _isRenderingVideo.value = false
            }
        }
    }

    fun toggleMicRecordingForLine(segmentIndex: Int) {
        if (_recordingSegmentIndex.value == segmentIndex) {
            voiceService.stopMicRecording()
            return
        }
        if (_recordingSegmentIndex.value != null) {
            voiceService.stopMicRecording()
        }
        val rec = todayRecord.value ?: return
        _studioError.value = null
        _recordingSegmentIndex.value = segmentIndex
        recordingJob = viewModelScope.launch {
            try {
                val wavFile = voiceService.startMicRecording(segmentIndex)
                val dur = voiceService.getWavDurationMs(wavFile).coerceAtLeast(500L)
                val latest = todayRecord.value ?: rec
                val updatedSegs = latest.voiceSegments.map { s ->
                    if (s.index == segmentIndex) s.copy(wavFilePath = wavFile.absolutePath, durationMs = dur) else s
                }
                storage.upsertDailyRecord(latest.copy(voiceSegments = updatedSegs))
                emitToast("Saved voice for ${if (segmentIndex == 0) "Hook" else "Line $segmentIndex"} (${String.format("%.1f", dur / 1000f)}s)")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Mic recording failed", e)
                _studioError.value = e.localizedMessage ?: "Microphone recording failed."
            } finally {
                _recordingSegmentIndex.value = null
            }
        }
    }

    fun playOrStopSegmentPreview(segment: VoiceSegment) {
        val path = segment.wavFilePath ?: return
        if (_playingSegmentIndex.value == segment.index) {
            stopSegmentPlayer()
            return
        }
        stopSegmentPlayer()
        try {
            val mp = MediaPlayer().apply {
                setDataSource(path)
                prepare()
                setOnCompletionListener { stopSegmentPlayer() }
                start()
            }
            segmentPlayer = mp
            _playingSegmentIndex.value = segment.index
        } catch (e: Exception) {
            emitToast("Could not play segment: ${e.localizedMessage}")
            stopSegmentPlayer()
        }
    }

    private fun stopSegmentPlayer() {
        try {
            segmentPlayer?.stop()
        } catch (_: Exception) { }
        try {
            segmentPlayer?.release()
        } catch (_: Exception) { }
        segmentPlayer = null
        _playingSegmentIndex.value = null
    }

    fun saveMp4ToDeviceGallery() {
        val path = todayRecord.value?.renderedMp4Path ?: return
        val file = File(path)
        if (!file.exists()) {
            emitToast("Rendered video not found.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val ctx = getApplication<Application>()
                val resolver = ctx.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/ReelBot")
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                }
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("MediaStore insert returned null.")
                resolver.openOutputStream(uri)?.use { out ->
                    file.inputStream().use { input -> input.copyTo(out) }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                withContext(Dispatchers.Main) {
                    emitToast("Saved MP4 to Movies/ReelBot!")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Save to gallery failed", e)
                withContext(Dispatchers.Main) {
                    emitToast("Export failed: ${e.localizedMessage}")
                }
            }
        }
    }

    fun createShareMp4Intent(): Intent? {
        val path = todayRecord.value?.renderedMp4Path ?: return null
        val file = File(path)
        if (!file.exists()) return null
        val ctx = getApplication<Application>()
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun publishTodayReelAndStory() {
        val rec = todayRecord.value ?: return
        val cfg = settings.value
        val mp4Path = rec.renderedMp4Path
        if (mp4Path.isNullOrBlank() || !File(mp4Path).exists()) {
            _publishError.value = "Render today's MP4 in Studio before publishing."
            _publishStage.value = PublishStage.FAILED
            return
        }

        viewModelScope.launch {
            _publishError.value = null
            try {
                var videoUrl = rec.cloudinaryUrl
                if (videoUrl.isNullOrBlank()) {
                    _publishStage.value = PublishStage.UPLOADING_CLOUDINARY
                    videoUrl = publishService.uploadMp4ToCloudinary(
                        mp4File = File(mp4Path),
                        cloudName = cfg.cloudinaryCloudName,
                        uploadPreset = cfg.cloudinaryUploadPreset
                    )
                    storage.upsertDailyRecord(rec.copy(cloudinaryUrl = videoUrl))
                }

                val latestRec = todayRecord.value ?: rec
                val (reelId, storyId) = publishService.publishReelAndStory(
                    videoUrl = videoUrl,
                    caption = latestRec.script.fullInstagramCaption,
                    igUserId = cfg.igUserId,
                    accessToken = cfg.igAccessToken,
                    existingReelId = latestRec.igReelMediaId,
                    onStageChange = { stage -> _publishStage.value = stage }
                )

                storage.upsertDailyRecord(
                    latestRec.copy(
                        cloudinaryUrl = videoUrl,
                        igReelMediaId = reelId,
                        igStoryMediaId = storyId,
                        publishedAtMs = System.currentTimeMillis()
                    )
                )
                emitToast("Published Reel & Story to Instagram!")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Publish pipeline failed", e)
                _publishStage.value = PublishStage.FAILED
                _publishError.value = e.localizedMessage ?: "Publishing failed."
            }
        }
    }

    fun uploadOnlyForSchedule() {
        val rec = todayRecord.value ?: return
        val cfg = settings.value
        val mp4Path = rec.renderedMp4Path
        if (mp4Path.isNullOrBlank() || !File(mp4Path).exists()) {
            emitToast("Render today's MP4 in Studio first.")
            return
        }
        viewModelScope.launch {
            _publishError.value = null
            _publishStage.value = PublishStage.UPLOADING_CLOUDINARY
            try {
                val url = publishService.uploadMp4ToCloudinary(
                    mp4File = File(mp4Path),
                    cloudName = cfg.cloudinaryCloudName,
                    uploadPreset = cfg.cloudinaryUploadPreset
                )
                storage.upsertDailyRecord(rec.copy(cloudinaryUrl = url))
                _publishStage.value = PublishStage.IDLE
                emitToast("Uploaded MP4 to Cloudinary! Ready for Worker scheduling.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _publishStage.value = PublishStage.FAILED
                _publishError.value = e.localizedMessage ?: "Cloudinary upload failed."
            }
        }
    }

    fun updateScheduleTimeIst(hhMm: String) {
        storage.updateSettings { it.copy(scheduleTimeIst = hhMm) }
        storage.updateScheduledJob { it.copy(scheduleTimeIst = hhMm, autoPublishedToday = false) }
    }

    fun toggleWakeLockArmed(armed: Boolean) {
        storage.updateScheduledJob {
            it.copy(
                istDate = _todayIstDate.value,
                scheduleTimeIst = settings.value.scheduleTimeIst,
                wakeLockArmed = armed
            )
        }
        emitToast(if (armed) "Screen Wake Lock armed for ${IstClockUtils.formatHhMmTo12Hour(settings.value.scheduleTimeIst)}" else "Wake Lock disarmed.")
    }

    fun registerCloudflareJob() {
        val rec = todayRecord.value
        val cfg = settings.value
        viewModelScope.launch {
            _isRegisteringWorker.value = true
            try {
                var videoUrl = rec?.cloudinaryUrl.orEmpty()
                if (videoUrl.isBlank() && !rec?.renderedMp4Path.isNullOrBlank()) {
                    videoUrl = publishService.uploadMp4ToCloudinary(
                        mp4File = File(rec!!.renderedMp4Path!!),
                        cloudName = cfg.cloudinaryCloudName,
                        uploadPreset = cfg.cloudinaryUploadPreset
                    )
                    storage.upsertDailyRecord(rec.copy(cloudinaryUrl = videoUrl))
                }
                val (utcIso, _) = IstClockUtils.nextScheduledOccurrenceIst(cfg.scheduleTimeIst)
                val msg = workerService.registerScheduledJob(
                    workerUrl = cfg.cloudflareWorkerUrl,
                    workerSecret = cfg.cloudflareWorkerSecret,
                    istDate = _todayIstDate.value,
                    scheduledAtUtcIso = utcIso,
                    videoUrl = videoUrl,
                    caption = rec?.script?.fullInstagramCaption.orEmpty(),
                    igUserId = cfg.igUserId,
                    igAccessToken = cfg.igAccessToken
                )
                storage.updateScheduledJob {
                    it.copy(
                        istDate = _todayIstDate.value,
                        scheduleTimeIst = cfg.scheduleTimeIst,
                        scheduledAtUtcIso = utcIso,
                        videoUrl = videoUrl,
                        caption = rec?.script?.fullInstagramCaption.orEmpty(),
                        registeredWithWorker = true,
                        workerStatusMessage = msg
                    )
                }
                emitToast("Registered job with Cloudflare Worker!")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                storage.updateScheduledJob {
                    it.copy(
                        registeredWithWorker = false,
                        workerStatusMessage = e.localizedMessage ?: "Registration failed."
                    )
                }
                emitToast(e.localizedMessage ?: "Worker registration failed.")
            } finally {
                _isRegisteringWorker.value = false
            }
        }
    }

    fun getWorkerJsCode(): String = workerService.generateWorkerScript(settings.value.scheduleTimeIst)
    fun getWranglerTomlCode(): String = workerService.generateWranglerToml()

    fun loadInstagramInsights() {
        val cfg = settings.value
        viewModelScope.launch {
            _isLoadingInsights.value = true
            _insightsError.value = null
            try {
                val list = publishService.fetchReelInsights(
                    igUserId = cfg.igUserId,
                    accessToken = cfg.igAccessToken,
                    localHistory = storage.history.value
                )
                _insights.value = list
                _moodStats.value = publishService.computeMoodPerformance(list)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Insights fetch failed", e)
                _insightsError.value = e.localizedMessage ?: "Failed to load Instagram insights."
            } finally {
                _isLoadingInsights.value = false
            }
        }
    }

    // Settings updates & connection tests
    fun updateSettings(transform: (UserSettings) -> UserSettings) {
        storage.updateSettings(transform)
    }

    fun setVoiceMode(mode: VoiceMode) {
        storage.updateSettings { it.copy(voiceMode = mode) }
        emitToast("Voice mode set to ${mode.label}")
    }

    fun resetTodayLockForTesting() {
        storage.clearRecordForDate(_todayIstDate.value)
        _publishStage.value = PublishStage.IDLE
        _publishError.value = null
        emitToast("Today's reel lock reset.")
    }

    private fun persistResolvedGeminiModel(resolved: ResolvedModelSelection) {
        storage.updateSettings {
            it.copy(
                activeGeminiModel = resolved.workingModel,
                geminiCandidateModels = resolved.candidateList,
                geminiModelLastCheckedMs = resolved.fetchedAtMs,
                geminiKeyFingerprint = resolved.keyFingerprint
            )
        }
    }

    fun testGeminiConnection() = runGeminiDiagnostic(forceRedetect = false)

    fun redetectGeminiModel() = runGeminiDiagnostic(forceRedetect = true)

    private fun runGeminiDiagnostic(forceRedetect: Boolean) {
        viewModelScope.launch {
            _geminiTest.value = ConnectionTestResult(isTesting = true)
            val start = System.currentTimeMillis()
            try {
                val outcome = geminiService.testConnection(
                    settings = settings.value,
                    forceRedetect = forceRedetect,
                    onModelResolved = ::persistResolvedGeminiModel
                )
                val elapsed = System.currentTimeMillis() - start
                _geminiTest.value = ConnectionTestResult(
                    isTesting = false,
                    success = true,
                    message = outcome.message,
                    latencyMs = elapsed,
                    attemptLogs = outcome.attemptLogs
                )
                if (forceRedetect) {
                    emitToast(outcome.message)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val elapsed = System.currentTimeMillis() - start
                val logs = (e as? GeminiMultiAttemptException)?.attemptLogs.orEmpty()
                _geminiTest.value = ConnectionTestResult(
                    isTesting = false,
                    success = false,
                    message = e.localizedMessage ?: "Connection failed",
                    latencyMs = elapsed,
                    attemptLogs = logs
                )
            }
        }
    }

    fun testElevenLabsConnection() = runTest(_elevenLabsTest) {
        voiceService.testElevenLabsConnection(
            apiKey = settings.value.elevenLabsApiKey,
            voiceId = settings.value.elevenLabsVoiceId
        )
    }

    fun testCloudinaryConnection() = runTest(_cloudinaryTest) {
        publishService.testCloudinaryConnection(
            cloudName = settings.value.cloudinaryCloudName,
            uploadPreset = settings.value.cloudinaryUploadPreset
        )
    }

    fun testInstagramConnection() = runTest(_instagramTest) {
        publishService.testInstagramConnection(
            igUserId = settings.value.igUserId,
            accessToken = settings.value.igAccessToken
        )
    }

    fun testWorkerConnection() = runTest(_workerTest) {
        workerService.testWorkerConnection(
            workerUrl = settings.value.cloudflareWorkerUrl,
            workerSecret = settings.value.cloudflareWorkerSecret
        )
    }

    private fun runTest(
        target: MutableStateFlow<ConnectionTestResult>,
        block: suspend () -> String
    ) {
        viewModelScope.launch {
            target.value = ConnectionTestResult(isTesting = true)
            val start = System.currentTimeMillis()
            try {
                val msg = block()
                val elapsed = System.currentTimeMillis() - start
                target.value = ConnectionTestResult(
                    isTesting = false,
                    success = true,
                    message = msg,
                    latencyMs = elapsed
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val elapsed = System.currentTimeMillis() - start
                target.value = ConnectionTestResult(
                    isTesting = false,
                    success = false,
                    message = e.localizedMessage ?: "Connection failed",
                    latencyMs = elapsed
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopSegmentPlayer()
        voiceService.stopMicRecording()
    }
}

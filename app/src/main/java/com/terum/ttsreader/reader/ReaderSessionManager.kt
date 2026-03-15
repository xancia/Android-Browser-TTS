package com.terum.ttsreader.reader

import android.content.Context
import android.os.SystemClock
import com.terum.ttsreader.accessibility.CapturedPageRepository
import com.terum.ttsreader.tts.TtsEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

object ReaderSessionManager {
    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var resumePrefs: android.content.SharedPreferences? = null
    private var settingsPrefs: android.content.SharedPreferences? = null
    private var ttsEngine: TtsEngine? = null
    private var sleepTimerJob: Job? = null
    private var sleepTimerEndElapsedMs: Long = 0L

    fun initialize(context: Context) {
        if (ttsEngine != null) {
            return
        }

        resumePrefs = context.applicationContext.getSharedPreferences(
            RESUME_PREFS_NAME,
            Context.MODE_PRIVATE
        )
        settingsPrefs = context.applicationContext.getSharedPreferences(
            SETTINGS_PREFS_NAME,
            Context.MODE_PRIVATE
        )

        val savedSpeechRate = settingsPrefs
            ?.getFloat(KEY_SPEECH_RATE, DEFAULT_SPEECH_RATE)
            ?.coerceIn(0.5f, 2.0f)
            ?: DEFAULT_SPEECH_RATE
        val savedPitch = settingsPrefs
            ?.getFloat(KEY_PITCH, DEFAULT_PITCH)
            ?.coerceIn(0.5f, 2.0f)
            ?: DEFAULT_PITCH
        _uiState.update {
            it.copy(
                speechRate = savedSpeechRate,
                pitch = savedPitch
            )
        }

        ttsEngine = TtsEngine(context.applicationContext).also { engine ->
            engine.setSpeechRate(_uiState.value.speechRate)
            engine.setPitch(_uiState.value.pitch)
            engine.setOnReady { info ->
                _uiState.update {
                    it.copy(
                        ttsReady = info.isReady,
                        ttsEnginePackage = info.enginePackage,
                        ttsLanguageStatus = info.languageStatus
                    )
                }
            }
            engine.setOnUtteranceDone { handleSentenceDone() }
            engine.setOnError { message ->
                _uiState.update {
                    it.copy(
                        playbackState = if (it.playbackState == PlaybackState.PLAYING) {
                            PlaybackState.ERROR
                        } else {
                            it.playbackState
                        },
                        statusMessage = message
                    )
                }
            }
        }
    }

    fun onSourceTextChange(text: String) {
        _uiState.update {
            it.copy(
                sourceText = text,
                sourceLabel = "Manual text",
                pageTitle = "",
                pageUrl = "",
                statusMessage = if (it.statusMessage.startsWith("Loaded ")) "" else it.statusMessage
            )
        }
    }

    fun onPrepareText() {
        val state = _uiState.value
        val sentences = SentenceSplitter.split(state.sourceText)
        val priorSentence = state.currentSentence
        val preservedIndex = when {
            sentences.isEmpty() -> 0
            priorSentence.isBlank() -> state.currentSentenceIndex.coerceIn(0, sentences.lastIndex)
            else -> {
                val matchedIndex = sentences.indexOfFirst { it == priorSentence }
                if (matchedIndex >= 0) {
                    matchedIndex
                } else {
                    state.currentSentenceIndex.coerceIn(0, sentences.lastIndex)
                }
            }
        }
        _uiState.update {
            it.copy(
                sentences = sentences,
                currentSentenceIndex = preservedIndex,
                playbackState = if (sentences.isEmpty()) PlaybackState.IDLE else PlaybackState.STOPPED,
                statusMessage = if (sentences.isEmpty()) {
                    "No readable sentences found."
                } else {
                    "Loaded ${sentences.size} sentence(s)."
                }
            )
        }
    }

    fun onPlayPause() {
        when (_uiState.value.playbackState) {
            PlaybackState.PLAYING -> pausePlayback()
            else -> startOrResumePlayback()
        }
    }

    fun onStop() {
        ttsEngine?.stop()
        _uiState.update {
            it.copy(
                currentSentenceIndex = 0,
                playbackState = PlaybackState.STOPPED,
                statusMessage = "Stopped."
            )
        }
    }

    fun onNextSentence() {
        shiftSentenceBy(1)
    }

    fun onPreviousSentence() {
        shiftSentenceBy(-1)
    }

    fun onSpeechRateChange(rate: Float) {
        val clamped = rate.coerceIn(0.5f, 2.0f)
        ttsEngine?.setSpeechRate(clamped)
        _uiState.update { it.copy(speechRate = clamped) }
        settingsPrefs?.edit()?.putFloat(KEY_SPEECH_RATE, clamped)?.apply()
    }

    fun onPitchChange(pitch: Float) {
        val clamped = pitch.coerceIn(0.5f, 2.0f)
        ttsEngine?.setPitch(clamped)
        _uiState.update { it.copy(pitch = clamped) }
        settingsPrefs?.edit()?.putFloat(KEY_PITCH, clamped)?.apply()
    }

    fun onSetSleepTimer(minutes: Int) {
        if (minutes <= 0) {
            onClearSleepTimer()
            return
        }

        val durationMs = minutes * 60_000L
        startSleepTimer(SystemClock.elapsedRealtime() + durationMs)
        _uiState.update { it.copy(statusMessage = "Sleep timer set for $minutes minute(s).") }
    }

    fun onClearSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        sleepTimerEndElapsedMs = 0L
        _uiState.update {
            it.copy(
                sleepTimerRemainingMs = 0L,
                statusMessage = "Sleep timer cleared."
            )
        }
    }

    fun onLoadCapturedText() {
        val capture = CapturedPageRepository.latestCapture.value
        if (capture.text.isBlank()) {
            _uiState.update {
                it.copy(statusMessage = "No captured Chrome text yet. Enable accessibility service first.")
            }
            return
        }

        loadText(
            rawText = capture.text,
            label = "captured Chrome text",
            pageTitle = capture.pageTitle,
            pageUrl = capture.pageUrl
        )
    }

    fun onLoadSharedText(sharedText: String) {
        if (sharedText.isBlank()) {
            _uiState.update {
                it.copy(statusMessage = "No shared text found in the incoming intent.")
            }
            return
        }
        loadText(sharedText, "shared text", "", "")
    }

    fun shutdown() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        sleepTimerEndElapsedMs = 0L
        ttsEngine?.shutdown()
        ttsEngine = null
    }

    private fun startOrResumePlayback() {
        val state = _uiState.value
        val sentences = if (state.sentences.isEmpty()) {
            SentenceSplitter.split(state.sourceText)
        } else {
            state.sentences
        }

        if (sentences.isEmpty()) {
            _uiState.update {
                it.copy(
                    playbackState = PlaybackState.IDLE,
                    statusMessage = "Paste text first, then tap Prepare or Play."
                )
            }
            return
        }

        val safeIndex = state.currentSentenceIndex.coerceIn(0, sentences.lastIndex)
        _uiState.update {
            it.copy(
                sentences = sentences,
                currentSentenceIndex = safeIndex,
                playbackState = PlaybackState.PLAYING,
                statusMessage = ""
            )
        }
        persistResumeIndexIfNeeded()
        speakCurrentSentence()
    }

    private fun pausePlayback() {
        ttsEngine?.stop()
        _uiState.update {
            it.copy(
                playbackState = PlaybackState.PAUSED,
                statusMessage = "Paused."
            )
        }
    }

    private fun shiftSentenceBy(offset: Int) {
        val state = _uiState.value
        if (state.sentences.isEmpty()) {
            onPrepareText()
            if (_uiState.value.sentences.isEmpty()) {
                return
            }
        }

        val latest = _uiState.value
        val newIndex = (latest.currentSentenceIndex + offset).coerceIn(0, latest.sentences.lastIndex)

        _uiState.update {
            it.copy(
                currentSentenceIndex = newIndex,
                playbackState = PlaybackState.PLAYING,
                statusMessage = ""
            )
        }
        persistResumeIndexIfNeeded()
        speakCurrentSentence()
    }

    private fun handleSentenceDone() {
        val state = _uiState.value
        if (state.playbackState != PlaybackState.PLAYING || state.sentences.isEmpty()) {
            return
        }

        if (state.currentSentenceIndex >= state.sentences.lastIndex) {
            _uiState.update {
                it.copy(
                    playbackState = PlaybackState.STOPPED,
                    statusMessage = "Reached the end."
                )
            }
            return
        }

        _uiState.update { it.copy(currentSentenceIndex = it.currentSentenceIndex + 1) }
        persistResumeIndexIfNeeded()
        speakCurrentSentence()
    }

    private fun speakCurrentSentence() {
        val state = _uiState.value
        val sentence = state.currentSentence
        val started = ttsEngine?.speak(sentence) ?: false
        if (!started) {
            _uiState.update {
                it.copy(
                    playbackState = PlaybackState.ERROR,
                    statusMessage = if (sentence.isBlank()) {
                        "No sentence selected."
                    } else {
                        "Unable to start speech."
                    }
                )
            }
            return
        }

        persistResumeIndexIfNeeded()
    }

    private fun loadText(
        rawText: String,
        label: String,
        pageTitle: String,
        pageUrl: String
    ) {
        val cleaned = rawText.replace("\u0000", "").trim()
        if (cleaned.isBlank()) {
            _uiState.update {
                it.copy(
                    sourceText = "",
                    sourceLabel = label,
                    pageTitle = "",
                    pageUrl = "",
                    sentences = emptyList(),
                    currentSentenceIndex = 0,
                    playbackState = PlaybackState.IDLE,
                    statusMessage = "Imported $label, but it was empty."
                )
            }
            return
        }

        val wasTruncatedByChars = cleaned.length > MAX_SOURCE_CHARS
        val boundedSource = if (wasTruncatedByChars) cleaned.take(MAX_SOURCE_CHARS) else cleaned
        val parsedSentences = SentenceSplitter.split(boundedSource)
        val wasTruncatedByCount = parsedSentences.size > MAX_SENTENCE_COUNT
        val sentences = if (wasTruncatedByCount) {
            parsedSentences.take(MAX_SENTENCE_COUNT)
        } else {
            parsedSentences
        }

        val initialIndex = if (sentences.isEmpty()) {
            0
        } else {
            resolveResumeIndex(pageUrl, sentences.lastIndex)
        }

        val status = when {
            sentences.isEmpty() -> "Imported $label, but no readable sentences were found."
            wasTruncatedByChars && wasTruncatedByCount ->
                "Loaded $label (${sentences.size} sentence(s)). Trimmed by size and sentence count for performance."
            wasTruncatedByChars ->
                "Loaded $label (${sentences.size} sentence(s)). Trimmed for performance."
            wasTruncatedByCount ->
                "Loaded $label (${sentences.size} sentence(s)). Limited sentence count for performance."
            else -> "Loaded $label (${sentences.size} sentence(s))."
        }
        val statusWithResume = if (initialIndex > 0 && sentences.isNotEmpty()) {
            "$status Resuming at sentence ${initialIndex + 1}."
        } else {
            status
        }

        _uiState.update {
            it.copy(
                sourceText = boundedSource,
                sourceLabel = label,
                pageTitle = pageTitle,
                pageUrl = pageUrl,
                sentences = sentences,
                currentSentenceIndex = initialIndex,
                playbackState = if (sentences.isEmpty()) PlaybackState.IDLE else PlaybackState.STOPPED,
                statusMessage = statusWithResume
            )
        }
        persistResumeIndexIfNeeded()
    }

    private fun resolveResumeIndex(pageUrl: String, maxIndex: Int): Int {
        if (pageUrl.isBlank()) {
            return 0
        }
        val stored = resumePrefs?.getInt(resumeKey(pageUrl), 0) ?: 0
        return stored.coerceIn(0, maxIndex)
    }

    private fun persistResumeIndexIfNeeded() {
        val state = _uiState.value
        if (state.pageUrl.isBlank() || state.sentences.isEmpty()) {
            return
        }
        resumePrefs?.edit()
            ?.putInt(resumeKey(state.pageUrl), state.currentSentenceIndex.coerceAtLeast(0))
            ?.apply()
    }

    private fun resumeKey(pageUrl: String): String {
        return "$RESUME_KEY_PREFIX${pageUrl.trim().lowercase()}"
    }

    private fun startSleepTimer(endElapsedMs: Long) {
        sleepTimerJob?.cancel()
        sleepTimerEndElapsedMs = endElapsedMs
        sleepTimerJob = managerScope.launch {
            while (isActive) {
                val remainingMs = (sleepTimerEndElapsedMs - SystemClock.elapsedRealtime())
                    .coerceAtLeast(0L)
                _uiState.update {
                    if (it.sleepTimerRemainingMs == remainingMs) it else it.copy(sleepTimerRemainingMs = remainingMs)
                }

                if (remainingMs == 0L) {
                    ttsEngine?.stop()
                    _uiState.update {
                        it.copy(
                            playbackState = PlaybackState.STOPPED,
                            statusMessage = "Sleep timer finished.",
                            sleepTimerRemainingMs = 0L
                        )
                    }
                    sleepTimerEndElapsedMs = 0L
                    sleepTimerJob = null
                    return@launch
                }

                delay(minOf(1_000L, remainingMs))
            }
        }
    }

    private const val MAX_SOURCE_CHARS = 120_000
    private const val MAX_SENTENCE_COUNT = 2_000
    private const val RESUME_PREFS_NAME = "reader_resume_points"
    private const val RESUME_KEY_PREFIX = "url::"
    private const val SETTINGS_PREFS_NAME = "reader_settings"
    private const val KEY_SPEECH_RATE = "speech_rate"
    private const val KEY_PITCH = "pitch"
    private const val DEFAULT_SPEECH_RATE = 1.0f
    private const val DEFAULT_PITCH = 1.0f
}

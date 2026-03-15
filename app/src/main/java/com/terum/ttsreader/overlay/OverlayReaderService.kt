package com.terum.ttsreader.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState as MediaPlaybackState
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.terum.ttsreader.MainActivity
import com.terum.ttsreader.R
import com.terum.ttsreader.reader.PlaybackState
import com.terum.ttsreader.reader.ReaderSessionManager
import com.terum.ttsreader.reader.ReaderUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class OverlayReaderService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var notificationManager: NotificationManager
    private lateinit var windowManager: WindowManager
    private lateinit var overlayPrefs: android.content.SharedPreferences
    private var mediaSession: MediaSession? = null

    private var overlayView: View? = null
    private var overlayParams: WindowManager.LayoutParams? = null

    private var titleTextView: TextView? = null
    private var statusTextView: TextView? = null
    private var contextScrollView: ScrollView? = null
    private var contextTextView: TextView? = null
    private var expandedPanel: LinearLayout? = null
    private var playPauseButton: Button? = null
    private var expandButton: Button? = null
    private var rateValueTextView: TextView? = null
    private var pitchValueTextView: TextView? = null
    private var rateSeekBar: SeekBar? = null
    private var pitchSeekBar: SeekBar? = null

    private var isExpanded: Boolean = false
    private var isUpdatingSliders = false
    private var shouldRestartService = true

    override fun onCreate() {
        super.onCreate()
        ReaderSessionManager.initialize(applicationContext)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        overlayPrefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        isExpanded = overlayPrefs.getBoolean(KEY_EXPANDED, false)

        setupMediaSession()
        ensureNotificationChannel()
        startForeground(
            NOTIFICATION_ID,
            buildNotification(ReaderSessionManager.uiState.value)
        )

        attachOverlayIfAllowed()
        observeState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == Intent.ACTION_MEDIA_BUTTON) {
            handleMediaButtonIntent(intent)
        } else {
            performAction(intent?.action)
        }

        attachOverlayIfAllowed()
        return START_STICKY
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        removeOverlayView()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (shouldRestartService && Settings.canDrawOverlays(this)) {
            scheduleServiceRestart()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun observeState() {
        serviceScope.launch {
            ReaderSessionManager.uiState.collectLatest { state ->
                updateOverlay(state)
                notificationManager.notify(NOTIFICATION_ID, buildNotification(state))
                updateMediaSessionState(state)
            }
        }
    }

    private fun performAction(action: String?) {
        when (action) {
            ACTION_PLAY_PAUSE -> ReaderSessionManager.onPlayPause()
            ACTION_STOP -> ReaderSessionManager.onStop()
            ACTION_NEXT -> ReaderSessionManager.onNextSentence()
            ACTION_PREVIOUS -> ReaderSessionManager.onPreviousSentence()
            ACTION_LOAD_CAPTURED -> ReaderSessionManager.onLoadCapturedText()
            ACTION_CLOSE_OVERLAY -> {
                shouldRestartService = false
                stopSelf()
            }
            else -> Unit
        }
    }

    private fun handleMediaButtonIntent(intent: Intent) {
        val event = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT) as? KeyEvent
        } ?: return

        if (event.action != KeyEvent.ACTION_DOWN) {
            return
        }
        handleMediaKeyCode(event.keyCode)
    }

    private fun attachOverlayIfAllowed() {
        if (overlayView != null || !Settings.canDrawOverlays(this)) {
            return
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
            setBackgroundResource(android.R.drawable.dialog_holo_light_frame)
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleView = TextView(this).apply {
            text = "TTS Reader"
            textSize = 16f
            setPadding(0, 0, 12, 0)
        }
        titleTextView = titleView

        expandButton = Button(this).apply {
            text = if (isExpanded) "Min" else "Exp"
            setOnClickListener {
                isExpanded = !isExpanded
                saveExpandedState()
                applyExpandedState()
            }
        }
        val closeButton = Button(this).apply {
            text = "X"
            setOnClickListener { stopSelf() }
        }
        headerRow.addView(titleView)
        headerRow.addView(expandButton)
        headerRow.addView(closeButton)

        statusTextView = TextView(this).apply {
            text = "Ready"
            textSize = 13f
            maxLines = 3
        }

        val buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val previous = Button(this).apply {
            text = "Prev"
            setOnClickListener { ReaderSessionManager.onPreviousSentence() }
        }
        playPauseButton = Button(this).apply {
            text = "Play"
            setOnClickListener { ReaderSessionManager.onPlayPause() }
        }
        val stop = Button(this).apply {
            text = "Stop"
            setOnClickListener { ReaderSessionManager.onStop() }
        }
        val next = Button(this).apply {
            text = "Next"
            setOnClickListener { ReaderSessionManager.onNextSentence() }
        }
        val loadCaptured = Button(this).apply {
            text = "Load"
            setOnClickListener { ReaderSessionManager.onLoadCapturedText() }
        }
        buttonRow.addView(previous)
        buttonRow.addView(playPauseButton)
        buttonRow.addView(stop)
        buttonRow.addView(next)
        buttonRow.addView(loadCaptured)

        expandedPanel = buildExpandedPanel()

        container.addView(headerRow)
        container.addView(statusTextView)
        container.addView(buttonRow)
        container.addView(expandedPanel)

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = overlayPrefs.getInt(KEY_X, 20)
            y = overlayPrefs.getInt(KEY_Y, 180)
        }
        overlayParams = params

        enableDragging(titleView, params)
        windowManager.addView(container, params)
        overlayView = container
        applyExpandedState()
        updateOverlay(ReaderSessionManager.uiState.value)
    }

    private fun removeOverlayView() {
        persistOverlayPosition()
        val view = overlayView ?: return
        runCatching { windowManager.removeView(view) }
        overlayView = null
        overlayParams = null
        titleTextView = null
        statusTextView = null
        contextTextView = null
        contextScrollView = null
        expandedPanel = null
        playPauseButton = null
        expandButton = null
        rateValueTextView = null
        pitchValueTextView = null
        rateSeekBar = null
        pitchSeekBar = null
    }

    private fun enableDragging(view: View, params: WindowManager.LayoutParams) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    overlayView?.let { windowManager.updateViewLayout(it, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    persistOverlayPosition()
                    true
                }
                else -> false
            }
        }
    }

    private fun updateOverlay(state: ReaderUiState) {
        val sentenceText = state.currentSentence.ifBlank {
            if (state.statusMessage.isNotBlank()) state.statusMessage else "Ready"
        }
        val titleBase = state.pageTitle.ifBlank { "TTS Reader" }
        titleTextView?.text = if (state.sentences.isNotEmpty()) {
            "${titleBase} (${state.currentSentenceIndex + 1}/${state.sentences.size})"
        } else {
            titleBase
        }
        statusTextView?.text = sentenceText
        val context = buildContext(state)
        contextTextView?.text = context.text
        autoScrollContext(context.activeLine)
        playPauseButton?.text = if (state.playbackState == PlaybackState.PLAYING) "Pause" else "Play"
        rateValueTextView?.text = "Rate: ${"%.2f".format(state.speechRate)}"
        pitchValueTextView?.text = "Pitch: ${"%.2f".format(state.pitch)}"
        isUpdatingSliders = true
        rateSeekBar?.progress = valueToSlider(state.speechRate)
        pitchSeekBar?.progress = valueToSlider(state.pitch)
        isUpdatingSliders = false
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }

        val channel = NotificationChannel(
            CHANNEL_ID,
            "TTS Reader Overlay",
            NotificationManager.IMPORTANCE_LOW
        )
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(state: ReaderUiState): Notification {
        val contentText = state.currentSentence.ifBlank {
            if (state.statusMessage.isNotBlank()) state.statusMessage else "Overlay running"
        }
        val playLabel = if (state.playbackState == PlaybackState.PLAYING) "Pause" else "Play"
        val titleText = state.pageTitle.ifBlank { getString(R.string.overlay_notification_title) }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(titleText)
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(openAppIntent())
            .addAction(android.R.drawable.ic_media_rew, "Prev", actionIntent(ACTION_PREVIOUS))
            .addAction(android.R.drawable.ic_media_play, playLabel, actionIntent(ACTION_PLAY_PAUSE))
            .addAction(android.R.drawable.ic_media_next, "Next", actionIntent(ACTION_NEXT))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", actionIntent(ACTION_STOP))
            .addAction(android.R.drawable.ic_menu_upload, "Load", actionIntent(ACTION_LOAD_CAPTURED))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Exit", actionIntent(ACTION_CLOSE_OVERLAY))
            .build()
    }

    private fun setupMediaSession() {
        val mediaButtonPendingIntent = PendingIntent.getService(
            this,
            MEDIA_BUTTON_REQUEST_CODE,
            Intent(Intent.ACTION_MEDIA_BUTTON).setClass(this, OverlayReaderService::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession(this, MEDIA_SESSION_TAG).apply {
            setFlags(
                MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or
                    MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS
            )
            setSessionActivity(openAppIntent())
            setMediaButtonReceiver(mediaButtonPendingIntent)
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() = playIfNeeded()

                    override fun onPause() = pauseIfNeeded()

                    override fun onStop() = ReaderSessionManager.onStop()

                    override fun onSkipToNext() = ReaderSessionManager.onNextSentence()

                    override fun onSkipToPrevious() = ReaderSessionManager.onPreviousSentence()
                }
            )
            isActive = true
        }
    }

    private fun playIfNeeded() {
        if (ReaderSessionManager.uiState.value.playbackState != PlaybackState.PLAYING) {
            ReaderSessionManager.onPlayPause()
        }
    }

    private fun pauseIfNeeded() {
        if (ReaderSessionManager.uiState.value.playbackState == PlaybackState.PLAYING) {
            ReaderSessionManager.onPlayPause()
        }
    }

    private fun handleMediaKeyCode(keyCode: Int) {
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY -> playIfNeeded()
            KeyEvent.KEYCODE_MEDIA_PAUSE -> pauseIfNeeded()
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> ReaderSessionManager.onPlayPause()
            KeyEvent.KEYCODE_MEDIA_NEXT -> ReaderSessionManager.onNextSentence()
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> ReaderSessionManager.onPreviousSentence()
            KeyEvent.KEYCODE_MEDIA_STOP -> ReaderSessionManager.onStop()
            else -> Unit
        }
    }

    private fun updateMediaSessionState(state: ReaderUiState) {
        val mappedState = when (state.playbackState) {
            PlaybackState.PLAYING -> MediaPlaybackState.STATE_PLAYING
            PlaybackState.PAUSED -> MediaPlaybackState.STATE_PAUSED
            PlaybackState.ERROR -> MediaPlaybackState.STATE_ERROR
            PlaybackState.IDLE,
            PlaybackState.STOPPED -> MediaPlaybackState.STATE_STOPPED
        }

        val playbackState = MediaPlaybackState.Builder()
            .setActions(
                MediaPlaybackState.ACTION_PLAY or
                    MediaPlaybackState.ACTION_PAUSE or
                    MediaPlaybackState.ACTION_PLAY_PAUSE or
                    MediaPlaybackState.ACTION_STOP or
                    MediaPlaybackState.ACTION_SKIP_TO_NEXT or
                    MediaPlaybackState.ACTION_SKIP_TO_PREVIOUS
            )
            .setState(
                mappedState,
                MediaPlaybackState.PLAYBACK_POSITION_UNKNOWN,
                if (state.playbackState == PlaybackState.PLAYING) 1f else 0f
            )
            .build()

        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, state.pageTitle.ifBlank { "TTS Reader" })
            .putString(MediaMetadata.METADATA_KEY_ARTIST, state.currentSentence.ifBlank { "Idle" })
            .build()

        mediaSession?.setPlaybackState(playbackState)
        mediaSession?.setMetadata(metadata)
    }

    private fun scheduleServiceRestart() {
        val alarmManager = getSystemService(ALARM_SERVICE) as android.app.AlarmManager
        val restartIntent = Intent(this, OverlayReaderService::class.java)
        val pendingIntent = PendingIntent.getService(
            this,
            RESTART_REQUEST_CODE,
            restartIntent,
            PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setExactAndAllowWhileIdle(
            android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + RESTART_DELAY_MS,
            pendingIntent
        )
    }

    private fun buildExpandedPanel(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 12, 0, 0)
        }

        val contextScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (180 * resources.displayMetrics.density).roundToInt()
            )
        }
        contextScrollView = contextScroll
        contextTextView = TextView(this).apply {
            text = "Context will appear here."
            textSize = 12f
            setPadding(0, 0, 0, 8)
        }
        contextScroll.addView(contextTextView)
        rateValueTextView = TextView(this).apply {
            text = "Rate: 1.00"
            textSize = 12f
        }
        rateSeekBar = SeekBar(this).apply {
            max = SLIDER_MAX
            progress = valueToSlider(1.0f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser || isUpdatingSliders) return
                    ReaderSessionManager.onSpeechRateChange(sliderToValue(progress))
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        pitchValueTextView = TextView(this).apply {
            text = "Pitch: 1.00"
            textSize = 12f
        }
        pitchSeekBar = SeekBar(this).apply {
            max = SLIDER_MAX
            progress = valueToSlider(1.0f)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser || isUpdatingSliders) return
                    ReaderSessionManager.onPitchChange(sliderToValue(progress))
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }

        panel.addView(contextScroll)
        panel.addView(rateValueTextView)
        panel.addView(rateSeekBar)
        panel.addView(pitchValueTextView)
        panel.addView(pitchSeekBar)
        return panel
    }

    private fun buildContext(state: ReaderUiState): OverlayContext {
        if (state.sentences.isEmpty()) {
            return OverlayContext("No loaded sentence context.", 0)
        }
        val total = state.sentences.size
        val limit = min(total, OVERLAY_CONTEXT_SENTENCE_LIMIT)
        val half = limit / 2
        val start = when {
            total <= limit -> 0
            state.currentSentenceIndex <= half -> 0
            state.currentSentenceIndex >= total - half -> total - limit
            else -> state.currentSentenceIndex - half
        }
        val endExclusive = min(total, start + limit)
        val lines = mutableListOf<String>()
        for (idx in start until endExclusive) {
            val prefix = if (idx == state.currentSentenceIndex) ">>" else "  "
            lines += "$prefix ${idx + 1}. ${state.sentences[idx]}"
        }
        val activeLine = (state.currentSentenceIndex - start).coerceIn(0, max(0, lines.lastIndex))
        return OverlayContext(lines.joinToString("\n"), activeLine)
    }

    private fun autoScrollContext(activeLine: Int) {
        val scroll = contextScrollView ?: return
        val textView = contextTextView ?: return
        textView.post {
            val layout = textView.layout ?: return@post
            if (layout.lineCount == 0) {
                return@post
            }
            val safeLine = activeLine.coerceIn(0, layout.lineCount - 1)
            val lineTop = layout.getLineTop(safeLine)
            val lineBottom = layout.getLineBottom(safeLine)
            val centeredY = ((lineTop + lineBottom) / 2) - (scroll.height / 2)
            scroll.smoothScrollTo(0, centeredY.coerceAtLeast(0))
        }
    }

    private fun applyExpandedState() {
        expandedPanel?.visibility = if (isExpanded) View.VISIBLE else View.GONE
        expandButton?.text = if (isExpanded) "Min" else "Exp"
    }

    private fun persistOverlayPosition() {
        val params = overlayParams ?: return
        overlayPrefs.edit()
            .putInt(KEY_X, params.x)
            .putInt(KEY_Y, params.y)
            .apply()
    }

    private fun saveExpandedState() {
        overlayPrefs.edit()
            .putBoolean(KEY_EXPANDED, isExpanded)
            .apply()
    }

    private fun valueToSlider(value: Float): Int {
        val clamped = value.coerceIn(0.5f, 2.0f)
        return ((clamped - 0.5f) * 100f).roundToInt().coerceIn(0, SLIDER_MAX)
    }

    private fun sliderToValue(progress: Int): Float {
        return (0.5f + (progress.coerceIn(0, SLIDER_MAX) / 100f)).coerceIn(0.5f, 2.0f)
    }

    private fun openAppIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            900,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun actionIntent(action: String): PendingIntent {
        val intent = Intent(this, OverlayReaderService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            action.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        private const val CHANNEL_ID = "tts_reader_overlay"
        private const val NOTIFICATION_ID = 2002
        private const val PREFS_NAME = "overlay_prefs"
        private const val KEY_X = "overlay_x"
        private const val KEY_Y = "overlay_y"
        private const val KEY_EXPANDED = "overlay_expanded"
        private const val SLIDER_MAX = 150
        private const val OVERLAY_CONTEXT_SENTENCE_LIMIT = 400
        private const val RESTART_REQUEST_CODE = 2003
        private const val RESTART_DELAY_MS = 1200L
        private const val MEDIA_BUTTON_REQUEST_CODE = 2004
        private const val MEDIA_SESSION_TAG = "tts_reader_media_session"

        private const val ACTION_PLAY_PAUSE = "overlay.play_pause"
        private const val ACTION_STOP = "overlay.stop"
        private const val ACTION_NEXT = "overlay.next"
        private const val ACTION_PREVIOUS = "overlay.previous"
        private const val ACTION_LOAD_CAPTURED = "overlay.load_captured"
        private const val ACTION_CLOSE_OVERLAY = "overlay.close_overlay"
    }
}

private data class OverlayContext(
    val text: String,
    val activeLine: Int
)

package com.terum.ttsreader.tts

import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class TtsEngine(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var textToSpeech: TextToSpeech? = null
    private var isReady = false
    private var lastReadyInfo: TtsInfo? = null

    private var onUtteranceDone: (() -> Unit)? = null
    private var onError: ((String) -> Unit)? = null
    private var onReady: ((TtsInfo) -> Unit)? = null

    init {
        initializeTextToSpeech(
            preferredEnginePackage = resolvePreferredEnginePackage(),
            isFallbackAttempt = false
        )
    }

    private fun initializeTextToSpeech(
        preferredEnginePackage: String?,
        isFallbackAttempt: Boolean
    ) {
        val listener = TextToSpeech.OnInitListener { status ->
            if (status != TextToSpeech.SUCCESS) {
                if (preferredEnginePackage != null && !isFallbackAttempt) {
                    textToSpeech?.shutdown()
                    textToSpeech = null
                    initializeTextToSpeech(preferredEnginePackage = null, isFallbackAttempt = true)
                    return@OnInitListener
                }
                dispatchError("Unable to initialize Text-to-Speech.")
                return@OnInitListener
            }

            val tts = textToSpeech ?: return@OnInitListener
            tts.setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit

                    override fun onDone(utteranceId: String?) {
                        mainHandler.post { onUtteranceDone?.invoke() }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        dispatchError("Speech playback error.")
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        dispatchError("Speech playback error (code $errorCode).")
                    }
                }
            )

            val languageResult = tts.setLanguage(Locale.getDefault())
            if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                languageResult == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                dispatchError("Current language is not available for TTS.")
            }

            isReady = true
            val info = TtsInfo(
                isReady = true,
                enginePackage = tts.defaultEngine ?: "unknown",
                languageStatus = languageStatusToText(languageResult)
            )
            lastReadyInfo = info
            onReady?.invoke(
                TtsInfo(
                    isReady = info.isReady,
                    enginePackage = info.enginePackage,
                    languageStatus = info.languageStatus
                )
            )
        }

        textToSpeech = if (preferredEnginePackage != null) {
            TextToSpeech(appContext, listener, preferredEnginePackage)
        } else {
            TextToSpeech(appContext, listener)
        }
    }

    fun setOnUtteranceDone(listener: () -> Unit) {
        onUtteranceDone = listener
    }

    fun setOnError(listener: (String) -> Unit) {
        onError = listener
    }

    fun setOnReady(listener: (TtsInfo) -> Unit) {
        onReady = listener
        lastReadyInfo?.let { info -> onReady?.invoke(info) }
    }

    fun setSpeechRate(rate: Float) {
        textToSpeech?.setSpeechRate(rate.coerceIn(0.5f, 2.0f))
    }

    fun setPitch(pitch: Float) {
        textToSpeech?.setPitch(pitch.coerceIn(0.5f, 2.0f))
    }

    fun speak(sentence: String): Boolean {
        val tts = textToSpeech ?: return false
        if (!isReady) {
            dispatchError("TTS is still initializing.")
            return false
        }
        if (sentence.isBlank()) {
            return false
        }

        val utteranceId = "utterance-${System.currentTimeMillis()}"
        val result = tts.speak(
            sentence,
            TextToSpeech.QUEUE_FLUSH,
            Bundle(),
            utteranceId
        )

        if (result == TextToSpeech.ERROR) {
            dispatchError("Unable to start speech.")
            return false
        }

        return true
    }

    fun stop() {
        textToSpeech?.stop()
    }

    fun shutdown() {
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        isReady = false
        lastReadyInfo = null
    }

    private fun dispatchError(message: String) {
        mainHandler.post { onError?.invoke(message) }
    }

    private fun languageStatusToText(languageResult: Int): String {
        return when (languageResult) {
            TextToSpeech.LANG_AVAILABLE -> "LANG_AVAILABLE"
            TextToSpeech.LANG_COUNTRY_AVAILABLE -> "LANG_COUNTRY_AVAILABLE"
            TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE -> "LANG_COUNTRY_VAR_AVAILABLE"
            TextToSpeech.LANG_MISSING_DATA -> "LANG_MISSING_DATA"
            TextToSpeech.LANG_NOT_SUPPORTED -> "LANG_NOT_SUPPORTED"
            else -> "LANG_UNKNOWN($languageResult)"
        }
    }

    private fun resolvePreferredEnginePackage(): String? {
        return if (isPackageInstalled(GOOGLE_TTS_PACKAGE)) GOOGLE_TTS_PACKAGE else null
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return try {
            @Suppress("DEPRECATION")
            appContext.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    companion object {
        private const val GOOGLE_TTS_PACKAGE = "com.google.android.tts"
    }
}

data class TtsInfo(
    val isReady: Boolean,
    val enginePackage: String,
    val languageStatus: String
)

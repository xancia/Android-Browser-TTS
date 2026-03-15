package com.terum.ttsreader.reader

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.StateFlow

class ReaderViewModel : ViewModel() {
    val uiState: StateFlow<ReaderUiState> = ReaderSessionManager.uiState

    fun onSourceTextChange(text: String) = ReaderSessionManager.onSourceTextChange(text)
    fun onPrepareText() = ReaderSessionManager.onPrepareText()
    fun onPlayPause() = ReaderSessionManager.onPlayPause()
    fun onStop() = ReaderSessionManager.onStop()
    fun onNextSentence() = ReaderSessionManager.onNextSentence()
    fun onPreviousSentence() = ReaderSessionManager.onPreviousSentence()
    fun onSpeechRateChange(rate: Float) = ReaderSessionManager.onSpeechRateChange(rate)
    fun onPitchChange(pitch: Float) = ReaderSessionManager.onPitchChange(pitch)
    fun onSetSleepTimer(minutes: Int) = ReaderSessionManager.onSetSleepTimer(minutes)
    fun onClearSleepTimer() = ReaderSessionManager.onClearSleepTimer()
    fun onLoadCapturedText() = ReaderSessionManager.onLoadCapturedText()
    fun onLoadSharedText(sharedText: String) = ReaderSessionManager.onLoadSharedText(sharedText)
}

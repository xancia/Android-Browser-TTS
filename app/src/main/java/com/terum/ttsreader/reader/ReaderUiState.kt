package com.terum.ttsreader.reader

enum class PlaybackState {
    IDLE,
    PLAYING,
    PAUSED,
    STOPPED,
    ERROR
}

data class ReaderUiState(
    val sourceText: String = "",
    val sourceLabel: String = "",
    val pageTitle: String = "",
    val pageUrl: String = "",
    val sentences: List<String> = emptyList(),
    val currentSentenceIndex: Int = 0,
    val playbackState: PlaybackState = PlaybackState.IDLE,
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val sleepTimerRemainingMs: Long = 0L,
    val statusMessage: String = "",
    val ttsReady: Boolean = false,
    val ttsEnginePackage: String = "unknown",
    val ttsLanguageStatus: String = "unknown"
) {
    val currentSentence: String
        get() = sentences.getOrNull(currentSentenceIndex).orEmpty()
}

package com.terum.ttsreader.accessibility

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object CapturedPageRepository {
    private val _latestCapture = MutableStateFlow(CapturedPageData())
    val latestCapture: StateFlow<CapturedPageData> = _latestCapture.asStateFlow()

    fun update(capture: CapturedPageData) {
        if (capture.text.isNotBlank() && capture != _latestCapture.value) {
            _latestCapture.value = capture
        }
    }
}

data class CapturedPageData(
    val text: String = "",
    val pageTitle: String = "",
    val pageUrl: String = "",
    val capturedAtMs: Long = 0L
)

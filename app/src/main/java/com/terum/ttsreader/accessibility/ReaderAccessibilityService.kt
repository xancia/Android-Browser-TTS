package com.terum.ttsreader.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class ReaderAccessibilityService : AccessibilityService() {
    private val captureScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var captureJob: Job? = null
    private var lastCapturedHash: Int = 0

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val safeEvent = event ?: return
        if (safeEvent.packageName?.toString() != CHROME_PACKAGE) {
            return
        }
        if (safeEvent.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
            safeEvent.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        ) {
            return
        }

        val root = rootInActiveWindow ?: return
        val snapshot = try {
            AccessibilityNodeInfo.obtain(root)
        } finally {
            root.recycle()
        }
        scheduleCapture(snapshot)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        captureJob?.cancel()
        captureScope.cancel()
        super.onDestroy()
    }

    private fun scheduleCapture(snapshot: AccessibilityNodeInfo) {
        captureJob?.cancel()
        captureJob = captureScope.launch {
            try {
                delay(CAPTURE_DEBOUNCE_MS)

                val extracted = AccessibilityTextExtractor.extract(snapshot)
                if (!isUsableExtraction(extracted.text)) {
                    return@launch
                }

                val currentHash = extracted.text.hashCode()
                if (currentHash == lastCapturedHash) {
                    return@launch
                }

                lastCapturedHash = currentHash
                CapturedPageRepository.update(
                    CapturedPageData(
                        text = extracted.text,
                        pageTitle = extracted.pageTitle,
                        pageUrl = extracted.pageUrl,
                        capturedAtMs = SystemClock.elapsedRealtime()
                    )
                )
                Log.d(TAG, "Captured ${extracted.text.length} chars from Chrome accessibility tree.")
            } finally {
                snapshot.recycle()
            }
        }
    }

    private fun isUsableExtraction(text: String): Boolean {
        if (text.isBlank()) {
            return false
        }
        val compact = text.replace(Regex("\\s+"), " ").trim()
        return compact.length >= MIN_CAPTURE_CHARS
    }

    companion object {
        private const val TAG = "ReaderAccessibility"
        private const val CHROME_PACKAGE = "com.android.chrome"
        private const val CAPTURE_DEBOUNCE_MS = 450L
        private const val MIN_CAPTURE_CHARS = 120
    }
}

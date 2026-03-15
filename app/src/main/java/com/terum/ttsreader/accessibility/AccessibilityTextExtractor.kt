package com.terum.ttsreader.accessibility

import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

object AccessibilityTextExtractor {
    fun extract(root: AccessibilityNodeInfo): ExtractionPayload {
        val fragments = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        collectText(root, fragments, seen)

        val pageUrl = fragments.firstOrNull(::isLikelyUrl).orEmpty()
        val titleCandidate = fragments.firstOrNull(::isLikelyTitle).orEmpty()
        val bodyFragments = fragments.filter(::isMeaningfulBodyText)
        val cleanedFragments = SiteCleanupRules.clean(pageUrl, bodyFragments)

        return ExtractionPayload(
            text = cleanedFragments.joinToString(separator = "\n"),
            pageTitle = titleCandidate,
            pageUrl = pageUrl
        )
    }

    private fun collectText(
        node: AccessibilityNodeInfo,
        out: MutableList<String>,
        seen: MutableSet<String>
    ) {
        if (!node.isVisibleToUser) {
            return
        }

        val text = node.text?.toString()?.trim().orEmpty()
        if (text.isNotBlank() && seen.add(text)) {
            out += text
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectText(child, out, seen)
            child.recycle()
        }
    }

    private fun isLikelyUrl(text: String): Boolean {
        val normalized = text.trim().lowercase(Locale.US)
        return normalized.startsWith("http://") ||
            normalized.startsWith("https://") ||
            normalized.startsWith("www.") ||
            ('.' in normalized && '/' in normalized && normalized.count { it == ' ' } == 0)
    }

    private fun isLikelyTitle(text: String): Boolean {
        if (isLikelyUrl(text)) {
            return false
        }
        val normalized = text.trim()
        if (normalized.length !in 8..140) {
            return false
        }
        if (normalized.count { it.isLetterOrDigit() } < 6) {
            return false
        }
        return true
    }

    private fun isMeaningfulBodyText(text: String): Boolean {
        if (text.isBlank()) {
            return false
        }

        val normalized = text.lowercase(Locale.US).trim()
        if (normalized.length < 3) {
            return false
        }
        if (normalized in boilerplateWords) {
            return false
        }
        if (isLikelyUrl(normalized)) {
            return false
        }
        if (normalized.count { it.isLetterOrDigit() } < 3) {
            return false
        }
        return true
    }

    private val boilerplateWords = setOf(
        "menu",
        "search",
        "home",
        "back",
        "forward",
        "refresh",
        "reload",
        "tabs",
        "tab",
        "share",
        "settings",
        "more",
        "open",
        "done",
        "close",
        "cancel"
    )
}

data class ExtractionPayload(
    val text: String,
    val pageTitle: String,
    val pageUrl: String
)

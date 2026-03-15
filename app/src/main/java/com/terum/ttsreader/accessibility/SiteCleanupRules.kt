package com.terum.ttsreader.accessibility

import java.net.URI
import java.util.Locale

object SiteCleanupRules {
    fun clean(pageUrl: String, fragments: List<String>): List<String> {
        if (fragments.isEmpty()) {
            return emptyList()
        }

        val host = parseHost(pageUrl)
        return fragments.filter { fragment ->
            val normalized = fragment.replace(Regex("\\s+"), " ").trim()
            normalized.isNotBlank() &&
                !looksLikeBoilerplate(normalized) &&
                !matchesSiteRule(host, normalized)
        }
    }

    private fun parseHost(pageUrl: String): String {
        if (pageUrl.isBlank()) {
            return ""
        }
        val withScheme = if (pageUrl.startsWith("http://") || pageUrl.startsWith("https://")) {
            pageUrl
        } else {
            "https://$pageUrl"
        }
        return runCatching { URI(withScheme).host.orEmpty().lowercase(Locale.US) }
            .getOrElse { "" }
    }

    private fun looksLikeBoilerplate(text: String): Boolean {
        val normalized = text.lowercase(Locale.US)
        if (normalized in genericExactRules) {
            return true
        }
        if (genericContainsRules.any { normalized.contains(it) }) {
            return true
        }

        val lettersOrDigits = normalized.count { it.isLetterOrDigit() }
        if (lettersOrDigits < 3) {
            return true
        }

        val punctuationOnly = normalized.count { !it.isLetterOrDigit() && !it.isWhitespace() }
        return normalized.length >= 8 && punctuationOnly > (normalized.length * 0.6f)
    }

    private fun matchesSiteRule(host: String, text: String): Boolean {
        if (host.isBlank()) {
            return false
        }
        val normalized = text.lowercase(Locale.US)
        val rules = hostRules.entries.firstOrNull { host.endsWith(it.key) }?.value ?: return false
        return rules.any { normalized.contains(it) }
    }

    private val genericExactRules = setOf(
        "next",
        "previous",
        "next chapter",
        "previous chapter",
        "chapter list",
        "table of contents",
        "comments",
        "comment",
        "close",
        "open",
        "share",
        "login",
        "log in",
        "sign in",
        "register",
        "bookmark"
    )

    private val genericContainsRules = setOf(
        "privacy policy",
        "terms of service",
        "all rights reserved",
        "report chapter",
        "table of contents",
        "next chapter",
        "previous chapter",
        "advertisement",
        "cookie",
        "sign in to",
        "log in to"
    )

    private val hostRules = mapOf(
        "webnovel.com" to setOf(
            "power stone",
            "spirit stone",
            "download webnovel",
            "unlock chapter"
        ),
        "wuxiaworld.com" to setOf(
            "sponsored chapter",
            "join wuxiaworld",
            "wuxiaworld app"
        ),
        "royalroad.com" to setOf(
            "fiction page",
            "follow favorite",
            "report chapter",
            "table of contents"
        ),
        "novelbin.com" to setOf(
            "novel bin",
            "read latest chapters at novelbin"
        )
    )
}

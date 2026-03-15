package com.terum.ttsreader.reader

import java.text.BreakIterator
import java.util.Locale

object SentenceSplitter {
    fun split(rawText: String): List<String> {
        val normalized = rawText.replace(Regex("\\s+"), " ").trim()
        if (normalized.isBlank()) {
            return emptyList()
        }

        val iterator = BreakIterator.getSentenceInstance(Locale.getDefault())
        iterator.setText(normalized)

        val sentences = mutableListOf<String>()
        var start = iterator.first()
        var end = iterator.next()

        while (end != BreakIterator.DONE) {
            val sentence = normalized.substring(start, end).trim()
            if (sentence.isNotEmpty()) {
                sentences += sentence
            }
            start = end
            end = iterator.next()
        }

        return if (sentences.isEmpty()) listOf(normalized) else sentences
    }
}

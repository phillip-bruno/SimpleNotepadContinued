package com.wolfcola.simplenotepadcontinued.text

import java.text.Normalizer
import java.util.Locale

/** Makes text comparable for search: small letters, no accents. "Café" matches "cafe". */
object SearchText {
    const val MAX_WORDS = 6

    private fun fold(c: Char): String {
        if (c.code < 0x80) return c.lowercaseChar().toString()
        return Normalizer.normalize(c.toString(), Normalizer.Form.NFD)
            .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
            .lowercase(Locale.ROOT)
    }

    fun normalize(text: String): String = buildString(text.length) { text.forEach { append(fold(it)) } }

    /** The words of a query. All words must be in the note, in any order. */
    fun words(query: String): List<String> =
        normalize(query).split(' ', '\n', '\t').filter { it.isNotEmpty() }.distinct().take(MAX_WORDS)

    /** Positions of [words] in the original [text], for highlights. The ranges do not overlap. */
    fun findAll(text: String, words: List<String>): List<IntRange> {
        if (words.isEmpty() || text.isEmpty()) return emptyList()
        // One character can become zero or more characters. Keep the source index of each one.
        val folded = StringBuilder(text.length)
        val source = ArrayList<Int>(text.length)
        text.forEachIndexed { i, c -> fold(c).forEach { folded.append(it); source.add(i) } }
        val hits = words.filter { it.isNotEmpty() }.flatMap { w ->
            generateSequence(folded.indexOf(w)) { folded.indexOf(w, it + w.length) }
                .takeWhile { it >= 0 }.map { source[it]..source[it + w.length - 1] }.toList()
        }.sortedBy { it.first }
        val out = mutableListOf<IntRange>()
        for (h in hits) {
            val last = out.lastOrNull()
            if (last != null && h.first <= last.last) out[out.lastIndex] = last.first..maxOf(last.last, h.last) else out += h
        }
        return out
    }
}

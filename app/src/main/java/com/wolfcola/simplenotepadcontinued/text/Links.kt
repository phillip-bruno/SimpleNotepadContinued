package com.wolfcola.simplenotepadcontinued.text

import android.content.Context
import android.net.Uri
import android.text.SpannableString
import android.text.style.URLSpan
import android.text.util.Linkify
import android.view.textclassifier.TextClassificationManager
import android.view.textclassifier.TextClassifier
import android.view.textclassifier.TextLinks

data class TextLink(val start: Int, val end: Int, val url: String)

/** Finds web, email, phone and address links in a read-only note. All work is on the phone. */
object Links {
    /** Do not call this on the main thread: the search for addresses can be slow. */
    fun find(context: Context, text: String): List<TextLink> {
        if (text.isBlank()) return emptyList()
        val spannable = SpannableString(text)
        Linkify.addLinks(spannable, Linkify.WEB_URLS or Linkify.EMAIL_ADDRESSES or Linkify.PHONE_NUMBERS)
        val links = spannable.getSpans(0, text.length, URLSpan::class.java)
            .map { TextLink(spannable.getSpanStart(it), spannable.getSpanEnd(it), it.url) }
        return (links + addresses(context, text).filter { a -> links.none { it.start < a.end && a.start < it.end } }).sortedBy { it.start }
    }

    /** Not every phone can find addresses. Then there are no map links. */
    private fun addresses(context: Context, text: String): List<TextLink> = runCatching {
        val classifier = context.getSystemService(TextClassificationManager::class.java)?.textClassifier ?: return emptyList()
        val config = TextClassifier.EntityConfig.Builder().setIncludedTypes(listOf(TextClassifier.TYPE_ADDRESS)).includeTypesFromTextClassifier(false).build()
        classifier.generateLinks(TextLinks.Request.Builder(text.take(classifier.maxGenerateLinksTextLength)).setEntityConfig(config).build()).links
            .filter { it.entityCount > 0 && it.getEntity(0) == TextClassifier.TYPE_ADDRESS }
            .map { TextLink(it.start, it.end, "geo:0,0?q=" + Uri.encode(text.substring(it.start, it.end))) }
    }.getOrDefault(emptyList())
}

/** Counts for the line below the editor. */
object TextCounts {
    fun words(text: CharSequence): Int {
        var count = 0
        var inWord = false
        for (c in text) { val letter = c.isLetterOrDigit() || (inWord && (c == '\'' || c == '’' || c == '-')); if (letter && !inWord) count++; inWord = letter }
        return count
    }

    /** An emoji is one character for the user, but two or more in memory. */
    fun characters(text: String): Int = text.codePointCount(0, text.length)
}

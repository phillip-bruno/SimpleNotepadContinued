package com.wolfcola.simplenotepadcontinued.transfer

import android.content.Context
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import com.wolfcola.simplenotepadcontinued.data.NoteContent
import com.wolfcola.simplenotepadcontinued.data.db.NoteKind
import java.io.IOException
import java.io.OutputStream

/** One printed page: the lines [first] to [last] of the layout, without [last]. */
data class PrintPage(val first: Int, val last: Int)

/** Prints a note. The print window of Android can also save a PDF file. */
class NotePrinter(private val jobName: String, private val content: NoteContent) : PrintDocumentAdapter() {
    private var layout: StaticLayout? = null
    private var pages = emptyList<PrintPage>()
    private var width = 0
    private var height = 0

    fun print(activity: Context) {
        activity.getSystemService(PrintManager::class.java).print(jobName, this, null)
    }

    override fun onLayout(old: PrintAttributes?, new: PrintAttributes, cancel: CancellationSignal?, callback: LayoutResultCallback, extras: Bundle?) {
        val size = new.mediaSize ?: PrintAttributes.MediaSize.ISO_A4
        // 1 mil = 0.001 inch. 1 PDF point = 1/72 inch.
        val changed = prepare(size.widthMils * 72 / 1000, size.heightMils * 72 / 1000)
        val info = PrintDocumentInfo.Builder("$jobName.pdf").setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(pages.size).build()
        callback.onLayoutFinished(info, changed)
    }

    /** Breaks the text into pages. Returns true if the page size changed. */
    fun prepare(pageWidth: Int, pageHeight: Int): Boolean {
        if (pageWidth == width && pageHeight == height && layout != null) return false
        width = pageWidth
        height = pageHeight
        val text = SpannableStringBuilder()
        if (content.title.isNotBlank()) {
            text.append(content.title.trim())
            text.setSpan(StyleSpan(Typeface.BOLD), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(RelativeSizeSpan(1.4f), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.append("\n\n")
        }
        if (content.kind == NoteKind.NOTE) text.append(content.body)
        else content.items.joinTo(text, "\n") { "${if (it.checked) "☑" else "☐"}  ${it.text}" }
        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { textSize = 11f; color = android.graphics.Color.BLACK }
        val l = StaticLayout.Builder.obtain(text, 0, text.length, paint, width - 2 * MARGIN).setLineSpacing(0f, 1.2f).build()
        layout = l
        pages = buildList {
            var first = 0
            for (line in 0 until l.lineCount) {
                if (line > first && l.getLineBottom(line) - l.getLineTop(first) > height - 2 * MARGIN) { add(PrintPage(first, line)); first = line }
            }
            add(PrintPage(first, l.lineCount))
        }
        return true
    }

    val pageCount: Int get() = pages.size

    /** Returns the ranges of the written pages. */
    fun write(output: OutputStream, include: (Int) -> Boolean = { true }): List<Int> {
        val l = layout ?: return emptyList()
        val pdf = PdfDocument()
        try {
            val written = pages.indices.filter(include)
            written.forEach { i ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(width, height, i + 1).create())
                val top = l.getLineTop(pages[i].first)
                val bottom = l.getLineTop(pages[i].last)
                page.canvas.translate(MARGIN.toFloat(), MARGIN.toFloat() - top)
                page.canvas.clipRect(0, top, width - 2 * MARGIN, bottom)
                l.draw(page.canvas)
                pdf.finishPage(page)
            }
            pdf.writeTo(output)
            return written
        } finally {
            pdf.close()
        }
    }

    override fun onWrite(ranges: Array<out PageRange>, destination: ParcelFileDescriptor, cancel: CancellationSignal?, callback: WriteResultCallback) {
        try {
            val written = ParcelFileDescriptor.AutoCloseOutputStream(destination).use { out ->
                write(out) { page -> ranges.any { page in it.start..it.end } }
            }
            callback.onWriteFinished(written.map { PageRange(it, it) }.toTypedArray())
        } catch (e: IOException) {
            callback.onWriteFailed(e.message)
        }
    }

    private companion object { const val MARGIN = 54 }
}

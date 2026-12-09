package au.com.thesoloserviceprovider.solo

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Exporting a conversation, entirely on the phone: as plain text (to share or email) or as a
 * PDF made with Android's own [PdfDocument]. Nothing is uploaded; the user chooses where it goes.
 */
object ChatExport {
  const val FOOTER = "AI replies can be wrong. Check anything important before you rely on it."

  /** The conversation as plain text: who said what, in order, with any sources. */
  fun text(title: String, messages: List<ChatMessage>, exportedAt: Date, locale: Locale = Locale.getDefault()): String {
    val stamp = SimpleDateFormat("d MMMM yyyy, h:mm a", locale).format(exportedAt)
    val out = StringBuilder()
    out.append("SOLO AI conversation: ").append(title.ifBlank { "New conversation" }).append('\n')
    out.append("Exported ").append(stamp).append("\n\n")
    for (m in messages) {
      if (m.role == Role.USER && m.status == MessageStatus.FAILED) continue
      when (m.role) {
        Role.USER -> out.append("You:\n").append(m.text.trim())
        Role.SOLO -> {
          out.append(if (m.status == MessageStatus.STOPPED) "SOLO AI (stopped):\n" else "SOLO AI:\n")
          out.append(MarkdownText.plain(m.text).trim())
          if (m.sources.isNotEmpty()) {
            out.append("\n\nSources:")
            for (s in m.sources) out.append("\n").append(s.url)
          }
        }
      }
      out.append("\n\n")
    }
    out.append("— \n").append(FOOTER)
    return out.toString()
  }

  /** A safe file name, e.g. "SOLO-AI-Quote-for-Sam-2026-12-08.pdf". */
  fun fileName(title: String, date: Date, extension: String): String {
    val words = title.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').take(40).trim('-')
    val day = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(date)
    return "SOLO-AI-" + (if (words.isEmpty()) "" else "$words-") + day + "." + extension
  }

  // ---- PDF --------------------------------------------------------------------------

  /** A4 in PostScript points. */
  const val PAGE_WIDTH = 595
  const val PAGE_HEIGHT = 842
  const val MARGIN = 48f
  const val FONT_SIZE = 11f
  const val LINE_HEIGHT = 16f

  /**
   * Breaks text into lines no wider than [maxWidth] (as measured by [measure]), keeping the
   * text's own line breaks. A word too long for a line is split.
   */
  fun wrap(text: String, maxWidth: Float, measure: (String) -> Float): List<String> {
    val lines = mutableListOf<String>()
    for (paragraph in text.split('\n')) {
      if (paragraph.isBlank()) { lines.add(""); continue }
      var line = ""
      for (word in paragraph.split(' ').filter { it.isNotEmpty() }) {
        val candidate = if (line.isEmpty()) word else "$line $word"
        if (measure(candidate) <= maxWidth) { line = candidate; continue }
        if (line.isNotEmpty()) lines.add(line)
        var rest = word
        while (measure(rest) > maxWidth && rest.length > 1) {
          var cut = rest.length - 1
          while (cut > 1 && measure(rest.take(cut)) > maxWidth) cut--
          lines.add(rest.take(cut))
          rest = rest.drop(cut)
        }
        line = rest
      }
      lines.add(line)
    }
    return lines
  }

  /** Splits lines into pages of at most [perPage] lines each (always at least one page). */
  fun paginate(lines: List<String>, perPage: Int): List<List<String>> =
    if (lines.isEmpty()) listOf(emptyList()) else lines.chunked(perPage.coerceAtLeast(1))

  val linesPerPage: Int get() = ((PAGE_HEIGHT - 2 * MARGIN) / LINE_HEIGHT).toInt()

  /** One line of text placed on a PDF page. */
  data class Placed(val text: String, val y: Float, val bold: Boolean)

  /**
   * Where every line goes, page by page, with a "Page 1 of 2" footer on each. Speaker labels
   * and the title are bold. Kept apart from [PdfDocument] so it can be unit tested.
   */
  fun layout(text: String, measure: (String) -> Float): List<List<Placed>> {
    val pages = paginate(wrap(text, PAGE_WIDTH - 2 * MARGIN, measure), linesPerPage)
    return pages.mapIndexed { index, lines ->
      val placed = lines.mapIndexed { i, line ->
        val speaker = line == "You:" || line.startsWith("SOLO AI") && line.endsWith(":") || line == "Sources:"
        Placed(line, MARGIN + FONT_SIZE + i * LINE_HEIGHT, speaker || (index == 0 && i == 0))
      }
      placed + Placed("Page ${index + 1} of ${pages.size}", PAGE_HEIGHT - MARGIN / 2, false)
    }
  }

  /** Writes [text] as an A4 PDF. Returns the number of pages. */
  fun writePdf(text: String, out: OutputStream): Int {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = FONT_SIZE; typeface = Typeface.DEFAULT; color = 0xFF1C1C1E.toInt() }
    val bold = Paint(paint).apply { typeface = Typeface.DEFAULT_BOLD }
    val pages = layout(text) { paint.measureText(it) }
    val doc = PdfDocument()
    try {
      pages.forEachIndexed { index, lines ->
        val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, index + 1).create())
        for (line in lines) page.canvas.drawText(line.text, MARGIN, line.y, if (line.bold) bold else paint)
        doc.finishPage(page)
      }
      doc.writeTo(out)
    } finally {
      doc.close()
    }
    return pages.size
  }

  /** Writes the PDF into the app's private cache (shared through the FileProvider). */
  fun writePdfFile(dir: File, name: String, text: String, write: (String, OutputStream) -> Int = ::writePdf): File {
    dir.mkdirs()
    // Only the newest export is kept: older ones are removed.
    dir.listFiles()?.forEach { it.delete() }
    val file = File(dir, name)
    file.outputStream().use { write(text, it) }
    return file
  }
}

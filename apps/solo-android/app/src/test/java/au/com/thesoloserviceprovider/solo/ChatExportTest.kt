package au.com.thesoloserviceprovider.solo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChatExportTest {
  @get:Rule val tmp = TemporaryFolder()

  private val date = Calendar.getInstance(TimeZone.getDefault(), Locale.ROOT).apply {
    clear(); set(2026, Calendar.DECEMBER, 8, 14, 5)
  }.time

  private val messages = listOf(
    ChatMessage("1", Role.USER, "Write a quote for Sam"),
    ChatMessage("2", Role.SOLO, "**Quote** for Sam\n\n- Repaint: $850", sources = listOf(Source("ATO", "https://www.ato.gov.au/gst"))),
    ChatMessage("3", Role.USER, "This one failed", status = MessageStatus.FAILED),
    ChatMessage("4", Role.USER, "Shorter please"),
    ChatMessage("5", Role.SOLO, "Quote for Sam: $850", status = MessageStatus.STOPPED),
  )

  @Test fun plainTextExport() {
    val text = ChatExport.text("Quote for Sam", messages, date, Locale.ENGLISH)
    assertTrue(text.startsWith("SOLO AI conversation: Quote for Sam\nExported 8 December 2026, 2:05 PM\n\n"))
    assertTrue(text.contains("You:\nWrite a quote for Sam\n\nSOLO AI:\n"))
    assertFalse("markdown is removed", text.contains("**"))
    assertTrue(text.contains("Sources:\nhttps://www.ato.gov.au/gst"))
    assertFalse("unsent messages are left out", text.contains("This one failed"))
    assertTrue(text.contains("SOLO AI (stopped):\nQuote for Sam: $850"))
    assertTrue(text.endsWith(ChatExport.FOOTER))
  }

  @Test fun untitledConversation() {
    assertTrue(ChatExport.text(" ", emptyList(), date, Locale.ENGLISH).startsWith("SOLO AI conversation: New conversation\n"))
  }

  @Test fun safeFileNames() {
    assertEquals("SOLO-AI-Quote-for-Sam-2026-12-08.pdf", ChatExport.fileName("Quote for Sam!", date, "pdf"))
    assertEquals("SOLO-AI-2026-12-08.txt", ChatExport.fileName("???", date, "txt"))
    assertTrue(ChatExport.fileName("a".repeat(200), date, "pdf").length < 70)
  }

  @Test fun wrapsLongLinesAndSplitsLongWords() {
    val measure: (String) -> Float = { it.length.toFloat() }
    assertEquals(listOf("aaa bbb", "ccc"), ChatExport.wrap("aaa bbb ccc", 7f, measure))
    assertEquals(listOf("abcde", "fghij", "k"), ChatExport.wrap("abcdefghijk", 5f, measure))
    assertEquals(listOf("one", "", "two"), ChatExport.wrap("one\n\ntwo", 10f, measure))
  }

  @Test fun paginates() {
    assertEquals(1, ChatExport.paginate(emptyList(), 10).size)
    val pages = ChatExport.paginate((1..25).map { "$it" }, 10)
    assertEquals(listOf(10, 10, 5), pages.map { it.size })
    assertTrue(ChatExport.linesPerPage in 40..60)
  }

  // Android's PdfDocument is native code that doesn't run on the JVM, so the page layout is
  // tested here and the PDF itself is checked on a device.
  @Test fun laysOutPagesWithBoldSpeakersAndAFooter() {
    val pages = ChatExport.layout(ChatExport.text("Quote for Sam", messages, date, Locale.ENGLISH)) { it.length * 5f }
    assertEquals(1, pages.size)
    val page = pages[0]
    assertTrue("title is bold", page.first().bold)
    assertTrue(page.first { it.text == "You:" }.bold)
    assertFalse(page.first { it.text == "Write a quote for Sam" }.bold)
    assertEquals(ChatExport.Placed("Page 1 of 1", ChatExport.PAGE_HEIGHT - ChatExport.MARGIN / 2, false), page.last())
    // Lines go down the page without overlapping the footer.
    val ys = page.dropLast(1).map { it.y }
    assertEquals(ys.sorted(), ys)
    assertTrue(ys.last() < ChatExport.PAGE_HEIGHT - ChatExport.MARGIN)
  }

  @Test fun longConversationsRunOverSeveralPages() {
    val long = (1..200).joinToString("\n") { "Line $it" }
    val pages = ChatExport.layout(long) { it.length * 5f }
    assertTrue(pages.size >= 4)
    assertEquals("Page 2 of ${pages.size}", pages[1].last().text)
    assertFalse("only the first page's first line is the title", pages[1].first().bold)
  }

  @Test fun keepsOnlyTheNewestExportFile() {
    val dir = tmp.newFolder("exports")
    val fake: (String, java.io.OutputStream) -> Int = { text, out -> out.write(text.toByteArray()); 1 }
    ChatExport.writePdfFile(dir, "old.pdf", "old", fake)
    val file = ChatExport.writePdfFile(dir, "new.pdf", "new", fake)
    assertEquals(listOf("new.pdf"), dir.listFiles()!!.map { it.name })
    assertTrue(file.length() > 0)
  }
}

package au.com.thesoloserviceprovider.solo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextTest {
  @Test fun markdownSymbolsAreNotReadOut() {
    assertEquals("Here is your plan.", SpeechText.clean("Here is **your plan**."))
    assertEquals("A really important old step.", SpeechText.clean("A _really_ *important* ~~old~~ step."))
    assertEquals("Use the snake_case name.", SpeechText.clean("Use the `snake_case` name."))
  }

  @Test fun headingsAndBulletListsBecomeSentences() {
    val reply = "## Your week\n- **Monday**: quotes\n- Friday: invoices\n1. Call Sam\n2. Email Jo!"
    assertEquals("Your week. Monday: quotes. Friday: invoices. Call Sam. Email Jo!", SpeechText.clean(reply))
  }

  @Test fun linksAreReferredToTheChat() {
    assertEquals("See the ATO guide for the details.",
      SpeechText.clean("See the [ATO guide](https://www.ato.gov.au/business) for the details."))
    assertEquals("Book here: the link in the chat.", SpeechText.clean("Book here: https://example.com/book?x=1."))
    assertEquals("Visit the link in the chat today.", SpeechText.clean("Visit www.example.com.au today."))
  }

  @Test fun codeBlocksAreNotReadOut() {
    val reply = "Add this:\n```kotlin\nval x = 1\nprintln(x)\n```\n```\nmore()\n```\nThen run it."
    assertEquals("Add this: ${SpeechText.CODE} Then run it.", SpeechText.clean(reply))
    // An unfinished block (still streaming) is skipped too.
    assertEquals("Try: ${SpeechText.CODE}", SpeechText.clean("Try:\n```js\nconsole.log(1)"))
  }

  @Test fun citationMarkersAndEmojiAreDropped() {
    assertEquals("Rates rose in May.", SpeechText.clean("Rates rose in May [1][2]."))
    assertEquals("GST is 10 percent.", SpeechText.clean("GST is 10 percent [3, 4]. 🚀✨"))
    assertEquals("Nice work!", SpeechText.clean("Nice work! 👍🏽"))
    val cleaned = SpeechText.clean("> Tip ✅ done")
    assertEquals("Tip done.", cleaned)
  }

  @Test fun quotesRulesAndTablesReadCleanly() {
    val reply = "> Keep it short\n\n---\n| Item | Price |\n|---|---|\n| Logo | \$300 |"
    val spoken = SpeechText.clean(reply)
    assertEquals("Keep it short. Item, Price. Logo, \$300.", spoken)
    assertFalse(spoken.contains("|"))
  }

  @Test fun ordinaryTextIsLeftAlone() {
    val text = "It's 25°C on the Gold Coast, and 3 x 4 = 12."
    assertEquals(text, SpeechText.clean(text))
    assertTrue(SpeechText.clean("").isEmpty())
  }

  @Test fun writtenShorthandIsSaidTheWayAPersonWould() {
    assertEquals("Labour is $95 an hour, about 3 hours, including GST.",
      SpeechText.clean("Labour is A$95/hr, approx. 3 hours, incl. GST."))
    assertEquals("Website Care is $79 a month, for example updates and so on.",
      SpeechText.clean("Website Care is A$79/mo, e.g. updates etc."))
  }
}

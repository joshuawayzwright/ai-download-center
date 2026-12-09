package au.com.thesoloserviceprovider.solo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoleTraderToolsTest {
  @Test fun everyTemplateHasAKeyFieldsAndAnAsk() {
    assertEquals(listOf("quote", "invoice", "follow_up", "job_notes"), ToolTemplate.entries.map { it.key })
    for (t in ToolTemplate.entries) {
      assertTrue(t.fields.isNotEmpty())
      assertTrue(t.prompt(emptyMap()).isNotBlank())
      assertEquals(t, ToolTemplate.fromKey(t.key))
    }
    assertNull(ToolTemplate.fromKey("nope"))
    assertNull(ToolTemplate.fromKey(null))
  }

  @Test fun detailsFollowTheAskAndBlanksAreLeftOut() {
    val p = ToolTemplate.QUOTE.prompt(mapOf("client" to " Sam Lee ", "job" to "Repaint the bathroom", "price" to "  "))
    assertTrue(p.startsWith("Write a clear, professional quote"))
    assertTrue(p.contains("\n\nClient name: Sam Lee\nThe job: Repaint the bathroom"))
    assertFalse(p.contains("Price:"))
    assertFalse(p.contains("Timing and terms:"))
  }

  @Test fun hasDetailsOnlyWhenSomethingIsFilledIn() {
    assertFalse(ToolTemplate.INVOICE.hasDetails(emptyMap()))
    assertFalse(ToolTemplate.INVOICE.hasDetails(mapOf("client" to "  ")))
    assertTrue(ToolTemplate.INVOICE.hasDetails(mapOf("amount" to "$850")))
  }

  @Test fun alwaysFitsInOneMessage() {
    val long = "word ".repeat(1000)
    val p = ToolTemplate.JOB_NOTES.prompt(mapOf("notes" to long))
    assertTrue(p.length <= Conversation.MAX_CHARS)
    assertTrue(p.endsWith("…"))
    assertTrue(p.startsWith("Turn my rough job notes"))
  }

  @Test fun examplePromptsAreShortAndPlain() {
    assertTrue(ExamplePrompts.ALL.size >= 3)
    for (e in ExamplePrompts.ALL) assertTrue(e, e.length in 10..80)
  }
}

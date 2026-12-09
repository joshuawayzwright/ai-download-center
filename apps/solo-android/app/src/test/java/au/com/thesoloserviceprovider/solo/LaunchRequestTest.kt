package au.com.thesoloserviceprovider.solo

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LaunchRequestTest {
  @Test fun sharedPlainTextFillsANewChat() {
    assertEquals(LaunchRequest.SharedText("Can you quote this job?"),
      LaunchRequest.parse(Intent.ACTION_SEND, "text/plain", "  Can you quote this job?  ", null))
  }

  @Test fun theSubjectGoesAboveTheTextUnlessItRepeats() {
    assertEquals("Leak in Unit 4\n\nThe tap drips.", LaunchRequest.sharedText("The tap drips.", "Leak in Unit 4"))
    assertEquals("Leak in Unit 4: the tap drips.", LaunchRequest.sharedText("Leak in Unit 4: the tap drips.", "Leak in Unit 4"))
    assertEquals("Only a subject", LaunchRequest.sharedText(null, "Only a subject"))
  }

  @Test fun nothingToShareIsIgnored() {
    assertNull(LaunchRequest.parse(Intent.ACTION_SEND, "text/plain", "   ", null))
    assertNull(LaunchRequest.parse(Intent.ACTION_SEND, "text/plain", null, null))
    assertNull(LaunchRequest.parse(Intent.ACTION_SEND, "image/png", "caption", null))
    assertNull(LaunchRequest.parse(Intent.ACTION_SEND, null, "text", null))
    assertNull(LaunchRequest.parse(Intent.ACTION_MAIN, null, null, null))
    assertNull(LaunchRequest.parse(null, null, null, null))
    assertNull(LaunchRequest.from(null))
  }

  @Test fun longTextIsCutToOneMessage() {
    val text = LaunchRequest.sharedText("x".repeat(5000), null)!!
    assertEquals(Conversation.MAX_CHARS, text.length)
    assertTrue(text.endsWith("…"))
  }

  @Test fun widgetShortcutAndReminderActions() {
    assertEquals(LaunchRequest.NewChat, LaunchRequest.parse(LaunchRequest.ACTION_NEW_CHAT, null, null, null))
    assertEquals(LaunchRequest.Voice, LaunchRequest.parse(LaunchRequest.ACTION_VOICE, null, null, null))
    assertEquals(LaunchRequest.OpenThread("t1"), LaunchRequest.parse(LaunchRequest.ACTION_OPEN_THREAD, null, null, null, "t1"))
  }

  @Test fun readsARealIntent() {
    val intent = Intent(Intent.ACTION_SEND).setType("text/plain")
      .putExtra(Intent.EXTRA_TEXT, "Hello").putExtra(Intent.EXTRA_SUBJECT, "Job")
    assertEquals(LaunchRequest.SharedText("Job\n\nHello"), LaunchRequest.from(intent))
    val open = Intent(LaunchRequest.ACTION_OPEN_THREAD).putExtra(LaunchRequest.EXTRA_THREAD, "abc")
    assertEquals(LaunchRequest.OpenThread("abc"), LaunchRequest.from(open))
  }
}

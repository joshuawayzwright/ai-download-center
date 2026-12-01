package au.com.thesoloserviceprovider.solo

import android.speech.SpeechRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePolicyTest {
  @Test fun stopWordsEndVoiceChat() {
    for (heard in listOf("stop", "Stop.", "  STOP listening ", "Goodbye!", "that's all", "end voice chat")) {
      assertTrue(heard, VoicePolicy.isStopCommand(heard))
    }
  }

  @Test fun questionsThatMentionStopAreSentToSolo() {
    for (heard in listOf("how do I stop late payments", "stop the 3pm booking", "what time do shops end today")) {
      assertFalse(heard, VoicePolicy.isStopCommand(heard))
    }
  }

  @Test fun listensAgainAfterOneSilenceThenPauses() {
    assertTrue(VoicePolicy.listenAgainAfterSilence(1))
    assertFalse(VoicePolicy.listenAgainAfterSilence(2))
    assertFalse(VoicePolicy.listenAgainAfterSilence(5))
  }

  @Test fun aReplyWithAConfirmCardAlwaysPausesAndNeverSpeaksOrListens() {
    assertEquals(VoicePolicy.AfterReply.PAUSE_FOR_CONFIRM, VoicePolicy.afterReply(true, "Shall I add the booking?"))
    assertEquals(VoicePolicy.AfterReply.PAUSE_FOR_CONFIRM, VoicePolicy.afterReply(true, ""))
  }

  @Test fun aPlainReplyIsReadAloudAndAnEmptyOneListensAgain() {
    assertEquals(VoicePolicy.AfterReply.SPEAK, VoicePolicy.afterReply(false, "Here's your week."))
    assertEquals(VoicePolicy.AfterReply.LISTEN, VoicePolicy.afterReply(false, "  "))
  }

  @Test fun silenceIsNotAnErrorButAMissingPermissionIs() {
    assertNull(VoicePolicy.errorMessage(SpeechRecognizer.ERROR_NO_MATCH))
    assertNull(VoicePolicy.errorMessage(SpeechRecognizer.ERROR_SPEECH_TIMEOUT))
    val permission = VoicePolicy.errorMessage(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS)
    assertNotNull(permission)
    assertTrue(permission!!.contains("microphone"))
    assertNotNull(VoicePolicy.errorMessage(SpeechRecognizer.ERROR_NETWORK))
  }
}

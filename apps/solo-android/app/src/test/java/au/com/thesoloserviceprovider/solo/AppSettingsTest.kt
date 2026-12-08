package au.com.thesoloserviceprovider.solo

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppSettingsTest {
  private fun prefs() = RuntimeEnvironment.getApplication()
    .getSharedPreferences("settings_test_" + java.util.UUID.randomUUID(), Context.MODE_PRIVATE)

  @Test fun defaultsKeepTheDarkLookAskBeforeDeletingAndSoundProfessional() {
    val settings = SettingsStore(prefs())
    assertEquals(ThemeMode.DARK, settings.theme)
    assertTrue(settings.confirmDelete)
    assertEquals(VoiceStyle.PROFESSIONAL, settings.voiceStyle)
    assertEquals(SpeechSpeed.NORMAL, settings.speechSpeed)
  }

  @Test fun everySettingIsSavedOnThePhone() {
    val prefs = prefs()
    SettingsStore(prefs).apply {
      theme = ThemeMode.LIGHT
      confirmDelete = false
      voiceStyle = VoiceStyle.FRIENDLY
      speechSpeed = SpeechSpeed.FASTER
    }
    val again = SettingsStore(prefs)
    assertEquals(ThemeMode.LIGHT, again.theme)
    assertFalse(again.confirmDelete)
    assertEquals(VoiceStyle.FRIENDLY, again.voiceStyle)
    assertEquals(SpeechSpeed.FASTER, again.speechSpeed)
    assertEquals("light", prefs.getString("theme", null))
  }

  @Test fun themeChoiceMapsToLightOrDark() {
    assertTrue(ThemeMode.SYSTEM.isDark(systemDark = true))
    assertFalse(ThemeMode.SYSTEM.isDark(systemDark = false))
    assertFalse(ThemeMode.LIGHT.isDark(systemDark = true))
    assertTrue(ThemeMode.DARK.isDark(systemDark = false))
  }

  @Test fun unknownOrMissingValuesFallBackToTheDefaults() {
    assertEquals(ThemeMode.DARK, ThemeMode.fromKey(null))
    assertEquals(ThemeMode.DARK, ThemeMode.fromKey("sepia"))
    assertEquals(ThemeMode.SYSTEM, ThemeMode.fromKey("system"))
    assertEquals(VoiceStyle.PROFESSIONAL, VoiceStyle.fromKey("robot"))
    assertEquals(SpeechSpeed.NORMAL, SpeechSpeed.fromKey(null))
  }

  @Test fun professionalIsNeutralAndMeasuredFriendlyIsWarmer() {
    val pro = SpeechParams.of(VoiceStyle.PROFESSIONAL, SpeechSpeed.NORMAL)
    assertEquals(1.0f, pro.pitch, 0.001f)
    assertEquals(0.95f, pro.rate, 0.001f)
    assertTrue(VoiceStyle.PROFESSIONAL.preview.startsWith("Hello, I'm SOLO, your business assistant."))
    val friendly = SpeechParams.of(VoiceStyle.FRIENDLY, SpeechSpeed.NORMAL)
    assertEquals(0.9f, friendly.pitch, 0.001f)
    assertEquals(1.0f, friendly.rate, 0.001f)
    assertTrue(VoiceStyle.FRIENDLY.preview.startsWith("Hi, I'm SOLO."))
    // No slang in either style.
    for (style in VoiceStyle.entries) assertFalse(style.preview, style.preview.contains("G'day"))
  }

  @Test fun speakingSpeedScalesTheStylesPace() {
    val slower = SpeechParams.of(VoiceStyle.PROFESSIONAL, SpeechSpeed.SLOWER).rate
    val normal = SpeechParams.of(VoiceStyle.PROFESSIONAL, SpeechSpeed.NORMAL).rate
    val faster = SpeechParams.of(VoiceStyle.PROFESSIONAL, SpeechSpeed.FASTER).rate
    assertTrue(slower < normal && normal < faster)
    // Speed never changes the pitch.
    assertEquals(1.0f, SpeechParams.of(VoiceStyle.PROFESSIONAL, SpeechSpeed.FASTER).pitch, 0.001f)
  }
}

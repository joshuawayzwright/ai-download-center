package au.com.thesoloserviceprovider.solo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class VoiceCatalogTest {
  private val au = Locale("en", "AU")
  private val phone = listOf(
    Triple("en-au-x-afa-local", au, false),
    Triple("en-au-x-aub-local", au, false),
    Triple("en-au-x-aub-network", au, true),
    Triple("en-gb-x-rjs-local", Locale.UK, false),
    Triple("en-us-x-sfg-local", Locale.US, false),
    Triple("fr-fr-x-frb-local", Locale.FRANCE, false),
  )

  @Test fun maleAustralianVoiceComesFirstAndIsTheDefault() {
    val options = VoiceCatalog.options(phone)
    assertEquals("en-au-x-aub-local", options.first().name)
    assertEquals("Australian male 1", options.first().label)
    assertEquals("en-au-x-aub-local", VoiceCatalog.choose(options, null)?.name)
  }

  @Test fun eachVoiceIsListedOnceEnglishOnlyAndPrefersTheOnPhoneCopyAtEqualQuality() {
    val names = VoiceCatalog.options(phone).map { it.name }
    assertEquals(4, names.size)
    assertTrue("en-au-x-aub-network" !in names)
    assertTrue(names.none { it.startsWith("fr-") })
  }

  @Test fun aSavedVoiceWinsWhileThePhoneStillHasIt() {
    val options = VoiceCatalog.options(phone)
    assertEquals("en-us-x-sfg-local", VoiceCatalog.choose(options, "en-us-x-sfg-local")?.name)
    assertEquals("en-au-x-aub-local", VoiceCatalog.choose(options, "a-voice-that-was-removed")?.name)
  }

  @Test fun unknownVoicesAreNotGuessedToBeMale() {
    assertFalse(VoiceCatalog.isMale("en-au-language"))
    assertNull(VoiceCatalog.choose(VoiceCatalog.options(listOf(Triple("en-us-language", Locale.US, false))), null))
  }

  @Test fun higherQualityVoicesComeFirstAndAreLabelled() {
    val voices = listOf(
      VoiceInfo("en-au-x-aud-local", au, false, quality = VoiceCatalog.QUALITY_NORMAL),
      VoiceInfo("en-au-x-aub-local", au, false, quality = VoiceCatalog.QUALITY_VERY_HIGH),
      VoiceInfo("en-gb-x-rjs-local", Locale.UK, false, quality = VoiceCatalog.QUALITY_HIGH),
      VoiceInfo("en-au-x-afa-local", au, false, quality = VoiceCatalog.QUALITY_HIGH),
    )
    val options = VoiceCatalog.options(voices)
    // Male Australian voices still come first; the best of them leads and is the default.
    assertEquals(listOf("en-au-x-aub-local", "en-au-x-aud-local", "en-gb-x-rjs-local", "en-au-x-afa-local"), options.map { it.name })
    assertEquals("Australian male 1 · Very high quality", options[0].label)
    assertEquals("Australian male 2", options[1].label)
    assertEquals("British male 1 · High quality", options[2].label)
    assertEquals("Australian voice 1 · High quality", options[3].label)
    assertEquals("en-au-x-aub-local", VoiceCatalog.choose(options, null)?.name)
  }

  @Test fun theNaturalOnlineCopyIsUsedWhenItSoundsBetter() {
    val options = VoiceCatalog.options(listOf(
      VoiceInfo("en-au-x-aub-network", au, true, quality = VoiceCatalog.QUALITY_VERY_HIGH, latency = 400),
      VoiceInfo("en-au-x-aub-local", au, false, quality = VoiceCatalog.QUALITY_HIGH),
    ))
    assertEquals(listOf("en-au-x-aub-network"), options.map { it.name })
    assertEquals("Australian male 1 · Very high quality (natural, uses internet)", options.single().label)
  }

  @Test fun offlineTheOnPhoneCopyOfTheSameVoiceIsUsed() {
    val voices = listOf(
      VoiceInfo("en-au-x-aub-network", au, true, quality = VoiceCatalog.QUALITY_VERY_HIGH),
      VoiceInfo("en-au-x-aub-local", au, false, quality = VoiceCatalog.QUALITY_HIGH),
      VoiceInfo("en-au-x-aud-local", au, false, quality = VoiceCatalog.QUALITY_VERY_HIGH),
      VoiceInfo("en-gb-x-gbb-network", Locale.UK, true, quality = VoiceCatalog.QUALITY_VERY_HIGH),
    )
    assertEquals("en-au-x-aub-network", VoiceCatalog.reachable("en-au-x-aub-network", voices, online = true))
    assertEquals("en-au-x-aub-local", VoiceCatalog.reachable("en-au-x-aub-network", voices, online = false))
    // A voice with no on-phone copy stays chosen; the engine reports the error if it can't speak.
    assertEquals("en-gb-x-gbb-network", VoiceCatalog.reachable("en-gb-x-gbb-network", voices, online = false))
    assertEquals("en-au-x-aud-local", VoiceCatalog.reachable("en-au-x-aud-local", voices, online = false))
  }
}

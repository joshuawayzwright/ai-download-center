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

  @Test fun eachVoiceIsListedOnceEnglishOnlyAndPrefersTheOnPhoneCopy() {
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
}

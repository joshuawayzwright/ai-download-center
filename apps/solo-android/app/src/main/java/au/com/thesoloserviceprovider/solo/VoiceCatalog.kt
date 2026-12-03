package au.com.thesoloserviceprovider.solo

import java.util.Locale

/** A read-aloud voice on this phone that SOLO can use. */
data class VoiceOption(val name: String, val label: String, val male: Boolean, val needsInternet: Boolean)

/**
 * Picks and labels the phone's English text-to-speech voices. Android doesn't say whether a
 * voice is male or female, so known Google voice codes are used; anything else is unlabelled.
 */
object VoiceCatalog {
  /** Slightly deeper than the engine default, for a warmer male sound. 1.0 is normal. */
  const val PITCH = 0.9f
  const val RATE = 1.0f
  const val PREVIEW = "G'day, I'm SOLO. What are we working on today?"

  // Google text-to-speech voice codes that are male (for example "en-au-x-aub-local").
  private val MALE_CODES = setOf("aub", "aud", "gbb", "gbd", "rjs", "iob", "iom", "tpd")
  private val COUNTRY = mapOf("AU" to "Australian", "GB" to "British", "US" to "American", "IN" to "Indian",
    "NZ" to "New Zealand", "IE" to "Irish", "ZA" to "South African", "CA" to "Canadian")
  private val ORDER = listOf("AU", "NZ", "GB", "IE", "US", "CA", "ZA", "IN")

  /** The voice code inside a Google voice name, e.g. "aub" in "en-au-x-aub-network". */
  fun code(name: String): String? = Regex("-x-([a-z]{3})").find(name.lowercase(Locale.ROOT))?.groupValues?.get(1)

  fun isMale(name: String): Boolean = code(name) in MALE_CODES

  /** Builds the list shown in Settings: English voices only, male Australian first. */
  fun options(voices: List<Triple<String, Locale, Boolean>>): List<VoiceOption> {
    val english = voices.filter { it.second.language == "en" }
    // Each voice often comes twice (on the phone and online). Keep one, preferring on the phone.
    val unique = english.groupBy { code(it.first) ?: it.first }.map { (_, same) -> same.minBy { if (it.third) 1 else 0 } }
    val numbered = mutableMapOf<String, Int>()
    return unique
      .sortedWith(compareBy({ !isMale(it.first) }, { ORDER.indexOf(it.second.country).let { i -> if (i < 0) 99 else i } }, { it.first }))
      .map { (name, locale, internet) ->
        val country = COUNTRY[locale.country] ?: "English"
        val male = isMale(name)
        val n = numbered.merge("$country$male", 1, Int::plus)!!
        val label = "$country ${if (male) "male" else "voice"} $n" + if (internet) " (needs internet)" else ""
        VoiceOption(name, label, male, internet)
      }
  }

  /** The saved voice if the phone still has it, otherwise the first male voice, otherwise none. */
  fun choose(options: List<VoiceOption>, saved: String?): VoiceOption? =
    options.firstOrNull { it.name == saved } ?: options.firstOrNull { it.male }
}

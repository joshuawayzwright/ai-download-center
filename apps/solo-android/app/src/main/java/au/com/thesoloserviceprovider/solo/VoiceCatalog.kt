package au.com.thesoloserviceprovider.solo

import java.util.Locale

/** A read-aloud voice on this phone that SOLO can use. */
data class VoiceOption(
  val name: String,
  val label: String,
  val male: Boolean,
  val needsInternet: Boolean,
  val quality: Int = VoiceCatalog.QUALITY_NORMAL,
)

/** What the phone's text-to-speech engine says about one voice (android.speech.tts.Voice). */
data class VoiceInfo(
  val name: String,
  val locale: Locale,
  val needsInternet: Boolean,
  val quality: Int = VoiceCatalog.QUALITY_NORMAL,
  val latency: Int = VoiceCatalog.LATENCY_NORMAL,
)

/**
 * Picks and labels the phone's English text-to-speech voices. Android doesn't say whether a
 * voice is male or female, so known Google voice codes are used; anything else is unlabelled.
 * Higher-quality voices come first. Google's online voices are its natural-sounding ones, so when a
 * voice exists both online and on the phone, the better-sounding copy is listed, and [reachable]
 * swaps in the on-phone copy while the phone has no internet.
 */
object VoiceCatalog {
  // The same values as android.speech.tts.Voice, kept here so this stays plain, testable Kotlin.
  const val QUALITY_VERY_HIGH = 500
  const val QUALITY_HIGH = 400
  const val QUALITY_NORMAL = 300
  const val LATENCY_NORMAL = 300

  // Google text-to-speech voice codes that are male (for example "en-au-x-aub-local").
  private val MALE_CODES = setOf("aub", "aud", "gbb", "gbd", "rjs", "iob", "iom", "tpd")
  private val COUNTRY = mapOf("AU" to "Australian", "GB" to "British", "US" to "American", "IN" to "Indian",
    "NZ" to "New Zealand", "IE" to "Irish", "ZA" to "South African", "CA" to "Canadian")
  private val ORDER = listOf("AU", "NZ", "GB", "IE", "US", "CA", "ZA", "IN")

  /** The voice code inside a Google voice name, e.g. "aub" in "en-au-x-aub-network". */
  fun code(name: String): String? = Regex("-x-([a-z]{3})").find(name.lowercase(Locale.ROOT))?.groupValues?.get(1)

  fun isMale(name: String): Boolean = code(name) in MALE_CODES

  fun qualityLabel(quality: Int): String? = when {
    quality >= QUALITY_VERY_HIGH -> "Very high quality"
    quality >= QUALITY_HIGH -> "High quality"
    else -> null
  }

  /** Name, locale and whether it needs the internet; quality and latency unknown (normal). */
  @JvmName("optionsOf")
  fun options(voices: List<Triple<String, Locale, Boolean>>): List<VoiceOption> =
    options(voices.map { VoiceInfo(it.first, it.second, it.third) })

  /** Builds the list shown in Settings: English voices only, male Australian first, best quality first. */
  fun options(voices: List<VoiceInfo>): List<VoiceOption> {
    val english = voices.filter { it.locale.language == "en" }
    // Each voice often comes twice (on the phone and online). Keep one: the higher quality first
    // (Google's online copy is usually the natural one), then the on-phone copy, then the lower latency.
    val unique = english.groupBy { code(it.name) ?: it.name }
      .map { (_, same) -> same.sortedWith(compareBy({ -it.quality }, { it.needsInternet }, { it.latency })).first() }
    val numbered = mutableMapOf<String, Int>()
    return unique
      .sortedWith(compareBy(
        { !isMale(it.name) },
        { ORDER.indexOf(it.locale.country).let { i -> if (i < 0) 99 else i } },
        { -it.quality },
        { it.needsInternet },
        { it.latency },
        { it.name },
      ))
      .map { v ->
        val country = COUNTRY[v.locale.country] ?: "English"
        val male = isMale(v.name)
        val n = numbered.merge("$country$male", 1, Int::plus)!!
        val label = "$country ${if (male) "male" else "voice"} $n" +
          (qualityLabel(v.quality)?.let { " · $it" } ?: "") +
          if (v.needsInternet) " (natural, uses internet)" else ""
        VoiceOption(v.name, label, male, v.needsInternet, v.quality)
      }
  }

  /**
   * The voice to use right now for the chosen one: the chosen voice itself, unless it needs the
   * internet and the phone is offline, in which case its on-phone copy (same voice code), if any.
   */
  fun reachable(chosen: String, voices: List<VoiceInfo>, online: Boolean): String {
    val picked = voices.firstOrNull { it.name == chosen } ?: return chosen
    if (online || !picked.needsInternet) return chosen
    val voiceCode = code(chosen) ?: return chosen
    return voices.filter { !it.needsInternet && code(it.name) == voiceCode && it.locale == picked.locale }
      .maxByOrNull { it.quality }?.name ?: chosen
  }

  /** The saved voice if the phone still has it, otherwise the first male voice, otherwise none. */
  fun choose(options: List<VoiceOption>, saved: String?): VoiceOption? =
    options.firstOrNull { it.name == saved } ?: options.firstOrNull { it.male }
}

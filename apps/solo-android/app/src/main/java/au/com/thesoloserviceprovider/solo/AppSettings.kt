package au.com.thesoloserviceprovider.solo

import android.content.SharedPreferences

/** Settings › Appearance. Dark is the default, so people updating keep the look they know. */
enum class ThemeMode(val key: String, val label: String) {
  SYSTEM("system", "System default"),
  LIGHT("light", "Light"),
  DARK("dark", "Dark");

  /** Whether to draw the dark theme, given whether the phone itself is in dark mode. */
  fun isDark(systemDark: Boolean): Boolean = when (this) {
    SYSTEM -> systemDark
    LIGHT -> false
    DARK -> true
  }

  companion object {
    val DEFAULT = DARK
    fun fromKey(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: DEFAULT
  }
}

/**
 * How SOLO sounds when it reads aloud. Professional is the default: the engine's natural pitch,
 * a measured pace and a neutral business greeting. Friendly is a warmer, more relaxed delivery (slightly lower pitch, everyday pace).
 */
enum class VoiceStyle(val key: String, val label: String, val pitch: Float, val rate: Float, val preview: String) {
  PROFESSIONAL("professional", "Professional", 1.0f, 0.95f,
    "Hello, I'm SOLO, your business assistant. How can I help today?"),
  FRIENDLY("friendly", "Friendly", 0.9f, 1.0f,
    "Hi, I'm SOLO. What would you like to work on today?");

  companion object {
    val DEFAULT = PROFESSIONAL
    fun fromKey(key: String?): VoiceStyle = entries.firstOrNull { it.key == key } ?: DEFAULT
  }
}

/** Settings › Voice › Speaking speed, applied on top of the voice style's own pace. */
enum class SpeechSpeed(val key: String, val label: String, val factor: Float) {
  SLOWER("slower", "Slower", 0.85f),
  NORMAL("normal", "Normal", 1.0f),
  FASTER("faster", "Faster", 1.15f);

  companion object {
    val DEFAULT = NORMAL
    fun fromKey(key: String?): SpeechSpeed = entries.firstOrNull { it.key == key } ?: DEFAULT
  }
}

/** The text-to-speech pitch and rate for a voice style at a speaking speed. */
data class SpeechParams(val pitch: Float, val rate: Float) {
  companion object {
    fun of(style: VoiceStyle, speed: SpeechSpeed) = SpeechParams(style.pitch, style.rate * speed.factor)
  }
}

/**
 * The app's own settings, kept on this phone only (app-private SharedPreferences). Nothing here
 * is sent anywhere.
 */
class SettingsStore(private val prefs: SharedPreferences) {
  companion object {
    const val FILE = "solo_settings"
    private const val THEME = "theme"
    private const val CONFIRM_DELETE = "confirm_delete"
    private const val VOICE_STYLE = "voice_style"
    private const val SPEECH_SPEED = "speech_speed"
  }

  var theme: ThemeMode
    get() = ThemeMode.fromKey(prefs.getString(THEME, null))
    set(value) { prefs.edit().putString(THEME, value.key).apply() }

  /** "Ask before deleting a chat". On unless the user turns it off. */
  var confirmDelete: Boolean
    get() = prefs.getBoolean(CONFIRM_DELETE, true)
    set(value) { prefs.edit().putBoolean(CONFIRM_DELETE, value).apply() }

  var voiceStyle: VoiceStyle
    get() = VoiceStyle.fromKey(prefs.getString(VOICE_STYLE, null))
    set(value) { prefs.edit().putString(VOICE_STYLE, value.key).apply() }

  var speechSpeed: SpeechSpeed
    get() = SpeechSpeed.fromKey(prefs.getString(SPEECH_SPEED, null))
    set(value) { prefs.edit().putString(SPEECH_SPEED, value.key).apply() }
}

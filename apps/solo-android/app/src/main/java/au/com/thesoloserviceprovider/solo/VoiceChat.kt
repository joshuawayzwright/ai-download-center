package au.com.thesoloserviceprovider.solo

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/** Pure rules for hands-free voice chat, kept separate so they can be unit tested. */
object VoicePolicy {
  /** Silences in a row before voice chat pauses instead of listening again. */
  const val MAX_SILENCES = 2

  private val STOP_WORDS = setOf(
    "stop", "stop listening", "stop talking", "end", "end voice", "end voice chat",
    "goodbye", "bye", "that's all", "thats all", "that is all", "cancel",
  )

  /** True when what was heard means "end voice chat" rather than a question for SOLO. */
  fun isStopCommand(heard: String): Boolean {
    val words = heard.lowercase(Locale.ROOT).replace(Regex("[^a-z' ]"), " ").trim().replace(Regex("\\s+"), " ")
    return words in STOP_WORDS
  }

  /** After a silence or a missed word: listen again, or pause once it keeps happening. */
  fun listenAgainAfterSilence(silencesInARow: Int): Boolean = silencesInARow < MAX_SILENCES

  enum class AfterReply { SPEAK, PAUSE_FOR_CONFIRM, LISTEN }

  /**
   * What to do once SOLO has replied. A reply with a Confirm card always pauses: voice chat
   * never confirms anything, so nothing changes until the user taps the card.
   */
  fun afterReply(hasConfirmCards: Boolean, spokenText: String): AfterReply = when {
    hasConfirmCards -> AfterReply.PAUSE_FOR_CONFIRM
    spokenText.isBlank() -> AfterReply.LISTEN
    else -> AfterReply.SPEAK
  }

  /** Plain-English message for a speech service error code, or null for "nothing heard". */
  fun errorMessage(code: Int): String? = when (code) {
    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
      "Voice chat needs the microphone. Allow it in Settings › Apps › SOLO AI › Permissions."
    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
      "Voice chat couldn't reach your phone's speech service. Check your connection, then tap Talk."
    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Your phone's speech service is busy. Tap Talk to try again."
    SpeechRecognizer.ERROR_AUDIO -> "Your microphone isn't available right now. Tap Talk to try again."
    else -> "Voice chat paused. Tap Talk to try again."
  }
}

/**
 * Listens with the phone's own speech service inside the app: no Google pop-up. The app
 * never stores audio; the speech service turns it into words and SOLO only receives the words.
 * Create, use and release on the main thread.
 */
class VoiceListener(private val context: Context, private val events: Events) {
  interface Events {
    fun onPartial(text: String)
    fun onHeard(text: String)
    /** Silence, or speech the service couldn't make out. */
    fun onNothingHeard()
    fun onVoiceError(message: String)
  }

  private var recognizer: SpeechRecognizer? = null
  private var active = false

  private val listener = object : RecognitionListener {
    override fun onReadyForSpeech(params: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() {}
    override fun onEvent(eventType: Int, params: Bundle?) {}

    override fun onPartialResults(partialResults: Bundle?) {
      if (!active) return
      val text = first(partialResults)
      if (!text.isNullOrBlank()) events.onPartial(text)
    }

    override fun onResults(results: Bundle?) {
      if (!active) return
      active = false
      val text = first(results)?.trim()
      if (text.isNullOrEmpty()) events.onNothingHeard() else events.onHeard(text)
    }

    override fun onError(error: Int) {
      if (!active) return // ERROR_CLIENT after we cancelled on purpose
      active = false
      val message = VoicePolicy.errorMessage(error)
      if (message == null) events.onNothingHeard() else events.onVoiceError(message)
    }
  }

  private fun first(bundle: Bundle?): String? =
    bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

  /** Starts listening for one turn. */
  fun start() {
    val r = recognizer ?: try {
      SpeechRecognizer.createSpeechRecognizer(context).also { it.setRecognitionListener(listener); recognizer = it }
    } catch (e: Exception) {
      events.onVoiceError("Voice chat isn't available on this phone.")
      return
    }
    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
      .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
      .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-AU")
      .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
      .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
    active = true
    try {
      r.startListening(intent)
    } catch (e: Exception) {
      active = false
      events.onVoiceError("Voice chat couldn't start. Tap Talk to try again.")
    }
  }

  /** Stops listening without reporting anything. */
  fun cancel() {
    active = false
    try { recognizer?.cancel() } catch (e: Exception) {}
  }

  fun release() {
    cancel()
    try { recognizer?.destroy() } catch (e: Exception) {}
    recognizer = null
  }

  companion object {
    fun isAvailable(context: Context): Boolean = try {
      SpeechRecognizer.isRecognitionAvailable(context)
    } catch (e: Exception) { false }
  }
}

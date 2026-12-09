package au.com.thesoloserviceprovider.solo

import android.content.Intent

/**
 * What the app was opened to do: text shared from another app, or a home-screen widget or
 * app shortcut ("New chat", "Voice"). Shared text only fills the message box of a new
 * conversation; it is never sent until the user taps Send.
 */
sealed class LaunchRequest {
  data class SharedText(val text: String) : LaunchRequest()
  object NewChat : LaunchRequest()
  object Voice : LaunchRequest()
  /** A reminder notification was tapped: open its conversation (or a new one if it's gone). */
  data class OpenThread(val threadId: String?) : LaunchRequest()

  companion object {
    const val ACTION_NEW_CHAT = "au.com.thesoloserviceprovider.solo.action.NEW_CHAT"
    const val ACTION_VOICE = "au.com.thesoloserviceprovider.solo.action.VOICE"
    const val ACTION_OPEN_THREAD = "au.com.thesoloserviceprovider.solo.action.OPEN_THREAD"
    const val EXTRA_THREAD = "au.com.thesoloserviceprovider.solo.extra.THREAD"

    /** Reads an intent. Null for an ordinary launch (or anything the app doesn't accept). */
    fun from(intent: Intent?): LaunchRequest? {
      intent ?: return null
      return parse(
        action = intent.action,
        type = intent.type,
        text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(),
        subject = intent.getStringExtra(Intent.EXTRA_SUBJECT),
        threadId = intent.getStringExtra(EXTRA_THREAD),
      )
    }

    /** The rules, separate from [Intent] so they can be unit tested. */
    fun parse(action: String?, type: String?, text: String?, subject: String?, threadId: String? = null): LaunchRequest? = when (action) {
      ACTION_NEW_CHAT -> NewChat
      ACTION_VOICE -> Voice
      ACTION_OPEN_THREAD -> OpenThread(threadId)
      Intent.ACTION_SEND -> if (type?.startsWith("text/") == true) sharedText(text, subject)?.let { SharedText(it) } else null
      else -> null
    }

    /**
     * The text to put in the message box: the subject (if it adds anything) above the text,
     * trimmed, and cut to one message ([Conversation.MAX_CHARS]). Null when there's nothing.
     */
    fun sharedText(text: String?, subject: String?): String? {
      val body = text?.trim().orEmpty()
      val title = subject?.trim().orEmpty()
      val combined = when {
        title.isEmpty() -> body
        body.isEmpty() -> title
        body.startsWith(title) -> body
        else -> "$title\n\n$body"
      }
      if (combined.isEmpty()) return null
      return if (combined.length <= Conversation.MAX_CHARS) combined
      else combined.take(Conversation.MAX_CHARS - 1).trimEnd() + "…"
    }
  }
}

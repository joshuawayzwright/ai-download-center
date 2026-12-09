package au.com.thesoloserviceprovider.solo

import android.content.SharedPreferences

/**
 * "Know another sole trader? Share SOLO AI": a small card under a finished reply. There are
 * no rewards or incentives; it only opens the phone's share sheet with the Google Play link.
 *
 * It appears after [MIN_CHATS] successful replies, at most once every [DAYS_BETWEEN] days. It is
 * never a pop-up and never blocks the chat: it sits in the conversation and can be dismissed.
 */
object ReferralPolicy {
  const val MIN_CHATS = 5
  const val DAYS_BETWEEN = 30
  const val PLAY_LINK = "https://play.google.com/store/apps/details?id=au.com.thesoloserviceprovider.solo"
  const val SHARE_TEXT = "I use SOLO AI to help run my business: quotes, invoices, follow-ups and planning. " +
    "It's free to start: $PLAY_LINK"
  private const val DAY_MS = 24L * 60 * 60 * 1000

  data class Record(
    /** Successful replies so far. */
    val chats: Int = 0,
    /** When the card was last shown (0 = never). */
    val lastShownMs: Long = 0,
  )

  fun afterChat(r: Record): Record = r.copy(chats = r.chats + 1)

  /** [busy]: SOLO is writing, voice chat is on, or a Confirm card is waiting: not now. */
  fun shouldShow(r: Record, nowMs: Long, busy: Boolean): Boolean {
    if (busy || r.chats < MIN_CHATS) return false
    return r.lastShownMs == 0L || nowMs - r.lastShownMs >= DAYS_BETWEEN * DAY_MS
  }
}

/** Keeps the [ReferralPolicy.Record] on this phone. */
class ReferralStore(private val prefs: SharedPreferences) {
  companion object { const val FILE = "solo_referral" }

  fun load() = ReferralPolicy.Record(prefs.getInt("chats", 0), prefs.getLong("shown", 0))

  fun save(r: ReferralPolicy.Record) {
    prefs.edit().putInt("chats", r.chats).putLong("shown", r.lastShownMs).apply()
  }
}

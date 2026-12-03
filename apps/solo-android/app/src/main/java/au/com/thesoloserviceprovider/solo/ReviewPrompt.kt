package au.com.thesoloserviceprovider.solo

import android.app.Activity
import android.content.Context
import com.google.android.play.core.review.ReviewManagerFactory

/**
 * When SOLO asks for a Google Play rating (Play In-App Review).
 *
 * Google's guidance: ask after the user has had enough of the app to judge it, at a natural
 * break, never from a button and never with a question first. Google also limits how often
 * the dialog can appear and may show nothing at all, so SOLO never knows whether it was shown.
 *
 * SOLO asks only at a good moment (a reply finished, or a Confirm card went through) once the
 * user has had [MIN_GOOD_MOMENTS] of them over at least [MIN_DAYS_SINCE_FIRST_USE] days, at most
 * once every [DAYS_BETWEEN_ASKS] days, and never in a session where they reported a reply.
 */
object ReviewPolicy {
  const val MIN_GOOD_MOMENTS = 8
  const val MIN_DAYS_SINCE_FIRST_USE = 3
  const val DAYS_BETWEEN_ASKS = 120
  private const val DAY_MS = 24L * 60 * 60 * 1000

  data class Record(
    /** Successful replies and confirmed cards so far. */
    val goodMoments: Int = 0,
    /** When the first good moment happened (0 = not yet). */
    val firstUseMs: Long = 0,
    /** When SOLO last asked Google to show the dialog (0 = never). */
    val lastAskedMs: Long = 0,
  )

  /** The record after one more good moment at [nowMs]. */
  fun afterGoodMoment(r: Record, nowMs: Long): Record =
    r.copy(goodMoments = r.goodMoments + 1, firstUseMs = if (r.firstUseMs == 0L) nowMs else r.firstUseMs)

  fun shouldAsk(r: Record, nowMs: Long, reportedThisSession: Boolean, busy: Boolean): Boolean {
    if (reportedThisSession || busy) return false
    if (r.goodMoments < MIN_GOOD_MOMENTS || r.firstUseMs == 0L) return false
    if (nowMs - r.firstUseMs < MIN_DAYS_SINCE_FIRST_USE * DAY_MS) return false
    return r.lastAskedMs == 0L || nowMs - r.lastAskedMs >= DAYS_BETWEEN_ASKS * DAY_MS
  }
}

/** Keeps the [ReviewPolicy.Record] on the phone. */
class ReviewStore(context: Context) {
  private val prefs = context.getSharedPreferences("solo_review", Context.MODE_PRIVATE)

  fun load() = ReviewPolicy.Record(
    goodMoments = prefs.getInt("good", 0),
    firstUseMs = prefs.getLong("first", 0),
    lastAskedMs = prefs.getLong("asked", 0),
  )

  fun save(r: ReviewPolicy.Record) {
    prefs.edit().putInt("good", r.goodMoments).putLong("first", r.firstUseMs).putLong("asked", r.lastAskedMs).apply()
  }
}

/** Asks Google Play to show its rating dialog. Any failure is ignored: the app carries on. */
object ReviewLauncher {
  fun launch(activity: Activity) {
    try {
      val manager = ReviewManagerFactory.create(activity)
      manager.requestReviewFlow().addOnCompleteListener { request ->
        if (request.isSuccessful && !activity.isFinishing && !activity.isDestroyed) {
          manager.launchReviewFlow(activity, request.result)
        }
      }
    } catch (_: RuntimeException) {
      // No Play Store on this phone, or Play refused: nothing to show.
    }
  }
}

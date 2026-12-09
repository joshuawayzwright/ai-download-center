package au.com.thesoloserviceprovider.solo

import android.content.SharedPreferences

/** The first-run introduction: three short pages, shown once, then never again. */
object Onboarding {
  data class Page(val title: String, val body: String, val examples: List<String> = emptyList())

  val PAGES = listOf(
    Page(
      "Your business assistant",
      "SOLO AI helps sole traders and solo operators write quotes, invoices and follow-ups, plan the week, " +
        "and get clear answers in plain English.",
    ),
    Page(
      "Your privacy",
      "Your conversations, reminders and settings are saved on this phone. Messages go to SOLO only when you " +
        "tap Send. Don't share passwords, bank or card details. AI replies can be wrong, so check anything important.",
    ),
    Page(
      "Try asking",
      "Tap Tools for quote, invoice and follow-up templates, a GST calculator and voice job notes. Or just ask:",
      examples = listOf(
        "Write a quote for a bathroom repaint",
        "Draft a polite reminder for an unpaid invoice",
        "Plan tomorrow's jobs around a 2 pm meeting",
      ),
    ),
  )
}

/** Whether the introduction has been seen. Kept on this phone only. */
class OnboardingStore(private val prefs: SharedPreferences) {
  companion object {
    const val FILE = "solo_onboarding"
    const val DONE = "done"
  }

  /** True until the user finishes or skips the introduction once. */
  val shouldShow: Boolean get() = !prefs.getBoolean(DONE, false)

  fun markDone() { prefs.edit().putBoolean(DONE, true).apply() }
}

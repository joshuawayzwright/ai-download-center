package au.com.thesoloserviceprovider.solo

/**
 * SOLO AI Pro through Google Play: the plain rules, kept free of Android and Play Billing
 * classes so they run in JVM tests. [PlayBilling] turns Play's objects into these.
 *
 * Prices always come from Google Play (formatted for the user's country). Nothing here
 * hard-codes a price, and the app never mentions buying anywhere else.
 */
object ProProduct {
  /** The Play subscription. Its base plans are [MONTHLY] and [YEARLY]. */
  const val ID = "solo_ai_pro"
  const val MONTHLY = "monthly"
  const val YEARLY = "yearly"
  const val PACKAGE = "au.com.thesoloserviceprovider.solo"
  /** Google Play's own subscription page for SOLO AI Pro. */
  const val MANAGE_URL = "https://play.google.com/store/account/subscriptions?sku=$ID&package=$PACKAGE"
}

/** One pricing phase of an offer, as Play reports it. [billingPeriod] is ISO 8601, e.g. "P1M". */
data class PlanPhase(
  val formattedPrice: String,
  val priceMicros: Long,
  val billingPeriod: String,
  /** How many periods a finite phase lasts (0 for a phase that repeats until cancelled). */
  val cycles: Int,
  /** Play's RecurrenceMode: 1 repeats until cancelled, 2 a set number of times, 3 once. */
  val recurrence: Int,
) {
  val free: Boolean get() = priceMicros == 0L

  companion object {
    const val INFINITE = 1
    const val FINITE = 2
    const val NON_RECURRING = 3
  }
}

/** A subscription offer Play says this user can buy: a base plan, or an offer on it. */
data class PlanOffer(
  val basePlanId: String,
  /** Null for the base plan itself. */
  val offerId: String?,
  val offerToken: String,
  val phases: List<PlanPhase>,
)

/** What the Pro screen shows for one plan. */
data class PlanChoice(
  val basePlanId: String,
  /** "Monthly" or "Yearly". */
  val title: String,
  /** The ongoing price, e.g. "A$19.00/month". */
  val price: String,
  /** Only when the offer starts free, e.g. "7 days free, then A$19.00/month". */
  val trial: String?,
  val offer: PlanOffer,
) {
  val hasTrial: Boolean get() = trial != null
  val buttonLabel: String get() = if (hasTrial) "Start free trial" else "Subscribe"
}

object ProPlans {
  private val PERIOD = Regex("^P(\\d{1,3})([DWMY])$")

  /**
   * The offer to sell for [basePlanId]. Play returns only offers this user is eligible for,
   * so a free-trial offer in the list can be taken. Prefer an offer whose first phase is free,
   * then the plain base plan. Other offers (for example a discounted first month) are not used.
   */
  fun chooseOffer(offers: List<PlanOffer>, basePlanId: String): PlanOffer? {
    val plan = offers.filter { it.basePlanId == basePlanId && it.offerToken.isNotBlank() && it.phases.isNotEmpty() }
    val trial = plan.firstOrNull { it.offerId != null && it.phases.first().free && it.phases.size > 1 && !recurring(it).free }
    return trial ?: plan.firstOrNull { it.offerId == null && !recurring(it).free }
  }

  /** The monthly and yearly choices, in that order. Empty when Play has nothing to sell. */
  fun choices(offers: List<PlanOffer>): List<PlanChoice> = listOf(ProProduct.MONTHLY to "Monthly", ProProduct.YEARLY to "Yearly")
    .mapNotNull { (id, title) ->
      val offer = chooseOffer(offers, id) ?: return@mapNotNull null
      PlanChoice(id, title, priceLine(recurring(offer)), trialLine(offer), offer)
    }

  /** The phase that repeats until cancelled (the ongoing price). */
  fun recurring(offer: PlanOffer): PlanPhase =
    offer.phases.lastOrNull { it.recurrence == PlanPhase.INFINITE } ?: offer.phases.last()

  /** "A$19.00/month", "A$190.00/year", or "A$50.00 every 3 months". */
  fun priceLine(phase: PlanPhase): String {
    val (count, unit) = parse(phase.billingPeriod) ?: return phase.formattedPrice
    return if (count == 1) "${phase.formattedPrice}/${unitName(unit, 1)}"
    else "${phase.formattedPrice} every $count ${unitName(unit, count)}"
  }

  /**
   * Every phase in order, when the offer starts free: "7 days free, then A$19.00/month".
   * A discounted phase in between is spelled out too, so the text always matches what
   * Google Play will charge. Null when the offer doesn't start free.
   */
  fun trialLine(offer: PlanOffer): String? {
    val first = offer.phases.firstOrNull() ?: return null
    if (!first.free || offer.phases.size < 2) return null
    val parts = offer.phases.map { phase ->
      when {
        phase.free -> (duration(phase) ?: return null) + " free"
        phase.recurrence == PlanPhase.INFINITE -> priceLine(phase)
        else -> priceLine(phase) + (duration(phase)?.let { " for $it" } ?: "")
      }
    }
    return parts.first() + parts.drop(1).joinToString("") { ", then $it" }
  }

  /** How long a finite phase lasts: "7 days", "1 month". Weeks are shown as days. */
  fun duration(phase: PlanPhase): String? {
    val (count, unit) = parse(phase.billingPeriod) ?: return null
    val cycles = if (phase.recurrence == PlanPhase.FINITE && phase.cycles > 0) phase.cycles else 1
    var total = count * cycles
    var u = unit
    if (u == 'W') { total *= 7; u = 'D' }
    return "$total ${unitName(u, total)}"
  }

  private fun parse(period: String): Pair<Int, Char>? {
    val m = PERIOD.matchEntire(period.trim()) ?: return null
    val count = m.groupValues[1].toInt()
    return if (count <= 0) null else count to m.groupValues[2][0]
  }

  private fun unitName(unit: Char, count: Int): String {
    val name = when (unit) { 'D' -> "day"; 'W' -> "week"; 'M' -> "month"; else -> "year" }
    return if (count == 1) name else name + "s"
  }
}

/** A Google Play purchase, as the app sees it. */
data class OwnedPurchase(
  val token: String,
  val products: List<String>,
  val state: State,
  val acknowledged: Boolean,
  val autoRenewing: Boolean = true,
) {
  enum class State { PURCHASED, PENDING, OTHER }

  val isPro: Boolean get() = ProProduct.ID in products
}

/** What happened after the server was asked to check a Play purchase. */
enum class VerifyOutcome {
  /** Checked and Pro is on. */
  GRANTED,
  /** The server answered, but the subscription isn't active (for example not paid yet). */
  NOT_ACTIVE,
  /** No clear answer (offline, server busy, sign-in expired): keep the purchase, try again later. */
  RETRY_LATER,
  /** The server refused this purchase. Don't keep retrying it in this session. */
  REJECTED,
}

object BillingPolicy {
  /**
   * Whether to send [p] to the server. The server acknowledges a new subscription, so an
   * unacknowledged one hasn't been checked yet (or the check never got through): always send
   * it. "Restore purchases" ([userRestore]) sends every paid SOLO AI Pro purchase. A pending
   * payment is never sent: Pro starts only once Google Play says it's paid.
   */
  fun needsVerify(p: OwnedPurchase, userRestore: Boolean): Boolean =
    p.isPro && p.state == OwnedPurchase.State.PURCHASED && p.token.isNotBlank() && (userRestore || !p.acknowledged)

  /** True when a SOLO AI Pro payment is still waiting on Google Play. */
  fun hasPending(purchases: List<OwnedPurchase>): Boolean =
    purchases.any { it.isPro && it.state == OwnedPurchase.State.PENDING }

  /** What a play_verify answer means for the purchase. */
  fun outcome(httpStatus: Int, ok: Boolean, pro: Boolean, code: String?): VerifyOutcome = when {
    httpStatus == 200 && ok && pro -> VerifyOutcome.GRANTED
    httpStatus == 200 && ok -> VerifyOutcome.NOT_ACTIVE
    httpStatus == 0 || httpStatus == 408 || httpStatus == 429 || httpStatus >= 500 -> VerifyOutcome.RETRY_LATER
    // An expired sign-in, or the billing endpoint isn't live yet: the purchase stays with Play.
    httpStatus == 401 -> VerifyOutcome.RETRY_LATER
    httpStatus == 404 && code == null -> VerifyOutcome.RETRY_LATER
    httpStatus == 200 -> VerifyOutcome.RETRY_LATER
    else -> VerifyOutcome.REJECTED
  }

  /** Play only accepts an obfuscated account ID of up to 64 characters. */
  fun accountIdForPlay(accountId: String?): String? =
    accountId?.trim()?.takeIf { it.isNotEmpty() && it.length <= 64 && it.none { c -> c.code < 0x20 || c.code == 0x7f } }
}

/** The account's SOLO AI Pro status from the server. */
data class ProInfo(
  val pro: Boolean,
  /** "play", "stripe", "manual" or null. */
  val source: String?,
  val plan: String?,
  val expiresAtMs: Long?,
  val autoRenew: Boolean,
  val accountId: String?,
) {
  /** Bought in this app through Google Play, so Google Play manages it. */
  val managedByPlay: Boolean get() = pro && source == "play"
}

/** Google Play's side of the Pro screen. */
enum class StoreState { IDLE, LOADING, READY, UNAVAILABLE }

/** What a purchase attempt in Google Play came to. */
sealed interface PurchaseEvent {
  /** Google Play reports these purchases (new, or changed). */
  data class Updated(val purchases: List<OwnedPurchase>) : PurchaseEvent
  data object Cancelled : PurchaseEvent
  /** Google Play says this Google account already has SOLO AI Pro. */
  data object AlreadyOwned : PurchaseEvent
  data class Failed(val message: String) : PurchaseEvent
}

/** Google Play billing as the app uses it. [PlayBilling] in the app; a fake in tests. */
interface BillingGateway {
  /** Where purchase results from the Google Play sheet go. Called on the main thread. */
  fun setListener(listener: (PurchaseEvent) -> Unit)
  /** The SOLO AI Pro offers this user can buy. Null when Google Play billing isn't available. */
  suspend fun loadPlans(): List<PlanOffer>?
  /** The SOLO AI Pro purchases Google Play holds for this Google account. Null when Play couldn't be asked. */
  suspend fun purchases(): List<OwnedPurchase>?
  /** Opens Google Play's purchase sheet. Null when it opened; otherwise what happened instead. */
  suspend fun launch(activity: android.app.Activity, offer: PlanOffer, accountId: String?): PurchaseEvent?
  fun end()
}

/** Plain wording for Google Play's answers. Codes are Play Billing's BillingResponseCode values. */
object BillingMessages {
  const val UNAVAILABLE = "Subscriptions aren't available right now."
  const val PENDING = "Payment pending. SOLO AI Pro starts once Google Play confirms the payment."
  const val WELCOME = "Welcome to SOLO AI Pro"

  fun failure(responseCode: Int, subResponseCode: Int = 0): String = when {
    subResponseCode == 1 -> "The payment was declined. Check your payment method in Google Play and try again."
    subResponseCode == 2 -> "This offer isn't available for your Google account."
    // SERVICE_TIMEOUT, SERVICE_DISCONNECTED, SERVICE_UNAVAILABLE, NETWORK_ERROR
    responseCode == -3 || responseCode == -1 || responseCode == 2 || responseCode == 12 ->
      "Couldn't reach Google Play. Check your connection and try again."
    // FEATURE_NOT_SUPPORTED, BILLING_UNAVAILABLE
    responseCode == -2 || responseCode == 3 -> UNAVAILABLE
    responseCode == 4 -> "This plan isn't available right now."
    else -> "The purchase didn't go through. Please try again."
  }
}

/** Wording for SOLO AI Pro status in Settings and the Pro sheet. */
object ProText {
  private val DATE = java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.forLanguageTag("en-AU"))

  fun date(epochMs: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String =
    DATE.format(java.time.Instant.ofEpochMilli(epochMs).atZone(zone))

  /** "Renews 5 January 2027" or "Ends 5 January 2027"; null when there is no date. */
  fun renewal(info: ProInfo?, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String? {
    val at = info?.expiresAtMs ?: return null
    if (!info.pro) return null
    return (if (info.autoRenew) "Renews " else "Ends ") + date(at, zone)
  }

  /** The Settings row: "Free", "Pro", or "Pro · Renews 5 January 2027". */
  fun settingsLine(info: ProInfo?, isPro: Boolean, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
    if (!isPro) return "Free"
    return renewal(info, zone)?.let { "Pro · $it" } ?: "Pro"
  }

  /** What Pro includes, as listed in the Pro sheet. */
  val INCLUDES = listOf(
    "Unlimited messages (fair use). Free includes 10 a day",
    "Connected apps: Gmail, Google Calendar with Meet links, Contacts, Tasks, Drive, Docs & Sheets",
    "Text message and WhatsApp drafts, ready to send from your phone",
    "Job photos: snap a job and SOLO describes what it sees, ready for a quote",
  )

  /** What Pro users see instead of a daily count: Pro has no visible daily limit. */
  const val UNLIMITED = "Unlimited messages (fair use)"

  /** Shown when a Pro user reaches the server's hidden fair-use ceiling (user_daily_limit). */
  const val FAIR_USE_REACHED = "You've reached today's fair-use limit for SOLO AI Pro. It resets at midnight UTC."

  /** "N messages left today" for free accounts; null for Pro, which never sees a daily count. */
  fun remainingLine(remaining: Int?, isPro: Boolean): String? {
    if (isPro || remaining == null) return null
    return if (remaining == 1) "1 message left today" else "$remaining messages left today"
  }

  /** The error to show on a failed message. Pro users get the calm fair-use note for the daily limit. */
  fun failureText(code: String?, serverError: String?, isPro: Boolean): String? =
    if (isPro && code == "user_daily_limit") FAIR_USE_REACHED else serverError

  /** Error codes that mean "this needs SOLO AI Pro". */
  fun needsPro(code: String?): Boolean = code == "pro_required" || code == "user_daily_limit" || code == "photos_pro_only"
}

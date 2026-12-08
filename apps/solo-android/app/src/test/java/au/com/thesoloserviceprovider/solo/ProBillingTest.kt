package au.com.thesoloserviceprovider.solo

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** SOLO AI Pro rules that need no phone: offers, wording, server answers and when to retry. */
class ProBillingTest {
  private val month = PlanPhase("A$19.00", 19_000_000, "P1M", 0, PlanPhase.INFINITE)
  private val year = PlanPhase("A$190.00", 190_000_000, "P1Y", 0, PlanPhase.INFINITE)
  private val freeWeek = PlanPhase("Free", 0, "P1W", 1, PlanPhase.FINITE)
  private val freeSevenDays = PlanPhase("Free", 0, "P7D", 1, PlanPhase.FINITE)

  private val monthlyBase = PlanOffer("monthly", null, "tok-m", listOf(month))
  private val monthlyTrial = PlanOffer("monthly", "free-week", "tok-mt", listOf(freeWeek, month))
  private val yearlyBase = PlanOffer("yearly", null, "tok-y", listOf(year))
  private val yearlyTrial = PlanOffer("yearly", "free-week", "tok-yt", listOf(freeSevenDays, year))

  // ---- Offer selection ----

  @Test fun aFreeTrialOfferIsPreferredOverTheBasePlan() {
    assertEquals("tok-mt", ProPlans.chooseOffer(listOf(monthlyBase, monthlyTrial), "monthly")!!.offerToken)
    assertEquals("tok-yt", ProPlans.chooseOffer(listOf(yearlyTrial, yearlyBase, monthlyTrial), "yearly")!!.offerToken)
  }

  @Test fun withoutAnEligibleTrialTheBasePlanIsUsed() {
    // Google Play leaves out offers the user isn't eligible for (for example a second free trial).
    assertEquals("tok-m", ProPlans.chooseOffer(listOf(monthlyBase, yearlyTrial), "monthly")!!.offerToken)
  }

  @Test fun aPaidIntroOfferIsNotUsed() {
    val discount = PlanOffer("monthly", "half-price", "tok-half",
      listOf(PlanPhase("A$9.50", 9_500_000, "P1M", 1, PlanPhase.FINITE), month))
    assertEquals("tok-m", ProPlans.chooseOffer(listOf(discount, monthlyBase), "monthly")!!.offerToken)
    assertNull(ProPlans.chooseOffer(listOf(discount), "monthly"))
  }

  @Test fun offersWithoutATokenOrPhasesAreSkipped() {
    assertNull(ProPlans.chooseOffer(listOf(monthlyBase.copy(offerToken = "")), "monthly"))
    assertNull(ProPlans.chooseOffer(listOf(monthlyBase.copy(phases = emptyList())), "monthly"))
    assertNull(ProPlans.chooseOffer(listOf(monthlyBase), "yearly"))
  }

  @Test fun choicesAreMonthlyThenYearly() {
    val choices = ProPlans.choices(listOf(yearlyBase, monthlyTrial, monthlyBase))
    assertEquals(listOf("monthly", "yearly"), choices.map { it.basePlanId })
    assertEquals(listOf("Monthly", "Yearly"), choices.map { it.title })
    assertTrue(ProPlans.choices(emptyList()).isEmpty())
  }

  // ---- Price and trial text ----

  @Test fun pricesComeFromGooglePlayWithTheirPeriod() {
    assertEquals("A$19.00/month", ProPlans.priceLine(month))
    assertEquals("A$190.00/year", ProPlans.priceLine(year))
    assertEquals("A$50.00 every 3 months", ProPlans.priceLine(PlanPhase("A$50.00", 50_000_000, "P3M", 0, PlanPhase.INFINITE)))
    assertEquals("A$5.00", ProPlans.priceLine(PlanPhase("A$5.00", 5_000_000, "odd", 0, PlanPhase.INFINITE)))
  }

  @Test fun theTrialLineShowsOnlyForAFreeFirstPhase() {
    assertEquals("7 days free, then A$19.00/month", ProPlans.trialLine(monthlyTrial))
    assertEquals("7 days free, then A$190.00/year", ProPlans.trialLine(yearlyTrial))
    assertNull(ProPlans.trialLine(monthlyBase))
    val twoWeeks = PlanOffer("monthly", "t", "x", listOf(PlanPhase("Free", 0, "P1W", 2, PlanPhase.FINITE), month))
    assertEquals("14 days free, then A$19.00/month", ProPlans.trialLine(twoWeeks))
    val oneMonth = PlanOffer("monthly", "t", "x", listOf(PlanPhase("Free", 0, "P1M", 1, PlanPhase.FINITE), month))
    assertEquals("1 month free, then A$19.00/month", ProPlans.trialLine(oneMonth))
  }

  @Test fun aDiscountAfterTheTrialIsSpelledOut() {
    val offer = PlanOffer("monthly", "t", "x", listOf(freeWeek,
      PlanPhase("A$9.50", 9_500_000, "P1M", 2, PlanPhase.FINITE), month))
    assertEquals("7 days free, then A$9.50/month for 2 months, then A$19.00/month", ProPlans.trialLine(offer))
  }

  @Test fun theButtonMatchesTheOffer() {
    val choices = ProPlans.choices(listOf(monthlyTrial, yearlyBase))
    assertEquals("Start free trial", choices[0].buttonLabel)
    assertEquals("Subscribe", choices[1].buttonLabel)
    assertNull(choices[1].trial)
  }

  // ---- Status and verify answers from the server ----

  private fun response(status: Int, body: String?) = AccountApi.Response(status, body?.let { JSONObject(it) }, null)

  @Test fun statusIsParsed() {
    val b = AccountApi.toBillingStatus(response(200, """{"ok":true,"pro":true,"tier":"pro","source":"play","plan":"monthly",
      "status":"active","expiresAt":"2027-01-05T12:00:00Z","autoRenew":true,"accountId":"acct-123"}"""))
    assertTrue(b.ok); assertTrue(b.pro); assertTrue(b.autoRenew)
    assertEquals("play", b.source); assertEquals("monthly", b.plan); assertEquals("active", b.status)
    assertEquals("acct-123", b.accountId)
    assertEquals(java.time.Instant.parse("2027-01-05T12:00:00Z").toEpochMilli(), b.expiresAtMs)
  }

  @Test fun statusKeepsOnlyKnownSourcesAndSafeAccountIds() {
    val b = AccountApi.toBillingStatus(response(200, """{"ok":true,"pro":false,"source":"paypal","expiresAt":null,
      "accountId":"${"x".repeat(65)}"}"""))
    assertTrue(b.ok); assertFalse(b.pro)
    assertNull(b.source); assertNull(b.expiresAtMs); assertNull(b.accountId)
    assertNull(AccountApi.toBillingStatus(response(200, """{"ok":true,"source":null}""")).source)
    assertEquals("stripe", AccountApi.toBillingStatus(response(200, """{"ok":true,"pro":true,"source":"stripe"}""")).source)
  }

  @Test fun statusFailuresAreNotOk() {
    assertFalse(AccountApi.toBillingStatus(response(0, null)).ok)
    val missing = AccountApi.toBillingStatus(response(404, null))
    assertFalse(missing.ok); assertEquals(404, missing.httpStatus)
    val denied = AccountApi.toBillingStatus(response(401, """{"error":"Sign in again.","code":"unauthorized"}"""))
    assertFalse(denied.ok); assertEquals("unauthorized", denied.code); assertEquals("Sign in again.", denied.error)
    assertFalse(AccountApi.toBillingStatus(response(200, """{"pro":true}""")).ok)
  }

  @Test fun timesAcceptSecondsMillisecondsAndIso() {
    assertEquals(1_800_000_000_000L, AccountApi.parseTime(1_800_000_000))
    assertEquals(1_800_000_000_000L, AccountApi.parseTime(1_800_000_000_000L))
    assertEquals(1_800_000_000_000L, AccountApi.parseTime("1800000000"))
    assertEquals(java.time.Instant.parse("2027-01-05T02:00:00Z").toEpochMilli(), AccountApi.parseTime("2027-01-05T12:00:00+10:00"))
    assertNull(AccountApi.parseTime("soon"))
    assertNull(AccountApi.parseTime(JSONObject.NULL))
    assertNull(AccountApi.parseTime(-5))
  }

  @Test fun verifyAnswersAreParsed() {
    val ok = AccountApi.toVerifyResult(response(200, """{"ok":true,"pro":true,"expiresAt":1800000000}"""))
    assertTrue(ok.ok); assertTrue(ok.pro); assertEquals(1_800_000_000_000L, ok.expiresAtMs)
    val refused = AccountApi.toVerifyResult(response(409, """{"error":"This purchase belongs to another SOLO AI account.","code":"purchase_in_use"}"""))
    assertFalse(refused.ok); assertEquals(409, refused.httpStatus); assertEquals("purchase_in_use", refused.code)
    assertEquals("This purchase belongs to another SOLO AI account.", refused.error)
    val offline = AccountApi.toVerifyResult(response(0, null))
    assertEquals(0, offline.httpStatus); assertNull(offline.code)
    assertNull(AccountApi.toVerifyResult(response(400, """{"error":"x","code":"Bad Code!"}""")).code)
  }

  // ---- When to retry ----

  @Test fun theOutcomeDecidesWhetherToRetry() {
    assertEquals(VerifyOutcome.GRANTED, BillingPolicy.outcome(200, ok = true, pro = true, code = null))
    assertEquals(VerifyOutcome.NOT_ACTIVE, BillingPolicy.outcome(200, ok = true, pro = false, code = null))
    for (status in listOf(0, 401, 408, 429, 500, 502, 503)) {
      assertEquals("HTTP $status", VerifyOutcome.RETRY_LATER, BillingPolicy.outcome(status, ok = false, pro = false, code = "x"))
    }
    // The billing endpoint not deployed yet: keep the purchase for later.
    assertEquals(VerifyOutcome.RETRY_LATER, BillingPolicy.outcome(404, ok = false, pro = false, code = null))
    assertEquals(VerifyOutcome.RETRY_LATER, BillingPolicy.outcome(200, ok = false, pro = false, code = null))
    assertEquals(VerifyOutcome.REJECTED, BillingPolicy.outcome(400, ok = false, pro = false, code = "invalid_purchase"))
    assertEquals(VerifyOutcome.REJECTED, BillingPolicy.outcome(409, ok = false, pro = false, code = "purchase_in_use"))
    assertEquals(VerifyOutcome.REJECTED, BillingPolicy.outcome(404, ok = false, pro = false, code = "purchase_not_found"))
  }

  @Test fun onlyPaidProPurchasesAreSent() {
    val fresh = OwnedPurchase("t1", listOf(ProProduct.ID), OwnedPurchase.State.PURCHASED, acknowledged = false)
    val checked = fresh.copy(acknowledged = true)
    val pending = fresh.copy(state = OwnedPurchase.State.PENDING)
    val other = fresh.copy(products = listOf("something_else"))
    assertTrue(BillingPolicy.needsVerify(fresh, userRestore = false))
    assertFalse(BillingPolicy.needsVerify(checked, userRestore = false))
    assertTrue(BillingPolicy.needsVerify(checked, userRestore = true))
    assertFalse(BillingPolicy.needsVerify(pending, userRestore = true))
    assertFalse(BillingPolicy.needsVerify(other, userRestore = true))
    assertFalse(BillingPolicy.needsVerify(fresh.copy(token = ""), userRestore = true))
    assertTrue(BillingPolicy.hasPending(listOf(checked, pending)))
    assertFalse(BillingPolicy.hasPending(listOf(fresh, other.copy(state = OwnedPurchase.State.PENDING))))
  }

  @Test fun theAccountIdGoesToPlayOnlyWhenItFits() {
    assertEquals("acct-1", BillingPolicy.accountIdForPlay(" acct-1 "))
    assertNull(BillingPolicy.accountIdForPlay(null))
    assertNull(BillingPolicy.accountIdForPlay(""))
    assertNull(BillingPolicy.accountIdForPlay("x".repeat(65)))
    assertNull(BillingPolicy.accountIdForPlay("a\nb"))
  }

  // ---- Wording ----

  @Test fun settingsShowsFreeOrProWithTheDate() {
    val sydney = ZoneId.of("Australia/Sydney")
    val at = java.time.Instant.parse("2027-01-05T02:00:00Z").toEpochMilli()
    val renewing = ProInfo(true, "play", "monthly", at, autoRenew = true, accountId = "a")
    assertEquals("Free", ProText.settingsLine(null, isPro = false, zone = sydney))
    assertEquals("Pro · Renews 5 January 2027", ProText.settingsLine(renewing, isPro = true, zone = sydney))
    assertEquals("Pro · Ends 5 January 2027", ProText.settingsLine(renewing.copy(autoRenew = false), isPro = true, zone = sydney))
    assertEquals("Pro", ProText.settingsLine(renewing.copy(expiresAtMs = null), isPro = true, zone = sydney))
    assertTrue(renewing.managedByPlay)
    assertFalse(renewing.copy(source = "stripe").managedByPlay)
  }

  @Test fun googlePlayFailuresReadPlainly() {
    assertEquals(BillingMessages.UNAVAILABLE, BillingMessages.failure(3))
    assertTrue(BillingMessages.failure(12).startsWith("Couldn't reach Google Play"))
    assertTrue(BillingMessages.failure(6, subResponseCode = 1).contains("declined"))
    assertTrue(BillingMessages.failure(6, subResponseCode = 2).contains("isn't available for your Google account"))
    assertTrue(ProText.needsPro("pro_required"))
    assertTrue(ProText.needsPro("user_daily_limit"))
    assertFalse(ProText.needsPro("global_daily_limit"))
  }

  @Test fun proIsUnlimitedWithFairUseAndShowsNoDailyCount() {
    assertEquals("Unlimited messages (fair use)", ProText.UNLIMITED)
    assertTrue(ProText.INCLUDES.first().startsWith("Unlimited messages (fair use)"))
    assertFalse(ProText.INCLUDES.any { it.contains("100") })
    // Free accounts see what is left; Pro never sees a daily count.
    assertEquals("7 messages left today", ProText.remainingLine(7, isPro = false))
    assertEquals("1 message left today", ProText.remainingLine(1, isPro = false))
    assertEquals(null, ProText.remainingLine(null, isPro = false))
    assertEquals(null, ProText.remainingLine(480, isPro = true))
  }

  @Test fun proReachingTheHiddenCeilingGetsACalmFairUseNote() {
    assertEquals("You've reached today's fair-use limit for SOLO AI Pro. It resets at midnight UTC.",
      ProText.failureText("user_daily_limit", "Daily limit reached", isPro = true))
    // Free accounts keep the server's own words (and the Upgrade button).
    assertEquals("Daily limit reached", ProText.failureText("user_daily_limit", "Daily limit reached", isPro = false))
    // Other failures are unchanged for Pro.
    assertEquals("Busy", ProText.failureText("global_daily_limit", "Busy", isPro = true))
    assertEquals(null, ProText.failureText(null, null, isPro = true))
  }

  @Test fun theManageLinkIsGooglePlays() {
    assertEquals("https://play.google.com/store/account/subscriptions?sku=solo_ai_pro&package=au.com.thesoloserviceprovider.solo",
      ProProduct.MANAGE_URL)
  }
}

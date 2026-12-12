package au.com.thesoloserviceprovider.solo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.test.core.app.ActivityScenario
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Drives the real Compose app against a scripted local SOLO server: service states, sign-in,
 * streaming, formatted replies, saved history, regenerate, reporting and the outage rule.
 * Also renders the Google Play screenshots (1080 x 2160) to build/play-screenshots/.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h720dp-xxhdpi")
class SoloAppUiTest {
  private companion object { const val GOOD_CODE = "41950368" }

  @get:Rule val compose = createEmptyComposeRule()

  private var server: TinyHttpServer? = null
  private var scenario: ActivityScenario<MainActivity>? = null
  private val accountsOn = AtomicBoolean(false)
  private val signedIn = AtomicBoolean(false)
  private val accountDown = AtomicBoolean(false)
  private val signupOn = AtomicBoolean(false)
  /** False after a scripted sign-up until the right code is entered. */
  private val emailVerified = AtomicBoolean(true)
  @Volatile private var chatResponse: Array<String> = json(200, """{"reply":"Hello from SOLO."}""")
  private val chatCalls = AtomicInteger()
  private val connectorsOn = AtomicBoolean(false)
  private val calendarConnected = AtomicBoolean(false)
  private fun apps() = json(200, """{"pro":true,"apps":[{"provider":"google_calendar","name":"Google Calendar","access":"read-only","connected":${calendarConnected.get()}}]}""")

  private val app: Context get() = RuntimeEnvironment.getApplication()

  /** SOLO AI Pro on the scripted server (404 while off, as before the endpoint is live). */
  private val billingOn = AtomicBoolean(false)
  private val proOn = AtomicBoolean(false)
  @Volatile private var proSource = "play"

  /** Google Play, scripted: two plans (monthly with a free week), and a purchase that goes through. */
  private class FakeBilling : BillingGateway {
    private var onEvent: ((PurchaseEvent) -> Unit)? = null
    @Volatile var available = true
    @Volatile var launchedOffer: String? = null
    @Volatile var launchedAccount: String? = null
    val owned: MutableList<OwnedPurchase> = java.util.Collections.synchronizedList(mutableListOf())
    override fun setListener(listener: (PurchaseEvent) -> Unit) { onEvent = listener }
    override suspend fun loadPlans(): List<PlanOffer>? = if (!available) null else listOf(
      PlanOffer("monthly", null, "tok-monthly", listOf(PlanPhase("A$19.00", 19_000_000, "P1M", 0, PlanPhase.INFINITE))),
      PlanOffer("monthly", "free-week", "tok-monthly-trial", listOf(
        PlanPhase("Free", 0, "P1W", 1, PlanPhase.FINITE), PlanPhase("A$19.00", 19_000_000, "P1M", 0, PlanPhase.INFINITE))),
      PlanOffer("yearly", null, "tok-yearly", listOf(PlanPhase("A$190.00", 190_000_000, "P1Y", 0, PlanPhase.INFINITE))),
    )
    override suspend fun purchases(): List<OwnedPurchase>? = if (!available) null else synchronized(owned) { owned.toList() }
    override suspend fun launch(activity: android.app.Activity, offer: PlanOffer, accountId: String?): PurchaseEvent? {
      launchedOffer = offer.offerToken
      launchedAccount = accountId
      val bought = OwnedPurchase("purchase-token-1", listOf(ProProduct.ID), OwnedPurchase.State.PURCHASED, acknowledged = false)
      owned.add(bought)
      onEvent?.invoke(PurchaseEvent.Updated(listOf(bought)))
      return null
    }
    override fun end() {}
  }

  private val billing = FakeBilling()

  private val prefsName = "solo_session_test_" + java.util.UUID.randomUUID()
  /** The running activity, captured once (onActivity can't be nested inside waitUntil). */
  private fun activity(): MainActivity {
    var a: MainActivity? = null
    scenario!!.onActivity { a = it }
    return a!!
  }

  /** The storage the running app actually uses (Robolectric's activity context). */
  private fun storedRefresh(): String? = currentActivity?.getSharedPreferences(prefsName, Context.MODE_PRIVATE)?.getString("refresh", null)

  private fun historyText(): String? = currentActivity?.let { File(it.filesDir, "conversations.json") }?.takeIf { it.exists() }?.readText()

  private var currentActivity: MainActivity? = null

  @Before fun setUp() {
    // The first-run introduction has been seen, and the share card was shown today, so the
    // existing tests start on the chat screen (the 1.8.0 tests below change these).
    app.getSharedPreferences(OnboardingStore.FILE, Context.MODE_PRIVATE).edit().clear().putBoolean(OnboardingStore.DONE, true).commit()
    app.getSharedPreferences(ReferralStore.FILE, Context.MODE_PRIVATE).edit().clear()
      .putInt("chats", 0).putLong("shown", System.currentTimeMillis()).commit()
    FeatureFlags.attachments = false
    androidx.work.testing.WorkManagerTestInitHelper.initializeTestWorkManager(app,
      androidx.work.Configuration.Builder().setExecutor(androidx.work.testing.SynchronousExecutor()).build())
    SoloConfig.billingOverride = billing
    SessionStore.prefsNameOverride = prefsName
    File(app.filesDir, "conversations.json").delete()
    SessionStore.cryptoOverride = object : SessionStore.Crypto {
      override fun encrypt(plain: String) = "sealed:" + plain.reversed()
      override fun decrypt(sealed: String) = sealed.removePrefix("sealed:").reversed()
    }
  }

  @After fun tearDown() {
    org.robolectric.shadows.ShadowTextToSpeech.reset()
    scenario?.close()
    server?.close()
    SoloConfig.endpointOverride = null
    SoloConfig.billingOverride = null
    SessionStore.cryptoOverride = null
    SessionStore.prefsNameOverride = null
    FeatureFlags.attachments = false
    File(app.filesDir, "conversations.json").delete()
  }

  private fun json(status: Int, body: String) = arrayOf(status.toString(), "application/json", body)

  private fun start(deployed: Boolean = true, intent: android.content.Intent? = null) {
    server = TinyHttpServer { method, path, body ->
      when {
        !deployed -> arrayOf("404", "text/plain", "The page could not be found")
        path == "/api/solo-chat" && body == "{}" -> json(400, """{"error":"Invalid conversation body"}""")
        path == "/api/solo-chat" -> { chatCalls.incrementAndGet(); chatResponse }
        path == "/api/solo-auth" && !accountsOn.get() -> arrayOf("404", "text/plain", "not found")
        path == "/api/solo-auth" && method == "GET" && accountDown.get() ->
          json(503, """{"enabled":true,"authenticated":false,"chatEnabled":false,"error":"Account service is temporarily unavailable.","code":"auth_unavailable"}""")
        path == "/api/solo-auth" && method == "GET" -> json(200,
          if (signedIn.get()) """{"enabled":true,"authenticated":true,"chatEnabled":true,"signupEnabled":${signupOn.get()},"recoveryEnabled":${signupOn.get()},"user":{"id":"u","email":"pilot@example.test"},"usage":{"remaining_daily":10,"daily_limit":10,"tier":"free"}}"""
          else """{"enabled":true,"authenticated":false,"chatEnabled":false,"signupEnabled":${signupOn.get()},"recoveryEnabled":${signupOn.get()}}""")
        path == "/api/solo-onboarding" -> {
          val request = JSONObject(body)
          when (request.optString("action")) {
            "signup" -> { emailVerified.set(false); json(202, """{"ok":true,"code":"check_email"}""") }
            "request_reset" -> json(202, """{"ok":true,"code":"check_email"}""")
            "verify_email", "reset_password" ->
              if (request.optString("code") == GOOD_CODE) {
                emailVerified.set(true)
                if (request.optString("action") == "verify_email") json(200, """{"ok":true,"code":"email_verified"}""")
                else json(200, """{"ok":true,"code":"password_reset","sessionInvalidated":true}""")
              } else json(401, """{"ok":false,"code":"invalid_code","error":"That code is invalid or expired. Request a new code and try again."}""")
            else -> json(400, """{"ok":false,"code":"invalid_action","error":"Unsupported account action."}""")
          }
        }
        path == "/api/solo-auth" -> when (JSONObject(body).optString("action")) {
          "delete_account" -> {
            signedIn.set(false)
            json(200, """{"deleted":true,"enabled":true,"authenticated":false,"chatEnabled":false}""")
          }
          "logout" -> { signedIn.set(false); json(200, """{"enabled":true,"authenticated":false,"chatEnabled":false}""") }
          "login" -> if (!emailVerified.get())
            json(403, """{"enabled":true,"authenticated":false,"chatEnabled":false,"error":"Confirm your email first.","code":"email_not_confirmed"}""")
          else {
            signedIn.set(true)
            json(200, """{"enabled":true,"authenticated":true,"chatEnabled":true,"user":{"id":"u","email":"pilot@example.test"},"session":{"access_token":"access-1","refresh_token":"refresh-1","expires_in":3600,"token_type":"bearer"}}""")
          }
          else -> { // refresh
            signedIn.set(true)
            json(200, """{"enabled":true,"authenticated":true,"chatEnabled":true,"user":{"id":"u","email":"pilot@example.test"},"session":{"access_token":"access-1","refresh_token":"refresh-1","expires_in":3600,"token_type":"bearer"}}""")
          }
        }
        path == "/api/solo-report" -> json(200, """{"ok":true,"code":"reported"}""")
        path == "/api/solo-billing" && !billingOn.get() -> arrayOf("404", "text/plain", "not found")
        path == "/api/solo-billing" -> when (JSONObject(body).optString("action")) {
          "status" -> json(200, """{"ok":true,"pro":${proOn.get()},"tier":"${if (proOn.get()) "pro" else "free"}",""" +
            """"source":${if (proOn.get()) "\"$proSource\"" else "null"},"plan":"monthly","status":"active",""" +
            """"expiresAt":"2027-01-05T12:00:00Z","autoRenew":true,"accountId":"acct-1"}""")
          "play_verify" -> { proOn.set(true); proSource = "play"; json(200, """{"ok":true,"pro":true,"expiresAt":"2027-01-05T12:00:00Z"}""") }
          else -> json(400, """{"error":"Unsupported action.","code":"invalid_action"}""")
        }
        path == "/api/solo-connect" && !connectorsOn.get() ->
          json(503, """{"error":"Connected apps are not available yet.","code":"connectors_disabled"}""")
        path == "/api/solo-connect" && method == "GET" -> apps()
        path == "/api/solo-connect" -> when (JSONObject(body).optString("action")) {
          "disconnect" -> { calendarConnected.set(false); apps() }
          "execute" -> json(200, """{"ok":true,"code":"done","message":"Added \"Call Dave\" to Google Tasks."}""")
          else -> json(200, """{"url":"https://thesoloserviceprovider.com.au/api/solo-connect?start=v1.test"}""")
        }
        else -> arrayOf("404", "text/plain", "not found")
      }
    }
    SoloConfig.endpointOverride = "http://127.0.0.1:${server!!.port()}/api/solo-chat"
    scenario = if (intent != null) ActivityScenario.launch(intent.setClass(app, MainActivity::class.java))
      else ActivityScenario.launch(MainActivity::class.java)
    currentActivity = activity()
  }

  private fun waitForText(text: String, substring: Boolean = true) {
    try {
      compose.waitUntil(20000) {
        compose.onAllNodes(hasText(text, substring = substring), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
      }
    } catch (e: Throwable) {
      // Show what is actually on screen, to make a failure diagnosable.
      val texts = compose.onAllNodes(androidx.compose.ui.test.isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
        .flatMap { flatten(it) }.take(40)
      val requests = synchronized(server!!.requests) { server!!.requests.map { it.method + " " + it.path } }
      throw AssertionError("Waiting for '$text'. Requests: $requests. Screen: $texts", e)
    }
  }

  private fun flatten(node: androidx.compose.ui.semantics.SemanticsNode): List<String> {
    val here = node.config.firstOrNull { it.key == androidx.compose.ui.semantics.SemanticsProperties.Text }?.value?.toString()
    return listOfNotNull(here) + node.children.flatMap { flatten(it) }
  }

  private fun waitForDescription(text: String) = compose.waitUntil(20000) {
    compose.onAllNodes(hasContentDescription(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
  }

  private fun lastRequest(path: String): TinyHttpServer.Seen? = synchronized(server!!.requests) {
    server!!.requests.lastOrNull { it.path == path && it.body.isNotEmpty() && it.body != "{}" }
  }

  private fun lastAction(action: String, path: String = "/api/solo-auth"): TinyHttpServer.Seen? = synchronized(server!!.requests) {
    server!!.requests.lastOrNull { it.path == path && it.body.contains("\"action\":\"$action\"") }
  }

  private fun lastOnboarding(action: String) = lastAction(action, "/api/solo-onboarding")

  private fun signIn() {
    compose.onNodeWithTag("email").performTextInput("pilot@example.test")
    compose.onNodeWithTag("password").performTextInput("correct horse battery")
    compose.onNodeWithTag("sign-in").performClick()
  }

  private fun send(text: String) {
    compose.onNodeWithTag("composer").performTextInput(text)
    compose.onNodeWithContentDescription("Send").performClick()
  }

  /** Draws the real window at Play's 1080 x 2160 phone size (Robolectric native graphics). */
  private fun shot(name: String, folder: String = "build/screenshots/play") {
    compose.waitForIdle()
    scenario!!.onActivity { activity ->
      val root = activity.window.decorView
      root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(2160, View.MeasureSpec.EXACTLY))
      root.layout(0, 0, 1080, 2160)
      val bitmap = Bitmap.createBitmap(1080, 2160, Bitmap.Config.ARGB_8888)
      root.draw(Canvas(bitmap))
      val dir = File(folder).apply { mkdirs() }
      FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
  }

  @Test fun proIsBoughtThroughGooglePlayAndCheckedByTheServer() {
    accountsOn.set(true)
    billingOn.set(true)
    start()
    waitForText("Sign in to chat with SOLO AI")
    compose.onNodeWithText("Sign in").performClick()
    signIn()
    waitForText("Plan my week")
    compose.onNodeWithContentDescription("Conversations and settings").performClick()
    waitForText("Settings and account")
    compose.onNodeWithText("Settings and account").performClick()
    compose.waitUntil(20000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("pro-row")).fetchSemanticsNodes().isNotEmpty() }
    compose.onNodeWithTag("pro-row").performScrollTo().performClick()
    waitForText("7 days free, then A$19.00/month")
    waitForText("A$190.00/year")
    waitForText("Cancel anytime in Google Play")
    compose.onNodeWithText("Start free trial").assertExists()
    compose.onNodeWithTag("pro-buy").performClick()
    waitForText("Welcome to SOLO AI Pro")
    waitForText("You're on SOLO AI Pro")
    compose.onNodeWithTag("manage-subscription").assertExists()
    assertEquals("tok-monthly-trial", billing.launchedOffer)
    assertEquals("acct-1", billing.launchedAccount)
    val verify = lastAction("play_verify", "/api/solo-billing")!!
    assertEquals("Bearer access-1", verify.headers["authorization"])
    assertEquals("android", verify.headers["x-solo-client"])
    assertEquals(ProProduct.ID, JSONObject(verify.body).getString("productId"))
    assertEquals("purchase-token-1", JSONObject(verify.body).getString("purchaseToken"))
  }

  @Test fun proBoughtElsewhereIsShownWithoutAnyLink() {
    accountsOn.set(true)
    billingOn.set(true)
    proOn.set(true)
    proSource = "stripe"
    start()
    waitForText("Sign in to chat with SOLO AI")
    compose.onNodeWithText("Sign in").performClick()
    signIn()
    waitForText("Plan my week")
    compose.onNodeWithContentDescription("Conversations and settings").performClick()
    waitForText("Settings and account")
    compose.onNodeWithText("Settings and account").performClick()
    waitForText("Pro · ")
    compose.onNodeWithTag("pro-row").performScrollTo().performClick()
    waitForText("Your Pro subscription is managed where you subscribed.")
    compose.onNodeWithTag("manage-subscription").assertDoesNotExist()
    compose.onNodeWithTag("pro-buy").assertDoesNotExist()
  }

  @Test fun proShowsUnlimitedAndAFairUseNoteInsteadOfADailyCount() {
    accountsOn.set(true)
    billingOn.set(true)
    proOn.set(true)
    proSource = "play"
    start()
    waitForText("Sign in to chat with SOLO AI")
    compose.onNodeWithText("Sign in").performClick()
    signIn()
    waitForText("Plan my week")
    compose.onNodeWithContentDescription("Conversations and settings").performClick()
    waitForText("Settings and account")
    compose.onNodeWithText("Settings and account").performClick()
    waitForText("SOLO AI Pro · Unlimited messages (fair use)")
    compose.onNodeWithText("messages left today", substring = true).assertDoesNotExist()
    compose.onNodeWithContentDescription("Back").performClick()
    waitForText("Plan my week")
    compose.onNodeWithText("messages left today", substring = true).assertDoesNotExist()
    chatResponse = json(429, """{"error":"You've used today's messages.","code":"user_daily_limit"}""")
    send("One more question")
    waitForText("You've reached today's fair-use limit for SOLO AI Pro. It resets at midnight UTC.")
    compose.onNodeWithTag("upgrade-pro").assertDoesNotExist()
  }

  @Test fun subscriptionsUnavailableHidesTheBuyButton() {
    accountsOn.set(true)
    billingOn.set(true)
    billing.available = false
    start()
    waitForText("Sign in to chat with SOLO AI")
    compose.onNodeWithText("Sign in").performClick()
    signIn()
    waitForText("Plan my week")
    compose.onNodeWithContentDescription("Conversations and settings").performClick()
    waitForText("Settings and account")
    compose.onNodeWithText("Settings and account").performClick()
    compose.waitUntil(20000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("pro-row")).fetchSemanticsNodes().isNotEmpty() }
    compose.onNodeWithTag("pro-row").performScrollTo().performClick()
    waitForText("Subscriptions aren't available right now")
    compose.onNodeWithTag("pro-buy").assertDoesNotExist()
  }

  @Test fun notDeployedShowsAnHonestClosedState() {
    start(deployed = false)
    waitForText("SOLO AI chat isn't open yet")
    compose.onNodeWithText("Express interest").assertExists()
    compose.onNodeWithText("Plan my week").assertDoesNotExist()
  }

  @Test fun suggestionSendsAndTheFormattedReplyIsSavedToHistory() {
    chatResponse = json(200, """{"reply":"## Your week\n- **Monday**: plan\n- Friday: review","usage":{"remaining_daily":19,"daily_limit":20}}""")
    start()
    waitForText("Plan my week")
    shot("1-welcome")
    compose.onNodeWithText("Plan my week").performClick()
    waitForText("Your week")
    compose.onNodeWithText("Monday", substring = true, useUnmergedTree = true).assertExists()
    assertFalse(compose.onAllNodes(hasText("**", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    waitForText("19 messages left today")
    compose.onNodeWithContentDescription("Copy reply").assertExists()
    assertTrue(JSONObject(lastRequest("/api/solo-chat")!!.body).getBoolean("stream"))
    compose.waitUntil(20000) { historyText()?.contains("Help me plan my week") == true }
  }

  @Test fun streamedReplyFlowsInAndCanBeRegenerated() {
    chatResponse = arrayOf("200", "text/event-stream",
      "event: delta\ndata: {\"text\":\"Here is \"}\n\n" +
        "event: delta\ndata: {\"text\":\"**a plan**.\"}\n\n" +
        "event: done\ndata: {\"reply\":\"Here is **a plan**.\"}\n\n")
    start()
    waitForText("Plan my week")
    send("Plan my week for a cleaning business")
    waitForText("Here is a plan.")
    assertEquals(1, chatCalls.get())
    compose.onNodeWithContentDescription("Regenerate reply").performClick()
    compose.waitUntil(20000) { chatCalls.get() == 2 }
    waitForText("Here is a plan.")
    val body = JSONObject(lastRequest("/api/solo-chat")!!.body)
    assertEquals("regenerate resends only the question, not the old answer", 1, body.getJSONArray("messages").length())
  }

  @Test fun aFailedMessageIsKeptWithRetryAndNeverJoinsHistory() {
    chatResponse = json(502, """{"error":"Gemini provider unavailable"}""")
    start()
    waitForText("Plan my week")
    send("Write a follow-up email")
    waitForText("Gemini provider unavailable")
    compose.onNodeWithText("Retry").assertExists()
    chatResponse = json(200, """{"reply":"Here's your email."}""")
    compose.onNodeWithText("Retry").performClick()
    waitForText("Here's your email.")
    assertEquals(1, JSONObject(lastRequest("/api/solo-chat")!!.body).getJSONArray("messages").length())
  }

  @Test fun signInChatAndReportEndToEnd() {
    accountsOn.set(true)
    start()
    waitForText("Sign in to chat with SOLO AI")
    compose.onNodeWithText("Sign in").performClick()
    compose.onNodeWithTag("email").performTextInput("pilot@example.test")
    compose.onNodeWithTag("password").performTextInput("correct horse battery")
    compose.onNodeWithTag("sign-in").performClick()
    waitForText("Plan my week")
    val login = lastRequest("/api/solo-auth")!!
    assertEquals("android", login.headers["x-solo-client"])
    compose.waitUntil(20000) { storedRefresh() != null }
    val stored = storedRefresh()
    assertNotNull(stored)
    assertFalse("the refresh token is never stored in plain text", stored!!.contains("refresh-1"))

    chatResponse = json(200, """{"reply":"Plan: three priorities.","requestId":"x"}""")
    send("Plan my week")
    waitForText("Plan: three priorities.")
    val chat = lastRequest("/api/solo-chat")!!
    assertEquals("Bearer access-1", chat.headers["authorization"])
    val requestId = JSONObject(chat.body).getString("requestId")

    waitForDescription("Report this reply")
    compose.onNodeWithContentDescription("Report this reply").performClick()
    compose.onNodeWithText("Send report").performClick()
    compose.waitUntil(20000) { lastRequest("/api/solo-report") != null }
    val report = JSONObject(lastRequest("/api/solo-report")!!.body)
    assertEquals(requestId, report.getString("requestId"))
    assertEquals("harmful", report.getString("reason"))
    assertEquals("Plan: three priorities.", report.getString("reply"))
  }

  @Test fun aTemporaryAccountOutageNeverSignsTheUserOut() {
    accountsOn.set(true)
    start()
    waitForText("Sign in to chat with SOLO AI")
    compose.onNodeWithText("Sign in").performClick()
    compose.onNodeWithTag("email").performTextInput("pilot@example.test")
    compose.onNodeWithTag("password").performTextInput("correct horse battery")
    compose.onNodeWithTag("sign-in").performClick()
    waitForText("Plan my week")

    accountDown.set(true)
    scenario!!.close()
    // A fresh launch without the in-memory access token forces a refresh and status check.
    scenario = ActivityScenario.launch(MainActivity::class.java)
    currentActivity = activity()
    waitForText("Can't confirm your sign-in")
    assertNotNull(storedRefresh())
    accountDown.set(false)
    compose.onNodeWithText("Try again").performClick()
    waitForText("Plan my week")
  }

  @Test fun storeScreenshotFollowUp() {
    chatResponse = json(200, """{"reply":"Here's a short, friendly follow-up:\n\n**Subject:** Your quote for the garden refresh\n\nHi Sam,\n\nJust checking you received the quote I sent on Thursday. Happy to adjust the scope or timing if that helps.\n\nThanks,\nAlex\n\n- Keep it under 100 words\n- Send it 3 to 4 days after the quote"}""")
    start()
    waitForText("Write a follow-up")
    compose.onNodeWithText("Write a follow-up").performClick()
    waitForText("garden refresh")
    shot("3-follow-up")
  }

  @Test fun storeScreenshotPlanMyWeek() {
    chatResponse = json(200, JSONObject().put("reply",
      "## Your week at a glance\n\n" +
        "**Monday:** quotes and admin\n" +
        "- Send the two outstanding quotes\n" +
        "- Chase last week's unpaid invoice\n\n" +
        "**Tuesday to Thursday:** client work\n" +
        "- Block 8 am to 12 pm for jobs\n" +
        "- Keep afternoons for travel and calls\n\n" +
        "**Friday:** review and plan\n" +
        "1. Check what got done\n" +
        "2. Book next week's jobs\n" +
        "3. Post one update on social media\n\n" +
        "Want me to turn this into a checklist?").toString())
    start()
    waitForText("Plan my week")
    compose.onNodeWithText("Plan my week").performClick()
    waitForText("Your week at a glance")
    waitForText("turn this into a checklist")
    shot("4-plan-my-week")
  }

  @Test fun aReplyShowsItsSourcesAsLinks() {
    chatResponse = arrayOf("200", "text/event-stream",
      "event: delta\ndata: {\"text\":\"You must register for GST\"}\n\n" +
        "event: done\ndata: " + JSONObject().put("reply",
          "You must register for **GST** once your GST turnover reaches **\$75,000** a year.\n\n" +
            "1. Check your turnover for the past 12 months\n" +
            "2. Register through Online services for business\n" +
            "3. Add GST to your prices and issue tax invoices")
          .put("sources", org.json.JSONArray()
            .put(JSONObject().put("title", "Registering for GST").put("url", "https://www.ato.gov.au/businesses-and-organisations/gst-excise-and-indirect-taxes/gst/registering-for-gst"))
            .put(JSONObject().put("title", "Register for GST").put("url", "https://business.gov.au/registrations/register-for-taxes/register-for-goods-and-services-tax-gst"))
            .put(JSONObject().put("title", "Not https").put("url", "http://example.test/")))
          .toString() + "\n\n")
    start()
    waitForText("Plan my week")
    send("Do I need to register for GST?")
    waitForText("75,000")
    waitForText("Sources")
    compose.onNodeWithText("ato.gov.au", useUnmergedTree = true).assertExists()
    compose.onNodeWithText("business.gov.au", useUnmergedTree = true).assertExists()
    compose.onNodeWithText("Not https", useUnmergedTree = true).assertDoesNotExist()
    waitForDescription("Source 1: Registering for GST, from ato.gov.au")
    shot("2-conversation")
    compose.waitUntil(20000) { historyText()?.contains("register-for-goods-and-services-tax-gst") == true }
  }

  @Test fun createAnAccountVerifyTheCodeAndChat() {
    accountsOn.set(true)
    signupOn.set(true)
    start()
    waitForText("Create a free account to start")
    compose.onNodeWithTag("status-action").performClick()
    waitForText("Create your free account")
    compose.onNodeWithTag("create-account").assertIsNotEnabled()
    compose.onNodeWithTag("email").performTextInput("new@example.test")
    compose.onNodeWithTag("password").performTextInput("too short")
    compose.onNodeWithTag("agree-terms").performClick()
    compose.onNodeWithTag("create-account").assertIsEnabled()
    compose.onNodeWithTag("create-account").performClick()
    waitForText("Use at least 12 characters")
    assertEquals("a short password never reaches the server", null, lastOnboarding("signup"))
    compose.onNodeWithTag("password").performTextInput(" but now long enough")
    compose.onNodeWithTag("create-account").performClick()
    waitForText("We emailed an 8-digit code to new@example.test")
    val signup = lastOnboarding("signup")!!
    val body = JSONObject(signup.body)
    assertEquals("new@example.test", body.getString("email"))
    assertTrue(body.getBoolean("acceptedTerms"))
    assertEquals("android", signup.headers["x-solo-client"])
    assertEquals("nobody is signed in until the code is verified", null, storedRefresh())

    compose.onNodeWithTag("code").performTextInput("00000000")
    compose.onNodeWithTag("verify-code").performClick()
    waitForText("That code is invalid or expired")
    assertEquals(null, lastAction("login"))

    // A new code can't be requested until 60 seconds after the last one (the email limit).
    waitForText("Send a new code in")
    compose.onNodeWithTag("resend-code").assertIsNotEnabled()
    compose.mainClock.autoAdvance = false
    repeat(62) { compose.mainClock.advanceTimeBy(1000) }
    compose.mainClock.autoAdvance = true
    compose.onNodeWithTag("resend-code").assertIsEnabled().performClick()
    waitForText("We sent a new code to new@example.test")
    waitForText("Send a new code in")
    compose.waitUntil(20000) { synchronized(server!!.requests) { server!!.requests.count { it.body.contains("\"action\":\"signup\"") } } == 2 }

    compose.onNodeWithTag("code").performTextClearance()
    compose.onNodeWithTag("code").performTextInput(GOOD_CODE)
    compose.onNodeWithTag("verify-code").performClick()
    waitForText("Plan my week")
    assertEquals(GOOD_CODE, JSONObject(lastOnboarding("verify_email")!!.body).getString("code"))
    val login = JSONObject(lastAction("login")!!.body)
    assertEquals("the app signs in with the password from the form", "too short but now long enough", login.getString("password"))
    compose.waitUntil(20000) { storedRefresh() != null }

    chatResponse = json(200, """{"reply":"Welcome aboard.","requestId":"x"}""")
    send("Hello")
    waitForText("Welcome aboard.")
    assertEquals("Bearer access-1", lastRequest("/api/solo-chat")!!.headers["authorization"])
  }

  @Test fun anUnverifiedSignInOffersTheCodeStep() {
    accountsOn.set(true)
    signupOn.set(true)
    emailVerified.set(false)
    start()
    waitForText("Create a free account to start")
    compose.onNodeWithTag("status-sign-in").performClick()
    signIn()
    waitForText("We emailed an 8-digit code to pilot@example.test")
    compose.onNodeWithTag("code").performTextInput(GOOD_CODE)
    compose.onNodeWithTag("verify-code").performClick()
    waitForText("Plan my week")
    compose.waitUntil(20000) { storedRefresh() != null }
  }

  @Test fun forgotPasswordResetsByCodeAndSignsIn() {
    accountsOn.set(true)
    signupOn.set(true)
    start()
    waitForText("Create a free account to start")
    compose.onNodeWithTag("status-sign-in").performClick()
    compose.onNodeWithTag("forgot-password").performClick()
    waitForText("Reset your password")
    compose.onNodeWithTag("email").performTextInput("pilot@example.test")
    compose.onNodeWithTag("send-reset").performClick()
    waitForText("Choose a new password")
    val request = JSONObject(lastOnboarding("request_reset")!!.body)
    assertEquals(2, request.length())
    compose.onNodeWithTag("code").performTextInput(GOOD_CODE)
    compose.onNodeWithTag("new-password").performTextInput("a brand new password")
    compose.onNodeWithTag("save-password").performClick()
    waitForText("Plan my week")
    val reset = JSONObject(lastOnboarding("reset_password")!!.body)
    assertEquals(GOOD_CODE, reset.getString("code"))
    assertEquals("a brand new password", reset.getString("password"))
    assertEquals("a brand new password", JSONObject(lastAction("login")!!.body).getString("password"))
    compose.waitUntil(20000) { storedRefresh() != null }
  }

  @Test fun forgotPasswordIsHiddenWhenRecoveryIsOff() {
    accountsOn.set(true)
    start()
    waitForText("Sign in to chat with SOLO AI")
    compose.onNodeWithText("Sign in").performClick()
    waitForText("Sign in to SOLO AI")
    compose.onNodeWithTag("forgot-password").assertDoesNotExist()
  }

  @Test fun deleteAccountSignsOutAndClearsThisPhone() {
    accountsOn.set(true)
    signupOn.set(true)
    start()
    waitForText("Create a free account to start")
    compose.onNodeWithTag("status-sign-in").performClick()
    signIn()
    waitForText("Plan my week")
    chatResponse = json(200, """{"reply":"Saved reply.","requestId":"x"}""")
    send("Remember this")
    waitForText("Saved reply.")
    compose.waitUntil(20000) { historyText()?.contains("Remember this") == true }

    compose.onNodeWithContentDescription("Conversations and settings").performClick()
    waitForText("Settings and account")
    compose.onNodeWithText("Settings and account").performClick()
    waitForText("Free account")
    compose.onNodeWithTag("delete-account").performScrollTo().performClick()
    waitForText("Delete your SOLO AI account?")
    compose.onNodeWithTag("confirm-delete-account").performClick()
    waitForText("Create a free account to start")
    val delete = lastAction("delete_account")!!
    assertEquals("Bearer access-1", delete.headers["authorization"])
    assertEquals("DELETE", JSONObject(delete.body).getString("confirm"))
    compose.waitUntil(20000) { storedRefresh() == null && historyText() == null }
    compose.onNodeWithText("Saved reply.").assertDoesNotExist()
  }

  @Test fun aConnectedCalendarIsUsedInChatAndCanBeDisconnected() {
    accountsOn.set(true)
    connectorsOn.set(true)
    calendarConnected.set(true)
    start()
    waitForText("Sign in to chat with SOLO AI")
    compose.onNodeWithText("Sign in").performClick()
    signIn()
    waitForText("Plan my week")
    compose.waitUntil(20000) { lastRequest("/api/solo-connect") != null || synchronized(server!!.requests) {
      server!!.requests.any { it.path == "/api/solo-connect" && it.method == "GET" } } }

    chatResponse = arrayOf("200", "text/event-stream",
      "event: tool\ndata: {\"provider\":\"google_calendar\",\"label\":\"Checked your Google Calendar\"}\n\n" +
        "event: delta\ndata: {\"text\":\"Thursday 9am is the Smith quote.\"}\n\n" +
        "event: done\ndata: {\"reply\":\"Thursday 9am is the Smith quote.\",\"connectors\":[\"google_calendar\"]}\n\n")
    send("What's on this week?")
    waitForText("Thursday 9am is the Smith quote.")
    waitForText("Checked your Google Calendar")
    val chat = JSONObject(lastRequest("/api/solo-chat")!!.body)
    assertEquals("google_calendar", chat.getJSONArray("connectors").getString(0))

    compose.onNodeWithContentDescription("Conversations and settings").performClick()
    waitForText("Settings and account")
    compose.onNodeWithText("Settings and account").performClick()
    waitForText("Connected · read-only")
    compose.onNodeWithTag("connector-google_calendar-action").performScrollTo().performClick()
    waitForText("Disconnect Google Calendar?")
    compose.onNodeWithTag("confirm-disconnect").performClick()
    waitForText("Connect", substring = false)
    val disconnect = lastAction("disconnect", "/api/solo-connect")!!
    assertEquals("Bearer access-1", disconnect.headers["authorization"])
    assertEquals("google_calendar", JSONObject(disconnect.body).getString("provider"))
  }

  @Test fun connectedAppsStayHiddenWhileSwitchedOff() {
    accountsOn.set(true)
    start()
    waitForText("Sign in to chat with SOLO AI")
    compose.onNodeWithText("Sign in").performClick()
    signIn()
    waitForText("Plan my week")
    compose.onNodeWithContentDescription("Conversations and settings").performClick()
    waitForText("Settings and account")
    compose.onNodeWithText("Settings and account").performClick()
    waitForText("Your data")
    compose.onNodeWithText("Connected apps").assertDoesNotExist()
  }

  private fun lastSpoken(): String? = org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance()
    ?.let { org.robolectric.Shadows.shadowOf(it).lastSpokenText }

  /** Robolectric's engine never answers by itself: report it ready, as a phone would. */
  private fun ttsReady() {
    compose.waitUntil(20000) { org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance() != null }
    scenario!!.onActivity {
      org.robolectric.Shadows.shadowOf(org.robolectric.shadows.ShadowTextToSpeech.getLastTextToSpeechInstance())
        .onInitListener.onInit(android.speech.tts.TextToSpeech.SUCCESS)
    }
  }

  @Test fun readAloudSpeaksTheReplyOnTheFirstTap() {
    org.robolectric.shadows.ShadowTextToSpeech.addLanguageAvailability(java.util.Locale("en", "AU"))
    chatResponse = json(200, """{"reply":"Here is **your plan**."}""")
    start()
    waitForText("Plan my week")
    send("Plan my week")
    waitForText("Here is your plan.")
    ttsReady()
    compose.onNodeWithContentDescription("Read aloud").performClick()
    // The engine was started with the app, so the first tap speaks plain text at once.
    // (Robolectric's engine finishes instantly, so the Stop state is checked in the next test.)
    compose.waitUntil(20000) { lastSpoken() == "Here is your plan." }
  }

  @Test fun readAloudExplainsHowToGetAVoiceWhenThePhoneHasNone() {
    chatResponse = json(200, """{"reply":"Hello."}""")
    start()
    waitForText("Plan my week")
    send("Hi")
    waitForText("Hello.")
    // Tapped while the engine is still starting: it then reports no English voice.
    compose.onNodeWithContentDescription("Read aloud").performClick()
    waitForDescription("Stop reading")
    ttsReady()
    waitForText("Read aloud needs a voice on your phone")
    waitForDescription("Read aloud")
    assertEquals(null, lastSpoken())
  }

  @Test fun aProposedChangeRunsOnlyAfterConfirm() {
    accountsOn.set(true)
    connectorsOn.set(true)
    calendarConnected.set(true)
    start()
    waitForText("Sign in to chat with SOLO AI")
    compose.onNodeWithText("Sign in").performClick()
    signIn()
    waitForText("Plan my week")
    val token = "v1." + "A".repeat(40)
    chatResponse = arrayOf("200", "text/event-stream",
      "event: delta\ndata: {\"text\":\"Tap Confirm to add it.\"}\n\n" +
        "event: done\ndata: {\"reply\":\"Tap Confirm to add it.\",\"actions\":[{\"token\":\"$token\",\"provider\":\"google_tasks\",\"title\":\"Add to Google Tasks\",\"lines\":[\"Call Dave\"],\"confirmLabel\":\"Add task\"}]}\n\n")
    send("Remind me to call Dave")
    waitForText("Add to Google Tasks")
    assertEquals("nothing runs before Confirm", null, lastAction("execute", "/api/solo-connect"))
    compose.onNodeWithTag("action-confirm").performClick()
    waitForText("Added \"Call Dave\" to Google Tasks.")
    val execute = JSONObject(lastAction("execute", "/api/solo-connect")!!.body)
    assertEquals(token, execute.getString("token"))
    compose.onNodeWithTag("action-confirm").assertDoesNotExist()
    compose.waitUntil(20000) { historyText()?.contains("\"state\":\"DONE\"") == true }
  }

  @Test fun cancellingAProposedChangeSendsNothing() {
    accountsOn.set(true)
    connectorsOn.set(true)
    start()
    waitForText("Sign in to chat with SOLO AI")
    compose.onNodeWithText("Sign in").performClick()
    signIn()
    waitForText("Plan my week")
    chatResponse = arrayOf("200", "text/event-stream",
      "event: done\ndata: {\"reply\":\"Tap Confirm to create it.\",\"actions\":[{\"token\":\"v1.${"B".repeat(40)}\",\"provider\":\"google_drive\",\"title\":\"Create a Google Doc\",\"lines\":[\"Quote 1043\"],\"confirmLabel\":\"Create Doc\"}]}\n\n")
    send("Make the quote a doc")
    waitForText("Create a Google Doc")
    compose.onNodeWithTag("action-cancel").performClick()
    waitForText("Cancelled. Nothing was changed.")
    assertEquals(null, lastAction("execute", "/api/solo-connect"))
  }

  // ---- 1.7.0: pinned chats, delete confirmation, appearance and voice settings ----------

  private fun settingsPrefs() = currentActivity!!.getSharedPreferences(SettingsStore.FILE, Context.MODE_PRIVATE)

  private fun openDrawer() {
    compose.onNodeWithContentDescription("Conversations and settings").performClick()
    waitForText("Settings and account")
  }

  private fun openSettings() {
    openDrawer()
    compose.onNodeWithText("Settings and account").performClick()
    waitForText("Appearance")
  }

  /** Two saved conversations, "First chat" then "Second chat" (newest). */
  private fun twoChats() {
    start()
    waitForText("Plan my week")
    send("First chat")
    waitForText("Hello from SOLO.")
    compose.onNodeWithContentDescription("New conversation").performClick()
    waitForText("Plan my week")
    send("Second chat")
    // Wait on the screen first: that also lets the app's main thread run.
    waitForText("Hello from SOLO.")
    compose.waitUntil(20000) { historyText()?.contains("Second chat") == true }
  }

  @Test fun aPinnedChatMovesToThePinnedSectionAndStaysPinned() {
    twoChats()
    openDrawer()
    compose.onNodeWithText("Pinned").assertDoesNotExist()
    compose.onNodeWithContentDescription("More options for First chat").performClick()
    compose.onNodeWithText("Pin").performClick()
    waitForText("Pinned")
    compose.onNodeWithContentDescription("Pinned", useUnmergedTree = true).assertExists()
    compose.waitUntil(20000) { historyText()?.contains("\"pinned\":true") == true }
    shot("drawer-pinned", "build/screenshots")
    // The pinned chat is listed above "Recent", even though it is older.
    val pinnedTop = compose.onNodeWithContentDescription("More options for First chat").fetchSemanticsNode().boundsInRoot.top
    val recentTop = compose.onNodeWithText("Recent").fetchSemanticsNode().boundsInRoot.top
    val secondTop = compose.onNodeWithContentDescription("More options for Second chat").fetchSemanticsNode().boundsInRoot.top
    assertTrue(pinnedTop < recentTop && recentTop < secondTop)
    compose.onNodeWithContentDescription("More options for First chat").performClick()
    compose.onNodeWithText("Unpin").performClick()
    compose.waitUntil(20000) { historyText()?.contains("\"pinned\":true") == false }
    compose.onNodeWithText("Pinned").assertDoesNotExist()
  }

  @Test fun deletingAChatAsksFirstByDefault() {
    twoChats()
    openDrawer()
    compose.onNodeWithContentDescription("More options for First chat").performClick()
    compose.onNodeWithText("Delete").performClick()
    waitForText("Delete this conversation?")
    shot("delete-confirm", "build/screenshots")
    compose.onNodeWithTag("cancel-delete-thread").performClick()
    compose.onNodeWithText("Delete this conversation?").assertDoesNotExist()
    assertTrue(historyText()!!.contains("First chat"))
    compose.onNodeWithContentDescription("More options for First chat").performClick()
    compose.onNodeWithText("Delete").performClick()
    compose.onNodeWithTag("confirm-delete-thread").performClick()
    compose.waitUntil(20000) { historyText()?.contains("First chat") == false }
    assertTrue(historyText()!!.contains("Second chat"))
  }

  @Test fun withAskingOffAChatIsDeletedAtOnceAndCanBeUndone() {
    twoChats()
    openSettings()
    compose.onNodeWithTag("ask-before-delete").performScrollTo().performClick()
    compose.waitUntil(20000) { !settingsPrefs().getBoolean("confirm_delete", true) }
    compose.onNodeWithContentDescription("Back").performClick()
    openDrawer()
    compose.onNodeWithContentDescription("More options for First chat").performClick()
    compose.onNodeWithText("Delete").performClick()
    compose.onNodeWithText("Delete this conversation?").assertDoesNotExist()
    waitForText("Conversation deleted")
    compose.waitUntil(20000) { historyText()?.contains("First chat") == false }
    compose.onNodeWithText("Undo").performClick()
    compose.waitUntil(20000) { historyText()?.contains("First chat") == true }
    compose.onNodeWithContentDescription("More options for First chat").assertExists()
  }

  @Test fun theLightThemeAppliesAtOnceAndIsSaved() {
    start()
    waitForText("Plan my week")
    openSettings()
    fun lightBars(): Boolean {
      compose.waitForIdle()
      var light = false
      scenario!!.onActivity {
        light = androidx.core.view.WindowCompat.getInsetsController(it.window, it.window.decorView).isAppearanceLightStatusBars
      }
      return light
    }
    assertFalse(lightBars())
    compose.onNodeWithTag("theme-light").performClick()
    compose.waitUntil(20000) { settingsPrefs().getString("theme", null) == "light" }
    compose.waitUntil(20000) { lightBars() }
    shot("settings-light", "build/screenshots")
    compose.onNodeWithContentDescription("Back").performClick()
    waitForText("Plan my week")
    shot("welcome-light", "build/screenshots")
    openSettings()
    compose.onNodeWithTag("theme-dark").performClick()
    compose.waitUntil(20000) { settingsPrefs().getString("theme", null) == "dark" && !lightBars() }
  }

  @Test fun theVoiceStyleIsSavedAndPreviewedProfessionalByDefault() {
    org.robolectric.shadows.ShadowTextToSpeech.addLanguageAvailability(java.util.Locale("en", "AU"))
    // Media volume up, so the "volume is off" notice (shown in Settings since 1.8.0) doesn't cover the buttons.
    (app.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager)
      .setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 5, 0)
    start()
    waitForText("Plan my week")
    ttsReady()
    openSettings()
    compose.onNodeWithTag("voice-style-professional").performScrollTo()
    shot("settings-voice", "build/screenshots")
    compose.onNodeWithTag("voice-style-friendly").performScrollTo().performClick()
    compose.waitUntil(20000) { lastSpoken() == VoiceStyle.FRIENDLY.preview }
    assertEquals("friendly", settingsPrefs().getString("voice_style", null))
    compose.onNodeWithTag("speed-faster").performScrollTo().performClick()
    compose.waitUntil(20000) { settingsPrefs().getString("speech_speed", null) == "faster" }
    compose.onNodeWithTag("voice-style-professional").performScrollTo().performClick()
    compose.waitUntil(20000) { lastSpoken() == VoiceStyle.PROFESSIONAL.preview }
  }

  @Test fun readAloudSkipsLinksCodeAndCitations() {
    org.robolectric.shadows.ShadowTextToSpeech.addLanguageAvailability(java.util.Locale("en", "AU"))
    chatResponse = json(200, """{"reply":"## Steps\n- Open https://example.com [1]\n- Run it\n```\nnpm start\n```"}""")
    start()
    waitForText("Plan my week")
    send("How?")
    waitForText("Run it")
    ttsReady()
    compose.onNodeWithContentDescription("Read aloud").performClick()
    compose.waitUntil(20000) { lastSpoken() == "Steps. Open the link in the chat. Run it. ${SpeechText.CODE}" }
  }

  // ---- 1.8.0 ------------------------------------------------------------------------------

  private val shots18 = System.getProperty("solo.shots18") ?: "build/screenshots/1.8.0"
  private val shots19 = System.getProperty("solo.shots19") ?: "build/screenshots/1.9.0"

  private fun composerText(): String {
    val node = compose.onNodeWithTag("composer").fetchSemanticsNode()
    return node.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.EditableText) { null }?.text.orEmpty()
  }

  private fun waitForTag(tag: String) = compose.waitUntil(20000) {
    compose.onAllNodes(androidx.compose.ui.test.hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
  }

  private fun tagGone(tag: String) = compose.onAllNodes(androidx.compose.ui.test.hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isEmpty()

  @Test fun theIntroductionShowsOnceAndCanBeSkipped() {
    app.getSharedPreferences(OnboardingStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
    start()
    waitForTag("onboarding")
    waitForText("Your business assistant")
    shot("01-onboarding-welcome", shots18)
    compose.onNodeWithTag("onboarding-next").performClick()
    waitForText("Your privacy")
    shot("02-onboarding-privacy", shots18)
    compose.onNodeWithTag("onboarding-next").performClick()
    waitForText("Get started")
    shot("03-onboarding-try-asking", shots18)
    compose.onNodeWithTag("onboarding-skip").performClick()
    waitForText("Plan my week")
    assertTrue(app.getSharedPreferences(OnboardingStore.FILE, Context.MODE_PRIVATE).getBoolean(OnboardingStore.DONE, false))
    // Seen once: a fresh start goes straight to the chat.
    scenario!!.close()
    scenario = ActivityScenario.launch(MainActivity::class.java)
    currentActivity = activity()
    waitForText("Plan my week")
    assertTrue(tagGone("onboarding"))
  }

  @Test fun exampleChipsFillTheMessageBoxWithoutSending() {
    start()
    waitForText("Plan my week")
    compose.onNodeWithTag("welcome").performScrollToNode(androidx.compose.ui.test.hasTestTag("examples"))
    waitForTag("examples")
    shot("04-chat-examples", shots18)
    val example = ExamplePrompts.ALL.first()
    compose.onNodeWithText(example).performScrollTo().performClick()
    compose.waitUntil(5000) { composerText() == example }
    assertEquals(0, chatCalls.get())
  }

  @Test fun quoteTemplateGoesIntoTheMessageBox() {
    start()
    waitForText("Plan my week")
    compose.onNodeWithTag("tools-button").performClick()
    waitForTag("tools")
    shot("05-tools", shots18)
    compose.onNodeWithTag("open-quote").performClick()
    waitForTag("tool-quote")
    compose.onNodeWithTag("field-client").performTextInput("Sam Lee")
    compose.onNodeWithTag("field-job").performTextInput("Repaint the bathroom ceiling")
    compose.onNodeWithTag("field-price").performTextInput("$850 including GST")
    shot("06-tools-quote", shots18)
    compose.onNodeWithTag("use-template").performScrollTo().performClick()
    compose.waitUntil(5000) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag("composer")).fetchSemanticsNodes().isNotEmpty() }
    compose.waitUntil(5000) { composerText().contains("Client name: Sam Lee") }
    assertTrue(composerText().startsWith("Write a clear, professional quote"))
    assertEquals("nothing is sent until Send", 0, chatCalls.get())
  }

  @Test fun gstCalculatorAddsAndRemovesGst() {
    start()
    waitForText("Plan my week")
    compose.onNodeWithTag("tools-button").performClick()
    waitForTag("gst")
    compose.onNodeWithTag("gst-amount").performScrollTo().performTextInput("100")
    compose.onNodeWithTag("gst-add").performClick()
    compose.waitUntil(5000) { compose.onAllNodes(hasText("$110.00"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    compose.onNodeWithTag("gst-remove").performClick()
    compose.onNodeWithTag("gst-amount").performTextClearance()
    compose.onNodeWithTag("gst-amount").performTextInput("110")
    compose.waitUntil(5000) { compose.onAllNodes(hasText("$10.00"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    assertTrue(compose.onAllNodes(hasText("$100.00"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())
    compose.onNodeWithTag("gst-copy").performScrollTo()
    shot("07-tools-gst", shots18)
  }

  @Test fun sharedTextOpensANewChatWithoutSending() {
    val share = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
      .putExtra(android.content.Intent.EXTRA_TEXT, "Can you quote a bathroom repaint for Sam?")
    start(intent = share)
    compose.waitUntil(20000) { runCatching { composerText() }.getOrDefault("") == "Can you quote a bathroom repaint for Sam?" }
    shot("08-shared-text", shots18)
    compose.waitForIdle()
    assertEquals(0, chatCalls.get())
  }

  @Test fun shareCardAfterFiveChatsCanBeDismissed() {
    app.getSharedPreferences(ReferralStore.FILE, Context.MODE_PRIVATE).edit().clear().putInt("chats", 4).commit()
    start()
    waitForText("Plan my week")
    send("Plan my week")
    waitForText("Hello from SOLO.")
    waitForTag("referral")
    compose.onNodeWithTag("referral").performScrollTo()
    shot("09-referral", shots18)
    assertTrue(app.getSharedPreferences(ReferralStore.FILE, Context.MODE_PRIVATE).getLong("shown", 0) > 0)
    compose.onNodeWithTag("referral-dismiss").performClick()
    compose.waitUntil(5000) { tagGone("referral") }
    // Not again for 30 days.
    send("And next week?")
    compose.waitUntil(20000) { chatCalls.get() == 2 }
    compose.waitForIdle()
    assertTrue(tagGone("referral"))
  }

  @Test fun exportMenuSharesTheConversationAsText() {
    start()
    waitForText("Plan my week")
    send("Plan my week")
    waitForText("Hello from SOLO.")
    compose.onNodeWithTag("chat-menu").performClick()
    waitForTag("export-text")
    for (tag in listOf("export-email", "export-pdf_share", "export-pdf_save")) waitForTag(tag)
    shot("10-export-menu", shots18)
    compose.onNodeWithTag("export-text").performClick()
    compose.waitForIdle()
    val started = org.robolectric.Shadows.shadowOf(currentActivity!! as android.app.Activity).nextStartedActivity
      ?: org.robolectric.Shadows.shadowOf(app as android.app.Application).nextStartedActivity
    assertNotNull(started)
    assertEquals(android.content.Intent.ACTION_CHOOSER, started.action)
    val inner = started.getParcelableExtra(android.content.Intent.EXTRA_INTENT, android.content.Intent::class.java)!!
    val text = inner.getStringExtra(android.content.Intent.EXTRA_TEXT)!!
    assertTrue(text, text.contains("You:\nPlan my week"))
    assertTrue(text, text.contains("SOLO AI:\nHello from SOLO."))
  }

  @Test fun remindMeSchedulesALocalReminder() {
    org.robolectric.Shadows.shadowOf(app as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    start()
    waitForText("Plan my week")
    send("Plan my week")
    waitForText("Hello from SOLO.")
    compose.onNodeWithContentDescription("Remind me").performClick()
    waitForTag("remind-in_1_hour")
    shot("11-remind-me", shots18)
    compose.onNodeWithTag("remind-in_1_hour").performClick()
    waitForText("Reminder set for")
    val work = androidx.work.WorkManager.getInstance(app).getWorkInfosByTag(Reminders.TAG).get()
    assertEquals(1, work.size)
    assertEquals(androidx.work.WorkInfo.State.ENQUEUED, work[0].state)
    // Let the confirmation go, so it doesn't cover the Settings item below.
    compose.waitUntil(20000) { compose.onAllNodes(hasText("Reminder set for", substring = true), useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
    // Settings can cancel every reminder.
    compose.onNodeWithContentDescription("Conversations and settings").performClick()
    waitForText("Settings and account")
    compose.onNodeWithText("Settings and account").performClick()
    waitForTag("cancel-reminders")
    compose.onNodeWithTag("cancel-reminders").performScrollTo().performClick()
    compose.waitUntil(20000) {
      androidx.work.WorkManager.getInstance(app).getWorkInfosByTag(Reminders.TAG).get()[0].state == androidx.work.WorkInfo.State.CANCELLED
    }
    waitForText("All reminders cancelled")
  }

  @Test fun jobPhotosAreForProOnly() {
    FeatureFlags.attachments = true
    start()
    waitForText("Plan my week")
    // Free (signed out) users don't get the button.
    assertTrue(tagGone("attach"))
  }

  @Test fun proUsersSendAShrunkJobPhotoWithTheirMessage() {
    FeatureFlags.attachments = true
    accountsOn.set(true)
    billingOn.set(true)
    proOn.set(true)
    chatResponse = json(200, """{"reply":"From the photo, the deck is about **4 × 3 m (12 m²)** with grey, weathered boards. A re-oil usually means:\n\n1. Clean and brighten the boards\n2. Light sand where it's rough\n3. Two coats of decking oil\n\nTell me your rate and I'll turn this into a quote."}""")
    start()
    waitForText("Sign in to chat with SOLO AI")
    compose.onNodeWithText("Sign in").performClick()
    signIn()
    waitForText("Plan my week")
    waitForTag("attach")
    // A 3000 x 2000 "camera" photo.
    val file = File(app.cacheDir, "deck.jpg")
    val big = Bitmap.createBitmap(3000, 2000, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(140, 110, 80)) }
    FileOutputStream(file).use { big.compress(Bitmap.CompressFormat.JPEG, 95, it) }
    scenario!!.onActivity {
      androidx.lifecycle.ViewModelProvider(it)[ChatViewModel::class.java]
        .setAttachment(Attachment(android.net.Uri.fromFile(file).toString(), "deck.jpg", "image/jpeg", file.length()))
    }
    waitForTag("attachment-chip")
    send("Rough quote to re-oil this deck?")
    waitForText("Two coats of decking oil")
    waitForTag("sent-photo")
    assertTrue(tagGone("attachment-chip"))
    val body = JSONObject(lastRequest("/api/solo-chat")!!.body)
    val photo = body.getJSONObject("photo")
    assertEquals("image/jpeg", photo.getString("mimeType"))
    val bytes = android.util.Base64.decode(photo.getString("data"), android.util.Base64.DEFAULT)
    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    assertEquals(1280, bounds.outWidth)
    assertEquals(853, bounds.outHeight)
    shot("2-job-photo", shots19)
    // The photo goes with that message only.
    chatResponse = json(200, """{"reply":"Done."}""")
    send("Thanks")
    waitForText("Done.")
    assertFalse(JSONObject(lastRequest("/api/solo-chat")!!.body).has("photo"))
  }

}

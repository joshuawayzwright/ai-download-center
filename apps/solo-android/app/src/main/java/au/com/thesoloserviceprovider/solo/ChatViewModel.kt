package au.com.thesoloserviceprovider.solo

import android.app.Application
import android.net.Uri
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

/**
 * All SOLO AI app logic. Talks only to the shared SOLO API and never holds provider secrets.
 * The rules here match the reviewed Java client: temporary errors never sign the user out,
 * a refresh can't resurrect a signed-out session, and failed or stopped turns never join
 * the conversation history.
 */
class ChatViewModel(app: Application) : AndroidViewModel(app) {
  companion object {
    val REPORT_REASONS = listOf("harmful", "hateful", "sexual", "misleading", "other")
    private const val STREAM_FRAME_MS = 50L
    private const val SYNC_INTERVAL_MS = 30_000L
    const val NO_VOICE = "Read aloud needs a voice on your phone. Open Settings, search for \"Text-to-speech\", " +
      "choose Speech Recognition and Synthesis from Google, and install English (Australia)."
  }

  private val endpoint = SoloConfig.endpointOverride ?: BuildConfig.SOLO_API_URL
  private val agent = "SOLOAI-Android/" + BuildConfig.VERSION_NAME
  private val session = SessionStore(app)
  private val api = SoloApi(endpoint, { session.accessToken() }, agent)
  private val account = AccountApi(endpoint, agent)
  private val store = HistoryStore(File(app.filesDir, "conversations.json"))
  private val settings = SettingsStore(app.getSharedPreferences(SettingsStore.FILE, android.content.Context.MODE_PRIVATE))
  private val onboardingStore = OnboardingStore(app.getSharedPreferences(OnboardingStore.FILE, android.content.Context.MODE_PRIVATE))
  private val referralStore = ReferralStore(app.getSharedPreferences(ReferralStore.FILE, android.content.Context.MODE_PRIVATE))

  // Settings are read before the first frame, so the chosen theme shows straight away.
  private val _state = MutableStateFlow(UiState(theme = settings.theme, confirmDelete = settings.confirmDelete,
    voiceStyle = settings.voiceStyle, speechSpeed = settings.speechSpeed, onboarding = onboardingStore.shouldShow))
  val state: StateFlow<UiState> = _state.asStateFlow()

  private val _notices = Channel<String>(Channel.BUFFERED)
  /** One-off messages for a snackbar. */
  val notices = _notices.receiveAsFlow()

  private var threads: MutableList<ChatThread> = mutableListOf()
  private var conversation = Conversation().apply { setStream(true) }
  /** Invalidates in-flight sends when the conversation changes. */
  private var generation = 0
  /** Invalidates in-flight service checks when a newer check starts. */
  private var serviceGeneration = 0
  private var sendJob: Job? = null
  private var tts: TextToSpeech? = null
  private val reviewStore = ReviewStore(app)
  /** No rating request in a session where the user reported a reply. */
  private var reportedThisSession = false

  private val _reviewRequests = Channel<Unit>(Channel.CONFLATED)
  /** Ask Google Play to show its rating dialog (the activity launches it). */
  val reviewRequests = _reviewRequests.receiveAsFlow()

  init {
    viewModelScope.launch(Dispatchers.IO) {
      threads = store.load().sortedByDescending { it.updatedAt }.toMutableList()
      val voice = VoiceListener.isAvailable(app)
      _state.update { it.copy(threads = summaries(), voiceAvailable = voice) }
    }
    checkService()
    startTts()
  }

  // ---- Service and account ----------------------------------------------------

  fun checkService() {
    val gen = ++serviceGeneration
    _state.update { it.copy(service = ServiceState.CHECKING, statusMessage = null) }
    viewModelScope.launch(Dispatchers.IO) {
      val probe = api.probe()
      var status: AccountApi.Status? = null
      var unverified = false
      if (probe != 0 && probe != 404 && probe != 410) {
        val epoch = session.epoch()
        val token = currentAccessToken()
        status = account.status(token)
        val serverTrouble = !status.reachable || status.httpStatus == 429 || status.httpStatus >= 500
        if (token != null && status.httpStatus == 401) {
          session.clearIfCurrent(epoch) // the server definitively rejected this session
          status = account.status(null)
        } else if (session.hasSession() && (token == null || serverTrouble)) {
          unverified = true // temporary: keep the stored sign-in
        }
      }
      if (gen != serviceGeneration) return@launch
      val st = status
      val service = when {
        probe == 0 -> ServiceState.OFFLINE
        probe == 404 || probe == 410 -> ServiceState.CLOSED
        unverified -> ServiceState.UNVERIFIED
        st != null && st.enabled && !st.authenticated -> ServiceState.SIGNED_OUT
        else -> ServiceState.READY
      }
      _state.update {
        it.copy(
          service = service,
          accountsEnabled = st?.enabled == true,
          signupEnabled = st?.enabled == true && st.signupEnabled,
          recoveryEnabled = st?.enabled == true && st.recoveryEnabled,
          signedIn = session.hasSession(),
          email = st?.email ?: session.email(),
          tier = if (st?.authenticated == true) st.tier else it.tier.takeIf { session.hasSession() },
          remainingDaily = (if (st?.authenticated == true) st.remainingDaily else null) ?: it.remainingDaily.takeIf { session.hasSession() },
          dailyLimit = (if (st?.authenticated == true) st.dailyLimit else null) ?: it.dailyLimit.takeIf { session.hasSession() },
        )
      }
      if (st?.authenticated == true) {
        loadConnections()
        loadPro()
        withContext(Dispatchers.Main) { syncPurchases(force = true) }
      } else clearConnections()
    }
  }

  // ---- Connected apps --------------------------------------------------------------

  private fun clearConnections() {
    _state.update { it.copy(connectorsAvailable = false, connectorsPro = false, connectedApps = emptyList(), connectorBusy = null) }
  }

  private fun applyConnections(c: AccountApi.Connections) {
    if (c.httpStatus != 200) {
      // Switched off on the server: hide the section. A temporary failure keeps what is shown.
      if (!c.available) clearConnections()
      return
    }
    _state.update {
      it.copy(connectorsAvailable = true, connectorsPro = c.pro,
        connectedApps = c.apps.map { a -> ConnectedApp(a.provider, a.name, a.connected, a.access, a.builtin) })
    }
  }

  /** Reads which apps are connected. IO thread only. */
  private fun loadConnections() {
    val token = currentAccessToken() ?: return
    applyConnections(account.connections(token))
  }

  /** Re-reads connected apps, e.g. on return from the browser. [announce]: say what changed. */
  fun refreshConnections(announce: Boolean = false) {
    if (!session.hasSession()) return
    val before = _state.value.connectedApps.filter { it.connected }.map { it.provider }.toSet()
    viewModelScope.launch(Dispatchers.IO) {
      loadConnections()
      if (!announce) return@launch
      val now = _state.value.connectedApps.filter { it.connected }
      now.firstOrNull { it.provider !in before }?.let { notify("${it.name} is connected") }
    }
  }

  /** Starts connecting [provider]. Returns the link to open in the browser, or null after a notice. */
  suspend fun connect(provider: String): String? = withContext(Dispatchers.IO) {
    _state.update { it.copy(connectorBusy = provider) }
    try {
      val token = currentAccessToken() ?: run { notify("Sign in again to connect apps."); return@withContext null }
      val start = account.connect(token, provider)
      if (start.url == null) notify(start.error ?: "Couldn't start connecting. Please try again.")
      start.url
    } finally {
      _state.update { it.copy(connectorBusy = null) }
    }
  }

  /** Opens Google's file picker so the user chooses which Drive files SOLO may open. */
  suspend fun pickDriveFiles(): String? = withContext(Dispatchers.IO) {
    _state.update { it.copy(connectorBusy = "google_drive") }
    try {
      val token = currentAccessToken() ?: run { notify("Sign in again to pick files."); return@withContext null }
      val start = account.pick(token, "google_drive")
      if (start.url == null) notify(start.error ?: "Couldn't open Google Drive. Please try again.")
      start.url
    } finally {
      _state.update { it.copy(connectorBusy = null) }
    }
  }

  // ---- Confirm cards ---------------------------------------------------------------

  private fun updateAction(messageId: String, token: String, change: (ActionCard) -> ActionCard) {
    _state.update { s ->
      s.copy(messages = s.messages.map { m ->
        if (m.id != messageId) m else m.copy(actions = m.actions.map { if (it.token == token) change(it) else it })
      })
    }
  }

  /** The user tapped Confirm: ask the server to make the change (it runs each card once). */
  fun confirmAction(messageId: String, token: String) {
    val card = _state.value.messages.firstOrNull { it.id == messageId }?.actions?.firstOrNull { it.token == token } ?: return
    if (card.state != ActionState.PENDING) return
    if (card.provider == "phone_sms") { openMessage(messageId, card); return }
    if (card.open != null) { openPhoneApp(messageId, card); return }
    updateAction(messageId, token) { it.copy(state = ActionState.RUNNING) }
    viewModelScope.launch(Dispatchers.IO) {
      val access = currentAccessToken()
      val result = if (access == null) AccountApi.ActionResult(false, "Sign in again, then tap Confirm.", null)
        else account.execute(access, token)
      updateAction(messageId, token) {
        it.copy(state = if (result.ok) ActionState.DONE else if (access == null) ActionState.PENDING else ActionState.FAILED,
          result = result.message, url = result.url, code = result.code)
      }
      withContext(Dispatchers.Main) {
        saveCurrent(_state.value.messages)
        if (result.ok) goodMoment()
      }
    }
  }

  /**
   * A text message card never goes through the server: Confirm opens the phone's messages app
   * (or WhatsApp) with the number and text filled in, and the user presses send there.
   */
  private fun openMessage(messageId: String, card: ActionCard) {
    val to = card.messageTo
    val body = card.body
    val intent = if (to == null || body == null) null else MessageIntents.build(to, body, card.messageChannel)
    val opened = intent != null && try {
      getApplication<Application>().startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
      true
    } catch (_: android.content.ActivityNotFoundException) {
      false
    }
    val app = if (card.messageChannel == "whatsapp") "WhatsApp" else "your messages app"
    updateAction(messageId, card.token) {
      if (opened) it.copy(state = ActionState.DONE, result = "Opened $app. Check the message, then press send.")
      else it.copy(state = ActionState.FAILED, result = "Couldn't open $app on this phone.")
    }
    saveCurrent(_state.value.messages)
    if (opened) goodMoment()
  }

  /**
   * A phone app card never goes through the server: Confirm opens the phone's own phone, maps,
   * email or calendar app with the details filled in, and the user finishes there.
   */
  private fun openPhoneApp(messageId: String, card: ActionCard) {
    val open = card.open ?: return
    val intent = PhoneIntents.build(open)
    val opened = intent != null && try {
      getApplication<Application>().startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
      true
    } catch (_: android.content.ActivityNotFoundException) {
      false
    }
    val (app, next) = PhoneIntents.describe(open)
    updateAction(messageId, card.token) {
      if (opened) it.copy(state = ActionState.DONE, result = "Opened $app. $next")
      else it.copy(state = ActionState.FAILED, result = "Couldn't open $app on this phone.")
    }
    saveCurrent(_state.value.messages)
    if (opened) goodMoment()
  }

  fun cancelAction(messageId: String, token: String) {
    updateAction(messageId, token) { if (it.state == ActionState.PENDING) it.copy(state = ActionState.CANCELLED) else it }
    saveCurrent(_state.value.messages)
  }

  fun disconnect(provider: String) {
    val name = _state.value.connectedApps.firstOrNull { it.provider == provider }?.name ?: "The app"
    _state.update { it.copy(connectorBusy = provider) }
    viewModelScope.launch(Dispatchers.IO) {
      try {
        val token = currentAccessToken() ?: run { notify("Sign in again to disconnect apps."); return@launch }
        val result = account.disconnect(token, provider)
        if (result.httpStatus == 200) {
          applyConnections(result)
          notify("$name is disconnected")
        } else notify(result.error ?: "Couldn't disconnect. Please try again.")
      } finally {
        _state.update { it.copy(connectorBusy = null) }
      }
    }
  }

  /** A usable access token, refreshing once if only a refresh token is held. IO thread only. */
  private fun currentAccessToken(): String? {
    session.accessToken()?.let { return it }
    val epoch = session.epoch()
    val refresh = session.refreshToken() ?: return null
    val renewed = account.refresh(refresh)
    if (renewed.ok()) {
      return if (session.saveIfCurrent(epoch, renewed.accessToken, renewed.refreshToken, renewed.expiresIn,
          renewed.status.email)) renewed.accessToken else null
    }
    if (renewed.status.httpStatus == 401 || renewed.status.httpStatus == 403) session.clearIfCurrent(epoch)
    return null
  }

  /**
   * The email and password from the current create-account or sign-in attempt, kept only in
   * memory so the app can sign in straight after the code is verified (the server returns no
   * session) or send a new code. Never persisted; cleared after sign-in or when the sheet closes.
   */
  private var pendingEmail: String? = null
  private var pendingPassword: String? = null

  private fun rememberCredentials(email: String, password: String) {
    pendingEmail = email.trim(); pendingPassword = password
  }

  fun clearPendingCredentials() {
    pendingEmail = null; pendingPassword = null
  }

  /** Signs in. An unverified address returns [AccountResult.needsCode]. */
  suspend fun signIn(email: String, password: String): AccountResult = withContext(Dispatchers.IO) {
    val result = account.login(email, password)
    if (!result.ok()) {
      if (result.status.code == "email_not_confirmed") {
        rememberCredentials(email, password)
        return@withContext AccountResult(result.status.error, needsCode = true)
      }
      return@withContext AccountResult.fail(result.status.error ?: "Sign-in failed.")
    }
    clearPendingCredentials()
    session.save(result.accessToken, result.refreshToken, result.expiresIn, result.status.email ?: email.trim())
    withContext(Dispatchers.Main) { checkService() }
    AccountResult.OK
  }

  /** Creates an account; on success an 8-digit code is on its way to [email]. */
  suspend fun signUp(email: String, password: String): AccountResult = withContext(Dispatchers.IO) {
    val result = account.signup(email, password)
    if (!result.ok) return@withContext AccountResult.fail(result.message)
    rememberCredentials(email, password)
    AccountResult.OK
  }

  /** Sends a new code for an unverified address (sign-up again, which the server answers neutrally). */
  suspend fun resendCode(email: String): AccountResult = withContext(Dispatchers.IO) {
    val password = pendingPassword
    if (password == null || pendingEmail != email.trim()) {
      return@withContext AccountResult.fail("Go back and enter your email and password again to get a new code.")
    }
    val result = account.signup(email, password)
    if (result.ok) AccountResult.OK else AccountResult.fail(result.message)
  }

  /** Verifies the address with the emailed code, then signs in with the remembered password. */
  suspend fun verifyEmail(email: String, code: String): AccountResult = withContext(Dispatchers.IO) {
    val result = account.verifyEmail(email, code)
    if (!result.ok) return@withContext AccountResult.fail(result.message)
    val password = pendingPassword
    if (password == null || pendingEmail != email.trim()) {
      return@withContext AccountResult.fail("Your email is confirmed. Sign in with your password to continue.")
    }
    signIn(email, password)
  }

  /** Asks for a password reset code. */
  suspend fun requestReset(email: String): AccountResult = withContext(Dispatchers.IO) {
    val result = account.requestReset(email)
    if (result.ok) AccountResult.OK else AccountResult.fail(result.message)
  }

  /** Sets a new password with the emailed code, then signs in with it. */
  suspend fun resetPassword(email: String, code: String, password: String): AccountResult = withContext(Dispatchers.IO) {
    val result = account.resetPassword(email, code, password)
    if (!result.ok) return@withContext AccountResult.fail(result.message)
    signIn(email, password)
  }

  /**
   * Permanently deletes the signed-in account on the server, then signs out and clears the
   * conversations saved on this phone. Returns null on success, or the error to show.
   */
  suspend fun deleteAccount(): String? = withContext(Dispatchers.IO) {
    var token = currentAccessToken()
      ?: return@withContext if (session.hasSession()) "Couldn't confirm your sign-in. Check your connection and try again."
      else "Sign in again to delete your account."
    var result = account.deleteAccount(token)
    if (result.httpStatus == 401 && session.refreshToken() != null) {
      // An expired access token: refresh once and try again.
      session.invalidateAccess()
      token = currentAccessToken() ?: return@withContext "Sign in again to delete your account."
      result = account.deleteAccount(token)
    }
    if (!result.ok) return@withContext result.message
    session.clear()
    withContext(Dispatchers.Main) {
      stopGenerating()
      threads.clear()
      newChat()
      _state.update { it.copy(threads = emptyList(), signedIn = false, email = null, tier = null,
        remainingDaily = null, dailyLimit = null) }
      clearConnections()
      clearPro()
      notify("Your SOLO AI account was deleted")
      checkService()
    }
    store.clear()
    null
  }

  fun signOut() {
    val access = session.accessToken()
    val refresh = session.refreshToken()
    session.clear()
    stopGenerating()
    _state.update { it.copy(signedIn = false, email = null, tier = null, remainingDaily = null, dailyLimit = null) }
    clearConnections()
    clearPro()
    viewModelScope.launch(Dispatchers.IO) { account.logout(access, refresh) }
    notify("Signed out")
    checkService()
  }

  // ---- Threads -----------------------------------------------------------------

  private fun summaries() = threads.map { ThreadSummary(it.id, it.title, it.updatedAt, it.pinned) }

  fun newChat() {
    stopVoice()
    stopGenerating()
    generation++
    conversation = Conversation().apply { setStream(true) }
    _state.update { it.copy(currentThreadId = null, messages = emptyList(), sending = false, streamingText = "",
      referral = false, attachment = null) }
  }

  fun openThread(id: String) {
    stopVoice()
    val t = threads.firstOrNull { it.id == id } ?: return
    stopGenerating()
    generation++
    conversation = Conversation().apply { setStream(true); restore(t.history) }
    _state.update { it.copy(currentThreadId = id, messages = t.messages, sending = false, streamingText = "", referral = false) }
  }

  /** The conversation deleted last, kept in memory only so the snackbar's Undo can bring it back. */
  private var lastDeleted: Pair<Int, ChatThread>? = null

  fun deleteThread(id: String) {
    val index = threads.indexOfFirst { it.id == id }
    if (index < 0) return
    lastDeleted = index to threads.removeAt(index)
    if (_state.value.currentThreadId == id) newChat()
    persist()
  }

  /** Puts back the conversation deleted last (Undo). True if there was one. */
  fun undoDelete(): Boolean {
    val (index, thread) = lastDeleted ?: return false
    lastDeleted = null
    if (threads.any { it.id == thread.id }) return false
    threads.add(index.coerceAtMost(threads.size), thread)
    persist()
    return true
  }

  /** Pins a conversation to the top of the drawer, or unpins it. Its date doesn't change. */
  fun togglePin(id: String) {
    val index = threads.indexOfFirst { it.id == id }
    if (index < 0) return
    threads[index] = threads[index].copy(pinned = !threads[index].pinned)
    persist()
  }

  // ---- Settings -------------------------------------------------------------------

  fun setTheme(mode: ThemeMode) {
    settings.theme = mode
    _state.update { it.copy(theme = mode) }
  }

  fun setConfirmDelete(on: Boolean) {
    settings.confirmDelete = on
    _state.update { it.copy(confirmDelete = on) }
  }

  fun clearAllHistory() {
    threads.clear()
    lastDeleted = null
    newChat()
    viewModelScope.launch(Dispatchers.IO) { store.clear() }
    _state.update { it.copy(threads = emptyList()) }
    notify("All conversations deleted from this phone")
  }

  private fun saveCurrent(messages: List<ChatMessage>) {
    if (messages.isEmpty()) return
    val id = _state.value.currentThreadId ?: UUID.randomUUID().toString()
    val title = messages.firstOrNull { it.role == Role.USER }?.text?.lineSequence()?.firstOrNull()
      ?.take(48)?.trim().orEmpty().ifEmpty { "New conversation" }
    val existing = threads.indexOfFirst { it.id == id }
    val thread = ChatThread(id, if (existing >= 0) threads[existing].title else title,
      System.currentTimeMillis(), messages, conversation.history().toList(),
      pinned = existing >= 0 && threads[existing].pinned)
    if (existing >= 0) threads.removeAt(existing)
    threads.add(0, thread)
    _state.update { it.copy(currentThreadId = id) }
    persist()
  }

  private fun persist() {
    val snapshot = threads.toList()
    _state.update { it.copy(threads = summaries()) }
    viewModelScope.launch(Dispatchers.IO) {
      try { store.save(snapshot) } catch (e: Exception) { /* storage full: keep in memory */ }
    }
  }

  // ---- Sending -------------------------------------------------------------------

  fun send(raw: String) {
    val text = raw.trim()
    val s = _state.value
    if (s.sending || !s.canChat || Conversation.validateDraft(text) != null) return
    val attached = s.attachment?.takeIf { FeatureFlags.attachments && it.isImage }
    if (attached == null) { sendWith(text, null, null); return }
    // A job photo (SOLO AI Pro): shrink it on the phone first, off the main thread.
    _state.update { it.copy(sending = true, streamingText = "", toolNote = "Preparing your photo") }
    viewModelScope.launch(Dispatchers.IO) {
      val photo = PhotoShrinker.shrink(getApplication(), Uri.parse(attached.uri))
      withContext(Dispatchers.Main) {
        _state.update { it.copy(sending = false, toolNote = null) }
        if (photo == null) notify("SOLO couldn't read that photo. Try a different one.")
        else sendWith(text, photo, attached.name)
      }
    }
  }

  private fun sendWith(text: String, photo: Conversation.Photo?, photoName: String?) {
    val s = _state.value
    if (s.sending || !s.canChat) return
    conversation.setConnectors(if (s.connectorsPro) s.connectedApps.filter { it.connected }.map { it.provider } else emptyList())
    val request = try {
      conversation.prepare(text, UUID.randomUUID().toString(), photo)
    } catch (e: Exception) {
      notify("That message is too long to send.")
      return
    }
    val base = s.messages.filterNot { it.role == Role.USER && it.status == MessageStatus.FAILED }
    val userMessage = ChatMessage(UUID.randomUUID().toString(), Role.USER, text, photoName = photoName)
    _state.update { it.copy(messages = base + userMessage, sending = true, streamingText = "", toolNote = null,
      referral = false, attachment = null) }
    val gen = generation
    val signedIn = session.hasSession()
    val live = StringBuilder()
    sendJob = viewModelScope.launch(Dispatchers.IO) {
      // Repaint streamed text at a steady frame rate rather than on every token.
      val painter = launch {
        while (true) {
          delay(STREAM_FRAME_MS)
          val now = synchronized(live) { live.toString() }
          if (gen == generation) _state.update { if (it.streamingText != now) it.copy(streamingText = now) else it }
        }
      }
      val listener = object : SoloApi.DeltaListener {
        override fun onDelta(text: String) { synchronized(live) { live.append(text) } }
        override fun onTool(provider: String, label: String) {
          if (gen == generation) _state.update { it.copy(toolNote = label) }
        }
      }
      var attempt = request
      var result: SoloApi.Result
      val token = if (signedIn) currentAccessToken() else null
      if (signedIn && token == null) {
        result = if (session.hasSession())
          SoloApi.Result.failure(0, "Couldn't confirm your sign-in. Check your connection and try again.", "session_unconfirmed")
        else SoloApi.Result.failure(401, "Please sign in again.", "session_expired")
      } else {
        result = api.send(attempt, listener)
        // An expired access token is rejected before any quota is used, so one refresh and
        // resend (with a fresh request ID) is safe.
        if (signedIn && result.status == 401 && session.refreshToken() != null) {
          session.invalidateAccess()
          if (currentAccessToken() != null) {
            attempt = conversation.prepare(text, UUID.randomUUID().toString(), photo)
            result = api.send(attempt, listener)
          }
        }
      }
      painter.cancel()
      if (gen != generation) return@launch
      withContext(Dispatchers.Main) { finishSend(text, userMessage, attempt, result, signedIn) }
    }
  }

  private fun finishSend(text: String, user: ChatMessage, sent: Conversation.Request, r: SoloApi.Result, signedIn: Boolean) {
    val current = _state.value.messages
    if (r.ok) {
      conversation.commit(sent, r.reply)
      val reply = ChatMessage(UUID.randomUUID().toString(), Role.SOLO, r.reply,
        requestId = if (signedIn) sent.requestId else null, truncated = r.truncated,
        sources = r.sources.map { Source(it.title, it.url) }, connectors = r.connectors.toList(),
        actions = r.actions.map { ActionCard(it.token, it.provider, it.title, it.lines.toList(), it.confirmLabel, body = it.body,
          messageTo = it.messageTo, messageChannel = it.messageChannel, open = it.open) })
      val messages = current + reply
      _state.update {
        it.copy(messages = messages, sending = false, streamingText = "", toolNote = null,
          remainingDaily = r.remainingDaily ?: it.remainingDaily)
      }
      saveCurrent(messages)
      afterVoiceReply(reply)
      goodMoment()
      referralMoment()
      return
    }
    if (r.code == "cancelled") {
      // Stopped by the user: keep what arrived, but it never joins the history.
      val partial = r.partial?.trim().orEmpty()
      val messages = if (partial.isNotEmpty())
        current + ChatMessage(UUID.randomUUID().toString(), Role.SOLO, partial, MessageStatus.STOPPED)
      else current.dropLast(1)
      _state.update { it.copy(messages = messages, sending = false, streamingText = "", toolNote = null) }
      if (partial.isNotEmpty()) saveCurrent(messages)
      return
    }
    if (r.status == 400 && r.code == null && conversation.useLegacyAssistantLimit()) {
      // An older server rejected long history: resend once with the original limits.
      _state.update { it.copy(messages = current.dropLast(1), sending = false, streamingText = "") }
      send(text)
      return
    }
    val error = ProText.failureText(r.code, r.error, _state.value.isPro)
    val failed = user.copy(status = MessageStatus.FAILED, error = error, errorCode = r.code)
    _state.update { it.copy(messages = current.dropLast(1) + failed, sending = false, streamingText = "", toolNote = null) }
    pauseVoice(error ?: "SOLO couldn't answer that. Tap Talk to try again.")
    when {
      signedIn && r.status == 401 -> {
        session.clear()
        _state.update {
          it.copy(service = if (it.accountsEnabled) ServiceState.SIGNED_OUT else ServiceState.CLOSED,
            statusMessage = r.error, signedIn = false)
        }
      }
      ServicePolicy.meansClosed(r) ->
        _state.update { it.copy(service = ServiceState.CLOSED, statusMessage = r.error) }
    }
  }

  fun retry(message: ChatMessage) {
    _state.update { s -> s.copy(messages = s.messages.filterNot { it.id == message.id }) }
    send(message.text)
  }

  /** Asks again for a fresh answer to the last question. */
  fun regenerate() {
    val s = _state.value
    if (s.sending || !s.canChat) return
    val lastSolo = s.messages.lastOrNull() ?: return
    if (lastSolo.role != Role.SOLO || lastSolo.status != MessageStatus.DONE) return
    val lastUser = s.messages.dropLast(1).lastOrNull { it.role == Role.USER } ?: return
    val history = conversation.history().toList()
    if (history.size >= 2) conversation.restore(history.dropLast(2))
    val trimmed = s.messages.dropLast(1).dropLastWhile { it.id == lastUser.id }
    _state.update { it.copy(messages = trimmed) }
    send(lastUser.text)
  }

  fun stopGenerating() {
    stopVoice()
    if (!_state.value.sending) return
    // Disconnecting can touch the network, so never on the main thread.
    viewModelScope.launch(Dispatchers.IO) { api.cancel() }
  }

  // ---- Reporting ------------------------------------------------------------------

  fun report(message: ChatMessage, reasonIndex: Int, note: String) {
    val requestId = message.requestId ?: return
    val reason = REPORT_REASONS.getOrElse(reasonIndex) { "other" }
    reportedThisSession = true
    val reported = Conversation.truncate(message.text, Conversation.MAX_ASSISTANT_CHARS)
    viewModelScope.launch(Dispatchers.IO) {
      val token = currentAccessToken()
      if (token == null) { notify("Sign in again to send this report."); return@launch }
      val result = account.report(token, requestId, reason, note, reported)
      notify(if (result.ok) "Thanks. The reply was reported for review." else result.message)
    }
  }

  // ---- Read aloud -----------------------------------------------------------------
  // The phone's own text-to-speech engine reads replies on the device. It is started
  // when the app opens, so the first tap on the speaker speaks straight away.

  private enum class Tts { OFF, STARTING, READY, FAILED }
  private var ttsStatus = Tts.OFF
  /** A reply tapped while the engine was still starting: (message id, text). */
  private var pendingSpeech: Pair<String, String>? = null

  private fun startTts() {
    if (tts != null && ttsStatus != Tts.FAILED) return
    tts?.shutdown()
    ttsStatus = Tts.STARTING
    tts = try {
      TextToSpeech(getApplication()) { status -> onTtsReady(status) }
    } catch (e: Exception) {
      ttsStatus = Tts.FAILED
      null
    }
  }

  private fun onTtsReady(status: Int) {
    val engine = tts
    if (status != TextToSpeech.SUCCESS || engine == null || !chooseVoice(engine)) {
      ttsStatus = Tts.FAILED
      if (pendingSpeech != null) {
        pendingSpeech = null
        _state.update { it.copy(speakingMessageId = null) }
        notify(NO_VOICE)
      }
      return
    }
    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
      override fun onStart(id: String?) {}
      override fun onDone(id: String?) {
        _state.update { if (it.speakingMessageId == id) it.copy(speakingMessageId = null) else it }
        if (id != null && id == voiceUtterance) viewModelScope.launch(Dispatchers.Main) { onVoiceSpoken(id) }
      }
      @Deprecated("Deprecated in Java") override fun onError(id: String?) { onDone(id) }
      override fun onError(id: String?, errorCode: Int) {
        onDone(id)
        notify("Read aloud stopped. Check your phone's text-to-speech voice and media volume.")
      }
    })
    applyVoice(engine)
    ttsStatus = Tts.READY
    pendingSpeech?.let { (id, text) -> pendingSpeech = null; speakNow(engine, id, text) }
  }

  /** Every English-capable voice the engine reported, kept so an offline phone can swap in an on-phone copy. */
  private var voiceInfos: List<VoiceInfo> = emptyList()

  private fun online(): Boolean = try {
    val cm = getApplication<Application>().getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
    cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
  } catch (e: Exception) { true }

  /** Before speaking: the chosen natural (online) voice, or its on-phone copy while offline. */
  private fun useReachableVoice(engine: TextToSpeech) {
    val chosen = _state.value.selectedVoice ?: return
    val name = VoiceCatalog.reachable(chosen, voiceInfos, online())
    if (engine.voice?.name == name) return
    val voice = try { engine.voices.orEmpty().firstOrNull { it.name == name } } catch (e: Exception) { null } ?: return
    try { engine.voice = voice; applySpeechParams(engine) } catch (e: Exception) {}
  }

  private val voicePrefs by lazy { getApplication<Application>().getSharedPreferences("solo_voice", android.content.Context.MODE_PRIVATE) }

  /** Uses the chosen voice (a male one by default) in the chosen style and speed, and lists the choices. */
  private fun applyVoice(engine: TextToSpeech) {
    val installed = try {
      engine.voices.orEmpty().filterNot { TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED in it.features.orEmpty() }
    } catch (e: Exception) { emptyList() }
    voiceInfos = installed.map { VoiceInfo(it.name, it.locale, it.isNetworkConnectionRequired, it.quality, it.latency) }
    val options = VoiceCatalog.options(voiceInfos)
    val chosen = VoiceCatalog.choose(options, voicePrefs.getString("voice", null))
    chosen?.let { option -> installed.firstOrNull { it.name == option.name }?.let { v -> try { engine.voice = v } catch (e: Exception) {} } }
    applySpeechParams(engine)
    _state.update { it.copy(voiceOptions = options, selectedVoice = chosen?.name) }
  }

  /** The voice style's pitch and pace, at the chosen speaking speed. */
  private fun applySpeechParams(engine: TextToSpeech) {
    val params = SpeechParams.of(_state.value.voiceStyle, _state.value.speechSpeed)
    try { engine.setPitch(params.pitch); engine.setSpeechRate(params.rate) } catch (e: Exception) {}
  }

  fun setVoiceStyle(style: VoiceStyle) {
    settings.voiceStyle = style
    _state.update { it.copy(voiceStyle = style) }
    val engine = tts ?: return
    if (ttsStatus != Tts.READY) return
    applySpeechParams(engine)
    previewVoice()
  }

  fun setSpeechSpeed(speed: SpeechSpeed) {
    settings.speechSpeed = speed
    _state.update { it.copy(speechSpeed = speed) }
    val engine = tts ?: return
    if (ttsStatus != Tts.READY) return
    applySpeechParams(engine)
    previewVoice()
  }

  /** Switches SOLO's read-aloud voice and plays a short sample. */
  fun selectVoice(name: String) {
    val engine = tts ?: return
    if (ttsStatus != Tts.READY) return
    val voice = try { engine.voices.orEmpty().firstOrNull { it.name == name } } catch (e: Exception) { null } ?: return
    try { engine.voice = voice } catch (e: Exception) { notify("That voice isn't available right now."); return }
    voicePrefs.edit().putString("voice", name).apply()
    _state.update { it.copy(selectedVoice = name) }
    previewVoice()
  }

  fun previewVoice() {
    val engine = tts ?: return
    if (ttsStatus != Tts.READY) { notify(NO_VOICE); return }
    stopVoice()
    if (mediaVolumeOff()) notify("Your media volume is off. Turn it up to hear SOLO.")
    useReachableVoice(engine)
    engine.speak(_state.value.voiceStyle.preview, TextToSpeech.QUEUE_FLUSH, null, "voice-preview")
  }

  /** Australian English if the phone has it, otherwise any English voice. */
  private fun chooseVoice(engine: TextToSpeech): Boolean {
    for (locale in listOf(Locale("en", "AU"), Locale.UK, Locale.US, Locale.ENGLISH)) {
      val result = try { engine.setLanguage(locale) } catch (e: Exception) { TextToSpeech.LANG_NOT_SUPPORTED }
      if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) return true
    }
    return false
  }

  fun toggleSpeak(message: ChatMessage) {
    stopVoice()
    if (_state.value.speakingMessageId == message.id) {
      pendingSpeech = null
      tts?.stop()
      _state.update { it.copy(speakingMessageId = null) }
      return
    }
    val speakText = SpeechText.clean(message.text)
    // Show the stop button at once, even while the engine finishes starting.
    _state.update { it.copy(speakingMessageId = message.id) }
    if (mediaVolumeOff()) notify("Your media volume is off. Turn it up to hear SOLO.")
    val engine = tts
    when {
      engine != null && ttsStatus == Tts.READY -> speakNow(engine, message.id, speakText)
      else -> { pendingSpeech = message.id to speakText; startTts() }
    }
  }

  private fun mediaVolumeOff(): Boolean = try {
    val audio = getApplication<Application>().getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
    audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) == 0
  } catch (e: Exception) { false }

  private fun speakNow(engine: TextToSpeech, id: String, text: String) {
    useReachableVoice(engine)
    val result = engine.speak(text.take(TextToSpeech.getMaxSpeechInputLength() - 1), TextToSpeech.QUEUE_FLUSH, null, id)
    if (result == TextToSpeech.ERROR) {
      _state.update { if (it.speakingMessageId == id) it.copy(speakingMessageId = null) else it }
      notify(NO_VOICE)
    } else {
      _state.update { it.copy(speakingMessageId = id) }
    }
  }

  // ---- Hands-free voice chat ------------------------------------------------------
  // Listen, send what was heard, read the reply aloud, then listen again, until the user
  // ends it. Main thread only. Voice chat never taps Confirm: a reply with a Confirm card
  // pauses until the user acts on the card.

  private var voiceListener: VoiceListener? = null
  private var voiceSilences = 0
  /** Utterance id of the reply voice chat is reading aloud. */
  private var voiceUtterance: String? = null

  private val voiceEvents = object : VoiceListener.Events {
    override fun onPartial(text: String) {
      _state.update { if (it.voice == VoicePhase.LISTENING) it.copy(voiceHeard = text) else it }
    }

    override fun onHeard(text: String) {
      if (_state.value.voice != VoicePhase.LISTENING) return
      voiceSilences = 0
      if (VoicePolicy.isStopCommand(text)) { stopVoice(); return }
      val message = Conversation.truncate(text, Conversation.MAX_CHARS)
      _state.update { it.copy(voice = VoicePhase.THINKING, voiceHeard = message, voiceNote = null) }
      send(message)
      // send() can refuse (for example the daily limit was reached): don't sit "thinking".
      if (!_state.value.sending) pauseVoice("SOLO couldn't take that message. Tap Talk to try again.")
    }

    override fun onNothingHeard() {
      if (_state.value.voice != VoicePhase.LISTENING) return
      voiceSilences++
      if (VoicePolicy.listenAgainAfterSilence(voiceSilences)) listen()
      else pauseVoice("Paused because I didn't hear anything. Tap Talk when you're ready.")
    }

    override fun onVoiceError(message: String) { pauseVoice(message) }
  }

  /** Starts hands-free voice chat. The microphone permission is already granted. */
  fun startVoice() {
    val s = _state.value
    if (!s.canChat || s.sending) return
    tts?.stop()
    pendingSpeech = null
    voiceSilences = 0
    _state.update { it.copy(speakingMessageId = null, voice = VoicePhase.LISTENING, voiceHeard = "", voiceNote = null) }
    listen()
  }

  /** Talk again after a pause, or skip the rest of a reply being read aloud. */
  fun resumeVoice() {
    if (_state.value.voice == VoicePhase.OFF || _state.value.sending) return
    voiceUtterance = null
    tts?.stop()
    voiceSilences = 0
    _state.update { it.copy(speakingMessageId = null, voice = VoicePhase.LISTENING, voiceHeard = "", voiceNote = null) }
    listen()
  }

  fun stopVoice() {
    if (_state.value.voice == VoicePhase.OFF) return
    voiceListener?.cancel()
    if (voiceUtterance != null) { voiceUtterance = null; tts?.stop() }
    _state.update { it.copy(voice = VoicePhase.OFF, voiceHeard = "", voiceNote = null, speakingMessageId = null) }
  }

  private fun listen() {
    val listener = voiceListener ?: VoiceListener(getApplication(), voiceEvents).also { voiceListener = it }
    _state.update { it.copy(voice = VoicePhase.LISTENING, voiceHeard = "") }
    listener.start()
  }

  private fun pauseVoice(note: String) {
    if (_state.value.voice == VoicePhase.OFF) return
    voiceListener?.cancel()
    voiceUtterance = null
    _state.update { it.copy(voice = VoicePhase.PAUSED, voiceNote = note, voiceHeard = "") }
  }

  private fun afterVoiceReply(reply: ChatMessage) {
    if (_state.value.voice != VoicePhase.THINKING) return
    val spoken = SpeechText.clean(reply.text)
    when (VoicePolicy.afterReply(reply.actions.isNotEmpty(), spoken)) {
      VoicePolicy.AfterReply.PAUSE_FOR_CONFIRM ->
        pauseVoice("Nothing changes until you tap Confirm on the card. Then tap Talk to keep going.")
      VoicePolicy.AfterReply.LISTEN -> listen()
      VoicePolicy.AfterReply.SPEAK -> {
        val engine = tts
        if (engine == null || ttsStatus != Tts.READY) {
          pauseVoice(NO_VOICE)
          return
        }
        voiceUtterance = reply.id
        _state.update { it.copy(voice = VoicePhase.SPEAKING) }
        if (mediaVolumeOff()) notify("Your media volume is off. Turn it up to hear SOLO.")
        speakNow(engine, reply.id, spoken)
        if (_state.value.speakingMessageId != reply.id) pauseVoice(NO_VOICE)
      }
    }
  }

  private fun onVoiceSpoken(id: String) {
    if (id != voiceUtterance || _state.value.voice != VoicePhase.SPEAKING) return
    voiceUtterance = null
    listen()
  }

  // ---- SOLO AI Pro (Google Play) ------------------------------------------------------
  // Google Play takes the payment; the SOLO server checks each purchase with Google, records
  // it against the account and acknowledges it. The app never grants Pro by itself, never
  // acknowledges or consumes, and keeps an unchecked purchase until the server has seen it.

  private var billing: BillingGateway? = null
  /** One purchase check at a time. */
  private val billingSync = Mutex()
  private var lastSyncMs = 0L
  /** Purchases the server refused in this session: not sent again until the next launch. */
  private val rejectedTokens: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf())
  /** Google Play's purchase sheet is open. */
  @Volatile private var purchaseFlowOpen = false

  /** No rating request while the Pro sheet or Google Play's purchase sheet is open. */
  val reviewBlocked: Boolean get() = _state.value.proSheet || _state.value.billingBusy || purchaseFlowOpen

  private fun gateway(): BillingGateway = billing ?: (SoloConfig.billingOverride ?: PlayBilling(getApplication()))
    .also { g ->
      billing = g
      g.setListener { event -> viewModelScope.launch(Dispatchers.Main) { onPurchaseEvent(event) } }
    }

  private fun clearPro() {
    rejectedTokens.clear()
    _state.update { it.copy(pro = null, paymentPending = false, billingNote = null, billingBusy = false) }
  }

  /** Reads Pro status from the server. IO thread only. A failure keeps what is shown. */
  private fun loadPro(): ProInfo? {
    val token = currentAccessToken() ?: return _state.value.pro
    val b = account.billingStatus(token)
    if (!b.ok) return _state.value.pro
    val info = ProInfo(b.pro, b.source, b.plan, b.expiresAtMs, b.autoRenew, b.accountId)
    _state.update { it.copy(pro = info, paymentPending = if (info.pro) false else it.paymentPending) }
    return info
  }

  /** Re-reads the daily allowance after Pro starts. IO thread only. */
  private fun refreshUsage() {
    val token = currentAccessToken() ?: return
    val st = account.status(token)
    if (st.httpStatus != 200 || !st.authenticated) return
    _state.update { it.copy(tier = st.tier ?: it.tier, remainingDaily = st.remainingDaily ?: it.remainingDaily,
      dailyLimit = st.dailyLimit ?: it.dailyLimit) }
  }

  /** Opens the Pro sheet and asks Google Play for the plans. */
  fun openPro() {
    stopVoice()
    _state.update { it.copy(proSheet = true, billingNote = null) }
    loadPlans()
    if (session.hasSession()) viewModelScope.launch(Dispatchers.IO) { loadPro() }
  }

  fun closePro() {
    _state.update { it.copy(proSheet = false, billingNote = null) }
  }

  private fun loadPlans() {
    if (_state.value.store == StoreState.LOADING) return
    _state.update { it.copy(store = StoreState.LOADING) }
    viewModelScope.launch {
      val offers = try { gateway().loadPlans() } catch (e: RuntimeException) { null }
      val choices = ProPlans.choices(offers.orEmpty())
      _state.update { it.copy(plans = choices, store = if (choices.isEmpty()) StoreState.UNAVAILABLE else StoreState.READY) }
    }
  }

  /** The user tapped Start free trial or Subscribe. */
  fun buy(activity: android.app.Activity, choice: PlanChoice) {
    val s = _state.value
    if (s.billingBusy || purchaseFlowOpen) return
    if (!session.hasSession()) { note("Sign in first, so SOLO AI Pro is linked to your account."); return }
    if (s.paymentPending) { note(BillingMessages.PENDING); return }
    _state.update { it.copy(billingBusy = true, billingNote = null) }
    viewModelScope.launch {
      // Pro must be known to be off for this account first, so nobody pays twice.
      val info = withContext(Dispatchers.IO) { loadPro() }
      when {
        info == null -> { done("Couldn't check your SOLO AI Pro status. Check your connection and try again."); return@launch }
        info.pro -> { done(null); return@launch }
      }
      purchaseFlowOpen = true
      val event = try { gateway().launch(activity, choice.offer, info.accountId) }
        catch (e: RuntimeException) { PurchaseEvent.Failed(BillingMessages.UNAVAILABLE) }
      // Null: Google Play's sheet is open, and its result arrives through the listener.
      if (event != null) onPurchaseEvent(event)
    }
  }

  private fun note(text: String?) { _state.update { it.copy(billingNote = text) } }

  private fun done(text: String?) {
    purchaseFlowOpen = false
    _state.update { it.copy(billingBusy = false, billingNote = text) }
  }

  /** A result from Google Play's purchase sheet. Main thread. */
  private fun onPurchaseEvent(event: PurchaseEvent) {
    when (event) {
      is PurchaseEvent.Updated -> {
        purchaseFlowOpen = false
        val mine = event.purchases.filter { it.isPro }
        if (BillingPolicy.hasPending(mine)) {
          _state.update { it.copy(paymentPending = true) }
          done(BillingMessages.PENDING)
        }
        if (mine.any { BillingPolicy.needsVerify(it, userRestore = true) }) verify(mine, userRestore = true, announce = true)
        else if (!BillingPolicy.hasPending(mine)) done(null)
      }
      PurchaseEvent.Cancelled -> done(null)
      // Google Play already has a subscription for this Google account: link it.
      PurchaseEvent.AlreadyOwned -> { purchaseFlowOpen = false; restorePurchases() }
      is PurchaseEvent.Failed -> done(event.message)
    }
  }

  /** Restore purchases: sends every paid SOLO AI Pro purchase on this Google account to the server. */
  fun restorePurchases() {
    if (purchaseFlowOpen) return
    if (!session.hasSession()) { note("Sign in first, so SOLO AI Pro is linked to your account."); return }
    _state.update { it.copy(billingBusy = true, billingNote = null) }
    viewModelScope.launch {
      val purchases = try { gateway().purchases() } catch (e: RuntimeException) { null }
      if (purchases == null) { done("Couldn't reach Google Play. Please try again."); return@launch }
      val mine = purchases.filter { it.isPro }
      _state.update { it.copy(paymentPending = BillingPolicy.hasPending(mine)) }
      when {
        mine.any { BillingPolicy.needsVerify(it, userRestore = true) } -> verify(mine, userRestore = true, announce = true)
        BillingPolicy.hasPending(mine) -> done(BillingMessages.PENDING)
        else -> done("No SOLO AI Pro subscription was found on this Google account.")
      }
    }
  }

  /** The app came to the front: pick up purchases the server hasn't seen yet. */
  fun onAppResumed() {
    syncPurchases(force = false)
  }

  /**
   * Checks Google Play for SOLO AI Pro purchases the server hasn't acknowledged (for example
   * the app closed, or the phone went offline, before the check finished) and sends them.
   * Quietly does nothing when Play or the server can't be reached: it tries again later.
   */
  private fun syncPurchases(force: Boolean) {
    if (!session.hasSession() || purchaseFlowOpen || _state.value.billingBusy) return
    val now = System.currentTimeMillis()
    if (!force && now - lastSyncMs < SYNC_INTERVAL_MS) return
    lastSyncMs = now
    viewModelScope.launch {
      val purchases = try { gateway().purchases() } catch (e: RuntimeException) { null } ?: return@launch
      val mine = purchases.filter { it.isPro }
      val pending = BillingPolicy.hasPending(mine)
      _state.update { it.copy(paymentPending = pending) }
      if (mine.any { BillingPolicy.needsVerify(it, userRestore = false) && it.token !in rejectedTokens }) {
        verify(mine, userRestore = false, announce = false)
      }
    }
  }

  /** Sends purchases to the server to check. [announce]: the user is waiting, so say how it went. */
  private fun verify(purchases: List<OwnedPurchase>, userRestore: Boolean, announce: Boolean) {
    if (announce) _state.update { it.copy(billingBusy = true, billingNote = null) }
    viewModelScope.launch(Dispatchers.IO) {
      billingSync.withLock {
        val wasPro = _state.value.pro?.pro == true
        var outcome: VerifyOutcome? = null
        var message: String? = null
        for (p in purchases) {
          if (!BillingPolicy.needsVerify(p, userRestore) || p.token in rejectedTokens) continue
          val token = currentAccessToken()
          if (token == null) { outcome = VerifyOutcome.RETRY_LATER; break }
          val r = account.playVerify(token, ProProduct.ID, p.token)
          val o = BillingPolicy.outcome(r.httpStatus, r.ok, r.pro, r.code)
          if (o == VerifyOutcome.REJECTED) { rejectedTokens.add(p.token); message = r.error }
          val best = outcome
          if (best == null || o.ordinal < best.ordinal) outcome = o
          if (o == VerifyOutcome.GRANTED) break
        }
        val result = outcome
        if (result == VerifyOutcome.GRANTED) {
          loadPro()
          loadConnections()
          refreshUsage()
          _state.update { it.copy(paymentPending = false) }
        }
        val text = when (result) {
          VerifyOutcome.GRANTED -> BillingMessages.WELCOME
          null -> null
          VerifyOutcome.NOT_ACTIVE -> if (_state.value.paymentPending) BillingMessages.PENDING
            else "Google Play hasn't confirmed this subscription yet. Please try Restore purchases again soon."
          VerifyOutcome.RETRY_LATER -> "Couldn't finish setting up SOLO AI Pro just now. Your purchase is safe, " +
            "and SOLO will try again next time you open the app."
          VerifyOutcome.REJECTED -> message ?: "This purchase couldn't be linked to your SOLO AI account."
        }
        withContext(Dispatchers.Main) {
          if (announce) done(text) else if (_state.value.proSheet && text != null && result != VerifyOutcome.RETRY_LATER) note(text)
          if (result == VerifyOutcome.GRANTED && (announce || !wasPro)) notify(BillingMessages.WELCOME)
        }
      }
    }
  }

  // ---- Rating request ----------------------------------------------------------------
  // A reply finished or a confirmed change went through. Counts towards asking for a
  // Google Play rating (ReviewPolicy), but never mid voice chat, while SOLO is writing,
  // or while a Confirm card is still waiting for the user. Main thread only.
  private fun goodMoment() {
    val now = System.currentTimeMillis()
    val record = ReviewPolicy.afterGoodMoment(reviewStore.load(), now)
    val s = _state.value
    val waiting = s.messages.lastOrNull()?.actions.orEmpty()
      .any { it.state == ActionState.PENDING || it.state == ActionState.RUNNING }
    val busy = s.voice != VoicePhase.OFF || s.sending || waiting || reviewBlocked
    if (ReviewPolicy.shouldAsk(record, now, reportedThisSession, busy)) {
      reviewStore.save(record.copy(lastAskedMs = now))
      _reviewRequests.trySend(Unit)
    } else {
      reviewStore.save(record)
    }
  }

  private fun notify(text: String) {
    _notices.trySend(text)
  }

  // ---- Opening the app from outside: share, widget, shortcuts, reminders --------------

  /** Acts on how the app was opened. Shared text only fills the message box: nothing is sent. */
  fun handleLaunch(request: LaunchRequest?) {
    when (request) {
      null -> {}
      is LaunchRequest.SharedText -> { newChat(); _state.update { it.copy(prefill = request.text) } }
      LaunchRequest.NewChat -> newChat()
      LaunchRequest.Voice -> { newChat(); _state.update { it.copy(voiceRequested = true) } }
      is LaunchRequest.OpenThread -> {
        val id = request.threadId
        // Threads load from storage in the background; wait for them before opening one.
        viewModelScope.launch {
          var tries = 0
          while (id != null && threads.none { it.id == id } && tries++ < 20) delay(50)
          if (id != null && threads.any { it.id == id }) openThread(id)
        }
      }
    }
  }

  /** Puts [text] in the message box (a tool template or an example prompt). */
  fun prefill(text: String) { _state.update { it.copy(prefill = text) } }

  fun consumePrefill() { _state.update { it.copy(prefill = null) } }

  fun consumeVoiceRequest() { _state.update { it.copy(voiceRequested = false) } }

  // ---- First-run introduction --------------------------------------------------------

  fun finishOnboarding() {
    onboardingStore.markDone()
    _state.update { it.copy(onboarding = false) }
  }

  fun showIntroAgain() { _state.update { it.copy(onboarding = true) } }

  // ---- Referral card -------------------------------------------------------------------

  /** A reply went through: maybe show "Know another sole trader?" (ReferralPolicy). */
  private fun referralMoment() {
    val now = System.currentTimeMillis()
    val record = ReferralPolicy.afterChat(referralStore.load())
    val s = _state.value
    val waiting = s.messages.lastOrNull()?.actions.orEmpty().isNotEmpty()
    val busy = s.voice != VoicePhase.OFF || s.sending || waiting || reviewBlocked
    if (ReferralPolicy.shouldShow(record, now, busy)) {
      referralStore.save(record.copy(lastShownMs = now))
      _state.update { it.copy(referral = true) }
    } else referralStore.save(record)
  }

  fun dismissReferral() { _state.update { it.copy(referral = false) } }

  // ---- Export ----------------------------------------------------------------------------

  /** The current conversation's title, for exports. */
  fun exportTitle(): String {
    val s = _state.value
    return s.threads.firstOrNull { it.id == s.currentThreadId }?.title
      ?: s.messages.firstOrNull { it.role == Role.USER }?.text?.lineSequence()?.firstOrNull()?.take(48)?.trim()
      ?: "New conversation"
  }

  /** The current conversation as plain text, or null when there is nothing to export. */
  fun exportText(now: java.util.Date = java.util.Date()): String? {
    val messages = _state.value.messages.filterNot { it.role == Role.USER && it.status == MessageStatus.FAILED }
    if (messages.isEmpty()) return null
    return ChatExport.text(exportTitle(), messages, now)
  }

  // ---- Reminders -----------------------------------------------------------------------

  /** Schedules "Remind me" for [message] at [at]. The caller has checked notifications are allowed. */
  fun setReminder(message: ChatMessage, at: java.time.Instant) {
    val now = java.time.Instant.now()
    ReminderPolicy.problem(at, now)?.let { notify(it); return }
    val id = try {
      Reminders.schedule(getApplication(), at, message.text, _state.value.currentThreadId, now)
    } catch (e: Exception) { null }
    if (id == null) { notify("Couldn't set that reminder. Please try again."); return }
    notify(ReminderPolicy.confirmation(at.atZone(ReminderPolicy.zone())))
  }

  fun cancelReminders() {
    try { Reminders.cancelAll(getApplication()) } catch (e: Exception) {}
    notify("All reminders cancelled")
  }

  // ---- Job photos (SOLO AI Pro, FeatureFlags.attachments) ------------------------------------

  fun setAttachment(a: Attachment) {
    if (!FeatureFlags.attachments) return
    if (!_state.value.isPro) { notify("Sending photos is part of SOLO AI Pro."); return }
    val problem = AttachmentPolicy.problem(a.mimeType, a.sizeBytes)
    if (problem != null) { notify(problem); return }
    _state.update { it.copy(attachment = a) }
  }

  fun clearAttachment() { _state.update { it.copy(attachment = null) } }

  // ---- Job notes by voice (Tools) ------------------------------------------------------
  // Dictation uses the same on-phone speech service as voice chat. Only the words are kept,
  // in the notes box; nothing is sent until the user taps "Summarise as job notes".

  private var dictationListener: VoiceListener? = null
  private val _dictated = Channel<String>(Channel.BUFFERED)
  /** Words heard by dictation, to add to the notes box. */
  val dictated = _dictated.receiveAsFlow()

  private val dictationEvents = object : VoiceListener.Events {
    override fun onPartial(text: String) { _state.update { if (it.dictating) it.copy(dictationHeard = text) else it } }
    override fun onHeard(text: String) {
      _dictated.trySend(text)
      _state.update { it.copy(dictating = false, dictationHeard = "") }
    }
    override fun onNothingHeard() {
      _state.update { it.copy(dictating = false, dictationHeard = "") }
      notify("I didn't catch that. Tap Dictate and try again.")
    }
    override fun onVoiceError(message: String) {
      _state.update { it.copy(dictating = false, dictationHeard = "") }
      notify(message)
    }
  }

  /** Listens for one turn of job notes. The microphone permission is already granted. */
  fun startDictation() {
    if (_state.value.dictating) return
    stopVoice()
    tts?.stop()
    val listener = dictationListener ?: VoiceListener(getApplication(), dictationEvents).also { dictationListener = it }
    _state.update { it.copy(dictating = true, dictationHeard = "", speakingMessageId = null) }
    listener.start()
  }

  fun stopDictation() {
    dictationListener?.cancel()
    _state.update { it.copy(dictating = false, dictationHeard = "") }
  }

  /** Sends a tool template's prompt through the normal chat (e.g. "Summarise as job notes"). */
  fun sendTemplate(template: ToolTemplate, values: Map<String, String>) {
    stopDictation()
    send(template.prompt(values))
  }

  override fun onCleared() {
    generation++
    if (_state.value.sending) Thread { api.cancel() }.start()
    voiceListener?.release()
    voiceListener = null
    dictationListener?.release()
    dictationListener = null
    tts?.shutdown()
    billing?.end()
    billing = null
    super.onCleared()
  }
}

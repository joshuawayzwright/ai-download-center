package au.com.thesoloserviceprovider.solo.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import android.os.Build
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.foundation.layout.FlowRow
import androidx.activity.result.PickVisualMediaRequest
import au.com.thesoloserviceprovider.solo.Attachment
import au.com.thesoloserviceprovider.solo.AttachmentPolicy
import au.com.thesoloserviceprovider.solo.ChatExport
import au.com.thesoloserviceprovider.solo.ExamplePrompts
import au.com.thesoloserviceprovider.solo.FeatureFlags
import au.com.thesoloserviceprovider.solo.ReminderPolicy
import au.com.thesoloserviceprovider.solo.Reminders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import au.com.thesoloserviceprovider.solo.ThreadOrder
import au.com.thesoloserviceprovider.solo.ThreadSummary
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import au.com.thesoloserviceprovider.solo.ChatMessage
import au.com.thesoloserviceprovider.solo.ChatViewModel
import au.com.thesoloserviceprovider.solo.Conversation
import au.com.thesoloserviceprovider.solo.MarkdownText
import au.com.thesoloserviceprovider.solo.ProText
import androidx.activity.compose.LocalActivity
import au.com.thesoloserviceprovider.solo.Role
import au.com.thesoloserviceprovider.solo.ServiceState
import au.com.thesoloserviceprovider.solo.UiState
import au.com.thesoloserviceprovider.solo.VoicePhase
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

const val SITE = "https://thesoloserviceprovider.com.au"
const val INTEREST = "mailto:hello@thesoloserviceprovider.com.au?subject=SOLO%20AI%20early%20access"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoloApp(vm: ChatViewModel) {
  val state by vm.state.collectAsState()
  val context = LocalContext.current
  val drawer = rememberDrawerState(DrawerValue.Closed)
  val scope = rememberCoroutineScope()
  val snackbar = remember { SnackbarHostState() }
  var showSettings by rememberSaveable { mutableStateOf(false) }
  var showSignIn by rememberSaveable { mutableStateOf(false) }
  var accountMode by rememberSaveable { mutableStateOf(AccountMode.SIGN_IN) }
  fun openAccount(mode: AccountMode) { accountMode = mode; showSignIn = true }
  var reportTarget by remember { mutableStateOf<ChatMessage?>(null) }
  val activity = LocalActivity.current
  // The Terms or Privacy notice opened from the Pro sheet; the sheet comes back after.
  var proPage by remember { mutableStateOf<InAppLink?>(null) }
  var showTools by rememberSaveable { mutableStateOf(false) }
  // "Remind me": the reply it's for, then (while asking for notifications) the chosen time.
  var remindTarget by remember { mutableStateOf<ChatMessage?>(null) }
  var pendingReminder by remember { mutableStateOf<Pair<ChatMessage, Instant>?>(null) }
  val notificationsOff = "Reminders need notifications. Allow them in Settings › Apps › SOLO AI › Notifications."
  val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    val (message, at) = pendingReminder ?: return@rememberLauncherForActivityResult
    pendingReminder = null
    if (granted && Reminders.canNotify(context)) vm.setReminder(message, at)
    else scope.launch { snackbar.showSnackbar(notificationsOff) }
  }
  fun remind(message: ChatMessage, at: Instant) {
    when {
      Reminders.canNotify(context) -> vm.setReminder(message, at)
      ReminderPolicy.needsPermission(Build.VERSION.SDK_INT) &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED -> {
        pendingReminder = message to at
        notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
      else -> scope.launch { snackbar.showSnackbar(notificationsOff) }
    }
  }
  // Export: the text waiting for "Save as PDF" while the user picks where to save it.
  var pendingPdf by remember { mutableStateOf<String?>(null) }
  val savePdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
    val text = pendingPdf
    pendingPdf = null
    if (uri == null || text == null) return@rememberLauncherForActivityResult
    scope.launch {
      val ok = withContext(Dispatchers.IO) {
        try { context.contentResolver.openOutputStream(uri)?.use { ChatExport.writePdf(text, it) } != null } catch (e: Exception) { false }
      }
      snackbar.showSnackbar(if (ok) "Saved as PDF" else "Couldn't save the PDF. Please try again.")
    }
  }
  fun export(kind: ExportKind) {
    val text = vm.exportText() ?: return
    val title = vm.exportTitle()
    when (kind) {
      ExportKind.TEXT -> shareChatText(context, title, text)
      ExportKind.EMAIL -> if (!emailChat(context, title, text)) scope.launch { snackbar.showSnackbar("No email app found. Try Share instead.") }
      ExportKind.PDF_SAVE -> { pendingPdf = text; savePdf.launch(ChatExport.fileName(title, Date(), "pdf")) }
      ExportKind.PDF_SHARE -> scope.launch {
        val uri = withContext(Dispatchers.IO) { try { pdfForSharing(context, title, text) } catch (e: Exception) { null } }
        if (uri != null) sharePdf(context, uri) else snackbar.showSnackbar("Couldn't make the PDF. Please try again.")
      }
    }
  }

  // The drawer has its own snackbar (for Undo), so it isn't hidden behind the drawer's scrim.
  val drawerSnackbar = remember { SnackbarHostState() }
  // A conversation waiting for "Delete this conversation?" (Settings › Chats › Ask before deleting).
  var pendingDelete by remember { mutableStateOf<ThreadSummary?>(null) }
  fun deleteNow(id: String) {
    vm.deleteThread(id)
    if (!state.confirmDelete) scope.launch {
      drawerSnackbar.currentSnackbarData?.dismiss()
      val result = drawerSnackbar.showSnackbar("Conversation deleted", actionLabel = "Undo", duration = SnackbarDuration.Short)
      if (result == SnackbarResult.ActionPerformed) vm.undoDelete()
    }
  }

  LaunchedEffect(Unit) { vm.notices.collect { snackbar.showSnackbar(it) } }

  // First run: a short introduction, shown once (Skip at any time).
  if (state.onboarding) { OnboardingScreen(onDone = vm::finishOnboarding); return }

  proPage?.let { link -> InAppPage(link, onBack = { proPage = null }); return }

  // Settings and Tools slide in from the side and back out again, instead of cutting.
  val page = when { showSettings -> Page.SETTINGS; showTools -> Page.TOOLS; else -> Page.CHAT }
  AnimatedContent(page, label = "page", transitionSpec = {
    val forward = targetState != Page.CHAT
    (slideInHorizontally(Motion.page()) { w -> if (forward) w / 4 else -w / 8 } + fadeIn(Motion.page())) togetherWith
      (slideOutHorizontally(Motion.page()) { w -> if (forward) -w / 8 else w / 4 } + fadeOut(Motion.fade()))
  }) { shown ->
  if (shown == Page.SETTINGS) {
    BackHandler { showSettings = false }
    SettingsScreen(
      state = state,
      onBack = { showSettings = false },
      onSignIn = { showSettings = false; openAccount(AccountMode.SIGN_IN) },
      onCreateAccount = { showSettings = false; openAccount(AccountMode.CREATE) },
      onSignOut = vm::signOut,
      onClearHistory = vm::clearAllHistory,
      onDeleteAccount = vm::deleteAccount,
      onConnect = vm::connect,
      onDisconnect = vm::disconnect,
      onPickFiles = vm::pickDriveFiles,
      onSelectVoice = vm::selectVoice,
      onPreviewVoice = vm::previewVoice,
      onOpenPro = vm::openPro,
      onTheme = vm::setTheme,
      onConfirmDelete = vm::setConfirmDelete,
      onVoiceStyle = vm::setVoiceStyle,
      onSpeechSpeed = vm::setSpeechSpeed,
      onCancelReminders = vm::cancelReminders,
      onShowIntro = { showSettings = false; vm.showIntroAgain() },
      snackbar = snackbar,
    )
  } else if (shown == Page.TOOLS) {
    BackHandler { vm.stopDictation(); showTools = false }
    ToolsScreen(
      state = state,
      dictated = vm.dictated,
      onBack = { vm.stopDictation(); showTools = false },
      onUseInChat = { prompt -> vm.prefill(prompt); showTools = false },
      onSendTemplate = { template, values -> vm.sendTemplate(template, values); showTools = false },
      onDictate = vm::startDictation,
      onStopDictation = vm::stopDictation,
      onCopied = { copy(context, it); if (Build.VERSION.SDK_INT < 33) scope.launch { snackbar.showSnackbar("Copied") } },
      snackbar = snackbar,
    )
  } else {
    // Back on the chat screen asks once before closing the app (tester feedback): a second
    // press within a few seconds closes it.
    var exitArmed by remember { mutableStateOf(false) }
    BackHandler(enabled = !exitArmed && drawer.isClosed) {
      exitArmed = true
      scope.launch { snackbar.showSnackbar("Press back again to close SOLO AI") }
      scope.launch { delay(2500); exitArmed = false }
    }
    ModalNavigationDrawer(
      drawerState = drawer,
      drawerContent = {
        ConversationDrawer(
          state = state,
          onNew = { vm.newChat(); scope.launch { drawer.close() } },
          onOpen = { vm.openThread(it); scope.launch { drawer.close() } },
          onDelete = { t -> if (state.confirmDelete) pendingDelete = t else deleteNow(t.id) },
          onTogglePin = vm::togglePin,
          onSettings = { showSettings = true; scope.launch { drawer.close() } },
          onTools = { showTools = true; scope.launch { drawer.close() } },
          snackbar = drawerSnackbar,
        )
      },
    ) {
      ChatScaffold(
        state = state,
        snackbar = snackbar,
        onMenu = { scope.launch { drawer.open() } },
        onNewChat = vm::newChat,
        onSend = vm::send,
        onStop = vm::stopGenerating,
        onRetry = vm::retry,
        onRegenerate = vm::regenerate,
        onSpeak = vm::toggleSpeak,
        onVoiceStart = vm::startVoice,
        onVoiceResume = vm::resumeVoice,
        onVoiceStop = vm::stopVoice,
        onReport = { reportTarget = it },
        onSignIn = { openAccount(AccountMode.SIGN_IN) },
        onCreateAccount = { openAccount(AccountMode.CREATE) },
        onRecheck = vm::checkService,
        onCopied = { copy(context, it); if (Build.VERSION.SDK_INT < 33) scope.launch { snackbar.showSnackbar("Copied") } },
        onConfirmAction = vm::confirmAction,
        onCancelAction = vm::cancelAction,
        onUpgrade = vm::openPro,
        onTools = { showTools = true },
        onExport = ::export,
        onRemind = { remindTarget = it },
        onPrefillConsumed = vm::consumePrefill,
        onVoiceRequestConsumed = vm::consumeVoiceRequest,
        onReferralShare = { shareReferral(context); vm.dismissReferral() },
        onReferralDismiss = vm::dismissReferral,
        onAttach = vm::setAttachment,
        onRemoveAttachment = vm::clearAttachment,
      )
    }
  }
  }
  remindTarget?.let { target ->
    ReminderDialog(onDismiss = { remindTarget = null }, onPick = { at -> remindTarget = null; remind(target, at) })
  }

  if (showSignIn) SignInSheet(
    signupEnabled = state.signupEnabled,
    recoveryEnabled = state.recoveryEnabled,
    startMode = accountMode,
    onDismiss = { showSignIn = false; vm.clearPendingCredentials() },
    onSignIn = vm::signIn,
    onSignUp = vm::signUp,
    onVerify = vm::verifyEmail,
    onResendCode = vm::resendCode,
    onRequestReset = vm::requestReset,
    onResetPassword = vm::resetPassword,
  )
  if (state.proSheet) ProSheet(
    state = state,
    onDismiss = vm::closePro,
    onBuy = { choice -> activity?.let { vm.buy(it, choice) } },
    onRestore = vm::restorePurchases,
    onManage = { openLink(context, au.com.thesoloserviceprovider.solo.ProProduct.MANAGE_URL) },
    onSignIn = { vm.closePro(); openAccount(AccountMode.SIGN_IN) },
    onOpenPage = { proPage = it },
  )
  pendingDelete?.let { t ->
    AlertDialog(
      onDismissRequest = { pendingDelete = null },
      title = { Text("Delete this conversation?") },
      text = { Text("\u201c${t.title}\u201d will be removed from this phone. This can't be undone.") },
      confirmButton = {
        TextButton(modifier = Modifier.testTag("confirm-delete-thread"), onClick = { pendingDelete = null; deleteNow(t.id) }) {
          Text("Delete", color = Solo.Error)
        }
      },
      dismissButton = {
        TextButton(modifier = Modifier.testTag("cancel-delete-thread"), onClick = { pendingDelete = null }) { Text("Cancel") }
      },
      containerColor = Solo.Surface,
    )
  }
  reportTarget?.let { target ->
    ReportSheet(onDismiss = { reportTarget = null }, onSend = { reason, note -> vm.report(target, reason, note); reportTarget = null })
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatScaffold(
  state: UiState,
  snackbar: SnackbarHostState,
  onMenu: () -> Unit,
  onNewChat: () -> Unit,
  onSend: (String) -> Unit,
  onStop: () -> Unit,
  onRetry: (ChatMessage) -> Unit,
  onRegenerate: () -> Unit,
  onSpeak: (ChatMessage) -> Unit,
  onVoiceStart: () -> Unit = {},
  onVoiceResume: () -> Unit = {},
  onVoiceStop: () -> Unit = {},
  onReport: (ChatMessage) -> Unit,
  onSignIn: () -> Unit,
  onCreateAccount: () -> Unit,
  onRecheck: () -> Unit,
  onCopied: (String) -> Unit,
  onConfirmAction: (String, String) -> Unit = { _, _ -> },
  onCancelAction: (String, String) -> Unit = { _, _ -> },
  onUpgrade: () -> Unit = {},
  onTools: () -> Unit = {},
  onExport: (ExportKind) -> Unit = {},
  onRemind: (ChatMessage) -> Unit = {},
  onPrefillConsumed: () -> Unit = {},
  onVoiceRequestConsumed: () -> Unit = {},
  onReferralShare: () -> Unit = {},
  onReferralDismiss: () -> Unit = {},
  onAttach: (Attachment) -> Unit = {},
  onRemoveAttachment: () -> Unit = {},
) {
  val context = LocalContext.current
  val haptics = LocalHapticFeedback.current
  var draft by rememberSaveable { mutableStateOf("") }
  // Shared text, a tool template or an example prompt goes into the message box (never sent).
  LaunchedEffect(state.prefill) { state.prefill?.let { draft = it; onPrefillConsumed() } }
  val listState = rememberLazyListState()
  val scope = rememberCoroutineScope()
  // Hands-free voice chat listens inside the app, so it needs the microphone permission.
  val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    if (granted) onVoiceStart()
    else scope.launch {
      snackbar.showSnackbar("Voice chat needs the microphone. Allow it in Settings › Apps › SOLO AI › Permissions.")
    }
  }
  fun startVoiceChat() {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
      onVoiceStart()
    } else {
      micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }
  }
  // The widget's or shortcut's Voice button: start voice chat once SOLO is ready.
  LaunchedEffect(state.voiceRequested, state.canChat) {
    if (state.voiceRequested && state.canChat) { onVoiceRequestConsumed(); if (state.voiceAvailable) startVoiceChat() }
  }
  // Leaving the app ends voice chat, so it never listens in the background.
  LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onVoiceStop() }
  val itemCount = state.messages.size + if (state.sending) 1 else 0
  // A new message (or a conversation opened) goes to the end; while SOLO writes, the list
  // glides along with the new lines unless the user has scrolled up to read.
  val readingRoom = with(LocalDensity.current) { 240.dp.roundToPx() }
  var seenCount by remember { mutableIntStateOf(0) }
  LaunchedEffect(itemCount) {
    val grew = itemCount > seenCount
    seenCount = itemCount
    if (itemCount > 0) listState.followEnd(itemCount - 1, force = grew, readingRoom = readingRoom)
  }
  LaunchedEffect(state.streamingText.length / 40) {
    if (state.sending && itemCount > 0) listState.followEnd(itemCount - 1, force = false, readingRoom = readingRoom)
  }
  val nearEnd by remember { derivedStateOf { listState.distanceToEnd() < readingRoom / 2 } }

  Scaffold(
    containerColor = Solo.Night,
    contentWindowInsets = SoloInsets.bars,
    snackbarHost = { SnackbarHost(snackbar) },
    topBar = {
      CenterAlignedTopAppBar(
        windowInsets = SoloInsets.top,
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = Solo.Night),
        navigationIcon = {
          IconButton(onClick = onMenu) { Icon(Icons.Outlined.Menu, contentDescription = "Conversations and settings", tint = Solo.Text) }
        },
        title = {
          Row(verticalAlignment = Alignment.CenterVertically) {
            SoloAvatar(28.dp, thinking = state.sending)
            Spacer(Modifier.width(10.dp))
            Column {
              Text("SOLO AI", style = MaterialTheme.typography.titleLarge, color = Solo.Gold, modifier = Modifier.semantics { heading() })
              Text(subtitle(state), style = MaterialTheme.typography.labelSmall, color = Solo.TextMuted)
            }
          }
        },
        actions = {
          IconButton(onClick = onTools, modifier = Modifier.testTag("tools-button")) {
            Icon(Icons.Outlined.Handyman, contentDescription = "Tools", tint = Solo.Text)
          }
          IconButton(onClick = onNewChat, enabled = state.messages.isNotEmpty() || state.sending) {
            Icon(Icons.Outlined.EditNote, contentDescription = "New conversation", tint = Solo.Text)
          }
          if (state.messages.isNotEmpty() && !state.sending) ExportMenu(onExport)
        },
      )
    },
    bottomBar = {
      if (state.voice != VoicePhase.OFF) {
        VoiceBar(state, onTalk = onVoiceResume, onEnd = onVoiceStop)
      } else Composer(
        state = state,
        draft = draft,
        onDraft = { draft = it },
        onSend = {
          haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onSend(draft); draft = ""
        },
        onStop = onStop,
        onMic = ::startVoiceChat,
        onAttach = onAttach,
        onRemoveAttachment = onRemoveAttachment,
      )
    },
  ) { padding ->
    Box(Modifier.fillMaxSize().padding(padding)) {
      Crossfade(state.messages.isEmpty() && !state.sending, animationSpec = Motion.fade(), label = "welcome") { welcome ->
      if (welcome) {
        Welcome(state, onSuggestion = { onSend(it) }, onExample = { draft = it }, onSignIn = onSignIn,
          onCreateAccount = onCreateAccount, onRecheck = onRecheck)
      } else {
        LazyColumn(
          state = listState,
          modifier = Modifier.fillMaxSize().testTag("messages"),
          contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
          verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
          items(state.messages, key = { it.id }) { m ->
            // Your messages fade in; SOLO's reply takes the place of the live text, so it appears at once.
            Box(Modifier.animateItem(fadeInSpec = if (m.role == Role.USER) Motion.fade() else null,
              placementSpec = Motion.settle(), fadeOutSpec = null)) {
            if (m.role == Role.USER) {
              UserMessage(m, onRetry = { onRetry(m) }, onCopy = { onCopied(m.text) },
                onUpgrade = if (!state.isPro && ProText.needsPro(m.errorCode)) onUpgrade else null)
            } else {
              SoloMessage(
                message = m,
                isLast = m.id == state.lastSoloMessageId && m.id == state.messages.last().id && !state.sending,
                speaking = state.speakingMessageId == m.id,
                canReport = m.requestId != null && state.signedIn,
                onCopy = { onCopied(MarkdownText.plain(m.text)) },
                onCopyCode = onCopied,
                onSpeak = { onSpeak(m) },
                onShare = { share(context, shareText(m)) },
                onOpenSource = { url -> openLink(context, url) },
                onRegenerate = onRegenerate,
                onReport = { onReport(m) },
                onConfirmAction = { token -> onConfirmAction(m.id, token) },
                onCancelAction = { token -> onCancelAction(m.id, token) },
                onUpgrade = if (state.isPro) null else onUpgrade,
                onRemind = { onRemind(m) },
              )
            }
            }
          }
          if (state.sending) item(key = "streaming") {
            Box(Modifier.animateItem(fadeInSpec = Motion.fade(), placementSpec = Motion.settle(), fadeOutSpec = null)) {
              StreamingMessage(state.streamingText, onCopied, state.toolNote)
            }
          }
          if (state.referral && !state.sending) item(key = "referral") { ReferralCard(onReferralShare, onReferralDismiss) }
          if (!state.canChat && state.service != ServiceState.CHECKING) {
            item(key = "status") { StatusCard(state, onSignIn, onCreateAccount, onRecheck) }
          }
        }
      }
      }
      // Back to the newest message after scrolling up.
      AnimatedVisibility(!welcomeShown(state) && !nearEnd, enter = fadeIn(Motion.fade()) + scaleIn(Motion.fade(), 0.8f),
        exit = fadeOut(Motion.fade()) + scaleOut(Motion.fade(), 0.8f),
        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 12.dp)) {
        SmallFloatingActionButton(
          onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            scope.launch { listState.followEnd(itemCount - 1, force = true, readingRoom = readingRoom) }
          },
          containerColor = Solo.Surface, contentColor = Solo.Gold, modifier = Modifier.testTag("jump-to-latest"),
        ) { Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Go to the latest message") }
      }
    }
  }
}

private enum class Page { CHAT, SETTINGS, TOOLS }

private fun welcomeShown(state: UiState) = state.messages.isEmpty() && !state.sending

private fun subtitle(state: UiState): String = when (state.service) {
  ServiceState.CHECKING -> "Connecting…"
  ServiceState.READY -> ProText.remainingLine(state.remainingDaily, state.isPro)
    ?: "Your AI guide. Always on."
  ServiceState.SIGNED_OUT -> if (state.signupEnabled) "Create a free account to start" else "Sign in to start"
  ServiceState.OFFLINE -> "Offline"
  ServiceState.UNVERIFIED -> "Reconnecting…"
  ServiceState.CLOSED -> "Early access"
}

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
  in 5..11 -> "Good morning"
  in 12..17 -> "Good afternoon"
  else -> "Good evening"
}

private data class Suggestion(val icon: androidx.compose.ui.graphics.vector.ImageVector, val title: String, val prompt: String)

private val SUGGESTIONS = listOf(
  Suggestion(Icons.Outlined.CalendarMonth, "Plan my week", "Help me plan my week around my client work."),
  Suggestion(Icons.AutoMirrored.Outlined.Chat, "Write a follow-up", "Write a short, friendly follow-up email to a client about a quote."),
  Suggestion(Icons.Outlined.Lightbulb, "Grow my business", "Give me three practical ways to win more work as a solo operator."),
  Suggestion(Icons.Outlined.AutoAwesome, "Find AI tools", "Which AI tools suit a solo business, and what would I use each for?"),
)

@Composable
private fun Welcome(state: UiState, onSuggestion: (String) -> Unit, onExample: (String) -> Unit, onSignIn: () -> Unit,
  onCreateAccount: () -> Unit, onRecheck: () -> Unit) {
  LazyColumn(
    Modifier.fillMaxSize().testTag("welcome"),
    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(top = 18.dp)) {
        Box(Modifier.size(170.dp).background(
          Brush.radialGradient(listOf(Solo.Gold.copy(alpha = 0.22f), Solo.Blue.copy(alpha = 0.18f), Color.Transparent)),
          RoundedCornerShape(85.dp)))
        // A thin gold edge keeps the navy icon from melting into the dark background.
        Box(Modifier.size(124.dp).border(1.5.dp, Solo.GoldGradient, RoundedCornerShape(30.dp)))
        SoloAvatar(118.dp, thinking = state.service == ServiceState.CHECKING, modifier = Modifier.riseIn())
      }
    }
    item {
      Text(greeting(), style = MaterialTheme.typography.displaySmall, color = Solo.Text, textAlign = TextAlign.Center,
        modifier = Modifier.riseIn(60).semantics { heading() })
    }
    item {
      Text("I'm SOLO AI, your guide for planning, writing and getting more done.",
        style = MaterialTheme.typography.bodyLarge, color = Solo.TextMuted, textAlign = TextAlign.Center,
        modifier = Modifier.riseIn(120).padding(horizontal = 12.dp))
    }
    if (state.canChat) {
      item { Spacer(Modifier.height(8.dp)) }
      itemsIndexed(SUGGESTIONS.chunked(2)) { row, pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().riseIn(180 + row * 70)) {
          for (s in pair) SuggestionCard(s, Modifier.weight(1f)) { onSuggestion(s.prompt) }
        }
      }
      item {
        Text("Try asking", style = MaterialTheme.typography.labelMedium, color = Solo.Steel,
          modifier = Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp).semantics { heading() })
      }
      item {
        // A tap puts the example in the message box to edit; nothing is sent until Send.
        FlowRow(Modifier.fillMaxWidth().testTag("examples"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          for (example in ExamplePrompts.ALL) {
            SuggestionChip(
              onClick = { onExample(example) },
              label = { Text(example, style = MaterialTheme.typography.labelMedium) },
              colors = SuggestionChipDefaults.suggestionChipColors(containerColor = Solo.Surface, labelColor = Solo.Text),
              border = SuggestionChipDefaults.suggestionChipBorder(enabled = true, borderColor = Solo.Outline),
            )
          }
        }
      }
    } else if (state.service != ServiceState.CHECKING) {
      item { StatusCard(state, onSignIn, onCreateAccount, onRecheck) }
    } else {
      item { CircularProgressIndicator(color = Solo.Gold, strokeWidth = 2.dp, modifier = Modifier.padding(24.dp).size(28.dp)) }
    }
  }
}

@Composable
private fun SuggestionCard(s: Suggestion, modifier: Modifier, onClick: () -> Unit) {
  Column(
    modifier.pressable(onClick = onClick).clip(RoundedCornerShape(20.dp)).background(Solo.Surface)
      .border(1.dp, Solo.Outline, RoundedCornerShape(20.dp))
      .heightIn(min = 104.dp).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Icon(s.icon, contentDescription = null, tint = Solo.Gold, modifier = Modifier.size(22.dp))
    Text(s.title, style = MaterialTheme.typography.titleSmall, color = Solo.Text)
  }
}

@Composable
fun StatusCard(state: UiState, onSignIn: () -> Unit, onCreateAccount: () -> Unit, onRecheck: () -> Unit) {
  val context = LocalContext.current
  val freeSignup = state.service == ServiceState.SIGNED_OUT && state.signupEnabled
  val (title, body, action) = when {
    freeSignup -> Triple("Create a free account to start",
      state.statusMessage ?: "Get free messages with SOLO AI every day. Nothing is sent until you sign in.", "Create account")
    else -> when (state.service) {
    ServiceState.SIGNED_OUT -> Triple("Sign in to chat with SOLO AI",
      state.statusMessage ?: "SOLO AI is in early access for invited accounts. Nothing is sent until you sign in.", "Sign in")
    ServiceState.OFFLINE -> Triple("Can't reach SOLO AI", "Check your connection, then try again.", "Try again")
    ServiceState.UNVERIFIED -> Triple("Can't confirm your sign-in",
      "SOLO AI couldn't check your account just now. You're still signed in.", "Try again")
    else -> Triple("SOLO AI chat isn't open yet",
      state.statusMessage ?: "Conversations open when early access reaches your account.", "Express interest")
    }
  }
  Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Solo.Surface)
      .border(1.dp, Solo.GoldDeep.copy(alpha = 0.6f), RoundedCornerShape(22.dp)).padding(20.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (state.service == ServiceState.OFFLINE) Icon(Icons.Outlined.WifiOff, contentDescription = null, tint = Solo.Gold)
    Text(title, style = MaterialTheme.typography.titleMedium, color = Solo.Gold, modifier = Modifier.testTag("status-title"))
    Text(body, style = MaterialTheme.typography.bodyMedium, color = Solo.TextMuted)
    Button(
      onClick = {
        when {
          freeSignup -> onCreateAccount()
          else -> when (state.service) {
          ServiceState.SIGNED_OUT -> onSignIn()
          ServiceState.OFFLINE, ServiceState.UNVERIFIED -> onRecheck()
          else -> context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(INTEREST)))
          }
        }
      },
      colors = ButtonDefaults.buttonColors(containerColor = Solo.Gold, contentColor = Solo.OnGold),
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier.testTag("status-action"),
    ) { Text(action, style = MaterialTheme.typography.labelLarge) }
    if (freeSignup) {
      TextButton(onClick = onSignIn, modifier = Modifier.testTag("status-sign-in")) {
        Text("I already have an account. Sign in", color = Solo.Gold)
      }
    }
  }
}

/** Shown instead of the message box during hands-free voice chat. */
@Composable
private fun VoiceBar(state: UiState, onTalk: () -> Unit, onEnd: () -> Unit) {
  val pulse = rememberInfiniteTransition(label = "voice")
  val glow by pulse.animateFloat(0.35f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "glow")
  val (title, detail) = when (state.voice) {
    VoicePhase.LISTENING -> "Listening…" to state.voiceHeard.ifBlank { "Ask SOLO anything. Say \"stop\" to finish." }
    VoicePhase.THINKING -> "SOLO is thinking…" to state.voiceHeard
    VoicePhase.SPEAKING -> "SOLO is speaking" to "Tap Skip to talk now."
    VoicePhase.PAUSED -> "Voice chat paused" to (state.voiceNote ?: "Tap Talk when you're ready.")
    VoicePhase.OFF -> "" to ""
  }
  Column(Modifier.fillMaxWidth().background(Solo.Night).windowInsetsPadding(SoloInsets.bottom).padding(horizontal = 12.dp, vertical = 8.dp).testTag("voiceBar")) {
    Row(
      Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Solo.Surface)
        .border(1.dp, Solo.Gold.copy(alpha = if (state.voice == VoicePhase.LISTENING) glow else 0.4f), RoundedCornerShape(28.dp))
        .padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(Icons.Outlined.Mic, contentDescription = null,
        tint = Solo.Gold.copy(alpha = if (state.voice == VoicePhase.LISTENING) glow else 0.6f), modifier = Modifier.size(28.dp))
      Spacer(Modifier.width(12.dp))
      Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = Solo.Text)
        if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = Solo.TextMuted, maxLines = 3)
      }
      when (state.voice) {
        VoicePhase.SPEAKING -> TextButton(onClick = onTalk) { Text("Skip", color = Solo.Gold) }
        VoicePhase.PAUSED -> TextButton(onClick = onTalk) { Text("Talk", color = Solo.Gold) }
        else -> {}
      }
      IconButton(onClick = onEnd) { Icon(Icons.Rounded.Close, contentDescription = "End voice chat", tint = Solo.Text) }
    }
    Text("Voice chat never taps Confirm for you. Say \"stop\" or tap × to end.",
      style = MaterialTheme.typography.labelSmall, color = Solo.Steel, textAlign = TextAlign.Center,
      modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
  }
}

@Composable
private fun Composer(state: UiState, draft: String, onDraft: (String) -> Unit, onSend: () -> Unit, onStop: () -> Unit, onMic: () -> Unit,
  onAttach: (Attachment) -> Unit = {}, onRemoveAttachment: () -> Unit = {}) {
  val context = LocalContext.current
  Column(Modifier.fillMaxWidth().background(Solo.Night).windowInsetsPadding(SoloInsets.bottom).imePadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
    if (FeatureFlags.attachments && state.isPro) state.attachment?.let { AttachmentChip(it, onRemoveAttachment) }
    Row(
      Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Solo.Surface)
        .border(1.dp, Solo.Outline, RoundedCornerShape(28.dp)).padding(start = 6.dp, end = 4.dp),
      verticalAlignment = Alignment.Bottom,
    ) {
      // Job photos: SOLO AI Pro only (the server checks too).
      if (FeatureFlags.attachments && state.isPro) AttachButton(enabled = state.canChat && !state.sending) { uri -> onAttach(describeAttachment(context, uri)) }
      TextField(
        value = draft,
        onValueChange = { if (it.length <= Conversation.MAX_CHARS) onDraft(it) },
        enabled = state.canChat,
        placeholder = { Text(if (state.canChat) "Message SOLO AI" else "Chat opens when SOLO is ready", color = Solo.Steel) },
        maxLines = 6,
        textStyle = MaterialTheme.typography.bodyLarge,
        colors = TextFieldDefaults.colors(
          focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
          disabledContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent,
          unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
          cursorColor = Solo.Gold, focusedTextColor = Solo.Text, unfocusedTextColor = Solo.Text,
        ),
        modifier = Modifier.weight(1f).testTag("composer"),
      )
      Box(Modifier.padding(bottom = 4.dp)) {
        SendButton(
          sending = state.sending,
          canSend = state.canChat && Conversation.validateDraft(draft) == null,
          showMic = state.canChat && draft.isBlank() && state.voiceAvailable,
          onSend = onSend, onStop = onStop, onMic = onMic,
        )
      }
    }
    AnimatedVisibility(draft.length > 1000, enter = fadeIn(), exit = fadeOut()) {
      Text("${draft.length} / 1200", style = MaterialTheme.typography.labelSmall, color = Solo.Steel,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, end = 12.dp), textAlign = TextAlign.End)
    }
    Text("SOLO AI can make mistakes. Don't share passwords, payment or private details.",
      style = MaterialTheme.typography.labelSmall, color = Solo.Steel, textAlign = TextAlign.Center,
      modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
  }
}

@Composable
private fun ConversationDrawer(
  state: UiState,
  onNew: () -> Unit,
  onOpen: (String) -> Unit,
  onDelete: (ThreadSummary) -> Unit,
  onTogglePin: (String) -> Unit,
  onSettings: () -> Unit,
  snackbar: SnackbarHostState,
  onTools: () -> Unit = {},
) {
  ModalDrawerSheet(drawerContainerColor = Solo.Surface, drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp), windowInsets = SoloInsets.drawer) {
    Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
      SoloAvatar(36.dp)
      Spacer(Modifier.width(12.dp))
      Column {
        Text("SOLO AI", style = MaterialTheme.typography.titleLarge, color = Solo.Gold)
        Text(state.email ?: "Your AI guide. Always on.", style = MaterialTheme.typography.bodySmall, color = Solo.TextMuted,
          maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
    OutlinedButton(
      onClick = onNew, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
      shape = RoundedCornerShape(14.dp),
    ) {
      Icon(Icons.Rounded.Add, contentDescription = null, tint = Solo.Gold)
      Spacer(Modifier.width(8.dp))
      Text("New conversation", color = Solo.Gold)
    }
    val pinned = ThreadOrder.pinned(state.threads)
    val recent = ThreadOrder.recent(state.threads)
    Box(Modifier.weight(1f)) {
      LazyColumn(Modifier.fillMaxSize().testTag("threads")) {
        if (pinned.isNotEmpty()) {
          item(key = "pinned-header") { DrawerHeader("Pinned") }
          items(pinned, key = { it.id }) { t -> ThreadRow(t, t.id == state.currentThreadId, onOpen, onDelete, onTogglePin) }
        }
        item(key = "recent-header") { DrawerHeader("Recent") }
        if (state.threads.isEmpty()) {
          item {
            Text("Your conversations are saved on this phone and appear here.", style = MaterialTheme.typography.bodySmall,
              color = Solo.TextMuted, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
          }
        } else if (recent.isEmpty()) {
          item {
            Text("Every conversation is pinned.", style = MaterialTheme.typography.bodySmall,
              color = Solo.TextMuted, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
          }
        }
        items(recent, key = { it.id }) { t -> ThreadRow(t, t.id == state.currentThreadId, onOpen, onDelete, onTogglePin) }
      }
      SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
    HorizontalDivider(color = Solo.Outline)
    NavigationDrawerItem(
      icon = { Icon(Icons.Outlined.Handyman, contentDescription = null, tint = Solo.TextMuted) },
      label = { Text("Sole-trader tools") },
      selected = false, onClick = onTools,
      colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent, unselectedTextColor = Solo.Text),
      modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp).testTag("drawer-tools"),
    )
    NavigationDrawerItem(
      icon = { Icon(Icons.Outlined.Settings, contentDescription = null, tint = Solo.TextMuted) },
      label = { Text("Settings and account") },
      selected = false, onClick = onSettings,
      colors = NavigationDrawerItemDefaults.colors(unselectedContainerColor = Color.Transparent, unselectedTextColor = Solo.Text),
      modifier = Modifier.padding(12.dp),
    )
  }
}

@Composable
private fun DrawerHeader(title: String) {
  Text(title, style = MaterialTheme.typography.labelMedium, color = Solo.Steel,
    modifier = Modifier.padding(start = 24.dp, top = 20.dp, bottom = 6.dp).semantics { heading() })
}

/** One saved conversation. The ⋮ button (or TalkBack's actions) pins, unpins or deletes it. */
@Composable
private fun ThreadRow(
  t: ThreadSummary,
  selected: Boolean,
  onOpen: (String) -> Unit,
  onDelete: (ThreadSummary) -> Unit,
  onTogglePin: (String) -> Unit,
) {
  var menu by remember { mutableStateOf(false) }
  val pinLabel = if (t.pinned) "Unpin" else "Pin"
  NavigationDrawerItem(
    label = {
      Column {
        Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(t.updatedAt)),
          style = MaterialTheme.typography.labelSmall, color = Solo.Steel)
      }
    },
    icon = if (t.pinned) {
      { Icon(Icons.Outlined.PushPin, contentDescription = "Pinned", tint = Solo.Gold, modifier = Modifier.size(18.dp)) }
    } else null,
    selected = selected,
    onClick = { onOpen(t.id) },
    badge = {
      Box {
        IconButton(onClick = { menu = true }, modifier = Modifier.testTag("thread-menu-${t.id}")) {
          Icon(Icons.Outlined.MoreVert, contentDescription = "More options for ${t.title}", tint = Solo.Steel, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = Solo.SurfaceHigh) {
          DropdownMenuItem(
            text = { Text(pinLabel, color = Solo.Text) },
            leadingIcon = { Icon(Icons.Outlined.PushPin, contentDescription = null, tint = Solo.Gold) },
            onClick = { menu = false; onTogglePin(t.id) },
            modifier = Modifier.testTag("thread-pin-${t.id}"),
          )
          DropdownMenuItem(
            text = { Text("Delete", color = Solo.Error) },
            leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = Solo.Error) },
            onClick = { menu = false; onDelete(t) },
            modifier = Modifier.testTag("thread-delete-${t.id}"),
          )
        }
      }
    },
    colors = NavigationDrawerItemDefaults.colors(
      selectedContainerColor = Solo.SurfaceHigh, unselectedContainerColor = Color.Transparent,
      selectedTextColor = Solo.Text, unselectedTextColor = Solo.Text,
    ),
    modifier = Modifier.padding(horizontal = 12.dp).testTag("thread-${t.id}").semantics {
      customActions = listOf(
        CustomAccessibilityAction("$pinLabel conversation") { onTogglePin(t.id); true },
        CustomAccessibilityAction("Delete conversation") { onDelete(t); true },
      )
    },
  )
}

fun copy(context: Context, text: String) {
  val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
  clipboard.setPrimaryClip(ClipData.newPlainText("SOLO AI", text))
}

/** The reply as plain text, followed by its source links. */
fun shareText(m: ChatMessage): String {
  val body = MarkdownText.plain(m.text)
  if (m.sources.isEmpty()) return body
  return body + "\n\nSources:\n" + m.sources.joinToString("\n") { it.url }
}

/** Opens an https link in the browser. Anything else is ignored. */
fun openLink(context: Context, url: String) {
  if (!url.startsWith("https://")) return
  try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  } catch (e: android.content.ActivityNotFoundException) { /* no browser installed */ }
}

fun share(context: Context, text: String) {
  val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
  context.startActivity(Intent.createChooser(send, "Share SOLO AI reply"))
}

/** The ⋮ menu on the chat screen: export this conversation. */
@Composable
private fun ExportMenu(onExport: (ExportKind) -> Unit) {
  var open by remember { mutableStateOf(false) }
  Box {
    IconButton(onClick = { open = true }, modifier = Modifier.testTag("chat-menu")) {
      Icon(Icons.Outlined.MoreVert, contentDescription = "Export conversation", tint = Solo.Text)
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Solo.SurfaceHigh) {
      for ((kind, label) in listOf(
        ExportKind.TEXT to "Share as text",
        ExportKind.EMAIL to "Email",
        ExportKind.PDF_SHARE to "Share as PDF",
        ExportKind.PDF_SAVE to "Save as PDF",
      )) {
        DropdownMenuItem(
          text = { Text(label, color = Solo.Text) },
          leadingIcon = {
            Icon(when (kind) {
              ExportKind.TEXT -> Icons.Outlined.Share
              ExportKind.EMAIL -> Icons.Outlined.Email
              ExportKind.PDF_SHARE -> Icons.Outlined.PictureAsPdf
              ExportKind.PDF_SAVE -> Icons.Outlined.SaveAlt
            }, contentDescription = null, tint = Solo.Gold)
          },
          onClick = { open = false; onExport(kind) },
          modifier = Modifier.testTag("export-${kind.name.lowercase()}"),
        )
      }
    }
  }
}

/**
 * Add a job photo (SOLO AI Pro): take one with the camera app, or choose one with Android's photo
 * picker. Neither needs a camera or storage permission. A camera photo is saved to the app's
 * private cache, replacing the last one.
 */
@Composable
private fun AttachButton(enabled: Boolean, onPicked: (Uri) -> Unit) {
  val context = LocalContext.current
  var open by remember { mutableStateOf(false) }
  var cameraUri by remember { mutableStateOf<Uri?>(null) }
  val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(onPicked) }
  val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
    if (saved) cameraUri?.let(onPicked)
  }
  Box(Modifier.padding(bottom = 4.dp)) {
    IconButton(onClick = { open = true }, enabled = enabled, modifier = Modifier.testTag("attach")) {
      Icon(Icons.Outlined.AddAPhoto, contentDescription = "Add a job photo", tint = Solo.TextMuted)
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Solo.SurfaceHigh) {
      DropdownMenuItem(text = { Text("Take a photo", color = Solo.Text) }, onClick = {
        open = false
        try {
          val uri = cameraPhotoUri(context)
          cameraUri = uri
          camera.launch(uri)
        } catch (e: Exception) {
          Toast.makeText(context, "No camera app found. Choose a photo instead.", Toast.LENGTH_SHORT).show()
        }
      })
      DropdownMenuItem(text = { Text("Choose a photo", color = Solo.Text) }, onClick = {
        open = false
        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
      })
    }
  }
}

/** Where the camera app saves a job photo: the app's private cache, shared through FileProvider. */
private fun cameraPhotoUri(context: android.content.Context): Uri {
  val dir = java.io.File(context.cacheDir, "photos").apply { mkdirs() }
  val file = java.io.File(dir, "job-photo.jpg")
  return androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".exports", file)
}

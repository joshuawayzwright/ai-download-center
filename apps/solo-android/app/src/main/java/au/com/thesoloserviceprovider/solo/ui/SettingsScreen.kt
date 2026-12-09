package au.com.thesoloserviceprovider.solo.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Login
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarRate
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import au.com.thesoloserviceprovider.solo.BuildConfig
import au.com.thesoloserviceprovider.solo.R
import au.com.thesoloserviceprovider.solo.SpeechSpeed
import au.com.thesoloserviceprovider.solo.ThemeMode
import au.com.thesoloserviceprovider.solo.UiState
import au.com.thesoloserviceprovider.solo.VoiceStyle
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  state: UiState,
  onBack: () -> Unit,
  onSignIn: () -> Unit,
  onSignOut: () -> Unit,
  onClearHistory: () -> Unit,
  onCreateAccount: () -> Unit = {},
  onDeleteAccount: suspend () -> String? = { null },
  onConnect: suspend (String) -> String? = { null },
  onDisconnect: (String) -> Unit = {},
  onPickFiles: suspend () -> String? = { null },
  onSelectVoice: (String) -> Unit = {},
  onPreviewVoice: () -> Unit = {},
  onOpenPro: () -> Unit = {},
  onTheme: (ThemeMode) -> Unit = {},
  onConfirmDelete: (Boolean) -> Unit = {},
  onVoiceStyle: (VoiceStyle) -> Unit = {},
  onSpeechSpeed: (SpeechSpeed) -> Unit = {},
  onCancelReminders: () -> Unit = {},
  onShowIntro: () -> Unit = {},
  /** Shows the app's notices (e.g. "All reminders cancelled") while Settings is open. */
  snackbar: androidx.compose.material3.SnackbarHostState? = null,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var confirmClear by remember { mutableStateOf(false) }
  var confirmDelete by remember { mutableStateOf(false) }
  var deleting by remember { mutableStateOf(false) }
  var deleteError by remember { mutableStateOf<String?>(null) }
  var showLicences by remember { mutableStateOf(false) }
  var showAllVoices by remember { mutableStateOf(false) }
  var page by remember { mutableStateOf<InAppLink?>(null) }
  page?.let { link -> InAppPage(link, onBack = { page = null }); return }
  var confirmDisconnect by remember { mutableStateOf<au.com.thesoloserviceprovider.solo.ConnectedApp?>(null) }
  fun open(url: String) = context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

  Scaffold(
    containerColor = Solo.Night,
    contentWindowInsets = SoloInsets.bars,
    snackbarHost = { snackbar?.let { androidx.compose.material3.SnackbarHost(it) } },
    topBar = {
      TopAppBar(
        windowInsets = SoloInsets.top,
        title = { Text("Settings", style = MaterialTheme.typography.titleLarge) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") } },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Solo.Night, titleContentColor = Solo.Text, navigationIconContentColor = Solo.Text),
      )
    },
  ) { padding ->
    Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp)) {
      Section("Appearance") {
        Column(Modifier.selectableGroup().padding(vertical = 6.dp)) {
          for (mode in listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK)) {
            Choice(mode.label, selected = state.theme == mode, tag = "theme-${mode.key}",
              detail = if (mode == ThemeMode.SYSTEM) "Matches your phone's light or dark setting" else null) { onTheme(mode) }
          }
        }
      }
      Section("Chats") {
        Row(
          Modifier.testTag("ask-before-delete").fillMaxWidth().heightIn(min = 56.dp)
            .toggleable(value = state.confirmDelete, role = Role.Switch, onValueChange = onConfirmDelete)
            .padding(horizontal = 16.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = Solo.TextMuted, modifier = Modifier.size(22.dp))
          Spacer(Modifier.width(16.dp))
          Column(Modifier.weight(1f)) {
            Text("Ask before deleting a chat", style = MaterialTheme.typography.bodyLarge, color = Solo.Text)
            Text(if (state.confirmDelete) "You'll confirm each delete" else "Deletes at once, with Undo",
              style = MaterialTheme.typography.bodySmall, color = Solo.TextMuted)
          }
          Switch(checked = state.confirmDelete, onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = Solo.Gold, checkedThumbColor = Solo.Surface,
              uncheckedTrackColor = Solo.SurfaceHigh, uncheckedThumbColor = Solo.Steel, uncheckedBorderColor = Solo.Outline))
        }
        Item(Icons.Outlined.DeleteSweep, "Delete all conversations", "They're stored only on this phone", tag = "delete-all") { confirmClear = true }
      }
      Section("Voice") {
        SubHeading("Voice style")
        Column(Modifier.selectableGroup()) {
          for (style in VoiceStyle.entries) {
            Choice(style.label, selected = state.voiceStyle == style, tag = "voice-style-${style.key}",
              detail = when (style) {
                VoiceStyle.PROFESSIONAL -> "Clear, neutral and measured"
                VoiceStyle.FRIENDLY -> "Warmer and more relaxed"
              }) { onVoiceStyle(style) }
          }
        }
        SubHeading("Speaking speed")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
          SpeechSpeed.entries.forEachIndexed { i, speed ->
            SegmentedButton(
              selected = state.speechSpeed == speed,
              onClick = { onSpeechSpeed(speed) },
              shape = SegmentedButtonDefaults.itemShape(i, SpeechSpeed.entries.size),
              colors = SegmentedButtonDefaults.colors(
                activeContainerColor = Solo.Gold, activeContentColor = if (Solo.isDark) Solo.OnGold else Color.White,
                activeBorderColor = Solo.Gold, inactiveContainerColor = Solo.Surface, inactiveContentColor = Solo.Text,
                inactiveBorderColor = Solo.Outline,
              ),
              modifier = Modifier.testTag("speed-${speed.key}"),
            ) { Text(speed.label) }
          }
        }
        if (state.voiceOptions.isNotEmpty()) {
          SubHeading("Voice")
          val current = state.voiceOptions.firstOrNull { it.name == state.selectedVoice }
          Item(Icons.Outlined.RecordVoiceOver, "Play a sample", current?.label ?: "Your phone's default voice",
            tag = "voice-preview", onClick = onPreviewVoice)
          val shown = if (showAllVoices) state.voiceOptions else state.voiceOptions.take(6)
          Column(Modifier.selectableGroup()) {
            for (option in shown) {
              Choice(option.label, selected = option.name == state.selectedVoice, tag = "voice-${option.name}") { onSelectVoice(option.name) }
            }
          }
          if (!showAllVoices && state.voiceOptions.size > 6) {
            TextButton(onClick = { showAllVoices = true }, modifier = Modifier.padding(start = 8.dp)) {
              Text("Show all ${state.voiceOptions.size} voices", color = Solo.Gold)
            }
          }
        }
        Text("Voices come from your phone's text-to-speech app and run on your phone. For more, open your phone's Settings and search \"Text-to-speech\".",
          style = MaterialTheme.typography.bodySmall, color = Solo.TextMuted,
          modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 14.dp))
      }
      Section("Account") {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
          SoloAvatar(44.dp)
          Spacer(Modifier.width(14.dp))
          Column {
            Text(if (state.signedIn) state.email ?: "Signed in" else "Not signed in", style = MaterialTheme.typography.titleSmall, color = Solo.Text)
            Text(
              when {
                state.signedIn && state.isPro -> "SOLO AI Pro · ${au.com.thesoloserviceprovider.solo.ProText.UNLIMITED}"
                state.signedIn && state.remainingDaily != null ->
                  "${plan(state.tier)}${state.remainingDaily} messages left today"
                state.signedIn && state.tier == "free" -> "Free account"
                state.signedIn -> "SOLO AI Pro"
                state.signupEnabled -> "Create a free account or sign in"
                else -> "Sign in with your invited account"
              },
              style = MaterialTheme.typography.bodySmall, color = Solo.TextMuted,
            )
          }
        }
        if (state.signedIn || state.accountsEnabled) {
          Item(Icons.Outlined.WorkspacePremium, "SOLO AI Pro",
            au.com.thesoloserviceprovider.solo.ProText.settingsLine(state.pro, state.signedIn && state.isPro),
            tag = "pro-row", onClick = onOpenPro)
        }
        if (state.signedIn) Item(Icons.AutoMirrored.Outlined.Logout, "Sign out", onClick = onSignOut)
        else if (state.accountsEnabled) {
          if (state.signupEnabled) Item(Icons.Outlined.PersonAdd, "Create a free account", onClick = onCreateAccount)
          Item(Icons.Outlined.Login, "Sign in", onClick = onSignIn)
        }
      }
      if (state.signedIn && state.connectorsAvailable && state.connectedApps.isNotEmpty()) {
        Section("Connected apps") {
          for (app in state.connectedApps) {
            val busy = state.connectorBusy == app.provider
            fun openUrl(url: String) =
              context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
            ConnectorRow(
              name = app.name,
              icon = connectorIcon(app.provider),
              detail = when {
                !state.connectorsPro -> "Available on SOLO AI Pro"
                app.builtin -> "Built in · ${app.access}"
                app.connected -> "Connected · ${app.access}"
                else -> app.access.ifEmpty { "Not connected" }
              },
              action = when {
                busy || app.builtin -> null
                app.connected -> "Disconnect"
                state.connectorsPro -> "Connect"
                else -> null
              },
              busy = busy,
              tag = "connector-${app.provider}",
              extra = if (app.provider == "google_drive" && app.connected && state.connectorsPro && !busy) "Pick files" else null,
              onExtra = { scope.launch { onPickFiles()?.let(::openUrl) } },
            ) {
              if (app.connected) confirmDisconnect = app
              else scope.launch { onConnect(app.provider)?.let(::openUrl) }
            }
          }
          if (!state.connectorsPro) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
              Text("Connected apps are part of SOLO AI Pro.", style = MaterialTheme.typography.bodySmall, color = Solo.TextMuted,
                modifier = Modifier.weight(1f))
              TextButton(onClick = onOpenPro, modifier = Modifier.testTag("connectors-upgrade")) { Text("Upgrade to Pro", color = Solo.Gold) }
            }
          }
          Text("SOLO AI never changes anything without your tap on Confirm. Disconnect at any time.",
            style = MaterialTheme.typography.bodySmall, color = Solo.TextMuted,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp))
        }
      }
      Section("Reminders") {
        Item(Icons.Outlined.NotificationsOff, "Cancel all reminders",
          "Reminders you set with \u201cRemind me\u201d are kept on this phone", tag = "cancel-reminders") { onCancelReminders() }
      }
      Section("Your data") {
        if (state.signedIn) {
          Item(Icons.Outlined.PersonRemove, "Delete account", "Permanently delete your SOLO AI account", tag = "delete-account") {
            deleteError = null; confirmDelete = true
          }
        }
        Item(Icons.Outlined.Mail, "Request account deletion by email",
          if (state.signedIn) "If deleting in the app doesn't work" else "Email us from your account's address") {
          open("mailto:hello@thesoloserviceprovider.com.au?subject=Delete%20my%20SOLO%20AI%20account")
        }
      }
      Section("About") {
        Item(Icons.Outlined.Policy, "Privacy notice", tag = "privacy") { page = InAppLink("Privacy notice", "$SITE/privacy.html#solo-ai") }
        Item(Icons.Outlined.Policy, "Terms", tag = "terms") { page = InAppLink("Terms", "$SITE/terms.html") }
        Item(Icons.Outlined.StarRate, "Rate SOLO AI", "Tell us what you think on Google Play", tag = "rate") { rate(context) }
        Item(Icons.Outlined.Share, "Share SOLO AI", "Send a friend the link", tag = "share-app") { shareApp(context) }
        Item(Icons.Outlined.Info, "Show the introduction again", tag = "show-intro") { onShowIntro() }
        Item(Icons.AutoMirrored.Outlined.OpenInNew, "Contact and support") { open("$SITE/contact.html") }
        Item(Icons.AutoMirrored.Outlined.OpenInNew, "AI Download Centre") { open("https://joshuawayzwright.github.io/ai-download-center/") }
        Item(Icons.Outlined.Policy, "Open-source licences", "Inter typeface (SIL Open Font License)") { showLicences = true }
      }
      Text("SOLO AI ${BuildConfig.VERSION_NAME} · The Solo Service Provider · Gold Coast, Queensland",
        style = MaterialTheme.typography.labelSmall, color = Solo.Steel, modifier = Modifier.padding(16.dp))
    }
  }

  if (confirmClear) {
    AlertDialog(
      onDismissRequest = { confirmClear = false },
      title = { Text("Delete all conversations?") },
      text = { Text("This removes every saved conversation from this phone. It can't be undone.") },
      confirmButton = { TextButton(onClick = { confirmClear = false; onClearHistory() }) { Text("Delete", color = Solo.Error) } },
      dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
      containerColor = Solo.Surface,
    )
  }
  if (confirmDelete) {
    AlertDialog(
      onDismissRequest = { if (!deleting) confirmDelete = false },
      title = { Text("Delete your SOLO AI account?") },
      text = {
        Column {
          Text("This permanently deletes your SOLO AI account${state.email?.let { " ($it)" } ?: ""} and signs you out. " +
            "The conversations saved on this phone are deleted too. This can't be undone.")
          deleteError?.let { Text(it, color = Solo.Error, modifier = Modifier.padding(top = 12.dp)) }
        }
      },
      confirmButton = {
        TextButton(
          enabled = !deleting,
          modifier = Modifier.testTag("confirm-delete-account"),
          onClick = {
            deleting = true; deleteError = null
            scope.launch {
              val problem = onDeleteAccount()
              deleting = false
              if (problem == null) { confirmDelete = false; onBack() } else deleteError = problem
            }
          },
        ) {
          if (deleting) CircularProgressIndicator(color = Solo.Error, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
          else Text("Delete account", color = Solo.Error)
        }
      },
      dismissButton = { TextButton(enabled = !deleting, onClick = { confirmDelete = false }) { Text("Cancel") } },
      containerColor = Solo.Surface,
    )
  }
  confirmDisconnect?.let { app ->
    AlertDialog(
      onDismissRequest = { confirmDisconnect = null },
      title = { Text("Disconnect ${app.name}?") },
      text = { Text("SOLO AI will delete its stored key for ${app.name} straight away and ask Google to cancel it. You can connect again later.") },
      confirmButton = {
        TextButton(modifier = Modifier.testTag("confirm-disconnect"), onClick = { confirmDisconnect = null; onDisconnect(app.provider) }) {
          Text("Disconnect", color = Solo.Error)
        }
      },
      dismissButton = { TextButton(onClick = { confirmDisconnect = null }) { Text("Cancel") } },
      containerColor = Solo.Surface,
    )
  }
  if (showLicences) {
    val text = remember { context.resources.openRawResource(R.raw.inter_license).bufferedReader().use { it.readText() } }
    AlertDialog(
      onDismissRequest = { showLicences = false },
      title = { Text("Open-source licences") },
      text = { Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.verticalScroll(rememberScrollState())) },
      confirmButton = { TextButton(onClick = { showLicences = false }) { Text("Close") } },
      containerColor = Solo.Surface,
    )
  }
}

/** One option in a list of choices (a radio button row), announced as a radio button by TalkBack. */
@Composable
private fun Choice(label: String, selected: Boolean, tag: String, detail: String? = null, onClick: () -> Unit) {
  Row(
    Modifier.testTag(tag).fillMaxWidth().heightIn(min = 48.dp)
      .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    RadioButton(selected = selected, onClick = null,
      colors = RadioButtonDefaults.colors(selectedColor = Solo.Gold, unselectedColor = Solo.TextMuted))
    Spacer(Modifier.width(16.dp))
    Column {
      Text(label, style = MaterialTheme.typography.bodyLarge, color = Solo.Text)
      detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Solo.TextMuted) }
    }
  }
}

@Composable
private fun SubHeading(title: String) {
  Text(title, style = MaterialTheme.typography.titleSmall, color = Solo.Text,
    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp).semantics { heading() })
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
  Text(title, style = MaterialTheme.typography.labelMedium, color = Solo.Gold,
    modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 8.dp).semantics { heading() })
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Solo.Surface)) { content() }
}

private fun plan(tier: String?) = when (tier) {
  "free" -> "Free account · "
  "member" -> "SOLO AI Pro · "
  else -> ""
}

@Composable
private fun Item(icon: ImageVector, title: String, detail: String? = null, tag: String? = null, onClick: () -> Unit) {
  Row(
    Modifier.then(if (tag != null) Modifier.testTag(tag) else Modifier).fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, contentDescription = null, tint = Solo.TextMuted, modifier = Modifier.size(22.dp))
    Spacer(Modifier.width(16.dp))
    Column {
      Text(title, style = MaterialTheme.typography.bodyLarge, color = Solo.Text)
      detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Solo.TextMuted) }
    }
  }
}

@Composable
private fun ConnectorRow(name: String, icon: androidx.compose.ui.graphics.vector.ImageVector, detail: String, action: String?,
  busy: Boolean, tag: String, extra: String? = null, onExtra: () -> Unit = {}, onClick: () -> Unit) {
  Row(
    Modifier.testTag(tag).fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, contentDescription = null, tint = Solo.TextMuted, modifier = Modifier.size(22.dp))
    Spacer(Modifier.width(16.dp))
    Column(Modifier.weight(1f)) {
      Text(name, style = MaterialTheme.typography.bodyLarge, color = Solo.Text)
      Text(detail, style = MaterialTheme.typography.bodySmall, color = Solo.TextMuted)
      extra?.let {
        TextButton(onClick = onExtra, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
          modifier = Modifier.testTag("$tag-extra")) { Text(it, color = Solo.Gold) }
      }
    }
    when {
      busy -> CircularProgressIndicator(strokeWidth = 2.dp, color = Solo.Gold, modifier = Modifier.size(20.dp))
      action != null -> TextButton(onClick = onClick, modifier = Modifier.testTag("$tag-action")) {
        Text(action, color = if (action == "Disconnect") Solo.Error else Solo.Gold)
      }
    }
  }
}

const val PLAY_LINK = au.com.thesoloserviceprovider.solo.ReferralPolicy.PLAY_LINK

/** Opens SOLO AI in the Play Store app (to rate it), or on the Play website if the store app is missing. */
private fun rate(context: android.content.Context) {
  try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=au.com.thesoloserviceprovider.solo"))
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  } catch (e: Exception) {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PLAY_LINK)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }
}

private fun shareApp(context: android.content.Context) {
  val send = Intent(Intent.ACTION_SEND).setType("text/plain")
    .putExtra(Intent.EXTRA_TEXT, "I'm using SOLO AI, an AI business assistant for solo operators: $PLAY_LINK")
  context.startActivity(Intent.createChooser(send, "Share SOLO AI").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

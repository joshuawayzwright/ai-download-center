package au.com.thesoloserviceprovider.solo.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NoteAlt
import androidx.compose.material.icons.outlined.RequestQuote
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import au.com.thesoloserviceprovider.solo.Gst
import au.com.thesoloserviceprovider.solo.ToolTemplate
import au.com.thesoloserviceprovider.solo.UiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

private fun icon(t: ToolTemplate): ImageVector = when (t) {
  ToolTemplate.QUOTE -> Icons.Outlined.RequestQuote
  ToolTemplate.INVOICE -> Icons.AutoMirrored.Outlined.ReceiptLong
  ToolTemplate.FOLLOW_UP -> Icons.Outlined.Replay
  ToolTemplate.JOB_NOTES -> Icons.Outlined.NoteAlt
}

/**
 * Sole-trader tools. Templates write a prompt into the message box (nothing is sent until the
 * user taps Send); "Summarise as job notes" sends straight away. The GST calculator works on
 * the phone and sends nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolsScreen(
  state: UiState,
  dictated: Flow<String>,
  onBack: () -> Unit,
  onUseInChat: (String) -> Unit,
  onSendTemplate: (ToolTemplate, Map<String, String>) -> Unit,
  onDictate: () -> Unit,
  onStopDictation: () -> Unit,
  onCopied: (String) -> Unit,
  snackbar: SnackbarHostState = remember { SnackbarHostState() },
  startWith: ToolTemplate? = null,
) {
  var open by rememberSaveable { mutableStateOf(startWith?.key) }
  val template = ToolTemplate.fromKey(open)
  BackHandler { if (template != null && startWith == null) { onStopDictation(); open = null } else { onStopDictation(); onBack() } }
  Scaffold(
    containerColor = Solo.Night,
    contentWindowInsets = SoloInsets.bars,
    snackbarHost = { SnackbarHost(snackbar) },
    topBar = {
      TopAppBar(
        windowInsets = SoloInsets.top,
        title = { Text(template?.title ?: "Tools", style = MaterialTheme.typography.titleLarge) },
        navigationIcon = {
          IconButton(onClick = { onStopDictation(); if (template != null && startWith == null) open = null else onBack() }) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Solo.Night, titleContentColor = Solo.Text, navigationIconContentColor = Solo.Text),
      )
    },
  ) { padding ->
    Column(Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp)
      .testTag(if (template == null) "tools" else "tool-${template.key}")) {
      if (template == null) {
        ToolsHeading("Templates")
        Text("Fill in what you know. SOLO writes the prompt and puts it in the message box for you to check and send.",
          style = MaterialTheme.typography.bodySmall, color = Solo.TextMuted, modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Solo.Surface)) {
          for (t in ToolTemplate.entries) ToolRow(icon(t), t.title, t.summary, "open-${t.key}") { open = t.key }
        }
        ToolsHeading("GST calculator")
        GstCalculator(onCopied = { text -> onCopied(text) })
      } else {
        TemplateForm(template, state, dictated, snackbar, onUseInChat, onSendTemplate, onDictate, onStopDictation)
      }
    }
  }
}

@Composable
private fun ToolsHeading(title: String) {
  Text(title, style = MaterialTheme.typography.labelMedium, color = Solo.Gold,
    modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 8.dp).semantics { heading() })
}

@Composable
private fun ToolRow(icon: ImageVector, title: String, detail: String, tag: String, onClick: () -> Unit) {
  Row(
    Modifier.testTag(tag).fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(icon, contentDescription = null, tint = Solo.Gold, modifier = Modifier.size(24.dp))
    Spacer(Modifier.width(16.dp))
    Column {
      Text(title, style = MaterialTheme.typography.bodyLarge, color = Solo.Text)
      Text(detail, style = MaterialTheme.typography.bodySmall, color = Solo.TextMuted)
    }
  }
}

@Composable
private fun TemplateForm(
  template: ToolTemplate,
  state: UiState,
  dictated: Flow<String>,
  snackbar: SnackbarHostState,
  onUseInChat: (String) -> Unit,
  onSendTemplate: (ToolTemplate, Map<String, String>) -> Unit,
  onDictate: () -> Unit,
  onStopDictation: () -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val values = remember(template) { mutableStateMapOf<String, String>() }
  val notesKey = template.fields.firstOrNull { it.multiline }?.key
  // Dictated words are added to the end of the notes.
  LaunchedEffect(template) {
    dictated.collect { heard ->
      val key = if (template == ToolTemplate.JOB_NOTES) "notes" else notesKey ?: return@collect
      val now = values[key].orEmpty().trimEnd()
      values[key] = if (now.isEmpty()) heard else "$now $heard"
    }
  }
  val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    if (granted) onDictate()
    else scope.launch { snackbar.showSnackbar("Dictation needs the microphone. Allow it in Settings › Apps › SOLO AI › Permissions.") }
  }
  Text(template.summary, style = MaterialTheme.typography.bodyMedium, color = Solo.TextMuted, modifier = Modifier.padding(bottom = 12.dp))
  for (field in template.fields) {
    OutlinedTextField(
      value = values[field.key].orEmpty(),
      onValueChange = { values[field.key] = it.take(1000) },
      label = { Text(field.label) },
      placeholder = { Text(field.hint, color = Solo.Steel) },
      singleLine = !field.multiline,
      minLines = if (field.multiline) 4 else 1,
      maxLines = if (field.multiline) 10 else 1,
      modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).testTag("field-${field.key}"),
      colors = fieldColors(),
    )
  }
  if (template == ToolTemplate.JOB_NOTES) {
    if (state.voiceAvailable) {
      OutlinedButton(
        onClick = {
          when {
            state.dictating -> onStopDictation()
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> onDictate()
            else -> mic.launch(Manifest.permission.RECORD_AUDIO)
          }
        },
        modifier = Modifier.fillMaxWidth().testTag("dictate"),
        shape = RoundedCornerShape(14.dp),
      ) {
        Icon(if (state.dictating) Icons.Outlined.Stop else Icons.Outlined.Mic, contentDescription = null, tint = Solo.Gold)
        Spacer(Modifier.width(8.dp))
        Text(if (state.dictating) "Stop listening" else "Dictate", color = Solo.Gold)
      }
      if (state.dictating) {
        Text(state.dictationHeard.ifBlank { "Listening… say what happened on the job." }, style = MaterialTheme.typography.bodySmall,
          color = Solo.TextMuted, modifier = Modifier.padding(top = 6.dp))
      }
      Text("Your phone's speech service turns your voice into words. No audio is saved or sent.",
        style = MaterialTheme.typography.labelSmall, color = Solo.Steel, modifier = Modifier.padding(top = 6.dp, bottom = 12.dp))
    }
    Button(
      onClick = { onSendTemplate(template, values.toMap()) },
      enabled = state.canChat && !state.sending && template.hasDetails(values),
      colors = ButtonDefaults.buttonColors(containerColor = Solo.Gold, contentColor = Solo.OnGold),
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier.fillMaxWidth().testTag("summarise-job-notes"),
    ) { Text("Summarise as job notes", style = MaterialTheme.typography.labelLarge) }
    if (!state.canChat) {
      Text("Sending opens once SOLO AI is ready.", style = MaterialTheme.typography.bodySmall, color = Solo.TextMuted,
        modifier = Modifier.padding(top = 6.dp))
    }
  } else {
    Button(
      onClick = { onUseInChat(template.prompt(values.toMap())) },
      colors = ButtonDefaults.buttonColors(containerColor = Solo.Gold, contentColor = Solo.OnGold),
      shape = RoundedCornerShape(14.dp),
      modifier = Modifier.fillMaxWidth().testTag("use-template"),
    ) { Text("Put it in the message box", style = MaterialTheme.typography.labelLarge) }
    Text("You can change the message before you send it.", style = MaterialTheme.typography.bodySmall,
      color = Solo.TextMuted, modifier = Modifier.padding(top = 6.dp))
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GstCalculator(onCopied: (String) -> Unit) {
  var input by rememberSaveable { mutableStateOf("") }
  var mode by rememberSaveable { mutableStateOf(Gst.Mode.ADD) }
  val amount = Gst.parse(input)
  val result = amount?.let { Gst.calculate(mode, it) }
  Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Solo.Surface).padding(16.dp).testTag("gst")) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
      Gst.Mode.entries.forEachIndexed { i, m ->
        SegmentedButton(
          selected = mode == m,
          onClick = { mode = m },
          shape = SegmentedButtonDefaults.itemShape(i, Gst.Mode.entries.size),
          modifier = Modifier.testTag(if (m == Gst.Mode.ADD) "gst-add" else "gst-remove"),
          colors = SegmentedButtonDefaults.colors(activeContainerColor = Solo.Gold, activeContentColor = Solo.OnGold,
            inactiveContainerColor = Solo.Surface, inactiveContentColor = Solo.Text),
        ) { Text(if (m == Gst.Mode.ADD) "Add GST" else "Remove GST") }
      }
    }
    Spacer(Modifier.width(1.dp).heightIn(min = 12.dp))
    OutlinedTextField(
      value = input,
      onValueChange = { if (it.length <= 16) input = it },
      label = { Text(if (mode == Gst.Mode.ADD) "Amount before GST" else "Amount including GST") },
      prefix = { Text("$", color = Solo.Text) },
      singleLine = true,
      isError = input.isNotBlank() && amount == null,
      supportingText = { if (input.isNotBlank() && amount == null) Text("Enter an amount, for example 1250.50") },
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
      modifier = Modifier.fillMaxWidth().testTag("gst-amount"),
      colors = fieldColors(),
    )
    if (result != null) {
      GstLine("Excluding GST", Gst.format(result.exGst), "gst-ex")
      GstLine("GST (10%)", Gst.format(result.gst), "gst-gst")
      GstLine("Including GST", Gst.format(result.incGst), "gst-inc", strong = true)
      val summary = "Excluding GST: ${Gst.format(result.exGst)}\nGST (10%): ${Gst.format(result.gst)}\nIncluding GST: ${Gst.format(result.incGst)}"
      OutlinedButton(onClick = { onCopied(summary) }, shape = RoundedCornerShape(14.dp), modifier = Modifier.padding(top = 8.dp).testTag("gst-copy")) {
        Icon(Icons.Outlined.ContentCopy, contentDescription = null, tint = Solo.Gold, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Copy", color = Solo.Gold)
      }
    }
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Top) {
      Icon(Icons.Outlined.Calculate, contentDescription = null, tint = Solo.Steel, modifier = Modifier.size(16.dp))
      Spacer(Modifier.width(6.dp))
      Text("Australian GST at 10%, rounded to the cent. Worked out on your phone; nothing is sent. Check unusual cases with your accountant or the ATO.",
        style = MaterialTheme.typography.labelSmall, color = Solo.Steel)
    }
  }
}

@Composable
private fun GstLine(label: String, value: String, tag: String, strong: Boolean = false) {
  Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, style = if (strong) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium, color = Solo.TextMuted)
    Text(value, style = if (strong) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
      color = if (strong) Solo.Gold else Solo.Text, modifier = Modifier.testTag(tag))
  }
}

@Composable
private fun fieldColors() = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
  focusedBorderColor = Solo.Gold, unfocusedBorderColor = Solo.Outline, focusedLabelColor = Solo.Gold,
  unfocusedLabelColor = Solo.TextMuted, cursorColor = Solo.Gold, focusedTextColor = Solo.Text, unfocusedTextColor = Solo.Text,
)

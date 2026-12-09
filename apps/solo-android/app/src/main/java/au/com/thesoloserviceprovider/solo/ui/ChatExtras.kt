package au.com.thesoloserviceprovider.solo.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import au.com.thesoloserviceprovider.solo.Attachment
import au.com.thesoloserviceprovider.solo.AttachmentPolicy
import au.com.thesoloserviceprovider.solo.ChatExport
import au.com.thesoloserviceprovider.solo.ReferralPolicy
import au.com.thesoloserviceprovider.solo.ReminderPolicy
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.Date

// ---- "Remind me" ---------------------------------------------------------------------------

/** Pick when to be reminded: a few presets, or any date and time. [onPick] gets the moment. */
@Composable
fun ReminderDialog(onDismiss: () -> Unit, onPick: (Instant) -> Unit) {
  val context = LocalContext.current
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Remind me") },
    text = {
      Column {
        Text("SOLO will show a notification on this phone. The reminder stays on your phone.",
          style = MaterialTheme.typography.bodySmall, color = Solo.TextMuted, modifier = Modifier.padding(bottom = 8.dp))
        for (preset in ReminderPolicy.Preset.entries) {
          ReminderChoice(preset.label, "remind-${preset.name.lowercase()}") {
            onPick(ReminderPolicy.timeFor(preset, ZonedDateTime.now(ReminderPolicy.zone())).toInstant())
          }
        }
        ReminderChoice("Pick a date and time", "remind-custom", icon = true) {
          pickDateTime(context) { at -> onPick(at) }
        }
      }
    },
    confirmButton = {},
    dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("remind-cancel")) { Text("Cancel") } },
    containerColor = Solo.Surface,
  )
}

@Composable
private fun ReminderChoice(label: String, tag: String, icon: Boolean = false, onClick: () -> Unit) {
  TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag)) {
    Icon(if (icon) Icons.Outlined.Event else Icons.Outlined.Schedule, contentDescription = null, tint = Solo.Gold, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(12.dp))
    Text(label, color = Solo.Text, modifier = Modifier.weight(1f))
  }
}

/** The phone's own date picker, then its time picker. */
private fun pickDateTime(context: Context, onPicked: (Instant) -> Unit) {
  val now = ZonedDateTime.now(ReminderPolicy.zone())
  DatePickerDialog(context, { _, year, month, day ->
    TimePickerDialog(context, { _, hour, minute ->
      onPicked(LocalDate.of(year, month + 1, day).atTime(LocalTime.of(hour, minute)).atZone(ReminderPolicy.zone()).toInstant())
    }, 8, 0, android.text.format.DateFormat.is24HourFormat(context)).show()
  }, now.year, now.monthValue - 1, now.dayOfMonth).apply {
    datePicker.minDate = now.toInstant().toEpochMilli()
    datePicker.maxDate = now.plus(ReminderPolicy.MAX_AHEAD).toInstant().toEpochMilli()
  }.show()
}

// ---- Referral card --------------------------------------------------------------------------

/** "Know another sole trader? Share SOLO AI": sits under the conversation and never blocks it. */
@Composable
fun ReferralCard(onShare: () -> Unit, onDismiss: () -> Unit) {
  Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Solo.Surface)
      .border(1.dp, Solo.Outline, RoundedCornerShape(20.dp)).padding(start = 16.dp, top = 8.dp, end = 4.dp, bottom = 8.dp)
      .testTag("referral"),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text("Know another sole trader?", style = MaterialTheme.typography.titleSmall, color = Solo.Text, modifier = Modifier.weight(1f))
      IconButton(onClick = onDismiss, modifier = Modifier.testTag("referral-dismiss")) {
        Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = Solo.Steel)
      }
    }
    Text("If SOLO AI is useful to you, share it with someone who runs their own business.",
      style = MaterialTheme.typography.bodySmall, color = Solo.TextMuted, modifier = Modifier.padding(end = 12.dp))
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Button(onClick = onShare, colors = ButtonDefaults.buttonColors(containerColor = Solo.Gold, contentColor = Solo.OnGold),
        shape = RoundedCornerShape(14.dp), modifier = Modifier.testTag("referral-share")) {
        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Share SOLO AI")
      }
      TextButton(onClick = onDismiss) { Text("Not now", color = Solo.TextMuted) }
    }
  }
}

fun shareReferral(context: Context) {
  val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, ReferralPolicy.SHARE_TEXT)
  context.startActivity(Intent.createChooser(send, "Share SOLO AI").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

// ---- Attachments (behind FeatureFlags.attachments) ------------------------------------------

/** The chosen photo or file, above the message box, with a button to remove it. */
@Composable
fun AttachmentChip(a: Attachment, onRemove: () -> Unit) {
  Row(
    Modifier.padding(bottom = 6.dp).clip(RoundedCornerShape(14.dp)).background(Solo.Surface)
      .border(1.dp, Solo.Outline, RoundedCornerShape(14.dp)).padding(start = 12.dp).testTag("attachment-chip"),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(if (a.isImage) Icons.Outlined.Image else Icons.Outlined.Description, contentDescription = null, tint = Solo.Gold, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(8.dp))
    Text(AttachmentPolicy.label(a), style = MaterialTheme.typography.labelMedium, color = Solo.Text, maxLines = 1)
    IconButton(onClick = onRemove) { Icon(Icons.Rounded.Close, contentDescription = "Remove attachment", tint = Solo.Steel) }
  }
}

/** Reads a picked file's name, type and size (never its contents). */
fun describeAttachment(context: Context, uri: Uri): Attachment {
  var name = "Attachment"
  var size = -1L
  try {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
      if (c.moveToFirst()) {
        c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) ?: name }
        c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
      }
    }
  } catch (e: Exception) { /* keep the defaults */ }
  return Attachment(uri.toString(), name, context.contentResolver.getType(uri) ?: "application/octet-stream", size)
}

// ---- Export ---------------------------------------------------------------------------------

enum class ExportKind { TEXT, EMAIL, PDF_SHARE, PDF_SAVE }

/** Share the conversation as plain text with any app. */
fun shareChatText(context: Context, title: String, text: String) {
  val send = Intent(Intent.ACTION_SEND).setType("text/plain")
    .putExtra(Intent.EXTRA_SUBJECT, "SOLO AI: $title").putExtra(Intent.EXTRA_TEXT, text)
  context.startActivity(Intent.createChooser(send, "Share conversation").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Opens an email app with the conversation as the message. False when there is no email app. */
fun emailChat(context: Context, title: String, text: String): Boolean {
  val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
    .putExtra(Intent.EXTRA_SUBJECT, "SOLO AI: $title").putExtra(Intent.EXTRA_TEXT, text)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  return try { context.startActivity(mail); true } catch (e: android.content.ActivityNotFoundException) { false }
}

/** Writes the PDF to the app's cache and opens the share sheet for it. IO work happens on the caller's thread. */
fun pdfForSharing(context: Context, title: String, text: String): Uri {
  val file = ChatExport.writePdfFile(File(context.cacheDir, "exports"), ChatExport.fileName(title, Date(), "pdf"), text)
  return FileProvider.getUriForFile(context, context.packageName + ".exports", file)
}

fun sharePdf(context: Context, uri: Uri) {
  val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  send.clipData = ClipData.newRawUri("SOLO AI conversation", uri)
  context.startActivity(Intent.createChooser(send, "Share conversation as PDF")
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
}

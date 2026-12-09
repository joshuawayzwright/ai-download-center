package au.com.thesoloserviceprovider.solo

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * "Remind me" on a message: a local notification at the time the user picks. Everything stays
 * on the phone: the reminder is scheduled with WorkManager (inexact, so no exact-alarm
 * permission), and its text never leaves the device.
 */
object ReminderPolicy {
  /** Reminders are for follow-ups, not calendars: up to a year ahead. */
  val MAX_AHEAD: Duration = Duration.ofDays(365)
  /** Anything sooner than this is too soon to be worth a reminder. */
  val MIN_AHEAD: Duration = Duration.ofMinutes(1)
  const val MAX_TEXT = 200
  private val MORNING: LocalTime = LocalTime.of(8, 0)

  enum class Preset(val label: String) {
    IN_1_HOUR("In 1 hour"),
    IN_3_HOURS("In 3 hours"),
    TOMORROW_MORNING("Tomorrow at 8 am"),
    NEXT_MONDAY("Next Monday at 8 am"),
  }

  /** When a preset fires, from [now] in the phone's time zone. */
  fun timeFor(preset: Preset, now: ZonedDateTime): ZonedDateTime = when (preset) {
    Preset.IN_1_HOUR -> now.plusHours(1)
    Preset.IN_3_HOURS -> now.plusHours(3)
    Preset.TOMORROW_MORNING -> now.toLocalDate().plusDays(1).atTime(MORNING).atZone(now.zone)
    Preset.NEXT_MONDAY -> now.toLocalDate().with(TemporalAdjusters.next(DayOfWeek.MONDAY)).atTime(MORNING).atZone(now.zone)
  }

  /** Why [at] can't be used, or null when it can. */
  fun problem(at: Instant, now: Instant): String? {
    val ahead = Duration.between(now, at)
    return when {
      ahead < MIN_AHEAD -> "Pick a time in the future."
      ahead > MAX_AHEAD -> "Pick a time within the next year."
      else -> null
    }
  }

  /** How long WorkManager waits, or null when [at] isn't allowed. */
  fun delay(at: Instant, now: Instant): Duration? = if (problem(at, now) == null) Duration.between(now, at) else null

  /** The notification text: the message as plain text, on one line, cut short. */
  fun text(message: String): String {
    val plain = MarkdownText.plain(message).replace(Regex("\\s+"), " ").trim()
    return when {
      plain.isEmpty() -> "Follow up on your SOLO AI conversation."
      plain.length <= MAX_TEXT -> plain
      else -> plain.take(MAX_TEXT - 1).trimEnd() + "…"
    }
  }

  /** "Reminder set for Tue 9 Dec, 8:00 am" */
  fun confirmation(at: ZonedDateTime, locale: java.util.Locale = java.util.Locale.getDefault()): String =
    "Reminder set for " + java.time.format.DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", locale).format(at)

  /** Notifications need the user's permission on Android 13 and later. */
  fun needsPermission(sdk: Int): Boolean = sdk >= 33

  fun zone(): ZoneId = ZoneId.systemDefault()
}

/** Schedules, and cancels, reminder notifications with WorkManager. */
object Reminders {
  const val TAG = "solo-reminder"
  const val CHANNEL = "reminders"
  const val KEY_TEXT = "text"
  const val KEY_THREAD = "thread"

  /** Schedules a reminder. Returns its id, or null when [at] isn't allowed. */
  fun schedule(context: Context, at: Instant, message: String, threadId: String?, now: Instant = Instant.now()): String? {
    val wait = ReminderPolicy.delay(at, now) ?: return null
    val id = UUID.randomUUID().toString()
    val request = OneTimeWorkRequestBuilder<ReminderWorker>()
      .setInitialDelay(wait.toMillis(), TimeUnit.MILLISECONDS)
      .setInputData(workDataOf(KEY_TEXT to ReminderPolicy.text(message), KEY_THREAD to threadId))
      .addTag(TAG)
      .build()
    WorkManager.getInstance(context).enqueueUniqueWork("$TAG-$id", ExistingWorkPolicy.REPLACE, request)
    return id
  }

  fun cancelAll(context: Context) {
    WorkManager.getInstance(context).cancelAllWorkByTag(TAG)
  }

  fun canNotify(context: Context): Boolean =
    (!ReminderPolicy.needsPermission(Build.VERSION.SDK_INT) ||
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
      NotificationManagerCompat.from(context).areNotificationsEnabled()

  fun ensureChannel(context: Context) {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (manager.getNotificationChannel(CHANNEL) != null) return
    manager.createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
      description = "Follow-up reminders you set on a message in SOLO AI."
    })
  }

  /** Shows the reminder. Does nothing if notifications are off for SOLO AI. */
  fun show(context: Context, text: String, threadId: String?) {
    if (!canNotify(context)) return
    ensureChannel(context)
    val open = Intent(context, MainActivity::class.java)
      .setAction(LaunchRequest.ACTION_OPEN_THREAD)
      .putExtra(LaunchRequest.EXTRA_THREAD, threadId)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    val tap = PendingIntent.getActivity(context, text.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val notification = NotificationCompat.Builder(context, CHANNEL)
      .setSmallIcon(R.drawable.ic_stat_reminder)
      .setContentTitle("Reminder from SOLO AI")
      .setContentText(text)
      .setStyle(NotificationCompat.BigTextStyle().bigText(text))
      .setContentIntent(tap)
      .setAutoCancel(true)
      .setCategory(NotificationCompat.CATEGORY_REMINDER)
      .build()
    try {
      NotificationManagerCompat.from(context).notify(UUID.randomUUID().hashCode(), notification)
    } catch (e: SecurityException) {
      // Permission withdrawn since the check: nothing to show.
    }
  }
}

/** Runs when a reminder is due and shows its notification. */
class ReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
  override fun doWork(): Result {
    Reminders.show(applicationContext, inputData.getString(Reminders.KEY_TEXT) ?: ReminderPolicy.text(""),
      inputData.getString(Reminders.KEY_THREAD))
    return Result.success()
  }
}

package au.com.thesoloserviceprovider.solo

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReminderPolicyTest {
  private val zone = ZoneId.of("Australia/Sydney")
  // Tuesday 8 December 2026, 3:30 pm in Sydney.
  private val now = ZonedDateTime.of(2026, 12, 8, 15, 30, 0, 0, zone)
  private val context: Context get() = ApplicationProvider.getApplicationContext()

  @Before fun workManager() {
    WorkManagerTestInitHelper.initializeTestWorkManager(context,
      Configuration.Builder().setExecutor(SynchronousExecutor()).build())
  }

  @Test fun presets() {
    assertEquals(now.plusHours(1), ReminderPolicy.timeFor(ReminderPolicy.Preset.IN_1_HOUR, now))
    assertEquals(now.plusHours(3), ReminderPolicy.timeFor(ReminderPolicy.Preset.IN_3_HOURS, now))
    assertEquals(ZonedDateTime.of(2026, 12, 9, 8, 0, 0, 0, zone), ReminderPolicy.timeFor(ReminderPolicy.Preset.TOMORROW_MORNING, now))
    assertEquals(ZonedDateTime.of(2026, 12, 14, 8, 0, 0, 0, zone), ReminderPolicy.timeFor(ReminderPolicy.Preset.NEXT_MONDAY, now))
    // On a Monday, "next Monday" is a week away.
    val monday = ZonedDateTime.of(2026, 12, 14, 9, 0, 0, 0, zone)
    assertEquals(ZonedDateTime.of(2026, 12, 21, 8, 0, 0, 0, zone), ReminderPolicy.timeFor(ReminderPolicy.Preset.NEXT_MONDAY, monday))
  }

  @Test fun onlyFutureTimesWithinAYear() {
    val t = now.toInstant()
    assertEquals("Pick a time in the future.", ReminderPolicy.problem(t.minusSeconds(60), t))
    assertEquals("Pick a time in the future.", ReminderPolicy.problem(t.plusSeconds(30), t))
    assertNull(ReminderPolicy.problem(t.plusSeconds(60), t))
    assertNull(ReminderPolicy.problem(t.plus(Duration.ofDays(365)), t))
    assertEquals("Pick a time within the next year.", ReminderPolicy.problem(t.plus(Duration.ofDays(366)), t))
    assertEquals(Duration.ofHours(2), ReminderPolicy.delay(t.plus(Duration.ofHours(2)), t))
    assertNull(ReminderPolicy.delay(t.minusSeconds(1), t))
  }

  @Test fun notificationTextIsPlainAndShort() {
    assertEquals("Call Sam about the quote", ReminderPolicy.text("**Call Sam**\n\nabout the   quote"))
    assertEquals("Follow up on your SOLO AI conversation.", ReminderPolicy.text("  "))
    val long = ReminderPolicy.text("word ".repeat(100))
    assertTrue(long.length <= ReminderPolicy.MAX_TEXT)
    assertTrue(long.endsWith("…"))
  }

  @Test fun confirmation() {
    assertEquals("Reminder set for Wed 9 Dec, 8:00 am",
      ReminderPolicy.confirmation(ZonedDateTime.of(2026, 12, 9, 8, 0, 0, 0, zone), Locale.forLanguageTag("en-AU")).replace(" ", " "))
  }

  @Test fun permissionOnlyOnAndroid13AndLater() {
    assertFalse(ReminderPolicy.needsPermission(32))
    assertTrue(ReminderPolicy.needsPermission(33))
  }

  @Test fun schedulesOneInexactWorkerWithTheDelay() {
    val t = Instant.parse("2026-12-08T04:30:00Z")
    val id = Reminders.schedule(context, t.plus(Duration.ofHours(3)), "**Chase** the invoice", "thread-1", now = t)
    assertNotNull(id)
    val infos = WorkManager.getInstance(context).getWorkInfosForUniqueWork("${Reminders.TAG}-$id").get()
    assertEquals(1, infos.size)
    val info = infos[0]
    assertEquals(WorkInfo.State.ENQUEUED, info.state)
    assertTrue(info.tags.contains(Reminders.TAG))
    assertEquals(Duration.ofHours(3).toMillis(), info.initialDelayMillis)
    // Cancelling all reminders cancels it.
    Reminders.cancelAll(context)
    assertEquals(WorkInfo.State.CANCELLED,
      WorkManager.getInstance(context).getWorkInfosForUniqueWork("${Reminders.TAG}-$id").get()[0].state)
  }

  @Test fun refusesATimeInThePast() {
    val t = Instant.parse("2026-12-08T04:30:00Z")
    assertNull(Reminders.schedule(context, t.minusSeconds(5), "x", null, now = t))
    assertTrue(WorkManager.getInstance(context).getWorkInfosByTag(Reminders.TAG).get().isEmpty())
  }

  @Test fun theWorkerShowsTheNotificationWhenDue() {
    shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    val t = Instant.now()
    val id = Reminders.schedule(context, t.plus(Duration.ofHours(1)), "Chase the invoice", "thread-1", now = t)!!
    val info = WorkManager.getInstance(context).getWorkInfosForUniqueWork("${Reminders.TAG}-$id").get()[0]
    WorkManagerTestInitHelper.getTestDriver(context)!!.setInitialDelayMet(info.id)
    val manager = shadowOf(context.getSystemService(android.app.NotificationManager::class.java))
    assertEquals(1, manager.allNotifications.size)
    val n = manager.allNotifications[0]
    assertEquals("Chase the invoice", n.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString())
    assertEquals(Reminders.CHANNEL, n.channelId)
  }
}

package au.com.thesoloserviceprovider.solo

import android.content.Intent
import android.provider.CalendarContract
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PhoneIntentsTest {
  @Test fun callOpensTheDiallerWithoutCalling() {
    val i = PhoneIntents.build("""{"kind":"call","to":"+61412345678"}""")!!
    assertEquals(Intent.ACTION_DIAL, i.action)
    assertEquals("tel:%2B61412345678", i.dataString)
  }

  @Test fun directionsOpenNavigation() {
    val i = PhoneIntents.build("""{"kind":"directions","destination":"12 Smith St, Robina QLD","mode":"cycling"}""")!!
    assertEquals(Intent.ACTION_VIEW, i.action)
    assertEquals("https://www.google.com/maps/dir/?api=1&destination=12%20Smith%20St%2C%20Robina%20QLD" +
      "&travelmode=bicycling&dir_action=navigate", i.dataString)
  }

  @Test fun emailOpensAnEmailAppFilledIn() {
    val i = PhoneIntents.build("""{"kind":"email","to":["jo@example.com"],"cc":["al@example.com"],"subject":"Quote","body":"Hi"}""")!!
    assertEquals(Intent.ACTION_SENDTO, i.action)
    assertEquals("mailto:", i.dataString)
    assertArrayEquals(arrayOf("jo@example.com"), i.getStringArrayExtra(Intent.EXTRA_EMAIL))
    assertArrayEquals(arrayOf("al@example.com"), i.getStringArrayExtra(Intent.EXTRA_CC))
    assertEquals("Quote", i.getStringExtra(Intent.EXTRA_SUBJECT))
    assertEquals("Hi", i.getStringExtra(Intent.EXTRA_TEXT))
  }

  @Test fun calendarUsesThePhonesTimeAndUtcForAllDay() {
    val brisbane = ZoneId.of("Australia/Brisbane")
    val timed = PhoneIntents.build("""{"kind":"calendar","title":"Quote","date":"2026-12-18","start":"09:30","end":"10:30",
      "location":"Robina","notes":"Bring samples"}""", brisbane)!!
    assertEquals(Intent.ACTION_INSERT, timed.action)
    assertEquals(CalendarContract.Events.CONTENT_URI, timed.data)
    assertEquals(1797550200000L, timed.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0)) // 2026-12-17T23:30Z
    assertEquals(1797553800000L, timed.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0))
    assertEquals("Robina", timed.getStringExtra(CalendarContract.Events.EVENT_LOCATION))
    assertEquals("Bring samples", timed.getStringExtra(CalendarContract.Events.DESCRIPTION))
    val allDay = PhoneIntents.build("""{"kind":"calendar","title":"Leave","date":"2026-12-24"}""", brisbane)!!
    assertTrue(allDay.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false))
    assertEquals(1798070400000L, allDay.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0)) // 2026-12-24T00:00Z
  }

  @Test fun unknownOrBrokenCardsOpenNothing() {
    assertNull(PhoneIntents.build("""{"kind":"sms","to":"0412345678"}"""))
    assertNull(PhoneIntents.build("not json"))
    assertNull(PhoneIntents.build("""{"kind":"calendar","title":"X","date":"soon"}"""))
  }
}

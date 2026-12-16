package au.com.thesoloserviceprovider.solo

import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Builds the intent that opens one of the phone's own apps from a phone app card's checked
 * fields ({@link SoloApi#cleanOpen}). None of these needs a permission: the dialler, maps,
 * email and calendar apps open with the details filled in, and the user finishes there.
 */
object PhoneIntents {
  fun build(open: String, zone: ZoneId = ZoneId.systemDefault()): Intent? = try {
    val o = JSONObject(open)
    when (o.optString("kind")) {
      "call" -> Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(o.getString("to"))))
      "directions" -> Intent(Intent.ACTION_VIEW, directionsUri(o.getString("destination"), o.optString("mode", "driving")))
      "email" -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
        putExtra(Intent.EXTRA_EMAIL, list(o, "to"))
        list(o, "cc").takeIf { it.isNotEmpty() }?.let { putExtra(Intent.EXTRA_CC, it) }
        putExtra(Intent.EXTRA_SUBJECT, o.optString("subject"))
        putExtra(Intent.EXTRA_TEXT, o.optString("body"))
      }
      "calendar" -> calendar(o, zone)
      else -> null
    }
  } catch (_: Exception) {
    null
  }

  /** Google's cross-platform directions link: opens Google Maps (or a browser) ready to navigate. */
  fun directionsUri(destination: String, mode: String): Uri = Uri.parse(
    "https://www.google.com/maps/dir/?api=1&destination=" + Uri.encode(destination) +
      "&travelmode=" + (if (mode == "cycling") "bicycling" else mode) + "&dir_action=navigate")

  /** Times are the user's local time on this phone; an all-day event uses UTC midnight, as Android expects. */
  fun calendar(o: JSONObject, zone: ZoneId): Intent {
    val date = LocalDate.parse(o.getString("date"))
    val start = o.optString("start")
    val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
      .putExtra(CalendarContract.Events.TITLE, o.getString("title"))
    if (start.isEmpty()) {
      intent.putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    } else {
      intent.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, date.atTime(LocalTime.parse(start)).atZone(zone).toInstant().toEpochMilli())
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME,
          date.atTime(LocalTime.parse(o.getString("end"))).atZone(zone).toInstant().toEpochMilli())
    }
    o.optString("location").takeIf { it.isNotEmpty() }?.let { intent.putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
    o.optString("notes").takeIf { it.isNotEmpty() }?.let { intent.putExtra(CalendarContract.Events.DESCRIPTION, it) }
    return intent
  }

  /** The app's name for the result line, and what the user does next. */
  fun describe(open: String): Pair<String, String> = when (runCatching { JSONObject(open).optString("kind") }.getOrDefault("")) {
    "call" -> "your phone app" to "Press call when you're ready."
    "directions" -> "directions" to "Drive safely."
    "email" -> "your email app" to "Check the email, then press send."
    "calendar" -> "your calendar" to "Check the booking, then press save."
    else -> "the app" to ""
  }

  private fun list(o: JSONObject, key: String): Array<String> {
    val a = o.optJSONArray(key) ?: return emptyArray()
    return Array(a.length()) { a.optString(it) }
  }
}

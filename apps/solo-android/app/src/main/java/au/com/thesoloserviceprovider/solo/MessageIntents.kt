package au.com.thesoloserviceprovider.solo

import android.content.Intent
import android.net.Uri

/** Builds the intent that opens a text message, ready to send, in the phone's own apps. */
object MessageIntents {
  /** The wa.me number: digits only, no + (WhatsApp needs the country code). */
  fun whatsappNumber(to: String): String = to.filter { it.isDigit() }

  fun whatsappUri(to: String, body: String): Uri =
    Uri.parse("https://wa.me/" + whatsappNumber(to) + "?text=" + Uri.encode(body))

  fun smsUri(to: String): Uri = Uri.parse("smsto:" + Uri.encode(to))

  fun build(to: String, body: String, channel: String?): Intent =
    if (channel == "whatsapp") Intent(Intent.ACTION_VIEW, whatsappUri(to, body))
    else Intent(Intent.ACTION_SENDTO, smsUri(to)).putExtra("sms_body", body)
}

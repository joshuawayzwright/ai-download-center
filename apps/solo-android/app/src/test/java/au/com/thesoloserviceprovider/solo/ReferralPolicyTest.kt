package au.com.thesoloserviceprovider.solo

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReferralPolicyTest {
  private val day = 24L * 60 * 60 * 1000
  private val now = 1_800_000_000_000L

  @Test fun notBeforeFiveSuccessfulChats() {
    var r = ReferralPolicy.Record()
    repeat(4) { r = ReferralPolicy.afterChat(r) }
    assertFalse(ReferralPolicy.shouldShow(r, now, busy = false))
    r = ReferralPolicy.afterChat(r)
    assertEquals(5, r.chats)
    assertTrue(ReferralPolicy.shouldShow(r, now, busy = false))
  }

  @Test fun atMostOnceEveryThirtyDays() {
    val shown = ReferralPolicy.Record(chats = 12, lastShownMs = now)
    assertFalse(ReferralPolicy.shouldShow(shown, now + 29 * day, busy = false))
    assertFalse(ReferralPolicy.shouldShow(shown, now + 30 * day - 1, busy = false))
    assertTrue(ReferralPolicy.shouldShow(shown, now + 30 * day, busy = false))
  }

  @Test fun neverWhileBusy() {
    assertFalse(ReferralPolicy.shouldShow(ReferralPolicy.Record(chats = 50), now, busy = true))
  }

  @Test fun sharesThePlayLinkWithNoRewards() {
    assertEquals("https://play.google.com/store/apps/details?id=au.com.thesoloserviceprovider.solo", ReferralPolicy.PLAY_LINK)
    assertTrue(ReferralPolicy.SHARE_TEXT.endsWith(ReferralPolicy.PLAY_LINK))
    for (word in listOf("reward", "credit", "discount", "earn")) assertFalse(ReferralPolicy.SHARE_TEXT.lowercase().contains(word))
  }

  @Test fun theStoreKeepsTheRecord() {
    val prefs = RuntimeEnvironment.getApplication().getSharedPreferences(ReferralStore.FILE, Context.MODE_PRIVATE)
    prefs.edit().clear().commit()
    val store = ReferralStore(prefs)
    assertEquals(ReferralPolicy.Record(), store.load())
    store.save(ReferralPolicy.Record(chats = 6, lastShownMs = now))
    assertEquals(ReferralPolicy.Record(chats = 6, lastShownMs = now), ReferralStore(prefs).load())
  }
}

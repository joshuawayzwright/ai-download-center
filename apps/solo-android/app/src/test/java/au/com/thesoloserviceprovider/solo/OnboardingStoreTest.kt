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
class OnboardingStoreTest {
  private fun prefs() = RuntimeEnvironment.getApplication().getSharedPreferences(OnboardingStore.FILE, Context.MODE_PRIVATE)

  @Test fun showsOnceThenNeverAgain() {
    prefs().edit().clear().commit()
    val first = OnboardingStore(prefs())
    assertTrue(first.shouldShow)
    first.markDone()
    assertFalse(first.shouldShow)
    // A fresh start of the app reads the same answer.
    assertFalse(OnboardingStore(prefs()).shouldShow)
  }

  @Test fun hasThreePagesAndExamples() {
    assertEquals(3, Onboarding.PAGES.size)
    assertTrue(Onboarding.PAGES.last().examples.isNotEmpty())
    assertTrue(Onboarding.PAGES.all { it.title.isNotBlank() && it.body.isNotBlank() })
  }
}

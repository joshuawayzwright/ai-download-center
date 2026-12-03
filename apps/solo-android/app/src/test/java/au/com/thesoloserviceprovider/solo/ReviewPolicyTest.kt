package au.com.thesoloserviceprovider.solo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewPolicyTest {
  private val day = 24L * 60 * 60 * 1000
  private val start = 1_800_000_000_000L

  private fun ready(lastAsked: Long = 0) =
    ReviewPolicy.Record(goodMoments = ReviewPolicy.MIN_GOOD_MOMENTS, firstUseMs = start, lastAskedMs = lastAsked)

  @Test fun countsGoodMomentsAndKeepsTheFirstDay() {
    var r = ReviewPolicy.Record()
    r = ReviewPolicy.afterGoodMoment(r, start)
    r = ReviewPolicy.afterGoodMoment(r, start + day)
    assertEquals(2, r.goodMoments)
    assertEquals(start, r.firstUseMs)
  }

  @Test fun asksOnceTheUserHasUsedSoloEnough() {
    assertTrue(ReviewPolicy.shouldAsk(ready(), start + 3 * day, reportedThisSession = false, busy = false))
  }

  @Test fun waitsForEnoughGoodMoments() {
    val r = ready().copy(goodMoments = ReviewPolicy.MIN_GOOD_MOMENTS - 1)
    assertFalse(ReviewPolicy.shouldAsk(r, start + 30 * day, reportedThisSession = false, busy = false))
  }

  @Test fun waitsThreeDaysAfterFirstUse() {
    assertFalse(ReviewPolicy.shouldAsk(ready(), start + 3 * day - 1, reportedThisSession = false, busy = false))
  }

  @Test fun neverAsksAfterAReportOrWhileBusy() {
    assertFalse(ReviewPolicy.shouldAsk(ready(), start + 10 * day, reportedThisSession = true, busy = false))
    assertFalse(ReviewPolicy.shouldAsk(ready(), start + 10 * day, reportedThisSession = false, busy = true))
  }

  @Test fun asksAgainOnlyAfter120Days() {
    val asked = start + 5 * day
    assertFalse(ReviewPolicy.shouldAsk(ready(asked), asked + 119 * day, reportedThisSession = false, busy = false))
    assertTrue(ReviewPolicy.shouldAsk(ready(asked), asked + 120 * day, reportedThisSession = false, busy = false))
  }
}

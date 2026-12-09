package au.com.thesoloserviceprovider.solo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class GstTest {
  private fun d(s: String) = BigDecimal(s)

  @Test fun addsTenPercent() {
    val r = Gst.add(d("100"))
    assertEquals(d("100.00"), r.exGst)
    assertEquals(d("10.00"), r.gst)
    assertEquals(d("110.00"), r.incGst)
  }

  @Test fun removesOneEleventh() {
    val r = Gst.remove(d("110"))
    assertEquals(d("100.00"), r.exGst)
    assertEquals(d("10.00"), r.gst)
    assertEquals(d("110.00"), r.incGst)
  }

  @Test fun roundsToTheCentHalfUp() {
    // 10% of 0.05 is 0.005, which rounds up to 0.01.
    assertEquals(d("0.01"), Gst.add(d("0.05")).gst)
    // 1/11 of 100 is 9.0909..., 9.09.
    val r = Gst.remove(d("100"))
    assertEquals(d("9.09"), r.gst)
    assertEquals(d("90.91"), r.exGst)
    // An amount typed with more than two decimals is rounded first.
    assertEquals(d("12.35"), Gst.add(d("12.345")).exGst)
  }

  @Test fun theFiguresAlwaysAddUp() {
    for (cents in listOf(1, 7, 99, 101, 12345, 99999, 1234567)) {
      val amount = BigDecimal(cents).movePointLeft(2)
      for (mode in Gst.Mode.entries) {
        val r = Gst.calculate(mode, amount)
        assertEquals("$mode $amount", r.incGst, r.exGst + r.gst)
      }
    }
  }

  @Test fun zeroIsZero() {
    assertEquals(d("0.00"), Gst.add(BigDecimal.ZERO).incGst)
    assertEquals(d("0.00"), Gst.remove(BigDecimal.ZERO).gst)
  }

  @Test fun parsesWhatPeopleType() {
    assertEquals(d("1234.5"), Gst.parse("$1,234.5"))
    assertEquals(d("850"), Gst.parse(" 850 "))
    assertEquals(d("0.5"), Gst.parse(".5"))
    assertEquals(d("12."), Gst.parse("12."))
    assertNull(Gst.parse(""))
    assertNull(Gst.parse("."))
    assertNull(Gst.parse("-5"))
    assertNull(Gst.parse("abc"))
    assertNull(Gst.parse("1.2.3"))
    assertNull(Gst.parse("1000000000.01"))
  }

  @Test fun formatsAsDollars() {
    assertEquals("$1,234.50", Gst.format(d("1234.5")))
    assertEquals("$0.00", Gst.format(BigDecimal.ZERO))
    assertEquals("$1,000,000,000.00", Gst.format(Gst.MAX))
  }
}

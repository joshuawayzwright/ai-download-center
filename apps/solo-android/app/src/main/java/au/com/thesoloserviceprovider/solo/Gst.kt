package au.com.thesoloserviceprovider.solo

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Australian GST (10%), worked out on the phone. Amounts are rounded to the cent, half up,
 * which is how the ATO rounds GST on a tax invoice. The GST is rounded first and the other
 * figure is worked out from it, so the ex-GST amount plus the GST always equals the total.
 */
object Gst {
  val RATE: BigDecimal = BigDecimal("0.10")
  /** The largest amount accepted: $1 billion. */
  val MAX: BigDecimal = BigDecimal("1000000000")

  enum class Mode { ADD, REMOVE }

  data class Result(val exGst: BigDecimal, val gst: BigDecimal, val incGst: BigDecimal)

  /** [amount] excludes GST: add 10%. */
  fun add(amount: BigDecimal): Result {
    val ex = cents(amount)
    val gst = cents(ex * RATE)
    return Result(ex, gst, ex + gst)
  }

  /** [amount] includes GST: the GST is 1/11 of it. */
  fun remove(amount: BigDecimal): Result {
    val inc = cents(amount)
    val gst = inc.divide(BigDecimal(11), 2, RoundingMode.HALF_UP)
    return Result(inc - gst, gst, inc)
  }

  fun calculate(mode: Mode, amount: BigDecimal): Result = if (mode == Mode.ADD) add(amount) else remove(amount)

  /**
   * Reads what the user typed: digits with an optional decimal point, and optionally a
   * leading "$", spaces or thousands commas. Null when it isn't an amount from 0 to [MAX].
   */
  fun parse(input: String): BigDecimal? {
    val cleaned = input.trim().removePrefix("$").replace(",", "").replace(" ", "")
    if (cleaned.isEmpty() || !Regex("""\d*(\.\d*)?""").matches(cleaned) || cleaned == ".") return null
    val value = try { BigDecimal(cleaned) } catch (e: NumberFormatException) { return null }
    return if (value.signum() < 0 || value > MAX) null else value
  }

  /** "$1,234.50" */
  fun format(amount: BigDecimal): String {
    val fmt = java.text.DecimalFormat("#,##0.00", java.text.DecimalFormatSymbols(java.util.Locale.ROOT))
    return "$" + fmt.format(cents(amount))
  }

  private fun cents(v: BigDecimal): BigDecimal = v.setScale(2, RoundingMode.HALF_UP)
}

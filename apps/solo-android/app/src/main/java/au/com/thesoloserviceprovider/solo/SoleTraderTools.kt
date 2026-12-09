package au.com.thesoloserviceprovider.solo

/**
 * Sole-trader tools: templates that write a chat prompt from a few details. Nothing new is
 * sent anywhere: the prompt goes into the message box, the user checks it, and it is sent
 * through the normal SOLO chat like any other message.
 */
enum class ToolTemplate(
  val key: String,
  val title: String,
  val summary: String,
  val fields: List<ToolField>,
  /** The instructions; the user's details follow them. */
  private val ask: String,
) {
  QUOTE(
    "quote", "Quote writer", "A clear quote you can send to a client",
    listOf(
      ToolField("client", "Client name", "e.g. Sam Lee"),
      ToolField("job", "The job", "e.g. Repaint a 3 x 4 m bathroom ceiling and walls", multiline = true),
      ToolField("price", "Price", "e.g. $850 including GST"),
      ToolField("terms", "Timing and terms", "e.g. Can start next week, 50% deposit"),
    ),
    "Write a clear, professional quote I can send to a client. Include the scope of work, what is " +
      "included and not included, the price (say whether it includes GST), payment terms and how long " +
      "the quote is valid for. Use plain Australian English. Put anything I haven't given you in " +
      "[square brackets] so I can fill it in.",
  ),
  INVOICE(
    "invoice", "Invoice wording", "Line items and a polite payment note",
    listOf(
      ToolField("client", "Client name", "e.g. Sam Lee"),
      ToolField("work", "Work done", "e.g. Bathroom repaint, 2 days, materials", multiline = true),
      ToolField("amount", "Amount", "e.g. $850 including GST"),
      ToolField("due", "Payment due", "e.g. 14 days"),
    ),
    "Write the wording for a tax invoice: short line-item descriptions for the work, a GST line, and a " +
      "polite note about payment terms and how to pay. Don't make up an ABN, bank details or invoice " +
      "number: leave them as [square brackets] for me to fill in.",
  ),
  FOLLOW_UP(
    "follow_up", "Follow-up message", "Chase a quote, a reply or a payment",
    listOf(
      ToolField("who", "Who it's to", "e.g. Sam Lee"),
      ToolField("about", "What it's about", "e.g. The quote I sent last Tuesday"),
      ToolField("channel", "Email or text message", "e.g. Text message"),
    ),
    "Write a short, friendly and professional follow-up message. Keep it brief, make it easy to reply, " +
      "and don't sound pushy. If it's a text message, keep it under 300 characters.",
  ),
  JOB_NOTES(
    "job_notes", "Job notes summary", "Turn rough or spoken notes into tidy job notes",
    listOf(ToolField("notes", "Your notes", "Type or dictate what happened on the job", multiline = true)),
    "Turn my rough job notes into tidy job notes with these headings: Job, Work done, Materials used, " +
      "Time spent, Follow-up actions, Questions for the client. Use short bullet points. Only use what " +
      "is in my notes: don't invent details, and leave a heading out if there's nothing for it.",
  );

  /**
   * The prompt for these details. Blank details are left out. The result always fits in one
   * message ([Conversation.MAX_CHARS]): long details are cut short to fit.
   */
  fun prompt(values: Map<String, String>): String {
    val details = fields.mapNotNull { f ->
      values[f.key]?.trim()?.takeIf { it.isNotEmpty() }?.let { f.label to it }
    }
    if (details.isEmpty()) return ask
    val head = "$ask\n\n"
    val budget = Conversation.MAX_CHARS - head.length
    val lines = details.joinToString("\n") { (label, value) -> "$label: $value" }
    return head + if (lines.length <= budget) lines else lines.take(budget - 1).trimEnd() + "…"
  }

  /** True when at least one detail has been given. */
  fun hasDetails(values: Map<String, String>): Boolean = fields.any { !values[it.key].isNullOrBlank() }

  companion object {
    fun fromKey(key: String?): ToolTemplate? = entries.firstOrNull { it.key == key }
  }
}

data class ToolField(val key: String, val label: String, val hint: String, val multiline: Boolean = false)

/** Example prompts on the empty chat screen. A tap puts one in the message box; nothing is sent. */
object ExamplePrompts {
  val ALL = listOf(
    "Write a quote for a bathroom repaint",
    "Draft a polite reminder for an unpaid invoice",
    "How much GST is in $550?",
    "Plan tomorrow's jobs around a 2 pm meeting",
    "Reply to a customer asking for a discount",
  )
}

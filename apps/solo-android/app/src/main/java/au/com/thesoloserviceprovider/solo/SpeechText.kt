package au.com.thesoloserviceprovider.solo

/**
 * Turns a formatted SOLO reply into what a person would say out loud. Markdown symbols, emoji and
 * citation markers like [1] are dropped, links become "the link in the chat", code blocks become
 * one sentence pointing to the chat, and headings and list items are read as full sentences.
 * Pure and side-effect free, so it can be unit tested.
 */
object SpeechText {
  const val CODE = "I've put the code in the chat."
  const val LINK = "the link in the chat"

  private val FENCE = Regex("```[\\s\\S]*?(```|$)")
  private val LINK_MD = Regex("!?\\[([^\\]]*)]\\((?:[^()]|\\([^)]*\\))*\\)")
  private val URL = Regex("(?i)\\b(?:https?://|www\\.)[^\\s<>()\\[\\]]*[^\\s<>()\\[\\].,;:!?'\"]")
  private val CITATION = Regex("\\s?\\[(?:\\^?\\d+(?:\\s*[,–-]\\s*\\d+)*)]")
  private val HEADING = Regex("^#{1,6}\\s+")
  private val BULLET = Regex("^(?:[-*+•]|\\d{1,3}[.)])\\s+")
  private val QUOTE = Regex("^>+\\s?")
  private val RULE = Regex("^(?:[-*_]\\s*){3,}$")
  private val TABLE_RULE = Regex("^\\|?\\s*:?-{2,}:?\\s*(?:\\|\\s*:?-{2,}:?\\s*)*\\|?$")
  private val BOLD = Regex("(\\*\\*|__)(.+?)\\1")
  private val ITALIC = Regex("(?<![\\w*])([*_])(?!\\s)(.+?)(?<!\\s)\\1(?![\\w*])")
  private val STRIKE = Regex("~~(.+?)~~")
  private val INLINE_CODE = Regex("`([^`]*)`")
  // Emoji and pictographs, dingbats, flags, keycaps, variation selectors and joiners.
  private val EMOJI = Regex(
    "[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{2B00}-\\x{2BFF}\\x{2300}-\\x{23FF}" +
      "\\x{FE00}-\\x{FE0F}\\x{200D}\\x{20E3}\\x{E0020}-\\x{E007F}\\x{1F1E6}-\\x{1F1FF}]"
  )
  private val ENDS_SENTENCE = Regex("[.!?:;…]$")

  fun clean(source: String): String {
    var text = source.replace("\r\n", "\n")
    // A run of code blocks becomes one sentence, on its own line.
    text = FENCE.replace(text) { "\n\u0000\n" }
    val sentences = ArrayList<String>()
    for (raw in text.split('\n')) {
      var line = raw.trim()
      if (line == "\u0000") {
        if (sentences.lastOrNull() != CODE) sentences += CODE
        continue
      }
      if (line.isEmpty() || RULE.matches(line) || TABLE_RULE.matches(line)) continue
      line = line.replace(HEADING, "").replace(QUOTE, "").replace(BULLET, "")
      if (line.startsWith('|') || line.endsWith('|')) {
        line = line.trim('|').split('|').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ")
      }
      line = inline(line)
      if (line.isEmpty()) continue
      // Each line (a heading, a list item, a table row) is read as a sentence, so the voice pauses.
      if (!ENDS_SENTENCE.containsMatchIn(line)) line += "."
      sentences += line
    }
    return sentences.joinToString(" ")
      .replace(Regex("\\s+([.,!?;:])"), "$1")
      .replace(Regex("([.!?])\\.+"), "$1")
      .replace(Regex("\\s{2,}"), " ")
      .trim()
  }

  // Written shorthand that text-to-speech reads awkwardly ("A dollar", "slash hr"), said the way a person would.
  private val SAYINGS = listOf(
    Regex("\\bA\\$(?=\\d)") to "$",
    Regex("(?i)(?<=\\d)\\s*/\\s*(?:hr|hour)\\b") to " an hour",
    Regex("(?i)(?<=\\d)\\s*/\\s*day\\b") to " a day",
    Regex("(?i)(?<=\\d)\\s*/\\s*(?:wk|week)\\b") to " a week",
    Regex("(?i)(?<=\\d)\\s*/\\s*(?:mo|mth|month)\\b") to " a month",
    Regex("(?i)\\be\\.g\\.(?=\\s|,|$)") to "for example",
    Regex("(?i)\\bi\\.e\\.(?=\\s|,|$)") to "that is",
    Regex("(?i)\\bapprox\\.(?=\\s)") to "about",
    Regex("(?i)\\binc(?:l)?\\.?\\s+GST\\b") to "including GST",
    Regex("(?i)\\betc\\.") to "and so on",
  )

  fun say(text: String): String = SAYINGS.fold(text) { s, (pattern, spoken) -> pattern.replace(s, Regex.escapeReplacement(spoken)) }

  private fun inline(line: String): String {
    var s = line
    s = LINK_MD.replace(s) { m -> m.groupValues[1].takeIf { it.isNotBlank() && !URL.matches(it) } ?: LINK }
    s = URL.replace(s, LINK)
    s = CITATION.replace(s, "")
    s = INLINE_CODE.replace(s) { it.groupValues[1] }
    s = BOLD.replace(s) { it.groupValues[2] }
    s = STRIKE.replace(s) { it.groupValues[1] }
    s = ITALIC.replace(s) { it.groupValues[2] }
    s = EMOJI.replace(s, "")
    s = s.replace("→", " to ").replace("&", " and ")
    s = say(s)
    // Stray markdown symbols that are never spoken.
    s = s.replace(Regex("[*#`|~^<>]"), " ")
    return s.replace(Regex("\\s{2,}"), " ").trim()
  }
}

package au.com.thesoloserviceprovider.solo

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Saves conversations as JSON in the app's private storage. That storage is protected by
 * Android's file-based encryption, excluded from backup and device transfer, and removed
 * on uninstall. Nothing here leaves the phone.
 */
class HistoryStore(private val file: File) {
  companion object {
    const val MAX_THREADS = 50
    const val MAX_MESSAGES_PER_THREAD = 200
  }

  @Synchronized
  fun load(): List<ChatThread> = try {
    if (!file.exists()) emptyList() else parse(file.readText())
  } catch (e: Exception) {
    emptyList() // A corrupt file must never crash the app.
  }

  @Synchronized
  fun save(threads: List<ChatThread>) {
    // Pinned conversations are never the ones dropped when there are too many.
    val trimmed = threads.sortedWith(compareByDescending<ChatThread> { it.pinned }.thenByDescending { it.updatedAt })
      .take(MAX_THREADS).sortedByDescending { it.updatedAt }
    val tmp = File(file.parentFile, file.name + ".tmp")
    tmp.writeText(encode(trimmed))
    if (!tmp.renameTo(file)) {
      file.delete()
      tmp.renameTo(file)
    }
  }

  @Synchronized
  fun clear() {
    file.delete()
  }

  internal fun encode(threads: List<ChatThread>): String {
    val array = JSONArray()
    for (t in threads) {
      val messages = JSONArray()
      for (m in t.messages.takeLast(MAX_MESSAGES_PER_THREAD)) {
        messages.put(JSONObject().apply {
          put("id", m.id); put("role", m.role.name); put("text", m.text); put("status", m.status.name)
          m.requestId?.let { put("requestId", it) }
          if (m.truncated) put("truncated", true)
          m.error?.let { put("error", it) }
          if (m.sources.isNotEmpty()) {
            val sources = JSONArray()
            for (src in m.sources) sources.put(JSONObject().put("title", src.title).put("url", src.url))
            put("sources", sources)
          }
          if (m.connectors.isNotEmpty()) put("connectors", JSONArray(m.connectors))
          if (m.actions.isNotEmpty()) {
            val actions = JSONArray()
            for (a in m.actions) actions.put(JSONObject().put("token", a.token).put("provider", a.provider)
              .put("title", a.title).put("lines", JSONArray(a.lines)).put("confirmLabel", a.confirmLabel)
              // A card that was mid-run when the app closed is shown as pending again; the server runs it once.
              .put("state", (if (a.state == ActionState.RUNNING) ActionState.PENDING else a.state).name)
              .apply {
                a.result?.let { put("result", it) }; a.url?.let { put("url", it) }
                // Saved in the server's email shape so it is re-checked on load like a fresh card.
                if (a.open != null) {
                  // Saved as the checked fields, re-checked on load like a fresh card.
                  put("open", JSONObject(a.open))
                } else if (a.messageTo != null && a.body != null) {
                  // Saved in the server's message shape, re-checked on load like a fresh card.
                  val name = a.lines.firstOrNull { it.startsWith("To: ") && it.endsWith(")") }
                    ?.removePrefix("To: ")?.substringBeforeLast(" (").orEmpty()
                  put("message", JSONObject().put("to", a.messageTo).put("channel", a.messageChannel ?: "sms")
                    .put("body", a.body).put("name", name))
                } else a.body?.let { body ->
                  fun field(prefix: String) = a.lines.firstOrNull { it.startsWith(prefix) }?.removePrefix(prefix)
                  val to = JSONArray(field("To: ")?.split(", ").orEmpty())
                  val cc = JSONArray(field("Cc: ")?.split(", ").orEmpty())
                  put("email", JSONObject().put("to", to).put("cc", cc).put("subject", field("Subject: ").orEmpty()).put("body", body))
                }
              })
            put("actions", actions)
          }
        })
      }
      val history = JSONArray()
      for (h in t.history) history.put(JSONObject().put("role", h.role).put("content", h.content))
      array.put(JSONObject().put("id", t.id).put("title", t.title).put("updatedAt", t.updatedAt)
        .put("messages", messages).put("history", history).apply { if (t.pinned) put("pinned", true) })
    }
    return JSONObject().put("version", 1).put("threads", array).toString()
  }

  /** Saved Confirm cards are re-checked on load, like replies from the server. */
  private fun parseActions(m: JSONObject): List<ActionCard> {
    val cards = SoloApi.parseActions(m)
    val saved = m.optJSONArray("actions") ?: return emptyList()
    return cards.mapIndexed { i, a ->
      val raw = (0 until saved.length()).map { saved.optJSONObject(it) }.firstOrNull { it?.optString("token") == a.token }
      val state = runCatching { ActionState.valueOf(raw?.optString("state", "PENDING") ?: "PENDING") }.getOrDefault(ActionState.PENDING)
      val url = raw?.optString("url")?.takeIf { SoloApi.isSafeSourceUrl(it) }
      ActionCard(a.token, a.provider, a.title, a.lines, a.confirmLabel, state,
        raw?.optString("result")?.ifEmpty { null }?.let { SoloApi.cleanLine(it, 300) }, url, body = a.body,
        messageTo = a.messageTo, messageChannel = a.messageChannel, open = a.open)
    }
  }

  /** Saved sources are re-checked on load; anything not a well-formed https link is dropped. */
  private fun parseSources(m: JSONObject): List<Source> =
    SoloApi.parseSources(m).map { Source(it.title, it.url) }

  internal fun parse(text: String): List<ChatThread> {
    val root = JSONObject(text)
    val array = root.optJSONArray("threads") ?: return emptyList()
    val out = ArrayList<ChatThread>()
    for (i in 0 until array.length()) {
      val t = array.getJSONObject(i)
      val msgs = t.getJSONArray("messages")
      val messages = (0 until msgs.length()).map { j ->
        val m = msgs.getJSONObject(j)
        ChatMessage(
          id = m.getString("id"),
          role = Role.valueOf(m.getString("role")),
          text = m.getString("text"),
          status = MessageStatus.valueOf(m.optString("status", "DONE")),
          requestId = m.optString("requestId").ifEmpty { null },
          truncated = m.optBoolean("truncated", false),
          error = m.optString("error").ifEmpty { null },
          sources = parseSources(m),
          connectors = SoloApi.parseConnectors(m),
          actions = parseActions(m),
        )
      }
      val h = t.getJSONArray("history")
      val history = (0 until h.length()).map { j ->
        val m = h.getJSONObject(j)
        Conversation.Message(m.getString("role"), m.getString("content"))
      }
      // "pinned" was added in 1.7.0; older saves don't have it and load unpinned.
      out += ChatThread(t.getString("id"), t.getString("title"), t.getLong("updatedAt"), messages, history,
        pinned = t.optBoolean("pinned", false))
    }
    return out
  }
}

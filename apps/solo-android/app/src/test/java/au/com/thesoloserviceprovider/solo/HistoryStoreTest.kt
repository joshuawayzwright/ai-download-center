package au.com.thesoloserviceprovider.solo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class HistoryStoreTest {
  private fun thread(id: String, at: Long) = ChatThread(
    id, "Title $id", at,
    listOf(
      ChatMessage("u$id", Role.USER, "Plan my week"),
      ChatMessage("s$id", Role.SOLO, "**Monday**", requestId = "3f9e2b1a-4c5d-4e6f-8a7b-9c0d1e2f3a4b", truncated = true),
      ChatMessage("f$id", Role.USER, "Not sent", MessageStatus.FAILED, error = "Offline"),
    ),
    listOf(Conversation.Message("user", "Plan my week"), Conversation.Message("assistant", "**Monday**")),
  )

  @Test fun roundTripsThreadsMessagesAndHistory() {
    val dir = Files.createTempDirectory("solo").toFile()
    val store = HistoryStore(File(dir, "conversations.json"))
    store.save(listOf(thread("a", 1), thread("b", 2)))
    val loaded = store.load()
    assertEquals(listOf("b", "a"), loaded.map { it.id })
    val m = loaded[0].messages
    assertEquals(MessageStatus.FAILED, m[2].status)
    assertEquals("Offline", m[2].error)
    assertTrue(m[1].truncated)
    assertEquals("assistant", loaded[0].history[1].role)
  }

  @Test fun roundTripsTextMessageCards() {
    val store = HistoryStore(File(Files.createTempDirectory("solo").toFile(), "c.json"))
    val card = ActionCard("v1.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", "phone_sms", "Text Sam",
      listOf("To: Sam (+61412345678)", "By: Text message"), "Open messages", body = "On my way.",
      messageTo = "+61412345678", messageChannel = "sms")
    store.save(listOf(ChatThread("t", "Text", 1, listOf(ChatMessage("m", Role.SOLO, "Here it is", actions = listOf(card))), emptyList())))
    val loaded = store.load()[0].messages[0].actions.single()
    assertEquals(card.lines, loaded.lines)
    assertEquals("On my way.", loaded.body)
    assertEquals("+61412345678", loaded.messageTo)
    assertEquals("sms", loaded.messageChannel)
  }

  @Test fun roundTripsPhoneAppCards() {
    val store = HistoryStore(File(Files.createTempDirectory("solo").toFile(), "c.json"))
    val open = """{"kind":"email","to":["jo@example.com"],"cc":[],"subject":"Quote","body":"Hi Jo"}"""
    val card = ActionCard("v1.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", "phone_email", "Email",
      listOf("To: jo@example.com", "Subject: Quote"), "Open email app", state = ActionState.DONE,
      result = "Opened your email app.", body = "Hi Jo", open = open)
    store.save(listOf(ChatThread("t", "Mail", 1, listOf(ChatMessage("m", Role.SOLO, "Here", actions = listOf(card))), emptyList())))
    val loaded = store.load()[0].messages[0].actions.single()
    assertEquals(card.lines, loaded.lines)
    assertEquals("Hi Jo", loaded.body)
    // Field order may differ after the round trip; the fields must not.
    val saved = org.json.JSONObject(loaded.open!!)
    assertEquals("email", saved.getString("kind"))
    assertEquals("jo@example.com", saved.getJSONArray("to").getString(0))
    assertEquals(0, saved.getJSONArray("cc").length())
    assertEquals("Quote", saved.getString("subject"))
    assertEquals("Hi Jo", saved.getString("body"))
    assertEquals(5, saved.length())
    assertEquals(ActionState.DONE, loaded.state)
  }

  @Test fun keepsOnlyTheNewestFiftyThreads() {
    val store = HistoryStore(File(Files.createTempDirectory("solo").toFile(), "c.json"))
    store.save((1..60).map { thread("t$it", it.toLong()) })
    val loaded = store.load()
    assertEquals(50, loaded.size)
    assertEquals("tt60", "t" + loaded.first().id)
  }

  @Test fun aCorruptFileNeverCrashes() {
    val file = File(Files.createTempDirectory("solo").toFile(), "c.json")
    file.writeText("{not json")
    assertEquals(emptyList<ChatThread>(), HistoryStore(file).load())
  }

  @Test fun roundTripsSourcesAndReadsOlderFilesWithoutThem() {
    val file = File(Files.createTempDirectory("solo").toFile(), "c.json")
    val store = HistoryStore(file)
    val withSources = ChatThread("s", "Rates", 5,
      listOf(ChatMessage("m", Role.SOLO, "The cash rate is…", sources = listOf(
        Source("RBA: Cash rate", "https://www.rba.gov.au/statistics/cash-rate/")))),
      emptyList())
    store.save(listOf(withSources))
    val loaded = store.load()[0].messages[0]
    assertEquals(1, loaded.sources.size)
    assertEquals("rba.gov.au", loaded.sources[0].site)

    // A 1.0 file has no "sources" key; a tampered file may hold unsafe links.
    file.writeText("""{"version":1,"threads":[{"id":"o","title":"Old","updatedAt":1,"history":[],
      "messages":[{"id":"a","role":"SOLO","text":"Hi","status":"DONE"},
                  {"id":"b","role":"SOLO","text":"Bad","status":"DONE","sources":[{"title":"x","url":"javascript:alert(1)"}]}]}]}""")
    val old = HistoryStore(file).load()[0].messages
    assertTrue(old[0].sources.isEmpty())
    assertTrue(old[1].sources.isEmpty())
  }

  @Test fun sourceShowsTheRealSiteForGoogleSearchRedirects() {
    val redirected = Source("rba.gov.au", "https://vertexaisearch.cloud.google.com/grounding-api-redirect/AUZIYQ")
    assertEquals("rba.gov.au", redirected.site)
    val direct = Source("Cash rate", "https://www.rba.gov.au/statistics/cash-rate/")
    assertEquals("rba.gov.au", direct.site)
  }

  @Test fun connectorNotesSurviveSaveAndLoad() {
    val m = ChatMessage("1", Role.SOLO, "Thursday is free.", connectors = listOf("google_calendar"))
    val thread = ChatThread("t", "Plan", 1L, listOf(m), emptyList())
    val store = HistoryStore(File("unused.json"))
    val loaded = store.parse(store.encode(listOf(thread)))
    assertEquals(listOf("google_calendar"), loaded[0].messages[0].connectors)
  }

  @Test fun confirmCardsSurviveSaveAndLoadAndARunningCardIsPendingAgain() {
    val token = "v1." + "A".repeat(40)
    val cards = listOf(
      ActionCard(token, "google_calendar", "Add to Google Calendar", listOf("Smith quote"), "Add booking", ActionState.RUNNING),
      ActionCard(token.replace('A', 'B'), "google_drive", "Create a Google Doc", listOf("Quote"), "Create Doc", ActionState.DONE,
        "Created it.", "https://docs.google.com/document/d/X"))
    val m = ChatMessage("1", Role.SOLO, "Tap Confirm.", actions = cards)
    val store = HistoryStore(File("unused.json"))
    val loaded = store.parse(store.encode(listOf(ChatThread("t", "Plan", 1L, listOf(m), emptyList()))))[0].messages[0].actions
    assertEquals(ActionState.PENDING, loaded[0].state)
    assertEquals(ActionState.DONE, loaded[1].state)
    assertEquals("https://docs.google.com/document/d/X", loaded[1].url)
    assertEquals("Created it.", loaded[1].result)
  }

  @Test fun aPinnedConversationStaysPinnedAfterSavingAndLoading() {
    val store = HistoryStore(File(Files.createTempDirectory("solo").toFile(), "c.json"))
    store.save(listOf(thread("a", 1).copy(pinned = true), thread("b", 2)))
    val loaded = store.load().associateBy { it.id }
    assertTrue(loaded.getValue("a").pinned)
    assertFalse(loaded.getValue("b").pinned)
    // Only pinned conversations carry the flag, so older app versions read the file unchanged.
    val json = store.encode(listOf(thread("b", 2)))
    assertFalse(json.contains("pinned"))
  }

  @Test fun conversationsSavedBeforePinningLoadUnpinned() {
    // Saved by SOLO AI 1.6.1: no "pinned" field.
    val old = """{"version":1,"threads":[{"id":"t1","title":"Quote for Sam","updatedAt":5,""" +
      """"messages":[{"id":"m1","role":"USER","text":"Hi","status":"DONE"}],"history":[{"role":"user","content":"Hi"}]}]}"""
    val file = File(Files.createTempDirectory("solo").toFile(), "c.json").apply { writeText(old) }
    val loaded = HistoryStore(file).load().single()
    assertEquals("Quote for Sam", loaded.title)
    assertFalse(loaded.pinned)
    assertEquals("Hi", loaded.messages.single().text)
  }

  @Test fun pinnedConversationsAreNeverTheOnesDroppedOverFifty() {
    val store = HistoryStore(File(Files.createTempDirectory("solo").toFile(), "c.json"))
    val oldPinned = thread("old", 0).copy(pinned = true)
    store.save(listOf(oldPinned) + (1..60).map { thread("t$it", it.toLong()) })
    val loaded = store.load()
    assertEquals(50, loaded.size)
    assertTrue(loaded.any { it.id == "old" && it.pinned })
    assertEquals("t60", loaded.first().id)
  }

  @Test fun pinnedComeFirstNewestFirstThenTheRestNewestFirst() {
    val threads = listOf(
      ThreadSummary("a", "A", 1, pinned = false),
      ThreadSummary("b", "B", 2, pinned = true),
      ThreadSummary("c", "C", 3, pinned = false),
      ThreadSummary("d", "D", 4, pinned = true),
    )
    assertEquals(listOf("d", "b"), ThreadOrder.pinned(threads).map { it.id })
    assertEquals(listOf("c", "a"), ThreadOrder.recent(threads).map { it.id })
  }
}

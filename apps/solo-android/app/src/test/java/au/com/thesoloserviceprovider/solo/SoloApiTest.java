package au.com.thesoloserviceprovider.solo;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;


public class SoloApiTest {
  private static final String ID = "3f9e2b1a-4c5d-4e6f-8a7b-9c0d1e2f3a4b";

  @Test public void readsReplyFieldNotAnswer() {
    SoloApi.Result r = SoloApi.interpret(200, "{\"reply\":\" Hello \",\"model\":\"m\",\"provider\":\"gemini\"}", null);
    assertTrue(r.ok);
    assertEquals("Hello", r.reply);
  }

  @Test public void obsoleteAnswerFieldIsNotTreatedAsAReply() {
    SoloApi.Result r = SoloApi.interpret(200, "{\"answer\":\"Hello\"}", null);
    assertFalse(r.ok);
    assertEquals("empty_reply", r.code);
  }

  @Test public void showsServerErrorTextAndCode() {
    SoloApi.Result r = SoloApi.interpret(503,
        "{\"error\":\"Customer conversations are not enabled yet.\",\"code\":\"customer_disabled\"}", null);
    assertFalse(r.ok);
    assertEquals("Customer conversations are not enabled yet.", r.error);
    assertEquals("customer_disabled", r.code);
    assertTrue(ServicePolicy.meansClosed(r));
  }

  @Test public void hostingNotFoundPageMeansNotDeployed() {
    SoloApi.Result r = SoloApi.interpret(404, "The page could not be found\n\nNOT_FOUND", null);
    assertFalse(r.ok);
    assertTrue(ServicePolicy.meansClosed(r));
  }

  @Test public void quotaErrorsIncludeRetryAfterAndStayRetryable() {
    SoloApi.Result r = SoloApi.interpret(429,
        "{\"error\":\"Your SOLO usage limit has been reached.\",\"code\":\"daily_limit\"}", "3600");
    assertEquals("Your SOLO usage limit has been reached. Try again in 1 hour.", r.error);
    assertFalse(ServicePolicy.meansClosed(r));
  }

  @Test public void providerFailuresAreRetryableNotClosed() {
    SoloApi.Result r = SoloApi.interpret(502, "{\"error\":\"Gemini provider unavailable\",\"upstreamStatus\":500}", null);
    assertFalse(ServicePolicy.meansClosed(r));
    assertEquals("Gemini provider unavailable", r.error);
  }

  @Test public void readsRemainingDailyUsage() {
    SoloApi.Result r = SoloApi.interpret(200, "{\"reply\":\"ok\",\"usage\":{\"remaining_daily\":4,\"daily_limit\":20}}", null);
    assertEquals(Integer.valueOf(4), r.remainingDaily);
    assertNull(SoloApi.interpret(200, "{\"reply\":\"ok\"}", null).remainingDaily);
  }

  // ---- Real HTTP round trip against a local server ----

  private TinyHttpServer server;

  @Before public void start() throws Exception {
    server = new TinyHttpServer(200, "application/json; charset=utf-8",
        "{\"reply\":\"Sure.\",\"provider\":\"gemini\",\"model\":\"gemini-3.5-flash-lite\"}");
  }

  @After public void stop() throws Exception { server.close(); }

  private String url() { return "http://127.0.0.1:" + server.port() + "/api/solo-chat"; }

  @Test public void sendsContractRequestWithBearerAndNoOrigin() throws Exception {
    SoloApi api = new SoloApi(url(), () -> "token-abc", "SOLOAI-Android/test");
    SoloApi.Result r = api.send(new Conversation().prepare("Plan my week", ID));
    assertTrue(r.ok);
    assertEquals("Sure.", r.reply);
    assertEquals("application/json", server.header("Content-Type").split(";")[0].trim());
    assertEquals("Bearer token-abc", server.header("Authorization"));
    assertNull(server.header("Origin"));
    JSONObject body = new JSONObject(server.lastBody);
    assertEquals("Plan my week", body.getJSONArray("messages").getJSONObject(0).getString("content"));
    assertEquals(ID, body.getString("requestId"));
  }

  @Test public void omitsAuthorizationWhenSignedOut() throws Exception {
    SoloApi api = new SoloApi(url(), () -> null, null);
    assertTrue(api.send(new Conversation().prepare("hi", ID)).ok);
    assertNull(server.header("Authorization"));
  }

  @Test public void probeSendsNoConversationText() {
    SoloApi api = new SoloApi(url(), () -> null, null);
    assertEquals(200, api.probe());
    assertEquals("{}", server.lastBody);
  }

  @Test public void unreachableServerIsReportedAsNetworkFailure() {
    SoloApi api = new SoloApi("http://127.0.0.1:1/api/solo-chat", () -> null, null);
    SoloApi.Result r = api.send(new Conversation.Request("{}", java.util.Collections.emptyList(), ID));
    assertFalse(r.ok);
    assertEquals("network", r.code);
    assertEquals(0, api.probe());
  }

  @Test public void nonJsonErrorBodyIsHandled() throws Exception {
    try (TinyHttpServer notFound = new TinyHttpServer(404, "text/plain", "The page could not be found")) {
      SoloApi api = new SoloApi("http://127.0.0.1:" + notFound.port() + "/api/solo-chat", () -> null, null);
      SoloApi.Result r = api.send(new Conversation().prepare("hi", ID));
      assertFalse(r.ok);
      assertEquals(404, r.status);
      assertEquals("SOLO AI chat isn't available on the server yet.", r.error);
    }
  }

  // ---- Streaming ----

  private static String sse(String... events) {
    StringBuilder b = new StringBuilder();
    for (String e : events) b.append(e).append("\n\n");
    return b.toString();
  }

  private SoloApi.Result stream(String body, StringBuilder deltas) throws Exception {
    try (TinyHttpServer s = new TinyHttpServer(200, "text/event-stream; charset=utf-8", body)) {
      SoloApi api = new SoloApi("http://127.0.0.1:" + s.port() + "/api/solo-chat", () -> null, null);
      Conversation c = new Conversation();
      c.setStream(true);
      return api.send(c.prepare("hi", ID), deltas::append);
    }
  }

  @Test public void streamDeliversDeltasThenTheFinalReply() throws Exception {
    StringBuilder deltas = new StringBuilder();
    SoloApi.Result r = stream(sse(
        "event: delta\ndata: {\"text\":\"Hello \"}",
        "event: delta\ndata: {\"text\":\"**world**\"}",
        "event: done\ndata: {\"reply\":\"Hello **world**\",\"truncated\":true,\"usage\":{\"remaining_daily\":7,\"daily_limit\":20}}"),
        deltas);
    assertTrue(r.ok);
    assertEquals("Hello **world**", r.reply);
    assertEquals("Hello **world**", deltas.toString());
    assertTrue(r.truncated);
    assertEquals(Integer.valueOf(7), r.remainingDaily);
  }

  @Test public void streamErrorEventIsAFailureKeepingPartialText() throws Exception {
    SoloApi.Result r = stream(sse("event: delta\ndata: {\"text\":\"Part\"}",
        "event: error\ndata: {\"error\":\"Gemini request timed out\",\"code\":\"timeout\"}"), new StringBuilder());
    assertFalse(r.ok);
    assertEquals("timeout", r.code);
    assertEquals("Gemini request timed out", r.error);
    assertEquals("Part", r.partial);
  }

  @Test public void streamThatEndsWithoutDoneIsNotAReply() throws Exception {
    SoloApi.Result r = stream(sse("event: delta\ndata: {\"text\":\"Half an ans\"}"), new StringBuilder());
    assertFalse(r.ok);
    assertEquals("interrupted", r.code);
    assertEquals("Half an ans", r.partial);
  }

  @Test public void readsSourcesFromAJsonReply() {
    SoloApi.Result r = SoloApi.interpret(200, "{\"reply\":\"ok\",\"sources\":["
        + "{\"title\":\"ATO: Small business\",\"url\":\"https://www.ato.gov.au/businesses\"},"
        + "{\"title\":\"Plain http\",\"url\":\"http://example.test/a\"},"
        + "{\"title\":\"Script\",\"url\":\"javascript:alert(1)\"},"
        + "{\"title\":\"\",\"url\":\"https://business.gov.au/grants\"},"
        + "{\"title\":\"Duplicate\",\"url\":\"https://www.ato.gov.au/businesses\"}]}", null);
    assertTrue(r.ok);
    assertEquals(2, r.sources.size());
    assertEquals("ATO: Small business", r.sources.get(0).title);
    assertEquals("https://www.ato.gov.au/businesses", r.sources.get(0).url);
    assertEquals("business.gov.au", r.sources.get(1).title);
    assertEquals("ato.gov.au", SoloApi.host("https://www.ato.gov.au/x"));
  }

  @Test public void sourcesAreCappedAndTitlesTrimmed() {
    StringBuilder items = new StringBuilder();
    String longTitle = new String(new char[300]).replace('\0', 'a');
    for (int i = 0; i < 12; i++) {
      if (i > 0) items.append(',');
      items.append("{\"title\":\"").append(longTitle).append("\",\"url\":\"https://s").append(i).append(".example.test/\"}");
    }
    SoloApi.Result r = SoloApi.interpret(200, "{\"reply\":\"ok\",\"sources\":[" + items + "]}", null);
    assertEquals(SoloApi.MAX_SOURCES, r.sources.size());
    assertEquals(SoloApi.MAX_SOURCE_TITLE, r.sources.get(0).title.length());
    assertTrue(SoloApi.interpret(200, "{\"reply\":\"ok\"}", null).sources.isEmpty());
    assertFalse(SoloApi.isSafeSourceUrl("https://user:pw@example.test/"));
  }

  @Test public void streamDoneCarriesSources() throws Exception {
    SoloApi.Result r = stream(sse("event: delta\ndata: {\"text\":\"Rates\"}",
        "event: done\ndata: {\"reply\":\"Rates\",\"sources\":[{\"title\":\"RBA\",\"url\":\"https://www.rba.gov.au/\"}]}"),
        new StringBuilder());
    assertTrue(r.ok);
    assertEquals(1, r.sources.size());
    assertEquals("RBA", r.sources.get(0).title);
  }

  @Test public void toolEventIsReportedAndDoneCarriesConnectedApps() throws Exception {
    final StringBuilder tools = new StringBuilder();
    String body = sse(
        "event: tool\ndata: {\"provider\":\"google_calendar\",\"label\":\"Checked your Google Calendar\"}",
        "event: tool\ndata: {\"provider\":\"something_else\",\"label\":\"ignored\"}",
        "event: delta\ndata: {\"text\":\"Thursday is free.\"}",
        "event: done\ndata: {\"reply\":\"Thursday is free.\",\"connectors\":[\"google_calendar\",\"unknown\",\"google_calendar\"]}");
    try (TinyHttpServer s = new TinyHttpServer(200, "text/event-stream; charset=utf-8", body)) {
      SoloApi api = new SoloApi("http://127.0.0.1:" + s.port() + "/api/solo-chat", () -> null, null);
      Conversation c = new Conversation();
      c.setStream(true);
      SoloApi.Result r = api.send(c.prepare("hi", ID), new SoloApi.DeltaListener() {
        @Override public void onDelta(String text) {}
        @Override public void onTool(String provider, String label) { tools.append(provider).append('|').append(label); }
      });
      assertTrue(r.ok);
      assertEquals("google_calendar|Checked your Google Calendar", tools.toString());
      assertEquals(java.util.Collections.singletonList("google_calendar"), r.connectors);
    }
  }

  @Test public void olderListenersIgnoreToolEvents() throws Exception {
    StringBuilder deltas = new StringBuilder();
    SoloApi.Result r = stream(sse(
        "event: tool\ndata: {\"provider\":\"google_calendar\",\"label\":\"Checked your Google Calendar\"}",
        "event: done\ndata: {\"reply\":\"Done.\"}"), deltas);
    assertTrue(r.ok);
    assertTrue(r.connectors.isEmpty());
  }

  @Test public void confirmCardsAreReadAndMalformedOnesDropped() throws Exception {
    JSONObject done = new JSONObject(("{\"reply\":\"Tap Confirm.\",\"actions\":["
        + "{\"token\":\"%T\",\"provider\":\"google_tasks\",\"title\":\"Add to Google Tasks\",\"lines\":[\"Call Dave\",\"Due Sun, 29 Nov 2026\"],\"confirmLabel\":\"Add task\"},"
        + "{\"token\":\"not-a-token\",\"provider\":\"google_tasks\",\"title\":\"x\"},"
        + "{\"token\":\"%T\",\"provider\":\"gmail\",\"title\":\"x\"},"
        + "{\"token\":\"%T\",\"provider\":\"google_drive\",\"title\":\"\"}]}").replace("%T", "v1.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"));
    java.util.List<SoloApi.Action> actions = SoloApi.parseActions(done);
    assertEquals(1, actions.size());
    assertEquals("google_tasks", actions.get(0).provider);
    assertEquals(java.util.Arrays.asList("Call Dave", "Due Sun, 29 Nov 2026"), actions.get(0).lines);
    assertEquals("Add task", actions.get(0).confirmLabel);
  }

  @Test public void emailCardsShowEveryRecipientAndTheWholeBody() throws Exception {
    StringBuilder longBody = new StringBuilder("Hi Dave,\n\n");
    for (int i = 0; i < 400; i++) longBody.append("Line ").append(i).append(" of the quote.\n");
    String bigToken = "v1." + new String(new char[20000]).replace('\0', 'A');
    JSONObject card = new JSONObject().put("token", bigToken).put("provider", "google_gmail_send")
        .put("title", "Send email from Gmail").put("confirmLabel", "Send email")
        .put("lines", new org.json.JSONArray().put("To: dave@example.com").put("Subject: Quote").put("Hi Dave, cut short"))
        .put("email", new JSONObject().put("to", new org.json.JSONArray().put("dave@example.com").put("sam@example.com"))
            .put("cc", new org.json.JSONArray()).put("subject", "Quote for Smith St").put("body", longBody.toString()));
    java.util.List<SoloApi.Action> actions = SoloApi.parseActions(new JSONObject().put("actions", new org.json.JSONArray().put(card)));
    assertEquals(1, actions.size());
    assertEquals(java.util.Arrays.asList("To: dave@example.com, sam@example.com", "Subject: Quote for Smith St"), actions.get(0).lines);
    // The full body, line breaks included, not the 200-character card line.
    assertEquals(longBody.toString().trim(), actions.get(0).body);
  }

  @Test public void emailCardsWithNoRecipientOrBodyAreDropped() throws Exception {
    String token = "v1.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
    org.json.JSONArray cards = new org.json.JSONArray()
        .put(new JSONObject().put("token", token).put("provider", "google_gmail_send").put("title", "Send email")
            .put("email", new JSONObject().put("to", new org.json.JSONArray()).put("subject", "x").put("body", "Hello")))
        .put(new JSONObject().put("token", token).put("provider", "google_gmail_send").put("title", "Send email")
            .put("email", new JSONObject().put("to", new org.json.JSONArray().put("a@example.com")).put("subject", "x").put("body", " ")));
    assertTrue(SoloApi.parseActions(new JSONObject().put("actions", cards)).isEmpty());
  }

  @Test public void textMessageCardShowsNumberChannelAndWholeText() throws Exception {
    String token = "v1.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
    JSONObject card = new JSONObject().put("token", token).put("provider", "phone_sms").put("title", "Text Sam")
        .put("message", new JSONObject().put("to", "+61 412 345 678").put("channel", "whatsapp")
            .put("name", "Sam").put("body", "Running 10 minutes late.\nSee you soon."));
    java.util.List<SoloApi.Action> out = SoloApi.parseActions(new JSONObject().put("actions", new org.json.JSONArray().put(card)));
    assertEquals(1, out.size());
    SoloApi.Action a = out.get(0);
    assertEquals("+61412345678", a.messageTo);
    assertEquals("whatsapp", a.messageChannel);
    assertEquals("Running 10 minutes late.\nSee you soon.", a.body);
    assertEquals(java.util.Arrays.asList("To: Sam (+61412345678)", "By: WhatsApp"), a.lines);
  }

  @Test public void textMessageCardWithoutANumberOrTextIsDropped() throws Exception {
    String token = "v1.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
    org.json.JSONArray cards = new org.json.JSONArray()
        .put(new JSONObject().put("token", token).put("provider", "phone_sms").put("title", "Text")
            .put("message", new JSONObject().put("to", "call me").put("body", "Hi")))
        .put(new JSONObject().put("token", token).put("provider", "phone_sms").put("title", "Text")
            .put("message", new JSONObject().put("to", "0412345678").put("body", "  ")))
        .put(new JSONObject().put("token", token).put("provider", "phone_sms").put("title", "Text").put("lines", new org.json.JSONArray().put("x")));
    assertTrue(SoloApi.parseActions(new JSONObject().put("actions", cards)).isEmpty());
  }

  private static JSONObject phoneCard(String provider, JSONObject open) throws Exception {
    return new JSONObject().put("token", "v1.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA").put("provider", provider)
        .put("title", "Card").put("confirmLabel", "Open").put("lines", new org.json.JSONArray().put("server line")).put("open", open);
  }

  @Test public void phoneAppCardsAreRebuiltFromCheckedFields() throws Exception {
    org.json.JSONArray cards = new org.json.JSONArray()
        .put(phoneCard("phone_call", new JSONObject().put("kind", "call").put("to", "0412 345 678").put("name", "Sam")))
        .put(phoneCard("phone_email", new JSONObject().put("kind", "email")
            .put("to", new org.json.JSONArray().put("jo@example.com").put("not an email"))
            .put("subject", "Quote").put("body", "Hi Jo,\nQuote attached.")))
        .put(phoneCard("phone_calendar", new JSONObject().put("kind", "calendar").put("title", "Bathroom quote")
            .put("date", "2026-12-18").put("start", "09:30").put("end", "10:30").put("location", "Robina")));
    java.util.List<SoloApi.Action> out = SoloApi.parseActions(new JSONObject().put("actions", cards));
    assertEquals(3, out.size());
    assertEquals(java.util.Arrays.asList("Sam (0412345678)"), out.get(0).lines);
    JSONObject call = new JSONObject(out.get(0).open);
    assertEquals("call", call.getString("kind"));
    assertEquals("0412345678", call.getString("to"));
    assertEquals("Sam", call.getString("name"));
    assertEquals(3, call.length());
    assertEquals(java.util.Arrays.asList("To: jo@example.com", "Subject: Quote"), out.get(1).lines);
    assertEquals("Hi Jo,\nQuote attached.", out.get(1).body);
    assertEquals(java.util.Arrays.asList("Bathroom quote", "Fri 18 Dec 2026, 09:30–10:30", "Robina"), out.get(2).lines);
    assertNull(out.get(2).body);
  }

  @Test public void phoneAppCardsThatDontMatchOrAreUnsafeAreDropped() throws Exception {
    org.json.JSONArray cards = new org.json.JSONArray()
        .put(phoneCard("phone_call", new JSONObject().put("kind", "directions").put("destination", "Robina")))
        .put(phoneCard("phone_call", new JSONObject().put("kind", "call").put("to", "tel:000")))
        .put(phoneCard("phone_directions", new JSONObject().put("kind", "directions").put("destination", " ")))
        .put(phoneCard("phone_email", new JSONObject().put("kind", "email").put("to", new org.json.JSONArray()).put("body", "x")))
        .put(phoneCard("phone_calendar", new JSONObject().put("kind", "calendar").put("title", "X").put("date", "2026-02-30")))
        .put(phoneCard("phone_calendar", new JSONObject().put("kind", "calendar").put("title", "X").put("date", "2026-12-18")
            .put("start", "10:00").put("end", "09:00")))
        .put(phoneCard("phone_directions", null));
    assertTrue(SoloApi.parseActions(new JSONObject().put("actions", cards)).isEmpty());
  }

  @Test public void directionsDefaultToDrivingAndAllDayBookingsSaySo() throws Exception {
    org.json.JSONArray cards = new org.json.JSONArray()
        .put(phoneCard("phone_directions", new JSONObject().put("kind", "directions").put("destination", "12 Smith St").put("mode", "jet")))
        .put(phoneCard("phone_calendar", new JSONObject().put("kind", "calendar").put("title", "Leave").put("date", "2026-12-24")));
    java.util.List<SoloApi.Action> out = SoloApi.parseActions(new JSONObject().put("actions", cards));
    assertEquals(java.util.Arrays.asList("12 Smith St", "Driving"), out.get(0).lines);
    assertEquals(java.util.Arrays.asList("Leave", "Thu 24 Dec 2026 (all day)"), out.get(1).lines);
  }

  @Test public void newBuiltInConnectorsAreKnown() {
    for (String p : new String[] {"weather", "phone_call", "phone_directions", "phone_email", "phone_calendar"}) {
      assertTrue(p, SoloApi.KNOWN_CONNECTORS.contains(p));
    }
  }

  @Test public void phoneNumbersAreCleaned() {
    assertEquals("0412345678", SoloApi.cleanPhone("0412 345 678"));
    assertEquals("+61755551234", SoloApi.cleanPhone("+61 (7) 5555-1234"));
    assertNull(SoloApi.cleanPhone("12345"));
    assertNull(SoloApi.cleanPhone("+1234567890123456"));
    assertNull(SoloApi.cleanPhone("tel:0412345678"));
    assertNull(SoloApi.cleanPhone(null));
  }

  @Test public void plannedConnectorsAreKnownAheadOfTime() {
    for (String p : new String[] {"microsoft_mail_send", "microsoft_onedrive", "google_sheets", "xero", "myob",
        "quickbooks", "stripe", "square", "hubspot", "calendly", "notion", "slack", "dropbox", "mailchimp",
        "servicem8", "canva", "meta_pages", "google_business", "phone_sms"}) {
      assertTrue(p, SoloApi.KNOWN_CONNECTORS.contains(p));
    }
    assertFalse(SoloApi.KNOWN_CONNECTORS.contains("unknown"));
  }

  @Test public void outlookAndGmailAreKnownConnectors() {
    for (String p : new String[] {"google_gmail_send", "google_gmail_read", "microsoft_calendar", "microsoft_contacts"}) {
      assertTrue(p, SoloApi.KNOWN_CONNECTORS.contains(p));
    }
  }

  @Test public void streamedDoneCarriesConfirmCards() throws Exception {
    StringBuilder deltas = new StringBuilder();
    SoloApi.Result r = stream(sse(
        "event: confirm\ndata: {\"token\":\"v1.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA\"}",
        "event: done\ndata: {\"reply\":\"Tap Confirm to add it.\",\"actions\":[{\"token\":\"v1.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA\",\"provider\":\"google_calendar\",\"title\":\"Add to Google Calendar\",\"lines\":[\"Smith quote\"],\"confirmLabel\":\"Add booking\"}]}"),
        deltas);
    assertTrue(r.ok);
    assertEquals(1, r.actions.size());
    assertEquals("Add booking", r.actions.get(0).confirmLabel);
  }
}

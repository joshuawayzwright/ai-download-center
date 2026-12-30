package au.com.thesoloserviceprovider.solo;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Client for {@code POST /api/solo-chat}. The response field is {@code reply};
 * errors are {@code {"error": "...", "code": "..."}}. Server error text is shown
 * as sent and is never presented as a model reply. No provider secret is ever
 * held by the app.
 */
public final class SoloApi {
  /** Supplies a customer access token, or {@code null} when signed out. */
  public interface TokenSource {
    String accessToken();
  }

  /** Receives streamed text as it arrives (on the calling worker thread). */
  public interface DeltaListener {
    void onDelta(String text);

    /** A connected app (for example Google Calendar) was read for this reply. */
    default void onTool(String provider, String label) {}
  }

  /** A web page the reply drew on (Google Search grounding). HTTPS only. */
  public static final class Source {
    public final String title;
    public final String url;

    public Source(String title, String url) {
      this.title = title;
      this.url = url;
    }
  }

  static final int MAX_SOURCES = 8;
  static final int MAX_SOURCE_TITLE = 200;
  static final int MAX_SOURCE_URL = 2048;

  /** Reads {@code sources: [{title, url}]}, keeping only well-formed https links (max 8). */
  static java.util.List<Source> parseSources(JSONObject json) {
    java.util.List<Source> out = new java.util.ArrayList<>();
    org.json.JSONArray array = json == null ? null : json.optJSONArray("sources");
    if (array == null) return out;
    for (int i = 0; i < array.length() && out.size() < MAX_SOURCES; i++) {
      JSONObject item = array.optJSONObject(i);
      if (item == null) continue;
      String url = item.optString("url", "").trim();
      if (!isSafeSourceUrl(url)) continue;
      String title = item.optString("title", "").replaceAll("[\\x00-\\x1f\\x7f]", " ").trim();
      if (title.isEmpty()) title = host(url);
      if (title.length() > MAX_SOURCE_TITLE) title = title.substring(0, MAX_SOURCE_TITLE);
      boolean duplicate = false;
      for (Source s : out) if (s.url.equals(url)) { duplicate = true; break; }
      if (!duplicate) out.add(new Source(title, url));
    }
    return out;
  }

  /** Connected apps this client knows how to show. */
  // Every connector the server may offer. Planned ones are listed ahead of time so the
  // server can switch them on without a new app release; until it does, none of them appear.
  static final java.util.List<String> KNOWN_CONNECTORS = java.util.Collections.unmodifiableList(java.util.Arrays.asList(
      "google_calendar", "google_contacts", "google_tasks", "google_drive", "google_maps",
      "google_gmail_send", "google_gmail_read", "microsoft_calendar", "microsoft_contacts",
      // Planned (1.5.0 onwards).
      "microsoft_mail_send", "microsoft_mail_read", "microsoft_onedrive", "google_sheets", "google_docs",
      "google_business", "phone_sms", "xero", "myob", "quickbooks", "stripe", "square", "hubspot",
      "calendly", "notion", "slack", "dropbox", "mailchimp", "servicem8", "canva", "meta_pages",
      // Built in from 1.9.1: weather, and four that open the phone's own apps.
      "weather", "phone_call", "phone_directions", "phone_email", "phone_calendar"));

  /** Connectors whose card opens one of the phone's own apps instead of going back to the server. */
  static final java.util.List<String> PHONE_APPS = java.util.Collections.unmodifiableList(java.util.Arrays.asList(
      "phone_call", "phone_directions", "phone_email", "phone_calendar"));

  /** Longest email body a Confirm card carries (the server refuses longer emails). */
  static final int MAX_EMAIL_BODY = 20000;

  /** A change SOLO proposed that waits for the user's Confirm (an opaque, single-use server token). */
  public static final class Action {
    public final String token;
    public final String provider;
    public final String title;
    public final java.util.List<String> lines;
    public final String confirmLabel;
    /** The full text of an email or text message the card will send, shown in full before Confirm; null for other cards. */
    public final String body;
    /** A text message card: the number, and "sms" or "whatsapp". Null for other cards. */
    public final String messageTo;
    public final String messageChannel;
    /** A phone app card: what to open, as checked JSON (see {@link #cleanOpen}). Null for other cards. */
    public final String open;

    public Action(String token, String provider, String title, java.util.List<String> lines, String confirmLabel) {
      this(token, provider, title, lines, confirmLabel, null);
    }

    public Action(String token, String provider, String title, java.util.List<String> lines, String confirmLabel, String body) {
      this(token, provider, title, lines, confirmLabel, body, null, null);
    }

    public Action(String token, String provider, String title, java.util.List<String> lines, String confirmLabel, String body,
        String messageTo, String messageChannel) {
      this(token, provider, title, lines, confirmLabel, body, messageTo, messageChannel, null);
    }

    public Action(String token, String provider, String title, java.util.List<String> lines, String confirmLabel, String body,
        String messageTo, String messageChannel, String open) {
      this.open = open;
      this.messageTo = messageTo;
      this.messageChannel = messageChannel;
      this.token = token;
      this.provider = provider;
      this.title = title;
      this.lines = java.util.Collections.unmodifiableList(lines);
      this.confirmLabel = confirmLabel;
      this.body = body;
    }
  }

  static final int MAX_ACTIONS = 3;

  /** Longest text message a card carries. */
  static final int MAX_MESSAGE_BODY = 2000;

  /** A phone number for a text message: digits, spaces and an optional leading +; null when unusable. */
  static String cleanPhone(String value) {
    String text = value == null ? "" : value.trim();
    if (!text.matches("\\+?[0-9][0-9 ()-]{5,24}")) return null;
    String digits = text.replaceAll("[^0-9]", "");
    if (digits.length() < 6 || digits.length() > 15) return null;
    return (text.startsWith("+") ? "+" : "") + digits;
  }

  static String cleanLine(String value, int max) {
    String text = value == null ? "" : value.replaceAll("[\\x00-\\x1f\\x7f]", " ").trim();
    return text.length() > max ? text.substring(0, max) : text;
  }

  /** Keeps line breaks and tabs but drops other control characters. */
  static String cleanBody(String value, int max) {
    String text = value == null ? "" : value.replace("\r\n", "\n").replaceAll("[\\x00-\\x08\\x0b-\\x1f\\x7f]", "").trim();
    return text.length() > max ? text.substring(0, max) : text;
  }

  /**
   * Reads {@code actions: [{token, provider, title, lines, confirmLabel, email?}]}; malformed cards are dropped.
   * An email card ({@code email: {to, cc, subject, body}}) shows To, Cc and Subject as lines and the whole body,
   * so the user sees exactly what will be sent before tapping Confirm.
   */
  static java.util.List<Action> parseActions(JSONObject json) {
    java.util.List<Action> out = new java.util.ArrayList<>();
    org.json.JSONArray array = json == null ? null : json.optJSONArray("actions");
    if (array == null) return out;
    for (int i = 0; i < array.length() && out.size() < MAX_ACTIONS; i++) {
      JSONObject a = array.optJSONObject(i);
      if (a == null) continue;
      String token = a.optString("token", "");
      String provider = a.optString("provider", "");
      String title = cleanLine(a.optString("title", ""), 80);
      String label = cleanLine(a.optString("confirmLabel", "Confirm"), 30);
      if (token.length() > 120002 || !token.matches("v1\\.[A-Za-z0-9_-]{20,}") || !KNOWN_CONNECTORS.contains(provider) || title.isEmpty()) continue;
      java.util.List<String> lines = new java.util.ArrayList<>();
      String body = null;
      String messageTo = null;
      String messageChannel = null;
      JSONObject email = a.optJSONObject("email");
      JSONObject message = a.optJSONObject("message");
      String open = null;
      if (PHONE_APPS.contains(provider)) {
        // Opens the phone's own phone, maps, email or calendar app with the details filled in.
        // The card is rebuilt from the checked fields, so it shows exactly what will open.
        JSONObject checked = cleanOpen(provider, a.optJSONObject("open"));
        if (checked == null) continue;
        open = checked.toString();
        body = openLines(checked, lines);
      } else if ("phone_sms".equals(provider)) {
        // A text message opens the phone's own messages app (or WhatsApp) ready to send; the
        // user presses send there. Without a usable number and text the card is dropped.
        if (message == null) continue;
        messageTo = cleanPhone(message.optString("to", ""));
        messageChannel = "whatsapp".equals(message.optString("channel", "sms")) ? "whatsapp" : "sms";
        body = cleanBody(message.optString("body", ""), MAX_MESSAGE_BODY);
        if (messageTo == null || body.isEmpty()) continue;
        String name = cleanLine(message.optString("name", ""), 80);
        lines.add("To: " + (name.isEmpty() ? messageTo : name + " (" + messageTo + ")"));
        lines.add("By: " + ("whatsapp".equals(messageChannel) ? "WhatsApp" : "Text message"));
      } else if (email != null) {
        String to = joinAddresses(email.optJSONArray("to"));
        String cc = joinAddresses(email.optJSONArray("cc"));
        String subject = cleanLine(email.optString("subject", ""), 300);
        body = cleanBody(email.optString("body", ""), MAX_EMAIL_BODY);
        // An email card with no recipient or nothing to send can't be shown honestly: drop it.
        if (to.isEmpty() || body.isEmpty()) continue;
        lines.add("To: " + to);
        if (!cc.isEmpty()) lines.add("Cc: " + cc);
        lines.add("Subject: " + (subject.isEmpty() ? "(no subject)" : subject));
      } else {
        org.json.JSONArray l = a.optJSONArray("lines");
        for (int j = 0; l != null && j < l.length() && lines.size() < 6; j++) {
          String line = cleanLine(l.optString(j, ""), 200);
          if (!line.isEmpty()) lines.add(line);
        }
      }
      out.add(new Action(token, provider, title, lines, label.isEmpty() ? "Confirm" : label, body, messageTo, messageChannel, open));
    }
    return out;
  }

  private static final java.util.regex.Pattern EMAIL =
      java.util.regex.Pattern.compile("[A-Za-z0-9._%+'-]{1,64}@[A-Za-z0-9-]{1,63}(\\.[A-Za-z0-9-]{1,63})+");
  private static final java.util.regex.Pattern DAY = java.util.regex.Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
  private static final java.util.regex.Pattern CLOCK = java.util.regex.Pattern.compile("([01]\\d|2[0-3]):[0-5]\\d");

  /**
   * The fields of a phone app card, checked and rebuilt: {kind: call|directions|email|calendar, ...}.
   * Null when the kind does not match the connector or a required field is missing or unsafe.
   */
  static JSONObject cleanOpen(String provider, JSONObject open) {
    if (open == null) return null;
    String kind = open.optString("kind", "");
    try {
      JSONObject out = new JSONObject().put("kind", kind);
      switch (kind) {
        case "call": {
          if (!"phone_call".equals(provider)) return null;
          String to = cleanPhone(open.optString("to", ""));
          if (to == null) return null;
          String name = cleanLine(open.optString("name", ""), 80);
          out.put("to", to);
          if (!name.isEmpty()) out.put("name", name);
          return out;
        }
        case "directions": {
          if (!"phone_directions".equals(provider)) return null;
          String destination = cleanLine(open.optString("destination", ""), 200);
          String mode = open.optString("mode", "driving");
          if (destination.isEmpty()) return null;
          return out.put("destination", destination).put("mode",
              java.util.Arrays.asList("walking", "transit", "cycling").contains(mode) ? mode : "driving");
        }
        case "email": {
          if (!"phone_email".equals(provider)) return null;
          org.json.JSONArray to = emails(open.optJSONArray("to"));
          org.json.JSONArray cc = emails(open.optJSONArray("cc"));
          String subject = cleanLine(open.optString("subject", ""), 300);
          String body = cleanBody(open.optString("body", ""), MAX_EMAIL_BODY);
          if (to.length() == 0 || body.isEmpty()) return null;
          return out.put("to", to).put("cc", cc).put("subject", subject).put("body", body);
        }
        case "calendar": {
          if (!"phone_calendar".equals(provider)) return null;
          String eventTitle = cleanLine(open.optString("title", ""), 150);
          String date = open.optString("date", "");
          String start = open.optString("start", "");
          String end = open.optString("end", "");
          if (eventTitle.isEmpty() || !DAY.matcher(date).matches()) return null;
          java.time.LocalDate.parse(date);
          out.put("title", eventTitle).put("date", date);
          if (!start.isEmpty() || !end.isEmpty()) {
            if (!CLOCK.matcher(start).matches() || !CLOCK.matcher(end).matches() || end.compareTo(start) <= 0) return null;
            out.put("start", start).put("end", end);
          }
          String location = cleanLine(open.optString("location", ""), 150);
          String notes = cleanBody(open.optString("notes", ""), 1000);
          if (!location.isEmpty()) out.put("location", location);
          if (!notes.isEmpty()) out.put("notes", notes);
          return out;
        }
        default:
          return null;
      }
    } catch (Exception e) {
      return null;
    }
  }

  private static org.json.JSONArray emails(org.json.JSONArray array) {
    org.json.JSONArray out = new org.json.JSONArray();
    for (int i = 0; array != null && i < array.length() && out.length() < 10; i++) {
      String address = array.optString(i, "").trim();
      if (EMAIL.matcher(address).matches() && address.length() <= 254) out.put(address);
    }
    return out;
  }

  /** The card's lines for a phone app, from the checked fields. Returns the full text to show (an email's body), or null. */
  private static String openLines(JSONObject open, java.util.List<String> lines) {
    switch (open.optString("kind")) {
      case "call": {
        String name = open.optString("name", "");
        lines.add(name.isEmpty() ? open.optString("to") : name + " (" + open.optString("to") + ")");
        return null;
      }
      case "directions": {
        String mode = open.optString("mode", "driving");
        lines.add(open.optString("destination"));
        lines.add(Character.toUpperCase(mode.charAt(0)) + mode.substring(1));
        return null;
      }
      case "email": {
        lines.add("To: " + joinAddresses(open.optJSONArray("to")));
        String cc = joinAddresses(open.optJSONArray("cc"));
        if (!cc.isEmpty()) lines.add("Cc: " + cc);
        String subject = open.optString("subject", "");
        lines.add("Subject: " + (subject.isEmpty() ? "(no subject)" : subject));
        return open.optString("body");
      }
      default: {
        lines.add(open.optString("title"));
        java.time.LocalDate day = java.time.LocalDate.parse(open.optString("date"));
        String when = day.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM yyyy", java.util.Locale.ENGLISH));
        String start = open.optString("start", "");
        lines.add(start.isEmpty() ? when + " (all day)" : when + ", " + start + "–" + open.optString("end"));
        String location = open.optString("location", "");
        if (!location.isEmpty()) lines.add(location);
        return null;
      }
    }
  }

  private static String joinAddresses(org.json.JSONArray array) {
    StringBuilder out = new StringBuilder();
    for (int i = 0; array != null && i < array.length() && i < 10; i++) {
      String address = cleanLine(array.optString(i, ""), 254);
      if (address.isEmpty()) continue;
      if (out.length() > 0) out.append(", ");
      out.append(address);
    }
    return out.toString();
  }

  /** Reads {@code connectors: ["google_calendar"]}, keeping only known names. */
  static java.util.List<String> parseConnectors(JSONObject json) {
    java.util.List<String> out = new java.util.ArrayList<>();
    org.json.JSONArray array = json == null ? null : json.optJSONArray("connectors");
    if (array == null) return out;
    for (int i = 0; i < array.length(); i++) {
      String name = array.optString(i, "");
      if (KNOWN_CONNECTORS.contains(name) && !out.contains(name)) out.add(name);
    }
    return out;
  }

  static boolean isSafeSourceUrl(String url) {
    if (url == null || url.length() > MAX_SOURCE_URL || url.matches(".*[\\s\\x00-\\x1f\\x7f].*")) return false;
    try {
      java.net.URI uri = new java.net.URI(url);
      return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && !uri.getHost().isEmpty()
          && uri.getUserInfo() == null;
    } catch (Exception e) {
      return false;
    }
  }

  /** The site name shown on a source chip, e.g. {@code abc.net.au}. */
  public static String host(String url) {
    try {
      String host = new java.net.URI(url).getHost();
      if (host == null) return url;
      return host.startsWith("www.") ? host.substring(4) : host;
    } catch (Exception e) {
      return url;
    }
  }

  /** The outcome of one chat request. */
  public static final class Result {
    public final boolean ok;
    public final int status;
    public final String reply;
    public final String error;
    public final String code;
    public final Integer remainingDaily;
    /** True when the reply hit the server's length cap. */
    public final boolean truncated;
    /** For failures after streaming started: the text received before it stopped. */
    public final String partial;
    /** Web pages the reply drew on; empty when none. Never null. */
    public final java.util.List<Source> sources;
    /** Connected apps read for this reply, e.g. {@code google_calendar}. Never null. */
    public java.util.List<String> connectors = java.util.Collections.emptyList();
    /** Changes waiting for the user's Confirm. Never null. */
    public java.util.List<Action> actions = java.util.Collections.emptyList();

    private Result(boolean ok, int status, String reply, String error, String code, Integer remainingDaily,
        boolean truncated, String partial, java.util.List<Source> sources) {
      this.ok = ok;
      this.status = status;
      this.reply = reply;
      this.error = error;
      this.code = code;
      this.remainingDaily = remainingDaily;
      this.truncated = truncated;
      this.partial = partial;
      this.sources = sources == null ? java.util.Collections.<Source>emptyList()
          : java.util.Collections.unmodifiableList(sources);
    }

    static Result success(int status, String reply, Integer remainingDaily) {
      return success(status, reply, remainingDaily, false);
    }

    static Result success(int status, String reply, Integer remainingDaily, boolean truncated) {
      return success(status, reply, remainingDaily, truncated, null);
    }

    static Result success(int status, String reply, Integer remainingDaily, boolean truncated,
        java.util.List<Source> sources) {
      return new Result(true, status, reply, null, null, remainingDaily, truncated, null, sources);
    }

    static Result failure(int status, String error, String code) {
      return failure(status, error, code, null);
    }

    static Result failure(int status, String error, String code, String partial) {
      return new Result(false, status, null, error, code, null, false, partial, null);
    }
  }

  static final int CONNECT_TIMEOUT_MS = 10000;
  // The server allows the provider 15 s; leave headroom for admission and network.
  static final int READ_TIMEOUT_MS = 30000;
  private static final int MAX_RESPONSE_BYTES = 64 * 1024;
  private static final int MAX_STREAM_CHARS = 256 * 1024;

  private final String endpoint;
  private final java.util.concurrent.atomic.AtomicReference<HttpURLConnection> active =
      new java.util.concurrent.atomic.AtomicReference<>();
  private volatile boolean cancelled;
  private final TokenSource tokens;
  private final String userAgent;

  public SoloApi(String endpoint, TokenSource tokens, String userAgent) {
    this.endpoint = endpoint;
    this.tokens = tokens;
    this.userAgent = userAgent;
  }

  /**
   * Checks whether the chat endpoint is deployed without sending any
   * conversation text or reaching the model: an empty body is rejected by
   * request validation (400) before access gates or provider calls. Returns
   * the HTTP status, or 0 when the server cannot be reached.
   */
  public int probe() {
    HttpURLConnection connection = null;
    try {
      connection = (HttpURLConnection) new URL(endpoint).openConnection();
      connection.setRequestMethod("POST");
      connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
      connection.setReadTimeout(CONNECT_TIMEOUT_MS);
      connection.setInstanceFollowRedirects(false);
      connection.setUseCaches(false);
      connection.setDoOutput(true);
      connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
      if (userAgent != null) connection.setRequestProperty("User-Agent", userAgent);
      byte[] payload = "{}".getBytes(StandardCharsets.UTF_8);
      connection.setFixedLengthStreamingMode(payload.length);
      try (OutputStream out = connection.getOutputStream()) {
        out.write(payload);
      }
      return connection.getResponseCode();
    } catch (IOException e) {
      return 0;
    } finally {
      if (connection != null) connection.disconnect();
    }
  }

  /** Stops the request in progress, if any. Safe to call from any thread. */
  public void cancel() {
    cancelled = true;
    HttpURLConnection connection = active.get();
    if (connection != null) connection.disconnect();
  }

  /** Sends a prepared request. Blocking: call off the main thread. */
  public Result send(Conversation.Request request) {
    return send(request, null);
  }

  /**
   * Sends a prepared request. If the server streams (text/event-stream), each piece of
   * visible text goes to {@code listener}; only a final {@code done} event is a reply.
   * Servers that answer with plain JSON are handled exactly as before.
   */
  public Result send(Conversation.Request request, DeltaListener listener) {
    HttpURLConnection connection = null;
    cancelled = false;
    try {
      connection = (HttpURLConnection) new URL(endpoint).openConnection();
      active.set(connection);
      connection.setRequestMethod("POST");
      connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
      connection.setReadTimeout(READ_TIMEOUT_MS);
      connection.setInstanceFollowRedirects(false);
      connection.setUseCaches(false);
      connection.setDoOutput(true);
      connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
      connection.setRequestProperty("Accept", "application/json");
      if (userAgent != null) connection.setRequestProperty("User-Agent", userAgent);
      String token = tokens == null ? null : tokens.accessToken();
      if (token != null && !token.isEmpty()) {
        connection.setRequestProperty("Authorization", "Bearer " + token);
      }
      byte[] payload = request.body.getBytes(StandardCharsets.UTF_8);
      connection.setFixedLengthStreamingMode(payload.length);
      try (OutputStream out = connection.getOutputStream()) {
        out.write(payload);
      }
      if (cancelled) return Result.failure(0, "Stopped.", "cancelled");
      int status = connection.getResponseCode();
      String type = connection.getContentType();
      if (status == 200 && type != null && type.toLowerCase(java.util.Locale.ROOT).startsWith("text/event-stream")) {
        return readStream(connection.getInputStream(), listener);
      }
      InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
      String text = stream == null ? "" : readLimited(stream);
      String retryAfter = connection.getHeaderField("Retry-After");
      return interpret(status, text, retryAfter);
    } catch (SocketTimeoutException e) {
      if (cancelled) return Result.failure(0, "Stopped.", "cancelled");
      return Result.failure(0, "SOLO AI took too long to respond. Please try again.", "client_timeout");
    } catch (IOException e) {
      if (cancelled) return Result.failure(0, "Stopped.", "cancelled");
      return Result.failure(0, "Can't reach SOLO AI. Check your connection and try again.", "network");
    } finally {
      active.set(null);
      if (connection != null) connection.disconnect();
    }
  }

  /** Reads server-sent events: delta {text}, then done {reply, ...} or error {error, code}. */
  private Result readStream(InputStream raw, DeltaListener listener) throws IOException {
    StringBuilder partial = new StringBuilder();
    try (java.io.BufferedReader reader = new java.io.BufferedReader(
        new java.io.InputStreamReader(raw, StandardCharsets.UTF_8))) {
      String event = null;
      StringBuilder data = new StringBuilder();
      String line;
      long received = 0;
      while ((line = reader.readLine()) != null) {
        received += line.length();
        if (received > MAX_STREAM_CHARS) {
          return Result.failure(200, "The reply was too long to display.", "too_long", partial.toString());
        }
        if (line.startsWith("event:")) {
          event = line.substring(6).trim();
        } else if (line.startsWith("data:")) {
          data.append(line.substring(5).trim());
        } else if (line.isEmpty() && event != null) {
          Result done = handleEvent(event, data.toString(), partial, listener);
          if (done != null) return done;
          event = null;
          data.setLength(0);
        }
      }
      if (event != null) {
        Result done = handleEvent(event, data.toString(), partial, listener);
        if (done != null) return done;
      }
    } catch (IOException e) {
      if (cancelled) return Result.failure(0, "Stopped.", "cancelled", partial.toString());
      return Result.failure(0, "The connection dropped before SOLO finished.", "interrupted", partial.toString());
    }
    if (cancelled) return Result.failure(0, "Stopped.", "cancelled", partial.toString());
    return Result.failure(200, "The reply was interrupted. Please try again.", "interrupted", partial.toString());
  }

  private static Result handleEvent(String event, String data, StringBuilder partial, DeltaListener listener) {
    JSONObject json;
    try {
      json = new JSONObject(data);
    } catch (Exception e) {
      return null; // Ignore malformed or keep-alive events.
    }
    switch (event) {
      case "delta": {
        String text = json.optString("text", "");
        if (!text.isEmpty()) {
          partial.append(text);
          if (listener != null) listener.onDelta(text);
        }
        return null;
      }
      case "done": {
        Result r = interpret(200, data, null);
        if (!r.ok) return Result.failure(200, r.error, r.code, partial.toString());
        Result done = Result.success(200, r.reply, r.remainingDaily, json.optBoolean("truncated", false), r.sources);
        done.connectors = parseConnectors(json);
        done.actions = parseActions(json);
        return done;
      }
      case "tool": {
        String provider = json.optString("provider", "");
        String label = json.optString("label", "").replaceAll("[\\x00-\\x1f\\x7f]", " ").trim();
        if (KNOWN_CONNECTORS.contains(provider) && listener != null) {
          listener.onTool(provider, label.isEmpty() || label.length() > 80 ? "Checked a connected app" : label);
        }
        return null;
      }
      case "error": {
        String error = json.optString("error", "SOLO AI couldn't finish the reply.");
        return Result.failure(200, error, json.optString("code", "stream_error"), partial.toString());
      }
      default:
        return null;
    }
  }

  /** Maps an HTTP response to a result. Package-private for tests. */
  static Result interpret(int status, String text, String retryAfter) {
    JSONObject json = null;
    try {
      json = new JSONObject(text);
    } catch (Exception ignored) {
      // Non-JSON bodies (for example a hosting 404 page) are handled below.
    }
    if (status == 200) {
      String reply = json == null ? null : json.optString("reply", null);
      if (reply == null || reply.trim().isEmpty()) {
        return Result.failure(status, "SOLO AI returned an empty response. Please try again.", "empty_reply");
      }
      Integer remaining = null;
      JSONObject usage = json.optJSONObject("usage");
      if (usage != null && usage.has("remaining_daily") && !usage.isNull("remaining_daily")) {
        remaining = usage.optInt("remaining_daily");
      }
      return Result.success(status, reply.trim(), remaining, json.optBoolean("truncated", false), parseSources(json));
    }
    String error = json == null ? null : json.optString("error", null);
    String code = json == null ? null : json.optString("code", null);
    if (error == null || error.trim().isEmpty()) {
      error = status == 404
          ? "SOLO AI chat isn't available on the server yet."
          : "SOLO AI couldn't respond (HTTP " + status + ").";
    }
    if (status == 429 && retryAfter != null && retryAfter.matches("\\d{1,6}")) {
      error = error + " Try again in " + waitText(Integer.parseInt(retryAfter)) + ".";
    }
    return Result.failure(status, error.trim(), code);
  }

  static String waitText(int seconds) {
    if (seconds < 60) return seconds + (seconds == 1 ? " second" : " seconds");
    int minutes = (seconds + 59) / 60;
    if (minutes < 60) return minutes + (minutes == 1 ? " minute" : " minutes");
    int hours = (minutes + 59) / 60;
    return hours + (hours == 1 ? " hour" : " hours");
  }

  private static String readLimited(InputStream stream) throws IOException {
    try (InputStream in = stream) {
      ByteArrayOutputStream buffer = new ByteArrayOutputStream();
      byte[] chunk = new byte[8192];
      int read;
      while ((read = in.read(chunk)) != -1) {
        if (buffer.size() + read > MAX_RESPONSE_BYTES) throw new IOException("Response too large");
        buffer.write(chunk, 0, read);
      }
      return buffer.toString(StandardCharsets.UTF_8.name());
    }
  }
}

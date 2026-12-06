package au.com.thesoloserviceprovider.solo;

import org.json.JSONException;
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
 * Native client for {@code /api/solo-auth} (app sign-in), {@code /api/solo-onboarding}
 * (create account, verify email, reset password: each by an emailed one-time code) and
 * {@code /api/solo-report}.
 * Sends {@code X-Solo-Client: android} and never an Origin or Cookie header, as the
 * shared contract requires. Tokens come back in the JSON body.
 */
public final class AccountApi {
  static final String CLIENT = "android";

  /** Server account state from {@code GET /api/solo-auth}. */
  public static final class Status {
    public final boolean reachable;
    public final boolean enabled;
    public final boolean authenticated;
    public final boolean chatEnabled;
    public final String email;
    public final int httpStatus;
    public final String error;
    public final String code;
    /** True when the server accepts new accounts from the app. */
    public final boolean signupEnabled;
    /** True when "forgot password" (reset by emailed code) is available. */
    public final boolean recoveryEnabled;
    /** "member" or "free" for a signed-in account; null when unknown. */
    public final String tier;
    /** Messages left today and the daily allowance, when the server reports them. */
    public final Integer remainingDaily;
    public final Integer dailyLimit;

    Status(boolean reachable, boolean enabled, boolean authenticated, boolean chatEnabled,
        String email, int httpStatus, String error, String code) {
      this(reachable, enabled, authenticated, chatEnabled, email, httpStatus, error, code, false, false, null, null, null);
    }

    Status(boolean reachable, boolean enabled, boolean authenticated, boolean chatEnabled,
        String email, int httpStatus, String error, String code, boolean signupEnabled, boolean recoveryEnabled,
        String tier, Integer remainingDaily, Integer dailyLimit) {
      this.reachable = reachable;
      this.enabled = enabled;
      this.authenticated = authenticated;
      this.chatEnabled = chatEnabled;
      this.email = email;
      this.httpStatus = httpStatus;
      this.error = error;
      this.code = code;
      this.signupEnabled = signupEnabled;
      this.recoveryEnabled = recoveryEnabled;
      this.tier = tier;
      this.remainingDaily = remainingDaily;
      this.dailyLimit = dailyLimit;
    }
  }

  /** Result of an account action: create, verify, reset or delete. */
  public static final class Outcome {
    public final boolean ok;
    /** User-facing error text when {@code ok} is false. */
    public final String message;
    public final int httpStatus;
    public final String code;

    Outcome(boolean ok, String message, int httpStatus, String code) {
      this.ok = ok;
      this.message = message;
      this.httpStatus = httpStatus;
      this.code = code;
    }
  }

  /** Result of login or refresh. {@code accessToken} is null on failure. */
  public static final class SignIn {
    public final Status status;
    public final String accessToken;
    public final String refreshToken;
    public final int expiresIn;

    SignIn(Status status, String accessToken, String refreshToken, int expiresIn) {
      this.status = status;
      this.accessToken = accessToken;
      this.refreshToken = refreshToken;
      this.expiresIn = expiresIn;
    }

    public boolean ok() {
      return accessToken != null;
    }
  }

  /** Result of a report submission. */
  public static final class Report {
    public final boolean ok;
    public final String message;
    public final int httpStatus;

    Report(boolean ok, String message, int httpStatus) {
      this.ok = ok;
      this.message = message;
      this.httpStatus = httpStatus;
    }
  }

  private static final int MAX_RESPONSE_BYTES = 64 * 1024;
  private final String authUrl;
  private final String onboardingUrl;
  private final String reportUrl;
  private final String connectUrl;
  private final String billingUrl;
  private final String userAgent;

  public AccountApi(String chatEndpoint, String userAgent) {
    this.authUrl = sibling(chatEndpoint, "solo-auth");
    this.onboardingUrl = sibling(chatEndpoint, "solo-onboarding");
    this.reportUrl = sibling(chatEndpoint, "solo-report");
    this.connectUrl = sibling(chatEndpoint, "solo-connect");
    this.billingUrl = sibling(chatEndpoint, "solo-billing");
    this.userAgent = userAgent;
  }

  /** Replaces the last path segment: {@code .../api/solo-chat -> .../api/<name>}. */
  static String sibling(String chatEndpoint, String name) {
    int slash = chatEndpoint.lastIndexOf('/');
    return chatEndpoint.substring(0, slash + 1) + name;
  }

  public Status status(String accessToken) {
    Response r = call("GET", authUrl, null, accessToken);
    return toStatus(r);
  }

  public SignIn login(String email, String password) {
    try {
      return toSignIn(call("POST", authUrl,
          new JSONObject().put("action", "login").put("email", email.trim()).put("password", password), null));
    } catch (JSONException e) {
      return new SignIn(failure(0, "Couldn't prepare the sign-in request.", "client_error"), null, null, 0);
    }
  }

  public SignIn refresh(String refreshToken) {
    try {
      return toSignIn(call("POST", authUrl,
          new JSONObject().put("action", "refresh").put("refresh_token", refreshToken), null));
    } catch (JSONException e) {
      return new SignIn(failure(0, "Couldn't prepare the refresh request.", "client_error"), null, null, 0);
    }
  }

  /**
   * Creates an account. On success the server emails an 8-digit code; nobody is signed in until
   * the code is verified. Calling it again for the same address sends a new code.
   */
  public Outcome signup(String email, String password) {
    try {
      Response r = call("POST", onboardingUrl, new JSONObject().put("action", "signup").put("email", email.trim())
          .put("password", password).put("acceptedTerms", true), null);
      return onboardingOutcome(r, 202, "check_email", "Couldn't create the account");
    } catch (JSONException e) {
      return new Outcome(false, "Couldn't prepare the request.", 0, "client_error");
    }
  }

  /** Confirms an email address with the emailed code. The server returns no session: sign in next. */
  public Outcome verifyEmail(String email, String code) {
    try {
      Response r = call("POST", onboardingUrl, new JSONObject().put("action", "verify_email").put("email", email.trim())
          .put("code", code.trim()), null);
      return onboardingOutcome(r, 200, "email_verified", "Couldn't check the code");
    } catch (JSONException e) {
      return new Outcome(false, "Couldn't prepare the request.", 0, "client_error");
    }
  }

  /** Asks for a reset code. The server's answer is the same whether or not the account exists. */
  public Outcome requestReset(String email) {
    try {
      Response r = call("POST", onboardingUrl, new JSONObject().put("action", "request_reset").put("email", email.trim()), null);
      return onboardingOutcome(r, 202, "check_email", "Couldn't send the reset code");
    } catch (JSONException e) {
      return new Outcome(false, "Couldn't prepare the request.", 0, "client_error");
    }
  }

  /** Sets a new password with the emailed reset code. Every existing session is signed out. */
  public Outcome resetPassword(String email, String code, String password) {
    try {
      Response r = call("POST", onboardingUrl, new JSONObject().put("action", "reset_password").put("email", email.trim())
          .put("code", code.trim()).put("password", password), null);
      return onboardingOutcome(r, 200, "password_reset", "Couldn't reset the password");
    } catch (JSONException e) {
      return new Outcome(false, "Couldn't prepare the request.", 0, "client_error");
    }
  }

  /** Onboarding answers are {@code {ok, code}}; success needs the exact status and code. */
  static Outcome onboardingOutcome(Response r, int okStatus, String expected, String fallback) {
    if (r.status == okStatus && r.json != null && r.json.optBoolean("ok", false) && expected.equals(r.json.optString("code", null))) {
      return new Outcome(true, null, r.status, expected);
    }
    if (r.status >= 200 && r.status < 300) return new Outcome(false, "SOLO AI returned an unexpected response.", r.status, "invalid_response");
    if (r.status == 404 && r.json == null) {
      return new Outcome(false, "Creating accounts isn't available yet.", 404, "onboarding_disabled");
    }
    // A 401 here always means a wrong or expired code. Some HttpURLConnection versions drop a
    // 401 body on streamed POSTs, so fall back to the server's own wording.
    if (r.status == 401 && r.json == null) {
      return new Outcome(false, "That code is invalid or expired. Request a new code and try again.", 401, "invalid_code");
    }
    return toOutcome(r, "code", null, fallback);
  }

  /** Permanently deletes the signed-in account on the server. */
  public Outcome deleteAccount(String accessToken) {
    try {
      Response r = call("POST", authUrl, new JSONObject().put("action", "delete_account").put("confirm", "DELETE"), accessToken);
      if (r.status == 200 && r.json != null && r.json.optBoolean("deleted", false)) return new Outcome(true, null, 200, null);
      if (r.status == 200) return new Outcome(false, "SOLO AI returned an unexpected response.", 200, "invalid_response");
      return toOutcome(r, "deleted", null, "Couldn't delete the account");
    } catch (JSONException e) {
      return new Outcome(false, "Couldn't prepare the request.", 0, "client_error");
    }
  }

  static Outcome toOutcome(Response r, String field, String expected, String fallback) {
    if (r.status == 200 && r.json != null && expected != null && expected.equals(r.json.optString(field, null))) {
      return new Outcome(true, null, 200, null);
    }
    if (r.status == 0) return new Outcome(false, "Can't reach SOLO AI. Check your connection and try again.", 0, "network");
    String code = r.json == null ? null : r.json.optString("code", null);
    String message = r.json == null ? null : r.json.optString("error", null);
    if (r.status == 200) message = "SOLO AI returned an unexpected response.";
    if (message == null || message.trim().isEmpty()) message = fallback + " (HTTP " + r.status + ").";
    if (r.status == 429 && r.retryAfter != null && r.retryAfter.matches("\\d{1,6}")) {
      message += " Try again in " + SoloApi.waitText(Integer.parseInt(r.retryAfter)) + ".";
    }
    return new Outcome(false, message.trim(), r.status, code);
  }

  /** Best-effort server sign-out. The app clears its own tokens either way. */
  public boolean logout(String accessToken, String refreshToken) {
    try {
      JSONObject body = new JSONObject().put("action", "logout");
      if (refreshToken != null) body.put("refresh_token", refreshToken);
      return call("POST", authUrl, body, accessToken).status == 200;
    } catch (JSONException e) {
      return false;
    }
  }

  public Report report(String accessToken, String requestId, String reason, String note, String reply) {
    try {
      JSONObject body = new JSONObject().put("requestId", requestId).put("reason", reason).put("reply", reply);
      if (note != null && !note.trim().isEmpty()) body.put("note", note.trim());
      Response r = call("POST", reportUrl, body, accessToken);
      if (r.status == 200) return new Report(true, null, 200);
      String message = r.json != null ? r.json.optString("error", null) : null;
      if (r.status == 0) message = "Can't reach SOLO AI. Check your connection and try again.";
      if (message == null || message.isEmpty()) message = "The report couldn't be sent (HTTP " + r.status + ").";
      if (r.status == 429 && r.retryAfter != null && r.retryAfter.matches("\\d{1,6}")) {
        message += " Try again in " + SoloApi.waitText(Integer.parseInt(r.retryAfter)) + ".";
      }
      return new Report(false, message, r.status);
    } catch (JSONException e) {
      return new Report(false, "Couldn't prepare the report.", 0);
    }
  }

  // ---- Mapping ----------------------------------------------------------------

  static Status toStatus(Response r) {
    if (r.status == 0) return failure(0, "Can't reach SOLO AI. Check your connection.", "network");
    if (r.json == null) {
      // A missing endpoint (hosting 404 page) means app accounts are not deployed.
      return new Status(true, false, false, false, null, r.status, null, null);
    }
    JSONObject user = r.json.optJSONObject("user");
    JSONObject usage = r.json.optJSONObject("usage");
    String tier = usage == null ? null : usage.optString("tier", null);
    if (tier != null && !tier.equals("member") && !tier.equals("free")) tier = null;
    Integer remaining = null, limit = null;
    if (usage != null) {
      if (usage.has("remaining_daily") && !usage.isNull("remaining_daily")) remaining = usage.optInt("remaining_daily");
      if (usage.has("daily_limit") && !usage.isNull("daily_limit")) limit = usage.optInt("daily_limit");
    }
    return new Status(true, r.json.optBoolean("enabled", false), r.json.optBoolean("authenticated", false),
        r.json.optBoolean("chatEnabled", false), user == null ? null : user.optString("email", null),
        r.status, r.status == 200 ? null : r.json.optString("error", null), r.json.optString("code", null),
        r.json.optBoolean("signupEnabled", false), r.json.optBoolean("recoveryEnabled", false), tier, remaining, limit);
  }

  static SignIn toSignIn(Response r) {
    Status status = toStatus(r);
    if (r.status == 200 && r.json != null) {
      JSONObject s = r.json.optJSONObject("session");
      if (s != null) {
        String access = s.optString("access_token", null);
        String refresh = s.optString("refresh_token", null);
        int expires = s.optInt("expires_in", 0);
        if (access != null && !access.isEmpty() && refresh != null && !refresh.isEmpty() && expires > 0) {
          return new SignIn(status, access, refresh, expires);
        }
      }
      return new SignIn(failure(200, "SOLO AI returned an invalid sign-in response.", "invalid_session"), null, null, 0);
    }
    String message = status.error;
    if (message == null || message.isEmpty()) {
      message = r.status == 0 ? "Can't reach SOLO AI. Check your connection." : "Sign-in failed (HTTP " + r.status + ").";
    }
    if (r.status == 429 && r.retryAfter != null && r.retryAfter.matches("\\d{1,6}")) {
      message += " Try again in " + SoloApi.waitText(Integer.parseInt(r.retryAfter)) + ".";
    }
    return new SignIn(failure(r.status, message, status.code), null, null, 0);
  }

  private static Status failure(int httpStatus, String error, String code) {
    return new Status(httpStatus != 0, false, false, false, null, httpStatus, error, code);
  }

  // ---- HTTP -------------------------------------------------------------------


  // ---- Connected apps ({@code /api/solo-connect}) ----------------------------------

  /** One app the account can connect. */
  public static final class App {
    public final String provider;
    public final String name;
    public final boolean connected;
    /** What SOLO may do with it, e.g. "Read-only". */
    public final String access;
    /** Built in (no sign-in), e.g. Google Maps. */
    public final boolean builtin;

    App(String provider, String name, boolean connected) {
      this(provider, name, connected, "", false);
    }

    App(String provider, String name, boolean connected, String access, boolean builtin) {
      this.provider = provider;
      this.name = name;
      this.connected = connected;
      this.access = access;
      this.builtin = builtin;
    }
  }

  /** The result of running a change the user confirmed. */
  public static final class ActionResult {
    public final boolean ok;
    public final String message;
    public final String url;
    /** The server's error code, e.g. "pro_required"; null on success. */
    public final String code;

    ActionResult(boolean ok, String message, String url) {
      this(ok, message, url, null);
    }

    ActionResult(boolean ok, String message, String url, String code) {
      this.ok = ok;
      this.message = message;
      this.url = url;
      this.code = code;
    }
  }

  /** Runs a confirmed change. The server checks the account, and runs each confirmation once. */
  public ActionResult execute(String accessToken, String token) {
    try {
      return toActionResult(call("POST", connectUrl, new JSONObject().put("action", "execute").put("token", token), accessToken));
    } catch (JSONException e) {
      return new ActionResult(false, "Couldn't prepare the request.", null);
    }
  }

  /** Package-private for tests. Only https links are kept. */
  static ActionResult toActionResult(Response r) {
    if (r.status == 0) return new ActionResult(false, "Can't reach SOLO AI. Check your connection and try again.", null);
    String message = r.json == null ? null : SoloApi.cleanLine(r.json.optString(r.status == 200 ? "message" : "error", ""), 300);
    if (message == null || message.isEmpty()) {
      message = r.status == 200 ? "Done." : "That couldn't be done (HTTP " + r.status + "). Nothing was changed.";
    }
    String url = r.json == null ? "" : r.json.optString("url", "");
    boolean ok = r.status == 200 && r.json != null && r.json.optBoolean("ok", false);
    String code = ok || r.json == null ? null : cleanCode(r.json.optString("code", ""));
    return new ActionResult(ok, message, SoloApi.isSafeSourceUrl(url) ? url : null, code);
  }

  /** The browser link to Google's file picker for Drive, or the error to show. */
  public ConnectStart pick(String accessToken, String provider) {
    try {
      Response r = call("POST", connectUrl, new JSONObject().put("action", "pick").put("provider", provider), accessToken);
      return toConnectStart(r);
    } catch (JSONException e) {
      return new ConnectStart(null, "Couldn't prepare the request.", 0);
    }
  }

  /** Connected apps for the signed-in account. {@code available} is false when the server has them off. */
  public static final class Connections {
    public final boolean available;
    public final boolean pro;
    public final java.util.List<App> apps;
    public final int httpStatus;
    public final String error;
    public final String code;

    Connections(boolean available, boolean pro, java.util.List<App> apps, int httpStatus, String error, String code) {
      this.available = available;
      this.pro = pro;
      this.apps = java.util.Collections.unmodifiableList(apps);
      this.httpStatus = httpStatus;
      this.error = error;
      this.code = code;
    }
  }

  /** The browser link that starts connecting an app, or the error to show. */
  public static final class ConnectStart {
    public final String url;
    public final String error;
    public final int httpStatus;

    ConnectStart(String url, String error, int httpStatus) {
      this.url = url;
      this.error = error;
      this.httpStatus = httpStatus;
    }
  }

  public Connections connections(String accessToken) {
    return toConnections(call("GET", connectUrl, null, accessToken));
  }

  public Connections disconnect(String accessToken, String provider) {
    try {
      return toConnections(call("POST", connectUrl,
          new JSONObject().put("action", "disconnect").put("provider", provider), accessToken));
    } catch (JSONException e) {
      return new Connections(true, false, new java.util.ArrayList<App>(), 0, "Couldn't prepare the request.", "client_error");
    }
  }

  public ConnectStart connect(String accessToken, String provider) {
    try {
      Response r = call("POST", connectUrl, new JSONObject().put("action", "connect").put("provider", provider), accessToken);
      return toConnectStart(r);
    } catch (JSONException e) {
      return new ConnectStart(null, "Couldn't prepare the request.", 0);
    }
  }

  /** Only the server's own https sign-in link is accepted. Package-private for tests. */
  static ConnectStart toConnectStart(Response r) {
    String url = r.status == 200 && r.json != null ? r.json.optString("url", "") : "";
    if (r.status == 200 && isConnectLink(url)) return new ConnectStart(url, null, 200);
    if (r.status == 0) return new ConnectStart(null, "Can't reach SOLO AI. Check your connection and try again.", 0);
    String message = r.json == null ? null : r.json.optString("error", null);
    if (r.status == 200 || message == null || message.trim().isEmpty()) {
      message = "Couldn't start connecting (HTTP " + r.status + ").";
    }
    return new ConnectStart(null, message.trim(), r.status);
  }

  static boolean isConnectLink(String url) {
    if (url == null || url.length() > 4096) return false;
    try {
      java.net.URI uri = new java.net.URI(url);
      return "https".equals(uri.getScheme()) && uri.getUserInfo() == null && uri.getHost() != null
          && "/api/solo-connect".equals(uri.getPath()) && uri.getRawQuery() != null
          && (uri.getRawQuery().startsWith("start=") || uri.getRawQuery().startsWith("pick="));
    } catch (Exception e) {
      return false;
    }
  }

  /** Package-private for tests. A 503 means connected apps are switched off on the server. */
  static Connections toConnections(Response r) {
    java.util.List<App> apps = new java.util.ArrayList<>();
    if (r.status == 200 && r.json != null && r.json.optJSONArray("apps") != null) {
      org.json.JSONArray array = r.json.optJSONArray("apps");
      for (int i = 0; i < array.length() && i < 40; i++) {
        JSONObject a = array.optJSONObject(i);
        if (a == null) continue;
        String provider = a.optString("provider", "");
        String name = a.optString("name", "").replaceAll("[\\x00-\\x1f\\x7f]", " ").trim();
        if (!SoloApi.KNOWN_CONNECTORS.contains(provider) || name.isEmpty() || name.length() > 60) continue;
        String accessText = a.optString("access", "").replaceAll("[\\x00-\\x1f\\x7f]", " ").trim();
        if (accessText.length() > 120) accessText = accessText.substring(0, 120);
        apps.add(new App(provider, name, a.optBoolean("connected", false), accessText, a.optBoolean("builtin", false)));
      }
      return new Connections(true, r.json.optBoolean("pro", false), apps, 200, null, null);
    }
    String code = r.json == null ? null : r.json.optString("code", null);
    String error = r.json == null ? null : r.json.optString("error", null);
    boolean off = r.status == 404 || (r.status == 503 && "connectors_disabled".equals(code));
    if (r.status == 0) error = "Can't reach SOLO AI. Check your connection and try again.";
    if (error == null || error.trim().isEmpty()) error = "Connected apps are unavailable (HTTP " + r.status + ").";
    return new Connections(!off, false, apps, r.status, error.trim(), code);
  }

  // ---- SOLO AI Pro ({@code /api/solo-billing}) ------------------------------------

  /** The account's SOLO AI Pro status. {@code ok} is false when the server couldn't be asked. */
  public static final class BillingStatus {
    public final boolean ok;
    public final boolean pro;
    public final String tier;
    /** "play", "stripe", "manual" or null. */
    public final String source;
    public final String plan;
    public final String status;
    /** When Pro renews or ends, in epoch milliseconds; null when unknown. */
    public final Long expiresAtMs;
    public final boolean autoRenew;
    /** The server's opaque account ID, passed to Google Play as the obfuscated account ID. */
    public final String accountId;
    public final int httpStatus;
    public final String error;
    public final String code;

    BillingStatus(boolean ok, boolean pro, String tier, String source, String plan, String status, Long expiresAtMs,
        boolean autoRenew, String accountId, int httpStatus, String error, String code) {
      this.ok = ok;
      this.pro = pro;
      this.tier = tier;
      this.source = source;
      this.plan = plan;
      this.status = status;
      this.expiresAtMs = expiresAtMs;
      this.autoRenew = autoRenew;
      this.accountId = accountId;
      this.httpStatus = httpStatus;
      this.error = error;
      this.code = code;
    }
  }

  /** The server's answer to a Google Play purchase it was asked to check. */
  public static final class VerifyResult {
    public final boolean ok;
    public final boolean pro;
    public final Long expiresAtMs;
    public final int httpStatus;
    public final String code;
    public final String error;

    VerifyResult(boolean ok, boolean pro, Long expiresAtMs, int httpStatus, String code, String error) {
      this.ok = ok;
      this.pro = pro;
      this.expiresAtMs = expiresAtMs;
      this.httpStatus = httpStatus;
      this.code = code;
      this.error = error;
    }
  }

  public BillingStatus billingStatus(String accessToken) {
    try {
      return toBillingStatus(call("POST", billingUrl, new JSONObject().put("action", "status"), accessToken));
    } catch (JSONException e) {
      return new BillingStatus(false, false, null, null, null, null, null, false, null, 0, "Couldn't prepare the request.", "client_error");
    }
  }

  /** Asks the server to check, record and acknowledge a Google Play subscription purchase. */
  public VerifyResult playVerify(String accessToken, String productId, String purchaseToken) {
    try {
      return toVerifyResult(call("POST", billingUrl, new JSONObject().put("action", "play_verify")
          .put("productId", productId).put("purchaseToken", purchaseToken), accessToken));
    } catch (JSONException e) {
      return new VerifyResult(false, false, null, 0, "client_error", "Couldn't prepare the request.");
    }
  }

  /** Package-private for tests. */
  static BillingStatus toBillingStatus(Response r) {
    if (r.status == 200 && r.json != null && r.json.optBoolean("ok", false)) {
      JSONObject j = r.json;
      String source = j.isNull("source") ? null : j.optString("source", null);
      if (source != null && !source.equals("play") && !source.equals("stripe") && !source.equals("manual")) source = null;
      String accountId = j.isNull("accountId") ? null : j.optString("accountId", null);
      if (accountId != null) {
        accountId = accountId.trim();
        if (accountId.isEmpty() || accountId.length() > 64) accountId = null;
      }
      return new BillingStatus(true, j.optBoolean("pro", false), shortText(j, "tier"), source, shortText(j, "plan"),
          shortText(j, "status"), parseTime(j.opt("expiresAt")), j.optBoolean("autoRenew", false), accountId, 200, null, null);
    }
    String code = r.json == null ? null : cleanCode(r.json.optString("code", ""));
    String error = r.json == null ? null : r.json.optString("error", null);
    if (r.status == 0) error = "Can't reach SOLO AI. Check your connection and try again.";
    if (r.status == 200) error = "SOLO AI returned an unexpected response.";
    if (error == null || error.trim().isEmpty()) error = "Couldn't check SOLO AI Pro (HTTP " + r.status + ").";
    return new BillingStatus(false, false, null, null, null, null, null, false, null, r.status, error.trim(), code);
  }

  /** Package-private for tests. */
  static VerifyResult toVerifyResult(Response r) {
    if (r.status == 200 && r.json != null && r.json.optBoolean("ok", false)) {
      return new VerifyResult(true, r.json.optBoolean("pro", false), parseTime(r.json.opt("expiresAt")), 200, null, null);
    }
    String code = r.json == null ? null : cleanCode(r.json.optString("code", ""));
    String error = r.json == null ? null : SoloApi.cleanLine(r.json.optString("error", ""), 300);
    if (r.status == 0) error = "Can't reach SOLO AI. Check your connection and try again.";
    if (r.status == 200) error = "SOLO AI returned an unexpected response.";
    if (error == null || error.isEmpty()) error = "Couldn't check the purchase (HTTP " + r.status + ").";
    return new VerifyResult(false, false, null, r.status, code, error);
  }

  private static String shortText(JSONObject j, String key) {
    if (j.isNull(key)) return null;
    String v = j.optString(key, "").replaceAll("[\\x00-\\x1f\\x7f]", " ").trim();
    return v.isEmpty() || v.length() > 40 ? null : v;
  }

  /** Error codes are short snake_case words; anything else is dropped. */
  static String cleanCode(String code) {
    return code != null && code.matches("[a-z0-9_]{1,64}") ? code : null;
  }

  /**
   * A time from the server: epoch seconds or milliseconds (number or digits), or ISO 8601.
   * Package-private for tests.
   */
  static Long parseTime(Object value) {
    if (value == null || value == JSONObject.NULL) return null;
    if (value instanceof Number) return epoch(((Number) value).doubleValue());
    String text = value.toString().trim();
    if (text.isEmpty()) return null;
    if (text.matches("\\d{1,16}(\\.\\d+)?")) {
      try {
        return epoch(Double.parseDouble(text));
      } catch (NumberFormatException e) {
        return null;
      }
    }
    try {
      return java.time.Instant.parse(text).toEpochMilli();
    } catch (Exception ignored) {
      // Not plain UTC; try with an offset.
    }
    try {
      return java.time.OffsetDateTime.parse(text).toInstant().toEpochMilli();
    } catch (Exception e) {
      return null;
    }
  }

  private static Long epoch(double n) {
    if (!(n > 0) || Double.isInfinite(n)) return null;
    return n < 1e12 ? Math.round(n * 1000) : Math.round(n);
  }

  static final class Response {
    final int status;
    final JSONObject json;
    final String retryAfter;

    Response(int status, JSONObject json, String retryAfter) {
      this.status = status;
      this.json = json;
      this.retryAfter = retryAfter;
    }
  }

  private Response call(String method, String url, JSONObject body, String accessToken) {
    HttpURLConnection c = null;
    try {
      c = (HttpURLConnection) new URL(url).openConnection();
      c.setRequestMethod(method);
      c.setConnectTimeout(SoloApi.CONNECT_TIMEOUT_MS);
      c.setReadTimeout(20000);
      c.setInstanceFollowRedirects(false);
      c.setUseCaches(false);
      c.setRequestProperty("Accept", "application/json");
      c.setRequestProperty("X-Solo-Client", CLIENT);
      if (userAgent != null) c.setRequestProperty("User-Agent", userAgent);
      if (accessToken != null && !accessToken.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + accessToken);
      if (body != null) {
        byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        c.setFixedLengthStreamingMode(payload.length);
        try (OutputStream out = c.getOutputStream()) {
          out.write(payload);
        }
      }
      int status = c.getResponseCode();
      InputStream stream = status >= 400 ? c.getErrorStream() : c.getInputStream();
      JSONObject json = null;
      if (stream != null) {
        try {
          json = new JSONObject(read(stream));
        } catch (JSONException ignored) {
          // Non-JSON body, e.g. a hosting 404 page.
        }
      }
      return new Response(status, json, c.getHeaderField("Retry-After"));
    } catch (SocketTimeoutException e) {
      return new Response(0, null, null);
    } catch (IOException e) {
      return new Response(0, null, null);
    } finally {
      if (c != null) c.disconnect();
    }
  }

  private static String read(InputStream stream) throws IOException {
    try (InputStream in = stream) {
      ByteArrayOutputStream buffer = new ByteArrayOutputStream();
      byte[] chunk = new byte[8192];
      int n;
      while ((n = in.read(chunk)) != -1) {
        if (buffer.size() + n > MAX_RESPONSE_BYTES) throw new IOException("Response too large");
        buffer.write(chunk, 0, n);
      }
      return buffer.toString(StandardCharsets.UTF_8.name());
    }
  }
}

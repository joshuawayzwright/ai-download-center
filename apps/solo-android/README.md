# SOLO AI for Android

The SOLO AI app from The Solo Service Provider: a Kotlin and Jetpack Compose (Material 3)
client for the shared SOLO API ([contract](../../docs/SOLO-SHARED-API-CONTRACT.md)). It holds
no provider keys. This is separate from `android-app/`, which is the WrightWayz catalogue app.

## Features

- **Streaming conversation:** replies appear as SOLO writes them, with an animated gold and
  blue "aura" while it thinks. **Stop** halts a reply; a stopped reply is shown, marked
  "Stopped", and never joins the history.
- **Answers with sources:** when the server grounds a reply in Google Search, its web
  pages appear as tappable chips under the reply (https only, at most 8) and are saved
  with the conversation.
- **Formatted answers:** headings, lists, quotes, bold and italic text, inline code, code
  blocks with **Copy code**, and https-only links, rendered natively. The parser is safe on
  partial streamed text.
- **Reply actions:** copy, **read aloud** (the phone's own text-to-speech, en-AU), share,
  **regenerate** the latest answer, and **report** (Google Play AI-content policy).
- **Saved conversations:** a history drawer with new, open, **pin** (pinned chats stay in a
  "Pinned" section at the top) and delete (asks first by default; with "Ask before deleting a
  chat" off it deletes at once with **Undo**). Conversations are kept
  in the app's private storage (`conversations.json`, newest 50), excluded from backup and
  device transfer, and removed on uninstall. Settings can delete them all.
- **Voice input:** the system speech-to-text intent. The app never records audio and has
  no microphone permission.
- **Accounts:** sign in, **create a free account** and **reset a password**, all in one
  sheet that appears only when the server enables app sign-in. Both use an 8-digit code
  emailed by `/api/solo-onboarding` and typed into the app (no links or landing pages); after
  a correct code the app signs straight in. The password from the form stays in memory only
  for that step. Create account appears only when the server reports `signupEnabled`, and
  "Forgot password?" only with `recoveryEnabled`. The access token is kept in memory. The refresh token is encrypted with a
  non-exportable Android Keystore AES-GCM key. A temporary error never signs the user out,
  and a refresh can't undo a sign-out.
- **Appearance:** System default, Light or Dark (default Dark), applied at once. Both palettes
  meet WCAG AA contrast; the status and navigation bar icons follow the theme.
- **Voice:** Professional (default: natural pitch, measured pace) or Friendly style, a speaking
  speed (Slower, Normal, Faster), the phone's highest-quality voices first (on-phone before
  online), and spoken replies cleaned of markdown, emoji, links, code and citation markers
  (`SpeechText`). All settings are kept on the phone (`AppSettings.kt`).
- **Settings:** appearance, chats, voice, account details, plan and messages left today, sign out, delete
  conversations, **delete account** (in the app, with confirmation; also clears this
  phone's conversations), request deletion by email, privacy, terms, contact, open-source licences and version.
- **Sole-trader tools (1.8.0):** templates for a quote, invoice wording, a follow-up message
  and job notes put a ready prompt in the message box to check and send, plus an on-device
  Australian GST calculator (add or remove 10%, rounded to the cent). Job notes can be
  dictated with the phone's speech recognition and summarised in one tap.
- **Share, widget and shortcuts (1.8.0):** text shared from another app fills a new chat
  (never sent automatically); a home-screen widget and app shortcuts open a new chat or voice.
- **Export (1.8.0):** share a conversation as text, email it, or share or save it as a PDF,
  all made on the phone (FileProvider, no storage permission).
- **Reminders (1.8.0):** "Remind me" on a reply sets an inexact local notification with
  WorkManager. Notification permission is asked for only then; Settings can cancel them all.
- **First run (1.8.0):** a three-page introduction shown once (with Skip), example questions on
  the empty chat, and a dismissible "Share SOLO AI" card after 5 replies, at most every 30 days.
- **1.9.1 connections (SOLO AI Pro, built in, no sign-in):** Weather (server: MET Norway, needs `SOLO_WEATHER_ENABLED=true`), and four cards that open the phone's own apps with everything filled in (`PhoneIntents`): Phone calls (`ACTION_DIAL`), Directions (Google Maps directions link), Email app (`ACTION_SENDTO` mailto) and Phone calendar (`ACTION_INSERT` into `CalendarContract`). No permissions; the server never runs these cards. `SoloApi.cleanOpen` re-checks every field.
- **1.9.1 smoother:** Settings and Tools slide in and out, the welcome screen fades into the chat, your messages fade in, live replies grow smoothly (`animateContentSize`) and the list glides with new lines unless you scrolled up (`followEnd`), a "latest message" button, cards that sink when pressed (`pressable`), a gold edge on the welcome icon and a haptic tap on Confirm. Shared timings live in `ui/Motion.kt`.
- **1.9.0 job photos (SOLO AI Pro):** take or choose one photo per message. The app shrinks it on the phone (1280 px, JPEG) and sends it with that message only; the server needs `SOLO_PHOTOS_ENABLED=true`. No camera or storage permission.
- **1.9.0:** new icon (bold gold S with a small star on navy). Read aloud prefers
  Google's natural online voice and swaps in the same voice's on-phone copy while offline
  (`VoiceCatalog.reachable`), and says written shorthand such as "A$95/hr" naturally
  (`SpeechText.say`).
- **Attachments (built, off):** photo and file attach UI behind `FeatureFlags.attachments`,
  off unless built with `-PSOLO_ATTACHMENTS=true` (never in release). The server does not
  accept attachments yet.
- **Design:** branded splash screen, the approved SOLO AI icon (adaptive, round and
  themed), the bundled Inter typeface (SIL OFL; licence in `res/raw`), edge-to-edge
  layout, TalkBack labels and 48dp targets.
- **Honest states:** "isn't open yet", "sign in", "offline" and "can't confirm your sign-in"
  cards. The app never fakes a reply.

## Structure

| File | Role |
| --- | --- |
| `MainActivity.kt` | Splash, edge-to-edge, hosts the Compose UI |
| `ChatViewModel.kt` | All app logic: service checks, accounts, streaming, history, reporting, read aloud |
| `ui/` | Compose screens: `ChatScreen`, `Components`, `Sheets` (sign-in, report), `SettingsScreen`, `Theme` |
| `MarkdownText.kt`, `HistoryStore.kt`, `ChatModels.kt` | Pure Kotlin parser, storage and models |
| `SoloApi.java`, `AccountApi.java`, `Conversation.java`, `SessionStore.java` | Tested protocol core: chat with SSE streaming, native sign-in and reporting, contract limits, encrypted session |

## Build and test

Requires JDK 21 and the Android SDK (platform 36). The Gradle wrapper is included.

```bash
cd apps/solo-android
./gradlew :app:testDebugUnitTest   # protocol, parser, storage and Compose UI tests (+ Play screenshots)
./gradlew :app:lintRelease
./gradlew :app:assembleDebug       # test APK (package suffix .debug)
./gradlew :app:bundleRelease       # release .aab (unsigned unless signing is configured)
```

`SoloAppUiTest` drives the real Compose app against a scripted local server and writes the
1080×2160 Play screenshots to `app/build/play-screenshots/`. The opt-in contract tests
(`BackendContractTest`, `AccountBackendContractTest`) run the HTTP clients against real
SOLO handlers when `SOLO_BACKEND_*_URL` is set.

### Release signing (never commit keys)

Signing values come from environment variables or `~/.gradle/gradle.properties`:
`SOLO_UPLOAD_STORE_FILE`, `SOLO_UPLOAD_STORE_PASSWORD`, `SOLO_UPLOAD_KEY_ALIAS`,
`SOLO_UPLOAD_KEY_PASSWORD`, plus `SOLO_VERSION_CODE` (increase it on every upload).
`*.jks`, `*.keystore` and `keystore.properties` are git-ignored.

### Endpoint

Defaults to `https://thesoloserviceprovider.com.au/api/solo-chat`. Override with
`-PSOLO_API_URL=https://...`. The URL must use HTTPS.

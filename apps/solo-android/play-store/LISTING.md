# SOLO AI: Google Play store listing

Draft listing text and graphics for Play Console (**Grow → Store presence → Main store
listing**). Use these only once the conditions in "Before you upload" are met.

| Field | Value | Limit |
| --- | --- | --- |
| App name | SOLO AI: Sole Trader Assistant (live until now: SOLO AI: Business Assistant) | 30 (30) |
| Short description | Quotes, follow-ups, job notes & GST. The AI assistant for Aussie sole traders. | 80 (78) |
| Category | Productivity | |
| Contact email | hello@thesoloserviceprovider.com.au | |
| Website | https://thesoloserviceprovider.com.au/solo-ai.html | |
| Privacy policy | https://thesoloserviceprovider.com.au/privacy.html | |

## Full description (2,462 / 4,000 characters, describes 1.9.0)

Rewritten 17 Dec 2026 for downloads: the first lines answer who it's for and what it does, sole-trader search terms are up front, and the 1.9.0 Pro features (job photos, Meet links, Docs & Sheets) are listed.

```
Less time on admin, more time on the job. SOLO AI is the AI assistant built for Australian sole traders, tradies and freelancers. Write a quote, follow up a payment, tidy your job notes or work out GST, straight from your phone.

Free to start: 10 messages a day.

BUILT FOR SOLE TRADER ADMIN
• Quotes: describe the job and get clear, professional wording ready to check and send
• Follow-ups: polite messages for quotes that went quiet and overdue payments
• Invoice wording, job notes and emails to customers
• Job notes by voice: talk it through and SOLO tidies it into a clear summary
• GST calculator: add or remove 10% GST in one tap, works offline
• Reminders: set one on any reply so follow-ups don't slip
• Job photos (Pro): take or choose a photo and SOLO describes what it sees, so you can quote faster

ASK ANYTHING, GET CLEAR ANSWERS
• Plan your week, your jobs and your priorities
• Draft social posts and replies to reviews
• Think through problems and decisions step by step
• When a question needs current information, SOLO searches the web and shows the pages it used

CONNECT YOUR GOOGLE APPS (PRO)
• Google Calendar: add jobs and appointments, with a Google Meet link for video calls
• Google Contacts, Tasks, Drive, Docs & Sheets
• Gmail: send emails from your own account
• SOLO always asks first. It never sends an email or changes your calendar without your OK

WORKS THE WAY YOU DO
• Share text from any app straight into SOLO
• Home-screen widget and shortcuts for a new chat or voice
• Export a conversation as text, email or PDF
• Pin important chats to the top
• Speak your question and have answers read aloud in a natural voice
• Light, dark or follow your phone's setting

HONEST AND IN YOUR CONTROL
• SOLO says when it isn't sure
• Report any reply that's harmful or wrong, right inside the app
• Delete one conversation or all of them, and delete your account from Settings
• No ads in the app

FREE TO START, PRO WHEN YOU NEED MORE
• Free: 10 messages a day
• SOLO AI Pro: unlimited messages (fair use), job photos, and your connected Google apps. A$18.99 a month or A$189.99 a year, including GST. 7-day free trial for new subscribers; cancel anytime in Google Play.

AI replies can be wrong, so check anything important. Don't share passwords, payment details or other sensitive information.

Privacy: https://thesoloserviceprovider.com.au/privacy.html#solo-ai
Made on the Gold Coast, Queensland, by The Solo Service Provider
```

## Graphics

| Asset | File | Play requirement |
| --- | --- | --- |
| App icon | `icon-512.png` (1.9.0: bold gold S with a small star on navy; approved 13 Dec 2026) | 512 × 512 PNG |
| Feature graphic | `feature-graphic-1024x500.png` (1.9.0, new icon) | 1024 × 500 PNG/JPEG |
| Phone screenshots (1.9.0, use these) | `screenshots/1.9.0/`, captioned, in upload order | 2–8 images, 1080 × 2160 (2:1) |
| Phone screenshots (1.8.0, old avatar) | `screenshots/1.8.0/1-clear.png` … `8-light.png`, captioned | 2–8 images, 1080 × 2160 (2:1) |
| Phone screenshots (1.1.0, old) | `screenshots/1-welcome.png`, `2-conversation.png`, `3-follow-up.png`, `4-plan-my-week.png` | 2–8 images, 1080 × 2160 (2:1) |

The screenshots are rendered from the real app UI by `SoloAppUiTest`, using a scripted
sample conversation. Regenerate them with
`./gradlew :app:testDebugUnitTest --tests '*SoloAppUiTest'` (output:
`app/build/screenshots/`, also in CI's `solo-ai-android-reports` artifact). Once chat is live, replace them with captures from a real
phone showing real SOLO replies.

The feature graphic uses Inter, the brand's body font. The brand headline font (Montra) wasn't
available. Replace it if you have a licensed copy.

## Before you upload

The full description above describes 1.8.0 (December 2026). Every feature it lists is live in 1.8.0; photo and file upload is built but switched off, so it is deliberately not listed (1.9.0 adds job photos for Pro). The conditions below were for the original 1.1.0 text and are kept for history:

- **Free sign-up.** Creating an account, the 8-digit verification code and the password
  reset code all work for a new address, through `/api/solo-onboarding`. That needs custom SMTP on the commercial Supabase project; Supabase's
  built-in email only reaches project team members.
- **Answers with sources.** Google Search grounding is switched on in `/api/solo-chat`.
- **Account deletion.** `delete_account` is deployed.
- **Privacy notice.** It covers public accounts, Google Search grounding and in-app account
  deletion.

Until then, keep using the 1.0.0 text (invite-only early access, no sources). Listing
features that don't work yet breaks Play's policies and the brand rule against presenting
unfinished features as live.

**Play Console data safety and account deletion.** The app creates accounts, so Play needs
an account deletion URL as well as the in-app option, for example
https://thesoloserviceprovider.com.au/privacy.html#solo-ai with the deletion steps.

## Release notes: 1.9.1

Paste into "What's new" for the 1.9.1 release (en-AU, under 500 characters; this one is 400):

```
Smoother all round: screens slide, messages fade in, and the chat glides along as SOLO writes, with a button to jump back to the latest message. Five new connections for SOLO AI Pro, no sign-in needed: weather for your jobs, call a customer, start directions, write an email in your own email app, and add a booking to your phone calendar. SOLO gets everything ready and you press call, send or save.
```

Upload the new bundle (version code 14). No new screenshots are needed.

**Before the release goes live:**

1. Deploy the website change that adds the new connections (it also lets the app send more
   connected apps at once; an older website refuses more than 8).
2. Weather only: read and accept MET Norway's terms at https://api.met.no/doc/TermsOfService
   (they require a person to accept them), then add `SOLO_WEATHER_ENABLED` = `true`
   (Production) in Vercel and redeploy. Until then Weather is not listed.

**Data safety: no change.** Calls, directions, email and calendar open the phone's own apps,
and nothing new leaves the phone: the details are part of the chat, which is already declared.
Weather sends only a map point from our server to MET Norway, not from the phone.

## Release notes: 1.9.0

Paste into "What's new" for the 1.9.0 release (en-AU, under 500 characters; this one is 420):

```
SOLO AI Pro: send a job photo. Take or choose a photo and SOLO describes what it sees, so you can quote faster. A fresh new look: SOLO AI has a new icon. Read aloud sounds more natural: Google's natural voices when you're online, your phone's own voice offline, and prices read the way a person says them. Pro can also add a Google Meet link when SOLO books a video call. Google Drive is now Google Drive, Docs & Sheets.
```

Upload the new bundle (version code 13). In **Store presence → Main store listing → Graphics**,
replace the app icon with `icon-512.png`, the feature graphic with
`feature-graphic-1024x500.png`, and the phone screenshots with `screenshots/1.9.0/` (new icon,
job photo screenshot added).

**Before the release goes live, switch photos on in Vercel:** add the environment variable
`SOLO_PHOTOS_ENABLED` = `true` (Production) to the website project and redeploy. Until then a
Pro user who sends a photo sees "Sending photos isn't available yet." and can resend without it.

**Data safety changes: add Photos.** Job photos are sent off the phone, so update
**App content → Data safety**:

- Data types → **Photos and videos → Photos**: collected, **not shared** (Google's Gemini API
  processes it for us as a service provider).
- Processed ephemerally: **yes** (sent for one reply, never stored).
- Required or optional: **optional** (users choose to add one; Pro only).
- Purpose: **App functionality**.
- Encrypted in transit: yes (already declared). Deletion request: unchanged.

The app asks for **no new permissions** for photos: it uses the camera app
(`ACTION_IMAGE_CAPTURE`, saving into the app's private cache through the existing FileProvider)
and Android's photo picker. The new `ACCESS_NETWORK_STATE` permission only lets the app check
whether the phone is online, to pick the natural online voice or the on-phone one; nothing is
collected or sent. A Meet link is created by Google Calendar on the existing Calendar
connection, after the user taps Confirm.

**Photo limits.** Photos count toward the existing Pro fair-use daily limit. There is no
separate photo cap yet; adding one needs a database change.

**Google Business Profile reviews are built but switched off** (`SOLO_GOOGLE_BUSINESS_ENABLED`
unset) and are not part of this release's listing. Before switching it on: Google must
approve the Business Profile API for the Google Cloud project, and the
`business.manage` scope must be added to the OAuth consent screen and verified.

## Release notes: 1.8.0

Paste into "What's new" for the 1.8.0 release (en-AU, under 500 characters; this one is 391):

```
New tools for sole traders: quote, invoice, follow-up and job notes templates, and a GST calculator that works on your phone. Share text from any app into SOLO, start a chat or voice from a home-screen widget, and export a conversation as text, email or PDF. Set a reminder on any reply. Dictate job notes and have SOLO tidy them up. New users get a short introduction and example questions.
```

Upload the new bundle (version code 12). **Data safety does not change:** the tool
templates, GST calculator, introduction, share card timing and reminders all work on the
phone and are stored only in app-private storage. Exports are made on the phone and go only
where the user sends them. Shared text is only placed in the message box; it is sent through
the existing chat only when the user taps Send. Job notes dictation uses the existing
on-device speech recognition and uploads no audio. No new data is collected or shared.

New permissions in the merged manifest: `POST_NOTIFICATIONS` (asked for only when the user
first sets a reminder) plus `RECEIVE_BOOT_COMPLETED` and `WAKE_LOCK`, which WorkManager adds
so reminders survive a restart. No exact-alarm permission is used. Photo and file
attachments are built but switched off (not yet enabled) and are not part of this release.

## Release notes: 1.7.0

Paste into "What's new" for the 1.7.0 release (en-AU, under 500 characters):

```
New settings: pin chats to the top of your list, confirm before deleting a chat (or undo a delete), and choose Light, Dark or your phone's setting. Voice mode sounds more professional, with Professional and Friendly styles, a speaking speed choice, the best voices on your phone first, and replies read without links, code or symbols. Pro now includes unlimited messages (fair use).
```

Upload the new bundle (version code 11). **Data safety does not change:** pinned chats, the
delete confirmation, the appearance choice and the voice settings are all stored only on the
phone (app-private storage, excluded from backup), and read aloud still uses the phone's own
text-to-speech engine. No new data is collected or shared and no permission is added.
Existing users keep the dark look: Appearance defaults to Dark.
Pro now shows "Unlimited messages (fair use)" instead of a daily count; only free accounts
see "N messages left today". If a Pro account reaches the server's fair-use ceiling, the app
says so calmly and notes it resets at midnight UTC.

## Release notes: 1.6.1

Paste into "What's new" for the 1.6.1 release (en-AU, under 500 characters):

```
Better fit on every screen: SOLO AI now keeps clear of the camera notch, the status bar and the gesture bar, in portrait and landscape, including on Android 15 and later. Also includes updated Android components behind the scenes.
```

Nothing changes in Play Console for 1.6.1 beyond uploading the new bundle (version code 10).
It answers three Play Console recommendations on 1.6.0: outdated androidx.fragment, edge to
edge on Android 15+, and deprecated edge-to-edge APIs (see the 1.6.1 pull request for what
is fixed in the app and what remains inside Google and AndroidX libraries).

## Release notes: 1.6.0

Paste into "What's new" for the 1.6.0 release (en-AU, under 500 characters):

```
SOLO AI Pro is here. Subscribe in the app through Google Play for 100 chats a day, connected apps (Gmail, Google Calendar, Contacts, Tasks, Drive & Sheets) and text message and WhatsApp drafts. New subscribers can start with a free week. Find it in Settings.
```

Play Console, before 1.6.0 goes to any track:

- **Subscription.** Create the subscription `solo_ai_pro` with base plans `monthly`
  (A$18.99, auto-renewing every month) and `yearly` (A$189.99, auto-renewing every year). Add a
  free-trial offer (7 days, eligibility "new customer acquisition: never had this
  subscription") to each base plan. The app reads prices and offers from Google Play, so
  nothing in the app changes when prices do.
- **Real-time developer notifications** for the subscription, sent to the server's
  Pub/Sub topic, and the server's service account given access to the Play Developer API
  (view financial data, manage orders and subscriptions). The server acknowledges each
  purchase; an unacknowledged one is refunded by Google after three days.
- **Licence testing.** Add the testers' Google accounts under Setup → License testing so
  they can buy without being charged.
- **Data safety.** Add "Purchase history" (collected, for app functionality and account
  management, not shared). Google Play processes the payment; the app never sees card
  details.
- **Full description.** Only once Pro is live on production, add a short "SOLO AI PRO"
  section with what it includes and that it's a subscription through Google Play. Don't
  mention buying anywhere else, and don't link to the website shop.

## Release notes: 1.3.0

Paste into "What's new" for the 1.3.0 release (en-AU, under 500 characters):

```
New for Pro testers: connect Google Contacts, Tasks and Drive (only files you pick), add Calendar bookings, and ask about travel times and places with Google Maps. SOLO never changes anything without your tap on Confirm.
```

Play Console: before this goes beyond testers, update Data safety for contacts, calendar,
tasks and files the user picks; each is read on the server for that user's reply, not stored.

## Release notes: 1.2.1

Paste into "What's new" for the 1.2.1 release (en-AU, under 500 characters):

```
Sharper SOLO AI icon: the picture on the home screen and beside replies now shows its full rounded frame.
```

## Release notes: 1.2.0

Paste into "What's new" for the 1.2.0 release (en-AU, under 500 characters):

```
New for testers: connect Google Calendar (read-only) in Settings > Connected apps, then ask "What's on this week?". Read aloud now works on more phones and speaks on the first tap. New sign-up codes can be requested after 60 seconds, and the code email tells you to check Spam.
```

Play Console: update Data safety before this release goes beyond testers. The app now
lets users connect Google Calendar; event titles, times, locations and busy status are
read by the server for that user's reply (not stored, encrypted in transit). The stored
Google connection key is encrypted and deleted on disconnect or account deletion.

## Release notes: 1.1.1

Paste into "What's new" for the 1.1.1 release (en-AU, under 500 characters):

```
Smoother display on Android 15 and newer: SOLO AI now draws edge to edge, with the top bar, chat box and keyboard kept clear of the system bars. Updated Android libraries.
```

Technical note: 1.1.1 removes the app's own deprecated window bar colours and updates
androidx.activity (1.13.0) and core-splashscreen (1.2.0). AndroidX still contains
version-gated calls to `Window.setStatusBarColor` / `setNavigationBarColor` /
`setDecorFitsSystemWindows` for Android 14 and older (EdgeToEdgeApi26/29/35 and Compose
`ViewCompatShims`). They never run on Android 15+, but Play's static scan may still list
them. Play treats that notice as a recommendation, not a blocker.

# Play Console notes: Retro Tracker (pl.vashats.retrotracker)

Upload `release/retro-tracker-1.0.aab` (versionCode 1, versionName 1.0). Enrol in Play App Signing; the key
in `release/retro-tracker-key.zip` is the **upload key** (alias `retrotracker`).

## Store listing basics
- App or game: **App**. Free. Category: **Music & Audio**. Tags: Music (Music creation / Radio if offered).
- Texts: `listing-en.md` (default language en-US) and `listing-pl.md` (pl-PL).
- Images: `icon-512.png` (512x512, 32-bit PNG), `feature-1024x500.png`, phone screenshots in
  `screenshots/` (1080x2160, 1:2; they are real renders of the app's UI, produced by `ScreenshotTest`).
- Privacy policy URL: https://vashats.github.io/retro-tracker/ (GitHub Pages; if it is still 404, use the fallback https://github.com/VashaTS/retro-tracker/blob/main/PRIVACY.md, same text, HTTP 200)
- Contact: use the developer's email in the Play Console; the website can be https://github.com/VashaTS/retro-tracker.

## App content
- **Ads:** No ads.
- **Target audience and content:** not designed for children. Choose 18+ (simplest, avoids the Families
  policy) or 13+; do not select under 13. No appeal to children is intended.
- **News app:** No. **Government app:** No. **Financial features:** none. **Health:** none.
- **COVID-19 contact tracing/status:** No.
- **Data safety:** see below.
- **App access:** all functionality is available without login or special access.

## Data safety form
- Does the app collect or share any of the required user data types? **No.**
- Therefore: no data types collected, none shared. The form shows "No data collected" / "No data shared".
- Security practices: data is not collected, so encryption in transit and the deletion request question do not apply.
  (If the form asks: the app has no INTERNET permission and does not transmit anything.)
- Facts for the reviewer:
  - The only local storage is SharedPreferences with the colour theme, background effect, volume, and a flag that
    the notification permission was asked once.
  - SAVE .WAV writes a temporary file to the app cache and hands it to the Android share sheet only when the user taps it.
  - No analytics, crash reporting, advertising IDs, accounts, or third-party SDKs (only AndroidX).

## Content rating (IARC questionnaire)
Category: **Utility, Productivity, Communication or Other**, or "Music/Audio" if the questionnaire offers it.
Answer **No** to everything:
- Violence (any kind, cartoon/fantasy too): No
- Sexuality or nudity: No
- Profanity or crude humour: No
- Controlled substances (drugs, alcohol, tobacco): No
- Gambling or simulated gambling: No
- Horror or fear themes: No
- User-generated content or user-to-user interaction/sharing with other users: No (the app only shares a file or text through the system share sheet when the user chooses)
- Shares the user's location with other users: No
- Allows purchases of digital goods: No
- Unrestricted internet access / web browsing: No (the app has no internet permission)
Expected result: **Everyone / PEGI 3 / USK 0**.

## Permissions to be aware of
- `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MEDIA_PLAYBACK`: music playback with the screen off.
- `POST_NOTIFICATIONS`: the playback notification (asked at runtime on Android 13+ on first launch; the app also works if denied).
- No INTERNET, location, storage, contacts, microphone or camera permission.

## Foreground service declaration (Policy > App content > Foreground service permissions)
- Service: `pl.vashats.retrotracker.audio.PlaybackService`, type **mediaPlayback** (`foregroundServiceType="mediaPlayback"`).
- Explanation text to paste:
  > Retro Tracker is a music generator and player. When the user taps Play, the app synthesises music in real time and streams it through AudioTrack. Users expect the music to keep playing when the screen is off or they switch to another app, as with any music player. The foreground service shows a persistent media notification with Stop and Next actions, requests audio focus, and stops itself when the user taps Stop, when audio focus is lost, or when headphones are unplugged. The service is started only after a direct user action in the foreground activity (Play, Generate or the notification's Next) and runs only while audio is audible.
- User impact if not allowed/deferred: music would stop as soon as the app leaves the foreground.
- Video: Play usually asks for a short screen recording link (unlisted YouTube or Drive). Record: open the app, tap PLAY,
  show the notification with Stop/Next, lock the screen while it keeps playing, then tap Stop in the notification.

## Release checklist
- New personal developer accounts must run a **closed test with at least 12 testers for 14 days** before production access.
- Release name: `1.0`. Release notes (en-US / pl-PL): "First release." / "Pierwsze wydanie."
- Countries: all, or at least Poland.
- AAB checks done: targetSdk 36, minSdk 24, no native code (64-bit not a concern), no INTERNET permission,
  `foregroundServiceType=mediaPlayback` declared, `POST_NOTIFICATIONS` requested at runtime.

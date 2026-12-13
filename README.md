# Sonder v2 — The Living Memory Vault

**A calm, zero-guilt, 100% offline Android diary.**

Sonder is built around real human days: a date can hold several Moments, the
capture sheet takes on the colour of the mood you pick, and heavy days rest in a
private Rain Room. Everything — search, Sparks, backups — happens on the phone.

- **No accounts, no cloud, no analytics, no streaks.**
- ISO dates in SQLite (`YYYY-MM-DD`), DD-MM-YYYY everywhere you see them.
- Release APK ≈6 MB: Compose + SQLCipher, no model files.

## What is in v2.4.0

- **A Chapter is now a place you can walk through.** Tap any Chapter on Home or
  Calendar to open a single scrollable view: cover, title, date range, an active
  badge, and the actions you already had (Edit, Close, Recap, Cover).
- **Pulse.** An adaptive strip of the Chapter's days: one bar per day up to two
  weeks, per week up to four months, per month beyond that. Bars take the mood
  wash of the days they hold, grow with the Moment count, and stay hollow where
  nothing was written. Tap a segment to narrow the stream; tap it again to clear.
- **Polarity.** The Chapter's ceiling and floor, side by side. Auto-selection
  reads the day's mood extremes; pinning a Moment as High, Low, or Anchor always
  wins. When there is no honest contrast the view shows one full-width Anchor
  instead of inventing a "worst" Moment. Long-press any Moment in the stream to
  pin it.
- **Mind Share.** Confirmed Sparks for this Chapter only, merged with recurring
  words from its own Moments. Chips carry their Spark kind, weight by how often
  they return, and — in Chapters longer than three weeks — mark early-only,
  late-only, or constant threads. Rain Room and Unsent Moments never leak in.
- **Mood ratio.** A thin segmented bar plus a quiet line such as
  `19 moments · 11 photos · 3 voice notes · mostly late night`, derived honestly
  from the Chapter's timestamps.
- **Stream modes.** `All` is chronological and respects the Pulse and Mind Share
  lenses. `Artifacts` is a photo grid with the full-screen viewer and inline voice
  notes. `Private` appears only when the Chapter holds Rain Room or Unsent
  Moments and stays behind the existing vault PIN with `FLAG_SECURE`.
- **Chapters follow dates, with exceptions.** A Moment belongs to every Chapter
  whose range covers its date (an active Chapter stops at today). Capture shows
  preselected Chapter chips so you can exclude it or pin it into an out-of-range
  Chapter. Only the exceptions are stored.
- **Database v5 and backups v5.** Manual polarity pins live on the Chapter row;
  a new `moment_chapter_override` table stores include/exclude edges. Encrypted
  backups round-trip both and still restore v1–v4 archives.
- **`Myself`** joins the default Sparks, and narrow screens no longer push
  Chapter titles, chips, or action buttons past the right edge.

## What was in v2.3.0

- **Sparks, not a tagging system.** One string is one Spark ("Arshi", "the
  terrace", "chai") and can belong to many Moments. A badge (Spark, Person,
  Place, Thing) is editable and never splits a thread.
- **Editable everywhere.** Rename a Spark across every Moment, change its
  badge, remove it from one Moment, or merge two Sparks. Renaming onto an
  existing Spark merges them instead of creating a duplicate.
- **Selection-to-Spark.** Select any word while writing and tap
  “＋ Make ‘X’ a Spark”. No custom toolbar, no hidden gesture.
- **“We noticed” is recurrence, not guesswork.** A word is only suggested after
  it appears in two separate saved Moments, and words that fill most of the
  vault are ignored. Keep one and it becomes a Spark on every Moment that
  carries it; dismiss one and it never comes back. Dismissals are backed up.
- **Ordinary search is back.** Search your body text and confirmed Sparks
  lexically: case- and accent-insensitive, every word must match, and Spark
  matches rank above passing mentions.
- **Photos open full-screen.** Tap any thumbnail to view it edge-to-edge, swipe
  between a Moment’s photos, double-tap to zoom, and read its caption.
- **Clearer mood choice.** The selected pill has a stronger fill, border and
  bold label; the sheet states “You chose: …”; the ambient wash is deeper; and
  primary buttons keep full contrast. The app never infers or announces a mood
  you did not choose.
- **Leaner by 30 MB.** MiniLM, ONNX Runtime, the embedding table and worker,
  tone routing and `ml_suggested_weather` writes are gone. The APK drops from
  ≈36 MB to ≈6 MB.

## What was in v2.2.0

- **Multiple Moments per day** with an in-place `MIGRATION_1_2` from the v1 vault.
- **Discrete “4 + Blend” mood bar** — Bright, Warm, Ordinary, Heavy, or a compact
  *Hard to name* pill. Tap one mood or a second to blend; the sheet's ambient
  gradient follows the chosen wash. Icons are minimal line art over ~20%
  translucent colour, never solid blocks.
- **Mood calendar** — a day with one mood gets a quiet wash and its line icon;
  two moods get a 45° diagonal split with the first-selected icon centred.
- **Emergent day weather** derived from all Moments — a heavy morning never
  erases a golden evening. Colour is always paired with a geometric marker.
- **Text + ≤90 s voice notes** (AAC mono 16 kHz, app-private `audio_vault/`,
  pause/resume recording, playback with scrubbing).
- **Optional photos**: up to 3 per Moment, each with a short caption — add from
  the Android Photo Picker or take one with the system camera (no storage or
  camera permission). Files are copied into `photo_vault/` under opaque UUID
  names and included in encrypted backups.
- **Fast start and save**: the one-time database upgrade/encryption runs behind
  a short splash off the UI thread, and the capture sheet closes as soon as the
  words are stored. Search waits for a short pause in typing, derived vault
  state is built off the main thread, and the ambient glow is composited on the
  GPU instead of redrawn every frame.
- **Chapters**: title, accent, solid/dashed/dotted underline, planned end date,
  quiet 7-day check-in, optional cover photo, and a shareable recap card.
- **Editable Sparks**: rename globally, merge duplicates, change badges,
  autocomplete from your own vocabulary, and keep or permanently dismiss
  recurring “We noticed” words.
- **Rain Room + Unsent drawer**, isolated from counts/search, with an optional
  separate vault PIN, biometrics, and `FLAG_SECURE` on sanctuary screens.
- **“Open When” envelopes**: seal a Moment until a future date; a notification
  and Home card appear when it unlocks; opening it files a readable Moment.
- **5-day Welcome Back** banner and **Re-read Roulette** (gated at 50 Moments).
- **Guardrailed insights**: at least 8 matching Moments and ≥15 % lift over your
  own sunlit baseline. An “Early pattern” badge shows under 30 Moments.
- **Lexical search** runs over body text and confirmed Sparks on the phone:
  case- and accent-insensitive, all query words required, with Spark matches
  ranked above body mentions. No model, no index rebuild, no network.
- **Database encryption at rest** via **SQLCipher**, with the passphrase wrapped
  by an Android Keystore AES-GCM key. Existing plaintext `sonder.db` files are
  copied into an encrypted database and verified row-for-row before swapping.
- **Home-screen widget** (Glance) showing today’s weather label and Moment count.
- **Navigation Compose** now drives the five destinations.
- **Room `MigrationTestHelper`** test proves a v1 vault survives `MIGRATION_1_2`.
- **Backups**: CSV export plus an AES-256-GCM `.sonder` archive (PBKDF2-HMAC-
  SHA256, 120k iterations) that round-trips text, audio, photos, chapters,
  envelopes, day moods and dismissed suggestions. Unconfirmed observations are
  never exported and older backups restore without them.
- **App lock** re-locks after 20 seconds in the background, and leaving the
  Rain Room locks its separate PIN.
- **Privacy**: `allowBackup=false`, cloud/device-transfer rules block the vault,
  permission-trimmed manifest (notifications, boot, mic, biometrics only).

## Get an APK from GitHub (no local Android setup)

1. Push this repository to GitHub (private is fine).
2. Open the repo → **Actions** → **Build Sonder APK** → **Run workflow**.
3. Wait for the green check, then open the run and download:
   - **`sonder-release`** — minified, installable APK ≈6 MB (debug-signed when no
     release keystore secrets are configured).
   - **`sonder-debug`** — larger debug APK with full logging.
4. Unzip the artifact, copy the `.apk` to your phone, and install it (allow
   “install unknown apps” for your file manager).

### Publish a real GitHub Release

```bash
git tag v2.4.0
git push origin v2.4.0
```

The same workflow runs, builds the release APK, and attaches it to a GitHub
Release. To sign with your own keystore, add these repository secrets first:
`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.

Full walkthrough: [`docs/GITHUB_APK.md`](docs/GITHUB_APK.md).

## Build locally

Requirements: JDK 21, Android SDK platform 36, build-tools 36. The first build downloads SQLCipher, Glance and Navigation; later builds work offline.

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
./gradlew assembleRelease      # installable APK (~6 MB)
./gradlew connectedDebugAndroidTest   # migration test (device/emulator)
```

Outputs:

```
app/build/outputs/apk/debug/app-debug.apk
app/build/outputs/apk/release/app-release.apk
```

Install on a connected phone:

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

## Signed Play Store builds

1. Generate and back up a keystore offline:

   ```bash
   keytool -genkey -v -keystore release.jks -keyalg RSA -keysize 2048 \
     -validity 10000 -alias sonder
   ```

2. Base64-encode it: `base64 -w 0 release.jks` (Linux) or `base64 release.jks`
   (macOS).
3. Add the four repository secrets listed above.
4. Push a `v*` tag. Actions builds a signed release APK and a GitHub Release.

`release.jks` and `*.jks` are git-ignored.

## Project records

[`Sonder_Work_Log.xlsx`](Sonder_Work_Log.xlsx) is the living workbook:

- **Overview** — build, version, verification summary.
- **Feature Log** — every v2 feature, phase, status, and where it lives.
- **Work Log** — chronological implementation record with test/build results.
- **Build & Verification** — exact offline/CI commands and APK outputs.
- **Deferred & Risks** — items intentionally left for a later release.

## Known gaps (deliberately deferred)

- **Real-device OEM / Doze / TalkBack QA** — still needs the physical phone.
- **Play Store listing and release signing** — sideload APK uses the debug key;
  add your own keystore secrets before publishing.
- **`MigrationTestHelper` execution** — the test is written; run it with a
  device attached via `./gradlew connectedDebugAndroidTest`.
- **Keystore reset** makes the encrypted database unrecoverable by design; the
  `.sonder` backup is the portable copy.

## Privacy

- The vault never leaves the phone automatically.
- A lost backup password cannot be recovered — that is the point.
- Screenshots are blocked while the Rain Room / Unsent sanctuary is open.

## Project layout

```
app/src/main/java/com/sonder/app
├── chapter           Interactive chapter analytics, pulse, polarity, mind share
├── data/local        Room entities, DAO, database, v1→v5 migrations (schemas 1.json–5.json)
├── data/prefs        DataStore settings (theme, locks, reminder, notices)
├── data/repository   MomentRepository & VaultRepository abstractions
├── mood              4 + Blend mood bar, mood calendar, emergent day weather
├── spark             Spark text helpers, recurrence, “We noticed” suggester
├── reminder          Inexact alarm scheduler + boot/time receivers
├── security          PBKDF2 PIN hashing
├── ui                Root, Home, Capture, Calendar, Threads, Rain Room,
│                     Settings, Lock, theme, shared components
├── util              Dates, audio vault, photo vault, encrypted backups
└── widget            Home-screen widget provider + update helper
```

---
name: family-otp-relay
description: Persistent project brain for family-otp-relay (Android app branded "Improm") — an on-device OTP SMS relay. Use for any work in /Users/sumitc/projects/family-otp-relay: architecture, UX flows, privacy/design decisions, bytecode-derived facts, mobile-first docs rules, and verification commands. Read before exploring or editing; update after every change.
---

# Family OTP Relay — project brain

**Source of truth caveat:** this repo was created from `FamilyRelay.zip` in
`sumitc/widget-playground-v3`. The archive contains **no source code** — only
`.gradle/` cache and compiled `app/build/` artifacts. Everything below was
recovered from the merged `AndroidManifest.xml`, packaged resources, and
`javap` output of the release `.class` files. If real sources are added later,
they win; update this file.

- Repo: `/Users/sumitc/projects/family-otp-relay`
- GitHub: https://github.com/sumitc/family-otp-relay (public)
- Package: `com.familyrelay.local`
- App label shipped in resources: **Improm** (not "Family Relay")
- Version: **2.0.0-alpha23 (`versionCode=44`)** — source of truth is the
  `VERSION` file. Last relay-only release was 1.3.6 / code 21. The archived
  original binary was 1.2.1 / code 6.
- `minSdk 26`, `targetSdk 35`

## Ground rules

- The project is migrating to a real Gradle build (`app/`, AGP 8.7.2,
  Gradle 8.11.1, Java 17, AndroidX). `source/` is still compiled in place
  as `app/src/main/java` plus `../../source`; the decompiled `R.java` is
  excluded because AGP generates it.
- The legacy `scripts/build-apk.sh` (`javac` + `d8` + binary manifest patch)
  remains as a fallback until the Gradle release path has shipped once.
  Do not delete it before then.
- The included `.gitignore` keeps `.gradle/`, `**/build/`, `dist/` and
  `.android-tools/` local. Never force-add build artifacts or the APK.
- Anything stated about behavior must be traceable to the manifest, resources,
  or bytecode. Mark inference as inference.
- **Every update bumps the version.** No commit changes shipped behavior,
  resources, docs or APK without a `VERSION` bump first. See below.

## Versioning (mandatory — Play Store)

Never skip this. The Play Store rejects an upload whose `versionCode` was
already used, even if `versionName` changed.

- `VERSION` is the source of truth: `versionName=2.0.0-alpha1`,
  `versionCode=22`. Gradle reads both values from this file.
- On **every** change: increment `versionCode` by at least 1, update
  `versionName` to match the release, then rebuild the APK and re-run checks.
- `versionCode` is monotonic and never reused or decreased. `versionName` is
  the human-facing label. Keep both in sync across `VERSION`, this skill,
  `README.md` and the generated APK filename.
- `scripts/patch-manifest.py` enforces a strictly increasing code and rejects
  a `versionName` whose UTF-16 byte length changed (the binary string pool
  cannot be resized safely). For a different-length name, regenerate the
  manifest from real sources with aapt2/Gradle.
- `scripts/build-apk.sh` compiles `source/`, dexes it, patches the binary
  manifest from `VERSION`, and signs. Repeated builds never double-increment.
- Output is `dist/Improm-<versionName>.apk` — the **app brand is Improm**, even
  though the repo is `family-otp-relay`. Keep the APK name branded Improm.
- If real Gradle sources are restored, put the bump in `build.gradle` and keep
  `VERSION` identical. Mention the new version in the commit message.

## Architecture map

Components declared in the merged manifest:

| Component | Role |
| --- | --- |
| `MainActivity` | Launcher UI. Programmatic Android views (no XML layouts). Two tabs: **Live**, **People**. |
| `ScanActivity` | Camera QR scanner (legacy `android.hardware.Camera`, `SurfaceView`, background `ExecutorService`). Falls back to pasting QR text. |
| `SmsReceiver` | Listens to `SMS_RECEIVED`; detects OTPs and forwards. Uses `goAsync()`. |
| `SendResultReceiver` | Receives SMS send callbacks (`familyrelay://sent/`), records carrier result. |
| `ControlReceiver` | Handles `BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, and `com.familyrelay.local.PAUSE`. |

Classes under `com.familyrelay.local`:

- `RelayStore` — single `SharedPreferences` store (prefs namespace `family_relay`).
  Holds profile, contacts, selected recipient, `enabled`, `consent_version`,
  `incoming_sim`, `sender_filter`, and event lists (`events` / `otpEvents`).
  Has a `migrate()` step and a change listener used to refresh Live.
- `ContactCard` — immutable `(name, phone)`; normalizes phone numbers,
  serializes to/from a `family-relay-contact` QR payload.
- `PhoneProfile` — reads default-SMS-SIM number via Android, labels it with
  `deviceName()` (device model, not the user's personal name).
- `OtpDetector` — offline regex detector. Context keywords in English and
  Hindi (OTP / one-time password / verification code / ओटीपी / सत्यापन कोड),
  4–8 digit codes, with money/amount patterns explicitly excluded.
- `RelayNotifications` — channel `relay_status`; persistent running/error
  notification with a pause action.
- `UiProtection` — flags windows secure and filters touch events to block
  screenshots/overlays ("Close overlapping apps to use Improm").
- Tests recovered as class names only: `MainActivityTest`, `RelayStoreTest`,
  `SmsReceiverTest`, `ContactCardTest`, `OtpDetectorTest`. Sources absent.

Permissions: `RECEIVE_SMS`, `SEND_SMS`, `POST_NOTIFICATIONS`, `CAMERA` (optional),
`RECEIVE_BOOT_COMPLETED`, `READ_PHONE_NUMBERS`, `HIDE_OVERLAY_WINDOWS`.
Telephony is a required feature. **There is no `INTERNET` permission.**

## UX flows

1. **First run / consent.** User grants SMS detection. Copy explains that only
   new OTP-classified SMS are checked, no contents are saved, and detection
   alone does not enable forwarding. Explicit "Allow local SMS forwarding"
   gate plus `consent_version` tracks the accepted warning.
2. **Profile.** Number comes from the default SMS SIM (or entered once if
   Android cannot supply it). Device model becomes the label. Generates
   "YOUR CONTACT QR". Warning: confirm the number in person; QR is not proof
   of ownership.
3. **People.** Scan another phone's QR (camera or paste), review, then
   "Authorize contact" to register locally. Cannot register own number;
   max 50 contacts. Select exactly one recipient ("Use for forwarding").
4. **Forwarding controls.** Master ON/PAUSED action lives inline on Live and
   on the selected People row. Rules, sender filter and SIM choice were
   removed in 1.3.1 as confusing; there is no settings popup.
5. **Live.** New OTP SMS appear with send/skip status. Ordinary SMS never
   appear. Skips are explicit: paused, unregistered sender, own number,
   recipient loop, sender not allowed, inconsistent SMS parts, >1,600 chars,
   duplicate fingerprint, missing profile/recipient.
6. **Offline detector test.** "Try the offline detector" with a sample SMS;
   purely on-device, sends nothing.
7. **Pause anytime** from the app or notification; revoke registration and
   clear the activity log independently.

Forwarded messages are prefixed `[Family Relay]` and sent in full to one
trusted person (including sign-in/payment codes). Forwarding is **one-way**.

## Design decisions (locked unless changed)

- **D1 Local only.** No internet permission, no cloud models; QR scan and OTP
  detection run on-device.
- **D2 Metadata-only logging.** Event log stores kind/sender/status/time/
  fingerprint — never message bodies or OTP codes.
- **D3 Explicit, versioned consent** before forwarding; warning states bank,
  payment and sign-in codes are included and carrier charges apply.
- **D4 One-way relay to a single registered recipient**; loop prevention skips
  OTPs from the selected recipient.
- **D5 Regex heuristic detection**, English + Hindi, 4–8 digits, money-like
  messages excluded. Known limitation: can miss OTPs or flag ordinary codes.
  The M4.d golden set (`app/src/test/resources/sms-classifier-samples.txt`,
  32 anonymised SMS) is the gate: add one line per real misfire and keep the
  suite green. Promo words are checked before amount-only markers, but money
  movement verbs still win. Keep promo rules narrow ("I won the match" and
  "free tonight?" must stay personal).
- **D6 Duplicate protection** via SHA-256 fingerprint of `(message, time,
  sender)`; failure of local duplicate check pauses forwarding.
- **D7 Persistent status notification + pause control** required while
  forwarding; boot/package-replace receiver restores state.
- **D8 Screen privacy:** secure flag + overlay/touch protection.
- **D9 Design tokens:** accent `#C64309`, background/status bars `#FFF8F1`,
  sans font, light status bar, RTL supported, no backup, cleartext blocked.
- **D10 Crisp UI (1.2.3+):** Live and People are short — bold headers and
  buttons only. Explanations sit behind a small inline `ⓘ` icon **on the same
  line as its header**, never on its own row. Each explanation is 5–7 words.
  Card/button/text padding is tightened for small screens. Critical consent
  dialogs stay explicit but condensed.
- **D11 Guided setup (1.2.5+):** Live shows exactly one next action — create
  QR → add contact (auto-selected as recipient) → turn on forwarding. There
  is no standalone toggle or separate SMS-detection button: the single
  contextual button advances the flow, and `requestEnable()` requests receive,
  send and notification permissions together. Forwarding settings lives in
  the People tab, not as a third Live button.
- **D12 People-first onboarding (1.2.8+):** Cold start opens **People** until
  at least one contact is registered, then Live becomes the default from the
  next load. The old big page titles are gone; cards carry their own headers.
  People's top row is two directional cards: **SHOW QR / to receive OTPs**
  (others scan yours and forward to you) and **SCAN QR / to forward OTPs**
  (you add them and send them your codes). The tall inline QR preview is
  removed; "Edit details" moved into the QR dialog. Each registered person
  row owns its forwarding action: "Forward here" switches recipient in one
  tap, while the selected row shows "Turn on forwarding" / "Pause
  forwarding". First enable still runs permissions + versioned consent.
- **D13 Friendly QR labels (1.2.9+):** `PhoneProfile.deviceName(Context)`
  prefers the user-set device name: `Settings.Secure["bluetooth_name"]`
  only on API ≤ 31 (it throws `SecurityException` on targetSdk 32+), then
  `Settings.Global.DEVICE_NAME`, then secure/system `"device_name"`.
  All reads are wrapped in `RuntimeException` catch. No new permission:
  `BluetoothAdapter.getName()` needs `BLUETOOTH_CONNECT`, which would
  re-trigger restricted settings on sideloads. Fallback: `Build.MODEL`
  unless it is code-like (no spaces + digits), else `Manufacturer phone`.
  "QR details" prefills this name, hints "Name on your QR", and explains
  "Others see this name on your QR." Users can always override it.
- **D14 Dense controls, visible affordances (1.3.0+):** Each contact is one
  compact row with small actions (38dp targets + content descriptions).
  There is **no** forwarding-rules section: sender filter, SIM switch and
  privacy lines were removed entirely as confusing; "Forwarding settings"
  and "Allowed senders" popups are gone. A divider precedes
  "Try offline detector". SHOW QR renders the QR inline; SCAN QR shows a
  camera glyph. Tapping the QR enlarges it.
- **D15 Single-glyph actions, fixed card order (1.3.2+):** Every action uses
  the same compact `actionButton` with a **single icon glyph, never a word**:
  `⏸` stops running forwarding, `▶` starts/resumes forwarding **and** is the
  "Forward here" glyph, `🗑` removes a contact (ASCII has no trash character;
  the wastebasket glyph is the text equivalent). No `>`, `->`, `||`, `→`,
  `Fwd` or `Bin` labels — the user rejected those. Theme colours only: orange
  accent `#C64309`, soft-orange secondary, 38dp targets + content descriptions.
  Every card's children are strictly **title → subtitle → content**: SHOW QR
  is "SHOW QR / to receive OTPs / QR", SCAN QR is "SCAN QR / to forward OTPs /
  camera". The camera glyph must never render above the title.
- **D16 One pause point, short Live header (1.3.5+):** Once a recipient is
  registered, Live shows only `FORWARDING ON` / `FORWARDING PAUSED`, the
  recipient name and an underlined blue **change setting** link **in the same
  header row**. Tapping it switches to People. There is no pause/play control
  on Live at all: all forwarding changes happen on the People row. Setup
  buttons (Create my QR, Scan contact QR, Paste QR text) stay only while no
  recipient exists. This keeps the Live header short and removes duplicate
  pause points.
- **D17 Registration completes setup (1.3.6+):** Authorizing a scanned or
  pasted QR is the consent moment. The **Authorize and forward** dialog states
  that forwarding turns on and names the risks. Its positive action adds the
  contact, selects them as recipient (pausing an existing recipient first if
  needed), and calls `autoEnable()`. Missing SMS/notification permissions are
  requested in the same flow (`pendingAutoEnable`), then `finishAutoEnable()`
  sets `enabled=true` and refreshes the notification. The user never has to
  come back and tap the row's `▶` button. D3 consent is preserved: no silent
  enable; the warning is in the confirmation the user already accepts.

## UI principles (learned from user — apply to all future designs)

These are essential, not preferences. Apply without being asked again:

- **Show the thing, don't hide it behind a tap.** If a feature is a QR, show
  the QR. If it opens the camera, show a camera icon. A label-only tile adds
  drop-off.
- **One row per item.** Lists use single compact glyphs (`⏸`, `▶`, `🗑`),
  never words or stacked full-width buttons.
- **Controls belong where the object is.** Put primary controls inline with
  the list row or section. Do not hide them in a popup or a distant tab.
- **Popups are for confirmation and detail, not primary actions.** Keep the
  remove confirmation and the enlarged QR dialog; remove settings popups.
- **Separate secondary/test tools with a divider** so they don't compete
  with primary content.
- **Small actions need 38–48dp touch targets and content descriptions.**
  Use single icon glyphs, never words. `▶` means start/resume/forward; `⏸`
  means stop; `🗑` means remove. No `>` or `->` substitutes. Theme colours only.
- **One control point.** Do not duplicate pause/play on Live and People. Keep
  the action on the People row; Live only reports state and links there.
- **Finish the flow in the confirmation.** If the user authorizes a contact,
  select them and turn forwarding on in that same action. Never send them back
  to the list to tap another button. Permissions/risks belong in the dialog.
- **Keep status headers short and inline.** A secondary action such as
  "change setting" belongs in the header row as an underlined blue link,
  never on its own line below the state text.
- **Card child order is fixed:** title, subtitle, then content/affordance.
  Never put an icon before the title. Do not vertically centre a card.
- Explanations stay behind an inline `ⓘ` on the header line, 5–7 words
  (D10). Never add a standalone explanation row.
- **Never confirm a build without load checks.** `npm test` serves
  `dist/index.html` over loopback HTTP and asserts it loads. `npm run apk`
  runs those tests first, then validates the APK archive, manifest version,
  launcher declaration and core DEX classes.

## Distribution constraints (checked 2026-11-20)

**Restricted settings are a sideload-only artifact.** Android 13+ marks apps
from a non-trusted installer (sideload, ADB, "Install unknown apps") as
restricted. Sensitive permissions — SMS, notifications, accessibility, VPN,
device admin — need App info → ⋮ → **Allow restricted settings** first.
Play Store (`com.android.vending`) is a trusted installer, so this gate does
not apply there. Play still does not auto-grant: users tap Allow for SMS and
`POST_NOTIFICATIONS` (33+) and can block a channel.

**Play's SMS policy is the real blocker.** `RECEIVE_SMS` / `SEND_SMS` are
restricted. Current policy requires an **actively registered default SMS,
Phone or Assistant handler**; apps without that capability may not declare
the permissions in the manifest at all, even as placeholders. Improm is a
relay, not a default SMS app, so it does not qualify on a strict reading.

- Exception path: Permissions Declaration Form + **video demo** + extended
  review (weeks). Rejection or removal is a real possibility.
- Also required: privacy policy, Play description documenting the core SMS
  feature, Data Safety declaration for "messages".
- SMS Retriever / SMS User Consent cover **self-verification**, not relaying
  another person's OTP — no drop-in replacement for our use case.
- Policy tightens further on **2027-01-27**.

**Recommendation:** direct APK distribution (or a private F-Droid-style repo)
fits this permission model better for family use. If Play is mandatory,
either rework Improm as a genuine default SMS handler or reduce permissions
before investing in a listing. Do not assume Play upload will "just work".

## Mobile-first page rules (learned — apply to docs in this repo)

Keep the GitHub README short enough to scan on a 360px phone:

- One idea per paragraph; **max 2 sentences / ~240 characters**.
- **Max ~88 characters per line** so wrapping stays predictable.
- A heading every 3–6 lines; no section longer than ~12 lines.
- Bullets over prose; at most one nesting level.
- **No Markdown tables** (they scroll horizontally on mobile) — use short
  labeled bullets, e.g. `- **Live** — status feed`.
- Move detail into `<details>` blocks so the initial page height stays small.
- No code blocks longer than ~6 lines; prefer inline `code`.
- Lead with title + one-line value proposition + current status; repeat no
  call to action and no consent paragraph.
- Enforce with `npm test` (see `scripts/test.mjs`); `npm run build` renders a
  compact mobile HTML preview into `dist/`.

## Verification

```bash
npm test        # docs build + mobile rules + HTTP load + UX suite + browser
npm run apk     # all of the above, then build and verify the APK
npm run check:ux       # 16 named cases: Live, People, dialogs, registration
npm run check:mobile   # 360px and 390px browser checks
```

Never report a build as done unless `npm test` printed:
`PASS — ... mobile rules OK`, `PASS — docs page loads over HTTP`,
`UX CHECK PASS — 16 cases`, `MOBILE CHECK PASS — 2 viewports`; and
`npm run apk` printed `APK verified: ...` before `APK ready: ...`.

`scripts/ux-check.py` locks the regressions that already happened: card child
order (title → subtitle → content), ASCII-only actions, identical compact
controls on both pages, no rules section, and dialog action buttons surviving
typing (keyboard resize, validation listeners, no hiding/text watchers).
`scripts/mobile-check.py` uses Playwright Chromium at phone widths to assert
no horizontal scroll, readable text, details that toggle, and no JS errors.
Run the whole suite after **every** change, not just before release.

### APK build (no Gradle project)

`npm run apk` rebuilds the app from source. Steps in `scripts/build-apk.sh`:

- `source/` holds Java recovered by decompiling the archive's release classes
  with CFR. `MainActivity.java` carries the crisp-UI rewrite.
- Compile with `javac --release 17` against `android.jar` + ZXing core 3.5.3,
  then produce `classes.dex` with `d8 --min-api 26`. Tooling comes from the
  local Android SDK (`~/Android/Sdk`) or a cached download in `.android-tools/`.
- The archive's `linked-resources-binary-format-release.ap_` supplies the
  binary `AndroidManifest.xml`, `resources.arsc` and `res/`.
- `scripts/patch-manifest.py` rewrites the binary manifest's version fields
  from `VERSION` before packaging.
- Resources + DEX are zipped (stored), then aligned and signed with
  uber-apk-signer 1.3.0 (APK Signature Scheme v2 + v3) and verified. Output:
  `dist/Improm-<versionName>.apk`.
- Signer download is checksum-pinned to
  `e1299fd6fcf4da527dd53735b56127e8ea922a321128123b9c32d619bba1d835`.
- The keystore lives at `signing/family-relay.jks` (gitignored); password comes
  from `KEYSTORE_PASS` or defaults to `FamilyRelay2026`.
- This is a **new local signing key**, so it cannot update an existing install
  of the original release. Uninstall first, then sideload.
- APK files stay in `dist/`, which is gitignored — do not commit binaries.

To re-derive architecture facts from the local artifacts:

```bash
CP=app/build/intermediates/javac/release/compileReleaseJavaWithJavac/classes
cat app/build/intermediates/merged_manifest/release/processReleaseMainManifest/AndroidManifest.xml
javap -classpath "$CP" -p -constants com.familyrelay.local.RelayStore
javap -classpath "$CP" -p -c -constants com.familyrelay.local.SmsReceiver
```

## 2.0 programme: default SMS app (started 2026-12-12)

This is the current product direction. It survives restarts: read this section
before touching UI, manifest, permissions or build files.

### Research: Microsoft SMS Organizer (captured 2026-12-12)

Primary source: the official Play Store listing,
`https://play.google.com/store/apps/details?id=com.microsoft.android.smsorganizer`.
Search engines were blocked (HTTP 402 / CAPTCHA), so this inventory is the
listing plus its review text, not third-party articles.

Facts at capture time:

- Microsoft Corporation, Microsoft Garage project. **Android only**, no iOS
  version. India-focused, 1M+ installs, **3.2 stars / 51.9K reviews**, listing
  updated 2026-12-07. It must be set as the default SMS app to work.
- Play data-safety label: no data shared with third parties; collects app
  activity + app info/performance; encrypted in transit; "data can't be
  deleted". Its own pitch is that processing happens on device.

Documented feature inventory, grouped:

- **Inbox**: auto-organizes messages into Personal / Transactional /
  Promotional; unread filter; star; block spam senders.
- **OTP / transactions**: transactional SMS separated from chat; banks and
  OTPs do not mix with personal threads.
- **Reminders**: automatic reminders for trains, flights, buses, movies,
  hotels, doctor appointments, bill payments; custom reminders.
- **Smart assist**: from a reminder, check PNR, flight status, web check-in,
  book a cab by deep-linking to the right app/page.
- **Money**: expense passbook across bank accounts and wallets, balance view,
  per-account expense list.
- **Travel**: live Indian Railways running status, works offline using GPS;
  share live train location.
- **Backup**: Google Drive auto-backup and restore on a new phone.
- **Messaging UX**: reply from the notification drawer; custom notifications,
  ringtones, font size; dark theme.
- **Language**: select a message and translate between English and
  Hindi/Tamil/Telugu and other supported languages.
- **Offline**: core features work without internet.

Review signals (more useful than the feature list):

- The top complaint is **delayed incoming SMS and OTPs** (15-minute delays,
  expired codes). Reliability, not features, is why it sits at 3.2 stars.
- Users resent forced changes (an "orders" view replacing messages with no
  opt-out) and repeated nag popups.
- **Lesson:** reliability and user control beat feature count. Never silence
  or delete a message the user might need.

Do **not** attribute auto-deletion of OTPs to SMS Organizer. That was an
internal proposal, rejected below (D20). The listing documents separation,
not deletion.

### Goal

Ship **Improm 2.0**: a genuine Android default SMS app (SMS + MMS) that a user
would keep as their daily messenger, with Improm's one-way OTP relay as the
differentiation. Constraints:

- No `INTERNET` permission in Improm. Classification, codes and relay stay on
  device. MMS transfer is performed by the platform's `com.android.mms.service`
  (D24), so picture messages still work without a network permission here.
- Minimal disruption to Android's baseline messaging UX.
- Performance in the same class as the platform/Google Messages baseline.
- Meet Play's default-SMS-handler policy so SMS permissions are legitimate.

### P0 scope (locked, 8 items)

1. True `ROLE_SMS` handler: send/receive SMS and MMS, threads, group threads,
   dual-SIM. Picture messages are downloaded, rendered, composed and sent
   through `SmsManager`; MMS blobs stay on the device (D24).
2. Reliability: no lost, delayed or duplicated messages.
3. Conversation list, search, archive, delete, inline reply from notification.
4. Notification control: grouping, per-thread mute, promotional silence.
5. Personal / Transactional / Promotional classification, rule-based.
6. OTP detect + Codes view + one-tap copy; **no deletion by default** (D20).
7. (removed) Block/spam reporting — deferred out of P0.
8. (removed) Backup/restore — deferred out of P0; say so in onboarding.
9. Dark theme, font scaling, Indic UI.
10. Improm relay: opt-in, one recipient, one control point, visible state.

Non-goals for P0: RCS, chat features/typing indicators, cloud AI, Google Drive
backup, translation, expense passbook, train status, block/report.

### Decisions D18-D25

- **D26 Thread mute is local, messages are not.** Muted thread ids live in
  the `sms_threads` prefs (`ThreadPrefs`). A muted thread posts no
  notification and never joins the summary, but the provider row stays,
  unread counts still rise, and the relay still runs. The thread header and
  the inbox long-press menu toggle the same flag; the inbox snippet prefixes
  "Muted ·". Promo silence reuses the same gate: promos stay on the low
  `promotions` channel and set `setOnlyAlertOnce`, so a burst is one quiet
  child per thread while an OTP still uses the high `codes` channel.

- **D25 Pending picture store is a provider row.** A push becomes a
  parts-less `mms` inbox row (`m_type=130`, `ct_l`, `exp`, `m_size`, `sub`,
  `tr_id`) instead of a prefs list. The provider lists it, and its own thread
  union counts 130. M2.a must update that row in place: delete+insert nulls
  the thread snippet.

- **D18 Default SMS handler (amended by D24).** The relay's Play blocker is
  that `RECEIVE_SMS`/`SEND_SMS` are restricted permissions for non-default
  handlers. Becoming the default SMS app converts that blocker into
  compliance. D18 originally excluded MMS; D24 reverses that after the
  no-`INTERNET` premise was tested and disproved.
- **D19 Light + blue design system replaces orange (2.0+).** One accent
  `#1A73E8`; surfaces white/`#F7FAFD`; dividers `#E3E8EF`; text `#1F2933` and
  `#5F6B7A`; success `#1E8E3E`; promo badge muted `#5F6B7A`. Dark mode uses
  `#0F141B` background, `#8AB4F8` accent. Type: system font, 12/14/16/20/24,
  weights **400 and 500 only** — no 700 and no ALL-CAPS strings. Orange is
  retired; relay ON is green, paused is secondary text.
- **D20 Codes, not deletion.** OTP messages stay in the provider and in their
  thread; a Codes view indexes them across threads. No hidden gaps. Optional
  "Clean up codes" (7/30 days/never) is **off by default**. Manual delete uses
  a 5-second undo snackbar that defers the provider delete; no message copy.
  Rationale: P0 has no backup, we are the message custodian, and the security
  benefit of deleting is theatre.
- **D21 Contacts permission only on demand.** No contacts prompt at startup.
  Compose and recipient picking use `ACTION_PICK`, which returns a name and
  number without `READ_CONTACTS`. `READ_CONTACTS` is requested only in relay
  setup (to search all contacts for the recipient) or from an explicit
  "Show contact names" affordance in the inbox. The inbox is number-only
  until then; initials are derived from digits.
- **D22 Architecture.** Gradle + AndroidX, Java retained, no Compose. The
  system Telephony provider is the single source of truth; **no message
  mirror DB**. Local storage holds only category, archive, mute, OTP cleanup
  queue, drafts and relay state. Receive path is `SMS_DELIVER` (default app
  only): dedupe key `address|body|timestamp|subId` -> one provider insert ->
  classify -> enqueue relay -> notify -> schedule cleanup. Persist before
  notify; forward before any delete. `SMS_RECEIVED` stays only for the window
  before the user grants the role, with the same dedupe key.
- **D23 Play path.** Permissions Declaration describes the full default
  messenger, not "OTP forwarding". Prominent disclosure + affirmative consent
  before SMS access. Store listing shows inbox/thread screenshots and says
  SMS + picture messages, no cloud. Closed testing (12 testers / 14 days) if
  the developer account is new. Privacy policy and Data Safety = no
  collection. `INTERNET` must never appear in the merged manifest.
- **D24 MMS is back in scope (2026-12-12).** Evidence, not preference:
  - `ROLE_SMS` eligibility never required MMS *implementation*, only the
    `WAP_PUSH_DELIVER` receiver and `RESPOND_VIA_MESSAGE` service. Verified on
    an API 35 emulator: once both were declared, the role and all three SMS
    permissions were granted (`GRANTED_BY_ROLE`) with no prompt.
  - The old reason for excluding MMS was "MMS needs `INTERNET`". That is
    false. The emulator's `com.android.mms.service` holds
    `android.permission.INTERNET` and performs the HTTP transfer;
    `SmsManager.downloadMultimediaMessage` / `sendMultimediaMessage` delegate
    to it. Improm can do real MMS **with no network permission and no PDU
    ever leaving the device**.
  - `android.jar` has no public MMS PDU parser or encoder (only provider
    columns). We vendor AOSP's Apache-2.0 PDU code, as other third-party
    messengers do, **repackaged** as `com.familyrelay.local.mms`. The
    platform boot classpath already contains hidden
    `com.google.android.mms.*` classes; app classes with those names lose at
    runtime (`NoSuchMethodError`). Never move this code back.
  - Consequences: conversations come from `content://mms-sms/conversations`
    (SMS + MMS unified), group threads are real, provider part rows own the
    blobs, and delete/archive must cover both tables plus their part files.
    The `WAP_PUSH_DELIVER` receiver is a real downloader, not a stub.
  - Still out: RCS, cloud, transcoding servers, and relaying picture content.
    The relay stays text/OTP only; an MMS is never forwarded.
  - Honest cost: roughly +40-60% on messenger work, two extra milestones, and
    a carrier-MMSC test gate that an emulator cannot satisfy.

### Design: two idioms, not one

The messenger surface copies Android's own patterns: top app bar + search
pill, FAB, 72dp rows with 40dp initials avatars, standard bubbles, long-press
selection, system share sheet. Do **not** apply the glyph-row idiom (D14-D16)
to the inbox. Glyph actions (`▶`, `⏸`, `🗑`) and the inline "change setting"
link stay only inside the branded relay/Codes panel, so the relay rules and
the messenger rules never leak into each other.

### Performance budgets (M0 onward)

- Cold start p50 <= 400ms, p95 <= 700ms on a mid-tier device.
- Receive -> notification p95 <= 500ms.
- Conversation list: <1% dropped frames; search 10k messages p95 <= 250ms.
- APK < 6MB, RAM < 100MB, idle battery < 1%/24h.
- Zero self-inflicted crashes/ANRs in Play vitals.

### Execution plan (replanned 2026-12-12 for MMS)

| M | Deliverable | Exit gate |
| --- | --- | --- |
| M0 | Gradle migration, blue tokens, role request, read-only inbox, `SMS_DELIVER` receive, send, notifications, perf harness | Role granted, receive -> notify <= 500ms, no `INTERNET` |
| M0.5 | MMS spike: vendored PDU lib, fixture push -> download -> persist -> render | One picture renders from a fixture on the emulator |
| M1 | SMS complete: search, archive/delete, inline reply, mute, **unified `mms-sms` conversation layer** | Reliability drills pass; thread list survives MMS rows |
| M2 | MMS receive: push parse, download, parts, group threads, download/retry states, notification with image | Fixture + carrier-device pass |
| M3 | MMS compose: attach via Photo Picker, downscale to carrier max, send, sent/delivered, share-to-message | Picture send verified on a real SIM |
| M4 | Categories, Codes view, OTP copy, optional cleanup | Classifier golden-set gate |
| M5 | Relay port to `SMS_DELIVER`, upgrade path, default-lost handling | D17 flow verified on device |
| M6 | i18n, a11y, dark polish, Play assets, closed track | Pre-launch report clean |

Work rhythm: one chunk at a time from `docs/sms-app/chunks.md`, one VERSION
bump and one commit each. The ledger names the files and provider facts a
chunk needs, so a session starts from that pack, not from the repo.

Unified conversation layer is deliberately in M1, before any MMS UI: writing
the thread list twice costs more than doing it once.

Test plan: unit tests (GSM-7/UCS-2 segmentation, MMS PDU encode/decode
round-trip, dedupe, classifier golden set >= 95% transactional recall, OTP
detector, cleanup scheduler); Espresso / UiAutomator (role request, injected
SMS, injected WAP push fixture, provider writes, inline reply, copy, undo,
dark, 200% font, RTL); reliability drills (process killed mid-receive,
process killed mid-download, storage full, provider locked, dual-SIM failure,
reboot with pending work, 20-message burst); devices Pixel/Samsung/Xiaomi/
Realme/OnePlus, API 26-36, plus one real SIM for MMS.

Instrumentation: no SDK and no network. Local counters + a 500-event ring
buffer, hidden diagnostics screen, user-initiated export via Share/Save.
Crash/ANR data comes from Play Console vitals, which needs no in-app SDK.

### Status log

- 2026-12-12: research captured; P0 and decisions D18-D23 locked; plan
  written. M0 started: Gradle/AndroidX migration, blue tokens, classifier +
  unit tests. No role request is exposed until the `SMS_DELIVER` write path
  exists, because a half-built handler can lose messages.
- 2026-12-12: M0 verified on API 35 emulator. `ROLE_SMS` needs
  `WAP_PUSH_DELIVER` (mime `application/vnd.wap.mms-message`,
  `BROADCAST_WAP_PUSH`) and a `RESPOND_VIA_MESSAGE` service
  (`SEND_RESPOND_VIA_MESSAGE`); with both declared the role and
  `READ_SMS`/`RECEIVE_SMS`/`SEND_SMS` are granted by role with no prompt.
  Measured: receive -> notification 75-208ms, inbox ready 12ms, thread ready
  3ms, compose prefill instant. Fixed a crash: `sms:`/`smsto:` are opaque
  URIs, so `Uri.getQueryParameter` throws; parse `?body=` by hand.
- 2026-12-12: D24 added - MMS returns to scope after proving the platform MMS
  service owns the network. Plan replanned with M0.5 fixture spike, M1
  unified conversation layer, M2 MMS receive, M3 MMS compose, and later
  milestones shifted.
- 2026-12-12: M0.5 verified on API 35 emulator (`2.0.0-alpha2`, code 23).
  Vendored AOSP PDU code lives in `com.familyrelay.local.mms`; the original
  package collides with hidden framework classes and crashed with
  `NoSuchMethodError`. `MmsPushReceiver` parses the notification and calls
  `SmsManager.downloadMultimediaMessage` into a `FileProvider` URI;
  `MmsDownloadReceiver` parses the retrieved PDU and manually persists
  `mms`/`addr`/`part` rows (platform auto-persist defaults off and only
  system uid can enable it). Inbox unions SMS + MMS threads; thread renders
  the picture. Verified: debug fixture stored as `mms #3`, inbox showed the
  MMS-only thread, thread showed a 480x320 JPEG. Release has no debug
  receiver. Real carrier download still needs a SIM.
- 2026-12-12: M1 first slice (`2.0.0-alpha3`, code 24). Inbox scans every
  visible SMS box (not just inbox), so sent-only threads appear; participant
  labels come from `content://mms-sms/conversations?simple=true` +
  `canonical-addresses` (`A, B` or `A + 2 others`). Opening a thread sets
  `read`/`seen` on SMS and MMS and cancels only that thread's notifications.
  Threads have an inline reply bar (1:1 only) that writes `SENT` and reloads;
  the list scrolls to the newest message. New-message `+` in the inbox bar.
  Verified: sent-only thread appeared, unread badge cleared after open,
  reply landed in the same thread and resorting the inbox. Long-press offers
  Mark read/unread (newest incoming only) and Delete via
  `content://mms-sms/conversations/<id>`, which cleans SMS, MMS and parts in
  one provider call; both verified on the emulator.
- 2026-12-12: M1 search + delivery state (`2.0.0-alpha5`, code 26). Inbox
  search now queries the provider (`sms.body LIKE`, `mms part.text LIKE`) and
  collapses hits per thread, so older messages and picture captions surface
  with the matched text as the snippet. `SmsSender` registers delivered
  `PendingIntent`s (`ComposeDeliveredReceiver`), the sent receiver writes
  `STATUS_PENDING`, and the timeline stamps "Sent"/"Delivered"/"Not sent" from
  `sms.status`. Emulator: "Dinner" found thread 2 whose newest message is "On
  my way"; "Sunrise" found both picture threads; sent row read "· Sent".
  Group replies, MMS sending, archive and dual-SIM send selection remain.
- 2026-12-13: M1.a archive (`2.0.0-alpha6`, code 27). Inbox hides archived
  threads, overflow switches to an Archived view with its own empty copy, and
  long-press archives/unarchives. Provider fact corrected on the emulator:
  only the collection URI `content://mms-sms/conversations` with selection
  `_id=?` updates the threads table; `conversations/<id>` updates `pdu`/`sms`
  and throws `no such column: archived`. Verified archive, archived list,
  archived search, unarchive, and that SMS rows survive.
- 2026-12-13: M1.c notification grouping (`2.0.0-alpha7`, code 28). Alerts
  are one per thread, keyed by thread id, inside manual group
  `com.familyrelay.local.MESSAGES`, with one summary ("N conversations", five
  lines). Recount passes the fresh child because `getActiveNotifications` can
  lag a post; summary uses `GROUP_ALERT_CHILDREN` (framework builder has no
  `setSilent`); a child delete intent recounts after swipe. Verified: two
  threads -> two children + "2 conversations"; repeat message replaced the
  child; opening one thread -> "1 conversation"; opening the last -> summary
  cancelled.
- 2026-12-13: M1.d0 SIM probe (`2.0.0-alpha8`, code 29). Emulator API 35
  evidence without `READ_PHONE_STATE`: `getActiveSubscriptionInfoList` is
  empty (not an exception), `getActiveSubscriptionInfoCount` throws
  `SecurityException`, `getDefaultSmsSubscriptionId` returns 1,
  `getActiveModemCount` returns 1, `hasCarrierPrivileges` is false, and
  `SmsManager.createForSubscriptionId(1)` resolves. Decision: dual-SIM UI
  asks for phone state only from the picker, only when modems > 1.
  `DualSim.probe` logs `ImpromDualSim` on every inbox start (temporary).
- 2026-12-13: thread mute folded into M4.c (one alert gate with promo
  silence); ledger order updated so M1.d is next.
- 2026-12-13: M2.a0 pending store spike (`2.0.0-alpha9`, code 30). A push is
  now stored as a parts-less `mms` inbox row (`m_type=130`, `ct_l`, `exp`,
  `m_size`, `sub`, `tr_id`, `thread_id`, `sub_id`). Emulator proof: insert
  accepted, `conversations?simple=true` lists the thread with the subject as
  snippet, the thread view renders a "Message" bubble, and the provider's own
  union already counts 130. Deleting that row nulls the thread snippet, so
  M2.a must update the pending row in place. Debug receiver modes: `push`
  (fields + pending row) and `clear`; default still stores the fixture.
  D8 dual-SIM send marked DEVICE (needs real hardware).
- 2026-12-14: M4.b opt-in cleanup (`2.0.0-alpha14`, code 35). New `Cleanup`
  picks inbox SMS older than 30 days that classify as promotional and do not
  yield `OtpDetector.findCode`; preview count shown before enabling or manual
  run. Manual cleanup deletes and offers Undo (reinserts rows). Weekly
  `JobScheduler` (`CleanupJobService`) is scheduled only when the switch is on.
  Overflow menu has "Auto-clean promos: On/Off" and "Clean up old promos".
  Verified: seeded one old promo + one old OTP -> removed only promo, Undo
  restored it, OTP stayed; toggle flipped On. Debug `DebugCleanupReceiver`
  seeds rows.
- 2026-12-14: M4.c promo silence and thread mute (`2.0.0-alpha15`, code 36).
  New `ThreadPrefs` stores muted thread ids in `sms_threads` prefs; `post`
  returns early for a muted thread, so the message stays unread in the
  provider and never creates a summary child. Thread header gets a
  Mute/Unmute control, the inbox long-press menu gains the same toggle, and
  the inbox snippet prefixes "Muted ·". Promos keep the low `promotions`
  channel and add `setOnlyAlertOnce`, so a burst is one quiet child while an
  OTP still uses the high `codes` channel. Verified: an SMS to a muted thread
  raised the unread count with no alert; unmute restored the alert; a
  two-promo burst produced one child on the low channel. New `ThreadPrefsTest`.
  Next chunk: M4.d classifier golden set.
- 2026-12-14: M4.d classifier golden set (`2.0.0-alpha16`, code 37). New
  `app/src/test/resources/sms-classifier-samples.txt` holds 32 anonymised
  Indian SMS (codes, money/services, promotions, personal) in
  `expected|otp|address|body` lines; `ClassifierGoldenTest` asserts every
  line and needs at least 30. Rule fixes: MOVEMENT verbs still outrank promo
  words, but PROMO now runs before amount-only STRONG, because offers quote
  prices; `flat`/`save` accept multi-digit amounts (the old `flat\s+\d\b`
  failed "flat 60"); bare `win`/`won`/`deal`/`free` were dropped for
  `win a prize`/`you've won` and loan phrases (`pre-approved`, `apply now`,
  `low interest`). Verified: full unit suite green, 32/32 golden lines.
  Next chunk: M5.a relay on the `SMS_DELIVER` path.
- 2026-12-15: M5.a durable relay queue (`2.0.0-alpha17`, code 38). New
  `RelayQueue` (app/src, unit-tested) persists a JSON outbox in
  `relay_queue` prefs before the radio is touched. States: `pending` until
  parts accepted, then `submitted` until sent callbacks confirm every part;
  submitted jobs are never resent (reboot-safe, no duplicates). Failures back
  off 30s/2m/10m via one `AlarmManager` self-broadcast (`ACTION_DRAIN`) to
  `ControlReceiver`; boot/package-replace/re-enable also drain. A partly
  delivered multipart is dropped, not resent. Consent/recipient change is
  terminal. Stale submitted jobs (>15m, no callback) are dropped so they do
  not block the 20-slot queue. `SmsReceiver.process` (called by
  `SmsDeliverReceiver` after provider insert) now enqueues via
  `RelayQueue.forward`; `SendResultReceiver` reports per-part results;
  `MainActivity` drains on enable. Debug-only `DebugRelayReceiver` seeds
  setup/queue/drain. Verified: 7 new Robolectric tests + full unit suite,
  npm test, apk build; emulator smoke showed OTP forwarded once and queue
  emptied (`Sent to carrier; delivery unconfirmed`).
  Next chunk: M5.b relay setup flow.
- 2026-12-16: M5.b relay setup flow (`2.0.0-alpha18`, code 39). `MainActivity`
  adds "Pick from contacts" (system `ACTION_PICK` on `Phone.CONTENT_URI`;
  reads only the returned row, so no `READ_CONTACTS` permission/prompt) and a
  "Show contact names" toggle stored in `RelayStore.showNames` (default on);
  when off, Live/People show the number instead of the name. QR scan, paste
  and manual entry remain. `scripts/ux-check.py` updated to allow that single
  explicit People toggle and to require the detector after the divider.
  Verified: full unit suite, npm test/ux/mobile, APK build; emulator smoke
  showed the new controls on People with no permission prompt.
  Next chunk: M5.c upgrade and default-lost warning.
- 2026-12-16: M5.c upgrade/default-lost warning (`2.0.0-alpha19`, code 40).
  `RelayStore.wasDefaultSms` persists that Improm has held the SMS role
  before (same `family_relay` prefs, so 1.3.6 recipients/config survive
  upgrade). `InboxActivity` and relay `MainActivity` now show an explicit
  "not your SMS app / messages may be missing from the gap" warning only when
  the role was held before but is not now; holding the role sets the flag and
  clears the warning. Verified: unit suite + npm test + apk; emulator smoke
  showed the lost-role copy after removing the role holder.
  Next chunk: M5.d live log and QR in the new shell.
- 2026-12-16: M5.d live log and QR in new shell (`2.0.0-alpha20`, code 41).
  Relay Live keeps the OTP-only activity log (status/sender, never codes) and
  QR pairing. Added inbox overflow entries "Improm relay" (Live) and "Show my
  QR" (People) plus a "Show my QR" action on the Live status card when ready;
  `MainActivity` honors a `tab` extra. Verified: unit suite + npm test + apk;
  emulator smoke showed the overflow entries and People QR screen.
  Next chunk: M6.a dark theme.
- 2026-12-16: M6.a dark theme (`2.0.0-alpha21`, code 42). `Tokens.apply(ctx)`
  refreshes static color fields from `UI_MODE_NIGHT_*`; all four messenger
  screens call it in `onCreate` before building views. Dark palette: background
  `#0F141B`, surfaces `#161E27`/`#1B242F`, outline `#2C3743`, accent `#8AB4F8`,
  text `#E8EAED`/`#9AA5B1`; `ON_PRIMARY` flips to dark ink so text stays
  readable on the dark-mode accent. Relay `MainActivity` uses the same dark
  colors, a dark warning card and no light system-UI flags. New
  `res/values-night/values.xml` themes dialogs, popups and system bars dark.
  No in-app theme toggle: follow system night mode. Verified: unit suite +
  npm test + apk; emulator pass in light and night across all screens.
  Next chunk: Codes OTP hub (relay setup merged into the Codes tab).
- 2026-12-16: Codes OTP hub (`2.0.0-alpha22`, code 43). Codes opens as "Codes
  and forwarding": relay state, recipient, full QR/contact setup, pause/play,
  contact-name toggle and a compact OTP activity log above the read-only codes
  list. Setup dialogs and permissions moved into new `RelaySetup` helper;
  `PhoneProfile`, `RelayQueue.drain` and `UiProtection.show` are now public for
  cross-package reuse. `MainActivity` Live/People remains the advanced shell.
  UX suite grew to 18 cases with `codes.otp_hub` and `codes.read_only`.
  Verified: unit suite + npm test + apk; light/night emulator pass.
  Next chunk: M6.b accessibility and font scaling.
- 2026-12-16: M6.b accessibility and font scaling (`2.0.0-alpha23`, code 44).
  New `Accessibility.hideChildren` makes each inbox, Codes and message row one
  TalkBack announcement. All interactive controls are >=48dp; text containers
  use `minHeight` + `WRAP_CONTENT` so 1.3x system font scale does not clip.
  Added missing action labels (notification, relay link, QR enlarge, scan
  card, pending download) and removed the duplicate clickable Codes row.
  UX suite is 22 cases with `a11y.touch_targets`, `a11y.descriptions`,
  `a11y.talkback_rows` and `a11y.font_scale`. Verified: unit suite + npm test +
  apk; emulator pass at font scale 1.0 and 1.3.
  Next chunk: M6.c Indic strings.
- 2026-12-13: M4.a Codes screen (`2.0.0-alpha13`, code 34). New
  `CodesActivity` lists received SMS whose body passes `OtpDetector.findCode`
  via new `SmsRepository.codes`, grouped Today/Yesterday/Earlier, copy on tap
  or Copy chip, read-only. The inbox Codes chip and a new overflow "Codes"
  item both open it. Verified with three injected OTPs (Today) and older rows
  (Yesterday); pasted the copied code into the search field. No provider row
  removed. M4.b cleanup must skip rows that yield a code.
- 2026-12-13: M2.c picture notification (`2.0.0-alpha12`, code 33).
  `MessageNotifications.post` has a bitmap overload: a received picture
  becomes `BigPictureStyle` with the caption as summary and the bitmap as large
  icon, while text keeps `BigTextStyle`. `MmsDownloader.notifyStored` now uses
  `MmsStore.content` for the bitmap (`preview` only counts parts). Verified via
  `dumpsys notification`: `template=BigPictureStyle`, `android.picture` 480x320,
  `numWithBigPicture=1`; tapping opened the thread.
- 2026-12-13: M2.b group thread replies (`2.0.0-alpha11`, code 32).
  `SmsSender.sendGroup` writes one sent row with the supplied `THREAD_ID` and
  calls `sendMultipartTextMessage` once per participant; 1:1 still uses
  `send`. The thread keeps the reply bar for groups and shows "Sent to X of Y
  recipients" on partial failure. Verified: two-recipient thread logged
  "group sent to 2/2" with one sent row; 1:1 logged "sent 1 part(s)".
  `SmsManager.sendMultipartTextMessage` is single-address. New debug
  `DebugThreadReceiver` seeds a two-recipient thread on the emulator.
- 2026-12-13: M2.a tap to download (`2.0.0-alpha10`, code 31). Pending rows
  render as a "Tap to download" line; retry re-reads `ct_l`/`sub_id` from the
  row; success fills the same row via new `MmsStore.update` (verified row #5
  kept its id, got parts and caption, thread showed one new picture). Failures
  store a reason shown in the row; auto download is a setting (default on,
  skip above 1MB, overflow toggle). Verified auto off/on and failure copy
  "Carrier rejected download (code 7)" with the fake URL. Insert returns
  `m_type=130`; `Telephony.Mms.MESSAGE_TYPE_NOTIFICATION_IND` does not exist,
  use 0x82.
- 2026-12-13: wrote `docs/sms-app/chunks.md`, a chunk ledger that splits
  M1–M6 into session-sized units with file lists, provider facts and
  verification steps. Current pointer: next chunk is M1.a archive view, then
  notification grouping, mute, dual-SIM probe. Archive fact: the provider
  accepts only `archived` on `content://mms-sms/conversations/<id>` updates.

## Known quirks

- Repo name says "family OTP relay" but the app's own UI says **Improm** and
  its relay prefix is `[Family Relay]`. Do not silently rename one to match.
  The signed APK is deliberately named `Improm-<version>.apk`, not
  `family-otp-relay-*.apk`.
- The archive is version 1.2.1 but has no VCS metadata; `versionCode=6`.
- `.gitignore` hides all artifacts, so `git status` looks empty even though
  ~16 MB of build output sits on disk. That is intentional.
- No APK/AAB is present in the archive — only intermediate DEX/class files.
- Enable failures are usually **notifications**, not SMS: `RelayNotifications.allowed()`
  also requires the `relay_status` channel to have non-zero importance. Since
  1.2.6 a blocked channel is re-created at DEFAULT importance, the permission
  result names the exact blocker. The old live
  `SMS: ready/missing • Alerts: ready/blocked` readout was removed with the
  rules section in 1.3.1. Channel ID: `relay_status`.

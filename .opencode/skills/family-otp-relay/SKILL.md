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
- Version: **2.0.0-alpha46 (`versionCode=67`)** — source of truth is the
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

Key components in the current manifest (2.0 SMS app):

| Component | Role |
| --- | --- |
| `InboxActivity` | Launcher and home SMS inbox. App bar (`Messages`), search pill, filter bubbles `All · Personal · Transactions · Codes` (`Filter` enum). Hosts `CodesPanel` in a `FrameLayout` alongside the thread `list` so `Codes` is an in-place filter bubble, not a separate page. Also hosts `relayOnlyMode` (non-default-SMS `Codes and forwarding` gate link opens Codes in place). Forwards `onActivityResult` / `onRequestPermissionsResult` to `CodesPanel`. |
| `ForwardSetupActivity` | Full-screen new-user auto-forwarding wizard (alpha46, `exported=false`), opened by the single `Set up auto-forwarding` button on Codes when `recipient == null`. Step derived from `store.recipient()` (1 scan QR / 2 turn on forwarding), `RelaySetup` with `setAutoEnableOnAuthorize(false)`. |
| `CodesPanel` (in-process view helper, not an Activity) | Codes filter content inside `InboxActivity`: `renderRelay()` header (`recipient == null` -> ONE `Set up auto-forwarding` `primaryButton` opening `ForwardSetupActivity`; `recipient != null` -> alpha45 status header) + cross-thread OTP list (120s cache + silent refresh, SMS `ContentObserver` + `RelayStore` listener while started, per-code `OtpWorkspace.state`, `OtpWorkspace.copyButton`). Owns a `RelaySetup` instance. |
| `CodesActivity` | Redirect shim only (no `setContentView`). Keeps manifest/verify-apk class presence and `CodesActivity.section` (Today/Yesterday/Earlier string ids). `CodesActivity.intent(context, newest)` builds an `InboxActivity` intent with `EXTRA_OPEN_CODES` (`"open_codes"`), `focus_newest` and `CLEAR_TOP | SINGLE_TOP`, so OTP/relay notifications land directly on the inbox Codes bubble. |
| `RelaySettingsActivity` | `More settings` page: plain name + phone people list. Tap a person to switch recipient (`setup.selectContact(contact)`); long-press opens remove confirmation (`confirmRemove`). Hint `settings_switch_hint`. Also holds relay/contact-name/show-names controls. |
| `ThreadActivity` / `ComposeActivity` | SMS thread bubbles, inline reply, delivery ticks, linkified URLs/phones/numbers; compose via `ACTION_PICK` (no contacts permission needed). |
| `ScanActivity` | Camera QR scanner (legacy `android.hardware.Camera`, `SurfaceView`, background `ExecutorService`). Falls back to pasting QR text. Request code 20 from `RelaySetup`. |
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
  screenshots/overlays. `protect(Window)` wraps `setHideOverlayWindows(true)`
  in `try/catch (SecurityException)` because some sideloaded ROMs deny the
  app-op; touch filtering still applies and dialogs never crash.
- `Tokens` (`com.familyrelay.local.sms`) — 2.0 light+blue tokens plus two
  shared button components: `Tokens.primaryButton(context, label, click)`
  (filled `Tokens.PRIMARY` pill, white text, 48dp min height, maxLines 2, no
  ellipsize, contentDescription) and `Tokens.textLink(context, label, click)`
  (plain `Tokens.PRIMARY` 14sp text, NO `setBackground`, 48dp min height,
  maxLines 2). `Tokens.applyInsets(view, insets)` handles nav/IME bottom insets.

Permissions: `RECEIVE_SMS`, `SEND_SMS`, `POST_NOTIFICATIONS`, `CAMERA` (optional),
`RECEIVE_BOOT_COMPLETED`, `READ_PHONE_NUMBERS`, `READ_CONTACTS` (opt-in from the
inbox), `HIDE_OVERLAY_WINDOWS`. Telephony is a required feature. **There is no
`INTERNET` permission.**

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
- **D9 Design tokens (orange retired by D19 in 2.0):** 1.x accent `#C64309`,
  background/status bars `#FFF8F1`, sans font, light status bar, RTL supported,
  no backup, cleartext blocked. 2.0 uses `#1A73E8` on white (`#0F141B` dark).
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
- **D17 Registration completes setup (1.3.6+; wizard exception in D32):** Outside the new-user wizard (e.g. `More settings`), authorizing a scanned or
  pasted QR is the consent moment. The **Authorize and forward** dialog states
  that forwarding turns on and names the risks. Its positive action adds the
  contact, selects them as recipient (pausing an existing recipient first if
  needed), and calls `autoEnable()`. Missing SMS/notification permissions are
  requested in the same flow (`pendingAutoEnable`), then `finishAutoEnable()`
  sets `enabled=true` and refreshes the notification. The user never has to
  come back and tap the row's `▶` button. D3 consent is preserved: no silent
  enable; the warning is in the confirmation the user already accepts.

## UI principles (learned from user — apply to all future designs)

**2.0 guardrails override 1.3.x Live/People glyph rules below.** Rules
D10–D17 (orange accent, `▶`/`⏸`/`🗑` glyph-only rows, 38dp targets, "change
setting" link, Live/People split) belong to the retired 1.3 `MainActivity`
shell. In 2.0 (messenger + Codes inside `InboxActivity`):
- **Codes is a filter bubble, not a page.** Selecting `Codes` in `InboxActivity`
  swaps `CodesPanel` in under the same app bar, search pill (`Search codes`)
  and bubbles. Never launch a separate Activity for the Codes chip.
- **Component guardrails (user was explicit after irregular Codes headers):**
  - `Tokens.primaryButton` ONLY for the single current-step primary action,
    max ONE filled blue button per screen/step (`Set up auto-forwarding` on
    recipient-less Codes home; `Scan their QR` on wizard step 1; `Turn on
    forwarding` or `Done` on wizard step 2).
  - `Tokens.textLink` (plain blue text, no background box) for secondary links
    (`Show my QR to receive codes`, `More settings`). Never a white/outlined
    button box for a secondary action.
  - Standard `android.widget.Switch` (48dp min w/h, content description, no
    `showText`) for forwarding on/off. Never a colored On/Off pill.
  - No nested colored cards, state pills, recipient chips, `more_add_options` /
    "Adding contacts" buttons in the Codes header, or single-line ellipsized
    hints. `OtpWorkspace.status(...)` was deleted for this reason — never
    reintroduce it.
  - Short, crisp strings that wrap (`maxLines(2)` where multi-word, never
    `setEllipsize`); 48dp minimum touch targets and content descriptions on all
    interactive controls.
- **One setup button + one step at a time (D32, user explicit after alpha45):**
  do NOT show bullets, numbered checklists, direction lines or Switches in the
  inbox Codes header for a brand-new user (`recipient == null`). Show ONLY one
  `Set up auto-forwarding` button that opens `ForwardSetupActivity` and walks
  the user through step 1 (scan QR) then step 2 (turn on forwarding). Existing
  setup users (`recipient != null`) keep the alpha45 status header in place
  (D31); never open a separate page for the Codes filter bubble itself.

Still-universal principles (essential, not preferences):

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
- **Finish the flow in the confirmation (scoped by D32).** Outside the
  new-user wizard (`More settings` add contact, D17), authorizing a contact
  selects them and turns forwarding on in that same action. Inside the 2-step
  new-user wizard, step 1 authorizes/selects only and step 2 explicitly turns
  on forwarding with its own consent (`Authorize and continue` -> `Turn on
  forwarding`), so the user sees the recipient before enabling OTP relay.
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
npm run check:ux       # 42 named cases (see below)
npm run check:mobile   # 360px and 390px browser checks
./gradlew :app:testReleaseUnitTest   # 91 Robolectric/JUnit tests at alpha46
```

Never report a build as done unless `npm test` printed:
`PASS — ... mobile rules OK`, `PASS — docs page loads over HTTP`,
`UX CHECK PASS — 42 cases`, `MOBILE CHECK PASS — 2 viewports`; and
`npm run apk` printed `APK verified: ...` before `APK ready: ...`.

`scripts/ux-check.py` (42 cases at alpha46, including `i18n.no_stripped_edge_spaces`) locks: Codes hosted in
`InboxActivity` as an in-place filter bubble (`codes.home_filter_bubble`,
`workspace.single_home`), the Codes workflow header and component guardrails
(`workspace.setup_workflow`, `workspace.component_guardrails`,
`workspace.received_from_and_toggle` standard Switch), `Tokens.textLink`
having no background and no ellipsize, `workspace.qr_and_scan` and
`codes.first_time_scan_and_enable_flow` (scan continues after one-time number
setup, cancel clears pending flags, `requestEnable` keeps `pendingAutoEnable`
across permission request 10), `workspace.settings_people_list` (tap switches
via `setup.selectContact`, long-press `confirmRemove`), QR-only contact
registration, `OtpWorkspace.state` per-code labels (`received_from` via
`ContactCard.samePhone`), notification deep link `open_codes` + `focus_newest`,
relay message confirmation on forwarded code tap, live sync on SMS provider +
relay store observers while `CodesPanel` is started, unread time column, contact
names, theme picker, keyboard `adjustResize` + `Tokens.applyInsets`, 48dp
targets, TalkBack row collapsing, EN/HI string + format parity and
`UiProtection`-backed dialogs.
`scripts/mobile-check.py` uses Playwright Chromium at phone widths to assert
no horizontal scroll, readable text, details that toggle, and no JS errors.
Run the whole suite after **every** change, not just before release.

Robolectric 4.14.1 notes (`@Config(sdk = 34)`):
- `ShadowDialog.getLatestDialog()` exists (`getLatestAlertDialog()` does not).
  AppCompat `AlertDialog` title is `R.id.alertTitle` (`android.R.id.title` is
  null in Robolectric) — search the dialog decorView by expected text.
  Clicking `dialog.getButton(...)` posts work on the main looper: call
  `Shadows.shadowOf(Looper.getMainLooper()).idle()` before and after clicks.
- Grant/deny runtime permissions via
  `Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(...)`
  (plain `Context` shadow overload does not compile).
- Grant SMS role in tests via `ShadowRoleManager.addHeldRole(RoleManager.ROLE_SMS)`.
- `InboxActivity.buildChips()` recreates chip views — re-query chip views after
  a click in tests.
- `RelayStore` prefs file is `"family_relay"`; call `store.saveProfile(card)`
  before `store.addContact(card)`.

### APK build (Gradle release path)

`npm run apk` runs `npm test` then `scripts/build-gradle.sh`, which runs
`:app:testReleaseUnitTest` and `:app:assembleRelease` (AGP 8.7.2, Java 17,
compiling `app/src/main/java` plus `../../source`), copies
`app/build/outputs/apk/release/app-release.apk` to
`dist/Improm-<versionName>.apk`, runs `scripts/verify-apk.py` (manifest fields,
launcher, SMS/MMS components, no `INTERNET`, DEX classes/strings) and prints
`APK verified: ...`, `APK ready: ...` and `shasum -a 256`.

- `app/build.gradle` signs release with `signing/family-relay.jks` (alias
  `familyrelay`, password from `KEYSTORE_PASS` or `FamilyRelay2026`). This
  keystore is unchanged since 1.x/alpha builds, so new APKs update in place.
- `source/` holds the Java originally recovered from CFR (`RelayStore`,
  `RelayNotifications`, `UiProtection`, `SmsReceiver` etc.); 2.0 messenger and
  Codes classes live in `app/src/main/java/com/familyrelay/local/sms/`.
- The legacy `scripts/build-apk.sh` / `scripts/patch-manifest.py` d8+patch
  pipeline is a historical fallback only; do not ship releases with it.
- APKs stay in `dist/` (gitignored). Publish with
  `gh release create v<versionName> dist/Improm-<versionName>.apk --prerelease`
  on `sumitc/family-otp-relay` and always give the user the direct APK URL and
  SHA256.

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

### Decisions D18-D30

- **D27 MMS sender text is sanitized once.** A vendored PDU parser must treat an unknown charset MIB as a decoding failure and fall back to UTF-8 text; `AddressText.clean` then rejects non phone/contact-shaped labels before they reach a conversation title. A bad MMS header or an opaque carrier/group token such as `mfyg63dmn5ptenc7g5pws3tt` renders "Unknown", never a fake person. RBM agent addresses such as `licious_lcb9r7m6_agent@rbm.google.com` are prettified only for display (`AddressText.display`) to `Licious`; the raw address stays intact for provider lookups and replies. The launcher icon is an SMS bubble with a small relay badge at the top right, signalling messenger first, relay inside.
- **D28 Sent and delivered ticks.** Outgoing rows show one tick when the radio accepted the SMS and two green ticks (`Tokens.SUCCESS`) when the carrier delivery report arrives. `DeliveryTicks` reads `Telephony.Sms.STATUS_COMPLETE` for delivery; failed rows keep "Not sent" plus the stored carrier reason from `SendFailures`. Delivery reports depend on the carrier/device setting, so one tick can be final. (Superseded for Codes header: alpha32's "one state/detail row + inline secondary actions" card was replaced in alpha44 by the D30 workflow header and guardrails.)
- **D30 Codes is an inbox filter bubble; forwarding is a guided workflow (alpha44).**
  Codes lives inside `InboxActivity` as `Filter.CODES` rendered by
  `CodesPanel`, under the same app bar, search pill and `All / Personal /
  Transactions / Codes` bubbles — switching chips never opens another Activity.
  `CodesActivity` is only a redirect shim; `CodesActivity.intent(ctx, newest)`
  targets `InboxActivity` with `open_codes` + `focus_newest` (`CLEAR_TOP |
  SINGLE_TOP`) so OTP/relay notifications open Inbox on the Codes bubble with
  the newest code's Copy button primary and scroll to top. Non-default-SMS
  gate's `Codes and forwarding` link enters `relayOnlyMode` with `Filter.CODES`
  selected; tapping another bubble exits `relayOnlyMode` back to the role gate.
  Forwarding header (`CodesPanel.renderRelay`) is one numbered workflow:
  `Set up auto-forwarding` (`Auto-forwarding` when on) with `More settings`
  `Tokens.textLink` on the right when contacts exist, direction line
  `forward_direction_hint`, step 1 `step_scan_qr` with either one
  `Tokens.primaryButton` `scan_their_qr` (no recipient) or `To <name/number>`,
  step 2 `step_turn_on` + `Forwarding on` (`Tokens.SUCCESS`) / `Forwarding off`
  text + standard `Switch`, and secondary `Tokens.textLink`
  `show_my_qr_receive`. Switch off pauses immediately (`store.setEnabled(false)`
  + `RelayNotifications.refresh`); switch on calls `setup.requestEnable()`
  (toasts `scan_qr_first` if no recipient). `RelaySetup` scan flow goes straight
  to `ScanActivity` (request 20) when profile exists; without profile, shows
  `scan_needs_number_hint` and requests `READ_PHONE_NUMBERS` (request 40), then
  `detectProfile()` or one-time `RelayQr.edit`, continuing straight to the
  scanner via `pendingScan`. Cancel in `editProfile` clears `pendingScan` and
  `pendingShowQr`. `requestEnable()` sets `pendingAutoEnable = true` on consent
  accept so `autoEnable()`'s permission request (code 10) still finishes in
  `finishAutoEnable()` (`enabled=true`) after grants. `More settings` people
  list switches recipient on tap (`setup.selectContact`) and removes on
  long-press confirm. (`recipient != null` header revised by D31 in alpha45;
  `recipient == null` presentation superseded by D32 in alpha46.)

- **D31 Existing setup users get status, not setup steps (alpha45).**
  `CodesPanel.renderRelay()` branches on `store.recipient() != null`, not on
  `store.enabled()` and not only on profile existence. When a recipient exists
  (every existing setup user, whether forwarding is ON or paused), the header
  is: `Auto-forwarding` title + `More settings` `Tokens.textLink` (when contacts
  exist), `sending_to_recipient` (`Sending codes to %1$s`, or phone when
  `showNames` is false), plain state label `forwarding_on` (green) /
  `forwarding_paused` (14sp secondary) beside the standard `Switch`, and
  `show_my_qr_receive` `Tokens.textLink`. No direction hint, no numbered steps,
  no Scan primary button. Switch off pauses immediately; switch on always calls
  `setup.requestEnable()` (consent dialog first — consent is not cached away by
  alpha45). Changing/adding a person or removing one is via `More settings`
  (`RelaySettingsActivity`). (`recipient == null` branch replaced by D32 in alpha46.)

- **D32 New users get one setup button + full-screen 2-step wizard (alpha46).**
  User: "For new user setup, let's not overwhelm the user with all bullets in
  the ui, just show a setup button and load an overlay or full page to work
  user through one step at a time please". `CodesPanel.renderRelay()` splits
  strictly on `store.recipient() == null`: that branch renders **only** one
  `Tokens.primaryButton` (`set_up_auto_forwarding` = `Set up auto-forwarding`)
  starting `ForwardSetupActivity.intent(activity)` — no title, hint, numbered
  steps, Switch or links on home Codes. `ForwardSetupActivity` (`exported=false`,
  `AppLocale.wrap`, `Tokens.apply`, `Tokens.applyInsets`, 48dp back `‹` with
  `back` desc, title `set_up_auto_forwarding`) derives its step from persisted
  `store.recipient()` (never a fragile in-memory step counter, so rotation,
  camera return and permission results land correctly), and forwards
  `onActivityResult` / `onRequestPermissionsResult` to its `RelaySetup`
  (`setup = new RelaySetup(this, store, this::render)`), calling `render()`
  after each callback and in `onResume`:
  - Step 1 (`recipient == null`): `setup_step_1_of_2` (`Step 1 of 2`), heading
    `scan_their_qr`, one-line `wizard_scan_hint` (`To send codes to them, scan
    the QR shown on their phone.`), one `Tokens.primaryButton` `scan_their_qr`
    -> `setup.scanQr()`, and one `Tokens.textLink` `show_my_qr_receive` ->
    `setup.showOrCreateQr()`. NO Switch and NO turn-on in step 1.
  - Pairing in wizard: `setup.setAutoEnableOnAuthorize(false)` (default `true`
    everywhere else so D17 in `More settings` is unchanged). `confirmContact`
    uses title `authorize_prefix` + name + `?`, message `phone_prefix` + phone
    + `authorize_next_step_message` (`Confirm in person. Next, turn on
    forwarding.`) + `authorize_risk`, positive button `authorize_and_continue`
    (`Authorize and continue`); positive click adds contact (or skips
    `addContact` if `store.isRegistered(phone)` — re-scanning an already saved
    QR selects instead of throwing), disables `enabled` if previously true,
    selects `contact.phone`, and calls `refresh.run()` WITHOUT `autoEnable()`.
  - Step 2 (`recipient != null`): `setup_step_2_of_2` (`Step 2 of 2`), heading
    `turn_on_forwarding`, `sending_to_recipient` (`%1$s` name or phone per
    `showNames()`), `wizard_enable_hint` (`Full OTPs, including bank and
    sign-in codes, are sent by SMS.`), `forwarding_on`/`forwarding_off` + 48dp
    standard `Switch` (desc `pause_forwarding`/`turn_on_forwarding_action`;
    off pauses immediately + `RelayNotifications.refresh`, on resets
    `checked=false` and calls `requestEnable()`), and one `Tokens.primaryButton`
    `done` (`finish()`) when enabled or `turn_on_forwarding` (`requestEnable()`)
    when off.
  Old strings `forward_direction_hint`, `step_scan_qr`, `step_turn_on` remain in
  resources (asserted absent from home Codes). Full EN + HI strings.
- **D29 Live open-screen behaviour.** Inbox, thread and compose use
  `adjustResize` and a shared `Tokens.applyInsets` that adds the IME bottom
  inset, so the reply/compose bar stays above the keyboard. An open thread
  registers a debounced SMS/MMS `ContentObserver` and reloads on provider
  changes; otherwise a delivery receipt is invisible until the user leaves
  and returns. Phonebook names stay opt-in: an inbox overflow item explains
  and requests `READ_CONTACTS` only on tap, then `ContactNames` resolves
  saved numbers for list and thread titles. Raw addresses are never replaced
  for provider lookups or replies.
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

- 2026-12-17: M6.c Hindi strings (`2.0.0-alpha24`, code 45). `values/strings.xml`
  and `values-hi/strings.xml` hold 183 string pairs for inbox, thread, compose,
  Codes and relay setup. New `AppLocale` stores en/hi in `sms_ui` prefs and
  wraps each Activity base context via `createConfigurationContext`; the inbox
  overflow has a "Language" item that toggles and recreates. `CodesActivity.section`
  now returns a resource id (Robolectric test updated) so headers localize.
  The advanced Live/People `MainActivity` shell stays English until retired.
  UX suite is 28 cases; six new `i18n.*` cases enforce key/placeholder parity,
  translated key strings, context wrapping and no hardcoded UI literals.
  Learned: Hindi reorders format placeholders, so the check compares sorted
  arguments; consent copy is written, never machine translated.
  Next chunk: M6.d Play pack. The shell was later retired; see M7.a below.

- 2026-12-17: M6.d Play pack (`2.0.0-alpha25`, code 46). `play-release.md` now
  has the SMS permissions declaration (messenger as core feature, relay
  secondary), Data Safety "no collection", consent wording, listing copy,
  screenshot guidance, staged rollout and risks. New `privacy-policy.md` is
  the source for the hosted Play policy: local-only data, one user-chosen
  relay contact, no `INTERNET`. Packaged release manifest confirms no
  `INTERNET`; contacts used Android's picker then, so no `READ_CONTACTS` (alpha33
  later added it as an opt-in inbox affordance), camera is
  for QR scanning only. All planned chunks are done; Play submission,
  pre-launch report and real-SIM MMS remain external/hardware work.

- 2026-12-18: M7.a single OTP workspace (`2.0.0-alpha26`, code 47). Codes is
  now the only OTP and relay home; `MainActivity.java` and its manifest entry
  were deleted. New `OtpWorkspace` holds the status strip, copy button and
  per-code state lookup; new `RelayContacts` holds contact registration,
  selection, removal and the contact-name toggle. `RelayStore` events carry a
  backward-compatible `code` field threaded through `SmsReceiver` and
  `RelayQueue`; old events fall back to sender + one-hour match. OTP and relay
  notifications open Codes with `focus_newest`, which scrolls to the newest
  code and makes Copy primary. Inbox overflow keeps only Codes and Language.
  UX suite was rewritten (22 cases) around the new surface; `verify-apk.py`
  now checks `CodesActivity`/`OtpWorkspace` instead of `MainActivity`.
  Verified on API 35 with SMS role retained: first run, setup, on, paused,
  notification tap, failure labels, English/Hindi at 1.0/1.3, no out-of-bounds
  nodes. Screenshots `63`–`71`. No `INTERNET`; no OTP auto-delete.

- 2026-12-18: M7.b explicit QR and scan setup paths (`2.0.0-alpha27`, code 48).
  Codes first-run strip now shows **Scan contact QR** (camera, `ScanActivity`)
  as primary and **Show my QR** / **More ways to add a contact** as secondary.
  "Show my QR" creates the local profile when missing; denied/unavailable
  phone-number permission falls back to manual QR details, then shows the QR.
  New `RelayQr` owns QR render/edit; `RelaySetup` owns scan/permission/profile
  flow; `RelayContacts` also exposes show-my-QR. UX suite grew to 23 cases.
  Verified: unit suite, npm test, APK, emulator (API 35, SMS role retained)
  for first-run strip, permission-denied manual fallback, QR details/save, EN.
  Real camera QR decode still needs a physical-device check. No `INTERNET`.

- 2026-12-19: M7.c load cache and mobile layout polish (`2.0.0-alpha28`, code 49).
  Inbox uses a static process cache (120s TTL) so reopen renders cached rows
  immediately and refreshes silently; explicit actions/refresh force reload.
  Codes uses a similar static cache. Unread badges are single-line with min
  width/horizontal padding to prevent 2-3 digit spill. Codes top bar is a
  compact two-line heading (title + "Never deleted") with tighter card/strip
  padding for mobile. Verified: unit suite, npm test (UX 23), APK, emulator.
  Next chunk: M3.b photo picker and downscale.

- 2026-12-19: M7.d MMS sender label + launcher identity (`2.0.0-alpha29`, code 50).
  `PduParser` validates MIB charsets before constructing an `EncodedStringValue`,
  so an unassigned charset falls back to UTF-8 instead of mangling an address.
  New `AddressText.clean` is the single display gate for MMS addresses in
  `MmsStore`, `MmsDownloader`, `SmsRepository.title` and `participantLabel`;
  phone/contact-shaped text stays, gibberish becomes "Unknown". Launcher icon
  is now an SMS bubble with a small relay badge top-right (`ic_launcher`),
  while notifications keep `ic_message`. Verified: unit suite, npm test (UX 23),
  APK no-INTERNET, emulator install/inbox pass with the new icon; bad-sender
  decoding is unit-tested because a release APK cannot run debug fixtures.

- 2026-12-19: M7.e opaque MMS sender IDs (`2.0.0-alpha30`, code 51). The user
  reported sender names like `mfyg63dmn5ptenc7g5pws3tt`; the first filter let
  alphanumeric tokens through. `AddressText.opaque` now rejects long mixed
  letter/digit tokens and lowercase identifier-like strings while keeping
  phone numbers, names and emails. Verified: unit suite, npm test (UX 23),
  APK, emulator install/inbox pass. Published as a GitHub prerelease.

- 2026-12-19: M7.f relay reason visibility (`2.0.0-alpha31`, code 52). “Forward
  not sent” hid the stored relay status. Codes now shows the actual failed/
  skipped reason, and `SmsReceiver` records specific auto-pause reasons when
  notifications/SMS permission are missing. This makes forwarding failures
  diagnosable on-device.

- 2026-12-20: M7.g readable senders, compact Codes header and send status
  (`2.0.0-alpha32`, code 53). RBM agent IDs render as a brand name for display
  only; the Codes relay header keeps every state/action but uses one compact
  row plus inline secondaries; outgoing messages show one tick on send and two
  green ticks on delivery, with the carrier failure reason stored per row.
  Verified: unit suite, UX suite (26 contracts), docs/mobile checks, APK and
  emulator pass (Codes header, thread double ticks).

- 2026-12-20: M7.h keyboard, live ticks and contact names
  (`2.0.0-alpha33`, code 54). Three reported defects fixed together: the
  reply/compose bar stays visible when the IME opens (`adjustResize` plus a
  shared IME-aware inset handler); an open thread watches SMS/MMS provider
  changes and refreshes ticks live; inbox overflow has an explicit "Show
  contact names" opt-in that resolves saved numbers in list and thread titles
  without ever replacing raw addressing. On this emulator `READ_CONTACTS` was
  already granted by role, so the tap flipped the persisted switch directly;
  startup still asks nothing. Verified: unit suite, UX suite (29 contracts),
  docs/mobile checks, APK, and emulator proof of a visible keyboard field,
  one-tick-to-double-tick update without leaving the thread, and "MS
  Manchanda" in both inbox and thread header. Published as a prerelease.

- 2026-12-21: M7.i contact-name default, per-code state lookup and compact
  relay header (`2.0.0-alpha34`, code 55). Contacts names default on when
  `READ_CONTACTS` is already granted (no startup prompt), per-code forwarded
  state lookup normalises sender digits, Codes relay header is two lines
  (`Forwarding On/Off` + `More settings`, then recipient chips), and More
  settings opens a real page (`RelaySettingsActivity`) instead of a popup.
  Contact registration is QR-only. Emulator proof: `MS Manchanda` in inbox and
  thread, forwarded state for formatted senders, two-line header. Published as
  a prerelease; SHA256 `04a82985c8e1c394992ff5a7345bf6ee1bd947c6050a33f1992accaf367a4d2a`.

- 2026-12-21: M7.j unread row time and QR-only cleanup (`2.0.0-alpha35`,
  code 56). Reported bug: in the inbox "All" view, unread rows showed only the
  hour — `HH:mm` was clipped to `18` because the visible unread badge squeezed
  the `WRAP_CONTENT` time column while the weighted middle column took the
  leftover width. Emulator proof: the same `18:36` measured 84px in a read row
  but 55px in an unread row. Fix: fixed 72dp time column and single-line time
  view. Also removed the last `pickContact`/`ContactsContract`/request-code-60
  phonebook path so registration is QR-only. New UX cases
  `inbox.unread_time_column` and `workspace.qr_only_registration`, plus
  `SmsRepositoryTest` minute-format tests. Emulator proof: `18:36` now measures
  176px in both read and unread rows (was 84px vs 55px). Published as a
  prerelease; SHA256
  `b8e0d3469a0c608ea5ce01c83682daa0ba4e3ce8917b1d503686a571fdd0b365`.
  **Learning:** verify rendered text width/bounds, not just the formatter
  string, when a badge or long name can share a row; always lock the time
  column against sibling squeeze.

- 2026-12-21: M7.k plain forwarding settings people list
  (`2.0.0-alpha36`, code 57). The More settings page showed a dead "Selected"
  label plus "Use for forwarding" and "Remove" text on every row. It is now a
  simple name + phone list: the selected recipient is a blue label only, and
  long-press opens the existing remove confirmation. (Switching was moved from
  nonexistent Codes chips to tapping a person row in M7.s / alpha44.) Emulator proof: two rows render name + number with no
  right-side text, and a long press opens "Remove Ravi Kumar?". New UX case
  `workspace.settings_people_list`. Published as a prerelease; SHA256
  `057643ee05aff495b0eff4274c4462bf11b4467263bdefe1c931057c3e955821`.
  **Learning:** a static status label beside actions reads as a broken button;
  keep list rows informational and move destructive actions to long-press.

- 2026-12-21: M7.l one Codes list (`2.0.0-alpha37`, code 58). The Codes screen
  had a trailing "OTP activity" block that repeated sender/time metadata already
  shown on each code row, forcing extra scrolling. It is removed; each row owns
  its relay state via `OtpWorkspace.state`, so nothing was lost. New UX cases
  `workspace.single_code_list` (and updated `codes.otp_hub`); suite is 33.
  Emulator proof: no "OTP activity" node, code rows still show "Stayed on this
  phone" and "Copy". Published as a prerelease; SHA256
  `e989b93d1e6df78d6c7974336b1584291f917fcd5776e6e452d5d075191876f6`.
  **Learning:** if a row already carries its state, do not add a second feed of
  the same events below it; keep one list as the source of truth.

- 2026-12-22: M7.m code rows open SMS + overflow/theme cleanup
  (`2.0.0-alpha38`, code 59). Tapping a code row opens the real SMS
  conversation (`ThreadActivity.intent`); the Copy chip remains a separate tap
  target. Inbox overflow was cleaned to real settings (removed duplicate New
  message/Codes/Refresh). Added Theme picker: Light / Dark / Follow system,
  stored locally and applied via `AppLocale.wrap` + `AppTheme`.
  Emulator proof: code row opened thread; overflow shows Theme item and no
  duplicate Codes/New message/Refresh. Published as a prerelease; SHA256
  `6ae4613d16a0436e39147b64915fc4cc5b1cf83c09c9e590562abe735ff0ec6c`.

- 2026-12-22: M7.n Codes live sync (`2.0.0-alpha39`, code 60). Codes tab
  sometimes missed newly received/forwarded OTPs because it relied on stale
  process cache/TTL. Fix: observe `Telephony.Sms.CONTENT_URI` and
  `RelayStore` pref changes while visible, remove observers on stop, and force
  reload on resume (`load(true)` ignores TTL). Emulator proof: while Codes was
  open, an injected SMS OTP (`654321`) appeared without leaving the screen.
  Published as a prerelease; SHA256
  `32dc33e6d49798c864504fe907b656caa7f9cb293825d2bf218d7b786b852f01`.
  **Learning:** any static cache needs invalidation for both provider data and
  local state writes.
- 2026-12-22: M7.o Forwarded relay OTPs in Codes (`2.0.0-alpha40`, code 61).
  `OtpDetector.findCode` now strips `[Family Relay]` and the `From:` header
  line instead of rejecting forwarded bodies, so `SmsRepository.codes` and
  `MessageClassifier` see the real OTP (never the short numeric sender code).
  `SmsReceiver.process` calls `OtpDetector.findCode(body)` on the full body;
  the `relayed` guard still breaks the forwarding loop. `OtpWorkspace.state`
  treats both forwarded-receive statuses (registered and unregistered sender)
  as "Stayed on this phone" rather than a red Skipped failure. Emulator proof:
  an inbox row `[Family Relay]\nFrom: 51234\nYour OTP is 777888` appeared in
  Codes as `777888` with "Stayed on this phone"; tapping it opened the thread.
  Published as a prerelease; SHA256
  `d50b05a6a737d3dd6dcbfd8f4e972116e940a4295b0fbbeee0a59e3a38f933bc`.
  **Learning:** provider-delivered forwarded messages are real inbox rows and
  must be detectable by Codes; only the forwarding loop should skip them, and
  stripping only the relay prefix risks copying the `From:` sender shortcode.
- 2026-12-23: M7.p Relay message confirmation on code tap
  (`2.0.0-alpha41`, code 62). `RelayQueue.dispatch` now persists the
  `[Family Relay]` SMS as a real `SENT` provider row (via `SmsSender.writeRelay`,
  row id stored on the Job and reused across retries), and `SendResultReceiver`
  updates its status from `SmsSender.EXTRA_ROW`. `OtpWorkspace.CodeState` carries
  the recipient phone, and `CodesActivity.openMessage` shows a dialog with the
  exact relay message (`OtpWorkspace.showRelayMessage` + `UiProtection.show`) and
  an "Open conversation" action into the family member's thread. Emulator proof:
  injected `414141` wrote a `SENT` row to `+919876543210`, Codes showed
  "Forwarded to MS Manchanda", tapping displayed the exact `[Family Relay]`
  message, and "Open conversation" showed it with `✓· Sent`. Published as a
  prerelease; SHA256
  `77faacad6a814f06d4dfcadcd12de45b6bffae4b5702db34d5ce883ef2637a33`.
  **Learning:** the sender wants to see the actual forwarded SMS, not just a
  status label; the system provider remains the single source of truth.
- 2026-12-23: M7.q received-from label and compact Forwarding toggle
  (`2.0.0-alpha42`, code 63). A forwarded OTP received from a paired family
  member now reads "Received from <name>" instead of "Stayed on this phone";
  unregistered forwarders fall back to the raw number. `OtpWorkspace.recipientName`
  uses `ContactCard.samePhone`, so formatted sender numbers still resolve to the
  paired contact name. The large On/Off pill in the Codes header became a
  standard Android `Switch` on the same 48dp row/touch target, with turning on
  still gated by `RelaySetup.requestEnable()` (consent + permissions). New UX
  case `workspace.received_from_and_toggle` (38 cases). Emulator proof: injected
  forwarded OTP from `+919876543210` showed "Received from MS Manchanda" while
  an unregistered sender showed its number; switch measured 132px = 48dp, same
  vertical bounds as "More settings"; off -> on raised the consent dialog and
  restored the checked switch. Published as a prerelease; SHA256
  `918c6b7b0702d912c59f786de76211667a1b797abf808ee6f0a9f6dccf399645`.
  **Learning:** a received forward is a delivery event from a person, not a local
  "stayed" state; keep status actions at standard control size in the header.
- 2026-12-26: M7.r actionable links and numbers in messages
  (`2.0.0-alpha43`, code 64, commit `250b259`). `ThreadActivity` + new
  `MessageLinks` linkify web URLs and emails (open default app), phone numbers
  (dialer) and non-overlapping plain numeric tokens of 4+ digits (copy on tap,
  toast `Number copied`); same treatment in the relay-message dialog
  (`OtpWorkspace`). Pending-MMS download rows stay non-linkified. Verified:
  unit suite, UX 39 cases, docs/mobile checks, APK. Published as a prerelease;
  SHA256 `b38c2fecc0e812586295ebd5a6d5e46fdcf7f0f39260fe215089fd30c6d9e324`.
- 2026-12-29: M7.s Codes inbox filter and auto-forwarding workflow
  (`2.0.0-alpha44`, code 65). User reported irregular button boxes in Codes
  top, cutoff text, unclear QR direction (scan vs show) and that Codes loading
  a full separate page felt wrong when Codes is a filter. Fix (D30): new
  `CodesPanel` renders Codes inside `InboxActivity` under the `Codes` chip with
  `Search codes` hint and no Activity transition; `CodesActivity` became a
  redirect shim and `CodesActivity.intent` targets `InboxActivity` with
  `open_codes`. Deleted `OtpWorkspace.status(...)`; header is now the numbered
  Set up auto-forwarding workflow using `Tokens.primaryButton` (only `Scan
  their QR` pre-recipient), standard `Switch`, and `Tokens.textLink`
  (`Show my QR to receive codes`, `More settings`). `RelaySetup.scanQr` goes
  straight to scanner (or after one-time number setup), cancel clears pending
  flags, and `requestEnable` no longer drops `pendingAutoEnable` when
  requesting permissions. `RelaySettingsActivity` people rows switch on tap
  and remove on long-press. `UiProtection.protect` catches `SecurityException`
  from `setHideOverlayWindows`. `CodesPanel` uses a `loadGeneration` counter
  so stale async queries never overwrite newer results and keeps a render
  cache so chip switches are instant. New/updated Robolectric
  tests (`CodesPanelTest`, `InboxCodesFilterTest`, `RelaySetupFlowTest`,
  `RelaySettingsPeopleTest`) bring unit total to 82 passing. UX suite 41
  cases; `npm test` and `npm run apk` (`verify-apk.py`: `2.0.0-alpha44/65`,
  no `INTERNET`) green. No emulator attached this pass. Published as prerelease
  `v2.0.0-alpha44` (`main` commit `4980ed9`); SHA256
  `8f288e378836ef713bae235f8c49f677bf81e00d723aa5fe1a14d2b19526bc22`.
  **Learning:** filter chips must swap views in place inside their host
  Activity; never rebuild one-off ad-hoc button boxes for a state strip — use
  the shared `Tokens` components and the standard `Switch`; and pending
  continuation flags must survive permission dialogs but clear on cancel.
- 2026-12-29: M7.t Existing setup users skip onboarding steps in Codes
  (`2.0.0-alpha45`, code 66, commit `b043f14`, D31). User asked what #3 shows
  for existing setup users and for real emulator screenshots. Found that
  alpha44 keyed the setup title/steps off `!store.enabled()`, so an already-set-up
  but paused user would still be asked `Set up auto-forwarding` / `1. Scan their QR`.
  Split `CodesPanel.renderRelay()` on `store.recipient() != null`; added
  `sending_to_recipient` (EN `Sending codes to %1$s` / HI `यहाँ कोड भेजे जा रहे हैं: %1$s`).
  `CodesPanelTest` now has 83 unit tests passing (EN/HI existing-user headers,
  zero setup steps/buttons, fallback to setup after `removeContact`).
  Emulator (API 35 `atlas_api35`, userdebug root) verified: installed
  `alpha43`, forwarded 3 real `adb emu sms send` OTPs to Ravi (recipient
  received `[Family Relay]` SMS, personal SMS stayed), upgraded in place via
  `adb install -r` to `alpha45` -> `family_relay.xml` byte-identical, 59/59 SMS
  rows preserved, SMS role holder unchanged, forwarding still ON. Captured 8
  alpha45 screenshots (EN/HI existing ON, paused, consent dialog, More
  settings, inbox All, EN/HI new-user setup) into `docs/screenshots/alpha45/`
  and attached them to prerelease `v2.0.0-alpha45`. Every screen checked via
  `uiautomator dump` (all bounds inside 1080x2340, zero overlapping leaf text,
  Switch >=120px height, exact expected strings and absence of steps) and PIL
  pixel checks (0 filled primary-blue buttons for existing users, exactly 1
  `Scan their QR` for new users). SHA256
  `83ca4d38d20c1c338467e370f4dd8c905246370e06072f05d3ca33d71ceb1bbc`.
  **Emulator prefs seeding recipe (root userdebug AVDs):** after `pm clear`,
  grant role/permissions FIRST, `am force-stop`, `mkdir -p
  /data/data/com.familyrelay.local/shared_prefs` (pm clear deletes the dir!),
  push `family_relay.xml`/`sms_ui.xml`, `chown <uid>:<gid>` (from `stat -c %u:%g`
  of `/data/data/com.familyrelay.local`), `chmod 660`, **`restorecon`** (fresh
  root-created files get `shell_data_file` SELinux label which the app cannot
  read -> SharedPreferences silently falls back to empty and overwrites your
  file), then `am force-stop` again and `am start`. Use `subprocess.run(...,
  check=True)` or inspect stderr so failed `adb shell cp` is never swallowed.
  Framework `AlertDialog` buttons render uppercase in uiautomator (e.g. `TURN
  ON FORWARDING`) due to platform dialog button style.
  Also: stale AVD `.lock` files (`hardware-qemu.ini.lock`,
  `multiinstance.lock` in `~/.android/avd/<avd>.avd/`) cause `FATAL | Running
  multiple emulators...` even with no qemu running — verify no qemu process,
  delete stale locks, launch
  `~/Android/Sdk/emulator/emulator -avd atlas_api35 -no-snapshot-save -gpu swiftshader_indirect -no-boot-anim`,
  `adb root` for prefs access, `adb emu sms send <sender> <body>` works and
  triggers real SMS receive + forwarding on the emulator.

- 2026-12-30: M7.u One setup button + 2-step wizard for new users
  (`2.0.0-alpha46`, code 67, commit `f7b66c6`, D32). Replaced inline multi-bullet
  `recipient == null` Codes header with a single `Set up auto-forwarding`
  `primaryButton` opening `ForwardSetupActivity`. Added
  `setAutoEnableOnAuthorize(false)` for wizard pairing (Step 1 pairs/selects
  only; Step 2 explicitly turns on via `requestEnable()` consent). Tests:
  `ForwardSetupActivityTest` (6 wizard tests incl. real dialog title/phone
  spacing + no auto-enable) and `CodesPanelTest` -> 91 Robolectric unit tests;
  `ux-check.py` -> 42 cases (wizard guardrails + `i18n.no_stripped_edge_spaces`).
  Found & fixed a real pre-existing aapt2 bug on device: unquoted trailing
  spaces in `<string>` are stripped by aapt2 (`"Authorize "` -> `"Authorize"`,
  `"Phone: "` -> `"Phone:"`), causing `AuthorizeRavi Kumar?` and
  `Phone:+919900000001`. Quoted 13 edge-space strings in EN and HI and added
  `ResourceSpacingTest` (packaged resource values) + static UX check. Verified
  on API 35 `atlas_api35` emulator with REAL camera QR decode (not mocked
  `onActivityResult`): EN full flow (home 1 button -> Step 1 -> Show my QR ->
  manual `QR details` profile fallback -> camera decode of Ravi QR -> Authorize
  dialog -> Step 2 off (`enabled` unset/false) -> consent -> Step 2 on -> Switch
  off immediate pause / Switch on consent + Cancel keeps off -> Done -> home
  `Auto-forwarding` on), HI full parity flow with real camera QR decode, and
  alpha45 -> alpha46 in-place upgrade (`family_relay.xml` byte-identical, SMS
  rows identical, alpha45 header + Switch unchanged). 15 screenshots in
  `docs/screenshots/alpha46/` and attached to prerelease `v2.0.0-alpha46`.
  APK SHA256 `2612e22d9acd83abab9184e58016355b6c4ae847efc372e9944d5d6e8efa0bfb`
  (verified via `gh api` asset digest + fresh curl download + HTTP 200 on all
  embedded screenshot URLs).

## Known quirks

- Remote `main` sometimes has GitHub-web commits (e.g. uploaded screenshots
  like `Screenshot_..._Improm.jpg` via "Add files via upload"). Always
  `git fetch origin` and rebase onto `origin/main` before pushing a release
  rather than force-pushing.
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
- **aapt2 strips unquoted edge whitespace in `<string>` values.** Never write
  `<string name="x">Authorize </string>`; write `"Authorize "` (surrounding
  double quotes inside the XML text). When inspecting raw XML in Python, unwrap
  surrounding quotes to match Android's `getString()` (`parse_strings` in
  `scripts/ux-check.py` does this).
- **Real QR scanning on emulator (`ScanActivity` / legacy `android.hardware.Camera`):**
  virtualscene posters and `adb emu virtualscene-image` did NOT decode with ZXing.
  Working recipe: in `~/.android/avd/atlas_api35.avd/config.ini` set
  `hw.camera.back=imagefile:/abs/path/calib.png`, `hw.camera.back.orientation=90`,
  `hw.camera.front=none`, then boot normally. To encode payload `P` into a
  `1280x960` PNG: make a white `480x640` `disp` array, resize
  `cv2.QRCodeEncoder_create().encode(P)` (`0`=dark module, `255`=light) with
  `INTER_NEAREST` to `340x340` and paste centered (`y0=150, x0=70`), then set
  `png[:, :720] = cv2.resize(disp, (720, 960), INTER_NEAREST)` and save. Overwriting
  `calib.png` and reopening `ScanActivity` reloads the image in ~2s (no reboot).
  Region `X in [0,720], Y in [0,960]` of the PNG maps 1:1 (scaled 2/3, unrotated)
  onto the 480x640 portrait camera preview frame. Ready files live in
  `~/.cache/improm-verify/` (`ravi_qr_cam.png`, `calib.png`, `emu_lib.py` —
  `emu_lib.py` is a reusable uiautomator/layout/blue-button/seed helper kept in
  `~/.cache` because `/tmp` is wiped on macOS reboot).

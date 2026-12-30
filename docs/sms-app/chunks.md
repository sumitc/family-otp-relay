# Chunk ledger — sessions that fit

The milestone map is honest about scope; this file makes it executable. Each
chunk is one session-sized unit with the exact context it needs, so nobody
re-explores the repo or burns the day on one behaviour.

## Rules

- One chunk = one VERSION bump, one commit, one emulator verification.
- Aim for three files and three hundred changed lines. More means split.
- Unproven platform behaviour gets a spike first: log evidence, ship no UI.
- Never carry two uncommitted chunks. Commit or revert before switching.
- Chunks marked DEVICE need a real SIM and are parked in one block together.

## Definition of done (every chunk)

1. `VERSION` bumped, README status line matches it.
2. Unit tests added for any new pure logic; suite green.
3. Emulator pass on `atlas_api35` with the behaviour seen, not assumed.
4. `npm test` and `npm run apk` green; APK size and no-INTERNET check pass.
5. Brain (`SKILL.md`) shows the chunk done and names the next one.

## Current pointer

Done: M1 core (alpha3), read/delete (alpha4), search and delivery (alpha5),
archive (alpha6), notification grouping (alpha7), SIM probe (alpha8),
pending store (alpha9), tap to download (alpha10), group replies (alpha11),
picture notification (alpha12), Codes screen (alpha13), opt-in cleanup
(alpha14), promo silence and thread mute (alpha15), classifier golden set
(alpha16), durable relay queue (alpha17), relay setup flow (alpha18),
upgrade/default-lost warning (alpha19), live log and QR in shell (alpha20),
dark theme (alpha21), Codes OTP hub (alpha22), accessibility and font scaling
(alpha23), Hindi strings and language switch (alpha24), Play pack (alpha25),
M7.a single OTP workspace (alpha26), M7.b QR and scan setup paths (alpha27),
M7.c inbox/codes load-cache and mobile layout polish (alpha28).

Open: **M3 has no shipped chunk** — M3.b photo picker/downscale, M3.c MMS
send and M3.d share-to-message are still to build. M1.d dual-SIM send,
M2.d carrier MMS receive, M3.a0 MMSC probe and M3.e picture-send pass are
DEVICE chunks parked for real SIM hardware. Play submission (hosted policy,
declaration, pre-launch report) remains external work. Do not treat the
done list above as a complete 2.0: MMS compose is a Play blocker.

M0/M0.5 (alpha1 foundation, alpha2 MMS receive spike) predate this ledger
and are tracked in git history, not in the chunk list below.

## Context packs

Read only what the chunk lists. These cover almost everything:

- Messenger UI: `InboxActivity`, `ThreadActivity`, `Tokens`.
- Provider data: `SmsRepository`, `MmsStore`, `MmsDownloader`, `MmsPdu`.
- Notifications: `MessageNotifications`, receive path in `SmsDeliverReceiver`.
- Policy and budgets: brain sections D18–D24, "Performance budgets".

## M1 — SMS complete (remaining)

**M1.a Archive view** — done (alpha6)
- Context learned: only the collection URI
  `content://mms-sms/conversations` with selection `_id=?` writes the thread
  table. The per-thread URI updates `pdu`/`sms` and throws on `archived`.
- Shipped: inbox hides archived threads, overflow opens Archived, long-press
  archives and unarchives, search stays inside the current view.

**M1.b Thread mute** — done (alpha15, with M4.c)
- Same gate as promo silence: one "should this thread alert" decision, so the
  two rules cannot drift. Muted threads still count unread and must not create
  a summary child.

**M1.c Notification grouping** — done (alpha7)
- Context learned: alert ids must be thread ids so a new message replaces the
  old alert. `getActiveNotifications` can lag one post, so the fresh child is
  passed into the recount. Framework `Notification.Builder` has no
  `setSilent`; use `GROUP_ALERT_CHILDREN` on the summary.
- Shipped: one alert per conversation, one summary with counts and lines, and
  a delete intent that recounts after a swipe.

**M1.d0 SIM probe** — done (alpha8)
- Findings: without `READ_PHONE_STATE` the active list is empty and the count
  throws; `getDefaultSmsSubscriptionId` still returns 1;
  `getActiveModemCount` and `createForSubscriptionId` work freely.
- Result: permission is requested lazily from the picker only, never at
  startup, and only when more than one modem exists.

**M1.d Dual-SIM send selection** — DEVICE
- Needs real dual-SIM hardware; the emulator has one modem and one mock SIM.
- Files: `SmsSender`, `ComposeActivity`, `ThreadActivity`, new `DualSim` UI.
- Depends on M1.d0.
- Build: SIM chip when two modems exist, lazy `READ_PHONE_STATE` request, per
  thread memory of the chosen subscription, `sub_id` written on the sent row.
- Verify: each SIM sends, the row carries its `sub_id`, denying permission
  falls back to the default with an explanation, single-SIM hides the chip.

## M2 — MMS receive hardening

**M2.a0 Pending store spike** — done (alpha9)
- Files: `MmsPending`, `MmsDownloader`, debug receiver.
- Context: a picture was persisted only after a successful download, so there
  was nothing to retry or tap.
- Findings: a parts-less `mms` inbox row with `m_type=130` is accepted, lists
  in `conversations?simple=true` with the subject as snippet, and renders in
  the thread. The provider's own thread union already counts `m_type=130`.
- Findings: after deleting that row the thread snippet becomes null, so the
  next step must update the pending row in place, not delete and reinsert.
- Shipped: push fields logged (location, size, expiry, subject, transaction)
  plus a debug insert/clear pair. No UI.

**M2.a Tap to download** — done (alpha10)
- Files: `MmsDownloader`, `MmsPending`, `MmsStore`, `SmsRepository`,
  `ThreadActivity`, `InboxActivity`.
- Built: pending row renders as a tappable line, retry re-reads `ct_l` and
  `sub_id`, success fills the same row (`MmsStore.update`), failure stores a
  short reason, auto download is a setting (on, skip above 1MB) with an
  overflow toggle.
- Verified: auto off left the row pending; auto on requested at once; tap
  stored "Carrier rejected download (code 7)" with the fake URL; debug
  completion filled row #5 in place and the thread showed one new picture.
- Learned: update `m_type` and parts on the same row id; never insert again.

**M2.b Group thread replies** — done (alpha11)
- Files: `SmsSender`, `ThreadActivity`, debug `DebugThreadReceiver`.
- Built: `SmsSender.sendGroup` writes one sent row with the supplied
  `THREAD_ID` and asks the radio once per participant; the thread keeps the
  reply bar for groups, routes 1:1 to `send`, and shows "Sent to X of Y
  recipients" when a send throws.
- Verified: two-recipient thread showed the reply bar, one reply logged
  "group sent to 2/2" and stored one sent row in the shared thread; a 1:1
  thread still logged "sent 1 part(s)".
- Learned: `SmsManager.sendMultipartTextMessage` is single-address, so a group
  needs one call per recipient; the sent row can carry `THREAD_ID` directly,
  and a debug receiver can seed a multi-recipient thread for emulator checks.

**M2.c Picture notification** — done (alpha12)
- Files: `MessageNotifications`, `MmsDownloader`.
- Built: `post` gained a bitmap overload; a decoded picture becomes a
  `BigPictureStyle` alert with the caption and a large-icon thumbnail; text
  messages keep `BigTextStyle`; the tap opens the same thread.
- Verified: fixture notification showed `template=BigPictureStyle` with a
  480x320 `android.picture`, `numWithBigPicture=1`, and tapping it opened the
  sender's thread with the picture visible.
- Learned: use `MmsStore.content` at notify time for the bitmap; `preview`
  only counts parts. Decode cost is paid once and reused by the thread.

**M2.d DEVICE real carrier pass** — M (needs SIM)
- Context: no MMSC exists on the emulator, so this is the only real proof.
- Build: a checklist script under `docs/sms-app/` plus fixes for what breaks.
- Verify: receive a picture from another phone, download over mobile data,
  confirm the saved part matches the sender's image.

## M3 — MMS compose

**M3.a0 MMSC probe** — S (needs SIM)
- Context: `SmsManager.sendMultimediaMessage` needs a content location. The
  usual source is the APN row from `content://telephony/carriers/preferapn`;
  access as the default SMS app is unproven on API 35.
- Build: a debug screen or log that tries the APN query and records the result.
- Verify: one log line with the MMSC or a clear denial, on emulator and SIM.

**M3.b Photo picker and downscale** — M
- Files: `ComposeActivity`, new `MmsComposer` helper.
- Context: use `ACTION_PICK_IMAGES` on API 33 and above, `ACTION_OPEN_DOCUMENT`
  below. Vendored `PduComposer` exists and already builds a `SendReq`.
- Build: attach one picture, show a preview chip, downscale to a size the
  carrier accepts (target under one megabyte), remove before sending.
- Verify: a large photo becomes a small JPEG; cancel leaves no attachment.

**M3.c MMS send** — M
- Depends on M3.a0 and M3.b.
- Files: `MmsStore`, `SmsSender` or new `MmsSender`, `ComposeActivity`.
- Build: optimistic sent `mms` row, `sendMultimediaMessage` with the MMSC,
  sent and delivered callbacks, failure copy, bounded retry.
- Verify: fixture-level send on the emulator logs the right PDU type, and the
  SIM pass delivers a picture.

**M3.d Share to message** — S
- Context: `ACTION_SEND` with `image/*` should open the composer prefilled.
- Verify: sharing from Photos opens Improm with the picture attached.

**M3.e DEVICE picture-send pass** — M (needs SIM)
- Verify: send to an iPhone and an Android, both render, retry after airplane
  mode, no duplicate on the receiving side.

## M4 — categories, codes, cleanup

**M4.a Codes screen** — done (alpha13)
- Files: `CodesActivity`, `SmsRepository`, `InboxActivity`, manifest.
- Built: `SmsRepository.codes` scans received SMS with `OtpDetector.findCode`
  newest first; a dedicated screen groups Today/Yesterday/Earlier, copies on
  tap or on the Copy chip, and never deletes a row. The Codes chip and the
  overflow item both open it.
- Verified: three injected OTPs appeared under Today with the right sender and
  time; older rows grouped as Yesterday; tapping Copy then pasting into the
  inbox search field produced the code; no provider row was removed.
- Learned: `OtpDetector.findCode` is enough for indexing; no extra local store
  is needed. Group by local day boundaries, not elapsed hours.
- Follow-up: M4.b cleanup must skip any row that yields a code.

**M4.b Opt-in cleanup** — done (alpha14)
- Files: `Cleanup`, `CleanupJobService`, `InboxActivity`, manifest, debug
  `DebugCleanupReceiver`.
- Built: off by default; preview counts old (>30d) inbox promos; manual
  "Clean up old promos" and "Auto-clean promos" menu items; weekly
  `JobScheduler` service; Undo reinserts removed rows. A row with a code is
  never eligible.
- Verified: two seeded old rows (one promo, one OTP) -> preview said 1; Remove
  deleted only the promo row; Undo restored it; the OTP row stayed. Auto-clean
  toggle flipped to On.
- Learned: `content query` needs quoted shell where clauses; the debug
  broadcast returned before the thread inserted, so wait before querying.

**M4.c Promo silence and thread mute** — done (alpha15)
- Files: `ThreadPrefs`, `MessageNotifications`, `ThreadActivity`,
  `InboxActivity`, new `ThreadPrefsTest`.
- Built: `ThreadPrefs` keeps a muted-thread id set in `sms_threads` prefs.
  `MessageNotifications.post` returns before posting when the thread is
  muted, so muted messages stay unread in the provider and never reach the
  shade or the summary. The thread header has a Mute/Unmute control and the
  inbox long-press menu has the same toggle; the inbox snippet shows
  "Muted ·" so the state survives a restart. Promotions keep the low
  `promotions` channel (no sound, no peek) and now post with
  `setOnlyAlertOnce`, so a burst updates one quiet child even if the user
  raises that channel's importance.
- Verified: muted a thread from the thread header, injected an SMS — the row
  gained an unread count and no notification appeared; unmuting and sending
  again produced one alert. A two-message promo burst produced one child on
  the low channel. Mute also cleared the thread's existing alert.
- Learned: mute belongs to the same "should this thread alert?" gate as promo
  silence, so the rule lives once in `MessageNotifications`; the provider
  keeps owning unread state.

**M4.d Classifier golden set** — done (alpha16)
- Files: `ClassifierGoldenTest`, `sms-classifier-samples.txt`,
  `MessageClassifier`, `test-plan.md`.
- Built: 32 anonymised Indian SMS in a pipe-delimited fixture, split into
  transactional codes, money/services, promotions and personal chat. The
  test parses the file, asserts category and OTP flag on every line, requires
  at least 30 samples, and fails with a readable list. Rule fixes: money
  movement verbs (`debited`, `credited`, ...) still beat promo words, but
  promo keywords now come before amount-only markers, since offers quote
  prices. `flat`/`save` accept multi-digit amounts. `win`/`won`/`deal`/`free`
  no longer match ordinary chat; loan language (`pre-approved`, `apply now`,
  `low interest`) is promotional.
- Verified: 32/32 pass with the full unit suite.
- Learned: the old `flat\s+\d\b` branch never matched "flat 60" because the
  word boundary sat between two digits. Keep promo keywords narrow enough
  that "I won the match" and "free tonight?" stay personal.

## M5 — relay port

**M5.a Relay on the default path** — done (alpha17)
- Files: `RelayQueue`, `RelayQueueTest`, `SmsReceiver`, `SendResultReceiver`,
  `ControlReceiver`, `MainActivity` enable hooks, `architecture.md`,
  `test-plan.md`.
- Built: a durable JSON outbox is written before the radio is touched. A job
  is `pending` until every part is accepted, then `submitted` until the sent
  callbacks confirm each part. Failures back off 30s, 2m, 10m through one
  `AlarmManager` self-broadcast; boot, package replace and re-enabling
  forwarding all drain. Submitted jobs are never re-sent, stale submitted
  jobs are dropped after 15 minutes, a partly delivered message is never
  resent, and a consent change is terminal instead of a retry. The relay
  itself already runs from `SmsDeliverReceiver` via `SmsReceiver.process`, so
  the default app and the pre-role `SMS_RECEIVED` window share one pipeline.
- Verified: 7 Robolectric tests cover persist/reload, one submit per job,
  no resend after a restart, backoff before retry, partial delivery, stale
  rows and the 20-job ceiling. Full unit suite green.
- Learned: `RelayStore.markSentResult` marks the whole event failed on any
  part failure, so the queue has to track parts itself; and the carrier
  callback is the only signal that a submitted job is done, so an unanswered
  job needs a stale sweep to stop it blocking a slot.

**M5.b Relay setup flow** — done (alpha18)
- Files: `MainActivity`, `RelayStore`, `scripts/ux-check.py`.
- Built: "Pick from contacts" uses the system contact picker (`ACTION_PICK`)
  so Improm reads only the picked row back (no `READ_CONTACTS` permission, no
  prompt). A "Show contact names" toggle (default on) hides names on Live and
  People when off. Existing QR/paste/manual add remain. UX check updated to
  allow that single explicit toggle and to require the detector to appear
  after the divider (not immediately adjacent).
- Verified: unit suite green, UX/mobile/docs checks green, APK built. Emulator
  smoke: People tab shows "Pick from contacts" and "Show contact names" with no
  contact permission request.

**M5.c Upgrade and default-lost (D17)** — done (alpha19)
- Files: `InboxActivity`, `MainActivity`, `RelayStore`, docs.
- Built: `RelayStore.wasDefaultSms` records that Improm has held the SMS role
  before. When the role is not held now, Inbox shows "Improm is not your SMS
  app" (if it was held before) and explains messages may be missing from the
  gap; the relay settings screen shows the same warning. Granting/holding the
  role clears the warning and sets the flag. Existing relay prefs remain in
  the same `family_relay` store, so 1.3.6 recipients survive upgrade.
- Verified: unit suite green, UX/mobile/docs green, APK built. Emulator smoke:
  with role held no warning; after removing role holder Inbox shows the
  "not your SMS app / missing gap" copy and the relay screen shows the
  default-lost warning.

**M5.d Live log and QR** — done (alpha20)
- Files: `MainActivity`, `InboxActivity`.
- Built: relay Live keeps OTP activity (status/sender only, no codes) and the
  QR pairing flow; added "Show my QR" in inbox overflow and "Show my QR" on
  the Live status card when a recipient is set. `MainActivity` now honors a
  `tab` extra so shell links land on Live/People.
- Verified: unit suite green, UX/mobile/docs green, APK built. Emulator smoke:
  inbox overflow shows "Show my QR"/"Improm relay"; "Show my QR" opens relay on
  People; Live shows the activity log/status card.

## M6 — launch

**M6.a Dark theme** — done (alpha21)
- Files: `Tokens`, `values-night/values.xml`, four messenger screens, relay
  `MainActivity`.
- Built: `Tokens.apply(context)` switches the palette from the system UI mode;
  every screen calls it in `onCreate` before building views. Dark surfaces are
  `#0F141B` / `#161E27` / `#1B242F` with `#8AB4F8` accent, `#E8EAED` text;
  primary-button text flips to dark ink for contrast. The relay panel uses the
  same dark palette, and `values-night` gives dialogs, popups and system bars a
  dark theme. No in-app toggle: it follows system night mode.
- Verified: unit suite, UX/mobile/docs checks, APK green; emulator pass in both
  light and night mode across inbox, thread, compose, Codes and relay.
- Learned: static token fields must be refreshed on every `onCreate` because a
  UI-mode change recreates activities; `-1` text on a light-dark accent fails
  contrast, hence `ON_PRIMARY`.

**Codes OTP hub (relay setup in Codes)** — done (alpha22)
- Files: `CodesActivity`, new `RelaySetup`, `PhoneProfile`, `RelayQueue`,
  `UiProtection`, `scripts/ux-check.py`, docs.
- Built: Codes now opens as "Codes and forwarding": a relay card above the codes
  list carries forwarding state, recipient, the full setup steps (create QR,
  enter number, scan, pick from contacts, paste QR text), pause/play, contact
  names and a compact OTP activity log. Setup dialogs and permission handling
  live in `RelaySetup` so the activity stays under the 400-line stop rule.
  Three package-private helpers were made public for cross-package reuse.
  `MainActivity` (Live/People) stays as the advanced shell for managing
  multiple contacts; retiring it is a separate chunk.
- Verified: unit suite, 18 UX cases (two new Codes cases), docs/mobile checks,
  APK; emulator pass in light and night mode across first-run setup, codes and
  the existing relay shell.
- Learned: the relay's consent/QR/permission flow is self-contained but was
  written against `MainActivity`; extracting it first avoids a second copy of
  the security-sensitive dialogs.

**M6.b Accessibility and font scaling** — done (alpha23)
- Files: new `Accessibility` helper, `InboxActivity`, `ThreadActivity`,
  `ComposeActivity`, `CodesActivity`, `RelaySetup`, `MainActivity`,
  `scripts/ux-check.py`, docs.
- Built: every interactive control is at least 48dp (glyphs, buttons, chips,
  reply/send, notification action, relay link, QR enlarge). Text containers use
  `minHeight` + `WRAP_CONTENT` instead of fixed dp heights, so SP text grows
  with the system font scale. New `Accessibility.hideChildren` collapses each
  inbox/code/message row into one TalkBack announcement; hidden picture views
  and duplicate children are marked `IMPORTANT_FOR_ACCESSIBILITY_NO`. Added
  labels for "Turn on notifications", "Open relay settings", "Enlarge my QR",
  "Scan a contact QR" and "Download picture message"; Codes has one Copy
  target per row instead of a duplicate clickable row.
- Verified: unit suite, 22 UX cases (four new a11y cases), docs/mobile checks,
  APK; emulator pass at font scale 1.0 and 1.3 across inbox, thread, compose,
  Codes and relay.
- Learned: programmatic views need `setMinimumHeight` rather than exact
  `LayoutParams` heights — `setTextSize` is already SP, so clipping came from
  containers, not text units.

**M6.c Indic strings** — done (alpha24)
- Files: new `values/strings.xml`, `values-hi/strings.xml`, `AppLocale`, five
  messenger/relay screens, UX suite, `SmsRepositoryTest`, docs.
- Built: 183 string pairs cover inbox, thread, compose, Codes and relay setup.
  `AppLocale` keeps an English/Hindi choice in `sms_ui` prefs and wraps each
  Activity base context with `createConfigurationContext`; the inbox overflow
  has a "Language" item that toggles and recreates. Consent copy is written,
  not machine translated. The advanced Live/People shell stays English until
  it is retired.
- Verified: unit suite, 28 UX cases (six new i18n cases), docs/mobile checks,
  APK; emulator pass in English and Hindi at font scale 1.0 and 1.3.
- Learned: Robolectric's `CodesActivity.section` now returns a resource id, so
  section headers follow the locale without a second string set. Placeholder
  names may be reordered in Hindi for natural word order; the UX check compares
  sorted format arguments.

**M6.d Play pack** — done (alpha25)
- Files: `docs/sms-app/play-release.md`, `docs/sms-app/privacy-policy.md`,
  README.
- Built: the release plan now carries the full SMS permissions declaration
  (messenger is the core feature, relay is secondary), Data Safety "no
  collection, no sharing", disclosure/consent wording, short and full
  listing copy, screenshot guidance, staged rollout and risks. The privacy
  policy states that SMS/MMS and preferences stay local, the relay sends one
  OTP to one user-chosen contact, and there is no `INTERNET` permission.
- Verified: unit suite, 28 UX cases, docs/mobile checks and APK all green;
  the packaged release manifest has no `INTERNET` (only SMS, MMS, camera,
  notification, phone-number, boot and overlay permissions).
- Still external: host the policy at a public URL, run Play's pre-launch
  report, submit the declaration and pass a real-SIM MMS check before the
  closed track. These cannot be verified from the emulator.
- Learned: contacts come from Android's picker, so no `READ_CONTACTS`
  permission is needed; camera is declared for QR scanning only.

**M7.a Single OTP workspace** — done (alpha26)
- Files: new `OtpWorkspace` and `RelayContacts` helpers, `CodesActivity`,
  `InboxActivity`, `MessageNotifications`, `RelaySetup`, `RelayStore`,
  `RelayNotifications`, `SmsReceiver`, `RelayQueue`, `values`/`values-hi`
  strings, UX suite, unit tests, `README`, plan and ledger. `MainActivity.java`
  and its manifest entry were deleted.
- Built: Codes is the only OTP and forwarding home. The tall card is a compact
  status strip (off / on / paused) with a single 48dp setup or pause/turn-on
  action; setup stays a one-step flow in `RelaySetup`. Each code row shows
  "Forwarded to Anita", "Stayed on this phone" or "Forward was not sent" via
  a backward-compatible `code` field on relay events; older events fall back
  to sender + one-hour match. Recent activity is three lines at the bottom of
  Codes. Registered contacts, "Use for forwarding", remove confirmation and
  "Show contact names" moved into a `Forwarding settings` sheet. OTP and relay
  notifications open Codes with `focus_newest`, which scrolls to the newest
  code and makes Copy primary. Inbox overflow keeps only Codes and Language.
- Verified: unit suite (new code-field and per-code lookup cases), 22 UX cases
  (workspace surface replaces the old Live/People contracts), docs/mobile
  checks and APK; emulator pass at alpha26 with SMS role retained at font
  scale 1.0 and 1.3, in English and Hindi. Covered first run, setup sheet,
  on, paused, notification tap, failure label and Hindi settings sheet. No
  out-of-bounds nodes; locale and font scale were reset afterwards.
  Screenshots: `63`–`71` in `dist/screenshots/`.
- Learned: the 400-line rule paid for two helper extractions; the UX suite had
  to be rewritten with the shell, not patched, or stale cases would guard a
  deleted screen.

**M7.b Explicit QR and scan setup paths** — done (alpha27)
- Files: `CodesActivity`, `RelaySetup`, `RelayContacts`, new `RelayQr`,
  `values`/`values-hi` strings, UX suite, `VERSION`, `README`, plan, ledger.
- Built: Codes first run now puts **Scan contact QR** (camera) in the status
  strip with **Show my QR** (receive-side QR) and **More ways to add a
  contact** as secondary actions. "Show my QR" creates the local profile when
  absent; if phone-number permission is denied or no SIM number is available,
  the QR details dialog collects it manually. The QR dialog and edit flow were
  extracted to `RelayQr` to keep `RelaySetup` under 400 lines. Forwarding
  settings also offers "Show my QR".
- Verified: unit suite, 23 UX cases (new QR/scan contracts), docs/mobile
  checks and APK; emulator pass on API 35 with SMS role retained. Covered
  first-run setup strip, show-my-QR profile creation, permission-denied
  fallback to manual QR details, forwarding setup and both locales at font
  scale 1.0 and 1.3. Real camera decode needs a device with a scannable QR;
  scanner wiring is covered by the UX contract. Screenshots `72`–`77`.
- Learned: strings with curly apostrophes compile where straight apostrophes
  break AAPT resource flattening; use the typographic form in XML.

**M7.c Load cache and mobile layout polish** — done (alpha28)
- Files: `InboxActivity`, `CodesActivity`, `OtpWorkspace`, `VERSION`, `README`.
- Built: inbox/codes use a short process cache so reopen shows rows immediately
  and refreshes silently (no blocking "Loading…" when cached rows exist).
  Unread badges are single-line with min width/padding so 2-3 digit counts do
  not spill. Codes header is compacted into a two-line mobile bar and the
  relay card/status strip padding was tightened.
- Verified: unit suite, UX suite (23), docs/mobile checks, APK; emulator smoke
  on API 35 for inbox reopen, unread badge rendering, and Codes header layout.
- Learned: process-lifetime cache is enough for perceived speed here; keep the
  explicit refresh path forcing a real reload.

**M7.d MMS sender label and launcher identity** — done (alpha29)
- Files: `PduParser`, `AddressText`, `MmsStore`, `MmsDownloader`,
  `SmsRepository`, `ic_launcher`, `AndroidManifest`, tests, `VERSION`, `README`.
- Built: an unknown MIB charset in an MMS address/subject now falls back to
  UTF-8 text instead of being decoded as a bogus charset. Addresses that are
  still not phone/contact-shaped are rejected before they reach conversation
  titles, so a broken MMS header shows "Unknown" instead of a long strip of
  gibberish. The launcher icon is now an SMS bubble with a small relay badge
  at the top right, matching Improm as a messaging app with relay inside.
- Verified: unit suite, UX suite (23), docs/mobile checks, APK; emulator pass
  on API 35 installed the release and opened the inbox with the new launcher
  icon. Bad-sender decoding is covered by unit tests; a carrier MMS still
  needs a real SIM.
- Learned: keep address sanitation in one helper; both the parsed address and
  provider rows need it because platform MMS rows can predate our parser.

**M7.e Reject opaque MMS sender IDs** — done (alpha30)
- Files: `AddressText`, `SmsRepositoryTest`, `VERSION`, `README`.
- Built: the address filter now rejects long single tokens that mix letters
  and digits (for example `mfyg63dmn5ptenc7g5pws3tt`) and long lowercase
  identifier-like strings. Phone numbers, names and email addresses still
  pass, so the sender label falls back to "Unknown" instead of showing a
  carrier/group token as a person.
- Verified: unit suite (including the reported token), UX suite (23),
  docs/mobile checks, APK and an emulator install/inbox pass.
- Learned: a permissive "letters and digits" filter is not enough; opaque
  MMS IDs are alphanumeric too.

**M7.f Relay reason visibility** — done (alpha31)
- Files: `SmsReceiver`, `OtpWorkspace`, `OtpWorkspaceTest`, `VERSION`, `README`.
- Built: when forwarding was auto-paused (notifications blocked or SMS send
  permission missing), the next OTP now records the real reason instead of the
  generic "forwarding is paused". Codes now shows the stored relay status text
  for a failed/skipped code, so "Forward not sent" becomes actionable.
- Verified: targeted OtpWorkspace unit test and full app checks before APK.

**M7.g Readable senders, compact Codes header and send status** — done (alpha32)
- Files: `AddressText`, `SmsRepository`, `DeliveryTicks`, `SendFailures`,
  `SmsSender`, send callbacks, `ThreadActivity`, `OtpWorkspace`, `CodesActivity`,
  strings, UX and unit suites, `VERSION`, `README`.
- Built: RBM agent IDs such as `licious_lcb9r7m6_agent@rbm.google.com` now
  display as `Licious`; the stored provider address stays untouched. Codes
  relay header is one compact state/detail row with inline secondary actions,
  keeping every state and click path. Outgoing messages show one tick when sent
  and two green ticks when delivered. Failed sends keep the carrier reason
  (missing SMS SIM, radio off, no service, rejected) next to "Not sent".
- Verified: unit suite, UX suite (new compact-header, tick and failure-reason
  contracts), docs/mobile checks, APK and emulator pass.
- Learned: prettify only at display time; `fromAddress` still needs the raw
  provider address for replies and row lookups.

**M7.h Keyboard, live ticks and contact names** — done (alpha33)
- Files: `AndroidManifest`, `Tokens`, `ContactNames`, `SmsRepository`,
  `ThreadActivity`, `InboxActivity`, strings, UX/unit suites, `VERSION`, `README`.
- Built: inbox, thread and compose use `adjustResize`; a shared inset helper
  adds the IME so the reply/compose bar stays above the keyboard. The thread
  observes SMS and MMS provider changes, so a delivery receipt updates the
  ticks while the conversation is open. Inbox overflow has an opt-in "Show
  contact names" item that requests `READ_CONTACTS` only on tap and then
  resolves saved contacts in list and thread titles.
- Verified: unit suite, UX suite (29 contracts), docs/mobile checks, APK and
  emulator pass (keyboard, live double ticks, saved-contact label).
- Learned: delivery ticks are only live if the open thread watches the provider;
  a screen reload alone never sees a background status update.

**M7.i Contact-name default, code state lookup, compact relay header** — done (alpha34)
- Files: `ContactNames`, `OtpWorkspace`, `CodesActivity`,
  `RelaySettingsActivity`, `RelayContacts`, `MessageNotifications`,
  strings, UX/unit tests, `VERSION`, `README`.
- Built: contact names show by default when `READ_CONTACTS` is already
  granted (no startup prompt); code forwarding state lookup normalises sender
  digits so formatted numbers still match; Codes relay header is two lines
  (Forwarding On/Off toggle + More settings, then recipient chips) and More
  settings opens a page (no popup, no phonebook add option, QR only).
- Verified: unit suite, UX suite (29 contracts), docs/mobile checks, APK.
- Learned: a permission-gated feature needs a sane default when permission is
  already present; sender formatting breaks exact-string event lookup.

**M7.j Unread row time, QR-only cleanup** — done (alpha35)
- Files: `InboxActivity`, `RelaySetup`, `RelayContacts`, strings, unit/UX
  tests, `VERSION`, `README`.
- Fix: the inbox time column now has a fixed 72dp width and the time view is
  single-line, so a visible unread badge cannot squeeze `HH:mm` down to the
  hour. The last phonebook picker path (`pickContact`, request code 60,
  `ContactsContract`) is removed, so contact registration is QR-only.
- Learned: a weighted middle column can starve a `WRAP_CONTENT` sibling when a
  badge becomes visible; verify time text width, not just its string.
- Regression: new UX cases `inbox.unread_time_column` and
  `workspace.qr_only_registration`, plus `SmsRepositoryTest` minute tests.

**M7.k Plain forwarding settings people list** — done (alpha36)
- Files: `RelaySettingsActivity`, strings, UX suite, `VERSION`, `README`.
- Built: registered people are a simple name + phone list. The dead "Selected"
  badge and the right-side "Use for forwarding" / "Remove" text actions are
  gone; the selected recipient is shown by a blue label only. Long-press a row
  to remove (existing confirm dialog). Recipient switching stays on Codes chips.
- Learned: a static status label beside actions reads as a broken button; keep
  list rows informational and move destructive actions to long-press.

**M7.l One codes list, no separate activity feed** — done (alpha37)
- Files: `CodesActivity`, strings, UX suite, `VERSION`, `README`.
- Built: removed the trailing "OTP activity" block from Codes. Every code row
  already carries its sender, time and relay state, so a second metadata list
  at the bottom was a duplicate that forced extra scrolling.
- Learned: if a row already shows the state, do not add a second feed of the
  same events below it; keep one list as the source of truth.

**M7.m Code rows open SMS, overflow cleanup, theme** — done (alpha38)
- Files: `CodesActivity`, `ThreadActivity` intent, `InboxActivity`,
  `AppLocale`, `AppTheme`, `Tokens` context, strings, UX suite, `VERSION`,
  `README`.
- Built: tapping a code row opens the real SMS conversation; the Copy chip
  stays for one-tap copy. Inbox overflow keeps only real settings/actions and
  drops duplicates already on the screen (New message, Codes, Refresh). Theme
  picker adds Light / Dark / Follow system, stored locally and applied via the
  wrapped activity config.
- Learned: keep row tap for navigation but leave the Copy chip as its own tap
  target; menu items must not duplicate visible primary controls.

**M7.n Codes live sync** — done (alpha39)
- Files: `CodesActivity`, UX suite, `VERSION`, `README`.
- Fix: Codes now observes SMS provider changes and RelayStore preference
  changes while visible, and forces reload on resume; cache TTL no longer
  blocks a forced refresh. This keeps new OTP rows and forwarded/stayed state
  in sync.
- Learned: a static cache is only safe when there is an invalidation path for
  both the provider source and local relay-state updates.

**M7.o Forwarded relay SMS appears in Codes** — done (alpha40)
- Files: `OtpDetector`, `SmsReceiver`, `OtpWorkspace`, `SmsRepositoryTest`,
  `OtpDetectorTest`, `MessageClassifierTest`, `OtpWorkspaceTest`, UX suite,
  `VERSION`, `README`.
- Fix: `OtpDetector.findCode` used to reject any message starting with
  `[Family Relay]`, so a forwarded OTP received as a normal SMS was ignored by
  Codes (and by classification). It now strips the relay prefix and the
  `From:` header line, so short numeric sender codes such as `51234` can never
  be picked instead of the real OTP. `SmsReceiver.process` uses the same
  detector on the full body, so Codes and relay state agree on the code; the
  `relayed` guard still stops a forwarding loop.
- Status: `OtpWorkspace.state` treats both forwarded-receive statuses
  (registered and unregistered forwarder) as "Stayed on this phone" instead of
  a red "Skipped" failure.
- Verified: unit suite (63 tests), UX suite (36 cases), API 35 emulator — a
  `[Family Relay]\nFrom: 51234\nYour OTP is 777888` inbox row appears in Codes
  as `777888`, tapping it opens the real thread with the full message.
- Learned: provider-delivered forwarded messages are real SMS rows and must be
  detectable by the Codes view; only the forwarding loop must skip them, and
  stripping the relay prefix without stripping `From:` risks copying the
  original sender's shortcode instead of the OTP.

**M7.p Relay message confirmation on code tap** — done (alpha41)
- Files: `CodesActivity`, `OtpWorkspace`, `RelayQueue`, `SmsSender`,
  `SendResultReceiver`, strings (en/hi), UX suite, `VERSION`, `README`.
- Fix: forwarded OTPs now persist the `[Family Relay]` SMS as a real sent
  provider row (reused across retries, status updated by carrier callback),
  and tapping a forwarded code shows the exact relay message with an
  "Open conversation" action to the registered family member's thread.
- Verified: unit suite (63 tests), UX suite (37 cases), API 35 emulator —
  injected `414141` created a `SENT` row to `+919876543210`; the Codes row
  showed "Forwarded to MS Manchanda"; tapping it showed the exact
  `[Family Relay]` message; "Open conversation" opened the family thread with
  that message and `✓· Sent`.
- Learned: the sender needs to see the actual forwarded message, not only a
  status label; the system provider stays the single source of truth.

**M7.q Received-from label and compact Forwarding toggle** — done (alpha42)
- Files: `OtpWorkspace`, `CodesActivity`, strings (en/hi), `OtpWorkspaceTest`,
  UX suite, `VERSION`, `README`.
- Fix: a forwarded OTP received from a paired family member now reads
  "Received from <name>" instead of "Stayed on this phone", with the raw
  number as the fallback when contact names are hidden or the sender is not
  registered. Name lookup normalises phone formatting (`ContactCard.samePhone`).
- Fix: the large green/white On/Off pill in the Codes header is replaced by a
  standard Android switch on the same 48dp row and touch target; turning it on
  still runs the consent/permission setup before enabling.
- Verified: unit suite, UX suite (38 cases), docs/mobile checks, APK, and
  API 35 emulator proof of the label and switch.
- Learned: a received forward is a delivery event from a person, not a local
  "stayed" state; keep status actions at standard control size in the header.

**M7.r Actionable links and numbers in messages** — done (alpha43)
- Files: `ThreadActivity`, `MessageLinks`, `OtpWorkspace`, strings (en/hi), tests, UX suite, `VERSION`, `README`.
- Fix: message bodies linkify web URLs, emails and phone numbers so they open the default app; plain numeric tokens (4+ digits) copy on tap ("Number copied"). Relay-message dialog uses the same treatment.
- Verified: unit suite (incl. MessageLinksTest), UX suite (39 cases), docs/mobile checks, APK build. No on-device tap verification this pass (remote/no emulator attached).
- Learned: use Android Linkify for web/email/phone and add a non-overlapping span for plain numeric tokens; keep pending-MMS download rows non-linkified.

**M7.s Codes inbox filter and auto-forwarding workflow** — done (alpha44)
- Files: `CodesPanel` (new), `InboxActivity`, `CodesActivity` (shim),
  `Tokens`, `OtpWorkspace`, `RelaySetup`, `RelaySettingsActivity`,
  `UiProtection`, strings (en/hi), Robolectric tests, UX suite, `VERSION`,
  `README`, `ux-flows`.
- Fix: Codes is now the `Codes` bubble on the home inbox, rendered by
  `CodesPanel` in place under the same app bar, search pill (`Search codes`)
  and bubbles. `CodesActivity` is a redirect shim; `CodesActivity.intent`
  targets `InboxActivity` with `open_codes` so notifications land on the
  Codes bubble with no intermediate page. The non-default-SMS gate's `Codes
  and forwarding` link opens the same filter in relay-only mode.
- Fix: Codes top is one workflow (`Set up auto-forwarding` -> `1. Scan their
  QR` -> `2. Turn on forwarding on this phone` with a standard `Switch`),
  with `Show my QR to receive codes` and `More settings` as plain blue text
  links (`Tokens.textLink`). Only `Tokens.primaryButton` is used, only for
  Scan before a recipient exists. `OtpWorkspace.status` (button boxes, state
  pill, cutoff single-line row) and recipient chips are gone.
- Fix: `RelaySetup.scanQr()` goes straight to the scanner when the profile
  exists and resumes into it after one-time number setup when missing;
  cancelling edit clears pending scan flags. `requestEnable()` keeps
  `pendingAutoEnable` across permission requests so consent + grant turns
  forwarding on without a second tap. `More settings` people rows switch on
  tap and confirm removal on long-press. `UiProtection.protect` catches
  `SecurityException` from `setHideOverlayWindows` on sideloaded ROMs.
- Verified: Robolectric unit suite (82 tests), UX suite (41 cases), `npm test` mobile
  rules and 360/390px Playwright checks, `npm run apk` / `verify-apk.py`. No
  on-device check (no emulator attached).
- Learned: a filter bubble must swap content inside the host Activity, not
  start another Activity; pending flow flags must be cleared on every cancel
  path and preserved only across the system permission dialog they trigger.

**M7.t Existing setup users skip onboarding steps in Codes** — done (alpha45)
- Files: `CodesPanel`, strings (en/hi), `CodesPanelTest`, UX suite, `VERSION`,
  `README`, `ux-flows`.
- Fix: once a recipient exists (`store.recipient() != null`), the Codes header
  switches from the numbered Set up auto-forwarding workflow to a compact
  ongoing view: `Auto-forwarding` + `More settings` blue link, `Sending codes
  to <name>`, `Forwarding on` (green) / `Forwarding paused` state text beside
  the standard Switch, and `Show my QR to receive codes` blue link. Removing
  the selected contact brings back the setup workflow.
- Data continuity: existing users upgrading from alpha44 or earlier keep
  profile, QR, contacts, selected recipient, `enabled`, `consent_version` and
  all SMS — keys in `family_relay` prefs and Telephony provider are unchanged.
- Verified: Robolectric unit suite (83 tests, incl. Hindi 360dp configured
  header), UX suite (41 cases), docs/mobile checks, APK, and API 35 emulator
  in-place upgrade from alpha43 -> alpha45 screenshots (English, Hindi,
  new-user setup).
- Learned: an onboarding header must key off setup completion (recipient
  chosen), not only `enabled`, so paused existing users are not treated as
  first-run users either.

**M7.u One setup button + step-by-step wizard for new users** — done (alpha46)
- Files: `CodesPanel`, new `ForwardSetupActivity`, `RelaySetup`,
  `AndroidManifest.xml`, strings (en/hi), `CodesPanelTest`,
  new `ForwardSetupActivityTest`, new `ResourceSpacingTest`, `ux-check.py`,
  `verify-apk.py`, `VERSION`, `README`, `ux-flows`.
- Request: for new user setup, do not overwhelm with all bullets in the UI —
  show just a setup button and load a page walking through one step at a time.
- Fix: `CodesPanel.renderRelay()` `recipient == null` branch renders ONLY one
  `Tokens.primaryButton` (`Set up auto-forwarding`) which starts
  `ForwardSetupActivity` (`exported=false`, `AppLocale.wrap`, `Tokens.apply`,
  `Tokens.applyInsets`). Existing-user branch (`recipient != null`) unchanged.
- Wizard derives step from persisted state: step 1 (`recipient == null`) has
  `Step 1 of 2`, heading, one-line hint, single primary `Scan their QR` and one
  `Show my QR to receive codes` `Tokens.textLink`; step 2 (`recipient != null`)
  has `Step 2 of 2`, `Sending codes to <name>`, risk note, state + standard
  `Switch` (48dp, contentDescription, consent-gated turn-on, immediate pause),
  and single primary `Turn on forwarding` -> `Done` once enabled.
- `RelaySetup.setAutoEnableOnAuthorize(false)` lets the wizard pair without
  auto-enabling (`Authorize and continue`, re-scans of already-registered QR
  select instead of failing); default stays `true` so D17 auto-enable in
  `More settings` and existing surfaces is unchanged.
- Also fixed a pre-existing aapt2 bug found on device: aapt2 strips unquoted
  leading/trailing spaces in `<string>` values, so `authorize_prefix`,
  `phone_prefix`, `forward_full_otp_prefix` and 10 other prefixes/suffixes
  rendered as `AuthorizeRavi Kumar?` / `Phone:+91...`. Quoted all 13 values in
  EN and HI, added `ResourceSpacingTest` (reads packaged strings through
  Robolectric) and `ux-check.py` `i18n.no_stripped_edge_spaces`.
- Verified: Robolectric unit suite (91 tests), UX suite (42 cases with wizard
  guardrails), docs/mobile checks, APK (`verify-apk.py`), and API 35 emulator
  (`docs/screenshots/alpha46/`):
  - EN new user: home Codes only `Set up auto-forwarding` (1 blue button, no
    Switch/bullets) -> wizard step 1 -> Show my QR prompt + manual QR details
    fallback -> real camera QR decode via `hw.camera.back=imagefile:<png>` ->
    `Authorize Ravi Kumar?` / `Phone: +919900000001` -> `Authorize and continue`
    -> step 2 OFF (`enabled` false in prefs) -> primary turn on -> consent ->
    forwarding ON -> Switch off pauses immediately, Switch on asks consent
    (Cancel keeps off) -> `Done` returns to inbox Codes `Auto-forwarding` on.
  - HI new user: same flow end-to-end in Hindi with real camera QR decode,
    matching layout/overlap/48dp/1-blue-button checks.
  - Existing user: alpha45 (`recipient=Ravi`, `enabled=true`) upgraded in place
    to alpha46 kept `family_relay.xml` byte-identical, SMS rows identical, alpha45
    header (`Auto-forwarding`, `More settings`, `Forwarding on`, 0 blue buttons)
    unchanged, and Switch off -> `Forwarding paused` (no dialog) / Switch on ->
    consent dialog intact.
- Learned: derive wizard step from persisted store state and forward
  activity-result / permission-result callbacks to `RelaySetup` so returning
  from camera, QR dialog or permission prompts never loses the user's place.
  For emulator QR scanning, `hw.camera.back=imagefile:<1280x960.png>` in AVD
  `config.ini` feeds a flat QR image to the real `Camera`/`ScanActivity`
  pipeline (rewrite the PNG to rescan without reboot); virtualscene posters
  and runtime `virtualscene-image` did not decode.

## Suggested next six sessions

1. M3.b photo picker and downscale (next unblockable chunk).
2. M3.c MMS send (fixture-level; real delivery waits on M3.a0).
3. M3.d share-to-message.
4. M1.d dual-SIM send — DEVICE.
5. M2.d real carrier MMS receive — DEVICE.
6. M3.e picture-send pass — DEVICE.

Before closed testing, ship M3 and complete the Play submission steps in
`play-release.md`. The Live/People shell is gone; Codes is the only relay
surface, so new M3 work must not reintroduce a second OTP home.

Device-only work stays parked together: dual-SIM send, real carrier MMS
receive, MMSC probe and picture-send pass.

## Stop rules

- If a chunk needs two devices or a SIM, mark it DEVICE and move on.
- If one file grows past four hundred lines, extract a helper first.
- If verification surprises you twice, write the finding into the brain and
  split the chunk; do not push through.

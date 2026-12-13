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

Done: M1 core (alpha3), read/delete (alpha4), search and delivery (alpha5).
Next: **M1.a archive view**.

## Context packs

Read only what the chunk lists. These cover almost everything:

- Messenger UI: `InboxActivity`, `ThreadActivity`, `Tokens`.
- Provider data: `SmsRepository`, `MmsStore`, `MmsDownloader`, `MmsPdu`.
- Notifications: `MessageNotifications`, receive path in `SmsDeliverReceiver`.
- Policy and budgets: brain sections D18–D24, "Performance budgets".

## M1 — SMS complete (remaining)

**M1.a Archive view** — S
- Files: `SmsRepository`, `InboxActivity`.
- Context: provider allows only one conversation update, `archived`
  (`Threads.ARCHIVED`), via `content://mms-sms/conversations/<id>`. The
  conversations query already returns `archived`; the inbox ignores it today.
- Build: filter archived out of the default list, archive and unarchive from
  long-press, add an "Archived" entry to the overflow menu.
- Verify: archive leaves All, appears in Archived, unarchive restores it, and
  the rows were never deleted.

**M1.b Thread mute** — S
- Files: `MessageNotifications`, `SmsRepository` (or a small `MuteStore`),
  `InboxActivity`, `ThreadActivity`.
- Context: the provider has no mute column, so mute is local state keyed by
  thread id. Receive path already calls `MessageNotifications.post`.
- Build: mute and unmute in long-press plus thread menu, a mute glyph on the
  row, no notification when muted, unread badge still counts.
- Verify: muted thread receives without a notification, badge still appears,
  unmute restores notifications.

**M1.c Notification grouping** — S
- Files: `MessageNotifications`.
- Context: per-thread ids exist; add `setGroup("messages")` on each thread
  notification and one summary notification.
- Build: group children per thread, summary shows count, tapping a child opens
  its thread, summary opens the inbox.
- Verify: two threads notify as one stack; summary count is right; dismiss all
  clears both.

**M1.d Dual-SIM send selection** — M
- Files: `SmsSender`, `ComposeActivity`, `ThreadActivity`, new small picker.
- Context: `SmsManager.createForSubscriptionId` is already used with the
  default subscription. `SubscriptionManager.getActiveSubscriptionInfoList`
  may need `READ_PHONE_STATE`; probe before building UI.
- Build: one-tap SIM choice when two SIMs are active, persisted per thread,
  `sub_id` written on the sent row.
- Verify: each SIM sends, row carries its `sub_id`, single-SIM hides the UI.

## M2 — MMS receive hardening

**M2.a0 Pending store spike** — S
- Files: `MmsDownloader` only, plus a throwaway log.
- Context: today a picture is persisted only after a successful download, so
  there is nothing to retry or tap.
- Build: log the WAP push fields and decide the pending row shape (local
  prefs versus an `mms` row with no parts). Ship no UI.
- Verify: one log line per push with content location, size, expiry.

**M2.a Tap to download** — M
- Files: `MmsDownloader`, `SmsRepository`, `ThreadActivity`, `InboxActivity`.
- Depends on M2.a0.
- Build: a "Tap to download" row in the thread, automatic download per
  setting, retry on tap, failure copy that names the reason.
- Verify: fixture lands as pending, tap downloads and renders, airplane mode
  shows a retry row that works after reconnecting.

**M2.b Group thread replies** — M
- Files: `SmsSender`, `ThreadActivity`, `SmsRepository`.
- Context: `sendMultipartTextMessage` is single-address; a group thread needs
  one send per recipient and one row with the provider thread id. Confirm how
  the provider assigns `thread_id` when `THREAD_ID` is supplied on insert.
- Build: show the reply bar for groups, send to every participant, keep one
  row in the shared thread, show partial failure.
- Verify: a three-recipient thread keeps one row, each recipient receives once,
  and the thread still sorts by date.

**M2.c Picture notification** — S
- Files: `MessageNotifications`, `SmsDeliverReceiver` (MMS path).
- Build: big-picture style notification with the decoded thumbnail, tap opens
  the thread with the image visible.
- Verify: fixture notification shows the picture and opens the right thread.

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

**M4.a Codes screen** — S
- Files: `InboxActivity` (Codes chip), new `CodesActivity`.
- Context: `OtpDetector.findCode` and the copy chip already work.
- Build: dedicated list with expiry grouping, copy on tap, no auto-delete.
- Verify: codes are grouped, copy puts the code on the clipboard, messages
  survive a cleanup pass when cleanup is off.

**M4.b Opt-in cleanup** — M
- Files: new cleanup job plus settings, `SmsRepository` delete helpers.
- Context: default off; never touch messages that contain a code.
- Build: WorkManager weekly job, preview count before enabling, undo window.
- Verify: enabling with a preview deletes only old promotional rows.

**M4.c Promo silence** — S
- Files: `MessageNotifications`, classifier use.
- Build: promotional messages stay in the inbox but notify silently after the
  first one in a thread.
- Verify: a promo burst yields one quiet notification.

**M4.d Classifier golden set** — S
- Files: `MessageClassifier`, tests, `docs/sms-app/test-plan.md`.
- Build: thirty real anonymised samples in the test fixture, one table-free
  expectations file, fix rules until the set passes.
- Verify: golden set green and the Codes view still catches every code.

## M5 — relay port

**M5.a Relay on the default path** — M
- Files: `SmsDeliverReceiver`, relay enqueue, `MessageClassifier`.
- Context: dedupe key is `address|body|timestamp|subId`; forward before any
  cleanup, persist before notify.
- Build: one forward per code, queue survives process death, skip log entry.
- Verify: code forwarded once, no duplicate after a reboot, no forward of a
  personal message.

**M5.b Relay setup flow** — M
- Files: `MainActivity` (relay tab), new setup activity.
- Context: contacts permission is requested only here, and only when "Show
  contact names" is on.
- Build: pick one recipient, picker, pause switch, name display toggle.
- Verify: no permission prompt at first launch; declining contacts still
  works; one recipient only.

**M5.c Upgrade and default-lost (D17)** — M
- Context: 1.3.6 held `SMS_RECEIVED`, 2.0 holds `SMS_DELIVER`; a window
  exists between install and role grant.
- Build: migrate old preferences, warn while not default, explain missed
  messages in the gap, keep the role banner honest.
- Verify: install over 1.3.6 keeps the recipient, role loss warns, granting
  the role stops the warning.

**M5.d Live log and QR** — S
- Build: keep the existing Live tab and QR pairing inside the new shell.
- Verify: log still records status and sender only, never codes.

## M6 — launch

**M6.a Dark theme** — M
- Files: `Tokens`, all three screens, `values-night`.
- Context: dark tokens are already chosen in the brain; only light is coded.
- Verify: every screen and dialog in dark, contrast checked on the emulator.

**M6.b Accessibility and font scaling** — S
- Build: content descriptions, 48dp targets, 1.3x font pass, TalkBack order.
- Verify: font scale 1.3 has no clipping, TalkBack reads bubbles sensibly.

**M6.c Indic strings** — M
- Context: Hindi first, then Marathi; no machine-translated policy copy.
- Build: `values-hi` and a language switch, keeping every string resource.
- Verify: the messenger works end to end in Hindi with no clipped labels.

**M6.d Play pack** — M
- Files: `docs/sms-app/play-release.md`, listing assets, privacy policy page.
- Build: SMS declaration, Data Safety "no collection", closed-track plan.
- Verify: pre-launch report clean, declaration accepted, no INTERNET in the
  merged manifest.

## Suggested next six sessions

1. M1.a archive view.
2. M1.c notification grouping.
3. M1.b thread mute.
4. M1.d0 dual-SIM probe, then M1.d.
5. M2.a0 pending store spike.
6. M2.a tap to download.

Finishing M1 first keeps the SMS surface trustworthy before MMS grows.

## Stop rules

- If a chunk needs two devices or a SIM, mark it DEVICE and move on.
- If one file grows past four hundred lines, extract a helper first.
- If verification surprises you twice, write the finding into the brain and
  split the chunk; do not push through.

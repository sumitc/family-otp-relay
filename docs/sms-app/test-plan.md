# Test plan

## Unit

- GSM-7 and UCS-2 segmentation: 160/70, emoji, Hindi and Tamil.
- PDU dedupe key and duplicate suppression.
- Classifier on a golden set of about 300 labelled messages.
- Transactional recall at or above 95%; OTP messages never silenced.
- OTP detector and code extraction.
- Cleanup scheduler respects the off default.
- Thread reconciliation and archive/mute persistence.
- MMS PDU round-trip: encode one image, decode it back, parts intact
  (`MmsPduTest`, Robolectric).
- Malformed push payloads return null instead of crashing.
- Conversation merge: an SMS and an MMS in one thread keep order.
- Thread labels: one, two and many recipients (`SmsRepositoryTest`).

## Instrumentation

- Role request through `RoleManager`.
- Injected `SMS_DELIVER` via the emulator console.
- Injected picture-message fixture through `DebugMmsReceiver` (debug builds
  only): the app stores a generated JPEG and the thread must render it.
- Provider write assertions: exactly one row per message.
- Inbox shows sent-only threads; opening a thread flips `read`/`seen`.
- Inline reply appends to the same thread and clears its notification.
- Long-press: mark read/unread flips the badge; delete removes both tables.
- Archive: hides the thread from the inbox, keeps its rows, lists it in
  Archived, and unarchiving restores it. Only the collection URI works.
- Notifications: two threads make two children and one summary; a second
  message in a thread replaces its child; opening a thread recounts the
  summary; opening the last thread removes it.
- SIM probe: without phone state the active list is empty, the count throws,
  and the default SMS subscription still resolves.
- Pending picture: a push stores a parts-less `mms` row, the inbox lists the
  thread with the subject, and deleting it nulls the thread snippet.
- Tap to download: with auto off the row stays pending; a tap retries; a
  failure names the reason; a completed download fills the same row and the
  thread shows one picture, not two.
- Auto setting: overflow toggles it, the label flips, and a push with auto on
  requests the download immediately.
- Group reply: a multi-recipient thread shows the reply bar, one reply stores
  one sent row in the shared thread, and the radio is asked once per person.
- Group partial failure: note which recipients failed only when a send throws.
- Picture notification: a received picture expands to the image, shows the
  caption, and tapping it opens the sender's thread with the picture visible.
- Codes: the Codes chip and the overflow item open the Codes screen; received
  OTPs group under Today, older ones under Yesterday/Earlier; Copy puts the
  code on the clipboard; no message row is deleted.
- Cleanup: default off; preview counts only old promotional inbox rows; a row
  containing a code is never deleted; manual cleanup offers Undo and restore
  brings rows back; auto-clean toggle schedules/cancels the weekly job.
- Mute: mute from the thread header or the inbox long-press menu; an incoming
  message still gains an unread count but posts no alert; the inbox shows
  "Muted ·"; unmute restores alerts; the state survives a restart.
- Promo silence: a two-message promo burst posts one quiet child on the
  `promotions` channel; an OTP in the same thread still uses `codes`.
- Classifier: the 32-line golden fixture in
  `app/src/test/resources/sms-classifier-samples.txt` passes 32/32; adding a
  real anonymised SMS means adding one line and keeping the suite green.
- Search: an older message and an MMS caption both surface their thread.
- Delivery state: radio accept shows Sent, carrier report shows Delivered,
  radio rejection shows Not sent.
- Picture download, render, retry after failure, and part cleanup on delete.
- Inline reply, copy action, delete with five-second undo.
- Dark mode, 200% font scale, RTL, TalkBack labels.

## Reliability drills

- Process killed mid-receive.
- Process killed after a forward is queued but before the radio accepts it.
- Process killed after the radio accepts it: the job stays `submitted` and
  is never resent.
- Process killed mid-download, then resumed.
- Storage full, provider locked, no SIM.
- Dual-SIM send failure.
- Reboot with a pending relay or cleanup job.
- 20-message burst and a three-year history import.
- MMS on a real SIM: send, receive, failed download, picture-only thread.

## Performance budgets

- Cold start p50 400ms, p95 700ms.
- Receive to notification p95 500ms.
- List jank under 1% dropped frames.
- Search 10k messages p95 250ms.
- APK under 6MB, RAM under 100MB.
- Idle battery under 1% per day.

Measure with Macrobenchmark, JankStats and Perfetto. Capture a trace of the
receive path on every release candidate.

## Device matrix

Pixel for AOSP, Samsung One UI, Xiaomi HyperOS, Realme or Oppo, OnePlus.

API 26, 29, 31, 33, 35 and 36.

MMS needs a real SIM on at least one device. The emulator proves parsing,
storage and rendering from fixtures, not carrier download.

## Gates

Every change runs `npm test` for docs and the relay UX suite.

Every APK runs the structural verifier plus the unit suite.

No release candidate ships without one real-SIM MMS send and receive.

Release candidates also need the Play pre-launch report and a 30-minute
manual soak.

<details>
<summary><strong>Instrumentation without a network</strong></summary>

No analytics SDK. Counters and timings live in a 500-event ring buffer.

Diagnostics are hidden behind a long-press on the version and exported only
when the user chooses Share or Save.

Crash and ANR data come from Play Console vitals, which needs no in-app SDK.

</details>

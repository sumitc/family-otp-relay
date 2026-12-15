# Architecture

## Build

Gradle 8.11.1 with AGP 8.7.2, Java 17, min SDK 26, target 35.

`app/src/main/java` plus `../../source` are compiled together. The
decompiled `R.java` is excluded because AGP generates R.

Release signs with `signing/family-relay.jks` and the same package
`com.familyrelay.local`, so 1.3.6 installs upgrade in place.

The legacy `scripts/build-apk.sh` stays as a fallback for one release.

## Modules

- `ui` — inbox, thread, codes, compose, settings.
- `data` — provider repositories, contact cache, observers.
- `classify` — deterministic rules, no ML, no network.
- `relay` — detector, policy, sender, retry queue, ported from 1.3.6.
- `core` — tokens, diagnostics, i18n.

## Data ownership

The Telephony provider is the source of truth. Do not mirror messages.

Local storage holds only what the provider cannot:

- Category and classification reason per message id.
- Archived threads and per-thread mute.
- OTP cleanup queue, drafts, relay configuration.
- MMS metadata in the provider's `mms`, `addr` and `part` rows. The provider
  owns the part blobs in its own parts directory; Improm never mirrors them.
  The relay never forwards a picture.

Benefits: history appears instantly, no sync drift, low storage.

## Receive path

`SMS_DELIVER` reaches only the default app.

1. Parse PDUs with the subscription id.
2. Dedupe on `address|body|timestamp|subId`.
3. Insert once into `Telephony.Sms.Inbox`.
4. Classify in under 5ms.
5. Enqueue relay if enabled and the message is an OTP.
6. Post the notification.
7. Schedule any opt-in cleanup.

Persist before notify. Forward before delete. Delete is never implicit.

`SMS_RECEIVED` is kept only for the window before the user grants the role,
with the same dedupe key, so a race cannot double-forward.

### Relay queue

`RelayQueue` is the durable outbox between a received code and the radio.

- A job is written to `relay_queue` prefs before `sendMultipartTextMessage`
  is called, so a process kill cannot lose a forward.
- `pending` means the radio has not accepted the parts. `submitted` means it
  has, and the sent callbacks are the only thing that clears it. A submitted
  job is never re-sent, so boot cannot duplicate a message.
- Failures back off 30s, 2m then 10m through one `AlarmManager` self
  broadcast to `ControlReceiver`; boot, package replace and re-enabling
  forwarding also drain.
- A partly delivered message is dropped, never resent. A consent or
  recipient change is terminal. A submitted job with no callback is dropped
  after 15 minutes so it cannot block a slot. The queue holds 20 jobs.

### Picture messages

`WAP_PUSH_DELIVER` carries an MMS notification. Android requires this
receiver for the default role, so it is real, not a stub.

1. Parse the push, read the content location and size.
2. Store a pending row, then download when the setting allows it. Automatic
   download is on by default; above 1MB the row waits for a tap.
3. `SmsManager.downloadMultimediaMessage` writes the raw PDU into a
   `FileProvider` URI under `files/mms/`; the platform's
   `com.android.mms.service` owns the HTTP, so Improm needs no network
   permission.
4. Parse the PDU with the vendored decoder, then fill the pending row in
   place with `msg_box=inbox`, its `addr` rows and its `part` rows. The
   provider creates each part file; Improm opens the part URI and writes the
   bytes.
5. Notify with the caption, then let the thread render the picture.

Before download, store the push as a parts-less `mms` row:
`msg_box=inbox`, `m_type=130`, plus `ct_l`, `exp`, `m_size`, `sub`, `tr_id`
and a `THREAD_ID` from the sender. The row needs no parts, and the provider
lists the thread with the subject as its snippet.

`content://mms-sms/conversations/<id>` counts `m_type=130`, so the message
sorts like any other. Keep the row id: on success, update it in place
instead of inserting a second row.

Replacing the row is wrong. After a delete the provider leaves the thread
snippet null, so the picture's caption never returns on its own.

The thread shows a `Tap to download` line while the row is pending; tapping
it asks the platform service again. Automatic download is on by default,
skipped above 1MB, and can be turned off from the overflow menu.

A failed attempt stores a short reason ("No connection", "Carrier rejected
download") and the row shows it next to the tap label.

The PDU code is vendored from AOSP (Apache-2.0) under
`com.familyrelay.local.mms`, not `com.google.android.mms`: `framework.jar`
already ships hidden classes with that name on the boot classpath, and app
classes cannot override them. Repackaging is mandatory for release builds.

## Send path

`SmsManager.createForSubscriptionId` sends multipart SMS.

Write a `SENT / PENDING` row, then update status from the sent and delivered
`PendingIntent`s.

A group thread has no carrier-level group send, so `SmsSender.sendGroup`
writes one row with the supplied `thread_id` and calls the radio once per
participant. The single-address `sendMultipartTextMessage` cannot fan out.

Retry through a bounded `JobScheduler` job, maximum three attempts, with a
visible failed state.

### Picture messages

Compose converts to MMS when the message has an attachment or a group of
recipients. One image per message in P0.

- Photo Picker returns a URI; no media permission is requested.
- Downscale to the carrier's maximum from `getCarrierConfigValues()`.
- Encode one PDU, write it to cache, call
  `SmsManager.sendMultimediaMessage`.
- Insert the optimistic `mms` row first, then resolve sent and delivered.
- A failed part is marked failed, never left as "sending" forever.

## Threading

Thread ids are provider-owned. The inbox unions SMS (every visible box, not
just the inbox) with MMS rows, then resolves participant labels in one pass
from `content://mms-sms/conversations?simple=true` plus
`content://mms-sms/canonical-addresses`. That keeps sent-only threads and
picture-only threads visible without mirroring message rows.

A thread is labelled with its participants: one address, `A, B`, or
`A + 2 others`. Group threads key on the recipient set, not on a single
address.

### Read state and reply

Opening a thread sets `read`/`seen` on both tables and dismisses only that
thread's notifications. The inline reply bar writes a `SENT` row and sends
through `SmsSender`. Group threads keep the reply bar: one sent row plus one
radio call per participant.

Search runs in the provider, not on the loaded page: SMS `body LIKE` and
picture `part.text LIKE` matches collapse to one row per conversation, so a
thread surfaces even when the match is an older message or a picture caption.

Sent messages carry a delivery state in the timeline: "Sent" once the radio
accepts every part, "Delivered" when the carrier report arrives, "Not sent"
when the radio rejects a part. Both SMS paths register sent and delivered
`PendingIntent`s, and the row `status` column is the source of truth.

### Notifications

One alert per conversation, keyed by thread id, so a newer message replaces
the older alert instead of stacking.

All alerts share one manual group with a single summary: "N conversations"
plus the first five lines. The summary is rebuilt after each post, each clear
and each swipe.

The recount receives the just-posted child because
`getActiveNotifications` can lag one post behind. The summary uses
`GROUP_ALERT_CHILDREN`, since the framework builder has no `setSilent`.

Picture messages expand to the decoded image: `BigPictureStyle` with the
caption as the summary, plus the same bitmap as the large icon so the
collapsed alert shows a thumbnail. Tapping opens the thread, which decodes and
renders the picture.

Mute and promo silence share one gate in `MessageNotifications.post`.
`ThreadPrefs` keeps muted thread ids in local prefs; a muted thread posts
nothing at all, so its messages stay unread in the provider and never join
the summary. The thread header and the inbox long-press menu both toggle the
same flag, and the inbox snippet shows "Muted \u00b7" so the state is visible
after a restart.

Promotions stay on the low `promotions` channel (no sound, no heads-up) and
now set `setOnlyAlertOnce`, so a burst updates one quiet child per thread even
if the user raises that channel's importance later. An OTP never uses the
promotions channel: `MessageClassifier` gives it the high `codes` channel.

Opening a thread cancels only its own alert and recounts. A swipe fires a
delete intent that recounts too, so the count never goes stale.

### Classification

`MessageClassifier` is rule-based and offline. Order: OTP first, then money
movement verbs (`debited`, `credited`, ...), then promotional keywords, then
amount-only transaction markers, weak service words, and finally sender
heuristics. Promotions come before amount markers because real offers quote
prices ("Rs 5 lakh loan", "flat 40% off").

The M4.d golden set lives in
`app/src/test/resources/sms-classifier-samples.txt` (32 anonymised SMS) and
must stay green; add one line per new real-world misfire.

### Codes

The Codes screen scans received SMS newest first and keeps the rows whose body
passes `OtpDetector.findCode`. It groups them as Today, Yesterday and Earlier,
copies a code on tap, and is strictly read-only: no row is ever removed, so a
code survives any later cleanup pass that only touches promotional messages.

### Cleanup

Promotional cleanup is opt-in and off by default. A row is eligible only when
it is an inbox SMS, older than 30 days, classified as promotional, and
`OtpDetector.findCode` returns no code. The menu shows a preview count before
turning weekly cleanup on or before a manual run. Manual cleanup offers Undo,
which reinserts the removed rows. The weekly job uses `JobScheduler` and does
nothing when the switch is off.

### SIM selection

Without `READ_PHONE_STATE`, the active subscription list is empty and
`getActiveSubscriptionInfoCount` throws on API 35.

`getDefaultSmsSubscriptionId`, `getActiveModemCount` and
`createForSubscriptionId` still work, so the default SIM can always send.

The picker therefore appears only when more than one modem exists, and asks
for phone state at that moment. Refusing it falls back to the default SIM.

Long-pressing a conversation offers Archive, Mark read/unread and Delete
(with confirmation). Delete goes through
`content://mms-sms/conversations/<id>` so the provider removes SMS rows, MMS
rows and their part files together. Mark unread flags only the newest
incoming message, so the badge reads one.

Archive is a thread flag, not a message move. Write it to the collection URI
`content://mms-sms/conversations` with selection `_id=?`; only that path
updates the threads table and accepts just `archived`. The per-thread URI
updates `pdu` and `sms`, which have no `archived` column, so it throws.
Archived threads leave the inbox, keep every message, and appear in the
Archived view reachable from the overflow menu.

Provider queries never run on the main thread. Two IO threads, cursor
paging of 50 threads and 100 messages, `DiffUtil`, and a batched
`PhoneLookup` cache.

`ContentObserver` catches changes made outside the app.

## Search

Start with a debounced provider `LIKE`, capped at 200 results.

Add an FTS index only if p95 exceeds 250ms on 20k messages.

## Manifest

Components: inbox activity, thread activity, compose activity, codes,
`SmsDeliverReceiver`, `RespondViaMessageService`, `MmsPushReceiver`,
`MmsDownloadReceiver`, `SendResultReceiver`, `ComposeSentReceiver`,
`ControlReceiver`, and a `FileProvider` for the download target.

Rules enforced by `scripts/verify-apk.py`:

- `WAP_PUSH_DELIVER` for `application/vnd.wap.mms-message`.
- `RESPOND_VIA_MESSAGE` for `sms:` and `smsto:`.
- `ACTION_SENDTO` for `sms:` and `smsto:`; `mms:` and `mmsto:` are declared
  only once picture sending ships.
- `INTERNET` never appears in the merged manifest.

`ACTION_SENDTO` handles `sms:` and `smsto:` only. No `mms:` declaration.

Permissions: SMS set plus `RECEIVE_MMS` is legitimate once the app is the
default handler. `READ_CONTACTS` is optional and requested late. `INTERNET`
must never appear.

<details>
<summary><strong>Upgrade and downgrade</strong></summary>

Upgrade: same package and key, versionCode 22 and above. Existing relay
state, contacts and QR profile are preserved.

If the user leaves Improm, messages remain in the system provider because we
never mirror or delete them.

</details>

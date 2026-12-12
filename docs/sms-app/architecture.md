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
- MMS part blobs under `files/mms/`, while `mms` and `part` rows keep the
  metadata. The relay never forwards a picture.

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

### Picture messages

`WAP_PUSH_DELIVER` carries an MMS notification. Android requires this
receiver for the default role, so it is real, not a stub.

1. Parse the push, read the content location and size.
2. Download only when the user's setting allows it (on by default, off on
   roaming and above a size cap).
3. `SmsManager.downloadMultimediaMessage` writes the PDU; the platform's
   `com.android.mms.service` owns the HTTP, so Improm needs no network
   permission.
4. Persist `mms`, `part` and `addr` rows, store part bytes in app files.
5. Notify with the group summary, then let the thread render it.

A failed download keeps a `Tap to download` row with the reason. Nothing is
dropped silently.

## Send path

`SmsManager.createForSubscriptionId` sends multipart SMS.

Write a `SENT / PENDING` row, then update status from the sent and delivered
`PendingIntent`s.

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

Threads come from `content://mms-sms/conversations`, so SMS and picture
messages share one list. Do not derive threads from `content://sms` alone.

Group threads key on the recipient set, not on a single address.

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
`SendResultReceiver`, `ComposeSentReceiver`, `ControlReceiver`.

Rules enforced by `scripts/verify-apk.py`:

- `WAP_PUSH_DELIVER` for `application/vnd.wap.mms-message`.
- `RESPOND_VIA_MESSAGE` for `sms:` and `smsto:`.
- `ACTION_SENDTO` for `sms:` and `smsto:`; `mms:` and `mmsto:` are declared
  only once picture sending ships.
- `INTERNET` never appears in the merged manifest.

`ACTION_SENDTO` handles `sms:` and `smsto:` only. No `mms:` declaration.

Permissions: SMS set is legitimate once the app is the default handler.
`READ_CONTACTS` is optional and requested late. `INTERNET` must never appear.

<details>
<summary><strong>Upgrade and downgrade</strong></summary>

Upgrade: same package and key, versionCode 22 and above. Existing relay
state, contacts and QR profile are preserved.

If the user leaves Improm, messages remain in the system provider because we
never mirror or delete them.

</details>

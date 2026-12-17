# Improm privacy policy

**Effective:** 2026-12-17. **Package:** `com.familyrelay.local`.

Improm is an offline Android SMS and MMS app. It has **no internet
permission**. Nothing is uploaded, and the developer receives no data.

## What stays on the device

- SMS and MMS are stored by Android's Telephony provider on the phone.
- OTP detection, message categories and the Codes view run locally.
- Preferences (relay state, contacts, muted threads, language) stay in
  local app storage.
- Diagnostics are a local event counter ring. They are exported only when
  you tap Share.

## What the optional relay does

With your explicit consent, Improm can forward the full text of a detected
OTP to **one contact you register yourself**. It uses ordinary SMS, so your
carrier may charge for each message.

The relay is off by default. You can pause it at any time from the app or
its notification. No message is sent to the developer, a server, or any
contact you did not choose.

Pictures are not relayed. MMS transfer is performed by Android's own
`com.android.mms.service`; Improm never handles the network connection.

## What we do not do

- No account, analytics, advertising or crash SDK.
- No cloud backup, no model inference off-device, no message mirror.
- No sale or sharing of data with third parties.
- No automatic deletion of OTP messages.

## Permissions

SMS, notification and phone-number permissions support the messenger and
the relay. Camera is used only when you scan a QR code. Contacts are read
only when you pick a relay contact through Android's own contact picker,
which grants temporary access to that one contact. Improm does not request
`INTERNET`.

## Your controls

You can clear the local activity log, remove contacts, turn the relay off,
or uninstall Improm. Uninstalling removes all local preferences.

## Contact

Use the repository's issue tracker for privacy questions. There is no
data to request or delete on a server.

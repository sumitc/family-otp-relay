# Play release

## Policy position

`RECEIVE_SMS` and `SEND_SMS` are restricted. A registered default SMS
handler may use them; a relay may not. That is why 2.0 becomes a full SMS app.

Improm 1.x stays sideload-only. Do not upload it to Play.

## Required before submission

- Complete the SMS/Call Log Permissions Declaration.
- Describe core functionality as a default SMS messenger, not a forwarder.
- Prominent disclosure plus affirmative consent before SMS access.
- Public privacy policy URL.
- Data Safety: no collection, no sharing.
- Target API 35, 64-bit, no `INTERNET` permission.
- Store listing states SMS and picture messages; MMS works through the
  platform service, so the no-network claim stays true.

## Manifest rules

- Handle `ACTION_SENDTO` for `sms:` and `smsto:`.
- Declare `mms:` and `mmsto:` only when picture sending ships.
- Keep the `WAP_PUSH_DELIVER` receiver and `RESPOND_VIA_MESSAGE` service;
  Android requires both for the default role.
- Never add `INTERNET`.

## Listing

Lead with the messenger: inbox, thread, search, notifications.

Say plainly that pictures are supported and stay on the device.

Show relay as a feature card, not the headline.

Screenshots must show the real SMS experience, not only the QR flow.

## Rollout

1. Internal track for the team.
2. Closed testing with 12 testers for 14 days if the account is new.
3. Production staged rollout at 5%, then 20%, then 100%.

Watch Play vitals for ANR and crash clusters in the first 48 hours.

## Risks

- A carrier-specific MMS bug is the highest support risk. Test on a real SIM
  before the closed track; an emulator cannot verify MMSC behaviour.
- Reviewers may treat the messenger as incomplete if picture send is missing.
  Ship MMS before closed testing, not after.
- Restricted permissions can still be revoked on policy change. Keep the
  sideload relay build available.
- OEM background limits can delay relay sends. Surface failures, never drop.

<details>
<summary><strong>Version and signing</strong></summary>

`VERSION` drives `versionName` and `versionCode`. Code 22 is the first 2.0
build.

The same local keystore signs every build. Play App Signing can be enabled
later without changing the package.

</details>

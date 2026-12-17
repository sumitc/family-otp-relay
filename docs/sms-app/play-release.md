# Play release

## Policy position

`RECEIVE_SMS` and `SEND_SMS` are restricted. A registered default SMS
handler may use them; a relay alone may not. That is why 2.0 is a full
messenger with the OTP relay as a feature.

Improm 1.x stays sideload-only. Do not upload it to Play.

## SMS permissions declaration

Answer as a default SMS, Phone or Assistant handler:

- **Core feature:** send and receive SMS and picture messages in a
  full messenger with inbox, threads, search and notifications.
- **Not the headline:** one-way OTP forwarding to a contact the user
  registers. It is opt-in and off by default.
- **No self-verification:** we do not use SMS Retriever or User Consent.
- **No server:** classification, codes and the relay run on device.
- Attach the messenger screenshots listed below as the demo evidence.

Do not describe the app as "an OTP forwarder" in this form.

## Data Safety

- Data collected: **No**.
- Data shared: **No** with the developer or third parties.
- The optional relay sends OTP text to one contact the user chooses, by
  ordinary SMS. Explain this in the listing and privacy policy.
- Encryption in transit: not applicable; no app-to-server traffic.
- Deletion: local data is removed on uninstall.
- `INTERNET` must never appear in the merged manifest.

## Disclosure and consent

Before SMS access, show a full-screen notice that names the SMS and
picture-message features. Follow it with an explicit "Allow" action.

Forwarding needs a second, separate confirmation that states bank and
sign-in codes are included and carrier charges apply. Consent is versioned.

## Privacy policy

Use `docs/sms-app/privacy-policy.md` as the source. Host it at a stable
public URL and paste that URL into Play Console. It states no collection,
no SDKs, and the user-directed relay.

## Listing copy

**Short description (under 80 chars):**

> Offline SMS and MMS messenger with a private, opt-in OTP relay.

**Full description:**

> Improm is an on-device SMS and picture-message app. Inbox, threads,
> search and notifications work like a stock messenger. Codes are indexed
> in one place and copied with a tap; messages are never auto-deleted.
>
> An optional one-way relay can forward your OTP texts to one contact you
> register. It is off by default, needs explicit consent, and can be paused
> any time. Your carrier may charge for forwarded messages.
>
> No internet permission. No cloud, no analytics, no accounts. Messages
> and pictures stay on your phone. Improm uses Android's own MMS service
> for picture transfer, so no data goes to us.

Do not lead with the relay. Lead with the messenger.

## Screenshot assets

Capture these from the release build at 1080x2340, in light mode:

1. Inbox with real conversations and the search pill.
2. A 1:1 thread showing sent and received bubbles.
3. Compose screen for an `sms:` link.
4. Codes hub with relay state and the copy chips.
5. Relay setup with the QR card.

`dist/screenshots/codes-hub.html` and `discovery.html` hold annotated
review captures. Keep the store set free of debug overlays and test data.

## Manifest rules

- Handle `ACTION_SENDTO` for `sms:` and `smsto:`.
- Declare `mms:` and `mmsto:` only when picture sending ships.
- Keep `WAP_PUSH_DELIVER` and `RESPOND_VIA_MESSAGE`; the default role needs
  both.
- Never add `INTERNET`, analytics or crash SDK permissions.

## Rollout

1. Internal track for the team.
2. Closed testing with 12 testers for 14 days if the account is new.
3. Production staged rollout at 5%, then 20%, then 100%.

Watch Play vitals for ANR and crash clusters in the first 48 hours.

## Risks

- A carrier-specific MMS bug is the highest support risk. Test on a real
  SIM before the closed track; an emulator cannot verify MMSC behaviour.
- Reviewers may call the messenger incomplete if picture send is missing.
  Ship MMS before closed testing, not after.
- Restricted permissions can still be revoked on a policy change. Keep the
  sideload relay build available.
- The policy tightens on 2027-01-27. Submit well before that date.

<details>
<summary><strong>Version and signing</strong></summary>

`VERSION` drives `versionName` and `versionCode`. Code 22 was the first 2.0
build; every shipped chunk bumps it. Current build: alpha25 / code 46.

The same local keystore signs every build. Play App Signing can be enabled
later without changing the package.

</details>

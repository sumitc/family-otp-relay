# Family OTP Relay

Repo name **Family OTP Relay**, Android app **Improm**.

**Status:** Version 2.0.0-alpha31 (code 52) is in progress and not published.
Install 1.3.6 (code 21) for the relay-only build.

## Where this is going

Improm 2.0 becomes a real Android SMS app, and the OTP relay becomes a feature
inside it.

- SMS and picture messages: send, receive, threads, search, notifications
  and dual-SIM.
- Picture messages arrive and render today; picture sending is next.
- Group threads list every participant.
- No RCS.
- One inbox with Personal, Transactions and Codes.
- The offline relay keeps working, with one recipient and one switch.

Why a full SMS app: `RECEIVE_SMS` and `SEND_SMS` are restricted on Play.
A registered default SMS handler may use them; a relay alone may not.

## What the relay does today

- Detects new OTP SMS on your phone, using offline English/Hindi rules.
- Forwards the full message to one trusted, registered person.
- Shows every send or skip in the Live tab.

## Privacy

- No internet permission. No cloud models. No uploaded numbers.
- The log stores status and sender, never message text or codes.
- Forwarding is one-way and can be paused at any time.
- QR labels use your friendly device name; edit it anytime.

## Screens

- **Inbox** — search, category chips, 72dp rows, long-press actions.
- **Thread** — standard bubbles, delivery state, inline reply.
- **Codes** — OTP index with one-tap copy; messages stay in place.
- **Relay** — blue accent, one state row, glyph actions.
- Colour tokens: accent `#1A73E8`, text `#1F2933` / `#5F6B7A`.
- Orange is retired. Green means forwarding is on; grey means paused.

## Before you enable

<details>
<summary><strong>Read the consent note</strong></summary>

Forwarding sends full OTP SMS, including sign-in and payment codes.
Anyone receiving them may access your accounts.

Carrier charges apply. Forwarding stays on after restart until paused.

Scanning a QR does not enable forwarding. Confirm the number in person;
a QR is not proof of phone ownership.

</details>

## Details

<details>
<summary><strong>What is in this repo</strong></summary>

This repo came from `FamilyRelay.zip` in `widget-playground-v3`.
The archive had compiled output only. Sources were recovered by decompiling
the release classes and are now tracked:

- `source/` — decompiled Java, plus the relay logic.
- `app/` — Gradle module, AndroidX, new 2.0 code and tests.
- `docs/sms-app/` — UX, architecture, test, Play plan and privacy policy.
- `.opencode/skills/family-otp-relay/SKILL.md` — project brain.

Build caches and the signed APK remain local and untracked.

</details>

<details>
<summary><strong>App facts from the artifacts</strong></summary>

- Package `com.familyrelay.local`, archive was 1.2.1, min SDK 26, target 35.
- Components: `CodesActivity`, `ScanActivity`, `SmsReceiver`,
  `SendResultReceiver`, `ControlReceiver`.
- Detection: offline regex, 4–8 digit codes, money messages excluded.
- Gradle 8.11.1, AGP 8.7.2, Java 17, no Compose.
- Theme: light + blue, weights 400/500 only, no ALL-CAPS labels.

See the project brain skill for the full architecture and flows.

</details>

## Build

- Release: `npm run apk`, version from `VERSION`.
- Docs and UI checks: `npm test`.
- Unit tests: `./gradlew :app:testReleaseUnitTest`.
- Last stable APK: `dist/Improm-1.3.6.apk`.
- Version 2.0.0-alpha31 (code 52) is built locally, not shipped.

# Family OTP Relay

Repo name **Family OTP Relay**, Android app **Improm**.

**Status:** Version 2.0.0-alpha46 (code 67) is published as a prerelease.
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
- Shows every send or skip on each code row in the Codes filter.

## Privacy

- No internet permission. No cloud models. No uploaded numbers.
- The log stores status and sender, never message text or codes.
- Forwarding is one-way and can be paused at any time.
- QR labels use your friendly device name; edit it anytime.

## Screens

- **Inbox** — search, filter bubbles (`All`, `Personal`, `Transactions`,
  `Codes`), 72dp rows, long-press actions. Codes filters in place.
- **Thread** — standard bubbles, delivery state, inline reply.
- **Codes** — cross-thread OTP list with Copy; codes are never deleted.
- **Auto-forwarding** — New users see only one `Set up auto-forwarding` button.
  It opens a two-step page: 1 scan their QR, 2 turn on forwarding. Once a
  recipient exists (existing setup users), Codes shows `Auto-forwarding`,
  `Sending codes to <name>` and the switch only.
- Colour tokens: accent `#1A73E8`, text `#1F2933` / `#5F6B7A`.
- Orange is retired. Green means forwarding is on; grey means paused.

## Before you enable

<details>
<summary><strong>Read the consent note</strong></summary>

Forwarding sends full OTP SMS, including sign-in and payment codes.
Anyone receiving them may access your accounts.

Carrier charges apply. Forwarding stays on after restart until paused.

New setup pairs in step 1 and turns on only after step 2 consent. Confirm the
number in person; a QR is not proof of phone ownership.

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
- Screens: `InboxActivity` (hosts Codes via `CodesPanel`), `ThreadActivity`,
  `ComposeActivity`, `ForwardSetupActivity` (new-user wizard),
  `RelaySettingsActivity`, `ScanActivity`. `CodesActivity` is a redirect shim.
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
- Version 2.0.0-alpha46 (code 67) is published as a prerelease.

# Seamless OTP experience — proposal

**Status: shipped in 2.0.0-alpha26 (code 47); QR/scan setup paths added in
2.0.0-alpha27 (code 48).**

Files: this plan plus `dist/mocks/otp-experience.html` (open in a browser).
Once agreed, fold both into the implementation chunk or drop the mocks.

## Where we are today

Two places own the same OTP/relay story:

- **Codes** (`CodesActivity`) is titled "Codes and forwarding". It holds the
  code index, a large relay card (state, recipient, setup buttons, QR,
  contact-name toggle) and a three-line activity log.
- **Live / People** (`MainActivity`, 938 lines, English only) is the advanced
  shell: another relay status card, another activity log, test-detector,
  QR, registered contacts and enable controls.

Inbox overflow exposes both ("Codes", "Improm relay", "Show my QR").

## What is wrong

1. Two surfaces show relay state and OTP activity; they can drift.
2. A code row cannot say whether that particular OTP was forwarded.
3. Setup is a stack of buttons in the card, not a flow. It pushes the first
   code to about y=1028 of a 2274px screen on first run.
4. Relay entry points are buried in overflow and duplicated ("Show my QR"
   also lives on the card).
5. A relay notification has no path to the code that caused it.
6. The Live/People shell is unlocalized and expensive to maintain.

## Proposal: one OTP workspace

Codes becomes the single home for OTPs and forwarding. One screen, one
source of truth (`RelayStore` plus the Telephony provider).

- **Progressive status strip** instead of the tall card: one line —
  `Forwarding on · to Anita` — with a 48dp `⏸`/`▶` action. First run shows
  one primary action, "Set up forwarding", and the codes stay visible.
- **Setup as a sheet**: one step at a time (your QR → add a contact → turn
  on). All existing consent, permission and QR dialogs stay in
  `RelaySetup`; no second copy of security-sensitive code.
- **Per-code forwarding state** under the sender line: "Forwarded to Anita"
  or "Stayed on this phone". Needs a `code` field on new relay events;
  older events fall back to sender + time match.
- **Recent activity** becomes a short section at the bottom of Codes, not
  a separate Live tab. Contact-name toggle moves into a small "Forwarding
  settings" sheet.
- **Notification → Codes**: tapping an OTP/relay alert opens Codes focused
  on the newest code, with Copy as the primary action.
- **Retire Live/People**: remove the two overflow entries and the `tab`
  extra links, and delete the shell in the same chunk. Multi-contact actions
  moved into the Codes `Forwarding settings` sheet first, so nothing is lost.

Screen states are mocked in `dist/mocks/otp-experience.html`:
first run, setup sheet, forwarding on, paused, notification tap, failure.

## Decisions applied

1. **Retire Live/People now:** the contact actions were moved into Codes
   first, so immediate deletion did not lose multi-contact management.
2. **Per-code forwarding status:** yes, with a backward-compatible `code`
   field on relay events and sender + time fallback for older ones.
3. **Notification deep link:** yes, via `focus_newest` on the Codes intent;
   Copy becomes primary on the newest code.
4. **Setup as sheet:** yes, so codes stay in place and context is not lost.

## Chunk shape after agreement

Proposed name: **M7.a OTP workspace** (one VERSION bump, one commit, one
emulator pass). Files expected: `CodesActivity`, `InboxActivity`,
`RelaySetup`, `RelayStore`, event logging call site, `values`/`values-hi`
strings, `scripts/ux-check.py`, docs and ledger.

- Keep `CodesActivity` under the 400-line stop rule; extract a helper for
  the status strip and the code-status lookup if it grows.
- Reuse `RelaySetup` and `RelayQueue` unchanged where possible.
- Add UX cases for the status strip states, one-step setup, per-code status
  and the notification extra; keep the 48dp/ TalkBack contracts.
- Verify: `./gradlew :app:testReleaseUnitTest`, `npm test`, `npm run apk`,
  plus an emulator pass in English and Hindi covering all six mocked
  states at font scale 1.0 and 1.3.

## Risks

- Hiding the shell too early strands users with several relay contacts;
  mitigation is the hidden advanced entry.
- Old relay events have no code field; mapping stays approximate until new
  events accumulate, so label it as recent activity, not a guarantee.
- Adding a second line per code row increases density; keep the 48dp Copy
  target and 200-code cap, and re-check clipping at 1.3× font scale.

## Out of scope

M3 MMS compose, dual-SIM send, carrier MMS passes, Play submission,
Marathi, and any change to the no-INTERNET or no-auto-delete rules.

## Alpha27 follow-up: QR setup paths restored

M7.a collapsed setup into one primary action; user testing showed both sides
of the exchange must be visible in Codes. The first-run strip now offers:

- **Scan contact QR** — camera scanner (`ScanActivity`) for the other phone's
  QR, so this phone can forward codes to them.
- **Show my QR** — generates/displays this phone's QR for the person who
  wants to receive codes, creating the local profile if needed (with a
  manual-details fallback when no SIM number/permission is available).
- **More ways to add a contact** — picker/paste/scan sheet.

`RelayQr` holds QR rendering and profile editing; `RelaySetup` owns the scan,
permission and profile flow. UX suite grew to 23 cases for these contracts.

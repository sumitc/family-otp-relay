# UX flows

Rule: the messenger surface follows Android's own patterns. Relay glyphs stay
inside the branded relay and Codes panels.

## Design tokens

Light: background `#FFFFFF`, surface variant `#F7FAFD`, divider `#E3E8EF`.
Accent `#1A73E8`, accent container `#E8F0FE`. Text `#1F2933` / `#5F6B7A`.
Success `#1E8E3E`. Promo badge is muted `#5F6B7A`, never loud.

Dark: background `#0F141B`, surface `#141A22`, divider `#2A3542`.
Accent `#8AB4F8`, text `#E6EAF0` / `#A3AEBD`.

Type: 12 / 14 / 16 / 20 / 24. Weights 400 and 500 only. No bold, no
ALL-CAPS labels.

Layout: 8dp grid, 16dp gutters, 56dp app bar, 48dp search pill, 72dp row,
40dp initials avatar, 78% max bubble width.

## 1. First run

Three short screens, each skippable.

- Explain that Improm becomes the SMS app and that messages stay on device.
- Request the SMS role with `RoleManager.ROLE_SMS`.
- Offer relay setup later; keep any existing 1.x pairing.

No contacts prompt. No notification barrage.

## 2. Inbox

Search pill, then filter bubbles: `All · Personal · Transactions · Codes`.

Tapping `Codes` filters in place: the same app bar, search pill (hint
`Search codes`) and bubbles stay put while `CodesPanel` replaces the list.
No new page or Activity opens. Tapping another bubble returns to messages.

Rows show avatar, name or number, snippet, time, unread count.

A picture message shows a small attachment glyph; with no caption the
snippet reads `Picture message`.

Long-press starts selection: Archive, Delete, Mark read.

No swipe actions in P0. No bottom navigation.

## 3. Thread

Standard bubbles, timestamps, delivery ticks, SIM badge on dual-SIM.

Composer counts parts and blocks empty sends.

An OTP bubble shows `482915 · Copy`.

Picture bubbles show the image at its aspect ratio, capped at 78% width.
While downloading they read `Downloading picture`, with the size and a
retry row on failure. Tap opens the system viewer.

A group thread lists recipients in the app bar and labels each incoming
bubble with the sender.

## 4. Codes

Codes is the `Codes` filter bubble on the home inbox, backed by `CodesPanel`.
Header depends on whether a recipient is already selected:

**Recipient chosen (all existing setup users, and new users after their first
QR is authorized):**
- Title `Auto-forwarding`, with `More settings` blue text link on the right.
- `Sending codes to <name>` (or number when names are hidden).
- State label (`Forwarding on` in green, or `Forwarding paused`) beside a
  standard Android `Switch`. No numbered steps, direction hint or Scan button.
- `Show my QR to receive codes` plain blue text link below.

**No recipient yet (first run, or selected contact removed):**
- Only one `Tokens.primaryButton`: `Set up auto-forwarding`. No title, bullets,
  direction hint, numbered steps, Switch or extra links in the inbox header.
- Tapping it opens full-screen `ForwardSetupActivity` (one step at a time):
  - **Step 1 of 2** (`recipient == null`): step counter, heading `Scan their
    QR`, one short line (`To send codes to them, scan the QR shown on their
    phone.`), one primary `Scan their QR` button, and one plain blue text link
    `Show my QR to receive codes`. Back arrow (`‹`, 48dp, `Back` description)
    in the top bar closes the wizard.
  - Pairing (scan/paste -> `Authorize and continue`) adds/selects the contact
    with `autoEnableOnAuthorize(false)` so forwarding stays OFF after pairing.
  - **Step 2 of 2** (`recipient != null`): step counter, heading `Turn on
    forwarding`, `Sending codes to <name>`, short OTP/carrier note, state label
    (`Forwarding on` / `Forwarding off`) + standard `Switch`, and one primary
    button (`Turn on forwarding` while off -> consent + permission prompts;
    `Done` once on -> closes wizard back to inbox Codes).
  - Step is derived from persisted state (`store.recipient()` / `enabled()`),
    so rotation, camera return and permission results land on the right step.

Existing users upgrading from 1.3.x or alpha builds keep their profile, QR,
contacts, selected recipient, on/off state, consent and SMS messages:
all live in `family_relay` preferences or the system Telephony provider and
no key was renamed. `ControlReceiver` refreshes the status notification on
`MY_PACKAGE_REPLACED`. Existing users never lose their pairing and are never
shown first-run steps again unless they remove their recipient.

Component guardrails:

- Only `Tokens.primaryButton` for the current-step primary action and
  `Tokens.textLink` (no background) for secondary links.
- Standard `Switch` for on/off; turning on runs consent + permissions via
  `RelaySetup.requestEnable()`, turning off pauses at once.
- No state pills, white button boxes, recipient chips, `Adding contacts`
  buttons or single-line ellipsized hints. Labels wrap in short crisp strings
  with 48dp touch targets and content descriptions.

Below the header is one cross-thread OTP list grouped Today / Yesterday /
Earlier. Each row shows sender, code, per-code relay state (for example
`Forwarded to <name>`, `Received from <name>`, `Stayed on this phone`) and
Copy. Copy copies the code; tapping the row shows the exact relay message
for forwarded codes or opens the SMS thread otherwise. Notification deep
links open this filter with the newest code highlighted.

Messages are never removed here by default.

## 5. Compose

FAB opens a contact picker via `ACTION_PICK`, then a number field.

A paperclip opens the Photo Picker. One attachment is allowed in P0, and
the message becomes an MMS; no media permission is requested.

Dual-SIM shows a SIM chip. Sending a 0-part message is blocked.

The first attachment send explains once that picture messages use mobile
data.

## 6. Notifications

One grouped notification per conversation: inline reply and Mark read.

Codes use their own channel. Promotions are silent and unbadged.

Any message that matches the OTP detector is always notified, even from a
promotional sender.

## 7. Relay setup

Step 1 `Scan their QR` opens the camera scanner directly. Only when the local
profile number is missing does it ask for `READ_PHONE_NUMBERS` (or manual
entry once), then continues straight into the scanner. Cancel clears the
pending scan so it never hijacks a later Show my QR.

In the new-user wizard, scanning a code to forward to opens `Authorize and
continue`; confirming pairs and selects them and advances to step 2, where
`Turn on forwarding` runs `requestEnable()` consent + permissions. From `More
settings` (`+ Add a contact`), scanning opens `Authorize and forward` and
enables immediately on consent as before (D17). Scanning or pasting a QR is
the only way to register a contact.

`More settings` opens `RelaySettingsActivity`: a plain name + phone list
where tapping a person switches the recipient (`setup.selectContact`) and
long-press confirms removal. `Show my QR` creates/uses the local profile and
shows the QR with edit details inside the QR dialog.

## 8. Default role lost

If another app becomes the default SMS app:

- The gate offers `Set as SMS app` and a blue `Codes and forwarding` link.
- `Codes and forwarding` opens the home inbox with the Codes bubble selected
  in relay-only mode; tapping another bubble returns to the role gate.

## 9. Failure states

Send failed: tap to retry. No SIM: explain and disable send.

Storage full or provider locked: keep the message in memory and warn.

<details>
<summary><strong>Why no OTP deletion</strong></summary>

P0 has no backup. Deleting a code is irreversible. Codes are indexed, not
removed; an opt-in cleanup exists and stays off by default.

Manual delete defers the provider delete for five seconds so Undo works
without copying message bodies.

</details>

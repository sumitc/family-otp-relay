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

Search pill, then chips: `All · Personal · Transactions · Codes`.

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

A cross-thread index of OTP messages: sender, code, age, Copy.

The header shows `Forwarding on · change` in one row, the single relay
settings entry point.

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

Scan or paste a QR, confirm the person, then `Authorize and forward`.

Setup selects the recipient, requests missing permissions in the flow and
turns forwarding on. Contacts permission is requested only here.

## 8. Default role lost

If another app becomes the default SMS app:

- Relay pauses.
- Codes shows `Forwarding paused — Improm is not your SMS app`.
- One tap requests the role again.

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

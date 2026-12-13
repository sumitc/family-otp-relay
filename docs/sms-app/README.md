# Improm 2.0 — default SMS app plan

Improm 2.0 becomes a real Android default SMS app (SMS and picture messages),
with the one-way OTP relay as the difference.

This folder is the durable plan. Read it before changing the messenger.

## Why

The relay alone cannot ship on Play: `RECEIVE_SMS` and `SEND_SMS` are
restricted. A registered default SMS handler can hold them legitimately.

Picture messages are in scope. The platform's own MMS service does the
network transfer, so Improm still declares no `INTERNET` permission and
still has no server.

## Scope (P0)

- Default handler: send and receive SMS and MMS, threads, group threads,
  dual-SIM.
- Reliability: no lost, delayed or duplicate messages.
- List, search, archive, delete, inline reply.
- Picture messages: download, render, one attachment on send.
- Notification grouping, per-thread mute, promo silence.
- Personal / Transactional / Promotional classification.
- Codes view for OTPs, one-tap copy, no deletion by default.
- Dark mode, font scaling, Indic UI.
- Improm relay with one recipient and one control point.

## Not in P0

- RCS, chat features, typing indicators.
- Block/report spam.
- Backup and restore.
- Cloud AI, translation, expenses, train status.
- Relaying picture content: the relay stays text and OTP only.

## Read next

- [UX flows](ux-flows.md) — screens, states, design tokens.
- [Architecture](architecture.md) — build, data, receive path.
- [Test plan](test-plan.md) — budgets, drills, gates.
- [Chunk ledger](chunks.md) — session-sized chunks and their context.
- [Play release](play-release.md) — policy and rollout.

<details>
<summary><strong>Research snapshot</strong></summary>

Microsoft SMS Organizer was Android-only, India-first, and required the
default SMS role. Its listing documented auto-categorised inbox, reminders,
expense passbook, offline train status, Drive backup, translation and a dark
theme.

Its 3.2-star rating was driven by delayed SMS/OTP delivery, not missing
features. Improm therefore treats reliability and user control as P0.

</details>

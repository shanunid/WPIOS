# WPIOS 39-Feature Feasibility Matrix (`docs/feature-feasibility.md`)

- **Target:** `com.whatsapp` `2.27.1.71` (`versionCode 270107149`, `targetSdk 37`) on rooted Android `11–17` (`minSdk 30`, `libxposed` API `102`)
- **Classification Legend:**
  - `Client-Deterministic` — achievable deterministically on-device within controller or verified hook/Android API contract.
  - `Hybrid` — client hook/UI works locally, but server flags (`ABProps`), native layers (`libs.so`/`Cronet`), OS limits, or receiver-side behavior partially bound results.
  - `Heuristic` — best-effort passive inference only; cannot guarantee 100% accuracy.
  - `Server-Limited` — hard WhatsApp server policy/cap governs outcome; WPIOS must never claim bypass or guaranteed immunity.
- **Counts (39/39 total):** `Client-Deterministic`: **9** | `Hybrid`: **25** | `Heuristic`: **1** | `Server-Limited`: **4**.

| # | Feature | Owner Module (DAG) | Priority | Classification | Failure Policy | Realism / Technical Caveat (`2.27.1.71`) |
|---|---|---|---|---|---|---|
| 1 | iOS-style UI (layout, icons, menus, chatroom) | `ios-ui-engine` (5) | P1 | `Hybrid` | Cosmetic disable + `MISSING` | Embedded Compose `1.10.6` + `ABProps` shift view trees; original/licensed assets only |
| 2 | Status blur + toggle off | `ios-ui-engine` (5) | P1 | `Client-Deterministic` | Cosmetic disable + `MISSING` | No server cap; `StatusPlaybackActivity` surface hook is `UNVERIFIED_OBFUSCATED`; `RenderEffect` API `31+`, translucent fallback API `30`, handle `HARDWARE` bitmap & `FLAG_SECURE` |
| 3 | Conversation Preview (long-press peek) | `ios-ui-engine` (5) | P1 | `Hybrid` | Cosmetic disable + `MISSING` | Must NOT trigger read receipts, presence, or App Lock / Hide Chat bypass |
| 4 | Edited Message Styling | `ios-ui-engine` (5) | P1 | `Hybrid` | Cosmetic disable + `MISSING` | Depends on `edited` row view/Compose anchor; WCAG contrast Dark & Light |
| 5 | Hide online | `privacy-presence-hooks` (4) | P1 | `Hybrid` | Fail-alert `DEGRADED/FAILED` | Never silently claim Active if native XMPP/Noise stanza path bypasses JVM hook |
| 6 | Freeze Last Seen + per-contact | `privacy-presence-hooks` (4) | P1 | `Hybrid` | Fail-alert `DEGRADED/FAILED` | Verify WA server reciprocal Last Seen visibility on live test |
| 7 | Hide Blue Tick (1:1 / group / broadcast) | `privacy-presence-hooks` (4) | P1 | `Hybrid` | Fail-alert `DEGRADED/FAILED` | `sendReadReceipt` string present; verify native boundary & per-scope rules |
| 8 | Hide Second Tick (1:1 / group / broadcast) | `privacy-presence-hooks` (4) | P1 | `Hybrid` | Fail-alert `DEGRADED/FAILED` | Suppressing delivery ACK may cause server retries/delays — verify safely |
| 9 | Show Blue Tick After Reply | `privacy-presence-hooks` (4) | P1 | `Hybrid` | Fail-alert `DEGRADED/FAILED` | Persistent bounded `RepliedJidTracker` handles restarts |
| 10 | Hide Typing & Recording indicator | `privacy-presence-hooks` (4) | P1 | `Hybrid` | Fail-alert `DEGRADED/FAILED` | Outgoing `composing`/`recording` hook (`UNVERIFIED_OBFUSCATED`) |
| 11 | Anti-delete / Anti-revoke messages | `privacy-presence-hooks` (4) | P1 | `Hybrid` | Fail-alert `DEGRADED/FAILED` | Distinguish edit vs revoke; view-once policy; TTL + quota; isolate hidden chats |
| 12 | Hide View Status | `privacy-presence-hooks` (4) | P1 | `Hybrid` | Fail-alert `DEGRADED/FAILED` | Suppress status read receipt without corrupting playback |
| 13 | Anti-Delete Status | `privacy-presence-hooks` (4) | P1 | `Hybrid` | Fail-alert `DEGRADED/FAILED` | Local TTL + manual purge + Hide Chat isolation |
| 14 | Status Saver | `privacy-presence-hooks` (4) | P1 | `Hybrid` | Alert + skip export | Export via SAF/`MediaStore` respecting Scoped Storage & `READ_MEDIA_VISUAL_USER_SELECTED` |
| 15 | Disable Forward Tag | `privacy-presence-hooks` (4) | P1 | `Hybrid` | Fail-alert `DEGRADED/FAILED` | Server may independently stamp forward metadata on recipient side |
| 16 | Who Can Call Me? | `privacy-presence-hooks` (4) | P1 | `Hybrid` | Fail-alert `DEGRADED/FAILED` | VoIP signaling likely enters native `libs.so`; clarify drop vs reject + missed-call log |
| 17 | App-scoped Aeroplane Mode | `privacy-presence-hooks` (4) | P1 | `Hybrid` | Fail-alert `DEGRADED/FAILED` | Process-local hook only (no `libsu` `iptables`); Cronet `18.0.1`/native sockets can bypass JVM hooks |
| 18 | Hide Chat (PIN/pattern/biometric, silent) | `local-vault-security` (8) | P2 | `Hybrid` | Fail-closed alert | Native `LockedConversationsActivity` exists; disclose Wear OS/Web/badge/search/share side-channels; Keystore stays in controller UID |
| 19 | App Lock (biometric/pattern/PIN, recovery Q, wallpaper) | `local-vault-security` (8) | P2 | `Client-Deterministic` | Fail-closed lock | Controller-UID Keystore/slow-KDF/lockout/wallpaper/`FLAG_SECURE` are deterministic; WA-side launch, recents, split-screen, and direct-reply gating depend on hook + cross-UID IPC (native `AppAuthSettingsActivity` also exists) |
| 20 | Hide Media from Gallery | `privacy-presence-hooks` (4) | P1 | `Hybrid` | Alert + rollback | `.nomedia` / Scoped Storage caveats (`requestLegacyExternalStorage=true` in WA); clean unhide rollback |
| 21 | Send message to unsaved number | `messaging-media-automation` (6) | P2 | `Client-Deterministic` | Validation error | E.164 normalization + official intent + Work Profile fallback |
| 22 | Message to self | `messaging-media-automation` (6) | P2 | `Client-Deterministic` | Validation error | Official self-chat shortcut/intent |
| 23 | Delete after send | `messaging-media-automation` (6) | P2 | `Hybrid` | Explicit error state | Clarify Delete-for-me vs Delete-for-everyone + server window & ACK race |
| 24 | Message Scheduler | `messaging-media-automation` (6) | P2 | `Hybrid` | Pause + alert on missed window | Native `ScheduledMessagesActivity` exists (`classes{,3,4,11}.dex`, check ABProps); `WorkManager`/exact-alarm Doze/force-stop/DST/double-send guard |
| 25 | Auto Reply (contacts/groups/unknown) | `messaging-media-automation` (6) | P2 | `Hybrid` | Safe stop on loop/storm | ReDoS-safe matcher, persistent cooldown, per-contact + global caps, hidden/muted/self/bot exclusions |
| 26 | Who Blocked Me? | `experimental-account-features` (9) | P3 | `Heuristic` | Honest low-confidence label | Passive heuristic only; zero silent active probing; never claim 100% certainty |
| 27 | Dual WhatsApp Account | `experimental-account-features` (9) | P3 | `Hybrid` | Guidance only | Android Work Profile / OS clone guidance + `userId` scoping disclosure (note WA `:account_switching` exists natively); zero APK cloning |
| 28 | Anti-ban protection posture | `experimental-account-features` (9) + `hook-runtime-core` (3) | P0/P3 | `Server-Limited` | Fail-closed kill-switch | Stock cert check + `play/core/integrity` awareness + safe rate limits + ToS warning; **never promise ban immunity** |
| 29 | Theme customization (local + import; server OFF) | `theme-catalog-system` (7) | P2 | `Client-Deterministic` | Reject invalid pack; retain active | Offline bundled + local JSON/ZIP magic-byte allowlist; **remote catalog server DISABLED / deferred** |
| 30 | Dark / Light / System themes | `ios-ui-engine` (5) + `controller-compose-ui` (10) | P1 | `Client-Deterministic` | Fallback to default palette | Dark default + Light + System |
| 31 | Fonts, colors, bubbles, header, app icons | `ios-ui-engine` (5) | P1 | `Hybrid` | Fallback + `>=1` alias invariant | Verify `hi`/`ar` glyph coverage (no tofu); always keep `>=1` launcher `activity-alias` enabled |
| 32 | Home & chatroom layout tuning | `ios-ui-engine` (5) | P1 | `Hybrid` | Cosmetic disable + `MISSING` | Bounded retry avoids `nav not found (0/4)`; exact `WindowInsets` edge-to-edge |
| 33 | Custom per-contact notifications | `local-vault-security` (8) | P2 | `Hybrid` | Fallback to default channel | Immutable channel versioning + OS channel-count cap + Android `17` custom-view memory cap |
| 34 | Sticker Manager | `messaging-media-automation` (6) | P2 | `Client-Deterministic` | Reject invalid WebP/pack | WA exported `AddThirdPartyStickerPackActivity` (+ alias) & `3` providers (`WhitelistPackQueryContentProvider`, `StickerPackSubmissionProvider`, `StickerCommandProvider`, zero manifest perms) verified; re-verify exact WebP size caps in `6.6` |
| 35 | Profile avatar (emoji, sticker, Search Web) | `messaging-media-automation` (6) | P2 | `Client-Deterministic` | Block non-HTTPS intent | `https://`-only URL-encoded external browser intent with privacy notice; zero `intent://` |
| 36 | Advanced media send (HD, 50 MB video, 90 images) | `messaging-media-automation` (6) | P2 | `Server-Limited` | Honest cap disclosure | Official WA baseline (`faq.whatsapp.com`, `2026-12-25`): `100` img/video, `100 MB` (720p) / `64 MB` (480p) video, `2 GB` doc; presets must reflect reality |
| 37 | Status enhancement (250 chars, 7 min) | `messaging-media-automation` (6) | P2 | `Server-Limited` | Honest cap + optional split | Official WA baseline: `90s` video status; `7 min` requires optional local auto-splitter (temp/codec/OOM cleanup) |
| 38 | Unlimited chats / forward | `experimental-account-features` (9) | P3 | `Server-Limited` | Default OFF + warning | Official WA server cap (`5` chats / `1` group frequently forwarded) + spam-ban risk |
| 39 | Multilingual (`id`, `en`, `es`, `hi`, `ar`) | `ios-ui-engine` (5) + `controller-compose-ui` (10) | P1 | `Client-Deterministic` | Lint error on missing key | RTL, bidi isolation, Arabic 6-form plurals, `MissingTranslation=0` (note WA uses legacy `in`, map `id` in `locales_config.xml` to `res/values-in`) |

## 4. Count Reconciliation Check

- `Client-Deterministic`: `#2, #19, #21, #22, #29, #30, #34, #35, #39` = **9**
- `Hybrid`: `#1, #3, #4, #5, #6, #7, #8, #9, #10, #11, #12, #13, #14, #15, #16, #17, #18, #20, #23, #24, #25, #27, #31, #32, #33` = **25**
- `Heuristic`: `#26` = **1**
- `Server-Limited`: `#28, #36, #37, #38` = **4**
- **Total:** `9 + 25 + 1 + 4 = 39`.

# Changelog

All notable changes to WPIOS (`com.mbios.line`) are documented here.

## [Unreleased]

### Fixed — WA 2.27.1.71 delivery/revoke/call offsets, pilot retry, and authenticated in-app sync (2.0.4)
- **Fixed `privacy.call_guard` killing outgoing calls**: In WhatsApp `2.27.1.71` DEX, `VoipActivityV2` does not carry an `is_outgoing` intent extra. Hook now calls `VoipActivityV2.A09(activity)` to read `CallInfo.isCaller` and fails open when `CallInfo` is unavailable.
- **Activated true second-tick delivery receipt hook (`privacy.second_tick_delivery`)**: `X.13a.A05` only emits `"read"` / `"read-self"`. Actual delivery receipts (2nd grey tick) are sent via `X.12s.A0e(X.1KM, X.F69, X.EDK, int)` (`ReadReceipts/sendDeliveryReceiptIfNotRetry`) and `X.12s.A0f(X.1KM, X.EDK)` (status/broadcast). Added `ReceiptPolicy.shouldSuppressDeliveryReceipt`.
- **Activated anti-delete messages & status hook (`privacy.anti_revoke`, `privacy.anti_delete_status`)**: Verified `X.1CK.A02(X.1CK, X.18K, int, boolean, boolean): X.LEw` (`X.1xg`, key `X.1wW`). Incoming revokes (`fromMe == false`) return native no-op `X.LEw(X.LtE.A00, false)`; own revokes (`fromMe == true`) and non-revoke messages pass through untouched.
- **Fixed status view receipt class leak**: `ReceiptPolicy.shouldSuppressReadReceipt` now treats `receiptClass == "status"` alongside `status@broadcast` (matching `Job.A0Z` line 1100).
- **Fixed `privacy.hide_online_xmpp` side effect**: Preserves `ScreenLockReceiver` / `X.0Lx.A0W` bookkeeping by passing `setIfUnavailable = false` into `X.13u.A00`, and returns early only when `X.10T.A00 == 2` so pending unavailable transitions are not cancelled.
- **Hardened `IosHomePilot` & `InterfaceHooks`**: Added 4-step backoff retry when `WDSBottomBar` is not yet measured/attached (cancelling cleanly on destroy/cleanup and keeping `state.pending` intact during retries), read `X.1Ok.A0J` (`[X.1Ql;]`) directly in `extractDirectTabChildren`, attached `OnApplyWindowInsetsListener` for Android 17 inset updates, and bumped `findToolbarView` BFS limit from 400 to 2000.
- **Hardened `WpiosInAppSettings` & controller sync**: Added explicit `ComponentName` fallback for Android 11–17 package visibility when opening WPIOS from WhatsApp, authenticated `EXTRA_INAPP_CONFIG_JSON` with a per-install `RemotePreferences` token verified in constant time (`MessageDigest.isEqual`), displayed real `ctx.revision()`, added Hide 2nd Tick (Broadcasts) + Anti-Delete Messages + Anti-Delete Status toggles, refreshed the dialog immediately when toggling Dark Mode, preserved original boolean return values on options-menu hooks, and attached `OnApplyWindowInsetsListener` on the Settings banner pill.
- Version bumped to `2.0.4` (versionCode 6).

### Fixed — Verified WA 2.27.1.71 hook offsets, Dark UI default, and In-WhatsApp Settings Menu (2.0.3)
- **Root cause fix for non-working receipt hooks (`hideBlueTick*`, `hideSecondTick*`, `hideViewStatus`, `played_receipts`)**: In WhatsApp `2.27.1.71` DEX, `Cqd(Context)` is `ContextAware.setContext` dependency injection — NOT `Job.onRun()`. R8 merged `onRun()` (`A0Z(): void`) for `SendReadReceiptJob`, `SendPlayedReceiptJobV2`, `SendNewsletterStatusViewReceiptJob`, and `SendViewReceiptJob` into `Lorg/whispersystems/jobqueue/Job.A0Z()`. `PrivacyHooks` now hooks `Job.A0Z()` and dispatches by job class name, while `privacy.reply_tracker` hooks `SendE2EMessageJob.A0Z()`.
- **Fixed `WPIOS UI: nav not found (0/4)`**: `IosHomePilot` previously stopped DFS after 800 nodes before reaching WhatsApp's bottom navigation bar. Replaced with an iterative BFS (up to 8000 nodes) that locates `WDSBottomBar` / `HomeLegacyBottomNavigationView` (`X.1N4` / `X.1N2`) directly by class name, extracts clickable `X.1Ql` tab items in any locale (4-tab or 5-tab variants), checks `getSelectedItemId()` + `getItemData().getItemId()` when verifying tab switches, and retains exact 53dp bar height + fail-open restoration.
- **Activated verified WhatsApp 2.27.1.71 presence & chatstate hooks**: `privacy.hide_online_xmpp` now hooks `X.13u.A00(X.13u, boolean)` (`presencestatemanager/setAvailable/new-state:`) for `hideOnline` / `lastSeenFreezeEnabled`, and `privacy.typing` hooks `X.Cj9.A01(X.0CU, UserJid, X.Cj9, int)` (`HandleMeComposing/sendComposing; toJid=`) to suppress typing, audio recording, and sticker indicators. `privacy.anti_revoke` and `privacy.forward_tag` remain honestly marked `UNSUPPORTED` until their return contracts are verified.
- **Fixed edited badge matching & status blur pill sharpness**: Added `EditedBadgeMatcher` to match word-boundary tokens inside short metadata strings (e.g. `"Diedit 20.24"`, `"• Edited"`) without false positives like `"credited"`. Status blur now applies `RenderEffect` to `android.R.id.content` so the `Blur ON/OFF` pill remains sharp. Added Toolbar background chrome tinting for `headerCustomizationEnabled` / `iosThemeEnabled`.
- **Default WPIOS app UI to Dark Mode**: Updated `AppPrefsStore.darkMode`, `InterfaceConfig.darkThemeEnabled`, `FeatureCatalog` `interface.dark_light_switch`, and `values/themes.xml` (`Theme.AppCompat.NoActionBar`, `#000000` window/bars, `windowLightStatusBar=false`), and synced system bar icon contrast in `MainActivity`.
- **Added In-WhatsApp WPIOS Settings menu (`WpiosInAppSettings`)**: Injects `"Pengaturan WPIOS"` / `"WPIOS Settings"` into `HomeActivity`'s three-dots overflow menu, `SettingsTabActivity`'s overflow menu, and a compact quick-access banner pill on `SettingsTabActivity`. Provides a live dark-mode native control panel with instant in-process apply + revision-merged private override persistence + one-tap `"Open & Sync WPIOS"` (`EXTRA_INAPP_CONFIG_JSON`, strictly validated on receipt in `MainActivity`). Removed the legacy floating `WPIOS` pill from `HomeActivity`.
- Version bumped to `2.0.3` (versionCode 5).

### Fixed — iOS tab bar rendered full-screen at the top (2.0.2)
- Device screenshot 2026-12-24: pilot tab bar sat over the status bar, the whole WhatsApp screen was dimmed, and the stock bottom nav was hidden. Root cause: the bar's `MATCH_PARENT` background layer lived inside `WRAP_CONTENT`-height ancestors, so the bar expanded full-screen. Bar, frame, and column now carry an exact 53dp height; the background matches only that frame. A post-layout log (`ios pilot bar bounds top=… height=…`) self-checks the strip on device.
- Removed the pointless RenderEffect blur on the solid background layer; solid translucent iOS material only (`#E61C1C1E` dark / `#E6F2F2F7` light), hairline top, 25dp icons, 10sp labels, full-height tab touch targets.
- Tab labels reuse the stock tab's visible text (locale always matches WhatsApp), falling back to Indonesian: Chat / Pembaruan / Komunitas / Panggilan.
- Version bumped to `2.0.2` (versionCode 4).

### Fixed — Apply now restarts WhatsApp; pilot failures are visible (2.0.1)
- Version bumped to `2.0.1` (versionCode 3) so the installed build is verifiable in About.
- Auto force-stop on apply (`module.auto_force_stop`, default on): after a successful apply with actual pending changes and root opted in, WhatsApp is force-stopped automatically so the running process cannot keep serving old module code/config (device report: pilot installed, Home unchanged, no restart). Empty applies never restart WhatsApp; without root opt-in behaviour is unchanged.
- iOS pilot diagnostics: when the stock bottom nav/targets cannot be located, a non-clickable red pill ("WPIOS UI: nav not found (n/4)") is shown above the nav and the reason is logged with label counts, instead of failing silently. Pilot state transitions (active/parked/failed+reason) are logged; the pill is removed on success, disable, destroy, and hot reload.

### Added — iOS Home Pilot (partial)
- `IosHomePilot`: when master switch + `interface.ios_theme` are enabled, injects a clean-room iOS-style bottom tab bar (Chats / Updates / Communities / Calls, code-drawn icons, translucent material, iOS blue selected state, dark-mode aware) into WhatsApp `HomeActivity`. The stock bottom navigation is located structurally (geometry + contentDescription/text, no resource IDs), hidden `INVISIBLE` only while the pilot bar is shown, and tab taps are forwarded to the stock items via `performClick`.
- One-shot-per-process view-hierarchy dump log (`viewdump`) for `HomeActivity` and `Conversation` to ground the next UI phase in real structure instead of guessed IDs.
- Fail-open lifecycle: injected views are removed and stock visibility restored on feature disable (next resume), activity destroy, and API 102 hot reload (`onHotReloading`); duplicate injection on repeated resume is guarded.
- Fixed unpressable Home bottom navigation: all overlays (quick-entry pill, status-blur toggle, pilot tab bar) now inject into `window.decorView` (a real `FrameLayout`) instead of `android.R.id.content`, whose non-FrameLayout root converted LayoutParams, lost gravity, and dropped overlays into WhatsApp's layout flow over the bottom nav. The quick-entry pill is removed while the iOS pilot is active and otherwise moved to 148dp bottom margin (clear of nav + FAB). The stock nav is hidden only when all four tab targets are clickable, the first forwarded tap is verified at runtime, and any doubt restores the stock nav with our bar parked above it.
- Not yet: large-title header, chat bubbles, conversation layout — pending dump data from a real device.

## [2.0.0] - 2026-12-24

### Changed — Full `libxposed` API 101/102 & UI Overhaul
- **Migrated from legacy Xposed API 82 to modern `libxposed` API 101/102**:
  - Replaced `de.robv.android.xposed:api:82` with `io.github.libxposed:api:102.0.0` (`compileOnly` / `testImplementation`) and `io.github.libxposed:service:102.0.0` (`implementation`).
  - Replaced `assets/xposed_init` and legacy `xposed*` manifest meta-data with `META-INF/xposed/module.prop` (`minApiVersion=101`, `targetApiVersion=102`, `staticScope=false`, `exceptionMode=protective`, `autoHotReload=true`), `java_init.list`, and `scope.list`.
  - Added `android:description="@string/xposed_description"` and `<package android:name="org.matrix.vector.manager" />` to `<queries>`.
  - Rewrote `WpiosXposedEntry` on `io.github.libxposed.api.XposedModule` with zero-restart `RemotePreferences` change listener, content-free reload ping handling, and API 102 `onHotReloading` / `onHotReloaded` lifecycle support.
- **Fixed runtime device errors (`CHANNEL_ACK_TIMEOUT`, `companion module not installed`, `ROOT_LSPOSED_CHECK_FAILED`)**:
  - Added `LibxposedServiceBridge` (`XposedServiceHelper`) for trusted `RemotePreferences` config sync, live scope check/request (`requestScope`), running target queries (`getRunningTargets`), and API 102 `hotReloadModule`.
  - Fixed `SignatureVerifier` to report `UNIFIED_MODULE` in single-APK mode instead of logging missing legacy companion errors.
  - Fixed `TargetVersionChecker.installedModuleVersion()` to return this APK's versionName instead of `"unknown"`.
  - Fixed `RootBridge.isModuleEnabled()` to prefer live `LibxposedServiceBridge` truth and safely detect both Vector (`/data/adb/modules/vector`) and LSPosed using the real unified package name.
  - Removed ungrantable signature-level permission check from content-free reload broadcasts and enforced active-waiter correlation ID matching in `ModuleStateReceiver`.
  - Added `ApplyState.AppliedRemoteSaved` so saving config while WhatsApp is stopped or cached succeeds cleanly instead of showing a fake 5-second timeout error.
- **Verified Stock WhatsApp 2.27.1.71 Hook Engine**:
  - Added pure-Kotlin `ReceiptPolicy`, `RepliedJidTracker`, and `HookHealthParser`.
  - Upgraded `PrivacyHooks` to hook verified `SendReadReceiptJob`, `SendPlayedReceiptJobV2`, `SendNewsletterStatusViewReceiptJob`, `SendViewReceiptJob`, `SendE2EMessageJob` (`Cqd(Context)` with dynamic fallback), `VoipActivityV2`, and `ConnectivityManager` per-app Aeroplane Mode.
  - Upgraded `InterfaceHooks` with `StatusPlaybackActivity` GPU `RenderEffect` blur + in-app Blur ON/OFF pill, `ChatPeekFragment` rounded iOS preview card, thread-safe typography engine, multilingual edited badge styling, and Home quick-entry pill.
  - Added root-backed `.nomedia` gallery hide and `.Statuses` saver utilities in `RootBridge`.
- **Studio-Grade iOS 18 UI Overhaul**:
  - Added 4 live accent/surface themes (`ios_default`, `ios_oled_black`, `ios_minimal_gray`, `ios_emerald`) that dynamically re-skin the entire WPIOS app.
  - Added `StudioScreen` (5th bottom tab) with live iPhone bezel mockup (`IphoneFrameMockup` with Dynamic Island, Chat Room & Status Blur preview modes), visual Theme Swatch cards, Bubble Shape gallery, App Icon Canvas glyph gallery, live Status Blur slider, and Typography/Edited Badge specimen cards.
  - Added `FloatingApplyBar` capsule, `QuickPresetCard` carousel (`PresetCatalog`), `HookHealthMeter`, `DiffComparisonRow`, `PulsingDot`, specular bordered inset cards, and active counts on category tiles & filter pills.
  - Added `ReceiptPolicyTest`, `RepliedJidTrackerTest`, and `LibxposedMetadataTest`, and updated `XposedModuleTest`.

## [1.2.0] - 2026-12-24

### Added
- **LSPosed & Vector module detection**: added `xposedmodule`, `xposeddescription`, `xposedminversion=82`, `xposedscope` (`com.whatsapp`), `xposedsharedprefs=true`, `assets/xposed_init`, `de.robv.android.xposed:api:82` (`compileOnly`), and R8 keep rules for `com.mbios.line.xposed.**`.
- **Clean-room Xposed hook engine** (`com.mbios.line.xposed.*`): `WpiosXposedEntry`, `ModuleBridge` (live self-hook status), `HookRegistry`, `HookConfigReader`, `XposedConfigMirror`, `SignatureScanner`, `InterfaceHooks` (pure framework APIs, zero AndroidX classloader risk inside WhatsApp), `PrivacyHooks` (in-app Aeroplane mode + honest obfuscated symbol probe), `MessagingHooks`.
- **iOS 18 UI Overhaul**: `WpiosBrandMark` Canvas emblem, `IosInsetSection`, `IosIconBadge`, spring `IosSwitch`, `IosStatusPill`, floating pill bottom bar, interactive `IosLiveChatPreview` (live dark/light, bubble style, font, edited badge, blue tick, blur preview), `IosPinPad` for lock flows, 2-column category squircle grid, rebuilt Onboarding, Home, Features, Tools, and About screens.
- Added `XposedModuleTest.kt` covering `HookRegistry`, `HookConfigReader`, `SignatureScanner`, and `ModuleBridge`.

## [1.1.0] - 2026-12-24

### Changed
- Renamed application display name to `WPIOS` across all 5 locales and release metadata.
- Corrected patch-controller architecture: stock WhatsApp (`com.whatsapp` `2.27.1.71`) is `TARGET_PACKAGE` (hooked runtime target), while MBWhatsApp (`com.whatsamb` `2.26.42.74`) is `REFERENCE_PACKAGE` (iOS UI, fonts, emoji, balloons, and settings blueprint).
- Made root access **mandatory** in Onboarding Step 2 (removed Skip button) and clarified wording that WPIOS is not a root manager — tapping **Request root access** triggers Magisk / KernelSU / APatch `su` dialog.
- Upgraded `ui/theme/` to a three-layer design token system (`WpiosPrimitives` -> `WpiosSemanticColors` -> `WpiosComponentTokens`) documented in `docs/design-system.md`.
- Upgraded `compileSdk`/`targetSdk` to Android 17 (`37`, `build-tools;37.0.0`).

## [1.0.0] - 2026-12-24

### Added
- Initial controller release targeting extracted `MBWhatsApp` package `com.whatsamb` (`2.26.42.74`, SHA-256 verified from `SRC/MBWhatsApp_3.4.3_by_stefanoYG.apk`).
- Schema v3 `ConfigSchema` with deterministic defaults, pure migrations `1 -> 2 -> 3`, and field-level `ConfigDiff`.
- Full 54-entry `FeatureCatalog` across Interface, Privacy, Messaging, Account & Safety, and Module categories.
- Signature-protected `ContentProvider` (`com.mbios.line.config`) + explicit package-scoped broadcasts (`ACTION_CONFIG_UPDATED` / `ACTION_MODULE_STATE`) with 5 s correlation ID ack tracking and `pending_apply.json` persistence.
- Explicit single-attempt fallback to `filesDir/module_config.json` and optional RootBridge copy (`chmod 0660`, SELinux context) when provider calls fail.
- `libsu`-based `RootBridge` gated by explicit first-launch user opt-in, plus `BOOT_COMPLETED` receiver that skips apply when the module is disabled in LSPosed or master switch is off.
- `AppLog` structured ring-buffer logger (500 entries, 512 KB JSONL rotation, <= 1 MB total footprint), strict secret/config redaction, 20 stable error codes, and `LogViewerScreen` with tag/level/text/correlation-ID filters, copy, export share sheet, and clear dialog.
- Jetpack Compose Material 3 UI: Onboarding, Home, Features, Tools, Log Viewer, and About screens with full `values-en`, `values-in`, `values-es`, `values-hi`, and RTL `values-ar` localizations.
- Offline-only posture: no `INTERNET` permission, no `QUERY_ALL_PACKAGES`, no analytics, no telemetry, no Play Services.
- Separated GitHub Actions CI (`ci.yml`) and release (`release.yml`) workflows with `gradle/actions/setup-gradle@v4`.
- Debug-only stub module receiver (`DebugStubModuleReceiver`) for end-to-end channel testing.
- Complete documentation under `docs/` (8 documents including `error-codes.md`).

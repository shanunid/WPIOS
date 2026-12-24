# Changelog

All notable changes to the MBWhatsApp LSPosed Controller (`com.mbios.line`) are documented here.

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

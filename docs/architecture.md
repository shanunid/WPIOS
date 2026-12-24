# Architecture — WPIOS Patch Controller (`com.mbios.line`)

## 1. Unified Module + Patch Controller Model

**WPIOS** (`com.mbios.line`) is a **unified offline LSPosed + Vector module AND Jetpack Compose patch controller** in a single APK. It registers directly in **classic LSPosed, JingMatrix LSPosed, and Vector** via Xposed API 82 metadata (`xposedmodule=true`, `xposedminversion=82`, `xposedscope=@array/xposed_scope`, `xposedsharedprefs=true`, `assets/xposed_init -> com.mbios.line.xposed.WpiosXposedEntry`) — deliberately avoiding `targetApiVersion=100` in `META-INF/xposed/module.prop` because Vector's `InstalledModule.kt` / `FileSystem.loadModule` explicitly rejects `100` without a modern entry while loading API 82 legacy modules cleanly across all three managers.

- **Self-hook (`ModuleBridge`)**: when enabled in LSPosed/Vector, `WpiosXposedEntry` hooks `ModuleBridge.isXposedActive()` and `xposedBridgeVersion()` so WPIOS displays live activation status without root guesswork.
- **Runtime hooks (`com.whatsapp` `2.27.1.71`)**: `InterfaceHooks` (iOS chrome/bars, typography, edited-message span styling, Android 12+ `RenderEffect` status blur, quick iOS button in `HomeActivity`), `PrivacyHooks` (in-app Aeroplane mode via `ConnectivityManager`/`NetworkCapabilities`, plus honest symbol-probe reporting for obfuscated WhatsApp methods), and `MessagingHooks` (capability/config reporting).
- **Standalone companion contract**: `ProviderContract.MODULE_PACKAGE` (`com.mbios.line.module`) remains supported for split-APK deployments alongside unified mode (`ConfigProvider` broadcasts to both `com.whatsapp` and `com.mbios.line.module`).

| Role | Package | Version | Source APK (`SRC/`) |
|---|---|---|---|
| **Patch Controller (this app)** | `com.mbios.line` (`.debug` suffix on debug) | `1.0.0` | Built from this repository |
| **Companion LSPosed Patch Module** | `com.mbios.line.module` (`ProviderContract.MODULE_PACKAGE`) | External | Built & signed with the same key separately |
| **Patch Target (runtime hooked app)** | `com.whatsapp` (`TargetVersion.TARGET_PACKAGE`) | `2.27.1.71` (`versionCode` `270107149`, `targetSdk` `37`) | `SRC/WhatsApp.apk` |
| **UI & Settings Reference** | `com.whatsamb` (`TargetVersion.REFERENCE_PACKAGE`) | `2.26.42.74` (`versionCode` `2147483647`, `MBWhatsApp 3.4.3`) | `SRC/MBWhatsApp_3.4.3_by_stefanoYG.apk` |

## 2. Reverse-Engineered Evidence from `SRC/`

Confirmed with `aapt dump badging` (`build-tools;35.0.0`) and Python `zipfile`/`androguard` inspection:

| File | Bytes | File SHA-256 | Signer | DEX | Notable Contents |
|---|---|---|---|---|---|
| `WhatsApp.apk` | 176,820,766 | `66967b0d9bf6a065c1f095d29fac5da1010feda81740db9578f0ea7e3c260892` | `Brian Acton` / `WhatsApp LLC` | 16 | Official target: `com.whatsapp.Main`, `com.whatsapp.home.ui.HomeActivity`, `com.whatsapp.Conversation`, `com.whatsapp.settings.ui.main.SettingsTabActivity`, `com.whatsapp.settings.ui.SettingsNotifications`, `com.whatsapp.chatlock.ui.ChatLockSettingsActivity`, `com.whatsapp.chatlock.ui.ChatLockPrivacySettingsActivity`, `com.whatsapp.calling.ui.spam.CallSpamActivity`. |
| `MBWhatsApp_3.4.3_by_stefanoYG.apk` | 139,267,815 | `3f5811d8180d220a75467a2b7d8e57704644708ef0e85805acc56ade218f3bbb` | `stefanoYG` (`OU=MBMODS, O=MBMODS, L=Lima`) | 15 | Reference assets to port: **7** `assets/mbmods/fonts/Font_iOS*.ttf`, **3,333** `assets/mbmods/emoji/*.png`, **51** balloon 9-patch drawables (`mbwa_0..11_balloon_*.9.png`), **688** MB-themed resource files (`res/anim-v1/mb_*`, `res/drawable-*/mb_noti_*`, `fouadset.png`), **7** `litex.settings.*` activities, **9** `mbmods.options.*` activities + `MessageSchedulerReceiver`. |

**Critical porting observation (`Shared res entries: 1`):**
Stock WhatsApp `2.27.1.71` uses obfuscated resource filenames (`res/*.xml`), while MBWhatsApp `2.26.42.74` retains unminified names (`res/drawable-*`, `res/layout-*`). The companion LSPosed module must therefore inject MBWhatsApp fonts, emojis, balloons, and iOS layouts via its own `XModuleResources` / asset bundle and runtime hooks rather than assuming identical file paths inside `com.whatsapp`.

## 3. Mandatory Root Onboarding Semantics

WPIOS is **not** a root manager. Step 2 of Onboarding is a mandatory gate (no Skip button):
- Tapping **Request root access** triggers the OS root manager (`Magisk`, `KernelSU`, or `APatch`) prompt via `libsu` `Shell.getShell()`.
- Step 2 advances to Step 3 **only** when `shell.isRoot == true`.
- If denied, WPIOS logs `ONBOARDING_ROOT_DENIED`, shows instructions to grant `WPIOS` inside Magisk / KernelSU / APatch, and offers **Retry root check**.
- If root is later revoked, `HomeScreen` surfaces a warning card with `ROOT_SHELL_UNAVAILABLE` and a direct link to Log Viewer.

## 4. Explicit Assumptions & Toolchain

1. `MODULE_PACKAGE = "com.mbios.line.module"` (declared once in `ProviderContract.kt`).
2. Single-target mode (`SUPPORTS_BUSINESS_PACKAGE = false`); `com.whatsapp.w4b` is omitted from `<queries>`.
3. Android 17 build target: `compileSdk = 37`, `targetSdk = 37`, `minSdk = 26`, `build-tools;37.0.0`, Kotlin `2.0.21`, AGP `8.7.3`, Gradle `8.9`, JDK `17`.
4. Offline-only posture: no `INTERNET`, no `QUERY_ALL_PACKAGES`, no analytics, no telemetry, no Play Services.
5. Design tokens: 3-layer system (`WpiosPrimitives` -> `WpiosSemanticColors` -> `WpiosComponentTokens`), documented in [design-system.md](design-system.md).

## 5. Channel, Correlation ID, Restart & Boot Semantics

- **Primary channel**: exported signature-protected `ContentProvider` (`${applicationId}.config`, canonical `com.mbios.line.config`) + explicit broadcasts `ACTION_CONFIG_UPDATED` / `ACTION_MODULE_STATE`.
- **Single-attempt fallback**: on `SecurityException`, `RemoteException`, or `null` / `{ok: false}`, immediately writes `filesDir/module_config.json` and copies via `RootBridge` to `/data/data/com.mbios.line.module/shared_prefs/module_config.xml` (`chmod 0660` + SELinux context).
- **Correlation ID**: UUID persisted in `filesDir/pending_apply.json`; 5 s timeout on `Dispatchers.IO`; marks `Pending` (never silently `applied`), resumes once on next launch.
- **Restart-required**: strictly means restarting `com.whatsapp` (via optional RootBridge `am force-stop com.whatsapp` button + manual reopen hint).
- **Version enforcement**: exact match of installed `com.whatsapp` against `2.27.1.71`; mismatch disables Apply and displays side-by-side versions.
- **Boot sequence**: `BOOT_COMPLETED` checks `masterEnabled`, `autoApplyOnBoot`, `rootOptedIn`, and `RootBridge.isModuleEnabled`; skips and persists `module_disabled_in_lsposed` when disabled in LSPosed.
- **Logging**: `AppLog` ring buffer (500 entries, JSONL rotated at 512 KB, total <= 1 MB), strict `LogRedactor`, 20 stable codes in [error-codes.md](error-codes.md).

# Architecture — MBWhatsApp LSPosed Controller (`com.mbios.line`)

## 1. Boundary & Responsibilities

This project ships an offline Android controller APK (`com.mbios.line`) that owns configuration state, validation, diffing, backups, diagnostics, and user-facing controls. It does **not** hook WhatsApp classes or run inside the target process.

- **Configuration authority**: Controller APK (`com.mbios.line`, debug suffix `.debug`).
- **Enforcement authority**: Separate companion LSPosed module APK (`ProviderContract.MODULE_PACKAGE = "com.mbios.line.module"`), built and signed with the same release key outside this repository.
- **Target application**: MBWhatsApp (`com.whatsamb`, version `2.26.42.74`).

## 2. Explicit Assumptions

1. **Companion module package**: Assumed to be `com.mbios.line.module`, declared once in `ProviderContract.MODULE_PACKAGE` and never hardcoded elsewhere.
2. **Single-target binding (no `com.whatsapp.w4b`)**: `TargetVersion.SUPPORTS_BUSINESS_PACKAGE = false`. The controller binds strictly to the extracted MBWhatsApp package (`com.whatsamb`). Secondary support for `com.whatsapp.w4b` is disabled to prevent unverified hook mismatches; `com.whatsapp.w4b` is therefore omitted from `AndroidManifest.xml` `<queries>`.
3. **Authoritative version override**: The request header named `2.26.49.97`, while `SRC/MBWhatsApp_3.4.3_by_stefanoYG.apk` contains `versionName = 2.26.42.74`. Per the spec rule that `SRC/*.apk` is authoritative, `TargetVersion.TARGET_VERSION` is `"2.26.42.74"`.
4. **Offline-only posture**: Zero `INTERNET` permission, zero analytics, zero crash reporting SDKs, zero Play Services, zero `QUERY_ALL_PACKAGES`.

## 3. Package Verification Flow from `SRC/*.apk`

Standard CLI extraction recipe:

```bash
aapt dump badging SRC/MBWhatsApp_3.4.3_by_stefanoYG.apk | grep package
aapt dump badging SRC/MBWhatsApp_3.4.3_by_stefanoYG.apk | grep versionName
adb shell dumpsys package com.whatsamb | grep versionName
```

Confirmed with `aapt dump badging` (`build-tools;35.0.0`) and Python `androguard` binary manifest/certificate inspection against both files in `SRC/`:

| File | Package | `versionName` | `versionCode` | `minSdk` / `targetSdk` | File SHA-256 | Signer CN / Cert SHA-256 | Role |
|---|---|---|---|---|---|---|---|
| `MBWhatsApp_3.4.3_by_stefanoYG.apk` (139,267,815 bytes) | `com.whatsamb` | `2.26.42.74` | `2147483647` | `23` / `34` | `3f5811d8180d220a75467a2b7d8e57704644708ef0e85805acc56ade218f3bbb` | `stefanoYG` (`OU=MBMODS, O=MBMODS, L=Lima`), `6C:F2:9F:BD:A8:47:3F:A5:EE:31:B9:8B:9F:6D:14:8D:B9:3D:71:4D:2C:93:C7:80:EB:D5:97:8F:2F:A9:DB:CE` | **Authoritative target** |
| `WhatsApp.apk` (176,820,766 bytes) | `com.whatsapp` | `2.27.1.71` | `270107149` | `23` / `37` | `66967b0d9bf6a065c1f095d29fac5da1010feda81740db9578f0ea7e3c260892` | `Brian Acton` / `WhatsApp LLC` | Official stock APK (not target) |

Observed packaging evidence inside `MBWhatsApp_3.4.3_by_stefanoYG.apk`:
- `application.name = com.whatsapp.AppShell`, `app_name = MBWhatsApp`, `compileSdkVersion = 33`, ABIs `arm64-v8a` and `armeabi-v7a`, 15 DEX files (`classes.dex`–`classes15.dex`).
- Contains mod packages `litex.settings.*` (7 activities), `mbmods.*` (9 activities, 3 providers, 2 services, 1 receiver `mbmods.options.conversation.schedule.MessageSchedulerReceiver`).
- Contains `assets/mbmods/fonts/Font_iOS*.ttf`, `assets/mbmods/emoji/*.png`, `res/drawable-xxhdpi-v4/mbwa_*_balloon_*.9.png`, and `res/drawable-v1/fouadset.png`.
- Note on listing discrepancy: third-party listings report `com.mbwa`, `com.mb`, and `com.mbwhatsapp`, whereas the real APK in `SRC/` declares `com.whatsamb`. Always re-run extraction when upgrading `SRC/*.apk`.

## 4. Channel Design Summary

1. Primary channel: exported signature-protected `ContentProvider` (`${applicationId}.config`, canonical `com.mbios.line.config` on release) paired with explicit package-scoped broadcasts (`ACTION_CONFIG_UPDATED` controller -> module, `ACTION_MODULE_STATE` module -> controller).
2. Single-attempt rule: `ModuleChannelClient` invokes `provider.call("set_config", json, extras)` once. On `SecurityException`, `RemoteException`, or `null` / `{ok: false}`, it immediately switches to the fallback channel without retrying the provider.
3. Fallback channel: writes `filesDir/module_config.json`; if `RootBridge` is opted in, copies it to `/data/data/com.mbios.line.module/shared_prefs/module_config.xml` with `chmod 0660` and SELinux label restoration.
4. Full IPC protocol, URI scheme, and shell commands: [channel-design.md](channel-design.md).
5. Companion implementation obligations: [module-contract.md](module-contract.md).

## 5. Correlation ID Lifetime & Pending Recovery

- Every apply generates a UUID `correlationId`, persists `filesDir/pending_apply.json` (`{correlationId, startedAtMillis, resumedOnce: false}`), and awaits `ACTION_MODULE_STATE` on `Dispatchers.IO` for up to `5_000 ms` (`ProviderContract.ACK_TIMEOUT_MS`).
- Never blocks the main thread; Home displays a spinner card during `ApplyState.Waiting`.
- Timeout never marks `applied`. On first timeout, status becomes `ApplyState.Pending(correlationId)`, `pending_apply.json` remains on disk, and `CHANNEL_ACK_TIMEOUT` is logged.
- On next controller launch, `ControllerRepository.resumePendingApplyIfNeeded()` reads `pending_apply.json`, sets `resumedOnce = true`, waits one more 5 s window, and on second timeout deletes the marker and transitions to `ApplyState.Failed(CHANNEL_ACK_TIMEOUT)`.

## 6. Restart-Required Semantics

- "Restart required" strictly refers to restarting the target process (`com.whatsamb`), not reloading the LSPosed framework or rebooting the device.
- The Home banner is shown only when the module reports `hotReload = false` via `call("get_capabilities")` or replies with `EXTRA_STATE = "restart_required"`.
- The banner never restarts `com.whatsamb` automatically. When `RootBridge` is opted in, it exposes a **Force stop** button running `am force-stop com.whatsamb` followed by a manual reopen hint. Without root opt-in, the banner displays instructions only (no button).

## 7. Version Enforcement

- `TargetVersionChecker.inspect()` queries `PackageManager` for `com.whatsamb` on launch and before every apply.
- Exact string match against `TargetVersion.TARGET_VERSION` (`2.26.42.74`) is required.
- On mismatch, missing package, or unreadable version, activation is refused, the Apply button is disabled, side-by-side detected vs expected versions are shown, and the corresponding error code (`VERSION_TARGET_MISMATCH`, `VERSION_TARGET_NOT_INSTALLED`, `VERSION_TARGET_UNREADABLE`) is logged.

## 8. Root Helper Contract (`RootBridge`)

- Minimal `libsu` (`com.github.topjohnwu.libsu:core:5.2.2`) wrapper behind the `RootBridge` interface.
- Operations: `requestRootOptIn`, `isModuleEnabled`, `getTargetVersion`, `triggerModuleReload`, `forceStopTarget`, `copyFallbackConfig`.
- Hard gate: every operation checks `optedIn == true`; calling any probe without opt-in emits `ROOT_NOT_OPTED_IN` and aborts without touching `Shell.getShell()`.

## 9. Boot Sequence (`BootReceiver`)

On `android.intent.action.BOOT_COMPLETED`:
1. Re-registers `ModuleStateReceiver` via `ControllerApp.registerStateReceiverIfNeeded()`.
2. Reads `ControllerPrefs`, `applied_config.json`, and checks `masterEnabled == true` AND `plumbing.autoApplyOnBoot == true`. If false, logs `INFO BOOT decision=skip reason=master_off_or_boot_disabled` and exits.
3. Checks `prefs.rootOptedIn`. If false, logs `WARN BOOT` with `ROOT_NOT_OPTED_IN` and skips.
4. Queries `RootBridge.isModuleEnabled(optedIn = true)`. If not `ENABLED`, persists `module_disabled_in_lsposed = true`, logs `WARN BOOT` with `BOOT_MODULE_DISABLED_IN_LSPOSED`, and skips apply.
5. Otherwise clears the flag, logs `INFO BOOT decision=apply`, and calls `repository.applyConfig(config)`.

## 10. Logging, Redaction & Diagnostics

- Singleton `AppLog` (`data/logging/AppLog.kt`) with enum `LogTag` (`CHANNEL`, `ROOT`, `VERSION`, `SIGNATURE`, `CONFIG`, `BOOT`, `UI`, `APPLY`) and `LogLevel` (`VERBOSE`..`ERROR`).
- Ring buffer capped at 500 entries, persisted as JSONL in `filesDir/logs/app.log.jsonl`, flushed every 20 entries or 5 seconds, rotated at 512 KB into `app.log.jsonl.1` (total <= 1 MB).
- Redaction enforced before entering memory or disk (`LogRedactor`): secrets, PINs, patterns, tokens, wallpaper paths, and raw config assignments become `<REDACTED>`, while `key: old → new` diff lines, package names, and version strings remain readable.
- All 20 stable error codes and operator actions are cataloged in [error-codes.md](error-codes.md).

## 11. Build-Host Stability Targets

| Metric | Target | Design Choice |
|---|---|---|
| Cold start to first frame | <= 1.5 s (Pixel 6a) | No main-thread disk I/O; `MainActivity` reads cached language tag; `AppLog.loadHistory()` runs once on init; diagnostics launch on `Dispatchers.IO`. |
| Toggle interactions | Zero dropped frames at 60 Hz | Immutable `StateFlow` updates; draft writes dispatched asynchronously on `Dispatchers.IO`. |
| Provider apply-to-ack round trip | <= 500 ms (timeout 5 s) | Single-attempt `contentResolver.call` + explicit broadcast. |
| ANR tolerance | Zero ANRs | No `runBlocking` in UI/Activity lifecycle; all root, file, and IPC calls off main thread. |

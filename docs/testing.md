# WPIOS Verification & Device Testing Guide (`docs/testing.md`)

- **Project:** `WPIOS` (`com.mbios.line`, debug suffix `.debug`)
- **Target:** `com.whatsapp` `2.27.1.71` (`versionCode 270107149`, `targetSdk 37`)
- **Status (2026-12-26):** **`CODE-COMPLETE — PENDING DEVICE TEST (Gate B)`** (static RE: `18 / 33` anchors `VERIFIED_CLASS`, `15` `MISSING_UNVERIFIED`)
  - Local static audits: run (see Section 1).
  - Gate A (GitHub Actions CI Gradle build/tests/lint/R8): **`PENDING CI RUN`** (no Gradle / SDK `37` locally; `git push` blocked externally by `remote: Repository not found` for `https://github.com/shanunid/WPIOS.git/`).
  - Gate B (Rooted Android `17` physical device verification): **`NOT RUN`** (`0` ADB devices attached). Never claim live WhatsApp hook stability until Gate B passes.

## 1. Gate A — Build & Code Complete (GitHub Actions CI)

Workflow: [`.github/workflows/ci.yml`](../.github/workflows/ci.yml) (Gradle `9.3.1` via `gradle/actions/setup-gradle@v6`, JDK `17`, `platforms;android-37.0`, `build-tools;37.0.0`, AGP `9.1.1`, Compose BOM `2026.08.00`).

Checks enforced on every push/PR (and mirrored identically in [`.github/workflows/release.yml`](../.github/workflows/release.yml)):
1. Secret & forbidden-file scan (`.env*`, `local.properties`, `keystore.properties`, `*.jks`, `*.keystore`, `google-services.json`, `SRC/`).
2. Static security, telemetry, Android `17`, `INTERNET`-permission, `PendingIntent`, `HostnameVerifier`, `Runtime.getRuntime`/`ProcessBuilder`, and `usesCleartextTraffic` scan across all 5 modules' `src/main` plus `app/src/debug` and `app/src/release`.
3. `app/src/release` verification ensuring `DebugOnboardingBypass` cannot be enabled (typed or untyped).
4. `META-INF/xposed/*` invariant checks (`minApiVersion=102`, `targetApiVersion=102`, `autoHotReload=false`, `exceptionMode=protective`, `scope.list` = `com.whatsapp` only, `java_init.list` exact FQCN).
5. 5-locale `strings.xml` parity (`values`, `values-in`, `values-es`, `values-hi`, `values-ar`), format-specifier parity (`%1$s`, `%2$d`), unescaped-apostrophe guard, `translatable="false"` leak guard, Arabic 6-form plurals (`zero`, `one`, `two`, `few`, `many`, `other`), and `locales_config.xml` (`id`, `en`, `es`, `hi`, `ar`) consistency.
6. Gradle verification chain + 16 KB ELF alignment check on any `.so` bundled into debug/release APKs:
   - `:hook-engine:verifyHookEnginePurity`
   - `:core-contract:test`
   - `:hook-engine:testDebugUnitTest`
   - `:theme-catalog:testDebugUnitTest`
   - `:automation:testDebugUnitTest`
   - `:app:testDebugUnitTest`
   - `:hook-engine:lintDebug`, `:theme-catalog:lintDebug`, `:automation:lintDebug`, `:app:lintDebug` (`abortOnError = true`, `error += "MissingTranslation"`)
   - `:app:assembleDebug`
   - `:app:assembleRelease` (unsigned R8/ProGuard verification with `minifyEnabled = true`, `isShrinkResources = true`)

*Note on `BackupRulesVerifier`:* Invoked strictly inside host-JVM unit test (`app/src/test/kotlin/com/mbios/line/ControllerSupportPoliciesTest.kt`). Never called from `src/main/` because Android Harmony's `DocumentBuilderFactoryImpl` does not support Xerces `disallow-doctype-decl`.

## 2. Gate B — Runnable Rooted Android `17` Device Checklist

**Prerequisites:**
- Rooted physical device (e.g., `24095PCADG`, Android `17` / API `37`, Magisk / KernelSU / APatch)
- `libxposed` API `102` host (`JingMatrix/Vector` or modern LSPosed)
- Official unmodified `com.whatsapp` `2.27.1.71` (`270107149`) signed with rotated cert `fb920d38...` (or `3987d043...` on API `30–32`)
- **Secondary WhatsApp account only** (never test mutations on a primary account)
- Secondary sender device to verify read-receipt / revoke / status persistence

### Step-by-Step Verification Matrix

| # | Test Case | Steps / Command | Expected Result | Status |
|---|---|---|---|---|
| 1 | Coexistence guard | Install release and `.debug` builds together, open controller | Prominent danger banner warns never to enable both in Xposed scope; uninstall one before testing | `PENDING` |
| 2 | Fail-closed onboarding | Launch release build without root or without LSPosed scope | Enter Controller button remains disabled; zero stub bypass button visible in release | `PENDING` |
| 3 | Target cert & version check | Verify onboarding Step 1 on `com.whatsapp` `2.27.1.71` | Shows `Passed`; test mismatch warning on altered/wrong version | `PENDING` |
| 4 | Cold start & `XposedService` bind | Enable ONLY `com.whatsapp` in Vector/LSPosed scope, force-stop WA via confirmed dialog | Home shows `Bound` + `com.whatsapp scoped` (no reliance on root dir fallback alone) | `PENDING` |
| 5 | Cross-UID `ConfigAckProvider` visibility (**open risk**) | Toggle Master Switch ON; inspect `logcat` & Diagnostics | Verify whether `com.whatsapp` resolves `content://com.mbios.line.ack` under Android `11+` package visibility. If blocked, record exact `SecurityException` / null result and plan Binder/host-bridged alternative | `PENDING` |
| 6 | Non-optimistic toggle & `CHANNEL_ACK_TIMEOUT` | Kill/unbind WA target, toggle Master Switch or any feature | Switch shows pending spinner, times out (~5s), **reverts OFF**, and shows `CHANNEL_ACK_TIMEOUT` banner (zero fake green) | `PENDING` |
| 7 | Verified ACK round-trip & force-stop persistence | Re-open WA, toggle Master ON, wait for verified hash, force-stop WA, relaunch | `Rev` & 10-char `Hash` match; state persists across force-stop | `PENDING` |
| 8 | Zero `nav not found (0/4)` regression | Open `com.whatsapp` Home, Chats, Updates, Calls | Zero toast spam; unverified anchors report `UNVERIFIED_ANCHOR`/`MISSING` once in Diagnostics (never fake `ACTIVE`) | `PENDING` |
| 9 | `BootLoopGuard` (`3` crashes / `30s`) | Simulate 3 rapid hook crashes inside `30s` (debug test build only) | Safe mode latches, non-core hooks disabled, Home shows Safe Mode banner, WA data untouched | `PENDING` |
| 10 | Secondary-sender privacy/revoke test | After RE verifies inner anchors: send msg, read, revoke, post/delete status from secondary device | Verify server-side receipt absence (not just local UI) and edit-vs-revoke badge distinction | `PENDING` |
| 11 | App Lock `FLAG_SECURE`, auth guard, recovery Q/A & Biometric `CryptoObject` | Set PIN + recovery Q/A + enroll strong biometric, lock via `onStop`/multi-window, inspect screenshot / Recents | Screenshot blocked (`FLAG_SECURE`), Recents blanked; `Set PIN` & `Enable biometric` remain disabled while locked (recovery Q/A and confirmed reset remain reachable); add/remove fingerprint -> `KeyInvalidated` forces PIN fallback, re-enrollment clears stale invalidated key cleanly | `PENDING` |
| 12 | Hide Chat zero-leak check | Configure Hide Chat, receive msg while locked | Inspect status bar, heads-up, lockscreen, launcher unread badge, WA search, share/forward recents, Wear OS/BT, WA Web (disclosed server mirror), anti-revoke archive, and gallery | `PENDING` |
| 13 | JPEG Photo Picker wallpaper transcode | In Studio, select a high-res JPEG (>4 MB or >4096px) from Photo Picker | Downsampled safely & transcoded to static PNG/WebP inside `noBackupFilesDir`; survives device reboot | `PENDING` |
| 14 | Offline Theme Library & remote disabled | Import valid JSON/ZIP, import crafted zip-slip / renamed `.dex` PNG | Valid pack imports cleanly; malicious packs rejected retaining active theme; zero outbound network calls (`adb shell dumpsys netstats` / packet check) | `PENDING` |
| 15 | Launcher `activity-alias` switch | Switch `Default` -> `Dark` -> `Minimal` -> `Classic` -> `Default` | At least 1 launcher icon always remains present; app launches cleanly after each switch | `PENDING` |
| 16 | Arabic RTL + bidi + 6-form plurals | Switch language to Arabic (`ar`), inspect all 5 tabs & About | Layout mirrors cleanly, chevrons mirror, `com.whatsapp`/`2.27.1.71`/`@shanun_id`/`https://...` stay LTR, plurals render all 6 CLDR forms | `PENDING` |
| 17 | `sw >= 600dp` resize, split-screen & Reduce Motion | Resize in multi-window / tablet / foldable >= 600dp; enable Reduce Motion | Switches between `NavigationBar` and `NavigationRail` + list-detail without crash or orientation lock; crossfade duration drops to `0ms` | `PENDING` |
| 18 | Frame/jank & `logcat` cleanliness | `adb shell dumpsys gfxinfo com.mbios.line framestats` & `adb logcat -d \| grep -iE 'wpios\|mbios'` | Record cold-start delta + p95 frame time; confirm zero unhandled exceptions and **zero unredacted JIDs/phones/tokens/URIs** | `PENDING` |
| 19 | Cleanup | Export redacted JSONL log, inspect for PII, uninstall debug build if finished | Zero test artifacts or sensitive data retained | `PENDING` |

## 3. Useful `adb` Commands

```powershell
# Confirm device and exact WhatsApp version
adb devices
adb shell dumpsys package com.whatsapp | Select-String "versionName|versionCode|targetSdk"

# Capture redacted controller logs and check for crashes
adb logcat -d -s AndroidRuntime:E WpiosApp:V ConfigAckProvider:V

# Measure frame stats
adb shell dumpsys gfxinfo com.mbios.line reset
# ...interact with all 5 tabs...
adb shell dumpsys gfxinfo com.mbios.line

# Confirm INTERNET permission is NOT granted to controller
adb shell dumpsys package com.mbios.line | Select-String "INTERNET"
```

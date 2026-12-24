# MBWhatsApp LSPosed Controller (`com.mbios.line`)

Offline Jetpack Compose controller APK for the companion LSPosed module targeting MBWhatsApp (`com.whatsamb`, version `2.26.42.74`, extracted from `SRC/MBWhatsApp_3.4.3_by_stefanoYG.apk`).

## Key Coordinates

| Item | Value |
|---|---|
| Controller package | `com.mbios.line` (`.debug` suffix on debug builds) |
| Companion module package | `com.mbios.line.module` (`ProviderContract.MODULE_PACKAGE`) |
| Target package (extracted) | `com.whatsamb` (`TargetVersion.TARGET_PACKAGE`) |
| Target version (extracted) | `2.26.42.74` (`TargetVersion.TARGET_VERSION`, `versionCode` `2147483647`) |
| Prompt-header nominal version | `2.26.49.97` (overridden by authoritative `SRC/MBWhatsApp_3.4.3_by_stefanoYG.apk`) |
| Business package (`com.whatsapp.w4b`) | Not enabled (single-target assumption documented in `docs/architecture.md`) |
| Config provider authority | `com.mbios.line.config` |
| Schema version | `3` (migrations `1 -> 2 -> 3`) |
| Toolchain | Kotlin `2.0.21`, AGP `8.7.3`, Gradle `8.9`, JDK `17`, `compileSdk`/`targetSdk` `35`, `minSdk` `26` |
| Creator | `@shanun_id` |
| Support group | https://t.me/+c2eYGJh8FIM2NmVl |

## Target Package Extraction Recipe

Run against `SRC/*.apk` and a connected device before updating `TargetVersion.kt`:

```bash
aapt dump badging SRC/MBWhatsApp_3.4.3_by_stefanoYG.apk | grep package
aapt dump badging SRC/MBWhatsApp_3.4.3_by_stefanoYG.apk | grep versionName
adb shell dumpsys package com.whatsamb | grep versionName
```

Confirmed with both `aapt dump badging` (Android SDK build-tools `35.0.0`) and Python `androguard` against `SRC/MBWhatsApp_3.4.3_by_stefanoYG.apk` — see `docs/architecture.md`.

## Build & Verification (GitHub Actions)

`gradle/wrapper/gradle-wrapper.jar` is included and verified (`Gradle 8.9`). All lint, unit test, debug build, and release signing steps execute in GitHub Actions (`.github/workflows/ci.yml` and `.github/workflows/release.yml`).

Release signing requires untracked `keystore.properties` (copied from `keystore.properties.example`) locally or the `RELEASE_*` repository secrets in GitHub Actions.

## Security Posture

- No `INTERNET` permission, no network layer, no analytics, no crash reporter, no Play Services.
- No `QUERY_ALL_PACKAGES`; `<queries>` declares only `com.whatsamb`, `com.mbios.line.module`, and `org.lsposed.manager`.
- Signature-protected provider and broadcast permissions (`com.mbios.line.permission.READ_MODULE_CONFIG`, `com.mbios.line.permission.WRITE_MODULE_CONFIG`).
- `keystore.properties` and `*.jks` are gitignored and never committed.
- Logs are redacted and stored locally in app-private storage (`filesDir/logs/app.log.jsonl`, rotated at 512 KB, total <= 1 MB).

## Documentation

- [docs/architecture.md](docs/architecture.md)
- [docs/feature-matrix.md](docs/feature-matrix.md)
- [docs/channel-design.md](docs/channel-design.md)
- [docs/module-contract.md](docs/module-contract.md)
- [docs/schema-migrations.md](docs/schema-migrations.md)
- [docs/error-codes.md](docs/error-codes.md)
- [docs/testing.md](docs/testing.md)
- [docs/release-process.md](docs/release-process.md)

# WPIOS

Offline Jetpack Compose patch controller APK (`com.mbios.line`) for an LSPosed companion module that patches **stock WhatsApp (`com.whatsapp` `2.27.1.71`)** using the **iOS UI, assets, and settings blueprint from MBWhatsApp (`com.whatsamb` `2.26.42.74`)** via **Root + LSPosed**.

## Key Coordinates

| Item | Value |
|---|---|
| App name | `WPIOS` |
| Controller package | `com.mbios.line` (`.debug` suffix on debug builds) |
| Companion LSPosed patch module | `com.mbios.line.module` (`ProviderContract.MODULE_PACKAGE`) |
| Patch target (stock WhatsApp) | `com.whatsapp` (`2.27.1.71`, `versionCode` `270107149`, from `SRC/WhatsApp.apk`) |
| UI & settings reference | `com.whatsamb` (`2.26.42.74`, `MBWhatsApp 3.4.3`, from `SRC/MBWhatsApp_3.4.3_by_stefanoYG.apk`) |
| Config provider authority | `com.mbios.line.config` |
| Schema version | `3` (migrations `1 -> 2 -> 3`) |
| Toolchain | Kotlin `2.0.21`, AGP `8.7.3`, Gradle `8.9`, JDK `17`, `compileSdk`/`targetSdk` `37` (Android 17), `minSdk` `26` |
| Creator | `@shanun_id` |
| Support group | https://t.me/+c2eYGJh8FIM2NmVl |

## Mandatory Root Model

WPIOS is **not** a root manager. Onboarding Step 2 triggers your device root manager (`Magisk`, `KernelSU`, or `APatch`) to request `su` access. You cannot skip or advance past Step 2 until root access is granted.

## Build & Verification (GitHub Actions)

All Gradle tasks (`lintDebug`, `testDebugUnitTest`, `assembleDebug`, `assembleRelease`) run exclusively in GitHub Actions (`.github/workflows/ci.yml` and `.github/workflows/release.yml`). `gradle/wrapper/gradle-wrapper.jar` is committed (`Gradle 8.9`).

## Documentation

- [docs/architecture.md](docs/architecture.md)
- [docs/design-system.md](docs/design-system.md)
- [docs/feature-matrix.md](docs/feature-matrix.md)
- [docs/channel-design.md](docs/channel-design.md)
- [docs/module-contract.md](docs/module-contract.md)
- [docs/schema-migrations.md](docs/schema-migrations.md)
- [docs/error-codes.md](docs/error-codes.md)
- [docs/testing.md](docs/testing.md)
- [docs/release-process.md](docs/release-process.md)

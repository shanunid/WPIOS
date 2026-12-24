# Testing Strategy

## Unit Tests (`app/src/test/java/com/mbios/line/`)

All unit tests run purely on the JVM via `./gradlew :app:testDebugUnitTest`:

| Test File | Coverage |
|---|---|
| `ConfigSchemaTest.kt` | Deterministic `ConfigSchema.default()`, full JSON round-trip, missing & explicit `null` fields defaulting safely. |
| `ConfigMigrationTest.kt` | Pure migrations `1 -> 2`, `2 -> 3`, `1 -> 3`, legacy `hideBlueTick` split, and unsupported version emitting `CONFIG_MIGRATE_ERROR`. |
| `TargetVersionTest.kt` | Exact stock target (`com.whatsapp`, `2.27.1.71`) + MBWhatsApp reference (`com.whatsamb`, `2.26.42.74`), mismatch (`2.26.42.74`) logging `VERSION_TARGET_MISMATCH`, and null/blank unreadable handling. |
| `FeatureCatalogTest.kt` | Unique IDs across all 54 features, every category populated, defaults matching `ConfigSchema.default()`, toggle round-trip for every entry. |
| `ConfigDiffTest.kt` | Before/after diff exact pending-change set, `key: old → new` log line format, empty diff for identical configs. |
| `ProviderContractTest.kt` | `SecurityException` -> `CHANNEL_PROVIDER_SECURITY` + fallback switch, `RemoteException` -> `CHANNEL_PROVIDER_REMOTE`, `null` bundle -> `CHANNEL_PROVIDER_NULL`, root fallback copy command format. |
| `AppLogRedactionTest.kt` | `hideBlueTick=true` redacted, secrets and wallpaper paths redacted to `<REDACTED>`, diff lines and version strings preserved, error hook invocation, cold-start JSONL history reload, 500-entry ring buffer cap. |

## Instrumented Tests (Out of Scope)

`app/src/androidTest/` contains a `README.md` noting why instrumented tests are out of scope here. On a real rooted Android 8–15 device, verify:
1. Side-by-side install of debug (`com.mbios.line.debug`) and release (`com.mbios.line`) APKs.
2. Same-key signature grant between controller and `com.mbios.line.module` (`READ_MODULE_CONFIG` / `WRITE_MODULE_CONFIG`).
3. End-to-end `ACTION_CONFIG_UPDATED` -> `ConfigProvider.query()` -> `ACTION_MODULE_STATE` round-trip <= 500 ms using `DebugStubModuleReceiver` on debug builds.
4. `BOOT_COMPLETED` skip behavior when module is disabled in LSPosed (`BOOT_MODULE_DISABLED_IN_LSPOSED`).
5. Arabic (`values-ar`) RTL layout mirroring and TalkBack linear focus order across Onboarding, Home, Features, Tools, Log Viewer, and About.
6. Cold-start timing (<= 1.5 s first frame on Pixel 6a) and Photo Picker wallpaper copy under scoped storage.

## CI Execution Note

Gradle builds (`lintDebug`, `testDebugUnitTest`, `assembleDebug`) are executed exclusively in GitHub Actions (`.github/workflows/ci.yml`) rather than on the owner's workstation. `aapt dump badging` verification against `SRC/*.apk` and `gradle-wrapper.jar` generation were completed locally with JDK 17 / SDK 35 / Gradle 8.9.

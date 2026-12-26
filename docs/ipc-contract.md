# WPIOS Core Contract, Cross-UID IPC & Hook Runtime (`docs/ipc-contract.md`)

- **Modules Covered:** DAG Step 2 (`6.2 core-contract-ipc`) and DAG Step 3 (`6.3 hook-runtime-core`)
- **Gradle Modules:** `:core-contract`, `:hook-engine`, `:theme-catalog` (scaffold), `:automation` (scaffold), `:app` (IPC + `libsu` + `META-INF/xposed/*`)
- **Build Path:** Full GitHub Actions CI (`.github/workflows/ci.yml`); local Gradle / SDK `37` not installed.

## 1. Verified Toolchain Compatibility Matrix (`2026-12-25`)

| Component | Pinned Version | Basis / Constraint |
|---|---|---|
| Gradle (CI) | `9.1.0` | Minimum/default for AGP `9.1.x` (`developer.android.com`) |
| AGP | `9.1.2` | Required minimum for Jetpack Compose `1.12` (`compose-bom:2026.08.00`) + `compileSdk 37` |
| Kotlin (built-in KGP + JVM/serialization plugins) | `2.2.10` | Bundled default in AGP `9.1.x`; Android modules do NOT apply `org.jetbrains.kotlin.android` |
| `kotlinx-serialization-json` | `1.9.0` | Targets Kotlin `2.2`; omits `exceptionsWithDebugInfo` (added in `1.11.0` / Kotlin `2.3.20`) — callers catch parse errors and emit fixed payload-free messages |
| `kotlinx-coroutines-{core,android,test}` | `1.10.1` | Verified Maven version |
| `io.github.libxposed:api` | `102.0.0` | `compileOnly` strictly in `:hook-engine` |
| `io.github.libxposed:service` | `102.0.1` | `implementation` strictly in `:app` |
| `com.github.topjohnwu.libsu:core` | `6.0.0` | JitPack restricted to `includeGroup("com.github.topjohnwu.libsu")`, `:app` only |
| `androidx.annotation:annotation` | `1.9.1` | `compileOnly` in `:hook-engine`, `implementation` in `:app` |
| `androidx.core:core-ktx` | `1.17.0` | Requires Kotlin `2.0+` |
| `junit:junit` | `4.13.2` | Unit test runner |
| `gradle/actions/setup-gradle` (CI) | `v6` | Provisions Gradle `9.1.0` directly (`gradle-wrapper.jar` intentionally omitted locally) |

*Note for `6.10 controller-compose-ui`:* `androidx.compose:compose-bom:2026.08.00` (Compose `1.12.0`) aligns with `compileSdk = 37` and AGP `9.1.2`. Moving to `compose-bom:2026.11.01`/`2026.12.00` (Compose `1.13.x`) requires `compileSdk 37.1` (`minorApiLevel = 1`).

## 2. Cross-UID Architecture & Trust Boundary

- **`com.mbios.line` UID (`:app`, `:theme-catalog`, `:automation`):** Owns `XposedService` binding, `RemotePreferences` publishing, `ConfigAckProvider`, and `libsu` (`RootBridge`). Zero `INTERNET` permission while remote theme catalog server is disabled.
- **`com.whatsapp` UID (`:hook-engine`):** Depends strictly on `:core-contract` + `compileOnly io.github.libxposed:api:102.0.0` + `compileOnly androidx.annotation`. Enforced per variant (`debug` & `release`, including transitive dependencies) by Gradle task `:hook-engine:verifyHookEnginePurity` (configuration-cache compatible, lexer-based comment stripper).
- **Atomic Config Snapshot:** Single key `config_snapshot_json` in `RemotePreferences` group `wpios_config_v1` carrying `schemaVersion`, monotonic `revision`, 128-bit CSPRNG `nonce`, `issuedAtEpochMs`, canonical SHA-256 `payloadHash`, and `WpiosConfig`. `ConfigPublisher` serializes publishes under a `Mutex` to avoid pending-window overwrites and out-of-order revisions. Never stores plaintext PINs, patterns, recovery answers, or plaintext JIDs (`perContactDigestAllowlist` accepts lowercase 64-hex SHA-256 only).
- **Dual Signing Certificate Rotation (`TargetVersion`):**
  - API `30–32`: `3987d043d10aefaf5a8710b3671418fe57e0e19b653c9df82558feb5ffce5d44` (`CN=Brian Acton`)
  - API `33–37`: `fb920d381bee1b2093f27dc8f13d994da629dc91887d0529b35c9a2dc4f4a6c2` (`CN=WhatsApp LLC`)
  - Callers read `SigningInfo.apkContentsSigners` (requiring `!hasMultipleSigners()` and exact size `1`). `TargetVersion.verify` rejects any malformed digest entry and verifies the active signer (`normalized.last()`) in constant time. Fail-closed on `packageName`, `versionName`, `longVersionCode`, or cert mismatch.
- **Back-Channel ACK (`ConfigAckProvider`):**
  - Authority: `${applicationId}.ack` (`com.mbios.line.ack` / `com.mbios.line.debug.ack`). IPC constants (`METHOD_REPORT_ACK`, `EXTRA_ACK_JSON`) live in `:core-contract` (`ConfigSnapshotContract`).
  - `android:exported="true"` is required solely because `com.whatsapp` runs under a separate UID.
  - Every `report_ack` call verifies `Binder.getCallingUid()` -> `com.whatsapp`, `TargetVersion` API-epoch certificate, payload byte cap (`131_072` B), active pending `(revision, nonce, payloadHash)` using constant-time `MessageDigest.isEqual`, target version fields matching caller `PackageInfo`, strict secondary process naming (`^com\.whatsapp:[A-Za-z0-9_]{1,64}$`), and bounded replay cache keyed on `(nonce, processName)` (supports multi-process WA: `com.whatsapp`, `:account_switching`, `:app_restart`, `:npci`). Decoded ACK strings are redacted defensively.
  - **Open Gate B Risk (`UNVERIFIED`):** Android `11+` package visibility rules may block `com.whatsapp` from resolving `content://com.mbios.line.ack` unless the Xposed host bridges visibility or a daemon/Binder alternative is used. Must be verified on rooted Android `17` (`24095PCADG`).

## 3. Hook Runtime Core (`:hook-engine`) & Anchor Status

- `WpiosXposedEntry` (`META-INF/xposed/java_init.list`) uses parameterless `public <init>()`, initializes strictly inside `onModuleLoaded`, and captures `Application` via public SDK `Instrumentation.callApplicationOnCreate` (zero private `ActivityThread` or `MessageQueue` reflection).
- `META-INF/xposed/module.prop`: `minApiVersion=102`, `targetApiVersion=102`, `staticScope=false`, `exceptionMode=protective`, `autoHotReload=false`.
- `BootLoopGuard`: latches safe mode at `>= 3` crashes in `30_000L` ms (persisted atomically via unique temp files inside target app `noBackupFilesDir`, preserved across `HotReloadController` transitions).
- `HookRegistry`: never reports `ACTIVE` when a module returns zero unique handles.
- `ConfigReader`: rejects conflicting `nonce`/`payloadHash` on an already-accepted revision.
- `ci.yml`: installs `platforms;android-37` + `build-tools;37.0.0`.
- `AnchorCatalog`: lists verified manifest classes (`HomeActivity`, `Conversation`, `StatusPlaybackActivity`, `VoipActivityV2`, `LockedConversationsActivity`, `AppAuthSettingsActivity`, `ScheduledMessagesActivity`). All obfuscated inner methods remain explicitly `MISSING_UNVERIFIED` pending user-approved `jadx`/`apktool`/`rea` inspection — **zero fabricated WhatsApp symbols** and zero concrete hook modules installed yet (arriving in `6.4`/`6.5`).

## 4. Verification Status (`2026-12-25`)

- **Local Static Validation:** Verified via Python structural/regex checks (TOML/XML/properties/YAML, 39/39 `FeatureId` parity vs `docs/feature-feasibility.md`, `AnchorCatalog` class parity vs `docs/rea-evidence.md`, dual-cert SHA-256 parity, `:hook-engine` lexer-stripped purity scan, and `.gitignore` case behavior).
- **Gradle Build / Test / Lint / R8:** `NOT RUN` locally (no Gradle/SDK `37` locally; `git push` to trigger GitHub Actions CI is not yet authorized).
- **Physical Device (Gate B):** `NOT RUN` (`0` ADB devices attached).

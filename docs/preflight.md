# WPIOS Preflight & Toolchain Audit (`preflight-rea-audit`)

- **Module ID:** `preflight-rea-audit` (DAG Step 1, P0, High)
- **Workspace:** `C:\Users\KHOJO\ARGON\WPIOS`
- **Audit Date:** `2026-12-25 21:47:55 +07:00` (WIB)
- **Mode:** `EXTRA STRONG` (`code-line`, persona-neutral) | Domain Sensitivity: `HIGH`
- **Overall Gate Status:** `PREFLIGHT PASS (WITH GAPS DISCLOSED)` — Target APK matches `com.whatsapp` `2.27.1.71` (`270107149`); builds route to GitHub Actions CI; local method-level decompilation tools (`jadx`/`apktool`/`rea`) are absent; no Android device is attached (Gate B `PENDING DEVICE TEST`).

## 1. Local Toolchain Inventory (`VERIFIED`)

| Tool / Variable | Status | Observed Path / Version | Impact on Build / Audit |
|---|---|---|---|
| `java` / `javac` | Present | `C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot\bin\` (`OpenJDK 17.0.21.1`, `2026-11-17`) | Satisfies JDK `17` requirement |
| `keytool` / `jarsigner` | Present | Same JDK `17` bin | Available for cert checks |
| `JAVA_HOME` | Set | `C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot\` | Ready |
| `ANDROID_HOME` / `ANDROID_SDK_ROOT` | Unset | Empty env vars | Local SDK discovery relies on default path |
| Default Android SDK | Partial | `C:\Users\KHOJO\AppData\Local\Android\Sdk` (`platforms/android-35`, `build-tools/35.0.0`, `platform-tools`, `cmdline-tools/latest`) | Missing `android-37` & `build-tools 37.x` — confirms full **GitHub Actions CI** build strategy |
| SDK `aapt2.exe` / `apksigner.bat` / `dexdump.exe` | Present (not on `PATH`) | `Sdk\build-tools\35.0.0\` | Used directly for read-only APK manifest/cert inspection |
| SDK `adb.exe` | Present (not on `PATH`) | `Sdk\platform-tools\adb.exe` | Device check ran cleanly: **0 devices attached** |
| SDK `apkanalyzer.bat` / `lint.bat` / `sdkmanager.bat` | Present (not on `PATH`) | `Sdk\cmdline-tools\latest\bin\` | Available if ever needed |
| `gradle` | `MISSING` | Not on `PATH`; `%USERPROFILE%\.gradle` exists (no `wrapper/dists` listed) | Build & wrapper generation require CI or user-approved install |
| `jadx` / `apktool` / `rea` | `MISSING` | Not on `PATH` | Method-level decompilation NOT available without user-approved install |
| `gh` | `MISSING` | Not on `PATH` | Cannot inspect GitHub Actions runs via CLI |
| `git` | Present | `C:\Program Files\Git\cmd\git.exe` | Passive check complete |
| `python` | Present | `C:\Users\KHOJO\AppData\Local\Programs\Python\Python312\python.exe` (`3.12.10`) | Used for read-only ZIP/ELF/DEX structural inspection |
| `python3` | Stub | `C:\Users\KHOJO\AppData\Local\Microsoft\WindowsApps\python3.exe` | Prefer `python` on Windows |
| `node` / `npx` | Present | `C:\Program Files\nodejs\node.exe`, `npx.ps1` | Available if `npx rea-agents` is later approved |

## 2. Passive Git & Secret Hygiene Check (`VERIFIED` — Read-Only, No Mutations)

Per `preflight-rea-audit` rules, `.git` was inspected passively without modifying refs or working tree, and `.env` was **NOT read**.

- **Current branch:** `main`
- **Remote:** `origin` -> `https://github.com/shanunid/WPIOS.git`
- **HEAD:** `d921f3e` (`fix(lint): use apply() when publishing sync token to RemotePreferences`)
- **Recent history:** `396a840` (`v2.0.4`), `59e3583`, `0b492b9` (`v2.0.3`), `69eafba` (`v2.0.2`)
- **Tags:** none (`git tag -l` empty)
- **Working tree:** `127` pre-existing entries from `git status --short` = **`124` deleted (` D`) legacy tracked files** + **`3` untracked entries** (`.env`, `BLUEPRINT.md`, `SRC/`); `130` total after adding the `3` untracked `docs/*.md` files. Greenfield restart intentionally does NOT restore `HEAD`.
- **Sensitive/untracked root entries observed:** `.env` (`40` bytes — **NOT READ**), `BLUEPRINT.md` (`83,093` bytes), `SRC/` (read-only reference artifacts; MUST be gitignored and never committed)
- **Deferred git setup (for approval before `6.2 core-contract-ipc`):**
  1. `git tag legacy-v2.0.4 d921f3e` (preserves legacy commit without deleting history or force-pushing)
  2. `git checkout -b greenfield/main` (keeps working tree cleanly isolated on new branch)
  3. Add `.gitignore` covering `.env`, `.env.*`, `local.properties`, `keystore.properties`, `*.jks`, `*.keystore`, `google-services.json`, `SRC/`, `build/`, `.gradle/`

## 3. `SRC/` Artifact Verification & SHA-256 Digests (`VERIFIED`)

| File | Size (bytes) | SHA-256 | Role & Handling |
|---|---:|---|---|
| `SRC/WhatsApp.apk` | `176,820,766` | `66967B0D9BF6A065C1F095D29FAC5DA1010FEDA81740DB9578F0EA7E3C260892` | Official target binary (`com.whatsapp` `2.27.1.71`) |
| `SRC/MBWhatsApp_3.4.3_by_stefanoYG.apk` | `139,267,815` | `3F5811D8180D220A75467A2B7D8E57704644708EF0E85805ACC56ADE218F3BBB` | Risk/taxonomy reference only (zero code/assets copied) |
| `SRC/export-20261224-151111.jsonl` | `2,710` | `CBA56505DBC67F046B4E741747F733972405C98F5A5DA205DEDE1781B32825F5` | Historical 2-APK diagnostic regression log |
| `SRC/photo_6154201691927025611_y.jpg` | `64,988` | `B5DB2F1EF35161F0F2D4EFA87F2C2D13801C371966AB30A96790572D254A83E0` | Historical UI toast regression only; image NOT OCR-dumped or copied (PII protection) |

### 3.1 `WhatsApp.apk` Signing & Version Verification (`VERIFIED`)

- **Package / Version:** `com.whatsapp`, `versionName = "2.27.1.71"`, `versionCode = 270107149` — **EXACT MATCH** with blueprint target.
- **SDK:** `minSdkVersion = 23`, `targetSdkVersion = 37`, `compileSdkVersion = 37`, `platformBuildVersionName = 17`, `platformBuildVersionCode = 37`.
- **APK Signing Key Rotation (`apksigner verify --print-certs`):**
  - **API `33+` signer (`minSdkVersion=33..2147483647`):** `CN=WhatsApp LLC, O=WhatsApp LLC, L=Menlo Park, ST=California, C=US`
    - SHA-256: `fb920d381bee1b2093f27dc8f13d994da629dc91887d0529b35c9a2dc4f4a6c2`
    - SHA-1: `8b0debf9516af037c9be2f539584b97fe9781764`
  - **API `24–32` signer (`minSdkVersion=24..32`):** `CN=Brian Acton, OU=Engineering, O=WhatsApp Inc., L=Santa Clara, ST=California, C=US`
    - SHA-256: `3987d043d10aefaf5a8710b3671418fe57e0e19b653c9df82558feb5ffce5d44`
    - SHA-1: `38a0f7d505fe18fec64fbf343ecaaaf310dbd799`
  - **Impact on `core-contract-ipc` (`TargetVersion`):** Because `minSdk = 30`, devices on API `30–32` see the legacy `3987d043...` certificate while devices on API `33–37` see the rotated `fb920d38...` certificate. `TargetVersion` MUST verify against the API-appropriate signer in `signingInfo.signingCertificateHistory` (never hardcode only one cert digest without handling key rotation!).
- **apksigner warnings:** `META-INF/androidx.compose.ui_ui.version` and `META-INF/services/kotlinx.coroutines.CoroutineExceptionHandler` reported as unprotected by v1 JAR signature (normal for v2/v3-signed APKs; signature verification exited `0`).
- **ABIs & 16 KB ELF alignment:** `arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64` — `4` `.so` per ABI (`libSecureComponent.so`, `libs.so`, `libsuperpack.so`, `libunwindstack_binary.so`). All `4/4` `arm64-v8a` ELF64 binaries have `PT_LOAD p_align >= 16384`.

### 3.2 `MBWhatsApp_3.4.3_by_stefanoYG.apk` Risk Audit (`VERIFIED` — Taxonomy Only)

- **Package / Version:** `com.whatsamb` (repackaged clone), `versionName = "2.26.42.74"` (older base than `2.27.1.71`), `versionCode = 2147483647` (spoofed `Int.MAX_VALUE`).
- **SDK:** `minSdkVersion = 23`, `compileSdkVersion = 33`, `targetSdkVersion = 34` (lags Android `17` / `targetSdk 37`; note header `platformBuildVersionName='17'`, `platformBuildVersionCode='37'` mismatches `compileSdkVersion=33`), `extractNativeLibs = true`.
- **Signer:** `CN=stefanoYG, OU=MBMODS, O=MBMODS, L=Lima, ST=Lima, C=15112` (`META-INF/STEFANOYG.RSA`), SHA-256 `6cf29fbda8473fa5ee31b98b9f6d148db93d714d2c93c780ebd5978f2fa9dbce`.
- **Permission Delta vs Stock WA (`aapt2 dump permissions`):** Extra elevated/third-party permissions declared ONLY in `com.whatsamb`: `android.permission.MANAGE_EXTERNAL_STORAGE`, `android.permission.REQUEST_DELETE_PACKAGES`, `android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`, and Amazon Device Messaging (`com.amazon.device.messaging.permission.RECEIVE`, `com.whatsamb.permission.RECEIVE_ADM_MESSAGE`).
- **Native / Asset Footprint & Behavioral Taxonomy:** `18,951` entries, `15` DEX (`94,629,956` B), `2` ABIs only (`arm64-v8a`, `armeabi-v7a` — missing `x86`/`x86_64`), `6` `.so` per ABI (`6/6` `arm64-v8a` 16 KB ELF aligned) including closed-source injected `libmbmods.so` (`3,086,168` B), `liblitex.so` (`878,816` B), `libwasuperpack.so` (`17,536` B). `assets/` contains `3,656` entries (`assets/mbmods/` = `3,342` files) and `assets/api_key.txt` (existence only noted — **contents NOT read**). Manifest declares `9` injected `mbmods.*` activities (`MBPreferencesActivity`, `MBReplyActivity`, `MBTipActivity`, `MBTipsHelp`, `MBErrorActivity`, `ZoCroImActi`, `CustomWebViewActivity`, `MBSplitter`, `MBImagePicker` — taxonomy only; zero code/assets copied).
- **Security takeaway:** Validates WPIOS's core rationale — replacing opaque, repackaged, third-party-signed APKs containing unverified native binaries, `MANAGE_EXTERNAL_STORAGE`, `REQUEST_DELETE_PACKAGES`, custom `WebView`, and embedded API keys with transparent runtime hooks on untouched official `com.whatsapp`.

## 4. Historical Regression Lessons (`SRC/` Logs & Screenshot)

### 4.1 `SRC/export-20261224-151111.jsonl` (`VERIFIED`, Zero PII)

- Environment metadata: `appVersion=1.0.0-debug`, `buildType=debug`, controller log line `pkg=com.mbios.line.debug`, `deviceModel=24095PCADG`, `androidRelease=17`, `targetPackage=com.whatsapp`, `targetVersion=2.27.1.71`, legacy `modulePackage=com.mbios.line.module` (`moduleVersion=unknown`). Note: the JSONL file stores entries in **reverse chronological order** (newest line first).
- Regression sequence observed (chronological bottom-to-top):
  1. `SIGNATURE`: `companion module not installed pkg=com.mbios.line.module` — eliminated by WPIOS greenfield single-APK unified architecture (`com.mbios.line`); running `.debug` also reinforces the required `.debug` vs release scope coexistence warning.
  2. `ROOT`: `op=requestOptIn exitCode=0 durationMs=51`, followed by `op=isModuleEnabled exitCode=1 durationMs=30` (`ROOT_LSPOSED_CHECK_FAILED`) — controller must treat `XposedService` as primary health signal and never rely solely on fragile root-CLI probing.
  3. `UI` (onboarding gate bug): `onboarding completed` executed even though both `companion module not installed` and `ROOT_LSPOSED_CHECK_FAILED` had already fired — onboarding in `6.10` must fail-closed on missing module/framework status in `release` builds (debug bypass restricted to `debug`/`androidTest`).
  4. `APPLY`: `provider.call ok method=set_config durationMs=10` and `get_capabilities durationMs=0`, then `apply ack timeout durationMs=5025` (`CHANNEL_ACK_TIMEOUT`) — controller must send atomic `config_snapshot_json` via `RemotePreferences` and require a UID/nonce-verified back-channel ACK before marking toggles active (never optimistic green).

### 4.2 `SRC/photo_6154201691927025611_y.jpg` (Technical Lesson Only — Zero PII)

- Recorded from blueprint context (image intentionally NOT OCR-dumped or inspected for chat content): historical toast `WPIOS UI: nav not found (0/4)`.
- Required mitigation in `hook-runtime-core` & `ios-ui-engine`: bounded lifecycle-scoped retries inside `AnchorResolver`, single `MISSING` report via `HookHealthReporter`, zero toast spam, safe cosmetic disable.

## 5. Preliminary Dependency Compatibility Findings (`core-contract-ipc` Prep)

| Dependency | Current Evidence | Tag | Action Required in `6.2 core-contract-ipc` |
|---|---|---|---|
| `io.github.libxposed:api:102.0.0` (`compileOnly`) | Confirmed Maven coordinates; `XposedModule` uses parameterless `public <init>()` (initialize in `onModuleLoaded`, NOT constructor); README cites `-dontwarn io.github.libxposed.annotation.**`, `-adaptresourcefilecontents META-INF/xposed/java_init.list`, `-keep,allowoptimization,allowobfuscation public class * extends io.github.libxposed.api.XposedModule { public <init>(); }` | `VERIFIED` (docs) / `UNVERIFIED` (AAR `minSdk` & CI R8 warning) | Verify exact AAR `minSdk` & whether `-dontwarn` is actually triggered on CI |
| `io.github.libxposed:service:102.0.1` (`implementation`) | Confirmed Maven coordinates (`RemotePreferences`, `XposedService`) | `VERIFIED` (docs) | Pin in `libs.versions.toml` and verify in CI |
| `com.github.topjohnwu.libsu:{core,service,nio}:6.0.0` | Confirmed JitPack coordinates (`6.0.0`) | `VERIFIED` (search) / `UNVERIFIED` (CI resolve) | Pin `core` only unless `service`/`nio` is actually needed (Ponytail minimalism) |
| AGP / Gradle wrapper / Kotlin / KSP / `compose-bom` / `work-runtime-ktx` | Web verification (`2026-12-25`) shows `compose-bom:2026.08.00` (`1.12`) needs **AGP `9.1.1+`/`9.2.0+` + Gradle `9.x` + `compileSdk 37`**, and `compose-bom:2026.11.01`/`2026.12.00` (`1.13.x`, Material 3 `1.5.0`, **M2 deprecated**) requires **Kotlin `2.2+` + AGP `9.x` + Gradle `9.x` + `compileSdk 37.1` (`release(37) { minorApiLevel = 1 }`)** — AGP `8.x` fails `checkDebugAarMetadata`! | `VERIFIED` (web docs) / `UNVERIFIED` (CI resolver) | In `6.2`, pin **AGP `9.x` + Gradle `9.x` + Kotlin `2.2+`** and either target `compileSdk 37.1` (for `compose-bom:2026.11.01`/`2026.12.00`, Material 3 only) or pin an earlier `compileSdk 37.0`-compatible Compose BOM; verify exact `work-runtime-ktx` & KSP versions in CI |
| Theme Catalog HTTP client & Ed25519 lib | Remote theme catalog server is **DISABLED / DEFERRED** by user decision | `ASSUMED` (deferred) | Omit active HTTP client from `:theme-catalog` and do NOT add `INTERNET` permission for theme catalog |

## 6. Fact Ledger Delta (5 Groups)

- **Stated:** `com.mbios.line`, `minSdk 30`, `targetSdk 37`, `libxposed 102`, remote theme server disabled, full GitHub Actions CI, greenfield Option B, `@shanun_id`, Telegram group, read-only `SRC/`, passive `.git` during `6.1`.
- **Verified:** Exact SHA-256 digests for all 4 `SRC/` files; `WhatsApp.apk` `2.27.1.71` / `270107149` / `targetSdk 37` / rotated dual-cert lineage (`fb920d38...` API 33+, `3987d043...` API 24–32); `res/l49.xml` (`networkSecurityConfig`, permissive `base-config` vs pinned WA domains); `17,070` flat obfuscated `res/` entries + `82` settings activities + `3` exported sticker providers (zero manifest perms) + `AppIcon01..14` + `VoiceFGService` (`0x000000e4`); `MBWhatsApp` `com.whatsamb` `2.26.42.74` / spoofed `2147483647` / `MANAGE_EXTERNAL_STORAGE` + `REQUEST_DELETE_PACKAGES` + ADM perms / `libmbmods.so` / `9` `mbmods.*` activities / `assets/api_key.txt` presence; `16` DEX + `assets/compressed/*` Superpack (`62` `.spo` + `emojis.oba`) + `4/4` 16 KB ELF alignment; `play-services-cronet` `18.0.1`, `integrity` `1.4.0`, `play-services-wearable` `18.1.0`, `compose.ui` `1.10.6`; DEX string-table proof that `frida`/`xposed`/`linjector` hits are false positives; `124` deleted + `3` untracked pre-existing git entries; `compose-bom:2026.11.01`/`2026.12.00` require **AGP `9.x` / Gradle `9.x` / Kotlin `2.2+` / `compileSdk 37.1`**; `0` attached ADB devices; missing `gradle`/`jadx`/`apktool`/`rea`/`gh`/`android-37`.
- **Assumed:** `autoHotReload=false` during P0–P2; `legacy-v2.0.4` archive tag + `greenfield/main` branch when user approves `6.2`.
- **Unknown:** Method-level obfuscated hook signatures inside `WhatsApp.apk` (needs `jadx`/`apktool`/`rea` or targeted `dexdump` inspection); exact CI-resolved AGP/Gradle/Kotlin/Compose BOM/`libxposed:102` AAR `minSdk`; server-side `ABProps` flags & live device behavior on rooted Android `17` (`24095PCADG`).
- **Conflict:** None blocking `6.1`. Note `WhatsApp.apk` uses `minSdkVersion=23` and dual key-rotation lineage — WPIOS's `minSdk 30` cleanly spans BOTH signer epochs (`30–32` legacy cert vs `33–37` rotated cert), so `TargetVersion` must handle both rather than a single hardcoded hash.

## 7. Next-Step Decisions Needed Before `6.2 core-contract-ipc`

1. **Git archive setup:** Confirm running `git tag legacy-v2.0.4 d921f3e` + `git checkout -b greenfield/main` (non-destructive, no force-push, no push to `origin`).
2. **Method-level RE tooling:** Choose (A) proceed with `6.2 core-contract-ipc` using verified manifest/class descriptors now and keep obfuscated hook anchors marked `MISSING/UNVERIFIED` until `jadx`/`rea` is installed, OR (B) authorize installing `jadx`/`apktool` (or running `npx rea-agents`) locally to extract obfuscated method signatures for `hook-runtime-core` (`6.3+`).
3. **CI scaffold & `CHANGE MAP`:** Approve creating the 5-module greenfield Gradle project + `.github/workflows/ci.yml` (`>3` files), plus whether/when to push `greenfield/main` to `origin` (`https://github.com/shanunid/WPIOS.git`) to run GitHub Actions CI.

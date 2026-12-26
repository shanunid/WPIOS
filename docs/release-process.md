# WPIOS Release Process (`docs/release-process.md`)

- **Package:** `com.mbios.line` (debug: `com.mbios.line.debug`)
- **Build & Signing Path:** Full GitHub Actions CI ([`.github/workflows/release.yml`](../.github/workflows/release.yml)). Never commit keystores, `keystore.properties`, `.env*`, or `SRC/` artifacts.

## 1. Release Keystore Generation (Run Offline by Maintainer)

Generate a dedicated PKCS12 keystore **outside** the repository folder and store a secure offline backup:

```bash
keytool -genkeypair -v \
  -storetype PKCS12 \
  -keystore ~/keys/wpios-release.jks \
  -alias wpios-release \
  -keyalg RSA \
  -keysize 4096 \
  -validity 3650
```

Encode to base64 without line wraps for GitHub Actions secret storage (`RELEASE_KEYSTORE_BASE64`):

```bash
base64 -w 0 ~/keys/wpios-release.jks
```

## 2. GitHub Repository Secrets (Names Only)

Configure under **Settings -> Secrets and variables -> Actions**:
- `RELEASE_KEYSTORE_BASE64` — base64-encoded keystore binary
- `RELEASE_KEYSTORE_PASSWORD` — keystore password
- `RELEASE_KEY_ALIAS` — key alias (e.g. `wpios-release`)
- `RELEASE_KEY_PASSWORD` — private key password

`release.yml` writes the decoded keystore strictly into `${RUNNER_TEMP}/wpios-release.jks` and deletes it inside an `if: always()` cleanup step.

## 3. Release Workflow

1. Confirm **Gate A** is green on `ci.yml` (`verifyHookEnginePurity`, all 5 module unit tests, all 4 Android module lint checks with `MissingTranslation` as error, `assembleDebug`, and unsigned R8 `assembleRelease`).
2. Confirm no secrets, `SRC/`, or unverified obfuscated WhatsApp symbols are tracked in git.
3. Bump `versionCode` and `versionName` in `app/build.gradle.kts` (`defaultConfig`).
4. Push a version tag (e.g. `git tag v0.1.0 && git push origin v0.1.0`) **only after explicit user approval**.
5. `release.yml` runs the full verification gate, builds the signed R8-minified APK (`minifyEnabled = true`, `isShrinkResources = true`), verifies signatures with `apksigner verify --verbose`, computes `SHA256SUMS.txt`, uploads artifacts, and creates a **draft** GitHub Release.
6. Complete **Gate B** checklist in [`docs/testing.md`](testing.md) on rooted Android `17` (`com.whatsapp` `2.27.1.71`, secondary account) before publishing the draft release.

## 4. Checksum Verification (End Users & Reviewers)

```bash
sha256sum -c SHA256SUMS.txt
```

## 5. Emergency Rollback & Safe-Mode Policy

- `META-INF/xposed/module.prop` ships with `autoHotReload=false` and `exceptionMode=protective`.
- `BootLoopGuard` automatically latches safe mode after `>= 3` hook crashes within `30s`, disabling non-core hooks without deleting WhatsApp data.
- `TargetVersion` fails closed across all hooks on any `com.whatsapp` `versionName`, `longVersionCode`, or API-epoch certificate mismatch.
- Never install both `com.mbios.line` and `com.mbios.line.debug` in Xposed scope simultaneously.
- To roll back immediately: toggle Master Switch OFF in controller (or disable module in Vector/LSPosed) and force-stop `com.whatsapp`.

## 6. Deferred Features Notice

- Remote theme catalog server (`server-contract/`) remains **disabled / deferred**. Do not populate `[THEME_CATALOG_BASE_URL]`, `[CATALOG_SIGNING_PUBKEY_ED25519]`, or add `INTERNET` permission without explicit approval and completing CT/Ed25519/SSRF implementation + review.

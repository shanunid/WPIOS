# Release Process

## Role Separation (CI/CD)

The GitHub Actions pipeline mirrors the strict job-isolation pattern:
- `.github/workflows/ci.yml`: runs on `main` pushes and pull requests with zero signing secrets and no publish token. Jobs: `qa` (`lintDebug` + `testDebugUnitTest`) and `build-debug` (`assembleDebug` + upload `debug-apk`).
- `.github/workflows/release.yml`: triggered on tag `v*` or `workflow_dispatch` (`version`, `channel: stable|beta`).
  - `build` job: `permissions: contents: read`. Holds only signing secrets (`RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`). Restores keystore under `umask 077`, builds release APK, zipaligns, signs v1+v2+v3 with `apksigner`, verifies with `apksigner verify --verbose`, uploads `release-apk` artifact, wipes signing material (`if: always()`).
  - `publish` job: `permissions: contents: write`. Runs zero Gradle or repo scripts. Downloads `release-apk`, verifies file presence/non-zero size, publishes via `softprops/action-gh-release@v3` using `RELEASE_PUSH_TOKEN`.

## Required Repository Secrets

| Secret | Used In | Purpose |
|---|---|---|
| `RELEASE_KEYSTORE_BASE64` | `release.yml` (`build`) | Base64-encoded release `.jks` keystore |
| `RELEASE_STORE_PASSWORD` | `release.yml` (`build`) | Keystore password |
| `RELEASE_KEY_ALIAS` | `release.yml` (`build`) | Signing key alias |
| `RELEASE_KEY_PASSWORD` | `release.yml` (`build`) | Signing key password |
| `RELEASE_PUSH_TOKEN` | `release.yml` (`publish`) | Token for creating GitHub Releases |

Never commit `*.jks`, `*.keystore`, or `keystore.properties`. Verify with:

```bash
git log --all -- '*.jks' 'keystore.properties'
```

## Cutting a Release

1. Confirm `gradle/wrapper/gradle-wrapper.jar` is committed (`Gradle 8.9`).
2. Bump `versionName` and `versionCode` in `app/build.gradle.kts`.
3. Update `CHANGELOG.md`.
4. Commit cleanly, tag `vX.Y.Z`, and push the tag (or trigger `workflow_dispatch` with `version` and `channel`).
5. Wait for `release.yml` `build` and `publish` jobs to finish.

## Verification Checklist

- Download `mbios-line-controller-release.apk` and `SHA256SUMS.txt` from the GitHub Release.
- Verify checksum (`sha256sum -c SHA256SUMS.txt`).
- Verify APK signatures:
  ```bash
  apksigner verify --verbose mbios-line-controller-release.apk
  ```
  Confirm v1, v2, and v3 signatures are all `true`.
- Confirm installation and target-version matching against `com.whatsamb` (`2.26.42.74`).
- If a release is broken: yank the GitHub Release, revert the commit, and re-tag with an incremented patch version (`vX.Y.(Z+1)`). Never overwrite an existing tag.

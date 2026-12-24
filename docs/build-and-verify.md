# Build and Verify

## Build

Builds run on GitHub Actions (`.github/workflows/ci.yml`): lint, unit tests,
and a debug APK artifact. A local Gradle build is not required.

## What CI green does and does not prove

CI green proves the code compiles, lint is clean, and unit tests pass.
It does **not** prove any hook works inside WhatsApp. Feature status is
only verified on a real device.

## Device verification target

- WhatsApp `com.whatsapp` 2.27.1.71 (versionCode 270107149)
- Vector (JingMatrix), latest CI build — libxposed API 102, hot reload
- Module declaration: `minApiVersion=101`, `targetApiVersion=102`,
  `autoHotReload=true`, scope `com.whatsapp`

## Verification checklist per change

1. Install the debug APK artifact from the CI run.
2. Enable the module in Vector with scope `com.whatsapp` only.
3. Force-stop WhatsApp once after first install; later iterations may use
   hot reload, but injected views from the previous generation must be
   removed in `onHotReloading()` to avoid duplicates.
4. Confirm the changed behaviour on screen and in the module log.
5. Confirm fail-open: disabling the feature (or the master switch) returns
   WhatsApp to stock behaviour without a force-stop loop.

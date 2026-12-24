# Instrumented Tests (Out of Scope)

Android instrumented tests (`src/androidTest/`) are intentionally omitted for this deliverable because:

1. End-to-end provider, signature-permission, `BOOT_COMPLETED`, and LSPosed hook checks require a physical rooted device running Android 8-15 with `org.lsposed.manager` and `com.whatsamb` (`2.26.42.74`) installed.
2. No emulator, device, or Android SDK/Gradle toolchain was attached during generation.

See [docs/testing.md](../../docs/testing.md) for the exact matrix of unit tests included under `src/test/` and the recommended instrumented test suite to run on hardware.

# Instrumented Tests (Out of Scope)

Android instrumented tests (`src/androidTest/`) are intentionally omitted for this deliverable because:

1. End-to-end provider, signature-permission, `BOOT_COMPLETED`, and LSPosed hook checks require a physical rooted device running Android 8-17 with `org.lsposed.manager` and stock WhatsApp `com.whatsapp` (`2.27.1.71`) installed.
2. No emulator, device, or Android SDK/Gradle toolchain was attached during generation.

See [docs/testing.md](../../docs/testing.md) for the exact matrix of unit tests included under `src/test/` and the recommended instrumented test suite to run on hardware.

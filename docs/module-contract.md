# Companion Module Contract

This document defines what the separate LSPosed companion module (`ProviderContract.MODULE_PACKAGE = "com.mbios.line.module"`) must implement to pair with the controller APK (`com.mbios.line`).

## 1. Identity & Signing

- Package name: `com.mbios.line.module`.
- Must be signed with the **exact same release keystore** as `com.mbios.line`.
- If signed with a different key:
  - Android refuses `READ_MODULE_CONFIG` / `WRITE_MODULE_CONFIG` grants.
  - `SignatureVerifier.verifyModuleSignature()` returns `SignatureStatus.MISMATCH` (`module_signature_mismatch`) and emits `SIGNATURE_MODULE_MISMATCH`.
  - Controller provider calls throw `SecurityException` (`CHANNEL_PROVIDER_SECURITY`), switch to fallback file mode, and surface the mismatch card on Home and About.

## 2. Required Manifest Declarations

```xml
<uses-permission android:name="com.mbios.line.permission.READ_MODULE_CONFIG" />
<uses-permission android:name="com.mbios.line.permission.WRITE_MODULE_CONFIG" />

<queries>
    <package android:name="com.mbios.line" />
    <package android:name="com.whatsapp" />
</queries>
```

The module must also register an exported receiver for `com.mbios.line.action.CONFIG_UPDATED` protected by `com.mbios.line.permission.READ_MODULE_CONFIG`.

## 3. Reading Configuration

1. On `Application.onCreate` inside `com.whatsapp` (stock WhatsApp target) and whenever `ACTION_CONFIG_UPDATED` arrives:
   - Query `content://com.mbios.line.config/config` (columns `json`, `schema_version`).
   - If `schema_version` does not equal the module's supported schema version (`3`), refuse to apply and emit `ACTION_MODULE_STATE` with `EXTRA_STATE = "unsupported"` and `EXTRA_REASON = "schema_mismatch:<remote>"`.
   - If the provider is unreachable, read fallback XML/JSON at `/data/data/com.mbios.line.module/shared_prefs/module_config.xml`.
2. Deserialize defensively with `ignoreUnknownKeys = true` and explicit defaults for missing/null fields.

## 4. Reporting State & Hot-Reload Capability

- Echo `EXTRA_CORRELATION_ID` in every `ACTION_MODULE_STATE` broadcast targeting `com.mbios.line` with permission `com.mbios.line.permission.WRITE_MODULE_CONFIG`.
- Allowed `EXTRA_STATE` values:
  - `applied` — all updated fields are active immediately.
  - `restart_required` — config saved; `com.whatsapp` process restart required.
  - `unsupported` — schema version or target build capability mismatch.
  - `error` — runtime error; include redacted summary in `EXTRA_REASON`.
- Expose `call("get_capabilities")` returning `{ "hotReload": true|false }`. The controller trusts this assertion rather than guessing restart requirements.

## 5. Debug-Only Test Harness

In `debug` builds, `app/src/debug/java/com/mbios/line/debug/DebugStubModuleReceiver.kt` simulates the module's receiver: it receives `ACTION_CONFIG_UPDATED`, queries `ConfigProvider`, validates schema version `3`, and replies with `ACTION_MODULE_STATE` carrying the echoed `correlationId`. It is excluded from `release` builds.

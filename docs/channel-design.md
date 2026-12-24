# Channel Design

## 1. Authorities, URIs, and Permissions

| Item | Release Value | Debug Value |
|---|---|---|
| Controller provider authority | `com.mbios.line.config` | `com.mbios.line.debug.config` |
| Provider URI | `content://com.mbios.line.config/config` | `content://com.mbios.line.debug.config/config` |
| Module state authority (optional reverse direction) | `com.mbios.line.module.state` | `com.mbios.line.module.state` |
| Read permission (`protectionLevel="signature"`) | `com.mbios.line.permission.READ_MODULE_CONFIG` | same |
| Write permission (`protectionLevel="signature"`) | `com.mbios.line.permission.WRITE_MODULE_CONFIG` | same |

Using `${applicationId}.config` avoids `INSTALL_FAILED_CONFLICTING_PROVIDER` when debug and release variants install side by side. Note that both APKs sharing the same signature permission name must be signed with the same key when installed together for cross-APK grants to succeed.

## 2. ContentProvider Interface (`ConfigProvider`)

- `query(uri, ...)`: returns a single `MatrixCursor` row with columns:
  - `json` (`String`): serialized `ConfigSchema` JSON document.
  - `schema_version` (`Int`): current monotonic schema version (`3`).
- `call("get_schema_version")`: returns `Bundle { "version": 3 }`.
- `call("set_config", json, extras)`: validates and migrates JSON if older, persists atomically to `applied_config.json`, broadcasts `ACTION_CONFIG_UPDATED` explicitly to `com.mbios.line.module`, and returns `Bundle { "ok": true }` or `{ "ok": false, "error": "<reason>" }`.
- `call("get_module_state")`: returns `Bundle { "state": "<lastState>", "reason": "<lastReason>" }`.
- `call("get_capabilities")`: returns `Bundle { "hotReload": <bool> }`.

The companion module may mirror this exact provider pattern at authority `com.mbios.line.module.state` for pull-based state queries.

## 3. Broadcast Shapes

### Controller -> Module: `com.mbios.line.action.CONFIG_UPDATED`
Explicit package-scoped intent targeting `ProviderContract.MODULE_PACKAGE` (`com.mbios.line.module`), guarded by `PERMISSION_READ_CONFIG`:
- `com.mbios.line.extra.SCHEMA_VERSION` (`Int`)
- `com.mbios.line.extra.CORRELATION_ID` (`String`, UUID)

### Module -> Controller: `com.mbios.line.action.MODULE_STATE`
Explicit package-scoped intent targeting the controller package, guarded by `PERMISSION_WRITE_CONFIG`:
- `com.mbios.line.extra.STATE` (`String`): one of `applied`, `unsupported`, `restart_required`, `error`.
- `com.mbios.line.extra.REASON` (`String?`): optional diagnostic reason (recorded in `AppLog` `throwableSummary`, redacted).
- `com.mbios.line.extra.CORRELATION_ID` (`String`): echoed verbatim from `ACTION_CONFIG_UPDATED`.

## 4. Correlation ID & Timeout Flow

1. Controller creates `correlationId = UUID.randomUUID().toString()`.
2. Writes `filesDir/pending_apply.json`: `{"correlationId":"...","startedAtMillis":...,"resumedOnce":false}`.
3. Calls `provider.call("set_config", json, extras)` once.
4. Queries `get_capabilities` for `hotReload`.
5. Awaits matching `ACTION_MODULE_STATE` via `ModuleStateHub` with `withTimeoutOrNull(5_000L)`.
6. On ack: removes `pending_apply.json`, logs `INFO APPLY` with state and duration (or `ERROR APPLY` with `CHANNEL_ACK_UNSUPPORTED` / `CHANNEL_PROVIDER_REMOTE`).
7. On timeout: keeps `pending_apply.json`, sets `ApplyState.Pending(correlationId)`, logs `ERROR APPLY` with `CHANNEL_ACK_TIMEOUT`.
8. On next launch: resumes once (`resumedOnce = true`); a second timeout deletes the marker and sets `ApplyState.Failed(CHANNEL_ACK_TIMEOUT)`.

## 5. Explicit Fallback Channel

Trigger condition: `provider.call("set_config", ...)` throws `SecurityException` (`CHANNEL_PROVIDER_SECURITY`), throws `RemoteException` (`CHANNEL_PROVIDER_REMOTE`), or returns `null` / `{ok: false}` (`CHANNEL_PROVIDER_NULL`). No retry loop runs on the provider channel.

Steps:
1. Controller writes config JSON atomically to `filesDir/module_config.json`.
2. If `RootBridge` is opted in, runs:

```sh
mkdir -p '/data/data/com.mbios.line.module/shared_prefs' && \
cp '/data/user/0/com.mbios.line/files/module_config.json' '/data/data/com.mbios.line.module/shared_prefs/module_config.xml' && \
chmod 0660 '/data/data/com.mbios.line.module/shared_prefs/module_config.xml' && \
(restorecon '/data/data/com.mbios.line.module/shared_prefs/module_config.xml' || chcon u:object_r:app_data_file:s0 '/data/data/com.mbios.line.module/shared_prefs/module_config.xml')
```

3. Channel transitions (`provider -> fallback_file -> fallback_root` or recovery back to `provider`) are logged under `LogTag.CHANNEL` with the transition reason and displayed in Home, Tools, and About.
4. Exact error codes and operator remedies are listed in [error-codes.md](error-codes.md).

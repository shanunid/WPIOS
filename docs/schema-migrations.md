# Schema Versioning & Migrations

`ConfigSchema.kt` uses a monotonic integer `schemaVersion` starting at `1`. The current schema version is **`3`**.

## Compatibility Policy

- Missing or `null` fields always deserialize to explicit defaults (`ignoreUnknownKeys = true`, `coerceInputValues = true`, `encodeDefaults = true`).
- `ConfigSchema.default()` is strictly deterministic (no timestamps, no random IDs).
- On controller <-> module schema version mismatch: controller refuses to apply and emits `CHANNEL_SCHEMA_MISMATCH`; module refuses to read and reports `unsupported` via `ACTION_MODULE_STATE`.
- Unsupported `fromVersion` values (`< 1` or `> 3`) emit `CONFIG_MIGRATE_ERROR` and throw `ConfigMigrationException`.

## Migration Table (`1 -> 2 -> 3`)

| Transition | Changes Applied | Default Behavior for New Fields |
|---|---|---|
| `1 -> 2` | Adds `interface.editedMessageStylingEnabled`, `interface.editedMessageStyleVariant`, `interface.perContactNotificationEnabled`, `interface.perContactNotifications`; adds `privacy.hideMediaFilter`; adds `messaging.autoReplyContacts`, `autoReplyGroups`, `autoReplyUnknown`. | Booleans default `false`, variant `"subtle"`, lists empty, media filter enables images/videos/gifs (`true`) and keeps audio/documents (`false`). |
| `2 -> 3` | Adds `interface.profilePictureSource`, `interface.statusViewBlurIntensity`; replaces legacy `privacy.hideBlueTick` boolean with independent `hideBlueTickContacts`, `hideBlueTickGroups`, `hideBlueTickBroadcasts`; adds `privacy.perContactOnlineOverrideEnabled`, `perContactOnlineOverrides`; adds `account` section (`dualWhatsappEnabled`, `secondaryAccountPaired`, `antiBanEnabled`, `whoBlockedMeEnabled`, `unlimitedChatsEnabled`); adds `plumbing` defaults (`autoApplyOnBoot`, `preferHotReload`, `reduceMotion`). | `profilePictureSource = "default"`, `statusViewBlurIntensity = 40`, `antiBanEnabled = true`, `autoApplyOnBoot = true`, `preferHotReload = true`, `reduceMotion = false`. |

## Worked Example (`v1 -> v3`)

Input (`v1`):

```json
{
  "schemaVersion": 1,
  "masterEnabled": true,
  "privacy": { "hideBlueTick": true }
}
```

After `ConfigMigration.migrateV1ToV2(input)`:
- `schemaVersion` becomes `2`.
- `interface.editedMessageStyleVariant = "subtle"` and `interface.perContactNotifications = []` are added.
- `privacy.hideMediaFilter` is populated with `{images: true, videos: true, gifs: true, audio: false, documents: false}`.
- `messaging.autoReplyContacts`, `autoReplyGroups`, and `autoReplyUnknown` are initialized disabled.

After `ConfigMigration.migrateV2ToV3(v2)`:
- `schemaVersion` becomes `3`.
- Legacy `privacy.hideBlueTick: true` is removed and expanded into `hideBlueTickContacts: true`, `hideBlueTickGroups: true`, and `hideBlueTickBroadcasts: true`.
- `interface.profilePictureSource = "default"` and `interface.statusViewBlurIntensity = 40` are added.
- `account.antiBanEnabled = true` and `plumbing.autoApplyOnBoot = true` are added.

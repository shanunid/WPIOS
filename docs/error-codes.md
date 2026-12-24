# Error Codes

Every failure path emits one of these stable codes (`com.mbios.line.core.ErrorCodes`) in `AppLog` entries, Home error cards, snackbars, and `LogViewerScreen` filters. Referenced by [architecture.md](architecture.md) and [channel-design.md](channel-design.md).

| Code | Tag | Level | When emitted | Suggested operator action |
|---|---|---|---|---|
| `CHANNEL_PROVIDER_SECURITY` | `CHANNEL` | `ERROR` | `provider.call(...)` threw `SecurityException` | Install ulang module dengan signing key yang sama dengan controller |
| `CHANNEL_PROVIDER_REMOTE` | `CHANNEL` | `ERROR` | `provider.call(...)` threw `RemoteException` or module returned `state=error` | Cek crash log module dan pastikan module tidak force-closed oleh sistem |
| `CHANNEL_PROVIDER_NULL` | `CHANNEL` | `WARN` | `provider.call(...)` returned `null` or `{ok: false}` | Pastikan authority provider terpasang dan `ConfigProvider` merespons normal |
| `CHANNEL_FALLBACK_FILE_WRITE` | `CHANNEL` | `ERROR` | Writing `filesDir/module_config.json` failed | Periksa sisa penyimpanan internal dan izin app-private storage |
| `CHANNEL_FALLBACK_ROOT_COPY` | `CHANNEL` | `ERROR` | Root copy to `/data/data/com.mbios.line.module/shared_prefs/module_config.xml` failed | Pastikan akses root aktif, folder data module ada, dan SELinux tidak menolak copy |
| `CHANNEL_ACK_TIMEOUT` | `APPLY` | `ERROR` | No matching `ACTION_MODULE_STATE` arrived within 5 s | Buka LSPosed, pastikan scope `com.whatsapp` aktif, lalu cek log module |
| `CHANNEL_ACK_UNSUPPORTED` | `APPLY` | `ERROR` | Module replied `EXTRA_STATE=unsupported` or invalid state | Samakan versi schema dan pastikan build module mendukung `2.27.1.71` |
| `CHANNEL_SCHEMA_MISMATCH` | `CHANNEL` | `ERROR` | Controller schema version differs from module `get_schema_version` | Update controller atau module ke schema version yang sama (`3`) |
| `SIGNATURE_MODULE_MISMATCH` | `SIGNATURE` | `ERROR` | Companion module certificate SHA-256 differs from controller | Install ulang module dengan signing key yang sama |
| `VERSION_TARGET_MISMATCH` | `VERSION` | `ERROR` | Installed `com.whatsapp` version differs from `TARGET_VERSION` (`2.27.1.71`) | Cek versi target di About dan pasang build WhatsApp yang didukung |
| `VERSION_TARGET_NOT_INSTALLED` | `VERSION` | `ERROR` | `com.whatsapp` is not installed | Pasang APK WhatsApp (`com.whatsapp` `2.27.1.71`) di perangkat |
| `VERSION_TARGET_UNREADABLE` | `VERSION` | `ERROR` | `PackageManager` failed to read target version | Periksa blok `<queries>` dan coba Refresh di Tools -> Channel Health |
| `ROOT_NOT_OPTED_IN` | `ROOT` | `ERROR` | Internal guard blocked a root call without user opt-in | Selesaikan verifikasi root wajib di onboarding atau berikan izin di Magisk/KernelSU/APatch |
| `ROOT_SHELL_UNAVAILABLE` | `ROOT` | `ERROR` | `Shell.getShell()` returned unavailable or non-root | Pastikan Magisk/KernelSU/APatch aktif dan izin superuser diberikan ke WPIOS |
| `ROOT_LSPOSED_CHECK_FAILED` | `ROOT` | `ERROR` | `dumpsys` or LSPosed check parsing failed | Verifikasi instalasi Zygisk/LSPosed dan cek `dumpsys package com.mbios.line.module` |
| `ROOT_FORCE_STOP_FAILED` | `ROOT` | `ERROR` | `am force-stop com.whatsapp` returned non-zero | Hentikan `com.whatsapp` secara manual dari App Info Android |
| `CONFIG_PARSE_ERROR` | `CONFIG` | `ERROR` | Config or backup JSON failed validation/deserialization | Periksa validitas JSON atau impor file cadangan versi yang valid |
| `CONFIG_MIGRATE_ERROR` | `CONFIG` | `ERROR` | Schema migration requested from unsupported `fromVersion` | Ekspor ulang config dari versi schema `1`, `2`, atau `3` yang didukung |
| `BOOT_MODULE_DISABLED_IN_LSPOSED` | `BOOT` | `WARN` | `BOOT_COMPLETED` skipped apply because module was disabled in LSPosed | Aktifkan module di LSPosed Manager untuk scope `com.whatsapp` lalu reboot/apply |
| `ONBOARDING_ROOT_DENIED` | `ROOT` | `WARN` | User denied or dismissed the root manager prompt during onboarding | Buka Magisk/KernelSU/APatch, izinkan WPIOS, lalu tekan Cek ulang akses root |

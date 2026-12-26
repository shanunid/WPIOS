package com.mbios.line.contract

import kotlinx.serialization.Serializable

@Serializable
enum class ErrorCode(val isRetryable: Boolean = false) {
    VERSION_MISMATCH(false),
    CERT_MISMATCH(false),
    IPC_SERVICE_UNAVAILABLE(true),
    IPC_REMOTE_PREFS_UNAVAILABLE(true),
    CHANNEL_ACK_TIMEOUT(true),
    CHANNEL_ACK_INVALID_CALLER(false),
    CHANNEL_ACK_REPLAY(false),
    CHANNEL_ACK_HASH_MISMATCH(true),
    SNAPSHOT_PARSE_ERROR(false),
    SNAPSHOT_HASH_MISMATCH(false),
    SNAPSHOT_REVISION_REGRESSION(false),
    SNAPSHOT_SCHEMA_UNSUPPORTED(false),
    SNAPSHOT_OVERSIZED(false),
    ROOT_NOT_GRANTED(false),
    ROOT_LSPOSED_CHECK_FAILED(true),
    FORCE_STOP_CONFIRMATION_REQUIRED(false),
    FORCE_STOP_INVALID_USER(false),
    FORCE_STOP_FAILED(true),
    HOOK_ANCHOR_MISSING(false),
    HOOK_ANCHOR_DEGRADED(false),
    HOOK_SAFE_MODE_ACTIVE(false),
    HOOK_EXCEPTION(true),
    THEME_MANIFEST_INVALID(false),
    THEME_ASSET_REJECTED(false),
    THEME_ZIP_SLIP(false),
    THEME_ZIP_BOMB(false),
    THEME_SIGNATURE_INVALID(false),
    THEME_REMOTE_DISABLED(false),
    VALIDATION_ERROR(false),
    STORAGE_ERROR(true),
}

package com.mbios.line.ui.strings

import androidx.annotation.StringRes
import com.mbios.line.R
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.FailurePolicy
import com.mbios.line.contract.FeasibilityClass
import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.HookStatus

object StringLookups {
    @StringRes
    fun featureTitle(id: FeatureId): Int = when (id.number) {
        1 -> R.string.feat_01_title
        2 -> R.string.feat_02_title
        3 -> R.string.feat_03_title
        4 -> R.string.feat_04_title
        5 -> R.string.feat_05_title
        6 -> R.string.feat_06_title
        7 -> R.string.feat_07_title
        8 -> R.string.feat_08_title
        9 -> R.string.feat_09_title
        10 -> R.string.feat_10_title
        11 -> R.string.feat_11_title
        12 -> R.string.feat_12_title
        13 -> R.string.feat_13_title
        14 -> R.string.feat_14_title
        15 -> R.string.feat_15_title
        16 -> R.string.feat_16_title
        17 -> R.string.feat_17_title
        18 -> R.string.feat_18_title
        19 -> R.string.feat_19_title
        20 -> R.string.feat_20_title
        21 -> R.string.feat_21_title
        22 -> R.string.feat_22_title
        23 -> R.string.feat_23_title
        24 -> R.string.feat_24_title
        25 -> R.string.feat_25_title
        26 -> R.string.feat_26_title
        27 -> R.string.feat_27_title
        28 -> R.string.feat_28_title
        29 -> R.string.feat_29_title
        30 -> R.string.feat_30_title
        31 -> R.string.feat_31_title
        32 -> R.string.feat_32_title
        33 -> R.string.feat_33_title
        34 -> R.string.feat_34_title
        35 -> R.string.feat_35_title
        36 -> R.string.feat_36_title
        37 -> R.string.feat_37_title
        38 -> R.string.feat_38_title
        else -> R.string.feat_39_title
    }

    @StringRes
    fun featureDesc(id: FeatureId): Int = when (id.number) {
        1 -> R.string.feat_01_desc
        2 -> R.string.feat_02_desc
        3 -> R.string.feat_03_desc
        4 -> R.string.feat_04_desc
        5 -> R.string.feat_05_desc
        6 -> R.string.feat_06_desc
        7 -> R.string.feat_07_desc
        8 -> R.string.feat_08_desc
        9 -> R.string.feat_09_desc
        10 -> R.string.feat_10_desc
        11 -> R.string.feat_11_desc
        12 -> R.string.feat_12_desc
        13 -> R.string.feat_13_desc
        14 -> R.string.feat_14_desc
        15 -> R.string.feat_15_desc
        16 -> R.string.feat_16_desc
        17 -> R.string.feat_17_desc
        18 -> R.string.feat_18_desc
        19 -> R.string.feat_19_desc
        20 -> R.string.feat_20_desc
        21 -> R.string.feat_21_desc
        22 -> R.string.feat_22_desc
        23 -> R.string.feat_23_desc
        24 -> R.string.feat_24_desc
        25 -> R.string.feat_25_desc
        26 -> R.string.feat_26_desc
        27 -> R.string.feat_27_desc
        28 -> R.string.feat_28_desc
        29 -> R.string.feat_29_desc
        30 -> R.string.feat_30_desc
        31 -> R.string.feat_31_desc
        32 -> R.string.feat_32_desc
        33 -> R.string.feat_33_desc
        34 -> R.string.feat_34_desc
        35 -> R.string.feat_35_desc
        36 -> R.string.feat_36_desc
        37 -> R.string.feat_37_desc
        38 -> R.string.feat_38_desc
        else -> R.string.feat_39_desc
    }

    @StringRes
    fun errorMessage(code: ErrorCode): Int = when (code) {
        ErrorCode.VERSION_MISMATCH -> R.string.err_VERSION_MISMATCH
        ErrorCode.CERT_MISMATCH -> R.string.err_CERT_MISMATCH
        ErrorCode.IPC_SERVICE_UNAVAILABLE -> R.string.err_IPC_SERVICE_UNAVAILABLE
        ErrorCode.IPC_REMOTE_PREFS_UNAVAILABLE -> R.string.err_IPC_REMOTE_PREFS_UNAVAILABLE
        ErrorCode.CHANNEL_ACK_TIMEOUT -> R.string.err_CHANNEL_ACK_TIMEOUT
        ErrorCode.CHANNEL_ACK_INVALID_CALLER -> R.string.err_CHANNEL_ACK_INVALID_CALLER
        ErrorCode.CHANNEL_ACK_REPLAY -> R.string.err_CHANNEL_ACK_REPLAY
        ErrorCode.CHANNEL_ACK_HASH_MISMATCH -> R.string.err_CHANNEL_ACK_HASH_MISMATCH
        ErrorCode.SNAPSHOT_PARSE_ERROR -> R.string.err_SNAPSHOT_PARSE_ERROR
        ErrorCode.SNAPSHOT_HASH_MISMATCH -> R.string.err_SNAPSHOT_HASH_MISMATCH
        ErrorCode.SNAPSHOT_REVISION_REGRESSION -> R.string.err_SNAPSHOT_REVISION_REGRESSION
        ErrorCode.SNAPSHOT_SCHEMA_UNSUPPORTED -> R.string.err_SNAPSHOT_SCHEMA_UNSUPPORTED
        ErrorCode.SNAPSHOT_OVERSIZED -> R.string.err_SNAPSHOT_OVERSIZED
        ErrorCode.ROOT_NOT_GRANTED -> R.string.err_ROOT_NOT_GRANTED
        ErrorCode.ROOT_LSPOSED_CHECK_FAILED -> R.string.err_ROOT_LSPOSED_CHECK_FAILED
        ErrorCode.FORCE_STOP_CONFIRMATION_REQUIRED -> R.string.err_FORCE_STOP_CONFIRMATION_REQUIRED
        ErrorCode.FORCE_STOP_INVALID_USER -> R.string.err_FORCE_STOP_INVALID_USER
        ErrorCode.FORCE_STOP_FAILED -> R.string.err_FORCE_STOP_FAILED
        ErrorCode.HOOK_ANCHOR_MISSING -> R.string.err_HOOK_ANCHOR_MISSING
        ErrorCode.HOOK_ANCHOR_DEGRADED -> R.string.err_HOOK_ANCHOR_DEGRADED
        ErrorCode.HOOK_SAFE_MODE_ACTIVE -> R.string.err_HOOK_SAFE_MODE_ACTIVE
        ErrorCode.HOOK_EXCEPTION -> R.string.err_HOOK_EXCEPTION
        ErrorCode.THEME_MANIFEST_INVALID -> R.string.err_THEME_MANIFEST_INVALID
        ErrorCode.THEME_ASSET_REJECTED -> R.string.err_THEME_ASSET_REJECTED
        ErrorCode.THEME_ZIP_SLIP -> R.string.err_THEME_ZIP_SLIP
        ErrorCode.THEME_ZIP_BOMB -> R.string.err_THEME_ZIP_BOMB
        ErrorCode.THEME_SIGNATURE_INVALID -> R.string.err_THEME_SIGNATURE_INVALID
        ErrorCode.THEME_REMOTE_DISABLED -> R.string.err_THEME_REMOTE_DISABLED
        ErrorCode.VALIDATION_ERROR -> R.string.err_VALIDATION_ERROR
        ErrorCode.STORAGE_ERROR -> R.string.err_STORAGE_ERROR
    }

    @StringRes
    fun feasibility(feasibility: FeasibilityClass): Int = when (feasibility) {
        FeasibilityClass.CLIENT_DETERMINISTIC -> R.string.feas_client_deterministic
        FeasibilityClass.HYBRID -> R.string.feas_hybrid
        FeasibilityClass.HEURISTIC -> R.string.feas_heuristic
        FeasibilityClass.SERVER_LIMITED -> R.string.feas_server_limited
    }

    @StringRes
    fun failurePolicy(policy: FailurePolicy): Int = when (policy) {
        FailurePolicy.COSMETIC_DISABLE -> R.string.policy_cosmetic_disable
        FailurePolicy.PRIVACY_FAIL_ALERT -> R.string.policy_privacy_fail_alert
        FailurePolicy.CONTROLLER_VALIDATION -> R.string.policy_controller_validation
        FailurePolicy.FAIL_CLOSED_LOCK -> R.string.policy_fail_closed_lock
        FailurePolicy.SAFE_KILL_SWITCH -> R.string.policy_safe_kill_switch
        FailurePolicy.HONEST_DISCLOSURE -> R.string.policy_honest_disclosure
    }

    @StringRes
    fun hookStatus(status: HookStatus?): Int = when (status) {
        HookStatus.ACTIVE -> R.string.state_verified
        HookStatus.MISSING -> R.string.state_missing
        HookStatus.DEGRADED -> R.string.state_degraded
        HookStatus.FAILED -> R.string.state_failed
        HookStatus.SAFE_MODE_DISABLED -> R.string.state_safe_mode
        HookStatus.UNVERIFIED_ANCHOR, null -> R.string.state_unverified
    }

    @StringRes
    fun feedbackMessage(key: String?): Int? = when (key) {
        "ack_ok" -> R.string.home_ack_ok
        "onboarding_blocked" -> R.string.onboarding_gate_blocked
        "force_stop_done" -> R.string.home_force_stop_done
        "alias_ok" -> R.string.studio_alias_updated
        "alias_fail" -> R.string.studio_alias_failed
        "theme_selected" -> R.string.studio_themes_active
        "theme_imported" -> R.string.studio_theme_imported_ok
        "theme_exported" -> R.string.studio_theme_exported_ok
        "theme_deleted" -> R.string.studio_theme_deleted_ok
        "wallpaper_ok" -> R.string.studio_wallpaper_saved
        "wallpaper_removed" -> R.string.studio_wallpaper_removed
        "wallpaper_fail" -> R.string.studio_wallpaper_failed
        "vault_unlocked" -> R.string.tool_vault_unlocked
        "vault_configured" -> R.string.state_configured
        "vault_corrupted" -> R.string.state_corrupted_locked
        "vault_auth_required" -> R.string.tool_vault_auth_required
        "vault_wrong_pin" -> R.string.tool_vault_wrong_attempts
        "vault_locked_out" -> R.string.tool_vault_locked_out_secs
        "recovery_verified" -> R.string.tool_vault_recovery_verified
        "recovery_wrong" -> R.string.tool_vault_recovery_wrong
        "recovery_missing" -> R.string.tool_vault_recovery_missing
        "bio_invalidated" -> R.string.tool_vault_bio_invalidated
        "bio_unavailable" -> R.string.tool_vault_bio_unavailable
        "bio_enabled" -> R.string.tool_vault_bio_enabled
        "bio_failed" -> R.string.tool_vault_bio_failed
        "diag_copied" -> R.string.diag_copied
        "diag_exported" -> R.string.diag_exported
        "diag_export_failed" -> R.string.diag_export_failed
        else -> null
    }
}

package com.mbios.line.data.ipc

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Bundle
import com.mbios.line.WpiosApp
import com.mbios.line.contract.ConfigSnapshotContract
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.ObservedTargetInfo
import com.mbios.line.contract.TargetVersion

/**
 * UID- and certificate-verified back-channel receiving ConfigAckPayload from com.whatsapp.
 * Does not expose query/insert/update/delete tables.
 */
class ConfigAckProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        if (method != ConfigSnapshotContract.METHOD_REPORT_ACK) {
            return replyBundle(accepted = false, code = ErrorCode.VALIDATION_ERROR)
        }
        val app = context?.applicationContext as? WpiosApp
            ?: return replyBundle(accepted = false, code = ErrorCode.IPC_SERVICE_UNAVAILABLE)

        val callingUid = Binder.getCallingUid()
        val pm = app.packageManager
        val callerPackages = runCatching { pm.getPackagesForUid(callingUid) }.getOrNull()
        val observed = if (callerPackages != null && TargetVersion.PACKAGE_NAME in callerPackages) {
            readObservedTarget(pm)
        } else {
            null
        }

        val rawAck = extras?.getString(ConfigSnapshotContract.EXTRA_ACK_JSON)
        val result = app.ackVerifier.verifySubmission(
            callerPackages = callerPackages,
            observedCaller = observed,
            rawAckJson = rawAck,
            nowEpochMs = System.currentTimeMillis(),
        )
        return replyBundle(accepted = result.accepted, code = result.code)
    }

    private fun readObservedTarget(pm: PackageManager): ObservedTargetInfo? = runCatching {
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(TargetVersion.PACKAGE_NAME, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(TargetVersion.PACKAGE_NAME, flags)
        }
        val signingInfo = info.signingInfo
        val certs = if (signingInfo == null || signingInfo.hasMultipleSigners()) {
            emptyList()
        } else {
            // apkContentsSigners holds the exact OS-verified active signer for this API level
            // (legacy key on API 30-32, rotated v3.1 key on API 33+).
            val apkSigners = signingInfo.apkContentsSigners
            if (apkSigners != null && apkSigners.size == 1) {
                listOf(TargetVersion.sha256Hex(apkSigners[0].toByteArray()))
            } else {
                emptyList()
            }
        }
        ObservedTargetInfo(
            packageName = info.packageName,
            versionName = info.versionName.orEmpty(),
            longVersionCode = info.longVersionCode,
            deviceApiLevel = Build.VERSION.SDK_INT,
            signingCertSha256List = certs,
        )
    }.getOrNull()

    private fun replyBundle(accepted: Boolean, code: ErrorCode?): Bundle = Bundle().apply {
        putBoolean(KEY_ACCEPTED, accepted)
        if (code != null) {
            putString(KEY_ERROR_CODE, code.name)
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        const val KEY_ACCEPTED = "accepted"
        const val KEY_ERROR_CODE = "error_code"
    }
}

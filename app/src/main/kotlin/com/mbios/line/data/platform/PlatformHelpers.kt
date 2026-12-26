package com.mbios.line.data.platform

import android.app.Activity
import android.app.LocaleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import android.os.Process
import android.os.UserManager
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.mbios.line.automation.experimental.AndroidProfileInfo
import com.mbios.line.automation.security.AndroidKeystoreVaultCipher
import com.mbios.line.automation.security.BiometricCipherInitResult
import com.mbios.line.automation.security.CopiedWallpaperStore
import com.mbios.line.automation.security.LockCredentialStore
import com.mbios.line.automation.security.LockScope
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.ObservedTargetInfo
import com.mbios.line.contract.SupportedLocale
import com.mbios.line.contract.TargetVerificationResult
import com.mbios.line.contract.TargetVersion
import com.mbios.line.data.storage.ControllerPreferences
import com.mbios.line.hook.ui.LauncherAliasGuard
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.SecureRandom
import java.util.Locale

object BidiUtils {
    private const val LRI = '\u2066'
    private const val PDI = '\u2069'

    /**
     * Isolates LTR identifiers (package names, version numbers, hashes, URLs, handles, E.164)
     * so Arabic RTL layouts never flip punctuation or digits.
     */
    fun isolateLtr(text: String): String = "$LRI$text$PDI"
}

object TargetVersionProbe {
    fun verifyInstalledWhatsApp(
        packageManager: PackageManager,
        apiLevel: Int = Build.VERSION.SDK_INT,
    ): TargetVerificationResult {
        val pkgInfo = try {
            val flags = PackageManager.GET_SIGNING_CERTIFICATES
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(
                    TargetVersion.PACKAGE_NAME,
                    PackageManager.PackageInfoFlags.of(flags.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(TargetVersion.PACKAGE_NAME, flags)
            }
        } catch (_: Exception) {
            return TargetVerificationResult.Rejected(
                code = ErrorCode.VERSION_MISMATCH,
                reason = "Target package ${TargetVersion.PACKAGE_NAME} is not installed or not visible",
            )
        }
        val signingInfo = pkgInfo.signingInfo
            ?: return TargetVerificationResult.Rejected(
                code = ErrorCode.CERT_MISMATCH,
                reason = "SigningInfo unavailable for ${TargetVersion.PACKAGE_NAME}",
            )
        if (signingInfo.hasMultipleSigners()) {
            return TargetVerificationResult.Rejected(
                code = ErrorCode.CERT_MISMATCH,
                reason = "Multiple active signers rejected fail-closed",
            )
        }
        val signers = signingInfo.apkContentsSigners
        if (signers == null || signers.size != 1) {
            return TargetVerificationResult.Rejected(
                code = ErrorCode.CERT_MISMATCH,
                reason = "Expected single active signer",
            )
        }
        val certSha256 = TargetVersion.sha256Hex(signers[0].toByteArray())
        return TargetVersion.verify(
            ObservedTargetInfo(
                packageName = pkgInfo.packageName,
                versionName = pkgInfo.versionName.orEmpty(),
                longVersionCode = pkgInfo.longVersionCode,
                deviceApiLevel = apiLevel,
                signingCertSha256List = listOf(certSha256),
            ),
        )
    }
}

object LocaleController {
    fun applyLocale(activity: Activity, locale: SupportedLocale, prefs: ControllerPreferences) {
        prefs.saveLocale(locale)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val manager = activity.getSystemService(LocaleManager::class.java)
            manager?.applicationLocales = LocaleList.forLanguageTags(locale.bcp47Tag)
        } else {
            activity.recreate()
        }
    }

    fun resolveActiveLocale(context: Context, prefs: ControllerPreferences): SupportedLocale {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val manager = context.getSystemService(LocaleManager::class.java)
            val appLocales = manager?.applicationLocales
            if (appLocales != null && !appLocales.isEmpty) {
                return ControllerPreferences.fromBcp47Tag(appLocales[0]?.toLanguageTag())
            }
        }
        if (prefs.hasExplicitLocaleSelection()) {
            return prefs.loadUiPrefs().locale
        }
        val sysTag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            context.resources.configuration.locales[0]?.toLanguageTag()
        } else {
            Locale.getDefault().toLanguageTag()
        }
        return ControllerPreferences.fromBcp47Tag(sysTag)
    }

    fun wrapContextForPreApi33(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return base
        }
        val prefs = base.getSharedPreferences(ControllerPreferences.PREFS_NAME, Context.MODE_PRIVATE)
        val tag = prefs.getString(ControllerPreferences.KEY_LOCALE_TAG, null) ?: return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    fun isSystemReduceMotionEnabled(context: Context): Boolean = runCatching {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
        scale == 0f
    }.getOrDefault(false)
}

object LauncherAliasSwitcher {
    fun currentlyEnabledAliases(context: Context): Set<String> {
        val pm = context.packageManager
        return LauncherAliasGuard.KNOWN_ALIASES.filterTo(linkedSetOf()) { alias ->
            val component = ComponentName(context.packageName, alias)
            val state = pm.getComponentEnabledSetting(component)
            if (state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
                alias == LauncherAliasGuard.DEFAULT_ALIAS
            } else {
                state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            }
        }
    }

    /**
     * Switches controller launcher activity-alias while preserving >= 1 enabled alias.
     * Enables the target alias FIRST, then disables previously enabled aliases.
     */
    fun switchTo(context: Context, targetAlias: String): Boolean {
        val pm = context.packageManager
        val current = currentlyEnabledAliases(context)
        val plan = LauncherAliasGuard.planSwitch(targetAlias, current)
        if (!plan.allowed) return false
        return runCatching {
            // Enable target first so even a mid-operation kill leaves >= 1 launcher icon active.
            for (alias in plan.enableAliases) {
                pm.setComponentEnabledSetting(
                    ComponentName(context.packageName, alias),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
            for (alias in plan.disableAliases) {
                pm.setComponentEnabledSetting(
                    ComponentName(context.packageName, alias),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
            true
        }.getOrElse {
            ensureHealthy(context)
            false
        }
    }

    fun ensureHealthy(context: Context) {
        val pm = context.packageManager
        val current = currentlyEnabledAliases(context)
        val recovery = LauncherAliasGuard.ensureAtLeastOneEnabled(current)
        if (!recovery.allowed) return
        for (alias in recovery.enableAliases) {
            runCatching {
                pm.setComponentEnabledSetting(
                    ComponentName(context.packageName, alias),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
    }
}

/**
 * Pure JVM sample-size math kept separate from Android BitmapFactory for unit testing.
 */
object WallpaperSampleSizer {
    fun computeSafeSampleSize(
        widthPx: Int,
        heightPx: Int,
        maxDimPx: Int = CopiedWallpaperStore.MAX_DIM_PX,
        maxPixels: Long = CopiedWallpaperStore.MAX_PIXELS,
    ): Int {
        if (widthPx <= 0 || heightPx <= 0) return -1
        var sample = 1
        while (
            (widthPx / sample) > maxDimPx ||
            (heightPx / sample) > maxDimPx ||
            (widthPx.toLong() / sample) * (heightPx.toLong() / sample) > maxPixels
        ) {
            sample *= 2
            if (sample > 64) return -1
        }
        return sample
    }
}

sealed interface WallpaperTranscodeResult {
    data class Transcoded(val pngOrWebpBytes: ByteArray, val format: String) : WallpaperTranscodeResult
    data class Rejected(val reason: String) : WallpaperTranscodeResult
}

data class SavedWallpaperInfo(
    val widthPx: Int,
    val heightPx: Int,
    val format: String,
)

/**
 * Transcodes Photo Picker selections (including JPEG) into static PNG/WebP matching
 * [CopiedWallpaperStore]'s magic-byte and OOM pixel caps. Runs off the main thread.
 */
object WallpaperTranscoder {
    const val MAX_INPUT_STREAM_BYTES: Int = 16 * 1024 * 1024

    fun inspectSavedWallpaper(baseDir: File): SavedWallpaperInfo? {
        for (ext in listOf("png", "webp")) {
            val file = File(baseDir, "lock_wallpaper.$ext")
            if (!file.exists() || !file.isFile) continue
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            runCatching { BitmapFactory.decodeFile(file.absolutePath, bounds) }
            if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                return SavedWallpaperInfo(bounds.outWidth, bounds.outHeight, ext)
            }
        }
        return null
    }

    fun readBoundedStream(stream: InputStream, maxBytes: Int = MAX_INPUT_STREAM_BYTES): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read == -1) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return if (total == 0) null else out.toByteArray()
    }

    fun transcodeUriToStaticBytes(context: Context, uri: Uri): WallpaperTranscodeResult {
        val rawBytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                readBoundedStream(stream)
            }
        }.getOrNull() ?: return WallpaperTranscodeResult.Rejected("Unable to read selected image or exceeds 16 MiB cap")

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return WallpaperTranscodeResult.Rejected("Selected file is not a valid decodable image")
        }
        val sampleSize = WallpaperSampleSizer.computeSafeSampleSize(bounds.outWidth, bounds.outHeight)
        if (sampleSize <= 0) {
            return WallpaperTranscodeResult.Rejected("Image dimensions exceed safe decode bounds")
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = try {
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
        } catch (_: OutOfMemoryError) {
            return WallpaperTranscodeResult.Rejected("Insufficient memory to decode image")
        } ?: return WallpaperTranscodeResult.Rejected("Image decode failed")
        return try {
            val pngOut = ByteArrayOutputStream()
            val pngOk = bitmap.compress(Bitmap.CompressFormat.PNG, 100, pngOut)
            if (pngOk && pngOut.size() in 1..CopiedWallpaperStore.MAX_WALLPAPER_BYTES) {
                return WallpaperTranscodeResult.Transcoded(pngOut.toByteArray(), "png")
            }
            val webpOut = ByteArrayOutputStream()
            val webpOk = bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 90, webpOut)
            if (webpOk && webpOut.size() in 1..CopiedWallpaperStore.MAX_WALLPAPER_BYTES) {
                WallpaperTranscodeResult.Transcoded(webpOut.toByteArray(), "webp")
            } else {
                WallpaperTranscodeResult.Rejected("Transcoded wallpaper exceeds ${CopiedWallpaperStore.MAX_WALLPAPER_BYTES} byte limit")
            }
        } catch (_: OutOfMemoryError) {
            WallpaperTranscodeResult.Rejected("Insufficient memory while transcoding image")
        } finally {
            bitmap.recycle()
        }
    }
}

sealed interface BiometricFlowResult {
    data object Succeeded : BiometricFlowResult
    data object KeyInvalidated : BiometricFlowResult
    data object Unavailable : BiometricFlowResult
    data class Failed(val message: String) : BiometricFlowResult
}

/**
 * Integrates BiometricPrompt.CryptoObject with AndroidKeystoreVaultCipher.prepareBiometricCipher
 * and mandatory updateAAD(alias.encodeToByteArray()) before doFinal().
 */
object BiometricUnlockHelper {
    private const val SENTINEL_BYTES_LEN = 32
    private val rng = SecureRandom()

    fun isStrongBiometricAvailable(context: Context): Boolean {
        val manager = BiometricManager.from(context)
        return manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    fun aliasFor(scope: LockScope): String = LockCredentialStore.biometricKeyAlias(scope)

    fun launchEnrollment(
        activity: FragmentActivity,
        scope: LockScope,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        vaultCipher: AndroidKeystoreVaultCipher,
        prefs: ControllerPreferences,
        onResult: (BiometricFlowResult) -> Unit,
    ) {
        if (!isStrongBiometricAvailable(activity)) {
            onResult(BiometricFlowResult.Unavailable)
            return
        }
        val alias = aliasFor(scope)
        var init = vaultCipher.prepareBiometricCipher(alias = alias, encryptMode = true)
        if (init is BiometricCipherInitResult.KeyInvalidated) {
            // Re-enrollment is gated on an already-unlocked vault, so replace any stale invalidated key once.
            vaultCipher.deleteKey(alias)
            prefs.clearBiometricEnvelope(scope.name)
            init = vaultCipher.prepareBiometricCipher(alias = alias, encryptMode = true)
        }
        val cipher = when (init) {
            is BiometricCipherInitResult.Ready -> init.cipher
            BiometricCipherInitResult.KeyInvalidated -> {
                onResult(BiometricFlowResult.KeyInvalidated)
                return
            }
            BiometricCipherInitResult.Failed -> {
                onResult(BiometricFlowResult.Failed("Cipher initialization failed"))
                return
            }
        }
        showPrompt(
            activity = activity,
            title = title,
            subtitle = subtitle,
            negativeButtonText = negativeButtonText,
            cipher = cipher,
            onAuthCipher = { authedCipher ->
                runCatching {
                    authedCipher.updateAAD(alias.encodeToByteArray())
                    val sentinel = ByteArray(SENTINEL_BYTES_LEN).also(rng::nextBytes)
                    val iv = authedCipher.iv
                    val ciphertext = authedCipher.doFinal(sentinel)
                    sentinel.fill(0)
                    prefs.saveBiometricEnvelope(scope.name, iv, ciphertext)
                    BiometricFlowResult.Succeeded
                }.getOrElse {
                    BiometricFlowResult.Failed("Biometric enrollment encryption failed")
                }
            },
            onResult = onResult,
        )
    }

    fun launchUnlock(
        activity: FragmentActivity,
        scope: LockScope,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        vaultCipher: AndroidKeystoreVaultCipher,
        prefs: ControllerPreferences,
        onResult: (BiometricFlowResult) -> Unit,
    ) {
        if (!isStrongBiometricAvailable(activity)) {
            onResult(BiometricFlowResult.Unavailable)
            return
        }
        val envelope = prefs.loadBiometricEnvelope(scope.name)
            ?: run {
                onResult(BiometricFlowResult.KeyInvalidated)
                return
            }
        val alias = aliasFor(scope)
        val init = vaultCipher.prepareBiometricCipher(
            alias = alias,
            encryptMode = false,
            iv = envelope.first,
        )
        val cipher = when (init) {
            is BiometricCipherInitResult.Ready -> init.cipher
            BiometricCipherInitResult.KeyInvalidated -> {
                prefs.clearBiometricEnvelope(scope.name)
                onResult(BiometricFlowResult.KeyInvalidated)
                return
            }
            BiometricCipherInitResult.Failed -> {
                onResult(BiometricFlowResult.Failed("Biometric cipher unavailable"))
                return
            }
        }
        showPrompt(
            activity = activity,
            title = title,
            subtitle = subtitle,
            negativeButtonText = negativeButtonText,
            cipher = cipher,
            onAuthCipher = { authedCipher ->
                runCatching {
                    authedCipher.updateAAD(alias.encodeToByteArray())
                    val decrypted = authedCipher.doFinal(envelope.second)
                    decrypted.fill(0)
                    BiometricFlowResult.Succeeded
                }.getOrElse {
                    prefs.clearBiometricEnvelope(scope.name)
                    BiometricFlowResult.KeyInvalidated
                }
            },
            onResult = onResult,
        )
    }

    private fun showPrompt(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeButtonText: String,
        cipher: javax.crypto.Cipher,
        onAuthCipher: (javax.crypto.Cipher) -> BiometricFlowResult,
        onResult: (BiometricFlowResult) -> Unit,
    ) {
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val authedCipher = result.cryptoObject?.cipher
                    if (authedCipher == null) {
                        onResult(BiometricFlowResult.Failed("Missing CryptoObject cipher"))
                        return
                    }
                    onResult(onAuthCipher(authedCipher))
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onResult(BiometricFlowResult.Failed(errString.toString()))
                }

                override fun onAuthenticationFailed() {
                    // Prompt stays visible for user retry; terminal failures arrive in onAuthenticationError.
                }
            },
        )
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButtonText(negativeButtonText)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()
        prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
    }
}

object DualProfileProbe {
    private val USER_HANDLE_ID_REGEX = Regex("""UserHandle\{(\d+)\}""")

    fun parseUserIdFromHandleString(handleText: String): Int =
        USER_HANDLE_ID_REGEX.find(handleText)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    fun currentUserId(): Int = parseUserIdFromHandleString(Process.myUserHandle().toString())

    fun detectProfiles(context: Context): Pair<Int, List<AndroidProfileInfo>> {
        val currentId = currentUserId()
        val waInstalled = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    TargetVersion.PACKAGE_NAME,
                    PackageManager.PackageInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(TargetVersion.PACKAGE_NAME, 0)
            }
            true
        }.getOrDefault(false)
        val userManager = context.getSystemService(UserManager::class.java)
        val handles = runCatching { userManager?.userProfiles.orEmpty() }.getOrDefault(emptyList())
        val profiles = if (handles.isEmpty()) {
            listOf(AndroidProfileInfo(userId = currentId, whatsappInstalled = waInstalled))
        } else {
            handles.map { handle ->
                val uid = parseUserIdFromHandleString(handle.toString())
                AndroidProfileInfo(
                    userId = uid,
                    isWorkProfile = uid != 0,
                    whatsappInstalled = if (uid == currentId) waInstalled else false,
                )
            }.distinctBy { it.userId }
        }
        return currentId to profiles
    }
}

object SafeExternalIntentHelper {
    fun openHttpsUrl(context: Context, url: String): Boolean {
        if (!url.startsWith("https://")) return false
        val parsed = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        if (parsed.scheme?.lowercase(Locale.ROOT) != "https") return false
        val intent = Intent(Intent.ACTION_VIEW, parsed).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}

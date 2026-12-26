package com.mbios.line.hook

import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.WpiosConfig

enum class HookFailureCategory {
    /** UI/visual hooks: safe to disable alone while keeping stock WhatsApp UI intact. */
    COSMETIC,

    /** Privacy/security/vault hooks: never silently claim Active or silently leak on failure. */
    PRIVACY_SECURITY,

    /** Core runtime/bootstrap hooks required for safe-mode & lifecycle plumbing. */
    CORE,
}

interface HookHandleAdapter {
    val executableKey: String
    fun unhook()
}

interface HookLogger {
    fun log(level: Int, tag: String, message: String, error: Throwable? = null)

    companion object {
        const val LEVEL_DEBUG = 3
        const val LEVEL_INFO = 4
        const val LEVEL_WARN = 5
        const val LEVEL_ERROR = 6
    }
}

fun interface Clock {
    fun nowEpochMs(): Long

    companion object {
        val SYSTEM: Clock = Clock { System.currentTimeMillis() }
    }
}

fun interface MonotonicClock {
    fun nanoTime(): Long

    companion object {
        val SYSTEM: MonotonicClock = MonotonicClock { System.nanoTime() }
    }
}

interface ExecutableDescriptor {
    val signatureKey: String
    val declaringClassName: String
    val returnTypeName: String
    val parameterTypeNames: List<String>
    val isStatic: Boolean
    val methodName: String
        get() = ""
}

interface ClassLookup {
    fun findClass(name: String): Class<*>?
    fun declaredExecutables(className: String): List<ExecutableDescriptor>
}

data class HookInstallContext(
    val config: WpiosConfig,
    val processName: String,
    val classLookup: ClassLookup,
    val anchorResolver: AnchorResolver,
    val healthReporter: HookHealthReporter,
    val rateLimiter: RateLimiter,
    val logger: HookLogger,
)

sealed interface HookInstallResult {
    data class Installed(val handles: List<HookHandleAdapter>) : HookInstallResult
    data class AnchorMissing(val anchorId: String, val detail: String) : HookInstallResult
    data class UnverifiedAnchor(val anchorId: String, val evidenceRef: String) : HookInstallResult
    data class Failed(val code: ErrorCode, val detail: String, val cause: Throwable? = null) : HookInstallResult
    data object DisabledByConfig : HookInstallResult
}

interface HookModule {
    val hookId: String
    val featureId: FeatureId
    val category: HookFailureCategory
    val requiredAnchorIds: List<String>

    fun install(context: HookInstallContext): HookInstallResult

    fun teardown()
}

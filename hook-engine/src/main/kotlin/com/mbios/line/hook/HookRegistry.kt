package com.mbios.line.hook

import com.mbios.line.contract.ErrorCode

/**
 * Coordinates hook registration, safe-mode suppression, deduplication, and clean teardown.
 */
class HookRegistry(
    private val modules: List<HookModule>,
) {
    private val installedHandles = linkedMapOf<String, MutableList<HookHandleAdapter>>()
    private val activeExecutableKeys = mutableSetOf<String>()

    @Synchronized
    fun installAll(context: HookInstallContext, safeModeActive: Boolean) {
        val sorted = modules.sortedBy(HookModule::hookId)
        for (module in sorted) {
            if (safeModeActive && module.category != HookFailureCategory.CORE) {
                context.healthReporter.reportSafeModeDisabled(
                    hookId = module.hookId,
                    featureId = module.featureId,
                    reason = "Skipped in safe mode",
                )
                continue
            }
            if (!context.config.masterEnabled && module.category != HookFailureCategory.CORE) {
                continue
            }
            // Idempotency guard: never install the same hookId twice.
            if (installedHandles.containsKey(module.hookId)) {
                continue
            }
            val result = runCatching { module.install(context) }.getOrElse { ex ->
                HookInstallResult.Failed(
                    code = ErrorCode.HOOK_EXCEPTION,
                    detail = ex.message ?: ex.javaClass.simpleName,
                    cause = ex,
                )
            }
            when (result) {
                is HookInstallResult.Installed -> {
                    val accepted = mutableListOf<HookHandleAdapter>()
                    for (handle in result.handles) {
                        val dedupKey = "${module.hookId}::${handle.executableKey}"
                        if (activeExecutableKeys.add(dedupKey)) {
                            accepted += handle
                        } else {
                            // Unhook accidental duplicate registration immediately.
                            runCatching { handle.unhook() }
                        }
                    }
                    if (accepted.isEmpty()) {
                        context.healthReporter.reportFailure(
                            hookId = module.hookId,
                            featureId = module.featureId,
                            category = module.category,
                            code = ErrorCode.HOOK_EXCEPTION,
                            detail = "Hook module returned no unique active handles",
                        )
                    } else {
                        installedHandles[module.hookId] = accepted
                        context.healthReporter.reportActive(
                            hookId = module.hookId,
                            featureId = module.featureId,
                            detail = "Installed ${accepted.size} hook(s)",
                        )
                    }
                }

                is HookInstallResult.AnchorMissing -> {
                    context.healthReporter.reportAnchorMiss(
                        hookId = module.hookId,
                        featureId = module.featureId,
                        category = module.category,
                        detail = result.detail,
                    )
                }

                is HookInstallResult.UnverifiedAnchor -> {
                    context.healthReporter.reportUnverified(
                        hookId = module.hookId,
                        featureId = module.featureId,
                        evidenceRef = result.evidenceRef,
                    )
                }

                is HookInstallResult.Failed -> {
                    context.healthReporter.reportFailure(
                        hookId = module.hookId,
                        featureId = module.featureId,
                        category = module.category,
                        code = result.code,
                        detail = result.detail,
                        error = result.cause,
                    )
                }

                HookInstallResult.DisabledByConfig -> Unit
            }
        }
    }

    @Synchronized
    fun activeHandleCount(): Int = installedHandles.values.sumOf { it.size }

    @Synchronized
    fun allHandlesSnapshot(): List<HookHandleAdapter> =
        installedHandles.values.flatten()

    @Synchronized
    fun uninstallAll() {
        for (handles in installedHandles.values) {
            for (handle in handles) {
                runCatching { handle.unhook() }
            }
        }
        installedHandles.clear()
        activeExecutableKeys.clear()
        for (module in modules) {
            runCatching { module.teardown() }
        }
    }
}

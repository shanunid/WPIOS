package com.mbios.line.xposed

enum class HookStatus {
    ACTIVE,
    UNSUPPORTED,
    SKIPPED,
    ERROR,
}

data class HookReport(
    val hookId: String,
    val status: HookStatus,
    val detail: String,
)

/**
 * Thread-safe registry tracking live status of every installed Xposed hook.
 */
class HookRegistry {
    private val reports = LinkedHashMap<String, HookReport>()

    @Synchronized
    fun record(hookId: String, status: HookStatus, detail: String) {
        reports[hookId] = HookReport(hookId, status, detail)
    }

    @Synchronized
    fun clear() {
        reports.clear()
    }

    @Synchronized
    fun snapshot(): List<HookReport> = reports.values.toList()

    @Synchronized
    fun countByStatus(status: HookStatus): Int = reports.values.count { it.status == status }

    @Synchronized
    fun summaryLine(): String {
        val active = countByStatus(HookStatus.ACTIVE)
        val unsupported = countByStatus(HookStatus.UNSUPPORTED)
        val errors = countByStatus(HookStatus.ERROR)
        return "active=$active unsupported=$unsupported errors=$errors"
    }
}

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
    val interceptCount: Long = 0L,
)

/**
 * Thread-safe registry tracking live status and intercept counts of every installed libxposed hook.
 */
class HookRegistry {
    private val reports = LinkedHashMap<String, HookReport>()

    @Synchronized
    fun record(hookId: String, status: HookStatus, detail: String) {
        val existingCount = reports[hookId]?.interceptCount ?: 0L
        reports[hookId] = HookReport(hookId, status, detail, existingCount)
    }

    @Synchronized
    fun incrementIntercept(hookId: String) {
        val existing = reports[hookId]
        if (existing != null) {
            reports[hookId] = existing.copy(interceptCount = existing.interceptCount + 1L)
        } else {
            reports[hookId] = HookReport(hookId, HookStatus.ACTIVE, "intercepted", 1L)
        }
    }

    @Synchronized
    fun totalIntercepts(): Long = reports.values.sumOf { it.interceptCount }

    @Synchronized
    fun clear() {
        reports.clear()
    }

    @Synchronized
    fun snapshot(): List<HookReport> = reports.values.toList()

    @Synchronized
    fun countByStatus(status: HookStatus): Int = reports.values.count { it.status == status }

    @Synchronized
    fun summaryLine(apiVersion: Int = 0, configRevision: Long = 0L): String {
        val active = countByStatus(HookStatus.ACTIVE)
        val unsupported = countByStatus(HookStatus.UNSUPPORTED)
        val skipped = countByStatus(HookStatus.SKIPPED)
        val errors = countByStatus(HookStatus.ERROR)
        val intercepted = totalIntercepts()
        return buildString {
            append("active=$active unsupported=$unsupported errors=$errors")
            if (skipped > 0) append(" skipped=$skipped")
            if (intercepted > 0L) append(" intercepted=$intercepted")
            if (apiVersion > 0) append(" api=$apiVersion")
            if (configRevision > 0L) append(" rev=$configRevision")
        }
    }
}

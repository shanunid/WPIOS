package com.mbios.line.hook

/**
 * Classloader-neutral hot-reload coordinator for libxposed API 102
 * (onHotReloading / onHotReloaded).
 *
 * autoHotReload stays false in module.prop until device verification passes;
 * this controller keeps reload transitions idempotent and leak-free.
 */
class HotReloadController(
    private val bootLoopGuard: BootLoopGuard,
    private val configReader: ConfigReader,
) {
    private var generation: Int = 1
    private var inTransaction: Boolean = false
    private var retiring: Boolean = false

    @Synchronized
    fun beginTransaction() {
        inTransaction = true
    }

    @Synchronized
    fun endTransaction() {
        inTransaction = false
    }

    @Synchronized
    fun currentGeneration(): Int = generation

    /**
     * Returns null if hot reload should be declined right now (e.g., mid-transaction).
     */
    @Synchronized
    fun prepareReload(): Map<String, String>? {
        if (inTransaction) return null
        retiring = true
        val guardState = bootLoopGuard.exportState()
        val lastRev = configReader.lastRevisionFloor()
        return buildMap {
            put(KEY_GENERATION, generation.toString())
            put(KEY_SAFE_MODE, guardState.safeModeLatched.toString())
            put(KEY_CRASH_TIMESTAMPS, guardState.crashTimestampsMs.joinToString(","))
            if (lastRev != null && lastRev > 0L) {
                put(KEY_LAST_REVISION, lastRev.toString())
            }
        }
    }

    /**
     * Idempotently restores neutral state and unhooks all old-generation handles.
     */
    @Synchronized
    fun completeReload(
        savedState: Any?,
        oldHandles: List<HookHandleAdapter>,
    ): Int {
        var unhookedCount = 0
        for (handle in oldHandles) {
            if (runCatching { handle.unhook() }.isSuccess) {
                unhookedCount++
            }
        }

        val stateMap = savedState as? Map<*, *>
        val previousGen = (stateMap?.get(KEY_GENERATION) as? String)?.toIntOrNull()?.takeIf { it >= 1 } ?: generation
        generation = maxOf(generation, previousGen) + 1
        retiring = false

        val existing = bootLoopGuard.exportState()
        if (stateMap != null && stateMap.containsKey(KEY_SAFE_MODE)) {
            val incomingSafeMode = (stateMap[KEY_SAFE_MODE] as? String)?.toBooleanStrictOrNull() ?: false
            val incomingTimestamps = (stateMap[KEY_CRASH_TIMESTAMPS] as? String)
                ?.split(',')
                ?.mapNotNull { it.trim().toLongOrNull() }
                ?: existing.crashTimestampsMs
            // Hot reload must never silently unlatch safe mode; only explicit resetSafeMode() clears it.
            bootLoopGuard.importState(
                CrashGuardState(
                    crashTimestampsMs = (existing.crashTimestampsMs + incomingTimestamps).distinct().sorted(),
                    safeModeLatched = existing.safeModeLatched || incomingSafeMode,
                ),
            )
        }

        val lastRev = (stateMap?.get(KEY_LAST_REVISION) as? String)?.toLongOrNull()
        configReader.restoreNeutralRevision(lastRev)
        return unhookedCount
    }

    @Synchronized
    fun isRetiring(): Boolean = retiring

    companion object {
        const val KEY_GENERATION = "gen"
        const val KEY_SAFE_MODE = "safe_mode"
        const val KEY_CRASH_TIMESTAMPS = "crash_ts"
        const val KEY_LAST_REVISION = "last_rev"
    }
}

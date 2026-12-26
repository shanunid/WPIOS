package com.mbios.line.hook

import java.io.File

data class CrashGuardState(
    val crashTimestampsMs: List<Long> = emptyList(),
    val safeModeLatched: Boolean = false,
)

interface CrashCounterStore {
    fun load(): CrashGuardState
    fun save(state: CrashGuardState)
}

class InMemoryCrashCounterStore(
    private var state: CrashGuardState = CrashGuardState(),
) : CrashCounterStore {
    override fun load(): CrashGuardState = state
    override fun save(state: CrashGuardState) {
        this.state = state
    }
}

/**
 * Tiny atomic file-backed store inside target app noBackupFilesDir (never touches WhatsApp DBs).
 */
class FileCrashCounterStore(
    private val targetFile: File,
) : CrashCounterStore {
    override fun load(): CrashGuardState {
        if (!targetFile.isFile || targetFile.length() > MAX_FILE_BYTES) {
            return CrashGuardState()
        }
        return runCatching {
            val lines = targetFile.readLines(Charsets.UTF_8)
            var latched = false
            val timestamps = mutableListOf<Long>()
            for (raw in lines) {
                val line = raw.trim()
                when {
                    line.startsWith("safeMode=") -> latched = line.removePrefix("safeMode=").toBoolean()
                    line.startsWith("t=") -> line.removePrefix("t=").toLongOrNull()?.let { timestamps += it }
                }
            }
            CrashGuardState(crashTimestampsMs = timestamps.takeLast(MAX_STORED_TIMESTAMPS), safeModeLatched = latched)
        }.getOrDefault(CrashGuardState())
    }

    override fun save(state: CrashGuardState) {
        runCatching {
            val parent = targetFile.parentFile
            parent?.mkdirs()
            val content = buildString {
                appendLine("safeMode=${state.safeModeLatched}")
                for (ts in state.crashTimestampsMs.takeLast(MAX_STORED_TIMESTAMPS)) {
                    appendLine("t=$ts")
                }
            }
            val tmp = File.createTempFile("${targetFile.name}.", ".tmp", parent)
            try {
                tmp.writeText(content, Charsets.UTF_8)
                if (!tmp.renameTo(targetFile)) {
                    targetFile.writeText(content, Charsets.UTF_8)
                }
            } finally {
                if (tmp.exists()) {
                    tmp.delete()
                }
            }
        }
    }

    companion object {
        private const val MAX_FILE_BYTES = 4096L
        private const val MAX_STORED_TIMESTAMPS = 32
    }
}

/**
 * Boot-loop circuit breaker: >= 3 crashes inside 30s latches SAFE MODE so non-core hooks
 * stay disabled until explicitly reset without touching any WhatsApp user data.
 */
class BootLoopGuard(
    private val store: CrashCounterStore,
    private val clock: Clock = Clock.SYSTEM,
    private val maxCrashes: Int = DEFAULT_MAX_CRASHES,
    private val windowMs: Long = DEFAULT_WINDOW_MS,
) {
    init {
        require(maxCrashes >= 1) { "maxCrashes must be >= 1" }
        require(windowMs > 0L) { "windowMs must be > 0" }
    }

    @Synchronized
    fun isSafeModeActive(): Boolean = store.load().safeModeLatched

    @Synchronized
    fun recordCrash(nowEpochMs: Long = clock.nowEpochMs()): Boolean {
        val current = store.load()
        val cutoff = nowEpochMs - windowMs
        val recent = current.crashTimestampsMs
            .filter { it in cutoff..nowEpochMs } + nowEpochMs
        val latched = current.safeModeLatched || recent.size >= maxCrashes
        store.save(CrashGuardState(crashTimestampsMs = recent, safeModeLatched = latched))
        return latched
    }

    @Synchronized
    fun exportState(): CrashGuardState = store.load()

    @Synchronized
    fun importState(state: CrashGuardState) {
        store.save(state)
    }

    @Synchronized
    fun resetSafeMode() {
        store.save(CrashGuardState(crashTimestampsMs = emptyList(), safeModeLatched = false))
    }

    companion object {
        const val DEFAULT_MAX_CRASHES: Int = 3
        const val DEFAULT_WINDOW_MS: Long = 30_000L
    }
}

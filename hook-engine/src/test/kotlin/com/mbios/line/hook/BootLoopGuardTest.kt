package com.mbios.line.hook

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BootLoopGuardTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun latchesSafeModeOnThirdCrashWithin30Seconds() {
        var now = 10_000L
        val guard = BootLoopGuard(InMemoryCrashCounterStore(), clock = Clock { now })

        assertFalse(guard.recordCrash())
        assertFalse(guard.isSafeModeActive())

        now = 20_000L
        assertFalse(guard.recordCrash())
        assertFalse(guard.isSafeModeActive())

        now = 39_000L
        assertTrue(guard.recordCrash())
        assertTrue(guard.isSafeModeActive())

        guard.resetSafeMode()
        assertFalse(guard.isSafeModeActive())
    }

    @Test
    fun doesNotLatchWhenCrashesSpreadOutsideWindow() {
        var now = 10_000L
        val guard = BootLoopGuard(InMemoryCrashCounterStore(), clock = Clock { now })

        assertFalse(guard.recordCrash())
        now += 31_000L
        assertFalse(guard.recordCrash())
        now += 31_000L
        assertFalse(guard.recordCrash())
        assertFalse(guard.isSafeModeActive())
    }

    @Test
    fun fileStoreRecoversFromCorruption() {
        val stateFile = tempFolder.newFile("guard.state")
        stateFile.writeText("corrupted=garbage\nt=notanumber\n", Charsets.UTF_8)
        val store = FileCrashCounterStore(stateFile)
        val guard = BootLoopGuard(store, clock = Clock { 100_000L })
        assertFalse(guard.isSafeModeActive())
        assertFalse(guard.recordCrash())
        assertTrue(store.load().crashTimestampsMs.size == 1)
    }

    @Test
    fun fileStoreUsesUniqueTempFilesWithoutLeavingLeftovers() {
        val dir = tempFolder.newFolder("guard_dir")
        val stateFile = java.io.File(dir, "guard.state")
        val store = FileCrashCounterStore(stateFile)
        val threads = (1..4).map { idx ->
            Thread {
                repeat(10) { step ->
                    store.save(
                        CrashGuardState(
                            crashTimestampsMs = listOf((idx * 1000 + step).toLong()),
                            safeModeLatched = false,
                        ),
                    )
                }
            }
        }
        threads.forEach(Thread::start)
        threads.forEach(Thread::join)

        assertTrue(stateFile.isFile)
        val leftovers = dir.listFiles().orEmpty().filter { it.name.endsWith(".tmp") }
        assertTrue("Expected zero leftover .tmp files", leftovers.isEmpty())
    }
}

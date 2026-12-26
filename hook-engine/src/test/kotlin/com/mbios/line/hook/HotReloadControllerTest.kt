package com.mbios.line.hook

import com.mbios.line.contract.ConfigSnapshotContract
import com.mbios.line.contract.SnapshotEncodeResult
import com.mbios.line.contract.WpiosConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HotReloadControllerTest {
    private class DummyHandle(override val executableKey: String) : HookHandleAdapter {
        var unhookCount = 0
        override fun unhook() {
            unhookCount++
        }
    }

    @Test
    fun transfersNeutralStateAndUnhooksOldGeneration() {
        val guard = BootLoopGuard(InMemoryCrashCounterStore(), clock = Clock { 50_000L })
        guard.recordCrash(10_000L)
        guard.recordCrash(20_000L)

        val reader = ConfigReader()
        val enc = ConfigSnapshotContract.encode(
            WpiosConfig.default().copy(masterEnabled = true),
            revision = 7L,
            nonce = "0123456789abcdef0123456789abcdef",
            issuedAtEpochMs = 1_000L,
        ) as SnapshotEncodeResult.Success
        reader.readFromRaw(enc.json)

        val controller = HotReloadController(guard, reader)
        val saved = controller.prepareReload()
        assertNotNull(saved)
        assertTrue(controller.isRetiring())

        val nextGuard = BootLoopGuard(InMemoryCrashCounterStore())
        val nextReader = ConfigReader()
        val nextController = HotReloadController(nextGuard, nextReader)
        val h1 = DummyHandle("A#b")
        val h2 = DummyHandle("C#d")

        val unhooked = nextController.completeReload(saved, listOf(h1, h2))
        assertEquals(2, unhooked)
        assertEquals(1, h1.unhookCount)
        assertEquals(1, h2.unhookCount)
        assertEquals(2, nextController.currentGeneration())
        assertEquals(7L, nextReader.lastRevisionFloor())
        // Does not fabricate a dummy ACK envelope when restoring neutral revision floor.
        assertNull(nextReader.lastAcceptedEnvelope())
        assertEquals(2, nextGuard.exportState().crashTimestampsMs.size)
    }

    @Test
    fun refusesReloadDuringTransaction() {
        val controller = HotReloadController(
            BootLoopGuard(InMemoryCrashCounterStore()),
            ConfigReader(),
        )
        controller.beginTransaction()
        assertNull(controller.prepareReload())
        controller.endTransaction()
        assertNotNull(controller.prepareReload())
    }

    @Test
    fun nullOrPartialSavedStateNeverUnlatchesSafeMode() {
        val guard = BootLoopGuard(InMemoryCrashCounterStore(), clock = Clock { 10_000L })
        guard.recordCrash(1_000L)
        guard.recordCrash(2_000L)
        guard.recordCrash(3_000L)
        assertTrue(guard.isSafeModeActive())

        val controller = HotReloadController(guard, ConfigReader())
        controller.completeReload(savedState = null, oldHandles = emptyList())
        assertTrue(guard.isSafeModeActive())
        assertEquals(3, guard.exportState().crashTimestampsMs.size)

        controller.completeReload(
            savedState = mapOf(HotReloadController.KEY_SAFE_MODE to "false"),
            oldHandles = emptyList(),
        )
        assertTrue(guard.isSafeModeActive())
    }
}

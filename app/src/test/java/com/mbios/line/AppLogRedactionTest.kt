package com.mbios.line

import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogLevel
import com.mbios.line.data.logging.LogRedactor
import com.mbios.line.data.logging.LogTag
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class AppLogRedactionTest {
    @Test
    fun configAssignmentAndSecretsAreRedactedWhileDiffsAndVersionsStay() {
        val tempDir = createTempDirectory("applog_test").toFile()
        var logcatCalls = 0
        try {
            AppLog.configureForTest(
                directory = tempDir,
                minimumLevel = LogLevel.VERBOSE,
                logcatHook = { _, _, _ -> logcatCalls += 1 },
            )
            AppLog.i(LogTag.CONFIG, "payload hideBlueTick=true")
            AppLog.w(LogTag.CONFIG, "auth secret superSensitiveToken99")
            AppLog.d(LogTag.CONFIG, "privacy.hideBlueTick: true → false")
            AppLog.i(LogTag.VERSION, "target version detected: 2.26.42.74")
            AppLog.e(LogTag.APPLY, "failed wallpaper=/data/user/0/x/wallpaper.jpg")
            AppLog.flushNow()

            val serialized = AppLog.serializedBufferForTest()
            assertFalse("Raw config value leaked", serialized.contains("hideBlueTick=true"))
            assertFalse("Raw secret leaked", serialized.contains("superSensitiveToken99"))
            assertFalse("Wallpaper path leaked", serialized.contains("wallpaper.jpg"))
            assertTrue("Missing redacted marker", serialized.contains(LogRedactor.PLACEHOLDER))
            assertTrue("Diff line should stay readable", serialized.contains("privacy.hideBlueTick: true → false"))
            assertTrue("Version string should stay readable", serialized.contains("2.26.42.74"))
            assertTrue("Error hook must fire in debug config", logcatCalls == 1)

            // Cold start persistence check
            val activeFile = File(tempDir, "${AppLog.LOG_FILE_NAME}")
            assertTrue(activeFile.exists() && activeFile.length() > 0L)
            AppLog.configureForTest(directory = tempDir, minimumLevel = LogLevel.VERBOSE)
            AppLog.loadHistory()
            assertTrue(AppLog.snapshot().size == 5)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun ringBufferRotatesAndCapsAtFiveHundredEntries() {
        val tempDir = createTempDirectory("applog_cap").toFile()
        try {
            AppLog.configureForTest(directory = tempDir, minimumLevel = LogLevel.INFO)
            repeat(550) { i ->
                AppLog.i(LogTag.UI, "event count=$i")
            }
            AppLog.flushNow()
            assertTrue(AppLog.snapshot().size == AppLog.MAX_RING_ENTRIES)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}

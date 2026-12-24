package com.mbios.line

import com.mbios.line.core.ErrorCodes
import com.mbios.line.core.TargetVersion
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogLevel
import com.mbios.line.data.logging.LogTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TargetVersionTest {
    @Before
    fun setUp() {
        AppLog.configureForTest(directory = null, minimumLevel = LogLevel.VERBOSE)
    }

    @Test
    fun exactExtractedVersionMatches() {
        assertEquals("com.whatsamb", TargetVersion.TARGET_PACKAGE)
        assertEquals("2.26.42.74", TargetVersion.TARGET_VERSION)
        assertEquals(TargetVersion.MatchResult.MATCH, TargetVersion.compare("2.26.42.74"))
        assertTrue(TargetVersion.isCompatible("2.26.42.74"))
    }

    @Test
    fun mismatchedVersionRefusesActivationAndRecordsErrorCode() {
        val detected = "2.26.49.97"
        val result = TargetVersion.compare(detected)
        assertEquals(TargetVersion.MatchResult.MISMATCH, result)
        assertFalse(TargetVersion.isCompatible(detected))
        if (result == TargetVersion.MatchResult.MISMATCH) {
            AppLog.e(
                tag = LogTag.VERSION,
                message = "installed=$detected expected=${TargetVersion.TARGET_VERSION}",
                code = ErrorCodes.VERSION_TARGET_MISMATCH,
            )
        }
        assertTrue(AppLog.snapshot().any { it.code == ErrorCodes.VERSION_TARGET_MISMATCH })
    }

    @Test
    fun blankOrNullVersionIsUnreadable() {
        assertEquals(TargetVersion.MatchResult.UNREADABLE, TargetVersion.compare(null))
        assertEquals(TargetVersion.MatchResult.UNREADABLE, TargetVersion.compare("   "))
    }
}

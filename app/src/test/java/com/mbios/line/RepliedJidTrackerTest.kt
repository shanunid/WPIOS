package com.mbios.line

import com.mbios.line.xposed.RepliedJidTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RepliedJidTrackerTest {
    @Test
    fun tracksCaseInsensitivelyAndExpiresAfterTtl() {
        var now = 1_000L
        val tracker = RepliedJidTracker(maxEntries = 3, ttlMs = 5_000L, clock = { now })

        tracker.markReplied("User1@S.Whatsapp.Net ")
        assertTrue(tracker.hasRepliedRecently("user1@s.whatsapp.net"))
        assertFalse(tracker.hasRepliedRecently(null))
        assertFalse(tracker.hasRepliedRecently("   "))

        now = 6_000L
        assertTrue(tracker.hasRepliedRecently("user1@s.whatsapp.net"))
        now = 6_001L
        assertFalse(tracker.hasRepliedRecently("user1@s.whatsapp.net"))
        assertEquals(0, tracker.size())
    }

    @Test
    fun evictsEldestEntriesWhenExceedingCap() {
        val now = 10_000L
        val tracker = RepliedJidTracker(maxEntries = 2, ttlMs = 60_000L, clock = { now })

        tracker.markReplied("a@s.whatsapp.net")
        tracker.markReplied("b@s.whatsapp.net")
        tracker.markReplied("c@s.whatsapp.net")

        assertEquals(2, tracker.size())
        assertFalse(tracker.hasRepliedRecently("a@s.whatsapp.net"))
        assertTrue(tracker.hasRepliedRecently("b@s.whatsapp.net"))
        assertTrue(tracker.hasRepliedRecently("c@s.whatsapp.net"))

        tracker.clear()
        assertEquals(0, tracker.size())
    }
}

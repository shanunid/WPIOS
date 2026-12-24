package com.mbios.line.xposed

/**
 * Bounded, TTL-expiring in-memory tracker for JIDs the user has recently replied to.
 * Supports "show blue tick after reply" without persisting or logging personal identifiers.
 */
class RepliedJidTracker(
    private val maxEntries: Int = 256,
    private val ttlMs: Long = 10 * 60 * 1_000L,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val replies = LinkedHashMap<String, Long>(64, 0.75f, true)

    @Synchronized
    fun markReplied(rawJid: String?) {
        val key = rawJid?.trim()?.lowercase().orEmpty()
        if (key.isEmpty()) return
        val now = clock()
        evictExpiredLocked(now)
        replies[key] = now
        while (replies.size > maxEntries) {
            val eldest = replies.entries.iterator()
            if (eldest.hasNext()) {
                eldest.next()
                eldest.remove()
            } else {
                break
            }
        }
    }

    @Synchronized
    fun hasRepliedRecently(rawJid: String?): Boolean {
        val key = rawJid?.trim()?.lowercase().orEmpty()
        if (key.isEmpty()) return false
        val ts = replies[key] ?: return false
        val now = clock()
        return if (now - ts <= ttlMs && now >= ts) {
            true
        } else {
            replies.remove(key)
            false
        }
    }

    @Synchronized
    fun size(): Int {
        evictExpiredLocked(clock())
        return replies.size
    }

    @Synchronized
    fun clear() {
        replies.clear()
    }

    private fun evictExpiredLocked(now: Long) {
        val it = replies.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (now - entry.value > ttlMs || now < entry.value) {
                it.remove()
            }
        }
    }
}

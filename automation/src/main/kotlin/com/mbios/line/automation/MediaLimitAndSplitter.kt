package com.mbios.line.automation

import java.util.Locale

enum class MediaCalibrationOutcome {
    WITHIN_OFFICIAL_BASELINE,
    EXCEEDS_OFFICIAL_SERVER_CAP,
}

data class MediaSendAssessment(
    val outcome: MediaCalibrationOutcome,
    val effectiveBatchCount: Int,
    val effectiveVideoMb: Int,
    val officialDocCapMb: Int,
    val disclosure: String,
)

/**
 * Calibrates #36 Advanced media send presets honestly against official WhatsApp limits
 * (faq.whatsapp.com, 2026-12-25: 100 images/videos, 100 MB 720p / 64 MB 480p video, 2 GB doc).
 */
object MediaLimitPolicy {
    const val OFFICIAL_MAX_BATCH_COUNT: Int = 100
    const val OFFICIAL_MAX_VIDEO_720P_MB: Int = 100
    const val OFFICIAL_MAX_VIDEO_480P_MB: Int = 64
    const val OFFICIAL_MAX_DOC_MB: Int = 2_048

    const val LEGACY_PRESET_BATCH_COUNT: Int = 90
    const val LEGACY_PRESET_VIDEO_MB: Int = 50

    fun assess(
        requestedBatchCount: Int,
        requestedVideoMb: Int,
        is720pOrHigher: Boolean = true,
    ): MediaSendAssessment {
        val videoBaseline = if (is720pOrHigher) OFFICIAL_MAX_VIDEO_720P_MB else OFFICIAL_MAX_VIDEO_480P_MB
        val exceedsBatch = requestedBatchCount > OFFICIAL_MAX_BATCH_COUNT
        val exceedsVideo = requestedVideoMb > videoBaseline
        val outcome = if (exceedsBatch || exceedsVideo) {
            MediaCalibrationOutcome.EXCEEDS_OFFICIAL_SERVER_CAP
        } else {
            MediaCalibrationOutcome.WITHIN_OFFICIAL_BASELINE
        }
        val clampedBelowMin = requestedBatchCount < 1 || requestedVideoMb < 1
        val disclosure = when {
            outcome == MediaCalibrationOutcome.EXCEEDS_OFFICIAL_SERVER_CAP ->
                "Requested preset exceeds official WhatsApp server cap ($OFFICIAL_MAX_BATCH_COUNT media, ${videoBaseline}MB video); server may reject or recompress. Use Document mode up to ${OFFICIAL_MAX_DOC_MB}MB."
            clampedBelowMin ->
                "Preset values below 1 were clamped to minimum 1 (official baseline: $OFFICIAL_MAX_BATCH_COUNT media, ${videoBaseline}MB video, ${OFFICIAL_MAX_DOC_MB}MB doc)."
            else ->
                "Preset is within official WhatsApp baseline ($OFFICIAL_MAX_BATCH_COUNT media, ${videoBaseline}MB video, ${OFFICIAL_MAX_DOC_MB}MB doc)."
        }
        return MediaSendAssessment(
            outcome = outcome,
            effectiveBatchCount = requestedBatchCount.coerceIn(1, OFFICIAL_MAX_BATCH_COUNT),
            effectiveVideoMb = requestedVideoMb.coerceIn(1, videoBaseline),
            officialDocCapMb = OFFICIAL_MAX_DOC_MB,
            disclosure = disclosure,
        )
    }
}

data class StatusTextCheck(
    val charCount: Int,
    val withinTarget250: Boolean,
    val disclosure: String,
)

data class SplitSegment(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val tempRelativePath: String,
) {
    val durationMs: Long get() = endMs - startMs
}

sealed interface StatusSplitterResult {
    data class DirectUpload(val durationMs: Long, val note: String) : StatusSplitterResult
    data class SplitPlanned(
        val segments: List<SplitSegment>,
        val requiredFreeDiskBytes: Long,
        val tempCleanupPaths: List<String>,
        val disclosure: String,
    ) : StatusSplitterResult

    data class Rejected(val reason: String) : StatusSplitterResult
}

/**
 * Pure planning & safety validator for #37 Status enhancement:
 * - Checks 250-char text target.
 * - Compares video against official 90s cap.
 * - Plans optional local auto-splitter up to 7 min (420s) with codec, OOM, disk-space,
 *   and deterministic temp-file cleanup checks.
 */
object StatusSplitterPlan {
    const val TEXT_TARGET_CHARS: Int = 250
    const val OFFICIAL_MAX_STATUS_SEC: Int = 90
    const val MAX_AUTO_SPLIT_TOTAL_SEC: Int = 420 // 7 minutes
    const val MAX_INPUT_BYTES: Long = 512L * 1024L * 1024L
    const val MIN_HEAP_HEADROOM_BYTES: Long = 32L * 1024L * 1024L
    private val ALLOWED_VIDEO_CODECS = setOf("video/avc", "video/hevc")

    fun checkTextStatus(text: String): StatusTextCheck {
        val codePointCount = text.codePointCount(0, text.length)
        return StatusTextCheck(
            charCount = codePointCount,
            withinTarget250 = codePointCount <= TEXT_TARGET_CHARS,
            disclosure = if (codePointCount <= TEXT_TARGET_CHARS) {
                "Within 250-character target; server display/truncation may still vary by client version."
            } else {
                "Exceeds 250-character target ($codePointCount chars); WhatsApp server may reject or truncate."
            },
        )
    }

    fun planVideo(
        jobId: String,
        durationMs: Long,
        sourceSizeBytes: Long,
        mimeCodec: String,
        availableDiskBytes: Long,
        availableHeapBytes: Long,
        autoSplitEnabled: Boolean,
        segmentSeconds: Int = OFFICIAL_MAX_STATUS_SEC,
    ): StatusSplitterResult {
        if (!SAFE_JOB_ID_REGEX.matches(jobId)) {
            return StatusSplitterResult.Rejected("Invalid splitter jobId")
        }
        if (durationMs <= 0L || sourceSizeBytes <= 0L) {
            return StatusSplitterResult.Rejected("Video duration and size must be positive")
        }
        if (sourceSizeBytes > MAX_INPUT_BYTES) {
            return StatusSplitterResult.Rejected("Source video exceeds ${MAX_INPUT_BYTES / (1024 * 1024)}MB safety limit")
        }
        if (mimeCodec.trim().lowercase(Locale.ROOT) !in ALLOWED_VIDEO_CODECS) {
            return StatusSplitterResult.Rejected("Unsupported codec for local splitting: $mimeCodec")
        }
        val officialCapMs = OFFICIAL_MAX_STATUS_SEC * 1_000L
        if (durationMs <= officialCapMs) {
            return StatusSplitterResult.DirectUpload(
                durationMs = durationMs,
                note = "Within official ${OFFICIAL_MAX_STATUS_SEC}s status video limit; no splitting needed.",
            )
        }
        if (!autoSplitEnabled) {
            return StatusSplitterResult.Rejected(
                "Official WhatsApp status video limit is ${OFFICIAL_MAX_STATUS_SEC}s; enable local auto-splitter for clips up to 7 min.",
            )
        }
        if (durationMs > MAX_AUTO_SPLIT_TOTAL_SEC * 1_000L) {
            return StatusSplitterResult.Rejected(
                "Video exceeds maximum ${MAX_AUTO_SPLIT_TOTAL_SEC / 60}-minute auto-split ceiling.",
            )
        }
        if (availableHeapBytes < MIN_HEAP_HEADROOM_BYTES) {
            return StatusSplitterResult.Rejected("Insufficient memory headroom to avoid OOM during splitting")
        }
        val requiredDisk = sourceSizeBytes * 2L + (sourceSizeBytes / 5L) // 2.2x safety headroom
        if (availableDiskBytes < requiredDisk) {
            return StatusSplitterResult.Rejected(
                "Insufficient free disk space (need $requiredDisk bytes for safe splitting + cleanup)",
            )
        }

        val effectiveSegMs = segmentSeconds.coerceIn(30, OFFICIAL_MAX_STATUS_SEC) * 1_000L
        val segments = mutableListOf<SplitSegment>()
        var cursor = 0L
        var index = 0
        while (cursor < durationMs) {
            val end = minOf(durationMs, cursor + effectiveSegMs)
            val path = "cache/wpios_split/${jobId}_part_${index}.mp4"
            segments += SplitSegment(index = index, startMs = cursor, endMs = end, tempRelativePath = path)
            cursor = end
            index++
        }
        val cleanup = segments.map(SplitSegment::tempRelativePath)
        return StatusSplitterResult.SplitPlanned(
            segments = segments,
            requiredFreeDiskBytes = requiredDisk,
            tempCleanupPaths = cleanup,
            disclosure = "Server still enforces ${OFFICIAL_MAX_STATUS_SEC}s per status clip; uploading ${segments.size} local segments. Delete temp files on finish or error.",
        )
    }

    private val SAFE_JOB_ID_REGEX = Regex("^[A-Za-z0-9_-]{1,32}$")
}

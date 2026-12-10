package com.clipad.app

data class MinuteSegment(
    val index: Int,
    val sourceStartMs: Long,
    val sourceEndMs: Long,
    val adInsertAtMs: Long,
    val expectedOutputDurationMs: Long
)

object SegmentPlanner {
    const val SEGMENT_LENGTH_MS = 60_000L
    const val AD_INSERT_OFFSET_MS = 30_000L

    fun create(sourceDurationMs: Long, adDurationMs: Long): List<MinuteSegment> {
        require(sourceDurationMs >= SEGMENT_LENGTH_MS) { "Исходное видео короче одной минуты." }
        require(adDurationMs > 0L) { "Длительность рекламного ролика не определена." }

        val count = (sourceDurationMs / SEGMENT_LENGTH_MS).toInt()
        return (0 until count).map { index ->
            val start = index * SEGMENT_LENGTH_MS
            val end = start + SEGMENT_LENGTH_MS
            MinuteSegment(
                index = index + 1,
                sourceStartMs = start,
                sourceEndMs = end,
                adInsertAtMs = start + AD_INSERT_OFFSET_MS,
                expectedOutputDurationMs = SEGMENT_LENGTH_MS + adDurationMs
            )
        }
    }

    fun discardedRemainderMs(sourceDurationMs: Long): Long =
        sourceDurationMs.coerceAtLeast(0L) % SEGMENT_LENGTH_MS
}

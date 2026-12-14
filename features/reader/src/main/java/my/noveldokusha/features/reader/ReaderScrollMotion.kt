package my.noveldokusha.features.reader

/** Frame time comes from Choreographer, including 90/120 Hz displays. */
internal class ReaderScrollMotion {
    private var lastFrame: Long? = null
    private var remainder = 0.0

    fun reset() {
        lastFrame = null
        remainder = 0.0
    }

    fun advance(frameNanos: Long, speedPxPerSecond: Float): Int {
        val previous = lastFrame
        lastFrame = frameNanos
        if (previous == null || frameNanos <= previous) return 0
        // Never catch up an entire stalled UI interval with a visible jump.
        val elapsed = (frameNanos - previous).coerceAtMost(50_000_000L)
        val distance = remainder + speedPxPerSecond.toDouble() * elapsed / 1_000_000_000.0
        val whole = distance.toInt()
        remainder = distance - whole
        return whole
    }
}

/** Negative row slots are reserved for non-paragraph chapter decorations. */
internal fun stableReaderRowId(chapterIndex: Int, slot: Long): Long =
    (chapterIndex.toLong() shl 32) or (slot and 0xFFFFFFFFL)

package my.noveldokusha.features.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderScrollMotionTest {
    @Test fun sameSpeedAt60_90_120Hz() {
        for (hz in listOf(60, 90, 120)) {
            val motion = ReaderScrollMotion()
            var distance = 0
            for (i in 0..hz * 10) {
                distance += motion.advance(i * 1_000_000_000L / hz, 42f)
            }
            assertTrue("hz=$hz distance=$distance", distance in 419..420)
        }
    }

    @Test fun reverseAndResetWithoutCatchup() {
        val motion = ReaderScrollMotion()
        motion.advance(0L, 100f)
        assertEquals(2, motion.advance(20_000_000L, 100f))
        assertEquals(-2, motion.advance(40_000_000L, -100f))
        motion.reset()
        assertEquals(0, motion.advance(10_000_000_000L, 100f))
        assertEquals(5, motion.advance(20_000_000_000L, 100f))
    }

    @Test fun decorationsDoNotCollideWithParagraphsOrOtherChapters() {
        val ids = (0..2).flatMap { chapter ->
            (-9L..100L).map { stableReaderRowId(chapter, it) }
        }
        assertEquals(ids.size, ids.toSet().size)
    }
}

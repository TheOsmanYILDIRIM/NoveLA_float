package my.noveldokusha.features.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalogScrollSpeedTest {
    @Test fun neutralMovesSlowly() = assertEquals(42f, analogScrollSpeed(0f), 0.001f)
    @Test fun upwardDragAccelerates() {
        assertTrue(analogScrollSpeed(30f) > analogScrollSpeed(0f))
        assertEquals(360f, analogScrollSpeed(1000f), 0.001f)
    }
    @Test fun downwardDragSlowsAndReverses() {
        assertTrue(analogScrollSpeed(-10f) in 0f..42f)
        assertTrue(analogScrollSpeed(-30f) < 0f)
        assertEquals(-240f, analogScrollSpeed(-1000f), 0.001f)
    }
}

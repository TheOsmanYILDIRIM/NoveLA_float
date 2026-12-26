package my.noveldokusha.features.reader.ui

import org.junit.Assert.*
import org.junit.Test

class ReaderPaletteTest {
    @Test fun roundTripEveryEffect() {
        for(effect in PaletteEffect.entries){
            val p=ReaderPalette(0xFF123456.toInt(),0xFFFEDCBA.toInt(),0xFF89ABCD.toInt(),effect,73,270)
            assertEquals(p,ReaderPalette.decode(p.encode()))
        }
    }
    @Test fun oldValuesAndMalformedStringsDoNotBecomePalettes() {
        listOf("","paper","background_file:a.png","palette:1:bad","palette:1:FF112233:FF445566:auto:FLAT:101:90").forEach{
            assertNull(ReaderPalette.decode(it))
        }
    }
    @Test fun contrastMatchesOriginalSignedRgbAlgorithm() {
        assertEquals(0xFF000000.toInt(),paletteContrast(0xFFFFFFFF.toInt(),100f))
        assertEquals(0xFFFFFFFF.toInt(),paletteContrast(0xFF000000.toInt(),100f))
        assertEquals(0xFF123456.toInt(),paletteContrast(0xFF123456.toInt(),0f))
        assertEquals(0xFF001A3C.toInt(),paletteContrast(0xFF123456.toInt(),-10f))
    }
    @Test fun hexValidationAndAccentFallback() {
        assertEquals(0xFF123456.toInt(),parsePaletteHex("#123456"))
        assertNull(parsePaletteHex("invalid"))
        assertNull(parsePaletteHex("ABC"))
        assertEquals(0xFFFFFFFF.toInt(),readableInk(0xFF000000.toInt()))
        assertEquals(0xFF000000.toInt(),readableInk(0xFFFFFFFF.toInt()))
    }
}

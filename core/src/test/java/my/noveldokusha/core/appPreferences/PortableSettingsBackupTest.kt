package my.noveldokusha.core.appPreferences

import android.content.Context
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PortableSettingsBackupTest {
    @Test fun restoresAppearanceAndOrdinaryPreferencesWithCorrectTypes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = AppPreferences(context)
        val raw = PreferenceManager.getDefaultSharedPreferences(context)
        raw.edit().clear().commit()
        prefs.READER_FONT_SIZE.value = 23f
        prefs.READER_FONT_FAMILY.value = "font_file:MyFont.ttf"
        prefs.READER_BACKGROUND_IMAGE.value = "background_file:paper.png"
        prefs.READER_ENGRAVING_INTENSITY.value = 71f
        prefs.READER_TEXT_BOLD.value = true
        prefs.FLOATING_TTS_OPACITY.value = .4f
        prefs.BOOKS_GRID_COLUMNS.value = 4
        prefs.LIBRARY_SELECTED_GENRES.value = setOf("Fantasy")
        prefs.EXPORT_DIRECTORY_URI.value = "content://device-specific"
        raw.edit().putString("READER_SAVED_APPEARANCES", """[{"name":"Paper","values":{"READER_FONT_FAMILY":"font_file:MyFont.ttf","READER_BACKGROUND_IMAGE":"background_file:paper.png"}}]""").commit()
        val backup = prefs.exportPortableSettings()
        assertFalse(backup.has("EXPORT_DIRECTORY_URI"))
        assertFalse(backup.has("TRANSLATION_GEMINI_API_KEY"))
        raw.edit().clear().commit()
        prefs.restorePortableSettings(backup)
        assertEquals(23f, prefs.READER_FONT_SIZE.value, .001f)
        assertEquals("font_file:MyFont.ttf", prefs.READER_FONT_FAMILY.value)
        assertEquals("background_file:paper.png", prefs.READER_BACKGROUND_IMAGE.value)
        assertEquals(71f, prefs.READER_ENGRAVING_INTENSITY.value, .001f)
        assertTrue(prefs.READER_TEXT_BOLD.value)
        assertEquals(.4f, prefs.FLOATING_TTS_OPACITY.value, .001f)
        assertEquals(4, prefs.BOOKS_GRID_COLUMNS.value)
        assertEquals(setOf("Fantasy"), prefs.LIBRARY_SELECTED_GENRES.value)
        assertTrue(raw.getString("READER_SAVED_APPEARANCES", "")!!.contains("Paper"))
        assertEquals("", prefs.EXPORT_DIRECTORY_URI.value)
        prefs.restorePortableSettings(JSONObject().put("READER_FONT_SIZE", "bad").put("READER_FONT_FAMILY", "font_file:../bad.ttf"))
        assertEquals(23f, prefs.READER_FONT_SIZE.value, .001f)
        assertEquals("font_file:MyFont.ttf", prefs.READER_FONT_FAMILY.value)
    }

    @Test fun backgroundArchiveRoundTripAndInvalidEntryRejected() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = java.nio.file.Files.createTempDirectory("appearance-test").toFile()
        try {
            val source = java.io.File(root, "source")
            val folder = java.io.File(source, "backgrounds").apply { mkdirs() }
            val png = java.io.File(folder, "paper.png")
            val bitmap = android.graphics.Bitmap.createBitmap(2, 2, android.graphics.Bitmap.Config.ARGB_8888)
            png.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            val bytes = java.io.ByteArrayOutputStream()
            java.util.zip.ZipOutputStream(bytes).use { AppearanceBackupAssets.write(source, it) }
            val staged = AppearanceBackupAssets.Restore(java.io.File(root, "stage"))
            java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(bytes.toByteArray())).use { zip ->
                val entry = zip.nextEntry
                assertEquals("appearance/backgrounds/paper.png", entry.name)
                staged.stage(entry.name, zip)
                assertNull(zip.nextEntry)
            }
            val dest = java.io.File(root, "destination").apply { mkdirs() }
            staged.publish(dest)
            assertArrayEquals(png.readBytes(), java.io.File(dest, "backgrounds/paper.png").readBytes())
            assertTrue(runCatching {
                staged.stage("appearance/backgrounds/../bad.png", java.io.ByteArrayInputStream(byteArrayOf(1)))
            }.isFailure)
            staged.close()
            assertFalse(java.io.File(root, "stage").exists())
        } finally { root.deleteRecursively() }
    }

    @Test fun assetNamesRejectTraversalAndWrongTypes() {
        assertTrue(AppearanceBackupAssets.validName("fonts", "MyFont.ttf"))
        assertTrue(AppearanceBackupAssets.validName("backgrounds", "paper.webp"))
        assertFalse(AppearanceBackupAssets.validName("fonts", "../bad.ttf"))
        assertFalse(AppearanceBackupAssets.validName("fonts", "bad.png"))
        assertFalse(AppearanceBackupAssets.validName("backgrounds", "a/b.png"))
        assertFalse(AppearanceBackupAssets.validReference("background_file:../../bad.png"))
    }
}

package my.noveldokusha.core.appPreferences

import android.graphics.BitmapFactory
import android.graphics.Typeface
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Imported assets are part of settings even when book-cover backup is disabled. */
object AppearanceBackupAssets {
    const val PREFIX = "appearance/"
    private const val MAX_TOTAL_BYTES = 500L * 1024 * 1024
    private val safeName = Regex("[A-Za-z0-9._-]{1,240}")
    private val extensions = mapOf("fonts" to setOf("ttf", "otf"),
        "backgrounds" to setOf("jpg", "jpeg", "png", "gif", "webp"))
    private fun maxBytes(folder: String) = if (folder == "fonts") 100L * 1024 * 1024 else 20L * 1024 * 1024

    fun validName(folder: String, name: String): Boolean =
        safeName.matches(name) && !name.contains("..") && name.substringAfterLast('.').lowercase() in extensions[folder].orEmpty()

    fun validReference(value: String): Boolean = when {
        value.startsWith("font_file:") -> validName("fonts", value.removePrefix("font_file:"))
        value.startsWith("background_file:") -> validName("backgrounds", value.removePrefix("background_file:"))
        else -> true
    }

    fun write(filesDir: File, zip: ZipOutputStream) {
        var total = 0L
        for (folder in extensions.keys) {
            val dir = File(filesDir, folder)
            for (file in dir.listFiles().orEmpty().sortedBy { it.name }) {
                if (!file.isFile || !validName(folder, file.name) ||
                    file.canonicalFile.parentFile != dir.canonicalFile) continue
                val size = file.length()
                total += size
                if (size !in 1L..maxBytes(folder) || total > MAX_TOTAL_BYTES)
                    throw IOException("Appearance backup exceeds asset size limit: " + file.name)
                zip.putNextEntry(ZipEntry(PREFIX + folder + "/" + file.name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** Stage and validate before publishing; never write arbitrary archive paths. */
    class Restore(private val staging: File) {
        private var total = 0L
        private val seen = mutableSetOf<String>()
        fun stage(entry: String, input: InputStream) {
            val parts = entry.removePrefix(PREFIX).split('/')
            if (!entry.startsWith(PREFIX) || parts.size != 2 || !validName(parts[0], parts[1]) ||
                !seen.add(entry)) throw IOException("Invalid or duplicate appearance entry")
            val (folder, name) = parts
            val file = File(File(staging, folder).apply { mkdirs() }, name)
            var size = 0L
            file.outputStream().use { output ->
                val buffer = ByteArray(32768)
                while (true) {
                    val n = input.read(buffer)
                    if (n == -1) break
                    size += n
                    total += n
                    if (size > maxBytes(folder) || total > MAX_TOTAL_BYTES)
                        throw IOException("Appearance backup exceeds size limit")
                    output.write(buffer, 0, n)
                }
            }
            if (size == 0L) throw IOException("Empty appearance asset")
            if (folder == "backgrounds") {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, options)
                if (options.outWidth <= 0 || options.outHeight <= 0)
                    throw IOException("Invalid background image")
            } else {
                try { Typeface.createFromFile(file) }
                catch (e: Exception) { throw IOException("Invalid font", e) }
            }
        }

        fun publish(filesDir: File) {
            for (folder in extensions.keys) {
                val source = File(staging, folder)
                val files = source.listFiles().orEmpty()
                if (files.isEmpty()) continue
                val dest = File(filesDir, folder)
                if (!dest.isDirectory && !dest.mkdirs()) throw IOException("Cannot create appearance directory")
                if (dest.canonicalFile.parentFile != filesDir.canonicalFile)
                    throw IOException("Invalid appearance directory")
                for (file in files) {
                    val target = File(dest, file.name)
                    if (target.canonicalFile.parentFile != dest.canonicalFile)
                        throw IOException("Invalid appearance destination")
                    val temp = File.createTempFile(".restore-", ".tmp", dest)
                    try {
                        file.copyTo(temp, overwrite = true)
                        Files.move(temp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                    } finally { temp.delete() }
                }
            }
        }

        fun close() { staging.deleteRecursively() }
    }
}

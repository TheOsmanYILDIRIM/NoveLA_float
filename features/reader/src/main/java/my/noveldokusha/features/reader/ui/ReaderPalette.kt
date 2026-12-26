package my.noveldokusha.features.reader.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.toArgb
import my.noveldokusha.coreui.theme.ReaderColorConfig
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

internal enum class PaletteEffect { FLAT, LINEAR, RADIAL, MULTI, VIGNETTE, PAPER, GRAIN }

/** The existing background preference and saved profiles carry the complete palette.
 * No new database or backup schema; old preset IDs and image paths are untouched. */
internal data class ReaderPalette(
    val base: Int,
    val secondary: Int = 0xFF7098A0.toInt(),
    val accent: Int? = null,
    val effect: PaletteEffect = PaletteEffect.FLAT,
    val strength: Int = 35,
    val angle: Int = 90,
) {
    fun encode(): String = listOf("palette", "1", paletteHex(base), paletteHex(secondary),
        accent?.let(::paletteHex) ?: "auto", effect.name, strength.coerceIn(0, 100),
        angle.coerceIn(0, 360)).joinToString(":")

    companion object {
        fun decode(value: String): ReaderPalette? {
            if (!value.startsWith("palette:1:") || value.length > 128) return null
            val parts = value.split(':')
            if (parts.size != 8) return null
            val base = parsePaletteHex(parts[2]) ?: return null
            val secondary = parsePaletteHex(parts[3]) ?: return null
            val accent = if (parts[4] == "auto") null else parsePaletteHex(parts[4]) ?: return null
            val effect = PaletteEffect.entries.firstOrNull { it.name == parts[5] } ?: return null
            val strength = parts[6].toIntOrNull()?.takeIf { it in 0..100 } ?: return null
            val angle = parts[7].toIntOrNull()?.takeIf { it in 0..360 } ?: return null
            return ReaderPalette(base, secondary, accent, effect, strength, angle)
        }
    }
}

internal fun paletteHex(color: Int): String = String.format(Locale.ROOT, "%08X", color)
internal fun parsePaletteHex(value: String): Int? {
    val hex = value.trim().removePrefix("#")
    if (hex.length !in listOf(6, 8) || !hex.all { it in '0'..'9' || it.lowercaseChar() in 'a'..'f' }) return null
    return (hex.takeLast(6).toLong(16) or 0xFF000000L).toInt()
}
private fun channel(c: Int, shift: Int) = (c ushr shift) and 255
private fun rgb(r: Int, g: Int, b: Int) =
    0xFF000000.toInt() or (r.coerceIn(0,255) shl 16) or (g.coerceIn(0,255) shl 8) or b.coerceIn(0,255)
internal fun blendPalette(a: Int, b: Int, amount: Float): Int {
    val t = amount.coerceIn(0f, 1f)
    fun mix(shift: Int) = (channel(a, shift) + (channel(b, shift) - channel(a, shift)) * t).toInt()
    return rgb(mix(16), mix(8), mix(0))
}

/** Preserves the original reader's signed RGB contrast adjustment exactly. */
internal fun paletteContrast(base: Int, offset: Float): Int {
    val r = channel(base,16); val g = channel(base,8); val b = channel(base,0)
    val luminance = (0.2126f*r + 0.7152f*g + 0.0722f*b)/255f
    val delta = (if (luminance >= .5f) -1f else 1f) * offset.coerceIn(-100f,100f)*2.55f
    return rgb((r+delta).toInt(),(g+delta).toInt(),(b+delta).toInt())
}

private fun relativeLuminance(color: Int): Double {
    fun linear(shift: Int): Double {
        val v = channel(color, shift)/255.0
        return if (v <= .04045) v/12.92 else Math.pow((v+.055)/1.055, 2.4)
    }
    return .2126*linear(16)+.7152*linear(8)+.0722*linear(0)
}
internal fun readableInk(base: Int): Int =
    if (relativeLuminance(base) > .179) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()

/** Representative color over the central reading region; no per-row pixel sampling. */
internal fun ReaderPalette.contrastBase(): Int = when(effect) {
    PaletteEffect.MULTI -> blendPalette(base,secondary,strength.coerceIn(0,100)/200f)
    PaletteEffect.RADIAL -> blendPalette(base,0xFFFFFFFF.toInt(),strength.coerceIn(0,100)/1000f)
    else -> base
}

internal fun ReaderPalette.effectiveAccent(): Int =
    accent ?: blendPalette(base, readableInk(base), .68f)

internal fun ReaderPalette.readerColors(): ReaderColorConfig {
    val ink = readableInk(base)
    val surface = blendPalette(base, ink, .055f)
    val variant = blendPalette(base, ink, .12f)
    val primary = effectiveAccent()
    return ReaderColorConfig(
        background = Color(base), onBackground = Color(ink),
        surface = Color(surface), onSurface = Color(readableInk(surface)),
        surfaceVariant = Color(variant), onSurfaceVariant = Color(readableInk(variant)),
        primary = Color(primary), onPrimary = Color(readableInk(primary)),
        outline = Color(blendPalette(base, ink, .4f)),
        surfaceContainer = Color(surface), surfaceContainerHigh = Color(variant),
    )
}

/** Shared by the real reader and its preview. Brushes and texture points are cached
 * for the viewport, not for every paragraph or scroll event. No bitmap allocations. */
internal fun Modifier.readerPaletteBackground(palette: ReaderPalette): Modifier = drawWithCache {
    val base = Color(palette.base)
    val amount = palette.strength.coerceIn(0,100) / 100f
    val dark = Color(blendPalette(palette.base, 0xFF000000.toInt(), amount*.42f))
    val light = Color(blendPalette(palette.base, 0xFFFFFFFF.toInt(), amount*.32f))
    val center = Offset(size.width/2, size.height/2)
    val radians = palette.angle*Math.PI/180
    val dx = cos(radians).toFloat()
    val dy = sin(radians).toFloat()
    val extent = (abs(dx)*size.width+abs(dy)*size.height)/2f
    val vector = Offset(dx*extent,dy*extent)
    val radius = sqrt(size.width*size.width+size.height*size.height).coerceAtLeast(1f)/2f
    val brush = when (palette.effect) {
        PaletteEffect.LINEAR -> Brush.linearGradient(listOf(light,base,dark), center-vector, center+vector)
        PaletteEffect.MULTI -> Brush.linearGradient(listOf(base,Color(blendPalette(palette.base,palette.secondary,amount))),
            center-vector,center+vector)
        PaletteEffect.RADIAL -> Brush.radialGradient(listOf(light,base,dark),center,radius)
        PaletteEffect.VIGNETTE -> Brush.radialGradient(listOf(base,base,dark),center,radius)
        else -> null
    }
    val dots = if (palette.effect in listOf(PaletteEffect.PAPER,PaletteEffect.GRAIN) && amount > 0f) {
        val random = Random(337)
        val count = (size.width*size.height/180f).toInt().coerceIn(0,4800)
        List(count) { Offset(random.nextFloat()*size.width,random.nextFloat()*size.height) }
    } else emptyList()
    onDrawBehind {
        drawRect(base)
        brush?.let { drawRect(it) }
        if (dots.isNotEmpty()) {
            val alpha = amount*(if (palette.effect == PaletteEffect.PAPER) .13f else .25f)
            drawPoints(dots,PointMode.Points,Color(readableInk(palette.base)).copy(alpha=alpha),
                strokeWidth=if (palette.effect == PaletteEffect.PAPER) 1.4f else 1f)
        }
    }
}

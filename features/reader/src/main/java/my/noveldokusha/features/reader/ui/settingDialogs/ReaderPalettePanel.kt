package my.noveldokusha.features.reader.ui.settingDialogs

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import my.noveldokusha.features.reader.tools.BackgroundImageLoader
import my.noveldokusha.features.reader.ui.*
import kotlin.math.roundToInt

private val quickColors = listOf(0xFFF5F0E8,0xFFE1E8DE,0xFFE8E4EE,0xFF152A28,
    0xFF18212E,0xFF30251D,0xFF111111,0xFF000000).map { it.toInt() }
private fun PaletteEffect.title() = when(this) {
    PaletteEffect.FLAT -> "Düz"
    PaletteEffect.LINEAR -> "Gradyan"
    PaletteEffect.RADIAL -> "Radyal"
    PaletteEffect.MULTI -> "İki renk"
    PaletteEffect.VIGNETTE -> "Vinyet"
    PaletteEffect.PAPER -> "Kâğıt"
    PaletteEffect.GRAIN -> "Gren"
}

@Composable
internal fun ReaderPalettePanel(
    section: Int,
    background: String,
    textColor: String,
    contrastMode: Boolean,
    offset: Float,
    onBackground: (String)->Unit,
    onTextColor: (String)->Unit,
    onContrastMode: (Boolean)->Unit,
    onOffset: (Float)->Unit,
    onApplyHighlight: (String)->Unit = {},
) {
    val fallback = MaterialTheme.colorScheme.background.toArgb()
    val previous = ReaderPalette.decode(background)
    val preset = ReaderBackgroundPresets.firstOrNull { it.id == background }
    val initial = previous ?: ReaderPalette(preset?.colors?.let { it[it.size/2].toArgb() } ?: fallback)
    var draft by remember(background, fallback) { mutableStateOf(initial) }
    var ink by remember(textColor, fallback) { mutableIntStateOf(parsePaletteHex(textColor) ?: readableInk(initial.base)) }
    var contrast by remember(offset) { mutableFloatStateOf(offset) }
    var target by remember { mutableIntStateOf(0) }
    fun commit(palette: ReaderPalette) { draft = palette; onBackground(palette.encode()) }
    val showOriginalImage = BackgroundImageLoader.isImported(background) && draft == initial
    val showOriginalPreset = preset != null && draft == initial
    val previewInk = if (contrastMode) paletteContrast(draft.contrastBase(),contrast) else ink

    Column(Modifier.padding(horizontal=12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        val previewBackground = if (showOriginalPreset && preset != null)
            Modifier.background(Brush.verticalGradient(preset.colors)) else Modifier.readerPaletteBackground(draft)
        Box(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(12.dp))
            .then(previewBackground)) {
            if (showOriginalImage) AsyncImage(model=BackgroundImageLoader.resolveFile(background),
                contentDescription=null,contentScale=ContentScale.Crop,modifier=Modifier.fillMaxSize())
            Column(Modifier.align(Alignment.CenterStart).padding(horizontal=16.dp)) {
                Text("Bir yolculuğun başlangıcı", color=Color(previewInk),fontSize=13.sp,maxLines=1)
                Text("Rüzgâr, uzak tepelerin arasından sessizce geçip gitti.",color=Color(previewInk),fontSize=12.sp,maxLines=2)
            }
        }
        if (section==0) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                FilterChip(selected=target==0,onClick={target=0},label={Text("Zemin")},modifier=Modifier.weight(1f))
                FilterChip(selected=target==1,onClick={target=1},label={Text("Yazı")},modifier=Modifier.weight(1f))
                FilterChip(selected=target==2,onClick={target=2},label={Text("Vurgu")},modifier=Modifier.weight(1f))
            }
            if (target==1) {
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected=contrastMode,onClick={onContrastMode(true)},label={Text("Kontrast")})
                    FilterChip(selected=!contrastMode,onClick={onContrastMode(false)},label={Text("Manuel")})
                }
            }
            if (target==1 && contrastMode) {
                PaletteSlider("Kontrast",contrast,-100f..100f,{contrast=it},{onOffset(contrast)})
            } else {
                val color = when(target){1->ink;2->draft.effectiveAccent();else->draft.base}
                HsvPalettePicker(color, onPreview={ value ->
                    when(target){1->ink=value;2->draft=draft.copy(accent=value);else->draft=draft.copy(base=value)}
                },onCommit={
                    if(target==1) onTextColor(paletteHex(ink)) else commit(draft)
                })
                if (target==2) Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick={commit(draft.copy(accent=null))}) { Text("Otomatik") }
                    TextButton(onClick={onApplyHighlight(paletteHex(draft.effectiveAccent()))}) { Text("TTS'ye uygula") }
                }
            }
            if (target==0) LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                items(quickColors){c->
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Color(c))
                        .border(if(c==draft.base) 3.dp else 1.dp,MaterialTheme.colorScheme.outline,CircleShape)
                        .semantics{contentDescription="Zemin #"+paletteHex(c).takeLast(6)}
                        .clickable{commit(draft.copy(base=c))})
                }
            }
        } else if(section==1) {
            LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                items(PaletteEffect.entries.toList()){effect->
                    Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.width(78.dp)
                        .clickable{commit(draft.copy(effect=effect))}) {
                        Box(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(10.dp))
                            .readerPaletteBackground(draft.copy(effect=effect,strength=if(draft.strength==0)35 else draft.strength))
                            .border(if(draft.effect==effect)2.dp else 1.dp,MaterialTheme.colorScheme.outline,RoundedCornerShape(10.dp)))
                        Text(effect.title(),fontSize=11.sp,modifier=Modifier.padding(top=4.dp))
                    }
                }
            }
            if(draft.effect!=PaletteEffect.FLAT) {
                PaletteSlider("Yoğunluk",draft.strength.toFloat(),0f..100f,
                    {draft=draft.copy(strength=it.roundToInt())},{commit(draft)})
            }
            if(draft.effect in listOf(PaletteEffect.LINEAR,PaletteEffect.MULTI)){
                PaletteSlider("Yön",draft.angle.toFloat(),0f..360f,
                    {draft=draft.copy(angle=it.roundToInt())},{commit(draft)})
            }
            if(draft.effect==PaletteEffect.MULTI){
                Text("İkinci renk",style=MaterialTheme.typography.labelMedium)
                HsvPalettePicker(draft.secondary,{draft=draft.copy(secondary=it)},{commit(draft)})
            }
        }
    }
}

@Composable
private fun PaletteSlider(label:String,value:Float,range:ClosedFloatingPointRange<Float>,
                          onPreview:(Float)->Unit,onCommit:()->Unit){
    Column {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            Text(label,style=MaterialTheme.typography.labelMedium)
            Text(value.roundToInt().toString(),style=MaterialTheme.typography.labelMedium)
        }
        Slider(value=value.coerceIn(range.start,range.endInclusive),onValueChange=onPreview,
            valueRange=range,onValueChangeFinished=onCommit,modifier=Modifier.height(36.dp))
    }
}

/** HSV changes update the small preview during dragging; persisted state commits on release.
 * The hex field and native sliders provide accessible non-gesture alternatives. */
@Composable
private fun HsvPalettePicker(color:Int,onPreview:(Int)->Unit,onCommit:()->Unit) {
    var hex by remember(color){mutableStateOf(paletteHex(color).takeLast(6))}
    // Keep the chosen hue even when saturation/value makes the actual color grey or black.
    val hsv = remember { FloatArray(3) }
    var hue by remember { mutableFloatStateOf(0f) }
    var sat by remember { mutableFloatStateOf(0f) }
    var brightness by remember { mutableFloatStateOf(0f) }
    var last by remember { mutableIntStateOf(0) }
    var fine by remember { mutableStateOf(false) }
    val commitLatest by rememberUpdatedState(onCommit)
    val previewLatest by rememberUpdatedState(onPreview)
    LaunchedEffect(color) {
        if(color!=last){
            android.graphics.Color.colorToHSV(color,hsv)
            hue=hsv[0];sat=hsv[1];brightness=hsv[2];last=color
        }
    }
    fun update(){ val result=Color.hsv(hue.coerceIn(0f,359.999f),sat,brightness).toArgb();last=result;previewLatest(result) }
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(10.dp)).background(Color(color))
            .border(1.dp,MaterialTheme.colorScheme.outline,RoundedCornerShape(10.dp)))
        OutlinedTextField(value=hex,onValueChange={hex=it.take(7)},singleLine=true,label={Text("HEX")},
            modifier=Modifier.weight(1f),isError=hex.isNotEmpty()&&parsePaletteHex(hex)==null)
        TextButton(enabled=parsePaletteHex(hex)!=null,onClick={parsePaletteHex(hex)?.let{onPreview(it);onCommit()}}){Text("Uygula")}
    }
    Box(Modifier.fillMaxWidth().height(88.dp).clip(RoundedCornerShape(10.dp))
        .background(Brush.horizontalGradient(listOf(Color.White,Color.hsv(hue.coerceIn(0f,359.999f),1f,1f))))
        .semantics { contentDescription = "Renk alanı; doygunluk ve parlaklık" }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed=false)
                fun select(position: Offset) {
                    sat=(position.x/size.width.coerceAtLeast(1)).coerceIn(0f,1f)
                    brightness=(1f-position.y/size.height.coerceAtLeast(1)).coerceIn(0f,1f)
                    update()
                }
                select(down.position)
                down.consume()
                while(true) {
                    val event=awaitPointerEvent()
                    val change=event.changes.firstOrNull{it.id==down.id} ?: break
                    select(change.position)
                    change.consume()
                    if(!change.pressed) break
                }
                commitLatest()
            }
        }) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.verticalGradient(listOf(Color.Transparent,Color.Black)))
            val pos=Offset((sat*size.width).coerceIn(8f,(size.width-8f).coerceAtLeast(8f)),
                ((1f-brightness)*size.height).coerceIn(8f,(size.height-8f).coerceAtLeast(8f)))
            drawCircle(Color.Black,8f,pos,style=Stroke(4f))
            drawCircle(Color.White,8f,pos,style=Stroke(2f))
        }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
        Text("Renk tonu",style=MaterialTheme.typography.labelMedium)
        Text(hue.roundToInt().toString()+"°",style=MaterialTheme.typography.labelMedium)
    }
    Box(Modifier.fillMaxWidth().height(36.dp),contentAlignment=Alignment.Center) {
        Box(Modifier.fillMaxWidth().padding(horizontal=10.dp).height(10.dp).clip(RoundedCornerShape(6.dp))
            .background(Brush.horizontalGradient((0..6).map{Color.hsv((it%6)*60f,1f,1f)})))
        Slider(value=hue.coerceIn(0f,359.999f),onValueChange={hue=it;update()},
            valueRange=0f..359.999f,onValueChangeFinished=onCommit,
            modifier=Modifier.fillMaxWidth().height(36.dp).semantics{contentDescription="Renk tonu"},
            colors=SliderDefaults.colors(activeTrackColor=Color.Transparent,inactiveTrackColor=Color.Transparent))
    }
    TextButton(onClick={fine=!fine}) { Text(if(fine) "Hassas ayarı gizle" else "Hassas ayar") }
    if(fine) {
        PaletteSlider("Doygunluk",sat*100,0f..100f,{sat=it/100;update()},onCommit)
        PaletteSlider("Parlaklık",brightness*100,0f..100f,{brightness=it/100;update()},onCommit)
    }
}

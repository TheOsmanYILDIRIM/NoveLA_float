package my.noveldokusha.features.reader.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import my.noveldokusha.core.appPreferences.AppPreferences
import my.noveldokusha.coreui.theme.AppTheme
import my.noveldokusha.coreui.theme.DarkMode
import my.noveldokusha.coreui.theme.DefaultReaderColorConfig
import my.noveldokusha.coreui.theme.readerTheme
import my.noveldokusha.features.reader.ui.settingDialogs.StyleSettingDialog
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Native Compose instrumentation: actual production dialog, controlled sample reading state.
 * No network, real books, or user preferences are required. */
@RunWith(AndroidJUnit4::class)
class ReaderAppearanceVisualTest {
    @get:Rule val rule = createComposeRule()

    @Test fun expandedEffectAndCollapsedViews() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = AppPreferences(context)
        val initial = ReaderPalette(0xFF203A35.toInt())
        val background = mutableStateOf(initial.encode())
        val ink = mutableStateOf("")
        prefs.READER_TEXT_COLOR_MODE.value = "contrast"
        prefs.READER_TEXT_CONTRAST_OFFSET.value = 78f
        val state = ReaderScreenState.Settings.StyleSettingsData(
            currentDarkMode = mutableStateOf(DarkMode.DARK),
            currentAppTheme = mutableStateOf(AppTheme.DEFAULT),
            textColor = ink, readerBackground = background,
            textFont = mutableStateOf("serif"), textSize = mutableStateOf(16f),
            lineHeight = mutableStateOf(1.4f), paragraphSpacing = mutableStateOf(8f),
            letterSpacing = mutableStateOf(0f), textJustify = mutableStateOf(false),
            textHyphenation = mutableStateOf(false), textBold = mutableStateOf(false),
            textItalic = mutableStateOf(false), textUnderline = mutableStateOf(false),
            textShadow = mutableStateOf(false), textSmooth = mutableStateOf(true),
            marginLeft = mutableStateOf(16f), marginRight = mutableStateOf(16f),
            marginTop = mutableStateOf(0f), marginBottom = mutableStateOf(0f),
        )
        rule.setContent {
            MaterialTheme {
                val palette = ReaderPalette.decode(background.value) ?: initial
                readerTheme(readerColors = palette.readerColors()) {
                    Column(Modifier.fillMaxSize().readerPaletteBackground(palette)) {
                        Box(Modifier.weight(1f).fillMaxWidth().padding(20.dp)) {
                            Text("Bölüm 1\n\nRüzgâr, uzak tepelerin arasından sessizce geçip gitti. Yolun sonunu henüz kimse bilmiyordu.",
                                color=Color(paletteContrast(palette.contrastBase(),78f)),fontSize=16.sp)
                        }
                        Box(Modifier.fillMaxWidth().heightIn(max=540.dp)) {
                            StyleSettingDialog(
                                state=state, appPreferences=prefs, onAppearanceApplied={_,_->},
                                onTextSizeChange={}, onLineHeightChange={}, onParagraphSpacingChange={},
                                onLetterSpacingChange={}, onTextFontChange={}, onTextColorChanged={ink.value=it},
                                onBackgroundChanged={background.value=it},
                                onDarkModeChange={}, onAppThemeChange={}, onTextJustifyChange={},
                                onTextHyphenationChange={}, onParagraphIndentChange={},
                                onParagraphFirstLetterBoldChange={}, onSentenceSplittingChange={},
                                onTextBoldChange={}, onTextItalicChange={}, onTextUnderlineChange={},
                                onTextShadowChange={}, onTextSmoothChange={}, onMarginLeftChange={},
                                onMarginRightChange={}, onMarginTopChange={}, onMarginBottomChange={},
                            )
                        }
                    }
                }
            }
        }
        rule.onNodeWithText("Daralt ▴").assertExists()
        capture(context,"appearance-color")
        rule.onNodeWithText("Efekt").performClick()
        rule.onNodeWithText("Gradyan").performClick()
        rule.runOnIdle { assertEquals(PaletteEffect.LINEAR,ReaderPalette.decode(background.value)?.effect) }
        capture(context,"appearance-effect")
        rule.onNodeWithText("Daralt ▴").performClick()
        rule.onNodeWithText("Genişlet ▾").assertExists()
        rule.onNodeWithText("Efekt").assertDoesNotExist()
        capture(context,"appearance-collapsed")
        rule.onNodeWithText("Genişlet ▾").performClick()
        rule.onNodeWithText("Yoğunluk").assertExists()
    }

    private fun capture(context: Context,name: String) {
        rule.waitForIdle()
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?: error("Native Android screenshot unavailable")
        val directory = checkNotNull(context.getExternalFilesDir(null))
        File(directory,"$name.jpg").outputStream().use { check(screenshot.compress(Bitmap.CompressFormat.JPEG,85,it)) }
        screenshot.recycle()
    }
}

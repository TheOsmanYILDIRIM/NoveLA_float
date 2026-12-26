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

    @Test fun colorEffectTypographyAndProfiles() {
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
                        Box(Modifier.fillMaxWidth().padding(horizontal=8.dp).heightIn(max=450.dp)) {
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
        rule.onNodeWithText("Daralt ▴").assertDoesNotExist()
        rule.onNodeWithText("Renk").assertExists()
        capture("appearance-color")
        rule.onNodeWithText("Efekt").performClick()
        rule.onNodeWithText("Gradyan").performClick()
        rule.runOnIdle { assertEquals(PaletteEffect.LINEAR,ReaderPalette.decode(background.value)?.effect) }
        rule.onNodeWithText("Yoğunluk").assertExists()
        capture("appearance-effect")
        rule.onNodeWithText("Profiller").performClick()
        capture("appearance-profiles")
        rule.onNodeWithText("Yazı").performClick()
        capture("appearance-typography")
    }

    private fun capture(name: String) {
        rule.waitForIdle()
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            ?: error("Native Android screenshot unavailable")
        val reduced = Bitmap.createScaledBitmap(screenshot, screenshot.width / 2, screenshot.height / 2, true)
        val bytes = java.io.ByteArrayOutputStream()
        check(reduced.compress(Bitmap.CompressFormat.JPEG,80,bytes))
        val encoded = android.util.Base64.encodeToString(bytes.toByteArray(),android.util.Base64.NO_WRAP)
        // Instrumentation transport avoids scoped-storage and run-as binary transfer issues.
        encoded.chunked(3000).forEachIndexed { index, chunk ->
            InstrumentationRegistry.getInstrumentation().sendStatus(2,android.os.Bundle().apply {
                putString("visual_chunk","$name:$index:$chunk")
            })
        }
        if(reduced !== screenshot) reduced.recycle()
        screenshot.recycle()
    }
}

package my.noveldokusha.features.reader

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import timber.log.Timber
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.AbsListView
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnNextLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.asLiveData
import androidx.lifecycle.distinctUntilChanged
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlinx.coroutines.withContext
import my.noveldokusha.core.appPreferences.AppPreferences
import my.noveldokusha.coreui.BaseActivity
import my.noveldokusha.coreui.composableActions.SetSystemBarTransparent
import my.noveldokusha.coreui.theme.Theme
import my.noveldokusha.coreui.theme.readerTheme
import my.noveldokusha.core.utils.Extra_Boolean
import my.noveldokusha.core.utils.Extra_String
import my.noveldokusha.core.utils.dpToPx
import my.noveldokusha.core.utils.fadeIn
import my.noveldokusha.data.AppRepository
import my.noveldokusha.data.LibraryBooksRepository
import my.noveldokusha.data.ScraperRepository
import my.noveldokusha.core.models.RegexRule
import my.noveldokusha.settings.RegexCleanupSettingsViewModel
import my.noveldokusha.features.reader.domain.ChapterState
import my.noveldokusha.features.reader.domain.ReaderItem
import my.noveldokusha.features.reader.domain.ReaderItemAdapter
import my.noveldokusha.features.reader.domain.ReaderState
import my.noveldokusha.features.reader.domain.indexOfReaderItem
import my.noveldokusha.features.reader.features.ReaderTextToSpeech
import my.noveldokusha.features.reader.manga.MangaReaderActivity
import my.noveldokusha.features.reader.video.VideoPlayerActivity
import my.noveldokusha.features.reader.manager.ReaderManager
import my.noveldokusha.features.reader.services.NarratorMediaControlsService
import my.noveldokusha.features.reader.tools.BackgroundImageLoader
import my.noveldokusha.features.reader.tools.FontsLoader
import my.noveldokusha.features.reader.ui.ReaderScreen
import my.noveldokusha.features.reader.novellex.NovelLexDialog
import my.noveldokusha.features.reader.ui.ReaderTextContrast
import my.noveldokusha.features.reader.ui.ReaderScreenState
import my.noveldokusha.features.reader.ui.ReaderViewHandlersActions
import my.noveldokusha.navigation.NavigationRoutes
import my.noveldokusha.reader.R
import my.noveldokusha.reader.databinding.ActivityReaderBinding
import my.noveldokusha.text_to_speech.Utterance
import javax.inject.Inject

@AndroidEntryPoint
class ReaderActivity : BaseActivity() {
    class IntentData : Intent, ReaderStateBundle {
        override var bookUrl by Extra_String()
        override var chapterUrl by Extra_String()
        override var introScrollToSpeaker by Extra_Boolean()

        constructor(intent: Intent) : super(intent)
        constructor(
            ctx: Context,
            bookUrl: String,
            chapterUrl: String,
            scrollToSpeakingItem: Boolean = false
        ) : super(
            ctx,
            ReaderActivity::class.java
        ) {
            this.bookUrl = bookUrl
            this.chapterUrl = chapterUrl
            this.introScrollToSpeaker = scrollToSpeakingItem
        }
    }

    @Inject
    lateinit var navigationRoutes: NavigationRoutes

    @Inject
    lateinit var appPreferences: AppPreferences

    @Inject
    internal lateinit var readerViewHandlersActions: ReaderViewHandlersActions

    @Inject
    internal lateinit var readerManager: ReaderManager

    @Inject
    internal lateinit var appRepository: AppRepository

    @Inject
    internal lateinit var libraryBooksRepository: LibraryBooksRepository

    @Inject
    internal lateinit var scraperRepository: ScraperRepository

    private var listIsScrolling = false
    // Время последнего события скролла: используется как watchdog для сброса
    // «залипшего» listIsScrolling, если fling был прерван (notifyDataSetChanged
    // штормом/подгрузкой главы) и IDLE-событие так и не пришло.
    private var lastScrollEventTime = 0L
    // Последний scrollState (IDLE/TOUCH_SCROLL/FLING): watchdog сбрасывает залипший
    // listIsScrolling только для прерванного FLING. При TOUCH_SCROLL палец может лежать
    // неподвижно дольше порога (чтение/выделение) — сброс дёргал бы список под пальцем.
    private var lastScrollState = AbsListView.OnScrollListener.SCROLL_STATE_IDLE
    // Последний абзац, для которого был выполнен полный rebind (notifyDataSetChanged).
    // currentReaderItem эмитит на каждый PLAYING/LOADING того же абзаца — повторный
    // rebind не нужен, пока позиция не сменилась (подсветка рисуется в getView).
    private var lastReboundChapterIndex = -1
    private var lastReboundChapterItemPosition = -1
    private var lastReboundPlayState: Utterance.PlayState? = null
    private val fadeInTextLiveData = MutableLiveData(false)
    // Предотвращает загрузку следующей главы до первого реального скролла пользователя.
    // Сбрасывается в false при каждом открытии Activity, устанавливается в true только при
    // SCROLL_STATE_TOUCH_SCROLL — реальном жесте пальцем (AOSP ставит это состояние раньше
    // FLING, уже на первом драге). Программные скроллы (TTS-follow, catch-up) состояние не
    // меняют вовсе, а их smooth-scroll даёт FLING — флаг не ставят ни те, ни другие.
    private var userHasScrolled = false
    // Снапшот userHasScrolled, зафиксированный в onPause: onResume читает его в
    // catch-up-гейте, потому что сброс текущего флага стоит перед этим гейтом.
    private var userHasScrolledAtPause = false
    // Разрешение stopped-follow: выставляется в onPause. Защищает окно
    // onCreate→onResume нового инстанса (после config-change) от борьбы с
    // restore-позицией — пока первый onPause не прошёл, stopped-ветка не скроллит.
    // Per-instance, ставится один раз, не сбрасывается.
    private var followWhileStoppedEnabled = false
    // stopped-ветка записала pending setSelectionFromTop; catch-up в onResume
    // применит идемпотентный re-issue вместо smoothScroll (иначе stale-distance
    // анимация до traversal → двойной дёрг).
    private var followAppliedWhileStopped = false
    // Гейт создаёт ReaderViewModel только в initNovelReader (её property-initializer
    // запускает ReaderSession). Для MANGA-пути VM не создаётся вовсе — флаг защищает
    // onDestroy от обращения к viewModel после finish() манга-маршрута.
    private var novelReaderInitialized = false

    // ── Автопрокрутка (порт webtoon-движка на ListView) ──
    // Job активного цикла автопрокрутки; null = движок остановлен.
    private var autoScrollJob: Job? = null
    // Пауза по касанию/жизненному циклу: любой тач по списку останавливает скролл.
    private var autoScrollPaused = false
    private var analogGesture = false
    private var analogPointer = -1
    private var analogStartY = 0f
    private var analogY = 0f
    private var analogHeld = false
    private var analogCancelled = false
    private var analogJob: Job? = null
    private var lastScrollBookkeepingMs = -100L

    // Double-tap detection for showing/hiding reader info
    private var lastTapTime = 0L
    private val doubleTapThresholdMs = 350L

    private val viewModel by viewModels<ReaderViewModel>()

    private val viewBind by lazy { ActivityReaderBinding.inflate(layoutInflater) }
    private val viewAdapter = object {
        val listView by lazy {
            ReaderItemAdapter(
                this@ReaderActivity,
                viewModel.items,
                viewModel.bookUrl,
                currentTextSelectability = { appPreferences.READER_SELECTABLE_TEXT.value },
                currentFontSize = { appPreferences.READER_FONT_SIZE.value },
                currentLineHeight = { appPreferences.READER_LINE_HEIGHT.value },
                currentParagraphSpacing = { appPreferences.READER_PARAGRAPH_SPACING.value },
                currentLetterSpacing = { appPreferences.READER_LETTER_SPACING.value },
                currentTypeface = { fontsLoader.getTypeFaceNORMAL(appPreferences.READER_FONT_FAMILY.value) },
                currentTypefaceBold = { fontsLoader.getTypeFaceBOLD(appPreferences.READER_FONT_FAMILY.value) },
                currentSpeakerActiveItem = { viewModel.readerSpeaker.currentTextPlaying.value },
                currentParallelEnabled = { appPreferences.TRANSLATION_PARALLEL_ENABLED.value },
                currentParallelOrder = { appPreferences.TRANSLATION_PARALLEL_ORDER.value },
                onChapterStartVisible = viewModel::markChapterStartAsSeen,
                onChapterEndVisible = viewModel::markChapterEndAsSeen,
                onReloadReader = viewModel::reloadReader,
                onRetryChapter = { chapterIndex ->
                    // Удаляет все items главы с ошибкой (включая Title/Divider),
                    // сбрасывает chaptersStats и loadedChapters для этой главы,
                    // затем перезагружает её заново. Остальные уже загруженные главы не трогает.
                    viewModel.chaptersLoader.retryChapter(chapterIndex)
                },
                onOpenChapterInBrowser = { url ->
                    navigationRoutes.webView(this@ReaderActivity, url = url, bookUrl = viewModel.bookUrl)
                        .let(::startActivity)
                },
                onClick = {
                    if (appPreferences.READER_SINGLE_TAP_TO_OPEN_SETTINGS.value) {
                        viewModel.state.showReaderInfo.value = !viewModel.state.showReaderInfo.value
                    } else {
                        val now = System.currentTimeMillis()
                        if (now - lastTapTime < doubleTapThresholdMs) {
                            viewModel.state.showReaderInfo.value = !viewModel.state.showReaderInfo.value
                            lastTapTime = 0L
                        } else {
                            lastTapTime = now
                        }
                    }
                },
                currentTtsHighlightEnabled = { appPreferences.TTS_HIGHLIGHT_ENABLED.value },
                currentTtsHighlightColor = { appPreferences.TTS_HIGHLIGHT_COLOR.value },
                currentTextColor = {
                    if (appPreferences.READER_TEXT_COLOR_MODE.value == "contrast") contrastTextColor
                    else appPreferences.READER_TEXT_COLOR.value
                },
                currentSpokenWordRange = { viewModel.readerSpeaker.state.spokenWordRange.value },
                currentManualHighlight = { viewModel.state.settings.manualHighlight.highlightedItem.value },
                currentRegexRules = { appPreferences.effectiveRegexRules(viewModel.bookUrl) },
                currentTextJustify = { appPreferences.READER_TEXT_JUSTIFY.value },
                currentTextHyphenation = { appPreferences.READER_TEXT_HYPHENATION.value },
                currentParagraphIndent = { appPreferences.READER_PARAGRAPH_INDENT.value },
                currentParagraphFirstLetterBold = { appPreferences.READER_PARAGRAPH_FIRST_LETTER_BOLD.value },
                currentTextBold = { appPreferences.READER_TEXT_BOLD.value },
                currentTextItalic = { appPreferences.READER_TEXT_ITALIC.value },
                currentTextUnderline = { appPreferences.READER_TEXT_UNDERLINE.value },
                currentTextShadow = { appPreferences.READER_TEXT_SHADOW.value },
                currentTextEngraved = { appPreferences.READER_TEXT_ENGRAVED.value },
                currentEngravingWallpaper = { engravedWallpaper },
                currentEngravingBounds = { engravedWallpaperScreenBounds },
                currentEngravingEngine = { appPreferences.READER_ENGRAVING_ENGINE.value },
                currentEngravingIntensity = { appPreferences.READER_ENGRAVING_INTENSITY.value },
                currentEngravingTransparency = { appPreferences.READER_ENGRAVING_TRANSPARENCY.value },
                currentTextSmooth = { appPreferences.READER_TEXT_SMOOTH.value },
                currentMarginLeft = { appPreferences.READER_MARGIN_LEFT.value },
                currentMarginRight = { appPreferences.READER_MARGIN_RIGHT.value },
            )
        }
    }

    private val fontsLoader by lazy { FontsLoader(this) }
    // Lazy: конструктор безопасен только после attachBaseContext (getApplicationContext
    // возвращает null в property-initializer). Экземпляр оценивается при первом доступе
    // — below в onCreate, после super.onCreate(). Статический appContext заполняется
    // до setContent → ReaderScreen → backgroundLayer → resolveFile.
    private val backgroundLoader by lazy { BackgroundImageLoader(this) }
    // Shared bitmap reference for the same imported wallpaper rendered by Compose.
    // Old references stay valid until recycled ListView rows have been rebound.
    private var engravedWallpaper: Bitmap? = null
    private var contrastTextColor: String = ""
    private var engravedWallpaperScreenBounds: Rect? = null

    private val backPressedCallback = object : OnBackPressedCallback(true) {
        override fun handleOnBackPressed() {
            viewModel.onCloseManually()
            finish()
        }
    }

    override fun onDestroy() {
        readerViewHandlersActions.invalidate()
        if (isFinishing && novelReaderInitialized) {
            viewModel.onCloseManually()
        }
        super.onDestroy()
    }

    private fun updateContrastTextColor() {
        val mode = appPreferences.THEME_DARK_MODE.value
        val dark = when (mode) {
            "DARK", "BLACK" -> true
            "LIGHT" -> false
            else -> ReaderTextContrast.isDark(this)
        }
        contrastTextColor = ReaderTextContrast.color(
            background = appPreferences.READER_BACKGROUND_IMAGE.value,
            offset = appPreferences.READER_TEXT_CONTRAST_OFFSET.value,
            wallpaper = engravedWallpaper,
            darkFallback = dark,
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Гарантируем инициализацию фонового лоадера (заполняет статический
        // appContext) до setContent → ReaderScreen → backgroundLayer.
        backgroundLoader
        updateContrastTextColor()
        lifecycleScope.launch {
            // Observe the actual persisted preference flow; snapshotFlow does not
            // track SharedPreferences writes and can leave the wallpaper mask stale.
            appPreferences.READER_BACKGROUND_IMAGE.flow()
                .collectLatest { selection ->
                    val wallpaper = withContext(Dispatchers.IO) {
                        runCatching {
                            val file = BackgroundImageLoader.resolveFile(selection)
                                ?: return@runCatching null
                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeFile(file.absolutePath, bounds)
                            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                            var sample = 1
                            while (bounds.outWidth / sample > 2560 || bounds.outHeight / sample > 2560) {
                                sample *= 2
                            }
                            BitmapFactory.decodeFile(file.absolutePath,
                                BitmapFactory.Options().apply { inSampleSize = sample })
                        }.getOrNull()
                    }
                    engravedWallpaper = wallpaper
                    updateContrastTextColor()
                    // The background file can change independently of the text style.
                    viewAdapter.listView.notifyDataSetChanged()
                }
        }

        // Гейт: тип книги решается по сохранённому в БД contentType — без сетевого
        // probe и без обращения к viewModel (её создание запускает ReaderSession
        // в property-initializer ReaderViewModel и гонку с MangaReaderActivity).
        // Быстрый PK-read Room в runBlocking допустим; ошибка чтения БД или
        // отсутствие книги не роняют Activity — падаем в NOVEL, новелл-ридер
        // покажет свой error/retry.
        val intentData = IntentData(intent)
        val bookUrl = intentData.bookUrl
        val chapterUrl = intentData.chapterUrl
        Timber.d("ReaderStart: intent bookUrl=$bookUrl chapterUrl=$chapterUrl")
        val readerType = runBlocking { resolveGateType(libraryBooksRepository, scraperRepository, bookUrl) }
        Timber.d("ReaderStart: readerType=$readerType bookUrl=$bookUrl chapterUrl=$chapterUrl")
        when (readerType) {
            ReaderType.NOVEL -> initNovelReader(bookUrl, chapterUrl)

            ReaderType.MANGA -> {
                Timber.d("ReaderStart: redirecting to MangaReaderActivity bookUrl=$bookUrl chapterUrl=$chapterUrl")
                MangaReaderActivity.start(this, bookUrl, chapterUrl)
                finish()
                return
            }

            ReaderType.VIDEO -> {
                Timber.d("ReaderStart: redirecting to VideoPlayerActivity bookUrl=$bookUrl chapterUrl=$chapterUrl")
                VideoPlayerActivity.start(this, bookUrl, chapterUrl)
                finish()
                return
            }
        }
    }

    /**
     * Инициализация новелл-ридера: дословный перенос тела onCreate (после
     * addCallback) — адаптер списка, observers, контентный setContent,
     * scroll-листенер, snapshotFlow-наблюдатели, intro-scroll. Вызывается
     * синхронно из гейта для NOVEL-глав. bookUrl/chapterUrl приходят из
     * IntentData (гейт), а не из viewModel — первый доступ к viewModel
     * (и создание ReaderSession) происходит только здесь.
     */
    @OptIn(ExperimentalMaterial3Api::class)
    private fun initNovelReader(bookUrl: String, chapterUrl: String) {
        novelReaderInitialized = true
        onBackPressedDispatcher.addCallback(this, backPressedCallback)
        viewBind.listView.adapter = viewAdapter.listView
        // Clip every row to the same reading band during continuous scroll.
        viewBind.listView.clipToPadding = true
        readerViewHandlersActions.listView = viewBind.listView

        fadeInTextLiveData.distinctUntilChanged().observe(this) {
            if (it) {
                viewBind.listView.fadeIn(durationMillis = 150)
            }
        }

        lifecycleScope.launch {
            viewModel.onTranslatorChanged.collect {
                viewModel.reloadReader()
            }
        }
        lifecycleScope.launch {
            viewModel.onDisplaySettingsChanged.collect {
                viewAdapter.listView.notifyDataSetChanged()
            }
        }
        lifecycleScope.launch {
            readerManager.onCloseRequested.receiveAsFlow().collect {
                if (!isFinishing) finish()
            }
        }
        readerViewHandlersActions.forceUpdateListViewState = {
            withContext(Dispatchers.Main.immediate) {
                viewAdapter.listView.notifyDataSetChanged()
            }
        }

        readerViewHandlersActions.maintainStartPosition = {
            withContext(Dispatchers.Main.immediate) {
                it()
                val titleIndex = (0 until viewAdapter.listView.count)
                    .indexOfFirst { viewAdapter.listView.getItem(it) is ReaderItem.Title }

                if (titleIndex != -1) {
                    viewBind.listView.setSelection(titleIndex)
                }
            }
        }

        readerViewHandlersActions.setInitialPosition = {
            withContext(Dispatchers.Main.immediate) {
                initialScrollToChapterItemPosition(
                    chapterIndex = it.chapterIndex,
                    chapterItemPosition = it.chapterItemPosition,
                    offset = it.chapterItemOffset
                )
                // Индикатор главы/прогресса обновляется только из onScroll; если
                // setSelectionFromTop не меняет позицию, onScroll не приходит и
                // панель показывает 0/0 до первого свайпа. Дёргаем явно: к этому
                // моменту chaptersStats уже записан (addChapter завершён).
                updateInfoView()
            }
        }

        readerViewHandlersActions.maintainLastVisiblePosition = {
            withContext(Dispatchers.Main.immediate) {
                val oldSize = viewAdapter.listView.count
                val position = viewBind.listView.lastVisiblePosition
                val positionView = position - viewBind.listView.firstVisiblePosition
                val top = viewBind.listView.getChildAt(positionView).run { top - paddingTop }
                it()
                val displacement = viewAdapter.listView.count - oldSize
                viewBind.listView.setSelectionFromTop(position + displacement, top)
            }
        }

        viewModel.ttsScrolledToTheTop.asLiveData().observe(this) {
            viewAdapter.listView.notifyDataSetChanged()
            if (viewAdapter.listView.count < 1) {
                return@observe
            }
            viewBind.listView.smoothScrollToPositionFromTop(
                1,
                300.dpToPx(this),
                250
            )
        }

        viewModel.ttsScrolledToTheBottom.asLiveData().observe(this) {
            viewAdapter.listView.notifyDataSetChanged()
            if (viewAdapter.listView.count < 2) {
                return@observe
            }
            viewBind.listView.smoothScrollToPositionFromTop(
                viewAdapter.listView.count - 2,
                300.dpToPx(this),
                250
            )
        }

        // Один перманентный коллектор (без repeatOnLifecycle: scope Activity живёт
        // до ON_DESTROY) вместо asLiveData-наблюдателя: asLiveData буферизует значение,
        // пришедшее ≤5 с после onStop, и воспроизводит при re-active → двойной скролл.
        // replay=0 у shareIn(Eagerly) даёт live-эмиссии без ложного первого скролла.
        lifecycleScope.launch {
            viewModel.readerSpeaker.currentReaderItem
                .filter { it.playState == Utterance.PlayState.PLAYING || it.playState == Utterance.PlayState.LOADING }
                .collect { item ->
                    val started = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                    if (started) {
                        scrollToReadingPositionOptional(
                            chapterIndex = item.itemPos.chapterIndex,
                            chapterItemPosition = item.itemPos.chapterItemPosition,
                            playState = item.playState,
                        )
                    } else {
                        // stopped: view едет за TTS инстантно; позиция юзера священна,
                        // followWhileStoppedEnabled выставляется в onPause (см. поле).
                        if (!followWhileStoppedEnabled || userHasScrolledAtPause) return@collect
                        followAppliedWhileStopped = true
                        scrollToReadingPositionOptional(
                            chapterIndex = item.itemPos.chapterIndex,
                            chapterItemPosition = item.itemPos.chapterItemPosition,
                            playState = item.playState,
                            instant = true,
                        )
                    }
                }
        }

        viewModel.readerSpeaker.scrollToReaderItem.asLiveData().observe(this) {
            if (it !is ReaderItem.Position) return@observe
            scrollToReadingPositionForced(
                chapterIndex = it.chapterIndex,
                chapterItemPosition = it.chapterItemPosition,
            )
        }

        viewModel.manualHighlightScrollToItem.asLiveData().observe(this) {
            scrollToReadingPositionForced(
                chapterIndex = it.chapterIndex,
                chapterItemPosition = it.chapterItemPosition,
            )
        }

        viewModel.readerSpeaker.scrollToChapterTop.asLiveData()
            .observe(this) { chapterIndex ->
                scrollToReadingPositionForced(
                    chapterIndex = chapterIndex,
                    chapterItemPosition = 0,
                )
            }

        viewModel.readerSpeaker.startReadingFromFirstVisibleItem.asLiveData().observe(this) {
            viewModel.startSpeaker(
                itemIndex = getFirstFullyVisibleItemIndex()
            )
        }

        // Notify manually text font changed for list view
        snapshotFlow { viewModel.state.settings.style.textFont.value }.drop(1)
            .asLiveData()
            .observe(this) { viewAdapter.listView.notifyDataSetChanged() }

        // Notify manually text color changed for list view
        snapshotFlow { viewModel.state.settings.style.textColor.value }.drop(1)
            .asLiveData()
            .observe(this) { viewAdapter.listView.notifyDataSetChanged() }

        // Contrast mode and offset are persisted separately from the manual ink color.
        lifecycleScope.launch {
            combine(
                appPreferences.READER_TEXT_COLOR_MODE.flow(),
                appPreferences.READER_TEXT_CONTRAST_OFFSET.flow(),
            ) { mode, offset -> mode to offset }
                .drop(1)
                .collectLatest {
                    updateContrastTextColor()
                    viewAdapter.listView.notifyDataSetChanged()
                }
        }

        // Notify manually text size changed for list view
        snapshotFlow { viewModel.state.settings.style.textSize.value }.drop(1)
            .asLiveData()
            .observe(this) { viewAdapter.listView.notifyDataSetChanged() }

        // Notify manually line height changed for list view
        snapshotFlow { viewModel.state.settings.style.lineHeight.value }.drop(1)
            .asLiveData()
            .observe(this) { viewAdapter.listView.notifyDataSetChanged() }

        // Notify manually paragraph spacing changed for list view
        snapshotFlow { viewModel.state.settings.style.paragraphSpacing.value }.drop(1)
            .asLiveData()
            .observe(this) { viewAdapter.listView.notifyDataSetChanged() }

        // Notify manually letter spacing changed for list view
        snapshotFlow { viewModel.state.settings.style.letterSpacing.value }.drop(1)
            .asLiveData()
            .observe(this) { viewAdapter.listView.notifyDataSetChanged() }

        // Notify manually selectable text changed for list view
        snapshotFlow { viewModel.state.settings.isTextSelectable.value }.drop(1)
            .asLiveData()
            .observe(this) { viewAdapter.listView.notifyDataSetChanged() }

        // Notify TTS highlight changed for list view
        snapshotFlow {
            appPreferences.TTS_HIGHLIGHT_ENABLED.value to appPreferences.TTS_HIGHLIGHT_COLOR.value
        }.drop(1)
            .asLiveData()
            .observe(this) { viewAdapter.listView.notifyDataSetChanged() }

        // Notify manual highlight changed for list view
        snapshotFlow { viewModel.state.settings.manualHighlight.highlightedItem.value }.drop(1)
            .asLiveData()
            .observe(this) { viewAdapter.listView.notifyDataSetChanged() }

        // Notify typography style toggles changed for list view
        snapshotFlow {
            listOf(
                viewModel.state.settings.style.textJustify.value,
                viewModel.state.settings.style.textHyphenation.value,
                viewModel.state.settings.style.paragraphIndent.value,
                viewModel.state.settings.style.paragraphFirstLetterBold.value,
                viewModel.state.settings.style.textBold.value,
                viewModel.state.settings.style.textItalic.value,
                viewModel.state.settings.style.textUnderline.value,
                viewModel.state.settings.style.textShadow.value,
                viewModel.state.settings.style.textEngraved.value,
                viewModel.state.settings.style.engravingEngine.value,
                viewModel.state.settings.style.engravingIntensity.value,
                viewModel.state.settings.style.engravingTransparency.value,
                viewModel.state.settings.style.textSmooth.value,
            )
        }.drop(1)
            .asLiveData()
            .observe(this) { viewAdapter.listView.notifyDataSetChanged() }

        // Horizontal margins remain per-row padding; only these need rebinding.
        snapshotFlow {
            viewModel.state.settings.style.marginLeft.value to
                viewModel.state.settings.style.marginRight.value
        }.drop(1)
            .asLiveData()
            .observe(this) { viewAdapter.listView.notifyDataSetChanged() }

        // Vertical margins are persistent screen-edge insets while scrolling.
        // Do not drop the initial emission: persisted values apply on launch.
        snapshotFlow {
            viewModel.state.settings.style.marginTop.value to
                viewModel.state.settings.style.marginBottom.value
        }.asLiveData()
            .observe(this) { (topDp, bottomDp) ->
                applyReaderViewportMargins(topDp, bottomDp)
            }

        // Periodic refresh for TTS word highlighting while playing
        lifecycleScope.launch {
            var lastRange: IntRange? = null
            snapshotFlow { viewModel.readerSpeaker.state.spokenWordRange.value }
                .debounce(50)
                .collect {
                    if (appPreferences.TTS_HIGHLIGHT_ENABLED.value && it != null && it != lastRange) {
                        lastRange = it
                        viewAdapter.listView.notifyDataSetChanged()
                    }
                    if (it == null) lastRange = null
                }
        }

        // Set current screen to be kept bright always or not
        snapshotFlow { viewModel.state.settings.keepScreenOn.value }
            .asLiveData()
            .observe(this) { keepScreenOn ->
                val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                if (keepScreenOn) window.addFlags(flag) else window.clearFlags(flag)
            }

        setContent {
            val regexCleanupViewModel: RegexCleanupSettingsViewModel = viewModel(
                key = "regexCleanupSettings",
                factory = viewModelFactory {
                    initializer {
                        RegexCleanupSettingsViewModel(
                            appPreferences = appPreferences,
                            appRepository = appRepository,
                            stateHandler = SavedStateHandle(
                                mapOf("bookUrl" to bookUrl)
                            )
                        )
                    }
                }
            )

            var showNovelLexDialog by remember { mutableStateOf(false) }
            var regexRulesSnapshot by remember { mutableStateOf<List<RegexRule>?>(null) }
            LaunchedEffect(viewModel.state.settings.selectedSetting.value) {
                val selected = viewModel.state.settings.selectedSetting.value
                if (selected == ReaderScreenState.Settings.Type.RegexRules) {
                    regexRulesSnapshot = appPreferences.effectiveRegexRules(bookUrl)
                } else {
                    val before = regexRulesSnapshot
                    regexRulesSnapshot = null
                    if (before != null &&
                        before != appPreferences.effectiveRegexRules(bookUrl)
                    ) {
                        viewModel.reloadReader()
                    }
                }
            }

            Theme(themeProvider) {
                readerTheme {
                    SetSystemBarTransparent()

                    // Reader info
                    ReaderScreen(
                    state = viewModel.state,
                    appPreferences = appPreferences,
                    onAppearanceApplied = { recreateTheme, reloadItems ->
                        if (recreateTheme) {
                            recreate()
                        } else {
                            if (reloadItems) viewModel.reloadReader()
                            viewAdapter.listView.notifyDataSetChanged()
                        }
                    },
                    onTextFontChanged = { appPreferences.READER_FONT_FAMILY.value = it },
                    onTextColorChanged = { appPreferences.READER_TEXT_COLOR.value = it },
                    onBackgroundChanged = { appPreferences.READER_BACKGROUND_IMAGE.value = it },
                    onBackgroundBoundsChanged = { x, y, w, h ->
                        if (w > 0 && h > 0) {
                            val measured = Rect(x, y, x + w, y + h)
                            if (measured != engravedWallpaperScreenBounds) {
                                engravedWallpaperScreenBounds = measured
                                // Avoid changing ListView data during Compose layout.
                                viewBind.listView.post {
                                    if (!isFinishing) viewAdapter.listView.notifyDataSetChanged()
                                }
                            }
                        }
                    },
                    onTextSizeChanged = { appPreferences.READER_FONT_SIZE.value = it },
                    onLineHeightChanged = { appPreferences.READER_LINE_HEIGHT.value = it },
                    onParagraphSpacingChanged = { appPreferences.READER_PARAGRAPH_SPACING.value = it },
                    onLetterSpacingChanged = { appPreferences.READER_LETTER_SPACING.value = it },
                    onSelectableTextChange = { appPreferences.READER_SELECTABLE_TEXT.value = it },
                    onKeepScreenOn = { appPreferences.READER_KEEP_SCREEN_ON.value = it },
                    onDarkModeSelected = { appPreferences.THEME_DARK_MODE.value = it.name; recreate() },
                    onAppThemeChanged = { appPreferences.APP_THEME.value = it.name; recreate() },
                    onFullScreen = { appPreferences.READER_FULL_SCREEN.value = it; recreate() },
                    onSingleTapToOpenSettingsChange = { appPreferences.READER_SINGLE_TAP_TO_OPEN_SETTINGS.value = it },
                    onTtsHighlightEnabledChange = { appPreferences.TTS_HIGHLIGHT_ENABLED.value = it },
                    onTtsHighlightColorChange = { appPreferences.TTS_HIGHLIGHT_COLOR.value = it },
                    onTextJustifyChange = { appPreferences.READER_TEXT_JUSTIFY.value = it },
                    onTextHyphenationChange = { appPreferences.READER_TEXT_HYPHENATION.value = it },
                    onParagraphIndentChange = { appPreferences.READER_PARAGRAPH_INDENT.value = it },
                    onParagraphFirstLetterBoldChange = { appPreferences.READER_PARAGRAPH_FIRST_LETTER_BOLD.value = it },
                    onSentenceSplittingChange = {
                        appPreferences.READER_SENTENCE_SPLITTING.value = it
                        viewModel.reloadReader()
                    },
                    onTextBoldChange = { appPreferences.READER_TEXT_BOLD.value = it },
                    onTextItalicChange = { appPreferences.READER_TEXT_ITALIC.value = it },
                    onTextUnderlineChange = { appPreferences.READER_TEXT_UNDERLINE.value = it },
                    onTextShadowChange = { appPreferences.READER_TEXT_SHADOW.value = it },
                    onTextEngravedChange = { appPreferences.READER_TEXT_ENGRAVED.value = it },
                    onEngravingEngineChange = { appPreferences.READER_ENGRAVING_ENGINE.value = if (it == "bitmap") "bitmap" else "baked" },
                    onEngravingIntensityChange = { appPreferences.READER_ENGRAVING_INTENSITY.value = it.coerceIn(0f, 100f) },
                    onEngravingTransparencyChange = { appPreferences.READER_ENGRAVING_TRANSPARENCY.value = it.coerceIn(0f, 100f) },
                    onTextSmoothChange = { appPreferences.READER_TEXT_SMOOTH.value = it },
                    onMarginLeftChange = { appPreferences.READER_MARGIN_LEFT.value = it },
                    onMarginRightChange = { appPreferences.READER_MARGIN_RIGHT.value = it },
                    onMarginTopChange = { appPreferences.READER_MARGIN_TOP.value = it },
                    onMarginBottomChange = { appPreferences.READER_MARGIN_BOTTOM.value = it },
                    onTextDefaultsReset = {
                        val splitBefore = appPreferences.READER_SENTENCE_SPLITTING.value
                        appPreferences.READER_FONT_SIZE.value = 14f
                        appPreferences.READER_LINE_HEIGHT.value = 1.35f
                        appPreferences.READER_PARAGRAPH_SPACING.value = 8f
                        appPreferences.READER_LETTER_SPACING.value = 0f
                        appPreferences.READER_FONT_FAMILY.value = "serif"
                        appPreferences.READER_TEXT_JUSTIFY.value = false
                        appPreferences.READER_TEXT_HYPHENATION.value = false
                        appPreferences.READER_PARAGRAPH_INDENT.value = false
                        appPreferences.READER_PARAGRAPH_FIRST_LETTER_BOLD.value = false
                        appPreferences.READER_SENTENCE_SPLITTING.value = false
                        appPreferences.READER_TEXT_BOLD.value = false
                        appPreferences.READER_TEXT_ITALIC.value = false
                        appPreferences.READER_TEXT_UNDERLINE.value = false
                        appPreferences.READER_TEXT_SHADOW.value = false
                        appPreferences.READER_TEXT_ENGRAVED.value = false
                        appPreferences.READER_ENGRAVING_ENGINE.value = "baked"
                        appPreferences.READER_ENGRAVING_INTENSITY.value = 50f
                        appPreferences.READER_ENGRAVING_TRANSPARENCY.value = 100f
                        appPreferences.READER_TEXT_SMOOTH.value = true
                        appPreferences.READER_MARGIN_LEFT.value = 16f
                        appPreferences.READER_MARGIN_RIGHT.value = 16f
                        appPreferences.READER_MARGIN_TOP.value = 0f
                        appPreferences.READER_MARGIN_BOTTOM.value = 0f
                        // Смена сплита меняет нумерацию элементов списка: без перестройки
                        // список остаётся сплитнутым при pref=false, позиция сохраняется
                        // в несовместимой нумерации и глава при следующем открытии
                        // восстанавливается не на своём месте. Один reload в конце
                        // блока покрывает итоговое состояние всех преференсов.
                        if (appPreferences.READER_SENTENCE_SPLITTING.value != splitBefore) {
                            viewModel.reloadReader()
                        }
                    },
                    onManualHighlightEnabledChange = {
                        appPreferences.MANUAL_HIGHLIGHT_ENABLED.value = it
                        if (!it) viewModel.stopManualHighlight()
                    },
                    manualHighlight = viewModel.state.settings.manualHighlight,
                    onManualHighlightStart = {
                        val firstVisible = getFirstFullyVisibleItemIndex()
                        // Клампим: нижняя подложка даёт count-1 (за концом списка)
                        viewModel.startManualHighlightAt(
                            firstVisible.coerceAtMost(
                                (viewModel.items.size - 1).coerceAtLeast(0)
                            )
                        )
                    },
                    manualHighlightInitialPosition = run {
                        val x = appPreferences.MANUAL_HIGHLIGHT_POS_X.value
                        val y = appPreferences.MANUAL_HIGHLIGHT_POS_Y.value
                        if (x >= 0f && y >= 0f) x to y else null
                    },
                    onManualHighlightPositionChange = { x, y ->
                        appPreferences.MANUAL_HIGHLIGHT_POS_X.value = x
                        appPreferences.MANUAL_HIGHLIGHT_POS_Y.value = y
                    },
                    onPressBack = {
                        viewModel.onCloseManually()
                        finish()
                    },
                    onNovelLexClick = {
                        viewModel.state.settings.selectedSetting.value = ReaderScreenState.Settings.Type.None
                        showNovelLexDialog = true
                    },
                    onOpenChapterInWeb = {
                        // Текущая глава из VM (обновляется при листании); если по какой-то
                        // причине пуста — фолбэк на главу, с которой открыт ридер.
                        val url = viewModel.chapterUrl.ifBlank { chapterUrl }
                        if (url.isNotBlank()) {
                            navigationRoutes.webView(this, url = url, bookUrl = viewModel.bookUrl).let(::startActivity)
                        }
                    },
                    regexCleanupViewModel = regexCleanupViewModel,
                    readerContent = {
                        AndroidView(factory = { viewBind.root })
                    },
                    )

                    if (showNovelLexDialog) {
                        val currentChapter = viewModel.state.readerInfo.chapterUrl.value.ifBlank { viewModel.chapterUrl }
                        NovelLexDialog(
                            bookUrl = viewModel.bookUrl,
                            chapterUrl = currentChapter,
                            chapterParagraphs = {
                                viewModel.items.filterIsInstance<ReaderItem.Body>()
                                    .filter { it.chapterUrl == currentChapter }
                                    .map { it.text }
                            },
                            onDismiss = { showNovelLexDialog = false },
                        )
                    }
                    if (viewModel.state.showInvalidChapterDialog.value) {
                        BasicAlertDialog(onDismissRequest = {
                            viewModel.state.showInvalidChapterDialog.value = false
                        }) {
                            Text(stringResource(id = R.string.invalid_chapter))
                        }
                    }
                }
            }
        }

        viewBind.listView.setOnScrollListener(
            object : AbsListView.OnScrollListener {
                override fun onScroll(
                    view: AbsListView?,
                    firstVisibleItem: Int,
                    visibleItemCount: Int,
                    totalItemCount: Int
                ) {
                    lastScrollEventTime = SystemClock.elapsedRealtime()
                    updateScrollBookkeeping()
                    // Each cached text glyph mask is stable, but the sampled wallpaper
                    // depends on the row's CURRENT screen position during scrolling.
                    // Hardware display lists otherwise replay the previous frame's texture.
                    if (appPreferences.READER_TEXT_ENGRAVED.value &&
                        appPreferences.READER_ENGRAVING_ENGINE.value == "bitmap") {
                        view?.let { invalidateVisibleEngravedText(it) }
                    }
                    // Only trigger chapter loading when the user is actually scrolling,
                    // not during programmatic layout changes (e.g. after notifyDataSetChanged).
                    if (listIsScrolling || analogGesture) {
                        // Boundary loading is guarded by the loader. Do not run a
                        // second full reading-state update from the frame driver.
                        updateReadingState()
                    }
                }

                override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) {
                    lastScrollEventTime = SystemClock.elapsedRealtime()
                    lastScrollState = scrollState
                    listIsScrolling = scrollState != AbsListView.OnScrollListener.SCROLL_STATE_IDLE
                    if (scrollState == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) {
                        userHasScrolled = true
                    }
                    // When the user lifts their finger, check if we need to load more chapters
                    if (!listIsScrolling) {
                        updateScrollBookkeeping(force = true)
                        updateReadingState()
                        // TTS catch-up: после окончания жеста сразу возвращаем подсветку
                        // на экран, не дожидаясь следующей эмиссии абзаца (может быть
                        // через секунды). Само-скролл не дёргает: optional-путь ничего
                        // не делает, если текущий абзац уже видим.
                        if (viewModel.readerSpeaker.isSpeaking.value) {
                            val playing = viewModel.readerSpeaker.currentTextPlaying.value
                            scrollToReadingPositionOptional(
                                chapterIndex = playing.itemPos.chapterIndex,
                                chapterItemPosition = playing.itemPos.chapterItemPosition,
                                playState = playing.playState,
                            )
                        }
                    }
                }
            })

        // Движок автопрокрутки: старт/стоп по префу. Guard autoScrollJob == null
        // защищает от двойного запуска (например, после recreate Activity).
        lifecycleScope.launch {
            appPreferences.READER_AUTOSCROLL_ENABLED.flow().collect { enabled ->
                if (enabled) {
                    if (autoScrollJob == null) {
                        autoScrollJob = lifecycleScope.launch { runAutoScroll() }
                    }
                } else {
                    autoScrollJob?.cancel()
                    autoScrollJob = null
                }
            }
        }

        snapshotFlow { viewModel.state.settings.fullScreen.value }
            .asLiveData()
            .observe(this) { fullscreen ->
                when {
                    fullscreen -> setupFullScreenMode()
                    else -> setupNormalScreenMode()
                }
            }
        setupSystemBarAppearance()


        viewAdapter.listView.notifyDataSetChanged()
        lifecycleScope.launch {
            delay(200)
            fadeInTextLiveData.postValue(true)
        }



        when {
            // Use case: user opens app from media control intent
            viewModel.introScrollToSpeaker -> {
                viewModel.introScrollToSpeaker = false
                val itemPos = viewModel.readerSpeaker.currentTextPlaying.value.itemPos
                scrollToReadingPositionImmediately(
                    chapterIndex = itemPos.chapterIndex,
                    chapterItemPosition = itemPos.chapterItemPosition,
                )
            }
            // Use case: user opens reader on the same book, on the same chapter url (session is maintained)
            readerViewHandlersActions.introScrollToCurrentChapter -> {
                readerViewHandlersActions.introScrollToCurrentChapter = false
                val chapterState = viewModel.readingCurrentChapter
                val chapterStats =
                    viewModel.chaptersLoader.chaptersStats[chapterState.chapterUrl] ?: return
                initialScrollToChapterItemPosition(
                    chapterIndex = chapterStats.orderedChaptersIndex,
                    chapterItemPosition = chapterState.chapterItemPosition,
                    offset = chapterState.offset
                )
            }
        }
    }

    /**
     * Keep the top/bottom screen bands clear through every chapter. Preserve
     * the first visible item's offset relative to the padded reading area.
     */
    /** Refresh only visible engraved TextViews, without rebinding paragraphs. */
    private fun invalidateVisibleEngravedText(list: AbsListView) {
        fun invalidateDescendants(view: View) {
            if (view is my.noveldokusha.features.reader.ui.RecessedTextView) {
                if (view.isEngraved) view.invalidate()
            } else if (view is ViewGroup) {
                for (i in 0 until view.childCount) invalidateDescendants(view.getChildAt(i))
            }
        }
        for (i in 0 until list.childCount) invalidateDescendants(list.getChildAt(i))
    }

    private fun applyReaderViewportMargins(topDp: Float, bottomDp: Float) {
        val list = viewBind.listView
        val density = resources.displayMetrics.density
        val topPx = (topDp.coerceIn(0f, 100f) * density).toInt()
        val bottomPx = (bottomDp.coerceIn(0f, 100f) * density).toInt()
        if (list.paddingTop == topPx && list.paddingBottom == bottomPx) return

        val firstChild = list.getChildAt(0)
        val firstPosition = list.firstVisiblePosition
        val contentOffset = firstChild?.top?.minus(list.paddingTop)
        list.setPadding(list.paddingLeft, topPx, list.paddingRight, bottomPx)
        if (contentOffset != null) list.setSelectionFromTop(firstPosition, contentOffset)
    }

    private fun setupNormalScreenMode() {
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, true)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.displayCutout())
        controller.show(WindowInsetsCompat.Type.systemBars())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun setupFullScreenMode() {
        enableEdgeToEdge()
        // Fullscreen mode that ignores any cutout, notch etc.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.displayCutout())
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.hide(WindowInsetsCompat.Type.navigationBars())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun setupSystemBarAppearance() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        combine(
            snapshotFlow { viewModel.state.showReaderInfo.value },
            snapshotFlow { viewModel.state.settings.fullScreen.value }
        ) { showReaderInfo, fullScreen -> showReaderInfo to fullScreen }
            .distinctUntilChangedBy { (showReaderInfo, fullScreen) -> showReaderInfo || !fullScreen }
            .asLiveData().observe(this) { (showReaderInfo, fullScreen) ->
                val show = showReaderInfo || !fullScreen
                when {
                    show -> controller.show(WindowInsetsCompat.Type.statusBars())
                    else -> controller.hide(WindowInsetsCompat.Type.statusBars())
                }
            }
    }

    private fun scrollToReadingPositionOptional(
        chapterIndex: Int,
        chapterItemPosition: Int,
        playState: Utterance.PlayState,
        instant: Boolean = false,
    ) {
        // Always update the view to show current TTS item highlighting.
        // Полный rebind — только при смене абзаца или его состояния: currentReaderItem
        // эмитит на каждый PLAYING/LOADING того же абзаца, повторный
        // notifyDataSetChanged на каждой эмиссии вызывает rebind-шторм
        // (Skipped frames). Подсветка нового абзаца рисуется в getView, поэтому
        // одного rebind на смену позиции достаточно. playState включён в ключ,
        // т.к. LOADING и PLAYING одного абзаца рисуются адаптером по-разному.
        if (chapterIndex != lastReboundChapterIndex ||
            chapterItemPosition != lastReboundChapterItemPosition ||
            playState != lastReboundPlayState
        ) {
            lastReboundChapterIndex = chapterIndex
            lastReboundChapterItemPosition = chapterItemPosition
            lastReboundPlayState = playState
            viewAdapter.listView.notifyDataSetChanged()
        }

        // If user is scrolling, don't auto-scroll
        if (listIsScrolling) {
            // Fling мог быть прерван (шторм notifyDataSetChanged/подгрузка главы) без
            // финального IDLE — гейт «залипает» и follow-скролл молча отключается.
            // Сбрасываем только прерванный fling: при TOUCH_SCROLL палец может лежать
            // неподвижно дольше порога, и сброс дёргал бы список под ним.
            if (lastScrollState == AbsListView.OnScrollListener.SCROLL_STATE_FLING &&
                SystemClock.elapsedRealtime() - lastScrollEventTime > 500L
            ) {
                listIsScrolling = false
            } else {
                return
            }
        }

        // Check if the TTS item is already visible on screen
        val firstIndex = viewBind.listView.firstVisiblePosition
        val lastIndex = viewBind.listView.lastVisiblePosition

        for (index in firstIndex..lastIndex) {
            val item = viewAdapter.listView.getItem(index)
            if (
                item.chapterIndex == chapterIndex &&
                item is ReaderItem.Position &&
                item.chapterItemPosition == chapterItemPosition
            ) {
                val viewIndex = index - viewBind.listView.firstVisiblePosition
                val currentOffsetPx =
                    viewBind.listView.getChildAt(viewIndex).run { top - paddingTop }
                val newOffsetPx = 200.dpToPx(this@ReaderActivity)

                // Scroll only if item is below the desired visible position (fast scroll)
                if (currentOffsetPx > newOffsetPx) {
                    if (instant) {
                        viewBind.listView.setSelectionFromTop(index, newOffsetPx)
                    } else {
                        viewBind.listView.smoothScrollToPositionFromTop(index, newOffsetPx, 400)
                    }
                }
                return
            }
        }

        // Item not visible - use hybrid approach based on distance
        val itemIndex = indexOfReaderItem(
            list = viewModel.items,
            chapterIndex = chapterIndex,
            chapterItemPosition = chapterItemPosition
        )
        if (itemIndex == -1) return

        val itemPosition = viewAdapter.listView.fromIndexToPosition(itemIndex)
        val newOffsetPx = 200.dpToPx(this@ReaderActivity)

        // Calculate distance from visible area
        val distanceBelow = itemPosition - lastIndex
        val distanceAbove = firstIndex - itemPosition
        val threshold = 5 // Items within this distance get smooth scroll

        if (instant) {
            // stopped-follow: один инстантный прыжок вместо smooth-под-веток —
            // smoothScroll при невидимом окне недетерминирован до первого layout.
            viewBind.listView.setSelectionFromTop(itemPosition, newOffsetPx)
            return
        }

        when {
            distanceBelow in 1..threshold -> {
                // Close below visible area - smooth scroll
                viewBind.listView.smoothScrollToPositionFromTop(itemPosition, newOffsetPx, 400)
            }
            distanceAbove in 1..threshold -> {
                // Close above visible area - smooth scroll
                viewBind.listView.smoothScrollToPositionFromTop(itemPosition, newOffsetPx, 400)
            }
            else -> {
                // Far from visible area - instant scroll for better responsiveness
                viewBind.listView.setSelectionFromTop(itemPosition, newOffsetPx)
            }
        }
    }

    private fun scrollToReadingPositionForced(chapterIndex: Int, chapterItemPosition: Int) {
        // Search for the item being read otherwise do nothing
        val itemIndex = indexOfReaderItem(
            list = viewModel.items,
            chapterIndex = chapterIndex,
            chapterItemPosition = chapterItemPosition
        )
        if (itemIndex == -1) return
        val itemPosition = viewAdapter.listView.fromIndexToPosition(itemIndex)
        val newOffsetPx = 200.dpToPx(this)
        viewAdapter.listView.notifyDataSetChanged()
        viewBind.listView.smoothScrollToPositionFromTop(itemPosition, newOffsetPx, 500)
    }

    private fun scrollToReadingPositionImmediately(chapterIndex: Int, chapterItemPosition: Int) {
        // Search for the item being read otherwise do nothing
        val itemIndex = indexOfReaderItem(
            list = viewModel.items,
            chapterIndex = chapterIndex,
            chapterItemPosition = chapterItemPosition
        )
        if (itemIndex == -1) return
        val itemPosition = viewAdapter.listView.fromIndexToPosition(itemIndex)
        val newOffsetPx = 200.dpToPx(this)
        viewAdapter.listView.notifyDataSetChanged()
        viewBind.listView.setSelectionFromTop(itemPosition, newOffsetPx)
        viewAdapter.listView.notifyDataSetChanged()
    }

    /**
     * Индекс первого ПОЛНОСТЬЮ видимого элемента списка, а не первого частично
     * срезанного сверху: если верхний ребёнок обрезан (top < paddingTop), берём
     * следующий. Итерация по детям устойчива к флингу/оверскроллу, когда
     * одновременно обрезано несколько верхних вью.
     */
    private fun getFirstFullyVisibleItemIndex(): Int {
        val listView = viewBind.listView
        if (listView.childCount == 0) {
            return viewAdapter.listView.getFirstVisibleItemIndexGivenPosition(
                listView.firstVisiblePosition
            )
        }
        for (index in 0 until listView.childCount) {
            val child = listView.getChildAt(index) ?: continue
            if (child.top >= listView.paddingTop) {
                return viewAdapter.listView.getFirstVisibleItemIndexGivenPosition(
                    (listView.firstVisiblePosition + index)
                        .coerceAtMost(viewAdapter.listView.count - 1)
                )
            }
        }
        // Все дети обрезаны сверху — крайний случай (оверскролл/загрузка),
        // ограничиваемся нижней подложкой-границей.
        return viewAdapter.listView.getFirstVisibleItemIndexGivenPosition(
            (listView.firstVisiblePosition + listView.childCount - 1)
                .coerceAtMost(viewAdapter.listView.count - 1)
        )
    }

    private fun updateReadingState() {
        val firstVisibleItem = viewBind.listView.firstVisiblePosition
        val lastVisibleItem = viewBind.listView.lastVisiblePosition
        val totalItemCount = viewAdapter.listView.count
        val visibleItemCount =
            if (totalItemCount == 0) 0 else (lastVisibleItem - firstVisibleItem + 1)

        val isTop = visibleItemCount != 0 && firstVisibleItem <= 1
        val isBottom =
            visibleItemCount != 0 && (firstVisibleItem + visibleItemCount) >= totalItemCount - 1

        when (viewModel.chaptersLoader.readerState) {
            ReaderState.IDLE -> {
                // Загружаем следующую главу только если пользователь уже реально скроллил.
                // Это предотвращает преждевременную загрузку при programmatic setSelectionFromTop
                // в начале сессии, когда список ещё короткий и isBottom сразу true.
                if (isBottom && userHasScrolled) {
                    viewModel.chaptersLoader.tryLoadNext()
                }
                if (isTop) {
                    val firstItem = viewModel.items.getOrNull(0)
                    if (firstItem != null && firstItem !is ReaderItem.BookStart) {
                        viewModel.chaptersLoader.tryLoadPrevious()
                    }
                }
            }
            ReaderState.LOADING -> run {}
            ReaderState.INITIAL_LOAD -> run {}
        }
    }

    private fun initialScrollToChapterItemPosition(
        chapterIndex: Int,
        chapterItemPosition: Int,
        offset: Int
    ) {
        val index = indexOfReaderItem(
            list = viewModel.items,
            chapterIndex = chapterIndex,
            chapterItemPosition = chapterItemPosition
        )
        val position = viewAdapter.listView.fromIndexToPosition(index)
        if (index != -1) {
            viewBind.listView.setSelectionFromTop(position, offset)
        }
        fadeInTextLiveData.postValue(true)
    }

    private fun updateScrollBookkeeping(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastScrollBookkeepingMs < 50L) return
        lastScrollBookkeepingMs = now
        updateCurrentReadingPosSavingState(
            viewAdapter.listView.fromPositionToIndex(viewBind.listView.firstVisiblePosition)
        )
        updateInfoView()
    }

    private fun updateInfoView() {
        val lastVisiblePosition = viewBind.listView.lastVisiblePosition
        val itemIndex = viewAdapter.listView.fromPositionToIndex(lastVisiblePosition)
        viewModel.updateInfoViewTo(itemIndex, userHasScrolled = userHasScrolled)
    }

    private fun readingScrollAllowed(): Boolean =
        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            !viewModel.readerSpeaker.state.isPlaying.value &&
            viewBind.listView.height > 0

    private fun scrollReaderBy(pixels: Int, manual: Boolean) {
        if (pixels == 0 || !readingScrollAllowed()) return
        if (manual) userHasScrolled = true
        viewBind.listView.scrollListBy(pixels)
        if (pixels > 0 && !viewBind.listView.canScrollVertically(1)) {
            viewModel.chaptersLoader.tryLoadNext()
        }
    }

    private suspend fun awaitReaderFrame(): Long = suspendCancellableCoroutine { continuation ->
        val choreographer = Choreographer.getInstance()
        val callback = Choreographer.FrameCallback { frameTime ->
            if (continuation.isActive) continuation.resume(frameTime)
        }
        choreographer.postFrameCallback(callback)
        continuation.invokeOnCancellation { choreographer.removeFrameCallback(callback) }
    }

    private fun nativeScrollInProgress(): Boolean {
        if (listIsScrolling &&
            lastScrollState == AbsListView.OnScrollListener.SCROLL_STATE_FLING &&
            SystemClock.elapsedRealtime() - lastScrollEventTime > 500L) {
            listIsScrolling = false
            lastScrollState = AbsListView.OnScrollListener.SCROLL_STATE_IDLE
        }
        return listIsScrolling
    }

    private suspend fun CoroutineScope.runAutoScroll() {
        val density = resources.displayMetrics.density
        val motion = ReaderScrollMotion()
        try {
            while (isActive) {
                val frame = awaitReaderFrame()
                if (autoScrollPaused || analogGesture || nativeScrollInProgress() ||
                    !readingScrollAllowed() || appPreferences.READER_ANALOG_SCROLL_ENABLED.value ||
                    viewModel.state.showReaderInfo.value) {
                    motion.reset()
                    continue
                }
                val speed = appPreferences.READER_AUTOSCROLL_SPEED.value * density
                scrollReaderBy(motion.advance(frame, speed), manual = false)
            }
        } finally {
            updateScrollBookkeeping(force = true)
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (!novelReaderInitialized) return super.dispatchTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> autoScrollPaused = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> autoScrollPaused = false
        }
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val list = viewBind.listView
            val location = IntArray(2)
            list.getLocationOnScreen(location)
            val bounds = Rect(location[0], location[1], location[0] + list.width, location[1] + list.height)
            val density = resources.displayMetrics.density
            val inside = list.isShown && bounds.contains(event.rawX.toInt(), event.rawY.toInt())
            val edgeDistance = minOf(event.rawX - bounds.left, bounds.right - event.rawX) / density
            // Leave the very outer system-back gesture area untouched.
            if (appPreferences.READER_ANALOG_SCROLL_ENABLED.value &&
                !viewModel.state.showReaderInfo.value &&
                !appPreferences.READER_SELECTABLE_TEXT.value &&
                readingScrollAllowed() && inside && edgeDistance in 24f..64f) {
                analogGesture = true
                analogPointer = event.getPointerId(0)
                analogStartY = event.y
                analogY = event.y
                analogHeld = false
                analogCancelled = false
                analogJob?.cancel()
                analogJob = lifecycleScope.launch {
                    delay(250L)
                    if (!analogGesture || analogCancelled) return@launch
                    analogHeld = true
                    val motion = ReaderScrollMotion()
                    while (isActive && analogGesture && !analogCancelled &&
                        appPreferences.READER_ANALOG_SCROLL_ENABLED.value && readingScrollAllowed()) {
                        val frame = awaitReaderFrame()
                        if (!analogGesture || analogCancelled || !readingScrollAllowed()) break
                        if (nativeScrollInProgress()) {
                            motion.reset()
                            continue
                        }
                        val speed = analogScrollSpeed((analogStartY - analogY) / density) * density
                        scrollReaderBy(motion.advance(frame, speed), manual = true)
                    }
                }
                return true
            }
        }
        if (!analogGesture) return super.dispatchTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(analogPointer)
                if (index >= 0) analogY = event.getY(index)
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                analogCancelled = true
                analogJob?.cancel()
            }
            MotionEvent.ACTION_UP -> {
                val tap = !analogHeld && !analogCancelled &&
                    kotlin.math.abs(event.y - analogStartY) < 12f * resources.displayMetrics.density
                cancelAnalogGesture()
                if (tap) {
                    val linePx = appPreferences.READER_FONT_SIZE.value *
                        appPreferences.READER_LINE_HEIGHT.value * resources.displayMetrics.scaledDensity
                    if (readingScrollAllowed()) {
                        userHasScrolled = true
                        // Use ListView's native vsync-driven animation for short steps.
                        viewBind.listView.smoothScrollBy((linePx * 3f).toInt().coerceAtLeast(1), 180)
                    }
                }
                updateScrollBookkeeping(force = true)
            }
            MotionEvent.ACTION_CANCEL -> cancelAnalogGesture()
        }
        return true
    }

    private fun cancelAnalogGesture() {
        analogJob?.cancel()
        analogJob = null
        analogGesture = false
        analogPointer = -1
    }

    override fun onPause() {
        // Автопрокрутка не должна двигать список, пока Activity не на экране.
        autoScrollPaused = true
        cancelAnalogGesture()
        updateCurrentReadingPosSavingState(
            firstVisibleItemIndex = viewAdapter.listView.fromPositionToIndex(
                viewBind.listView.firstVisiblePosition
            )
        )
        // Explicitly save to database when app pauses
        viewModel.saveCurrentReadingPosition()
        // Снапшот для catch-up-гейта в onResume: там флаг читается ДО своего сброса,
        // поэтому фиксируем его значение на момент ухода из экрана.
        userHasScrolledAtPause = userHasScrolled
        followWhileStoppedEnabled = true
        super.onPause()
    }

    override fun onResume() {
        super.onResume()

        // Возобновляем автопрокрутку после возврата на экран, если она включена.
        autoScrollPaused = false

        NarratorMediaControlsService.maybeAutoResume()

        // Сброс текущего флага — семантика поля: каждый возврат в приложение снова
        // разрешает реальный жест (TOUCH_SCROLL) как триггер догрузки глав
        // (гейт в updateReadingState и updateInfoViewTo → ReaderSession preload/авто-стоп).
        // На catch-up-гейт ниже сброс не влияет: тот читает снапшот
        // userHasScrolledAtPause, зафиксированный в onPause.
        userHasScrolled = false

        // catch-up дотягивает view только к ЖИВОЙ озвучке: говорит (экран погашен,
        // follow-скролл заморожен) или паузнута системой (наушники). Авто-остановленный
        // TTS (isActive, но не isSpeaking и не pausedBySystem) catch-up не дёргает:
        // его позиция сброшена на заголовок главы, и прыжок к ней на каждом
        // lock/unlock — это баг «перекидывает на начало главы» (OEM-гонка
        // pause→resume→pause→resume стирала снапшот ниже).
        // Гейт читает снапшот флага момента onPause: если юзер после паузы сам листал
        // (TOUCH_SCROLL), его позицию не трогаем — и это работает, потому что сброс
        // выше обнуляет только текущий флаг, а не снапшот.
        // Прочитали и очистили независимо от гейта catch-up ниже: если stopped-ветка
        // успела записать pending-позицию, catch-up обязан пойти re-issue'ем, а не
        // smoothScroll'ом (иначе stale-расстояние до первого layout → двойной дёрг).
        val snapPendingFromStopped = followAppliedWhileStopped
        followAppliedWhileStopped = false

        val ttsAlive = viewModel.readerSpeaker.isSpeaking.value || ReaderTextToSpeech.pausedBySystem
        if (viewModel.readerSpeaker.isActive.value && ttsAlive && !userHasScrolledAtPause) {
            viewModel.readerSpeaker.forceUpdateCurrentItemState()
            val position = viewModel.readerSpeaker.getActualPlayingPosition()
                ?: viewModel.readerSpeaker.currentTextPlaying.value.itemPos
            val itemIndex = indexOfReaderItem(
                list = viewModel.items,
                chapterIndex = position.chapterIndex,
                chapterItemPosition = position.chapterItemPosition
            )
            if (itemIndex == -1) return
            val itemPosition = viewAdapter.listView.fromIndexToPosition(itemIndex)
            val newOffsetPx = 200.dpToPx(this)
            if (snapPendingFromStopped) {
                // Идемпотентный re-issue уже записанного pending-позиции: smoothScroll зафиксировал бы
                // stale-расстояние до первого layout, а traversal затем применит snap → двойной дёрг.
                viewBind.listView.setSelectionFromTop(itemPosition, newOffsetPx)
            } else {
                viewBind.listView.smoothScrollToPositionFromTop(itemPosition, newOffsetPx, 500)
            }
        }

        if (viewModel.chaptersLoader.hasLoadingError) {
            viewModel.chaptersLoader.retryFailed()
        }
    }

    private fun updateCurrentReadingPosSavingState(firstVisibleItemIndex: Int) {
        val item = viewModel.items.getOrNull(firstVisibleItemIndex) ?: return
        if (item !is ReaderItem.Position) return

        val offset = viewBind.listView.run { (getChildAt(0)?.top ?: return) - paddingTop }
        val position = ChapterState(
            chapterUrl = item.chapterUrl,
            chapterItemPosition = item.chapterItemPosition,
            offset = offset,
            savedWithSplit = appPreferences.READER_SENTENCE_SPLITTING.value
        )
        if (position != viewModel.readingCurrentChapter) viewModel.readingCurrentChapter = position
    }
}
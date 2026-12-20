package com.example.quranoffline

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.clickable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.quranoffline.BuildConfig
import com.example.quranoffline.data.AssetMode
import com.example.quranoffline.data.RecitationEngine
import com.example.quranoffline.data.TajweedFormerManager
import com.example.quranoffline.data.QuranAyah
import com.example.quranoffline.data.QuranWord
import com.example.quranoffline.data.selectionKey
import com.example.quranoffline.data.QuranAyahMetadata
import com.example.quranoffline.data.QuranViewModel
import com.example.quranoffline.data.CorrectionPhase
import com.example.quranoffline.data.CorrectionSettings
import com.example.quranoffline.data.ResumePosition
import com.example.quranoffline.data.RecitationInputMode
import com.example.quranoffline.data.WordStatus
import com.example.quranoffline.data.displayPause
import com.example.quranoffline.data.QuranTextPresentation
import com.example.quranoffline.data.WordReferenceLine
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

internal val WordReferenceFontFamily = FontFamily(Font(R.font.kfgqpc_hafs_uthmanic_script))

class MainActivity : ComponentActivity() {
    private val quranViewModel: QuranViewModel by viewModels()
    private val microphonePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) quranViewModel.startListening()
    }
    private val createBackup = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let(quranViewModel::exportBackup)
    }

    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(quranViewModel::restoreBackup)
    }

    private val setupVisible = androidx.compose.runtime.mutableStateOf(false)
    private var closeSetup: (String) -> Unit = {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // First-open setup screen. The ViewModel is created here, now, so the real loading runs behind the screen (it used to be created lazily
        // by the main screen, which was not shown yet, so nothing ever advanced). The watchdog below is a main-looper timer outside Compose:
        // whatever state the bar, the layout download or the audio is in, the screen closes WATCHDOG_MS after the activity starts.
        LaunchTiming.mark("onCreate")
        setupVisible.value = FirstOpenSetup.shouldShow(applicationContext)
        com.example.quranoffline.data.SetupProgress.setupShown = setupVisible.value
        if (setupVisible.value) {
            com.example.quranoffline.data.SetupProgress.setupActive = true
            val bars = FirstOpenSetup.Bars(window).also { it.apply() }
            closeSetup = { reason ->
                if (setupVisible.value) {
                    setupVisible.value = false
                    com.example.quranoffline.data.SetupProgress.setupActive = false
                    FirstOpenSetup.markDone(applicationContext)
                    bars.restore()
                    LaunchTiming.mark("setup screen closed ($reason)")
                    LaunchTiming.firstTappableFrameAfter("setup screen closed")
                }
            }
            quranViewModel.hashCode()
            LaunchTiming.mark("setup screen shown, ViewModel created (loading starts)")
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ closeSetup("watchdog at ${FirstOpenSetup.WATCHDOG_MS} ms") }, FirstOpenSetup.WATCHDOG_MS)
        } else {
            LaunchTiming.mark("no setup screen this launch")
        }
        window.decorView.layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        if (BuildConfig.DEBUG && intent?.getBooleanExtra("quranlab_sample", false) == true) {
            runDebugQuranLabSample()
        }
        setContent {
            val appearanceSpec = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(AppearanceStore.load(applicationContext)) }
            val appearance = androidx.compose.runtime.remember(appearanceSpec.value) { appearanceSpec.value.resolve() }
            val editAppearance = androidx.compose.runtime.remember<(AppearanceSpec) -> Unit> { { n -> appearanceSpec.value = n; AppearanceStore.save(applicationContext, n) } }
            androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, LocalAppearance provides appearance, LocalAppearanceSpec provides appearanceSpec.value, LocalAppearanceEdit provides editAppearance) {
            QuranOfflineTheme {
                // First open after a fresh install: setup screen with the real progress. The app underneath is not composed until it closes, so its first-run dialogs wait too.
                if (setupVisible.value) FirstOpenSetupScreen { closeSetup("bar finished and audio settled") } else
                QuranOfflineApp(
                    viewModel = quranViewModel,
                    onRequestMicrophone = {
                        microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    onExportBackup = { createBackup.launch("quran-online-backup.json") },
                    onRestoreBackup = { openBackup.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) },
                    onExportReport = { scope, fmt ->
                        quranViewModel.exportReport(fmt, scope) { file, mime ->
                            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.exports", file)
                            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType(mime).putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            startActivity(android.content.Intent.createChooser(send, null))
                        }
                    },
                )
            }
            }
        }
    }
    private fun runDebugQuranLabSample() {
        val ctx = applicationContext
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                val model = TajweedFormerManager.ensureModel(ctx).getOrThrow()
                val clip = model.sampleClips.firstOrNull()
                if (clip != null) {
                    val session = model.listen(
                        clip,
                        ai.quranlab.tajweedformer.TajweedSessionOptions(
                            heads = TajweedFormerManager.ENGINE_HEADS,
                            backend = ai.quranlab.tajweedformer.TajweedSessionOptions.Backend.CPU,
                            pace = ai.quranlab.tajweedformer.TajweedSessionOptions.Pace.FAST,
                        ),
                    )
                    var finalText = ""
                    session.chunks.collect { chunk ->
                        if (chunk.decoded.isFinal) finalText = chunk.decoded.text
                    }
                    session.finish()
                    android.util.Log.i("QuranLab", "sample=${clip.name} decoded=$finalText")
                } else {
                    android.util.Log.i("QuranLab", "No sampleClips available in model.")
                }
                android.util.Log.i("QuranLab", "diagnose=${TajweedFormerManager.diagnoseJson(ctx)}")
            } catch (t: Throwable) {
                android.util.Log.e("QuranLab", "sample failed: ${t.message}", t)
            }
        }
    }
}

@Composable
private fun QuranOfflineTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LocalAppearance.current.colorScheme(),
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuranOfflineApp(
    viewModel: QuranViewModel,
    onRequestMicrophone: () -> Unit,
    onExportBackup: () -> Unit,
    onRestoreBackup: () -> Unit = {},
    onExportReport: (String, String) -> Unit = { _, _ -> },
) {
    val state = viewModel.uiState.value
    val context = LocalContext.current
    val startRecitation = {
        if (state.inputMode == RecitationInputMode.TYPING) {
            viewModel.startTypedRecitation()
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            // A selected block decides the start (first selected ayah) and the end (last selected ayah), in every tab.
            val sel = state.selectedAyahIndices
            if (sel.isNotEmpty() && !state.listening) state.allAyahs.getOrNull(sel.first())?.let { viewModel.prepareTasmeeForSelection(it.surah, it.ayah) }
            viewModel.startListening()
        } else {
            onRequestMicrophone()
        }
    }
    val resumeRecitation = startRecitation
    // v25.54: opens on the first tab of the user's order (Surahs by default; the standalone memorization tab 0 was removed); the reader tab (4) opens a full-screen reader, so it is skipped.
    val firstTab = LocalAppearanceSpec.current.tabOrder.firstOrNull { it != 4 } ?: 1
    var tab by remember { mutableIntStateOf(firstTab) }
    var immersive by rememberSaveable { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    // The reading tab is the full-screen page reader; leaving it returns to the memorization tab.
    LaunchedEffect(tab) {
        if (tab == 4) immersive = true
        // Leaving the reading tab by any route ends the action it was running, so no hidden page or live microphone survives it.
        else if (immersive) { viewModel.leaveRecitation(); immersive = false }
    }
    var showSettings by remember { mutableStateOf(false) }
    var showGoTo by remember { mutableStateOf(false) }
    var showLegalNotices by rememberSaveable { mutableStateOf(false) }
    // v18: on the very first launch only, advise (do not force) the word-pack download; its button opens Settings > Download settings at the word section.
    val firstRunCtx = LocalContext.current
    val firstRunPrefs = remember { firstRunCtx.getSharedPreferences("quran_first_run", android.content.Context.MODE_PRIVATE) }
    var showWordPackPrompt by remember { mutableStateOf(!firstRunPrefs.getBoolean("word_pack_prompt_done", false)) }
    var settingsStartSection by remember { mutableStateOf<Int?>(null) }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(Modifier.fillMaxSize()) {
        // v25.55: tab 4 (Reading) is drawn by the full-screen reader directly. It used to draw the Scaffold with the old reader page for a few frames before the LaunchedEffect turned immersive on (the flash).
        if (!immersive && tab != 4) Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text("المصحف", fontWeight = FontWeight.Bold, color = Color.White)
                            Text("حفظ وتسميع القرآن", style = MaterialTheme.typography.labelSmall, color = Color(0xFFD6EEE5))
                        }
                    },
                    actions = {
                        IconButton(onClick = { showSearch = true }) {
                            Icon(Icons.Default.Search, contentDescription = "بحث في القرآن", tint = Color.White)
                        }
                        IconButton(onClick = { showGoTo = true }) {
                            Icon(Icons.Default.Explore, contentDescription = "الانتقال السريع", tint = Color.White)
                        }
                        IconButton(onClick = { immersive = true }) {
                            Icon(Icons.Default.Fullscreen, contentDescription = "قراءة بملء الشاشة", tint = Color.White)
                        }
                        IconButton(onClick = { tab = 4; immersive = true }) {
                            Icon(Icons.Default.MenuBook, contentDescription = "القراءة والاستماع", tint = Color.White)
                        }
                        IconButton(onClick = { viewModel.clearNotice(); showSettings = true }) {
                            Icon(Icons.Default.Settings, contentDescription = "الإعدادات", tint = Color.White)
                        }
                        Surface(
                            color = LocalAppearance.current.chip,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.padding(end = 12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Default.PlayArrow, null, tint = Color.White)
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    if (state.engine == RecitationEngine.QURAN_LAB) "أوفلاين · V4" else "SpeechRecognizer",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = LocalAppearance.current.primary,
                        titleContentColor = Color.White,
                        actionIconContentColor = Color.White,
                    ),
                )
                val tabOrder = LocalAppearanceSpec.current.tabOrder
                ScrollableTabRow(
                    selectedTabIndex = tabOrder.indexOf(tab).coerceAtLeast(0),
                    containerColor = LocalAppearance.current.primary,
                    contentColor = Color.White,
                    edgePadding = 8.dp,
                    indicator = { positions ->
                        val shown = tabOrder.indexOf(tab).coerceAtLeast(0)
                        if (shown < positions.size) {
                            TabRowDefaults.SecondaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(positions[shown]),
                                height = 3.dp,
                                color = Color(0xFFF2C879),
                            )
                        }
                    },
                ) {
                    tabOrder.forEach { index ->
                        val title = AppearanceSpec.TAB_TITLES[index].orEmpty()
                        Tab(
                            selected = tab == index,
                            onClick = { tab = index },
                            text = { Text(title, fontSize = 14.sp, fontWeight = if (tab == index) FontWeight.Bold else FontWeight.Normal) },
                            selectedContentColor = Color.White,
                            unselectedContentColor = LocalAppearance.current.tabUnselected,
                        )
                    }
                }
            }
        },
    ) { padding ->
        if (state.loadingAssets && state.ayahs.isEmpty()) {
            LoadingScreen(state.notice, Modifier.padding(padding))
        } else {
            when (tab) {
            1 -> MushafIndexScreen(
                state = state,
                onSelectSurah = { surah ->
                    viewModel.selectSurah(surah)
                    tab = 4
                },
                modifier = Modifier.padding(padding),
            )
            2 -> JuzIndexScreen(
                state = state,
                onSelectSurah = { surah, ayah ->
                    viewModel.openSurahAt(surah, ayah)
                    tab = 4
                },
                modifier = Modifier.padding(padding),
            )
            3 -> HistoryScreen(
                state = state,
                onClear = viewModel::clearSessions,
                onClearErrors = viewModel::clearCorrectedErrors,
                onExport = onExportBackup,
                onRestore = onRestoreBackup,
                onExportReport = onExportReport,
                onOpenSession = { id -> viewModel.openSession(id); tab = 4 },
                onOpenMark = { id -> viewModel.openSaveMark(id); tab = 4 },
                onErrorLogToggle = viewModel::setErrorLogEnabled,
                modifier = Modifier.padding(padding),
            )
            4 -> ReaderScreen(
                state = state,
                onStart = {
                    if (state.listening) viewModel.stopListening() else startRecitation()
                },
                onInputModeChange = viewModel::setRecitationInputMode,
                onTypedInputChange = viewModel::updateTypedInput,
                onSubmitTyped = viewModel::submitTypedRecitation,
                onSave = viewModel::saveCurrentSession,
                onSetStart = viewModel::setMemorizationStart,
                onMemorizeFromHere = viewModel::startMemorizationFrom,
                onStartAfterOpening = viewModel::startMemorizationAfterOpening,
                onCorrection = viewModel::playCorrectionForCurrentWord,
                onStopCorrection = viewModel::stopCorrection,
                onPreviousAyah = viewModel::startFromPreviousAyah,
                onResume = resumeRecitation,
                onPlayAyah = viewModel::playAyah,
                onPlayBasmala = viewModel::playOpeningBasmala,
                onReadFromHere = viewModel::playFromHere,
                onReadSurahFromHere = viewModel::playSurahFromHere,
                onPlaySelected = viewModel::playSelectedAyahs,
                onPlayScopeFromHere = viewModel::playReaderScopeFromHere,
                onBookmark = viewModel::saveBookmark,
                onClearSelection = viewModel::clearAyahSelection,
                onTapAyah = viewModel::tapAyahSelection,
                onLongPressAyah = viewModel::beginAyahSelection,
                onStop = viewModel::stopReader,
                onScope = viewModel::playReaderScope,
                onPageChanged = viewModel::goToPage,
                onPreviousPage = viewModel::previousPage,
                onNextPage = viewModel::nextPage,
                modifier = Modifier.padding(padding),
            )
            6 -> KhatmaScreen(
                state = state,
                onUpdate = viewModel::updateKhatma,
                onRename = viewModel::renameKhatma,
                onAdd = viewModel::addKhatma,
                onActivate = viewModel::activateKhatma,
                onDelete = viewModel::deleteKhatma,
                onOpenIndex = { idx -> viewModel.openKhatmaIndex(idx); tab = 4 },
                modifier = Modifier.padding(padding),
            )
            }
            if (showLegalNotices) {
                LegalNoticesDialog(onDismiss = { showLegalNotices = false })
            }
        }
        }
        if (tasmeeRangeRequest.value) {
            val anchor = viewModel.tasmeeAnchor() ?: (1 to 1)
            TasmeeRangeSheet(
                state = state, surah = anchor.first, ayah = anchor.second, onDismiss = { tasmeeRangeRequest.value = false },
                onScope = { sc -> viewModel.prepareTasmeeRange(sc, anchor.first, anchor.second) },
                onCustom = { s1, a1, s2, a2 -> viewModel.prepareTasmeeCustom(s1, a1, s2, a2) },
                onNumberRange = { byJuz, a, b -> viewModel.prepareTasmeeByRange(byJuz, a, b) },
            )
        }
        if (immersive || tab == 4) ImmersiveReader(state = state, viewModel = viewModel, onStartListening = startRecitation, onExit = { viewModel.leaveRecitation(); immersive = false; if (tab == 4) tab = 1 })
        if (showSettings) SettingsLayer(
            state = state, onClose = { showSettings = false },
            onModeChange = viewModel::setMode, onDownload = viewModel::downloadCurrentSurah, onDeleteDownload = viewModel::deleteCurrentSurah,
            onUpdateCorrectionSettings = viewModel::updateCorrectionSettings, onResetCorrectionSettings = viewModel::resetCorrectionSettings,
            onShowLegalNotices = { showLegalNotices = true },
            onEngineChange = viewModel::setEngine,
            onPrefetchTajweed = viewModel::prefetchTajweedModel,
            onRemoveTajweed = viewModel::removeTajweedModels,
            onDiagnoseTajweed = viewModel::diagnoseTajweed,
            startSection = settingsStartSection, onStartSectionUsed = { settingsStartSection = null },
        )
        if (showWordPackPrompt) AlertDialog(
            onDismissRequest = { firstRunPrefs.edit().putBoolean("word_pack_prompt_done", true).apply(); showWordPackPrompt = false },
            title = { Text("تنزيل صوت الكلمات (اختياري)") },
            text = { Text("صوت الكلمة الواحدة يُبثّ من الإنترنت عند الحاجة. تنزيل حزمة الكلمات مسبقًا (3.74 جيجابايت، مقاس فعليًا) يجعل التصحيح أسرع، خصوصًا إذا كان الإنترنت بطيئًا، ويعمل دون اتصال. التنزيل غير إلزامي، والتطبيق يعمل بدونه، ويمكنك حذفه في أي وقت من إعدادات التنزيل. وإن كان الإنترنت سريعًا وجيدًا فلا حاجة إلى تنزيلها.\n\nإرشاد: ضع الهاتف على الوضع الصامت أثناء التسميع. يفتح التطبيق الميكروفون ويغلقه تلقائيًا وبشكل متكرر ليواكب تلاوتك، فتظهر أصوات تشغيل الميكروفون وإيقافه، وهي مزعجة.") },
            confirmButton = {
                TextButton(onClick = {
                    firstRunPrefs.edit().putBoolean("word_pack_prompt_done", true).apply()
                    WordPackPrompt.openWordSection = true
                    settingsStartSection = 4
                    showWordPackPrompt = false
                    viewModel.clearNotice()
                    showSettings = true
                }) { Text("اذهب إلى إعدادات التنزيل") }
            },
            dismissButton = {
                TextButton(onClick = { firstRunPrefs.edit().putBoolean("word_pack_prompt_done", true).apply(); showWordPackPrompt = false }) { Text("لاحقًا") }
            },
        )
        if (showSearch) QuranSearchOverlay(
            state = state, viewModel = viewModel, onClose = { showSearch = false },
            onOpenAyah = { surah, ayah -> viewModel.pageOfAyah(surah, ayah)?.let { viewModel.jumpToPage(it) }; viewModel.beginAyahSelection(surah, ayah); showSearch = false; tab = 4 },
        )
        if (showGoTo) GoToDialog(state = state, viewModel = viewModel, onDismiss = { showGoTo = false }, onGo = { page -> viewModel.jumpToPage(page); showGoTo = false; tab = 4 })
        // Quran Lab's optional recitation-sharing consent sheet host (only active when QURANLAB_KEY is configured).
        val qlClient = remember(context, state.engine) {
            if (state.engine == RecitationEngine.QURAN_LAB) TajweedFormerManager.clientOrNull(context) else null
        }
        if (qlClient != null) {
            ai.quranlab.tajweedformer.compose.SharingSheetHost(
                client = qlClient,
                style = ai.quranlab.tajweedformer.compose.SharingStyle(accent = LocalAppearance.current.primary),
            )
        }
        }
    }
}

@Composable
private fun LegalNoticesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val legalFiles = remember {
        listOf(
            "CREDITS.md",
            "NOTICE.md",
            "PRIVACY.md",
            "LICENSE-APACHE-2.0.txt",
            "LICENSE-CC-BY-3.0.txt",
        )
    }
    val notices = remember(context, legalFiles) {
        buildString {
            legalFiles.forEach { filename ->
                append("\n\n========== ").append(filename).append(" ==========\n\n")
                runCatching {
                    context.assets.open("third_party_licenses/$filename").bufferedReader().use { it.readText() }
                }.onSuccess { append(it) }
                    .onFailure { append("تعذر قراءة هذا الملف من داخل التطبيق: ${it.message ?: "خطأ غير معروف"}") }
            }
        }.trim()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إشعارات المصادر وحقوق الاستخدام", textAlign = TextAlign.Right) },
        text = {
            Text(
                notices,
                modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                textAlign = TextAlign.Right,
                color = Color(0xFF45404D),
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } },
    )
}

@Composable
private fun LoadingScreen(notice: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize().background(Color(0xFFF7FAF8)),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
            modifier = Modifier.padding(24.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 30.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CircularProgressIndicator(color = LocalAppearance.current.primary)
                Text("جاري تجهيز ورد", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color(0xFF17231F))
                Text(notice.ifBlank { "جاري تحميل النص والتوقيتات…" }, textAlign = TextAlign.Center, color = Color(0xFF52635B))
            }
        }
    }
}

@Composable
private fun MushafIndexScreen(
    state: com.example.quranoffline.data.QuranUiState,
    onSelectSurah: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val metadata = state.metadata
    var surahQuery by remember { mutableStateOf("") }
    val shownSuras = remember(metadata, surahQuery) {
        val all = metadata?.suras.orEmpty()
        val q = com.example.quranoffline.data.normalizeArabicForMatch(surahQuery).replace("سورة", "").trim()
        if (q.isEmpty()) all else all.filter { it.index.toString() == q || com.example.quranoffline.data.normalizeArabicForMatch(it.arabicName).replace("ال", "").contains(q.replace("ال", "")) || com.example.quranoffline.data.normalizeArabicForMatch(it.arabicName).contains(q) }
    }
    LazyColumn(
        modifier = modifier.fillMaxSize().background(Color(0xFFF7FAF8)).padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            SectionHeader(
                title = "السور",
                subtitle = "اختر السورة لفتح موضع الحفظ والتسميع الحالي.",
            )
        }
        item {
            OutlinedTextField(
                value = surahQuery, onValueChange = { surahQuery = it }, singleLine = true,
                placeholder = { Text("ابحث باسم السورة أو رقمها") },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        items(shownSuras, key = { it.index }) { surah ->
            Card(
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("${surah.index}", color = Color(0xFF52635B), style = MaterialTheme.typography.titleMedium)
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                        Text("سورة ${surah.arabicName}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Text("${revelationLabel(surah.revelationType)} • ${surah.ayahCount} آية • صفحة ${metadata?.ayah(surah.index, 1)?.page ?: "—"}", color = Color(0xFF52635B), style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        onClick = { onSelectSurah(surah.index) },
                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = LocalAppearance.current.primary),
                    ) {
                        Text("فتح")
                    }
                }
            }
        }
    }
}

@Composable
private fun JuzIndexScreen(
    state: com.example.quranoffline.data.QuranUiState,
    onSelectSurah: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val metadata = state.metadata
    LazyColumn(
        modifier = modifier.fillMaxSize().background(Color(0xFFF7FAF8)).padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            SectionHeader(
                title = "الأجزاء",
                subtitle = "بداية كل جزء حسب ترتيب المصحف وصفحاته.",
            )
        }
        items(metadata?.juzs.orEmpty(), key = { it.index }) { juz ->
            val surah = metadata?.sura(juz.surah)
            val ayah = metadata?.ayah(juz.surah, juz.ayah)
            var expanded by rememberSaveable(juz.index) { mutableStateOf(false) }
            val entries = remember(metadata, juz.index, expanded) {
                if (expanded && metadata != null) com.example.quranoffline.data.JuzSurahs.forJuz(metadata, juz.index) else emptyList()
            }
            Card(
                shape = RoundedCornerShape(8.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("${juz.index}", color = Color(0xFF52635B), style = MaterialTheme.typography.titleMedium)
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                            Text("الجزء ${juz.index}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            Text("${surah?.arabicName ?: "السورة ${juz.surah}"} • الآية ${juz.ayah} • صفحة ${ayah?.page ?: "—"}", color = Color(0xFF52635B), style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(onClick = { onSelectSurah(juz.surah, juz.ayah) }) { Text("فتح") }
                        Text(if (expanded) "▲" else "▼", color = Color(0xFF52635B))
                    }
                    if (expanded) {
                        entries.forEach { e ->
                            val name = metadata?.sura(e.surah)?.arabicName ?: "السورة ${e.surah}"
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { onSelectSurah(e.surah, e.startAyah) }
                                    .background(Color(0xFFF1F6F3)).padding(horizontal = 24.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text("${e.surah}", color = Color(0xFF52635B))
                                Text("سورة $name", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                                if (e.partial) Text("جزء منها: ${e.startAyah}–${e.endAyah}", color = Color(0xFF9A3412), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, color = Color(0xFF17231F), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Color(0xFF52635B), style = MaterialTheme.typography.bodySmall)
    }
}

private const val SHOW_TODAY_GOAL_BOX = false

@Composable
private fun CorrectionSettingsCard(
    settings: CorrectionSettings,
    onUpdate: ((CorrectionSettings) -> CorrectionSettings) -> Unit,
    onReset: () -> Unit,
) {
    val controlsEnabled = settings.automaticCorrectionEnabled
    Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("سياسة تصحيح الشيخ", fontWeight = FontWeight.Bold)
                    Text("يمكن تعديل توقيت التصحيح وحساسية الأخطاء محلياً.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF66736C))
                }
                OutlinedButton(onClick = onReset) { Text("الافتراضي") }
            }
            SettingSwitchRow(
                title = "التصحيح التلقائي",
                description = "شغّل المرجع تلقائياً عند ثبوت خطأ أو تخطٍ.",
                checked = settings.automaticCorrectionEnabled,
                enabled = true,
                onCheckedChange = { checked -> onUpdate { it.copy(automaticCorrectionEnabled = checked) } },
            )
            SettingSwitchRow(
                title = "تصحيح الكلمة الخاطئة",
                description = "يطبّق التصحيح على الكلمة التي لا تطابق الموضع المتوقع.",
                checked = settings.correctWrongWords,
                enabled = controlsEnabled,
                onCheckedChange = { checked -> onUpdate { it.copy(correctWrongWords = checked) } },
            )
            SettingSwitchRow(
                title = "تصحيح الكلمات المتخطاة",
                description = "يصحح أول كلمة تركتها عند الانتقال إلى كلمة لاحقة.",
                checked = settings.correctSkippedWords,
                enabled = controlsEnabled,
                onCheckedChange = { checked -> onUpdate { it.copy(correctSkippedWords = checked) } },
            )
            SettingSwitchRow(
                title = "الرجوع التلقائي إلى الآية السابقة",
                description = "عند اكتشاف بدء الآية السابقة، يرجع إليها ويبدأ منها دون ضغط زر.",
                checked = settings.automaticPreviousAyah,
                enabled = controlsEnabled,
                onCheckedChange = { checked -> onUpdate { it.copy(automaticPreviousAyah = checked) } },
            )
            SettingSwitchRow(
                title = "الاستماع إلى البسملة الافتتاحية تلقائياً",
                description = "عند بداية سورة مؤهلة: ابدأ بالآية مباشرة أو قل البسملة ثم الآية؛ سيتعرف النظام على الخيارين دون احتساب البسملة آية.",
                checked = settings.listenForOpeningBasmala,
                enabled = true,
                onCheckedChange = { checked -> onUpdate { it.copy(listenForOpeningBasmala = checked) } },
            )
            SettingSwitchRow(
                title = "تصحيح القفز بين الآيات",
                description = "يثبت الآية المتوقعة ولا يتبع آية قفزت إليها.",
                checked = settings.correctAyahJumps,
                enabled = controlsEnabled,
                onCheckedChange = { checked -> onUpdate { it.copy(correctAyahJumps = checked) } },
            )
            Text("متى تُقرأ الآية كاملة؟", fontWeight = FontWeight.SemiBold, color = Color(0xFF183D33))
            Text("تُقرأ الكلمة فقط قبل هذا العدد، وتُقرأ الكلمة الأولى ثم الآية كاملة عند بلوغه في الآية نفسها.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF66736C))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                (0..CorrectionSettings.MAX_ERROR_THRESHOLD).forEach { count ->
                    FilterChip(
                        selected = settings.wholeAyahAfterConsecutiveErrors == count,
                        enabled = controlsEnabled,
                        onClick = { onUpdate { it.copy(wholeAyahAfterConsecutiveErrors = count) } },
                        label = { Text(if (count == 0) "إيقاف" else "$count") },
                    )
                }
            }
            Text("الافتراضي الحالي: 3 أخطاء متتالية في الآية نفسها. «إيقاف» يعطّل قراءة الآية كاملة.", style = MaterialTheme.typography.labelSmall, color = Color(0xFF66736C))
            SettingSwitchRow(
                title = "تشغيل مقطع أول خطأ قبل الآية",
                description = "عند اختيار الآية كاملة: شغّل مقطع أول خطأ ثم الآية، أو الآية وحدها.",
                checked = settings.playFirstErrorBeforeWholeAyah,
                enabled = controlsEnabled,
                onCheckedChange = { checked -> onUpdate { it.copy(playFirstErrorBeforeWholeAyah = checked) } },
            )
            Text("عدد تكرار مقطع الكلمة", fontWeight = FontWeight.SemiBold, color = Color(0xFF183D33))
            RepeatChoices(
                value = settings.wordRepeatCount,
                enabled = controlsEnabled,
                onSelected = { count -> onUpdate { current -> current.copy(wordRepeatCount = count) } },
            )
            Text("عدد تكرار الآية الكاملة", fontWeight = FontWeight.SemiBold, color = Color(0xFF183D33))
            RepeatChoices(
                value = settings.wholeAyahRepeatCount,
                enabled = controlsEnabled,
                onSelected = { count -> onUpdate { current -> current.copy(wholeAyahRepeatCount = count) } },
            )
            Text("الفاصل بين المقاطع: ${settings.displayPause()}", fontWeight = FontWeight.SemiBold, color = Color(0xFF183D33))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                CorrectionSettings.PAUSE_OPTIONS_MS.forEach { pause ->
                    FilterChip(
                        selected = settings.pauseBetweenPartsMs == pause,
                        enabled = controlsEnabled,
                        onClick = { onUpdate { it.copy(pauseBetweenPartsMs = pause) } },
                        label = { Text(if (pause == 0) "فوري" else "${pause}ms") },
                    )
                }
            }
            Text("هامش مقطع الكلمة قبل/بعد الصوت", fontWeight = FontWeight.SemiBold, color = Color(0xFF183D33))
            PaddingChoiceRow(
                title = "قبل",
                value = settings.clipPaddingBeforeMs,
                enabled = controlsEnabled,
                onSelected = { paddingMs -> onUpdate { current -> current.copy(clipPaddingBeforeMs = paddingMs) } },
            )
            PaddingChoiceRow(
                title = "بعد",
                value = settings.clipPaddingAfterMs,
                enabled = controlsEnabled,
                onSelected = { paddingMs -> onUpdate { current -> current.copy(clipPaddingAfterMs = paddingMs) } },
            )
            Text("موضع الاستئناف بعد التصحيح", fontWeight = FontWeight.SemiBold, color = Color(0xFF183D33))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(ResumePosition.AYAH_START, ResumePosition.FIRST_ERROR).forEach { position ->
                    FilterChip(
                        selected = settings.resumePosition == position,
                        enabled = controlsEnabled,
                        onClick = { onUpdate { it.copy(resumePosition = position) } },
                        label = { Text(position.label()) },
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = if (enabled) Color(0xFF183D33) else Color(0xFF9AA7A0))
            Text(description, style = MaterialTheme.typography.bodySmall, color = if (enabled) Color(0xFF66736C) else Color(0xFFADB7B1))
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun RepeatChoices(
    value: Int,
    enabled: Boolean,
    onSelected: (Int) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (1..CorrectionSettings.MAX_REPEAT_COUNT).forEach { count ->
            FilterChip(
                selected = value == count,
                enabled = enabled,
                onClick = { onSelected(count) },
                label = { Text("$count مرة") },
            )
        }
    }
}

@Composable
private fun PaddingChoiceRow(
    title: String,
    value: Int,
    enabled: Boolean,
    onSelected: (Int) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(32.dp))
        listOf(0, 80, 150, 300).forEach { paddingMs ->
            FilterChip(
                selected = value == paddingMs,
                enabled = enabled,
                onClick = { onSelected(paddingMs) },
                label = { Text(if (paddingMs == 0) "0" else "${paddingMs}ms") },
            )
        }
    }
}

private fun ResumePosition.label(): String = when (this) {
    ResumePosition.AYAH_START -> "أول الآية"
    ResumePosition.FIRST_ERROR -> "أول خطأ"
    ResumePosition.WORD_AFTER_ERROR -> "من أول خطأ"
}

@Composable
private fun EngineCard(
    selectedEngine: RecitationEngine,
    onEngineChange: (RecitationEngine) -> Unit,
    onPrefetchTajweed: () -> Unit,
    onRemoveTajweed: () -> Unit,
    onDiagnoseTajweed: ((String) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val modelState by TajweedFormerManager.state.collectAsState()
    var diagnoseText by remember { mutableStateOf<String?>(null) }
    val qlClient = remember(context, selectedEngine, modelState) {
        if (selectedEngine == RecitationEngine.QURAN_LAB) TajweedFormerManager.clientOrNull(context) else null
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("محرك التسميع", fontWeight = FontWeight.Bold, color = Color(0xFF123F35))
                Text(
                    "الافتراضي هو نموذج Quran Lab (TajweedFormer V4) الذي يعمل محليًا على الجهاز بدون إنترنت بعد تنزيله مرة واحدة (نحو 55.5 ميجابايت). يمكنك التبديل إلى Android SpeechRecognizer كخيار احتياطي عبر الإنترنت.",
                    color = Color(0xFF36584B),
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FilterChip(
                        selected = selectedEngine == RecitationEngine.QURAN_LAB,
                        onClick = { onEngineChange(RecitationEngine.QURAN_LAB) },
                        label = { Text("Quran Lab (أوفلاين)") },
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = selectedEngine == RecitationEngine.ONLINE,
                        onClick = { onEngineChange(RecitationEngine.ONLINE) },
                        label = { Text("SpeechRecognizer (نت)") },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (selectedEngine == RecitationEngine.QURAN_LAB) {
                    val statusText = when (val st = modelState) {
                        TajweedFormerManager.ModelState.Idle -> "لم يُحمَّل النموذج في هذه الجلسة بعد. اضغط «تنزيل النموذج» أو ابدأ التسميع مباشرة."
                        TajweedFormerManager.ModelState.NoKey -> "هذا البناء لا يحتوي مفتاح QURANLAB_KEY (من sdk.quranlab.ai). بدّل إلى SpeechRecognizer حتى يُضاف المفتاح إلى البناء."
                        is TajweedFormerManager.ModelState.Downloading -> if (st.totalBytes > 0L) {
                            "جارٍ تنزيل النموذج: ${st.doneBytes shr 20} من ${st.totalBytes shr 20} ميجابايت…"
                        } else {
                            "جارٍ بدء تنزيل نموذج TajweedFormer V4…"
                        }
                        TajweedFormerManager.ModelState.Opening -> "جارٍ التحقق من النموذج وفتحه محليًا…"
                        is TajweedFormerManager.ModelState.Ready -> "جاهز للعمل بدون إنترنت • الإصدار ${st.version} (${st.backendName})"
                        is TajweedFormerManager.ModelState.NeedsConnection -> TajweedFormerManager.describeErrorArabic("needs_connection", st.needs, null, null)
                        is TajweedFormerManager.ModelState.Error -> st.message
                    }
                    Surface(
                        color = if (modelState is TajweedFormerManager.ModelState.Ready) Color(0xFFE7F3EE) else Color(0xFFF6F2E8),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(statusText, color = Color(0xFF183D33), style = MaterialTheme.typography.bodySmall)
                            if (modelState is TajweedFormerManager.ModelState.Downloading) {
                                val d = modelState as TajweedFormerManager.ModelState.Downloading
                                if (d.totalBytes > 0L) {
                                    LinearProgressIndicator(
                                        progress = { (d.doneBytes.toFloat() / d.totalBytes.toFloat()).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth(),
                                        color = LocalAppearance.current.primary,
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = LocalAppearance.current.primary)
                                }
                            } else if (modelState is TajweedFormerManager.ModelState.Opening) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = LocalAppearance.current.primary)
                            }
                        }
                    }
                    val busy = modelState is TajweedFormerManager.ModelState.Downloading || modelState is TajweedFormerManager.ModelState.Opening
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onPrefetchTajweed,
                            enabled = TajweedFormerManager.hasKey && !busy,
                            modifier = Modifier.weight(1f),
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = LocalAppearance.current.primary),
                        ) { Text("تنزيل / تحديث") }
                        OutlinedButton(
                            onClick = onRemoveTajweed,
                            enabled = TajweedFormerManager.hasKey && !busy,
                            modifier = Modifier.weight(1f),
                        ) { Text("حذف النموذج") }
                    }
                    OutlinedButton(
                        onClick = { onDiagnoseTajweed { diagnoseText = it } },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("تشخيص حالة النموذج (Diagnose)") }
                    Text(
                        "ترخيص النموذج: Quran-Lab No-Profit License 1.3 (وقف مجاني غير ربحي). التنبيهات الآلية مساعدة وقد تخطئ، ولا تُعدّ حكمًا شرعيًا أو تجويديًا معتمدًا.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF66736C),
                    )
                } else {
                    Text(
                        "يستخدم Android SpeechRecognizer الخاص بالنظام؛ يحتاج اتصالًا بالإنترنت أثناء التسميع ولا يُحفظ صوتك داخل التطبيق.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF66736C),
                    )
                }
            }
        }
        if (qlClient != null) {
            Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("مشاركة التلاوات (اختياري — Quran Lab)", fontWeight = FontWeight.Bold, color = Color(0xFF123F35))
                    ai.quranlab.tajweedformer.compose.SharingSettings(
                        client = qlClient,
                        style = ai.quranlab.tajweedformer.compose.SharingStyle(accent = LocalAppearance.current.primary),
                    )
                }
            }
        }
    }
    if (diagnoseText != null) {
        AlertDialog(
            onDismissRequest = { diagnoseText = null },
            title = { Text("تقرير تشخيص Quran Lab") },
            text = {
                Text(
                    diagnoseText.orEmpty(),
                    modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = { TextButton(onClick = { diagnoseText = null }) { Text("إغلاق") } },
        )
    }
}

@Composable
private fun OnlineAssetCard(
    state: com.example.quranoffline.data.QuranUiState,
    onModeChange: (AssetMode) -> Unit,
    onDownload: () -> Unit,
    onDeleteDownload: () -> Unit,
) {
    Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("طريقة استخدام الأصول", fontWeight = FontWeight.Bold)
            if (BuildConfig.OFFLINE_DISTRIBUTION) {
                Text("قواعد البيانات والتوقيتات وأصوات الحصري مضمّنة داخل هذا الإصدار. لا تحتاج قراءة الصوت إلى الشبكة، لكن التسميع عبر Android SpeechRecognizer يحتاج الإنترنت.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF66736C))
            } else {
                Text("هذا إصدار Online؛ النص والتوقيتات داخل التطبيق، والصوت يُبث من الإنترنت عند الحاجة ولا يحتوي محرك تسميع Offline.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF66736C))
            }
        }
    }
}








private fun rangeLabel(first: Int, last: Int): String = if (first == last) "$first" else "$first–$last"

private fun revelationLabel(type: com.example.quranoffline.data.RevelationType): String = when (type) {
    com.example.quranoffline.data.RevelationType.MECCAN -> "مكية"
    com.example.quranoffline.data.RevelationType.MEDINAN -> "مدنية"
}

private fun sajdaLabel(type: com.example.quranoffline.data.SajdaType): String = when (type) {
    com.example.quranoffline.data.SajdaType.RECOMMENDED -> "سجدة تلاوة مستحبة"
    com.example.quranoffline.data.SajdaType.OBLIGATORY -> "سجدة تلاوة واجبة"
}

private fun quarterLabel(quarter: Int): String {
    val hizb = ((quarter - 1) / 4) + 1
    val quarterInHizb = ((quarter - 1) % 4) + 1
    return "الحزب $hizb، الربع $quarterInHizb"
}

private fun quarterRangeLabel(first: Int, last: Int): String =
    if (first == last) quarterLabel(first) else "${quarterLabel(first)} – ${quarterLabel(last)}"

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun AyahBlock(
    ayah: QuranAyah,
    hidden: Boolean,
    evaluation: com.example.quranoffline.data.RecitationEvaluation?,
    openingBasmalaEvaluation: com.example.quranoffline.data.RecitationEvaluation?,
    openingBasmalaWordIndex: Int,
    wordOffset: Int,
    listening: Boolean,
    currentSpokenWord: String?,
    currentSpokenWordIndex: Int,
    onSetStart: (Int, Int, Int, Boolean) -> Unit,
    onMemorizeFromHere: (Int, Int) -> Unit,
    onStartAfterOpening: (Int, Int, Int) -> Unit = { _, _, _ -> },
    onPlayAyah: (Int, Int) -> Unit,
    onPlayBasmala: (Int) -> Unit,
    onReadFromHere: (Int, Int) -> Unit,
    onPlainTap: (() -> Unit)? = null,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val appCtx = androidx.compose.ui.platform.LocalContext.current
    val onlySpoken = remember(appCtx) { com.example.quranoffline.data.WordDisplayRules.onlySpoken(appCtx) }
    val openingBasmala = if (ayah.ayah == 1) com.example.quranoffline.data.QuranPresentation.openingBasmalaForSurah(ayah.surah) else null
    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = { onPlainTap?.invoke() }, onLongClick = { menuExpanded = true }),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("﴿${ayah.ayah}﴾", color = Color(0xFFB6844A), style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.weight(1f))
            Text("اضغط مطولاً للخيارات", style = MaterialTheme.typography.labelSmall, color = Color(0xFF52635B))
            IconButton(onClick = { menuExpanded = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "خيارات الآية", tint = Color(0xFF76552A))
            }
        }
        openingBasmala?.let { basmala ->
            Surface(color = Color(0xFFFFF7E8), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        IconButton(onClick = { onPlayBasmala(ayah.surah) }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "تشغيل البسملة الافتتاحية", tint = Color(0xFF76552A))
                        }
                        Text("جملة مستقلة لا تُحسب من كلمات الآية", modifier = Modifier.weight(1f).padding(vertical = 6.dp), textAlign = TextAlign.Right, color = Color(0xFF76552A), style = MaterialTheme.typography.bodyMedium)
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.Start),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        basmala.text.split(Regex("\\s+")).filter(String::isNotBlank).forEachIndexed { index, wordText ->
                            val wordEvaluation = openingBasmalaEvaluation?.words?.getOrNull(index)
                            val status = wordEvaluation?.status
                            val revealed = wordEvaluation?.observed != null
                            val isCurrent = listening && openingBasmalaWordIndex == index && currentSpokenWord != null
                            val background = Color(com.example.quranoffline.data.WordDisplayRules.background(status, isCurrent))
                            val mode = com.example.quranoffline.data.WordDisplayRules.shown(hidden, onlySpoken, status, revealed, isCurrent)
                            if (mode == com.example.quranoffline.data.WordDisplayRules.Shown.HIDDEN) return@forEachIndexed
                            val shownText = when (mode) {
                                com.example.quranoffline.data.WordDisplayRules.Shown.CORRECT_WORD -> wordText
                                com.example.quranoffline.data.WordDisplayRules.Shown.CURRENT_SPOKEN -> currentSpokenWord.orEmpty()
                                else -> "•"
                            }
                            Surface(color = background, shape = RoundedCornerShape(8.dp)) {
                                Text(
                                    text = QuranTextPresentation.annotatedCached(shownText),
                                    color = if (hidden && !revealed && !isCurrent) Color(0xFF76552A) else Color(0xFF76552A),
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        val wordFlow: @Composable () -> Unit = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.Start),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ayah.words.forEachIndexed { index, word ->
                    val globalIndex = wordOffset + index
                    val wordEvaluation = evaluation?.words?.getOrNull(globalIndex)
                    val status = wordEvaluation?.status
                    val revealed = wordEvaluation?.observed != null
                    val isCurrent = listening && globalIndex == currentSpokenWordIndex && !currentSpokenWord.isNullOrBlank()
                    val background = Color(com.example.quranoffline.data.WordDisplayRules.background(status, isCurrent))
                    val mode = com.example.quranoffline.data.WordDisplayRules.shown(hidden, onlySpoken, status, revealed, isCurrent)
                    if (mode == com.example.quranoffline.data.WordDisplayRules.Shown.HIDDEN) return@forEachIndexed
                    val shownText = when (mode) {
                        com.example.quranoffline.data.WordDisplayRules.Shown.CORRECT_WORD -> word.text
                        com.example.quranoffline.data.WordDisplayRules.Shown.CURRENT_SPOKEN -> currentSpokenWord.orEmpty()
                        else -> "•"
                    }
                    Surface(color = background, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = QuranTextPresentation.annotatedCached(shownText),
                            color = if (status != null || isCurrent) Color(0xFF183D33) else LocalAppearance.current.readerText,
                            style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
        wordFlow()
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            DropdownMenuItem(text = { Text("تعيين بداية الحفظ من هنا") }, onClick = {
                menuExpanded = false; onSetStart(ayah.surah, ayah.ayah, 0, false)
            })
            if (openingBasmala != null) {
                DropdownMenuItem(text = { Text("تعيين البداية مع البسملة الافتتاحية") }, onClick = {
                    menuExpanded = false; onSetStart(ayah.surah, ayah.ayah, 0, true)
                })
            }
            DropdownMenuItem(text = { Text("ابدأ التسميع من هنا") }, onClick = {
                menuExpanded = false; onMemorizeFromHere(ayah.surah, ayah.ayah)
            })
            DropdownMenuItem(text = { Text("تشغيل الآية") }, onClick = {
                menuExpanded = false; onPlayAyah(ayah.surah, ayah.ayah)
            })
            DropdownMenuItem(text = { Text("بدء القراءة من هنا") }, onClick = {
                menuExpanded = false; onReadFromHere(ayah.surah, ayah.ayah)
            })
        }
    }
}

@Composable
private fun RecitationCard(
    state: com.example.quranoffline.data.QuranUiState,
    onStart: () -> Unit,
    onInputModeChange: (RecitationInputMode) -> Unit,
    onTypedInputChange: (String) -> Unit,
    onSubmitTyped: () -> Unit,
    onResume: () -> Unit,
    onCorrection: () -> Unit,
    onStopCorrection: () -> Unit,
    onPreviousAyah: () -> Unit,
) {
    Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = LocalAppearance.current.deep)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("حفظ وتسميع القرآن", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "ابدأ من موضعك الحالي، وستظهر الكلمات السابقة بألوانها أثناء المتابعة.",
                color = Color(0xFFD6EEE5),
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(
                onClick = { tasmeeRangeRequest.value = true },
                enabled = !state.listening && !state.correctionPlaying,
                modifier = Modifier.fillMaxWidth(),
                colors = OnDeep.outlinedColors(),
                border = OnDeep.outlinedBorder(!state.listening && !state.correctionPlaying),
            ) { Text("اختيار نطاق التسميع (من ... إلى)") }
            Text("طريقة التسميع", color = Color(0xFFFFE0A3), fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilterChip(
                    selected = state.inputMode == RecitationInputMode.VOICE,
                    onClick = { onInputModeChange(RecitationInputMode.VOICE) },
                    label = { Text("بالصوت") },
                    colors = OnDeep.chipColors(), border = OnDeep.chipBorder(state.inputMode == RecitationInputMode.VOICE),
                    modifier = Modifier.weight(1f),
                )
                FilterChip(
                    selected = state.inputMode == RecitationInputMode.TYPING,
                    onClick = { onInputModeChange(RecitationInputMode.TYPING) },
                    label = { Text("بالكتابة") },
                    colors = OnDeep.chipColors(), border = OnDeep.chipBorder(state.inputMode == RecitationInputMode.TYPING),
                    modifier = Modifier.weight(1f),
                )
            }
            if (state.inputMode == RecitationInputMode.TYPING) {
                OutlinedTextField(
                    value = state.typedInput,
                    onValueChange = onTypedInputChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.correctionPlaying,
                    label = { Text("اكتب الكلمة أو الآية") },
                    placeholder = { Text("اكتب من موضع الآية الحالية…") },
                    singleLine = false,
                    minLines = 2,
                    maxLines = 5,
                    colors = OnDeep.fieldColors(),
                )
                Button(
                    onClick = onSubmitTyped,
                    enabled = state.typedInput.isNotBlank() && !state.correctionPlaying,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OnDeep.buttonColors(),
                ) { Text("إرسال النص للتحقق") }
                Text(
                    "يُستخدم نفس ترتيب الكلمات والحواجز والتصحيح؛ لا يمكن للنص المكتوب تخطي كلمة أو فتح آية لاحقة.",
                    color = Color(0xFFD6EEE5),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (state.openingBasmalaActive) {
                Text(
                    "جلسة البسملة الافتتاحية مستقلة: تُسمع وتُصحح وحدها، ولا تُحسب آية ولا كلمة. بعد انتهائها تبدأ الآية الأولى مباشرة.",
                    color = Color(0xFFFFE0A3),
                    fontWeight = FontWeight.SemiBold,
                )
            }
            state.checkpoint?.let { checkpoint ->
                Text("آخر موضع محفوظ: السورة ${checkpoint.surah}، الآية ${checkpoint.ayah}، الكلمة ${checkpoint.wordIndex + 1}", color = Color(0xFFFFE0A3), style = MaterialTheme.typography.bodySmall)
                if (!state.listening) {
                    OutlinedButton(
                        onClick = onResume,
                        modifier = Modifier.fillMaxWidth(),
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.78f)),
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text("استئناف من الموضع المحفوظ", color = Color.White)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("هدف اليوم", color = Color(0xFFD6EEE5), style = MaterialTheme.typography.labelMedium)
                    Text("${state.goal.completedAyahs} من ${state.goal.targetAyahs} آيات", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
                Text("${(state.goal.progress * 100).toInt()}%", color = Color.White, fontWeight = FontWeight.Bold)
            }
            LinearProgressIndicator(
                progress = { state.goal.progress },
                modifier = Modifier.fillMaxWidth(),
                color = Color(0xFFF2C879),
                trackColor = Color(0xFF397A69),
            )
            Text(
                when {
                    state.inputMode == RecitationInputMode.TYPING && state.listening -> "وضع الكتابة نشط؛ أرسل النص للتحقق بالتسلسل."
                    state.inputMode == RecitationInputMode.TYPING -> "اكتب النص ثم اضغط إرسال؛ لا يحتاج وضع الكتابة إلى ميكروفون."
                    state.listening -> "جارٍ التعرّف عبر الإنترنت؛ لا يُحفظ صوتك في التطبيق…"
                    else -> "ابدأ التلاوة؛ سيستخدم Android SpeechRecognizer عبر الإنترنت."
                },
                color = Color(0xFFD7EFE6),
            )
            Button(
                onClick = onStart,
                enabled = !state.correctionPlaying,
                modifier = Modifier.fillMaxWidth(),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFD6B277),
                    disabledContainerColor = Color(0xFF355A4D),
                    disabledContentColor = Color(0xFFC6DED5),
                ),
            ) {
                Icon(if (state.listening) Icons.Default.Pause else Icons.Default.Mic, null, tint = Color(0xFF183D33))
                Spacer(Modifier.width(8.dp))
                Text(
                    when {
                        state.correctionPlaying -> "يعمل التصحيح الصوتي…"
                        state.listening -> "إيقاف الجلسة"
                        else -> "ابدأ التسميع"
                    },
                    color = if (state.correctionPlaying) Color(0xFFC6DED5) else Color(0xFF183D33),
                )
            }
            state.correctionMessage?.let { message ->
                Text(message, color = Color(0xFFFFE0A3), fontWeight = FontWeight.SemiBold)
            }
            when (state.correctionPhase) {
                CorrectionPhase.PLAYING_FIRST_ERROR -> Text("يُصحّح أول كلمة خاطئة…", color = Color(0xFFFFE0A3))
                CorrectionPhase.PLAYING_WHOLE_AYAH -> Text("تُقرأ الآية كاملة للتصحيح…", color = Color(0xFFFFE0A3))
                CorrectionPhase.WAITING_RESUME -> Text("ابدأ من أول الآية أو من أي كلمة داخلها.", color = Color(0xFFFFE0A3))
                CorrectionPhase.LISTENING -> Unit
            }
            if (state.listening && state.currentAyahIndex >= 0) {
                val currentAyah = state.allAyahs.getOrNull(state.currentAyahIndex)
                val ayahNumber = currentAyah?.ayah
                if (ayahNumber != null) {
                    Text("الآية المتوقعة: $ayahNumber • الكلمة التالية: ${state.currentWordInAyah + 1}", color = Color(0xFFD7EFE6))
                    if (state.currentAyahLocked) {
                        Text("الآية الحالية مقفلة: صحّح كل الكلمات الحمراء قبل الانتقال إلى الآية التالية.", color = Color(0xFFFFE0A3), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (state.listening && !state.correctionPlaying && state.currentAyahIndex > 0) {
                val previousAyah = state.allAyahs.getOrNull(state.currentAyahIndex - 1)
                val previousAyahNumber = previousAyah?.ayah
                if (previousAyahNumber != null) {
                    OutlinedButton(
                        onClick = onPreviousAyah,
                        modifier = Modifier.fillMaxWidth(),
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.78f)),
                    ) {
                        Icon(Icons.Default.Refresh, null, tint = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text("ابدأ من الآية السابقة ($previousAyahNumber)", color = Color.White)
                    }
                }
            }
            if (state.currentWordIndex >= 0) {
                OutlinedButton(
                    onClick = if (state.correctionPlaying) onStopCorrection else onCorrection,
                    modifier = Modifier.fillMaxWidth(),
                    colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.78f)),
                ) {
                    Icon(if (state.correctionPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text(if (state.correctionPlaying) "إيقاف التصحيح الصوتي" else "صحّح لي بصوت القارئ", color = Color.White)
                }
            }
            if (state.loadingAssets) {
                Text("جاري تحميل النص والتوقيتات…", color = Color(0xFFFFE0A3))
            }
        }
    }
}

@Composable
private fun HistoryScreen(
    state: com.example.quranoffline.data.QuranUiState,
    onClear: () -> Unit,
    onClearErrors: () -> Unit,
    onExport: () -> Unit,
    onRestore: () -> Unit = {},
    onExportReport: (String, String) -> Unit = { _, _ -> },
    onOpenSession: (String) -> Unit,
    onOpenMark: (String) -> Unit = {},
    onErrorLogToggle: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val ctxH = LocalContext.current
    var rowsN by remember { mutableStateOf(com.example.quranoffline.data.HistoryRowsPref.get(ctxH)) }
    var sessionsAll by remember { mutableStateOf(false) }
    androidx.compose.foundation.lazy.LazyColumn(modifier.fillMaxSize().background(Color(0xFFF7F8F4)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
        Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("سجل الجلسات", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("مخزن على هذا الجهاز فقط", color = Color(0xFF66736C))
            }
            OutlinedButton(onClick = onExport) { Text("نسخة احتياطية") }
            Spacer(Modifier.width(6.dp))
            OutlinedButton(onClick = onRestore) { Text("استعادة") }
            Spacer(Modifier.width(6.dp))
            var reportMenu by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { reportMenu = true }) { Text("تقرير") }
                DropdownMenu(expanded = reportMenu, onDismissRequest = { reportMenu = false }) {
                    // v25.56 (user 38706407): separate exports: tasmee/memorization, all reading records, corrected words.
                    listOf("all" to "السجل الكامل (كل شيء)", "hifz" to "الحفظ والتسميع", "read" to "القراءة", "errors" to "الكلمات المصححة").forEach { (scope, title) ->
                        listOf("xlsx" to "Excel", "docx" to "Word", "pdf" to "PDF").forEach { (f, t) ->
                            DropdownMenuItem(text = { Text("$title - $t") }, onClick = { reportMenu = false; onExportReport(scope, f) })
                        }
                    }
                }
            }
            Spacer(Modifier.width(6.dp))
            if (state.sessions.isNotEmpty()) {
                IconButton(onClick = onClear) { Icon(Icons.Default.Refresh, contentDescription = "حذف السجل") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("عدد السجلات المحفوظة لكل نوع: $rowsN (الأقدم يُحذف عند الحفظ التالي)", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { rowsN = (rowsN - 1).coerceAtLeast(1); com.example.quranoffline.data.HistoryRowsPref.set(ctxH, rowsN) }) { Text("-") }
            Spacer(Modifier.width(4.dp))
            OutlinedButton(onClick = { rowsN = (rowsN + 1).coerceAtMost(100); com.example.quranoffline.data.HistoryRowsPref.set(ctxH, rowsN) }) { Text("+") }
        }
        Spacer(Modifier.height(8.dp))
        SaveMarksCard("علامات الحفظ والتسميع", com.example.quranoffline.data.SaveMarkLogic.forKind(state.saveMarks, com.example.quranoffline.data.SaveMarkKind.HIFZ), onOpenMark, rowsN)
        Spacer(Modifier.height(8.dp))
        SaveMarksCard("علامات القراءة والاستماع", com.example.quranoffline.data.SaveMarkLogic.forKind(state.saveMarks, com.example.quranoffline.data.SaveMarkKind.READ), onOpenMark, rowsN)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("تسجيل أخطاء التسميع", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Switch(checked = state.errorLogEnabled, onCheckedChange = onErrorLogToggle)
        }
        Spacer(Modifier.height(8.dp))
        if (state.correctedErrors.isNotEmpty()) {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF4E8))) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text("الأخطاء التي صُححت", fontWeight = FontWeight.Bold, color = Color(0xFF6E4B25))
                            Text("${state.correctedErrors.size} كلمة مصححة محفوظة محلياً", color = Color(0xFF8A6A45), style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(onClick = onClearErrors) { Text("مسح") }
                    }
                    var errN by remember { mutableStateOf(com.example.quranoffline.data.HistoryRowsPref.getErrors(ctxH)) }
                    var errAll by remember { mutableStateOf(false) }
                    var openSurah by remember { mutableStateOf<Int?>(null) }
                    // v25.60: the newest surah starts open so a freshly recorded word is visible at once.
                    val newestSurah = state.correctedErrors.maxByOrNull { it.correctedAt }?.surah
                    val shownSurah = if (openSurah == -1) null else (openSurah ?: newestSurah)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("عدد السور المحفوظة: $errN (الأقدم يُحذف عند التسجيل التالي)", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Color(0xFF6E4B25))
                        OutlinedButton(onClick = { errN = (errN - 1).coerceAtLeast(1); com.example.quranoffline.data.HistoryRowsPref.setErrors(ctxH, errN) }) { Text("-") }
                        Spacer(Modifier.width(4.dp))
                        OutlinedButton(onClick = { errN = (errN + 1).coerceAtMost(114); com.example.quranoffline.data.HistoryRowsPref.setErrors(ctxH, errN) }) { Text("+") }
                    }
                    val groups = com.example.quranoffline.data.CorrectedErrorGroups.bySurah(state.correctedErrors)
                    (if (errAll) groups else groups.take(errN)).forEach { (surah, list) ->
                        val nm = state.metadata?.sura(surah)?.arabicName ?: "سورة $surah"
                        OutlinedButton(onClick = { openSurah = if (shownSurah == surah) -1 else surah }, modifier = Modifier.fillMaxWidth()) {
                            Text("$nm • ${list.size} كلمة مصححة", color = Color(0xFF6E4B25))
                        }
                        if (shownSurah == surah) {
                            list.forEach { error ->
                                Text(
                                    "الآية ${error.ayah} • الكلمة ${error.localWordIndex + 1} • المتوقع: ${error.expected} • سُمع: ${error.observed ?: "—"} • صُحح بـ: ${error.correctedWith ?: "—"}",
                                    color = Color(0xFF6E4B25), style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Right, modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    if (groups.size > errN) TextButton(onClick = { errAll = !errAll }) { Text(if (errAll) "إخفاء" else "عرض كل السور (${groups.size})") }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        }
        }
        if (state.sessions.isEmpty()) {
            item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("لا توجد جلسات محفوظة بعد.")
            } }
        } else {
            run {
                items(if (sessionsAll) state.sessions else state.sessions.take(rowsN), key = { it.id }) { session ->
                    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(session.label, fontWeight = FontWeight.SemiBold)
                            Text("السورة ${session.surah} • الآية ${session.startAyah}–${session.endAyah} • الصفحة ${session.page.takeIf { it > 0 } ?: "—"}")
                            Text("مطابق ${session.matchedWords}/${session.totalWords} • غير مؤكد ${session.uncertainWords}")
                            Text("آخر فتح: ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(session.lastOpenedAt))}", style = MaterialTheme.typography.labelSmall, color = Color(0xFF66736C))
                            Button(onClick = { onOpenSession(session.id) }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("فتح واستئناف هذا المرجع")
                            }
                        }
                    }
                }
                if (state.sessions.size > rowsN) item { TextButton(onClick = { sessionsAll = !sessionsAll }) { Text(if (sessionsAll) "إخفاء" else "عرض الكل (${state.sessions.size})") } }
            }
        }
    }
}


@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun ReaderScreen(
    state: com.example.quranoffline.data.QuranUiState,
    onStart: () -> Unit,
    onInputModeChange: (RecitationInputMode) -> Unit,
    onTypedInputChange: (String) -> Unit,
    onSubmitTyped: () -> Unit,
    onSave: () -> Unit,
    onSetStart: (Int, Int, Int, Boolean) -> Unit,
    onMemorizeFromHere: (Int, Int) -> Unit,
    onStartAfterOpening: (Int, Int, Int) -> Unit = { _, _, _ -> },
    onCorrection: () -> Unit,
    onStopCorrection: () -> Unit,
    onPreviousAyah: () -> Unit,
    onResume: () -> Unit,
    onPlayAyah: (Int, Int) -> Unit,
    onPlayBasmala: (Int) -> Unit,
    onReadFromHere: (Int, Int) -> Unit,
    onReadSurahFromHere: (Int, Int) -> Unit,
    onPlaySelected: () -> Unit,
    onPlayScopeFromHere: (com.example.quranoffline.data.ReaderScope, Int, Int) -> Unit,
    onBookmark: (Int, Int) -> Unit,
    onClearSelection: () -> Unit,
    onTapAyah: (Int, Int) -> Unit,
    onLongPressAyah: (Int, Int) -> Unit,
    onStop: () -> Unit,
    onScope: (com.example.quranoffline.data.ReaderScope) -> Unit,
    onPageChanged: (Int) -> Unit,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        val metadata = state.metadata
        val contentState = rememberLazyListState()
        val readerTextScale = state.correctionSettings.mushafTextScale
        var showReaderActions by rememberSaveable { mutableStateOf(false) }
        var actionSurah by rememberSaveable { mutableIntStateOf(0) }
        var actionAyah by rememberSaveable { mutableIntStateOf(0) }
        val sheetAyah = state.allAyahs.firstOrNull { it.surah == actionSurah && it.ayah == actionAyah }
            ?: state.ayahs.firstOrNull()

        LazyColumn(
        state = contentState,
        modifier = modifier.fillMaxSize().background(Color(0xFFF7F8F4)).padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { MuqattaatOpeningCard(state, onMemorizeFromHere, onStartAfterOpening) }
        item {
            RecitationCard(state, onStart, onInputModeChange, onTypedInputChange, onSubmitTyped, onResume, onCorrection, onStopCorrection, onPreviousAyah)
        }
        item {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onSave, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("حفظ الجلسة")
                    }
                }
            }
        }
        if (state.hidden && state.listening && !state.currentSpokenWord.isNullOrBlank()) {
            item {
                Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFE7F3EE))) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("الكلمة الحالية", fontWeight = FontWeight.SemiBold, color = Color(0xFF183D33))
                        Text(state.currentSpokenWord.orEmpty(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Color(0xFF0B5D4B), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Right)
                    }
                }
            }
        }
        if (state.rawTranscript.isNotBlank() || state.transcript.isNotBlank()) {
            item {
                Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFE7F3EE))) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (state.rawTranscript.isNotBlank()) {
                            Text("أول نص أعاده SpeechRecognizer بدون تعديل", fontWeight = FontWeight.SemiBold, color = Color(0xFF183D33))
                            Text(state.rawTranscript, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Right, color = Color(0xFF183D33))
                            Text("هذا هو المرشح النصي الأول كما وصل للتطبيق؛ لا يحوّله التطبيق إلى الرسم القرآني. وقد يطبع المزود بعض المدود والألفات بالرسم الإملائي المعتاد، لأنه تفريغ نصي وليس تمثيلاً صوتياً حرفياً.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF66736C))
                        }
                        if (state.transcript.isNotBlank()) {
                            Text("العرض القرآني بعد الحكم", fontWeight = FontWeight.SemiBold, color = Color(0xFF183D33))
                            Text(QuranTextPresentation.annotated(state.transcript), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Right)
                        }
                    }
                }
            }
        }
        item {
            Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = LocalAppearance.current.deep)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("قارئ المصحف", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("سورة ${state.metadata?.sura(state.selectedSurah)?.arabicName ?: state.selectedSurah} • الصفحة ${state.currentPage} من ${state.totalPages}", color = Color(0xFFD6EEE5))
                    Text("السحب إلى الشمال يعرض الصفحة السابقة، والسحب إلى اليمين يعرض الصفحة التالية. ترتيب المصحف من الفاتحة إلى الناس من اليمين إلى اليسار.", color = Color(0xFFD6EEE5), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Right)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onPreviousPage, enabled = state.currentPage > 1, modifier = Modifier.weight(1f), colors = OnDeep.outlinedColors(), border = OnDeep.outlinedBorder(state.currentPage > 1)) { Text("السابق") }
                        Button(onClick = onNextPage, enabled = state.currentPage < state.totalPages, modifier = Modifier.weight(1f), colors = OnDeep.buttonColors()) { Text("التالي") }
                    }
                    Text("النطاق الصوتي: ${readerScopeLabel(state.readerScope)}${state.readerCurrentKey?.let { " • الموضع $it" } ?: ""}", color = Color(0xFFFFE0A3), fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        com.example.quranoffline.data.ReaderScope.values().forEach { scope ->
                            FilterChip(selected = state.readerScope == scope, onClick = { onScope(scope) }, label = { Text(readerScopeLabel(scope)) }, colors = OnDeep.chipColors(), border = OnDeep.chipBorder(state.readerScope == scope))
                        }
                    }
                    ReciterPicker(dark = true)
                    if (state.readerPlaying) {
                        OutlinedButton(onClick = onStop, modifier = Modifier.fillMaxWidth(), colors = OnDeep.outlinedColors(), border = OnDeep.outlinedBorder()) {
                            Icon(Icons.Default.Stop, contentDescription = null, tint = Color.White)
                            Spacer(Modifier.width(8.dp))
                            Text("إيقاف القراءة", color = Color.White)
                        }
                    } else {
                        Button(onClick = { onScope(state.readerScope) }, modifier = Modifier.fillMaxWidth(), colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color(0xFFD6B277), contentColor = Color(0xFF183D33))) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("تشغيل من نقطة الحفظ")
                        }
                    }
                }
            }
        }
        if (state.selectedAyahIndices.isNotEmpty()) {
            item {
                Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF2D8))) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("نطاق آيات متصل محدد", fontWeight = FontWeight.Bold, color = Color(0xFF76552A))
                        Text("تم تحديد ${state.selectedAyahIndices.size} آيات متتابعة في ترتيب المصحف. الضغط على آية لاحقة يوسّع النطاق، والضغط على آية سابقة يقتطع ما بعدها.", color = Color(0xFF76552A))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(onClick = onPlaySelected, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("قراءة المحدد")
                            }
                            OutlinedButton(onClick = onClearSelection, modifier = Modifier.weight(1f)) { Text("إلغاء التحديد") }
                        }
                    }
                }
            }
        }
        item {
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("صفحة المصحف الحالية", fontWeight = FontWeight.Bold, color = Color(0xFF123F35))
                    Text("يعرض النص الحرفي المستخرج من ملف Word المرفق وبخط KFGQPC HAFS Uthmanic Script نفسه، مع إبقاء الرموز والضبط وترتيب الأسطر كما هي.", color = Color(0xFF66736C))
                    Text("لخيارات الآية: اضغط مطولاً على أي آية أو استخدم زر النقاط الثلاث.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF66736C))
                }
            }
        }
        item {
          run {
            MushafPageSurface(
                pageAyahs = state.ayahs,
                state = state,
                onSetStart = onSetStart,
                onMemorizeFromHere = onMemorizeFromHere,
                onPlayAyah = onPlayAyah,
                onPlayBasmala = onPlayBasmala,
                onReadFromHere = onReadFromHere,
                onReadSurahFromHere = onReadSurahFromHere,
                onPageChanged = onPageChanged,
                onBookmark = onBookmark,
                onOpenReaderActions = {
                    state.ayahs.firstOrNull()?.let { first ->
                        actionSurah = first.surah
                        actionAyah = first.ayah
                        showReaderActions = true
                    }
                },
                onOpenAyahActions = { surah, ayah -> actionSurah = surah; actionAyah = ayah; showReaderActions = true },
                textScale = readerTextScale,
                onTapAyah = onTapAyah,
                onLongPressAyah = { surah, ayah -> actionSurah = surah; actionAyah = ayah; showReaderActions = true },
            )
          }
        }
        }
        if (showReaderActions && sheetAyah != null) {
            ReaderAyahActionsSheet(
                state = state, sheetAyah = sheetAyah, onDismiss = { showReaderActions = false },
                onPlayAyah = onPlayAyah, onPlayScopeFromHere = onPlayScopeFromHere, onBookmark = onBookmark, onStop = onStop,
                onSelect = onLongPressAyah, onSetStart = onSetStart, onMemorizeFromHere = onMemorizeFromHere,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun ReaderAyahActionsSheet(
    state: com.example.quranoffline.data.QuranUiState,
    sheetAyah: QuranAyah,
    onDismiss: () -> Unit,
    onPlayAyah: (Int, Int) -> Unit,
    onPlayScopeFromHere: (com.example.quranoffline.data.ReaderScope, Int, Int) -> Unit,
    onBookmark: (Int, Int) -> Unit,
    onStop: () -> Unit,
    onSelect: (Int, Int) -> Unit,
    onSetStart: (Int, Int, Int, Boolean) -> Unit,
    onMemorizeFromHere: (Int, Int) -> Unit,
) {
    val sheetMetadata = state.metadata?.ayah(sheetAyah.surah, sheetAyah.ayah)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("الاستماع إلى", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "سورة ${state.metadata?.sura(sheetAyah.surah)?.arabicName ?: sheetAyah.surah} • الآية ${sheetAyah.ayah} • الصفحة ${sheetMetadata?.page ?: state.currentPage}",
                color = Color(0xFF66736C),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Right,
            )
            val actions = listOf(
                "الآية الحالية" to com.example.quranoffline.data.ReaderScope.AYAH,
                "الصفحة الحالية" to com.example.quranoffline.data.ReaderScope.PAGES,
                "السورة كاملة من هنا" to com.example.quranoffline.data.ReaderScope.SURAH,
                "الجزء الحالي" to com.example.quranoffline.data.ReaderScope.JUZ,
                "الحزب والربع الحالي" to com.example.quranoffline.data.ReaderScope.HIZB,
                "القرآن كاملاً من هنا" to com.example.quranoffline.data.ReaderScope.QURAN,
            )
            actions.forEach { (label, scope) ->
                ListItem(
                    headlineContent = { Text(label) },
                    supportingContent = { Text("يبدأ من ${sheetAyah.surah}:${sheetAyah.ayah} وبالترتيب المصحفي") },
                    modifier = Modifier.fillMaxWidth().combinedClickable(
                        onClick = {
                            onDismiss()
                            if (scope == com.example.quranoffline.data.ReaderScope.AYAH) onPlayAyah(sheetAyah.surah, sheetAyah.ayah)
                            else onPlayScopeFromHere(scope, sheetAyah.surah, sheetAyah.ayah)
                        },
                        onLongClick = {},
                    ),
                )
            }
            ListItem(
                headlineContent = { Text("حفظ هذا الموضع كمرجع") },
                supportingContent = { Text("سيظهر المرجع في السجل ويمكن فتحه واستئنافه لاحقاً") },
                modifier = Modifier.fillMaxWidth().combinedClickable(
                    onClick = {
                        onDismiss()
                        onBookmark(sheetAyah.surah, sheetAyah.ayah)
                    },
                    onLongClick = {},
                ),
            )
            ListItem(
                headlineContent = { Text("تحديد هذه الآية (لتشغيل عدة آيات)") },
                modifier = Modifier.fillMaxWidth().combinedClickable(onClick = { onDismiss(); onSelect(sheetAyah.surah, sheetAyah.ayah) }, onLongClick = {}),
            )
            ListItem(
                headlineContent = { Text("تعيين بداية الحفظ من هنا") },
                modifier = Modifier.fillMaxWidth().combinedClickable(onClick = { onDismiss(); onSetStart(sheetAyah.surah, sheetAyah.ayah, 0, false) }, onLongClick = {}),
            )
            ListItem(
                headlineContent = { Text("ابدأ التسميع من هنا") },
                modifier = Modifier.fillMaxWidth().combinedClickable(onClick = { onDismiss(); onMemorizeFromHere(sheetAyah.surah, sheetAyah.ayah) }, onLongClick = {}),
            )
            if (state.readerPlaying) {
                OutlinedButton(onClick = { onDismiss(); onStop() }, modifier = Modifier.fillMaxWidth()) {
                    Text("إيقاف الاستماع")
                }
            }
            Spacer(Modifier.height(12.dp))
        }
                }

}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
internal fun MushafPageSurface(
    pageAyahs: List<QuranAyah>,
    state: com.example.quranoffline.data.QuranUiState,
    onSetStart: (Int, Int, Int, Boolean) -> Unit,
    onMemorizeFromHere: (Int, Int) -> Unit,
    onStartAfterOpening: (Int, Int, Int) -> Unit = { _, _, _ -> },
    onPlayAyah: (Int, Int) -> Unit,
    onPlayBasmala: (Int) -> Unit,
    onReadFromHere: (Int, Int) -> Unit,
    onReadSurahFromHere: (Int, Int) -> Unit,
    onPageChanged: (Int) -> Unit,
    onBookmark: (Int, Int) -> Unit,
    onOpenReaderActions: () -> Unit,
    onOpenAyahActions: (Int, Int) -> Unit,
    textScale: Float,
    onTapAyah: (Int, Int) -> Unit,
    onLongPressAyah: (Int, Int) -> Unit,
    onPlainTap: (() -> Unit)? = null,
    onClearSelection: () -> Unit = {},
    fullBleed: Boolean = false,
    minHeightDp: Int = 0,
) {
    var horizontalDrag by remember { mutableFloatStateOf(0f) }
    // Build the expensive lookup structures once per page surface. Reusing
    // them across lines avoids O(lineCount * allAyahCount) recomposition work.
    val allAyahsByKey = remember(state.allAyahs) { com.example.quranoffline.data.AyahLookup.of(state.allAyahs).byStringKey }
    val pageAyahsByKey = remember(pageAyahs) {
        pageAyahs.associateBy { it.selectionKey() }
    }
    val ayahIndexByKey = remember(state.allAyahs) { com.example.quranoffline.data.AyahLookup.of(state.allAyahs).indexByStringKey }
    val wordOffsets = remember(state.allAyahs) { com.example.quranoffline.data.AyahLookup.of(state.allAyahs).wordOffsetsList }
    val selectedIndices = remember(state.selectedAyahIndices) { state.selectedAyahIndices.toSet() }
    val isOpeningPage = state.currentPage <= 2
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (fullBleed) Modifier else Modifier.heightIn(min = 760.dp))
            .pointerInput(state.currentPage, state.totalPages) {
                detectHorizontalDragGestures(
                    onDragStart = { horizontalDrag = 0f },
                    onHorizontalDrag = { _, dragAmount -> horizontalDrag += dragAmount },
                    onDragEnd = {
                        val targetPage = com.example.quranoffline.data.pageAfterHorizontalSwipe(
                            currentPage = state.currentPage,
                            totalPages = state.totalPages,
                            dragAmount = horizontalDrag,
                        )
                        if (targetPage != state.currentPage) onPageChanged(targetPage)
                        horizontalDrag = 0f
                    },
                    onDragCancel = { horizontalDrag = 0f },
                )
            }
            .combinedClickable(onClick = { if (onPlainTap != null) onPlainTap() else onOpenReaderActions() }, onLongClick = {})
        ,
        shape = if (fullBleed) RoundedCornerShape(0.dp) else RoundedCornerShape(if (isOpeningPage) 24.dp else 22.dp),
        border = if (fullBleed) null else BorderStroke(1.dp, Color(0xFFD8C7A7)),
        colors = CardDefaults.cardColors(containerColor = LocalAppearance.current.paper),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                                .then(if (fullBleed) Modifier.padding(horizontal = (READER_EDGE_MARGIN_DP - 2).dp, vertical = READER_EDGE_MARGIN_DP.dp) else Modifier.padding(18.dp))
                // v25.39: page frame (double thin border: gold outside, green inside), inside the existing padding. Lines are measured inside it, so fit logic is unchanged. v25.42: also on pages 1-2 (their old border is removed so the frame is not doubled).
                .then(run { Modifier.border(1.5.dp, Color(0xFFC9A55C), RoundedCornerShape(6.dp)).padding(3.dp).border(1.dp, LocalAppearance.current.primary.copy(alpha = 0.85f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 4.dp) }),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!fullBleed) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("صفحة ${state.currentPage}", color = Color(0xFF76552A), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                OutlinedButton(onClick = onOpenReaderActions) { Text("الاستماع") }
            }
            if (pageAyahs.isEmpty()) {
                Text("لا توجد آيات محملة لهذه الصفحة حالياً.", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            } else {
                val wordReferenceLines = state.wordReferenceLayout?.linesForPage(state.currentPage).orEmpty()
                if (wordReferenceLines.isEmpty()) {
                    Text(
                        "تعذر قراءة مرجع Word المحلي لهذه الصفحة.",
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                        color = Color(0xFF8A6A45),
                    )
                } else {
                    // One shared horizontal scroller for the whole page (was one per line:
                    // 15 scrollable nodes competing with the vertical list and page swipe).
                    // Fit the widest line to the screen width (portrait and landscape) so page swipes are never
                    // swallowed by a sideways scroller. Only when the user enlarges text above 1.0 does the page scroll sideways.
                    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val availablePx = constraints.maxWidth
                    val landscapeForFit = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
                    val fitAndWidest = remember(state.currentPage, state.wordReferenceLayout, availablePx, landscapeForFit) {
                        val probe = wordReferenceLines.filter { it.type == "ayah" }.sortedByDescending { it.text.length }.take(3)
                        val widest = probe.maxOfOrNull { l ->
                            measurer.measure(
                                androidx.compose.ui.text.AnnotatedString(l.text),
                                style = androidx.compose.ui.text.TextStyle(fontFamily = WordReferenceFontFamily, fontSize = 22.sp),
                                softWrap = false, maxLines = 1,
                            ).size.width
                        } ?: 0
                        (if (widest <= 0 || availablePx <= 0 || availablePx == Constraints.Infinity) 1f else (availablePx.toFloat() / widest * 0.97f).coerceIn(0.4f, if (landscapeForFit) 4f else 2.2f)) to widest
                    }
                    val fit = fitAndWidest.first
                    // v25.43 (user 36481866/36484056): in landscape the page uses the FULL screen width (lines justified across it) and is never sideways-scrolled.
                    // A saved text scale above 1.0 made the landscape page wider than the screen (fit already fills the wide screen, then x scale): half the page, scroll flipped pages.
                    val isLandscapeNow = androidx.compose.ui.platform.LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }
                    // v25.47: justified pages divide the page fit by the line boost (the line fit multiplies it back), so a short centred line and its neighbours get the same size. Opening pages (no line fit) use the page fit directly.
                    val landscapeBoost = com.example.quranoffline.data.LineFitCache.pageBoost(availablePx.toFloat(), androidx.compose.ui.platform.LocalDensity.current.density)
                    val effectiveScale = if (isLandscapeNow) (fit / landscapeBoost) else fit * textScale
                    val sideways = textScale > 1.02f && !isLandscapeNow
                    // v25.35: enlarged page width is FIXED up front (widest line at the drawn scale), not IntrinsicSize.Max. Intrinsic width depended on each line's own fit, which depended on its width: lines re-fitted on every layout (shaking).
                    val sidewaysWidthPx = if (sideways && fitAndWidest.second > 0) (fitAndWidest.second * effectiveScale).toInt().coerceAtLeast(1) else 0
                    // When the sideways scroll is already at its edge, a further drag past it changes the page.
                    val pageNow by rememberUpdatedState(state.currentPage)
                    val pagesNow by rememberUpdatedState(state.totalPages)
                    val changePage by rememberUpdatedState(onPageChanged)
                    val edgeSwipe = remember {
                        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                            val tracker = com.example.quranoffline.data.EdgeSwipeTracker() // v25.56: a gesture that scrolled never changes the page
                            override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                                if (source == androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput) tracker.onScroll(consumed.x, available.x)
                                return androidx.compose.ui.geometry.Offset.Zero
                            }
                            override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                                val target = com.example.quranoffline.data.pageAfterHorizontalSwipe(pageNow, pagesNow, tracker.finish())
                                if (target != pageNow) changePage(target)
                                return androidx.compose.ui.unit.Velocity.Zero
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().then(if (sideways) Modifier.nestedScroll(edgeSwipe).horizontalScroll(rememberScrollState()) else Modifier)) {
                    Column(
                        (if (sidewaysWidthPx > 0) Modifier.width(with(androidx.compose.ui.platform.LocalDensity.current) { sidewaysWidthPx.toDp() }) else if (sideways) Modifier.width(IntrinsicSize.Max) else Modifier.fillMaxWidth()).then(if (fullBleed && minHeightDp > 0) Modifier.heightIn(min = (minHeightDp - 2 * READER_EDGE_MARGIN_DP).coerceAtLeast(0).dp) else Modifier),
                        verticalArrangement = if (fullBleed) Arrangement.SpaceEvenly else Arrangement.spacedBy(8.dp),
                    ) {
                    val circleLine = if (selectedIndices.isEmpty()) -1 else wordReferenceLines.firstOrNull { l -> com.example.quranoffline.data.ayahSegments(l).any { sg -> ayahIndexByKey[sg.first]?.let(selectedIndices::contains) == true } }?.number ?: -1
                    wordReferenceLines.forEach { line ->
                        WordReferenceLineView(
                            centered = false, // v25.51: pages 1-2 are justified like every page (only the 6 listed lines are centred, by LineFitCache.isCenteredLine)
                            preMeasure = !sideways,
                            fixedWidthPx = sidewaysWidthPx,
                            line = line,
                            state = state,
                            pageAyahs = pageAyahs,
                            textScale = effectiveScale,
                            ayahsByKey = allAyahsByKey,
                            pageAyahsByKey = pageAyahsByKey,
                            ayahIndexByKey = ayahIndexByKey,
                            wordOffsets = wordOffsets,
                            selectedIndices = selectedIndices,
                            onPlayBasmala = onPlayBasmala,
                            onSetStart = onSetStart,
                            onMemorizeFromHere = onMemorizeFromHere,
                            onPlayAyah = onPlayAyah,
                            onReadFromHere = onReadFromHere,
                            onReadSurahFromHere = onReadSurahFromHere,
                            onBookmark = onBookmark,
                            onOpenAyahActions = onOpenAyahActions,
                            onTapAyah = onTapAyah,
                            onLongPressAyah = onLongPressAyah,
                            onPlainTap = onPlainTap,
                            showCircle = line.number == circleLine,
                            circleDp = state.correctionSettings.selectionCircleDp,
                            onClearSelection = onClearSelection,
                        )
                    }
                    }
                    }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun PageAyahInline(
    ayah: QuranAyah,
    words: List<QuranWord>,
    fontSize: androidx.compose.ui.unit.TextUnit,
    showAyahMarker: Boolean,
    showSajdaMarker: Boolean,
    active: Boolean,
    selected: Boolean,
    hasSelection: Boolean,
    onSetStart: (Int, Int, Int, Boolean) -> Unit,
    onMemorizeFromHere: (Int, Int) -> Unit,
    onStartAfterOpening: (Int, Int, Int) -> Unit = { _, _, _ -> },
    onPlayAyah: (Int, Int) -> Unit,
    onReadFromHere: (Int, Int) -> Unit,
    onReadSurahFromHere: (Int, Int) -> Unit,
    onBookmark: (Int, Int) -> Unit,
    onOpenAyahActions: (Int, Int) -> Unit,
    onTapAyah: (Int, Int) -> Unit,
    onLongPressAyah: (Int, Int) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val backgroundColor = when {
        selected -> LocalAppearance.current.selectedHighlight
        active -> LocalAppearance.current.playingHighlight.copy(alpha = if (LocalAppearance.current.darkPaper) 0.6f else 0.35f)
        else -> Color.Transparent
    }
    val lineText = buildString {
        if (showAyahMarker) append("﴿${ayah.ayah}﴾ ")
        if (showSajdaMarker) append("۩ ")
        append(words.joinToString(" ") { it.text })
    }
    Box(
        Modifier
            .background(backgroundColor, RoundedCornerShape(12.dp))
            .combinedClickable(onClick = { if (hasSelection) onTapAyah(ayah.surah, ayah.ayah) else onOpenAyahActions(ayah.surah, ayah.ayah) }, onLongClick = { onLongPressAyah(ayah.surah, ayah.ayah) })
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        Text(
            QuranTextPresentation.annotated(lineText),
            color = LocalAppearance.current.readerText,
            fontSize = fontSize,
            lineHeight = (fontSize.value * 1.45f).sp,
            softWrap = true,
            textAlign = TextAlign.Right,
        )
        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            DropdownMenuItem(text = { Text("تعيين بداية الحفظ من هنا") }, onClick = { menuExpanded = false; onSetStart(ayah.surah, ayah.ayah, 0, false) })
            DropdownMenuItem(text = { Text("حفظ هذا الموضع كمرجع") }, onClick = { menuExpanded = false; onBookmark(ayah.surah, ayah.ayah) })
            if (ayah.ayah == 1 && com.example.quranoffline.data.QuranPresentation.openingBasmalaForSurah(ayah.surah) != null) DropdownMenuItem(text = { Text("تعيين البداية مع البسملة المستقلة") }, onClick = { menuExpanded = false; onSetStart(ayah.surah, ayah.ayah, 0, true) })
            DropdownMenuItem(text = { Text("التسميع والحفظ من هنا") }, onClick = { menuExpanded = false; onMemorizeFromHere(ayah.surah, ayah.ayah) })
            DropdownMenuItem(text = { Text("قراءة الآية بصوت الشيخ") }, onClick = { menuExpanded = false; onPlayAyah(ayah.surah, ayah.ayah) })
            DropdownMenuItem(text = { Text("قراءة السورة من هنا") }, onClick = { menuExpanded = false; onReadSurahFromHere(ayah.surah, ayah.ayah) })
            DropdownMenuItem(text = { Text("قراءة القرآن من هنا") }, onClick = { menuExpanded = false; onReadFromHere(ayah.surah, ayah.ayah) })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun PageAyahLine(
    ayah: QuranAyah,
    textScale: Float,
    active: Boolean,
    selected: Boolean,
    hasSelection: Boolean,
    onSetStart: (Int, Int, Int, Boolean) -> Unit,
    onMemorizeFromHere: (Int, Int) -> Unit,
    onStartAfterOpening: (Int, Int, Int) -> Unit = { _, _, _ -> },
    onPlayAyah: (Int, Int) -> Unit,
    onPlayBasmala: (Int) -> Unit,
    onReadFromHere: (Int, Int) -> Unit,
    onReadSurahFromHere: (Int, Int) -> Unit,
    onBookmark: (Int, Int) -> Unit,
    onOpenAyahActions: (Int, Int) -> Unit,
    onTapAyah: (Int, Int) -> Unit,
    onLongPressAyah: (Int, Int) -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val openingBasmala = if (ayah.ayah == 1) com.example.quranoffline.data.QuranPresentation.openingBasmalaForSurah(ayah.surah) else null
    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        openingBasmala?.let { basmala ->
            Surface(color = Color(0xFFFFF7E8), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp)) {
                    IconButton(onClick = { onPlayBasmala(ayah.surah) }) { Icon(Icons.Default.PlayArrow, contentDescription = "تشغيل البسملة الافتتاحية", tint = Color(0xFF76552A)) }
                    Text("${basmala.text}  ·  جملة مستقلة لا تدخل في الآية", modifier = Modifier.weight(1f).padding(vertical = 8.dp), textAlign = TextAlign.Right, color = Color(0xFF76552A), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Column(
            Modifier.fillMaxWidth()
                .background(
                    when {
                        selected -> LocalAppearance.current.selectedHighlight
                        active -> LocalAppearance.current.playingHighlight.copy(alpha = if (LocalAppearance.current.darkPaper) 0.6f else 0.35f)
                        else -> Color.Transparent
                    },
                    RoundedCornerShape(12.dp),
                )
                .combinedClickable(onClick = { if (hasSelection) onTapAyah(ayah.surah, ayah.ayah) else onOpenAyahActions(ayah.surah, ayah.ayah) }, onLongClick = { onLongPressAyah(ayah.surah, ayah.ayah) })
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text("﴿${ayah.ayah}﴾", color = Color(0xFFB6844A), style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { menuExpanded = true }) { Icon(Icons.Default.MoreVert, contentDescription = "خيارات الآية", tint = Color(0xFF76552A)) }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.Start),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ayah.words.forEach { word ->
                    Text(
                        QuranTextPresentation.annotated(word.text),
                        color = LocalAppearance.current.readerText,
                        style = MaterialTheme.typography.headlineSmall,
                        fontSize = (MaterialTheme.typography.headlineSmall.fontSize.value * textScale).sp,
                        lineHeight = (36f * textScale).sp,
                        softWrap = false,
                        textAlign = TextAlign.Right,
                    )
                }
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(text = { Text("تعيين بداية الحفظ من هنا") }, onClick = { menuExpanded = false; onSetStart(ayah.surah, ayah.ayah, 0, false) })
            DropdownMenuItem(text = { Text("حفظ هذا الموضع كمرجع") }, onClick = { menuExpanded = false; onBookmark(ayah.surah, ayah.ayah) })
                if (openingBasmala != null) DropdownMenuItem(text = { Text("تعيين البداية مع البسملة المستقلة") }, onClick = { menuExpanded = false; onSetStart(ayah.surah, ayah.ayah, 0, true) })
                DropdownMenuItem(text = { Text("التسميع والحفظ من هنا") }, onClick = { menuExpanded = false; onMemorizeFromHere(ayah.surah, ayah.ayah) })
                DropdownMenuItem(text = { Text("قراءة الآية بصوت الشيخ") }, onClick = { menuExpanded = false; onPlayAyah(ayah.surah, ayah.ayah) })
                DropdownMenuItem(text = { Text("قراءة السورة من هنا") }, onClick = { menuExpanded = false; onReadSurahFromHere(ayah.surah, ayah.ayah) })
                DropdownMenuItem(text = { Text("قراءة القرآن من هنا") }, onClick = { menuExpanded = false; onReadFromHere(ayah.surah, ayah.ayah) })
            }
        }
    }
}


@Composable
private fun TypographySettingsCard(
    settings: CorrectionSettings,
    onUpdate: ((CorrectionSettings) -> CorrectionSettings) -> Unit,
) {
    val scale = settings.mushafTextScale
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("الخط والعرض", fontWeight = FontWeight.Bold, color = Color(0xFF123F35))
            Text("حجم النص محفوظ في الإعدادات ويطبّق على كتلة كل سطر كاملة، من دون إعادة ترتيب الآيات أو التفافها عند التكبير.", color = Color(0xFF66736C), textAlign = TextAlign.Right)
            Text("الحجم الحالي: ${(scale * 100).toInt()}%", fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Right)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onUpdate { it.copy(mushafTextScale = scale - 0.1f) } },
                    enabled = scale > CorrectionSettings.MIN_MUSHAF_TEXT_SCALE,
                    modifier = Modifier.weight(1f),
                ) { Text("تصغير") }
                Button(
                    onClick = { onUpdate { it.copy(mushafTextScale = CorrectionSettings.DEFAULT_MUSHAF_TEXT_SCALE) } },
                    enabled = scale != CorrectionSettings.DEFAULT_MUSHAF_TEXT_SCALE,
                    modifier = Modifier.weight(1f),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = LocalAppearance.current.primary, contentColor = Color.White),
                ) { Text("الافتراضي") }
                OutlinedButton(
                    onClick = { onUpdate { it.copy(mushafTextScale = scale + 0.1f) } },
                    enabled = scale < CorrectionSettings.MAX_MUSHAF_TEXT_SCALE,
                    modifier = Modifier.weight(1f),
                ) { Text("تكبير") }
            }
            androidx.compose.material3.HorizontalDivider()
            val cd = settings.selectionCircleDp
            Text("حجم دائرة الإجراءات: $cd", fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Right)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onUpdate { it.copy(selectionCircleDp = cd - 2) } }, enabled = cd > CorrectionSettings.MIN_SELECTION_CIRCLE_DP, modifier = Modifier.weight(1f)) { Text("أصغر") }
                OutlinedButton(onClick = { onUpdate { it.copy(selectionCircleDp = CorrectionSettings.DEFAULT_SELECTION_CIRCLE_DP) } }, enabled = cd != CorrectionSettings.DEFAULT_SELECTION_CIRCLE_DP, modifier = Modifier.weight(1f)) { Text("الافتراضي") }
                OutlinedButton(onClick = { onUpdate { it.copy(selectionCircleDp = cd + 2) } }, enabled = cd < CorrectionSettings.MAX_SELECTION_CIRCLE_DP, modifier = Modifier.weight(1f)) { Text("أكبر") }
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    state: com.example.quranoffline.data.QuranUiState,
    section: Int,
    onModeChange: (AssetMode) -> Unit,
    onDownload: () -> Unit,
    onDeleteDownload: () -> Unit,
    onUpdateCorrectionSettings: ((CorrectionSettings) -> CorrectionSettings) -> Unit,
    onResetCorrectionSettings: () -> Unit,
    onShowLegalNotices: () -> Unit,
    onEngineChange: (RecitationEngine) -> Unit = {},
    onPrefetchTajweed: () -> Unit = {},
    onRemoveTajweed: () -> Unit = {},
    onDiagnoseTajweed: ((String) -> Unit) -> Unit = {},
    modifier: Modifier = Modifier,
    wordSectionRequest: Boolean = false,
) {
    val heading = Color(0xFF123F35)
    // v18: the first-launch advice opens section 4 and scrolls straight to the word-audio card.
    val settingsListState = rememberLazyListState()
    LaunchedEffect(section, wordSectionRequest) {
        if (section == 4 && wordSectionRequest) {
            settingsListState.animateScrollToItem(2)
            WordPackPrompt.openWordSection = false
        }
    }
    LazyColumn(
        modifier = modifier.fillMaxSize().background(Color(0xFFF7F8F4)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        state = settingsListState,
    ) {
        when (section) {
            0 -> {
                item { TypographySettingsCard(state.correctionSettings, onUpdateCorrectionSettings) }
                item { AppearanceSettingsCard() }
                item { TabOrderSettingsCard() }
            }
            1 -> {
                item { CorrectionSettingsCard(state.correctionSettings, onUpdateCorrectionSettings, onResetCorrectionSettings) }
                item { HiddenViewSettingsCard() }
            }
            2 -> item { QuranComLayoutSettingsCard() }
            3 -> {
                item {
                    EngineCard(
                        selectedEngine = state.engine,
                        onEngineChange = onEngineChange,
                        onPrefetchTajweed = onPrefetchTajweed,
                        onRemoveTajweed = onRemoveTajweed,
                        onDiagnoseTajweed = onDiagnoseTajweed,
                    )
                }
            }
            4 -> {
                item { AudioDownloadSettingsCard(state.metadata?.suras.orEmpty()) }
                item { TafsirDownloadSettingsCard(state.metadata?.suras.orEmpty()) }
                item { WordAudioSettingsCard(state.metadata?.suras.orEmpty()) }
                item { BulkDownloadCard(state.metadata?.suras.orEmpty()) }
                item { OnlineAssetCard(state, onModeChange, onDownload, onDeleteDownload) }
            }
            else -> {
                item {
                    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("ترتيلك: اقرأ وارتق ورتل", fontWeight = FontWeight.Bold, color = heading, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium)
                            Text("الإصدار " + com.example.quranoffline.BuildConfig.VERSION_NAME, color = Color(0xFF66736C), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item {
                    AboutCard("عن التطبيق", listOf(
                        "هَذَا التَّطْبِيقُ صَدَقَةٌ جَارِيَةٌ عَنِّي وَعَنْ أَبِي وَأُمِّي، وَمَا أَصَبْتُ بِهِ فِيهِ فَمِنَ اللَّهِ، وَمَا أَخْطَأْتُ بِهِ فَمِنْ نَفْسِي وَمِنَ الشَّيْطَانِ.",
                        "عَنْ أَبِي هُرَيْرَةَ رَضِيَ اللَّهُ عَنْهُ أَنَّ رَسُولَ اللَّهِ ﷺ قَالَ: «إِذَا مَاتَ الْإِنْسَانُ انْقَطَعَ عَنْهُ عَمَلُهُ إِلَّا مِنْ ثَلَاثَةٍ: إِلَّا مِنْ صَدَقَةٍ جَارِيَةٍ، أَوْ عِلْمٍ يُنْتَفَعُ بِهِ، أَوْ وَلَدٍ صَالِحٍ يَدْعُو لَهُ». رَوَاهُ مُسْلِمٌ (١٦٣١).",
                        "وَلَا تَنْسَوْنَا مِنْ صَالِحِ دُعَائِكُمْ.",
                    ), accentFirst = true)
                }
                item {
                    AboutCard("سبب التسمية", listOf(
                        "استنبطتُ اسمَ التطبيقِ من هذا الحديث:",
                        "عَنْ عَبْدِ اللَّهِ بْنِ عَمْرِو بْنِ الْعَاصِ رَضِيَ اللَّهُ عَنْهُمَا، أَنَّ رَسُولَ اللَّهِ ﷺ قَالَ: «يُقَالُ لِصَاحِبِ الْقُرْآنِ: اقْرَأْ وَارْتَقِ وَرَتِّلْ كَمَا كُنْتَ تُرَتِّلُ فِي الدُّنْيَا، فَإِنَّ مَنْزِلَتَكَ عِنْدَ آخِرِ آيَةٍ تَقْرَؤُهَا».",
                        "رَوَاهُ أَبُو دَاوُدَ (١٤٦٤) وَالتِّرْمِذِيُّ (٢٩١٤) وَالنَّسَائِيُّ فِي «السُّنَنِ الْكُبْرَى» (٨٠٥٦) وَأَحْمَدُ (٦٧٩٩)، وَحُكْمُهُ حَسَنٌ صَحِيحٌ.",
                        "ومن «اقْرَأْ وَارْتَقِ وَرَتِّلْ» جاء اسم التطبيق: ترتيلك: اقرأ وارتق ورتل.",
                    ))
                }
                item {
                    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("الكود المفتوح", fontWeight = FontWeight.Bold, color = heading)
                            Text("شيفرة التطبيق كاملة مفتوحة المصدر: ليتعلم منها من شاء، ويصلح فيها من وجد خللًا، ويكمل المسيرة بعدي إن توقفت، فلا يتوقف التطبيق بتوقف صاحبه.", color = Color(0xFF36584B), textAlign = TextAlign.Right, lineHeight = 26.sp)
                            val repoCtx = androidx.compose.ui.platform.LocalContext.current
                            OutlinedButton(onClick = { runCatching { repoCtx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/ysrg2003/tarteelak"))) } }, modifier = Modifier.fillMaxWidth()) { Text("المستودع على GitHub") }
                        }
                    }
                }
                item {
                    AboutCard("من أين جاء كل شيء في التطبيق", listOf(
                        "نص القرآن: مصحف المدينة من بيانات مجمع الملك فهد لطباعة المصحف الشريف، محفوظ داخل التطبيق ويُعرض كما هو دون تعديل.",
                        "الخط: خط KFGQPC HAFS Uthmanic Script الإصدار 2.0، حقوقه لمجمع الملك فهد، ونص رخصته داخل الملف يسمح بالاستخدام والنسخ والتوزيع ويمنع البيع والتعديل.",
                        "تلاوات الآيات: تُبث أو تُنزَّل من مضيفات Quran Foundation مباشرة (verses.quran.com، mirrors.quranicaudio.com، audio.qurancdn.com). التطبيق لا يستضيف الصوت ولا يعيد توزيعه، والحق في التسجيلات للقراء ولناشريهم.",
                        "القراء: الحصري (مرتل ومعلِّم)، العفاسي، السديس، الشريم، الشاطري، الرفاعي، الطبلاوي، عبد الباسط (مرتل ومجوَّد)، المنشاوي (مرتل ومجوَّد).",
                        "صوت الكلمات: من Quran Foundation، ويُنزَّل على جهازك عند اختياره.",
                        "توقيت الكلمات المستخدم في التصحيح: من Quran Foundation. وللحصري وحده ملف توقيت مضمَّن في التطبيق، مبني من Quranic Universal Library (qul.tarteel.ai)، وليس من محتوى Quran Foundation.",
                        "مرجع النطق والكلمات الذي يقارن به التطبيق تلاوتك: ملفات مبنية من بيانات مصحف المدينة لمجمع الملك فهد.",
                        "توقيتات الكلمات في مرجع النطق: من quran-align لصاحبه Collin Fair، برخصة CC BY 4.0 (creativecommons.org/licenses/by/4.0)، مع إعادة ربط مقاطعه بكلمات التطبيق وتسوية ست آيات.",
                        "التفاسير: التفسير الميسر (مجمع الملك فهد)، الجامع لأحكام القرآن للقرطبي، معالم التنزيل للبغوي، التفسير الوسيط للطنطاوي، تفسير القرآن العظيم لابن كثير. تُطلب من Quran Foundation وتُحفظ على جهازك وتُحدَّث كل سبعة أيام.",
                        "صفحات المصحف وتخطيطها: تخطيط 604 صفحات من Quran Foundation، يُنزَّل من مضيف التطبيق الذي يحدّث نسخة منه.",
                        "بيانات السور والأجزاء والصفحات: من Tanzil برخصة CC BY 3.0.",
                        // The owner's wording (5 Dec 2026): the phone's own speech service, its policy, no on-device promise.
                        "التعرف على الصوت في التسميع يستخدم خدمة التعرف الخاصة بنظام الهاتف نفسه، وسياسة الخصوصية الخاصة بها هي التي تنطبق على الصوت.",
                        "Speech recognition uses your device's built-in speech service, and that service's own privacy policy applies to your audio.",
                        "المكونات البرمجية: كلها برخصة Apache 2.0، وقائمتها الكاملة داخل التطبيق.",
                        // Quran Foundation's required credit, in their own words (letter of 5 Dec 2026). Pending for the
                        // next copy: added to the tree after approved-018 and deliberately not built into it.
                        "Quran data provided by Quran Foundation",
                    ))
                }
                item {
                    AboutCard("ما هو من عملنا", listOf(
                        "شيفرة التطبيق كلها، وواجهته، وترتيب شاشاته وقوائمه، وبنية التطبيق الداخلية: مكتوبة في هذا المشروع، ومنشورة كاملة في المستودع (نحو 70 ملف Kotlin).",
                        "ملفات البناء الآلي: في المستودع مجلد .github/workflows/build.yml؛ يبني التطبيق، ويشغّل الاختبارات، ويوقّع النسخة، ويتحقق من توقيعها. مفتاح التوقيع محفوظ كسرٍّ في إعدادات المستودع ولا يوجد في الشيفرة.",
                        "الأيقونة: صمّمها صاحب التطبيق بنفسه باستخدام أداة ذكاء اصطناعي، وهي غير مقيَّدة بالتطبيق: يجوز تغييرها وإعادة استخدامها، وهي صدقة جارية كالتطبيق والمستودع كله.",
                        "إصلاح صوت الكلمات التي عليها علامة وقف: في واجهة Quran Foundation الرسمية يُرقَّم ملف صوت الكلمة بفجوة بعد كل علامة وقف، فلا يُعرف ملف الكلمة التي تليها. أصلحناه داخل التطبيق في QuranComAudio.kt: الدالة wordFileUrl تبني اسم الملف من موضع الكلمة لا من رقم الواجهة، والدالة normalizedWord تتجاهل علامات الوقف والمسافات التي تسبقها. ولأن المجلد القديم كان يحمل ملفات جُلبت من الروابط المُزاحة، انتقلت حزمة الكلمات إلى words_v2 في WordPack.kt.",
                    ))
                }
                item {
                    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("قواعد البيانات في هذه النسخة", fontWeight = FontWeight.Bold)
                            Text("البسملة الافتتاحية عنصر مستقل لا يُحسب ضمن كلمات الآية، والحروف المقطعة تُطابق كلمة مرجعية واحدة مع وحدات نطق مستقلة.", color = Color(0xFF66736C))
                        }
                    }
                }
                item {
                    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("الحقوق وإشعارات المصادر", fontWeight = FontWeight.Bold, color = heading)
                            Text("تتضمن النسخة إشعاراً بالمكونات المفتوحة المصدر وملاحظات الأصول التي تحتاج إذناً خاصاً قبل النشر العام أو التجاري.", color = Color(0xFF66736C), textAlign = TextAlign.Right)
                            OutlinedButton(onClick = onShowLegalNotices, modifier = Modifier.fillMaxWidth()) { Text("عرض إشعارات المصادر") }
                            Text("المصدر: بيانات القرآن والصوت من Quran Foundation (quran.foundation)، والتلاوات لقرّائها المذكورين في إعدادات التنزيل. التطبيق لا يعيد استضافة الصوت.", color = Color(0xFF66736C), textAlign = TextAlign.Right)
                            val legalCtx = androidx.compose.ui.platform.LocalContext.current
                            val legalBase = com.example.quranoffline.data.ContentBackend.baseUrl.ifBlank { "https://quran-content.pages.dev" }
                            OutlinedButton(onClick = { runCatching { legalCtx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("$legalBase/privacy"))) } }, modifier = Modifier.fillMaxWidth()) { Text("سياسة الخصوصية (رابط عام)") }
                            OutlinedButton(onClick = { runCatching { legalCtx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("$legalBase/terms"))) } }, modifier = Modifier.fillMaxWidth()) { Text("الشروط ومصدر المحتوى (رابط عام)") }
                        }
                    }
                }
            }
        }
        if (state.notice.isNotBlank()) item { Text(state.notice, color = Color(0xFF36584B)) }
    }
}

/** About screen: one card with a title and readable, right-aligned paragraphs. v19. */
@Composable
private fun AboutCard(title: String, lines: List<String>, accentFirst: Boolean = false) {
    val heading = LocalAppearance.current.primary
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = heading)
            lines.forEachIndexed { index, line ->
                Text(
                    line,
                    color = if (accentFirst && index == 0) Color(0xFF36584B) else Color(0xFF4A5A52),
                    textAlign = TextAlign.Right,
                    lineHeight = 26.sp,
                )
            }
        }
    }
}

internal val settingsSections = listOf(
    "المظهر والخط" to "حجم الخط وشكل عرض النص",
    "الحفظ والتسميع والتصحيح" to "قواعد التصحيح وعرض الإخفاء",
    "تخطيط المصحف" to "ترتيب Quran Foundation أو الترتيب المضمَّن",
    "المحرك والتعرف على الصوت" to "محرك التعرف ومحرك التسميع",
    "التنزيلات والصوت" to "أصوات الآيات والكلمات والتفسير والتنزيل الكامل",
    "حول والحقوق" to "قواعد البيانات وإشعارات المصادر",
)

/** The settings layer: opened only from the gear icon; a list of sections, a tap opens that section. */
@Composable
private fun SettingsLayer(
    state: com.example.quranoffline.data.QuranUiState,
    onClose: () -> Unit,
    onModeChange: (AssetMode) -> Unit,
    onDownload: () -> Unit,
    onDeleteDownload: () -> Unit,
    onUpdateCorrectionSettings: ((CorrectionSettings) -> CorrectionSettings) -> Unit,
    onResetCorrectionSettings: () -> Unit,
    onShowLegalNotices: () -> Unit,
    onEngineChange: (RecitationEngine) -> Unit = {},
    onPrefetchTajweed: () -> Unit = {},
    onRemoveTajweed: () -> Unit = {},
    onDiagnoseTajweed: ((String) -> Unit) -> Unit = {},
    startSection: Int? = null,
    onStartSectionUsed: () -> Unit = {},
) {
    var section by remember { mutableStateOf<Int?>(startSection) }
    LaunchedEffect(Unit) { if (startSection != null) onStartSectionUsed() }
    androidx.activity.compose.BackHandler { if (section != null) section = null else onClose() }
    Column(Modifier.fillMaxSize().background(Color(0xFFF7F8F4))) {
        Surface(color = LocalAppearance.current.primary) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (section != null) section = null else onClose() }) {
                    Icon(androidx.compose.material.icons.Icons.Default.ArrowBack, "رجوع", tint = Color.White)
                }
                Text(section?.let { settingsSections[it].first } ?: "الإعدادات", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            }
        }
        val sec = section
        if (sec == null) {
            LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(settingsSections) { index, (title, subtitle) ->
                    Card(onClick = { section = index }, shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Text(title, fontWeight = FontWeight.Bold, color = Color(0xFF123F35))
                            Text(subtitle, color = Color(0xFF66736C), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        } else {
            SettingsScreen(
                state, sec, onModeChange, onDownload, onDeleteDownload,
                onUpdateCorrectionSettings, onResetCorrectionSettings, onShowLegalNotices,
                onEngineChange = onEngineChange,
                onPrefetchTajweed = onPrefetchTajweed,
                onRemoveTajweed = onRemoveTajweed,
                onDiagnoseTajweed = onDiagnoseTajweed,
                wordSectionRequest = WordPackPrompt.openWordSection,
            )
        }
    }
}

private fun readerScopeLabel(scope: com.example.quranoffline.data.ReaderScope): String = when (scope) {
    com.example.quranoffline.data.ReaderScope.AYAH -> "آية"
    com.example.quranoffline.data.ReaderScope.SURAH -> "سورة"
    com.example.quranoffline.data.ReaderScope.JUZ -> "جزء"
    com.example.quranoffline.data.ReaderScope.HIZB -> "حزب/ربع"
    com.example.quranoffline.data.ReaderScope.PAGES -> "صفحات"
    com.example.quranoffline.data.ReaderScope.QURAN -> "المصحف"
}


/** Notice about long madd plus, for surahs that open with disjoined letters, a way to start after them. */
@Composable
internal fun MuqattaatOpeningCard(
    state: com.example.quranoffline.data.QuranUiState,
    onFromBeginning: (Int, Int) -> Unit,
    onAfterOpening: (Int, Int, Int) -> Unit,
) {
    val surah = state.selectedSurah
    // v25.24 (user 33803850): show the tip only when the shown page really contains disjoined letters (not Al-Fatiha or other pages).
    val pageHasMuqattaat = state.ayahs.any { ay -> ay.words.any { com.example.quranoffline.data.Muqattaat.pronunciationFor(it) != null } }
    if (!pageHasMuqattaat) return
    val after = remember(state.allAyahs, surah) {
        var result: Triple<Int, Int, Int>? = null
        var firstIsOpening = false
        loop@ for (ayah in state.allAyahs.filter { it.surah == surah }.sortedBy { it.ayah }) {
            for ((index, word) in ayah.words.withIndex()) {
                if (com.example.quranoffline.data.Muqattaat.pronunciationFor(word) != null) {
                    firstIsOpening = true
                } else {
                    if (firstIsOpening) result = Triple(surah, ayah.ayah, index)
                    break@loop
                }
            }
        }
        result
    }
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF4DC))) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "تنبيه: قد لا يتعرف التطبيق على كلمة تُقرأ بمدّ طويل، خاصة الحروف المقطعة في أول السورة مثل «الم». يمكنك قراءتها مع نفسك دون أن تُحسب عليك.",
                color = Color(0xFF76552A),
                textAlign = TextAlign.Right,
                modifier = Modifier.fillMaxWidth(),
            )
            if (after != null) {
                Text("هذه السورة تبدأ بحروف مقطعة. اختر طريقة التسميع:", fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Right, modifier = Modifier.fillMaxWidth())
                val (s, a, w) = after
                // Always the ayah's own mushaf number, followed by its first words, so the start is unambiguous.
                val first = state.allAyahs.firstOrNull { it.surah == s && it.ayah == a }?.words?.drop(w)?.take(3)?.joinToString(" ") { it.text }.orEmpty()
                val label = "التسميع من الآية $a" + (if (w > 0) "، الكلمة ${w + 1}" else "") + if (first.isNotBlank()) " «$first»" else ""
                Button(onClick = { onAfterOpening(s, a, w) }, modifier = Modifier.fillMaxWidth()) { Text(label) }
                OutlinedButton(onClick = { onFromBeginning(s, 1) }, modifier = Modifier.fillMaxWidth()) { Text("من بداية السورة") }
            }
        }
    }
}


@Composable
private fun SaveMarksCard(title: String, marks: List<com.example.quranoffline.data.SaveMark>, onOpen: (String) -> Unit, visibleRows: Int = 4) {
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            if (marks.isEmpty()) Text("لا توجد علامات بعد؛ تُحفظ تلقائياً.", style = MaterialTheme.typography.bodySmall, color = Color(0xFF66736C))
            // v25.56: the history keeps every save, newest first; 5 are shown, the rest on request.
            var showAll by remember { mutableStateOf(false) }
            (if (showAll) marks else marks.take(visibleRows)).forEach { m ->
                OutlinedButton(onClick = { onOpen(m.id) }, modifier = Modifier.fillMaxWidth()) {
                    Text("السورة ${m.surah} • الآية ${m.ayah} • ص ${m.page} • ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(m.updatedAt))}", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (marks.size > visibleRows) TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) "إخفاء" else "عرض الكل (${marks.size})") }
        }
    }
}

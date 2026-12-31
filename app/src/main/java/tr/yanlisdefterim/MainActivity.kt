package tr.yanlisdefterim

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val sharedImage: SharedImageModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) receiveShare(intent)
        enableEdgeToEdge()
        setContent {
            val model: NotebookModel = viewModel()
            val appearance by model.appearance.value.collectAsStateWithLifecycle()
            val dark = appearance.theme == Reward.MIDNIGHT || isSystemInDarkTheme()
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            NotebookTheme(theme = appearance.theme) {
                NotebookApp(model.notebook, appearance, model.appearance, sharedImage)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveShare(intent)
    }

    private fun receiveShare(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND) return
        // The incoming payload belongs to this delivery, not a restored editor.
        setIntent(Intent(this, MainActivity::class.java))
        sharedImage.receive(intent)
    }
}

private enum class Tab(val route: String, val label: String) {
    TODAY("today", "Bugün"),
    NOTEBOOK("notebook", "Defterim"),
    REVIEW("review", "Tekrar"),
    EXAMS("exams", "Deneme"),
}

private fun saveMessage(receipt: SaveReceipt?): String {
    if (receipt == null) return "Soru güncellendi"
    val reward = Reward.entries.firstOrNull { !it.forReviews && it.threshold == receipt.saves }
    val next = Reward.next(receipt.saves)
    return when {
        reward != null -> "Soru kaydedildi · ${reward.label} açıldı!"
        next != null -> "Soru kaydedildi · ${receipt.saves}/${next.threshold}"
        else -> "Soru kaydedildi"
    }
}

private fun NavController.openTab(tab: Tab) {
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotebookApp(
    notebook: Notebook,
    appearance: Appearance,
    settings: AppearanceSettings,
    sharedImage: SharedImageModel,
) {
    val currentDay by produceState(LocalDate.now()) {
        while (true) {
            value = LocalDate.now()
            delay(30_000)
        }
    }
    val entries by notebook.questions.collectAsStateWithLifecycle(initialValue = null)
    val reviews by notebook.reviews.collectAsStateWithLifecycle(initialValue = emptyList())
    val saves by notebook.saveCount.collectAsStateWithLifecycle(initialValue = null)
    val credits by notebook.reviewCredits.collectAsStateWithLifecycle(initialValue = 0L)
    val quiet by settings.quietCelebrations.collectAsStateWithLifecycle()
    val navigator = rememberNavController()
    val feedback = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val checkpoint by notebook.activeReview.collectAsStateWithLifecycle(initialValue = null)
    val reviewRun = checkpoint?.run
    val lastReview = checkpoint?.lastRating
    var reviewBusy by remember { mutableStateOf(false) }
    var reviewError by remember { mutableStateOf<String?>(null) }

    fun changeReview(action: suspend () -> Unit) {
        if (reviewBusy) return
        reviewBusy = true
        reviewError = null
        scope.launch {
            try {
                action()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                reviewError = "Değişiklik kaydedilemedi. Yeniden dene."
            } finally {
                reviewBusy = false
            }
        }
    }

    fun startReview(cards: List<Question>, length: Int, practice: Boolean = false, fromCoach: Boolean = false) {
        if (cards.isEmpty()) return
        changeReview {
            val run = ReviewRun(cards.take(length).map(Question::id), practice = practice, fromCoach = fromCoach)
            notebook.saveReview(ReviewCheckpoint(run))
            navigator.openTab(Tab.REVIEW)
        }
    }

    val remainingCount = remember(entries, currentDay, reviewRun) {
        if (reviewRun == null || reviewRun.ended) 0 else {
            val ids = reviewRun.remaining.toSet()
            entries.orEmpty().count { card ->
                card.id in ids && card.hasAnswer && (reviewRun.practice || card.isDue(currentDay.toEpochDay()))
            }
        }
    }
    val canResumeReview = remainingCount > 0
    val openAppearance = { navigator.navigate("appearance") { launchSingleTop = true } }
    val openStudy = { navigator.navigate("study") { launchSingleTop = true } }
    fun showFeedback(receipt: SaveReceipt?) {
        scope.launch {
            feedback.currentSnackbarData?.dismiss()
            val reward = receipt?.takeUnless { quiet }?.let { saved ->
                Reward.entries.firstOrNull { !it.forReviews && it.threshold == saved.saves }
            }
            val result = feedback.showSnackbar(
                message = if (quiet && receipt != null) "Soru kaydedildi" else saveMessage(receipt),
                actionLabel = if (reward == null) null else "Gör",
                duration = if (reward == null) SnackbarDuration.Short else SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) openAppearance()
        }
    }
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val current by navigator.currentBackStackEntryAsState()
    val route = current?.destination?.route ?: Tab.TODAY.route
    val activeTab = Tab.entries.firstOrNull { it.route == route }
    var worksheetSelection by rememberSaveable { mutableStateOf<LongArray?>(null) }
    val openEditor = { navigator.navigate("editor/0") { launchSingleTop = true } }
    val openCamera = { navigator.navigate("editor/0?camera=true") { launchSingleTop = true } }
    val openPending = { id: Long, subject: String, query: String ->
        // Keep a literal "null" search distinct from Navigation's null argument.
        val encodedQuery = Uri.encode(" ${query.trim()}")
        val route = "editor/$id?pending=true&pendingSubject=${Uri.encode(subject)}&pendingQuery=$encodedQuery"
        navigator.navigate(route) { launchSingleTop = true }
    }
    val openWorksheet = { ids: List<Long> ->
        navigator.navigate("worksheet/${ids.joinToString(",")}") { launchSingleTop = true }
    }
    val openSelectedQuiz = { ids: List<Long> ->
        navigator.navigate("self-test?ids=${ids.joinToString(",")}") { launchSingleTop = true }
    }
    val closeEditor = { navigator.popBackStack(); Unit }

    val shareState by sharedImage.state.collectAsStateWithLifecycle()
    val editorOpen = route.startsWith("editor/")
    LaunchedEffect(shareState, current) {
        if (current == null) return@LaunchedEffect
        when (shareState) {
            is SharedImageState.Incoming -> sharedImage.openIncoming(editorOpen)
            SharedImageState.DraftReady -> {
                openEditor()
                sharedImage.dismiss()
            }
            else -> Unit
        }
    }
    when (shareState) {
        SharedImageState.DraftConflict -> AlertDialog(
            onDismissRequest = sharedImage::dismiss,
            title = { Text("Açık bir taslağın var") },
            text = { Text("Mevcut taslağın korunacak. Paylaşılan görsel eklenmedi.") },
            confirmButton = {
                TextButton(onClick = {
                    if (!editorOpen && notebook.photos.recoverDraft() != null) openEditor()
                    sharedImage.dismiss()
                }) { Text("Taslağa dön") }
            },
            dismissButton = {
                TextButton(onClick = sharedImage::dismiss) { Text("İptal") }
            },
        )
        SharedImageState.Importing -> AlertDialog(
            onDismissRequest = sharedImage::cancelImport,
            title = { Text("Görsel hazırlanıyor…") },
            confirmButton = {
                TextButton(onClick = sharedImage::cancelImport) { Text("İptal") }
            },
        )
        SharedImageState.Failed -> AlertDialog(
            onDismissRequest = sharedImage::dismiss,
            title = { Text("Paylaşılan görsel açılamadı.") },
            text = { Text("Paylaş menüsünden tek bir görsel seçip yeniden dene.") },
            confirmButton = {
                TextButton(onClick = sharedImage::dismiss) { Text("Tamam") }
            },
        )
        else -> Unit
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(feedback) },
        topBar = {
            TopAppBar(
                title = {
                    if (activeTab == Tab.TODAY) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painterResource(R.drawable.ic_app),
                                contentDescription = null,
                                tint = androidx.compose.ui.graphics.Color.Unspecified,
                                modifier = Modifier.size(28.dp),
                            )
                            Spacer(Modifier.width(9.dp))
                            Text("Yanlış Defterim")
                        }
                    } else {
                        Text(activeTab?.label ?: when (route) {
                            "pending" -> "Cevap bekleyenler"
                            "appearance" -> "Görünümler"
                            "study" -> "Genel Bakış"
                            "self-test?ids={ids}" -> "Kendini Sına"
                            "study-sets" -> "Çalışma listeleri"
                            "backup" -> "Yedekleme"
                            "worksheet/{ids}" -> "Çalışma kâğıdı"
                            else -> if (current?.arguments?.getLong("id") == 0L) "Soru ekle" else "Soruyu düzenle"
                        })
                    }
                },
                navigationIcon = {
                    if (activeTab == null) {
                        IconButton(onClick = { backDispatcher?.onBackPressed() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri")
                        }
                    }
                },
                actions = {
                    if (activeTab == Tab.TODAY || activeTab == Tab.NOTEBOOK) {
                        IconButton(onClick = { navigator.navigate("backup") { launchSingleTop = true } }) {
                            Icon(Icons.Default.Settings, contentDescription = "Yedekleme")
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            if (activeTab != null) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Tab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = activeTab == tab,
                            onClick = { navigator.openTab(tab) },
                            icon = {
                                when (tab) {
                                    Tab.NOTEBOOK -> SectionIcon(chart = false)
                                    Tab.EXAMS -> SectionIcon(chart = true)
                                    Tab.TODAY -> Icon(Icons.Default.Home, contentDescription = null)
                                    Tab.REVIEW -> Icon(Icons.Default.Refresh, contentDescription = null)
                                }
                            },
                            colors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                indicatorColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                            ),
                            label = {
                                BasicText(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelMedium.copy(color = LocalContentColor.current),
                                    maxLines = 1,
                                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 12.sp),
                                )
                            },
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (activeTab == Tab.NOTEBOOK && worksheetSelection == null) {
                ExtendedFloatingActionButton(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    text = { Text("Soru ekle", Modifier.clearAndSetSemantics { }) },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    onClick = openEditor,
                    modifier = Modifier.semantics { contentDescription = "Soru ekle" },
                )
            }
        },
    ) { contentPadding ->
        Box(Modifier.fillMaxSize().padding(contentPadding), contentAlignment = Alignment.TopCenter) {
            NavHost(
                navController = navigator,
                startDestination = Tab.TODAY.route,
                modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
            ) {
                composable(Tab.TODAY.route) {
                    TodayScreen(
                        entries, currentDay, openEditor, onCamera = openCamera,
                        onReview = { length ->
                            startReview(dueQuestions(entries.orEmpty(), currentDay.toEpochDay()), length)
                        },
                        onPending = { navigator.navigate("pending") { launchSingleTop = true } },
                        reviews = reviews,
                        onRetry = { cards -> startReview(cards, cards.size, practice = true) },
                        reviewBusy = reviewBusy,
                        reviewError = reviewError,
                        remaining = remainingCount,
                        practice = reviewRun?.practice == true,
                        saves = saves,
                        credits = credits,
                        onAppearance = openAppearance,
                        hasPhotoDraft = notebook.photos.recoverDraft() != null,
                        onStudy = openStudy,
                        onSelfTest = { navigator.navigate("self-test") { launchSingleTop = true } },
                        resumeReview = if (canResumeReview) {
                            { navigator.openTab(Tab.REVIEW) }
                        } else null,
                    )
                }
                composable(Tab.NOTEBOOK.route) {
                    var saveSetIds by rememberSaveable { mutableStateOf<LongArray?>(null) }
                    NotebookScreen(
                        entries, notebook.photos, currentDay.toEpochDay(),
                        pdfSelection = worksheetSelection,
                        onPdfSelection = { worksheetSelection = it },
                        onPdfPreview = openWorksheet,
                        onSolveSelection = openSelectedQuiz,
                        onSaveStudySet = { saveSetIds = it.toLongArray() },
                        onOpenStudySets = {
                            navigator.navigate("study-sets") { launchSingleTop = true }
                        },
                    ) { id, _, _ ->
                        navigator.navigate("editor/$id") { launchSingleTop = true }
                    }
                    saveSetIds?.let { ids ->
                        StudySetNameDialog(onDismiss = { saveSetIds = null }) { name ->
                            notebook.studySets.save(name, ids.toList())
                            saveSetIds = null
                            worksheetSelection = null
                            navigator.navigate("study-sets") { launchSingleTop = true }
                        }
                    }
                }
                composable("study-sets") {
                    StudySetsScreen(entries, notebook.studySets, openSelectedQuiz, openWorksheet)
                }
                composable("worksheet/{ids}", arguments = listOf(navArgument("ids") { type = NavType.StringType })) { entry ->
                    val ids = remember(entry) {
                        entry.arguments?.getString("ids").orEmpty().split(",").mapNotNull(String::toLongOrNull)
                    }
                    val questions = remember(ids, entries) {
                        entries?.associateBy(Question::id)?.let { byId -> ids.mapNotNull(byId::get) }
                    }
                    when {
                        questions == null -> LoadingPage()
                        questions.size != ids.size || questions.isEmpty() -> Box(Modifier.padding(20.dp)) {
                            EmptyPanel("Çalışma kâğıdı açılamadı", "Seçilen sorulardan biri artık defterde yok.")
                        }
                        else -> WorksheetScreen(questions, notebook.photos)
                    }
                }
                composable(Tab.REVIEW.route) {
                    ReviewScreen(
                        entries = entries,
                        notebook = notebook,
                        today = currentDay.toEpochDay(),
                        run = reviewRun,
                        reviews = reviews,
                        busy = reviewBusy,
                        error = reviewError,
                        canUndo = lastReview != null ||
                            (reviewRun?.practice == true && reviewRun?.lastRatedId != null),
                        onStart = { cards, length -> startReview(cards, length) },
                        onRate = { question, result, correction ->
                            val run = reviewRun
                            if (run != null && question.id in run.remaining) {
                                changeReview {
                                    if (run.practice) {
                                        notebook.saveReview(ReviewCheckpoint(run.advance(question.id, result)))
                                    } else {
                                        val receipt = notebook.rate(question, result, run.advance(question.id, result), correction)
                                        if (receipt == null) {
                                            reviewError = "Kart değişti. Sırayı kontrol et ve yeniden dene."
                                        } else {
                                            if (!quiet && receipt.unlockedReward) {
                                                scope.launch {
                                                    feedback.showSnackbar("Cornell kartı açıldı!")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        onUndo = {
                            val receipt = lastReview
                            val run = reviewRun
                            val practiceId = run?.takeIf(ReviewRun::practice)?.lastRatedId
                            if (run != null && practiceId != null) {
                                changeReview { notebook.saveReview(ReviewCheckpoint(run.undo(practiceId))) }
                            } else if (receipt != null && run != null) {
                                changeReview {
                                    if (!notebook.undoReview(receipt, run.undo(receipt.id))) {
                                        notebook.saveReview(ReviewCheckpoint(run))
                                        reviewError = "Kart değiştiği için değerlendirme geri alınamadı."
                                    }
                                }
                            }
                        },
                        onExit = { navigator.openTab(Tab.TODAY) },
                        onReset = { changeReview { notebook.saveReview(null) } },
                        onRetry = { cards ->
                            startReview(cards, cards.size, practice = true, fromCoach = reviewRun?.fromCoach == true)
                        },
                        onEnd = {
                            checkpoint?.let { active ->
                                changeReview { notebook.saveReview(active.copy(run = active.run.copy(ended = true))) }
                            }
                        },
                        onAdd = openEditor,
                        onEdit = { id -> navigator.navigate("editor/$id") { launchSingleTop = true } },
                        cardDesign = appearance.card?.takeIf { it.unlocked(saves ?: 0, credits) },
                        onOpenCoach = openStudy,
                    )
                }
                composable(Tab.EXAMS.route) {
                    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as NotebookApplication
                    ExamScreen(
                        app.exams, currentDay.toEpochDay(), entries, reviews,
                        busyReview = reviewBusy,
                        reviewError = reviewError,
                        resume = if (canResumeReview) ({ navigator.openTab(Tab.REVIEW) }) else null,
                        practice = { cards -> startReview(cards, cards.size, practice = true) },
                        edit = { id -> navigator.navigate("editor/$id") { launchSingleTop = true } },
                        hasDraft = notebook.photos.recoverDraft() != null,
                        add = { subject, source ->
                            val name = Uri.encode(" $source")
                            navigator.navigate("editor/0?subject=${subject?.name.orEmpty()}&examSource=$name") {
                                launchSingleTop = true
                            }
                        },
                    )
                }
                composable("study") {
                    StudyScreen(
                        entries, reviews, currentDay.toEpochDay(),
                        onOpen = { id -> navigator.navigate("editor/$id") { launchSingleTop = true } },
                        onPractice = { cards -> startReview(cards, cards.size, practice = true) },
                        onCoachStart = { cards, practice -> startReview(cards, cards.size, practice, fromCoach = true) },
                        onAdd = openEditor,
                        resumeReview = if (canResumeReview) {
                            { navigator.openTab(Tab.REVIEW) }
                        } else null,
                        reviewBusy = reviewBusy,
                        reviewError = reviewError,
                    )
                }
                composable(
                    "self-test?ids={ids}",
                    arguments = listOf(navArgument("ids") {
                        type = NavType.StringType
                        defaultValue = ""
                    }),
                ) { entry ->
                    val selectedIds = remember(entry) {
                        entry.arguments?.getString("ids")?.takeIf(String::isNotBlank)
                            ?.split(",")?.mapNotNull(String::toLongOrNull)
                    }
                    SelfTestScreen(
                        entries, notebook.photos, onAdd = openEditor,
                        selectedIds = selectedIds, onBackToSelection = { navigator.popBackStack() },
                    )
                }
                composable("pending") {
                    NotebookScreen(entries, notebook.photos, currentDay.toEpochDay(), pendingOnly = true, onOpen = openPending)
                }
                composable("backup") {
                    val model: BackupModel = viewModel()
                    BackupScreen(model)
                }
                composable("appearance") {
                    AppearanceScreen(saves, appearance, settings, credits)
                }
                composable(
                    "editor/{id}?camera={camera}&subject={subject}&saves={saves}&pending={pending}&pendingSubject={pendingSubject}&pendingQuery={pendingQuery}&examSource={examSource}",
                    arguments = listOf(
                        navArgument("id") { type = NavType.LongType },
                        navArgument("camera") {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                        navArgument("subject") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("saves") {
                            type = NavType.LongType
                            defaultValue = 0L
                        },
                        navArgument("pending") {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                        navArgument("pendingSubject") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("examSource") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("pendingQuery") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                    ),
                ) { entry ->
                    val args = requireNotNull(entry.arguments)
                    val id = args.getLong("id").takeIf { it > 0 }
                    val pendingSubject = args.getString("pendingSubject").orEmpty()
                    val pendingQuery = args.getString("pendingQuery").orEmpty().trim()
                    val nextPendingId = if (args.getBoolean("pending")) {
                        nextPendingQuestionId(entries.orEmpty(), id, pendingSubject, pendingQuery)
                    } else {
                        null
                    }
                    val options = EditorOptions(
                        startWithCamera = args.getBoolean("camera"),
                        initialSubject = args.getString("subject").orEmpty(),
                        initialSource = args.getString("examSource").orEmpty().trim(),
                        captureFeedback = args.getLong("saves").takeIf { it > 0 }?.let {
                            if (quiet) "Soru kaydedildi" else saveMessage(SaveReceipt(it))
                        },
                        nextPendingId = nextPendingId,
                    )
                    EditorScreen(id, entries.orEmpty(), notebook, options, closeEditor) { receipt, continuation ->
                        navigator.popBackStack()
                        when (continuation) {
                            is EditorContinuation.Camera -> {
                                val savedCount = receipt?.saves ?: 0
                                val name = Uri.encode(" ${continuation.source}")
                                navigator.navigate("editor/0?camera=true&subject=${continuation.subject}&saves=$savedCount&examSource=$name")
                            }
                            is EditorContinuation.Pending -> openPending(continuation.id, pendingSubject, pendingQuery)
                            null -> showFeedback(receipt)
                        }
                    }
                }
            }
        }
    }
}

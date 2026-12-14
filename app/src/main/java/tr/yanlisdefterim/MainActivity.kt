package tr.yanlisdefterim

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                NotebookApp(model.notebook, appearance, model.appearance)
            }
        }
    }
}

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    TODAY("today", "Bugün", Icons.Default.Home),
    NOTEBOOK("notebook", "Defterim", Icons.AutoMirrored.Filled.List),
    REVIEW("review", "Kartlar", Icons.Default.Refresh),
}

private fun saveMessage(receipt: SaveReceipt?): String {
    if (receipt == null) return "Soru güncellendi"
    val reward = Reward.entries.firstOrNull { it.threshold == receipt.saves }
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
private fun NotebookApp(notebook: Notebook, appearance: Appearance, settings: AppearanceSettings) {
    val currentDay by produceState(LocalDate.now()) {
        while (true) {
            value = LocalDate.now()
            delay(30_000)
        }
    }
    val entries by notebook.questions.collectAsStateWithLifecycle(initialValue = null)
    val saves by notebook.saveCount.collectAsStateWithLifecycle(initialValue = null)
    val navigator = rememberNavController()
    val feedback = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val openAppearance = { navigator.navigate("appearance") { launchSingleTop = true } }
    fun showFeedback(receipt: SaveReceipt?) {
        scope.launch {
            feedback.currentSnackbarData?.dismiss()
            val reward = receipt?.let { saved -> Reward.entries.firstOrNull { it.threshold == saved.saves } }
            val result = feedback.showSnackbar(
                message = saveMessage(receipt),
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
    val openEditor = { navigator.navigate("editor/0") { launchSingleTop = true } }
    val openCamera = { navigator.navigate("editor/0?camera=true") { launchSingleTop = true } }
    val closeEditor = { navigator.popBackStack(); Unit }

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
                            "backup" -> "Yedekleme"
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
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (activeTab == Tab.NOTEBOOK) {
                ExtendedFloatingActionButton(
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
                        onReview = { navigator.openTab(Tab.REVIEW) },
                        onPending = { navigator.navigate("pending") { launchSingleTop = true } },
                        saves = saves,
                        onAppearance = openAppearance,
                    )
                }
                composable(Tab.NOTEBOOK.route) {
                    NotebookScreen(entries, notebook.photos, currentDay.toEpochDay()) { id ->
                        navigator.navigate("editor/$id") { launchSingleTop = true }
                    }
                }
                composable(Tab.REVIEW.route) {
                    ReviewScreen(entries, notebook, currentDay.toEpochDay(), openEditor, appearance.card)
                }
                composable("pending") {
                    NotebookScreen(entries, notebook.photos, currentDay.toEpochDay(), pendingOnly = true) { id ->
                        navigator.navigate("editor/$id?pending=true") { launchSingleTop = true }
                    }
                }
                composable("backup") {
                    val model: BackupModel = viewModel()
                    BackupScreen(model)
                }
                composable("appearance") {
                    AppearanceScreen(saves, appearance, settings)
                }
                composable(
                    "editor/{id}?camera={camera}&subject={subject}&saves={saves}&pending={pending}",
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
                    ),
                ) { entry ->
                    val args = requireNotNull(entry.arguments)
                    val id = args.getLong("id").takeIf { it > 0 }
                    val nextPendingId = if (args.getBoolean("pending")) {
                        val pendingSubject = entries?.firstOrNull { it.id == id }?.subject
                        entries?.firstOrNull { it.id != id && it.subject == pendingSubject && !it.hasAnswer }?.id
                    } else {
                        null
                    }
                    val options = EditorOptions(
                        startWithCamera = args.getBoolean("camera"),
                        initialSubject = args.getString("subject").orEmpty(),
                        captureFeedback = args.getLong("saves").takeIf { it > 0 }?.let { saveMessage(SaveReceipt(it)) },
                        nextPendingId = nextPendingId,
                    )
                    EditorScreen(id, entries.orEmpty(), notebook, options, closeEditor) { receipt, continuation ->
                        navigator.popBackStack()
                        when (continuation) {
                            is EditorContinuation.Camera -> {
                                val savedCount = receipt?.saves ?: 0
                                navigator.navigate("editor/0?camera=true&subject=${continuation.subject}&saves=$savedCount")
                            }
                            is EditorContinuation.Pending -> navigator.navigate("editor/${continuation.id}?pending=true")
                            null -> showFeedback(receipt)
                        }
                    }
                }
            }
        }
    }
}

package tr.yanlisdefterim

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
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
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NotebookTheme {
                val model: NotebookModel = viewModel()
                NotebookApp(model.notebook)
            }
        }
    }
}

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    TODAY("today", "Bugün", Icons.Default.Home),
    NOTEBOOK("notebook", "Defterim", Icons.AutoMirrored.Filled.List),
    REVIEW("review", "Kartlar", Icons.Default.Refresh),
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
private fun NotebookApp(notebook: Notebook) {
    val currentDay by produceState(LocalDate.now()) {
        while (true) {
            value = LocalDate.now()
            delay(30_000)
        }
    }
    val entries by notebook.questions.collectAsStateWithLifecycle(initialValue = null)
    val navigator = rememberNavController()
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val current by navigator.currentBackStackEntryAsState()
    val route = current?.destination?.route ?: Tab.TODAY.route
    val activeTab = Tab.entries.firstOrNull { it.route == route }
    val openEditor = { navigator.navigate("editor/0") { launchSingleTop = true } }
    val closeEditor = { navigator.popBackStack(); Unit }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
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
                        Text(activeTab?.label ?: if (current?.arguments?.getLong("id") == 0L) {
                            "Soru ekle"
                        } else {
                            "Soruyu düzenle"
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
                    TodayScreen(entries, currentDay, openEditor) { navigator.openTab(Tab.REVIEW) }
                }
                composable(Tab.NOTEBOOK.route) {
                    NotebookScreen(entries, notebook.photos, currentDay.toEpochDay()) { id ->
                        navigator.navigate("editor/$id") { launchSingleTop = true }
                    }
                }
                composable(Tab.REVIEW.route) {
                    ReviewScreen(entries, notebook, currentDay.toEpochDay(), openEditor)
                }
                composable(
                    "editor/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.LongType }),
                ) { entry ->
                    val id = entry.arguments?.getLong("id")?.takeIf { it > 0 }
                    EditorScreen(id, entries.orEmpty(), notebook, closeEditor) {
                        navigator.popBackStack()
                        navigator.openTab(Tab.NOTEBOOK)
                    }
                }
            }
        }
    }
}

package com.example.expensecalculator.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.example.expensecalculator.ui.assistant.AssistantScreen
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.expensecalculator.ui.MainViewModel
import com.example.expensecalculator.ui.books.ShareScreen
import com.example.expensecalculator.ui.budget.BudgetScreen
import com.example.expensecalculator.ui.categories.CategoriesScreen
import com.example.expensecalculator.ui.edit.AddEditScreen
import com.example.expensecalculator.ui.home.HomeScreen
import com.example.expensecalculator.ui.recurring.RecurringScreen
import com.example.expensecalculator.ui.settings.SettingsScreen
import com.example.expensecalculator.ui.split.BalancesScreen
import com.example.expensecalculator.ui.stats.StatsScreen
import com.example.expensecalculator.ui.tasks.TasksScreen
import com.example.expensecalculator.ui.transactions.TransactionsScreen
import kotlinx.coroutines.launch
import com.example.expensecalculator.util.msg

object Routes {
    const val HOME = "home"
    const val TXS = "transactions"
    const val STATS = "stats"
    const val MORE = "more"
    const val EDIT = "edit?id={id}"
    const val SHARE = "share"
    const val BUDGETS = "budgets"
    const val RECURRING = "recurring"
    const val CATEGORIES = "categories"
    const val BALANCES = "balances"
    const val ASSISTANT = "assistant"
    const val TASKS = "tasks"
    fun edit(id: String? = null) = if (id == null) "edit" else "edit?id=$id"
}

private val tabs = listOf(
    NavTab(Routes.HOME, msg("Home"), Icons.Outlined.Home, Icons.Filled.Home),
    NavTab(Routes.TXS, msg("Activity"), Icons.AutoMirrored.Outlined.ReceiptLong, Icons.AutoMirrored.Filled.ReceiptLong),
    NavTab(Routes.STATS, msg("Insights"), Icons.Outlined.Insights, Icons.Filled.Insights),
    NavTab(Routes.MORE, msg("More"), Icons.Outlined.GridView, Icons.Filled.GridView),
)

@Composable
fun AppNav(vm: MainViewModel, openAddRequest: Boolean, onOpenAddHandled: () -> Unit) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val book by vm.currentBook.collectAsStateWithLifecycle()
    val me by vm.user.collectAsStateWithLifecycle()
    val isTab = tabs.any { it.route == route }

    LaunchedEffect(Unit) {
        vm.messages.collect { m ->
            launch {
                val r = snackbar.showSnackbar(
                    m.text, m.actionLabel,
                    duration = if (m.action != null) SnackbarDuration.Long else SnackbarDuration.Short,
                )
                if (r == SnackbarResult.ActionPerformed) m.action?.invoke()
            }
        }
    }
    LaunchedEffect(openAddRequest, book) {
        if (openAddRequest && book != null) {
            nav.navigate(Routes.edit())
            onOpenAddHandled()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            AnimatedVisibility(
                visible = isTab,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                FloatingBottomBar(
                    tabs = tabs,
                    currentRoute = route,
                    onSelect = { nav.switchTab(it) },
                    onAdd = { nav.navigate(Routes.edit()) },
                    addEnabled = book?.canAddAnything(me?.uid) == true,
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding())) {
            NavHost(nav, startDestination = Routes.HOME) {
                composable(Routes.HOME) {
                    Wrap {
                        HomeScreen(
                            vm,
                            onOpenTx = { nav.navigate(Routes.edit(it)) },
                            onSeeAll = { nav.switchTab(Routes.TXS) },
                            onShare = { nav.navigate(Routes.SHARE) },
                            onBudgets = { nav.navigate(Routes.BUDGETS) },
                            onAdd = { nav.navigate(Routes.edit()) },
                            onBalances = { nav.navigate(Routes.BALANCES) },
                            onAssistant = { nav.navigate(Routes.ASSISTANT) },
                            onTasks = { nav.navigate(Routes.TASKS) },
                        )
                    }
                }
                composable(Routes.TXS) { Wrap { TransactionsScreen(vm) { nav.navigate(Routes.edit(it)) } } }
                composable(Routes.STATS) { Wrap { StatsScreen(vm) } }
                composable(Routes.MORE) {
                    Wrap {
                        SettingsScreen(
                            vm,
                            onShare = { nav.navigate(Routes.SHARE) },
                            onBudgets = { nav.navigate(Routes.BUDGETS) },
                            onRecurring = { nav.navigate(Routes.RECURRING) },
                            onCategories = { nav.navigate(Routes.CATEGORIES) },
                            onAssistant = { nav.navigate(Routes.ASSISTANT) },
                            onTasks = { nav.navigate(Routes.TASKS) },
                        )
                    }
                }
                composable(
                    Routes.EDIT,
                    arguments = listOf(navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null }),
                    enterTransition = { slideInVertically { it / 3 } + fadeIn() },
                    exitTransition = { fadeOut() },
                    popExitTransition = { slideOutVertically { it / 3 } + fadeOut() },
                ) { entry ->
                    Wrap { AddEditScreen(vm, entry.arguments?.getString("id")) { nav.popBackStack() } }
                }
                composable(Routes.SHARE) { Wrap { ShareScreen(vm) { nav.popBackStack() } } }
                composable(Routes.BUDGETS) { Wrap { BudgetScreen(vm) { nav.popBackStack() } } }
                composable(Routes.RECURRING) { Wrap { RecurringScreen(vm) { nav.popBackStack() } } }
                composable(Routes.BALANCES) {
                    Wrap { BalancesScreen(vm, onBack = { nav.popBackStack() }, onOpenTx = { nav.navigate(Routes.edit(it)) }) }
                }
                composable(Routes.ASSISTANT) {
                    Wrap {
                        AssistantScreen(vm, onBack = { nav.popBackStack() }, onReviewDraft = { nav.navigate(Routes.edit()) })
                    }
                }
                composable(Routes.TASKS) { Wrap { TasksScreen(vm) { nav.popBackStack() } } }
                composable(Routes.CATEGORIES) { Wrap { CategoriesScreen(vm) { nav.popBackStack() } } }
            }
        }
    }
}

private fun NavHostController.switchTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** TopAppBar already pads for the status bar, and Home draws its gradient behind it. */
@Composable
private fun Wrap(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize()) { content() }

package vn.vithe.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

class MainActivity : ComponentActivity() {
    private val askNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { ViTheTheme { ViTheNavHost() } }
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Tổng quan", Icons.Default.CreditCard),
    Tab("transactions", "Giao dịch", Icons.Default.Receipt),
    Tab("settings", "Cài đặt", Icons.Default.Settings),
)

private fun NavHostController.openTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
fun ViTheNavHost(vm: AppViewModel = viewModel()) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (tabs.any { it.route == route }) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = { nav.openTab(tab.route) },
                            icon = { Icon(tab.icon, null) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { pad ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(pad).consumeWindowInsets(pad)) {
            composable("home") {
                DashboardScreen(
                    vm,
                    onOpenCard = { nav.navigate("card/$it") },
                    onAddCard = { nav.navigate("cardEdit/0") },
                    onOpenReview = { nav.openTab("transactions") },
                )
            }
            composable("transactions") {
                TransactionsScreen(vm, onOpenTx = { nav.navigate("tx/$it") }, onAddTx = { nav.navigate("tx/0") })
            }
            composable("settings") {
                SettingsScreen(vm, onOpenTx = { nav.navigate("tx/$it") })
            }
            composable("card/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                CardDetailScreen(
                    vm,
                    cardId = entry.arguments?.getLong("id") ?: 0L,
                    onBack = { nav.popBackStack() },
                    onEdit = { nav.navigate("cardEdit/$it") },
                    onAddTx = { nav.navigate("tx/0?cardId=$it") },
                    onOpenTx = { nav.navigate("tx/$it") },
                )
            }
            composable("cardEdit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                CardEditScreen(vm, cardId = entry.arguments?.getLong("id") ?: 0L, onDone = { nav.popBackStack() })
            }
            composable(
                "tx/{id}?cardId={cardId}",
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType },
                    navArgument("cardId") { type = NavType.LongType; defaultValue = 0L },
                ),
            ) { entry ->
                TransactionEditScreen(
                    vm,
                    txId = entry.arguments?.getLong("id") ?: 0L,
                    presetCardId = entry.arguments?.getLong("cardId")?.takeIf { it != 0L },
                    onDone = { nav.popBackStack() },
                )
            }
        }
    }
}

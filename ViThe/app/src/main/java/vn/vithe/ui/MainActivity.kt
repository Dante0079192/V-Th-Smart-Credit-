package vn.vithe.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.fragment.app.FragmentActivity
import vn.vithe.ViTheApp
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import vn.vithe.reminder.Reminders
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

class MainActivity : FragmentActivity() {
    private val prefs by lazy { (application as ViTheApp).prefs }

    /** Trạng thái khoá nằm ở AppLock (cấp tiến trình) để xoay màn hình / mở màn hình trong máy gập không khoá lại. */
    private val locked get() = AppLock.locked
    private var unlocking = false

    private val askNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** Giao dịch cần mở khi người dùng bấm thông báo "Đã ghi nhận". */
    private val openTxId = mutableStateOf<Long?>(null)

    private fun readIntent(intent: Intent?) {
        intent?.getLongExtra(Reminders.EXTRA_OPEN_TX, 0L)?.takeIf { it != 0L }?.let { openTxId.value = it }
    }

    override fun onStart() {
        super.onStart()
        // Bật khoá thì ẩn nội dung trong màn hình đa nhiệm (vẫn chụp màn hình được)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(!prefs.appLock.value)
        val leftAt = AppLock.leftAt
        if (AppLock.consumeExternal()) return
        if (prefs.appLock.value && leftAt > 0 && System.currentTimeMillis() - leftAt >= prefs.lockTimeoutSec.value * 1000L) {
            locked.value = true
        }
        AppLock.leftAt = 0
    }

    override fun onStop() {
        super.onStop()
        // Đổi cấu hình (xoay, gập / mở máy) không phải là rời app
        if (!unlocking && !isChangingConfigurations) AppLock.leftAt = System.currentTimeMillis()
    }

    private fun unlock() {
        if (unlocking) return
        if (!AppLock.canAuthenticate(this)) {
            // Đã gỡ hết vân tay / mã khoá máy: không còn cách xác thực, mở luôn
            locked.value = false
            return
        }
        unlocking = true
        AppLock.authenticate(
            this, "Mở khoá Ví Thẻ",
            onSuccess = { unlocking = false; AppLock.leftAt = 0; locked.value = false },
            onError = { unlocking = false },
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        readIntent(intent)
        AppLock.onProcessStart(prefs.appLock.value)
        setContent {
            ViTheTheme {
                ViTheNavHost(openTxId = openTxId.value, onOpenedTx = { openTxId.value = null })
                if (locked.value) {
                    BackHandler { moveTaskToBack(true) }
                    LockScreen(onUnlock = ::unlock)
                }
            }
        }
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "Tổng quan", Icons.Default.Dashboard),
    Tab("cards", "Thẻ", Icons.Default.CreditCard),
    Tab("transactions", "Giao dịch", Icons.Default.Receipt),
    Tab("debts", "Sổ nợ", Icons.Default.Handshake),
    Tab("settings", "Cài đặt", Icons.Default.Settings),
)

private fun NavHostController.openTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
fun ViTheNavHost(openTxId: Long? = null, onOpenedTx: () -> Unit = {}, vm: AppViewModel = viewModel()) {
    val nav = rememberNavController()
    LaunchedEffect(openTxId) {
        if (openTxId != null) {
            nav.navigate("tx/$openTxId")
            onOpenedTx()
        }
    }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val wide = isWide()
    val onTab = tabs.any { it.route == route }
    val ledger by vm.ledger.collectAsStateWithLifecycle()
    val openDebts = ledger.open.size
    // Màn hình rộng: mở thẻ / giao dịch ngay trong khung bên phải của tab
    val openCard: (Long) -> Unit = { id ->
        if (wide) { vm.selectedCardId.value = id; nav.openTab("cards") } else nav.navigate("card/$id")
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (onTab && !wide) {
                NavigationBar {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = { nav.openTab(tab.route) },
                            icon = { TabIcon(tab, openDebts) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { pad ->
        Row(Modifier.padding(pad).consumeWindowInsets(pad)) {
        if (onTab && wide) {
            NavigationRail {
                Spacer(Modifier.weight(1f))
                tabs.forEach { tab ->
                    NavigationRailItem(
                        selected = route == tab.route,
                        onClick = { nav.openTab(tab.route) },
                        icon = { TabIcon(tab, openDebts) },
                        label = { Text(tab.label) },
                    )
                }
                Spacer(Modifier.weight(1f))
            }
        }
        NavHost(nav, startDestination = "home", modifier = Modifier.weight(1f)) {
            composable("home") {
                DashboardScreen(
                    vm,
                    onOpenCard = openCard,
                    onOpenCards = { nav.openTab("cards") },
                    onOpenReview = { nav.openTab("transactions") },
                    onOpenSettings = { nav.openTab("settings") },
                    onOpenNotifications = { nav.navigate("notifications") },
                    onOpenTx = { nav.navigate("tx/$it") },
                    onOpenDebts = { nav.openTab("debts") },
                    onOpenPlan = { nav.navigate("plan") },
                )
            }
            composable("cards") {
                CardsScreen(
                    vm,
                    onOpenCard = openCard,
                    onAddCard = { nav.navigate("cardEdit/0") },
                    onEdit = { nav.navigate("cardEdit/$it") },
                    onAddTx = { nav.navigate("tx/0?cardId=$it") },
                    onOpenTx = { nav.navigate("tx/$it") },
                    onEditRewards = { nav.navigate("rewards/$it") },
                )
            }
            composable("transactions") {
                TransactionsScreen(vm, onOpenTx = { nav.navigate("tx/$it") }, onAddTx = { nav.navigate("tx/0") }, onOpenDebts = { nav.openTab("debts") }, onImport = { nav.navigate("import") }, onOpenInstallment = { nav.navigate("installment/$it") })
            }
            composable("settings") {
                SettingsScreen(vm, onOpenAdvanced = { nav.navigate("advanced") }, onOpenDebts = { nav.openTab("debts") })
            }
            composable("debts") {
                DebtScreen(vm, onBack = null, onOpenTx = { nav.navigate("tx/$it") }, onPickTxs = { nav.navigate("debtPick") })
            }
            composable("import") { ImportScreen(vm, onBack = { nav.popBackStack() }) }
            composable("plan") { PlanScreen(vm, onBack = { nav.popBackStack() }, onOpenCard = openCard) }
            composable("debtPick") { DebtPickScreen(vm, onBack = { nav.popBackStack() }) }
            composable("notifications") {
                NotificationsScreen(vm, onBack = { nav.popBackStack() }, onOpenCard = { nav.navigate("card/$it") }, onOpenTx = { nav.navigate("tx/$it") })
            }
            composable("advanced") {
                AdvancedScreen(
                    vm,
                    onBack = { nav.popBackStack() },
                    onOpenTx = { nav.navigate("tx/$it") },
                    onOpenRules = { nav.navigate("rules") },
                )
            }
            composable("rules") {
                RulesScreen(vm, onBack = { nav.popBackStack() }, onOpenRule = { nav.navigate("rule/$it") })
            }
            composable("rule/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                RuleEditScreen(vm, ruleId = entry.arguments?.getLong("id") ?: 0L, onDone = { nav.popBackStack() })
            }
            composable("card/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                CardDetailScreen(
                    vm,
                    cardId = entry.arguments?.getLong("id") ?: 0L,
                    onBack = { nav.popBackStack() },
                    onEdit = { nav.navigate("cardEdit/$it") },
                    onAddTx = { nav.navigate("tx/0?cardId=$it") },
                    onOpenTx = { nav.navigate("tx/$it") },
                    onEditRewards = { nav.navigate("rewards/$it") },
                )
            }
            composable("rewards/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                RewardEditScreen(vm, cardId = entry.arguments?.getLong("id") ?: 0L, onDone = { nav.popBackStack() })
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
                    onOpenInstallment = { nav.navigate("installment/$it") },
                )
            }
            composable("installment/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                InstallmentScreen(vm, entry.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
            }
        }
        }
    }
}

/** Tab Sổ nợ có số khoản chưa trả. */
@Composable
private fun TabIcon(tab: Tab, openDebts: Int) {
    if (tab.route == "debts" && openDebts > 0) {
        androidx.compose.material3.BadgedBox(badge = { androidx.compose.material3.Badge { Text("$openDebts") } }) { Icon(tab.icon, null) }
    } else Icon(tab.icon, null)
}

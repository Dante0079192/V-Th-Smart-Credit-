@file:OptIn(ExperimentalMaterial3Api::class)

package vn.vithe.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import vn.vithe.data.AppNotificationEntity
import vn.vithe.data.AppNotificationKind

/** Chuông trên thanh tiêu đề: bấm mở bảng thông báo ngay tại chỗ, không chuyển màn hình. */
@Composable
fun NotificationBell(vm: AppViewModel, onOpenAll: () -> Unit, onOpenCard: (Long) -> Unit, onOpenTx: (Long) -> Unit) {
    val items by vm.notifications.collectAsStateWithLifecycle()
    val unread = items.count { !it.read }
    var open by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf(AppNotificationKind.TRANSACTION) }
    Box {
        IconButton(onClick = { open = true }) {
            BadgedBox(badge = { if (unread > 0) Badge { Text(if (unread > 99) "99+" else "$unread") } }) {
                Icon(Icons.Default.Notifications, "Thông báo")
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.width(360.dp)) {
            val list = items.filter { it.kind == kind }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Thông báo", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(enabled = list.any { !it.read }, onClick = { vm.markAllNotificationsRead(kind) }) { Icon(Icons.Default.DoneAll, "Đọc hết") }
                IconButton(enabled = list.isNotEmpty(), onClick = { vm.clearNotifications(kind) }) { Icon(Icons.Default.DeleteSweep, "Xoá hết") }
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                AppNotificationKind.entries.forEachIndexed { i, k ->
                    val n = items.count { it.kind == k && !it.read }
                    SegmentedButton(
                        selected = kind == k, onClick = { kind = k },
                        shape = SegmentedButtonDefaults.itemShape(i, AppNotificationKind.entries.size),
                    colors = SegmentedButtonDefaults.colors(inactiveContainerColor = androidx.compose.ui.graphics.Color.Transparent)) { Text(if (n > 0) "${k.label} ($n)" else k.label, maxLines = 1) }
                }
            }
            if (list.isEmpty()) {
                Text(
                    if (kind == AppNotificationKind.REMINDER) "Chưa có nhắc lịch nào" else "Chưa có biến động nào",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(24.dp),
                )
            }
            list.take(PREVIEW).forEach { n ->
                NotificationRow(n) {
                    open = false
                    vm.markNotificationRead(n.id)
                    n.txId?.let(onOpenTx) ?: n.cardId?.let(onOpenCard)
                }
            }
            HorizontalDivider()
            TextButton(onClick = { open = false; onOpenAll() }, modifier = Modifier.fillMaxWidth()) {
                Text(if (list.size > PREVIEW) "Xem tất cả (${list.size})" else "Xem tất cả")
            }
        }
    }
}

private const val PREVIEW = 15

@Composable
fun NotificationsScreen(vm: AppViewModel, onBack: () -> Unit, onOpenCard: (Long) -> Unit, onOpenTx: (Long) -> Unit) {
    val items by vm.notifications.collectAsStateWithLifecycle()
    val kinds = AppNotificationKind.entries
    val pager = rememberPagerState(pageCount = { kinds.size })
    val scope = rememberCoroutineScope()
    val kind = kinds[pager.currentPage]
    val current = items.filter { it.kind == kind }
    var confirmClear by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("Thông báo") },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } },
                    actions = {
                        IconButton(enabled = current.any { !it.read }, onClick = { vm.markAllNotificationsRead(kind) }) {
                            Icon(Icons.Default.DoneAll, "Đọc hết")
                        }
                        IconButton(enabled = current.isNotEmpty(), onClick = { confirmClear = true }) {
                            Icon(Icons.Default.DeleteSweep, "Xoá hết")
                        }
                    },
                )
                PrimaryTabRow(selectedTabIndex = pager.currentPage) {
                    kinds.forEachIndexed { i, k ->
                        val unread = items.count { it.kind == k && !it.read }
                        Tab(
                            selected = pager.currentPage == i,
                            onClick = { scope.launch { pager.animateScrollToPage(i) } },
                            text = { Text(if (unread > 0) "${k.label} ($unread)" else k.label, maxLines = 1) },
                        )
                    }
                }
            }
        },
    ) { pad ->
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
            val list = items.filter { it.kind == kinds[page] }
            if (list.isEmpty()) {
                EmptyPane(
                    if (kinds[page] == AppNotificationKind.REMINDER) Icons.Default.Event else Icons.Default.Payments,
                    if (kinds[page] == AppNotificationKind.REMINDER) "Chưa có nhắc lịch nào" else "Chưa có biến động nào",
                    Modifier.padding(pad),
                )
                return@HorizontalPager
            }
            // Lấp đầy chiều cao để danh sách bắt đầu từ trên, không bị căn giữa
            LazyColumn(
                modifier = Modifier.fillMaxSize().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 720.dp),
                contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 24.dp),
            ) {
                items(list, key = { it.id }) { n ->
                    NotificationRow(n) {
                        vm.markNotificationRead(n.id)
                        val tx = n.txId
                        val card = n.cardId
                        when {
                            tx != null -> onOpenTx(tx)
                            card != null -> onOpenCard(card)
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Xoá thông báo?") },
            text = { Text("Xoá toàn bộ mục ${kind.label}. Giao dịch và thẻ không bị ảnh hưởng.") },
            confirmButton = { TextButton(onClick = { vm.clearNotifications(kind); confirmClear = false }) { Text("Xoá hết") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Huỷ") } },
        )
    }
}

@Composable
private fun NotificationRow(n: AppNotificationEntity, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.Top) {
        // Chấm tròn và chữ đậm cùng báo chưa đọc, không chỉ dựa vào màu
        Box(Modifier.padding(top = 6.dp).size(8.dp).background(if (n.read) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.primary, CircleShape))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(n.title, fontWeight = if (n.read) FontWeight.Normal else FontWeight.SemiBold)
            Text(n.text, style = MaterialTheme.typography.bodySmall)
            Text(Format.dateTime(n.time), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@file:OptIn(ExperimentalMaterial3Api::class)

package vn.vithe.ui

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.coroutines.launch

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vn.vithe.data.NotificationLogEntity
import vn.vithe.parser.NotificationParser
import vn.vithe.reminder.Reminders

@Composable
fun SettingsScreen(vm: AppViewModel, onOpenAdvanced: () -> Unit, onOpenDebts: () -> Unit = {}) {
    val debtor by vm.debtorName.collectAsStateWithLifecycle()
    val askDebt by vm.askDebt.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val logs by vm.logs.collectAsStateWithLifecycle()
    val notifyRecorded by vm.notifyRecorded.collectAsStateWithLifecycle()
    val renewal by vm.renewalReminder.collectAsStateWithLifecycle()
    val leadDays by vm.renewalLeadDays.collectAsStateWithLifecycle()
    var listenerEnabled by remember { mutableStateOf(false) }

    // Kiểm tra lại mỗi khi quay về app (sau khi bật quyền trong Cài đặt hệ thống)
    LifecycleResumeEffect(Unit) {
        listenerEnabled = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
        onPauseOrDispose { }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Cài đặt") }) }) { pad ->
        // Các khối cài đặt; màn hình rộng (màn trong máy gập) chia hai cột cuộn riêng
        val blocks = buildList<@Composable () -> Unit> {
            add { ListenerCard(listenerEnabled) }
            add { SecurityCard(vm) }
            add { BackupCard(vm) }
            add { ReceiptStorageCard(vm) }
            add {
                Card(Modifier.fillMaxWidth(), colors = surfaceCard()) {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        val nudge by vm.nudge.collectAsStateWithLifecycle()
                        SettingSwitch(
                            "Gợi ý thẻ tốt hơn sau khi quẹt",
                            "Nếu thẻ khác được nhiều ưu đãi hơn cho khoản vừa quẹt, thông báo ghi thêm \"Lần sau quẹt thẻ X được thêm ≈ Y\". Không nhắc khi thẻ vừa quẹt đang gom chi tiêu để miễn phí thường niên.",
                            nudge, vm::setNudge,
                        )
                        SettingSwitch(
                            "Báo khi ghi nhận giao dịch",
                            "Ví Thẻ hiện thông báo mỗi khi tự ghi nhận một khoản tiền ra / vào từ ngân hàng. Bấm vào thông báo để sửa nếu đọc sai.",
                            notifyRecorded, vm::setNotifyRecorded,
                        )
                    }
                }
            }
            add {
                Card(Modifier.fillMaxWidth(), colors = surfaceCard()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Nhắc thanh toán", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "App tự kiểm tra mỗi sáng và nhắc khi còn 7, 3, 1 ngày, đúng hạn, hoặc khi đã quá hạn.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = {
                            Reminders.runNow(context)
                            Toast.makeText(context, "Đã kiểm tra, nếu có thẻ sắp đến hạn bạn sẽ thấy thông báo", Toast.LENGTH_SHORT).show()
                        }) { Text("Kiểm tra nhắc nhở ngay") }
                    }
                }
            }
            add {
                Card(Modifier.fillMaxWidth(), colors = surfaceCard()) {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        SettingSwitch(
                            "Nhắc gia hạn thẻ và phí thường niên",
                            "Nhắc khi thẻ sắp hết hạn và trước tháng ngân hàng thu phí thường niên (nhập trong phần sửa thẻ).",
                            renewal, vm::setRenewalReminder,
                        )
                        if (renewal) {
                            Text(
                                "Nhắc trước", style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 6.dp),
                            )
                            val options = listOf(30, 15, 7)
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                                options.forEachIndexed { i, d ->
                                    SegmentedButton(
                                        selected = leadDays == d,
                                        onClick = { vm.setRenewalLeadDays(d) },
                                        shape = SegmentedButtonDefaults.itemShape(i, options.size),
                                    colors = SegmentedButtonDefaults.colors(inactiveContainerColor = androidx.compose.ui.graphics.Color.Transparent)) { Text("$d ngày") }
                                }
                            }
                        }
                    }
                }
            }
            add {
                Card(Modifier.fillMaxWidth(), colors = surfaceCard()) {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        Text("Sổ nợ", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                        var nameText by remember(debtor) { mutableStateOf(debtor) }
                        androidx.compose.material3.OutlinedTextField(
                            nameText, { nameText = it.take(20) },
                            label = { Text("Người dùng chung thẻ") },
                            singleLine = true,
                            trailingIcon = {
                                if (nameText.trim() != debtor && nameText.isNotBlank()) {
                                    androidx.compose.material3.TextButton(onClick = { vm.setDebtorName(nameText) }) { Text("Lưu") }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        )
                        SettingSwitch(
                            "Hỏi ghi nợ khi có giao dịch",
                            "Thông báo khoản chi có nút \"Ghi nợ $debtor\". Khi có tiền thanh toán vào thẻ lúc $debtor còn nợ, app hỏi có cấn trừ không.",
                            askDebt, vm::setAskDebt,
                        )
                        ListItem(
                            headlineContent = { Text("Mở sổ nợ") },
                            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                            modifier = Modifier.clickable(onClick = onOpenDebts),
                        colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent))
                    }
                }
            }
            add {
                Card(Modifier.fillMaxWidth().clickable(onClick = onOpenAdvanced), colors = surfaceCard()) {
                    ListItem(
                        headlineContent = { Text("Nâng cao") },
                        supportingContent = { Text("Mẫu thông báo tự tạo · Nhật ký thông báo (${logs.size}) · Thử bộ đọc") },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                    colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent))
                }
            }
        }
        if (isWide()) {
            val left = (blocks.size + 1) / 2
            Row(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
                listOf(blocks.take(left), blocks.drop(left)).forEachIndexed { i, col ->
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState())
                            .padding(start = if (i == 0) 24.dp else 12.dp, end = if (i == 0) 12.dp else 24.dp, top = 8.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) { col.forEach { it() } }
                }
            }
        } else {
            LazyColumn(
            modifier = Modifier.readableWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
                items(blocks.size) { blocks[it]() }
            }
        }
    }
}

@Composable
private fun SettingSwitch(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(description, style = MaterialTheme.typography.bodySmall) },
        trailingContent = { Switch(checked, onChange) },
        modifier = Modifier.clickable { onChange(!checked) },
    colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent))
}

/** Nhật ký thông báo và ô thử bộ đọc, dùng khi cần kiểm tra app đọc sai / bỏ sót. */
@Composable
fun AdvancedScreen(vm: AppViewModel, onBack: () -> Unit, onOpenTx: (Long) -> Unit, onOpenRules: () -> Unit) {
    val context = LocalContext.current
    val logs by vm.logs.collectAsStateWithLifecycle()
    val rules by vm.rules.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Nâng cao") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } },
            )
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.readableWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Card(Modifier.fillMaxWidth().clickable(onClick = onOpenRules), colors = surfaceCard()) {
                    ListItem(
                        headlineContent = { Text("Mẫu thông báo tự tạo (${rules.size})") },
                        supportingContent = { Text("Dạy app đọc thông báo / email của ngân hàng chưa được hỗ trợ") },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                    colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent))
                }
            }
            item { ParserTestCard() }
            item {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Nhật ký thông báo ngân hàng", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (logs.isNotEmpty()) TextButton(onClick = { vm.clearLogs() }) { Text("Xoá") }
                    }
                    Text(
                        "Các thông báo app bắt được từ app ngân hàng. Nếu một giao dịch bị đọc sai hoặc bị bỏ sót, hãy sao chép nội dung ở đây để cải thiện bộ đọc.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            if (logs.isEmpty()) item { Text("Chưa có thông báo nào.") }
            items(logs, key = { it.id }) { log ->
                LogItem(
                    log,
                    onOpenTx = onOpenTx,
                    onCreate = {
                        vm.createFromLog(log) { ok ->
                            Toast.makeText(
                                context,
                                if (ok) "Đã tạo giao dịch, vào tab Giao dịch để xác nhận" else "Không đọc được số tiền trong thông báo này",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ListenerCard(enabled: Boolean) {
    val context = LocalContext.current
    Card(Modifier.fillMaxWidth(), colors = surfaceCard()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (enabled) Icons.Default.CheckCircle else Icons.Default.Warning, null,
                    tint = if (enabled) PositiveGreen else MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (enabled) "Đang đọc thông báo ngân hàng" else "Chưa bật đọc thông báo",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Hỗ trợ: MB Bank, Techcombank, VPBank, HSBC (thông báo app) và UOB (thông báo email trong Outlook, Gmail, Samsung Email). Dữ liệu chỉ lưu trên điện thoại của bạn.",
                style = MaterialTheme.typography.bodySmall,
            )
            if (!enabled) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Nếu Android báo \"Restricted setting\" (cài đặt bị hạn chế): bấm \"Mở thông tin ứng dụng\", " +
                        "bấm menu ⋮ ở góc phải và chọn \"Allow restricted settings\", rồi bật lại.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    AppLock.allowExternal()
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }) { Text("Bật quyền đọc thông báo") }
                OutlinedButton(onClick = {
                    AppLock.allowExternal()
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    )
                }) { Text("Mở thông tin ứng dụng") }
            }
        }
    }
}

/** Dán thử nội dung một thông báo để xem app đọc ra gì. */
@Composable
private fun ParserTestCard() {
    var input by rememberSaveable { mutableStateOf("") }
    val parsed = remember(input) { if (input.isBlank()) null else NotificationParser.parse(input) }
    Card(Modifier.fillMaxWidth(), colors = surfaceCard()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Thử bộ đọc thông báo", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                input, { input = it },
                label = { Text("Dán nội dung thông báo vào đây") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            when {
                input.isBlank() -> {}
                parsed == null -> Text("Không tìm thấy số tiền giao dịch.", color = MaterialTheme.colorScheme.error)
                else -> Column {
                    Text("Loại: ${parsed.type.label}", fontWeight = FontWeight.SemiBold)
                    Text("Số tiền: ${Format.money(parsed.amount)}")
                    Text("4 số cuối: ${parsed.last4 ?: "không thấy"}")
                    Text("Nơi giao dịch: ${parsed.merchant ?: "không thấy"}")
                    Text("Thẻ tín dụng: ${if (parsed.isCreditCard) "có" else "không rõ"}")
                }
            }
        }
    }
}

@Composable
private fun LogItem(log: NotificationLogEntity, onOpenTx: (Long) -> Unit, onCreate: () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = surfaceCard()) {
        Column(Modifier.padding(12.dp)) {
            Text(
                "${log.bank.label} · ${log.appName} · ${Format.dateTime(log.time)}",
                style = MaterialTheme.typography.labelMedium,
            )
            Text(log.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
            Spacer(Modifier.height(4.dp))
            SelectionContainer { Text(log.text, style = MaterialTheme.typography.bodySmall) }
            val txId = log.savedTxId
            if (txId != null) {
                TextButton(onClick = { onOpenTx(txId) }) { Text("✓ Đã lưu giao dịch, xem") }
            } else {
                TextButton(onClick = onCreate) { Text("Tạo giao dịch từ thông báo này") }
            }
        }
    }
}

/** Dung lượng ảnh hoá đơn và dọn ảnh cũ. */
@Composable
private fun ReceiptStorageCard(vm: AppViewModel) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var usage by remember { mutableStateOf<Pair<Long, Int>?>(null) }
    var refresh by remember { mutableStateOf(0) }
    var confirm by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(refresh) { usage = vm.receiptUsage() }
    val (bytes, count) = usage ?: (0L to 0)
    Card(Modifier.fillMaxWidth(), colors = surfaceCard()) {
        Column(Modifier.padding(16.dp)) {
            Text("Ảnh hoá đơn", style = MaterialTheme.typography.titleMedium)
            Text(
                if (usage == null) "Đang tính…" else "$count ảnh · " + "%.1f MB".format(bytes / 1_048_576.0).replace('.', ',') + " · có trong bản sao lưu",
                style = MaterialTheme.typography.bodySmall,
            )
            if (count > 0) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { confirm = true }) { Text("Xoá ảnh của giao dịch cũ hơn 12 tháng") }
            }
        }
    }
    if (confirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Xoá ảnh hoá đơn cũ?") },
            text = { Text("Xoá ảnh của các giao dịch cũ hơn 12 tháng. Giao dịch vẫn giữ nguyên, chỉ mất ảnh. Không hoàn tác được (trừ khi khôi phục bản sao lưu cũ).") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    confirm = false
                    scope.launch {
                        val n = vm.deleteOldReceipts(12)
                        Toast.makeText(context, "Đã xoá $n ảnh", Toast.LENGTH_SHORT).show()
                        refresh++
                    }
                }) { Text("Xoá", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirm = false }) { Text("Huỷ") } },
        )
    }
}

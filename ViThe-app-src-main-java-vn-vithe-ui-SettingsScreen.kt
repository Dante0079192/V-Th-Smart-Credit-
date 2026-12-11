@file:OptIn(ExperimentalMaterial3Api::class)

package vn.vithe.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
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
fun SettingsScreen(vm: AppViewModel, onOpenTx: (Long) -> Unit) {
    val context = LocalContext.current
    val logs by vm.logs.collectAsStateWithLifecycle()
    var listenerEnabled by remember { mutableStateOf(false) }

    // Kiểm tra lại mỗi khi quay về app (sau khi bật quyền trong Cài đặt hệ thống)
    LifecycleResumeEffect(Unit) {
        listenerEnabled = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
        onPauseOrDispose { }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Cài đặt") }) }) { pad ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { ListenerCard(listenerEnabled) }
            item { ParserTestCard() }
            item {
                Card(Modifier.fillMaxWidth()) {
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
    Card(Modifier.fillMaxWidth()) {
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
                "Hỗ trợ: MB Bank, Techcombank, UOB, VPBank, HSBC. Dữ liệu chỉ lưu trên điện thoại của bạn.",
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
                    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }) { Text("Bật quyền đọc thông báo") }
                OutlinedButton(onClick = {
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
    Card(Modifier.fillMaxWidth()) {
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
    Card(Modifier.fillMaxWidth()) {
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

@file:OptIn(ExperimentalMaterial3Api::class)

package vn.vithe.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import vn.vithe.backup.BackupCodec
import vn.vithe.backup.BackupData
import vn.vithe.backup.WrongPasswordException
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Bật / tắt khoá app. Bật hay tắt đều phải xác thực trước. */
@Composable
fun SecurityCard(vm: AppViewModel) {
    val context = LocalContext.current
    val activity = context as FragmentActivity
    val locked by vm.appLock.collectAsStateWithLifecycle()
    val timeout by vm.lockTimeoutSec.collectAsStateWithLifecycle()

    fun toggle(on: Boolean) {
        if (!AppLock.canAuthenticate(context)) {
            Toast.makeText(context, "Máy chưa cài vân tay, khuôn mặt hoặc mã khoá màn hình", Toast.LENGTH_LONG).show()
            return
        }
        AppLock.authenticate(
            activity, if (on) "Bật khoá Ví Thẻ" else "Tắt khoá Ví Thẻ",
            onSuccess = { vm.setAppLock(on) },
        )
    }

    Card(Modifier.fillMaxWidth(), colors = surfaceCard()) {
        Column(Modifier.padding(vertical = 8.dp)) {
            ListItem(
                headlineContent = { Text("Khoá app") },
                supportingContent = {
                    Text(
                        "Mở Ví Thẻ phải xác thực bằng vân tay, khuôn mặt hoặc mã khoá màn hình. Nội dung app cũng được ẩn trong màn hình đa nhiệm.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
                trailingContent = { Switch(locked, ::toggle) },
                modifier = Modifier.clickable { toggle(!locked) },
            colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent))
            if (locked) {
                Text(
                    "Khoá lại khi rời app", style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 6.dp),
                )
                val options = listOf(0 to "Ngay", 60 to "Sau 1 phút", 300 to "Sau 5 phút")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    options.forEachIndexed { i, (sec, label) ->
                        SegmentedButton(
                            selected = timeout == sec,
                            onClick = { vm.setLockTimeoutSec(sec) },
                            shape = SegmentedButtonDefaults.itemShape(i, options.size),
                        colors = SegmentedButtonDefaults.colors(inactiveContainerColor = androidx.compose.ui.graphics.Color.Transparent)) { Text(label, maxLines = 1) }
                    }
                }
            }
        }
    }
}

/** Sao lưu ra file (.vithe) và khôi phục. File có thể lưu vào Google Drive, Tải xuống, USB... */
@Composable
fun BackupCard(vm: AppViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lastBackup by vm.lastBackupAt.collectAsStateWithLifecycle()

    var askExportPassword by remember { mutableStateOf(false) }
    var exportPassword by remember { mutableStateOf<String?>(null) }
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var pendingPassword by remember { mutableStateOf<String?>(null) }
    var askRestorePassword by remember { mutableStateOf(false) }
    var restoreError by remember { mutableStateOf<String?>(null) }
    var confirmRestore by remember { mutableStateOf<BackupData?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    val createFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            runCatching { vm.backup.export(uri, exportPassword) }
                .onSuccess { toast("Đã sao lưu ${it.cards} thẻ, ${it.transactions} giao dịch, ${it.rules} mẫu") }
                .onFailure { toast("Sao lưu thất bại: ${it.message}") }
            exportPassword = null
            busy = false
        }
    }

    /** Đọc thử để xem trước; file lớn (nhiều ảnh hoá đơn) được đọc dần, không nạp cả vào bộ nhớ. */
    fun tryDecode(uri: Uri, password: String?) {
        busy = true
        scope.launch {
            runCatching { vm.backup.preview(uri, password) }
                .onSuccess { askRestorePassword = false; restoreError = null; pendingPassword = password; confirmRestore = it }
                .onFailure {
                    if (it is WrongPasswordException) {
                        restoreError = if (password.isNullOrEmpty()) null else "Sai mật khẩu"
                        askRestorePassword = true
                    } else {
                        askRestorePassword = false
                        toast(it.message ?: "Không đọc được file")
                    }
                }
            busy = false
        }
    }

    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        pendingUri = uri
        tryDecode(uri, null)
    }

    Card(Modifier.fillMaxWidth(), colors = surfaceCard()) {
        Column(Modifier.padding(16.dp)) {
            Text("Sao lưu dữ liệu", style = MaterialTheme.typography.titleMedium)
            val days = if (lastBackup > 0) ChronoUnit.DAYS.between(Format.toLocal(lastBackup).toLocalDate(), LocalDate.now()) else null
            Text(
                when {
                    days == null -> "Chưa sao lưu lần nào. Dữ liệu chỉ nằm trên điện thoại này, mất máy hoặc cài lại là mất."
                    days == 0L -> "Lần sao lưu gần nhất: hôm nay, ${Format.time(lastBackup)}"
                    else -> "Lần sao lưu gần nhất: $days ngày trước (${Format.date(lastBackup)})"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (days == null || days > 30) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Gồm thẻ, ảnh thẻ, giao dịch, mẫu thông báo tự tạo và tuỳ chọn. Nên lưu file vào Google Drive để không mất khi mất máy.",
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !busy, onClick = { askExportPassword = true }) {
                    Icon(Icons.Default.Backup, null); Spacer(Modifier.width(6.dp)); Text("Sao lưu")
                }
                OutlinedButton(enabled = !busy, onClick = { AppLock.allowExternal(); openFile.launch(arrayOf("*/*")) }) {
                    Icon(Icons.Default.Restore, null); Spacer(Modifier.width(6.dp)); Text("Khôi phục")
                }
            }
            Spacer(Modifier.height(16.dp))
            androidx.compose.material3.HorizontalDivider()
            Spacer(Modifier.height(12.dp))
            AutoBackupSection(vm)
        }
    }

    if (askExportPassword) {
        ExportPasswordDialog(
            onDismiss = { askExportPassword = false },
            onConfirm = { password ->
                askExportPassword = false
                exportPassword = password
                AppLock.allowExternal()
                createFile.launch("ViThe-saoluu-${LocalDate.now()}.vithe")
            },
        )
    }

    if (askRestorePassword) {
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askRestorePassword = false },
            title = { Text("Nhập mật khẩu sao lưu") },
            text = {
                OutlinedTextField(
                    password, { password = it },
                    label = { Text("Mật khẩu") },
                    isError = restoreError != null,
                    supportingText = restoreError?.let { { Text(it) } },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
            },
            confirmButton = { TextButton(onClick = { pendingUri?.let { tryDecode(it, password) } }) { Text("Mở") } },
            dismissButton = { TextButton(onClick = { askRestorePassword = false }) { Text("Huỷ") } },
        )
    }

    confirmRestore?.let { data ->
        AlertDialog(
            onDismissRequest = { confirmRestore = null },
            title = { Text("Khôi phục bản sao lưu?") },
            text = {
                Column {
                    Text("Bản sao lưu ngày ${Format.dateTime(data.createdAt)}:", fontWeight = FontWeight.SemiBold)
                    Text("${data.cards.size} thẻ · ${data.transactions.size} giao dịch · ${data.rules.size} mẫu tự tạo")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Toàn bộ thẻ, giao dịch và mẫu hiện có trên máy sẽ bị thay bằng nội dung bản sao lưu.",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = null
                    busy = true
                    scope.launch {
                        runCatching { vm.backup.restore(pendingUri!!, pendingPassword) }
                            .onSuccess { toast("Đã khôi phục ${data.cards.size} thẻ, ${data.transactions.size} giao dịch") }
                            .onFailure { toast("Khôi phục thất bại: ${it.message}") }
                        busy = false
                    }
                }) { Text("Khôi phục") }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = null }) { Text("Huỷ") } },
        )
    }
}

@Composable
private fun ExportPasswordDialog(onDismiss: () -> Unit, onConfirm: (String?) -> Unit) {
    var encrypt by remember { mutableStateOf(true) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val valid = !encrypt || (password.length >= 6 && password == confirm)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sao lưu ra file") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { encrypt = !encrypt }) {
                    Checkbox(encrypt, { encrypt = it })
                    Text("Mã hoá bằng mật khẩu (khuyên dùng)")
                }
                if (encrypt) {
                    OutlinedTextField(
                        password, { password = it }, label = { Text("Mật khẩu (ít nhất 6 ký tự)") },
                        singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    OutlinedTextField(
                        confirm, { confirm = it }, label = { Text("Nhập lại mật khẩu") },
                        isError = confirm.isNotEmpty() && confirm != password,
                        singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    Text(
                        "Quên mật khẩu thì không khôi phục được file này. Hãy ghi nhớ hoặc lưu vào trình quản lý mật khẩu.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Text(
                        "Ai có file cũng đọc được thẻ và giao dịch của bạn. Chỉ nên dùng khi lưu ở nơi an toàn.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = { TextButton(enabled = valid, onClick = { onConfirm(if (encrypt) password else null) }) { Text("Chọn nơi lưu") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Huỷ") } },
    )
}

/** Sao lưu tự động: chọn file trên Google Drive một lần, chọn tần suất, app tự ghi đè file đó. */
@Composable
private fun AutoBackupSection(vm: AppViewModel) {
    val context = LocalContext.current
    val uri by vm.autoBackupUri.collectAsStateWithLifecycle()
    val frequency by vm.autoBackupFrequency.collectAsStateWithLifecycle()
    val last by vm.autoBackupLast.collectAsStateWithLifecycle()
    val encrypted by vm.autoBackupEncrypted.collectAsStateWithLifecycle()
    var askPassword by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf<String?>(null) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { picked: Uri? ->
        if (picked != null) vm.setAutoBackupTarget(picked, password)
        password = null
    }
    val target = remember(uri) { uri?.let { describeTarget(context, Uri.parse(it)) } }

    Text("Sao lưu tự động", style = MaterialTheme.typography.titleSmall)
    if (uri == null) {
        Text(
            "Chọn một file trên Google Drive một lần, app sẽ tự ghi đè file đó theo tần suất bạn chọn. " +
                "Trong màn chọn file: mở menu bên trái → Google Drive → chọn tài khoản Gmail và thư mục → Lưu.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = { askPassword = true }) {
            Icon(Icons.Default.Backup, null); Spacer(Modifier.width(6.dp)); Text("Chọn nơi lưu trên Google Drive")
        }
    } else {
        Text(
            listOfNotNull(target, if (encrypted) "có mật khẩu" else "không mật khẩu").joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        val options = vn.vithe.backup.BackupFrequency.entries
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, f ->
                SegmentedButton(
                    selected = frequency == f,
                    onClick = { vm.setAutoBackupFrequency(f) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                colors = SegmentedButtonDefaults.colors(inactiveContainerColor = androidx.compose.ui.graphics.Color.Transparent)) { Text(f.label.removePrefix("Hằng ").replaceFirstChar { it.uppercase() }, maxLines = 1) }
            }
        }
        Spacer(Modifier.height(6.dp))
        val (time, error) = last
        Text(
            when {
                time == 0L -> "Chưa chạy lần nào."
                error == null -> "Lần gần nhất: ${Format.dateTime(time)} · thành công"
                else -> "Lần gần nhất: ${Format.dateTime(time)} · lỗi: $error"
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                vm.runAutoBackupNow()
                Toast.makeText(context, "Đang sao lưu, kết quả hiện ở dòng trạng thái", Toast.LENGTH_SHORT).show()
            }) { Text("Sao lưu ngay") }
            TextButton(onClick = { askPassword = true }) { Text("Đổi nơi lưu / mật khẩu") }
        }
    }

    if (askPassword) {
        ExportPasswordDialog(
            onDismiss = { askPassword = false },
            onConfirm = { p ->
                askPassword = false
                password = p
                AppLock.allowExternal()
                pick.launch("ViThe-tu-dong.vithe")
            },
        )
    }
}

/** "ViThe-tu-dong.vithe trên Google Drive" từ quyền file đã lưu. */
private fun describeTarget(context: android.content.Context, uri: Uri): String {
    val name = runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: "file sao lưu"
    val where = when {
        uri.authority?.contains("google.android.apps.docs") == true -> "Google Drive"
        uri.authority?.contains("externalstorage") == true || uri.authority?.contains("downloads") == true -> "bộ nhớ máy"
        else -> uri.authority ?: "?"
    }
    return "$name trên $where"
}

@file:OptIn(ExperimentalMaterial3Api::class)

package vn.vithe.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.Statements
import vn.vithe.importer.Ocr
import vn.vithe.importer.PdfPasswordException
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

/**
 * Nhập sao kê (PDF / ảnh) và hoá đơn (chụp / chọn ảnh). Chữ được đọc trên máy; mọi dòng đều được
 * xem lại trước khi lưu, dòng đã có trong app được đánh dấu để không nhập trùng.
 */
@Composable
fun ImportScreen(vm: AppViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cards by vm.cards.collectAsStateWithLifecycle()
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now() }

    var busy by remember { mutableStateOf<String?>(null) }
    var rows by remember { mutableStateOf<List<String>?>(null) }
    // Ảnh hoá đơn vừa đọc, để lưu kèm giao dịch
    var receiptImage by remember { mutableStateOf<Uri?>(null) }
    var isReceipt by remember { mutableStateOf(false) }
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var askPassword by remember { mutableStateOf(false) }
    var passwordError by remember { mutableStateOf(false) }

    fun fail(e: Throwable) {
        busy = null
        Toast.makeText(context, "Không đọc được: ${e.message ?: "lỗi không rõ"}", Toast.LENGTH_LONG).show()
    }

    fun readPdf(uri: Uri, password: String?) {
        busy = "Đang đọc sao kê PDF…"
        scope.launch {
            runCatching { Ocr.rowsFromPdf(context, uri, password) }
                .onSuccess { rows = it; isReceipt = false; busy = null; askPassword = false }
                .onFailure {
                    if (it is PdfPasswordException) { busy = null; passwordError = password != null; askPassword = true } else fail(it)
                }
        }
    }

    fun readImages(uris: List<Uri>, receipt: Boolean) {
        if (uris.isEmpty()) return
        busy = if (receipt) "Đang đọc hoá đơn…" else "Đang đọc ${uris.size} ảnh sao kê…"
        scope.launch {
            runCatching { uris.flatMap { Ocr.rowsFromImage(context, it) } }
                .onSuccess { rows = it; isReceipt = receipt; receiptImage = if (receipt) uris.first() else null; busy = null }
                .onFailure(::fail)
        }
    }

    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) { pdfUri = uri; readPdf(uri, null) }
    }
    val pickStatementImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris -> readImages(uris, false) }
    val pickReceipt = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? -> uri?.let { readImages(listOf(it), true) } }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val takeReceipt = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = cameraUri
        if (ok && uri != null) readImages(listOf(uri), true)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (rows == null) "Nhập sao kê, hoá đơn" else if (isReceipt) "Hoá đơn" else "Sao kê") },
                navigationIcon = {
                    IconButton(onClick = { if (rows != null) rows = null else onBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") }
                },
            )
        },
    ) { pad ->
        val current = rows
        when {
            busy != null -> Column(Modifier.fillMaxSize().padding(pad), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text(busy!!, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            current == null -> SourcePicker(
                Modifier.padding(pad),
                onPdf = { AppLock.allowExternal(); pickPdf.launch(arrayOf("application/pdf")) },
                onStatementImages = { AppLock.allowExternal(); pickStatementImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onCamera = { AppLock.allowExternal(); CardImages.newCameraUri(context).also { cameraUri = it; takeReceipt.launch(it) } },
                onReceiptImage = { AppLock.allowExternal(); pickReceipt.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            )
            isReceipt -> ReceiptReview(vm, current, receiptImage, cards, txs, today, zone, Modifier.padding(pad), onDone = onBack)
            else -> StatementReview(vm, current, cards, txs, today, zone, Modifier.padding(pad), onDone = onBack)
        }
    }

    if (askPassword) {
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askPassword = false },
            title = { Text("Sao kê có mật khẩu") },
            text = {
                Column {
                    Text("Ngân hàng thường đặt mật khẩu là ngày sinh hoặc số giấy tờ (xem trong email gửi sao kê).", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        password, { password = it }, label = { Text("Mật khẩu PDF") }, singleLine = true,
                        isError = passwordError, supportingText = if (passwordError) ({ Text("Sai mật khẩu") }) else null,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                        Text("Máy cần Android 15 trở lên để mở PDF có mật khẩu. Có thể chụp màn hình sao kê rồi chọn \"Ảnh sao kê\".", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = { TextButton(enabled = password.isNotEmpty(), onClick = { pdfUri?.let { readPdf(it, password) } }) { Text("Mở") } },
            dismissButton = { TextButton(onClick = { askPassword = false }) { Text("Huỷ") } },
        )
    }
}

@Composable
private fun SourcePicker(modifier: Modifier, onPdf: () -> Unit, onStatementImages: () -> Unit, onCamera: () -> Unit, onReceiptImage: () -> Unit) {
    LazyColumn(modifier.readableWidth(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { GroupTitle("Sao kê", "đối chiếu, bổ sung giao dịch bị sót") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SourceTile(Icons.Default.PictureAsPdf, "Sao kê PDF", "Từ email ngân hàng", MaterialTheme.colorScheme.error, Modifier.weight(1f), onPdf)
                SourceTile(Icons.Default.Image, "Ảnh sao kê", "Chụp màn hình app", MaterialTheme.colorScheme.primary, Modifier.weight(1f), onStatementImages)
            }
        }
        item { GroupTitle("Hoá đơn", "thêm giao dịch hoặc gắn vào giao dịch đã có") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SourceTile(Icons.Default.PhotoCamera, "Chụp hoá đơn", "Dùng máy ảnh", PositiveGreen, Modifier.weight(1f), onCamera)
                SourceTile(Icons.Default.ReceiptLong, "Ảnh hoá đơn", "Chọn từ thư viện", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f), onReceiptImage)
            }
        }
        item {
            Text(
                "Chữ được đọc ngay trên điện thoại, không gửi đi đâu. Bạn xem lại từng dòng trước khi lưu; dòng đã có trong app được đánh dấu để không nhập trùng.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun SourceTile(icon: ImageVector, title: String, hint: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier, onClick: () -> Unit) {
    Card(modifier.clickable(onClick = onClick), colors = surfaceCard(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            IconCircle(icon, color, 44.dp)
            Spacer(Modifier.height(10.dp))
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun cardLabel(c: CardEntity) = "${c.bank.short} ·${c.last4} · ${c.name}"

@Composable
private fun StatementReview(
    vm: AppViewModel,
    rows: List<String>,
    cards: List<CardEntity>,
    txs: List<TransactionEntity>,
    today: LocalDate,
    zone: ZoneId,
    modifier: Modifier,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val parsed = remember(rows) { Statements.parseStatement(rows, today) }
    var cardId by remember { mutableStateOf(Statements.guessCard(rows, cards)?.id ?: cards.firstOrNull()?.id) }
    // Loại tiền ra / vào người dùng sửa lại cho từng dòng
    val types = remember(parsed) { mutableStateListOf<TxType>().apply { addAll(parsed.map { it.type }) } }
    val lines = remember(parsed, cardId, txs, types.toList()) {
        val withTypes = parsed.mapIndexed { i, l -> l.copy(type = types[i]) }
        cardId?.let { Statements.match(withTypes, txs, it, zone) } ?: withTypes
    }
    val picked = remember(parsed, cardId) { mutableStateListOf<Int>().apply { addAll(lines.indices.filter { lines[it].matchedTxId == null }) } }
    val newCount = lines.count { it.matchedTxId == null }

    LazyColumn(modifier.readableWidth(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            DropdownField("Sao kê của thẻ", cards, cards.firstOrNull { it.id == cardId }, ::cardLabel, { cardId = it.id })
        }
        item {
            Text(
                if (parsed.isEmpty()) "Không tìm thấy dòng giao dịch nào. Thử ảnh rõ hơn hoặc chụp từng trang."
                else "Tìm thấy ${parsed.size} dòng · $newCount chưa có trong app · ${parsed.size - newCount} đã có",
                style = MaterialTheme.typography.titleSmall,
            )
        }
        if (lines.isNotEmpty()) item {
            Card(Modifier.fillMaxWidth(), colors = surfaceCard(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
                lines.forEachIndexed { i, l ->
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 56.dp))
                    val on = i in picked
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { if (on) picked.remove(i) else picked.add(i) }.padding(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Checkbox(on, { if (on) picked.remove(i) else picked.add(i) })
                        Column(Modifier.weight(1f)) {
                            Text(l.description, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(Format.dayMonth(l.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(8.dp))
                                // Chạm để đổi loại khi đọc sai
                                Text(
                                    l.type.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable { types[i] = TxType.entries[(types[i].ordinal + 1) % TxType.entries.size] }.padding(2.dp),
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                (if (l.type == TxType.EXPENSE) "−" else "+") + Format.money(l.amount),
                                fontWeight = FontWeight.Bold,
                                color = if (l.type == TxType.EXPENSE) MaterialTheme.colorScheme.onSurface else PositiveGreen,
                            )
                            if (l.matchedTxId != null) StatusPill("Đã có", MaterialTheme.colorScheme.outline) else StatusPill("Mới", MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        if (lines.isNotEmpty()) item {
            Text("Chạm vào chữ loại (Chi tiêu / Hoàn tiền / Thanh toán) để đổi khi đọc sai.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
        item {
            Button(
                enabled = cardId != null && picked.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    vm.importStatementLines(cardId!!, picked.sorted().map { lines[it] })
                    Toast.makeText(context, "Đã nhập ${picked.size} giao dịch", Toast.LENGTH_SHORT).show()
                    onDone()
                },
            ) { Text("Nhập ${picked.size} giao dịch") }
        }
    }
}

@Composable
private fun ReceiptReview(
    vm: AppViewModel,
    rows: List<String>,
    image: Uri?,
    cards: List<CardEntity>,
    txs: List<TransactionEntity>,
    today: LocalDate,
    zone: ZoneId,
    modifier: Modifier,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val guess = remember(rows) { Statements.parseReceipt(rows.map { it.replace(" | ", " ") }, today) }
    var merchant by remember { mutableStateOf(guess.merchant ?: "") }
    var amount by remember { mutableStateOf(guess.amount?.toString() ?: "") }
    var time by remember { mutableStateOf((guess.date ?: today).atTime(guess.time ?: java.time.LocalTime.NOON).atZone(zone).toInstant().toEpochMilli()) }
    // Ảnh biến động có 4 số cuối thẻ thì chọn sẵn thẻ đó
    var cardId by remember { mutableStateOf(guess.cardLast4?.let { l -> cards.firstOrNull { it.last4 == l }?.id } ?: cards.firstOrNull()?.id) }
    // Dấu "+" là tiền vào thẻ (hoàn tiền / thanh toán), còn lại là khoản chi
    val txType = if (guess.credit) TxType.REFUND else TxType.EXPENSE
    var showText by remember { mutableStateOf(false) }
    val value = amount.toLongOrNull() ?: 0
    val day = java.time.Instant.ofEpochMilli(time).atZone(zone).toLocalDate()
    // Giao dịch đã ghi từ thông báo khớp số tiền, lệch tối đa 3 ngày: gắn hoá đơn vào đó thay vì thêm mới
    val matches = remember(value, day, txs) {
        txs.filter { (it.type == TxType.EXPENSE) == (txType == TxType.EXPENSE) && it.amount == value && value > 0 &&
            abs(java.time.Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate().toEpochDay() - day.toEpochDay()) <= 3 }
            .sortedWith(compareByDescending<TransactionEntity> { it.cardId == cardId }.thenByDescending { it.time })
    }
    val cardShort = remember(cards) { cards.associate { it.id to "${it.bank.short} ·${it.last4}" } }
    var showOthers by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var windowDays by remember { mutableStateOf(7) }
    var confirmTx by remember { mutableStateOf<TransactionEntity?>(null) }
    // Giao dịch chi tiêu quanh ngày trên hoá đơn, gần số tiền nhất xếp trước
    val others = remember(value, day, txs, search, windowDays, matches) {
        val q = vn.vithe.parser.NotificationParser.fold(search.trim())
        val ids = matches.map { it.id }.toSet()
        txs.asSequence()
            .filter { it.type == TxType.EXPENSE && it.id !in ids }
            .filter { abs(java.time.Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate().toEpochDay() - day.toEpochDay()) <= windowDays }
            .filter { q.isEmpty() || vn.vithe.parser.NotificationParser.fold(it.merchant + " " + it.note).contains(q) }
            .sortedWith(compareBy<TransactionEntity> { if (value > 0) abs(it.amount - value) else 0 }.thenByDescending { it.time })
            .take(40).toList()
    }
    fun attach(tx: TransactionEntity) {
        vm.attachReceipt(tx, merchant, image)
        Toast.makeText(context, "Đã gắn hoá đơn vào giao dịch", Toast.LENGTH_SHORT).show()
        onDone()
    }

    confirmTx?.let { tx ->
        AlertDialog(
            onDismissRequest = { confirmTx = null },
            title = { Text("Số tiền khác nhau") },
            text = {
                Text(
                    "Hoá đơn ${Format.money(value)}, giao dịch ${tx.merchant.ifBlank { "khoản chi" }} ${Format.money(tx.amount)} " +
                        "(lệch ${Format.money(abs(tx.amount - value))}). Vẫn gắn hoá đơn vào giao dịch này? Số tiền giao dịch giữ nguyên.",
                )
            },
            confirmButton = { TextButton(onClick = { confirmTx = null; attach(tx) }) { Text("Gắn hoá đơn") } },
            dismissButton = { TextButton(onClick = { confirmTx = null }) { Text("Huỷ") } },
        )
    }

    LazyColumn(modifier.readableWidth(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Kiểm tra lại thông tin đọc được:", style = MaterialTheme.typography.titleSmall)
        }
        item { OutlinedTextField(merchant, { merchant = it.take(60) }, label = { Text("Nơi bán") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { AmountField(amount, { amount = it }, if (guess.credit) "Số tiền vào thẻ (+)" else "Số tiền giao dịch") }
        item { DateField(time, { time = it }, "Ngày trên hoá đơn") }
        if (matches.isNotEmpty()) {
            item { GroupTitle("Khớp giao dịch đã có", "bấm để gắn hoá đơn") }
            item {
                Card(Modifier.fillMaxWidth(), colors = surfaceCard(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
                    matches.forEachIndexed { i, tx ->
                        if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp))
                        PickTxRow(tx, cardShort, value) { attach(tx) }
                    }
                }
            }
        }
        // Số tiền hoá đơn khác số bị trừ (tip, phí, làm tròn, đọc sai): tự chọn trong các giao dịch gần ngày đó
        item {
            OutlinedButton(onClick = { showOthers = !showOthers }, modifier = Modifier.fillMaxWidth()) {
                Text(if (showOthers) "Ẩn danh sách giao dịch khác" else if (matches.isEmpty()) "Chọn giao dịch để gắn hoá đơn" else "Chọn giao dịch khác")
            }
        }
        if (showOthers) {
            item {
                OutlinedTextField(
                    search, { search = it }, placeholder = { Text("Tìm nơi giao dịch") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Trong khoảng", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    listOf(7, 30).forEach { d ->
                        androidx.compose.material3.FilterChip(
                            selected = windowDays == d, onClick = { windowDays = d },
                            label = { Text("±$d ngày") }, modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
            }
            item {
                if (others.isEmpty()) Text("Không có giao dịch chi tiêu nào trong khoảng này.", style = MaterialTheme.typography.bodySmall)
                else Card(Modifier.fillMaxWidth(), colors = surfaceCard(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
                    others.forEachIndexed { i, tx ->
                        if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp))
                        PickTxRow(tx, cardShort, value) { if (tx.amount == value) attach(tx) else confirmTx = tx }
                    }
                }
            }
        }
        item { GroupTitle(if (matches.isEmpty()) "Thêm giao dịch mới" else "Hoặc thêm giao dịch mới", null) }
        item { DropdownField("Thẻ đã quẹt", cards, cards.firstOrNull { it.id == cardId }, ::cardLabel, { cardId = it.id }) }
        item {
            Button(
                enabled = cardId != null && value > 0,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    vm.addReceiptTx(TransactionEntity(cardId = cardId, amount = value, type = txType, merchant = merchant.trim(), time = time, note = "Từ hoá đơn"), image)
                    Toast.makeText(context, "Đã thêm giao dịch", Toast.LENGTH_SHORT).show()
                    onDone()
                },
            ) { Text("Thêm giao dịch ${if (value > 0) Format.money(value) else ""}") }
        }
        item {
            TextButton(onClick = { showText = !showText }) { Text(if (showText) "Ẩn chữ đọc được" else "Xem chữ đọc được") }
        }
        if (showText) item {
            Card(Modifier.fillMaxWidth(), colors = surfaceCard()) {
                Text(rows.joinToString("\n"), Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** Một giao dịch có thể gắn hoá đơn: nơi giao dịch, thẻ, thời gian, số tiền và mức lệch so với hoá đơn. */
@Composable
private fun PickTxRow(tx: TransactionEntity, cardShort: Map<Long, String>, receiptAmount: Long, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(tx.merchant.ifBlank { "Khoản chi" }, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(tx.cardId?.let(cardShort::get), Format.dateTime(tx.time), if (tx.receiptPath != null) "đã có hoá đơn" else null).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("−" + Format.money(tx.amount), fontWeight = FontWeight.Bold)
            val diff = tx.amount - receiptAmount
            when {
                receiptAmount <= 0 -> {}
                diff == 0L -> StatusPill("đúng số tiền", PositiveGreen)
                else -> StatusPill("lệch ${if (diff > 0) "+" else "−"}${Format.money(abs(diff))}", MaterialTheme.colorScheme.tertiary)
            }
        }
    }
}

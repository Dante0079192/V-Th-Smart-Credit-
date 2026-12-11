@file:OptIn(ExperimentalMaterial3Api::class)

package vn.vithe.ui

import androidx.compose.foundation.layout.fillMaxHeight
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog

import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import vn.vithe.data.Bank
import vn.vithe.data.CardEntity
import vn.vithe.domain.CardStatus
import vn.vithe.domain.Categorizer
import vn.vithe.domain.Insights
import vn.vithe.parser.NotificationParser
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// ---------------------- Tab Thẻ ----------------------

@Composable
fun CardsScreen(
    vm: AppViewModel,
    onOpenCard: (Long) -> Unit,
    onAddCard: () -> Unit,
    onEdit: (Long) -> Unit,
    onAddTx: (Long) -> Unit,
    onOpenTx: (Long) -> Unit,
    onEditRewards: (Long) -> Unit,
) {
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val selected by vm.selectedCardId.collectAsStateWithLifecycle()
    val modeName by vm.cardView.collectAsStateWithLifecycle()
    val mode = CardMode.of(modeName)
    val setMode: (CardMode) -> Unit = { vm.setCardView(it.name) }
    if (!isWide()) {
        CardList(statuses, null, mode, setMode, wide = false, onOpenCard, onAddCard)
        return
    }
    // Màn hình rộng: danh sách bên trái, chi tiết thẻ đang chọn bên phải
    val current = selected?.takeIf { id -> statuses.any { it.card.id == id } } ?: statuses.firstOrNull()?.card?.id
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(0.42f)) { CardList(statuses, current, mode, setMode, wide = true, onOpenCard, onAddCard) }
        VerticalDivider()
        Box(Modifier.weight(0.58f)) {
            if (current == null) {
                EmptyPane(Icons.Default.CreditCard, "Thêm thẻ để xem chi tiết")
            } else {
                key(current) {
                    CardDetailScreen(
                        vm, current,
                        onBack = { vm.selectedCardId.value = null },
                        onEdit = onEdit, onAddTx = onAddTx, onOpenTx = onOpenTx, onEditRewards = onEditRewards,
                        showBack = false,
                    )
                }
            }
        }
    }
}

/** Ô số tiền nhỏ: nhãn và số đậm. */
@Composable
private fun MoneyBox(label: String, value: String, color: Color, modifier: Modifier, big: Boolean = false) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.08f)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            value, style = if (big) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold, color = color, maxLines = 1,
        )
    }
}

/** Nhãn hạn trả: đỏ khi quá hạn hoặc còn ≤ 3 ngày, xanh khi đã trả. */
@Composable
internal fun DuePill(status: CardStatus) {
    val (text, color) = when {
        status.isPaid -> "kỳ tới ${Format.dayMonth(status.nextDueDate)}" to PositiveGreen
        status.isOverdue -> "quá hạn ${-status.daysUntilDue} ngày" to MaterialTheme.colorScheme.error
        else -> "hạn ${Format.dayMonth(status.dueDate)} · còn ${status.daysUntilDue} ngày" to
            (if (status.daysUntilDue <= 3) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary)
    }
    StatusPill(text, color)
}

/** Một dòng ngắn cho danh sách thẻ: "✓ Đã trả · sao kê 20/11" / "Trả 1.200.000 ₫ · hạn 05/12". */
@Composable
private fun ShortDueLine(status: CardStatus) {
    val urgent = !status.isPaid && status.daysUntilDue <= 3
    Text(
        if (status.isPaid) "✓ Đã trả · sao kê ${Format.dayMonth(status.nextStatementDate)}"
        else "Trả ${Format.money(status.amountDue)} · hạn ${Format.dayMonth(status.dueDate)}",
        style = MaterialTheme.typography.bodySmall,
        fontWeight = if (urgent) FontWeight.SemiBold else FontWeight.Normal,
        color = when {
            urgent -> MaterialTheme.colorScheme.error
            status.isPaid -> PositiveGreen
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun DueLine(status: CardStatus, compact: Boolean = false) {
    val (text, urgent) = when {
        status.isPaid -> (if (compact) "✓ Đã trả · Sao kê tới ${Format.dayMonth(status.nextStatementDate)}"
            else "✓ Đã trả kỳ ${Format.dayMonth(status.lastStatementDate)} · Sao kê tới: ${Format.dayMonth(status.nextStatementDate)}") to false
        else -> "Cần trả ${Format.money(status.amountDue)} · Hạn ${Format.dayMonth(status.dueDate)} (${Format.daysLeft(status.daysUntilDue)})" to
            (status.daysUntilDue <= 3)
    }
    Text(
        text,
        style = if (compact) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
        fontWeight = if (urgent) FontWeight.SemiBold else FontWeight.Normal,
        color = when {
            urgent -> MaterialTheme.colorScheme.error
            status.isPaid -> PositiveGreen
            else -> MaterialTheme.colorScheme.onSurface
        },
        maxLines = if (compact) 2 else Int.MAX_VALUE,
        overflow = TextOverflow.Ellipsis,
    )
}

// ---------------------- Chi tiết thẻ ----------------------

@Composable
fun CardDetailScreen(
    vm: AppViewModel,
    cardId: Long,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onAddTx: (Long) -> Unit,
    onOpenTx: (Long) -> Unit,
    onEditRewards: (Long) -> Unit,
    showBack: Boolean = true,
) {
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val allTx by vm.transactions.collectAsStateWithLifecycle()
    val status = statuses.find { it.card.id == cardId }
    val cardTx = remember(allTx, cardId) { allTx.filter { it.cardId == cardId } }
    val learned by vm.learnedCategories.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(status?.card?.name ?: "") },
                navigationIcon = {
                    if (showBack) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") }
                },
                actions = {
                    IconButton(onClick = { onEdit(cardId) }) { Icon(Icons.Default.Edit, "Sửa thẻ") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Xoá thẻ") }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { onAddTx(cardId) }) { Icon(Icons.Default.Add, "Thêm giao dịch") }
        },
    ) { pad ->
        if (status == null) {
            Box(Modifier.padding(pad).padding(16.dp)) { Text("Đang tải…") }
            return@Scaffold
        }
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = pad.calculateTopPadding() + 8.dp,
                bottom = pad.calculateBottomPadding() + 88.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) { CreditCardView(status.card, status.currentDebt, Modifier.widthIn(max = 480.dp)) } }
            item { StatementCard(status) { amount -> vm.recordPayment(cardId, amount) } }
            item { CycleCard(status) }
            item { InstallmentsCard(status.card, allTx, onOpenTx) }
            item { RewardCard(status, allTx, learned) { onEditRewards(cardId) } }
            item { LoungeCard(vm, status, allTx, learned) }
            item { CardInfoCard(status.card) }
            item {
                Text("Giao dịch", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
            }
            if (cardTx.isEmpty()) item { Text("Chưa có giao dịch.") }
            items(cardTx, key = { it.id }) { tx -> TxRow(tx, status.card.name, Categorizer.of(tx, learned)) { onOpenTx(tx.id) } }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Xoá thẻ?") },
            text = { Text("Thẻ và toàn bộ giao dịch của thẻ sẽ bị xoá vĩnh viễn.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onBack(); vm.deleteCard(cardId) }) { Text("Xoá") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Huỷ") } },
        )
    }
}

/**
 * Khối nợ của thẻ: bên trái số cần trả theo sao kê gần nhất (to, đỏ) kèm hạn và nút ghi nhận thanh toán,
 * bên phải tổng dư nợ; bên dưới kỳ đang chạy (chi tiêu chưa sao kê, hạn mức còn lại).
 */
@Composable
private fun StatementCard(status: CardStatus, onRecordPayment: (Long) -> Unit) {
    var showPay by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), colors = surfaceCard(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sao kê chốt ${Format.date(status.lastStatementDate)}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                DuePill(status)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                MoneyBox(
                    "Cần trả kỳ này", if (status.isPaid) "✓ Đã trả đủ" else Format.money(status.amountDue),
                    if (status.isPaid) PositiveGreen else MaterialTheme.colorScheme.error, Modifier.weight(1f).fillMaxHeight(), big = true,
                )
                MoneyBox("Tổng dư nợ", Format.money(status.currentDebt), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f).fillMaxHeight(), big = true)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                if (status.isPaid) "Kỳ tới chốt ${Format.date(status.nextStatementDate)}, hạn trả ${Format.date(status.nextDueDate)}"
                else "Hạn thanh toán ${Format.date(status.dueDate)}" + if (status.daysUntilDue >= 0) " (còn ${status.daysUntilDue} ngày)" else "",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!status.isPaid) {
                Spacer(Modifier.height(10.dp))
                Button(onClick = { showPay = true }, modifier = Modifier.fillMaxWidth()) { Text("Ghi nhận đã thanh toán") }
            }
        }
    }
    if (showPay) {
        var amount by rememberSaveable { mutableStateOf(status.amountDue.toString()) }
        AlertDialog(
            onDismissRequest = { showPay = false },
            title = { Text("Ghi nhận thanh toán") },
            text = { AmountField(amount, { amount = it }, "Số tiền đã trả") },
            confirmButton = {
                TextButton(
                    enabled = (amount.toLongOrNull() ?: 0) > 0,
                    onClick = { onRecordPayment(amount.toLong()); showPay = false },
                ) { Text("Lưu") }
            },
            dismissButton = { TextButton(onClick = { showPay = false }) { Text("Huỷ") } },
        )
    }
}

@Composable
private fun CycleCard(status: CardStatus) {
    Card(Modifier.fillMaxWidth(), colors = surfaceCard(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "Kỳ đang chạy ${Format.dayMonth(status.lastStatementDate.plusDays(1))} → ${Format.dayMonth(status.nextStatementDate)} · chưa sao kê",
                style = MaterialTheme.typography.labelLarge,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MoneyBox("Chi tiêu kỳ này", Format.money(status.cycleSpending), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                MoneyBox("Hạn mức còn lại", Format.money(status.available), PositiveGreen, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { status.utilization }, color = utilizationColor(status.utilization),
                drawStopIndicator = {}, gapSize = 0.dp,
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
            )
            Spacer(Modifier.height(4.dp))
            Text("Đã dùng ${(status.utilization * 100).toInt()}% hạn mức ${Format.money(status.card.creditLimit)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Ngày hết hạn, phí thường niên. Chỉ hiện khi đã nhập. */
@Composable
private fun CardInfoCard(card: CardEntity) {
    val today = LocalDate.now()
    val expiry = Insights.expiryDate(card)
    val fee = Insights.nextFeeDate(card, today)
    if (expiry == null && fee == null && card.annualFee == 0L) return
    Card(Modifier.fillMaxWidth(), colors = surfaceCard()) {
        Column(Modifier.padding(16.dp)) {
            Text("Thông tin thẻ", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            if (expiry != null) {
                val days = ChronoUnit.DAYS.between(today, expiry)
                LabelValue("Hết hạn", "${Format.expiry(card)} (${if (days >= 0) "còn $days ngày" else "đã hết hạn"})")
            }
            if (card.annualFee > 0) LabelValue("Phí thường niên", Format.money(card.annualFee))
            Insights.feeFreeUntil(card)?.let { LabelValue("Miễn phí đến", "%02d/%d".format(it.monthValue, it.year), PositiveGreen) }
            if (fee != null) {
                // Bỏ qua các lần đang được miễn để biết lần đầu thật sự bị thu
                var charged: LocalDate = fee
                while (Insights.isFeeFree(card, charged)) charged = charged.plusYears(1)
                LabelValue(if (charged == fee) "Tháng thu phí" else "Lần thu phí đầu", "Tháng ${charged.monthValue}/${charged.year}")
            }
        }
    }
}

@Composable
fun LabelValue(label: String, value: String, valueColor: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label)
        Text(value, fontWeight = FontWeight.SemiBold, color = valueColor)
    }
}

/** Xanh < 30%, vàng 30–70%, đỏ > 70% hạn mức. */
@Composable
fun utilizationColor(utilization: Float): Color = when {
    utilization > 0.7f -> MaterialTheme.colorScheme.error
    utilization >= 0.3f -> WarningAmber
    else -> PositiveGreen
}

// ---------------------- Thêm / sửa thẻ ----------------------

@Composable
fun CardEditScreen(vm: AppViewModel, cardId: Long, onDone: () -> Unit) {
    val cards by vm.cards.collectAsStateWithLifecycle()
    val existing = cards.find { it.id == cardId }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (cardId == 0L) "Thêm thẻ" else "Sửa thẻ") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } },
            )
        },
    ) { pad ->
        if (cardId != 0L && existing == null) {
            Box(Modifier.padding(pad).padding(16.dp)) { Text("Đang tải…") }
        } else {
            CardForm(existing, Modifier.padding(pad)) { card -> vm.saveCard(card, previousImage = existing?.imagePath); onDone() }
        }
    }
}

@Composable
private fun CardForm(existing: CardEntity?, modifier: Modifier, onSave: (CardEntity) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var bank by rememberSaveable { mutableStateOf(existing?.bank ?: Bank.MB) }
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var last4 by rememberSaveable { mutableStateOf(existing?.last4 ?: "") }
    var limit by rememberSaveable { mutableStateOf(existing?.creditLimit?.toString() ?: "") }
    var statementDay by rememberSaveable { mutableStateOf(existing?.statementDay?.toString() ?: "") }
    var dueDays by rememberSaveable { mutableStateOf(existing?.dueDays?.toString() ?: "15") }
    var initialDebt by rememberSaveable { mutableStateOf(existing?.initialDebt?.takeIf { it > 0 }?.toString() ?: "") }
    var expiry by rememberSaveable { mutableStateOf(existing?.let(Format::expiry)?.replace("/", "") ?: "") }
    var annualFee by rememberSaveable { mutableStateOf(existing?.annualFee?.takeIf { it > 0 }?.toString() ?: "") }
    var feeMonth by rememberSaveable { mutableStateOf(existing?.feeMonth) }
    // Gõ "102027" hiển thị 10/2027
    var feeFree by rememberSaveable { mutableStateOf(existing?.feeFreeUntil?.let { "${it.substring(5, 7)}${it.substring(0, 4)}" } ?: "") }
    val feeFreeIso = feeFree.takeIf { it.length == 6 }?.let { t ->
        val m = t.substring(0, 2).toIntOrNull(); val y = t.substring(2).toIntOrNull()
        if (m != null && y != null && m in 1..12 && y in 2000..2100) "%04d-%02d".format(y, m) else null
    }
    val feeFreeValid = feeFree.isEmpty() || feeFreeIso != null
    var style by rememberSaveable { mutableStateOf(existing?.style) }
    var network by rememberSaveable { mutableStateOf(existing?.network) }
    var imagePath by rememberSaveable { mutableStateOf(existing?.imagePath) }
    // Người dùng tự chọn kiểu / tổ chức thẻ thì không gợi ý đè lên nữa
    var styleTouched by rememberSaveable { mutableStateOf(existing?.style != null) }
    var networkTouched by rememberSaveable { mutableStateOf(existing?.network != null) }
    var showBankPicker by remember { mutableStateOf(false) }

    fun onNameChange(value: String) {
        name = value.take(40)
        if (!styleTouched) style = CardStyle.suggest(name)?.name
        if (!networkTouched) network = CardNetwork.suggest(name)?.name
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch { CardImages.import(context, uri)?.let { imagePath = it } }
    }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = cameraUri
        if (ok && uri != null) scope.launch { CardImages.import(context, uri)?.let { imagePath = it } }
    }

    val dayValue = statementDay.toIntOrNull()
    val dueValue = dueDays.toIntOrNull()
    val expMonth = expiry.take(2).toIntOrNull()
    val expYear = expiry.drop(2).toIntOrNull()?.let { 2000 + it }
    val expiryValid = expiry.isEmpty() || (expiry.length == 4 && expMonth in 1..12)
    val valid = name.isNotBlank() && last4.length == 4 && (limit.toLongOrNull() ?: 0) > 0 &&
        dayValue != null && dayValue in 1..31 && dueValue != null && dueValue in 1..60 && expiryValid

    val preview = (existing ?: CardEntity(bank = bank, name = "", last4 = "", creditLimit = 0, statementDay = 1, dueDays = 15)).copy(
        bank = bank, color = bank.color, name = name.ifBlank { "Tên thẻ" }, last4 = last4.padEnd(4, '•'),
        creditLimit = limit.toLongOrNull() ?: 0, style = style, network = network, imagePath = imagePath,
        expiryMonth = if (expiry.length == 4) expMonth else null, expiryYear = if (expiry.length == 4) expYear else null,
    )

    val wide = isWide()
    Row(modifier.fillMaxWidth()) {
    // Màn hình rộng: hình thẻ cố định bên trái, form cuộn bên phải
    if (wide) Box(Modifier.weight(0.4f).padding(24.dp)) { CreditCardView(preview, 0) }
    Column(
        Modifier.weight(if (wide) 0.6f else 1f).verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!wide) CreditCardView(preview, 0, Modifier.padding(horizontal = 24.dp))

        // Ngân hàng
        OutlinedCard(onClick = { showBankPicker = true }, modifier = Modifier.fillMaxWidth()) {
            ListItem(
                overlineContent = { Text("Ngân hàng") },
                headlineContent = { Text(bank.label, fontWeight = FontWeight.SemiBold) },
                supportingContent = {
                    Text(
                        if (bank.autoRead) "Tự đọc thông báo giao dịch" else "Chưa hỗ trợ tự đọc thông báo, ghi giao dịch tay",
                        color = if (bank.autoRead) PositiveGreen else MaterialTheme.colorScheme.outline,
                    )
                },
                leadingContent = { BankBadge(bank) },
                trailingContent = { Icon(Icons.Default.Search, "Chọn ngân hàng") },
            colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent))
        }
        OutlinedTextField(
            name, ::onNameChange,
            label = { Text("Tên thẻ (VD: PRVI Miles, Visa Platinum)") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            last4, { last4 = it.filter(Char::isDigit).take(4) },
            label = { Text("4 số cuối của thẻ") },
            supportingText = { Text("Dùng để nhận diện thông báo giao dịch. App không lưu số thẻ đầy đủ.") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )

        // Giao diện thẻ
        SectionLabel("Giao diện thẻ")
        if (!styleTouched && style != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoAwesome, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(6.dp))
                Text(
                    "Gợi ý theo tên thẻ: ${CardStyle.of(style)?.label}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        StylePicker(bank, style) { style = it; styleTouched = true; imagePath = null }
        DropdownField(
            "Tổ chức thẻ",
            listOf<CardNetwork?>(null) + CardNetwork.entries,
            CardNetwork.of(network),
            { it?.label ?: "Không chọn" },
            { network = it?.name; networkTouched = true },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                AppLock.allowExternal()
                pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) { Icon(Icons.Default.PhotoLibrary, null); Spacer(Modifier.width(6.dp)); Text("Chọn ảnh") }
            OutlinedButton(onClick = {
                AppLock.allowExternal()
                CardImages.newCameraUri(context).also { cameraUri = it; takePhoto.launch(it) }
            }) { Icon(Icons.Default.PhotoCamera, null); Spacer(Modifier.width(6.dp)); Text("Chụp thẻ") }
            if (imagePath != null) TextButton(onClick = { imagePath = null }) { Text("Bỏ ảnh") }
        }
        Text(
            "Ảnh chỉ lưu trong điện thoại, không vào thư viện ảnh. Nên chụp mặt thẻ không in đủ số thẻ.",
            style = MaterialTheme.typography.bodySmall,
        )

        // Hạn mức, sao kê
        SectionLabel("Hạn mức và sao kê")
        AmountField(limit, { limit = it }, "Hạn mức tín dụng")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                statementDay, { statementDay = it.filter(Char::isDigit).take(2) },
                label = { Text("Ngày sao kê") },
                supportingText = { Text("1–31") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                dueDays, { dueDays = it.filter(Char::isDigit).take(2) },
                label = { Text("Số ngày đến hạn") },
                supportingText = { Text("Sau ngày sao kê") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }
        AmountField(initialDebt, { initialDebt = it }, "Sao kê gần nhất còn phải trả (nếu có)")

        // Hết hạn, phí
        SectionLabel("Hết hạn và phí thường niên")
        OutlinedTextField(
            expiry, { expiry = it.filter(Char::isDigit).take(4) },
            label = { Text("Ngày hết hạn (MM/YY)") },
            placeholder = { Text("08/29") },
            isError = !expiryValid,
            supportingText = { Text("In trên thẻ. App nhắc trước khi thẻ hết hạn.") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            visualTransformation = ExpiryTransformation,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AmountField(annualFee, { annualFee = it }, "Phí thường niên", Modifier.weight(1f))
            DropdownField(
                "Tháng thu phí",
                listOf<Int?>(null) + (1..12).toList(),
                feeMonth,
                { it?.let { m -> "Tháng $m" } ?: "Không rõ" },
                { feeMonth = it },
                Modifier.weight(1f),
            )
        }
        OutlinedTextField(
            feeFree, { feeFree = it.filter(Char::isDigit).take(6) },
            label = { Text("Miễn phí thường niên đến (MM/YYYY)") },
            placeholder = { Text("10/2027") },
            isError = !feeFreeValid,
            supportingText = { Text("Ưu đãi mở thẻ, để trống nếu không có. Các lần thu phí đến hết tháng này được miễn, sau đó tính theo điều kiện chi tiêu.") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            visualTransformation = FeeFreeTransformation,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "Mẹo: xem ngày sao kê, hạn thanh toán và phí thường niên trên sao kê hoặc trong app ngân hàng.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(
            enabled = valid && feeFreeValid,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val base = existing ?: CardEntity(bank = bank, name = "", last4 = "", creditLimit = 0, statementDay = 1, dueDays = 15)
                onSave(
                    base.copy(
                        bank = bank,
                        name = name.trim(),
                        last4 = last4,
                        creditLimit = limit.toLong(),
                        statementDay = dayValue!!,
                        dueDays = dueValue!!,
                        initialDebt = initialDebt.toLongOrNull() ?: 0,
                        color = bank.color,
                        style = style,
                        network = network,
                        imagePath = imagePath,
                        expiryMonth = if (expiry.isEmpty()) null else expMonth,
                        expiryYear = if (expiry.isEmpty()) null else expYear,
                        annualFee = annualFee.toLongOrNull() ?: 0,
                        feeMonth = feeMonth,
                        feeFreeUntil = feeFreeIso,
                    )
                )
            },
        ) { Text("Lưu thẻ") }
    }
    }

    if (showBankPicker) {
        BankPickerDialog(onDismiss = { showBankPicker = false }) { picked ->
            bank = picked
            showBankPicker = false
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/** Ô màu: "Màu ngân hàng" và 12 kiểu có sẵn. */
@Composable
private fun StylePicker(bank: Bank, selected: String?, onSelect: (String?) -> Unit) {
    val options = listOf<CardStyle?>(null) + CardStyle.entries
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(options) { option ->
            val look = option?.let { CardLook.of(it) }
            val from = look?.from ?: Color(bank.color)
            val to = look?.to ?: Color(bank.color).copy(alpha = 0.6f)
            val isSelected = option?.name == selected
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(56.dp)) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape)
                        .background(Brush.linearGradient(listOf(from, to)))
                        .border(
                            BorderStroke(if (isSelected) 3.dp else 1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            CircleShape,
                        )
                        .clickable { onSelect(option?.name) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) Icon(Icons.Default.Check, null, tint = look?.content ?: Color.White)
                }
                Text(
                    option?.label ?: "Ngân hàng", style = MaterialTheme.typography.labelSmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Chọn ngân hàng từ danh sách, có tìm kiếm không dấu. Ngân hàng tự đọc thông báo được xếp lên đầu. */
@Composable
internal fun BankPickerDialog(onDismiss: () -> Unit, onPick: (Bank) -> Unit) {
    var query by remember { mutableStateOf("") }
    val q = NotificationParser.fold(query.trim())
    val banks = Bank.entries.filter { q.isEmpty() || NotificationParser.fold("${it.label} ${it.short}").contains(q) }
    Dialog(onDismissRequest = onDismiss) {
        Card(Modifier.fillMaxWidth().heightIn(max = 560.dp), colors = surfaceCard()) {
            Column(Modifier.padding(top = 16.dp)) {
                Text("Chọn ngân hàng", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
                OutlinedTextField(
                    query, { query = it },
                    placeholder = { Text("Tìm ngân hàng") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
                LazyColumn {
                    items(banks) { bank ->
                        ListItem(
                            headlineContent = { Text(bank.label) },
                            supportingContent = if (bank.autoRead) {
                                { Text("Tự đọc thông báo", color = PositiveGreen) }
                            } else null,
                            leadingContent = { BankBadge(bank) },
                            trailingContent = if (bank.autoRead) {
                                { Icon(Icons.Default.NotificationsActive, null, tint = PositiveGreen, modifier = Modifier.size(18.dp)) }
                            } else null,
                            modifier = Modifier.clickable { onPick(bank) },
                        colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent))
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

/** "0829" hiện thành "08/29". */
private object ExpiryTransformation : androidx.compose.ui.text.input.VisualTransformation {
    override fun filter(text: androidx.compose.ui.text.AnnotatedString): androidx.compose.ui.text.input.TransformedText {
        val raw = text.text
        val out = if (raw.length > 2) raw.take(2) + "/" + raw.drop(2) else raw
        val mapping = object : androidx.compose.ui.text.input.OffsetMapping {
            override fun originalToTransformed(offset: Int) = if (offset > 2 && raw.length > 2) offset + 1 else offset
            override fun transformedToOriginal(offset: Int) = if (offset > 2 && raw.length > 2) offset - 1 else offset
        }
        return androidx.compose.ui.text.input.TransformedText(androidx.compose.ui.text.AnnotatedString(out), mapping)
    }
}

/** "102027" → "10/2027". */
private object FeeFreeTransformation : androidx.compose.ui.text.input.VisualTransformation {
    override fun filter(text: androidx.compose.ui.text.AnnotatedString): androidx.compose.ui.text.input.TransformedText {
        val raw = text.text
        val out = if (raw.length > 2) raw.substring(0, 2) + "/" + raw.substring(2) else raw
        val mapping = object : androidx.compose.ui.text.input.OffsetMapping {
            override fun originalToTransformed(offset: Int) = if (offset > 2 && raw.length > 2) offset + 1 else offset
            override fun transformedToOriginal(offset: Int) = if (offset > 2 && raw.length > 2) offset - 1 else offset.coerceAtMost(raw.length)
        }
        return androidx.compose.ui.text.input.TransformedText(androidx.compose.ui.text.AnnotatedString(out), mapping)
    }
}

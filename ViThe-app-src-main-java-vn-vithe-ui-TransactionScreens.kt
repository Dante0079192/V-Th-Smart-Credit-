@file:OptIn(ExperimentalMaterial3Api::class)

package vn.vithe.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import java.time.LocalDate
import java.time.ZoneId

// ---------------------- Danh sách giao dịch ----------------------

@Composable
fun TransactionsScreen(vm: AppViewModel, onOpenTx: (Long) -> Unit, onAddTx: () -> Unit) {
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val cards by vm.cards.collectAsStateWithLifecycle()
    val cardNames = remember(cards) { cards.associate { it.id to "${it.bank.label} ${it.last4}" } }
    val review = txs.filter { it.needsReview }
    val others = txs.filterNot { it.needsReview }

    val monthStart = remember {
        LocalDate.now().withDayOfMonth(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
    val thisMonth = txs.filter { it.time >= monthStart && !it.needsReview }
    val spent = thisMonth.filter { it.type == TxType.EXPENSE }.sumOf { it.amount }
    val refunded = thisMonth.filter { it.type == TxType.REFUND }.sumOf { it.amount }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Giao dịch") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddTx) { Icon(Icons.Default.Add, "Thêm giao dịch") }
        },
    ) { pad ->
        LazyColumn(
            contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 88.dp),
        ) {
            item {
                Card(Modifier.fillMaxWidth().padding(16.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Tháng này", style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Chi tiêu"); Text(Format.money(spent), fontWeight = FontWeight.SemiBold)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Hoàn tiền"); Text(Format.money(refunded), fontWeight = FontWeight.SemiBold, color = PositiveGreen)
                        }
                    }
                }
            }
            if (review.isNotEmpty()) {
                item { SectionHeader("Cần xác nhận (${review.size}): bấm để gán thẻ") }
                items(review, key = { it.id }) { tx -> TxRow(tx, null) { onOpenTx(tx.id) } }
            }
            item { SectionHeader("Tất cả giao dịch") }
            if (others.isEmpty()) item { Text("Chưa có giao dịch.", Modifier.padding(16.dp)) }
            items(others, key = { it.id }) { tx -> TxRow(tx, tx.cardId?.let(cardNames::get)) { onOpenTx(tx.id) } }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
    )
}

// ---------------------- Thêm / sửa giao dịch ----------------------

@Composable
fun TransactionEditScreen(vm: AppViewModel, txId: Long, presetCardId: Long?, onDone: () -> Unit) {
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val cards by vm.cards.collectAsStateWithLifecycle()
    val existing = txs.find { it.id == txId }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (txId == 0L) "Thêm giao dịch" else "Sửa giao dịch") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } },
                actions = {
                    if (existing != null) {
                        IconButton(onClick = { onDone(); vm.deleteTx(existing.id) }) { Icon(Icons.Default.Delete, "Xoá") }
                    }
                },
            )
        },
    ) { pad ->
        when {
            txId != 0L && existing == null -> Box(Modifier.padding(pad).padding(16.dp)) { Text("Đang tải…") }
            cards.isEmpty() -> Box(Modifier.padding(pad).padding(16.dp)) { Text("Hãy thêm thẻ trước khi ghi giao dịch.") }
            else -> TransactionForm(existing, presetCardId, cards, Modifier.padding(pad)) { tx -> vm.saveTx(tx); onDone() }
        }
    }
}

@Composable
private fun TransactionForm(
    existing: TransactionEntity?,
    presetCardId: Long?,
    cards: List<CardEntity>,
    modifier: Modifier,
    onSave: (TransactionEntity) -> Unit,
) {
    var cardId by rememberSaveable { mutableStateOf(existing?.cardId ?: presetCardId) }
    var type by rememberSaveable { mutableStateOf(existing?.type ?: TxType.EXPENSE) }
    var amount by rememberSaveable { mutableStateOf(existing?.amount?.toString() ?: "") }
    var merchant by rememberSaveable { mutableStateOf(existing?.merchant ?: "") }
    var note by rememberSaveable { mutableStateOf(existing?.note ?: "") }
    var time by rememberSaveable { mutableStateOf(existing?.time ?: System.currentTimeMillis()) }

    // Giao dịch mới: chọn sẵn thẻ đầu tiên
    LaunchedEffect(Unit) { if (existing == null && cardId == null) cardId = cards.first().id }

    val valid = cardId != null && (amount.toLongOrNull() ?: 0) > 0

    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (existing?.rawText != null) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Nội dung thông báo gốc", style = MaterialTheme.typography.labelMedium)
                    SelectionContainer { Text(existing.rawText, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
        DropdownField(
            label = "Thẻ",
            options = cards,
            selected = cards.find { it.id == cardId },
            optionLabel = { "${it.bank.label} · ${it.name} · ${it.last4}" },
            onSelect = { cardId = it.id },
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            TxType.entries.forEachIndexed { i, t ->
                SegmentedButton(
                    selected = type == t,
                    onClick = { type = t },
                    shape = SegmentedButtonDefaults.itemShape(i, TxType.entries.size),
                ) { Text(t.label, maxLines = 1) }
            }
        }
        AmountField(amount, { amount = it }, "Số tiền")
        OutlinedTextField(
            merchant, { merchant = it.take(60) },
            label = { Text(if (type == TxType.PAYMENT) "Mô tả" else "Nơi giao dịch") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        DateField(time, { time = it })
        OutlinedTextField(note, { note = it.take(200) }, label = { Text("Ghi chú") }, modifier = Modifier.fillMaxWidth())
        Button(
            enabled = valid,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val base = existing ?: TransactionEntity(cardId = null, amount = 0, type = type)
                onSave(
                    base.copy(
                        cardId = cardId,
                        type = type,
                        amount = amount.toLong(),
                        merchant = merchant.trim(),
                        note = note.trim(),
                        time = time,
                        needsReview = false,
                    )
                )
            },
        ) { Text(if (existing?.needsReview == true) "Xác nhận giao dịch" else "Lưu giao dịch") }
    }
}

@file:OptIn(ExperimentalMaterial3Api::class)

package vn.vithe.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vn.vithe.data.Bank
import vn.vithe.data.CardEntity
import vn.vithe.domain.CardStatus

// ---------------------- Chi tiết thẻ ----------------------

@Composable
fun CardDetailScreen(
    vm: AppViewModel,
    cardId: Long,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit,
    onAddTx: (Long) -> Unit,
    onOpenTx: (Long) -> Unit,
) {
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val allTx by vm.transactions.collectAsStateWithLifecycle()
    val status = statuses.find { it.card.id == cardId }
    val cardTx = remember(allTx, cardId) { allTx.filter { it.cardId == cardId } }
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(status?.card?.name ?: "") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } },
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
            item { CreditCardView(status.card, status.currentDebt) }
            item { StatementCard(status) { amount -> vm.recordPayment(cardId, amount) } }
            item { CycleCard(status) }
            item {
                Text("Giao dịch", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
            }
            if (cardTx.isEmpty()) item { Text("Chưa có giao dịch.") }
            items(cardTx, key = { it.id }) { tx -> TxRow(tx, status.card.name) { onOpenTx(tx.id) } }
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

@Composable
private fun StatementCard(status: CardStatus, onRecordPayment: (Long) -> Unit) {
    var showPay by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "Kỳ sao kê gần nhất (chốt ${Format.date(status.lastStatementDate)})",
                style = MaterialTheme.typography.labelLarge,
            )
            Spacer(Modifier.height(8.dp))
            if (status.isPaid) {
                Text("✓ Đã thanh toán đủ", color = PositiveGreen, fontWeight = FontWeight.SemiBold)
                Text(
                    "Kỳ tới chốt ${Format.date(status.nextStatementDate)}, hạn trả ${Format.date(status.nextDueDate)}",
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                Text(Format.money(status.amountDue), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                DueLine(status)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { showPay = true }) { Text("Ghi nhận đã thanh toán") }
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
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "Kỳ hiện tại (${Format.dayMonth(status.lastStatementDate.plusDays(1))} → ${Format.dayMonth(status.nextStatementDate)})",
                style = MaterialTheme.typography.labelLarge,
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Chi tiêu kỳ này")
                Text(Format.money(status.cycleSpending), fontWeight = FontWeight.SemiBold)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Hạn mức còn lại")
                Text(Format.money(status.available), fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { status.utilization }, modifier = Modifier.fillMaxWidth())
            Text("Đã dùng ${(status.utilization * 100).toInt()}% hạn mức", style = MaterialTheme.typography.bodySmall)
        }
    }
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
            CardForm(existing, Modifier.padding(pad)) { card -> vm.saveCard(card); onDone() }
        }
    }
}

@Composable
private fun CardForm(existing: CardEntity?, modifier: Modifier, onSave: (CardEntity) -> Unit) {
    var bank by rememberSaveable { mutableStateOf(existing?.bank ?: Bank.MB) }
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var last4 by rememberSaveable { mutableStateOf(existing?.last4 ?: "") }
    var limit by rememberSaveable { mutableStateOf(existing?.creditLimit?.toString() ?: "") }
    var statementDay by rememberSaveable { mutableStateOf(existing?.statementDay?.toString() ?: "") }
    var dueDays by rememberSaveable { mutableStateOf(existing?.dueDays?.toString() ?: "15") }
    var initialDebt by rememberSaveable { mutableStateOf(existing?.initialDebt?.takeIf { it > 0 }?.toString() ?: "") }

    val dayValue = statementDay.toIntOrNull()
    val dueValue = dueDays.toIntOrNull()
    val valid = name.isNotBlank() && last4.length == 4 && (limit.toLongOrNull() ?: 0) > 0 &&
        dayValue != null && dayValue in 1..31 && dueValue != null && dueValue in 1..60

    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DropdownField("Ngân hàng", Bank.entries, bank, { it.label }, { bank = it })
        OutlinedTextField(
            name, { name = it.take(40) },
            label = { Text("Tên thẻ (VD: Visa Platinum)") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            last4, { last4 = it.filter(Char::isDigit).take(4) },
            label = { Text("4 số cuối của thẻ") },
            supportingText = { Text("Dùng để nhận diện thông báo giao dịch. App không lưu số thẻ đầy đủ.") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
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
        Text(
            "Mẹo: xem ngày sao kê và hạn thanh toán trên sao kê hoặc trong app ngân hàng.",
            style = MaterialTheme.typography.bodySmall,
        )
        Button(
            enabled = valid,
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
                        color = if (existing == null || existing.bank != bank) bank.color else existing.color,
                    )
                )
            },
        ) { Text("Lưu thẻ") }
    }
}

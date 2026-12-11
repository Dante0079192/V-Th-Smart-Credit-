@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package vn.vithe.ui

import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.domain.Billing
import vn.vithe.domain.InstallmentFeeMode
import vn.vithe.domain.InstallmentPlan
import vn.vithe.domain.InstallmentProgress
import vn.vithe.domain.Installments
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.material.icons.filled.Receipt
import vn.vithe.domain.paidFor
import vn.vithe.domain.stateOf
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Timelapse
import androidx.compose.material.icons.filled.CheckCircle

/**
 * Trang chuyển trả góp, bố cục theo app Techcombank: số tiền nổi bật, chọn số tháng bằng nút bo tròn,
 * hai cách trả đặt cạnh nhau (mỗi cách có % riêng, hiện kỳ đầu và các kỳ sau), rồi tổng kết và lịch góp từng kỳ.
 */
@Composable
fun InstallmentScreen(vm: AppViewModel, txId: Long, onBack: () -> Unit) {
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val cards by vm.cards.collectAsStateWithLifecycle()
    val tx = txs.firstOrNull { it.id == txId }
    val card = cards.firstOrNull { it.id == tx?.cardId }
    androidx.compose.material3.Scaffold(
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = { Text("Trả góp") },
                navigationIcon = { androidx.compose.material3.IconButton(onClick = onBack) { androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } },
            )
        },
    ) { pad ->
        if (tx == null || card == null) {
            Text("Đang tải…", Modifier.padding(pad).padding(16.dp))
            return@Scaffold
        }
        InstallmentPage(
            tx, card, Modifier.padding(pad),
            onSave = { plan -> vm.saveTx(tx.copy(installment = plan?.let(InstallmentPlan::encode))); onBack() },
            // Khoản tiền vào của thẻ này, để gắn với kỳ góp đã trả
            payments = txs.filter { it.cardId == card.id && it.type == vn.vithe.data.TxType.PAYMENT },
            // Đánh dấu kỳ đã trả: lưu ngay, ở lại trang
            onMarkPaid = { index, amount, payId, newTime -> vm.markInstallmentPaid(tx, index, amount, payId, newTime) },
            onUnmark = { index -> vm.unmarkInstallmentPaid(tx, index) },
        )
    }
}

@Composable
private fun InstallmentPage(
    tx: TransactionEntity, card: CardEntity, modifier: Modifier, onSave: (InstallmentPlan?) -> Unit,
    payments: List<TransactionEntity>,
    onMarkPaid: (index: Int, amount: Long, paymentTxId: Long?, newPaymentTime: Long?) -> Unit,
    onUnmark: (Int) -> Unit,
) {
    val existing = remember(tx.installment) { InstallmentPlan.decode(tx.installment) }
    val txDay = Instant.ofEpochMilli(tx.time).atZone(ZoneId.systemDefault()).toLocalDate()
    var months by remember { mutableStateOf(existing?.months ?: 6) }
    var askMonths by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(existing?.feeMode ?: InstallmentFeeMode.UPFRONT) }
    fun rateText(m: InstallmentFeeMode) = existing?.takeIf { it.feeMode == m && it.fee > 0 }
        ?.let { "%.2f".format(Installments.rateFromFee(tx.amount, it.fee, it.months, m)).trimEnd('0').trimEnd('.', ',').replace('.', ',') } ?: ""
    var upfrontRate by remember { mutableStateOf(rateText(InstallmentFeeMode.UPFRONT)) }
    var monthlyRate by remember { mutableStateOf(rateText(InstallmentFeeMode.MONTHLY)) }
    val firstOptions = remember(txDay, card) {
        val s0 = Billing.statementOnOrAfter(card.statementDay, txDay)
        (0..2).map { k -> s0.plusMonths(k.toLong()).let { it.withDayOfMonth(minOf(card.statementDay, it.lengthOfMonth())) } }
    }
    var first by remember { mutableStateOf(existing?.firstStatement?.let(LocalDate::parse) ?: firstOptions.first()) }
    var settling by remember { mutableStateOf(false) }
    var marking by remember { mutableStateOf<vn.vithe.domain.InstallmentPortion?>(null) }
    fun rate(t: String) = t.replace(',', '.').toDoubleOrNull() ?: 0.0
    fun planFor(m: InstallmentFeeMode) = InstallmentPlan(
        months, m, Installments.feeFromRate(tx.amount, rate(if (m == InstallmentFeeMode.UPFRONT) upfrontRate else monthlyRate), months, m), first.toString(),
        existing?.settledOn, existing?.settleFee ?: 0, existing?.paid.orEmpty(), existing?.paidTx.orEmpty(),
        // Ngày chuyển đổi: lần đầu xác nhận trả góp là hôm nay; khoản cũ giữ nguyên (null = ngày giao dịch)
        convertedOn = if (existing == null) LocalDate.now().toString() else existing.convertedOn,
    )
    val chosen = planFor(mode)
    val schedule = Installments.schedule(tx, chosen, card)
    val progress = existing?.let { Installments.progress(tx, card, LocalDate.now()) }

    val main: @Composable ColumnScope.() -> Unit = {
        // Số tiền
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MiniCard(card, width = 48.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("${card.name} ·${card.last4}", style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.height(14.dp))
                Text("Số tiền trả góp", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                Text(Format.money(tx.amount), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                Text("${tx.merchant.ifBlank { "Khoản chi" }} · ${Format.date(tx.time)}", style = MaterialTheme.typography.bodySmall)
            }
        }
        // Số tháng
        Text("Trong bao lâu?", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val presets = listOf(3, 6, 9, 12, 18, 24)
            items(presets.size + 1) { i ->
                val m = presets.getOrNull(i)
                val on = if (m == null) months !in presets else months == m
                Text(
                    m?.let { "$it tháng" } ?: if (months !in presets) "$months tháng" else "Khác",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.clip(RoundedCornerShape(50))
                        .background(if (on) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent)
                        .border(1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(50))
                        .clickable { if (m != null) months = m else askMonths = true }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                )
            }
        }
        // Hai cách trả
        Text("Cách trả", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Max)) {
            FeeOption(
                "Trả phí một lần", mode == InstallmentFeeMode.UPFRONT, { mode = InstallmentFeeMode.UPFRONT },
                upfrontRate, { upfrontRate = it; mode = InstallmentFeeMode.UPFRONT }, "Phí một lần (%)",
                Installments.schedule(tx, planFor(InstallmentFeeMode.UPFRONT), card),
                "Gồm ${upfrontRate.ifBlank { "0" }}% phí", "Không phí lãi", Modifier.weight(1f).fillMaxHeight(),
            )
            FeeOption(
                "Trả lãi hằng kỳ", mode == InstallmentFeeMode.MONTHLY, { mode = InstallmentFeeMode.MONTHLY },
                monthlyRate, { monthlyRate = it; mode = InstallmentFeeMode.MONTHLY }, "Lãi mỗi kỳ (%)",
                Installments.schedule(tx, planFor(InstallmentFeeMode.MONTHLY), card),
                "Gồm ${monthlyRate.ifBlank { "0" }}% lãi", "Gồm ${monthlyRate.ifBlank { "0" }}% lãi", Modifier.weight(1f).fillMaxHeight(),
            )
        }
        Text("Nhập % đúng như app ngân hàng hiển thị. Để trống nếu trả góp 0%.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
    }
    val side: @Composable ColumnScope.() -> Unit = {
        // Tổng kết
        Card(Modifier.fillMaxWidth(), colors = surfaceCard(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("Bạn sẽ trả", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SumStat("Mỗi kỳ", Format.money(schedule.getOrNull(1)?.total ?: schedule.first().total), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    SumStat("Tổng phí, lãi", Format.money(chosen.fee), MaterialTheme.colorScheme.error, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Tổng phải trả", Modifier.weight(1f))
                    Text(Format.money(tx.amount + chosen.fee), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(12.dp))
                Text("Kỳ góp đầu lên sao kê", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    firstOptions.forEach { d -> FilterChip(selected = first == d, onClick = { first = d }, label = { Text(Format.date(d)) }) }
                }
            }
        }
        // Lịch góp: bấm một kỳ để đánh dấu đã trả (kèm số tiền trả cho kỳ đó)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Lịch góp từng kỳ", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (progress != null) Tag("đã trả ${progress.paidCount}/${progress.portions.size} kỳ", PositiveGreen)
        }
        if (existing != null) {
            Text("Bấm vào một kỳ để đánh dấu đã trả khi có khoản tiền vào.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Card(Modifier.fillMaxWidth(), colors = surfaceCard(), shape = RoundedCornerShape(22.dp), elevation = CardDefaults.cardElevation(defaultElevation = if (isDarkUi) 0.dp else 1.dp)) {
            // Phí thu một lần đã lên sao kê riêng ngay sau ngày chuyển đổi (trước kỳ góp đầu)
            Installments.separateFee(tx, chosen, card)?.let { (day, fee) ->
                val billed = !day.isAfter(LocalDate.now())
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Default.Receipt, if (billed) Accent.violet else MaterialTheme.colorScheme.outline, 34.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Phí chuyển đổi", fontWeight = FontWeight.SemiBold)
                        Text("Sao kê ${Format.date(day)} · thu một lần", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(Format.money(fee), fontWeight = FontWeight.Bold)
                }
                HorizontalDivider(Modifier.padding(start = 60.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
            // Kỳ đã lưu (khi đang sửa số tháng / % thì lịch hiển thị là bản nháp, chưa đánh dấu được)
            val saved = progress?.portions
            schedule.forEachIndexed { i, p ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 60.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                val billed = progress != null && i < progress.billed
                val state = if (saved != null && existing != null) saved.getOrNull(i)?.let { existing.stateOf(it) } else null
                val paidAmount = saved?.getOrNull(i)?.let { existing?.paidFor(it) } ?: 0
                val (icon, color) = when (state) {
                    vn.vithe.domain.PortionPayState.PAID -> Icons.Default.CheckCircle to PositiveGreen
                    vn.vithe.domain.PortionPayState.PARTIAL -> Icons.Default.Timelapse to WarningAmber
                    else -> (if (billed) Icons.Default.ErrorOutline to NegativeRed else Icons.Default.Schedule to MaterialTheme.colorScheme.outline)
                }
                Row(
                    Modifier.fillMaxWidth()
                        .then(if (saved?.getOrNull(i) != null) Modifier.clickable { marking = saved[i] } else Modifier)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconTile(icon, color, 34.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Kỳ ${i + 1}", fontWeight = FontWeight.SemiBold)
                        val linked = existing?.paidTx?.get(i)?.let { id -> payments.firstOrNull { it.id == id } }
                        Text(
                            "Sao kê ${Format.date(p.statement)}" + when {
                                linked != null -> " · trả bằng khoản vào ${Format.dayMonth(linked.time)} (${shortMoney(linked.amount)})"
                                state == vn.vithe.domain.PortionPayState.PAID || state == vn.vithe.domain.PortionPayState.PARTIAL -> ""
                                billed -> " · chưa đánh dấu trả"
                                else -> ""
                            },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Format.money(p.total), fontWeight = FontWeight.Bold, color = if (state == vn.vithe.domain.PortionPayState.PAID) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface)
                        when (state) {
                            vn.vithe.domain.PortionPayState.PAID -> Tag(
                                if (paidAmount > p.total) "✓ đã trả · dư ${shortMoney(paidAmount - p.total)}" else "✓ đã trả", PositiveGreen, Modifier.padding(top = 3.dp),
                            )
                            vn.vithe.domain.PortionPayState.PARTIAL -> Tag("đã trả ${shortMoney(paidAmount)} · còn ${shortMoney(p.total - paidAmount)}", WarningAmber, Modifier.padding(top = 3.dp))
                            else -> Text(
                                if (p.fee > 0) "gốc ${Format.money(p.principal)} + phí ${Format.money(p.fee)}" else if (billed) "đã lên sao kê" else "chỉ gốc",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        if (existing != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (progress?.done == false && existing.settledOn == null) OutlinedButton(onClick = { settling = true }) { Text("Tất toán trước hạn") }
                TextButton(onClick = { onSave(null) }) { Text("Huỷ trả góp", color = MaterialTheme.colorScheme.error) }
            }
        }
    }

    Column(modifier.fillMaxSize()) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f)) {
            if (maxWidth >= 720.dp) {
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 12.dp, top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = main)
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 24.dp, top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = side)
                }
            } else {
                Column(Modifier.readableWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { main(); side() }
            }
        }
        androidx.compose.material3.Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
            androidx.compose.foundation.layout.Box(Modifier.readableWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                androidx.compose.material3.Button(onClick = { onSave(chosen) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text(if (existing == null) "Xác nhận trả góp $months tháng" else "Lưu thay đổi", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }

    if (askMonths) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askMonths = false },
            title = { Text("Số tháng") },
            text = { OutlinedTextField(text, { text = it.filter(Char::isDigit).take(2) }, label = { Text("2 – 60 tháng") }, singleLine = true) },
            confirmButton = { TextButton(onClick = { text.toIntOrNull()?.takeIf { it in 2..60 }?.let { months = it }; askMonths = false }) { Text("Chọn") } },
            dismissButton = { TextButton(onClick = { askMonths = false }) { Text("Huỷ") } },
        )
    }
    marking?.let { p ->
        val plan = existing ?: return@let
        PayPortionDialog(
            p, plan, payments,
            onDismiss = { marking = null },
            onSave = { amount, payId, newTime -> onMarkPaid(p.index, amount, payId, newTime); marking = null },
            onUnmark = { onUnmark(p.index); marking = null },
        )
    }
    if (settling && progress != null) {
        SettleDialog(progress, onDismiss = { settling = false }) { day, fee ->
            settling = false
            onSave(existing!!.copy(settledOn = day.toString(), settleFee = fee))
        }
    }
}

@Composable
private fun SumStat(label: String, value: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.08f)).padding(12.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
    }
}

/** Một cách trả, như thẻ lựa chọn của Techcombank: số tiền kỳ đầu và các kỳ sau in đậm, % nhập ngay trong thẻ. */
@Composable
private fun FeeOption(
    title: String,
    selected: Boolean,
    onSelect: () -> Unit,
    rate: String,
    onRate: (String) -> Unit,
    rateLabel: String,
    schedule: List<vn.vithe.domain.InstallmentPortion>,
    firstNote: String,
    restNote: String,
    modifier: Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    Card(
        modifier.clickable(onClick = onSelect),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = if (selected) accent.copy(alpha = 0.08f) else surfaceCard().containerColor),
        border = androidx.compose.foundation.BorderStroke(if (selected) 2.dp else 1.dp, if (selected) accent else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                androidx.compose.material3.RadioButton(selected, onSelect, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.height(12.dp))
            val head = schedule.firstOrNull()
            Text("Kỳ đầu", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(head?.let { Format.money(it.total) } ?: "—", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(firstNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (schedule.size > 1) {
                Spacer(Modifier.height(10.dp))
                Text("${schedule.size - 1} kỳ tiếp theo", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Format.money(schedule[1].total), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(restNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                rate, { v -> onRate(v.filter { it.isDigit() || it == ',' || it == '.' }.take(5)) },
                label = { Text(rateLabel) }, placeholder = { Text("0") }, suffix = { Text("%") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
            )
        }
    }
}

/**
 * Đánh dấu một kỳ góp đã trả: chọn khoản tiền vào đã có của thẻ (dư nợ đã giảm theo khoản đó),
 * hoặc ghi một khoản thanh toán mới (dư nợ giảm theo khoản mới). Số tiền là phần trả cho riêng kỳ này.
 */
@Composable
private fun PayPortionDialog(
    p: vn.vithe.domain.InstallmentPortion,
    plan: InstallmentPlan,
    payments: List<TransactionEntity>,
    onDismiss: () -> Unit,
    onSave: (amount: Long, paymentTxId: Long?, newPaymentTime: Long?) -> Unit,
    onUnmark: () -> Unit,
) {
    val zone = remember { ZoneId.systemDefault() }
    // Khoản tiền vào quanh hạn trả của kỳ (từ vài ngày trước ngày sao kê đến 50 ngày sau), gần ngày sao kê trước
    val candidates = remember(payments, p) {
        val from = p.statement.minusDays(5)
        val to = p.statement.plusDays(50)
        payments.filter { val d = Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate(); !d.isBefore(from) && !d.isAfter(to) }
            .sortedBy { it.time }
    }
    val usedBy = plan.paidTx.filterKeys { it != p.index }.entries.associate { (k, v) -> v to k }
    var picked by remember { mutableStateOf(plan.paidTx[p.index] ?: candidates.firstOrNull { it.id !in usedBy }?.id) }
    var newOne by remember { mutableStateOf(candidates.isEmpty()) }
    var newTime by remember { mutableStateOf(System.currentTimeMillis()) }
    var amount by remember { mutableStateOf((plan.paidFor(p).takeIf { it > 0 } ?: p.total).toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kỳ ${p.index + 1} · sao kê ${Format.dayMonth(p.statement)}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Cần trả ${Format.money(p.total)}. Trả bằng khoản tiền vào nào?", style = MaterialTheme.typography.bodyMedium)
                candidates.forEach { t ->
                    val on = !newOne && picked == t.id
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable { newOne = false; picked = t.id; if (plan.paidFor(p) <= 0) amount = minOf(p.total, t.amount).toString() }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(on, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text("+" + Format.money(t.amount), fontWeight = FontWeight.Bold, color = PositiveGreen)
                            Text(
                                Format.dateTime(t.time) + (usedBy[t.id]?.let { " · đã gắn kỳ ${it + 1}" } ?: ""),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                            )
                        }
                    }
                }
                if (candidates.isEmpty()) {
                    Text("Chưa có khoản tiền vào nào của thẻ này quanh hạn trả kỳ này.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(if (newOne) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { newOne = true }.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.RadioButton(newOne, onClick = null)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text("Ghi khoản thanh toán mới", fontWeight = FontWeight.SemiBold)
                        Text("Dư nợ thẻ giảm theo khoản này", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (newOne) DateField(newTime, { newTime = it }, "Ngày trả")
                AmountField(amount, { amount = it }, if (newOne) "Số tiền trả" else "Phần trả cho kỳ này")
                if (!newOne) {
                    Text(
                        "Khoản tiền vào lớn hơn (gồm cả chi tiêu khác) thì chỉ nhập phần trả cho kỳ góp này. Dư nợ đã giảm theo khoản tiền vào, không trừ thêm.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = (amount.toLongOrNull() ?: 0) > 0 && (newOne || picked != null),
                onClick = { onSave(amount.toLong(), if (newOne) null else picked, if (newOne) newTime else null) },
            ) { Text("Đánh dấu đã trả") }
        },
        dismissButton = {
            Row {
                if (plan.paidFor(p) > 0) TextButton(onClick = onUnmark) { Text("Bỏ đánh dấu", color = NegativeRed) }
                TextButton(onClick = onDismiss) { Text("Huỷ") }
            }
        },
    )
}

@Composable
private fun SettleDialog(p: InstallmentProgress, onDismiss: () -> Unit, onSave: (LocalDate, Long) -> Unit) {
    var time by remember { mutableStateOf(System.currentTimeMillis()) }
    var fee by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tất toán trước hạn") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Gốc còn lại ${Format.money(p.remainingPrincipal)} sẽ lên sao kê kế tiếp. Phí các kỳ chưa đến không thu nữa.", style = MaterialTheme.typography.bodySmall)
                DateField(time, { time = it }, "Ngày tất toán")
                AmountField(fee, { fee = it }, "Phí tất toán (theo ngân hàng)")
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate(), fee.toLongOrNull() ?: 0) }) { Text("Lưu") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Huỷ") } },
    )
}

/** Tiến độ một khoản trả góp: đã góp mấy kỳ, còn lại bao nhiêu, kỳ tới bao nhiêu. */
@Composable
fun InstallmentSummary(p: InstallmentProgress, modifier: Modifier = Modifier, title: String? = null) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).padding(vertical = 4.dp)) {
        title?.let { Text(it, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${p.plan.months} kỳ · ${p.plan.feeMode.label.lowercase()} · phí ${Format.money(p.totalFee)}" + if (p.plan.settledOn != null) " · tất toán" else "",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
            )
            Text("trả ${p.paidCount}/${p.portions.size} kỳ", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { p.paidCount.toFloat() / p.portions.size.coerceAtLeast(1) },
            color = PositiveGreen, drawStopIndicator = {}, gapSize = 0.dp,
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            p.nextUnpaid?.let { "Kỳ ${it.index + 1} (sao kê ${Format.dayMonth(it.statement)}): còn ${Format.money(it.total - p.plan.paidFor(it))} · gốc còn ${Format.money(p.principalLeftToPay)}" } ?: "Đã trả hết các kỳ",
            style = MaterialTheme.typography.bodySmall,
        )
        if (p.unpaidBilled.isNotEmpty()) {
            Text(
                "${p.unpaidBilled.size} kỳ đã lên sao kê chưa đánh dấu trả: ${p.unpaidBilled.joinToString { "kỳ ${it.index + 1}" }}",
                style = MaterialTheme.typography.bodySmall, color = NegativeRed, fontWeight = FontWeight.Medium,
            )
        }
    }
}

/** Khối "Đang trả góp" trên trang thẻ. */
@Composable
fun InstallmentsCard(card: CardEntity, txs: List<TransactionEntity>, onOpenTx: (Long) -> Unit) {
    val today = remember { LocalDate.now() }
    val list = remember(txs, card) {
        txs.filter { it.cardId == card.id }.mapNotNull { Installments.progress(it, card, today) }.filter { !it.allPaid }.sortedBy { it.nextUnpaid?.statement }
    }
    if (list.isEmpty()) return
    // Kỳ sớm nhất chưa trả đủ của từng khoản, gom theo ngày sao kê: số còn phải trả
    val nextTotal = list.mapNotNull { p -> p.nextUnpaid?.let { it.statement to (it.total - p.plan.paidFor(it)) } }
        .groupBy({ it.first }, { it.second }).minByOrNull { it.key }
    Card(Modifier.fillMaxWidth(), colors = surfaceCard(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Đang trả góp", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                Text("còn ${Format.money(list.sumOf { it.principalLeftToPay })}", fontWeight = FontWeight.SemiBold)
            }
            nextTotal?.let { (day, portions) ->
                Text("Sao kê ${Format.dayMonth(day)} còn góp ${Format.money(portions.sum())}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            list.forEach { p ->
                Spacer(Modifier.height(8.dp))
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onOpenTx(p.tx.id) }) {
                    InstallmentSummary(p, title = "${p.tx.merchant.ifBlank { "Khoản chi" }} · ${Format.money(p.tx.amount)}")
                }
            }
        }
    }
}

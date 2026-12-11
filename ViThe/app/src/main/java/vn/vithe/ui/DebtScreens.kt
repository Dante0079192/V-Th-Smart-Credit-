@file:OptIn(ExperimentalMaterial3Api::class)

package vn.vithe.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SouthWest
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import vn.vithe.domain.Categorizer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vn.vithe.data.DebtEntryEntity
import vn.vithe.data.DebtKind
import vn.vithe.domain.Debts

/** Sổ nợ: người dùng chung thẻ còn nợ bao nhiêu, ở thẻ nào, những khoản nào, đã trả những lần nào. */
@Composable
fun DebtScreen(vm: AppViewModel, onBack: (() -> Unit)?, onOpenTx: (Long) -> Unit, onPickTxs: () -> Unit) {
    val ledger by vm.ledger.collectAsStateWithLifecycle()
    val name by vm.debtorName.collectAsStateWithLifecycle()
    val cards by vm.cards.collectAsStateWithLifecycle()
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val learned by vm.learnedCategories.collectAsStateWithLifecycle()
    val cardShort = remember(cards) { cards.associate { it.id to "${it.bank.short} ·${it.last4}" } }
    val txById = remember(txs) { txs.associateBy { it.id } }
    val chargeById = remember(ledger) { ledger.charges.associateBy { it.entry.id } }
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(0) }
    var editingPayment by remember { mutableStateOf<DebtEntryEntity?>(null) }
    var newPayment by remember { mutableStateOf(false) }
    var newCharge by remember { mutableStateOf(false) }
    var manualCharge by remember { mutableStateOf<Debts.Charge?>(null) }
    var addMenu by remember { mutableStateOf(false) }
    // Tìm kiếm và lọc như tab Giao dịch (thẻ, thời gian, danh mục); "Nợ cũ" lọc riêng vì không gắn thẻ
    val filter by vm.debtFilter.collectAsStateWithLifecycle()
    fun update(f: (vn.vithe.domain.TxFilter) -> vn.vithe.domain.TxFilter) { vm.debtFilter.value = f(vm.debtFilter.value) }
    var manualOnly by rememberSaveable { mutableStateOf(false) }
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val cycleStarts = remember(statuses) { statuses.associate { it.card.id to it.lastStatementDate.plusDays(1) } }
    val zone = remember { java.time.ZoneId.systemDefault() }
    val today = remember { java.time.LocalDate.now() }
    fun cardOf(c: Debts.Charge): Long = c.tx?.cardId ?: 0L
    /** Khoản nợ nhập tay chưa có giao dịch: dựng giao dịch tạm (id âm) để dùng chung bộ lọc. */
    fun asTx(c: Debts.Charge) = c.tx ?: vn.vithe.data.TransactionEntity(
        id = -c.entry.id, cardId = null, amount = c.amount, type = vn.vithe.data.TxType.EXPENSE, merchant = c.label, note = c.entry.note, time = c.time,
    )
    val shownCharges = remember(ledger, filter, manualOnly, learned, cycleStarts) {
        val ids = filter.apply(ledger.charges.map(::asTx), today, zone, cycleStarts) { Categorizer.of(it, learned) }.map { it.id }.toSet()
        ledger.charges.filter { asTx(it).id in ids && (!manualOnly || it.tx == null) }.map { it.entry.id }.toSet()
    }
    fun paymentSource(p: Debts.Payment) = p.entry.txId?.let(txById::get)?.let { tx -> "Vào thẻ ${tx.cardId?.let(cardShort::get) ?: ""}".trim() }
        ?: p.entry.note.ifBlank { "Nhập tay" }
    val shownPayments = remember(ledger, filter, txs) {
        val pseudo = ledger.payments.map { p ->
            vn.vithe.data.TransactionEntity(
                id = -p.entry.id, cardId = p.entry.txId?.let(txById::get)?.cardId, amount = p.entry.amount, type = vn.vithe.data.TxType.PAYMENT,
                merchant = paymentSource(p), note = p.entry.note, time = p.entry.time,
            )
        }
        filter.copy(categories = emptySet()).apply(pseudo, today, zone, cycleStarts).map { -it.id }.toSet()
    }
    val byCard = remember(ledger) { ledger.open.groupBy(::cardOf) }
    // Khoản đã lên sao kê (quẹt đến hết ngày chốt gần nhất của thẻ): phải trả trước hạn thanh toán sắp tới
    val statusById = remember(statuses) { statuses.associateBy { it.card.id } }
    fun onStatement(c: Debts.Charge): Boolean {
        val tx = c.tx ?: return false
        val start = cycleStarts[tx.cardId] ?: return false
        return Format.toLocal(tx.time).toLocalDate().isBefore(start)
    }
    val dueCharges = remember(ledger, statuses) { ledger.open.filter(::onStatement) }
    fun cardDue(c: Debts.Charge) = c.tx?.cardId?.let(statusById::get)?.let { st ->
        "${st.card.bank.short} ·${st.card.last4} (sao kê ${Format.dayMonth(st.lastStatementDate)}, hạn ${Format.dayMonth(st.dueDate)})"
    }
    fun share() {
        val shown = ledger.open.filter { it.entry.id in shownCharges }
        val text = when {
            filter.period == vn.vithe.domain.Period.STATEMENTED ->
                Debts.statement(ledger, name, Format::money, { Format.dayMonth(it) }, ::cardDue, shown, "$name cần trả theo sao kê: ${Format.money(shown.sumOf { it.remaining })}")
            filter.isActive || manualOnly ->
                Debts.statement(ledger, name, Format::money, { Format.dayMonth(it) }, { c -> c.tx?.cardId?.let(cardShort::get) }, shown)
            else -> Debts.statement(ledger, name, Format::money, { Format.dayMonth(it) }, card = { c -> c.tx?.cardId?.let(cardShort::get) })
        }
        copy(context, text)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sổ nợ") },
                navigationIcon = { onBack?.let { IconButton(onClick = it) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } } },
            )
        },
    ) { pad ->
        val summary: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
            item { Box(Modifier.appear(0)) { DebtHero(ledger, name) } }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.appear(1)) {
                    QuickAction(Icons.Default.Payments, "$name trả nợ", PositiveGreen, Modifier.weight(1f)) { newPayment = true }
                    QuickAction(Icons.Default.AddCircle, "Thêm khoản nợ", Accent.blue, Modifier.weight(1f)) { addMenu = true }
                    QuickAction(Icons.Default.Share, "Gửi bảng kê", Accent.violet, Modifier.weight(1f)) { share() }
                }
            }
            if (dueCharges.isNotEmpty()) {
                item {
                    val active = filter.period == vn.vithe.domain.Period.STATEMENTED
                    val nextDue = dueCharges.mapNotNull { c -> c.tx?.cardId?.let(statusById::get)?.dueDate }.minOrNull()
                    Card(
                        Modifier.fillMaxWidth().pressClick {
                            update { it.copy(period = if (active) vn.vithe.domain.Period.ALL else vn.vithe.domain.Period.STATEMENTED) }; tab = 0
                        },
                        colors = surfaceCard(),
                        shape = RoundedCornerShape(22.dp),
                        border = androidx.compose.foundation.BorderStroke(if (active) 2.dp else 1.dp, NegativeRed.copy(alpha = if (active) 0.9f else 0.45f)),
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconTile(Icons.Default.HourglassEmpty, NegativeRed, 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Cần trả theo sao kê", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                AnimatedMoney(dueCharges.sumOf { it.remaining }, MaterialTheme.typography.titleLarge, NegativeRed)
                                Text(
                                    "${dueCharges.size} khoản đã lên sao kê" + (nextDue?.let { " · hạn gần nhất ${Format.dayMonth(it)}" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Tag(if (active) "✓ Đang lọc" else "Lọc", NegativeRed)
                        }
                    }
                }
            }
            if (byCard.isNotEmpty()) {
                item { GroupTitle("Đang nợ theo thẻ", null) }
                item {
                    val maxOwed = byCard.values.maxOf { l -> l.sumOf { it.remaining } }.coerceAtLeast(1)
                    Card(
                        Modifier.fillMaxWidth(), colors = surfaceCard(), shape = RoundedCornerShape(22.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = if (isDarkUi) 0.dp else 1.dp),
                    ) {
                        byCard.entries.sortedByDescending { e -> e.value.sumOf { it.remaining } }.forEachIndexed { i, (cardId, list) ->
                            if (i > 0) HorizontalDivider(Modifier.padding(start = 76.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            val card = cards.firstOrNull { it.id == cardId }
                            val owed = list.sumOf { it.remaining }
                            val active = if (cardId == 0L) manualOnly else filter.cardIds == setOf(cardId)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                                    .background(if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent)
                                    .clickable {
                                        if (cardId == 0L) manualOnly = !active
                                        else { manualOnly = false; update { it.copy(cardIds = if (active) emptySet() else setOf(cardId)) } }
                                        tab = 0
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                            ) {
                                if (card != null) MiniCard(card, width = 48.dp) else IconTile(Icons.Default.History, MaterialTheme.colorScheme.outline, 42.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(card?.let { "${it.name} ·${it.last4}" } ?: "Nợ cũ, không gắn thẻ", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                    Spacer(Modifier.height(6.dp))
                                    AnimatedBar(owed.toFloat() / maxOwed, NegativeRed, height = 5.dp)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(Format.money(owed), fontWeight = FontWeight.Bold, color = NegativeRed)
                                    // Phần đã lên sao kê của thẻ này và hạn trả
                                    val due = list.filter(::onStatement).sumOf { it.remaining }
                                    val st = statusById[cardId]
                                    if (due > 0 && st != null) Tag("sao kê ${shortMoney(due)} · hạn ${Format.dayMonth(st.dueDate)}", WarningAmber, Modifier.padding(top = 3.dp))
                                    else Text("${list.size} khoản", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                                }
                            }
                        }
                    }
                }
            }
        }
        val listing: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
            item {
                FilterBar(filter, cards, ::update, showDirection = false, horizontalPadding = 0.dp, placeholder = "Tìm khoản nợ, nơi giao dịch, ghi chú")
            }
            if (filter.isActive || manualOnly) {
                item {
                    val open = ledger.open.filter { it.entry.id in shownCharges }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Đang lọc: ${open.size} khoản chưa trả · ${Format.money(open.sumOf { it.remaining })}",
                            style = MaterialTheme.typography.labelLarge, color = Accent.blue, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                        )
                        if (manualOnly) {
                            FilterChip(selected = true, onClick = { manualOnly = false }, label = { Text("Nợ cũ") },
                                trailingIcon = { Icon(Icons.Default.Close, "Bỏ lọc", Modifier.size(16.dp)) })
                        }
                    }
                }
            }
            item {
                val labels = listOf("Chưa trả · ${ledger.open.count { it.entry.id in shownCharges }}", "Đã trả", "Lịch sử trả")
                PillTabs(labels, tab, Modifier.padding(top = 4.dp)) { tab = it }
            }
            if (tab != 2) {
                val all = if (tab == 0) ledger.open.sortedByDescending { it.time } else ledger.charges.filter { it.settled }.sortedByDescending { it.time }
                val list = all.filter { it.entry.id in shownCharges }
                if (list.isEmpty()) {
                    item {
                        EmptyState(
                            if (filter.isActive || manualOnly) Icons.Default.SearchOff else if (tab == 0) Icons.Default.TaskAlt else Icons.Default.HourglassEmpty,
                            when {
                                filter.isActive || manualOnly -> "Không có khoản nào khớp bộ lọc"
                                tab == 0 -> "$name không còn khoản nào chưa trả"
                                else -> "Chưa có khoản nào trả xong"
                            },
                        )
                    }
                }
                list.groupBy { Format.toLocal(it.time).toLocalDate() }.entries.forEachIndexed { order, (day, dayList) ->
                    item(key = "d$tab$day") {
                        Box(Modifier.animateItem().appear(order)) {
                        DayCard(Format.dayLabel(day), Format.money(dayList.sumOf { if (tab == 0) it.remaining else it.amount }), if (tab == 0) NegativeRed else MaterialTheme.colorScheme.onSurfaceVariant) {
                            dayList.forEachIndexed { i, c ->
                                if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                ChargeRow(c, c.tx?.cardId?.let(cardShort::get), c.tx?.let { Categorizer.of(it, learned) }) {
                                    val txId = c.entry.txId
                                    if (txId != null) onOpenTx(txId) else manualCharge = c
                                }
                            }
                        }
                        }
                    }
                }
            } else {
                val list = ledger.payments.filter { it.entry.id in shownPayments }.sortedByDescending { it.entry.time }
                if (list.isEmpty()) item { EmptyState(Icons.Default.Payments, "Chưa có lần $name trả nào") }
                list.groupBy { Format.toLocal(it.entry.time).toLocalDate() }.entries.forEachIndexed { order, (day, dayList) ->
                    item(key = "p$day") {
                        Box(Modifier.animateItem().appear(order)) {
                        DayCard(Format.dayLabel(day), "+" + Format.money(dayList.sumOf { it.entry.amount }), PositiveGreen) {
                            dayList.forEachIndexed { i, p ->
                                if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                val source = paymentSource(p)
                                val items = p.allocations.mapNotNull { chargeById[it.chargeId]?.label } +
                                    p.auto.keys.mapNotNull { id -> chargeById[id]?.label?.let { "$it (tự cấn)" } }
                                PaymentRow(p, name, source, items) {
                                    val txId = p.entry.txId
                                    if (txId != null) onOpenTx(txId) else editingPayment = p.entry
                                }
                            }
                        }
                        }
                    }
                }
            }
        }
        val top = pad.calculateTopPadding() + 4.dp
        val bottom = pad.calculateBottomPadding() + 24.dp
        if (isWide()) {
            // Màn hình rộng (màn trong máy gập): tổng quan bên trái, danh sách bên phải, cuộn riêng
            Row(Modifier.fillMaxSize()) {
                LazyColumn(
                    Modifier.weight(0.42f),
                    contentPadding = PaddingValues(start = 24.dp, end = 12.dp, top = top, bottom = bottom),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = summary,
                )
                LazyColumn(
                    Modifier.weight(0.58f),
                    contentPadding = PaddingValues(start = 12.dp, end = 24.dp, top = top, bottom = bottom),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = listing,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.readableWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top, bottom = bottom),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                summary()
                listing()
            }
        }
    }

    if (newPayment || editingPayment != null) {
        PaymentDialog(
            ledger, name, cardShort, editingPayment,
            onDismiss = { newPayment = false; editingPayment = null },
            onSave = { e, alloc -> vm.savePayment(e, alloc); newPayment = false; editingPayment = null },
            onDelete = { id -> vm.deleteDebtEntry(id); editingPayment = null },
        )
    }
    if (addMenu) {
        AlertDialog(
            onDismissRequest = { addMenu = false },
            title = { Text("Thêm khoản $name nợ") },
            text = {
                Column {
                    ListItem(
                        leadingContent = { IconCircle(Icons.Default.Receipt, MaterialTheme.colorScheme.primary) },
                        headlineContent = { Text("Chọn từ giao dịch") },
                        supportingContent = { Text("Tích các khoản chi $name đã quẹt, biết rõ nợ ở thẻ nào") },
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { addMenu = false; onPickTxs() },
                    colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent))
                    ListItem(
                        leadingContent = { IconCircle(Icons.Default.Edit, MaterialTheme.colorScheme.outline) },
                        headlineContent = { Text("Nhập tay") },
                        supportingContent = { Text("Khoản từ trước khi dùng app, không có giao dịch") },
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { addMenu = false; newCharge = true },
                    colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent))
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { addMenu = false }) { Text("Huỷ") } },
        )
    }
    if (newCharge) ManualChargeDialog(name, onDismiss = { newCharge = false }) { amount, time, note ->
        vm.addManualCharge(amount, time, note); newCharge = false
    }
    manualCharge?.let { c ->
        AlertDialog(
            onDismissRequest = { manualCharge = null },
            title = { Text(c.label) },
            text = { Text("Khoản nợ nhập tay ngày ${Format.date(c.time)}: ${Format.money(c.amount)}, đã trả ${Format.money(c.paid)}. Xoá khoản này thì phần đã cấn trở thành tiền trả trước.") },
            confirmButton = { TextButton(onClick = { vm.deleteDebtEntry(c.entry.id); manualCharge = null }) { Text("Xoá khoản nợ", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { manualCharge = null }) { Text("Đóng") } },
        )
    }
}

/** Khối đầu trang dạng thẻ gradient như tab Thẻ / Giao dịch: số đang nợ nổi bật, tiến độ đã trả, vài con số phụ. */
@Composable
private fun DebtHero(ledger: Debts.Ledger, name: String) {
    val paidPart = (ledger.totalCharged - ledger.owed.coerceAtLeast(0)).coerceAtLeast(0)
    val ratio = if (ledger.totalCharged > 0) (paidPart.toFloat() / ledger.totalCharged).coerceIn(0f, 1f) else 0f
    HeroCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(46.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(name.take(1).uppercase(), color = OnHero.text, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (ledger.owed >= 0) "$name đang nợ bạn" else "$name đã trả dư", style = MaterialTheme.typography.labelLarge, color = OnHero.muted)
                AnimatedMoney(kotlin.math.abs(ledger.owed), MaterialTheme.typography.headlineLarge, if (ledger.owed > 0) OnHero.text else OnHero.green)
            }
        }
        if (ledger.totalCharged > 0) {
            Spacer(Modifier.height(16.dp))
            AnimatedBar(ratio, OnHero.green, track = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.16f), height = 8.dp)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth()) {
                Text("Đã trả ${Format.money(paidPart)} · ${(ratio * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = OnHero.muted, modifier = Modifier.weight(1f))
                Text("Tổng nợ ${Format.money(ledger.totalCharged)}", style = MaterialTheme.typography.bodySmall, color = OnHero.muted)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
            val stat: @Composable (String, String, androidx.compose.ui.graphics.Color, Modifier) -> Unit = { label, value, color, m ->
                GlassStat(null, label, m.fillMaxHeight()) {
                    Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
                }
            }
            stat("Chưa trả", "${ledger.open.size} khoản", OnHero.red, Modifier.weight(1f))
            val oldest = ledger.open.minByOrNull { it.time }
            stat(
                "Cũ nhất",
                oldest?.let { "${java.time.temporal.ChronoUnit.DAYS.between(Format.toLocal(it.time).toLocalDate(), java.time.LocalDate.now())} ngày" } ?: "—",
                OnHero.gold, Modifier.weight(1f),
            )
            if (ledger.unallocated > 0) stat("Trả trước", shortMoney(ledger.unallocated), OnHero.green, Modifier.weight(1f))
            else stat("Đã trả", "${ledger.payments.size} lần", OnHero.green, Modifier.weight(1f))
        }
    }
}

/** Thẻ nền trắng nổi trên nền xám nhạt, giống các app thu chi. */
@Composable
internal fun surfaceCard(): androidx.compose.material3.CardColors {
    // Chế độ tối: nền thấp nhất gần như đen, trùng nền màn hình; dùng nền sáng hơn để thẻ vẫn tách khối
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return CardDefaults.cardColors(
        containerColor = if (dark) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLowest,
    )
}

/** Nút thao tác nhanh: biểu tượng tròn màu và nhãn ngắn. */
@Composable
private fun QuickAction(icon: ImageVector, label: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier, onClick: () -> Unit) {
    Card(
        modifier.pressClick(onClick), shape = RoundedCornerShape(20.dp),
        colors = surfaceCard(), elevation = CardDefaults.cardElevation(defaultElevation = if (isDarkUi) 0.dp else 1.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            IconTile(icon, color, 44.dp)
            Spacer(Modifier.height(8.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun IconCircle(icon: ImageVector, color: androidx.compose.ui.graphics.Color, size: androidx.compose.ui.unit.Dp = 36.dp) {
    // Cùng kiểu ô bo góc với biểu tượng danh mục và đầu khối
    IconTile(icon, color, size)
}

@Composable
internal fun GroupTitle(text: String, trailing: String?) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        trailing?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline) }
    }
}

/** Nhóm theo ngày: tiêu đề ngày và tổng, các dòng nằm chung một thẻ, ngăn bằng đường kẻ. */
@Composable
internal fun DayCard(title: String, total: String, totalColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant, content: @Composable () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(total, style = MaterialTheme.typography.labelLarge, color = totalColor, fontWeight = FontWeight.SemiBold)
        }
        Card(
            Modifier.fillMaxWidth(), colors = surfaceCard(), shape = RoundedCornerShape(22.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = if (isDarkUi) 0.dp else 1.dp),
        ) { content() }
    }
}

@Composable
private fun ChargeRow(c: Debts.Charge, cardLabel: String?, category: vn.vithe.domain.Category?, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        if (category != null) CategoryBadge(category, 42.dp) else IconTile(Icons.Default.History, MaterialTheme.colorScheme.outline, 42.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(c.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                listOfNotNull(cardLabel ?: if (c.tx == null) "Nợ cũ" else null, c.tx?.let { Format.time(it.time) }, category?.label).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            )
            if (c.paid > 0 && !c.settled) {
                Spacer(Modifier.height(6.dp))
                AnimatedBar((c.paid.toFloat() / c.amount).coerceIn(0f, 1f), PositiveGreen, Modifier.fillMaxWidth(0.7f), height = 4.dp)
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                Format.money(if (c.settled) c.amount else c.remaining),
                style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold,
                color = if (c.settled) MaterialTheme.colorScheme.outline else NegativeRed,
                textDecoration = if (c.settled) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
            )
            when {
                c.settled -> Tag("✓ Đã trả", PositiveGreen, Modifier.padding(top = 4.dp))
                c.paid > 0 -> Tag("đã trả ${shortMoney(c.paid)}/${shortMoney(c.amount)}", PositiveGreen, Modifier.padding(top = 4.dp))
            }
            if (c.autoPaid > 0) {
                Tag("cấn từ tiền dư ${shortMoney(c.autoPaid)}", Accent.blue, Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun PaymentRow(p: Debts.Payment, name: String, source: String, items: List<String>, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        IconTile(Icons.Default.SouthWest, PositiveGreen, 42.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("$name trả nợ", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(listOf(source, Format.time(p.entry.time)).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            if (items.isNotEmpty()) {
                Text(
                    "Cấn: " + items.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text("+" + Format.money(p.entry.amount), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = PositiveGreen)
            if (p.unallocated > 0) Tag("dư ${shortMoney(p.unallocated)}", Accent.blue, Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
internal fun StatusPill(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
internal fun EmptyState(icon: ImageVector, text: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconCircle(icon, MaterialTheme.colorScheme.outline, 64.dp)
        Spacer(Modifier.height(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Các khoản có thể cấn cho một lần trả: còn nợ, hoặc đang được chính lần trả này cấn (khi sửa). */
fun pickableCharges(ledger: Debts.Ledger, own: Map<Long, Long>): List<Debts.Charge> =
    ledger.charges.map { c -> c.copy(paid = c.paid - (own[c.entry.id] ?: 0)) }
        .filter { !it.settled }
        .sortedBy { it.time }

/**
 * Chọn các khoản cấn trừ. Thứ tự chọn là thứ tự trừ: khoản trước trừ đủ, khoản cuối có thể trừ một phần.
 * Khoản bằng đúng số tiền được đánh dấu "khớp số tiền".
 */
@Composable
fun ChargePicker(charges: List<Debts.Charge>, amount: Long, picked: SnapshotStateList<Long>, cardLabels: Map<Long, String> = emptyMap()) {
    val byId = charges.associateBy { it.entry.id }
    val allocation = Debts.allocate(amount, picked.mapNotNull(byId::get))
    val allocated = allocation.values.sum()
    Text("Cấn trừ khoản nào?", style = MaterialTheme.typography.labelLarge)
    if (charges.isEmpty()) Text("Không còn khoản nợ nào chưa trả.", style = MaterialTheme.typography.bodySmall)
    // Khoản khớp số tiền lên đầu, còn lại cũ trước
    charges.sortedByDescending { it.remaining == amount && amount > 0 }.take(40).forEach { c ->
        val id = c.entry.id
        val on = id in picked
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable { if (on) picked.remove(id) else picked.add(id) },
        ) {
            Checkbox(on, onCheckedChange = { if (on) picked.remove(id) else picked.add(id) })
            Column(Modifier.weight(1f)) {
                Text(c.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(
                        c.tx?.cardId?.let(cardLabels::get), Format.dayMonth(c.time), Format.money(c.amount),
                        if (c.paid > 0) "còn ${Format.money(c.remaining)}" else null,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when {
                on -> Text(
                    allocation[id]?.let { "trừ ${Format.money(it)}" } ?: "không còn tiền để trừ",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (allocation[id] != null) PositiveGreen else MaterialTheme.colorScheme.error,
                )
                c.remaining == amount && amount > 0 -> Text("khớp số tiền", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
            }
        }
    }
    val left = amount - allocated
    Text(
        when {
            picked.isEmpty() -> "Chưa chọn khoản nào: cả ${Format.money(amount)} ghi là trả trước."
            left > 0 -> "Cấn ${Format.money(allocated)}, còn ${Format.money(left)} ghi là trả trước."
            else -> "Cấn đủ ${Format.money(allocated)}."
        },
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.SemiBold,
    )
}

/** Ghi nhận / sửa một lần trả nhập tay (chuyển khoản, tiền mặt). */
@Composable
private fun PaymentDialog(
    ledger: Debts.Ledger,
    name: String,
    cardLabels: Map<Long, String>,
    existing: DebtEntryEntity?,
    onDismiss: () -> Unit,
    onSave: (DebtEntryEntity, Map<Long, Long>) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val own = remember(existing, ledger) {
        existing?.let { e -> ledger.payments.firstOrNull { it.entry.id == e.id }?.allocations?.associate { it.chargeId to it.amount } }.orEmpty()
    }
    var amount by rememberSaveable { mutableStateOf(existing?.amount?.toString() ?: "") }
    var time by rememberSaveable { mutableStateOf(existing?.time ?: System.currentTimeMillis()) }
    var note by rememberSaveable { mutableStateOf(existing?.note ?: "") }
    val picked = remember { mutableStateListOf<Long>().apply { addAll(own.keys) } }
    val all = remember(ledger, own) { pickableCharges(ledger, own) }
    // Lọc theo thẻ để dễ nhớ khoản nào: null = tất cả
    var cardId by remember { mutableStateOf<Long?>(null) }
    val cardIds = remember(all) { all.mapNotNull { it.tx?.cardId }.distinct() }
    val charges = all.filter { cardId == null || it.tx?.cardId == cardId || it.entry.id in picked }
    val value = amount.toLongOrNull() ?: 0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "$name trả nợ" else "Sửa lần trả") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountField(amount, { amount = it }, "Số tiền $name trả")
                DateField(time, { time = it }, "Ngày trả")
                OutlinedTextField(note, { note = it.take(100) }, label = { Text("Ghi chú (VD: chuyển khoản, tiền mặt)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (value > 0 && cardIds.size > 1) {
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item { FilterChip(selected = cardId == null, onClick = { cardId = null }, label = { Text("Tất cả thẻ") }) }
                        items(cardIds) { id ->
                            FilterChip(selected = cardId == id, onClick = { cardId = id }, label = { Text(cardLabels[id] ?: "Thẻ") })
                        }
                    }
                }
                if (value > 0) ChargePicker(charges, value, picked, cardLabels)
            }
        },
        confirmButton = {
            TextButton(enabled = value > 0, onClick = {
                val byId = all.associateBy { it.entry.id }
                val entry = (existing ?: DebtEntryEntity(kind = DebtKind.PAYMENT, amount = value, time = time)).copy(amount = value, time = time, note = note.trim())
                onSave(entry, Debts.allocate(value, picked.mapNotNull(byId::get)))
            }) { Text("Lưu") }
        },
        dismissButton = {
            Row {
                if (existing != null) TextButton(onClick = { onDelete(existing.id) }) { Text("Xoá", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Huỷ") }
            }
        },
    )
}

/** Khoản nợ từ trước khi dùng app: không gắn giao dịch nào. */
@Composable
private fun ManualChargeDialog(name: String, onDismiss: () -> Unit, onSave: (Long, Long, String) -> Unit) {
    var amount by rememberSaveable { mutableStateOf("") }
    var time by rememberSaveable { mutableStateOf(System.currentTimeMillis()) }
    var note by rememberSaveable { mutableStateOf("") }
    val value = amount.toLongOrNull() ?: 0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thêm khoản $name nợ") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountField(amount, { amount = it }, "Số tiền")
                DateField(time, { time = it }, "Ngày")
                OutlinedTextField(note, { note = it.take(100) }, label = { Text("Nội dung (VD: nợ cũ tháng 9)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Chỉ ghi vào sổ nợ, không tạo giao dịch thẻ.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = value > 0, onClick = { onSave(value, time, note.trim().ifBlank { "Nợ cũ" }) }) { Text("Thêm") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Huỷ") } },
    )
}

/** Khối trên Tổng quan: chỉ hiện khi đã có dữ liệu sổ nợ. */
@Composable
fun DebtSummaryCard(ledger: Debts.Ledger, name: String, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().pressClick(onClick), colors = surfaceCard(), shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDarkUi) 0.dp else 1.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Default.People, Accent.pink, 44.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Sổ nợ · $name", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (ledger.owed > 0) AnimatedMoney(ledger.owed, MaterialTheme.typography.titleLarge, NegativeRed)
                else Text("$name không còn nợ", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = PositiveGreen)
                if (ledger.open.isNotEmpty()) {
                    val oldest = ledger.open.first()
                    Text(
                        "${ledger.open.size} khoản chưa trả · cũ nhất ${Format.dayMonth(oldest.time)}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
        }
    }
}

private fun copy(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Bảng kê nợ", text))
    Toast.makeText(context, "Đã chép bảng kê, dán vào Zalo / tin nhắn để gửi", Toast.LENGTH_SHORT).show()
}

/** Tích các khoản chi người kia đã quẹt để ghi nợ cùng lúc. Chỉ hiện khoản chi chưa ghi nợ. */
@Composable
fun DebtPickScreen(vm: AppViewModel, onBack: () -> Unit) {
    val ledger by vm.ledger.collectAsStateWithLifecycle()
    val name by vm.debtorName.collectAsStateWithLifecycle()
    val cards by vm.cards.collectAsStateWithLifecycle()
    val txs by vm.transactions.collectAsStateWithLifecycle()
    var cardId by rememberSaveable { mutableStateOf<Long?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val picked = remember { mutableStateListOf<Long>() }
    val charged = remember(ledger) { ledger.charges.mapNotNull { it.entry.txId }.toSet() }
    val candidates = remember(txs, charged, cardId, query) {
        val q = vn.vithe.parser.NotificationParser.fold(query.trim())
        txs.filter { it.type == vn.vithe.data.TxType.EXPENSE && it.cardId != null && !it.needsReview && it.id !in charged }
            .filter { cardId == null || it.cardId == cardId }
            .filter { q.isEmpty() || vn.vithe.parser.NotificationParser.fold(it.merchant + " " + it.note).contains(q) }
            .sortedByDescending { it.time }
    }
    val byDay = remember(candidates) { candidates.groupBy { Format.toLocal(it.time).toLocalDate() } }
    val txById = remember(txs) { txs.associateBy { it.id } }
    val total = picked.sumOf { txById[it]?.amount ?: 0 }
    val cardNames = remember(cards) { cards.associate { it.id to "${it.bank.short} ${it.name} ·${it.last4}" } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (picked.isEmpty()) "Chọn khoản $name nợ" else "Đã chọn ${picked.size} · ${Format.money(total)}") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } },
                actions = {
                    TextButton(enabled = picked.isNotEmpty(), onClick = { vm.chargeTxs(picked.toList()); onBack() }) { Text("Ghi nợ") }
                },
            )
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.readableWidth(),
            contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = 24.dp),
        ) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(query, { query = it }, placeholder = { Text("Tìm nơi giao dịch, ghi chú") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item { androidx.compose.material3.FilterChip(selected = cardId == null, onClick = { cardId = null }, label = { Text("Tất cả thẻ") }) }
                        items(cards, key = { it.id }) { c ->
                            androidx.compose.material3.FilterChip(selected = cardId == c.id, onClick = { cardId = c.id }, label = { Text("${c.bank.short} ·${c.last4}") })
                        }
                    }
                    Text("Đơn đã ghi nợ không hiện ở đây. Sửa số tiền nợ một phần trong màn sửa giao dịch.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (candidates.isEmpty()) item { Text("Không có khoản chi nào chưa ghi nợ.", Modifier.padding(16.dp)) }
            byDay.forEach { (day, list) ->
                item(key = "d$day") {
                    val allOn = list.all { it.id in picked }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer)
                            .clickable { if (allOn) picked.removeAll(list.map { it.id }) else list.forEach { if (it.id !in picked) picked.add(it.id) } }
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Text(Format.dayLabel(day), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        Text(if (allOn) "Bỏ chọn ngày" else "Chọn cả ngày", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
                items(list, key = { it.id }) { tx ->
                    val on = tx.id in picked
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { if (on) picked.remove(tx.id) else picked.add(tx.id) }.padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Checkbox(on, { if (on) picked.remove(tx.id) else picked.add(tx.id) })
                        Column(Modifier.weight(1f)) {
                            Text(tx.merchant.ifBlank { "Khoản chi" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(tx.cardId?.let(cardNames::get), Format.time(tx.time)).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(Format.money(tx.amount), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(end = 8.dp))
                    }
                }
            }
        }
    }
}

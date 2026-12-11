@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package vn.vithe.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Category
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.key
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import vn.vithe.domain.Category
import vn.vithe.domain.Categorizer
import vn.vithe.domain.Direction
import vn.vithe.domain.Period
import vn.vithe.domain.TxFilter
import java.time.Instant
import java.time.ZoneOffset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallSplit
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
import vn.vithe.data.CreditKind
import vn.vithe.domain.Refunds
import java.time.LocalDate
import java.time.ZoneId

// ---------------------- Danh sách giao dịch ----------------------

@Composable
fun TransactionsScreen(vm: AppViewModel, onOpenTx: (Long) -> Unit, onAddTx: () -> Unit, onOpenDebts: () -> Unit, onImport: () -> Unit = {}, onOpenInstallment: (Long) -> Unit = {}) {
    if (!isWide()) {
        TransactionList(vm, null, onOpenTx, onAddTx, onOpenDebts, onImport)
        return
    }
    // Màn hình rộng: danh sách bên trái, sửa giao dịch ngay bên phải
    val selected by vm.selectedTxId.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(0.5f)) {
            TransactionList(vm, selected, { vm.selectedTxId.value = it }, { vm.selectedTxId.value = 0 }, onOpenDebts, onImport)
        }
        VerticalDivider()
        Box(Modifier.weight(0.5f)) {
            val id = selected
            if (id == null) {
                EmptyPane(Icons.Default.Receipt, "Chọn một giao dịch để xem hoặc sửa")
            } else {
                key(id) { TransactionEditScreen(vm, id, null, onDone = { vm.selectedTxId.value = null }, onOpenInstallment = onOpenInstallment) }
            }
        }
    }
}

@Composable
private fun TransactionList(vm: AppViewModel, selected: Long?, onOpenTx: (Long) -> Unit, onAddTx: () -> Unit, onOpenDebts: () -> Unit, onImport: () -> Unit) {
    val ledger by vm.ledger.collectAsStateWithLifecycle()
    val debtor by vm.debtorName.collectAsStateWithLifecycle()
    // Chọn nhiều khoản chi để ghi nợ cùng lúc (nhấn giữ để bắt đầu)
    val picking = remember { mutableStateListOf<Long>() }
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val cards by vm.cards.collectAsStateWithLifecycle()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val filter by vm.txFilter.collectAsStateWithLifecycle()
    val learned by vm.learnedCategories.collectAsStateWithLifecycle()
    val categoryOf = remember(learned) { { tx: TransactionEntity -> Categorizer.of(tx, learned) } }
    // Ngắn gọn như Sổ nợ: tên ngân hàng và 4 số cuối
    val cardNames = remember(cards) { cards.associate { it.id to "${it.bank.short} ·${it.last4}" } }
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now() }
    val cycleStarts = remember(statuses) { statuses.associate { it.card.id to it.lastStatementDate.plusDays(1) } }

    val review = txs.filter { it.needsReview }
    val filtered = remember(txs, filter, cycleStarts, learned) {
        filter.apply(txs.filterNot { it.needsReview }, today, zone, cycleStarts, categoryOf)
    }
    val byDay = remember(filtered) { filtered.groupBy { Format.toLocal(it.time).toLocalDate() } }
    // Ưu đãi ước tính từng giao dịch, tính ở nền vì phải xét trần / mốc của cả kỳ
    val rewardInfo by androidx.compose.runtime.produceState(emptyMap<Long, vn.vithe.domain.TxReward>(), txs, cards, learned, filtered) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            vn.vithe.domain.Efficiency.rewardDetails(cards, txs, filtered, categoryOf, zone)
        }
    }
    // Chỉ tiền đã chắc nhận; phần chờ đủ chi tối thiểu hiện riêng trên từng dòng
    val rewards = remember(rewardInfo) { rewardInfo.filterValues { it.status == vn.vithe.domain.RewardStatus.EARNED }.mapValues { it.value.amount } }
    val refunded = remember(txs) { vn.vithe.domain.Refunds.refundedById(txs) }
    val txById = remember(txs) { txs.associateBy { it.id } }
    val now = remember { System.currentTimeMillis() }
    val debtAsk = remember(txs, ledger) { txs.filter { !it.needsReview && vn.vithe.domain.Debts.needsAnswer(it, ledger, now) }.map { it.id }.toSet() }
    val unanswered = remember(txs, debtAsk) { txs.filter { !it.needsReview && (vn.vithe.domain.Refunds.needsAnswer(it, txs) || it.id in debtAsk) } }
    val unansweredIds = remember(unanswered) { unanswered.map { it.id }.toSet() }
    fun note(tx: TransactionEntity): Pair<String, Boolean>? {
        // Chỉ là câu hỏi sổ nợ (không khớp đơn nào để hoàn)
        if (tx.id in debtAsk && !vn.vithe.domain.Refunds.needsAnswer(tx, txs)) return "$debtor trả nợ?" to true
        return creditNoteFor(tx, refunded, txById, unansweredIds)
    }
    fun debtNote(tx: TransactionEntity) = debtNoteFor(tx, ledger, debtor)
    fun click(tx: TransactionEntity) {
        if (picking.isEmpty()) onOpenTx(tx.id)
        else if (tx.type == TxType.EXPENSE) { if (tx.id in picking) picking.remove(tx.id) else picking.add(tx.id) }
    }
    fun longClick(tx: TransactionEntity): (() -> Unit)? =
        if (tx.type == TxType.EXPENSE && tx.cardId != null) ({ if (tx.id !in picking) picking.add(tx.id) }) else null
    val totalOut = filtered.filter { it.type == TxType.EXPENSE }.sumOf { it.amount }
    val totalIn = filtered.filter { it.type != TxType.EXPENSE }.sumOf { it.amount }

    fun update(f: (TxFilter) -> TxFilter) { vm.txFilter.value = f(vm.txFilter.value) }

    Scaffold(
        topBar = {
            if (picking.isEmpty()) {
                TopAppBar(
                    title = { Text("Giao dịch") },
                    actions = {
                        TextButton(onClick = onImport) {
                            Icon(Icons.Default.DocumentScanner, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Nhập sao kê / hoá đơn")
                        }
                    },
                )
            } else {
                val allCharged = picking.all { ledger.chargeOfTx(it) != null }
                TopAppBar(
                    title = { Text("Đã chọn ${picking.size}") },
                    navigationIcon = { IconButton(onClick = { picking.clear() }) { Icon(Icons.Default.Close, "Bỏ chọn") } },
                    actions = {
                        if (allCharged) TextButton(onClick = { vm.unchargeTxs(picking.toList()); picking.clear() }) { Text("Bỏ ghi nợ") }
                        else TextButton(onClick = { vm.chargeTxs(picking.toList()); picking.clear() }) { Text("Ghi nợ $debtor") }
                    },
                )
            }
        },
        floatingActionButton = {
            if (picking.isEmpty()) FloatingActionButton(onClick = onAddTx) { Icon(Icons.Default.Add, "Thêm giao dịch") }
        },
    ) { pad ->
        LazyColumn(
            contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 88.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "summary") {
                TxSummary(
                    totalOut, totalIn, rewards.values.sum(), filtered.size,
                    if (filter.period == Period.ALL) "Tất cả" else filter.period.label,
                    Modifier.padding(horizontal = 16.dp).appear(0),
                )
            }
            item(key = "filter") { FilterBar(filter, cards, ::update) }
            if (review.isNotEmpty() && !filter.isActive) {
                item {
                    TxGroup("Cần xác nhận · ${review.size}", "bấm để gán thẻ", NegativeRed) {
                        review.forEachIndexed { i, tx ->
                            if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            TxRow(tx, null, categoryOf(tx)) { onOpenTx(tx.id) }
                        }
                    }
                }
            }
            if (unanswered.isNotEmpty() && !filter.isActive) {
                item {
                    TxGroup("Tiền vào cần trả lời · ${unanswered.size}", "hoàn hàng, $debtor trả nợ hay khoản khác?", WarningAmber) {
                        unanswered.forEachIndexed { i, tx ->
                            if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            val n = note(tx)
                            TxRow(tx, tx.cardId?.let(cardNames::get), categoryOf(tx), creditNote = n?.first, attention = n?.second == true) { onOpenTx(tx.id) }
                        }
                    }
                }
            }
            if (filtered.isEmpty()) {
                item { EmptyState(Icons.Default.Receipt, if (filter.isActive) "Không có giao dịch khớp bộ lọc" else "Chưa có giao dịch") }
            }
            var dayIndex = 0
            byDay.forEach { (date, dayTxs) ->
                val order = dayIndex++
                item(key = "day-$date") {
                    val out = dayTxs.filter { it.type == TxType.EXPENSE }.sumOf { it.amount }
                    val inn = dayTxs.filter { it.type != TxType.EXPENSE }.sumOf { it.amount }
                    Box(Modifier.padding(horizontal = 16.dp).animateItem().appear(order + 1)) {
                        TxDayGroup(Format.dayLabel(date), out, inn) {
                            dayTxs.forEachIndexed { i, tx ->
                                if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                val marked = tx.id == selected || tx.id in picking
                                Box(if (marked) Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)) else Modifier) {
                                    val n = note(tx)
                                    TxRow(
                                        tx, tx.cardId?.let(cardNames::get), categoryOf(tx), showDate = false, selected = marked,
                                        reward = rewards[tx.id], rewardInfo = rewardInfo[tx.id], creditNote = n?.first, attention = n?.second == true,
                                        debtNote = debtNote(tx), onLongClick = longClick(tx),
                                    ) { click(tx) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Nhóm một ngày: tiêu đề ngày đậm, tổng ra (đỏ) / vào (xanh) bên phải, các dòng trong một khối bo tròn. */
@Composable
private fun TxDayGroup(title: String, out: Long, inn: Long, content: @Composable () -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (inn > 0) Text("+" + Format.money(inn), style = MaterialTheme.typography.labelLarge, color = PositiveGreen, fontWeight = FontWeight.SemiBold)
            if (inn > 0 && out > 0) Spacer(Modifier.width(10.dp))
            if (out > 0) Text("−" + Format.money(out), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
        }
        Card(
            Modifier.fillMaxWidth(), colors = surfaceCard(), shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = if (isDarkUi) 0.dp else 1.dp),
        ) { content() }
    }
}

/** Khối tổng dạng thẻ gradient như tab Thẻ: tổng chi to ở giữa, tiền vào và hoàn ước tính bên dưới. */
@Composable
private fun TxSummary(out: Long, inn: Long, reward: Long, count: Int, period: String, modifier: Modifier) {
    HeroCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tiền ra · $period", style = MaterialTheme.typography.labelLarge, color = OnHero.muted, modifier = Modifier.weight(1f))
            Text(
                "$count giao dịch", style = MaterialTheme.typography.labelMedium, color = OnHero.text,
                modifier = Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
        AnimatedMoney(out, MaterialTheme.typography.displaySmall, OnHero.text, prefix = "−")
        Spacer(Modifier.height(14.dp))
        androidx.compose.foundation.layout.BoxWithConstraints {
            // Ô hẹp (màn ngoài) thì rút gọn số tiền để không bị cắt
            val compact = maxWidth < 360.dp
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                GlassStat(Icons.Default.Payments, "Tiền vào", Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedMoney(inn, MaterialTheme.typography.titleMedium, OnHero.green, prefix = "+", short = compact)
                }
                GlassStat(Icons.Default.Savings, "Hoàn ước tính", Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedMoney(reward, MaterialTheme.typography.titleMedium, OnHero.gold, short = compact)
                }
            }
        }
    }
}

/** Nhóm cần xử lý: tiêu đề màu nhấn, các dòng trong một thẻ trắng có đường kẻ. */
@Composable
private fun TxGroup(title: String, hint: String, color: Color, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = color, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(8.dp))
            Text(hint, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Card(
            Modifier.fillMaxWidth(), colors = surfaceCard(), shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = if (isDarkUi) 0.dp else 1.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, color.copy(alpha = 0.45f)),
        ) { content() }
    }
}

@Composable
internal fun FilterBar(
    filter: TxFilter,
    cards: List<CardEntity>,
    update: ((TxFilter) -> TxFilter) -> Unit,
    showDirection: Boolean = true,
    horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp,
    placeholder: String = "Tìm nội dung, nơi giao dịch, ghi chú",
) {
    var showCards by remember { mutableStateOf(false) }
    var showCategories by remember { mutableStateOf(false) }
    var showPeriod by remember { mutableStateOf(false) }
    var showRange by remember { mutableStateOf(false) }

    Column(Modifier.padding(horizontal = horizontalPadding)) {
        OutlinedTextField(
            filter.query, { q -> update { it.copy(query = q) } },
            placeholder = { Text(placeholder) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = {
                if (filter.query.isNotEmpty()) IconButton(onClick = { update { it.copy(query = "") } }) { Icon(Icons.Default.Close, "Xoá") }
            },
            singleLine = true,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
            item {
                FilterChip(
                    selected = filter.cardIds.isNotEmpty(),
                    onClick = { showCards = true },
                    label = {
                        Text(
                            when (filter.cardIds.size) {
                                0 -> "Tất cả thẻ"
                                1 -> cards.find { it.id in filter.cardIds }?.let { "${it.bank.short} ·${it.last4}" } ?: "1 thẻ"
                                else -> "${filter.cardIds.size} thẻ"
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.CreditCard, null, Modifier.size(18.dp)) },
                    trailingIcon = { Icon(Icons.Default.ArrowDropDown, null, Modifier.size(18.dp)) },
                )
            }
            item {
                Box {
                    FilterChip(
                        selected = filter.period != Period.ALL,
                        onClick = { showPeriod = true },
                        label = {
                            Text(
                                if (filter.period == Period.CUSTOM) listOfNotNull(filter.customFrom, filter.customTo)
                                    .joinToString(" – ") { Format.dayMonth(it) }.ifEmpty { "Tự chọn" }
                                else filter.period.label
                            )
                        },
                        leadingIcon = { Icon(Icons.Default.DateRange, null, Modifier.size(18.dp)) },
                        trailingIcon = { Icon(Icons.Default.ArrowDropDown, null, Modifier.size(18.dp)) },
                    )
                    DropdownMenu(expanded = showPeriod, onDismissRequest = { showPeriod = false }) {
                        Period.entries.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(p.label) },
                                onClick = {
                                    showPeriod = false
                                    if (p == Period.CUSTOM) showRange = true else update { it.copy(period = p) }
                                },
                            )
                        }
                    }
                }
            }
            item {
                FilterChip(
                    selected = filter.categories.isNotEmpty(),
                    onClick = { showCategories = true },
                    label = {
                        Text(
                            when (filter.categories.size) {
                                0 -> "Danh mục"
                                1 -> Category.of(filter.categories.first())?.label ?: "1 danh mục"
                                else -> "${filter.categories.size} danh mục"
                            }
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Category, null, Modifier.size(18.dp)) },
                    trailingIcon = { Icon(Icons.Default.ArrowDropDown, null, Modifier.size(18.dp)) },
                )
            }
            if (showDirection) item {
                FilterChip(
                    selected = filter.installmentOnly,
                    onClick = { update { it.copy(installmentOnly = !it.installmentOnly) } },
                    label = { Text("Trả góp") },
                    leadingIcon = { Icon(Icons.Default.CallSplit, null, Modifier.size(18.dp)) },
                )
            }
            if (showDirection) items(Direction.entries.drop(1)) { d ->
                FilterChip(
                    selected = filter.direction == d,
                    onClick = { update { it.copy(direction = if (it.direction == d) Direction.ALL else d) } },
                    label = { Text(d.label) },
                )
            }
            if (filter.isActive) {
                item { TextButton(onClick = { update { TxFilter() } }) { Text("Xoá lọc") } }
            }
        }
    }

    if (showCards) {
        val selected = remember { mutableStateListOf<Long>().apply { addAll(filter.cardIds) } }
        AlertDialog(
            onDismissRequest = { showCards = false },
            title = { Text("Lọc theo thẻ") },
            text = {
                LazyColumn {
                    items(cards, key = { it.id }) { card ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                if (card.id in selected) selected.remove(card.id) else selected.add(card.id)
                            }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(card.id in selected, onCheckedChange = null)
                            Spacer(Modifier.width(8.dp))
                            MiniCard(card, width = 44.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("${card.name} ·${card.last4}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { update { it.copy(cardIds = selected.toSet()) }; showCards = false }) { Text("Áp dụng") }
            },
            dismissButton = {
                TextButton(onClick = { update { it.copy(cardIds = emptySet()) }; showCards = false }) { Text("Tất cả thẻ") }
            },
        )
    }

    if (showCategories) {
        val selected = remember { mutableStateListOf<String>().apply { addAll(filter.categories) } }
        AlertDialog(
            onDismissRequest = { showCategories = false },
            title = { Text("Lọc theo danh mục") },
            text = {
                LazyColumn {
                    items(Category.entries) { c ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                if (c.name in selected) selected.remove(c.name) else selected.add(c.name)
                            }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(c.name in selected, onCheckedChange = null)
                            Spacer(Modifier.width(8.dp))
                            CategoryBadge(c, 30.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(c.label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { update { it.copy(categories = selected.toSet()) }; showCategories = false }) { Text("Áp dụng") }
            },
            dismissButton = {
                TextButton(onClick = { update { it.copy(categories = emptySet()) }; showCategories = false }) { Text("Mọi danh mục") }
            },
        )
    }

    if (showRange) {
        val state = rememberDateRangePickerState(
            initialSelectedStartDateMillis = filter.customFrom?.let(::utcMillis),
            initialSelectedEndDateMillis = filter.customTo?.let(::utcMillis),
        )
        DatePickerDialog(
            onDismissRequest = { showRange = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedStartDateMillis != null,
                    onClick = {
                        val from = state.selectedStartDateMillis?.let(::utcDate)
                        val to = state.selectedEndDateMillis?.let(::utcDate) ?: from
                        update { it.copy(period = Period.CUSTOM, customFrom = from, customTo = to) }
                        showRange = false
                    },
                ) { Text("Chọn") }
            },
            dismissButton = { TextButton(onClick = { showRange = false }) { Text("Huỷ") } },
        ) {
            DateRangePicker(state, title = { Text("Chọn khoảng ngày", Modifier.padding(start = 24.dp, top = 16.dp)) }, modifier = Modifier.weight(1f))
        }
    }
}

private fun utcMillis(date: LocalDate) = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun utcDate(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

// ---------------------- Thêm / sửa giao dịch ----------------------

@Composable
fun TransactionEditScreen(vm: AppViewModel, txId: Long, presetCardId: Long?, onDone: () -> Unit, onOpenInstallment: (Long) -> Unit = {}) {
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val cards by vm.cards.collectAsStateWithLifecycle()
    val existing = txs.find { it.id == txId }
    val learned by vm.learnedCategories.collectAsStateWithLifecycle()
    val ledger by vm.ledger.collectAsStateWithLifecycle()
    val debtor by vm.debtorName.collectAsStateWithLifecycle()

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
            else -> {
                val context = androidx.compose.ui.platform.LocalContext.current
                TransactionForm(existing, presetCardId, cards, txs, learned, ledger, debtor, Modifier.padding(pad), onOpenInstallment) { tx, remember, charge, payment ->
                    vm.saveTxWithDebt(tx, remember, charge, payment)
                    // Đã trả lời trong app thì bỏ thông báo hỏi
                    if (tx.id != 0L) {
                        val nm = androidx.core.app.NotificationManagerCompat.from(context)
                        if (tx.creditKind != null || payment != null) nm.cancel(vn.vithe.reminder.Reminders.questionId(tx.id))
                        if (charge != null) nm.cancel(vn.vithe.reminder.Reminders.recordedId(tx.id))
                    }
                    onDone()
                }
            }
        }
    }
}

@Composable
private fun TransactionForm(
    existing: TransactionEntity?,
    presetCardId: Long?,
    cards: List<CardEntity>,
    allTxs: List<TransactionEntity>,
    learned: Map<String, String>,
    ledger: vn.vithe.domain.Debts.Ledger,
    debtor: String,
    modifier: Modifier,
    onOpenInstallment: (Long) -> Unit,
    onSave: (TransactionEntity, rememberForMerchant: Boolean, charge: Long?, payment: Map<Long, Long>?) -> Unit,
) {
    var cardId by rememberSaveable { mutableStateOf(existing?.cardId ?: presetCardId) }
    var type by rememberSaveable { mutableStateOf(existing?.type ?: TxType.EXPENSE) }
    var amount by rememberSaveable { mutableStateOf(existing?.amount?.toString() ?: "") }
    var merchant by rememberSaveable { mutableStateOf(existing?.merchant ?: "") }
    var note by rememberSaveable { mutableStateOf(existing?.note ?: "") }
    var time by rememberSaveable { mutableStateOf(existing?.time ?: System.currentTimeMillis()) }
    // Danh mục người dùng tự chọn trong lần sửa này; null = theo danh mục tự gán / đã nhớ
    var pickedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var rememberForMerchant by rememberSaveable { mutableStateOf(true) }
    var overseas by rememberSaveable { mutableStateOf(existing?.overseas ?: false) }
    // null = chưa tự chọn: theo danh mục (Mua sắm online là online)
    var online by rememberSaveable { mutableStateOf(existing?.online) }
    var creditKind by rememberSaveable { mutableStateOf(existing?.creditKind) }
    var receiptPath by rememberSaveable { mutableStateOf(existing?.receiptPath) }
    var refundOf by rememberSaveable { mutableStateOf(existing?.refundOf) }
    // Sổ nợ: ghi nợ khoản chi / tiền vào là người kia trả nợ
    val existingCharge = existing?.let { ledger.chargeOfTx(it.id) }
    val existingPayment = existing?.let { ledger.paymentOfTx(it.id) }
    var chargeOn by rememberSaveable { mutableStateOf(false) }
    var chargeAmount by rememberSaveable { mutableStateOf("") }
    var payOn by rememberSaveable { mutableStateOf(false) }
    val picked = remember { mutableStateListOf<Long>() }
    // Sổ nợ có thể tải sau giao dịch: điền một lần khi đã có
    var debtLoaded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(existingCharge, existingPayment) {
        if (debtLoaded) return@LaunchedEffect
        existingCharge?.let { chargeOn = true; chargeAmount = it.entry.amount.toString() }
        existingPayment?.let { p -> payOn = true; picked.clear(); picked.addAll(p.allocations.map { it.chargeId }) }
        if (existingCharge != null || existingPayment != null) debtLoaded = true
    }
    // Khoản cộng đã ghép đơn gốc / cashback / khoản khác thì danh mục và nước ngoài không còn ý nghĩa
    val needsCategory = type == TxType.EXPENSE || (type == TxType.REFUND &&
        (creditKind == null || (creditKind == CreditKind.MERCHANT_REFUND.name && refundOf == null)))
    val autoCategory = existing?.copy(merchant = merchant, type = type, category = existing.category)
        ?.let { Categorizer.of(it, learned) }
        ?: if (type == TxType.PAYMENT) null else Categorizer.guess(merchant).let { g ->
            Category.of(learned[Categorizer.merchantKey(merchant)]) ?: g
        }
    val shownCategory = Category.of(pickedCategory) ?: autoCategory

    // Giao dịch mới: chọn sẵn thẻ đầu tiên
    LaunchedEffect(Unit) { if (existing == null && cardId == null) cardId = cards.first().id }

    val valid = cardId != null && (amount.toLongOrNull() ?: 0) > 0

    var categoryOpen by remember { mutableStateOf(false) }
    val txCard = cards.firstOrNull { it.id == cardId }
    fun save() {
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
                category = if (type == TxType.PAYMENT) null else (pickedCategory ?: base.category),
                overseas = needsCategory && overseas,
                online = if (needsCategory) online else null,
                creditKind = when (type) {
                    TxType.REFUND -> creditKind
                    // Người dùng đã xem và lưu là thanh toán: không hỏi lại
                    TxType.PAYMENT -> CreditKind.OTHER.name
                    TxType.EXPENSE -> null
                },
                refundOf = if (type == TxType.REFUND && creditKind == CreditKind.MERCHANT_REFUND.name) refundOf else null,
                receiptPath = receiptPath,
                installment = if (type == TxType.EXPENSE) base.installment else null,
            ),
            pickedCategory != null && rememberForMerchant,
            if (type == TxType.EXPENSE && chargeOn) (chargeAmount.toLongOrNull() ?: amount.toLong()).coerceAtMost(amount.toLong()) else null,
            if (type != TxType.EXPENSE && payOn) {
                val own = existingPayment?.allocations?.associate { it.chargeId to it.amount }.orEmpty()
                val byId = pickableCharges(ledger, own).associateBy { it.entry.id }
                vn.vithe.domain.Debts.allocate(amount.toLong(), picked.mapNotNull(byId::get))
            } else null,
        )
    }
    // Cột chính: số tiền, nơi giao dịch, chi tiết. Cột phụ: sổ nợ, trả góp, hoá đơn, thông báo gốc.
    val main: @Composable ColumnScope.() -> Unit = {
        TxHero(type, { type = it }, amount, { amount = it }, merchant, { merchant = it })
        if (type == TxType.PAYMENT && existing?.type == TxType.PAYMENT && existing.creditKind == null) {
            val match = remember(existing, allTxs) { Refunds.exactMatches(existing, allTxs).firstOrNull() }
            if (match != null) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Khoản này bằng đúng đơn ${match.tx.merchant.ifBlank { "chi tiêu" }} ${Format.dayMonth(match.tx.time)}. " +
                                "Một số ngân hàng ghi hoàn đơn giống như thanh toán thẻ. Đây có phải hoàn hàng / huỷ đơn không?",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Button(onClick = {
                            type = TxType.REFUND
                            creditKind = CreditKind.MERCHANT_REFUND.name
                            refundOf = match.tx.id
                        }) { Text("Là hoàn hàng, chọn đơn") }
                        Text(
                            "Nếu đúng là thanh toán thẻ, bấm Lưu giao dịch.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }
        TxDetails(
            cards, cardId, { cardId = it }, shownCategory, needsCategory, { categoryOpen = true }, time, { time = it },
            overseas, if (needsCategory) ({ v: Boolean -> overseas = v }) else null, note, { note = it },
            online ?: (shownCategory == Category.ONLINE), if (needsCategory) ({ v: Boolean -> online = v }) else null,
        )
    }
    val side: @Composable ColumnScope.() -> Unit = {
        if (type == TxType.EXPENSE) {
            DebtChargeSection(debtor, chargeOn, { chargeOn = it; if (it && chargeAmount.isBlank()) chargeAmount = amount }, chargeAmount, { chargeAmount = it }, existingCharge)
        }
        if (type == TxType.REFUND) {
            val draft = TransactionEntity(
                id = existing?.id ?: 0, cardId = cardId, amount = amount.toLongOrNull() ?: 0, type = TxType.REFUND,
                merchant = merchant, time = time, refundOf = refundOf,
            )
            val candidates = remember(draft, allTxs) { Refunds.candidates(draft, allTxs) }
            InfoGroup("Khoản tiền vào này là gì") { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { CreditKindSection(
                draft = draft,
                candidates = candidates,
                creditKind = creditKind,
                refundOf = refundOf,
                onKind = { k ->
                    creditKind = k.name
                    if (k == CreditKind.MERCHANT_REFUND) payOn = false
                    if (k == CreditKind.MERCHANT_REFUND && refundOf == null) {
                        refundOf = candidates.firstOrNull { it.remaining == draft.amount }?.tx?.id
                    }
                },
                onRefundOf = { refundOf = it },
            ) } }
        }
        if (type != TxType.EXPENSE) {
            val draftAmount = amount.toLongOrNull() ?: 0
            val own = existingPayment?.allocations?.associate { it.chargeId to it.amount }.orEmpty()
            DebtPaymentSection(
                debtor, ledger, draftAmount, own, time, cardId, cards.firstOrNull { it.id == cardId }?.let { "${it.bank.short} ·${it.last4}" },
                cards.associate { it.id to "${it.bank.short} ·${it.last4}" },
                refundChosen = type == TxType.REFUND && creditKind == CreditKind.MERCHANT_REFUND.name,
                on = payOn,
                onToggle = { on ->
                    payOn = on
                    // Tiền người kia trả không phải hoàn hàng: bỏ ghép đơn
                    if (on && type == TxType.REFUND) { creditKind = CreditKind.OTHER.name; refundOf = null }
                },
                picked = picked,
            )
        }
        if (type == TxType.EXPENSE && existing != null && txCard != null) {
            InstallmentEntryCard(existing, txCard) { onOpenInstallment(existing.id) }
        }
        InfoGroup("Hoá đơn") { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { ReceiptSection(receiptPath) { receiptPath = it } } }
        existing?.rawText?.let { RawTextCard(it) }
    }

    Column(modifier.fillMaxSize()) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f)) {
            if (maxWidth >= 720.dp) {
                // Màn hình rộng (màn trong máy gập): hai cột cuộn riêng
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).imePadding().padding(start = 24.dp, end = 12.dp, top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = main)
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).imePadding().padding(start = 12.dp, end = 24.dp, top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = side)
                }
            } else {
                Column(Modifier.readableWidth().verticalScroll(rememberScrollState()).imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    main(); side()
                }
            }
        }
        // Nút lưu luôn ở dưới, không phải cuộn xuống tìm
        androidx.compose.material3.Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.readableWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Button(enabled = valid, modifier = Modifier.fillMaxWidth().height(52.dp), onClick = ::save) {
                    Text(if (existing?.needsReview == true) "Xác nhận giao dịch" else "Lưu giao dịch", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
    if (categoryOpen) {
        CategoryDialog(shownCategory, merchant, rememberForMerchant, { rememberForMerchant = it }, { pickedCategory = it.name }, { categoryOpen = false })
    }
}

/** Khoản cộng này là gì, và nếu là hoàn hàng thì hoàn cho đơn nào. */
@Composable
private fun CreditKindSection(
    draft: TransactionEntity,
    candidates: List<Refunds.Candidate>,
    creditKind: String?,
    refundOf: Long?,
    onKind: (CreditKind) -> Unit,
    onRefundOf: (Long?) -> Unit,
) {
    val exact = candidates.count { it.remaining == draft.amount && draft.amount > 0 }
    if (creditKind == null && exact > 0) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
            Text(
                "Khoản này bằng đúng số tiền ${if (exact == 1) "một đơn" else "$exact đơn"} trước đó. Nếu là hoàn hàng / huỷ đơn, " +
                    "chọn đơn bên dưới để trừ đúng cashback của đơn đó.",
                Modifier.padding(12.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
    }
    Text("Khoản cộng này là", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CreditKind.entries.forEach { k ->
            FilterChip(selected = creditKind == k.name, onClick = { onKind(k) }, label = { Text(k.label) })
        }
    }
    Text(
        when (CreditKind.of(creditKind)) {
            CreditKind.MERCHANT_REFUND -> "Số tiền hoàn trừ vào đơn gốc, ở đúng kỳ và danh mục của đơn đó."
            CreditKind.CASHBACK -> "Ưu đãi ngân hàng đã trả, không làm giảm chi tiêu được tính ưu đãi."
            CreditKind.OTHER -> "Hoàn phí, điều chỉnh...: chỉ giảm dư nợ, không ảnh hưởng chi tiêu và ưu đãi."
            null -> "Chưa phân loại: app trừ vào chi tiêu của ngày nhận, như một khoản hoàn hàng không rõ đơn."
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (creditKind != CreditKind.MERCHANT_REFUND.name) return

    Text("Hoàn cho đơn nào?", style = MaterialTheme.typography.labelLarge)
    if (candidates.isEmpty()) {
        Text("Không có khoản chi nào trên thẻ này trong ${Refunds.MATCH_DAYS} ngày trước.", style = MaterialTheme.typography.bodySmall)
    }
    candidates.take(20).forEach { c ->
        val picked = refundOf == c.tx.id
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable { onRefundOf(if (picked) null else c.tx.id) },
        ) {
            androidx.compose.material3.RadioButton(picked, { onRefundOf(if (picked) null else c.tx.id) })
            Column(Modifier.weight(1f)) {
                Text(c.tx.merchant.ifBlank { "Khoản chi" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(
                        Format.dayMonth(c.tx.time),
                        Format.money(c.tx.amount),
                        if (c.remaining < c.tx.amount) "còn ${Format.money(c.remaining)} chưa hoàn" else null,
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (c.remaining == draft.amount) {
                Text("khớp số tiền", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
            }
        }
    }
    if (refundOf == null) {
        Text("Chưa chọn đơn: app trừ vào chi tiêu của ngày nhận.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Khoản chi này người kia quẹt: ghi nợ toàn bộ hoặc một phần. */
@Composable
private fun DebtChargeSection(
    name: String,
    on: Boolean,
    onToggle: (Boolean) -> Unit,
    amount: String,
    onAmount: (String) -> Unit,
    existing: vn.vithe.domain.Debts.Charge?,
) {
    InfoGroup("Sổ nợ") {
        InfoRow(
            "Ghi nợ $name", if (on) "$name quẹt, sẽ trả lại bạn" else "Khoản của bạn",
            { IconCircle(Icons.Default.Handshake, MaterialTheme.colorScheme.tertiary, 36.dp) },
            onClick = { onToggle(!on) },
            trailing = { androidx.compose.material3.Switch(on, onToggle) },
        )
        if (on) {
            Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AmountField(amount, onAmount, "Số $name nợ (sửa nếu chỉ chịu một phần)")
                existing?.takeIf { it.paid > 0 }?.let {
                    Text(
                        if (it.settled) "$name đã trả đủ khoản này." else "$name đã trả ${Format.money(it.paid)}, còn ${Format.money(it.remaining)}.",
                        style = MaterialTheme.typography.bodySmall, color = PositiveGreen,
                    )
                }
            }
        }
    }
}

/**
 * Khoản tiền vào này có phải người kia trả nợ không, và cấn khoản nào. Tách hẳn khỏi "hoàn hàng":
 * hoàn hàng làm giảm đơn gốc, còn trả nợ chỉ cấn trong sổ nợ.
 */
@Composable
private fun DebtPaymentSection(
    name: String,
    ledger: vn.vithe.domain.Debts.Ledger,
    amount: Long,
    own: Map<Long, Long>,
    time: Long,
    cardId: Long?,
    cardLabel: String?,
    cardLabels: Map<Long, String>,
    refundChosen: Boolean,
    on: Boolean,
    onToggle: (Boolean) -> Unit,
    picked: androidx.compose.runtime.snapshots.SnapshotStateList<Long>,
) {
    val all = remember(ledger, own) { pickableCharges(ledger, own) }
    // Tiền vào thẻ nào thì chỉ hiện khoản nợ quẹt bằng thẻ đó; khoản đã chọn trước đó vẫn giữ
    var showAll by remember { mutableStateOf(false) }
    val sameCard = all.filter { vn.vithe.domain.Debts.onCard(it, cardId) || it.entry.id in own }
    val charges = if (showAll) all else sameCard
    val others = all.size - sameCard.size
    if (all.isEmpty() && !on) return
    val exact = sameCard.filter { it.remaining == amount && amount > 0 && it.time <= time }
    fun toggle(v: Boolean) {
        onToggle(v)
        // Bật lên khi có đúng một khoản khớp số tiền thì chọn sẵn khoản đó
        if (v && picked.isEmpty() && exact.size == 1) picked.add(exact.first().entry.id)
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable(enabled = !refundChosen) { toggle(!on) }) {
                Column(Modifier.weight(1f)) {
                    Text("Đây là tiền $name trả nợ", fontWeight = FontWeight.SemiBold)
                    Text(
                        when {
                            refundChosen -> "Đã chọn hoàn hàng nên không cấn nợ. Đơn được hoàn thì khoản $name nợ của đơn đó cũng tự giảm."
                            on -> "Chỉ cấn trừ trong sổ nợ, đơn hàng và tiền hoàn giữ nguyên."
                            exact.isNotEmpty() -> "Bằng đúng khoản $name nợ: ${exact.first().label} ${Format.dayMonth(exact.first().time)}."
                            sameCard.isEmpty() -> "$name không có khoản nợ nào ở thẻ ${cardLabel ?: "này"}."
                            else -> "$name đang nợ ${Format.money(sameCard.sumOf { it.remaining })} ở thẻ ${cardLabel ?: "này"} (${sameCard.size} khoản)."
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                androidx.compose.material3.Switch(on, ::toggle, enabled = !refundChosen)
            }
            if (on && amount > 0) {
                if (!showAll && cardLabel != null) {
                    Text("Khoản nợ ở thẻ $cardLabel", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                ChargePicker(charges, amount, picked, if (showAll) cardLabels else emptyMap())
                if (others > 0) {
                    TextButton(onClick = { showAll = !showAll }) {
                        Text(if (showAll) "Chỉ hiện khoản ở thẻ ${cardLabel ?: "này"}" else "Xem cả $others khoản ở thẻ khác")
                    }
                }
            }
        }
    }
}

/** Ảnh hoá đơn của giao dịch: xem, phóng to, chụp / chọn / thay / xoá. */
@Composable
private fun ReceiptSection(path: String?, onChange: (String?) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var viewing by remember { mutableStateOf(false) }
    var cameraUri by remember { mutableStateOf<android.net.Uri?>(null) }
    fun take(uri: android.net.Uri) = scope.launch { ReceiptImages.import(context, uri)?.let(onChange) }
    val camera = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.TakePicture()) { ok ->
        cameraUri?.takeIf { ok }?.let(::take)
    }
    val gallery = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(::take)
    }
    fun shoot() { AppLock.allowExternal(); CardImages.newCameraUri(context).also { cameraUri = it; camera.launch(it) } }
    fun pick() {
        AppLock.allowExternal()
        gallery.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    val bitmap by rememberCardBitmap(path)
    if (path != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(96.dp, 128.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant).clickable { viewing = true },
                contentAlignment = Alignment.Center,
            ) {
                bitmap?.let {
                    androidx.compose.foundation.Image(it, "Ảnh hoá đơn", contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } ?: androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column {
                TextButton(onClick = { viewing = true }) { Text("Xem ảnh") }
                TextButton(onClick = ::shoot) { Text("Chụp lại") }
                TextButton(onClick = { onChange(null) }) { Text("Xoá ảnh", color = MaterialTheme.colorScheme.error) }
            }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.OutlinedButton(onClick = ::shoot) { Text("Chụp hoá đơn") }
            androidx.compose.material3.OutlinedButton(onClick = ::pick) { Text("Chọn ảnh") }
        }
    }

    val bmp = bitmap
    if (viewing && bmp != null) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { viewing = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            // Chụm hai ngón để phóng to, kéo để di chuyển, chạm hai lần để về cỡ ban đầu
            var scale by remember { mutableStateOf(1f) }
            var offset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
            Box(
                Modifier.fillMaxSize().background(Color.Black)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 6f)
                            offset = if (scale == 1f) androidx.compose.ui.geometry.Offset.Zero else offset + pan
                        }
                    }
                    .pointerInput(Unit) { detectTapGestures(onDoubleTap = { scale = 1f; offset = androidx.compose.ui.geometry.Offset.Zero }) },
            ) {
                androidx.compose.foundation.Image(
                    bmp, "Ảnh hoá đơn",
                    modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
                )
                IconButton(onClick = { viewing = false }, modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)) {
                    Icon(Icons.Default.Close, "Đóng", tint = Color.White)
                }
            }
        }
    }
}

@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package vn.vithe.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import vn.vithe.data.CardEntity
import vn.vithe.domain.CardStatus
import vn.vithe.domain.CardValue
import vn.vithe.domain.Categorizer
import vn.vithe.domain.Category
import vn.vithe.domain.CompareWith
import vn.vithe.domain.Comparison
import vn.vithe.domain.Efficiency
import vn.vithe.domain.Forecast
import vn.vithe.domain.Forecasts
import vn.vithe.domain.Recurrings
import vn.vithe.domain.Insights
import vn.vithe.domain.MissedOrder
import vn.vithe.domain.MissedReport
import vn.vithe.domain.sortedBy
import vn.vithe.domain.PaymentDiscipline
import vn.vithe.domain.RewardKind
import vn.vithe.domain.Rewards
import vn.vithe.domain.ReportFilter
import vn.vithe.domain.ReportRange
import vn.vithe.domain.ReportUnit
import vn.vithe.domain.Reports
import java.time.LocalDate
import java.time.ZoneId

/** Thanh chọn kỳ dùng chung cho các mục báo cáo. */
@Composable
private fun ReportFilterBar(filter: ReportFilter, today: LocalDate, showCompare: Boolean = true, onChange: (ReportFilter) -> Unit) {
    val range = Reports.range(filter.unit, filter.anchor)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PillTabs(
                ReportUnit.entries.map { it.label }, ReportUnit.entries.indexOf(filter.unit), Modifier.weight(1f),
            ) { i -> onChange(filter.copy(unit = ReportUnit.entries[i])) }
            IconButton(onClick = { onChange(filter.copy(anchor = Reports.shift(filter.unit, filter.anchor, -1))) }) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Kỳ trước")
            }
            IconButton(
                enabled = today !in range,
                onClick = { onChange(filter.copy(anchor = minOf(today, Reports.shift(filter.unit, filter.anchor, 1)))) },
            ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Kỳ sau") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showCompare) CompareWith.entries.forEach { c ->
                FilterChip(selected = filter.compare == c, onClick = { onChange(filter.copy(compare = c)) }, label = { Text("So với ${c.label.lowercase()}") })
            }
            FilterChip(
                selected = filter.excludeUnusual,
                onClick = { onChange(filter.copy(excludeUnusual = !filter.excludeUnusual)) },
                label = { Text("Bỏ khoản bất thường") },
            )
        }
    }
}

/** Câu kết luận đứng trước biểu đồ: đọc xong câu này là biết chuyện chính. */
@Composable
private fun HeadlineBlock(
    range: ReportRange,
    summary: String,
    comparison: Comparison?,
    stats: List<Pair<String, String>> = emptyList(),
    forecast: Forecast? = null,
) {
    HeroCard(Modifier.fillMaxWidth()) {
        Text(range.label, style = MaterialTheme.typography.labelLarge, color = OnHero.muted)
        if (comparison != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnimatedMoney(comparison.current, MaterialTheme.typography.headlineLarge, OnHero.text)
                comparison.percent?.let { p ->
                    Spacer(Modifier.width(10.dp))
                    val c = if (p > 0) OnHero.red else OnHero.green
                    Text(
                        (if (p >= 0) "↑ " else "↓ ") + "${kotlin.math.abs(p)}%",
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = c,
                        modifier = Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(50)).background(c.copy(alpha = 0.18f))
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    )
                }
            }
            Text(
                "${comparison.previousLabel}${if (comparison.partial) " (cùng số ngày)" else ""}: ${Format.money(comparison.previous)}",
                style = MaterialTheme.typography.bodySmall, color = OnHero.muted,
            )
            Spacer(Modifier.height(10.dp))
        }
        if (stats.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 10.dp).height(androidx.compose.foundation.layout.IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                stats.forEach { (label, value) ->
                    val l = label.lowercase()
                    val color = when {
                        "phí" in l -> OnHero.red
                        "ròng" in l || "tỷ lệ" in l -> if (value.startsWith("-") || value.startsWith("−")) OnHero.red else OnHero.green
                        "hoàn" in l || "ưu đãi" in l -> OnHero.gold
                        else -> OnHero.text
                    }
                    GlassStat(null, label, Modifier.weight(1f).fillMaxHeight()) {
                        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = color, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
        // Câu kết luận trong ô kính để tách khỏi số liệu
        Column(
            Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.09f)).padding(12.dp),
        ) {
            Text(summary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = OnHero.text)
            forecast?.let {
                Text(
                    "Dự báo cuối kỳ: ${Format.money(it.projected)} (còn ${it.daysLeft} ngày)",
                    style = MaterialTheme.typography.bodySmall, color = OnHero.gold, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/** Các kỳ hiện trên biểu đồ: đến kỳ hiện tại, trừ khi đang xem kỳ cũ hơn cả khoảng đó. */
private fun chartRanges(filter: ReportFilter, today: LocalDate): List<ReportRange> {
    val count = Reports.trendCount(filter.unit)
    val recent = Reports.series(filter.unit, today, count)
    return if (recent.any { filter.anchor in it }) recent else Reports.series(filter.unit, filter.anchor, count)
}

/** Trang báo cáo: bố cục theo hàng giống tab Hôm nay. */
@Composable
private fun ReportPage(pad: PaddingValues, content: LazyListScope.(columns: Int) -> Unit) {
    val columns = dashboardColumns().coerceAtMost(2)
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 8.dp, bottom = pad.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content(columns) }
}

private fun LazyListScope.slots(slots: List<Slot>, columns: Int) {
    if (columns == 1) slots.forEachIndexed { i, slot -> item { Box(Modifier.appear(i + 1)) { slot(Modifier.fillMaxWidth()) } } }
    else slots.chunked(columns).forEachIndexed { i, row -> item { Box(Modifier.appear(i + 1)) { EvenRow(row, columns) } } }
}

// ---------------------- Mục Chi tiêu ----------------------

@Composable
fun SpendingReport(vm: AppViewModel, pad: PaddingValues) {
    val allTxs by vm.transactions.collectAsStateWithLifecycle()
    val learned by vm.learnedCategories.collectAsStateWithLifecycle()
    val filter by vm.reportFilter.collectAsStateWithLifecycle()
    val today = remember { LocalDate.now() }
    val zone = remember { ZoneId.systemDefault() }
    val categoryOf = remember(learned) { { t: vn.vithe.data.TransactionEntity -> Categorizer.of(t, learned) } }
    val txs = remember(allTxs, filter.excludeUnusual) { Reports.spendTxs(allTxs, filter.excludeUnusual) }
    val range = Reports.range(filter.unit, filter.anchor)
    val ranges = chartRanges(filter, today)
    val selected = ranges.indexOfFirst { filter.anchor in it }.takeIf { it >= 0 }
    val comparison = Reports.compare(txs, filter, today, zone)
    val changes = Reports.categoryChanges(txs, filter, categoryOf, today, zone)
    val top = Reports.topCategories(txs, ranges, categoryOf, zone)
    val merchants = Insights.topMerchants(Reports.inRange(txs, range, zone), range.start, zone)
    val first = allTxs.minOfOrNull { it.time }
    val forecast = Forecasts.project(txs, filter, today, zone)
    val recurring = remember(allTxs) { Recurrings.detect(Reports.spendTxs(allTxs, false), today, zone) }
    val cards by vm.cards.collectAsStateWithLifecycle()
    // Hoàn theo danh mục trong kỳ đang xem, tính ở nền vì phải xét trần từng thẻ
    val categoryRewards by produceState<Map<Category, Long>?>(null, allTxs, cards, learned, filter) {
        value = null
        value = withContext(Dispatchers.Default) { Efficiency.rewardsByCategory(cards, txs, range, categoryOf, zone) }
    }

    val trend: Slot = { m ->
        val totals = ranges.map { Reports.total(txs, it, zone) }
        val active = totals.filter { it > 0 }
        val avg = if (active.size >= 2) active.sum() / active.size else null
        val color = seriesColor(0)
        Block("Xu hướng chi tiêu", avg?.let { "Đường đứt: trung bình ${Format.money(it)}" } ?: "Chạm cột để xem kỳ đó", m) {
            ColumnChart(
                ranges.mapIndexed { i, r -> ChartColumn(r.shortLabel, listOf(color to totals[i])) },
                selected, { vm.reportFilter.value = filter.copy(anchor = ranges[it].start) }, avg,
            )
        }
    }
    val categoryTrend: Slot = { m ->
        val series = Reports.categorySeries(txs, ranges, top, categoryOf, zone)
        val order = top.sortedBy { it.ordinal }
        val colors = order.mapIndexed { i, c -> c to seriesColor(i) }.toMap()
        val other = neutralSeries()
        fun colorOf(c: Category) = colors[c] ?: other
        Block("Danh mục qua các kỳ", null, m) {
            ColumnChart(
                ranges.mapIndexed { i, r -> ChartColumn(r.shortLabel, (order + Category.OTHER).map { c -> colorOf(c) to (series[i][c] ?: 0) }) },
                selected, { vm.reportFilter.value = filter.copy(anchor = ranges[it].start) },
            )
            Spacer(Modifier.height(8.dp))
            ChartLegend((order + Category.OTHER).filter { c -> series.any { (it[c] ?: 0) > 0 } }.map { colorOf(it) to it.label })
        }
    }
    val changesTable: Slot = { m ->
        Block("So sánh danh mục", "Với ${filter.compare.label.lowercase()}", m) {
            if (changes.isEmpty()) Text("Chưa có dữ liệu.", style = MaterialTheme.typography.bodySmall)
            changes.forEach { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    CategoryBadge(c.category, 38.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.category.label, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        val reward = categoryRewards?.get(c.category) ?: 0
                        when {
                            categoryRewards == null -> Text("Đang tính hoàn…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                            c.current <= 0 -> {}
                            reward > 0 -> Text(
                                "Hoàn ${Format.money(reward)} · ${percentText(reward * 100.0 / c.current)}",
                                style = MaterialTheme.typography.bodySmall, color = PositiveGreen, fontWeight = FontWeight.Medium,
                            )
                            else -> Text("Không được hoàn", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Format.money(c.current), fontWeight = FontWeight.Bold)
                        DeltaText(c.delta)
                    }
                }
            }
            if (changes.isNotEmpty()) {
                val totalReward = categoryRewards?.values?.sum()
                val totalSpend = changes.sumOf { it.current }
                if (totalReward != null && totalSpend > 0) {
                    Text(
                        "Tổng hoàn ${Format.money(totalReward)} · ${percentText(totalReward * 100.0 / totalSpend)} chi tiêu",
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 6.dp),
                    )
                }
                Text(
                    "Hoàn theo % của từng giao dịch trên thẻ đã quẹt, chưa gồm thưởng mốc (thưởng mốc tính cho cả kỳ, không thuộc danh mục nào).",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
    val ledger by vm.ledger.collectAsStateWithLifecycle()
    val debtor by vm.debtorName.collectAsStateWithLifecycle()
    val split = remember(txs, ledger, range) { vn.vithe.domain.Debts.split(Reports.inRange(txs, range, zone), ledger) }
    val splitBlock: Slot = { m -> SplitBlock(split.first, split.second, cards, debtor, range.label, m) }
    val merchantsBlock: Slot = { m ->
        val max = merchants.maxOfOrNull { it.total }?.coerceAtLeast(1) ?: 1
        Block("Chi nhiều nhất", range.label, m) {
            if (merchants.isEmpty()) Text("Chưa có dữ liệu.", style = MaterialTheme.typography.bodySmall)
            val rankColors = listOf(Accent.pink, Accent.violet, Accent.blue, Accent.teal, Accent.amber)
            merchants.forEachIndexed { i, x ->
                val color = rankColors[i % rankColors.size]
                Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(32.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).background(color.copy(alpha = if (isDarkUi) 0.2f else 0.13f)),
                        contentAlignment = Alignment.Center,
                    ) { Text("${i + 1}", color = color, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(Modifier.fillMaxWidth()) {
                            Text(x.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                            Text(Format.money(x.total), fontWeight = FontWeight.Bold)
                        }
                        AnimatedBar(x.total.toFloat() / max, color, Modifier.padding(top = 5.dp), height = 5.dp)
                        Text("${x.count} lần", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }

    ReportPage(pad) { columns ->
        item { ReportFilterBar(filter, today) { vm.reportFilter.value = it } }
        item { HeadlineBlock(range, Reports.spendingSummary(comparison, changes, Format::money), comparison, forecast = forecast) }
        if (first != null) item { CoverageNote(first) }
        val recurringBlock: Slot = { m ->
            Block("Khoản định kỳ", "≈ ${Format.money(recurring.sumOf { it.monthlyCost })} mỗi tháng", m) {
                recurring.forEach { r ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                            Text(
                                (if (r.months == 12) "Hằng năm" else "Hằng tháng") + " · lần tới ${Format.dayMonth(r.next)}" + (if (r.confirmed) "" else " · dự đoán"),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                            )
                        }
                        Text(Format.money(r.amount), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        // So sánh chỉ hiện khi đã dùng sổ nợ
        val showSplit = ledger.charges.isNotEmpty()
        slots(listOfNotNull(splitBlock.takeIf { showSplit }, trend, categoryTrend, changesTable, merchantsBlock, recurringBlock.takeIf { recurring.isNotEmpty() }), columns)
    }
}

/** Chi tiêu của bạn và người dùng chung thẻ trong kỳ: tổng, tỷ lệ, theo từng thẻ. */
@Composable
private fun SplitBlock(
    total: vn.vithe.domain.Debts.Split,
    byCard: Map<Long, vn.vithe.domain.Debts.Split>,
    cards: List<vn.vithe.data.CardEntity>,
    name: String,
    label: String,
    m: Modifier,
) {
    val mineColor = Accent.blue
    val theirColor = Accent.pink
    Block("Bạn và $name", label, m) {
        if (total.total == 0L) {
            Text("Chưa có chi tiêu trong kỳ này.", style = MaterialTheme.typography.bodySmall)
            return@Block
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PersonStat("Bạn", total.mine, 1f - total.theirShare, mineColor, Modifier.weight(1f))
            PersonStat(name, total.theirs, total.theirShare, theirColor, Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        SplitBar(total.theirShare, mineColor, theirColor, 10.dp)
        if (byCard.size > 1 || byCard.values.any { it.theirs > 0 }) {
            Spacer(Modifier.height(14.dp))
            Text("Theo thẻ", style = MaterialTheme.typography.labelLarge)
            byCard.entries.sortedByDescending { it.value.total }.forEach { (id, s) ->
                val card = cards.firstOrNull { it.id == id } ?: return@forEach
                Column(Modifier.padding(vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MiniCard(card, width = 36.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("${card.bank.short} ·${card.last4}", Modifier.weight(1f), maxLines = 1)
                        Text(Format.money(s.total), fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.height(4.dp))
                    SplitBar(s.theirShare, mineColor, theirColor, 6.dp)
                    Text(
                        "Bạn ${Format.money(s.mine)} · $name ${Format.money(s.theirs)}",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
        }
        Text(
            "Phần của $name là các khoản đã ghi nợ (đã trừ hoàn hàng), còn lại tính là của bạn.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun PersonStat(who: String, amount: Long, share: Float, color: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    Column(modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).background(color.copy(alpha = if (isDarkUi) 0.16f else 0.10f)).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(color))
            Spacer(Modifier.width(6.dp))
            Text(who, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.weight(1f))
            Text("${(share * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge, color = color, fontWeight = FontWeight.Bold)
        }
        Text(Format.money(amount), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Thanh hai màu: bên trái phần của bạn, bên phải phần người kia. */
@Composable
private fun SplitBar(theirShare: Float, mine: androidx.compose.ui.graphics.Color, theirs: androidx.compose.ui.graphics.Color, height: androidx.compose.ui.unit.Dp) {
    Row(Modifier.fillMaxWidth().height(height).clip(androidx.compose.foundation.shape.RoundedCornerShape(height / 2))) {
        val t = theirShare.coerceIn(0f, 1f)
        if (t < 1f) Box(Modifier.weight(1f - t).fillMaxHeight().background(mine))
        if (t > 0f) Box(Modifier.weight(t).fillMaxHeight().background(theirs))
    }
}

@Composable
private fun CoverageNote(firstTime: Long) {
    Text(
        "Dữ liệu tính từ ${Format.date(firstTime)}, các kỳ trước đó chưa có giao dịch nên để trống.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
    )
}

/** Mức tăng giảm: có mũi tên và dấu, không chỉ dựa vào màu. */
@Composable
private fun DeltaText(delta: Long) {
    if (delta == 0L) {
        Tag("không đổi", MaterialTheme.colorScheme.outline, Modifier.padding(top = 3.dp))
        return
    }
    Tag((if (delta > 0) "↑ " else "↓ ") + shortMoney(kotlin.math.abs(delta)), if (delta > 0) NegativeRed else PositiveGreen, Modifier.padding(top = 3.dp))
}

// ---------------------- Mục Thẻ ----------------------

@Composable
fun CardsReport(vm: AppViewModel, pad: PaddingValues, onOpenCard: (Long) -> Unit) {
    val allTxs by vm.transactions.collectAsStateWithLifecycle()
    val cards by vm.cards.collectAsStateWithLifecycle()
    val filter by vm.reportFilter.collectAsStateWithLifecycle()
    val today = remember { LocalDate.now() }
    val zone = remember { ZoneId.systemDefault() }
    val txs = remember(allTxs, filter.excludeUnusual) { Reports.spendTxs(allTxs, filter.excludeUnusual) }
    val range = Reports.range(filter.unit, filter.anchor)
    val ranges = chartRanges(filter, today)
    val selected = ranges.indexOfFirst { filter.anchor in it }.takeIf { it >= 0 }
    val reports = Reports.cardReports(cards, txs, filter, today, zone)
    val learned by vm.learnedCategories.collectAsStateWithLifecycle()
    // Ưu đãi từng thẻ trong kỳ đang xem, cùng cách tính với "Giá trị từng thẻ" ở mục Hiệu quả; tính ở nền
    val values by produceState<Map<Long, CardValue>?>(null, txs, cards, learned, filter) {
        value = null
        value = withContext(Dispatchers.Default) {
            val categoryOf = { t: vn.vithe.data.TransactionEntity -> Categorizer.of(t, learned) }
            Efficiency.cardValues(cards, txs, filter, categoryOf, today, zone).associateBy { it.card.id }
        }
    }
    // Màu theo thẻ (thứ tự cố định), không đổi khi xếp hạng thay đổi
    val slots = cards.sortedBy { it.id }.mapIndexed { i, c -> c.id to i }.toMap()
    val series = Reports.cardSeries(txs, ranges, zone)

    @Composable
    fun colorOf(card: CardEntity) = seriesColor(slots.getValue(card.id))

    val stack: Slot = { m ->
        val colors = cards.sortedBy { it.id }.map { it to colorOf(it) }
        Block("Chi tiêu theo thẻ qua các kỳ", null, m) {
            ColumnChart(
                ranges.mapIndexed { i, r -> ChartColumn(r.shortLabel, colors.map { (c, col) -> col to (series[i][c.id] ?: 0) }) },
                selected, { vm.reportFilter.value = filter.copy(anchor = ranges[it].start) },
            )
            Spacer(Modifier.height(8.dp))
            ChartLegend(colors.filter { (c, _) -> series.any { (it[c.id] ?: 0) > 0 } }.map { (c, col) -> col to c.name })
        }
    }
    val table: Slot = { m ->
        Block("So sánh các thẻ", range.label, m) {
            reports.forEach { r ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpenCard(r.card.id) }.padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MiniCard(r.card, width = 60.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.card.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (r.count > 0) "${r.count} GD · TB ${shortMoney(r.average)} · ${r.share}%" else "Không có giao dịch",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                        )
                        rewardLine(values?.get(r.card.id), values == null)?.let { (text, positive) ->
                            Text(
                                text, style = MaterialTheme.typography.bodySmall, fontWeight = if (positive) FontWeight.Medium else null,
                                color = if (positive) PositiveGreen else MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Format.money(r.spend), fontWeight = FontWeight.Bold)
                        DeltaText(r.spend - r.previous)
                    }
                }
            }
            Text(
                "Hoàn gồm thưởng mốc và đã trừ hoàn hàng, nên có thể cao hơn tổng \"hoàn ≈\" ở tab Giao dịch (thưởng mốc tính cho cả kỳ).",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
    val debt: Slot = { m ->
        val values = Reports.debtSeries(cards, allTxs, ranges, today, zone)
        val color = seriesColor(0)
        Block("Dư nợ cuối kỳ", "Tổng các thẻ, tính lại từ giao dịch đã ghi", m) {
            ColumnChart(
                ranges.mapIndexed { i, r -> ChartColumn(r.shortLabel, listOf(color to values[i])) },
                selected, { vm.reportFilter.value = filter.copy(anchor = ranges[it].start) },
            )
        }
    }
    val idle: Slot = { m ->
        val list = Reports.idleCards(cards, allTxs, today, zone)
        Block("Thẻ ít dùng", "Không chi tiêu từ ${Reports.IDLE_DAYS} ngày trở lên", m) {
            if (list.isEmpty()) Text("Thẻ nào cũng đang được dùng.", style = MaterialTheme.typography.bodySmall)
            list.forEach { (card, days) ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpenCard(card.id) }.padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MiniCard(card, width = 52.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(card.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        Text(
                            days?.let { "Lần cuối $it ngày trước" } ?: "Chưa có giao dịch",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                        )
                    }
                    if (card.annualFee > 0) Tag("Phí ${shortMoney(card.annualFee)}/năm", WarningAmber)
                }
            }
        }
    }

    ReportPage(pad) { columns ->
        item { ReportFilterBar(filter, today) { vm.reportFilter.value = it } }
        item {
            val spend = reports.sumOf { it.spend }
            val earned = values?.values?.sumOf { it.earned }
            HeadlineBlock(
                range, Reports.cardSummary(reports), null,
                listOf(
                    "Tổng chi" to Format.money(spend),
                    "Tổng hoàn ≈" to (earned?.let(Format::money) ?: "…"),
                    "Tỷ lệ hoàn" to (earned?.takeIf { spend > 0 }?.let { percentText(it * 100.0 / spend) } ?: "…"),
                ),
            )
        }
        slots(listOf(stack, table, debt, idle), columns)
    }
}

// ---------------------- Mục Hiệu quả ----------------------

private class EfficiencyData(
    val missed: MissedReport,
    val values: List<CardValue>,
    val discipline: PaymentDiscipline,
)

@Composable
fun EfficiencyReport(vm: AppViewModel, pad: PaddingValues, onOpenCard: (Long) -> Unit) {
    val allTxs by vm.transactions.collectAsStateWithLifecycle()
    val cards by vm.cards.collectAsStateWithLifecycle()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val learned by vm.learnedCategories.collectAsStateWithLifecycle()
    val visits by vm.loungeVisits.collectAsStateWithLifecycle()
    val filter by vm.reportFilter.collectAsStateWithLifecycle()
    val today = remember { LocalDate.now() }
    val zone = remember { ZoneId.systemDefault() }
    val range = Reports.range(filter.unit, filter.anchor)

    // Mô phỏng lại từng giao dịch trên mọi thẻ khá nặng ở kỳ dài, nên tính ở nền
    val data by produceState<EfficiencyData?>(null, allTxs, cards, learned, filter) {
        value = null
        value = withContext(Dispatchers.Default) {
            val categoryOf = { t: vn.vithe.data.TransactionEntity -> Categorizer.of(t, learned) }
            val txs = Reports.spendTxs(allTxs, filter.excludeUnusual)
            EfficiencyData(
                Efficiency.missed(cards, txs, range, categoryOf, zone),
                Efficiency.cardValues(cards, txs, filter, categoryOf, today, zone),
                Efficiency.discipline(cards, allTxs, range, today, zone),
            )
        }
    }

    ReportPage(pad) { columns ->
        item { ReportFilterBar(filter, today, showCompare = false) { vm.reportFilter.value = it } }
        val d = data
        if (d == null) {
            item { Text("Đang tính…", style = MaterialTheme.typography.bodyMedium) }
            return@ReportPage
        }
        item {
            val earned = d.values.sumOf { it.earned }
            val fees = d.values.sumOf { it.fee }
            HeadlineBlock(
                range,
                Efficiency.summary(d.missed.total, d.values, Format::money),
                null,
                listOf("Ưu đãi nhận" to Format.money(earned), "Phí thường niên" to Format.money(fees), "Giá trị ròng" to Format.money(earned - fees)),
            )
        }
        val missed: Slot = { m ->
            Block("Tiền bỏ lỡ", "Nếu mỗi giao dịch dùng thẻ tốt nhất", m) {
                AnimatedMoney(d.missed.total, MaterialTheme.typography.headlineSmall, if (d.missed.total > 0) NegativeRed else PositiveGreen)
                if (d.missed.items.isEmpty()) {
                    Text("Không có khoản nào bỏ lỡ.", style = MaterialTheme.typography.bodySmall)
                } else {
                    var order by rememberSaveable { mutableStateOf(MissedOrder.RECENT) }
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MissedOrder.entries.forEach { o -> FilterChip(selected = order == o, onClick = { order = o }, label = { Text(o.label) }) }
                    }
                    Text("${d.missed.items.size} giao dịch · cuộn để xem hết", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    // Danh sách cuộn riêng trong khối, để khối không dài hết trang
                    Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                        d.missed.items.sortedBy(order).forEach { x ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(x.tx.merchant.ifBlank { "Giao dịch" }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${Format.dayMonth(Format.toLocal(x.tx.time).toLocalDate())} · ${Format.money(x.tx.amount)} · ${x.actualCard.name}",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    Text("Lần sau dùng ${x.bestCard.name}", style = MaterialTheme.typography.bodySmall, color = Accent.violet, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (x.unlock > 0) {
                                        Text("Còn giúp thẻ đó mở thêm ≈ ${Format.money(x.unlock)} (đạt mốc / đủ tối thiểu)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Tag("+" + Format.money(x.missed), NegativeRed)
                            }
                        }
                    }
                }
            }
        }
        val value: Slot = { m ->
            Block("Giá trị từng thẻ", "Ưu đãi trừ phí thường niên chia theo kỳ", m) {
                d.values.forEach { v ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpenCard(v.card.id) }.padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MiniCard(v.card, width = 60.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(v.card.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                            Text(
                                when {
                                    !v.hasPolicy -> "Chưa thiết lập ưu đãi"
                                    v.points > 0 && v.earned == 0L -> "${v.points} dặm · chưa có giá trị dặm"
                                    else -> v.effectiveRate?.let { "Hoàn thực tế ${"%.2f".format(it).replace('.', ',')}%" } ?: "Không có chi tiêu"
                                },
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                (if (v.net >= 0) "+" else "−") + Format.money(kotlin.math.abs(v.net)), fontWeight = FontWeight.Bold,
                                color = if (v.net >= 0) PositiveGreen else NegativeRed,
                            )
                            if (v.fee > 0) Tag("phí ${shortMoney(v.fee)}", WarningAmber, Modifier.padding(top = 3.dp))
                        }
                    }
                }
            }
        }
        val progress: Slot = { m ->
            Block("Tiến độ quyền lợi", "Kỳ ưu đãi hiện tại của từng thẻ", m) {
                val rows = statuses.mapNotNull { s -> benefitLine(s, allTxs, visits, learned, today, zone)?.let { s to it } }
                if (rows.isEmpty()) Text("Chưa có thẻ nào thiết lập ưu đãi.", style = MaterialTheme.typography.bodySmall)
                rows.forEach { (s, line) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpenCard(s.card.id) }.padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MiniCard(s.card, width = 52.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.card.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                            Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        val pay: Slot = { m ->
            Block("Kỷ luật thanh toán", range.label, m) {
                val p = d.discipline
                LabelValue(
                    "Sao kê trả đủ đúng hạn", if (p.statements > 0) "${p.paidOnTime} / ${p.statements}" else "Chưa có sao kê đến hạn",
                    if (p.statements > 0 && p.paidOnTime == p.statements) PositiveGreen else androidx.compose.ui.graphics.Color.Unspecified,
                )
                p.averageFreeDays?.let { LabelValue("Miễn lãi trung bình mỗi khoản chi", "$it ngày") }
                Text(
                    "Tính từ giao dịch thanh toán app ghi được; thiếu thông báo trả thẻ thì số này sẽ thấp hơn thực tế.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        slots(listOf(missed, value, progress, pay), columns)
        item {
            Text(
                "Ngân hàng tính ưu đãi theo kỳ của từng thẻ; app chia ưu đãi mỗi kỳ vào các tháng theo chi tiêu thực tế để so sánh được giữa các thẻ. " +
                    "Đây là ước tính theo chính sách hiện tại và danh mục app gán, ngân hàng tính theo mã ngành nên có thể chênh.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

/** Một dòng tóm tắt việc gần nhất cần để ý của thẻ: mốc, trần, phòng chờ, miễn phí thường niên. */
private fun benefitLine(
    status: CardStatus,
    txs: List<vn.vithe.data.TransactionEntity>,
    visits: List<vn.vithe.data.LoungeVisitEntity>,
    learned: Map<String, String>,
    today: LocalDate,
    zone: ZoneId,
): String? {
    val e = estimateFor(status, txs, learned, today, zone) ?: return null
    val policy = e.policy
    val parts = buildList {
        e.nextMilestone?.let { (need, amount) -> add("Chi thêm ${shortMoney(need)} để nhận ${shortMoney(amount)}") }
        e.nextTier?.let { (need, _) -> add("Chi thêm ${shortMoney(need)} để lên bậc") }
        if (e.minSpendRemaining > 0) add("Thiếu ${shortMoney(e.minSpendRemaining)} chi tối thiểu")
        if (e.capReached) add("Đã chạm trần kỳ")
        e.capRemaining?.takeIf { it > 0 && policy.kind == RewardKind.CASHBACK }?.let { add("Còn ${shortMoney(it)} đến trần") }
        Rewards.feeWaiver(status.card, policy, txs.filter { it.cardId == status.card.id }, today, zone)?.let { w ->
            add(if (w.freeUntil != null) "Miễn phí năm đến %02d/%d".format(w.freeUntil.monthValue, w.freeUntil.year) else if (w.done) "Đủ miễn phí năm" else "Còn ${shortMoney(w.remaining)} để miễn phí năm")
        }
        loungeSummary(status, txs, visits, learned, today, zone)?.let { add("Phòng chờ QN ${it.domesticAvailable} · QT ${it.internationalAvailable}") }
    }
    return parts.take(3).joinToString(" · ").ifEmpty { "Không có mốc nào cần theo dõi" }
}

private fun percentText(p: Double) = "%.2f".format(p).replace('.', ',') + "%"

/** Dòng ưu đãi trong box "So sánh các thẻ": nội dung và có phải số dương để tô xanh không. */
private fun rewardLine(v: CardValue?, loading: Boolean): Pair<String, Boolean>? = when {
    loading -> "Đang tính hoàn…" to false
    v == null -> null
    !v.hasPolicy -> "Chưa cài ưu đãi" to false
    v.points > 0 && v.earned == 0L -> "${v.points} dặm · chưa có giá trị dặm" to false
    v.spend <= 0 -> null
    v.points > 0 -> "Hoàn ≈ ${Format.money(v.earned)} (${v.points} dặm)" + (v.effectiveRate?.let { " · ${percentText(it)}" } ?: "") to (v.earned > 0)
    else -> "Hoàn ${Format.money(v.earned)}" + (v.effectiveRate?.let { " · ${percentText(it)}" } ?: "") to (v.earned > 0)
}

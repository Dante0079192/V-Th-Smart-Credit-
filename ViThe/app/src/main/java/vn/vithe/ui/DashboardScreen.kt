@file:OptIn(ExperimentalMaterial3Api::class)

package vn.vithe.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CreditCardOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.NotificationImportant
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import vn.vithe.domain.Advice
import vn.vithe.domain.AdviceKind
import vn.vithe.domain.Advisor
import vn.vithe.domain.CardStatus
import vn.vithe.domain.Categorizer
import vn.vithe.domain.Insights
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

@Composable
fun DashboardScreen(
    vm: AppViewModel,
    onOpenCard: (Long) -> Unit,
    onOpenCards: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenTx: (Long) -> Unit,
    onOpenDebts: () -> Unit = {},
    onOpenPlan: () -> Unit = {},
) {
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val ledger by vm.ledger.collectAsStateWithLifecycle()
    val debtor by vm.debtorName.collectAsStateWithLifecycle()
    val lastBackup by vm.lastBackupAt.collectAsStateWithLifecycle()
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val reviewCount by vm.reviewCount.collectAsStateWithLifecycle()
    val today = remember { LocalDate.now() }
    val zone = remember { ZoneId.systemDefault() }

    val learned by vm.learnedCategories.collectAsStateWithLifecycle()
    val estimates = remember(statuses, txs, learned) { statuses.mapNotNull { estimateFor(it, txs, learned, today, zone) } }

    val pager = rememberPagerState(pageCount = { SECTIONS.size })
    val scope = rememberCoroutineScope()
    Scaffold(
        topBar = {
            Column(Modifier.background(MaterialTheme.colorScheme.surface)) {
                TopAppBar(title = { Text("Tổng quan") }, actions = { NotificationBell(vm, onOpenNotifications, onOpenCard, onOpenTx) })
                PillTabs(
                    SECTIONS, pager.currentPage,
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp).widthIn(max = 560.dp),
                ) { i -> scope.launch { pager.animateScrollToPage(i) } }
            }
        },
    ) { pad ->
        // Vuốt ngang để chuyển mục, hoặc bấm tab
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
        when (page) {
            1 -> { SpendingReport(vm, pad); return@HorizontalPager }
            2 -> { CardsReport(vm, pad, onOpenCard); return@HorizontalPager }
            3 -> { EfficiencyReport(vm, pad, onOpenCard); return@HorizontalPager }
        }
        val columns = dashboardColumns()
        val visits by vm.loungeVisits.collectAsStateWithLifecycle()
        val hasLounge = statuses.any { loungeSummary(it, txs, visits, learned) != null }

        val hero: Slot = { m -> HeroBlock(statuses, estimates, onOpenCard, m) }
        val pick: Slot = { m -> SmartPickBlock(statuses, txs, learned, today, zone, onOpenCard, m) }
        val upcoming: Slot = { m -> Upcoming(statuses, onOpenCard, m) }
        val lounge: Slot = { m -> LoungeBlock(vm, statuses, txs, learned, onOpenCard, m) }
        val usage: Slot = { m -> UtilizationBlock(statuses, onOpenCard, m) }
        // Thứ tự theo độ gấp: việc cần làm, rồi đến phân tích
        val planning = listOfNotNull(upcoming, usage, lounge.takeIf { hasLounge })
        val advice = remember(statuses, txs, visits, learned) {
            Advisor.advise(statuses, txs, visits, { Categorizer.of(it, learned) }, today, zone, Format::money)
        }

        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = pad.calculateTopPadding() + 4.dp,
                bottom = pad.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (statuses.isEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth().clickable(onClick = onOpenCards), colors = surfaceCard()) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Chưa có thẻ nào", style = MaterialTheme.typography.titleMedium)
                            Text("Vào tab Thẻ để thêm thẻ tín dụng đầu tiên.")
                        }
                    }
                }
                return@LazyColumn
            }
            var n = 0
            fun next() = n++
            if (columns == 1) {
                item { Box(Modifier.appear(next())) { hero(Modifier.fillMaxWidth()) } }
                item { Box(Modifier.appear(next())) { Alerts(statuses, reviewCount, lastBackup, today, onOpenCard, onOpenReview, onOpenSettings) } }
                if (!ledger.isEmpty) item { Box(Modifier.appear(next())) { DebtSummaryCard(ledger, debtor, onOpenDebts) } }
                item { Box(Modifier.appear(next())) { AdviceBlock(advice, onOpenCard) } }
                item { Box(Modifier.appear(next())) { PlanEntryCard(onOpenPlan) } }
                (listOf(pick) + planning).forEach { slot -> item { Box(Modifier.appear(next())) { slot(Modifier.fillMaxWidth()) } } }
            } else {
                item { Box(Modifier.appear(next())) { EvenRow(listOf(hero, pick), columns = 2, weights = if (columns >= 3) listOf(5f, 7f) else null) } }
                item { Box(Modifier.appear(next())) { Alerts(statuses, reviewCount, lastBackup, today, onOpenCard, onOpenReview, onOpenSettings) } }
                if (!ledger.isEmpty) item { Box(Modifier.appear(next())) { DebtSummaryCard(ledger, debtor, onOpenDebts) } }
                item { Box(Modifier.appear(next())) { AdviceBlock(advice, onOpenCard) } }
                item { Box(Modifier.appear(next())) { PlanEntryCard(onOpenPlan) } }
                item { SectionTitle("Sắp tới") }
                planning.chunked(columns).forEach { row -> item { Box(Modifier.appear(next())) { EvenRow(row, columns) } } }
            }
        }
        }
    }
}

private val SECTIONS = listOf("Hôm nay", "Chi tiêu", "Thẻ", "Hiệu quả")

internal typealias Slot = @Composable (Modifier) -> Unit

/** Một hàng các khối cao bằng nhau. Hàng thiếu khối thì để trống chỗ, giữ thẳng cột với hàng trên. */
@Composable
internal fun EvenRow(slots: List<Slot>, columns: Int, weights: List<Float>? = null) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        slots.forEachIndexed { i, slot -> slot(Modifier.weight(weights?.get(i) ?: 1f).fillMaxHeight()) }
        repeat(columns - slots.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
    )
}

@Composable
internal fun Block(title: String, subtitle: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val (icon, accent) = blockStyle(title)
    SectionCard(title, modifier, subtitle, icon, accent, content = content)
}

/** Biểu tượng và màu nhấn của từng khối, để các khối không đơn điệu một màu. */
@Composable
private fun blockStyle(title: String): Pair<ImageVector, Color> {
    val I = Icons.Default
    return when {
        title.startsWith("Gợi ý") -> I.Lightbulb to Accent.amber
        title.startsWith("Lịch thanh toán") -> I.CalendarMonth to Accent.blue
        title.startsWith("Nên quẹt") -> I.AutoAwesome to Accent.violet
        title.startsWith("Phòng chờ") -> I.FlightTakeoff to Accent.sky
        title.startsWith("Mức dùng") -> I.DataUsage to Accent.teal
        title.startsWith("Xu hướng") -> I.ShowChart to Accent.blue
        title.startsWith("Danh mục") -> I.Category to Accent.violet
        title.startsWith("So sánh danh mục") -> I.CompareArrows to Accent.pink
        title.startsWith("Chi nhiều nhất") -> I.Storefront to Accent.pink
        title.startsWith("Khoản định kỳ") -> I.Autorenew to Accent.teal
        title.startsWith("Bạn và") -> I.People to Accent.pink
        title.startsWith("Chi tiêu theo thẻ") -> I.BarChart to Accent.blue
        title.startsWith("So sánh các thẻ") -> I.CreditCard to Accent.violet
        title.startsWith("Dư nợ") -> I.AccountBalance to NegativeRed
        title.startsWith("Thẻ ít dùng") -> I.CreditCardOff to Accent.amber
        title.startsWith("Tiền bỏ lỡ") -> I.MoneyOff to NegativeRed
        title.startsWith("Giá trị") -> I.Savings to PositiveGreen
        title.startsWith("Tiến độ") -> I.EmojiEvents to Accent.amber
        title.startsWith("Kỷ luật") -> I.Verified to Accent.teal
        else -> I.Insights to MaterialTheme.colorScheme.primary
    }
}

// A. Cảnh báo: chỉ hiện khi có việc cần làm

@Composable
private fun Alerts(
    statuses: List<CardStatus>,
    reviewCount: Int,
    lastBackup: Long,
    today: LocalDate,
    onOpenCard: (Long) -> Unit,
    onOpenReview: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val items = buildList {
        statuses.filter { it.isOverdue }.forEach {
            add(Triple(Icons.Default.ErrorOutline, "${it.card.name} quá hạn ${-it.daysUntilDue} ngày, còn nợ ${Format.money(it.amountDue)}") { onOpenCard(it.card.id) })
        }
        statuses.filter { !it.isPaid && it.daysUntilDue in 0..3 }.forEach {
            add(Triple(Icons.Default.Schedule, "${it.card.name}: trả ${Format.money(it.amountDue)} ${Format.daysLeft(it.daysUntilDue)}") { onOpenCard(it.card.id) })
        }
        if (reviewCount > 0) add(Triple(Icons.Default.NotificationImportant, "$reviewCount giao dịch tự động cần chọn thẻ", onOpenReview))
        // Nhắc sao lưu khi chưa từng sao lưu hoặc đã quá 30 ngày
        val backupDays = if (lastBackup > 0) ChronoUnit.DAYS.between(Format.toLocal(lastBackup).toLocalDate(), today) else null
        if (backupDays == null) add(Triple(Icons.Default.Backup, "Chưa sao lưu dữ liệu. Bấm để sao lưu ra file", onOpenSettings))
        else if (backupDays > 30) add(Triple(Icons.Default.Backup, "Đã $backupDays ngày chưa sao lưu dữ liệu", onOpenSettings))
        statuses.forEach { s ->
            val exp = Insights.expiryDate(s.card) ?: return@forEach
            val days = ChronoUnit.DAYS.between(today, exp)
            if (days in 0..30) add(Triple(Icons.Default.CreditCardOff, "${s.card.name} hết hạn sau $days ngày (${Format.expiry(s.card)})") { onOpenCard(s.card.id) })
            if (days < 0) add(Triple(Icons.Default.CreditCardOff, "${s.card.name} đã hết hạn (${Format.expiry(s.card)})") { onOpenCard(s.card.id) })
        }
        statuses.forEach { s ->
            val fee = Insights.nextFeeDate(s.card, today) ?: return@forEach
            if (ChronoUnit.DAYS.between(today, fee) in 0..30 && !Insights.isFeeFree(s.card, fee)) {
                val amount = if (s.card.annualFee > 0) " ${Format.money(s.card.annualFee)}" else ""
                add(Triple(Icons.Default.EventBusy, "${s.card.name}: tháng ${fee.monthValue} thu phí thường niên$amount") { onOpenCard(s.card.id) })
            }
        }
    }
    if (items.isEmpty()) return
    Card(
        colors = surfaceCard(), shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDarkUi) 0.dp else 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
            items.forEach { (icon, text, onClick) -> AlertRow(icon, text, onClick) }
        }
    }
}

@Composable
private fun AlertRow(icon: ImageVector, text: String, onClick: () -> Unit) {
    // Quá hạn / sắp đến hạn: đỏ; hết hạn thẻ, phí: cam; còn lại: xanh
    val color = when (icon) {
        Icons.Default.ErrorOutline, Icons.Default.Schedule -> NegativeRed
        Icons.Default.CreditCardOff, Icons.Default.EventBusy -> WarningAmber
        else -> Accent.blue
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon, color, 34.dp)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
    }
}

// Gợi ý tự động: việc làm được ngay

@Composable
private fun AdviceBlock(items: List<Advice>, onOpenCard: (Long) -> Unit) {
    Block("Gợi ý cho bạn") {
        if (items.isEmpty()) {
            Text(
                "Hiện chưa có việc gì cần chú ý. App sẽ nhắc khi thẻ gần mốc thưởng, chạm trần, thiếu chi tối thiểu hoặc khi bạn quẹt chưa đúng thẻ.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
            )
        }
        items.forEach { a ->
            Row(
                Modifier.fillMaxWidth().clickable(enabled = a.cardId != null) { a.cardId?.let(onOpenCard) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconTile(
                    when (a.kind) {
                        AdviceKind.RISK -> Icons.Default.ErrorOutline
                        AdviceKind.SAVE -> Icons.Default.Savings
                        AdviceKind.EARN -> Icons.AutoMirrored.Filled.TrendingUp
                        AdviceKind.INFO -> Icons.Default.Schedule
                    },
                    when (a.kind) {
                        AdviceKind.RISK -> NegativeRed
                        AdviceKind.SAVE -> PositiveGreen
                        AdviceKind.EARN -> Accent.violet
                        AdviceKind.INFO -> Accent.blue
                    },
                    34.dp,
                )
                Spacer(Modifier.width(12.dp))
                Text(a.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

// B. Khối chính: kiểu ví điện tử, số quan trọng nhất và dải thẻ để vào nhanh

@Composable
private fun HeroBlock(
    statuses: List<CardStatus>,
    estimates: List<vn.vithe.domain.RewardEstimate>,
    onOpenCard: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val totalDebt = statuses.sumOf { it.currentDebt }
    val totalLimit = statuses.sumOf { it.card.creditLimit }
    val totalDue = statuses.sumOf { it.amountDue }
    val utilization = if (totalLimit > 0) (totalDebt.toFloat() / totalLimit).coerceIn(0f, 1f) else 0f
    val cash = estimates.filter { it.policy.kind == vn.vithe.domain.RewardKind.CASHBACK }.sumOf { it.earned }
    val miles = estimates.filter { it.policy.kind == vn.vithe.domain.RewardKind.POINTS }.sumOf { it.earned }
    HeroCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tổng dư nợ · ${statuses.size} thẻ", style = MaterialTheme.typography.labelLarge, color = OnHero.muted, modifier = Modifier.weight(1f))
            Text(
                "${(utilization * 100).toInt()}% hạn mức", style = MaterialTheme.typography.labelMedium, color = OnHero.text,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
        AnimatedMoney(totalDebt, MaterialTheme.typography.displaySmall, OnHero.text)
        Spacer(Modifier.height(10.dp))
        AnimatedBar(utilization, utilizationColor(utilization), track = Color.White.copy(alpha = 0.16f), height = 8.dp)
        Spacer(Modifier.height(4.dp))
        Text("Tổng hạn mức ${Format.money(totalLimit)}", style = MaterialTheme.typography.bodySmall, color = OnHero.muted)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassStat(Icons.Default.Payments, "Cần trả", Modifier.weight(1f).fillMaxHeight()) {
                if (totalDue > 0) AnimatedMoney(totalDue, MaterialTheme.typography.titleMedium, OnHero.red, short = true)
                else Text("✓ Đã trả", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = OnHero.green)
            }
            GlassStat(Icons.Default.AccountBalanceWallet, "Khả dụng", Modifier.weight(1f).fillMaxHeight()) {
                AnimatedMoney((totalLimit - totalDebt).coerceAtLeast(0), MaterialTheme.typography.titleMedium, OnHero.green, short = true)
            }
            if (estimates.isNotEmpty()) {
                GlassStat(Icons.Default.Savings, "Ưu đãi kỳ này", Modifier.weight(1f).fillMaxHeight()) {
                    Text(
                        listOfNotNull(
                            shortMoney(cash).takeIf { cash > 0 || miles == 0L },
                            if (miles > 0) java.text.NumberFormat.getIntegerInstance(java.util.Locale("vi", "VN")).format(miles) + " dặm" else null,
                        ).joinToString(" + "),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = OnHero.gold, maxLines = 2,
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(16.dp))
        // Dải thẻ: chạm để mở, như danh sách thẻ trong ví
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            statuses.forEach { s ->
                Box(Modifier.pressClick { onOpenCard(s.card.id) }.shadow(4.dp, RoundedCornerShape(8.dp))) { MiniCard(s.card, width = 96.dp) }
            }
        }
    }
}

// C. Lịch thanh toán sắp tới

@Composable
private fun Upcoming(statuses: List<CardStatus>, onOpenCard: (Long) -> Unit, modifier: Modifier = Modifier) {
    val unpaid = statuses.filter { !it.isPaid }.sortedBy { it.dueDate }
    val paid = statuses.filter { it.isPaid }.sortedBy { it.nextDueDate }
    Block("Lịch thanh toán", "Sắp xếp theo hạn trả gần nhất", modifier) {
        (unpaid + paid).forEach { s ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpenCard(s.card.id) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiniCard(s.card, width = 52.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${s.card.name} ·${s.card.last4}", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(3.dp))
                    Tag(
                        if (s.isPaid) "kỳ tới ${Format.dayMonth(s.nextDueDate)}"
                        else if (s.isOverdue) "quá hạn ${-s.daysUntilDue} ngày"
                        else "hạn ${Format.dayMonth(s.dueDate)} · ${Format.daysLeft(s.daysUntilDue)}",
                        when {
                            s.isPaid -> PositiveGreen
                            s.daysUntilDue <= 3 -> NegativeRed
                            s.daysUntilDue <= 7 -> WarningAmber
                            else -> Accent.blue
                        },
                    )
                }
                Text(
                    if (s.isPaid) "✓ Đã trả" else Format.money(s.amountDue),
                    fontWeight = FontWeight.Bold,
                    color = if (s.isPaid) PositiveGreen else NegativeRed,
                )
            }
        }
    }
}

/** Tiến độ mốc ở thẻ khác: chỉ để cân nhắc, thứ hạng vẫn theo số tiền chắc chắn nhận được. */
@Composable
private fun MilestoneLine(h: vn.vithe.domain.MilestoneHint, prefix: String = "Thay vào đó") {
    Text(
        "$prefix: ${h.card.name} còn ${shortMoney(h.need)} đến thưởng ${shortMoney(h.bonus)}",
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 2,
    )
}

/** Thẻ còn thiếu chi tiêu để miễn phí thường niên: quẹt thẻ đó dù hoàn ít vẫn có thể lợi hơn. */
@Composable
private fun FeeWaiverLine(h: vn.vithe.domain.FeeWaiverHint, prefix: String = "Hoặc") {
    Text(
        "$prefix: ${h.card.name} còn thiếu ${shortMoney(h.remaining)}" + (h.deadline?.let { " trước ${Format.dayMonth(it)}" } ?: "") +
            " để miễn phí ${shortMoney(h.fee)}",
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 2,
    )
}

/** Một dòng trong bảng thẻ theo danh mục. Chạm để xem xếp hạng đầy đủ của danh mục đó. */
@Composable
private fun CategoryPickRow(pick: vn.vithe.domain.CategoryPick, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        CategoryBadge(pick.category, 36.dp)
        Spacer(Modifier.width(12.dp))
        val rec = pick.recommendation
        Column(Modifier.weight(1f)) {
            Text(pick.category.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
            if (rec == null) {
                Text("Chưa có thẻ nào có lợi", style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(rec.status.card.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "Miễn lãi ${rec.freeDays} ngày" + (pick.capLeft?.let { " · còn trần ${shortMoney(it)}" } ?: " · không trần"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, maxLines = 1,
                )
            }
        }
        if (rec != null) {
            Spacer(Modifier.width(8.dp))
            Tag("%.1f%%".format(pick.ratePercent).replace('.', ',').replace(",0%", "%"), PositiveGreen)
        }
    }
}

// D. Nên quẹt thẻ nào: hỏi nhanh theo danh mục + số tiền, xếp theo ưu đãi thêm rồi đến ngày miễn lãi

@Composable
private fun SmartPickBlock(
    statuses: List<CardStatus>,
    txs: List<vn.vithe.data.TransactionEntity>,
    learned: Map<String, String>,
    today: LocalDate,
    zone: ZoneId,
    onOpenCard: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var question by rememberSaveable { mutableStateOf("") }
    val parsed = remember(question) { vn.vithe.domain.Rewards.parseQuestion(question) }
    var pickedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    // Gõ câu hỏi mà không nhận ra danh mục thì coi là Khác, giống cách app xếp nơi giao dịch lạ
    val unrecognized = question.isNotBlank() && pickedCategory == null && parsed.category == null
    val category = vn.vithe.domain.Category.of(pickedCategory) ?: parsed.category ?: vn.vithe.domain.Category.OTHER.takeIf { unrecognized }
    val amount = parsed.amount ?: 1_000_000
    val idle = question.isBlank() && pickedCategory == null
    var pickedOverseas by rememberSaveable { mutableStateOf(false) }
    val overseas = pickedOverseas || parsed.overseas
    val picks = remember(statuses, txs, learned) {
        vn.vithe.domain.Rewards.bestByCategory(statuses, txs, { Categorizer.of(it, learned) }, today, zone)
    }
    val ranked = remember(statuses, txs, learned, category, amount, question, overseas) {
        vn.vithe.domain.Rewards.recommend(statuses, txs, { Categorizer.of(it, learned) }, category, amount, today, zone, question, overseas)
    }
    var showCategories by remember { mutableStateOf(false) }

    Block("Nên quẹt thẻ nào", if (idle && !overseas) "Thẻ tốt nhất lúc này theo từng danh mục" else "Xếp theo ưu đãi nhận thêm, rồi đến số ngày miễn lãi", modifier) {
        OutlinedTextField(
            question, { question = it; pickedCategory = null },
            placeholder = { Text("VD: 2tr ăn uống, 500k Grab", maxLines = 1) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            shape = RoundedCornerShape(18.dp),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            Box {
                androidx.compose.material3.FilterChip(
                    selected = category != null,
                    onClick = { showCategories = true },
                    label = { Text(if (unrecognized) "Khác (chưa nhận ra)" else category?.label ?: "Mọi danh mục") },
                    leadingIcon = category?.let { c -> { Icon(c.icon, null, Modifier.size(16.dp), tint = Color(c.color)) } },
                )
                androidx.compose.material3.DropdownMenu(expanded = showCategories, onDismissRequest = { showCategories = false }) {
                    androidx.compose.material3.DropdownMenuItem(text = { Text("Mọi danh mục") }, onClick = { pickedCategory = null; showCategories = false })
                    vn.vithe.domain.Category.entries.forEach { c ->
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(c.label) },
                            leadingIcon = { Icon(c.icon, null, tint = Color(c.color)) },
                            onClick = { pickedCategory = c.name; showCategories = false },
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            androidx.compose.material3.FilterChip(
                selected = overseas,
                onClick = { pickedOverseas = !pickedOverseas },
                label = { Text("Nước ngoài") },
            )
        }
        if (idle && !overseas) {
            Spacer(Modifier.height(6.dp))
            picks.forEach { p -> CategoryPickRow(p) { pickedCategory = p.category.name } }
            // Mốc là của thẻ, không phải của danh mục: chỉ nhắc một lần dưới bảng
            picks.firstNotNullOfOrNull { it.milestone }?.let {
                Spacer(Modifier.height(4.dp))
                MilestoneLine(it, prefix = "Gom chi tiêu")
            }
            vn.vithe.domain.Rewards.feeWaiverHint(statuses, txs, null, today, zone)?.let {
                Spacer(Modifier.height(4.dp))
                FeeWaiverLine(it, prefix = "Miễn phí năm")
            }
            return@Block
        }
        Text("Số tiền: ${Format.money(amount)}", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(6.dp))
        if (ranked.isEmpty()) {
            Text("Không thẻ nào còn đủ hạn mức cho ${Format.money(amount)}.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        vn.vithe.domain.Rewards.milestoneHint(statuses, txs, { Categorizer.of(it, learned) }, category, ranked.firstOrNull()?.status?.card?.id, today, zone)
            ?.let { MilestoneLine(it) }
        vn.vithe.domain.Rewards.feeWaiverHint(statuses, txs, ranked.firstOrNull()?.status?.card?.id, today, zone)
            ?.let { FeeWaiverLine(it) }
        ranked.take(3).forEachIndexed { i, r ->
            val card = r.status.card
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(12.dp))
                    .then(if (i == 0) Modifier.background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Accent.violet.copy(alpha = 0.16f), Accent.blue.copy(alpha = 0.08f)))) else Modifier)
                    .clickable { onOpenCard(card.id) }.padding(if (i == 0) 10.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiniCard(card, width = if (i == 0) 120.dp else 72.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    if (i == 0) Tag("★ Gợi ý tốt nhất", Accent.violet)
                    Text(
                        "${card.name} ·${card.last4}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Medium,
                    )
                    Text(
                        r.note ?: "Miễn lãi ${r.freeDays} ngày · còn ${Format.money(r.status.available)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (r.note != null) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    if (r.policy != null && r.extra > 0) {
                        Text("+" + formatReward(r.policy, r.extra).substringBefore(" ("), fontWeight = FontWeight.Bold, color = PositiveGreen)
                        Text("${r.freeDays} ngày miễn lãi", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    } else {
                        Text("${r.freeDays} ngày", fontWeight = FontWeight.Bold, color = if (i == 0) PositiveGreen else MaterialTheme.colorScheme.onSurface)
                        Text("miễn lãi", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }
    }
}

// Phòng chờ: còn bao nhiêu lượt ở từng thẻ, để biết dùng thẻ nào khi ra sân bay

@Composable
private fun LoungeBlock(
    vm: AppViewModel,
    statuses: List<CardStatus>,
    txs: List<vn.vithe.data.TransactionEntity>,
    learned: Map<String, String>,
    onOpenCard: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val visits by vm.loungeVisits.collectAsStateWithLifecycle()
    val rows = statuses.mapNotNull { s -> loungeSummary(s, txs, visits, learned)?.let { s to it } }
    if (rows.isEmpty()) return
    Block("Phòng chờ sân bay", "Lượt miễn phí còn lại", modifier) {
        rows.forEach { (s, l) ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpenCard(s.card.id) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MiniCard(s.card, width = 52.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${s.card.name} ·${s.card.last4}", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    l.nextExpiry?.let { (count, date) ->
                        Text("$count lượt hết hạn ${Format.dayMonth(date)}", style = MaterialTheme.typography.bodySmall, color = WarningAmber)
                    }
                }
                Text("QN ${l.domesticAvailable} · QT ${l.internationalAvailable}", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// F. Mức dùng hạn mức từng thẻ

@Composable
private fun UtilizationBlock(statuses: List<CardStatus>, onOpenCard: (Long) -> Unit, modifier: Modifier = Modifier) {
    Block("Mức dùng hạn mức", "Nên giữ mỗi thẻ dưới 30%", modifier) {
        statuses.sortedByDescending { it.utilization }.forEach { s ->
            Column(Modifier.fillMaxWidth().clickable { onOpenCard(s.card.id) }.padding(vertical = 6.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Text("${s.card.name} ·${s.card.last4}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    Text(
                        "${(s.utilization * 100).toInt()}%",
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold,
                        color = utilizationColor(s.utilization),
                    )
                }
                Spacer(Modifier.height(3.dp))
                AnimatedBar(s.utilization, utilizationColor(s.utilization))
            }
        }
    }
}

@file:OptIn(ExperimentalMaterial3Api::class)

package vn.vithe.ui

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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import vn.vithe.domain.Categorizer
import vn.vithe.domain.Plans
import java.time.LocalDate
import java.time.ZoneId

/** Kế hoạch tháng: mỗi danh mục nên quẹt thẻ nào và mục tiêu cần đạt của từng thẻ. */
@Composable
fun PlanScreen(vm: AppViewModel, onBack: () -> Unit, onOpenCard: (Long) -> Unit) {
    val cards by vm.cards.collectAsStateWithLifecycle()
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val learned by vm.learnedCategories.collectAsStateWithLifecycle()
    val today = remember { LocalDate.now() }
    val zone = remember { ZoneId.systemDefault() }
    // Mô phỏng nhiều lần quẹt nên tính ở nền
    val plan by produceState<Plans.Plan?>(null, cards, txs, learned) {
        value = withContext(Dispatchers.Default) { Plans.build(cards, txs, { Categorizer.of(it, learned) }, today, zone) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Kế hoạch tháng ${today.monthValue}") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } },
            )
        },
    ) { pad ->
        val p = plan
        if (p == null) {
            Column(Modifier.fillMaxSize().padding(pad), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text("Đang lập kế hoạch…", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }
        val top = pad.calculateTopPadding() + 4.dp
        val bottom = pad.calculateBottomPadding() + 24.dp
        val left: LazyListScope.() -> Unit = {
            item { PlanHero(p) }
            item { GroupTitle("Quẹt thẻ nào cho từng danh mục", "≈ mỗi tháng") }
            item {
                if (p.allocations.isEmpty()) EmptyState(Icons.Default.Insights, "Chưa đủ dữ liệu chi tiêu để lập kế hoạch")
                else Card(Modifier.fillMaxWidth(), colors = surfaceCard(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
                    p.allocations.forEachIndexed { i, a ->
                        if (i > 0) HorizontalDivider(Modifier.padding(start = 64.dp))
                        AllocationRow(a, continued = i > 0 && p.allocations[i - 1].category == a.category) { a.card?.let { onOpenCard(it.id) } }
                    }
                }
            }
            item {
                Text(
                    "Dựa trên chi tiêu trung bình ${p.historyDays} ngày gần nhất, quy ra 30 ngày. Danh mục chia thành nhiều dòng khi thẻ đầu chạm trần, phần còn lại chuyển sang thẻ kế tiếp.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                )
            }
        }
        val right: LazyListScope.() -> Unit = {
            item { GroupTitle("Mục tiêu từng thẻ", "kỳ hiện tại") }
            val byCard = p.goals.groupBy { it.card.id }
            if (byCard.isEmpty()) item { EmptyState(Icons.Default.Flag, "Không có mục tiêu nào cần theo dõi") }
            byCard.values.forEach { goals ->
                item(key = "g${goals.first().card.id}") { GoalCard(goals) { onOpenCard(goals.first().card.id) } }
            }
        }
        if (isWide()) {
            Row(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.weight(0.55f), contentPadding = PaddingValues(start = 24.dp, end = 12.dp, top = top, bottom = bottom), verticalArrangement = Arrangement.spacedBy(12.dp), content = left)
                LazyColumn(Modifier.weight(0.45f), contentPadding = PaddingValues(start = 12.dp, end = 24.dp, top = top, bottom = bottom), verticalArrangement = Arrangement.spacedBy(12.dp), content = right)
            }
        } else {
            LazyColumn(
                Modifier.readableWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top, bottom = bottom),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { left(); right() }
        }
    }
}

@Composable
private fun PlanHero(p: Plans.Plan) {
    val on = MaterialTheme.colorScheme.onPrimaryContainer
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = on),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text("Quẹt đúng kế hoạch, dự kiến hoàn", style = MaterialTheme.typography.labelLarge, color = on.copy(alpha = 0.8f))
            Text("≈ " + Format.money(p.expectedReward), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = PositiveGreen)
            Spacer(Modifier.height(10.dp))
            Text(
                "Chi tiêu dự kiến ${Format.money(p.monthlySpend)} / tháng" +
                    (if (p.monthlySpend > 0) " · tỷ lệ hoàn ≈ ${"%.2f".format(p.expectedReward * 100.0 / p.monthlySpend).replace('.', ',')}%" else ""),
                style = MaterialTheme.typography.bodySmall,
            )
            if (p.allocations.any { it.waivesFee }) {
                Text("Kế hoạch này cũng giúp đủ điều kiện miễn phí thường niên.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun AllocationRow(a: Plans.Allocation, continued: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        CategoryBadge(a.category, 38.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(if (continued) "${a.category.label} (phần còn lại)" else a.category.label, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("≈ ${Format.money(a.amount)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            val card = a.card
            if (card != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MiniCard(card, width = 36.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("${card.bank.short} ·${card.last4}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
            when {
                a.reward > 0 -> StatusPill("+" + Format.money(a.reward), PositiveGreen)
                a.waivesFee -> StatusPill("đủ miễn phí năm", MaterialTheme.colorScheme.tertiary)
                else -> StatusPill("không hoàn", MaterialTheme.colorScheme.outline)
            }
        }
    }
}

@Composable
private fun GoalCard(goals: List<Plans.Goal>, onClick: () -> Unit) {
    val card = goals.first().card
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick), colors = surfaceCard(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            MiniCard(card, width = 44.dp)
            Spacer(Modifier.width(12.dp))
            Text("${card.name} ·${card.last4}", Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
        }
        goals.forEachIndexed { i, g ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 64.dp))
            val (icon, color) = when (g.kind) {
                Plans.GoalKind.MIN_SPEND -> Icons.Default.Flag to MaterialTheme.colorScheme.error
                Plans.GoalKind.MILESTONE -> Icons.Default.CardGiftcard to PositiveGreen
                Plans.GoalKind.CAP_ROOM -> Icons.Default.VerticalAlignTop to MaterialTheme.colorScheme.primary
                Plans.GoalKind.FEE_WAIVER -> Icons.Default.EventAvailable to MaterialTheme.colorScheme.tertiary
            }
            val by = g.deadline?.let { if (g.kind == Plans.GoalKind.FEE_WAIVER) Format.date(it) else Format.dayMonth(it) }
            val text = when (g.kind) {
                Plans.GoalKind.MIN_SPEND -> "Chi thêm ${Format.money(g.need)}" + (by?.let { " trước $it" } ?: "") + " để kỳ này được hoàn"
                Plans.GoalKind.MILESTONE -> "Chi thêm ${Format.money(g.need)}" + (by?.let { " trước $it" } ?: "") + " để nhận thưởng ${Format.money(g.reward ?: 0)}"
                Plans.GoalKind.CAP_ROOM -> "Còn nhận được ${Format.money(g.need)} trước khi chạm trần" + (by?.let { " (đến $it)" } ?: "")
                Plans.GoalKind.FEE_WAIVER -> "Còn ${Format.money(g.need)} để miễn phí ${Format.money(g.reward ?: 0)}" + (by?.let { ", hạn $it" } ?: "")
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconCircle(icon, color, 36.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(text, style = MaterialTheme.typography.bodyMedium)
                    g.perMonth?.let {
                        Text("≈ ${Format.money(it)} mỗi tháng", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** Lối vào trên Tổng quan. */
@Composable
fun PlanEntryCard(onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick), colors = surfaceCard(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconCircle(Icons.Default.Insights, MaterialTheme.colorScheme.primary, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Kế hoạch tháng ${LocalDate.now().monthValue}", fontWeight = FontWeight.SemiBold)
                Text("Mỗi danh mục quẹt thẻ nào, mục tiêu từng thẻ, dự kiến hoàn bao nhiêu", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
        }
    }
}

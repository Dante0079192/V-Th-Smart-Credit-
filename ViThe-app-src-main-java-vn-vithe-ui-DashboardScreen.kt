@file:OptIn(ExperimentalMaterial3Api::class)

package vn.vithe.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.NotificationImportant
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vn.vithe.domain.CardStatus

@Composable
fun DashboardScreen(
    vm: AppViewModel,
    onOpenCard: (Long) -> Unit,
    onAddCard: () -> Unit,
    onOpenReview: () -> Unit,
) {
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val reviewCount by vm.reviewCount.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { TopAppBar(title = { Text("Ví Thẻ") }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddCard,
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Thêm thẻ") },
            )
        },
    ) { pad ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = pad.calculateTopPadding() + 8.dp,
                bottom = pad.calculateBottomPadding() + 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { SummaryCard(statuses) }
            if (reviewCount > 0) item { ReviewBanner(reviewCount, onOpenReview) }
            if (statuses.isEmpty()) {
                item {
                    Text(
                        "Chưa có thẻ nào. Bấm \"Thêm thẻ\" để bắt đầu.",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(vertical = 32.dp),
                    )
                }
            }
            items(statuses, key = { it.card.id }) { status ->
                CardStatusItem(status) { onOpenCard(status.card.id) }
            }
        }
    }
}

@Composable
private fun SummaryCard(statuses: List<CardStatus>) {
    val totalDebt = statuses.sumOf { it.currentDebt }
    val totalLimit = statuses.sumOf { it.card.creditLimit }
    val totalDue = statuses.sumOf { it.amountDue }
    val utilization = if (totalLimit > 0) (totalDebt.toFloat() / totalLimit).coerceIn(0f, 1f) else 0f

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("Tổng dư nợ", style = MaterialTheme.typography.labelLarge)
            Text(Format.money(totalDebt), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(progress = { utilization }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            Text(
                "Đã dùng ${(utilization * 100).toInt()}% trên tổng hạn mức ${Format.money(totalLimit)}",
                style = MaterialTheme.typography.bodySmall,
            )
            if (totalDue > 0) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Cần thanh toán (đã lên sao kê): ${Format.money(totalDue)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun ReviewBanner(count: Int, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.NotificationImportant, null)
            Spacer(Modifier.width(12.dp))
            Text("$count giao dịch tự động cần bạn xác nhận thẻ")
        }
    }
}

@Composable
private fun CardStatusItem(status: CardStatus, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick)) {
        CreditCardView(status.card, status.currentDebt)
        Spacer(Modifier.height(6.dp))
        DueLine(status)
    }
}

@Composable
fun DueLine(status: CardStatus) {
    val (text, urgent) = when {
        status.isPaid -> "✓ Đã trả kỳ ${Format.dayMonth(status.lastStatementDate)} · Sao kê tới: ${Format.dayMonth(status.nextStatementDate)}" to false
        else -> "Cần trả ${Format.money(status.amountDue)} · Hạn ${Format.dayMonth(status.dueDate)} (${Format.daysLeft(status.daysUntilDue)})" to
            (status.daysUntilDue <= 3)
    }
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (urgent) FontWeight.SemiBold else FontWeight.Normal,
        color = when {
            urgent -> MaterialTheme.colorScheme.error
            status.isPaid -> PositiveGreen
            else -> MaterialTheme.colorScheme.onSurface
        },
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

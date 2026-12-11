@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package vn.vithe.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Chair
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Redeem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import vn.vithe.data.CardEntity
import vn.vithe.data.LoungeVisitEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.domain.CardStatus
import vn.vithe.domain.Categorizer
import vn.vithe.domain.Category
import vn.vithe.domain.CategoryReward
import vn.vithe.domain.Lounge
import vn.vithe.domain.LoungePolicy
import vn.vithe.domain.LoungePool
import vn.vithe.domain.LoungeRefresh
import vn.vithe.domain.LoungeSummary
import vn.vithe.domain.PartnerReward
import vn.vithe.domain.RewardEstimate
import vn.vithe.domain.RewardKind
import vn.vithe.domain.RewardPeriod
import vn.vithe.domain.RewardPolicy
import vn.vithe.domain.RewardTemplate
import vn.vithe.domain.RewardTier
import vn.vithe.domain.Rewards
import vn.vithe.domain.SpendMilestone
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** "312.000 ₫" hoặc "1.250 dặm (≈ 375.000 ₫)". */
fun formatReward(policy: RewardPolicy, amount: Long): String = when (policy.kind) {
    RewardKind.CASHBACK -> Format.money(amount)
    RewardKind.POINTS -> {
        val pts = NumberFormat.getIntegerInstance(Locale("vi", "VN")).format(amount) + " dặm"
        if (policy.pointValue > 0) "$pts (≈ ${Format.money(policy.toVnd(amount))})" else pts
    }
}

private fun formatRate(policy: RewardPolicy, rate: Double): String {
    val r = if (rate % 1.0 == 0.0) rate.toLong().toString() else rate.toString().replace('.', ',')
    return when (policy.kind) {
        RewardKind.CASHBACK -> "$r%"
        RewardKind.POINTS -> "$r dặm / ${Format.money(policy.unitSpend)}"
    }
}

/** Ưu đãi dự kiến kỳ này của một thẻ, null nếu chưa thiết lập. */
fun estimateFor(
    status: CardStatus,
    txs: List<TransactionEntity>,
    learned: Map<String, String>,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): RewardEstimate? {
    val policy = RewardPolicy.decode(status.card.rewardPolicy) ?: return null
    return Rewards.estimate(policy, status, txs.filter { it.cardId == status.card.id }, { Categorizer.of(it, learned) }, today, zone)
}

// ---------------------- Khối ưu đãi trên trang chi tiết thẻ ----------------------

@Composable
fun RewardCard(status: CardStatus, txs: List<TransactionEntity>, learned: Map<String, String>, onEdit: () -> Unit) {
    val policy = RewardPolicy.decode(status.card.rewardPolicy)
    val today = remember { LocalDate.now() }
    val zone = remember { ZoneId.systemDefault() }
    Card(Modifier.fillMaxWidth(), colors = surfaceCard()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Redeem, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.size(8.dp))
                Text("Ưu đãi", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = onEdit) { Text(if (policy == null) "Thiết lập" else "Sửa") }
            }
            if (policy == null) {
                Text(
                    "Nhập chính sách hoàn tiền / tích dặm của thẻ để app tính ưu đãi dự kiến và gợi ý nên quẹt thẻ nào.",
                    style = MaterialTheme.typography.bodySmall,
                )
                return@Column
            }
            val e = Rewards.estimate(policy, status, txs.filter { it.cardId == status.card.id }, { Categorizer.of(it, learned) }, today, zone)
            Text(
                "${policy.kind.label} dự kiến ${Format.dayMonth(e.periodStart)} → ${Format.dayMonth(e.periodEnd)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
            )
            Text(formatReward(policy, e.earned), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = PositiveGreen)
            Spacer(Modifier.height(6.dp))
            LabelValue("Chi tiêu được tính", Format.money(e.eligibleSpend))
            if (e.capRemaining != null) {
                LabelValue(
                    "Trần kỳ này", if (e.capReached) "Đã chạm trần" else "còn ${formatReward(policy, e.capRemaining)}",
                    if (e.capReached) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
            }
            if (e.minSpendRemaining > 0) {
                Text(
                    "Chi thêm ${Format.money(e.minSpendRemaining)} để đủ điều kiện chi tối thiểu ${Format.money(policy.minSpend)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                )
            }
            if (policy.milestones.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                LabelValue("Thưởng theo mốc (${policy.milestonePeriod.label.lowercase()})", if (e.milestoneBonus > 0) "+" + formatReward(policy, e.milestoneBonus).substringBefore(" (") else "chưa đạt", if (e.milestoneBonus > 0) PositiveGreen else Color.Unspecified)
                Text("Đã chi ${Format.money(e.milestoneSpend)} trong kỳ tính mốc", style = MaterialTheme.typography.bodySmall)
                e.nextMilestone?.let { (need, amount) ->
                    Text(
                        "Chi thêm ${Format.money(need)} để nhận ${formatReward(policy, amount).substringBefore(" (")}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            e.partners.forEach { p ->
                LabelValue("Đối tác ${p.partner.keywords.first().trim()}", "+" + formatReward(policy, p.earned).substringBefore(" ("), PositiveGreen)
            }
            if (e.overseasSpend > 0) {
                LabelValue("Chi tiêu nước ngoài", "+" + formatReward(policy, e.overseasEarned).substringBefore(" ("), PositiveGreen)
            }
            if (e.overseasFee > 0) {
                Text("Phí đổi ngoại tệ ước tính kỳ này: ${Format.money(e.overseasFee)}", style = MaterialTheme.typography.bodySmall)
            }
            e.yearCapRemaining?.let { left ->
                LabelValue(
                    "Trần cả năm", if (left <= 0) "Đã chạm trần" else "còn ${formatReward(policy, left).substringBefore(" (")}",
                    if (left <= 0) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
            }
            e.nextTier?.let { (need, rate) ->
                Text(
                    "Chi thêm ${Format.money(need)} để lên bậc ${formatRate(policy, rate)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                )
            }
            if (e.byCategory.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                e.byCategory.take(4).forEach { (c, amount) ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                        CategoryBadge(c, 24.dp)
                        Spacer(Modifier.size(8.dp))
                        Text(c.label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Text(formatReward(policy, amount), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    }
                }
            }
            // Nhóm ưu đãi có trần: đã dùng bao nhiêu
            e.groups.filter { it.group.cap != null }.forEach { g ->
                val cap = g.group.cap!!
                Spacer(Modifier.height(8.dp))
                Text(
                    g.group.allCategories.mapNotNull { Category.of(it)?.label }.joinToString(" + ") + " · ${formatRate(policy, g.group.rate)}",
                    style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinearProgressIndicator(
                        progress = { (g.earnedBeforeCap.toFloat() / cap).coerceIn(0f, 1f) },
                        color = if (g.capReached) MaterialTheme.colorScheme.error else PositiveGreen,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        if (g.capReached) "Đã chạm trần ${formatReward(policy, cap).substringBefore(" (")}"
                        else "${formatReward(policy, g.earned).substringBefore(" (")} / ${formatReward(policy, cap).substringBefore(" (")}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (g.capReached) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Rewards.feeWaiver(status.card, policy, txs.filter { it.cardId == status.card.id }, today, zone)?.let { w ->
                Spacer(Modifier.height(10.dp))
                Text(
                    (if (w.freeUntil != null) "✓ Đang miễn phí thường niên đến %02d/%d (ưu đãi mở thẻ)".format(w.freeUntil.monthValue, w.freeUntil.year)
                    else if (w.done) "✓ Đã đủ điều kiện miễn phí thường niên"
                    else "Miễn phí thường niên: còn ${Format.money(w.remaining)}" + (w.deadline?.let { " trước ${Format.date(it)}" } ?: " trong 12 tháng")) +
                    (if (w.opening > 0) "\nĐã chi ${Format.money(w.spent)}, gồm ${Format.money(w.opening)} nhập tay" else ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (w.done) PositiveGreen else MaterialTheme.colorScheme.onSurface,
                )
                LinearProgressIndicator(
                    progress = { (w.spent.toFloat() / w.target).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
            if (policy.notes.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text("Quyền lợi khác", style = MaterialTheme.typography.labelMedium)
                Text(policy.notes, style = MaterialTheme.typography.bodySmall)
            }
            Text(
                "Ước tính theo danh mục app gán, ngân hàng tính theo mã ngành (MCC) nên có thể chênh.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

// ---------------------- Thiết lập ưu đãi ----------------------

private class TierRow(minSpend: String, rate: String) {
    var minSpend by mutableStateOf(minSpend)
    var rate by mutableStateOf(rate)
}

/** Nhóm ưu đãi đang sửa: nhiều danh mục, chung tỷ lệ và trần. */
private class GroupRow(categories: List<Category>, rate: String, cap: String) {
    val categories = mutableStateListOf<Category>().apply { addAll(categories) }
    var rate by mutableStateOf(rate)
    var cap by mutableStateOf(cap)
}

private class MilestoneRow(minSpend: String, maxSpend: String, amount: String, matchBase: Boolean = false) {
    var minSpend by mutableStateOf(minSpend)
    var maxSpend by mutableStateOf(maxSpend)
    var amount by mutableStateOf(amount)
    var matchBase by mutableStateOf(matchBase)
}

private class PartnerRow(keywords: String, rate: String, cap: String, start: String, end: String) {
    var keywords by mutableStateOf(keywords)
    var rate by mutableStateOf(rate)
    var cap by mutableStateOf(cap)
    var start by mutableStateOf(start)
    var end by mutableStateOf(end)
}

private val DATE_TEXT = java.time.format.DateTimeFormatter.ofPattern("d/M/uuuu")
private fun isoToText(iso: String?): String = iso?.let { runCatching { Format.date(LocalDate.parse(it)) }.getOrNull() } ?: ""
private fun textToIso(text: String): String? = runCatching { LocalDate.parse(text.trim(), DATE_TEXT).toString() }.getOrNull()

private fun Double.text(): String = if (this == 0.0) "" else if (this % 1.0 == 0.0) toLong().toString() else toString().replace('.', ',')
private fun String.rate(): Double = replace(',', '.').toDoubleOrNull() ?: 0.0

@Composable
fun RewardEditScreen(vm: AppViewModel, cardId: Long, onDone: () -> Unit) {
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    val status = statuses.find { it.card.id == cardId }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ưu đãi · ${status?.card?.name.orEmpty()}") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } },
                actions = {
                    if (status?.card?.rewardPolicy != null) {
                        IconButton(onClick = { vm.saveCard(status.card.copy(rewardPolicy = null)); onDone() }) {
                            Icon(Icons.Default.Delete, "Xoá ưu đãi")
                        }
                    }
                },
            )
        },
    ) { pad ->
        if (status == null) {
            Box(Modifier.padding(pad).padding(16.dp)) { Text("Đang tải…") }
        } else {
            RewardForm(vm, status, Modifier.padding(pad)) { policy -> vm.saveCard(status.card.copy(rewardPolicy = RewardPolicy.encode(policy))); onDone() }
        }
    }
}

@Composable
private fun RewardForm(vm: AppViewModel, status: CardStatus, modifier: Modifier, onSave: (RewardPolicy) -> Unit) {
    val txs by vm.transactions.collectAsStateWithLifecycle()
    val learned by vm.learnedCategories.collectAsStateWithLifecycle()
    val initial = remember { RewardPolicy.decode(status.card.rewardPolicy) ?: RewardPolicy() }

    var kind by remember { mutableStateOf(initial.kind) }
    var baseRate by remember { mutableStateOf(initial.baseRate.text()) }
    // Thẻ chưa thiết lập thì để trống, không hiện số mặc định
    var unitSpend by remember { mutableStateOf(if (status.card.rewardPolicy == null) "" else initial.unitSpend.toString()) }
    var pointValue by remember { mutableStateOf(initial.pointValue.text()) }
    val tiers = remember { mutableStateListOf<TierRow>() }
    val categories = remember { mutableStateListOf<GroupRow>() }
    var pickingFor by remember { mutableStateOf<GroupRow?>(null) }
    val excluded = remember { mutableStateListOf<String>() }
    var cap by remember { mutableStateOf(initial.cap?.toString() ?: "") }
    var minSpend by remember { mutableStateOf(initial.minSpend.takeIf { it > 0 }?.toString() ?: "") }
    var period by remember { mutableStateOf(initial.period) }
    var feeWaiver by remember { mutableStateOf(initial.feeWaiverSpend.takeIf { it > 0 }?.toString() ?: "") }
    var feeOpening by remember { mutableStateOf(initial.feeWaiverOpening.takeIf { it > 0 }?.toString() ?: "") }
    var feeOpeningDate by remember { mutableStateOf(isoToText(initial.feeWaiverOpeningDate)) }

    val milestones = remember { mutableStateListOf<MilestoneRow>() }
    var milestonePeriod by remember { mutableStateOf(initial.milestonePeriod) }
    var milestoneStart by remember { mutableStateOf(isoToText(initial.milestoneStart)) }
    var milestoneEnd by remember { mutableStateOf(isoToText(initial.milestoneEnd)) }
    var lounge by remember { mutableStateOf(initial.lounge) }
    val partners = remember { mutableStateListOf<PartnerRow>() }
    var overseasOn by remember { mutableStateOf(initial.overseasRate != null) }
    var overseasRate by remember { mutableStateOf(initial.overseasRate?.text() ?: "") }
    var overseasCap by remember { mutableStateOf(initial.overseasCap?.toString() ?: "") }
    var overseasFee by remember { mutableStateOf(initial.overseasFeePercent.text()) }
    var yearCap by remember { mutableStateOf(initial.yearCap?.toString() ?: "") }
    var notes by remember { mutableStateOf(initial.notes) }
    var installmentEarns by remember { mutableStateOf(initial.installmentEarns) }
    var onlineByChannel by remember { mutableStateOf(initial.onlineByChannel) }
    var minTxAmount by remember { mutableStateOf(initial.minTxAmount.takeIf { it > 0 }?.toString() ?: "") }
    var installmentWaiver by remember { mutableStateOf(initial.installmentCountsForWaiver) }

    fun load(p: RewardPolicy) {
        kind = p.kind; baseRate = p.baseRate.text(); unitSpend = p.unitSpend.toString(); pointValue = p.pointValue.text()
        tiers.clear(); tiers.addAll(p.tiers.map { TierRow(it.minSpend.toString(), it.rate.text()) })
        categories.clear(); categories.addAll(p.categories.map { g -> GroupRow(g.allCategories.mapNotNull(Category::of), g.rate.text(), g.cap?.toString() ?: "") })
        excluded.clear(); excluded.addAll(p.excluded)
        cap = p.cap?.toString() ?: ""; minSpend = p.minSpend.takeIf { it > 0 }?.toString() ?: ""; period = p.period
        milestones.clear()
        milestones.addAll(p.milestones.map { MilestoneRow(it.minSpend.toString(), it.maxSpend?.toString() ?: "", it.amount.toString(), it.matchBase) })
        milestonePeriod = p.milestonePeriod
        partners.clear()
        partners.addAll(p.partners.map { PartnerRow(it.keywords.joinToString(", "), it.rate.text(), it.cap?.toString() ?: "", isoToText(it.start), isoToText(it.end)) })
    }
    remember { load(initial); true }

    val policy = RewardPolicy(
        kind = kind,
        baseRate = baseRate.rate(),
        unitSpend = unitSpend.toLongOrNull()?.takeIf { it > 0 } ?: 20_000,
        pointValue = pointValue.rate(),
        tiers = tiers.mapNotNull { r -> r.minSpend.toLongOrNull()?.let { RewardTier(it, r.rate.rate()) } }.sortedBy { it.minSpend },
        categories = categories.filter { it.categories.isNotEmpty() }
            .map { CategoryReward(it.categories.map(Category::name), it.rate.rate(), it.cap.toLongOrNull()) },
        excluded = excluded.toSet(),
        cap = cap.toLongOrNull(),
        minSpend = minSpend.toLongOrNull() ?: 0,
        period = period,
        feeWaiverSpend = feeWaiver.toLongOrNull() ?: 0,
        feeWaiverOpening = feeOpening.toLongOrNull()?.takeIf { textToIso(feeOpeningDate) != null } ?: 0,
        feeWaiverOpeningDate = textToIso(feeOpeningDate)?.takeIf { (feeOpening.toLongOrNull() ?: 0) > 0 },
        milestones = milestones.mapNotNull { r ->
            val min = r.minSpend.toLongOrNull()
            val amount = r.amount.toLongOrNull()
            if (min != null && amount != null) SpendMilestone(min, r.maxSpend.toLongOrNull(), amount, r.matchBase) else null
        }.sortedBy { it.minSpend },
        milestonePeriod = milestonePeriod,
        milestoneStart = textToIso(milestoneStart),
        milestoneEnd = textToIso(milestoneEnd),
        lounge = lounge,
        notes = notes.trim(),
        installmentEarns = installmentEarns,
        minTxAmount = minTxAmount.toLongOrNull() ?: 0,
        onlineByChannel = onlineByChannel,
        installmentCountsForWaiver = installmentWaiver,
        partners = partners.mapNotNull { r ->
            val words = r.keywords.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (words.isEmpty()) null else PartnerReward(words, r.rate.rate(), r.cap.toLongOrNull(), textToIso(r.start), textToIso(r.end))
        },
        overseasRate = if (overseasOn) overseasRate.rate() else null,
        overseasCap = if (overseasOn) overseasCap.toLongOrNull() else null,
        overseasFeePercent = overseasFee.rate(),
        yearCap = yearCap.toLongOrNull(),
    )
    val preview = Rewards.estimate(policy, status, txs.filter { it.cardId == status.card.id }, { Categorizer.of(it, learned) }, LocalDate.now(), ZoneId.systemDefault())
    val rateSuffix = if (kind == RewardKind.CASHBACK) "%" else "dặm"

    Column(
        modifier.readableWidth().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Điền theo điều khoản ưu đãi ngân hàng gửi (thường có trong app ngân hàng hoặc website). Chọn khung để thêm sẵn các dòng cần điền:",
            style = MaterialTheme.typography.bodySmall,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(RewardTemplate.entries) { t ->
                AssistChip(
                    onClick = {
                        kind = t.kind
                        // Chỉ thêm dòng trống khi mục đó chưa có gì
                        if (t.tiers > 0 && tiers.isEmpty()) repeat(t.tiers) { tiers.add(TierRow("", "")) }
                        if (t.milestones > 0 && milestones.isEmpty()) repeat(t.milestones) { milestones.add(MilestoneRow("", "", "")) }
                        if (t.groups > 0 && categories.isEmpty()) {
                            val g = GroupRow(emptyList(), "", "")
                            categories.add(g)
                            pickingFor = g
                        }
                    },
                    label = { Text(t.label) },
                )
            }
        }

        RewardSection("Loại ưu đãi")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            RewardKind.entries.forEachIndexed { i, k ->
                SegmentedButton(selected = kind == k, onClick = { kind = k }, shape = SegmentedButtonDefaults.itemShape(i, RewardKind.entries.size), colors = SegmentedButtonDefaults.colors(inactiveContainerColor = androidx.compose.ui.graphics.Color.Transparent)) { Text(k.label) }
            }
        }
        Text("Ngân hàng tính ưu đãi theo", style = MaterialTheme.typography.labelLarge)
        PeriodPicker(period) { p ->
            // Mốc thưởng thường cùng kỳ với hoàn tiền: đổi theo nếu trước đó đang giống nhau
            if (milestonePeriod == period) milestonePeriod = p
            period = p
        }
        Text(
            periodHint(period, status),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (kind == RewardKind.POINTS) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AmountField(unitSpend, { unitSpend = it }, "Tính dặm mỗi", Modifier.weight(1f))
                DecimalField(pointValue, { pointValue = it }, "Giá trị 1 dặm", "₫", Modifier.weight(1f))
            }
            Text(
                "\"Tính dặm mỗi\" là số tiền chi cho mỗi đơn vị dặm, để trống sẽ tính theo 20.000₫. Giá trị 1 dặm để quy ra tiền khi so sánh với thẻ hoàn tiền (VD đổi vé máy bay thường ≈ 250–400₫/dặm), để trống nếu chỉ muốn xem số dặm.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        DecimalField(baseRate, { baseRate = it }, "Tỷ lệ mặc định (mọi chi tiêu)", rateSuffix, Modifier.fillMaxWidth())

        RewardSection("Bậc theo tổng chi tiêu trong kỳ")
        Text("Tổng chi đạt mốc thì tỷ lệ mặc định đổi thành tỷ lệ của bậc.", style = MaterialTheme.typography.bodySmall)
        tiers.forEach { row ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountField(row.minSpend, { row.minSpend = it }, "Từ", Modifier.weight(1.4f))
                DecimalField(row.rate, { row.rate = it }, "Tỷ lệ", rateSuffix, Modifier.weight(1f))
                IconButton(onClick = { tiers.remove(row) }) { Icon(Icons.Default.Close, "Bỏ bậc") }
            }
        }
        OutlinedButton(onClick = { tiers.add(TierRow("", "")) }) { Icon(Icons.Default.Add, null); Text("Thêm bậc") }

        RewardSection("Nhóm ưu đãi theo danh mục")
        Text(
            "Mỗi nhóm gồm một hoặc nhiều danh mục, dùng chung tỷ lệ và chung một trần. " +
                "VD Ăn uống + Mua sắm online hoàn 2%, tối đa 400.000₫ cho cả hai. Muốn trần riêng từng danh mục thì tạo mỗi nhóm một danh mục.",
            style = MaterialTheme.typography.bodySmall,
        )
        categories.forEachIndexed { i, row ->
            Card(Modifier.fillMaxWidth(), colors = surfaceCard()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Nhóm ${i + 1}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        IconButton(onClick = { categories.remove(row) }) { Icon(Icons.Default.Close, "Bỏ nhóm") }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.categories.forEach { c ->
                            AssistChip(
                                onClick = { pickingFor = row },
                                label = { Text(c.label) },
                                leadingIcon = { Icon(c.icon, null, Modifier.size(16.dp), tint = Color(c.color)) },
                            )
                        }
                        OutlinedButton(onClick = { pickingFor = row }) {
                            Text(if (row.categories.isEmpty()) "Chọn danh mục" else "Sửa danh mục")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DecimalField(row.rate, { row.rate = it }, "Tỷ lệ", rateSuffix, Modifier.weight(1f))
                        if (kind == RewardKind.CASHBACK) AmountField(row.cap, { row.cap = it }, "Trần chung nhóm", Modifier.weight(1.3f))
                        else DecimalField(row.cap, { row.cap = it.filter(Char::isDigit) }, "Trần chung nhóm", "dặm", Modifier.weight(1.3f))
                    }
                }
            }
        }
        OutlinedButton(onClick = { val g = GroupRow(emptyList(), "", ""); categories.add(g); pickingFor = g }) {
            Icon(Icons.Default.Add, null); Text("Thêm nhóm ưu đãi")
        }

        RewardSection("Ưu đãi riêng theo đối tác")
        Text(
            "App nhận đối tác theo từ khoá trong nơi giao dịch, được ưu tiên trước danh mục. VD thẻ đồng thương hiệu hoàn cao khi mua vé của hãng.",
            style = MaterialTheme.typography.bodySmall,
        )
        partners.forEach { row ->
            Card(Modifier.fillMaxWidth(), colors = surfaceCard()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            row.keywords, { row.keywords = it.take(80) },
                            label = { Text("Từ khoá, cách nhau dấu phẩy") },
                            placeholder = { Text("VD: vietjet, vjc") },
                            singleLine = true, modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = { partners.remove(row) }) { Icon(Icons.Default.Close, "Bỏ đối tác") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DecimalField(row.rate, { row.rate = it }, "Tỷ lệ", rateSuffix, Modifier.weight(1f))
                        AmountField(row.cap, { row.cap = it }, "Trần", Modifier.weight(1.3f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DateTextField(row.start, { row.start = it }, "Từ ngày (nếu có)", Modifier.weight(1f))
                        DateTextField(row.end, { row.end = it }, "Đến ngày (nếu có)", Modifier.weight(1f))
                    }
                }
            }
        }
        OutlinedButton(onClick = { partners.add(PartnerRow("", "", "", "", "")) }) { Icon(Icons.Default.Add, null); Text("Thêm đối tác") }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Text("Ưu đãi chi tiêu nước ngoài", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            Switch(overseasOn, { overseasOn = it })
        }
        if (overseasOn) {
            Text("Áp dụng cho giao dịch bạn đánh dấu \"Giao dịch nước ngoài\".", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DecimalField(overseasRate, { overseasRate = it }, "Tỷ lệ", rateSuffix, Modifier.weight(1f))
                AmountField(overseasCap, { overseasCap = it }, "Trần", Modifier.weight(1.3f))
            }
        }
        DecimalField(overseasFee, { overseasFee = it }, "Phí đổi ngoại tệ", "%", Modifier.fillMaxWidth())

        RewardSection("Thưởng tiền cố định theo mốc chi tiêu")
        Text(
            "VD chi từ 15tr đến dưới 30tr được 500.000₫. Để trống ô \"Đến dưới\" nghĩa là từ mốc đó trở lên. Chỉ nhận mức của mốc cao nhất đạt được. " +
                "Bật \"nhân đôi\" khi ngân hàng thưởng thêm bằng số đã tích (VD Techcombank Everyday), ô số tiền là tổng tối đa.",
            style = MaterialTheme.typography.bodySmall,
        )
        milestones.forEach { row ->
            Card(Modifier.fillMaxWidth(), colors = surfaceCard()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AmountField(row.minSpend, { row.minSpend = it }, "Chi từ", Modifier.weight(1f))
                        AmountField(row.maxSpend, { row.maxSpend = it }, "Đến dưới", Modifier.weight(1f))
                        IconButton(onClick = { milestones.remove(row) }) { Icon(Icons.Default.Close, "Bỏ mốc") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { row.matchBase = !row.matchBase }) {
                        Text("Thưởng thêm bằng số đã tích (nhân đôi)", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        androidx.compose.material3.Switch(row.matchBase, { row.matchBase = it })
                    }
                    AmountField(
                        row.amount, { row.amount = it },
                        when {
                            row.matchBase -> "Tổng tối đa khi đạt mốc (gồm phần cơ bản)"
                            kind == RewardKind.CASHBACK -> "Tiền thưởng"
                            else -> "Số dặm thưởng"
                        },
                    )
                }
            }
        }
        OutlinedButton(onClick = { milestones.add(MilestoneRow("", "", "")) }) { Icon(Icons.Default.Add, null); Text("Thêm mốc") }
        if (milestones.isNotEmpty()) {
            Text("Tính mốc theo", style = MaterialTheme.typography.labelLarge)
            PeriodPicker(milestonePeriod) { milestonePeriod = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DateTextField(milestoneStart, { milestoneStart = it }, "Từ ngày (nếu có)", Modifier.weight(1f))
                DateTextField(milestoneEnd, { milestoneEnd = it }, "Đến ngày (nếu có)", Modifier.weight(1f))
            }
        }

        LoungeEditor(lounge) { lounge = it }

        RewardSection("Không được ưu đãi")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Category.entries.forEach { c ->
                FilterChip(
                    selected = c.name in excluded,
                    onClick = { if (c.name in excluded) excluded.remove(c.name) else excluded.add(c.name) },
                    label = { Text(c.label) },
                    leadingIcon = { Icon(c.icon, null, Modifier.size(16.dp), tint = Color(c.color)) },
                )
            }
        }

        RewardSection("Trần và điều kiện")
        if (kind == RewardKind.CASHBACK) AmountField(cap, { cap = it }, "Trần hoàn mỗi kỳ, gồm cả thưởng mốc (không bắt buộc)")
        else DecimalField(cap, { cap = it.filter(Char::isDigit) }, "Trần dặm mỗi kỳ (không bắt buộc)", "dặm", Modifier.fillMaxWidth())
        if (kind == RewardKind.CASHBACK) AmountField(yearCap, { yearCap = it }, "Trần hoàn cả năm (không bắt buộc)")
        else DecimalField(yearCap, { yearCap = it.filter(Char::isDigit) }, "Trần dặm cả năm (không bắt buộc)", "dặm", Modifier.fillMaxWidth())
        AmountField(minSpend, { minSpend = it }, "Chi tiêu tối thiểu mỗi kỳ để được ưu đãi")
        AmountField(minTxAmount, { minTxAmount = it }, "Chỉ hoàn giao dịch từ số tiền này (không bắt buộc)")
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { onlineByChannel = !onlineByChannel }) {
            Column(Modifier.weight(1f)) {
                Text("Mọi giao dịch online hưởng tỷ lệ Mua sắm online")
                Text(
                    "Bật cho thẻ tính ưu đãi theo kênh thanh toán (VD Techcombank Everyday): bảo hiểm, vé máy bay trả qua web / app cũng được hoàn",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            androidx.compose.material3.Switch(onlineByChannel, { onlineByChannel = it })
        }
        AmountField(feeWaiver, { feeWaiver = it }, "Chi đủ số này / năm để miễn phí thường niên")
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { installmentEarns = !installmentEarns }) {
            Text("Giao dịch chuyển trả góp vẫn được hoàn", Modifier.weight(1f))
            androidx.compose.material3.Switch(installmentEarns, { installmentEarns = it })
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { installmentWaiver = !installmentWaiver }) {
            Text("Giao dịch trả góp tính vào chi tiêu miễn phí thường niên", Modifier.weight(1f))
            androidx.compose.material3.Switch(installmentWaiver, { installmentWaiver = it })
        }
        if ((feeWaiver.toLongOrNull() ?: 0) > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountField(
                    feeOpening,
                    { feeOpening = it; if (feeOpeningDate.isBlank() && it.isNotBlank()) feeOpeningDate = Format.date(LocalDate.now()) },
                    "Đã chi trong năm phí", Modifier.weight(1f),
                )
                DateTextField(feeOpeningDate, { feeOpeningDate = it }, "Tính đến hết ngày", Modifier.weight(1f))
            }
            Text(
                "Lấy số trong app ngân hàng. Giao dịch trong Ví Thẻ đến hết ngày này không cộng thêm, giao dịch sau đó cộng dồn. Không ảnh hưởng giao dịch hay ưu đãi.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        RewardSection("Quyền lợi khác")
        OutlinedTextField(
            notes, { notes = it.take(500) },
            label = { Text("Ghi chú") },
            placeholder = { Text("VD: bảo hiểm du lịch khi mua vé bằng thẻ, trả góp 0%, ưu đãi sân golf...") },
            minLines = 2, modifier = Modifier.fillMaxWidth(),
        )

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Xem trước kỳ ${Format.dayMonth(preview.periodStart)} → ${Format.dayMonth(preview.periodEnd)}", style = MaterialTheme.typography.labelLarge)
                Text(formatReward(policy, preview.earned), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Trên ${Format.money(preview.eligibleSpend)} chi tiêu được tính", style = MaterialTheme.typography.bodySmall)
            }
        }
        Button(onClick = { onSave(policy) }, modifier = Modifier.fillMaxWidth()) { Text("Lưu ưu đãi") }
    }

    pickingFor?.let { row ->
        // Danh mục đã thuộc nhóm khác thì không chọn được (mỗi danh mục chỉ thuộc một nhóm)
        val taken = categories.filter { it !== row }.flatMap { it.categories }.toSet()
        val selected = remember(row) { mutableStateListOf<Category>().apply { addAll(row.categories) } }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pickingFor = null },
            title = { Text("Chọn danh mục cho nhóm") },
            text = {
                androidx.compose.foundation.lazy.LazyColumn {
                    items(Category.entries) { c ->
                        val disabled = c in taken
                        Row(
                            Modifier.fillMaxWidth()
                                .then(if (disabled) Modifier else Modifier.clickable { if (c in selected) selected.remove(c) else selected.add(c) })
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            androidx.compose.material3.Checkbox(c in selected, onCheckedChange = null, enabled = !disabled)
                            Spacer(Modifier.size(8.dp))
                            CategoryBadge(c, 28.dp)
                            Spacer(Modifier.size(10.dp))
                            Column {
                                Text(c.label, color = if (disabled) MaterialTheme.colorScheme.outline else Color.Unspecified)
                                if (disabled) Text("Đã ở nhóm khác", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    row.categories.clear(); row.categories.addAll(Category.entries.filter { it in selected })
                    if (row.categories.isEmpty()) categories.remove(row)
                    pickingFor = null
                }) { Text("Xong") }
            },
            dismissButton = {
                TextButton(onClick = { if (row.categories.isEmpty()) categories.remove(row); pickingFor = null }) { Text("Huỷ") }
            },
        )
    }
}

/** Hiện dấu / sau các vị trí `cuts` khi người dùng chỉ gõ số: "1503" thành "15/03". */
private class SlashTransformation(private val cuts: List<Int>) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val out = buildString {
            raw.forEachIndexed { i, c ->
                if (i in cuts) append('/')
                append(c)
            }
        }
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = offset + cuts.count { it < offset }
            override fun transformedToOriginal(offset: Int) =
                (0..raw.length).lastOrNull { originalToTransformed(it) <= offset } ?: 0
        }
        return TransformedText(AnnotatedString(out), mapping)
    }
}

/** Khoảng ngày của kỳ đang chạy, để người dùng đối chiếu với điều khoản thẻ. */
private fun periodHint(period: RewardPeriod, status: CardStatus): String {
    val today = LocalDate.now()
    val (start, end) = Rewards.periodOf(RewardPolicy(period = period), status, today)
    val range = "${Format.dayMonth(start)} → ${Format.dayMonth(end)}"
    return when (period) {
        RewardPeriod.CYCLE -> "Theo ngày chốt sao kê, kỳ này $range. Phần lớn thẻ hoàn tiền tính kiểu này."
        RewardPeriod.MONTH -> "Theo tháng dương lịch, tháng này $range. VD Techcombank."
        RewardPeriod.QUARTER -> "Theo quý dương lịch, quý này $range."
    }
}

@Composable
private fun PeriodPicker(selected: RewardPeriod, onSelect: (RewardPeriod) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        RewardPeriod.entries.forEachIndexed { i, p ->
            SegmentedButton(selected = selected == p, onClick = { onSelect(p) }, shape = SegmentedButtonDefaults.itemShape(i, RewardPeriod.entries.size), colors = SegmentedButtonDefaults.colors(inactiveContainerColor = androidx.compose.ui.graphics.Color.Transparent)) { Text(p.label) }
        }
    }
}

@Composable
private fun DateTextField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    // Giá trị giữ dạng dd/MM/yyyy; người dùng chỉ gõ số vì bàn phím số không có dấu /
    OutlinedTextField(
        value.filter(Char::isDigit),
        { v ->
            val d = v.filter(Char::isDigit).take(8)
            onChange(if (d.length > 4) "${d.take(2)}/${d.substring(2, 4)}/${d.drop(4)}" else d)
        },
        label = { Text(label) },
        placeholder = { Text("31122026") },
        isError = value.isNotBlank() && textToIso(value) == null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        visualTransformation = remember { SlashTransformation(listOf(2, 4)) },
        modifier = modifier,
    )
}

@Composable
private fun CountField(value: Int?, onChange: (Int?) -> Unit, label: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value?.toString() ?: "", { v -> onChange(v.filter(Char::isDigit).take(3).toIntOrNull()) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

/** Quy định phòng chờ sân bay. Tắt công tắc thì thẻ không theo dõi phòng chờ. */
@Composable
private fun LoungeEditor(lounge: LoungePolicy?, onChange: (LoungePolicy?) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        Text("Phòng chờ sân bay", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        Switch(lounge != null, { onChange(if (it) LoungePolicy() else null) })
    }
    val l = lounge ?: return
    Text("Lượt có sẵn", style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CountField(l.startAny.takeIf { it > 0 }, { onChange(l.copy(startAny = it ?: 0)) }, "Dùng chung", Modifier.weight(1f))
        CountField(l.startDomestic.takeIf { it > 0 }, { onChange(l.copy(startDomestic = it ?: 0)) }, "Quốc nội", Modifier.weight(1f))
        CountField(l.startInternational.takeIf { it > 0 }, { onChange(l.copy(startInternational = it ?: 0)) }, "Quốc tế", Modifier.weight(1f))
    }
    Text("Cấp lượt có sẵn", style = MaterialTheme.typography.labelLarge)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        LoungeRefresh.entries.forEachIndexed { i, r ->
            SegmentedButton(selected = l.refresh == r, onClick = { onChange(l.copy(refresh = r)) }, shape = SegmentedButtonDefaults.itemShape(i, LoungeRefresh.entries.size), colors = SegmentedButtonDefaults.colors(inactiveContainerColor = androidx.compose.ui.graphics.Color.Transparent)) { Text(r.label) }
        }
    }
    when (l.refresh) {
        LoungeRefresh.YEAR -> {
            // Chỉ gõ số (bàn phím số không có dấu /), app tự chèn dấu khi hiển thị
            var text by remember { mutableStateOf(if (l.resetDay != null && l.resetMonth != null) "%02d%02d".format(l.resetDay, l.resetMonth) else "") }
            fun dayOf(t: String) = t.take(2).toIntOrNull()
            fun monthOf(t: String) = t.drop(2).toIntOrNull()
            val valid = text.isEmpty() || (text.length == 4 && dayOf(text) in 1..31 && monthOf(text) in 1..12)
            OutlinedTextField(
                text,
                { v ->
                    text = v.filter(Char::isDigit).take(4)
                    if (text.length == 4 && dayOf(text) in 1..31 && monthOf(text) in 1..12) onChange(l.copy(resetDay = dayOf(text), resetMonth = monthOf(text)))
                    else if (text.isEmpty()) onChange(l.copy(resetDay = null, resetMonth = null))
                },
                label = { Text("Ngày làm mới lượt (ngày/tháng)") },
                placeholder = { Text("0101") },
                visualTransformation = remember { SlashTransformation(listOf(2)) },
                supportingText = { Text("Để trống là 01/01. Nếu thẻ tính theo năm thẻ, nhập ngày mở thẻ.") },
                isError = !valid, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        LoungeRefresh.ONCE -> {
            var text by remember { mutableStateOf(isoToText(l.onceExpiry)) }
            DateTextField(
                text,
                { v -> text = v; onChange(l.copy(onceExpiry = textToIso(v))) },
                "Hết hạn ngày (nếu có)", Modifier.fillMaxWidth(),
            )
        }
        LoungeRefresh.QUARTER -> Text("Lượt được cấp lại vào đầu mỗi quý và hết hạn cuối quý.", style = MaterialTheme.typography.bodySmall)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CountField(l.quarterLimit, { onChange(l.copy(quarterLimit = it)) }, "Tối đa mỗi quý", Modifier.weight(1f))
        CountField(l.domesticPerInternational.takeIf { it > 0 }, { onChange(l.copy(domesticPerInternational = it ?: 0)) }, "Số nội đổi 1 quốc tế", Modifier.weight(1f))
    }
    Text("Thêm lượt theo chi tiêu", style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AmountField(l.stepSpend.takeIf { it > 0 }?.toString() ?: "", { onChange(l.copy(stepSpend = it.toLongOrNull() ?: 0)) }, "Cứ chi", Modifier.weight(1.4f))
        CountField(l.stepVisits, { onChange(l.copy(stepVisits = it ?: 1)) }, "Thêm lượt", Modifier.weight(1f))
    }
    if (l.stepSpend > 0) {
        Text("Loại lượt thưởng", style = MaterialTheme.typography.labelLarge)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            LoungePool.entries.forEachIndexed { i, p ->
                SegmentedButton(selected = l.stepPool == p, onClick = { onChange(l.copy(stepPool = p)) }, shape = SegmentedButtonDefaults.itemShape(i, LoungePool.entries.size), colors = SegmentedButtonDefaults.colors(inactiveContainerColor = androidx.compose.ui.graphics.Color.Transparent)) { Text(p.label, maxLines = 1) }
            }
        }
        Text("Tính chi tiêu theo", style = MaterialTheme.typography.labelLarge)
        PeriodPicker(l.stepPeriod) { onChange(l.copy(stepPeriod = it)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CountField(l.stepMax, { onChange(l.copy(stepMax = it)) }, "Tối đa mỗi kỳ", Modifier.weight(1f))
            CountField(l.stepValidityMonths.takeIf { it > 0 }, { onChange(l.copy(stepValidityMonths = it ?: 0)) }, "Dùng thêm (tháng)", Modifier.weight(1f))
        }
        Text("\"Dùng thêm\" để trống nghĩa là lượt thưởng hết hạn cùng lúc hết kỳ.", style = MaterialTheme.typography.bodySmall)
    }
}

// ---------------------- Phòng chờ trên trang chi tiết thẻ ----------------------

fun loungeSummary(
    status: CardStatus,
    txs: List<TransactionEntity>,
    visits: List<LoungeVisitEntity>,
    learned: Map<String, String>,
    today: LocalDate = LocalDate.now(),
    zone: ZoneId = ZoneId.systemDefault(),
): LoungeSummary? {
    val policy = RewardPolicy.decode(status.card.rewardPolicy) ?: return null
    val lounge = policy.lounge ?: return null
    return Lounge.summary(
        status.card, policy, lounge, txs.filter { it.cardId == status.card.id },
        visits.filter { it.cardId == status.card.id }, { Categorizer.of(it, learned) }, today, zone,
    )
}

@Composable
fun LoungeCard(vm: AppViewModel, status: CardStatus, txs: List<TransactionEntity>, learned: Map<String, String>) {
    val allVisits by vm.loungeVisits.collectAsStateWithLifecycle()
    val s = loungeSummary(status, txs, allVisits, learned) ?: return
    val visits = allVisits.filter { it.cardId == status.card.id }
    var adding by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth(), colors = surfaceCard()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Chair, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.size(8.dp))
                Text("Phòng chờ sân bay", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { adding = true }) { Text("Ghi lượt dùng") }
            }
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("Quốc nội", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    Text("${s.domesticAvailable} lượt", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f)) {
                    Text("Quốc tế", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                    Text("${s.internationalAvailable} lượt", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }
            val shared = s.remaining.getValue(LoungePool.ANY)
            if (shared > 0) Text("Trong đó $shared lượt dùng chung cho cả hai", style = MaterialTheme.typography.bodySmall)
            s.quarterLimit?.let { Text("Quý này đã dùng ${s.quarterUsed} / $it lượt", style = MaterialTheme.typography.bodySmall) }
            s.nextExpiry?.let { (count, date) -> Text("$count lượt hết hạn ngày ${Format.date(date)}", style = MaterialTheme.typography.bodySmall, color = WarningAmber) }
            s.nextStepNeed?.let {
                Text("Chi thêm ${Format.money(it)} để được thêm lượt", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            if (s.overdrawn > 0) {
                Text("${s.overdrawn} lượt đã ghi vượt số lượt miễn phí", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            visits.take(5).forEach { v ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${Format.date(LocalDate.parse(v.date))} · ${if (v.international) "Quốc tế" else "Quốc nội"}",
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { vm.deleteLoungeVisit(v.id) }) { Icon(Icons.Default.Close, "Xoá lượt", Modifier.size(16.dp)) }
                }
            }
        }
    }

    if (adding) {
        var international by remember { mutableStateOf(false) }
        var millis by remember { mutableStateOf(System.currentTimeMillis()) }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("Ghi lượt dùng phòng chờ") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SegmentedButton(selected = !international, onClick = { international = false }, shape = SegmentedButtonDefaults.itemShape(0, 2), colors = SegmentedButtonDefaults.colors(inactiveContainerColor = androidx.compose.ui.graphics.Color.Transparent)) { Text("Quốc nội") }
                        SegmentedButton(selected = international, onClick = { international = true }, shape = SegmentedButtonDefaults.itemShape(1, 2), colors = SegmentedButtonDefaults.colors(inactiveContainerColor = androidx.compose.ui.graphics.Color.Transparent)) { Text("Quốc tế") }
                    }
                    DateField(millis, { millis = it }, "Ngày dùng")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.addLoungeVisit(LoungeVisitEntity(cardId = status.card.id, date = Format.toLocal(millis).toLocalDate().toString(), international = international))
                    adding = false
                }) { Text("Lưu") }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Huỷ") } },
        )
    }
}

@Composable
private fun RewardSection(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun DecimalField(value: String, onChange: (String) -> Unit, label: String, suffix: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value, { v -> onChange(v.filter { it.isDigit() || it == ',' || it == '.' }.take(8)) },
        label = { Text(label) },
        suffix = { Text(suffix) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}

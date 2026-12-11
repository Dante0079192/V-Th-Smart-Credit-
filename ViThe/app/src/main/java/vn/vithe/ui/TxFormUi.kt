@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package vn.vithe.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import vn.vithe.data.CardEntity
import vn.vithe.domain.paidFor
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.Category
import vn.vithe.domain.Installments
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Khối đầu màn giao dịch, kiểu app ngân hàng / thu chi: chọn loại bằng các nút bo tròn, số tiền thật to
 * (đỏ = tiền ra, xanh = tiền vào), nơi giao dịch ngay dưới.
 */
@Composable
fun TxHero(type: TxType, onType: (TxType) -> Unit, amount: String, onAmount: (String) -> Unit, merchant: String, onMerchant: (String) -> Unit) {
    val accent = if (type == TxType.EXPENSE) MaterialTheme.colorScheme.error else PositiveGreen
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TxType.entries.forEach { t ->
                    val on = t == type
                    Text(
                        t.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (on) FontWeight.SemiBold else null,
                        color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clip(RoundedCornerShape(50))
                            .background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
                            .clickable { onType(t) }.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            val bigStyle = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold)
            val measurer = androidx.compose.ui.text.rememberTextMeasurer()
            val density = androidx.compose.ui.platform.LocalDensity.current
            val shown = amount.ifEmpty { "0" }.toLongOrNull()?.let { java.text.NumberFormat.getIntegerInstance(java.util.Locale("vi", "VN")).format(it) } ?: "0"
            val amountWidth = with(density) { measurer.measure(shown, bigStyle).size.width.toDp() } + 4.dp
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (type == TxType.EXPENSE) "−" else "+", style = MaterialTheme.typography.displaySmall, color = accent, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(4.dp))
                BasicTextField(
                    amount, { onAmount(it.filter(Char::isDigit).trimStart('0').take(13)) },
                    textStyle = MaterialTheme.typography.displaySmall.copy(color = accent, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                    singleLine = true,
                    cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    visualTransformation = ThousandsTransformation,
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.Center) {
                            if (amount.isEmpty()) Text("0", style = MaterialTheme.typography.displaySmall, color = accent.copy(alpha = 0.35f), fontWeight = FontWeight.Bold)
                            inner()
                        }
                    },
                    // Ô số rộng đúng bằng con số đã định dạng (có dấu chấm), để "−", số tiền và "₫" đứng sát nhau
                    modifier = Modifier.width(amountWidth),
                )
                Spacer(Modifier.width(6.dp))
                Text("₫", style = MaterialTheme.typography.headlineSmall, color = accent)
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Store, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    merchant, { onMerchant(it.take(60)) },
                    textStyle = MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    singleLine = true,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    decorationBox = { inner ->
                        Box {
                            if (merchant.isEmpty()) Text(if (type == TxType.PAYMENT) "Mô tả" else "Nơi giao dịch", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.outline)
                            inner()
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** Nhóm thông tin nền trắng, các dòng ngăn bằng đường kẻ (như danh sách cài đặt của app ngân hàng). */
@Composable
fun InfoGroup(title: String? = null, content: @Composable () -> Unit) {
    Column {
        title?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)) }
        Card(Modifier.fillMaxWidth(), colors = surfaceCard(), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)) { content() }
    }
}

@Composable
fun InfoDivider() = HorizontalDivider(Modifier.padding(start = 66.dp))

/** Một dòng: biểu tượng, nhãn nhỏ, giá trị đậm, mũi tên nếu bấm được. */
@Composable
fun InfoRow(
    label: String,
    value: String,
    leading: @Composable () -> Unit,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) { leading() }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        when {
            trailing != null -> trailing()
            onClick != null -> Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
        }
    }
}

/** Thẻ, danh mục, ngày, nước ngoài, ghi chú trong một nhóm. */
@Composable
fun TxDetails(
    cards: List<CardEntity>,
    cardId: Long?,
    onCard: (Long) -> Unit,
    category: Category?,
    showCategory: Boolean,
    onCategory: () -> Unit,
    time: Long,
    onTime: (Long) -> Unit,
    overseas: Boolean,
    onOverseas: ((Boolean) -> Unit)?,
    note: String,
    onNote: (String) -> Unit,
    online: Boolean = false,
    onOnline: ((Boolean) -> Unit)? = null,
) {
    var cardMenu by remember { mutableStateOf(false) }
    var datePick by remember { mutableStateOf(false) }
    val card = cards.firstOrNull { it.id == cardId }
    InfoGroup("Chi tiết") {
        Box {
            InfoRow("Thẻ", card?.let { "${it.name} ·${it.last4}" } ?: "Chọn thẻ", { card?.let { MiniCard(it, width = 40.dp) } }, onClick = { cardMenu = true })
            DropdownMenu(cardMenu, { cardMenu = false }) {
                cards.forEach { c ->
                    DropdownMenuItem(
                        text = { Text("${c.bank.label} · ${c.name} ·${c.last4}") },
                        leadingIcon = { MiniCard(c, width = 36.dp) },
                        onClick = { onCard(c.id); cardMenu = false },
                    )
                }
            }
        }
        if (showCategory) {
            InfoDivider()
            InfoRow("Danh mục", category?.label ?: "Chọn danh mục", { category?.let { CategoryBadge(it, 36.dp) } ?: IconCircle(Icons.Default.Store, MaterialTheme.colorScheme.outline, 36.dp) }, onClick = onCategory)
        }
        InfoDivider()
        InfoRow("Ngày giao dịch", Format.dateTime(time), { IconCircle(Icons.Default.CalendarMonth, MaterialTheme.colorScheme.primary, 36.dp) }, onClick = { datePick = true })
        if (onOverseas != null) {
            InfoDivider()
            InfoRow(
                "Giao dịch nước ngoài", if (overseas) "Có, tính phí đổi tiền" else "Không",
                { IconCircle(Icons.Default.Public, MaterialTheme.colorScheme.tertiary, 36.dp) },
                onClick = { onOverseas(!overseas) },
                trailing = { Switch(overseas, onOverseas) },
            )
        }
        if (onOnline != null) {
            InfoDivider()
            InfoRow(
                "Giao dịch online", if (online) "Trả qua web / app, thẻ online được hoàn" else "Không, quẹt / chạm thẻ trực tiếp",
                { IconCircle(Icons.Default.Language, Accent.sky, 36.dp) },
                onClick = { onOnline(!online) },
                trailing = { Switch(online, onOnline) },
            )
        }
        InfoDivider()
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) { IconCircle(Icons.AutoMirrored.Filled.Notes, MaterialTheme.colorScheme.outline, 36.dp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Ghi chú", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                BasicTextField(
                    note, { onNote(it.take(200)) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    decorationBox = { inner -> Box { if (note.isEmpty()) Text("Thêm ghi chú", color = MaterialTheme.colorScheme.outline); inner() } },
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                )
            }
        }
    }
    if (datePick) {
        val local = Format.toLocal(time)
        val state = rememberDatePickerState(initialSelectedDateMillis = local.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { datePick = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { sel ->
                        val date = Instant.ofEpochMilli(sel).atZone(ZoneOffset.UTC).toLocalDate()
                        onTime(LocalDateTime.of(date, local.toLocalTime()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
                    }
                    datePick = false
                }) { Text("Chọn") }
            },
            dismissButton = { TextButton(onClick = { datePick = false }) { Text("Huỷ") } },
        ) { DatePicker(state) }
    }
}

/** Chọn danh mục dạng lưới, kèm tuỳ chọn nhớ cho nơi giao dịch. */
@Composable
fun CategoryDialog(current: Category?, merchant: String, remember: Boolean, onRemember: (Boolean) -> Unit, onPick: (Category) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Danh mục") },
        text = {
            Column {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Category.entries.forEach { c ->
                        FilterChip(
                            selected = current == c, onClick = { onPick(c) },
                            label = { Text(c.label) },
                            leadingIcon = { Icon(c.icon, null, Modifier.size(16.dp), tint = Color(c.color)) },
                        )
                    }
                }
                if (merchant.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { onRemember(!remember) }) {
                        Checkbox(remember, onRemember)
                        Text("Áp dụng cho mọi giao dịch tại \"${merchant.trim()}\"", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Xong") } },
    )
}

/** Lối vào trả góp: chưa trả góp thì mời chuyển đổi, đang trả góp thì hiện số góp mỗi kỳ thật nổi bật. */
@Composable
fun InstallmentEntryCard(tx: TransactionEntity, card: CardEntity, onOpen: () -> Unit) {
    val p = remember(tx, card) { Installments.progress(tx, card, java.time.LocalDate.now()) }
    InfoGroup("Trả góp") {
        if (p == null) {
            InfoRow(
                "Chia nhỏ khoản ${Format.money(tx.amount)}", "Chuyển trả góp",
                { IconCircle(Icons.Default.CallSplit, MaterialTheme.colorScheme.primary, 36.dp) }, onClick = onOpen,
            )
        } else {
            Column(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        // Theo các kỳ bạn đã đánh dấu trả: kỳ tới là kỳ sớm nhất chưa trả đủ
                        val next = p.nextUnpaid
                        Text(next?.let { "Kỳ ${it.index + 1} cần trả · sao kê ${Format.dayMonth(it.statement)}" } ?: "Đã trả hết các kỳ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(next?.let { Format.money(it.total - p.plan.paidFor(it)) } ?: "✓", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = if (next == null) PositiveGreen else androidx.compose.ui.graphics.Color.Unspecified)
                    }
                    Tag("đã trả ${p.paidCount}/${p.portions.size} kỳ", PositiveGreen)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
                }
                Spacer(Modifier.height(8.dp))
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { p.paidCount.toFloat() / p.portions.size.coerceAtLeast(1) },
                    color = PositiveGreen, drawStopIndicator = {}, gapSize = 0.dp,
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Còn ${Format.money(p.principalLeftToPay)} gốc phải trả · ${p.plan.feeMode.label.lowercase()} · phí ${Format.money(p.totalFee)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Nội dung thông báo gốc, thu gọn mặc định. */
@Composable
fun RawTextCard(text: String) {
    var open by remember { mutableStateOf(false) }
    InfoGroup {
        Column(Modifier.fillMaxWidth().clickable { open = !open }.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Nội dung thông báo gốc", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = MaterialTheme.colorScheme.outline)
            }
            if (open) {
                Spacer(Modifier.height(6.dp))
                SelectionContainer { Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

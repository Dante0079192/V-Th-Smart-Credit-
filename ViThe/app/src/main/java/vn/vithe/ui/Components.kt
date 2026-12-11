@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package vn.vithe.ui

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.vithe.data.CardEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxSource
import vn.vithe.data.TxType
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Một dòng giao dịch. */
@Composable
fun TxRow(
    tx: TransactionEntity,
    cardLabel: String?,
    category: vn.vithe.domain.Category? = null,
    showDate: Boolean = true,
    selected: Boolean = false,
    /** Ưu đãi ước tính của giao dịch (đồng), null = chưa tính hoặc không có. */
    reward: Long? = null,
    /** Tình trạng tiền hoàn: chờ đủ chi tối thiểu, đã chạm trần... */
    rewardInfo: vn.vithe.domain.TxReward? = null,
    /** Ghi chú hoàn hàng: "đã hoàn 500k" ở đơn gốc, "↩ Shopee 01/11" ở khoản hoàn... */
    creditNote: String? = null,
    /** Khoản cộng đang chờ người dùng trả lời. */
    attention: Boolean = false,
    /** Sổ nợ: "Vợ nợ", "Vợ đã trả", "Vợ trả nợ"... */
    debtNote: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val fullyRefunded = isFullyRefunded(creditNote)
    val isExpense = tx.type == TxType.EXPENSE
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = (if (onLongClick != null) Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick) else Modifier.clickable(onClick = onClick))
            .fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        if (category != null && isExpense) {
            CategoryBadge(category, 42.dp)
        } else {
            IconTile(
                when (tx.type) {
                    TxType.EXPENSE -> Icons.Default.ShoppingCart
                    TxType.REFUND -> Icons.Default.Replay
                    TxType.PAYMENT -> Icons.Default.Payments
                },
                if (isExpense) MaterialTheme.colorScheme.onSurfaceVariant else PositiveGreen,
                42.dp,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                tx.merchant.ifBlank { tx.type.label }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
            )
            Text(
                listOfNotNull(
                    cardLabel ?: "Chưa gán thẻ",
                    if (showDate) Format.dateTime(tx.time) else Format.time(tx.time),
                    category?.label?.takeIf { isExpense },
                    if (tx.overseas) "nước ngoài" else null,
                    if (tx.online == true && category != vn.vithe.domain.Category.ONLINE) "online" else null,
                    when (tx.source) { TxSource.NOTIFICATION -> "tự động"; TxSource.STATEMENT -> "sao kê"; else -> null },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            // Nhãn phụ: hoá đơn, trả góp, sổ nợ
            val tags = listOfNotNull(
                debtNote?.let { it to Accent.pink },
                vn.vithe.domain.InstallmentPlan.decode(tx.installment)?.let { p -> "trả góp · đã trả ${p.paid.size}/${p.months}" to Accent.violet },
                if (tx.receiptPath != null) "🧾 hoá đơn" to Accent.sky else null,
            )
            if (tags.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
                    tags.forEach { (t, c) -> Tag(t, c) }
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                (if (isExpense) "−" else "+") + Format.money(tx.amount),
                style = MaterialTheme.typography.bodyLarge,
                color = when {
                    fullyRefunded -> MaterialTheme.colorScheme.outline
                    isExpense -> MaterialTheme.colorScheme.onSurface
                    else -> PositiveGreen
                },
                fontWeight = FontWeight.Bold,
                textDecoration = if (fullyRefunded) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                maxLines = 1,
            )
            val sub: Pair<String, Color>? = when {
                creditNote != null -> creditNote to (if (attention) NegativeRed else Accent.blue)
                rewardInfo?.status == vn.vithe.domain.RewardStatus.PENDING_MIN ->
                    "hoàn ≈ ${shortMoney(rewardInfo.amount)} khi đủ chi" to WarningAmber
                rewardInfo?.status == vn.vithe.domain.RewardStatus.CAPPED -> "đã chạm trần" to MaterialTheme.colorScheme.outline
                rewardInfo?.status == vn.vithe.domain.RewardStatus.MISSED_MIN -> "không đủ chi tối thiểu" to MaterialTheme.colorScheme.outline
                (reward ?: 0) > 0 -> "hoàn ≈ ${Format.money(reward!!)}" to PositiveGreen
                else -> null
            }
            sub?.let { (t, c) -> Tag(t, c, Modifier.padding(top = 4.dp)) }
        }
    }
}

/** Nhãn sổ nợ cho một giao dịch. */
fun debtNoteFor(tx: TransactionEntity, ledger: vn.vithe.domain.Debts.Ledger, name: String): String? {
    ledger.chargeOfTx(tx.id)?.let { c ->
        return when {
            c.settled -> "$name đã trả"
            c.paid > 0 -> "$name nợ · còn ${Format.money(c.remaining)}"
            c.amount < tx.amount -> "$name nợ ${Format.money(c.amount)}"
            else -> "$name nợ"
        }
    }
    return ledger.paymentOfTx(tx.id)?.let { "$name trả nợ" }
}

/** Ô nhập số tiền, tự thêm dấu chấm phân cách hàng nghìn. */
@Composable
fun AmountField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit).trimStart('0').take(13)) },
        label = { Text(label) },
        suffix = { Text("₫") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        visualTransformation = ThousandsTransformation,
        modifier = modifier.fillMaxWidth(),
    )
}

internal object ThousandsTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val digits = text.text
        fun hasDotBefore(i: Int) = i > 0 && (digits.length - i) % 3 == 0
        val out = buildString {
            digits.forEachIndexed { i, c -> if (hasDotBefore(i)) append('.'); append(c) }
        }
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                offset + (1 until offset).count { hasDotBefore(it) }

            override fun transformedToOriginal(offset: Int): Int =
                (0..digits.length).lastOrNull { originalToTransformed(it) <= offset } ?: 0
        }
        return TransformedText(AnnotatedString(out), mapping)
    }
}

@Composable
fun <T> DropdownField(
    label: String,
    options: List<T>,
    selected: T?,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = selected?.let(optionLabel) ?: "",
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(optionLabel(option)) }, onClick = { onSelect(option); expanded = false })
            }
        }
    }
}

/** Chọn ngày, giữ nguyên giờ phút của giá trị cũ. */
@Composable
fun DateField(millis: Long, onChange: (Long) -> Unit, label: String = "Ngày giao dịch") {
    var open by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = Format.date(millis),
        onValueChange = {},
        readOnly = true,
        label = { Text(label) },
        trailingIcon = { IconButton(onClick = { open = true }) { Icon(Icons.Default.CalendarMonth, "Chọn ngày") } },
        modifier = Modifier.fillMaxWidth(),
    )
    if (open) {
        val local = Format.toLocal(millis)
        val state = rememberDatePickerState(
            initialSelectedDateMillis = local.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { sel ->
                        val date = Instant.ofEpochMilli(sel).atZone(ZoneOffset.UTC).toLocalDate()
                        onChange(LocalDateTime.of(date, local.toLocalTime()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
                    }
                    open = false
                }) { Text("Chọn") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Huỷ") } },
        ) { DatePicker(state) }
    }
}

private const val FULLY_REFUNDED = "đã hoàn hết"

private fun isFullyRefunded(note: String?) = note == FULLY_REFUNDED

/**
 * Ghi chú hoàn hàng cho một dòng giao dịch, và giao dịch đó có đang chờ trả lời không.
 * `refunded`: Refunds.refundedById, `unanswered`: id các khoản cộng khớp số tiền một đơn mà chưa phân loại.
 */
fun creditNoteFor(
    tx: TransactionEntity,
    refunded: Map<Long, Long>,
    byId: Map<Long, TransactionEntity>,
    unanswered: Set<Long>,
): Pair<String, Boolean>? = when {
    tx.type == TxType.EXPENSE -> refunded[tx.id]?.let { r -> (if (r >= tx.amount) FULLY_REFUNDED else "đã hoàn ${Format.money(r)}") to false }
    tx.id in unanswered -> (if (tx.type == TxType.PAYMENT) "hoàn hàng hay thanh toán?" else "hoàn hàng hay khoản khác?") to true
    tx.type != TxType.REFUND -> null
    else -> when (vn.vithe.domain.Refunds.kind(tx)) {
        vn.vithe.data.CreditKind.MERCHANT_REFUND ->
            tx.refundOf?.let(byId::get)?.let { "↩ ${it.merchant.ifBlank { "đơn" }} ${Format.dayMonth(it.time)}" } ?: "hoàn hàng"
        vn.vithe.data.CreditKind.CASHBACK -> "cashback ngân hàng"
        vn.vithe.data.CreditKind.OTHER -> "khoản cộng khác"
        null -> null
    }?.let { it to false }
}

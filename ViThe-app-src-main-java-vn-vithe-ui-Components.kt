@file:OptIn(ExperimentalMaterial3Api::class)

package vn.vithe.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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

/** Hình thẻ tín dụng có màu theo ngân hàng. */
@Composable
fun CreditCardView(card: CardEntity, debt: Long, modifier: Modifier = Modifier) {
    val base = Color(card.color)
    val white = Color.White
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(1.75f)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(listOf(base, base.copy(alpha = 0.7f).compositeOver(Color.Black))))
            .padding(18.dp)
    ) {
        Column(Modifier.align(Alignment.TopStart)) {
            Text(card.bank.label, color = white.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
            Text(card.name, color = white, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Icon(Icons.Default.Contactless, null, tint = white.copy(alpha = 0.8f), modifier = Modifier.align(Alignment.TopEnd))
        Text(
            "••••  ${card.last4}",
            color = white,
            style = MaterialTheme.typography.titleLarge,
            letterSpacing = 2.sp,
            modifier = Modifier.align(Alignment.CenterStart),
        )
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("Dư nợ", color = white.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall)
                Text(Format.money(debt), color = white, fontWeight = FontWeight.SemiBold)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Hạn mức", color = white.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall)
                Text(Format.money(card.creditLimit), color = white, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Một dòng giao dịch. */
@Composable
fun TxRow(tx: TransactionEntity, cardLabel: String?, onClick: () -> Unit) {
    val isExpense = tx.type == TxType.EXPENSE
    ListItem(
        headlineContent = { Text(tx.merchant.ifBlank { tx.type.label }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                listOfNotNull(
                    cardLabel ?: "Chưa gán thẻ",
                    Format.dateTime(tx.time),
                    if (tx.source == TxSource.NOTIFICATION) "tự động" else null,
                ).joinToString(" · "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingContent = {
            Icon(
                when (tx.type) {
                    TxType.EXPENSE -> Icons.Default.ShoppingCart
                    TxType.REFUND -> Icons.Default.Replay
                    TxType.PAYMENT -> Icons.Default.Payments
                },
                null,
            )
        },
        trailingContent = {
            Text(
                (if (isExpense) "-" else "+") + Format.money(tx.amount),
                color = if (isExpense) MaterialTheme.colorScheme.onSurface else PositiveGreen,
                fontWeight = FontWeight.SemiBold,
            )
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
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

private object ThousandsTransformation : VisualTransformation {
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

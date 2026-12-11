@file:OptIn(ExperimentalMaterial3Api::class)

package vn.vithe.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import vn.vithe.data.Bank
import vn.vithe.data.CustomRuleEntity
import vn.vithe.data.RuleSource
import vn.vithe.data.TxType
import vn.vithe.parser.CustomRules
import vn.vithe.parser.NotificationParser
import vn.vithe.parser.ParsedTx

private val AmountColor = Color(0xFF2E7D32)
private val Last4Color = Color(0xFF1565C0)
private val MerchantColor = Color(0xFFE09B00)

// ---------------------- Danh sách mẫu ----------------------

@Composable
fun RulesScreen(vm: AppViewModel, onBack: () -> Unit, onOpenRule: (Long) -> Unit) {
    val rules by vm.rules.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Mẫu thông báo tự tạo") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } },
            )
        },
        floatingActionButton = { FloatingActionButton(onClick = { onOpenRule(0) }) { Icon(Icons.Default.Add, "Thêm mẫu") } },
    ) { pad ->
        LazyColumn(
            modifier = Modifier.readableWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Dạy app đọc thông báo hoặc email của ngân hàng chưa được hỗ trợ sẵn. " +
                        "Mỗi kiểu thông báo (tiền ra, tiền vào) là một mẫu riêng. Mẫu tự tạo được thử trước bộ đọc có sẵn.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (rules.isEmpty()) item { Text("Chưa có mẫu nào. Bấm + để thêm.", Modifier.padding(vertical = 16.dp)) }
            items(rules, key = { it.id }) { rule ->
                Card(Modifier.fillMaxWidth().clickable { onOpenRule(rule.id) }, colors = surfaceCard()) {
                    ListItem(
                        leadingContent = { BankBadge(rule.bank) },
                        headlineContent = { Text(rule.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = {
                            Text(
                                "${rule.sourceType.label}: ${rule.sourceValue} · ${rule.defaultType.label}",
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = { Switch(rule.enabled, { vm.saveRule(rule.copy(enabled = it)) }) },
                    colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent))
                }
            }
        }
    }
}

// ---------------------- Tạo / sửa mẫu ----------------------

@Composable
fun RuleEditScreen(vm: AppViewModel, ruleId: Long, onDone: () -> Unit) {
    val rules by vm.rules.collectAsStateWithLifecycle()
    val existing = rules.find { it.id == ruleId }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (ruleId == 0L) "Thêm mẫu" else "Sửa mẫu") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } },
                actions = {
                    if (existing != null) IconButton(onClick = { onDone(); vm.deleteRule(existing.id) }) { Icon(Icons.Default.Delete, "Xoá mẫu") }
                },
            )
        },
    ) { pad ->
        if (ruleId != 0L && existing == null) {
            Box(Modifier.padding(pad).padding(16.dp)) { Text("Đang tải…") }
        } else {
            RuleForm(existing, Modifier.padding(pad)) { vm.saveRule(it); onDone() }
        }
    }
}

@Composable
private fun RuleForm(existing: CustomRuleEntity?, modifier: Modifier, onSave: (CustomRuleEntity) -> Unit) {
    var bank by rememberSaveable { mutableStateOf(existing?.bank ?: Bank.VPBANK) }
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var source by rememberSaveable { mutableStateOf(existing?.sourceType ?: RuleSource.EMAIL) }
    var sourceValue by rememberSaveable { mutableStateOf(existing?.sourceValue ?: "") }
    var appLabel by rememberSaveable { mutableStateOf<String?>(null) }
    var sample by remember { mutableStateOf(TextFieldValue(existing?.sample ?: "")) }
    var fields by remember { mutableStateOf(existing?.let(CustomRules::fields)) }
    var defaultType by rememberSaveable { mutableStateOf(existing?.defaultType ?: TxType.EXPENSE) }
    var paymentKw by rememberSaveable { mutableStateOf(existing?.paymentKeywords ?: "") }
    var refundKw by rememberSaveable { mutableStateOf(existing?.refundKeywords ?: "") }
    var test by rememberSaveable { mutableStateOf("") }
    var showBankPicker by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }

    val text = sample.text
    val error = fields?.let { CustomRules.validate(text, it) } ?: if (text.isBlank()) null else "Chưa đánh dấu số tiền"
    val draft = fields?.takeIf { error == null }?.let { f ->
        CustomRuleEntity(
            id = existing?.id ?: 0, bank = bank, name = name.trim().ifBlank { "${bank.label} ${defaultType.label.lowercase()}" },
            sourceType = source, sourceValue = sourceValue.trim().lowercase(), sample = text,
            amountStart = f.amount.first, amountEnd = f.amount.last + 1,
            last4Start = f.last4?.first, last4End = f.last4?.let { it.last + 1 },
            merchantStart = f.merchant?.first, merchantEnd = f.merchant?.let { it.last + 1 },
            defaultType = defaultType, paymentKeywords = paymentKw.trim(), refundKeywords = refundKw.trim(),
            enabled = existing?.enabled ?: true, createdAt = existing?.createdAt ?: System.currentTimeMillis(),
        )
    }
    val selfTest = draft?.let { CustomRules.parse(it, text) }
    val testResult = if (draft != null && test.isNotBlank()) CustomRules.parse(draft, test) else null
    val canSave = draft != null && selfTest != null && draft.sourceValue.isNotBlank()

    /** Gán vùng đang bôi chọn trong mẫu cho một trường. */
    fun assign(which: String) {
        val sel = sample.selection
        if (sel.collapsed) return
        var a = minOf(sel.start, sel.end)
        var b = maxOf(sel.start, sel.end) - 1
        while (a <= b && text[a].isWhitespace()) a++
        while (b >= a && text[b].isWhitespace()) b--
        if (a > b) return
        val r = a..b
        val cur = fields ?: CustomRules.Fields(r)
        fields = when (which) {
            "amount" -> cur.copy(amount = r)
            "last4" -> cur.copy(last4 = r)
            else -> cur.copy(merchant = r)
        }
        sample = sample.copy(selection = TextRange(b + 1))
    }

    Column(
        modifier.readableWidth().verticalScroll(rememberScrollState()).imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Bước 1: ngân hàng và nguồn
        Step(1, "Ngân hàng và nguồn thông báo")
        OutlinedCard(onClick = { showBankPicker = true }, modifier = Modifier.fillMaxWidth()) {
            ListItem(
                overlineContent = { Text("Ngân hàng") },
                headlineContent = { Text(bank.label, fontWeight = FontWeight.SemiBold) },
                leadingContent = { BankBadge(bank) },
                trailingContent = { Icon(Icons.Default.Search, "Chọn ngân hàng") },
            colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent))
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            RuleSource.entries.forEachIndexed { i, s ->
                SegmentedButton(
                    selected = source == s,
                    onClick = { if (source != s) { source = s; sourceValue = ""; appLabel = null } },
                    shape = SegmentedButtonDefaults.itemShape(i, RuleSource.entries.size),
                    icon = { Icon(if (s == RuleSource.EMAIL) Icons.Default.Email else Icons.Default.Apps, null, Modifier.size(18.dp)) },
                colors = SegmentedButtonDefaults.colors(inactiveContainerColor = androidx.compose.ui.graphics.Color.Transparent)) { Text(s.label) }
            }
        }
        if (source == RuleSource.EMAIL) {
            OutlinedTextField(
                sourceValue, { sourceValue = it.take(80) },
                label = { Text("Địa chỉ hoặc tên miền người gửi") },
                placeholder = { Text("VD: vpbank.com.vn") },
                supportingText = {
                    Text("App đọc thông báo email trong Outlook, Gmail, Samsung Email có chứa chữ này. Chỉ phần xem trước của email hiện trong thông báo mới đọc được.")
                },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )
        } else {
            OutlinedCard(onClick = { showAppPicker = true }, modifier = Modifier.fillMaxWidth()) {
                ListItem(
                    overlineContent = { Text("App gửi thông báo") },
                    headlineContent = { Text(appLabel ?: sourceValue.ifBlank { "Chọn app" }, fontWeight = FontWeight.SemiBold) },
                    supportingContent = if (sourceValue.isNotBlank()) { { Text(sourceValue) } } else null,
                    trailingContent = { Icon(Icons.Default.Apps, null) },
                colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent))
            }
        }

        // Bước 2: dán mẫu và đánh dấu
        Step(2, "Dán một thông báo thật và đánh dấu")
        Text(
            "Sao chép nội dung thông báo / email (hoặc từ Cài đặt › Nâng cao › Nhật ký) rồi dán vào. " +
                "App tự tô màu phần đoán được; nếu sai, bôi chọn đúng đoạn rồi bấm nút bên dưới.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
            value = sample,
            onValueChange = { v ->
                // Đổi nội dung thì đoán lại; chỉ đổi vùng chọn thì giữ đánh dấu
                if (v.text != sample.text) fields = CustomRules.guess(v.text)
                sample = v
            },
            label = { Text("Nội dung mẫu") },
            minLines = 4,
            visualTransformation = remember(fields) { FieldHighlight(fields) },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MarkButton("Số tiền", AmountColor, !sample.selection.collapsed) { assign("amount") }
            MarkButton("4 số cuối", Last4Color, !sample.selection.collapsed) { assign("last4") }
            MarkButton("Nơi GD", MerchantColor, !sample.selection.collapsed) { assign("merchant") }
        }
        fields?.let { f ->
            Column {
                FieldValue("Số tiền", AmountColor, text.substring(f.amount.coerceIn(text)))
                FieldValue("4 số cuối", Last4Color, f.last4?.let { text.substring(it.coerceIn(text)) }, onClear = { fields = f.copy(last4 = null) })
                FieldValue("Nơi giao dịch", MerchantColor, f.merchant?.let { text.substring(it.coerceIn(text)) }, onClear = { fields = f.copy(merchant = null) })
            }
        }
        if (error != null && text.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)

        // Bước 3: loại giao dịch
        Step(3, "Loại giao dịch")
        Text(
            "Nếu mẫu có dấu + / − ngay trước số tiền, app tự nhận tiền vào / ra. Nếu không, dùng loại mặc định dưới đây.",
            style = MaterialTheme.typography.bodySmall,
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            TxType.entries.forEachIndexed { i, t ->
                SegmentedButton(
                    selected = defaultType == t,
                    onClick = { defaultType = t },
                    shape = SegmentedButtonDefaults.itemShape(i, TxType.entries.size),
                colors = SegmentedButtonDefaults.colors(inactiveContainerColor = androidx.compose.ui.graphics.Color.Transparent)) { Text(t.label, maxLines = 1) }
            }
        }
        OutlinedTextField(
            paymentKw, { paymentKw = it },
            label = { Text("Từ khoá thanh toán thẻ (không bắt buộc)") },
            placeholder = { Text("VD: thanh toan the, payment received") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            refundKw, { refundKw = it },
            label = { Text("Từ khoá hoàn tiền (không bắt buộc)") },
            placeholder = { Text("VD: hoan tien, refund") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(name, { name = it.take(40) }, label = { Text("Tên mẫu") }, placeholder = { Text("VD: VPBank chi tiêu qua email") }, singleLine = true, modifier = Modifier.fillMaxWidth())

        // Bước 4: thử
        Step(4, "Thử mẫu")
        if (draft != null) ResultCard("Đọc lại chính mẫu", selfTest)
        OutlinedTextField(
            test, { test = it },
            label = { Text("Dán một thông báo khác cùng kiểu để thử") },
            minLines = 3, modifier = Modifier.fillMaxWidth(),
        )
        if (draft != null && test.isNotBlank()) ResultCard("Kết quả thử", testResult)

        Button(enabled = canSave, modifier = Modifier.fillMaxWidth(), onClick = { draft?.let(onSave) }) { Text("Lưu mẫu") }
        if (!canSave && draft != null && draft.sourceValue.isBlank()) {
            Text("Chọn app hoặc nhập người gửi email ở bước 1.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
    }

    if (showBankPicker) BankPickerDialog(onDismiss = { showBankPicker = false }) { bank = it; showBankPicker = false }
    if (showAppPicker) {
        AppPickerDialog(onDismiss = { showAppPicker = false }) { pkg, label ->
            sourceValue = pkg; appLabel = label; showAppPicker = false
        }
    }
}

private fun IntRange.coerceIn(text: String): IntRange =
    first.coerceIn(0, text.length)..last.coerceIn(-1, text.length - 1)

@Composable
private fun Step(n: Int, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) { Text("$n", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelMedium) }
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun MarkButton(label: String, color: Color, enabled: Boolean, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        enabled = enabled,
        label = { Text(label) },
        leadingIcon = { Box(Modifier.size(10.dp).clip(CircleShape).background(color)) },
    )
}

@Composable
private fun FieldValue(label: String, color: Color, value: String?, onClear: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text("$label: ", style = MaterialTheme.typography.bodyMedium)
        Text(
            value ?: "không có", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
            color = if (value == null) MaterialTheme.colorScheme.outline else Color.Unspecified,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        if (value != null && onClear != null) {
            Text("Bỏ", color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable(onClick = onClear).padding(8.dp))
        }
    }
}

@Composable
private fun ResultCard(title: String, parsed: ParsedTx?) {
    val ok = parsed != null
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (ok) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (ok) Icons.Default.CheckCircle else Icons.Default.Warning, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(title, fontWeight = FontWeight.SemiBold)
            }
            if (parsed == null) {
                Text("Không khớp mẫu. Kiểm tra lại vùng đánh dấu hoặc thông báo có cùng kiểu không.", style = MaterialTheme.typography.bodySmall)
            } else {
                Text(
                    "${parsed.type.label} · ${Format.money(parsed.amount)}" +
                        (parsed.last4?.let { " · thẻ ·$it" } ?: "") + (parsed.merchant?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** Tô màu các vùng đã đánh dấu ngay trong ô nhập mẫu. */
private class FieldHighlight(private val fields: CustomRules.Fields?) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val f = fields ?: return TransformedText(text, OffsetMapping.Identity)
        val out = buildAnnotatedString {
            append(text)
            fun mark(r: IntRange?, color: Color) {
                if (r == null || r.first < 0 || r.last >= text.length || r.isEmpty()) return
                addStyle(SpanStyle(background = color.copy(alpha = 0.25f), color = color, fontWeight = FontWeight.Bold), r.first, r.last + 1)
            }
            mark(f.amount, AmountColor)
            mark(f.last4, Last4Color)
            mark(f.merchant, MerchantColor)
        }
        return TransformedText(out, OffsetMapping.Identity)
    }
}

/** Chọn app đã cài (có biểu tượng trên màn hình chính), tìm kiếm không dấu. */
@Composable
private fun AppPickerDialog(onDismiss: () -> Unit, onPick: (String, String) -> Unit) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .filter { it.first != context.packageName }
                .distinctBy { it.first }
                .sortedBy { it.second.lowercase() }
        }
    }
    val q = NotificationParser.fold(query.trim())
    Dialog(onDismissRequest = onDismiss) {
        Card(Modifier.fillMaxWidth().heightIn(max = 560.dp), colors = surfaceCard()) {
            Column(Modifier.padding(top = 16.dp)) {
                Text("Chọn app ngân hàng", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
                OutlinedTextField(
                    query, { query = it },
                    placeholder = { Text("Tìm app") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
                val list = apps
                if (list == null) {
                    Text("Đang tải danh sách app…", Modifier.padding(16.dp))
                } else {
                    LazyColumn {
                        items(list.filter { q.isEmpty() || NotificationParser.fold("${it.second} ${it.first}").contains(q) }) { (pkg, label) ->
                            ListItem(
                                headlineContent = { Text(label) },
                                supportingContent = { Text(pkg, style = MaterialTheme.typography.bodySmall) },
                                modifier = Modifier.clickable { onPick(pkg, label) },
                            colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent))
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}

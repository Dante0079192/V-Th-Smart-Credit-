package vn.vithe.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import vn.vithe.domain.CardStatus
import kotlin.math.absoluteValue

/** Kiểu hiển thị tab Thẻ. */
enum class CardMode(val label: String, val icon: ImageVector) {
    LIST("Danh sách", Icons.Default.ViewAgenda),
    CAROUSEL("Lướt ngang", Icons.Default.ViewCarousel),
    STACK("Xếp chồng", Icons.Default.Layers);

    companion object {
        fun of(name: String?): CardMode = entries.firstOrNull { it.name == name } ?: LIST
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CardList(
    statuses: List<CardStatus>,
    selected: Long?,
    mode: CardMode,
    onMode: (CardMode) -> Unit,
    wide: Boolean,
    onOpenCard: (Long) -> Unit,
    onAddCard: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Thẻ của bạn") },
                actions = {
                    CardMode.entries.forEach { m ->
                        if (m == mode) FilledTonalIconButton(onClick = {}) { Icon(m.icon, m.label) }
                        else IconButton(onClick = { onMode(m) }) { Icon(m.icon, m.label, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = onAddCard, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Thêm thẻ") })
        },
    ) { pad ->
        val top = pad.calculateTopPadding() + 4.dp
        val bottom = pad.calculateBottomPadding() + 96.dp
        if (statuses.isEmpty()) {
            Text(
                "Chưa có thẻ nào. Bấm \"Thêm thẻ\" để bắt đầu.",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = top + 32.dp, start = 16.dp, end = 16.dp),
            )
            return@Scaffold
        }
        AnimatedContent(
            targetState = mode,
            transitionSpec = {
                (fadeIn(tween(280)) + scaleIn(tween(280), initialScale = 0.94f)) togetherWith fadeOut(tween(140))
            },
            label = "cardMode",
        ) { m ->
            when (m) {
                CardMode.LIST -> CardListBody(statuses, selected, top, bottom, onOpenCard)
                CardMode.CAROUSEL -> CardCarousel(statuses, selected, wide, top, bottom, onOpenCard)
                CardMode.STACK -> CardStack(statuses, selected, wide, top, bottom, onOpenCard)
            }
        }
    }
}

// ---------------------- Danh sách ----------------------

@Composable
private fun CardListBody(statuses: List<CardStatus>, selected: Long?, top: Dp, bottom: Dp, onOpenCard: (Long) -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top, bottom = bottom),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "summary") { CardsSummary(statuses, Modifier.animateItem().appear(0)) }
        itemsIndexed(statuses, key = { _, s -> s.card.id }) { i, s ->
            CardRow(s, s.card.id == selected, Modifier.animateItem().appear(i + 1)) { onOpenCard(s.card.id) }
        }
    }
}

/** Một thẻ trong ví: hình thẻ cỡ lớn (dư nợ in trên thẻ), bên dưới là số cần trả theo sao kê và hạn mức. */
@Composable
private fun CardRow(status: CardStatus, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Card(
        colors = surfaceCard(),
        shape = RoundedCornerShape(22.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = if (selected) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier.fillMaxWidth().pressClick(onClick),
    ) {
        Column(Modifier.padding(12.dp)) {
            CreditCardView(status.card, status.currentDebt, Modifier.widthIn(max = 460.dp).align(Alignment.CenterHorizontally), elevation = 4.dp)
            Spacer(Modifier.height(14.dp))
            CardDuePanel(status, Modifier.padding(horizontal = 4.dp))
        }
    }
}

/** Số cần trả theo sao kê, hạn trả và thanh hạn mức đã dùng. */
@Composable
private fun CardDuePanel(status: CardStatus, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Cần trả · sao kê ${Format.dayMonth(status.lastStatementDate)}",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
                if (status.isPaid) {
                    Text("✓ Đã trả", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PositiveGreen)
                } else {
                    AnimatedMoney(status.amountDue, MaterialTheme.typography.titleLarge, MaterialTheme.colorScheme.error)
                }
            }
            DuePill(status)
        }
        Spacer(Modifier.height(10.dp))
        AnimatedBar(status.utilization, utilizationColor(status.utilization))
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text("Đã dùng ${(status.utilization * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text("Còn ${Format.money(status.available.coerceAtLeast(0))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Tổng quan đầu tab: tổng dư nợ, tổng cần trả theo sao kê, hạn gần nhất. */
@Composable
private fun CardsSummary(statuses: List<CardStatus>, modifier: Modifier = Modifier) {
    val debt = statuses.sumOf { it.currentDebt }
    val unpaid = statuses.filter { !it.isPaid }
    val due = unpaid.sumOf { it.amountDue }
    val limit = statuses.sumOf { it.card.creditLimit }
    val nearest = unpaid.minByOrNull { it.dueDate }
    val on = MaterialTheme.colorScheme.onPrimaryContainer
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Text("Tổng dư nợ ${statuses.size} thẻ", style = MaterialTheme.typography.labelLarge, color = on.copy(alpha = 0.8f))
            AnimatedMoney(debt, MaterialTheme.typography.headlineMedium, on)
            if (limit > 0) {
                Text(
                    "Còn hạn mức ${Format.money((limit - debt).coerceAtLeast(0))} / ${Format.money(limit)}",
                    style = MaterialTheme.typography.bodySmall, color = on.copy(alpha = 0.8f),
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Cần trả theo sao kê", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (due > 0) AnimatedMoney(due, MaterialTheme.typography.titleLarge, MaterialTheme.colorScheme.error)
                    else Text("✓ Đã trả hết", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = PositiveGreen)
                }
                if (nearest != null) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Hạn gần nhất", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "${Format.dayMonth(nearest.dueDate)} · ${nearest.card.bank.short}",
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                            color = if (nearest.daysUntilDue <= 3) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

// ---------------------- Lướt ngang ----------------------

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

@Composable
private fun CardCarousel(statuses: List<CardStatus>, selected: Long?, wide: Boolean, top: Dp, bottom: Dp, onOpenCard: (Long) -> Unit) {
    val pager = rememberPagerState(initialPage = statuses.indexOfFirst { it.card.id == selected }.coerceAtLeast(0)) { statuses.size }
    val scope = rememberCoroutineScope()
    // Màn hình rộng: lướt tới thẻ nào thì bên phải hiện chi tiết thẻ đó
    if (wide) LaunchedEffect(pager.settledPage) {
        statuses.getOrNull(pager.settledPage)?.card?.id?.takeIf { it != selected }?.let(onOpenCard)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = top, bottom = bottom)) {
        CardsSummary(statuses, Modifier.padding(horizontal = 16.dp).appear(0))
        Spacer(Modifier.height(18.dp))
        HorizontalPager(
            pager,
            contentPadding = PaddingValues(horizontal = 44.dp),
            pageSpacing = 10.dp,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            val s = statuses[page]
            val offset = (pager.currentPage - page) + pager.currentPageOffsetFraction
            val f = 1f - offset.absoluteValue.coerceIn(0f, 1f)
            Box(
                Modifier
                    .graphicsLayer {
                        val sc = mix(0.88f, 1f, f)
                        scaleX = sc; scaleY = sc
                        // Thu nhỏ về phía thẻ giữa để mép thẻ bên cạnh vẫn lộ ra
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(if (offset < 0) 0f else 1f, 0.5f)
                        alpha = mix(0.55f, 1f, f)
                        rotationY = offset.coerceIn(-1f, 1f) * 14f
                        cameraDistance = 14f * density
                    }
                    .pressClick {
                        if (page == pager.currentPage) onOpenCard(s.card.id)
                        else scope.launch { pager.animateScrollToPage(page) }
                    },
            ) {
                CreditCardView(s.card, s.currentDebt, elevation = if (page == pager.currentPage) 10.dp else 2.dp)
            }
        }
        Spacer(Modifier.height(14.dp))
        PagerDots(statuses.size, pager.currentPage) { i -> scope.launch { pager.animateScrollToPage(i) } }
        Spacer(Modifier.height(14.dp))
        AnimatedContent(
            targetState = pager.currentPage,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(260)) { it / 4 * dir } + fadeIn(tween(260))) togetherWith
                    (slideOutHorizontally(tween(200)) { -it / 4 * dir } + fadeOut(tween(160))) using SizeTransform(clip = false)
            },
            label = "carouselInfo",
            modifier = Modifier.padding(horizontal = 16.dp),
        ) { idx ->
            statuses.getOrNull(idx)?.let { s -> CardInfoBlock(s, onOpen = { onOpenCard(s.card.id) }) }
        }
    }
}

@Composable
private fun PagerDots(count: Int, current: Int, onClick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        repeat(count) { i ->
            val w by animateDpAsState(if (i == current) 22.dp else 8.dp, spring(stiffness = Spring.StiffnessMediumLow), label = "dot")
            Box(
                Modifier.padding(horizontal = 3.dp).height(8.dp).width(w).clip(CircleShape)
                    .background(if (i == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                    .clickable { onClick(i) },
            )
        }
    }
}

/** Khối thông tin dưới thẻ đang chọn (lướt ngang / xếp chồng). */
@Composable
private fun CardInfoBlock(status: CardStatus, onOpen: () -> Unit, onCollapse: (() -> Unit)? = null) {
    Card(colors = surfaceCard(), shape = RoundedCornerShape(20.dp), elevation = CardDefaults.cardElevation(defaultElevation = 1.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "${status.card.name} ·${status.card.last4}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            CardDuePanel(status)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onCollapse != null) OutlinedButton(onClick = onCollapse, modifier = Modifier.weight(1f)) { Text("Thu gọn") }
                Button(onClick = onOpen, modifier = Modifier.weight(if (onCollapse != null) 1.4f else 1f)) { Text("Xem chi tiết thẻ") }
            }
        }
    }
}

// ---------------------- Xếp chồng (kiểu ví) ----------------------

@Composable
private fun CardStack(statuses: List<CardStatus>, selected: Long?, wide: Boolean, top: Dp, bottom: Dp, onOpenCard: (Long) -> Unit) {
    var openId by rememberSaveable { mutableStateOf(if (wide) selected else null) }
    var lastOpen by remember { mutableStateOf<CardStatus?>(null) }
    val density = LocalDensity.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = top, bottom = bottom)) {
        CardsSummary(statuses, Modifier.appear(0))
        Spacer(Modifier.height(14.dp))
        Text(
            "Chạm một thẻ để rút ra, chạm lần nữa để xem chi tiết",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cardW = min(maxWidth, 460.dp)
            val cardH = cardW / CARD_RATIO
            // Phần lộ ra của mỗi thẻ: đủ thấy tên ngân hàng và tên thẻ
            val peek = maxOf(cardH * 0.31f, 58.dp)
            val gap = 12.dp
            var panelH by remember { mutableStateOf(0.dp) }
            val e = statuses.indexOfFirst { it.card.id == openId }
            val open = statuses.getOrNull(e)
            if (open != null) lastOpen = open
            fun yOf(i: Int): Dp = if (e < 0 || i <= e) peek * i else peek * e + cardH + gap + panelH + gap + peek * (i - e - 1)
            val n = statuses.size
            val target = if (e < 0) peek * (n - 1) + cardH else maxOf(yOf(n - 1) + cardH, peek * e + cardH + gap + panelH)
            val height by animateDpAsState(target, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "stackH")
            Box(Modifier.fillMaxWidth().height(height)) {
                statuses.forEachIndexed { i, s ->
                    val y by animateDpAsState(yOf(i), spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), label = "y")
                    val dim by animateFloatAsState(if (e >= 0 && i != e) 0.96f else 1f, label = "dim")
                    // Thẻ xuất hiện lần lượt từ dưới lên
                    Box(
                        Modifier.zIndex(i.toFloat()).align(Alignment.TopCenter).offset(y = y).width(cardW)
                            .appear(i + 1)
                            .graphicsLayer { scaleX = dim; scaleY = dim }
                            .pressClick {
                                if (i == e) onOpenCard(s.card.id)
                                else {
                                    openId = s.card.id
                                    if (wide) onOpenCard(s.card.id)
                                }
                            },
                    ) {
                        CreditCardView(s.card, s.currentDebt, elevation = 8.dp)
                    }
                }
                val panelY by animateDpAsState(peek * e.coerceAtLeast(0) + cardH + gap, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow), label = "panelY")
                androidx.compose.animation.AnimatedVisibility(
                    visible = open != null,
                    enter = fadeIn(tween(220, delayMillis = 80)) + expandVertically(expandFrom = Alignment.Top),
                    exit = fadeOut(tween(120)) + shrinkVertically(shrinkTowards = Alignment.Top),
                    modifier = Modifier.zIndex(e + 0.5f).align(Alignment.TopCenter).offset(y = panelY).width(cardW),
                ) {
                    Box(Modifier.onSizeChanged { panelH = with(density) { it.height.toDp() } }) {
                        lastOpen?.let { s -> CardInfoBlock(s, onOpen = { onOpenCard(s.card.id) }, onCollapse = { openId = null }) }
                    }
                }
            }
        }
    }
}

// ---------------------- Hiệu ứng dùng chung ----------------------

/** Nhấn thì thẻ lún nhẹ rồi bật lại. */
@Composable
internal fun Modifier.pressClick(onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.96f else 1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium), label = "press")
    return this.graphicsLayer { scaleX = s; scaleY = s }.clickable(src, indication = null, onClick = onClick)
}

/** Hiện dần và trượt lên khi xuất hiện, lần lượt theo thứ tự. */
@Composable
internal fun Modifier.appear(index: Int): Modifier {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(55L * index.coerceAtMost(6))
        a.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
    }
    return this.graphicsLayer { alpha = a.value; translationY = (1f - a.value) * 40.dp.toPx() }
}

/** Số tiền chạy từ số cũ tới số mới. [short]: rút gọn (1,2tr) khi ô hẹp. */
@Composable
internal fun AnimatedMoney(
    value: Long, style: TextStyle, color: Color, modifier: Modifier = Modifier, prefix: String = "", short: Boolean = false,
) {
    var from by remember { mutableLongStateOf(0L) }
    val p = remember { Animatable(0f) }
    LaunchedEffect(value) {
        p.snapTo(0f)
        p.animateTo(1f, tween(750, easing = FastOutSlowInEasing))
        from = value
    }
    val shown = from + ((value - from) * p.value).toLong()
    Text(
        prefix + if (short) shortMoney(shown) else Format.money(shown),
        modifier, style = style, color = color, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
    )
}

/** Thanh hạn mức chạy từ 0 tới mức đã dùng. */
@Composable
internal fun AnimatedBar(
    progress: Float, color: Color, modifier: Modifier = Modifier,
    track: Color = MaterialTheme.colorScheme.surfaceVariant, height: Dp = 6.dp,
) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(progress) { a.animateTo(progress, tween(900, easing = FastOutSlowInEasing)) }
    LinearProgressIndicator(
        progress = { a.value }, color = color, trackColor = track, drawStopIndicator = {}, gapSize = 0.dp,
        modifier = modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2)),
    )
}

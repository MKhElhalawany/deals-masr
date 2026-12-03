package com.dealsmasr.app.ui.components

import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import com.dealsmasr.app.ui.theme.pressScale
import com.dealsmasr.app.ui.theme.appearIn
import com.dealsmasr.app.ui.theme.shine
import androidx.compose.runtime.remember
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ImageNotSupported
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import com.dealsmasr.app.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.dealsmasr.app.core.Money
import com.dealsmasr.app.data.remote.DealDto
import com.dealsmasr.app.ui.theme.tierColor

fun relativeTime(epochSeconds: Long, nowMillis: Long = System.currentTimeMillis()): String {
    if (epochSeconds <= 0) return "—"
    val mins = (nowMillis / 1000 - epochSeconds) / 60
    return when {
        mins < 1 -> "الآن"
        mins < 60 -> "منذ $mins دقيقة"
        mins < 60 * 24 -> "منذ ${mins / 60} ساعة"
        else -> "منذ ${mins / (60 * 24)} يوم"
    }
}

@Composable
fun NetImage(url: String?, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    // AsyncImage (not SubcomposeAsyncImage) + a plain colour while loading: much smoother scrolling in long lists
    val bg = MaterialTheme.colorScheme.surfaceVariant
    val ph = remember(bg) { androidx.compose.ui.graphics.painter.ColorPainter(bg) }
    coil.compose.AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = contentScale,
        modifier = modifier,
        placeholder = ph,
        error = ph,
    )
}

@Composable
fun DiscountBadge(pct: Double, tier: String?, modifier: Modifier = Modifier, large: Boolean = false, atLeast: Boolean = false) {
    // gradient seal; big discounts (50%+) get a soft moving shine
    val brush = when {
        pct >= 50 -> com.dealsmasr.app.ui.theme.Aurora.hot
        pct >= 30 -> com.dealsmasr.app.ui.theme.Aurora.deal
        else -> androidx.compose.ui.graphics.SolidColor(tierColor(tier))
    }
    Box(modifier.clip(RoundedCornerShape(50)).background(brush).then(if (pct >= 50) Modifier.shine(2600, 0.35f) else Modifier)) {
        Text(
            text = "-${pct.toInt()}%" + (if (atLeast) "+" else "") + if (pct >= 50) " 🔥" else "",
            color = Color.White,
            style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Black,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
        )
    }
}

@Composable
fun PriceBlock(current: Double, original: Double, savings: Double, compact: Boolean = false, minPct: Double? = null) {
    Column {
        Text(Money.egp(current), style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Black)
        if (original <= current) {   // store shows a discount but no crossed-out price (Amazon)
            Text("خصم ${(minPct ?: 10.0).toInt()}% أو أكتر", style = MaterialTheme.typography.labelSmall,
                color = com.dealsmasr.app.ui.theme.Success, fontWeight = FontWeight.SemiBold)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Money.egp(original), style = MaterialTheme.typography.bodySmall, textDecoration = TextDecoration.LineThrough,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text("وفّر ${Money.plain(savings)}", style = MaterialTheme.typography.labelSmall, color = com.dealsmasr.app.ui.theme.Success,
                fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun ProductCard(
    deal: DealDto,
    isFavorite: Boolean,
    onFavorite: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // «نيل نوار» card: product on a clean white tile, gradient hairline, sinks under the finger, fades in
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val fresh = deal.dealSince > 0 && System.currentTimeMillis() / 1000 - deal.dealSince < 24 * 3600
    val heart = remember { androidx.compose.animation.core.Animatable(1f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    Card(
        modifier = modifier.appearIn().pressScale(press)
            .clickable(interactionSource = press, indication = androidx.compose.material3.ripple(), onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Brush.linearGradient(listOf(cs.outline.copy(alpha = 0.9f),
            cs.primary.copy(alpha = 0.25f), cs.outline.copy(alpha = 0.4f)))),
    ) {
        Box(Modifier.padding(6.dp)) {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(19.dp)).background(Color.White)) {
                NetImage(deal.imageUrl, Modifier.fillMaxSize().padding(10.dp), contentScale = ContentScale.Fit)
            }
            Column(Modifier.align(Alignment.TopStart).padding(7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DiscountBadge(deal.discountPct, deal.tier, atLeast = !deal.hasOriginal)
                if (fresh) Box(Modifier.clip(RoundedCornerShape(50)).background(com.dealsmasr.app.ui.theme.Aurora.brand)) {
                    Text("🆕 جديد", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp))
                }
            }
            Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(34.dp).graphicsLayer { scaleX = heart.value; scaleY = heart.value }
                .clip(CircleShape).background(Color.White.copy(alpha = 0.92f))
                .clickable {
                    onFavorite()
                    scope.launch { heart.snapTo(0.7f); heart.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.35f, stiffness = 400f)) }
                }, contentAlignment = Alignment.Center) {
                Icon(if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, contentDescription = "مفضلة",
                    tint = if (isFavorite) Color(0xFFFF3D6E) else Color(0xFF3A3A48), modifier = Modifier.size(18.dp))
            }
        }
        Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp, top = 0.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(com.dealsmasr.app.ui.theme.Aurora.gold))
                Spacer(Modifier.width(5.dp))
                Text(deal.marketplaceName, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant, maxLines = 1)
                deal.rating?.let {
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Filled.Star, null, tint = Color(0xFFFFC23D), modifier = Modifier.size(13.dp))
                    Text(" ${"%.1f".format(it)}", style = MaterialTheme.typography.labelSmall)
                }
            }
            Text(deal.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.height(42.dp))
            PriceBlock(deal.currentPrice, deal.originalPrice, deal.savings, compact = true, minPct = deal.discountPct)
        }
    }
}

@Composable
fun StoreLabel(name: String) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(50)) {
        Text(name, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
    }
}

@Composable
fun Shimmer(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "shimmer")
    val a by t.animateFloat(0.35f, 0.9f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "a")
    Box(modifier.alpha(a).background(MaterialTheme.colorScheme.surfaceVariant))
}

@Composable
fun SkeletonCard(modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(16.dp)) {
        Shimmer(Modifier.fillMaxWidth().aspectRatio(1f))
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Shimmer(Modifier.fillMaxWidth(0.4f).height(12.dp).clip(RoundedCornerShape(4.dp)))
            Shimmer(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(4.dp)))
            Shimmer(Modifier.fillMaxWidth(0.6f).height(18.dp).clip(RoundedCornerShape(4.dp)))
        }
    }
}

@Composable
fun MessageState(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        subtitle?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(4.dp))
            Button(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) =
    MessageState(Icons.Outlined.ErrorOutline, "حصلت مشكلة", message, "حاول تاني", onRetry, modifier)

@Composable
fun NoServerState(onOpenSettings: () -> Unit, modifier: Modifier = Modifier) =
    MessageState(Icons.Outlined.CloudOff, "لم يتم ربط التطبيق بخادم العروض",
        "العروض تأتي فقط من مصادر رسمية عبر خادم التطبيق. أضف عنوان الخادم من الإعدادات.",
        "الإعدادات", onOpenSettings, modifier)

@Composable
fun SectionHeader(title: String, action: String? = null, onAction: (() -> Unit)? = null, color: Color = MaterialTheme.colorScheme.onBackground) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = color, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) OutlinedButton(onClick = onAction) { Text(action) }
    }
}

/** Human-readable error for UI. */
fun Throwable.userMessage(): String = when (this) {
    is com.dealsmasr.app.data.remote.NoServerException -> message ?: "لم يتم ضبط الخادم"
    is java.net.UnknownHostException, is java.net.ConnectException -> "تعذر الاتصال بالخادم. تأكد من الإنترنت."
    is java.net.SocketTimeoutException -> "الخادم لم يستجب. حاول مرة أخرى."
    is retrofit2.HttpException -> "خطأ من الخادم (${code()})"
    else -> message ?: "خطأ غير متوقع"
}

/** Compact search bar (46 dp instead of the 56 dp text field), so more products fit on the screen. */
@androidx.compose.runtime.Composable
fun SearchPill(value: String, onValueChange: (String) -> Unit, placeholder: String, onSearch: () -> Unit, onClear: () -> Unit,
               modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier) {
    val cs = androidx.compose.material3.MaterialTheme.colorScheme
    androidx.compose.material3.Surface(modifier.fillMaxWidth().height(46.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(23.dp),
        color = cs.surfaceVariant.copy(alpha = 0.7f)) {
        androidx.compose.foundation.layout.Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.Search, null, tint = cs.onSurfaceVariant,
                modifier = Modifier.size(20.dp))
            androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
            androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                if (value.isEmpty()) com.dealsmasr.app.ui.i18n.Text(placeholder, color = cs.onSurfaceVariant, maxLines = 1,
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
                androidx.compose.foundation.text.BasicTextField(value, onValueChange, singleLine = true,
                    textStyle = androidx.compose.material3.MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(cs.primary),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onSearch() }),
                    modifier = Modifier.fillMaxWidth())
            }
            if (value.isNotEmpty()) androidx.compose.material3.IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) {
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.Close, "مسح", modifier = Modifier.size(18.dp))
            }
        }
    }
}

/**
 * Filter / category rows that get out of the way: hidden while scrolling down the products, back as soon as the
 * customer scrolls up. Attach [connection] with Modifier.nestedScroll on the screen and show the rows when [visible].
 */
class HideOnScroll {
    /** How far the header has slid up (0 … -range px) and how much of it may hide (the part above the always-visible row). */
    var offset by androidx.compose.runtime.mutableFloatStateOf(0f)
    var range by androidx.compose.runtime.mutableFloatStateOf(0f)
    val visible get() = offset > -range / 2
    // pure translation: nothing is re-measured while scrolling (the old show / hide re-laid out the screen → lag)
    val connection = object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
        override fun onPreScroll(available: androidx.compose.ui.geometry.Offset,
                                 source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
            offset = (offset + available.y).coerceIn(-range, 0f)
            return androidx.compose.ui.geometry.Offset.Zero
        }
    }
}

@androidx.compose.runtime.Composable
fun rememberHideOnScroll(): HideOnScroll = androidx.compose.runtime.remember { HideOnScroll() }

/** A compact filter button that opens its choices in a small list (keeps every filter on one short line). */
@androidx.compose.runtime.Composable
fun DropChip(label: String, active: Boolean, items: @androidx.compose.runtime.Composable (close: () -> Unit) -> Unit) {
    var open by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Box {
        androidx.compose.material3.FilterChip(selected = active, onClick = { open = true },
            label = { Text(label, maxLines = 1) }, trailingIcon = { Text("▾") })
        androidx.compose.material3.DropdownMenu(open, { open = false }) { items { open = false } }
    }
}


/** «شاركنا عرض»: a customer sends a deal link; the owner approves it on Telegram and it appears in «عروض مجمعة». */
@Composable
fun ShareDealDialog(onDismiss: () -> Unit) {
    val c = com.dealsmasr.app.ui.appContainer()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var url by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    var note by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    var price by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    var msg by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    var busy by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val ok = url.trim().matches(Regex("^https?://\\S{6,}$"))
    androidx.compose.material3.AlertDialog(onDismissRequest = onDismiss,
        title = { Text("➕ شاركنا عرض لقيته") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (msg != null) Text(msg!!) else {
                    androidx.compose.material3.OutlinedTextField(url, { url = it }, label = { Text("لينك العرض") }, singleLine = true)
                    androidx.compose.material3.OutlinedTextField(price, { v -> price = v.filter { it.isDigit() }.take(7) }, label = { Text("السعر (اختياري)") }, singleLine = true)
                    androidx.compose.material3.OutlinedTextField(note, { note = it.take(400) }, label = { Text("إيه الحلو فيه؟ (اختياري)") })
                    Text("بنراجع العرض وننشره في «عروض مجمعة» باسم عملاء لُقطة.", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            if (msg != null) androidx.compose.material3.TextButton(onClick = onDismiss) { Text("تمام") }
            else androidx.compose.material3.Button(enabled = ok && !busy, onClick = {
                busy = true
                scope.launch {
                    msg = runCatching { c.deals.submitDeal(url, note, price.toDoubleOrNull()) }
                        .fold({ "🙏 شكراً! العرض وصلنا وهيتنشر بعد المراجعة." }, { e -> e.message?.takeIf { it.contains("الحد اليومي") }?.let { "وصلت للحد اليومي (10 عروض) — شكراً ليك!" } ?: "مقدرناش نبعته، اتأكد من النت وجرب تاني" })
                    busy = false
                }
            }) { Text("ابعت") }
        },
        dismissButton = { if (msg == null) androidx.compose.material3.TextButton(onClick = onDismiss) { Text("إلغاء") } })
}

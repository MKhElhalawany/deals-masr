package com.dealsmasr.app.ui.product

import androidx.compose.foundation.background
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.sp
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Surface
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import com.dealsmasr.app.ui.i18n.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dealsmasr.app.core.DealMath
import com.dealsmasr.app.core.Money
import com.dealsmasr.app.data.remote.DealDto
import com.dealsmasr.app.data.remote.PricePointDto
import com.dealsmasr.app.ui.appContainer
import com.dealsmasr.app.ui.components.DiscountBadge
import com.dealsmasr.app.ui.components.ErrorState
import com.dealsmasr.app.ui.components.MessageState
import com.dealsmasr.app.ui.components.NetImage
import com.dealsmasr.app.ui.components.PriceBlock
import com.dealsmasr.app.ui.components.Shimmer
import com.dealsmasr.app.ui.components.StoreLabel
import com.dealsmasr.app.ui.components.relativeTime
import com.dealsmasr.app.ui.components.userMessage
import kotlinx.coroutines.launch

fun openUrl(ctx: Context, url: String, dealId: String? = null) {
    if (dealId != null) com.dealsmasr.app.core.RateApp.dealOpened(ctx)
    val target = com.dealsmasr.app.core.Affiliate.wrap(url, dealId)   // store referral programme, when the owner joined it
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Every shared deal carries a line about the app (how new users find us). */
const val APP_LINK = "https://github.com/MKhElhalawany/deals-masr/releases/latest/download/DealsMasr.apk"

fun shareText(ctx: Context, text: String) {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, "$text\n\n🔥 لقيته على «لُقطة» — أكبر خصومات مصر + شي إن لحد بابك:\n$APP_LINK")
    ctx.startActivity(Intent.createChooser(i, "مشاركة").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductScreen(id: String, onBack: () -> Unit) {
    val c = appContainer()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var deal by remember { mutableStateOf<DealDto?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    val favIds by c.deals.favoriteIds.collectAsStateWithLifecycle(emptyList())
    val settings by c.settings.settings.collectAsStateWithLifecycle(null)

    LaunchedEffect(id, reload) {
        error = null
        runCatching { c.deals.product(id) }.onSuccess { deal = it }.onFailure { error = it.userMessage() }
    }

    Scaffold(topBar = {
        TopAppBar(expandedHeight = 50.dp, windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
            title = { Text("تفاصيل العرض") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") } },
            actions = {
                deal?.let { d ->
                    IconButton(onClick = {
                        val text = "${d.title}\n${Money.egp(d.currentPrice)}" + (if (d.hasOriginal) " بدل ${Money.egp(d.originalPrice)}" else "") +
                            " (-${d.discountPct.toInt()}%)\n${com.dealsmasr.app.core.Affiliate.wrap(d.url, d.id)}\n\n🔥 لقيته على «لُقطة» — أكبر خصومات مصر + شي إن لحد بابك:\n$APP_LINK"
                        scope.launch { com.dealsmasr.app.core.ShareCard.share(ctx, d.title, d.imageUrl, d.currentPrice,
                            d.originalPrice.takeIf { d.hasOriginal }, d.discountPct.toInt(), d.marketplaceName, text) }
                    }) {
                        Icon(Icons.Outlined.Share, "مشاركة")
                    }
                    val fav = d.id in favIds
                    IconButton(onClick = { scope.launch { c.deals.toggleFavorite(d, fav) } }) {
                        Icon(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "مفضلة",
                            tint = if (fav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                }
            },
        )
    }) { pad ->
        val d = deal
        when {
            d == null && error != null -> ErrorState(error!!, { reload++ }, Modifier.padding(pad))
            d == null -> Column(Modifier.padding(pad).padding(16.dp)) {
                Shimmer(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)))
            }
            else -> Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val tier = DealMath.classify(d.discountPct, settings?.tiers ?: DealMath.DEFAULT_TIERS)?.key
                Card(shape = RoundedCornerShape(20.dp)) {
                    NetImage(d.imageUrl, Modifier.fillMaxWidth().aspectRatio(1f), ContentScale.Fit)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StoreLabel(d.marketplaceName)
                    DiscountBadge(d.discountPct, tier, large = true, atLeast = !d.hasOriginal)
                    // («انتهى العرض» removed: the store can flip an item off and on between scans — not reliable enough to tell customers)
                }
                Text(d.title, style = MaterialTheme.typography.titleMedium)
                listOfNotNull(d.brand?.let { "الماركة: $it" }, "البائع: ${d.seller ?: d.marketplaceName}").joinToString(" · ").let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // ✓ the price on the store page right now (scans are minutes–hours old; marketplace prices move)
                var live by remember(d.id) { mutableStateOf<Triple<Double, Double, Boolean?>?>(null) }
                var liveDone by remember(d.id) { mutableStateOf(false) }
                LaunchedEffect(d.id) {
                    live = kotlinx.coroutines.withTimeoutOrNull(9_000) { c.deals.livePrice(d.id) }
                    liveDone = true
                }
                val cur = live?.first ?: d.currentPrice
                val orig = d.originalPrice
                PriceBlock(cur, orig, (orig - cur).coerceAtLeast(0.0), minPct = if (orig > cur) (1 - cur / orig) * 100 else d.discountPct)
                when {
                    !liveDone -> Text("⏳ بنتأكد من السعر على ${d.marketplaceName} دلوقتي…", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    live == null -> Text("السعر من آخر تحديث ${relativeTime(d.lastChecked)} — ممكن يكون اتغير، اتأكد على ${d.marketplaceName}",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    live!!.third == false -> Text("⚠️ ${d.marketplaceName} بتقول إنه خلصان دلوقتي", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error)
                    kotlin.math.abs(live!!.first - live!!.second) >= 0.5 -> Text(
                        "🔄 السعر اتغير على ${d.marketplaceName}: كان ${Money.egp(live!!.second)} وبقى ${Money.egp(live!!.first)} دلوقتي",
                        style = MaterialTheme.typography.labelMedium, color = if (live!!.first > live!!.second) MaterialTheme.colorScheme.error else Color(0xFF2E9E5B))
                    else -> Text("✓ السعر متأكد منه على ${d.marketplaceName} دلوقتي", style = MaterialTheme.typography.labelMedium, color = Color(0xFF2E9E5B))
                }
                d.bestPrice?.takeIf { it < d.currentPrice }?.let { bp ->
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(12.dp)) {
                        Text("💳 بالكوبونات أو عروض البنوك على ${d.marketplaceName} ممكن توصل لـ ${Money.egp(bp)} (خصم إضافي ${Money.plain(d.currentPrice - bp)})",
                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                    }
                }
                d.rating?.let { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Star, null, tint = Color(0xFFF5A623), modifier = Modifier.size(18.dp))
                        Text(" ${"%.1f".format(r)}" + (d.ratingCount?.let { " ($it تقييم)" } ?: ""))
                    }
                }
                Text("الخصم ده نازل من ${relativeTime(d.dealSince)}", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                LaunchedEffect(d.id) { c.deals.countOpen(d.id) }
                if (liveDone) VerifyDeal(d.id)       // «يستاهل ولا لأ؟» first (after the live price, so it judges today's price)
                CompareButton(d)       // then «قارنه بمنتج تاني»
                Button(onClick = { openUrl(ctx, d.url, d.id) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null)
                    Spacer(Modifier.width(8.dp))
                    Text("اذهب للعرض على ${d.marketplaceName}")
                }
                CheaperAlternatives(d)   // under the buy button
                Text("💚 دوس القلب فوق وهنبلغك أول ما سعره ينزل تاني", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (d.history.size >= 2) {
                    Text("تاريخ السعر", style = MaterialTheme.typography.titleMedium)
                    PriceHistoryChart(d.history, Modifier.fillMaxWidth().height(140.dp))
                    val low = d.history.minOf { it.currentPrice }
                    Text("أقل سعر مسجل: ${Money.egp(low)}", style = MaterialTheme.typography.bodySmall)
                }
                Text("الأسعار من المتجر مباشرة وقد تتغير في أي وقت. تأكد من السعر النهائي على صفحة المتجر.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun PriceHistoryChart(points: List<PricePointDto>, modifier: Modifier) {
    val gold = Color(0xFFE9B949)
    val grid = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val pts = remember(points) { points.sortedBy { it.checkedAt }.distinctBy { it.checkedAt } }
    if (pts.isEmpty()) return
    Canvas(modifier) {
        val prices = pts.map { it.currentPrice }
        val lo = prices.min(); val hi = prices.max()
        // a calm scale: a few % around the real range (small changes no longer look like cliffs)
        val pad = maxOf((hi - lo) * 0.25, hi * 0.04, 1.0)
        val min = lo - pad; val max = hi + pad
        val left = 0f; val right = size.width - 120f; val top = 8f; val bottom = size.height - 26f
        val t0 = pts.first().checkedAt; val t1 = pts.last().checkedAt
        val tSpan = (t1 - t0).takeIf { it > 0 } ?: 1L
        fun x(t: Long) = left + ((t - t0).toFloat() / tSpan) * (right - left)
        fun y(p: Double) = bottom - ((p - min) / (max - min)).toFloat() * (bottom - top)
        // grid + price labels (highest / lowest)
        listOf(hi, lo).distinct().forEach { p ->
            drawLine(grid, Offset(left, y(p)), Offset(right, y(p)), strokeWidth = 2f,
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
            drawText(measurer, Money.egp(p), Offset(right + 10f, y(p) - 18f),
                style = androidx.compose.ui.text.TextStyle(color = labelColor, fontSize = 11.sp))
        }
        // step line (price holds until it changes) + soft gold fill under it
        val path = Path()
        pts.forEachIndexed { i, p ->
            if (i == 0) path.moveTo(x(p.checkedAt), y(p.currentPrice))
            else { path.lineTo(x(p.checkedAt), y(pts[i - 1].currentPrice)); path.lineTo(x(p.checkedAt), y(p.currentPrice)) }
        }
        path.lineTo(right, y(pts.last().currentPrice))
        val fill = Path().apply { addPath(path); lineTo(right, bottom); lineTo(x(t0), bottom); close() }
        drawPath(fill, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(gold.copy(alpha = 0.28f), Color.Transparent), top, bottom))
        drawPath(path, gold, style = Stroke(width = 5f, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        drawCircle(gold, 9f, Offset(right, y(pts.last().currentPrice)))
        // dates at both ends
        val fmt = java.text.SimpleDateFormat("d/M", java.util.Locale("ar"))
        drawText(measurer, fmt.format(java.util.Date(t0 * 1000)), Offset(left, bottom + 4f), style = androidx.compose.ui.text.TextStyle(color = labelColor, fontSize = 10.sp))
        drawText(measurer, "النهارده", Offset(right - 60f, bottom + 4f), style = androidx.compose.ui.text.TextStyle(color = labelColor, fontSize = 10.sp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(onBack: () -> Unit, onProduct: (String) -> Unit) {
    val c = appContainer()
    val scope = rememberCoroutineScope()
    val favs by c.deals.favorites.collectAsStateWithLifecycle(emptyList())
    Scaffold(topBar = {
        TopAppBar(expandedHeight = 50.dp, windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0), title = { Text("المفضلة") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") } })
    }) { pad ->
        if (favs.isEmpty()) {
            MessageState(Icons.Outlined.FavoriteBorder, "مفيش منتجات في المفضلة",
                "اضغط على القلب في أي عرض علشان نتابع سعره ونبلغك لو نزل", modifier = Modifier.padding(pad))
        } else {
            LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(favs, key = { it.productId }) { f ->
                    Card(Modifier.fillMaxWidth().clickable { onProduct(f.productId) }) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            NetImage(f.imageUrl, Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)), ContentScale.Fit)
                            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                Text(f.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(Money.egp(f.currentPrice), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.width(6.dp))
                                    Text(Money.egp(f.originalPrice), textDecoration = TextDecoration.LineThrough,
                                        style = MaterialTheme.typography.bodySmall)
                                }
                                Text(if (f.active) "${f.marketplaceName} · -${f.discountPct.toInt()}% · ${relativeTime(f.lastChecked)}"
                                    else "انتهى العرض", style = MaterialTheme.typography.labelSmall,
                                    color = if (f.active) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                            }
                            IconButton(onClick = { scope.launch { c.deals.removeFavorite(f.productId) } }) { Icon(Icons.Outlined.Delete, "حذف") }
                        }
                    }
                }
            }
        }
    }
}


/** ⚖️ compare two deals side by side: the first tap keeps this one, picking a second opens the comparison */
object CompareTray { var first: com.dealsmasr.app.data.remote.DealDto? = null }

@Composable
private fun CompareButton(d: com.dealsmasr.app.data.remote.DealDto) {
    val ctx = LocalContext.current
    var first by remember { mutableStateOf(CompareTray.first) }
    val f = first
    androidx.compose.material3.OutlinedButton(onClick = {
        when {
            f == null || f.id == d.id -> { CompareTray.first = if (f?.id == d.id) null else d; first = CompareTray.first }
            else -> ctx.startActivity(android.content.Intent(ctx, com.dealsmasr.app.MainActivity::class.java)
                .putExtra(com.dealsmasr.app.work.Notifier.EXTRA_ROUTE, "compare/${java.net.URLEncoder.encode(f.id, "UTF-8")}/${java.net.URLEncoder.encode(d.id, "UTF-8")}")
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
    }, modifier = Modifier.fillMaxWidth()) {
        Text(when {
            f == null -> "⚖️ قارنه بمنتج تاني"
            f.id == d.id -> "✓ اتحفظ للمقارنة — افتح منتج تاني ودوس «قارن» (دوس هنا للإلغاء)"
            else -> "⚖️ قارنه بـ «${f.title.take(25)}…»"
        }, maxLines = 2)
    }
}

/** «بدائل أرخص»: similar products on offer for less (from the deals we track) */
@Composable
private fun CheaperAlternatives(d: com.dealsmasr.app.data.remote.DealDto) {
    val c = appContainer()
    val ctx = LocalContext.current
    var list by remember(d.id) { mutableStateOf<List<com.dealsmasr.app.data.remote.DealDto>>(emptyList()) }
    LaunchedEffect(d.id) { list = runCatching { c.deals.cheaperAlternatives(d) }.getOrDefault(emptyList()) }
    if (list.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("💡 بدائل أرخص عليها خصم", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list.size) { i ->
                val o = list[i]
                Surface(onClick = { ctx.startActivity(android.content.Intent(ctx, com.dealsmasr.app.MainActivity::class.java)
                        .putExtra(com.dealsmasr.app.work.Notifier.EXTRA_ROUTE, "product/${o.id}")
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)) },
                    shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.width(150.dp)) {
                    Column(Modifier.padding(8.dp)) {
                        coil.compose.AsyncImage(o.imageUrl, null, Modifier.fillMaxWidth().height(100.dp).clip(RoundedCornerShape(10.dp)).background(Color.White),
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit)
                        Text(o.title, maxLines = 2, style = MaterialTheme.typography.labelMedium)
                        Text(Money.egp(o.currentPrice), color = Color(0xFFE9B949), fontWeight = FontWeight.Bold)
                        Text("أرخص بـ ${Money.egp(d.currentPrice - o.currentPrice)} · ${o.marketplaceName}", style = MaterialTheme.typography.labelSmall,
                            color = com.dealsmasr.app.ui.theme.Success)
                    }
                }
            }
        }
    }
}

/** "يستاهل ولا لأ؟": price history + same product in other stores + an honest verdict (AI explanation when available). */
@Composable
fun VerifyDeal(id: String) {
    val c = (LocalContext.current.applicationContext as com.dealsmasr.app.DealsApp).container
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember(id) { mutableStateOf(false) }
    var result by remember(id) { mutableStateOf<com.dealsmasr.app.data.DealsRepository.Verdict?>(null) }
    var err by remember(id) { mutableStateOf<String?>(null) }
    val r = result
    if (r == null) {
        OutlinedButton(onClick = {
            loading = true; err = null
            scope.launch {
                runCatching { c.deals.verify(id) }.onSuccess { result = it }.onFailure { err = it.userMessage() }
                loading = false
            }
        }, enabled = !loading, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) {
            if (loading) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)); Text("بنراجع السعر…") }
            else Text("🔍 يستاهل ولا لأ؟", fontWeight = FontWeight.Bold)
        }
        err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        return
    }
    val color = when (r.code) {
        "excellent" -> com.dealsmasr.app.ui.theme.Success
        "good" -> Color(0xFF2E9E6B)
        "normal" -> Color(0xFFC9A227)
        "insufficient" -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.error
    }
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.verdict, color = color, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                r.score?.let { Text("$it/10", color = color, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black) }
            }
            Text(r.explanation, style = MaterialTheme.typography.bodyMedium)
            if (r.lowest != null && r.observations > 0) Text(
                "أقل سعر شفناه ${Money.egp(r.lowest)} · أعلى سعر ${Money.egp(r.highest ?: r.lowest)} · بنتابعه من ${maxOf(1, (r.days ?: 0.0).toInt())} يوم",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            // one comparison: this deal + the same model in every other store / site we found (Google Egypt), cheapest first
            val all = r.offers.distinctBy { it.url.ifBlank { it.store + it.price } }.sortedBy { it.price }
            if (all.size > 1) {
                val here = r.offers.firstOrNull { it.here }?.price
                val minP = all.filter { it.inStock != false }.minOfOrNull { it.price } ?: all.minOf { it.price }
                Text("💰 نفس المنتج بالظبط (نفس الماركة والموديل والحجم) — قارن الأسعار", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                all.take(10).forEach { o ->
                    androidx.compose.material3.Surface(onClick = { if (!o.here && o.url.isNotBlank()) openUrl(ctx, o.url) }, shape = RoundedCornerShape(12.dp),
                        color = if (o.here) color.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (o.here) "⭐ هنا (${o.store})" else o.store, maxLines = 2,
                                    style = MaterialTheme.typography.bodySmall, fontWeight = if (o.here) FontWeight.Black else FontWeight.Normal)
                                val tags = listOfNotNull(
                                    when (o.inStock) { false -> "❌ خلصان (Out of stock)"; true -> if (o.here) null else "✅ متاح"; else -> null },
                                    o.note?.let { "🎨 $it" })
                                if (tags.isNotEmpty()) Text(tags.joinToString(" · "), style = MaterialTheme.typography.labelSmall,
                                    color = if (o.inStock == false) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (o.inStock != false && o.price <= minP) Text("الأرخص ", color = com.dealsmasr.app.ui.theme.Success, style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold)
                            Text(Money.egp(o.price), fontWeight = FontWeight.Bold, color = if (o.here) color else Color.Unspecified)
                        }
                    }
                }
                if (here != null) {
                    val others = all.filter { !it.here && it.inStock != false }
                    val cheapestOther = others.minOfOrNull { it.price }
                    val soldOutCheaper = all.filter { !it.here && it.inStock == false && it.price < here * 0.99 }.minByOrNull { it.price }
                    if (soldOutCheaper != null) Text("ℹ️ فيه سعر أرخص على ${soldOutCheaper.store} بـ ${Money.egp(soldOutCheaper.price)} بس خلصان دلوقتي",
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    when {
                        cheapestOther == null -> {}
                        cheapestOther < here * 0.99 -> Text("💡 فيه أرخص بـ ${Money.egp(here - cheapestOther)} — دوس عليه وافتح اللينك",
                            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color(0xFFD97706))
                        else -> Text("✅ صفقة ناجحة — ده أرخص سعر لقيناه في مصر (بتوفّر لحد ${Money.egp(others.maxOf { it.price } - here)})",
                            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black, color = com.dealsmasr.app.ui.theme.Success)
                    }
                }
            }
            // similar products: clearly NOT the same model — shown for variety, with how much cheaper/dearer they are
            val here0 = r.offers.firstOrNull { it.here }?.price
            if (r.web.isNotEmpty()) {
                Text("👀 منتجات شبهه (مش نفس الموديل بالظبط)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                r.web.take(8).forEach { o ->
                    androidx.compose.material3.Surface(onClick = { if (o.url.isNotBlank()) openUrl(ctx, o.url) }, shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(o.store, maxLines = 2, style = MaterialTheme.typography.bodySmall)
                                val diff = here0?.let { o.price - it }
                                val tag = listOfNotNull(
                                    if (o.inStock == false) "❌ خلصان" else null,
                                    diff?.let { if (it < -1) "أرخص من هنا بـ ${Money.egp(-it)}" else if (it > 1) "أغلى بـ ${Money.egp(it)}" else "نفس السعر" })
                                if (tag.isNotEmpty()) Text(tag.joinToString(" · "), style = MaterialTheme.typography.labelSmall,
                                    color = if (diff != null && diff < -1 && o.inStock != false) com.dealsmasr.app.ui.theme.Success else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(Money.egp(o.price), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            if (all.size > 1) Text("بنراجع السعر والمخزون من صفحة كل متجر وقت ما بتدوس · في الهدوم والجزم السعر ممكن يختلف حسب المقاس واللون",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else Text(if (r.web.isEmpty()) "🔎 دورنا في كل مواقع مصر بالاسم والصورة ومالقيناش نفس المنتج في مكان تاني."
                else "🔎 مالقيناش نفس الموديل بالظبط في مكان تاني — فوق منتجات شبهه للمقارنة.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            r.cheaper?.let { ch ->
                Button(onClick = { openUrl(ctx, ch.url) }, modifier = Modifier.fillMaxWidth()) {
                    Text("لقينا أرخص على ${r.cheaperStore}: ${Money.egp(ch.currentPrice)} — اشتري من هنا ←")
                }
            }
            if (!r.ai) Text("الحكم محسوب من بياناتنا مباشرة.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

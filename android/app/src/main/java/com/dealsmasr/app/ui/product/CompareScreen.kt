package com.dealsmasr.app.ui.product

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.dealsmasr.app.core.Money
import com.dealsmasr.app.data.remote.DealDto
import com.dealsmasr.app.ui.appContainer

/** ⚖️ two deals side by side; the better value of each row is marked ✓ */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompareScreen(a: String, b: String, onBack: () -> Unit, onProduct: (String) -> Unit) {
    val c = appContainer()
    var da by remember { mutableStateOf<DealDto?>(null) }
    var db by remember { mutableStateOf<DealDto?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(a, b) {
        runCatching { da = c.deals.product(a); db = c.deals.product(b) }.onFailure { error = "مقدرناش نجيب المنتجين، جرّب تاني" }
        CompareTray.first = null
    }
    Scaffold(topBar = {
        TopAppBar(expandedHeight = 50.dp, windowInsets = WindowInsets(0, 0, 0, 0), title = { Text("⚖️ مقارنة") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") } })
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            val x = da; val y = db
            if (x == null || y == null) { if (error == null) CircularProgressIndicator(); return@Column }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(x, y).forEach { d ->
                    Column(Modifier.weight(1f).clickable { onProduct(d.id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        coil.compose.AsyncImage(d.imageUrl, null, Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(12.dp))
                            .background(Color.White), contentScale = ContentScale.Fit)
                        Text(d.title, maxLines = 3, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                    }
                }
            }
            HorizontalDivider()
            fun better(low: Boolean, p: Double?, q: Double?): Int = when {
                p == null || q == null || p == q -> 0
                (p < q) == low -> 1
                else -> 2
            }
            CRow("السعر", Money.egp(x.currentPrice), Money.egp(y.currentPrice), better(true, x.currentPrice, y.currentPrice))
            CRow("الخصم", "${x.discountPct.toInt()}%", "${y.discountPct.toInt()}%", better(false, x.discountPct, y.discountPct))
            CRow("هتوفّر", Money.egp(x.savings), Money.egp(y.savings), better(false, x.savings, y.savings))
            CRow("التقييم", x.rating?.let { "★ %.1f".format(it) } ?: "—", y.rating?.let { "★ %.1f".format(it) } ?: "—", better(false, x.rating, y.rating))
            CRow("عدد التقييمات", "${x.ratingCount ?: 0}", "${y.ratingCount ?: 0}", better(false, x.ratingCount?.toDouble(), y.ratingCount?.toDouble()))
            CRow("المتجر", x.marketplaceName, y.marketplaceName, 0)
            CRow("الماركة", x.brand ?: "—", y.brand ?: "—", 0)
            val lowX = x.history.minOfOrNull { it.currentPrice }; val lowY = y.history.minOfOrNull { it.currentPrice }
            CRow("أقل سعر شفناه", lowX?.let { Money.egp(it) } ?: "—", lowY?.let { Money.egp(it) } ?: "—", 0)
            val wins = listOf(better(true, x.currentPrice, y.currentPrice), better(false, x.discountPct, y.discountPct), better(false, x.rating, y.rating))
            val w1 = wins.count { it == 1 }; val w2 = wins.count { it == 2 }
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                Text(when {
                    w1 > w2 -> "👈 الأول كسبان في ${w1} من 3 (السعر والخصم والتقييم)"
                    w2 > w1 -> "👉 التاني كسبان في ${w2} من 3 (السعر والخصم والتقييم)"
                    else -> "متعادلين تقريباً — اختار على حسب المتجر والتقييم"
                }, Modifier.padding(12.dp), fontWeight = FontWeight.SemiBold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(x, y).forEach { d -> Button(onClick = { onProduct(d.id) }, Modifier.weight(1f)) { Text("افتح", maxLines = 1) } }
            }
        }
    }
}

@Composable
private fun CRow(label: String, l: String, r: String, win: Int) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(l to (win == 1), r to (win == 2)).forEach { (t, w) ->
                Surface(shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f),
                    color = if (w) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant) {
                    Text((if (w) "✓ " else "") + t, Modifier.padding(8.dp), fontWeight = if (w) FontWeight.Bold else FontWeight.Normal, maxLines = 2)
                }
            }
        }
    }
}

package com.dealsmasr.app.ui.restaurants

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.dealsmasr.app.core.Money
import com.dealsmasr.app.data.DealsRepository
import com.dealsmasr.app.ui.appContainer
import com.dealsmasr.app.ui.product.openUrl

private val Gold = Color(0xFFE9B949)
private val Hot = Color(0xFFFF5A7A)

/** Restaurant offers — only what each restaurant's official website shows, with its own picture and link. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RestaurantsScreen(onBack: () -> Unit) {
    val c = appContainer()
    var all by remember { mutableStateOf<List<DealsRepository.ROffer>?>(null) }
    var error by remember { mutableStateOf(false) }
    var brand by rememberSaveable { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<DealsRepository.ROffer?>(null) }
    LaunchedEffect(Unit) { runCatching { c.deals.restaurantOffers() }.onSuccess { all = it }.onFailure { error = true } }

    Scaffold(topBar = {
        TopAppBar(expandedHeight = 50.dp, windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
            title = { Text("🍔 عروض المطاعم") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") } })
    }) { pad ->
        val list = all
        when {
            list == null && !error -> Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            list == null -> Box(Modifier.padding(pad).fillMaxSize(), contentAlignment = Alignment.Center) { Text("مقدرناش نجيب العروض، اتأكد من النت") }
            else -> {
                val brands = list.groupBy { it.brand }.entries.sortedByDescending { it.value.size }
                val shown = list.filter { brand == null || it.brand == brand }
                LazyVerticalGrid(GridCells.Fixed(2), Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item(span = { GridItemSpan(2) }) {
                        Text("العروض دي من المواقع الرسمية للمطاعم ومن إعلانات المطاعم نفسها على جوجل — بصورها وأسعارها ولينكها.",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (brands.size > 1) item(span = { GridItemSpan(2) }) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item { FilterChip(brand == null, { brand = null }, label = { Text("الكل (${list.size})") }) }
                            items(brands, key = { it.key }) { e ->
                                val b = e.key
                                val offers = e.value
                                FilterChip(brand == b, { brand = if (brand == b) null else b },
                                    leadingIcon = { Logo(offers.first().logo, 20) },
                                    label = { Text("${offers.first().brandAr} (${offers.size})") })
                            }
                        }
                    }
                    if (shown.isEmpty()) item(span = { GridItemSpan(2) }) {
                        Text("مفيش عروض منزلة على المواقع الرسمية للمطاعم دلوقتي — بنراجعها كل كام ساعة.",
                            Modifier.padding(vertical = 32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(shown, key = { it.id }) { o -> OfferCard(o) { open = o } }
                }
            }
        }
    }
    open?.let { o -> ModalBottomSheet(onDismissRequest = { open = null }) { OfferDetail(o) } }
}

@Composable
private fun Logo(url: String?, size: Int) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
        if (url != null) AsyncImage(url, null, Modifier.fillMaxSize().padding((size / 8).dp), contentScale = ContentScale.Fit)
        else Text("🍔")
    }
}

private fun pct(o: DealsRepository.ROffer) = o.oldPrice?.takeIf { it > o.price }?.let { ((it - o.price) / it * 100).toInt() }

@Composable
private fun OfferCard(o: DealsRepository.ROffer, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color.White)) {
                // the whole offer banner, as the restaurant designed it (no cropping of its name/price)
                if (o.image != null) AsyncImage(o.image, o.title, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("🍔", style = MaterialTheme.typography.displaySmall) }
                pct(o)?.let { p ->
                    Text("-$p%", Modifier.padding(8.dp).background(Hot, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
                        color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                }
                Box(Modifier.align(Alignment.BottomStart).padding(8.dp)) { Logo(o.logo, 30) }
            }
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(o.brandAr + if (o.viaGoogle) " · على جوجل" else "", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text(o.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(Money.egp(o.price), color = Gold, fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleMedium)
                    o.oldPrice?.let { Text(Money.egp(it), textDecoration = TextDecoration.LineThrough, style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

@Composable
private fun OfferDetail(o: DealsRepository.ROffer) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Logo(o.logo, 40)
            Column {
                Text(o.brandAr, fontWeight = FontWeight.Bold)
                if (o.viaGoogle) Text("إعلان المطعم نفسه على جوجل", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                else o.site?.let { Text(Uri.parse(it).host?.removePrefix("www.").orEmpty() + " · الموقع الرسمي", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary) }
            }
        }
        if (o.image != null) AsyncImage(o.image, o.title, Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White),
            contentScale = ContentScale.FillWidth)
        Text(o.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(Money.egp(o.price), color = Gold, fontWeight = FontWeight.Black, style = MaterialTheme.typography.headlineSmall)
            o.oldPrice?.let {
                Text("بدل ${Money.egp(it)}", textDecoration = TextDecoration.LineThrough, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("وفّر ${Money.egp(it - o.price)}", color = com.dealsmasr.app.ui.theme.Success, fontWeight = FontWeight.Bold)
            }
        }
        o.items?.takeIf { it.isNotBlank() }?.let {
            Text("🍟 العرض فيه", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }
        Button(onClick = { openUrl(ctx, o.url) }, Modifier.fillMaxWidth().height(52.dp)) { Text("شوف العرض على موقع ${o.brandAr} ←") }
        Text(if (o.viaGoogle) "السعر زي ما المطعم كاتبه في إعلانه على جوجل وقت ما راجعناه — ممكن يختلف حسب الفرع."
            else "السعر والمحتوى زي ما هم على الموقع الرسمي وقت ما راجعناه — ممكن يختلف حسب الفرع.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
    }
}

package com.dealsmasr.app.ui.restaurants

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dealsmasr.app.ui.appContainer
import com.dealsmasr.app.core.Where
import com.dealsmasr.app.data.DealsRepository
import com.dealsmasr.app.ui.product.openUrl
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** cuisine group → its sub types (same names the server gives every place) */
val FOOD_GROUPS: List<Pair<String, List<String>>> = listOf(
    "مصري" to listOf("مشاوي وكبابجي", "كبدة وسجق", "كشري", "فول وطعمية", "فطير وحواوشي", "أكل بيتي"),
    "يمني وخليجي" to listOf("مندي وكبسة"),
    "شامي ولبناني" to listOf("شاورما", "مشاوي شامي", "مناقيش وفطاير"),
    "فراخ" to listOf("فراخ مقرمشة"),
    "برجر وساندوتشات" to listOf("برجر", "ساندوتشات"),
    "بيتزا وإيطالي" to listOf("بيتزا", "باستا وإيطالي"),
    "سي فود" to listOf("سمك ومأكولات بحرية"),
    "آسيوي" to listOf("صيني", "سوشي وياباني", "هندي", "تايلاندي وكوري"),
    "تركي" to listOf("تركي"),
    "حلويات وكافيهات" to listOf("حلويات", "كافيه"),
    "عالمي" to listOf("عالمي ومشويات"),
    "أخرى" to emptyList(),
)
private val GROUP_EMOJI = mapOf("مصري" to "🍢", "يمني وخليجي" to "🍚", "شامي ولبناني" to "🌯", "فراخ" to "🍗", "برجر وساندوتشات" to "🍔",
    "بيتزا وإيطالي" to "🍕", "سي فود" to "🐟", "آسيوي" to "🥢", "تركي" to "🥙", "حلويات وكافيهات" to "🍰", "عالمي" to "🥩", "أخرى" to "🍽️")

fun kmText(km: Double?) = when {
    km == null -> null
    km < 1 -> "${(km * 1000).toInt()} متر"
    else -> "%.1f كم".format(km)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RestaurantsScreen(onBack: () -> Unit, onChain: (String, String, String?, String) -> Unit, onOffers: () -> Unit) {
    val c = appContainer()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var grp by rememberSaveable { mutableStateOf<String?>(null) }
    var sub by rememberSaveable(grp) { mutableStateOf<String?>(null) }
    var q by rememberSaveable { mutableStateOf("") }
    var nearMe by rememberSaveable { mutableStateOf(false) }
    var offersOnly by rememberSaveable { mutableStateOf(false) }
    var loc by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var locMsg by remember { mutableStateOf<String?>(null) }
    var list by remember { mutableStateOf<List<DealsRepository.RChain>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun locate() {
        locMsg = "بنحدد مكانك…"
        loc = Where.now(ctx)
        locMsg = if (loc == null) "مقدرناش نحدد مكانك — شغّل الموقع (GPS) وجرب تاني" else null
        if (loc == null) nearMe = false
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) scope.launch { locate() } else { nearMe = false; locMsg = "من غير إذن الموقع مش هنقدر نجيبلك الأقرب ليك" }
    }
    fun toggleNear() {
        if (nearMe) { nearMe = false; return }
        nearMe = true
        if (Where.allowed(ctx)) scope.launch { locate() }
        else perm.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
    }

    val key = listOf(grp, sub, q, nearMe, offersOnly, loc).toString()
    LaunchedEffect(key) {
        if (q.isNotBlank()) delay(350)
        if (nearMe && loc == null) return@LaunchedEffect
        loading = true; error = null
        runCatching { c.deals.restaurantChains(if (nearMe) loc?.first else null, if (nearMe) loc?.second else null, grp, sub, q, offersOnly) }
            .onSuccess { list = it }.onFailure { error = "مقدرناش نجيب المطاعم، اتأكد من النت" }
        loading = false
    }

    Scaffold(topBar = {
        TopAppBar(expandedHeight = 50.dp, windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
            title = { Text("🍔 مطاعم مصر") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true,
                    placeholder = { Text("دوّر على مطعم… حضرموت، كشري، بيتزا") }, shape = RoundedCornerShape(24.dp))
            }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(nearMe, { toggleNear() }, label = { Text("📍 الأقرب ليا") }) }
                    item { FilterChip(offersOnly, { offersOnly = !offersOnly }, label = { Text("🔥 عليه عروض") }) }
                    item { AssistChip(onClick = onOffers, label = { Text("📣 عروض المطاعم") }) }
                }
            }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { FilterChip(grp == null, { grp = null }, label = { Text("كل الأكل") }) }
                    items(FOOD_GROUPS) { (g, _) ->
                        FilterChip(grp == g, { grp = if (grp == g) null else g }, label = { Text("${GROUP_EMOJI[g] ?: ""} $g") })
                    }
                }
            }
            FOOD_GROUPS.firstOrNull { it.first == grp }?.second?.takeIf { it.size > 1 }?.let { subs ->
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item { FilterChip(sub == null, { sub = null }, label = { Text("كل $grp") }) }
                        items(subs) { s -> FilterChip(sub == s, { sub = if (sub == s) null else s }, label = { Text(s) }) }
                    }
                }
            }
            locMsg?.let { m -> item { Text(m, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant) } }
            when {
                loading && list.isEmpty() -> item { Row(Modifier.fillMaxWidth().padding(32.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() } }
                error != null && list.isEmpty() -> item { Text(error!!, Modifier.padding(16.dp)) }
                list.isEmpty() -> item {
                    Text(if (nearMe) "مالقيناش مطاعم من النوع ده قريب منك" else "لسه بنجهّز دليل المطاعم أو مفيش نتايج — جرب كلمة تانية",
                        Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> items(list, key = { it.chain }) { r -> ChainRow(r) { onChain(r.chain, r.name, r.logo, r.grp) } }
            }
            item {
                Text("بيانات المطاعم من © OpenStreetMap contributors — العناوين والأرقام ممكن تكون اتغيرت، اتأكد قبل ما تروح.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ChainRow(r: DealsRepository.RChain, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RestLogo(r.logo, r.grp, 48)
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(r.sub ?: r.grp, if (r.branches > 1) "${r.branches} فرع" else null, kmText(r.km)?.let { "📍 $it" })
                    .joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (r.offers > 0) Text("🔥 ${r.offers} عرض", color = Color(0xFFFF5A7A), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
    }
}

/** the restaurant's logo on a white circle; the cuisine emoji while it loads or when there is none */
@Composable
fun RestLogo(url: String?, grp: String, size: Int) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFFE07B00), Color(0xFFF2A93B)))),
        contentAlignment = Alignment.Center) {
        Text(GROUP_EMOJI[grp] ?: "🍽️", style = if (size >= 64) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge)
        if (!url.isNullOrBlank()) coil.compose.SubcomposeAsyncImage(model = url, contentDescription = null,
            modifier = Modifier.fillMaxSize().background(Color.White).padding((size / 10).dp),
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            error = { Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFFE07B00), Color(0xFFF2A93B)))),
                contentAlignment = Alignment.Center) { Text(GROUP_EMOJI[grp] ?: "🍽️") } },
            loading = {})
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RestaurantChainScreen(chain: String, name: String, onBack: () -> Unit, logo: String? = null, grp: String? = null) {
    val c = appContainer()
    val ctx = LocalContext.current
    var loc by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var branches by remember { mutableStateOf<List<DealsRepository.RBranch>?>(null) }
    var info by remember { mutableStateOf<DealsRepository.RInfo?>(null) }
    var posts by remember { mutableStateOf<List<DealsRepository.TgPost>>(emptyList()) }
    var menu by remember { mutableStateOf<DealsRepository.RMenu?>(null) }
    var menuLoading by remember { mutableStateOf(true) }
    var menuSection by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(chain) {
        loc = Where.now(ctx)
        branches = runCatching { c.deals.restaurantBranches(chain, loc?.first, loc?.second) }.getOrDefault(emptyList())
    }
    LaunchedEffect(name) { info = runCatching { c.deals.restaurantInfo(name) }.getOrNull() }
    LaunchedEffect(name) { menu = runCatching { c.deals.restaurantMenu(name) }.getOrNull(); menuLoading = false }
    LaunchedEffect(name) { posts = runCatching { c.deals.crazyPosts(keywords = listOf(name)) }.getOrDefault(emptyList()) }
    fun dial(n: String) = runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + n.filter { it.isDigit() || it == '+' }))) }
    fun map(b: DealsRepository.RBranch) = runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${b.lat},${b.lon}?q=${b.lat},${b.lon}(${Uri.encode(b.name)})")))
    }

    Scaffold(topBar = {
        TopAppBar(expandedHeight = 50.dp, windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
            title = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RestLogo(info?.logo ?: logo, grp ?: "", 72)
                    Column {
                        Text(name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        branches?.let { b -> Text("${b.size} فرع" + (b.firstOrNull()?.km?.let { " · أقرب فرع ${kmText(it)}" } ?: ""),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            item {
                val hot = info?.hotline
                val firstPhone = branches?.firstOrNull { it.phone != null }?.phone ?: info?.phone
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    hot?.let { Button(onClick = { dial(it) }) { Text("📞 الخط الساخن $it") } }
                    if (hot == null && firstPhone != null) Button(onClick = { dial(firstPhone) }) { Text("📞 اتصل") }
                    branches?.firstOrNull()?.let { b -> OutlinedButton(onClick = { map(b) }) { Text(if (loc != null) "📍 أقرب فرع" else "📍 على الخريطة") } }
                }
            }
            // ── the menu: dishes and prices (read from a page on the web, source + date always shown)
            item { Text("🍽️ المنيو والأسعار", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            val m = menu
            when {
                menuLoading -> item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text("بندوّر على المنيو بالأسعار…", style = MaterialTheme.typography.bodySmall)
                    }
                }
                m == null || m.items.isEmpty() -> item {
                    Text("مالقيناش منيو بالأسعار للمطعم ده على النت — شوف اللينكات تحت أو كلّمهم.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> {
                    val sections = m.items.map { it.section.ifBlank { "أصناف" } }.distinct()
                    if (sections.size > 1) item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item { FilterChip(menuSection == null, { menuSection = null }, label = { Text("الكل (${m.items.size})") }) }
                            items(sections) { sct -> FilterChip(menuSection == sct, { menuSection = if (menuSection == sct) null else sct }, label = { Text(sct) }) }
                        }
                    }
                    val shown = m.items.filter { menuSection == null || it.section.ifBlank { "أصناف" } == menuSection }
                    shown.groupBy { it.section.ifBlank { "أصناف" } }.forEach { (sct, list) ->
                        item(key = "ms_$sct") { Text(sct, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
                        items(list.size, key = { i -> "mi_${sct}_$i" }) { i ->
                            val it = list[i]
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(it.name, style = MaterialTheme.typography.bodyMedium)
                                    if (it.note.isNotBlank()) Text(it.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(com.dealsmasr.app.core.Money.egp(it.price), fontWeight = FontWeight.Bold, color = Color(0xFFE9B949))
                            }
                        }
                    }
                    item {
                        val host = m.source?.let { Uri.parse(it).host?.removePrefix("www.") }
                        Text("الأسعار زي ما هي مكتوبة على ${host ?: "النت"}" +
                            (if (m.at > 0) " (اتقرت ${java.text.SimpleDateFormat("d/M", java.util.Locale("ar")).format(java.util.Date(m.at * 1000))})" else "") +
                            " — ممكن تكون اتغيرت، اتأكد من المطعم قبل ما تطلب.",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.then(if (m.source != null) Modifier.padding(top = 4.dp) else Modifier))
                        m.source?.let { src -> androidx.compose.material3.TextButton(onClick = { openUrl(ctx, src) }) { Text("افتح المصدر ←") } }
                    }
                }
            }
            val webOffers = info?.offers.orEmpty()
            if (posts.isNotEmpty() || webOffers.isNotEmpty()) {
                item { Text("🔥 عروض $name", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                items(webOffers.take(6), key = { "wo_" + it.second }) { (t, u, sn) ->
                    Surface(onClick = { openUrl(ctx, u) }, shape = RoundedCornerShape(12.dp), color = Color(0xFF2A1420), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text("🔥 $t", fontWeight = FontWeight.Bold, maxLines = 2, style = MaterialTheme.typography.bodyMedium)
                            if (sn.isNotBlank()) Text(sn, maxLines = 3, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(Uri.parse(u).host?.removePrefix("www.").orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
            if (posts.isNotEmpty()) {
                items(posts.take(6), key = { it.key }) { p ->
                    Surface(onClick = { p.url?.let { openUrl(ctx, it) } }, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()) {
                        Text(p.text.take(220), Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            info?.links?.takeIf { it.isNotEmpty() }?.let { links ->
                item { Text("🧾 المنيو والأسعار والعروض على النت", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                items(links.take(6), key = { it.second }) { (t, u, sn) ->
                    Surface(onClick = { openUrl(ctx, u) }, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(t, fontWeight = FontWeight.Bold, maxLines = 2, style = MaterialTheme.typography.bodyMedium)
                            Text(Uri.parse(u).host?.removePrefix("www.").orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            if (sn.isNotBlank()) Text(sn, maxLines = 2, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(4.dp))
                Text(if (loc != null) "🏪 الفروع (الأقرب ليك الأول)" else "🏪 الفروع", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            when (val bs = branches) {
                null -> item { CircularProgressIndicator() }
                else -> items(bs, key = { it.id }) { b ->
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(listOfNotNull(b.name, kmText(b.km)?.let { "📍 $it" }).joinToString(" · "), fontWeight = FontWeight.Bold)
                            (b.address ?: b.city)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            b.hours?.let { Text("🕒 $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                b.phone?.let { ph -> OutlinedButton(onClick = { dial(ph) }) { Text("📞 $ph") } }
                                OutlinedButton(onClick = { map(b) }) { Text("🗺️ الخريطة") }
                            }
                        }
                    }
                }
            }
        }
    }
}

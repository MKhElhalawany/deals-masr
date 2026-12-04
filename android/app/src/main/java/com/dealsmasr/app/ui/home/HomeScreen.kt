package com.dealsmasr.app.ui.home

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import com.dealsmasr.app.ui.theme.shine
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import com.dealsmasr.app.ui.i18n.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import com.dealsmasr.app.ui.appContainer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dealsmasr.app.core.DealMath
import com.dealsmasr.app.core.DealSort
import com.dealsmasr.app.core.DealTier
import com.dealsmasr.app.data.DealsRepository
import com.dealsmasr.app.data.SettingsStore
import com.dealsmasr.app.data.local.toDto
import com.dealsmasr.app.data.remote.DealDto
import com.dealsmasr.app.ui.appViewModel
import com.dealsmasr.app.ui.components.ErrorState
import com.dealsmasr.app.ui.components.MessageState
import com.dealsmasr.app.ui.components.ProductCard
import com.dealsmasr.app.ui.components.SectionHeader
import com.dealsmasr.app.ui.components.SkeletonCard
import com.dealsmasr.app.ui.components.relativeTime
import com.dealsmasr.app.ui.components.userMessage
import com.dealsmasr.app.ui.theme.tierColor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DealsState(
    val deals: List<DealDto> = emptyList(),
    val tiers: List<DealTier> = DealMath.DEFAULT_TIERS,
    val favoriteIds: Set<String> = emptySet(),
    val hasServer: Boolean = true,
    val lastRefresh: Long = 0,
    val loading: Boolean = false,
    val error: String? = null,
    val loaded: Boolean = false,
)

/** Shared by Home and Deals tabs: cached snapshot + background refresh. */
class DealsViewModel(private val repo: DealsRepository, private val settings: SettingsStore) : ViewModel() {
    private val ui = MutableStateFlow(Triple(false, null as String?, false))

    val state: StateFlow<DealsState> = combine(repo.cachedDeals, repo.favoriteIds, settings.settings, ui) { deals, favs, s, u ->
        DealsState(
            deals = deals.map { e -> e.toDto().copy(tier = DealMath.classify(e.discountPct, s.tiers)?.key) },
            tiers = s.tiers, favoriteIds = favs.toSet(), hasServer = s.hasServer, lastRefresh = s.lastRefresh,
            loading = u.first, error = u.second, loaded = u.third || deals.isNotEmpty(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DealsState(loading = true))

    fun refreshIfStale() = viewModelScope.launch {
        val s = settings.current()
        if (System.currentTimeMillis() - s.lastRefresh > 60_000) refresh()
    }

    fun refresh() = viewModelScope.launch {
        ui.value = Triple(true, null, ui.value.third)
        val r = runCatching { repo.refresh() }
        ui.value = Triple(false, r.exceptionOrNull()?.userMessage(), true)
    }

    fun toggleFavorite(d: DealDto) = viewModelScope.launch { repo.toggleFavorite(d, d.id in state.value.favoriteIds) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onSearch: () -> Unit,
    onOpenTier: (String?) -> Unit,
    onProduct: (String) -> Unit,
    onFavorites: () -> Unit,
    onSettings: () -> Unit,
    onMenu: () -> Unit,
    onCrazy: (Int) -> Unit = {},
    onCategory: (String) -> Unit = {},
) {
    val vm = appViewModel { DealsViewModel(it.deals, it.settings) }
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshIfStale() }
    val ctxU = androidx.compose.ui.platform.LocalContext.current
    var updateUrl by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { updateUrl = com.dealsmasr.app.core.UpdateCheck.newer(ctxU) }
    // first run: «بتهتم بإيه؟» → a personal «مختار ليك» from day one
    val app = com.dealsmasr.app.ui.appContainer()
    var askInterests by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { askInterests = !app.settings.onboarded() }
    if (askInterests) InterestsSheet { picked ->
        askInterests = false
        vm.viewModelScope.launch { if (picked.isNotEmpty()) app.interests.seed(picked); app.settings.setOnboarded() }
    }
    val container = com.dealsmasr.app.ui.appContainer()
    // computed once per data change (not on every redraw — sorting thousands of deals made scrolling heavy)
    val tierLists = remember(s.deals, s.tiers) {
        s.tiers.sortedByDescending { it.minPct }.mapNotNull { tier ->
            val range = DealMath.tierRange(tier.key, s.tiers) ?: return@mapNotNull null
            val list = DealMath.sort(s.deals.filter { it.discountPct >= range.first && (range.second == null || it.discountPct < range.second!!) },
                DealSort.DISCOUNT)
            if (list.isEmpty()) null else Triple(tier, list.take(15), list.size)
        }
    }
    val fresh = remember(s.deals) {
        val since = System.currentTimeMillis() / 1000 - 24 * 3600
        s.deals.filter { it.dealSince >= since }.sortedByDescending { it.dealSince }.take(20)
    }
    val freshCount = remember(s.deals) { val since = System.currentTimeMillis() / 1000 - 48 * 3600; s.deals.count { it.dealSince >= since } }
    val forYou by androidx.compose.runtime.produceState(emptyList<com.dealsmasr.app.data.remote.DealDto>(), s.deals) {
        value = runCatching { container.interests.recommend(s.deals, 15) }.getOrDefault(emptyList())
    }
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(expandedHeight = 50.dp, windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(androidx.compose.ui.res.painterResource(com.dealsmasr.app.R.drawable.ic_launcher_foreground), null,
                            tint = androidx.compose.ui.graphics.Color.Unspecified, modifier = Modifier.size(40.dp))
                        Text("لُقطة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.secondary.takeIf { androidx.compose.foundation.isSystemInDarkTheme() } ?: MaterialTheme.colorScheme.primary)
                    }
                },
                navigationIcon = { IconButton(onClick = onMenu) { Icon(Icons.Outlined.Menu, "الأقسام") } },
                actions = {
                    IconButton(onClick = onFavorites) { Icon(Icons.Outlined.FavoriteBorder, "المفضلة") }
                    IconButton(onClick = onSettings) { Icon(Icons.Outlined.Settings, "الإعدادات") }
                },
            )
        },
    ) { pad ->
        PullToRefreshBox(isRefreshing = s.loading, onRefresh = { vm.refresh() }, modifier = Modifier.padding(pad).fillMaxSize()) {
            val list = androidx.compose.foundation.lazy.rememberLazyListState()
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            LazyColumn(state = list, contentPadding = PaddingValues(bottom = 24.dp)) {
                item(key = "hero") {
                    // signature header: drifting violet / gold light behind a greeting and the search
                    Box {
                        com.dealsmasr.app.ui.theme.AuroraBackground(Modifier.matchParentSize())
                        Column(Modifier.padding(top = 6.dp)) {
                            val hour = remember { java.time.LocalTime.now().hour }
                            Text(if (hour < 12) "صباح العروض ☀️" else if (hour < 18) "عروض العصرية 🔥" else "مساء الخصومات 🌙",
                                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black,
                                modifier = Modifier.padding(horizontal = 18.dp))
                            Text("بنجمعلك أكبر الخصومات الحقيقية في مصر لحظة بلحظة", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 18.dp))
                            SearchEntry(onSearch)
                        }
                    }
                }
                updateUrl?.let { u ->
                    item(key = "update") {
                        val upd by com.dealsmasr.app.core.SelfUpdate.state.collectAsStateWithLifecycle()
                        val scopeU = androidx.compose.runtime.rememberCoroutineScope()
                        androidx.compose.material3.Surface(onClick = { scopeU.launch { com.dealsmasr.app.core.SelfUpdate.start(ctxU, u) } },
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), color = Color(0xFF2A2350),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("🚀", style = MaterialTheme.typography.headlineSmall)
                                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                    Text("نسخة جديدة من لُقطة", color = Color.White, fontWeight = FontWeight.Bold)
                                    val sub = when (val st = upd) {
                                        is com.dealsmasr.app.core.SelfUpdate.State.Downloading ->
                                            (if (st.small) "بيحمّل التعديلات بس" else "بيتحمّل") + (if (st.mb > 0) " (%.1f ميجا)".format(st.mb) else "") + "… ${st.pct}%"
                                        is com.dealsmasr.app.core.SelfUpdate.State.Preparing -> "بيجهّز النسخة الجديدة… ${st.pct}%"
                                        com.dealsmasr.app.core.SelfUpdate.State.Installing -> "بيتثبّت… وافق على رسالة أندرويد"
                                        is com.dealsmasr.app.core.SelfUpdate.State.Failed -> st.msg
                                        else -> "فيها مميزات وتصليحات — دوس وهيتحدّث لوحده"
                                    }
                                    Text(sub, color = Color(0xFFCFC9FF), style = MaterialTheme.typography.bodySmall)
                                    when (val st = upd) { is com.dealsmasr.app.core.SelfUpdate.State.Downloading -> st.pct
                                        is com.dealsmasr.app.core.SelfUpdate.State.Preparing -> st.pct; else -> null }?.let { pct ->
                                        androidx.compose.material3.LinearProgressIndicator(progress = { pct / 100f },
                                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp), color = Color(0xFFE9B949))
                                    }
                                }
                                Text(if (upd is com.dealsmasr.app.core.SelfUpdate.State.Downloading || upd is com.dealsmasr.app.core.SelfUpdate.State.Preparing || upd is com.dealsmasr.app.core.SelfUpdate.State.Installing) "…" else "حدّث",
                                    color = Color(0xFFE9B949), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                item(key = "tiles") {
                    QuickTiles(
                        onTier = onOpenTier,
                        onFresh = { onOpenTier(com.dealsmasr.app.ui.deals.NEW_TAB) },
                        onCrazy = onCrazy,
                    )
                }
                when {
                    s.deals.isEmpty() && s.error != null -> item { ErrorState(s.error!!, { vm.refresh() }) }
                    s.deals.isEmpty() && !s.loaded -> item {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            repeat(2) { SkeletonCard(Modifier.weight(1f)) }
                        }
                    }
                    s.deals.isEmpty() -> item {
                        MessageState(Icons.Outlined.LocalOffer, "لا توجد عروض موثقة حالياً",
                            "سيرفرنا بيتابع أمازون ونون وتاون تيم 24 ساعة، والعروض بتظهر هنا أول بأول. اسحب للتحديث.")
                    }
                    else -> {
                        item {
                            Text("آخر تحديث ${relativeTime(s.lastRefresh / 1000)} · ${s.deals.size} عرض",
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp))
                        }
                        if (fresh.isNotEmpty()) {
                            item(key = "h_fresh") {
                                FreshBanner(freshCount) { onOpenTier(com.dealsmasr.app.ui.deals.NEW_TAB) }
                            }
                            item(key = "r_fresh") {
                                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(fresh, key = { "fr_" + it.id }) { d ->
                                        ProductCard(d, d.id in s.favoriteIds, { vm.toggleFavorite(d) }, { onProduct(d.id) }, Modifier.width(160.dp))
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                        // Highest tiers first: Mega → Super → Hot are the most prominent.
                        tierLists.forEach { (tier, list, total) ->
                            val prominent = tier.minPct >= 30
                            item(key = "h_${tier.key}") {
                                if (prominent) TierBanner(tier, total) { onOpenTier(tier.key) }
                                else SectionHeader(tier.labelAr, "عرض الكل", { onOpenTier(tier.key) })
                            }
                            item(key = "r_${tier.key}") {
                                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(list, key = { it.id }) { d ->
                                        ProductCard(d, d.id in s.favoriteIds, { vm.toggleFavorite(d) }, { onProduct(d.id) },
                                            Modifier.width(if (prominent) 190.dp else 160.dp))
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                        if (forYou.isNotEmpty()) {
                            item(key = "h_foryou") { SectionHeader("✨ مختار ليك") }
                            item(key = "r_foryou") {
                                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(forYou, key = { "fy_" + it.id }) { d ->
                                        ProductCard(d, d.id in s.favoriteIds, { vm.toggleFavorite(d) }, { onProduct(d.id) }, Modifier.width(160.dp))
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchEntry(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Search, null)
            Spacer(Modifier.width(10.dp))
            Text("ابحث عن أي منتج… قلاية، سماعة، iPhone", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CrazyGrid(onOpen: (Int) -> Unit) {
    val tiles = listOf(
        Triple("⚡ عروض", "خصومات طرش أول بأول", listOf(Color(0xFFB3123A), Color(0xFFE4572E))) to 0,
        Triple("🍔 مطاعم وخروجات", "أكل وكافيهات وخروجات", listOf(Color(0xFFE07B00), Color(0xFFF2A93B))) to 3,
        Triple("🎟️ كوبونات", "أكواد خصم جاهزة", listOf(Color(0xFF0F7B5F), Color(0xFF2BAE87))) to 1,
        Triple("🎁 واحدة + واحدة هدية", "اشتري واحد والتاني عليهم", listOf(Color(0xFF5B2A86), Color(0xFF8E4FC4))) to 2,
    )
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (t, f) ->
                    Box(Modifier.weight(1f).height(86.dp).clip(RoundedCornerShape(18.dp)).background(Brush.horizontalGradient(t.third))
                        .clickable { onOpen(f) }.shine(4200 + f * 500, 0.16f).padding(12.dp)) {
                        Column {
                            Text(t.first, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1)
                            Text(t.second, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.9f), maxLines = 2)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FreshBanner(count: Int, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .background(Brush.horizontalGradient(listOf(Color(0xFF4F46E5), Color(0xFF7B61FF))), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .shine(3600, 0.18f)
            .padding(16.dp),
    ) {
        Column {
            Text("🆕 نزل حالاً", style = MaterialTheme.typography.titleLarge, color = Color.White)
            Text("أحدث الخصومات بالترتيب · $count عرض · عرض الكل ←", style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.9f))
        }
    }
}

@Composable
private fun TierBanner(tier: DealTier, count: Int, onClick: () -> Unit) {
    val c = tierColor(tier.key)
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .background(Brush.horizontalGradient(listOf(c, c.copy(alpha = 0.75f))), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .shine(3600, 0.18f)
            .padding(16.dp),
    ) {
        Column {
            Text(tier.labelAr, style = MaterialTheme.typography.titleLarge, color = Color.White)
            Text("خصم ${tier.minPct.toInt()}% أو أكثر · $count عرض · عرض الكل ←", style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.9f))
        }
    }
}

/**
 * The colourful entrance (first thing on the screen): every kind of deal one tap away.
 * Mega · Super · just dropped · the Telegram groups' deals · restaurants · coupons · buy-one-get-one.
 */
@Composable
private fun QuickTiles(onTier: (String?) -> Unit, onFresh: () -> Unit, onCrazy: (Int) -> Unit) {
    data class T(val title: String, val sub: String, val colors: List<Color>, val go: () -> Unit)
    val tiles = listOf(
        T("💎 ميجا ديلز", "خصم 70% وأكتر", listOf(Color(0xFFB8860B), Color(0xFFE9B949))) { onTier("mega") },
        T("⭐ سوبر ديلز", "خصم 50% وأكتر", listOf(Color(0xFFAD1457), Color(0xFFE0457B))) { onTier("super") },
        T("🆕 نزل حالاً", "أحدث الخصومات", listOf(Color(0xFF4F46E5), Color(0xFF7B61FF))) { onFresh() },
        T("📣 عروض مجمعة", "من جروبات العروض أول بأول", listOf(Color(0xFFB3123A), Color(0xFFE4572E))) { onCrazy(0) },
        T("🍔 عروض المطاعم", "من المواقع الرسمية للمطاعم", listOf(Color(0xFFE07B00), Color(0xFFF2A93B))) { onCrazy(3) },
        T("🎟️ كوبونات", "أكواد خصم جاهزة", listOf(Color(0xFF0F7B5F), Color(0xFF2BAE87))) { onCrazy(1) },
        T("🎁 هدايا مع الشراء", "1+1 · 2+1 وكل عروض الهدية", listOf(Color(0xFF5B2A86), Color(0xFF8E4FC4))) { onCrazy(2) },
    )
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tiles.chunked(2).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEachIndexed { i, t ->
                    Box(Modifier.weight(1f).height(82.dp).clip(RoundedCornerShape(18.dp))
                        .background(Brush.horizontalGradient(t.colors)).clickable { t.go() }
                        .shine(4000 + (r * 2 + i) * 450, 0.16f).padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Column {
                            Text(t.title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1)
                            Text(t.sub, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.9f), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}


@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun InterestsSheet(onDone: (List<String>) -> Unit) {
    val picked = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    val emoji = mapOf("ملابس" to "👕", "إلكترونيات" to "📱", "أجهزة منزلية" to "🧺", "البيت والمطبخ" to "🍳", "جمال وعناية" to "💄",
        "صحة ورياضة" to "🏋️", "أطفال ولعب" to "🧸", "سوبرماركت" to "🛒", "عربيات" to "🚗", "كتب ومكتبة" to "📚", "حيوانات أليفة" to "🐾")
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = { onDone(picked.toList()) }) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("أهلاً بيك في لُقطة ⚡", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("بتهتم بإيه؟ اختار كام حاجة ونجهزلك «مختار ليك» على ذوقك.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                com.dealsmasr.app.ui.browse.CATEGORY_MENU.forEach { (main, _) ->
                    androidx.compose.material3.FilterChip(main in picked, { if (main in picked) picked.remove(main) else picked.add(main) },
                        label = { Text("${emoji[main] ?: "✨"} $main") })
                }
            }
            androidx.compose.material3.Button(onClick = { onDone(picked.toList()) }, Modifier.fillMaxWidth().height(50.dp)) {
                Text(if (picked.isEmpty()) "تخطي" else "يلا بينا (${picked.size})")
            }
        }
    }
}

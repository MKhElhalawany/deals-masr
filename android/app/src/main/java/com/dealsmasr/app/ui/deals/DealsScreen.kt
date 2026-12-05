package com.dealsmasr.app.ui.deals

import androidx.compose.foundation.layout.size
import kotlinx.coroutines.launch
import androidx.compose.material.icons.outlined.Add
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import com.dealsmasr.app.ui.i18n.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dealsmasr.app.core.DealMath
import com.dealsmasr.app.core.DealSort
import com.dealsmasr.app.ui.appViewModel
import com.dealsmasr.app.ui.components.ErrorState
import com.dealsmasr.app.ui.components.MessageState
import com.dealsmasr.app.ui.components.ProductCard
import com.dealsmasr.app.ui.components.SkeletonCard
import com.dealsmasr.app.ui.home.DealsViewModel
import com.dealsmasr.app.ui.theme.tierColor

val STORES = listOf("amazon" to "أمازون", "noon" to "نون", "townteam" to "تاون تيم", "jumia" to "جوميا")

/** pseudo tab: every deal that dropped in the last 48 h, newest first */
const val NEW_TAB = "new"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DealsScreen(initialTier: String?, onCrazy: () -> Unit = {}, onProduct: (String) -> Unit, onSettings: () -> Unit, onMenu: () -> Unit = {}) {
    val vm = appViewModel { DealsViewModel(it.deals, it.settings) }
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshIfStale() }

    val tabs = remember(s.tiers) { listOf<String?>(null, NEW_TAB) + s.tiers.sortedByDescending { it.minPct }.map { it.key } }
    var tier by rememberSaveable(initialTier) { mutableStateOf(initialTier) }
    var sort by rememberSaveable { mutableStateOf(DealSort.DISCOUNT) }
    var stores by rememberSaveable { mutableStateOf(setOf<String>()) }
    var sortMenu by remember { mutableStateOf(false) }

    var cat by rememberSaveable { mutableStateOf<String?>(null) }
    var sub by rememberSaveable(cat) { mutableStateOf<String?>(null) }
    val hide = com.dealsmasr.app.ui.components.rememberHideOnScroll()
    val shown = remember(s.deals, tier, sort, stores, s.tiers, cat, sub) {
        val isNew = tier == NEW_TAB
        val since = System.currentTimeMillis() / 1000 - 48 * 3600
        val range = if (isNew) null else tier?.let { DealMath.tierRange(it, s.tiers) }
        DealMath.sort(
            s.deals.filter { d ->
                (stores.isEmpty() || d.marketplace in stores) &&
                    (cat == null || d.category?.startsWith("$cat/") == true) && (sub == null || d.category == "$cat/$sub") &&
                    (!isNew || d.dealSince >= since) &&
                    (range == null || (d.discountPct >= range.first && (range.second == null || d.discountPct < range.second!!)))
            },
            if (isNew) DealSort.NEWEST else sort,   // «نزل حالاً» = newest first, always
        )
    }

    // past the phone's copy: next pages straight from the server, same filters
    val more = remember(tier, sort, stores, cat, sub) { androidx.compose.runtime.mutableStateListOf<com.dealsmasr.app.data.remote.DealDto>() }
    var moreEnd by remember(tier, sort, stores, cat, sub) { mutableStateOf(false) }
    var moreBusy by remember(tier, sort, stores, cat, sub) { mutableStateOf(false) }
    var morePage by remember(tier, sort, stores, cat, sub) { androidx.compose.runtime.mutableIntStateOf(0) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val all = remember(shown, more.size) {
        val ids = shown.mapTo(HashSet()) { it.id }
        shown + more.filter { it.id !in ids }
    }
    fun loadMore() {
        if (moreBusy || moreEnd) return
        moreBusy = true
        val isNew = tier == NEW_TAB
        val range = if (isNew) null else tier?.let { DealMath.tierRange(it, s.tiers) }
        scope.launch {
            runCatching {
                vm.repo.pageDeals(stores, cat, sub, range?.first, range?.second,
                    if (isNew) System.currentTimeMillis() / 1000 - 48 * 3600 else null,
                    if (isNew) DealSort.NEWEST else sort, morePage * 60)
            }.onSuccess { page ->
                morePage++
                more += page.map { it.copy(tier = DealMath.classify(it.discountPct, s.tiers)?.key) }
                if (page.size < 60) moreEnd = true
            }
            moreBusy = false
        }
    }

    var shareDeal by remember { mutableStateOf(false) }
    if (shareDeal) com.dealsmasr.app.ui.components.ShareDealDialog { shareDeal = false }
    Scaffold(topBar = {
        TopAppBar(expandedHeight = 50.dp, windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
            title = { Text("العروض") },
            navigationIcon = { IconButton(onClick = onMenu) { Icon(androidx.compose.material.icons.Icons.Outlined.Menu, "الأقسام") } },
            actions = {
                IconButton(onClick = { shareDeal = true }) { Icon(androidx.compose.material.icons.Icons.Outlined.Add, "شاركنا عرض") }
                Box {
                    IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Outlined.Sort, "ترتيب") }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        DealSort.entries.forEach { o ->
                            DropdownMenuItem(
                                text = { Text((if (o == sort) "✓ " else "") + o.labelAr) },
                                onClick = { sort = o; sortMenu = false },
                            )
                        }
                    }
                }
            },
        )
    }) { pad ->
        var headerH by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        val headerDp = with(androidx.compose.ui.platform.LocalDensity.current) { headerH.toDp() }
        Box(Modifier.padding(pad).nestedScroll(hide.connection)) {
          // header slides up over the list (only moved, never re-measured — smooth); the stores row stays visible
          Column(Modifier.fillMaxWidth().zIndex(1f).onSizeChanged { headerH = it.height }
              .graphicsLayer { translationY = hide.offset }.background(MaterialTheme.colorScheme.background)) {
          Column(Modifier.onSizeChanged { hide.range = it.height.toFloat() }) {
            val idx = tabs.indexOf(tier).coerceAtLeast(0)
            ScrollableTabRow(selectedTabIndex = idx, edgePadding = 12.dp) {
                tabs.forEach { key ->
                    val t = s.tiers.firstOrNull { it.key == key }
                    Tab(selected = key == tier, onClick = { tier = key },
                        text = {
                            Text(t?.labelAr ?: if (key == NEW_TAB) "🆕 نزل حالاً" else "الكل", color = if (key == tier && t != null) tierColor(key) else MaterialTheme.colorScheme.onSurface)
                        })
                }
                // Telegram-channel deals sit with the other deal types (opens its own page)
                Tab(selected = false, onClick = onCrazy, text = {
                    Text("📣 عروض مجمعة", color = androidx.compose.ui.graphics.Color(0xFFFF5A7A), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                })
            }
            com.dealsmasr.app.ui.browse.CategoryChips(com.dealsmasr.app.ui.browse.CATEGORY_MENU.map { it.first }, cat, { cat = it }, "كل الأقسام")
            // inside a department: its sections (رجالي / حريمي / أطفال… — موبايلات / لابتوب…) like the home screen
            cat?.let { c -> com.dealsmasr.app.ui.browse.CATEGORY_MENU.firstOrNull { it.first == c }?.second }?.let { subs ->
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { FilterChip(selected = sub == null, onClick = { sub = null }, label = { Text("كل $cat") }) }
                    items(subs) { x ->
                        FilterChip(selected = sub == x, onClick = { sub = if (sub == x) null else x },
                            leadingIcon = { Text(com.dealsmasr.app.ui.browse.SUB_EMOJI[x] ?: "") }, label = { Text(x) })
                    }
                }
            }
          }
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(selected = stores.isEmpty(), onClick = { stores = emptySet() }, label = { Text("كل المتاجر") }) }
                items(STORES) { (id, name) ->
                    FilterChip(selected = id in stores, onClick = { stores = if (id in stores) stores - id else stores + id },
                        label = { Text(name) })
                }
            }
          }
            PullToRefreshBox(isRefreshing = s.loading, onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize()) {
                when {
                    s.deals.isEmpty() && s.error != null -> Box(Modifier.padding(top = headerDp)) { ErrorState(s.error!!, { vm.refresh() }) }
                    s.deals.isEmpty() && !s.loaded -> Box(Modifier.padding(top = headerDp)) { SkeletonGrid() }
                    all.isEmpty() && !moreEnd -> Box(Modifier.padding(top = headerDp)) {
                        LaunchedEffect(tier, sort, stores, cat, sub) { loadMore() }
                        SkeletonGrid()
                    }
                    all.isEmpty() -> Box(Modifier.padding(top = headerDp)) { MessageState(Icons.Outlined.LocalOffer, "لا توجد عروض في هذا القسم الآن",
                        "جرّب قسم أو متجر تاني") }
                    else -> LazyVerticalGrid(
                        columns = GridCells.Adaptive(160.dp),
                        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = headerDp + 4.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text("${all.size}${if (moreEnd) "" else "+"} عرض · ${if (tier == NEW_TAB) "الأحدث" else sort.labelAr}", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(all, key = { it.id }) { d ->
                            ProductCard(d, d.id in s.favoriteIds, { vm.toggleFavorite(d) }, { onProduct(d.id) })
                        }
                        if (!moreEnd) item(span = { GridItemSpan(maxLineSpan) }) {
                            LaunchedEffect(all.size) { loadMore() }   // reached the end → next page from the server
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                                androidx.compose.material3.CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SkeletonGrid() {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { repeat(2) { SkeletonCard(Modifier.weight(1f)) } }
        }
    }
}

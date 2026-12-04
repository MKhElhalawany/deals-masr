package com.dealsmasr.app.ui.search

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import com.dealsmasr.app.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.dealsmasr.app.core.DealMath
import com.dealsmasr.app.core.DealSort
import com.dealsmasr.app.data.DealsRepository
import com.dealsmasr.app.data.SearchFilters
import com.dealsmasr.app.data.remote.DealDto
import com.dealsmasr.app.ui.appViewModel
import com.dealsmasr.app.ui.components.ErrorState
import com.dealsmasr.app.ui.components.MessageState
import com.dealsmasr.app.ui.components.ProductCard
import com.dealsmasr.app.ui.components.userMessage
import com.dealsmasr.app.ui.deals.STORES
import com.dealsmasr.app.ui.deals.SkeletonGrid
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchState(
    val query: String = "",
    val filters: SearchFilters = SearchFilters(),
    val sort: DealSort = DealSort.DISCOUNT,
    val results: List<DealDto> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val categories: List<String> = emptyList(),
    val unavailableStores: List<String> = emptyList(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val searched: Boolean = false,
    /** the server is still checking the stores live for this query (results can still arrive) */
    val checkingStores: Boolean = false,
)

class SearchViewModel(private val repo: DealsRepository) : ViewModel() {
    private val _state = MutableStateFlow(SearchState())
    val state: StateFlow<SearchState> = _state.asStateFlow()
    val favoriteIds = repo.favoriteIds.map { it.toSet() }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
    private var job: Job? = null

    fun setQuery(q: String) = _state.update { it.copy(query = q) }
    fun setFilters(f: SearchFilters) { _state.update { it.copy(filters = f) }; if (_state.value.searched) search() }
    fun setSort(s: DealSort) { _state.update { it.copy(sort = s) }; if (_state.value.searched) search() }
    fun clearFilters() = setFilters(SearchFilters())

    fun search() {
        val s = _state.value
        if (s.query.isBlank()) return
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null, searched = true, checkingStores = false) }
            var live = false
            runCatching { repo.searchApi(s.query, s.filters, s.sort.apiKey, 1, askServer = true) }
                .onSuccess { r ->
                    live = r.live
                    _state.update {
                        it.copy(loading = false, results = r.page.items, total = r.page.total, page = 1, checkingStores = r.live,
                            categories = (it.categories + r.page.categories).distinct(), unavailableStores = emptyList())
                    }
                }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.userMessage()) } }
            if (!live) return@launch
            // the server is checking the stores live — pick up new results as they land (a few seconds)
            for (wait in listOf(4_000L, 5_000L, 7_000L, 10_000L)) {
                kotlinx.coroutines.delay(wait)
                runCatching { repo.searchApi(s.query, s.filters, s.sort.apiKey, 1, askServer = false) }.onSuccess { r ->
                    _state.update { if (r.page.items.size >= it.results.size) it.copy(results = r.page.items, total = r.page.total) else it }
                }
            }
            _state.update { it.copy(checkingStores = false) }
        }
    }

    fun loadMore() {
        val s = _state.value
        if (s.loadingMore || s.results.size >= s.total) return
        viewModelScope.launch {
            _state.update { it.copy(loadingMore = true) }
            runCatching { repo.search(s.query, s.filters, s.sort.apiKey, s.page + 1) }
                .onSuccess { p ->
                    _state.update {
                        val merged = (it.results + p.items).distinctBy { d -> d.id }
                        // Server pages carry the real total; local pages report "+1" while more pages exist.
                        val total = if (p.items.isEmpty()) merged.size else maxOf(it.total, merged.size + if (p.total > p.items.size) 1 else 0)
                        it.copy(loadingMore = false, results = merged, page = p.page, total = total)
                    }
                }
                .onFailure { _state.update { s2 -> s2.copy(loadingMore = false, total = s2.results.size) } }
        }
    }

    fun toggleFavorite(d: DealDto) = viewModelScope.launch { repo.toggleFavorite(d, d.id in favoriteIds.value) }

    suspend fun repoImageSearch(ctx: android.content.Context, uri: android.net.Uri) = repo.imageSearch(ctx, uri)
    suspend fun repoImagePrices(q: String, img: String?) = repo.imagePrices(q, img)

    fun createAlert(query: String, minDiscount: Int, maxPrice: Double? = null) = viewModelScope.launch {
        repo.addAlert(query, minDiscount, _state.value.filters.stores, maxPrice ?: _state.value.filters.maxPrice)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(initialQuery: String?, onProduct: (String) -> Unit, onShein: (String) -> Unit = {}) {
    val vm = appViewModel { SearchViewModel(it.deals) }
    val s by vm.state.collectAsStateWithLifecycle()
    val favs by vm.favoriteIds.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    var showFilters by remember { mutableStateOf(false) }
    var showAlert by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!initialQuery.isNullOrBlank() && !s.searched) { vm.setQuery(initialQuery); vm.search() }
        else if (!s.searched) runCatching { focus.requestFocus() }
    }

    // 🎤 voice search: Android's own speech recognition (Egyptian Arabic), no extra permission
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { said ->
            vm.setQuery(said); keyboard?.hide(); vm.search()
        }
    }
    val ctxV = androidx.compose.ui.platform.LocalContext.current
    // 📷 search by photo: pick a picture (gallery or camera roll, no permission) → the AI names the product → normal search
    val scopeP = androidx.compose.runtime.rememberCoroutineScope()
    var photo by remember { mutableStateOf<PhotoSearch?>(null) }
    val photoQuery = photo?.query
    var photoJob by remember { mutableStateOf<Job?>(null) }
    val pickPhoto = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            photoJob?.cancel()
            keyboard?.hide()
            photo = PhotoSearch(uri)
            photoJob = scopeP.launch {
                val r = runCatching { vm.repoImageSearch(ctxV, uri) }
                    .getOrElse { com.dealsmasr.app.data.DealsRepository.PhotoResult(null, null, "مقدرناش نوصل للسيرفر، جرّب تاني", null) }
                val q = r.query
                if (q == null) { photo = photo?.copy(step = PhotoStep.FAILED, error = r.error ?: "مقدرناش نفهم الصورة"); return@launch }
                photo = photo?.copy(step = PhotoStep.PRICES, what = r.what, query = q)
                vm.setQuery(q); vm.search()   // our stores' deals, in parallel with Google's prices
                val prices = runCatching { vm.repoImagePrices(q, r.img) }.getOrDefault(emptyList())
                photo = photo?.copy(step = PhotoStep.DONE, prices = prices)
            }
        }
    }
    Scaffold { pad ->
        Column(Modifier.padding(pad)) {
            OutlinedTextField(
                value = s.query,
                onValueChange = { v -> vm.setQuery(v); if (photo != null && v != photo?.query) { photoJob?.cancel(); photo = null } },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).focusRequester(focus),
                placeholder = { Text("مثال: Air Fryer أو قلاية هوائية") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = {
                    Row {
                        if (s.query.isNotEmpty()) IconButton(onClick = { vm.setQuery(""); photoJob?.cancel(); photo = null }) { Icon(Icons.Outlined.Clear, "مسح") }
                        if (s.query.isEmpty()) IconButton(onClick = {
                            pickPhoto.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }) { Icon(Icons.Outlined.PhotoCamera, "ابحث بصورة", tint = MaterialTheme.colorScheme.primary) }
                        if (s.query.isEmpty()) IconButton(onClick = {
                            val i = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
                                .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "قول اسم المنتج…")
                            runCatching { voice.launch(i) }.onFailure {
                                android.widget.Toast.makeText(ctxV, "البحث بالصوت مش متاح على الموبايل ده", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }) { Icon(Icons.Outlined.Mic, "ابحث بصوتك", tint = MaterialTheme.colorScheme.primary) }
                        IconButton(onClick = { showFilters = true }) { Icon(Icons.Outlined.FilterList, "فلاتر") }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); vm.search() }),
            )
            photo?.let { ph -> PhotoSearchCard(ph, onClose = { photoJob?.cancel(); photo = null },
                onRetry = { pickPhoto.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                onOpen = { com.dealsmasr.app.ui.product.openUrl(ctxV, it) }) }
            photoQuery?.takeIf { photo?.step == PhotoStep.DONE }?.let { pq ->
                androidx.compose.material3.OutlinedButton(onClick = {
                    onShein("https://ar.shein.com/pdsearch/" + android.net.Uri.encode(pq) + "/")
                }, modifier = Modifier.padding(horizontal = 12.dp)) { Text("🛍️ دوّر على حاجة زيها في شي إن") }
            }
            // one compact row instead of three: store · discount · sort (each opens a small list)
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    val st = s.filters.stores
                    MenuChip(if (st.isEmpty()) "🏬 كل المتاجر" else "🏬 " + STORES.filter { it.first in st }.joinToString("، ") { it.second }, st.isNotEmpty()) { close ->
                        androidx.compose.material3.DropdownMenuItem({ Text("كل المتاجر") }, { vm.setFilters(s.filters.copy(stores = emptySet())); close() })
                        STORES.forEach { (id, name) ->
                            androidx.compose.material3.DropdownMenuItem({ Text((if (id in st) "✓ " else "") + name) },
                                { vm.setFilters(s.filters.copy(stores = if (id in st) st - id else st + id)) })
                        }
                    }
                }
                item {
                    val cur = s.filters.minDiscount ?: 0
                    MenuChip(if (cur == 0) "٪ أي خصم" else "٪ +$cur%", cur > 0) { close ->
                        DealMath.MIN_DISCOUNT_OPTIONS.forEach { pct ->
                            androidx.compose.material3.DropdownMenuItem({ Text(if (pct == 0) "أي خصم" else "+$pct%") },
                                { vm.setFilters(s.filters.copy(minDiscount = pct.takeIf { it > 0 })); close() })
                        }
                    }
                }
                item {
                    MenuChip("↕ " + s.sort.labelAr, false) { close ->
                        DealSort.entries.forEach { o -> androidx.compose.material3.DropdownMenuItem({ Text(o.labelAr) }, { vm.setSort(o); close() }) }
                    }
                }
                if (s.filters != SearchFilters()) item {
                    AssistChip(onClick = vm::clearFilters, label = { Text("مسح") }, leadingIcon = { Icon(Icons.Outlined.Clear, null) })
                }
            }

            when {
                s.loading -> SkeletonGrid()
                s.error != null -> ErrorState(s.error!!, vm::search)
                !s.searched -> Column {
                    TrendingSearches { q -> vm.setQuery(q); keyboard?.hide(); vm.search() }
                    MessageState(Icons.Outlined.Search, "ابحث في كل المتاجر مرة واحدة",
                        "اكتب اسم المنتج، أو قوله بصوتك، أو صوّره")
                }
                s.results.isEmpty() && s.checkingStores -> SkeletonGrid()
                s.results.isEmpty() -> MessageState(Icons.Outlined.SearchOff, "مفيش عروض على «${s.query.trim()}» دلوقتي",
                    "أول ما ينزل عليه خصم في أي متجر هنبلغك فوراً.",
                    "ابلغني أول ما يتوفر", { showAlert = true })
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(160.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column {
                            unavailableNote(s.unavailableStores)?.let {
                                Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                            }
                            Row {
                                Text("${s.total} نتيجة", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                                TextButton(onClick = { showAlert = true }) {
                                    Icon(Icons.Outlined.NotificationsActive, null); Text(" نبّهني")
                                }
                            }
                        }
                    }
                    items(s.results, key = { it.id }) { d ->
                        ProductCard(d, d.id in favs, { vm.toggleFavorite(d) }, { onProduct(d.id) })
                    }
                    if (s.results.size < s.total) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            OutlinedButton(onClick = vm::loadMore, enabled = !s.loadingMore) {
                                Text(if (s.loadingMore) "جاري التحميل…" else "تحميل المزيد")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFilters) {
        ModalBottomSheet(onDismissRequest = { showFilters = false }) {
            FiltersSheet(s, onApply = { vm.setFilters(it); showFilters = false; if (!s.searched) vm.search() })
        }
    }
    if (showAlert) {
        AlertDialogContent(s.query, s.filters.minDiscount ?: 30, onDismiss = { showAlert = false }) { q, pct, mp ->
            vm.createAlert(q, pct, mp); showAlert = false
        }
    }
}

private fun unavailableNote(ids: List<String>): String? {
    if (ids.isEmpty()) return null
    val names = ids.mapNotNull { id -> STORES.firstOrNull { it.first == id }?.second }
    return "تنبيه: ${names.joinToString("، ")} غير متصل بمصدر بيانات حالياً"
}

@Composable
private fun ActiveFiltersRow(s: SearchState, onClear: () -> Unit, onSort: (DealSort) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(DealSort.entries) { o ->
            FilterChip(selected = s.sort == o, onClick = { onSort(o) }, label = { Text(o.labelAr) })
        }
        val f = s.filters
        if (f != SearchFilters()) {
            item { AssistChip(onClick = onClear, label = { Text("مسح الفلاتر") }, leadingIcon = { Icon(Icons.Outlined.Clear, null) }) }
        }
    }
}

@Composable
private fun FiltersSheet(s: SearchState, onApply: (SearchFilters) -> Unit) {
    var minP by remember { mutableStateOf(s.filters.minPrice?.toInt()?.toString().orEmpty()) }
    var maxP by remember { mutableStateOf(s.filters.maxPrice?.toInt()?.toString().orEmpty()) }
    var cat by remember { mutableStateOf(s.filters.category) }
    Column(Modifier.padding(16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("فلاتر البحث", style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(minP, { minP = it.filter(Char::isDigit) }, label = { Text("أقل سعر (ج.م)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            OutlinedTextField(maxP, { maxP = it.filter(Char::isDigit) }, label = { Text("أعلى سعر (ج.م)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
        }
        if (s.categories.isNotEmpty()) {
            Text("القسم", style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(selected = cat == null, onClick = { cat = null }, label = { Text("الكل") }) }
                items(s.categories) { c -> FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c) }) }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
                onApply(s.filters.copy(minPrice = minP.toDoubleOrNull(), maxPrice = maxP.toDoubleOrNull(), category = cat))
            }, modifier = Modifier.weight(1f)) { Text("تطبيق") }
            OutlinedButton(onClick = { onApply(SearchFilters()) }, modifier = Modifier.weight(1f)) { Text("مسح الكل") }
        }
    }
}

@Composable
private fun AlertDialogContent(query: String, defaultPct: Int, onDismiss: () -> Unit, onCreate: (String, Int, Double?) -> Unit) {
    var q by remember { mutableStateOf(query) }
    var pct by remember { mutableStateOf(defaultPct.coerceAtLeast(10)) }
    var maxPrice by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("🔔 نبّهني") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(q, { q = it }, label = { Text("المنتج (مثلاً: آيفون 15، جزمة نايكي)") }, singleLine = true)
                OutlinedTextField(maxPrice, { v -> maxPrice = v.filter { it.isDigit() }.take(7) }, label = { Text("لما سعره يبقى أقل من (اختياري) ج.م") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
                Text(if (pct == 0) "بأي خصم" else "وخصمه $pct% أو أكثر")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { FilterChip(selected = pct == 0, onClick = { pct = 0 }, label = { Text("أي خصم") }) }
                    items(DealMath.MIN_DISCOUNT_OPTIONS.drop(1)) { p ->
                        FilterChip(selected = pct == p, onClick = { pct = p }, label = { Text("$p%") })
                    }
                }
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Text("بنراجع العروض تلقائياً كل كام ساعة ونبعتلك إشعار.", Modifier.padding(8.dp),
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { Button(onClick = { onCreate(q, pct, maxPrice.toDoubleOrNull()?.takeIf { it > 0 }) }, enabled = q.isNotBlank()) { Text("نبّهني") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } },
    )
}

/** A filter chip that opens a small list (keeps all filters on one line). */
@Composable
private fun MenuChip(label: String, active: Boolean, items: @Composable (close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        FilterChip(selected = active, onClick = { open = true }, label = { Text(label, maxLines = 1) },
            trailingIcon = { Text("▾") })
        androidx.compose.material3.DropdownMenu(open, { open = false }) { items { open = false } }
    }
}


/** «🔥 الناس بتدوّر على»: what customers searched most in the last 3 days */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@androidx.compose.runtime.Composable
private fun TrendingSearches(onPick: (String) -> Unit) {
    val c = com.dealsmasr.app.ui.appContainer()
    var list by remember { mutableStateOf<List<String>>(emptyList()) }
    androidx.compose.runtime.LaunchedEffect(Unit) { list = runCatching { c.deals.trendingSearches() }.getOrDefault(emptyList()) }
    if (list.isEmpty()) return
    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text("🔥 الناس بتدوّر على", style = MaterialTheme.typography.titleSmall)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            list.forEach { q -> AssistChip(onClick = { onPick(q) }, label = { Text(q) }) }
        }
    }
}

// ───────── 📷 search by photo: the picture, where we are, and its prices across the web

enum class PhotoStep { IDENTIFY, PRICES, DONE, FAILED }

data class PhotoSearch(
    val uri: android.net.Uri,
    val step: PhotoStep = PhotoStep.IDENTIFY,
    val what: String? = null,
    val query: String? = null,
    val prices: List<com.dealsmasr.app.data.DealsRepository.WebPrice> = emptyList(),
    val error: String? = null,
)

@Composable
private fun PhotoSearchCard(p: PhotoSearch, onClose: () -> Unit, onRetry: () -> Unit, onOpen: (String) -> Unit) {
    val gold = MaterialTheme.colorScheme.primary
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                coil.compose.AsyncImage(model = p.uri, contentDescription = "صورتك",
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(14.dp))
                        .border(2.dp, if (p.step == PhotoStep.FAILED) MaterialTheme.colorScheme.error else gold, RoundedCornerShape(14.dp)))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (p.step == PhotoStep.FAILED) {
                        Text("مقدرناش نكمّل", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
                        Text(p.error ?: "", style = MaterialTheme.typography.bodySmall)
                    } else {
                        p.what?.let { Text(it, style = MaterialTheme.typography.titleSmall, maxLines = 2) }
                        StepLine("بنتعرف على المنتج اللي في الصورة", p.step == PhotoStep.IDENTIFY, p.step > PhotoStep.IDENTIFY)
                        StepLine("بنطابق الصورة على جوجل ونجيب أسعارها", p.step == PhotoStep.PRICES, p.step > PhotoStep.PRICES)
                    }
                }
                IconButton(onClick = onClose) { Icon(Icons.Outlined.Clear, "قفل") }
            }
            if (p.step == PhotoStep.IDENTIFY || p.step == PhotoStep.PRICES)
                androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(4.dp)), color = gold)
            if (p.step == PhotoStep.FAILED) TextButton(onClick = onRetry) { Text("جرّب صورة تانية") }
            if (p.step == PhotoStep.DONE) {
                Spacer(Modifier.height(10.dp))
                if (p.prices.isEmpty()) Text("مالقيناش سعر له في المتاجر المصرية على جوجل — شوف العروض تحت.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else {
                    Text("💰 أسعاره في المتاجر (من جوجل) · من الأرخص", style = MaterialTheme.typography.labelLarge, color = gold)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(p.prices, key = { it.url }) { o ->
                            Card(onClick = { onOpen(o.url) }, modifier = Modifier.width(150.dp), shape = RoundedCornerShape(14.dp)) {
                                Column(Modifier.padding(10.dp)) {
                                    Text(o.store, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    Text("%,.0f ج.م".format(o.price), style = MaterialTheme.typography.titleMedium, color = gold)
                                    Text(o.title, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepLine(label: String, active: Boolean, done: Boolean) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        when {
            done -> Text("✓", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            active -> androidx.compose.material3.CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 2.dp)
            else -> Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("  $label", style = MaterialTheme.typography.bodySmall,
            color = if (active || done) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

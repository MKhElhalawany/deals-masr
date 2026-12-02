package com.dealsmasr.app.ui.shein

import android.annotation.SuppressLint
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dealsmasr.app.core.Money
import com.dealsmasr.app.core.SheinLink
import com.dealsmasr.app.core.SheinPricing
import com.dealsmasr.app.core.SheinPricingConfig
import com.dealsmasr.app.data.AddResult
import com.dealsmasr.app.ui.appContainer
import com.dealsmasr.app.ui.i18n.Text
import com.dealsmasr.app.ui.product.openUrl
import com.dealsmasr.app.ui.theme.Gold
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.math.BigDecimal
import java.net.URLEncoder

private val AR_HEADERS = mapOf("Accept-Language" to "ar-SA,ar;q=0.9")   // SHEIN in Arabic
private const val SHEIN_SA = "https://ar.shein.com/"   // SHEIN GCC storefront; the country is set to Saudi Arabia on the site
/** SHEIN's own mobile search results page (the address SHEIN itself uses on phones) */
private fun searchUrl(q: String) = "https://m.shein.com/ar/pdsearch/${URLEncoder.encode(q.trim(), "UTF-8").replace("+", "%20")}/"
/** SHEIN's own "search by photo" page (finds the exact item) */
private const val IMGSEARCH = "https://m.shein.com/ar/imgsearch"
private const val GROUP_LINK = "https://chat.whatsapp.com/BgvVPa3GyLbI8yuVyonmlM"
private val INDIGO = Color(0xFF1E1B4B)

/** Any SHEIN country link → the same page on SHEIN GCC (ar.shein.com, Saudi Arabia selected there). */
internal fun toSaudi(url: String): String = runCatching {
    val u = Uri.parse(url)
    val h = u.host ?: return url
    if (h == "ar.shein.com" || !Regex("^(www|sa|eg|bh|ae|kw|qa|om|en)\\.shein\\.com$").matches(h)) url
    else u.buildUpon().authority("ar.shein.com").build().toString()
}.getOrDefault(url)

private data class PageProduct(val gid: String, val url: String, val title: String, val image: String?, val retailSar: Double?,
    val currencyOk: Boolean, val size: String, val color: String, val needSize: Boolean, val clickToBuy: Boolean = false,
    val drawer: Boolean = false, val qty: Int = 1, val bag: Boolean = false, val missing: List<String> = emptyList(), val hasOpts: Boolean = false,
    val groups: List<ChoiceGroup> = emptyList())

/** One of SHEIN's choices on the product (size / colour / type) with its options and the one selected on the page. */
private data class ChoiceGroup(val label: String, val options: List<String>, val selected: Int)

private fun parse(o: JsonObject): PageProduct? {
    if (o["page"]?.jsonPrimitive?.contentOrNull != "product") return null
    fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull.orEmpty()
    return PageProduct(s("gid"), s("url"), s("title"), s("image").ifBlank { null }?.let { if (it.startsWith("//")) "https:$it" else it },
        o["retail"]?.jsonPrimitive?.doubleOrNull?.takeIf { it > 0 }, s("egp") != "true", s("size"), s("color"), s("needSize") == "true",
        s("ctb") == "true", s("drawer") == "true", (o["qty"]?.jsonPrimitive?.intOrNull ?: 1).coerceIn(1, 20), s("bag") == "true",
        (o["missing"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { it.jsonPrimitive.contentOrNull }, s("hasOpts") == "true",
        (o["groups"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { g ->
            (g as? JsonObject)?.let { x ->
                ChoiceGroup(x["label"]?.jsonPrimitive?.contentOrNull ?: "النوع",
                    (x["options"] as? kotlinx.serialization.json.JsonArray).orEmpty().mapNotNull { it.jsonPrimitive.contentOrNull },
                    x["sel"]?.jsonPrimitive?.intOrNull ?: -1)
            }
        }.filter { it.options.size >= 2 })
}

/** ad / analytics hosts that only slow SHEIN down on a phone (blocked inside our browser) */
private val TRACKERS = listOf("google-analytics.com", "doubleclick.net", "googlesyndication.com", "googleadservices.com",
    "criteo.com", "criteo.net", "taboola.com", "outbrain.com", "adjust.com", "appsflyer.com", "yandex.ru", "mc.yandex.ru")

/** Taps coming from SHEIN's page: its camera icon, and its "add to bag" once our price is ready. */
internal class PageBridge {
    var onCamera: () -> Unit = {}
    var onAdd: () -> Unit = {}
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    @android.webkit.JavascriptInterface fun tapped() { main.post { onCamera() } }
    @android.webkit.JavascriptInterface fun add() { main.post { onAdd() } }
}

/**
 * One SHEIN browser for the whole app session, opened quietly in the background shortly after the app starts, so
 * the SHEIN tab shows instantly and keeps its page when you switch tabs. If Android kills the page's renderer a
 * fresh browser is created and the last page reopened.
 */
@SuppressLint("StaticFieldLeak")
internal object SheinWeb {
    private var view: WebView? = null
    private var ctxWrap: MutableContextWrapper? = null
    var lastUrl: String = SHEIN_SA
    var landingSeen = false
    var recovered = ""   // page already reloaded once after one of its files failed
    var openedLink: String? = null   // the last link opened from outside (share / notification / assistant)
    var painted = false   // the first SHEIN page has been drawn
    val logs = ArrayList<Pair<String, String>>()   // kind to message (sent to our server for fixing problems)
    val bridge = PageBridge()
    // screen callbacks (set while the SHEIN screen is shown)
    var onLoading: (Boolean) -> Unit = {}
    var onProgress: (Int) -> Unit = {}
    var onPainted: () -> Unit = {}
    var onGone: () -> Unit = {}

    private val client = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val u = request.url
            val host = u.host ?: ""
            if (u.scheme != "https" || !(host.endsWith("shein.com") || host.endsWith("shein.top") || host.endsWith("ltwebstatic.com"))) {
                log("blocked_nav", u.toString().take(300)); return true   // no app-store / deep links
            }
            val sa = toSaudi(u.toString())
            if (request.isForMainFrame && sa != u.toString()) { view.loadUrl(sa, AR_HEADERS); return true }
            return false
        }
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): android.webkit.WebResourceResponse? {
            val h = request.url.host ?: return null
            if (TRACKERS.any { h == it || h.endsWith(".$it") })
                return android.webkit.WebResourceResponse("text/plain", "utf-8", java.io.ByteArrayInputStream(ByteArray(0)))
            if (h == "api-cmc.shein.com") return cmc(request)
            return null
        }
        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) { onLoading(true) }
        override fun onPageCommitVisible(view: WebView, url: String?) { painted = true; onPainted() }
        override fun onPageFinished(view: WebView, url: String?) {
            onLoading(false); painted = true; onPainted()
            url?.takeIf { it.startsWith("https") }?.let { lastUrl = it }
        }
        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
            if (request.isForMainFrame) log("load_error", "${error.errorCode} ${error.description} ${request.url}")
        }
        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, r: android.webkit.WebResourceResponse) {
            if (request.isForMainFrame || r.statusCode >= 500) log("http_${r.statusCode}", request.url.toString())
        }
        override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
            log("renderer_gone", "crash=${detail.didCrash()} $lastUrl")
            reset(); onGone()   // fresh browser, same page
            return true
        }
    }

    /**
     * SHEIN's page settings server refuses the in-app browser's CORS check (seen in diagnostics), so SHEIN's result
     * lists stayed empty / white. We make that same request for the page (with the page's own cookies, as Chrome
     * would) and hand the answer back with the CORS headers the page needs. Read-only GET requests only.
     */
    private val http by lazy { okhttp3.OkHttpClient.Builder().callTimeout(8, java.util.concurrent.TimeUnit.SECONDS).build() }
    private var cmcLogged = 0
    private fun cmc(request: WebResourceRequest): android.webkit.WebResourceResponse? {
        val origin = request.requestHeaders.entries.firstOrNull { it.key.equals("Origin", true) }?.value ?: "https://m.shein.com"
        val cors = mapOf("Access-Control-Allow-Origin" to origin, "Access-Control-Allow-Credentials" to "true",
            "Access-Control-Allow-Methods" to "GET, POST, OPTIONS", "Access-Control-Allow-Headers" to "*, content-type, x-csrf-token",
            "Access-Control-Max-Age" to "600")
        if (request.method.equals("OPTIONS", true))
            return android.webkit.WebResourceResponse("text/plain", "utf-8", 204, "No Content", cors, java.io.ByteArrayInputStream(ByteArray(0)))
        if (!request.method.equals("GET", true)) return null
        // IMPORTANT: answer at once and fetch while the page reads the body. The browser asks us about every file
        // one after the other, so waiting here held up all of SHEIN's files → they timed out → white page.
        val url = request.url.toString()
        val headers = request.requestHeaders.toMap()
        val body = LazyBody {
            val b = okhttp3.Request.Builder().url(url)
            headers.forEach { (k, v) -> if (!k.equals("X-Requested-With", true) && !k.equals("Accept-Encoding", true)) b.header(k, v) }
            CookieManager.getInstance().getCookie(url)?.let { b.header("Cookie", it) }
            http.newCall(b.build()).execute().use { r ->
                val bytes = r.body?.bytes() ?: ByteArray(0)
                if (cmcLogged++ < 2) log("cmc_proxy", "${r.code} ${bytes.size}B ${request.url.path}")
                bytes
            }
        }
        return android.webkit.WebResourceResponse("application/json", "utf-8", 200, "OK", cors, body)
    }

    /** A response body that is downloaded only when the page starts reading it (off the browser's request queue). */
    private class LazyBody(private val fetch: () -> ByteArray) : java.io.InputStream() {
        private var buf: java.io.ByteArrayInputStream? = null
        private fun src() = buf ?: java.io.ByteArrayInputStream(runCatching(fetch).getOrElse { SheinWeb.log("cmc_proxy_err", it.toString()); ByteArray(0) }).also { buf = it }
        override fun read(): Int = src().read()
        override fun read(b: ByteArray, off: Int, len: Int): Int = src().read(b, off, len)
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun get(activity: android.content.Context): WebView {
        view?.let { ctxWrap?.baseContext = activity; return it }
        val wrap = MutableContextWrapper(activity).also { ctxWrap = it }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setCookie("ar.shein.com", "currency=SAR; path=/")
        painted = false
        return WebView(wrap).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.textZoom = 100
            settings.javaScriptCanOpenWindowsAutomatically = true
            settings.mediaPlaybackRequiresUserGesture = true   // no auto-playing videos eating data / speed
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.userAgentString = settings.userAgentString.replace("; wv)", ")").replace(Regex("Version/[\\d.]+ "), "")
            settings.cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST))
                androidx.webkit.WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
            if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.ALGORITHMIC_DARKENING))
                androidx.webkit.WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, false)   // SHEIN as SHEIN looks
            // the system was killing SHEIN's page renderer for memory (seen in diagnostics) → keep it important
            setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
            setBackgroundColor(android.graphics.Color.WHITE)
            overScrollMode = WebView.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            log("webview", "pkg=" + (androidx.webkit.WebViewCompat.getCurrentWebViewPackage(activity)?.versionName ?: "?") +
                " ua=" + settings.userAgentString.takeLast(80))
            addJavascriptInterface(bridge, "DMCAM")   // only tapped() / add(): no data goes from our app into the page
            webViewClient = client
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, p: Int) { onProgress(p) }
            }
            loadUrl(lastUrl, AR_HEADERS)
            view = this
        }
    }

    /** Opens SHEIN in the background a few seconds after the app starts (skipped on low-memory phones). */
    fun prewarm(activity: android.content.Context) {
        val am = activity.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        if (am?.isLowRamDevice == true || view != null) return
        get(activity)
    }

    fun reset() {
        view?.let { (it.parent as? ViewGroup)?.removeView(it); runCatching { it.destroy() } }
        view = null; painted = false
    }

    fun log(kind: String, msg: String) = synchronized(logs) { if (logs.size < 40) logs += kind to msg.take(500) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheinStoreScreen(initialUrl: String? = null, onCart: () -> Unit, onCheckout: () -> Unit) {
    val c = appContainer()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val settings by c.settings.settings.collectAsStateWithLifecycle(null)
    val cart by c.shein.cart.collectAsStateWithLifecycle(emptyList())
    val cfg = settings?.pricing ?: SheinPricingConfig()
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current

    var landing by rememberSaveable { mutableStateOf(!SheinWeb.landingSeen && initialUrl == null) }
    var loading by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var engine by remember { mutableStateOf(ShopEngine.get(ctx)) }
    var painted by remember { mutableStateOf(engine.painted) }
    var product by remember { mutableStateOf<PageProduct?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var otherCurrency by remember { mutableStateOf<String?>(null) }
    var captcha by remember { mutableStateOf(false) }
    val sheinApp = remember { runCatching { ctx.packageManager.getPackageInfo("com.zzkko", 0); true }.getOrDefault(false) }
    var busy by remember { mutableStateOf(false) }
    var generation by remember { mutableIntStateOf(0) }
    var canBack by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var photoSheet by remember { mutableStateOf(false) }
    var photoBusy by remember { mutableStateOf(false) }
    var pickPopup by remember { mutableStateOf<PageProduct?>(null) }
    var showPrice by remember { mutableStateOf(false) }
    var confirmAdd by remember { mutableStateOf<PageProduct?>(null) }   // "is this what you chose?" before the cart
    var added by remember { mutableStateOf(false) }
    var chooser2 by remember { mutableStateOf(false) }   // our "choose size / type / quantity → price" sheet
    var qtyFor by remember { mutableStateOf("" to 1) }   // quantity the customer set in our panel (per product)
    var fileAnswer by remember { mutableStateOf<((Array<Uri>?) -> Unit)?>(null) }
    val bump = remember { androidx.compose.animation.core.Animatable(1f) }
    val snack = remember { SnackbarHostState() }

    // ── photo search inside our app: the photo → product words (free AI) → SHEIN's own search results
    fun searchPhoto(run: suspend () -> Result<Pair<String, String>>) {
        photoSheet = false; photoBusy = true; landing = false; SheinWeb.landingSeen = true
        scope.launch {
            run().fold({ (q, ar) ->
                product = null
                engine.load(searchUrl(q))
                snack.showSnackbar("📷 دي نتايج صورتك${if (ar.isNotBlank()) ": $ar" else ""}", duration = SnackbarDuration.Short)
            }, { message = it.message ?: "مقدرناش ندوّر بالصورة، جرب صورة أوضح" })
            photoBusy = false
        }
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) searchPhoto { c.shein.imageSearchQuery(uri) } else photoSheet = false
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) searchPhoto { c.shein.imageSearchQuery(bmp) } else photoSheet = false
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) takePhoto.launch(null) else message = "محتاجين إذن الكاميرا عشان تصوّر المنتج — أو اختار صورة من المعرض"
    }
    fun openCamera() {
        if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.CAMERA) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED) takePhoto.launch(null)
        else cameraPermission.launch(android.Manifest.permission.CAMERA)
    }
    // SHEIN's own photo search asking for a photo → camera or gallery (our sheet), the photo goes to SHEIN itself
    var chooseSheet by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }   // camera / gallery is open: closing our sheet must not cancel SHEIN's request
    fun answer(uris: Array<Uri>?) {
        SheinWeb.log("file_answer", if (uris.isNullOrEmpty()) "none" else "photo")
        picking = false; fileAnswer?.invoke(uris); fileAnswer = null; chooseSheet = false
    }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> answer(uri?.let { arrayOf(it) }) }
    var shotUri by remember { mutableStateOf<Uri?>(null) }
    val shot = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> answer(if (ok) shotUri?.let { arrayOf(it) } else null) }
    fun shootForShein() {
        val dir = java.io.File(ctx.cacheDir, "photos").apply { mkdirs() }
        val f = java.io.File(dir, "shein_${System.currentTimeMillis()}.jpg")
        shotUri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        shot.launch(shotUri!!)
    }
    var pendingWebCam by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val camForShein = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> pendingWebCam?.invoke(ok); pendingWebCam = null }
    val camForShot = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) shootForShein() else answer(null) }

    val web = remember(engine, generation) { engine.view(ctx) }
    // safety net: if the built-in engine hasn't drawn SHEIN in 30 s, use Android's browser for this session
    LaunchedEffect(engine, landing) {
        if (engine === GeckoShop && !landing && !painted) {
            delay(30_000)
            if (!painted) {
                SheinWeb.log("engine_timeout", "gecko: no page after 30s")
                GeckoShop.giveUp(); engine = WebViewShop; painted = WebViewShop.painted
            }
        }
    }
    DisposableEffect(engine, generation) {
        engine.events.onLoading = { loading = it; canBack = engine.canGoBack() }
        engine.events.onProgress = { progress = it }
        engine.events.onPainted = { painted = true }
        engine.events.onGone = { generation++ }
        engine.events.onAdd = {
            val p = product
            if (p != null) { chooser2 = true; haptic.performHapticFeedback(HapticFeedbackType.LongPress) }   // SHEIN's own "add" → our choice sheet
        }
        engine.events.onFile = { ans -> SheinWeb.log("file_prompt", "shein asked for a photo"); fileAnswer?.invoke(null); fileAnswer = ans; picking = false; chooseSheet = true }
        engine.events.onCamera = { ans ->
            if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.CAMERA) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED) ans(true)
            else { pendingWebCam = ans; camForShein.launch(android.Manifest.permission.CAMERA) }
        }
        engine.resume()
        onDispose {
            engine.pause()   // SHEIN stops animating / playing while you're on another tab
            engine.events.onLoading = {}; engine.events.onPainted = {}; engine.events.onGone = {}; engine.events.onProgress = {}
        }
    }

    // read the open product every 1.5 s (price after the size is chosen) + send diagnostics now and then
    LaunchedEffect(engine, generation) {
        var tick = 0
        var listUrl = ""; var listSince = 0L; var retried = ""
        while (true) {
            engine.read { r ->
                val o = r?.let { runCatching { c.api.json.parseToJsonElement(it).jsonObject }.getOrNull() }
                val p = o?.let { parse(it) }
                captcha = o?.get("cap")?.jsonPrimitive?.contentOrNull == "true"
                // a results page that stays empty (white) → log it and reload it once
                val lu = o?.get("url")?.jsonPrimitive?.contentOrNull.orEmpty()
                if (o?.get("page")?.jsonPrimitive?.contentOrNull == "list" && (lu.contains("pdsearch") || lu.contains("imgsearch") || lu.contains("picsearch")) && !loading) {
                    val items = o["items"]?.jsonPrimitive?.intOrNull ?: 0
                    if (lu != listUrl) { listUrl = lu; listSince = System.currentTimeMillis() }
                    else if (items == 0 && System.currentTimeMillis() - listSince > 8000 && retried != lu) {
                        retried = lu
                        SheinWeb.log("empty_list", "len=${o["len"]?.jsonPrimitive?.contentOrNull} $lu api=${o["api"]?.jsonPrimitive?.contentOrNull}")
                        engine.reload()
                    }
                }
                if (p?.url != product?.url || p?.needSize != product?.needSize) showPrice = showPrice && p?.url == product?.url && p?.needSize == false
                product = p
                if (p != null && !p.needSize && pickPopup != null) pickPopup = null   // the user picked → close our hint
                canBack = engine.canGoBack()
                val cur = o?.get("cur")?.jsonPrimitive?.contentOrNull.orEmpty()
                otherCurrency = when {
                    cur.isBlank() || Regex("ر\\.?\\s?س|SR|SAR|﷼|⃁", RegexOption.IGNORE_CASE).containsMatchIn(cur) -> null
                    Regex("BHD|د\\.?\\s?ب").containsMatchIn(cur) -> "البحرين"
                    Regex("AED|د\\.?\\s?إ").containsMatchIn(cur) -> "الإمارات"
                    Regex("KWD|د\\.?\\s?ك").containsMatchIn(cur) -> "الكويت"
                    Regex("QAR|ر\\.?\\s?ق").containsMatchIn(cur) -> "قطر"
                    Regex("OMR|ر\\.?\\s?ع").containsMatchIn(cur) -> "عُمان"
                    Regex("EGP|ج\\.?\\s?م|E£").containsMatchIn(cur) -> "مصر"
                    else -> null
                }
            }
            if (++tick % 10 == 0) {
                val batch = synchronized(SheinWeb.logs) { SheinWeb.logs.toList().also { SheinWeb.logs.clear() } }
                if (batch.isNotEmpty()) launch {
                    runCatching {
                        c.supabase.fn("api", buildJsonObject {
                            put("action", "client_log"); put("app", com.dealsmasr.app.BuildConfig.VERSION_NAME)
                            put("logs", buildJsonArray { batch.forEach { (k, m) -> add(buildJsonObject { put("kind", k); put("message", m); put("url", SheinWeb.lastUrl) }) } })
                        })
                    }
                }
            }
            delay(1500)
        }
    }
    LaunchedEffect(initialUrl) {
        if (initialUrl != null && initialUrl != SheinWeb.openedLink) {   // only once: coming back to the tab keeps your page
            SheinWeb.openedLink = initialUrl; product = null; message = null; landing = false; engine.load(toSaudi(initialUrl))
        }
    }
    fun openImageSearch() { product = null; message = null; landing = false; SheinWeb.landingSeen = true; engine.load(IMGSEARCH) }
    LaunchedEffect(message) { if (message != null) { delay(6000); message = null } }
    BackHandler(enabled = !landing && canBack) { engine.back() }

    fun pasteLink() {
        val u = clipboard.getText()?.text?.let { SheinLink.firstUrl(it) }
        if (u != null && SheinLink.isSheinUrl(u)) { product = null; message = null; landing = false; engine.load(toSaudi(u)) }
        else message = "انسخ لينك منتج أو باج من شي إن الأول، وبعدين دوس «الصق لينك»"
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // ── our slim bar: back · home · title · photo search · cart · more (nothing floats over SHEIN's page)
            Surface(color = INDIGO, shadowElevation = 4.dp) {
                Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { engine.back() }, enabled = canBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", tint = if (canBack) Color.White else Color.White.copy(alpha = 0.3f))
                    }
                    IconButton(onClick = { product = null; engine.load(SHEIN_SA) }) { Icon(Icons.Outlined.Home, "رئيسية شي إن", tint = Color.White) }
                    Column(Modifier.weight(1f)) {
                        Text("SHEIN السعودية", color = Gold, fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleSmall)
                        Text("لحد باب بيتك في مصر", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(onClick = { openImageSearch() }) { Icon(Icons.Outlined.CameraAlt, "دوّر بالصورة", tint = Color.White) }
                    BadgedBox(badge = { if (cart.isNotEmpty()) Badge { Text("${cart.size}") } },
                        modifier = Modifier.graphicsLayer(scaleX = bump.value, scaleY = bump.value)) {
                        IconButton(onClick = onCart) { Icon(Icons.Outlined.ShoppingCart, "السلة", tint = Color.White) }
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "المزيد", tint = Color.White) }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("كلّمنا واتساب") }, { menu = false; openUrl(ctx, "https://wa.me/${settings?.whatsappNumber ?: "201050038728"}") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Chat, null, tint = Color(0xFF25D366)) })
                            DropdownMenuItem({ Text("جروب لُقطة") }, { menu = false; openUrl(ctx, GROUP_LINK) },
                                leadingIcon = { Icon(Icons.Outlined.Groups, null, tint = Color(0xFF128C7E)) })
                            DropdownMenuItem({ Text("الصق لينك منتج / باج") }, { menu = false; pasteLink() },
                                leadingIcon = { Icon(Icons.Outlined.ContentPaste, null) })
                            if (sheinApp) DropdownMenuItem({ Text("افتح في تطبيق شي إن بتاعك") }, {
                                menu = false
                                runCatching {
                                    ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                                        Uri.parse(product?.url ?: SheinWeb.lastUrl)).setPackage("com.zzkko"))
                                }.onFailure { runCatching { ctx.startActivity(ctx.packageManager.getLaunchIntentForPackage("com.zzkko")) } }
                                message = "في تطبيق شي إن: افتح المنتج ← مشاركة ← «لُقطة»، وهنحسبلك السعر بالمصري هنا"
                            }, leadingIcon = { Icon(Icons.Outlined.ShoppingCart, null) })
                            DropdownMenuItem({ Text("دوّر بمنتجات شبه الصورة") }, { menu = false; photoSheet = true },
                                leadingIcon = { Icon(Icons.Outlined.Image, null) })
                            DropdownMenuItem({ Text("إزاي أطلب؟") }, { menu = false; landing = true },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.HelpOutline, null) })
                            DropdownMenuItem({ Text("تحديث الصفحة") }, { menu = false; engine.reload() },
                                leadingIcon = { Icon(Icons.Outlined.Refresh, null) })
                        }
                    }
                }
            }
            if (loading || photoBusy) {
                if (progress in 1..99 && !photoBusy) LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth().height(3.dp), color = Gold)
                else LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp), color = Gold)
            }
            if (captcha) Surface(color = Color(0xFFE8F0FE)) {
                Text("🔒 شي إن بتتأكد إنك مش روبوت — علّم على «أنا إنسان» مرة واحدة بس وكمّل تسوّق عادي.",
                    style = MaterialTheme.typography.bodyMedium, color = Color(0xFF1A3A7A), fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp))
            }
            otherCurrency?.let { country ->
                Surface(color = MaterialTheme.colorScheme.errorContainer) {
                    Text("شي إن فاتحة على $country. من قايمة شي إن (☰) ← الدولة ← اختار «المملكة العربية السعودية» مرة واحدة بس.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.fillMaxWidth().padding(10.dp))
                }
            }
            AnimatedVisibility(message != null) {
                Surface(color = Color(0xFFFFF4E0)) {
                    Text(message.orEmpty(), color = Color(0xFF7A4B00), style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                androidx.compose.runtime.key(engine, generation) { AndroidView({ web.detach() }, Modifier.fillMaxSize()) }
                // branded placeholder until SHEIN draws its first page (instead of a white screen)
                androidx.compose.animation.AnimatedVisibility(visible = !painted, enter = fadeIn(), exit = fadeOut()) { SheinSplash() }
                if (photoBusy) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
                        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(28.dp), color = Gold)
                            Spacer(Modifier.width(14.dp))
                            Text("بندوّر على صورتك في شي إن…", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            // ── the Egyptian price panel: one button → the customer chooses in OUR sheet → exact price → cart
            AnimatedVisibility(product != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                val p = product ?: return@AnimatedVisibility
                Surface(tonalElevation = 6.dp, shadowElevation = 12.dp, color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Button(onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (p.clickToBuy && p.groups.isEmpty()) {   // SHEIN shows the choices only after «انقر للشراء»
                                engine.pick(); message = "بنفتح اختيارات المنتج…"
                                scope.launch { delay(1600); chooser2 = true }
                            } else chooser2 = true
                        }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = INDIGO, contentColor = Color.White)) {
                            Text("🇪🇬", style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.width(8.dp))
                            Text(if (p.bag) "اعرض سعر الباج كلها بالمصري" else "اختار واعرض السعر بالمصري", fontWeight = FontWeight.Black,
                                style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = if (product != null) 150.dp else 16.dp))

        // ── how it works (shown first, as before) — SHEIN loads behind it meanwhile
        AnimatedVisibility(landing, enter = fadeIn(), exit = fadeOut()) {
            SheinLanding(cfg.deliveryFeeEgp,
                onOpen = { landing = false; SheinWeb.landingSeen = true },
                onPhoto = { openImageSearch() },
                onWhatsApp = { openUrl(ctx, "https://wa.me/${settings?.whatsappNumber ?: "201050038728"}") },
                onGroup = { openUrl(ctx, GROUP_LINK) })
        }
    }

    if (chooser2 && product != null) product?.let { p0 -> ChoiceSheet(p0, product, { product }, cfg, engine, onClose = { chooser2 = false }, onAdd = { p, size, kind, qty, unit ->
        scope.launch {
            val r = c.shein.addFromBrowser(p.url, if (p.bag) "باج شي إن كاملة" else p.title, p.image, unit, size, kind, qty)
            if (r is AddResult.Error) message = r.message else {
                chooser2 = false; added = true
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                launch { bump.animateTo(1.6f, androidx.compose.animation.core.tween(160)); bump.animateTo(1f, androidx.compose.animation.core.spring(0.3f)) }
            }
        }
    }) }

    confirmAdd?.let { p ->
        val unit = p.retailSar ?: 0.0
        val qty0 = if (p.bag) 1 else if (qtyFor.first == p.url) qtyFor.second else p.qty
        var size by remember(p.url) { mutableStateOf(p.size) }
        var kind by remember(p.url) { mutableStateOf(p.color) }
        var qty by remember(p.url) { mutableIntStateOf(qty0) }
        var noSize by remember(p.url) { mutableStateOf(p.bag || !p.hasOpts && p.size.isBlank()) }
        val total = SheinPricing.line(BigDecimal(unit.toString()), qty, cfg).lineTotalEgp
        val ok = p.bag || size.isNotBlank() || noSize
        AlertDialog(onDismissRequest = { confirmAdd = null },
            title = { Text("اتأكد من اختيارك 👇", fontWeight = FontWeight.Black) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (p.bag) "باج شي إن كاملة" else p.title, maxLines = 2, style = MaterialTheme.typography.bodyMedium)
                    if (!p.bag) {
                        androidx.compose.material3.OutlinedTextField(size, { size = it }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("المقاس") }, enabled = !noSize, isError = !ok,
                            supportingText = { if (!ok) Text("اختار المقاس من صفحة شي إن أو اكتبه هنا") })
                        androidx.compose.material3.OutlinedTextField(kind, { kind = it }, Modifier.fillMaxWidth(), singleLine = true,
                            label = { Text("اللون / النوع (لو فيه)") })
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Checkbox(noSize, { noSize = it })
                            Text("المنتج ده مالوش مقاس (إكسسوار، جهاز…)", style = MaterialTheme.typography.bodySmall)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("العدد", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            QtyButton("−", qty > 1) { qty-- }
                            Text("$qty", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, modifier = Modifier.padding(horizontal = 14.dp))
                            QtyButton("+", qty < 20) { qty++ }
                        }
                    }
                    Text("🇪🇬 ${Money.egp(total)} لحد باب بيتك" + (if (qty > 1) " ($qty قطع)" else ""), fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                    Text("السعر محسوب على الاختيار اللي ظاهر في صفحة شي إن دلوقتي. لو غيّرت المقاس أو النوع هناك، اقفل واعرض السعر تاني.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                Button(enabled = ok && unit > 0 && !busy, onClick = {
                    busy = true
                    scope.launch {
                        val r = c.shein.addFromBrowser(p.url, if (p.bag) "باج شي إن كاملة" else p.title, p.image, unit,
                            if (p.bag || noSize) "" else size.trim(), if (p.bag) "" else kind.trim(), qty)
                        busy = false; confirmAdd = null
                        if (r is AddResult.Error) message = r.message else {
                            showPrice = false; added = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            launch { bump.animateTo(1.6f, androidx.compose.animation.core.tween(160)); bump.animateTo(1f, androidx.compose.animation.core.spring(0.3f)) }
                        }
                    }
                }, shape = RoundedCornerShape(14.dp)) { Text("✅ أيوه، أضف للسلة") }
            },
            dismissButton = { TextButton(onClick = { confirmAdd = null }) { Text("هختار تاني") } })
    }
    if (added) {
        AlertDialog(onDismissRequest = { added = false },
            icon = { Text("🛒", style = MaterialTheme.typography.headlineMedium) },
            title = { Text("اتضاف للسلة ✅", fontWeight = FontWeight.Black) },
            text = { Text("فيها ${cart.size} منتج دلوقتي. روح للسلة عشان تكمّل بياناتك وتأكّد الطلب، أو كمّل تسوّق.") },
            confirmButton = { Button(onClick = { added = false; onCart() }, shape = RoundedCornerShape(14.dp)) { Text("روح للسلة وأكّد الطلب") } },
            dismissButton = { TextButton(onClick = { added = false }) { Text("كمّل تسوّق") } })
    }

    // "pick first" popup
    pickPopup?.let { p ->
        AlertDialog(onDismissRequest = { pickPopup = null },
            icon = { Text("📏", style = MaterialTheme.typography.headlineMedium) },
            title = { Text("اختار ${p.missing.ifEmpty { listOf("المقاس") }.joinToString(" و")} الأول", fontWeight = FontWeight.Black) },
            text = {
                Text(if (p.clickToBuy)
                    "سعر المنتج ده بيتغير حسب النوع اللي تختاره. دوس «انقر للشراء» في صفحة شي إن، اختار النوع والمقاس والعدد، وبعدين دوس «🇪🇬 اعرض السعر بالمصري» — هنحسبلك السعر النهائي بالظبط."
                else "سعر المنتج ده بيتغير حسب ${p.missing.ifEmpty { listOf("المقاس") }.joinToString(" و")}. اختاره من صفحة شي إن، وبعدين دوس «🇪🇬 اعرض السعر بالمصري» تاني — هنحسبلك السعر النهائي بالظبط.")
            },
            confirmButton = {
                Button(onClick = { pickPopup = null; engine.pick() }, shape = RoundedCornerShape(14.dp)) {
                    Text(if (p.clickToBuy) "👆 افتح «انقر للشراء»" else "👇 وريني الاختيارات")
                }
            },
            dismissButton = { TextButton(onClick = { pickPopup = null }) { Text("تمام") } })
    }

    if (chooseSheet) {
        ModalBottomSheet(onDismissRequest = { if (!picking) answer(null) else chooseSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("📷 صورة للبحث في شي إن", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Text("شي إن هتدوّر بالصورة نفسها وتطلعلك نفس القطعة.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = {
                    picking = true; chooseSheet = false
                    if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.CAMERA) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED) shootForShein() else camForShot.launch(android.Manifest.permission.CAMERA)
                }, Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = INDIGO, contentColor = Color.White)) {
                    Icon(Icons.Outlined.CameraAlt, null); Spacer(Modifier.width(8.dp)); Text("صوّر المنتج", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = { picking = true; chooseSheet = false; chooser.launch("image/*") }, Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp)) {
                    Icon(Icons.Outlined.Image, null); Spacer(Modifier.width(8.dp)); Text("اختار صورة من المعرض", fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    // similar-products search (AI reads the photo) — a second option in the ⋮ menu
    if (photoSheet) {
        ModalBottomSheet(onDismissRequest = { photoSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("🔎 منتجات شبه الصورة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Text("صوّر المنتج أو اختار صورته (حتى سكرين شوت من أي مكان)، وهنطلعلك المنتجات الشبهه من شي إن السعودية.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { openCamera() }, Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = INDIGO, contentColor = Color.White)) {
                    Icon(Icons.Outlined.CameraAlt, null); Spacer(Modifier.width(8.dp)); Text("صوّر المنتج", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp)) {
                    Icon(Icons.Outlined.Image, null); Spacer(Modifier.width(8.dp)); Text("اختار صورة من المعرض", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun QtyButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = enabled, shape = CircleShape, color = if (enabled) INDIGO else Color(0xFFBDBDBD), modifier = Modifier.size(38.dp)) {
        Box(contentAlignment = Alignment.Center) { Text(label, color = Color.White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleLarge) }
    }
}

@Composable
private fun SheinSplash() {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(INDIGO, Color(0xFF312E81)))), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("SHEIN × لُقطة", color = Gold, fontWeight = FontWeight.Black, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(16.dp))
            CircularProgressIndicator(color = Gold, strokeWidth = 3.dp)
            Spacer(Modifier.height(12.dp))
            Text("بنفتحلك شي إن السعودية…", color = Color.White.copy(alpha = 0.85f))
        }
    }
}

@Composable
private fun SheinLanding(shipping: BigDecimal, onOpen: () -> Unit, onPhoto: () -> Unit, onWhatsApp: () -> Unit, onGroup: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(INDIGO, Color(0xFF3B2FC9), Color(0xFF0B0B1A))))
        .verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text("SHEIN السعودية × لُقطة", color = Gold, fontWeight = FontWeight.Black, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text("لُقطة بتوفرلك منتجات شي إن لحد باب بيتك · 0 جمارك · 0 مخاطرة · وبخصومات لحد 80%", color = Color.White,
            style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(18.dp))
        listOf(
            "🔎" to "دوّر في شي إن بالاسم، أو بالصورة 📷 (صوّر أي منتج أو اختار سكرين شوت)",
            "👆" to "افتح المنتج اللي عاجبك",
            "📏" to "مهم: اختار المقاس واللون والعدد الأول — ولو لقيت «انقر للشراء» دوس عليه واختار النوع",
            "🇪🇬" to "دوس «اعرض السعر بالمصري» تحت، يظهرلك السعر النهائي لحد باب بيتك",
            "🛒" to "أضف للسلة، وأكّد الطلب بديبوزت 50% والباقي عند الاستلام",
        ).forEachIndexed { i, (emoji, text) ->
            Surface(color = Color.White.copy(alpha = if (i == 2) 0.20f else 0.10f), shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = if (i == 2) Gold else Color.White.copy(alpha = 0.16f), modifier = Modifier.size(34.dp)) {
                        Box(contentAlignment = Alignment.Center) { Text(emoji) }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(text, color = Color.White, style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (i == 2) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("🚚 شحن ثابت ${Money.egp(shipping)} لكل المحافظات · الاستلام خلال 25–35 يوم", color = Color.White.copy(alpha = 0.85f),
            style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(18.dp))
        Button(onClick = onOpen, modifier = Modifier.fillMaxWidth().height(58.dp), shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = INDIGO)) {
            Text("ابدأ التسوق من شي إن 🛍️", fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onPhoto, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) {
            Icon(Icons.Outlined.CameraAlt, null); Spacer(Modifier.width(8.dp)); Text("دوّر بالصورة", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SmallPill(Icons.AutoMirrored.Outlined.Chat, "كلّمنا", Color(0xFF25D366), onWhatsApp)
            SmallPill(Icons.Outlined.Groups, "جروبنا", Color(0xFF128C7E), onGroup)
        }
    }
}

@Composable
private fun SmallPill(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(50), color = color) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * The customer chooses here (size, colour / type, quantity) — required when SHEIN has choices. The app selects the
 * same options on SHEIN's page, waits for SHEIN's own price for that choice, and only then shows the price and the
 * "add to cart" button.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ChoiceSheet(start: PageProduct, live: PageProduct?, latest: () -> PageProduct?, cfg: SheinPricingConfig, engine: ShopEngine, onClose: () -> Unit,
                        onAdd: (PageProduct, String, String, Int, Double) -> Unit) {
    val scope = rememberCoroutineScope()
    val cur = live?.takeIf { it.url == start.url } ?: start          // what SHEIN's page shows right now (updates live)
    val groups = cur.groups
    val picks = remember(start.url) { androidx.compose.runtime.mutableStateMapOf<Int, Int>() }
    // what the customer already chose on SHEIN's page is filled in automatically
    LaunchedEffect(groups.map { it.selected }) { groups.forEachIndexed { i, g -> if (g.selected >= 0 && !picks.containsKey(i)) picks[i] = g.selected } }
    var qty by remember(start.url) { mutableIntStateOf(if (start.bag) 1 else start.qty.coerceAtLeast(1)) }
    var phase by remember(start.url) { mutableIntStateOf(0) }   // 0 choose · 1 reading SHEIN's price · 2 priced
    var unit by remember(start.url) { mutableStateOf<Double?>(null) }
    val readSize = cur.size.trim(); val readKind = cur.color.trim()
    val allChosen = start.bag || if (groups.isNotEmpty()) groups.indices.all { picks.containsKey(it) } else (readSize.isNotBlank() || !cur.hasOpts)
    val sizeText = groups.withIndex().filter { it.value.label == "المقاس" }.mapNotNull { (i, g) -> picks[i]?.let { g.options.getOrNull(it) } }
        .joinToString(" ").ifBlank { readSize }
    val kindText = groups.withIndex().filter { it.value.label != "المقاس" }.mapNotNull { (i, g) -> picks[i]?.let { "${g.label}: ${g.options.getOrNull(it)}" } }
        .joinToString(" · ").ifBlank { readKind }
    val sheet = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 18.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (phase != 2) {
                Text(if (start.bag) "سعر الباج كلها" else "اختار المواصفات 👇", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                if (!start.bag && groups.isNotEmpty()) groups.forEachIndexed { gi, g ->
                    Text(g.label + if (picks.containsKey(gi)) " ✓" else " — اختار", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                        color = if (picks.containsKey(gi)) Color(0xFF16A34A) else Color(0xFFD97706))
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        g.options.forEachIndexed { oi, o ->
                            androidx.compose.material3.FilterChip(selected = picks[gi] == oi, onClick = { picks[gi] = oi; unit = null },
                                label = { Text(o.ifBlank { "${oi + 1}" }, style = MaterialTheme.typography.labelMedium) })
                        }
                    }
                }
                if (!start.bag && groups.isEmpty()) {
                    // choices read from SHEIN's page (the customer chooses there; nothing to type here)
                    if (readSize.isNotBlank()) Text("✓ المقاس: $readSize", color = Color(0xFF16A34A), fontWeight = FontWeight.Bold)
                    if (readKind.isNotBlank()) Text("✓ $readKind", color = Color(0xFF16A34A), fontWeight = FontWeight.Bold)
                    if (readSize.isBlank() && cur.hasOpts) Text("📏 اختار المقاس من صفحة شي إن فوق — هيتملى هنا لوحده",
                        color = Color(0xFFD97706), fontWeight = FontWeight.Bold)
                }
                if (!start.bag) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("العدد", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    QtyButton("−", qty > 1) { qty-- }
                    Text("$qty", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, modifier = Modifier.padding(horizontal = 14.dp))
                    QtyButton("+", qty < 20) { qty++ }
                }
                if (phase == 1) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.height(50.dp)) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Text("بنجيب سعر اختيارك من شي إن…")
                } else Button(enabled = allChosen, onClick = {
                    // select the same options on SHEIN's page, then read SHEIN's own price for exactly that choice
                    val changed = groups.withIndex().filter { (gi, g) -> picks[gi] != null && picks[gi] != g.selected }
                    changed.forEach { (gi, _) -> engine.choose(gi, picks[gi]!!) }
                    phase = 1
                    scope.launch {
                        delay(if (changed.isNotEmpty()) 2200 else 400)
                        var tries = 0
                        while (tries++ < 6 && latest()?.retailSar == null) delay(500)
                        unit = latest()?.takeIf { it.url == start.url }?.retailSar ?: start.retailSar
                        phase = if (unit != null) 2 else 0
                    }
                }, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(16.dp)) {
                    Text(if (allChosen) "🇪🇬 احسب السعر بالمصري" else "اختار كل المواصفات الأول", fontWeight = FontWeight.Bold)
                }
            } else {
                // priced: only the result + add (choices hidden; "تعديل" brings them back)
                val u = unit ?: 0.0
                val total = SheinPricing.line(BigDecimal(u.toString()), qty, cfg).lineTotalEgp
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("السعر لحد باب بيتك 🇪🇬", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                    TextButton(onClick = { phase = 0 }) { Text("تعديل") }
                }
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text(Money.egp(total), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                        Text((if (qty > 1) "$qty قطع · " else "") + "+ ${Money.egp(cfg.deliveryFeeEgp)} شحن ثابت للطلب كله", style = MaterialTheme.typography.labelMedium)
                        val chosen = listOf(sizeText.let { if (it.isBlank()) "" else "المقاس: $it" }, kindText).filter { it.isNotBlank() }.joinToString(" · ")
                        if (chosen.isNotBlank()) Text("✓ $chosen", style = MaterialTheme.typography.labelMedium, color = Color(0xFF16A34A))
                    }
                }
                Button(onClick = { onAdd(start, if (start.bag) "" else sizeText, if (start.bag) "" else kindText, qty, u) },
                    modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = INDIGO)) {
                    Text("أضف للسلة 🛒", fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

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

/**
 * Reads (never edits) the page the user is looking at. On a product page — or inside SHEIN's own "انقر للشراء" /
 * size drawer when it is open — returns the product, its regular (highest) price for the chosen option, the chosen
 * size / colour / quantity and whether an option still has to be picked. Cheap on purpose: it runs every 1.5 s.
 * Also listens (once) for taps on SHEIN's camera icon (→ our in-app photo search) and on SHEIN's "add to bag"
 * button when the price is ready (→ our Egyptian price instead of SHEIN's login).
 */
private val READ_JS = """
(function(){
  var D=document;
  if(!window.__dmL&&window.DMCAM){window.__dmL=1;D.addEventListener('click',function(e){var t=e.target;
    for(var i=0;i<6&&t&&t.getAttribute;i++,t=t.parentElement){var c=String((t.className&&t.className.baseVal!==undefined)?t.className.baseVal:(t.className||''));
      var tx=(t.textContent||'').trim();
      if(tx.length<40&&/(أضف إلى|أضف الى|اضف الى|اضف إلى|Add to (Bag|Cart))/i.test(tx)&&window.__dmReady){e.preventDefault();e.stopPropagation();DMCAM.add();return;}}},true);}
  function n(s){return String(s).replace(/[٠-٩]/g,function(d){return '٠١٢٣٤٥٦٧٨٩'.indexOf(d)}).replace(/٫/g,'.').replace(/,/g,'');}
  function vis(e){var r=e.getBoundingClientRect();return r.width>40&&r.height>60&&r.bottom>0&&r.top<innerHeight;}
  var u=location.href, PR='[class*="price"],[class*="Price"]';
  // SHEIN's own option drawer ("انقر للشراء", choose size) when it is open on screen
  var root=null, ds=D.querySelectorAll('[class*="drawer"],[class*="Drawer"],[class*="popup"],[class*="Popup"],[class*="quick-add"],[class*="quickAdd"],[class*="QuickAdd"],[role="dialog"]');
  for(var i=ds.length-1;i>=0;i--){var d=ds[i];if(d.textContent.length<8000&&vis(d)&&d.querySelector(PR)&&/\d/.test(d.textContent)){root=d;break;}}
  var m=u.match(/-p-(\d{5,})/)||u.match(/goods_id=(\d{5,})/)||u.match(/\/goods\/(\d{5,})/), href=u;
  if(root){var a=root.querySelector('a[href*="-p-"]');if(a){var mm=a.href.match(/-p-(\d{5,})/);if(mm){m=mm;href=a.href;}}}
  if(!m){
    window.__dmReady=false;
    // whole bag (shared cart): SHEIN's "retail price" total — never on search / list pages
    if(!/pdsearch|-c-\d|-sc-\d|imgsearch|daily-new|\/(ar\/?)?$/.test(u.split('?')[0])){var bt=(D.body&&D.body.textContent)||'';
      var bm=bt.match(/(سعر التجزئة|Retail Price)[^\d٠-٩]{0,20}([\d٠-٩][\d٠-٩.,٫]*)/);
      if(bm)return JSON.stringify({page:'product',bag:true,gid:'bag',url:u.split('#')[0],title:'باج شي إن',image:'',retail:parseFloat(n(bm[2])),egp:/(EGP|ج\.?\s?م)/.test(bt.slice(0,3000)),cur:bm[0],qty:1});}
    var p0=D.querySelector(PR), its=D.querySelectorAll('a[href*="-p-"],[data-goods-id],[class*="product-card"],[class*="goods-item"]').length, api='';
    if(!its&&window.performance){api=performance.getEntriesByType('resource').filter(function(e){return /fetch|xmlhttp/.test(e.initiatorType)}).slice(-10)
      .map(function(e){return e.name.split('?')[0].replace(/^https:\/\//,'').slice(-55)+':'+(e.responseStatus||0)}).join(' | ');}
    return JSON.stringify({page:'list',cur:p0?p0.textContent.slice(0,30):'',items:its,url:u,len:((D.body&&D.body.textContent)||'').length,api:api});
  }
  var R=root||D, gid=m[1], retail=null, cur='';
  // the product's price block = the first price there; its HIGHEST amount is the regular price (not sale / coupon)
  var pe=Array.prototype.find.call(R.querySelectorAll(PR),function(e){return /\d/.test(e.textContent)&&e.textContent.length<120;});
  if(pe){var box=pe;for(var k=0;k<4&&box.parentElement&&box.parentElement.textContent.length<220;k++)box=box.parentElement;
    cur=box.textContent;var txt=n(cur).replace(/\d+(\.\d+)?\s*%/g,' ').replace(/\d+(\.\d+)?\s*[kK+]/g,' ');
    var nums=(txt.match(/\d+(?:\.\d+)?/g)||[]).map(parseFloat).filter(function(v){return v>=1&&v<100000;});
    if(nums.length)retail=Math.max.apply(null,nums);}
  if(!retail&&window.__dmGid!==gid){window.__dmGid=gid;var html=D.documentElement.innerHTML, j=html.indexOf('"goods_id":"'+gid+'"'); if(j<0)j=html.indexOf('"goods_id":'+gid);
    if(j>=0){var seg=html.slice(j,j+20000), r=seg.match(/"retailPrice"\s*:\s*\{[^{}]*?"amount"\s*:\s*"?([\d.]+)"?[^{}]*?\}/);
      if(r){retail=parseFloat(r[1]);var sy=r[0].match(/"amountWithSymbol"\s*:\s*"([^"]*)"/);if(sy)cur=sy[1];}}}
  var startsFrom=/(تبدأ من|يبدأ من|ابتداء|From|Starting)/i.test(cur);
  var opts=R.querySelectorAll('[class*="size-radio"],[class*="sku-item"],[class*="attr-item"],[class*="saleAttr"] [class*="item"],[class*="sale-attr"] li,[class*="product-intro__size"] [class*="radio"],[class*="size-item"]');
  var picked1=Array.prototype.some.call(opts,function(o){return /active|selected|checked/i.test(String(o.className||''))||o.getAttribute('aria-checked')==='true';});
  // "انقر للشراء" (click to buy) button on the page and no drawer open yet → the type must be chosen there first
  var ctb=false;
  if(!root){ctb=Array.prototype.some.call(D.querySelectorAll('button,[role="button"],[class*="btn"],[class*="Btn"]'),function(e){var t=(e.textContent||'').trim();
    return t.length<30&&/(انقر للشراء|اضغط للشراء|Click to buy|Tap to buy|اختر الخيارات|Select options)/i.test(t)&&e.getBoundingClientRect().width>0;});}
  var mustPick=(opts.length>1&&!picked1)||ctb;
  var egp=/(EGP|ج\.?\s?م|جنيه|E£)/i.test(cur);
  function picked(re){var el=Array.prototype.find.call(R.querySelectorAll('[class*="active"],[class*="selected"],[aria-checked="true"],[aria-selected="true"]'),
    function(e){return re.test(String(e.className||''))||re.test(String((e.parentElement&&e.parentElement.className)||''))});
    if(!el)return '';var im=el.querySelector('img');return ((im&&(im.alt||im.title))||el.getAttribute('aria-label')||el.title||el.textContent||'').trim().slice(0,40);}
  var sizeBox=Array.prototype.find.call(R.querySelectorAll('[class*="size"]'),function(e){return e.children.length>2&&e.textContent.length<400&&/(^|\s)(XXS|XS|S|M|L|XL|XXL|\d{2})(\s|$)/.test(e.textContent);});
  var size=picked(/size/i), color=picked(/colou?r/i);
  var q=1, qi=R.querySelector('[class*="quantity"] input,[class*="Quantity"] input,[class*="qty"] input,input[type="number"]');
  if(qi){var qv=parseInt(n(qi.value),10);if(qv>0&&qv<100)q=qv;}
  else{var qe=Array.prototype.find.call(R.querySelectorAll('[class*="quantity"],[class*="Quantity"],[class*="qty"],[class*="stepper"],[class*="count-num"]'),function(e){return /^\s*[\d٠-٩]{1,2}\s*$/.test(e.textContent)});
    if(qe){var qv2=parseInt(n(qe.textContent),10);if(qv2>0&&qv2<100)q=qv2;}}
  var need=mustPick||(!!sizeBox&&!size)||startsFrom;
  window.__dmReady=!need&&!!retail;
  var t=(root&&((root.querySelector('[class*="name"],[class*="title"]')||{}).textContent))||(D.querySelector('h1')||{}).textContent||(D.querySelector('meta[property="og:title"]')||{}).content||'';
  var img=(root&&((root.querySelector('img')||{}).src))||(D.querySelector('meta[property="og:image"]')||{}).content||'';
  return JSON.stringify({page:'product',cur:String(cur).slice(0,30),gid:gid,url:href.split('#')[0],title:String(t).trim().slice(0,200),image:img,retail:retail,egp:egp,
    size:size,color:color,needSize:need,ctb:ctb,drawer:!!root,qty:q});
})()
""".trimIndent()

/** "اختار دلوقتي": press SHEIN's own "انقر للشراء" button, or scroll to the size choices. */
private val PICK_JS = """
(function(){var c=Array.prototype.filter.call(document.querySelectorAll('button,[role="button"],a,div,span'),function(e){var t=(e.textContent||'').trim();
  return t.length<30&&/(انقر للشراء|اضغط للشراء|Click to buy|Tap to buy|اختر الخيارات|Select options)/i.test(t)&&e.getBoundingClientRect().width>0;});
 var b=c.find(function(e){return e.tagName==='BUTTON'})||c[c.length-1];if(b){b.click();return 'ctb';}
 var s=document.querySelector('[class*="size-radio"],[class*="sku-item"],[class*="attr-item"],[class*="saleAttr"],[class*="sale-attr"],[class*="product-intro__size"],[class*="size-item"]');
 if(s){s.scrollIntoView({block:'center',behavior:'smooth'});return 'scroll';}return 'none';})()
""".trimIndent()

private data class PageProduct(val gid: String, val url: String, val title: String, val image: String?, val retailSar: Double?,
    val currencyOk: Boolean, val size: String, val color: String, val needSize: Boolean, val clickToBuy: Boolean = false,
    val drawer: Boolean = false, val qty: Int = 1, val bag: Boolean = false)

private fun parse(o: JsonObject): PageProduct? {
    if (o["page"]?.jsonPrimitive?.contentOrNull != "product") return null
    fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull.orEmpty()
    return PageProduct(s("gid"), s("url"), s("title"), s("image").ifBlank { null }?.let { if (it.startsWith("//")) "https:$it" else it },
        o["retail"]?.jsonPrimitive?.doubleOrNull?.takeIf { it > 0 }, s("egp") != "true", s("size"), s("color"), s("needSize") == "true",
        s("ctb") == "true", s("drawer") == "true", (o["qty"]?.jsonPrimitive?.intOrNull ?: 1).coerceIn(1, 20), s("bag") == "true")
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
    var painted by remember { mutableStateOf(SheinWeb.painted) }
    var product by remember { mutableStateOf<PageProduct?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var otherCurrency by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var generation by remember { mutableIntStateOf(0) }
    var canBack by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var photoSheet by remember { mutableStateOf(false) }
    var photoBusy by remember { mutableStateOf(false) }
    var pickPopup by remember { mutableStateOf<PageProduct?>(null) }
    var showPrice by remember { mutableStateOf(false) }
    var qtyFor by remember { mutableStateOf("" to 1) }   // quantity the customer set in our panel (per product)
    var fileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val bump = remember { androidx.compose.animation.core.Animatable(1f) }
    val snack = remember { SnackbarHostState() }

    // ── photo search inside our app: the photo → product words (free AI) → SHEIN's own search results
    fun searchPhoto(run: suspend () -> Result<Pair<String, String>>) {
        photoSheet = false; photoBusy = true; landing = false; SheinWeb.landingSeen = true
        scope.launch {
            run().fold({ (q, ar) ->
                product = null
                SheinWeb.get(ctx).loadUrl(searchUrl(q), AR_HEADERS)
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
    fun answer(uris: Array<Uri>?) { fileCallback?.onReceiveValue(uris); fileCallback = null; chooseSheet = false }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> answer(uri?.let { arrayOf(it) }) }
    var shotUri by remember { mutableStateOf<Uri?>(null) }
    val shot = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> answer(if (ok) shotUri?.let { arrayOf(it) } else null) }
    fun shootForShein() {
        val dir = java.io.File(ctx.cacheDir, "photos").apply { mkdirs() }
        val f = java.io.File(dir, "shein_${System.currentTimeMillis()}.jpg")
        shotUri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        shot.launch(shotUri!!)
    }
    var pendingWebCam by remember { mutableStateOf<android.webkit.PermissionRequest?>(null) }
    val camForShein = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        pendingWebCam?.let { r -> if (ok) r.grant(arrayOf(android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE)) else r.deny() }
        pendingWebCam = null
    }
    val camForShot = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) shootForShein() else answer(null) }

    val web = remember(generation) {
        SheinWeb.get(ctx).apply {
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, p: Int) { progress = p }
                override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                    fileCallback?.onReceiveValue(null); fileCallback = callback
                    chooseSheet = true; return true
                }
                override fun onPermissionRequest(request: android.webkit.PermissionRequest) {
                    SheinWeb.log("permission", request.resources.joinToString() + " " + request.origin)
                    val cam = request.resources.contains(android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE)
                    if (!cam || !(request.origin.host ?: "").endsWith("shein.com")) { request.deny(); return }
                    if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.CAMERA) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED) request.grant(arrayOf(android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE))
                    else { pendingWebCam = request; camForShein.launch(android.Manifest.permission.CAMERA) }
                }
                override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean {
                    if (m.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
                        SheinWeb.log("js_error", "${m.message()} @${m.sourceId().substringAfterLast('/')}:${m.lineNumber()}")
                        val u = this@apply.url.orEmpty()
                        if (Regex("ChunkLoadError|Loading (CSS )?chunk .* failed").containsMatchIn(m.message()) && SheinWeb.recovered != u) {
                            SheinWeb.recovered = u; SheinWeb.log("auto_reload", "chunk failed $u"); this@apply.post { this@apply.reload() }
                        }
                    }
                    return true
                }
            }
        }
    }
    DisposableEffect(web) {
        SheinWeb.onLoading = { loading = it; canBack = web.canGoBack() }
        SheinWeb.onPainted = { painted = true }
        SheinWeb.onGone = { generation++ }
        SheinWeb.bridge.onCamera = { photoSheet = true }
        SheinWeb.bridge.onAdd = {
            val p = product
            if (p != null && !p.needSize && p.retailSar != null) { showPrice = true; haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
        }
        web.onResume()
        onDispose {
            web.onPause()   // SHEIN stops animating / playing while you're on another tab
            SheinWeb.onLoading = {}; SheinWeb.onPainted = {}; SheinWeb.onGone = {}
        }
    }

    // read the open product every 1.5 s (price after the size is chosen) + send diagnostics now and then
    LaunchedEffect(web) {
        var tick = 0
        var listUrl = ""; var listSince = 0L; var retried = ""
        while (true) {
            web.evaluateJavascript(READ_JS) { r ->
                val o = runCatching { c.api.json.parseToJsonElement(c.api.json.parseToJsonElement(r).jsonPrimitive.content).jsonObject }.getOrNull()
                val p = o?.let { parse(it) }
                // a results page that stays empty (white) → log it and reload it once
                val lu = o?.get("url")?.jsonPrimitive?.contentOrNull.orEmpty()
                if (o?.get("page")?.jsonPrimitive?.contentOrNull == "list" && (lu.contains("pdsearch") || lu.contains("imgsearch") || lu.contains("picsearch")) && !loading) {
                    val items = o["items"]?.jsonPrimitive?.intOrNull ?: 0
                    if (lu != listUrl) { listUrl = lu; listSince = System.currentTimeMillis() }
                    else if (items == 0 && System.currentTimeMillis() - listSince > 8000 && retried != lu) {
                        retried = lu
                        SheinWeb.log("empty_list", "len=${o["len"]?.jsonPrimitive?.contentOrNull} $lu api=${o["api"]?.jsonPrimitive?.contentOrNull}")
                        web.reload()
                    }
                }
                if (p?.url != product?.url || p?.needSize != product?.needSize) showPrice = showPrice && p?.url == product?.url && p?.needSize == false
                product = p
                if (p != null && !p.needSize && pickPopup != null) pickPopup = null   // the user picked → close our hint
                canBack = web.canGoBack()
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
        if (initialUrl != null) { product = null; message = null; landing = false; web.loadUrl(toSaudi(initialUrl), AR_HEADERS) }
    }
    fun openImageSearch() { product = null; message = null; landing = false; SheinWeb.landingSeen = true; web.loadUrl(IMGSEARCH, AR_HEADERS) }
    LaunchedEffect(message) { if (message != null) { delay(6000); message = null } }
    BackHandler(enabled = !landing && canBack) { web.goBack() }

    fun pasteLink() {
        val u = clipboard.getText()?.text?.let { SheinLink.firstUrl(it) }
        if (u != null && SheinLink.isSheinUrl(u)) { product = null; message = null; landing = false; web.loadUrl(toSaudi(u), AR_HEADERS) }
        else message = "انسخ لينك منتج أو باج من شي إن الأول، وبعدين دوس «الصق لينك»"
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // ── our slim bar: back · home · title · photo search · cart · more (nothing floats over SHEIN's page)
            Surface(color = INDIGO, shadowElevation = 4.dp) {
                Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { web.goBack() }, enabled = canBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", tint = if (canBack) Color.White else Color.White.copy(alpha = 0.3f))
                    }
                    IconButton(onClick = { product = null; web.loadUrl(SHEIN_SA, AR_HEADERS) }) { Icon(Icons.Outlined.Home, "رئيسية شي إن", tint = Color.White) }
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
                            DropdownMenuItem({ Text("جروب عروض مصر") }, { menu = false; openUrl(ctx, GROUP_LINK) },
                                leadingIcon = { Icon(Icons.Outlined.Groups, null, tint = Color(0xFF128C7E)) })
                            DropdownMenuItem({ Text("الصق لينك منتج / باج") }, { menu = false; pasteLink() },
                                leadingIcon = { Icon(Icons.Outlined.ContentPaste, null) })
                            DropdownMenuItem({ Text("دوّر بمنتجات شبه الصورة") }, { menu = false; photoSheet = true },
                                leadingIcon = { Icon(Icons.Outlined.Image, null) })
                            DropdownMenuItem({ Text("إزاي أطلب؟") }, { menu = false; landing = true },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.HelpOutline, null) })
                            DropdownMenuItem({ Text("تحديث الصفحة") }, { menu = false; web.reload() },
                                leadingIcon = { Icon(Icons.Outlined.Refresh, null) })
                        }
                    }
                }
            }
            if (loading || photoBusy) {
                if (progress in 1..99 && !photoBusy) LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth().height(3.dp), color = Gold)
                else LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp), color = Gold)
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
                AndroidView({ (web.parent as? ViewGroup)?.removeView(web); web }, Modifier.fillMaxSize())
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
            // ── the Egyptian price panel (product pages and SHEIN's "انقر للشراء" drawer)
            AnimatedVisibility(product != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                val p = product ?: return@AnimatedVisibility
                val unit = p.retailSar?.takeIf { p.currencyOk && !p.needSize }
                val qty = if (p.bag) 1 else if (qtyFor.first == p.url) qtyFor.second else p.qty
                val total = unit?.let { SheinPricing.line(BigDecimal(it.toString()), qty, cfg).lineTotalEgp }
                Surface(tonalElevation = 6.dp, shadowElevation = 12.dp, color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                        if (!p.bag) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("العدد", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            QtyButton("−", qty > 1) { qtyFor = p.url to (qty - 1) }
                            Text("$qty", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black,
                                modifier = Modifier.padding(horizontal = 16.dp))
                            QtyButton("+", qty < 20) { qtyFor = p.url to (qty + 1) }
                        }
                        if (!showPrice || total == null) {
                            Button(onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                when {
                                    p.needSize -> pickPopup = p
                                    total == null -> message = if (p.bag) "لحظة… بنقرا سعر الباج" else "لحظة… بنقرا السعر من شي إن، دوس تاني بعد ثانية"
                                    else -> { message = null; showPrice = true }
                                }
                            }, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = INDIGO, contentColor = Color.White)) {
                                Text("🇪🇬", style = MaterialTheme.typography.titleLarge)
                                Spacer(Modifier.width(8.dp))
                                Text(if (p.bag) "اعرض سعر الباج كلها بالمصري" else "اعرض السعر بالمصري", fontWeight = FontWeight.Black,
                                    style = MaterialTheme.typography.titleMedium)
                            }
                            val hint = when {
                                p.bag -> null
                                p.clickToBuy -> "👆 دوس «انقر للشراء» في شي إن واختار النوع الأول"
                                p.needSize -> "📏 اختار المقاس واللون (أو العدد) الأول"
                                else -> listOfNotNull(p.size.ifBlank { null }?.let { "المقاس $it" }, p.color.ifBlank { null }?.let { "اللون $it" },
                                    if (qty > 1) "العدد $qty" else null).joinToString(" · ").ifBlank { null }?.let { "✓ $it" }
                            }
                            hint?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = if (p.needSize) Color(0xFFB45309) else Color(0xFF15803D),
                                fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 5.dp)) }
                        } else Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(if (p.bag) "🇪🇬 الباج كلها لحد باب بيتك" else if (qty > 1) "🇪🇬 $qty قطع لحد باب بيتك" else "🇪🇬 السعر لحد باب بيتك",
                                    style = MaterialTheme.typography.labelMedium)
                                Text(Money.egp(total), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black,
                                    color = MaterialTheme.colorScheme.primary)
                                Text("+ ${Money.egp(cfg.deliveryFeeEgp)} شحن ثابت للطلب كله", style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Button(onClick = {
                                busy = true
                                scope.launch {
                                    val r = c.shein.addFromBrowser(p.url, if (p.bag) "باج شي إن كاملة" else p.title, p.image, unit!!,
                                        if (p.bag) "" else p.size, if (p.bag) "" else p.color, qty)
                                    busy = false
                                    if (r is AddResult.Error) message = r.message else {
                                        showPrice = false
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        launch { bump.animateTo(1.6f, androidx.compose.animation.core.tween(160)); bump.animateTo(1f, androidx.compose.animation.core.spring(0.3f)) }
                                        if (snack.showSnackbar("اتضاف للسلة 🛒", "روح للسلة", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) onCart()
                                    }
                                }
                            }, enabled = !busy, modifier = Modifier.height(54.dp), shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = INDIGO)) {
                                Text(if (busy) "لحظة…" else "أضف للسلة 🛒", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                            }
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

    // "pick first" popup
    pickPopup?.let { p ->
        AlertDialog(onDismissRequest = { pickPopup = null },
            icon = { Text("📏", style = MaterialTheme.typography.headlineMedium) },
            title = { Text(if (p.clickToBuy) "اختار النوع الأول" else "اختار المقاس الأول", fontWeight = FontWeight.Black) },
            text = {
                Text(if (p.clickToBuy)
                    "سعر المنتج ده بيتغير حسب النوع اللي تختاره. دوس «انقر للشراء» في صفحة شي إن، اختار النوع والمقاس والعدد، وبعدين دوس «🇪🇬 اعرض السعر بالمصري» — هنحسبلك السعر النهائي بالظبط."
                else "السعر بيتغير حسب المقاس واللون والعدد. اختارهم من صفحة شي إن الأول، وبعدين دوس «🇪🇬 اعرض السعر بالمصري» تاني — هنحسبلك السعر النهائي بالظبط.")
            },
            confirmButton = {
                Button(onClick = { pickPopup = null; web.evaluateJavascript(PICK_JS, null) }, shape = RoundedCornerShape(14.dp)) {
                    Text(if (p.clickToBuy) "👆 افتح «انقر للشراء»" else "👇 وريني الاختيارات")
                }
            },
            dismissButton = { TextButton(onClick = { pickPopup = null }) { Text("تمام") } })
    }

    if (chooseSheet) {
        ModalBottomSheet(onDismissRequest = { answer(null) }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("📷 صورة للبحث في شي إن", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                Text("شي إن هتدوّر بالصورة نفسها وتطلعلك نفس القطعة.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = {
                    if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.CAMERA) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED) shootForShein() else camForShot.launch(android.Manifest.permission.CAMERA)
                }, Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = INDIGO, contentColor = Color.White)) {
                    Icon(Icons.Outlined.CameraAlt, null); Spacer(Modifier.width(8.dp)); Text("صوّر المنتج", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = { chooser.launch("image/*") }, Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp)) {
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
            Text("SHEIN × عروض مصر", color = Gold, fontWeight = FontWeight.Black, style = MaterialTheme.typography.headlineSmall)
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
        Text("SHEIN السعودية × عروض مصر", color = Gold, fontWeight = FontWeight.Black, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text("عروض مصر بتوفرلك منتجات شي إن لحد باب بيتك · 0 جمارك · 0 مخاطرة · وبخصومات لحد 80%", color = Color.White,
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

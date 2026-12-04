package com.dealsmasr.app.ui.shein

import android.content.Context
import android.content.MutableContextWrapper
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import org.json.JSONObject
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebExtension

/** What the SHEIN screen gets from the in-app browser. */
internal class ShopEvents {
    var onLoading: (Boolean) -> Unit = {}
    var onProgress: (Int) -> Unit = {}
    var onPainted: () -> Unit = {}
    var onGone: () -> Unit = {}
    var onAdd: () -> Unit = {}
    /** SHEIN asks for a photo (its photo search): answer with the picked / taken photo, or null. */
    var onFile: ((Array<Uri>?) -> Unit) -> Unit = { it(null) }
    /** SHEIN's page wants the camera: ask Android, then answer. */
    var onCamera: ((Boolean) -> Unit) -> Unit = { it(false) }
}

/** The in-app browser that shows SHEIN. Two engines behind it: our built-in one, and Android's as a fallback. */
internal interface ShopEngine {
    val events: ShopEvents
    val painted: Boolean
    fun view(ctx: Context): View
    fun load(url: String)
    fun back()
    fun canGoBack(): Boolean
    fun reload()
    /** The page as read by assets/dmext/read.js (JSON text), or null. */
    fun read(cb: (String?) -> Unit)
    /** Press SHEIN's «انقر للشراء» / show the size choices. */
    fun pick()
    /** Select option [option] of SHEIN's choice group [group] (size / colour / type) on the page. */
    fun choose(group: Int, option: Int)
    fun resume()
    fun pause()

    companion object {
        /** The built-in engine on 64-bit ARM phones (nearly all phones today); Android's browser otherwise. */
        fun get(ctx: Context): ShopEngine = if (GeckoShop.usable(ctx)) GeckoShop else WebViewShop
        /** Opens SHEIN in the background shortly after the app starts, so the tab shows instantly. */
        // The built-in engine is NOT started at app launch (it made the whole app heavy): it starts when the SHEIN
        // tab opens, behind the "how to order" page. Android's light browser can still be warmed up early.
        fun prewarm(ctx: Context) { if (!GeckoShop.usable(ctx)) SheinWeb.prewarm(ctx) }
    }
}

private fun readJs(ctx: Context): String = ctx.assets.open("dmext/read.js").bufferedReader().use { it.readText() }

// ───────────────────────── fallback: Android's own browser (SheinWeb)
internal object WebViewShop : ShopEngine {
    override val events = ShopEvents()
    override val painted get() = SheinWeb.painted
    private var script: String? = null
    private var web: WebView? = null

    override fun view(ctx: Context): View {
        if (script == null) script = "(function(){" + readJs(ctx) + "\n;return {r:__dmRead,p:__dmPick,c:__dmChoose};})()"
        SheinWeb.onLoading = { events.onLoading(it) }
        SheinWeb.onProgress = { events.onProgress(it) }
        SheinWeb.onPainted = { events.onPainted() }
        SheinWeb.onGone = { web = null; events.onGone() }
        SheinWeb.bridge.onAdd = { events.onAdd() }
        val w = SheinWeb.get(ctx)
        w.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) { events.onProgress(p) }
            override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                events.onFile { callback.onReceiveValue(it) }; return true
            }
            override fun onPermissionRequest(request: android.webkit.PermissionRequest) {
                val cam = request.resources.contains(android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE)
                if (!cam || !(request.origin.host ?: "").endsWith("shein.com")) { request.deny(); return }
                events.onCamera { ok -> if (ok) request.grant(arrayOf(android.webkit.PermissionRequest.RESOURCE_VIDEO_CAPTURE)) else request.deny() }
            }
            override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean {
                if (m.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
                    SheinWeb.log("js_error", "${m.message()} @${m.sourceId().substringAfterLast('/')}:${m.lineNumber()}")
                    val u = w.url.orEmpty()
                    if (Regex("ChunkLoadError|Loading (CSS )?chunk .* failed").containsMatchIn(m.message()) && SheinWeb.recovered != u) {
                        SheinWeb.recovered = u; SheinWeb.log("auto_reload", "chunk failed $u"); w.post { w.reload() }
                    }
                }
                return true
            }
        }
        web = w
        return w
    }
    override fun load(url: String) { web?.loadUrl(url, mapOf("Accept-Language" to "ar-SA,ar;q=0.9")) }
    override fun back() { web?.goBack() }
    override fun canGoBack() = web?.canGoBack() == true
    override fun reload() { web?.reload() }
    override fun read(cb: (String?) -> Unit) {
        val w = web ?: return cb(null)
        w.evaluateJavascript("(function(){var f=$script;return f.r();})()") { r ->
            cb(runCatching { org.json.JSONTokener(r).nextValue() as? String }.getOrNull())
        }
    }
    override fun pick() { web?.evaluateJavascript("(function(){var f=$script;return f.p();})()", null) }
    override fun choose(group: Int, option: Int) { web?.evaluateJavascript("(function(){var f=$script;f.r();return f.c($group,$option);})()", null) }
    override fun resume() { web?.onResume() }
    override fun pause() { web?.onPause() }
}

// ───────────────────────── built-in engine (inside our app; nothing of it is shown to the customer)
internal object GeckoShop : ShopEngine {
    override val events = ShopEvents()
    override var painted = false; private set
    private var runtime: GeckoRuntime? = null
    private var session: GeckoSession? = null
    private var gview: GeckoView? = null
    private var wrap: MutableContextWrapper? = null
    private var ext: WebExtension? = null
    private var port: WebExtension.Port? = null
    @Volatile private var last: String? = null
    private var back = false
    private var url = "https://ar.shein.com/"
    private var broken = false
    private var recovered = ""
    private var saved: GeckoSession.SessionState? = null   // page + history, to reopen exactly where the customer was

    /** Stop using the built-in engine for this app session (Android's browser takes over). */
    fun giveUp() { broken = true; runCatching { session?.setActive(false) } }

    fun usable(ctx: Context): Boolean {
        if (broken) return false
        val prefs = ctx.getSharedPreferences("shop_engine", Context.MODE_PRIVATE)
        if (prefs.getBoolean("broken", false)) return false
        // the app died while the engine was starting last time → count it; after 2 such starts use Android's browser
        if (runtime == null && prefs.getBoolean("starting", false)) {
            val n = prefs.getInt("start_fails", 0) + 1
            prefs.edit().putInt("start_fails", n).putBoolean("starting", false).apply()
            SheinWeb.log("engine_start_fail", "count=$n")
            if (n >= 2) { prefs.edit().putBoolean("broken", true).apply(); return false }
        }
        // the engine's own libraries must really be on this phone for this app process (an x86 / 32-bit process, or a
        // phone that didn't unpack them, would crash on start) — otherwise Android's browser is used
        val libs = java.io.File(ctx.applicationInfo.nativeLibraryDir ?: "")
        return android.os.Process.is64Bit() && android.os.Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a") &&
            java.io.File(libs, "libmozglue.so").exists() && java.io.File(libs, "libxul.so").exists()
    }

    private fun fail(ctx: Context, t: Throwable) {
        broken = true
        ctx.getSharedPreferences("shop_engine", Context.MODE_PRIVATE).edit().putBoolean("broken", true).apply()
        SheinWeb.log("engine_fail", t.toString().take(300))
    }

    private fun started(ctx: Context) =
        ctx.getSharedPreferences("shop_engine", Context.MODE_PRIVATE).edit().putBoolean("starting", false).putInt("start_fails", 0).apply()

    private fun runtime(ctx: Context): GeckoRuntime = runtime ?: run {
        ctx.getSharedPreferences("shop_engine", Context.MODE_PRIVATE).edit().putBoolean("starting", true).commit()
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ started(ctx) }, 20_000)   // alive 20 s → it's fine
        GeckoRuntime.create(ctx.applicationContext,
        GeckoRuntimeSettings.Builder()
            .locales(arrayOf("ar-SA", "ar", "en-US"))
            .contentBlocking(ContentBlocking.Settings.Builder()
                // ads + analytics only: blocking more (fingerprinting / social) made SHEIN ask "are you human" more often
                .antiTracking(ContentBlocking.AntiTracking.NONE)   // SHEIN exactly as a normal browser sees it → far fewer "are you human" checks
                .cookieBannerHandlingMode(ContentBlocking.CookieBannerMode.COOKIE_BANNER_MODE_REJECT)
                .build())
            .consoleOutput(false)
            .aboutConfigEnabled(false)
            .build()).also { rt ->
        runtime = rt
        SheinWeb.log("engine", "gecko ${org.mozilla.geckoview.BuildConfig.MOZILLA_VERSION}")
        rt.webExtensionController.ensureBuiltIn("resource://android/assets/dmext/", "shop@dealsmasr.app").accept(
            { e -> ext = e; session?.let { s -> attach(s) } },
            { t -> SheinWeb.log("engine_ext", t.toString().take(300)) })
    } }

    private val portDelegate = object : WebExtension.PortDelegate {
        override fun onPortMessage(message: Any, port: WebExtension.Port) {
            val m = message as? JSONObject ?: return
            when (m.optString("t")) {
                "read" -> last = m.optString("d").ifBlank { null }
                "add" -> events.onAdd()
                "chunk" -> if (recovered != url) { recovered = url; SheinWeb.log("auto_reload", "chunk failed $url"); session?.reload() }
            }
        }
        override fun onDisconnect(port: WebExtension.Port) { if (this@GeckoShop.port === port) this@GeckoShop.port = null }
    }

    private fun attach(s: GeckoSession) {
        val e = ext ?: return
        s.webExtensionController.setMessageDelegate(e, object : WebExtension.MessageDelegate {
            override fun onConnect(p: WebExtension.Port) { port = p; p.setDelegate(portDelegate) }
        }, "browser")
    }

    private fun host(u: String) = runCatching { Uri.parse(u).host.orEmpty() }.getOrDefault("")
    private fun sheinHost(h: String) = h.endsWith("shein.com") || h.endsWith("shein.top") || h.endsWith("ltwebstatic.com")

    private fun newSession(ctx: Context): GeckoSession = GeckoSession(
        GeckoSessionSettings.Builder().usePrivateMode(false)
            .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
            .viewportMode(GeckoSessionSettings.VIEWPORT_MODE_MOBILE).build()).apply {
        navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLoadRequest(session: GeckoSession, request: GeckoSession.NavigationDelegate.LoadRequest): GeckoResult<AllowOrDeny>? {
                val u = Uri.parse(request.uri)
                if (u.scheme in setOf("about", "data", "blob", "resource")) return GeckoResult.allow()
                if (u.scheme != "https" || !sheinHost(u.host.orEmpty())) { SheinWeb.log("blocked_nav", request.uri.take(300)); return GeckoResult.deny() }
                val sa = toSaudi(request.uri)
                if (sa != request.uri) { session.loadUri(sa); return GeckoResult.deny() }
                return GeckoResult.allow()
            }
            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
                if (sheinHost(host(uri))) session.loadUri(toSaudi(uri))   // "open in new tab" → same page
                return null
            }
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) { back = canGoBack }
        }
        progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                this@GeckoShop.url = url; last = null; events.onLoading(true)
            }
            override fun onPageStop(session: GeckoSession, success: Boolean) {
                events.onLoading(false); painted = true; events.onPainted()
                if (url.startsWith("https")) SheinWeb.lastUrl = url
            }
            override fun onProgressChange(session: GeckoSession, progress: Int) { events.onProgress(progress) }
            override fun onSessionStateChange(session: GeckoSession, sessionState: GeckoSession.SessionState) { saved = sessionState }
        }
        contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onFirstContentfulPaint(session: GeckoSession) { painted = true; events.onPainted(); wrap?.let { started(it) } }
            override fun onCrash(session: GeckoSession) { SheinWeb.log("renderer_gone", "gecko crash $url"); restart() }
            override fun onKill(session: GeckoSession) { SheinWeb.log("renderer_gone", "gecko killed $url"); restart() }
        }
        promptDelegate = object : GeckoSession.PromptDelegate {
            override fun onFilePrompt(session: GeckoSession, prompt: GeckoSession.PromptDelegate.FilePrompt): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                val r = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                events.onFile { uris ->
                    val src = uris?.firstOrNull()
                    if (src == null) { r.complete(prompt.dismiss()); return@onFile }
                    // copy the photo off the main thread, then hand it to SHEIN's page (the page waits for this answer)
                    Thread {
                        val f = copyToFile(src)
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            SheinWeb.log("file_confirm", if (f == null) "copy failed" else "ok")
                            r.complete(if (f == null) prompt.dismiss() else prompt.confirm(ctx.applicationContext, f))
                        }
                    }.start()
                }
                return r
            }
            override fun onChoicePrompt(session: GeckoSession, prompt: GeckoSession.PromptDelegate.ChoicePrompt): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                // a <select> list on SHEIN's page → a simple list of our own
                val act = wrap?.baseContext ?: return null
                val r = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val items = prompt.choices.flatMap { c -> c.items?.toList() ?: listOf(c) }.filter { !it.separator && !it.disabled }
                if (items.isEmpty()) return null
                android.app.AlertDialog.Builder(act)
                    .setItems(items.map { it.label }.toTypedArray()) { _, i -> r.complete(prompt.confirm(items[i])) }
                    .setOnCancelListener { r.complete(prompt.dismiss()) }
                    .show()
                return r
            }
        }
        permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onAndroidPermissionsRequest(session: GeckoSession, permissions: Array<out String>?, callback: GeckoSession.PermissionDelegate.Callback) {
                if (permissions?.contains(android.Manifest.permission.CAMERA) == true) events.onCamera { ok -> if (ok) callback.grant() else callback.reject() }
                else callback.reject()
            }
            override fun onMediaPermissionRequest(session: GeckoSession, uri: String, video: Array<out GeckoSession.PermissionDelegate.MediaSource>?,
                                                  audio: Array<out GeckoSession.PermissionDelegate.MediaSource>?, callback: GeckoSession.PermissionDelegate.MediaCallback) {
                val v = video?.firstOrNull()
                if (v == null || !sheinHost(host(uri))) callback.reject() else callback.grant(v, null)
            }
        }
        open(runtime(ctx))
        attach(this)
        saved?.let { restoreState(it) } ?: loadUri(url)
    }

    private fun copyToFile(uri: Uri): Uri? = runCatching {
        val ctx = wrap?.baseContext ?: return null
        if (uri.scheme == "file") return uri
        val dir = java.io.File(ctx.cacheDir, "photos").apply { mkdirs() }
        val f = java.io.File(dir, "upload_${System.currentTimeMillis()}.jpg")
        ctx.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { i.copyTo(it) } } ?: return null
        Uri.fromFile(f)
    }.getOrNull()

    private fun restart() {
        val ctx = wrap ?: return
        runCatching { session?.close() }
        session = null; painted = false; port = null
        runCatching { val s = newSession(ctx); session = s; gview?.setSession(s) }.onFailure { fail(ctx, it) }
        events.onGone()
    }

    /** Starts the engine and opens SHEIN in the background (called shortly after the app starts). */
    fun prewarm(ctx: Context) { runCatching { view(ctx) }.onFailure { fail(ctx, it) } }

    override fun view(ctx: Context): View {
        gview?.let { wrap?.baseContext = ctx; return it }
        val w = MutableContextWrapper(ctx).also { wrap = it }
        val s = session ?: newSession(w).also { session = it }
        return GeckoView(w).apply { setSession(s) }.also { gview = it }
    }
    override fun load(url: String) { this.url = url; session?.loadUri(url) }
    override fun back() { session?.goBack() }
    override fun canGoBack() = back
    override fun reload() { session?.reload() }
    override fun read(cb: (String?) -> Unit) = cb(last)
    override fun pick() { runCatching { port?.postMessage(JSONObject().put("t", "pick")) } }
    override fun choose(group: Int, option: Int) { runCatching { port?.postMessage(JSONObject().put("t", "choose").put("g", group).put("o", option)) } }
    override fun resume() { session?.setActive(true) }
    override fun pause() { session?.setActive(false) }
}

/** Detaches the browser view from its old place before showing it again. */
internal fun View.detach(): View { (parent as? ViewGroup)?.removeView(this); return this }

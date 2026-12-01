package com.dealsmasr.app

import android.app.Application
import android.content.Context
import com.dealsmasr.app.data.DealsRepository
import com.dealsmasr.app.data.SettingsStore
import com.dealsmasr.app.data.SheinRepository
import com.dealsmasr.app.data.local.AppDatabase
import com.dealsmasr.app.data.remote.ApiProvider
import com.dealsmasr.app.work.Notifier
import com.dealsmasr.app.work.WorkScheduler
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Manual DI: one container per process. */
class AppContainer(context: Context) {
    val api = ApiProvider()
    val db = AppDatabase.build(context)
    val settings = SettingsStore(context, api.json)
    val appScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
    val sessionStore = com.dealsmasr.app.data.auth.SessionStore(context, api.json)
    val supabase = com.dealsmasr.app.data.auth.Supabase(sessionStore, api.json)
    val auth = com.dealsmasr.app.data.auth.AuthRepository(supabase, sessionStore, settings, api.json, appScope)
    val admin = com.dealsmasr.app.data.auth.AdminRepository(supabase, api.json)
    val interests = com.dealsmasr.app.core.Interests(settings, api.json)
    val deals = DealsRepository(supabase, api.json, settings, db.deals(), db.favorites(), db.alerts(), interests)
    val shein = SheinRepository(context, supabase, api, settings, db.cart(), db.orders())
    val realtime = com.dealsmasr.app.data.realtime.RealtimeClient(supabase, api.json, appScope)
}

class DealsApp : Application(), coil.ImageLoaderFactory {
    /** One shared image loader: memory + 250 MB disk cache, half-size colour format, short fade. */
    override fun newImageLoader(): coil.ImageLoader = coil.ImageLoader.Builder(this)
        .memoryCache { coil.memory.MemoryCache.Builder(this).maxSizePercent(0.20).build() }
        .diskCache { coil.disk.DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(250L * 1024 * 1024).build() }
        .allowRgb565(true)
        .crossfade(150)
        .respectCacheHeaders(false)
        .build()

    private fun isMainProcess(): Boolean =
        if (android.os.Build.VERSION.SDK_INT >= 28) Application.getProcessName() == packageName
        else (getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).runningAppProcesses
            ?.firstOrNull { it.pid == android.os.Process.myPid() }?.processName?.let { it == packageName } ?: true

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // The SHEIN tab's browser engine runs its pages in helper processes of this app; Android starts this class in
        // each of them too. Only the app's main process sets up the app (database, notifications, …) — doing it in
        // the helpers crashed them (and the app) and left SHEIN stuck loading.
        if (!isMainProcess()) return
        // any crash: keep its first lines, send them to our server on the next start (to fix it quickly)
        val crashPrefs = getSharedPreferences("crash", MODE_PRIVATE)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { crashPrefs.edit().putString("last", (android.util.Log.getStackTraceString(e)).take(1500)).commit() }
            previous?.uncaughtException(t, e)
        }
        com.dealsmasr.app.ui.i18n.MlTranslate.init(this)
        container = AppContainer(this)
        Notifier.createChannels(this)
        WorkScheduler.schedule(this)
        // Push (FCM): register this phone + subscribe to the user's discount threshold whenever login/settings change.
        val c = container
        c.auth.beforeSignOut = { com.dealsmasr.app.push.Push.unregister(this, c.supabase) }
        crashPrefs.getString("last", null)?.let { trace ->
            c.appScope.launch {
                runCatching {
                    c.supabase.fn("api", kotlinx.serialization.json.buildJsonObject {
                        put("action", kotlinx.serialization.json.JsonPrimitive("client_log")); put("app", kotlinx.serialization.json.JsonPrimitive(BuildConfig.VERSION_NAME))
                        put("logs", kotlinx.serialization.json.buildJsonArray { add(kotlinx.serialization.json.buildJsonObject {
                            put("kind", kotlinx.serialization.json.JsonPrimitive("app_crash")); put("message", kotlinx.serialization.json.JsonPrimitive(trace)) }) })
                    })
                    crashPrefs.edit().remove("last").apply()
                }
            }
        }
        c.appScope.launch {
            combine(c.auth.state, c.settings.settings.map { it.notificationsEnabled to it.notifyMinPct }.distinctUntilChanged()) { a, n -> a to n }
                .collect { (a, _) -> if (a is com.dealsmasr.app.data.auth.AuthState.SignedIn) com.dealsmasr.app.push.Push.sync(this@DealsApp) }
        }
    }
}

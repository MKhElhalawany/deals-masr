package com.dealsmasr.app.core

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * «حدّث» inside the app: the new APK is downloaded here (with progress) and handed straight to Android's installer
 * (PackageInstaller session) — no browser, no Downloads folder, no opening the file by hand.
 * Android always asks the owner of the phone once («السماح من المصدر ده» + «تحديث؟»). After the app has installed
 * itself once, Android 12+ lets later updates go through without that question.
 */
object SelfUpdate {
    sealed interface State {
        data object Idle : State
        data class Downloading(val pct: Int) : State
        data object Installing : State
        data class Failed(val msg: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    internal fun set(s: State) { _state.value = s }

    suspend fun start(ctx: Context, url: String) {
        if (_state.value is State.Downloading || _state.value is State.Installing) return
        val app = ctx.applicationContext
        _state.value = State.Downloading(0)
        runCatching {
            withContext(Dispatchers.IO) {
                val pi = app.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(app.packageName)
                    if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
                val id = pi.createSession(params)
                pi.openSession(id).use { session ->
                    // GitHub's release link redirects (https → https), which HttpURLConnection follows by itself
                    val c = URL(url).openConnection() as HttpURLConnection
                    c.instanceFollowRedirects = true; c.connectTimeout = 15_000; c.readTimeout = 30_000
                    if (c.responseCode != 200) error("http ${c.responseCode}")
                    val total = c.contentLengthLong
                    session.openWrite("app.apk", 0, if (total > 0) total else -1).use { out ->
                        c.inputStream.use { inp ->
                            val buf = ByteArray(64 * 1024); var done = 0L; var last = -1
                            while (true) {
                                val n = inp.read(buf); if (n < 0) break
                                out.write(buf, 0, n); done += n
                                val pct = if (total > 0) (done * 100 / total).toInt() else 0
                                if (pct != last) { last = pct; _state.value = State.Downloading(pct) }
                            }
                            session.fsync(out)
                        }
                    }
                    _state.value = State.Installing
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                    val cb = PendingIntent.getBroadcast(app, id, Intent(app, UpdateResultReceiver::class.java), flags)
                    session.commit(cb.intentSender)
                }
            }
        }.onFailure { _state.value = State.Failed("التحميل وقف — اتأكد من النت وجرّب تاني") }
    }
}

/** Android's answer about the install: show its confirmation screen when it needs one, or report a failure. */
class UpdateResultReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    else intent.getParcelableExtra(Intent.EXTRA_INTENT)) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { ctx.startActivity(confirm) }
            }
            PackageInstaller.STATUS_SUCCESS -> SelfUpdate.set(SelfUpdate.State.Idle)   // the app restarts on the new version
            PackageInstaller.STATUS_FAILURE_ABORTED -> SelfUpdate.set(SelfUpdate.State.Idle)   // the user said «لأ»
            else -> SelfUpdate.set(SelfUpdate.State.Failed("التحديث ماتمّش — جرّب تاني"))
        }
    }
}

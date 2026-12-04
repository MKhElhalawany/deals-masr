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
 * «حدّث» inside the app: only the changes are downloaded (a small patch) when possible, else the new APK; either way
 * it is handed straight to Android's installer
 * (PackageInstaller session) — no browser, no Downloads folder, no opening the file by hand.
 * Android always asks the owner of the phone once («السماح من المصدر ده» + «تحديث؟»). After the app has installed
 * itself once, Android 12+ lets later updates go through without that question.
 */
object SelfUpdate {
    sealed interface State {
        data object Idle : State
        /** [mb] = size of what is being downloaded (a small patch, or the whole app when no patch fits) */
        data class Downloading(val pct: Int, val mb: Double = 0.0, val small: Boolean = false) : State
        /** building the new version on the phone from the installed one + the patch */
        data class Preparing(val pct: Int) : State
        data object Installing : State
        /** Android wants the owner to confirm («تحديث؟») — the app's screen opens it */
        data class Confirm(val intent: Intent) : State
        data class Failed(val msg: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    internal fun set(s: State) { _state.value = s }

    private fun busy() = _state.value.let { it is State.Downloading || it is State.Preparing || it is State.Installing || it is State.Confirm }

    suspend fun start(ctx: Context, url: String) {
        if (busy()) return
        val app = ctx.applicationContext
        _state.value = State.Downloading(0)
        val ok = runCatching { withContext(Dispatchers.IO) { deltaUpdate(app, url) } }.getOrDefault(false)
        if (ok) return
        // no patch for this version (or it didn't check out) → the whole app, as before
        _state.value = State.Downloading(0)
        runCatching { withContext(Dispatchers.IO) { fullUpdate(app, url) } }
            .onFailure { _state.value = State.Failed("التحميل وقف — اتأكد من النت وجرّب تاني") }
    }

    private fun open(url: String): HttpURLConnection =
        // GitHub's release link redirects (https → https), which HttpURLConnection follows by itself
        (URL(url).openConnection() as HttpURLConnection).apply { instanceFollowRedirects = true; connectTimeout = 15_000; readTimeout = 30_000 }

    private fun newSession(app: Context): Pair<PackageInstaller, Int> {
        val pi = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        return pi to pi.createSession(params)
    }

    private fun commit(app: Context, session: PackageInstaller.Session, id: Int) {
        _state.value = State.Installing
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        val cb = PendingIntent.getBroadcast(app, id, Intent(app, UpdateResultReceiver::class.java), flags)
        session.commit(cb.intentSender)
    }

    /** Whole APK straight into Android's installer. */
    private fun fullUpdate(app: Context, url: String) {
        val (pi, id) = newSession(app)
        pi.openSession(id).use { session ->
            val c = open(url)
            if (c.responseCode != 200) error("http ${c.responseCode}")
            val total = c.contentLengthLong
            val mb = total / 1_048_576.0
            session.openWrite("app.apk", 0, if (total > 0) total else -1).use { out ->
                c.inputStream.use { inp ->
                    val buf = ByteArray(64 * 1024); var done = 0L; var last = -1
                    while (true) {
                        val n = inp.read(buf); if (n < 0) break
                        out.write(buf, 0, n); done += n
                        val pct = if (total > 0) (done * 100 / total).toInt() else 0
                        if (pct != last) { last = pct; _state.value = State.Downloading(pct, mb) }
                    }
                    session.fsync(out)
                }
            }
            commit(app, session, id)
        }
    }

    /**
     * Only the changes: the server publishes, next to each new APK, a patch from each recent version
     * («patch-<first 16 hex of the old APK's SHA-256>.lqdp», usually a few MB instead of the whole app).
     * The phone rebuilds the new APK from the installed one + the patch, checks its SHA-256, and installs it.
     * Returns false (→ full download) when there is no patch for this phone's version or anything doesn't match.
     */
    private fun deltaUpdate(app: Context, apkUrl: String): Boolean {
        val ai = app.applicationInfo
        if (!ai.splitSourceDirs.isNullOrEmpty()) return false
        val base = java.io.File(ai.sourceDir)
        val baseSha = sha256(base)
        val patchUrl = apkUrl.substringBeforeLast('/') + "/patch-" + hex(baseSha).take(16) + ".lqdp"
        val c = open(patchUrl)
        if (c.responseCode != 200) { c.disconnect(); return false }
        val total = c.contentLengthLong
        val mb = total / 1_048_576.0
        val patch = java.io.File(app.cacheDir, "update.lqdp")
        patch.outputStream().use { out ->
            c.inputStream.use { inp ->
                val buf = ByteArray(64 * 1024); var done = 0L; var last = -1
                while (true) {
                    val n = inp.read(buf); if (n < 0) break
                    out.write(buf, 0, n); done += n
                    val pct = if (total > 0) (done * 100 / total).toInt() else 0
                    if (pct != last) { last = pct; _state.value = State.Downloading(pct, mb, small = true) }
                }
            }
        }
        try {
            _state.value = State.Preparing(0)
            val (pi, id) = newSession(app)
            val session = pi.openSession(id)
            val good = runCatching { applyPatch(base, baseSha, patch, session) }.getOrDefault(false)
            if (!good) { runCatching { session.abandon() }; return false }
            session.use { commit(app, it, id) }
            return true
        } finally { patch.delete() }
    }

    /** Patch format (LQDP1): magic(8) · new size · ctrl len · diff len (int64 LE) · old SHA-256 · new SHA-256 ·
     *  zlib(ctrl) · zlib(diff) · zlib(extra) — the bsdiff algorithm with zlib instead of bzip2. */
    private fun applyPatch(base: java.io.File, baseSha: ByteArray, patch: java.io.File, session: PackageInstaller.Session): Boolean {
        val head = ByteArray(8 + 24 + 64)
        java.io.DataInputStream(patch.inputStream()).use { it.readFully(head) }
        if (String(head, 0, 5, Charsets.US_ASCII) != "LQDP1") return false
        val bb = java.nio.ByteBuffer.wrap(head).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val newSize = bb.getLong(8); val ctrlLen = bb.getLong(16); val diffLen = bb.getLong(24)
        if (!head.copyOfRange(32, 64).contentEquals(baseSha)) return false
        val wantSha = head.copyOfRange(64, 96)
        val hdr = head.size.toLong()
        fun stream(at: Long) = java.io.BufferedInputStream(java.util.zip.InflaterInputStream(
            java.io.FileInputStream(patch).also { it.channel.position(at) }), 256 * 1024)
        val md = java.security.MessageDigest.getInstance("SHA-256")
        stream(hdr).use { ctrl -> stream(hdr + ctrlLen).use { diff -> stream(hdr + ctrlLen + diffLen).use { extra ->
        java.io.RandomAccessFile(base, "r").use { old ->
        session.openWrite("app.apk", 0, newSize).use { out ->
            val oldLen = old.length()
            val d = ByteArray(64 * 1024); val o = ByteArray(64 * 1024); val t = ByteArray(24)
            var oldPos = 0L; var newPos = 0L; var last = -1
            fun readFully(s: java.io.InputStream, b: ByteArray, n: Int) { var r = 0; while (r < n) { val k = s.read(b, r, n - r); if (k < 0) error("short patch"); r += k } }
            fun off(i: Int): Long { var v = 0L; for (j in 7 downTo 0) v = (v shl 8) or (t[i + j].toLong() and 0xff); return if (v < 0) -(v and Long.MAX_VALUE) else v }
            while (newPos < newSize) {
                readFully(ctrl, t, 24)
                val x = off(0); val y = off(8); val z = off(16)
                if (x < 0 || y < 0 || newPos + x + y > newSize) return false
                var left = x
                while (left > 0) {   // diff bytes + the old app's bytes at the same place
                    val n = minOf(left, d.size.toLong()).toInt()
                    readFully(diff, d, n)
                    java.util.Arrays.fill(o, 0, n, 0)
                    val from = maxOf(oldPos, 0L); val to = minOf(oldPos + n, oldLen)
                    if (to > from) { old.seek(from); old.readFully(o, (from - oldPos).toInt(), (to - from).toInt()) }
                    for (k in 0 until n) d[k] = (d[k] + o[k]).toByte()
                    out.write(d, 0, n); md.update(d, 0, n)
                    left -= n; oldPos += n; newPos += n
                }
                left = y
                while (left > 0) {   // brand-new bytes
                    val n = minOf(left, d.size.toLong()).toInt()
                    readFully(extra, d, n)
                    out.write(d, 0, n); md.update(d, 0, n)
                    left -= n; newPos += n
                }
                oldPos += z
                val pct = (newPos * 100 / newSize).toInt()
                if (pct != last) { last = pct; _state.value = State.Preparing(pct) }
            }
            if (!md.digest().contentEquals(wantSha)) return false
            session.fsync(out)
        } } } } }
        return true
    }

    private fun sha256(f: java.io.File): ByteArray {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val b = ByteArray(256 * 1024); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
        return md.digest()
    }
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
}

/** Android's answer about the install: show its confirmation screen when it needs one, or report a failure. */
class UpdateResultReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = (if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    else intent.getParcelableExtra(Intent.EXTRA_INTENT)) ?: return
                // the open screen launches it (an app in front may open screens; a background receiver often may not)
                SelfUpdate.set(SelfUpdate.State.Confirm(confirm))
            }
            PackageInstaller.STATUS_SUCCESS -> SelfUpdate.set(SelfUpdate.State.Idle)   // the app restarts on the new version
            PackageInstaller.STATUS_FAILURE_ABORTED -> SelfUpdate.set(SelfUpdate.State.Idle)   // the user said «لأ»
            else -> SelfUpdate.set(SelfUpdate.State.Failed("التحديث ماتمّش — جرّب تاني"))
        }
    }
}

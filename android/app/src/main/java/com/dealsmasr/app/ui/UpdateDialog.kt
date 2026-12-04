package com.dealsmasr.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dealsmasr.app.core.SelfUpdate
import com.dealsmasr.app.core.UpdateCheck
import com.dealsmasr.app.ui.i18n.Text
import kotlinx.coroutines.launch

/**
 * «فيه نسخة جديدة»: looked up every time the app comes to the front; «حدّث دلوقتي» downloads only the changes
 * (or the whole app when needed) and installs it from inside the app — progress shown right here.
 */
@Composable
fun UpdateDialog() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf<String?>(null) }
    var later by remember { mutableStateOf(false) }   // «بعدين» → until the app is opened again
    val st by SelfUpdate.state.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch { runCatching { UpdateCheck.newer(ctx) }.getOrNull()?.let { url = it } }
    }
    // Android's «تحديث؟» screen, opened by the app that is on the screen
    LaunchedEffect(st) {
        (st as? SelfUpdate.State.Confirm)?.let { c -> runCatching { ctx.startActivity(c.intent) } }
    }

    val u = url ?: return
    val working = st is SelfUpdate.State.Downloading || st is SelfUpdate.State.Preparing ||
        st is SelfUpdate.State.Installing || st is SelfUpdate.State.Confirm
    if (later && !working) return

    AlertDialog(
        onDismissRequest = { if (!working) later = true },
        title = { Text("🚀 نسخة جديدة من لُقطة") },
        text = {
            Column {
                val (msg, pct) = when (val s = st) {
                    is SelfUpdate.State.Downloading ->
                        ((if (s.small) "بيحمّل التعديلات بس" else "بيحمّل النسخة") +
                            (if (s.mb > 0) " (%.1f ميجا)".format(s.mb) else "") + "… ${s.pct}%") to s.pct
                    is SelfUpdate.State.Preparing -> "بيجهّز النسخة الجديدة… ${s.pct}%" to s.pct
                    SelfUpdate.State.Installing -> "بيتثبّت…" to null
                    is SelfUpdate.State.Confirm -> "دوس «تحديث» في رسالة أندرويد عشان يكمّل" to null
                    is SelfUpdate.State.Failed -> s.msg to null
                    else -> "فيها مميزات وتصليحات. التحديث بيتم من جوه التطبيق وبينزّل التعديلات بس." to null
                }
                Text(msg, style = MaterialTheme.typography.bodyMedium)
                if (pct != null) LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                else if (working) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
            }
        },
        confirmButton = {
            when (val s = st) {
                is SelfUpdate.State.Confirm -> Button(onClick = { runCatching { ctx.startActivity(s.intent) } }) { Text("كمّل التحديث") }
                else -> Button(enabled = !working, onClick = { scope.launch { SelfUpdate.start(ctx, u) } }) {
                    Text(if (st is SelfUpdate.State.Failed) "جرّب تاني" else "حدّث دلوقتي")
                }
            }
        },
        dismissButton = { if (!working) TextButton(onClick = { later = true }) { Text("بعدين") } },
    )
}

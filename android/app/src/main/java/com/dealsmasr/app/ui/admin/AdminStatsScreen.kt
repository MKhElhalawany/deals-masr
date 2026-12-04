package com.dealsmasr.app.ui.admin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.dealsmasr.app.ui.appContainer
import kotlinx.serialization.json.*

/** 📊 owner-only numbers (the server refuses anyone who isn't admin) */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminStatsScreen(onBack: () -> Unit) {
    val c = appContainer()
    var data by remember { mutableStateOf<JsonObject?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) {
        error = null
        runCatching { c.deals.adminStats() }.onSuccess { data = it }.onFailure { error = "مقدرناش نجيب الأرقام: ${it.message?.take(80)}" }
    }
    Scaffold(topBar = {
        TopAppBar(expandedHeight = 50.dp, windowInsets = WindowInsets(0, 0, 0, 0), title = { Text("📊 إحصائيات لُقطة") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") } },
            actions = { TextButton(onClick = { reload++ }) { Text("تحديث") } })
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            val d = data ?: run { if (error == null) CircularProgressIndicator(); return@Column }
            fun n(k: String) = d[k]?.jsonPrimitive?.longOrNull ?: d[k]?.jsonPrimitive?.doubleOrNull?.toLong() ?: 0L
            Group("👥 المستخدمين") {
                Tiles("الكل" to n("users_total"), "جداد النهارده" to n("users_today"), "جداد 7 أيام" to n("users_7d"))
                Tiles("نشطين النهارده" to n("active_today"), "نشطين 7 أيام" to n("active_7d"))
            }
            Group("🛍️ طلبات شي إن") {
                Tiles("طلبات 7 أيام" to n("orders_7d"), "مبيعات 30 يوم (ج.م)" to n("sales_30d_egp"))
                val st = d["orders_by_status"]?.jsonObject.orEmpty()
                if (st.isNotEmpty()) Text(st.entries.joinToString(" · ") { "${statusAr(it.key)}: ${it.value.jsonPrimitive.content}" },
                    style = MaterialTheme.typography.bodySmall)
            }
            Group("🔥 العروض") {
                Tiles("عروض شغالة" to n("deals_active"), "جديدة 24 ساعة" to n("deals_new_24h"))
                Tiles("مشاركات مستنية" to n("shares_pending"), "تفاعلات 7 أيام" to n("reactions_7d"))
            }
            Group("🔎 أكتر حاجات اتدوّر عليها (7 أيام)") {
                val ts = d["top_searches"]?.jsonArray.orEmpty()
                if (ts.isEmpty()) Text("لسه مفيش", style = MaterialTheme.typography.bodySmall)
                ts.forEachIndexed { i, e -> val o = e.jsonObject
                    Row { Text("${i + 1}. ${o["q"]?.jsonPrimitive?.content}", Modifier.weight(1f)); Text("${o["n"]?.jsonPrimitive?.content}", fontWeight = FontWeight.Bold) } }
            }
            Group("👀 أكتر عروض اتفتحت (7 أيام)") {
                val td = d["top_deals"]?.jsonArray.orEmpty()
                if (td.isEmpty()) Text("لسه مفيش", style = MaterialTheme.typography.bodySmall)
                td.forEachIndexed { i, e -> val o = e.jsonObject
                    Row { Text("${i + 1}. ${o["title"]?.jsonPrimitive?.contentOrNull ?: "عرض اتشال"}", Modifier.weight(1f), maxLines = 1)
                        Text("${o["n"]?.jsonPrimitive?.content}", fontWeight = FontWeight.Bold) } }
            }
        }
    }
}

private fun statusAr(s: String) = when (s) {
    "pending" -> "جديد"; "confirmed" -> "متأكد"; "ordered" -> "اتطلب"; "shipped" -> "في الطريق"; "delivered" -> "اتسلّم"; "cancelled" -> "ملغي"; else -> s
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium); content()
        }
    }
}

@Composable
private fun Tiles(vararg t: Pair<String, Long>) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        t.forEach { (label, v) ->
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.weight(1f)) {
                Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("%,d".format(v), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 2)
                }
            }
        }
    }
}

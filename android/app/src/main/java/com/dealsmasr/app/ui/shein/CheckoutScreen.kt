package com.dealsmasr.app.ui.shein

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import com.dealsmasr.app.ui.i18n.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dealsmasr.app.core.SheinPricingConfig
import com.dealsmasr.app.data.local.displayTitle
import com.dealsmasr.app.ui.appContainer
import com.dealsmasr.app.ui.components.userMessage
import com.dealsmasr.app.core.Money
import androidx.compose.material3.CardDefaults
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.launch

private val EG_PHONE = Regex("""^(\+?20|0)?1[0125]\d{8}$""")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckoutScreen(onBack: () -> Unit, onPlaced: (String) -> Unit) {
    val c = appContainer()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val cart by c.shein.cart.collectAsStateWithLifecycle(emptyList())
    val settings by c.settings.settings.collectAsStateWithLifecycle(null)
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var phone2 by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }   // detailed address (street + landmark)
    val prefs = remember { ctx.getSharedPreferences("checkout_address", android.content.Context.MODE_PRIVATE) }
    var gov by remember { mutableStateOf(prefs.getString("gov", "").orEmpty()) }
    var city by remember { mutableStateOf(prefs.getString("city", "").orEmpty()) }
    var district by remember { mutableStateOf(prefs.getString("district", "").orEmpty()) }
    var building by remember { mutableStateOf(prefs.getString("building", "").orEmpty()) }
    var flat by remember { mutableStateOf(prefs.getString("flat", "").orEmpty()) }
    var proof by remember { mutableStateOf<android.net.Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var placedId by remember { mutableStateOf<String?>(null) }   // order saved, deposit photo still to send
    var depositInfo by remember { mutableStateOf("حوّل الديبوزت على فودافون كاش أو إنستاباي على رقم 01050038728، وصوّر التحويل وارفعه هنا.") }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { if (it != null) proof = it }

    LaunchedEffect(settings != null) {
        settings?.let { if (name.isEmpty()) { name = it.customerName; phone = it.customerPhone; address = prefs.getString("detail", null) ?: it.customerAddress } }
    }
    LaunchedEffect(Unit) {
        runCatching { c.supabase.select("app_config", "select=value&key=eq.deposit_info") }.getOrNull()
            ?.let { runCatching { c.api.json.parseToJsonElement(it).let { e -> (e as kotlinx.serialization.json.JsonArray)[0]
                .let { r -> (r as kotlinx.serialization.json.JsonObject)["value"].let { v -> (v as kotlinx.serialization.json.JsonPrimitive).content } } } }.getOrNull() }?.let { depositInfo = it }
    }
    val cfg = settings?.pricing ?: SheinPricingConfig()
    val b = c.shein.breakdown(cart, cfg)
    val phoneOk = EG_PHONE.matches(phone.replace(" ", ""))
    val phone2Ok = phone2.isBlank() || EG_PHONE.matches(phone2.replace(" ", ""))
    val fullAddress = listOfNotNull(gov.ifBlank { null }, city.ifBlank { null }, district.ifBlank { null },
        building.ifBlank { null }?.let { "مبنى $it" }, flat.ifBlank { null }?.let { "شقة $it" }, address.trim().ifBlank { null }).joinToString("، ")
    val deposit = b?.totalEgp?.divide(java.math.BigDecimal(2), 0, java.math.RoundingMode.UP)

    suspend fun sendProof(id: String): Boolean {
        val p = proof ?: return false
        return c.shein.uploadDeposit(id, p).fold({ true }, { error = it.message ?: "مقدرناش نرفع صورة التحويل"; false })
    }

    Scaffold(topBar = {
        TopAppBar(expandedHeight = 50.dp, windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0), title = { Text("تأكيد طلب شي إن") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") } })
    }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Card(shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("🛍️ ${cart.size} منتج في الباج", style = MaterialTheme.typography.titleMedium)
                    // what exactly will be ordered (size / type / quantity the customer chose)
                    cart.forEach { it ->
                        Text("• ${it.displayTitle().take(60)}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        Text(listOfNotNull(it.size.ifBlank { null }?.let { s -> "المقاس: $s" }, it.color.ifBlank { null }?.let { s -> "النوع/اللون: $s" },
                            "العدد: ${it.quantity}").joinToString(" · "), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 10.dp))
                    }
                    if (b != null) BreakdownRows(b.sarTotal, b.convertedEgp, b.extraEgp, b.subtotalEgp, b.deliveryFeeEgp, b.totalEgp, cfg)
                    else Text("السلة غير جاهزة", color = MaterialTheme.colorScheme.error)
                    Text("🚚 الاستلام خلال 25–${settings?.countdownDays ?: 35} يوم من تأكيد الطلب", style = MaterialTheme.typography.bodySmall)
                }
            }
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("الاسم بالكامل") }, singleLine = true)
            OutlinedTextField(phone, { phone = it.filter { ch -> ch.isDigit() || ch == '+' || ch == ' ' } }, Modifier.fillMaxWidth(),
                label = { Text("رقم الموبايل") }, singleLine = true, isError = phone.isNotEmpty() && !phoneOk,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            OutlinedTextField(phone2, { phone2 = it.filter { ch -> ch.isDigit() || ch == '+' || ch == ' ' } }, Modifier.fillMaxWidth(),
                label = { Text("رقم موبايل تاني (اختياري)") }, singleLine = true, isError = !phone2Ok,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            PlacePicker("المحافظة", gov, com.dealsmasr.app.core.EgyptPlaces.GOVERNORATES.map { it.first }) { gov = it; city = "" }
            PlacePicker("المدينة", city, com.dealsmasr.app.core.EgyptPlaces.cities(gov), enabled = gov.isNotBlank()) { city = it }
            OutlinedTextField(district, { district = it }, Modifier.fillMaxWidth(), label = { Text("المركز / الحي / القرية (اختياري)") }, singleLine = true)
            androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(building, { building = it }, Modifier.weight(1f), label = { Text("رقم المبنى (اختياري)") }, singleLine = true)
                OutlinedTextField(flat, { flat = it }, Modifier.weight(1f), label = { Text("الشقة (اختياري)") }, singleLine = true)
            }
            OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), label = { Text("العنوان بالتفصيل") }, minLines = 2,
                placeholder = { Text("اسم الشارع + علامة مميزة (جنب مسجد / صيدلية / مدرسة…) عشان المندوب يوصلك بسهولة") })
            // 50% deposit
            Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("💵 ديبوزت 50% لتأكيد الطلب: ${deposit?.let { Money.egp(it) } ?: "-"}", style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black)
                    Text(depositInfo, style = MaterialTheme.typography.bodyMedium)
                    Text("الباقي (${b?.totalEgp?.subtract(deposit ?: java.math.BigDecimal.ZERO)?.let { Money.egp(it) } ?: "-"}) عند الاستلام.",
                        style = MaterialTheme.typography.bodySmall)
                    androidx.compose.material3.OutlinedButton(onClick = {
                        pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, modifier = Modifier.fillMaxWidth()) { Text(if (proof == null) "📎 ارفع سكرين شوت التحويل" else "✓ اتختارت صورة التحويل (تغيير)") }
                    proof?.let { com.dealsmasr.app.ui.components.NetImage(it.toString(), Modifier.fillMaxWidth().height(160.dp)) }
                }
            }
            // 🎁 «نقاط لُقطة»: 10 points = 1 EGP off what's paid on delivery
            var myPoints by remember { mutableStateOf(0) }
            var usePoints by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { myPoints = runCatching { c.deals.myPoints() }.getOrDefault(0) }
            if (myPoints >= 10) androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                androidx.compose.material3.Checkbox(usePoints, { usePoints = it })
                Text("🎁 استخدم نقاطي: $myPoints نقطة = خصم ${myPoints / 10} ج.م من الباقي عند الاستلام", style = MaterialTheme.typography.bodySmall)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = {
                    busy = true; error = null
                    scope.launch {
                        val id = placedId ?: runCatching {
                            prefs.edit().putString("gov", gov).putString("city", city).putString("district", district)
                                .putString("building", building).putString("flat", flat).putString("detail", address.trim()).apply()
                            c.shein.submitOrder(name.trim(), phone.replace(" ", ""), fullAddress, "", phone2.replace(" ", ""),
                                if (usePoints) myPoints.coerceAtMost(5000) else 0)
                        }.fold({ o -> if (!o.synced) { error = "مفيش اتصال بالسيرفر دلوقتي، جرب تاني"; null } else o.id }, { error = it.userMessage(); null })
                        if (id != null) {
                            placedId = id
                            if (sendProof(id)) onPlaced(id)
                        }
                        busy = false
                    }
                },
                enabled = !busy && (b != null || placedId != null) && name.isNotBlank() && phoneOk && phone2Ok && gov.isNotBlank() &&
                    city.isNotBlank() && address.isNotBlank() && proof != null,
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text(if (busy) "جاري الإرسال…" else if (placedId != null) "إعادة إرسال صورة التحويل" else "أكّد الطلب وابعت الديبوزت") }
            Text("بعد ما نراجع التحويل هيوصلك تأكيد الطلب هنا في الأبليكيشن. لأي مشكلة: خدمة العملاء 01050038728",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A list to choose from (governorate, city) that also lets the customer type a name that isn't listed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlacePicker(label: String, value: String, options: List<String>, enabled: Boolean = true, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shown = options.filter { value.isBlank() || it.contains(value.trim()) || options.contains(value) }
    androidx.compose.material3.ExposedDropdownMenuBox(open && enabled, { open = it }) {
        OutlinedTextField(value, { onPick(it); open = true }, Modifier.fillMaxWidth().menuAnchor(androidx.compose.material3.MenuAnchorType.PrimaryEditable),
            label = { Text(label) }, singleLine = true, enabled = enabled,
            trailingIcon = { androidx.compose.material3.ExposedDropdownMenuDefaults.TrailingIcon(open) })
        ExposedDropdownMenu(open && enabled && shown.isNotEmpty(), { open = false }) {
            shown.forEach { o -> androidx.compose.material3.DropdownMenuItem({ Text(o) }, { onPick(o); open = false }) }
        }
    }
}

package com.dealsmasr.app.ui.browse

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Close
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.Toys
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import com.dealsmasr.app.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.dealsmasr.app.core.Money
import com.dealsmasr.app.data.DealsRepository
import com.dealsmasr.app.data.remote.DealDto
import com.dealsmasr.app.ui.appContainer
import com.dealsmasr.app.ui.components.ErrorState
import com.dealsmasr.app.ui.components.MessageState
import com.dealsmasr.app.ui.components.NetImage
import com.dealsmasr.app.ui.components.ProductCard
import com.dealsmasr.app.ui.deals.SkeletonGrid
import com.dealsmasr.app.ui.product.openUrl
import kotlinx.coroutines.launch

/** Side-menu categories. Must match the server's audit list (supabase/functions/scan/audit.ts). */
val CATEGORY_MENU: List<Pair<String, List<String>>> = listOf(
    "ملابس" to listOf("رجالي", "حريمي", "أطفال", "أحذية", "شنط واكسسوارات"),
    "إلكترونيات" to listOf("موبايلات وتابلت", "لابتوب وكمبيوتر", "سماعات وصوتيات", "تلفزيونات وشاشات", "ألعاب فيديو", "كاميرات", "اكسسوارات وشواحن", "ساعات ذكية"),
    "أجهزة منزلية" to listOf("كبيرة", "صغيرة"),
    "البيت والمطبخ" to listOf("مطبخ", "ديكور ومفروشات", "أدوات وعدد"),
    "جمال وعناية" to listOf("مكياج", "عطور", "عناية شخصية"),
    "صحة ورياضة" to listOf("رياضة", "صحة ومكملات"),
    "أطفال ولعب" to listOf("لعب", "مستلزمات أطفال"),
    "سوبرماركت" to listOf("أكل ومشروبات", "منظفات"),
    "عربيات" to listOf("اكسسوارات عربيات"),
    "كتب ومكتبة" to listOf("كتب", "أدوات مكتبية"),
    "حيوانات أليفة" to listOf("مستلزمات"),
)

internal val CATEGORY_ICONS: Map<String, androidx.compose.ui.graphics.vector.ImageVector> = mapOf(
    "ملابس" to Icons.Outlined.Checkroom, "إلكترونيات" to Icons.Outlined.Devices, "أجهزة منزلية" to Icons.Outlined.LocalLaundryService,
    "البيت والمطبخ" to Icons.Outlined.Kitchen, "جمال وعناية" to Icons.Outlined.Face, "صحة ورياضة" to Icons.Outlined.FitnessCenter,
    "أطفال ولعب" to Icons.Outlined.Toys, "سوبرماركت" to Icons.Outlined.ShoppingCart, "عربيات" to Icons.Outlined.DirectionsCar,
    "كتب ومكتبة" to Icons.AutoMirrored.Outlined.MenuBook, "حيوانات أليفة" to Icons.Outlined.Pets,
)
internal val CATEGORY_COLORS: Map<String, Color> = mapOf(
    "ملابس" to Color(0xFFB0185E), "إلكترونيات" to Color(0xFF1E5BD8), "أجهزة منزلية" to Color(0xFF00897B), "البيت والمطبخ" to Color(0xFFE07B00),
    "جمال وعناية" to Color(0xFFD81B60), "صحة ورياضة" to Color(0xFF2E7D32), "أطفال ولعب" to Color(0xFF8E24AA), "سوبرماركت" to Color(0xFF6D4C41),
    "عربيات" to Color(0xFF37474F), "كتب ومكتبة" to Color(0xFF5D4037), "حيوانات أليفة" to Color(0xFFF4511E),
)

/** Shop-style sub-filters (like fashion apps): style, season and age for clothes; type for other departments. */
val STYLE_FILTERS: Map<String, List<Pair<String, List<String>>>> = mapOf(
    "ملابس" to listOf(
        "كاجوال" to listOf("casual", "t-shirt", "tshirt", "jeans", "hoodie", "sweatshirt", "polo", "تيشيرت", "جينز", "هودي", "كاجوال"),
        "خروج وسهرة" to listOf("dress", "formal", "blazer", "suit", "shirt", "evening", "party", "فستان", "بدلة", "قميص", "سهرة"),
        "رياضي" to listOf("sport", "training", "gym", "running", "track", "active", "رياضي", "ترينج"),
        "بيت ونوم" to listOf("pajama", "pyjama", "sleep", "lounge", "night", "بيجامة", "نوم"),
        "شتوي" to listOf("jacket", "coat", "hoodie", "sweater", "pullover", "fleece", "winter", "جاكيت", "بلوفر", "شتوي"),
        "صيفي" to listOf("short", "sleeveless", "summer", "linen", "swim", "شورت", "صيفي", "مايوه"),
        "0–3 سنين" to listOf("baby", "infant", "newborn", "toddler", "0-3", "بيبي", "رضيع"),
        "4–12 سنة" to listOf("kids", "boys", "girls", "junior", "4-", "8-", "ولادي", "بناتي", "اطفال"),
        "مراهقين" to listOf("teen", "13-", "14-", "16", "مراهق"),
    ),
    "إلكترونيات" to listOf(
        "فلاجشيب" to listOf("pro", "ultra", "max", "plus", "flagship"),
        "اقتصادي" to listOf("lite", "mini", "basic", "a0", "a1", "redmi", "realme"),
        "سماعات لاسلكي" to listOf("wireless", "bluetooth", "earbuds", "tws"),
        "شواحن سريعة" to listOf("fast charg", "pd", "65w", "45w", "25w", "gan"),
    ),
    "البيت والمطبخ" to listOf(
        "طبخ" to listOf("pan", "pot", "cookware", "طاسة", "حلة"),
        "تخزين وتنظيم" to listOf("storage", "organizer", "container", "box", "تخزين"),
        "مفروشات" to listOf("sheet", "pillow", "blanket", "duvet", "مفرش", "مخدة"),
    ),
)

/** Keyword groups for the channel posts (they carry no category). */
val CRAZY_CATS: List<Pair<String, List<String>>> = listOf(
    "ملابس" to listOf("تيشيرت", "قميص", "بنطلون", "فستان", "جاكيت", "هودي", "ملابس", "حذاء", "جزمة", "كوتشي", "shirt", "dress", "jeans", "shoes", "sneaker"),
    "إلكترونيات" to listOf("موبايل", "سماعة", "شاحن", "لابتوب", "شاشة", "ساعة", "iphone", "samsung", "xiaomi", "airpods", "laptop", "tv", "باور بانك"),
    "سوبرماركت" to listOf("زيت", "سكر", "رز", "شاي", "قهوة", "مكرونة", "لبن", "جبنة", "شوكولاتة", "منظف", "مسحوق", "بريدفاست", "سوبرماركت"),
    "جمال وعناية" to listOf("كريم", "شامبو", "برفان", "عطر", "مكياج", "سيروم", "واقي شمس", "perfume", "serum"),
    "البيت والمطبخ" to listOf("طقم", "حلة", "طاسة", "مفرش", "ملاية", "خلاط", "قلاية", "مكنسة", "غسالة", "ثلاجة", "بوتاجاز", "تيفال"),
    "أطفال" to listOf("أطفال", "اطفال", "بيبي", "حفاض", "لعبة", "لعب", "baby", "kids", "toy"),
)

@Composable
fun CategoryChips(names: List<String>, selected: String?, onSelect: (String?) -> Unit, allLabel: String = "الكل") {
    androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item { androidx.compose.material3.FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text(allLabel) }) }
        items(names.size) { i ->
            val name = names[i]
            androidx.compose.material3.FilterChip(selected = selected == name, onClick = { onSelect(if (selected == name) null else name) },
                label = { Text(name) },
                leadingIcon = CATEGORY_ICONS[name]?.let { ic -> { Icon(ic, null, Modifier.size(18.dp), tint = CATEGORY_COLORS[name] ?: Color.Unspecified) } })
        }
    }
}

@Composable
fun AppDrawerContent(onCategory: (String) -> Unit, onFavorites: () -> Unit, onSettings: () -> Unit) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
        Text("الأقسام", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
        CATEGORY_MENU.forEach { (main, subs) ->
            NavigationDrawerItem(
                label = { Text(main, fontWeight = FontWeight.SemiBold) }, selected = open == main,
                onClick = { open = if (open == main) null else main },
                icon = {
                    androidx.compose.foundation.layout.Box(Modifier.size(36.dp).background(CATEGORY_COLORS[main] ?: Color(0xFF546E7A), CircleShape),
                        contentAlignment = Alignment.Center) { Icon(CATEGORY_ICONS[main] ?: Icons.Outlined.LocalOffer, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
                },
                badge = { Icon(if (open == main) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null) },
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            if (open == main) {
                TextButton(onClick = { onCategory(main) }, modifier = Modifier.padding(start = 48.dp)) { Text("كل $main") }
                subs.forEach { sub ->
                    TextButton(onClick = { onCategory("$main/$sub") }, modifier = Modifier.padding(start = 48.dp)) { Text("${SUB_EMOJI[sub] ?: "•"}  $sub") }
                }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        NavigationDrawerItem(label = { Text("المفضلة") }, selected = false, onClick = onFavorites,
            icon = { Icon(Icons.Outlined.FavoriteBorder, null) }, modifier = Modifier.padding(horizontal = 12.dp))
        NavigationDrawerItem(label = { Text("الإعدادات") }, selected = false, onClick = onSettings,
            icon = { Icon(Icons.Outlined.Settings, null) }, modifier = Modifier.padding(horizontal = 12.dp))
    }
}

/** Emoji for each sub-section in the side rail. */
internal val SUB_EMOJI: Map<String, String> = mapOf(
    "رجالي" to "👔", "حريمي" to "👗", "أطفال" to "🧒", "أحذية" to "👟", "شنط واكسسوارات" to "👜",
    "موبايلات وتابلت" to "📱", "لابتوب وكمبيوتر" to "💻", "سماعات وصوتيات" to "🎧", "تلفزيونات وشاشات" to "📺", "ألعاب فيديو" to "🎮",
    "كاميرات" to "📷", "اكسسوارات وشواحن" to "🔌", "ساعات ذكية" to "⌚", "كبيرة" to "🧊", "صغيرة" to "☕", "مطبخ" to "🍳",
    "ديكور ومفروشات" to "🛋️", "أدوات وعدد" to "🧰", "مكياج" to "💄", "عطور" to "🌸", "عناية شخصية" to "🧴", "رياضة" to "🏋️",
    "صحة ومكملات" to "💊", "لعب" to "🧸", "مستلزمات أطفال" to "🍼", "أكل ومشروبات" to "🛒", "منظفات" to "🧽",
    "اكسسوارات عربيات" to "🚗", "كتب" to "📚", "أدوات مكتبية" to "✏️", "مستلزمات" to "🐾",
)

/** Product types inside each sub-section (matched on the product title, Arabic and English). */
val TYPE_FILTERS: Map<String, List<Pair<String, List<String>>>> = mapOf(
    "ملابس/رجالي" to listOf(
        "👕 تيشيرتات" to listOf("t-shirt", "tshirt", "tee", "polo", "تيشيرت", "تي شيرت", "بولو"),
        "👔 قمصان" to listOf("shirt", "قميص", "قمصان", "-t-shirt", "-tshirt", "-t shirt", "-sweatshirt", "-تيشيرت", "-تي شيرت", "-polo"),   // "-word" = must NOT contain it
        "👖 بناطيل وجينز" to listOf("pants", "trousers", "jeans", "chino", "jogger", "بنطلون", "بنطال", "جينز"),
        "🧥 جواكت وبلوفرات" to listOf("jacket", "coat", "sweater", "pullover", "hoodie", "sweatshirt", "cardigan", "جاكيت", "جاكت", "بلوفر", "هودي", "سويت"),
        "🤵 بدل وبليزر" to listOf("suit", "blazer", "بدلة", "بليزر"),
        "🩳 شورتات" to listOf("short", "شورت"),
        "🏃 رياضي" to listOf("sport", "track", "training", "gym", "رياضي", "ترينج"),
        "🛌 بيجامات وداخلي" to listOf("pajama", "pyjama", "underwear", "boxer", "brief", "بيجامة", "بوكسر", "داخلي"),
    ),
    "ملابس/حريمي" to listOf(
        "👗 فساتين" to listOf("dress", "فستان"),
        "👚 بلوزات وتوبات" to listOf("blouse", "top", "tunic", "بلوزة", "توب", "تونيك"),
        "👖 بناطيل وجيبات" to listOf("pants", "trousers", "jeans", "skirt", "legging", "بنطلون", "جينز", "جيبة", "ليجن"),
        "🧥 جواكت وكارديجان" to listOf("jacket", "coat", "cardigan", "sweater", "hoodie", "pullover", "جاكيت", "كارديجان", "بلوفر", "هودي"),
        "🧕 عبايات وإسدال" to listOf("abaya", "عباية", "اسدال", "إسدال", "كاب"),
        "🧣 طرح وإيشاربات" to listOf("hijab", "scarf", "حجاب", "طرحة", "ايشارب", "إيشارب"),
        "🌙 بيجامات ولانجري" to listOf("pajama", "pyjama", "lingerie", "nightgown", "بيجامة", "لانجري", "قميص نوم"),
        "🏃‍♀️ رياضي" to listOf("sport", "gym", "legging", "yoga", "رياضي"),
    ),
    "ملابس/أطفال" to listOf(
        "👦 ولادي" to listOf("boy", "boys", "ولادي"),
        "👧 بناتي" to listOf("girl", "girls", "بناتي"),
        "👶 بيبي" to listOf("baby", "infant", "newborn", "toddler", "بيبي", "رضيع", "مولود"),
        "🎒 مدرسي" to listOf("school", "uniform", "مدرسة", "مدرسي"),
        "🧥 شتوي" to listOf("jacket", "coat", "hoodie", "sweater", "جاكيت", "هودي", "بلوفر"),
    ),
    "ملابس/أحذية" to listOf(
        "👟 كوتشي ورياضي" to listOf("sneaker", "running", "trainer", "sport", "كوتشي", "سنيكر"),
        "👞 كلاسيك" to listOf("oxford", "loafer", "derby", "classic", "leather shoe", "كلاسيك", "جزمة"),
        "🩴 صنادل وشباشب" to listOf("sandal", "slipper", "slide", "flip", "صندل", "شبشب"),
        "🥾 بوت" to listOf("boot", "بوت", "بوط"),
        "👠 كعب" to listOf("heel", "pump", "كعب"),
    ),
    "ملابس/شنط واكسسوارات" to listOf(
        "👜 شنط يد" to listOf("handbag", "tote", "shoulder bag", "crossbody", "شنطة يد", "شنطة كتف"),
        "🎒 شنط ضهر وسفر" to listOf("backpack", "luggage", "trolley", "travel", "ضهر", "ظهر", "سفر"),
        "👛 محافظ" to listOf("wallet", "محفظة"),
        "⌚ ساعات" to listOf("watch", "ساعة"),
        "🕶️ نظارات" to listOf("sunglasses", "glasses", "نظارة"),
        "💍 مجوهرات" to listOf("necklace", "bracelet", "ring", "earring", "سلسلة", "انسيال", "خاتم", "حلق"),
        "🪢 أحزمة" to listOf("belt", "حزام"),
    ),
    "إلكترونيات/موبايلات وتابلت" to listOf(
        " آيفون" to listOf("iphone", "ايفون", "آيفون"),
        "📱 سامسونج" to listOf("samsung", "galaxy", "سامسونج"),
        "📱 شاومي" to listOf("xiaomi", "redmi", "poco", "شاومي"),
        "📱 أوبو وريلمي وفيفو" to listOf("oppo", "realme", "vivo", "honor", "infinix", "tecno"),
        "📲 تابلت" to listOf("tablet", "ipad", "tab ", "تابلت", "ايباد"),
    ),
    "إلكترونيات/لابتوب وكمبيوتر" to listOf(
        "💻 لابتوب" to listOf("laptop", "notebook", "macbook", "لابتوب"),
        "🎮 جيمنج" to listOf("gaming", "rtx", "gamer", "جيمنج"),
        "🖥️ شاشات" to listOf("monitor", "شاشة كمبيوتر"),
        "⌨️ ماوس وكيبورد" to listOf("mouse", "keyboard", "ماوس", "كيبورد"),
        "💾 تخزين" to listOf("ssd", "hdd", "flash", "hard drive", "memory card", "هارد", "فلاشة", "كارت ميموري"),
        "🖨️ طابعات" to listOf("printer", "ink", "طابعة", "حبر"),
        "📶 راوتر وشبكات" to listOf("router", "wifi", "mesh", "راوتر"),
    ),
    "إلكترونيات/سماعات وصوتيات" to listOf(
        "🎧 إيربودز" to listOf("earbuds", "airpods", "tws", "buds", "ايربودز"),
        "🎧 هيدفون" to listOf("headphone", "headset", "over-ear", "هيدفون"),
        "🔊 سبيكر" to listOf("speaker", "soundbar", "سبيكر", "ساوند بار"),
    ),
    "إلكترونيات/تلفزيونات وشاشات" to listOf(
        "📺 لحد 43 بوصة" to listOf("32 inch", "32\"", "40 inch", "43 inch", "43\"", "32 بوصة", "43 بوصة"),
        "📺 50–58 بوصة" to listOf("50 inch", "50\"", "55 inch", "55\"", "58 inch", "50 بوصة", "55 بوصة"),
        "📺 65 بوصة وأكبر" to listOf("65 inch", "65\"", "75 inch", "85 inch", "65 بوصة", "75 بوصة"),
        "✨ 4K و QLED/OLED" to listOf("4k", "uhd", "qled", "oled", "neo"),
    ),
    "إلكترونيات/اكسسوارات وشواحن" to listOf(
        "🔌 شواحن" to listOf("charger", "adapter", "شاحن"),
        "🔋 باور بانك" to listOf("power bank", "powerbank", "باور بانك"),
        "🧵 كابلات" to listOf("cable", "كابل"),
        "📱 جرابات واسكرينات" to listOf("case", "cover", "screen protector", "جراب", "اسكرينة"),
    ),
    "أجهزة منزلية/كبيرة" to listOf(
        "🧊 ثلاجات وديب فريزر" to listOf("refrigerator", "fridge", "freezer", "ثلاجة", "ديب فريزر"),
        "🫧 غسالات" to listOf("washing", "washer", "dryer", "غسالة", "مجفف"),
        "❄️ تكييفات" to listOf("air conditioner", "split", "تكييف"),
        "🔥 بوتاجازات وأفران" to listOf("cooker", "oven", "stove", "hob", "بوتاجاز", "فرن"),
        "🚿 سخانات" to listOf("water heater", "سخان"),
        "🍽️ غسالات أطباق" to listOf("dishwasher", "غسالة اطباق", "غسالة أطباق"),
    ),
    "أجهزة منزلية/صغيرة" to listOf(
        "🍟 إير فراير" to listOf("air fryer", "airfryer", "فراير", "قلاية"),
        "☕ قهوة وكاتل" to listOf("coffee", "espresso", "kettle", "قهوة", "كاتل"),
        "🥤 خلاطات ومحضرات" to listOf("blender", "mixer", "food processor", "chopper", "خلاط", "كبة", "محضر"),
        "🧹 مكانس" to listOf("vacuum", "مكنسة"),
        "👕 مكاوي" to listOf("iron", "steamer", "مكواة"),
        "♨️ ميكروويف" to listOf("microwave", "ميكروويف"),
        "🌀 مراوح ودفايات" to listOf("fan", "heater", "مروحة", "دفاية"),
    ),
    "البيت والمطبخ/مطبخ" to listOf(
        "🍳 حلل وطاسات" to listOf("pan", "pot", "cookware", "حلة", "طاسة"),
        "🍽️ أطباق وأكواب" to listOf("plate", "dish", "mug", "cup", "glass", "طبق", "كوب", "مج"),
        "🔪 سكاكين وأدوات" to listOf("knife", "utensil", "spatula", "سكينة", "سكاكين"),
        "🥡 تخزين" to listOf("container", "storage", "jar", "علبة", "برطمان", "تخزين"),
    ),
    "البيت والمطبخ/ديكور ومفروشات" to listOf(
        "🛏️ مفارش وملايات" to listOf("sheet", "bedding", "ملاية", "مفرش"),
        "🛌 مخدات وبطاطين" to listOf("pillow", "blanket", "duvet", "comforter", "مخدة", "بطانية", "لحاف"),
        "🛁 فوط" to listOf("towel", "فوطة", "بشكير"),
        "🖼️ ديكور وإضاءة" to listOf("decor", "lamp", "light", "frame", "vase", "ديكور", "اباجورة", "نجفة"),
        "🪟 ستائر وسجاد" to listOf("curtain", "rug", "carpet", "ستارة", "سجادة"),
    ),
    "جمال وعناية/مكياج" to listOf(
        "✨ وش" to listOf("foundation", "concealer", "powder", "blush", "primer", "فاونديشن", "كونسيلر", "بودرة"),
        "👁️ عيون" to listOf("mascara", "eyeliner", "eyeshadow", "brow", "ماسكرا", "ايلاينر", "ظلال"),
        "💋 شفايف" to listOf("lipstick", "lip", "gloss", "روج", "شفايف"),
        "💅 أظافر" to listOf("nail", "مانيكير", "طلاء"),
    ),
    "جمال وعناية/عطور" to listOf(
        "🧔 رجالي" to listOf("for men", "homme", "رجالي"),
        "👩 حريمي" to listOf("for women", "femme", "حريمي", "نسائي"),
        "🌿 بادي سبلاش ومزيل عرق" to listOf("body mist", "splash", "deodorant", "سبلاش", "مزيل عرق"),
    ),
    "جمال وعناية/عناية شخصية" to listOf(
        "💇 شعر" to listOf("shampoo", "conditioner", "hair", "شامبو", "بلسم", "شعر"),
        "🧴 بشرة" to listOf("cream", "serum", "cleanser", "sunscreen", "moistur", "كريم", "سيروم", "غسول", "واقي"),
        "🪒 حلاقة" to listOf("shaver", "trimmer", "razor", "شيفر", "ماكينة حلاقة"),
        "🦷 أسنان" to listOf("tooth", "oral", "معجون", "فرشاة"),
        "💨 سشوار ومكواة شعر" to listOf("hair dryer", "straightener", "curler", "سشوار", "مكواة شعر"),
    ),
)

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun CategoryScreen(category: String, onBack: () -> Unit, onProduct: (String) -> Unit, onOpenCategory: (String) -> Unit = {}, onMenu: () -> Unit = {}) {
    val c = appContainer()
    val scope = rememberCoroutineScope()
    val favs by c.deals.favoriteIds.collectAsState(initial = emptyList())
    val main = category.substringBefore('/')
    val subs = CATEGORY_MENU.firstOrNull { it.first == main }?.second.orEmpty()
    val accent = CATEGORY_COLORS[main] ?: MaterialTheme.colorScheme.primary
    var sub by rememberSaveable(category) { mutableStateOf(category.substringAfter('/', "").ifBlank { null }) }
    val cat = if (sub == null) main else "$main/$sub"
    var query by rememberSaveable(category) { mutableStateOf("") }
    var applied by rememberSaveable(category) { mutableStateOf("") }
    var groups by remember(category) { mutableStateOf<List<List<String>>?>(null) }
    var stores by remember(category) { mutableStateOf(setOf<String>()) }
    var minPct by rememberSaveable(category) { mutableStateOf(0) }
    var sort by rememberSaveable(category) { mutableStateOf("discount") }
    var style by rememberSaveable(category) { mutableStateOf<String?>(null) }
    var type by rememberSaveable(cat) { mutableStateOf<String?>(null) }
    var filters by remember { mutableStateOf(false) }
    val hide = com.dealsmasr.app.ui.components.rememberHideOnScroll()
    val styles = STYLE_FILTERS[main].orEmpty()
    val types = TYPE_FILTERS[cat].orEmpty()
    // a chosen type and style both narrow the list: one keyword group each
    val anyOf = (types.firstOrNull { it.first == type }?.second.orEmpty())
    val styleGroup = styles.firstOrNull { it.first == style }?.second
    val key = listOf(cat, applied, groups, stores.sorted().joinToString(), minPct, sort, style, type).joinToString("|")
    val items = remember(key) { mutableStateListOf<DealDto>() }
    var page by remember(key) { mutableStateOf(0) }
    var loading by remember(key) { mutableStateOf(true) }
    var end by remember(key) { mutableStateOf(false) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    suspend fun load() {
        loading = true; error = null
        val gs = (groups ?: emptyList()) + listOfNotNull(styleGroup)
        runCatching { c.deals.categoryDeals(cat, page, "", stores, minPct, sort, anyOf, gs) }
            .onSuccess { items.addAll(it.filter { d -> items.none { x -> x.id == d.id } }); end = it.size < 60; page++ }
            .onFailure { error = "مقدرناش نجيب العروض، اتأكد من النت" }
        loading = false
    }
    fun search() {
        applied = query.trim()
        if (applied.isEmpty()) { groups = null; return }
        groups = com.dealsmasr.app.core.SmartQuery.groups(applied)   // instant
        scope.launch { val g = c.deals.expandQuery(applied); if (applied == query.trim() && g.isNotEmpty()) groups = g }   // + AI words
    }
    LaunchedEffect(key) { load() }
    val activeFilters = stores.size + (if (style != null) 1 else 0)

    Scaffold(topBar = {
        TopAppBar(expandedHeight = 50.dp, windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0), title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.layout.Box(Modifier.size(32.dp).background(accent, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(CATEGORY_ICONS[main] ?: Icons.Outlined.LocalOffer, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.size(10.dp))
                Text(main, fontWeight = FontWeight.Black)
            }
        }, navigationIcon = {
            Row {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
                IconButton(onClick = onMenu) { Icon(Icons.Outlined.Menu, "الأقسام") }   // all departments + their sections
            }
        })
    }) { pad ->
        var headerH by remember { androidx.compose.runtime.mutableIntStateOf(0) }
        val headerDp = with(androidx.compose.ui.platform.LocalDensity.current) { headerH.toDp() }
        Box(Modifier.padding(pad).fillMaxSize().nestedScroll(hide.connection)) {
            Box(Modifier.fillMaxSize()) {
                    when {
                        items.isEmpty() && loading -> Box(Modifier.padding(top = headerDp)) { SkeletonGrid() }
                        items.isEmpty() && error != null -> Box(Modifier.padding(top = headerDp)) { ErrorState(error!!, { scope.launch { load() } }) }
                        items.isEmpty() -> Box(Modifier.padding(top = headerDp)) { MessageState(Icons.Outlined.LocalOffer,
                            if (applied.isNotEmpty() || type != null) "ملقيناش عروض بالمواصفات دي" else "مفيش عروض في القسم ده دلوقتي",
                            if (applied.isNotEmpty() || type != null) "جرّب كلمة تانية أو شيل فلتر" else "أول ما ينزل عرض جديد هيظهر هنا") }
                        else -> LazyVerticalGrid(GridCells.Adaptive(160.dp), contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = headerDp + 4.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(items, key = { it.id }) { d ->
                                ProductCard(d, d.id in favs, { scope.launch { c.deals.toggleFavorite(d, d.id in favs) } }, { onProduct(d.id) })
                            }
                            if (!end) item(span = { GridItemSpan(maxLineSpan) }) {
                                LaunchedEffect(items.size) { if (!loading) load() }
                                Text("بنحمّل كمان…", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            // header slides up over the products (moved, never re-measured: smooth); the filter + stores row stays visible
            Column(Modifier.fillMaxWidth().zIndex(1f).onSizeChanged { headerH = it.height }
                .graphicsLayer { translationY = hide.offset }.background(MaterialTheme.colorScheme.background)) {
                Column(Modifier.onSizeChanged { hide.range = it.height.toFloat() }) {
            // other departments, one tap away
            androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(CATEGORY_MENU.size) { i ->
                    val m = CATEGORY_MENU[i].first
                    val sel = m == main
                    androidx.compose.material3.Surface(onClick = { if (!sel) onOpenCategory(m) }, shape = RoundedCornerShape(50),
                        color = if (sel) (CATEGORY_COLORS[m] ?: accent) else MaterialTheme.colorScheme.surfaceVariant) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(CATEGORY_ICONS[m] ?: Icons.Outlined.LocalOffer, null, Modifier.size(16.dp),
                                tint = if (sel) Color.White else (CATEGORY_COLORS[m] ?: accent))
                            Spacer(Modifier.size(5.dp))
                            Text(m, style = MaterialTheme.typography.labelLarge, color = if (sel) Color.White else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
            // smart search: any word, Arabic or English ("جاكيت" finds "jacket" too)
            com.dealsmasr.app.ui.components.SearchPill(query, { query = it }, "دوّر في ${sub ?: main}… (عربي أو English)",
                onSearch = { search() }, onClear = { query = ""; search() },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            if (applied.isNotEmpty() && (groups?.flatten()?.size ?: 0) > 1) Text(
                "🔎 بندوّر كمان على: " + groups!!.flatten().filter { !it.equals(applied, true) }.take(6).joinToString("، "),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp), maxLines = 1)
                }
                    androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (subs.isNotEmpty()) item {
                            com.dealsmasr.app.ui.components.DropChip((sub?.let { (SUB_EMOJI[it] ?: "") + " " + it } ?: "📂 كل $main"), sub != null) { close ->
                                androidx.compose.material3.DropdownMenuItem({ Text("كل $main") }, { sub = null; close() })
                                subs.forEach { x -> androidx.compose.material3.DropdownMenuItem({ Text((SUB_EMOJI[x] ?: "") + "  " + x) }, { sub = x; close() }) }
                            }
                        }
                        if (types.isNotEmpty()) item {
                            com.dealsmasr.app.ui.components.DropChip(type?.trim() ?: "🏷️ النوع", type != null) { close ->
                                androidx.compose.material3.DropdownMenuItem({ Text("كل الأنواع") }, { type = null; close() })
                                types.forEach { (t, _) -> androidx.compose.material3.DropdownMenuItem({ Text(t.trim()) }, { type = t; close() }) }
                            }
                        }
                        item {
                            val names = com.dealsmasr.app.ui.deals.STORES.filter { it.first in stores }.joinToString("، ") { it.second }
                            com.dealsmasr.app.ui.components.DropChip(if (stores.isEmpty()) "🏬 كل المتاجر" else "🏬 $names", stores.isNotEmpty()) { close ->
                                androidx.compose.material3.DropdownMenuItem({ Text("كل المتاجر") }, { stores = emptySet(); close() })
                                com.dealsmasr.app.ui.deals.STORES.forEach { (id, name) ->
                                    androidx.compose.material3.DropdownMenuItem({ Text((if (id in stores) "✓ " else "") + name) },
                                        { stores = if (id in stores) stores - id else stores + id })
                                }
                            }
                        }
                        item {
                            com.dealsmasr.app.ui.components.DropChip(if (minPct == 0) "٪ أي خصم" else "٪ +$minPct%", minPct > 0) { close ->
                                listOf(0, 30, 50, 70).forEach { p ->
                                    androidx.compose.material3.DropdownMenuItem({ Text(if (p == 0) "أي خصم" else "+$p%") }, { minPct = p; close() })
                                }
                            }
                        }
                        item {
                            val sorts = listOf("discount" to "🔥 أعلى خصم", "price_asc" to "↑ الأرخص", "price_desc" to "↓ الأغلى", "newest" to "🆕 الأحدث")
                            com.dealsmasr.app.ui.components.DropChip(sorts.first { it.first == sort }.second, sort != "discount") { close ->
                                sorts.forEach { (k, l) -> androidx.compose.material3.DropdownMenuItem({ Text(l) }, { sort = k; close() }) }
                            }
                        }
                        if (styles.isNotEmpty()) item {
                            com.dealsmasr.app.ui.components.DropChip(style ?: "✨ الستايل", style != null) { close ->
                                androidx.compose.material3.DropdownMenuItem({ Text("كل الستايلات") }, { style = null; close() })
                                styles.forEach { (st, _) -> androidx.compose.material3.DropdownMenuItem({ Text(st) }, { style = st; close() }) }
                            }
                        }
                    }
            }
        }
    }

    if (filters) {
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { filters = false }) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("فلاتر", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black)
                if (styles.isNotEmpty()) {
                    Text("الستايل والسن والموسم", fontWeight = FontWeight.Bold)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        styles.forEach { (s, _) ->
                            androidx.compose.material3.FilterChip(selected = style == s, onClick = { style = if (style == s) null else s }, label = { Text(s) })
                        }
                    }
                }
                Text("المتجر", fontWeight = FontWeight.Bold)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    com.dealsmasr.app.ui.deals.STORES.forEach { (id, name) ->
                        androidx.compose.material3.FilterChip(selected = id in stores, onClick = { stores = if (id in stores) stores - id else stores + id },
                            label = { Text(name) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    androidx.compose.material3.OutlinedButton(onClick = { style = null; stores = emptySet() }) { Text("مسح الفلاتر") }
                    androidx.compose.material3.Button(onClick = { filters = false }) { Text("عرض النتايج") }
                }
            }
        }
    }
}

@Composable
private fun RailItem(emoji: String, label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)
        .background(if (selected) MaterialTheme.colorScheme.surface else Color.Transparent)
        .padding(vertical = 10.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.foundation.layout.Box(Modifier.size(42.dp).background(if (selected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface, CircleShape),
            contentAlignment = Alignment.Center) { Text(emoji, style = MaterialTheme.typography.titleMedium) }
        Spacer(Modifier.size(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = if (selected) FontWeight.Black else FontWeight.Normal,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurface, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2)
    }
}

/** Filters over the channel posts (the channel itself is the source; codes can't be test-used without ordering). */
val CRAZY_FILTERS: List<Pair<String, List<String>>> = listOf(
    "الكل" to emptyList(),
    "🎟️ كوبونات" to listOf("كوبون", "كود", "code", "coupon", "promo"),
    "🎁 Buy 1 Get 1" to listOf("1+1", "١+١", "اشتري 1", "اشتري واحد", "buy 1", "buy one", "الثانية مجان", "التانية مجان", "الثاني مجان"),
    "🍔 مطاعم وخروجات" to listOf("مطعم", "طلبات", "talabat", "بريدفاست", "breadfast", "بيتزا", "برجر", "وجبة", "كنتاكي", "ماكدونالدز", "مشويات", "فطار",
        "خروجة", "خروجات", "سينما", "كافيه", "ملاهي", "تذاكر", "رحلة"),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrazyDealsScreen(initialFilter: Int = 0, onBack: () -> Unit) {
    val c = appContainer()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val filter = initialFilter.coerceIn(0, CRAZY_FILTERS.size - 1)
    var grid by rememberSaveable { mutableStateOf(true) }   // grid (3–4 per row) or one under the other
    var cat by rememberSaveable { mutableStateOf<String?>(null) }
    val k = "$filter|$cat"
    val posts = remember(k) { mutableStateListOf<DealsRepository.TgPost>() }
    var loading by remember(k) { mutableStateOf(true) }
    var end by remember(k) { mutableStateOf(false) }
    var error by remember(k) { mutableStateOf<String?>(null) }
    suspend fun load() {
        loading = true; error = null
        runCatching { c.deals.crazyPosts(posts.lastOrNull()?.postedIso, CRAZY_FILTERS[filter].second, CRAZY_CATS.firstOrNull { it.first == cat }?.second.orEmpty()) }
            .onSuccess { new -> posts.addAll(new.filter { n -> posts.none { it.key == n.key } }); end = new.size < 40 }
            .onFailure { error = "مقدرناش نجيب العروض، اتأكد من النت" }
        loading = false
    }
    LaunchedEffect(k) { load() }
    Scaffold(topBar = {
        TopAppBar(expandedHeight = 50.dp, windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0), title = { Text(if (filter == 0) "🔥 عروض مطرقعة" else CRAZY_FILTERS[filter].first) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") } },
            actions = {
                IconButton(onClick = { grid = !grid }) {
                    Icon(if (grid) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView, if (grid) "تحت بعض" else "شبكة")
                }
            })
    }) { pad0 ->
      Column(Modifier.padding(pad0)) {
        CategoryChips(CRAZY_CATS.map { it.first }, cat, { cat = it })
        val pad = PaddingValues(0.dp)
        when {
            posts.isEmpty() && loading -> Column(Modifier.padding(pad)) { SkeletonGrid() }
            posts.isEmpty() && error != null -> ErrorState(error!!, { scope.launch { load() } }, Modifier.padding(pad))
            posts.isEmpty() -> MessageState(Icons.Outlined.Bolt, "لسه مفيش عروض هنا", "أول ما ينزل عرض جديد هيظهر هنا")
            else -> LazyVerticalGrid(
                columns = if (grid) GridCells.Adaptive(112.dp) else GridCells.Fixed(1),
                modifier = Modifier.padding(pad), contentPadding = PaddingValues(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(posts, key = { it.key }) { p -> CrazyCard(p, compact = grid) { p.url?.let { openUrl(ctx, it) } } }
                if (!end) item(span = { GridItemSpan(maxLineSpan) }) {
                    LaunchedEffect(posts.size) { if (!loading) load() }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
      }
}

@Composable
private fun CrazyCard(p: DealsRepository.TgPost, compact: Boolean, onOpen: () -> Unit) {
    Card(shape = RoundedCornerShape(if (compact) 12.dp else 16.dp), modifier = Modifier.fillMaxWidth().clickable(enabled = p.url != null, onClick = onOpen)) {
        p.imageUrl?.let { NetImage(it, Modifier.fillMaxWidth().aspectRatio(if (compact) 1f else 1.6f), ContentScale.Crop) }
        Column(Modifier.padding(if (compact) 6.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp)) {
            if (p.price != null && p.oldPrice != null) {
                Text(Money.egp(p.price), fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary,
                    style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Money.egp(p.oldPrice), textDecoration = TextDecoration.LineThrough, maxLines = 1,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.padding(2.dp))
                    Text("-${(100 * (p.oldPrice - p.price) / p.oldPrice).toInt()}%", fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                p.url?.let { u -> runCatching { java.net.URI(u).host?.removePrefix("www.") }.getOrNull() }?.let { h ->
                    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(50)) {
                        Text(h.take(18), style = MaterialTheme.typography.labelSmall, maxLines = 1, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                    }
                    Spacer(Modifier.padding(2.dp))
                }
                Text(com.dealsmasr.app.ui.components.relativeTime(p.postedAt), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Text(p.text, style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium,
                maxLines = if (compact) 3 else 8, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (p.url != null && !compact) Text("افتح العرض ←", color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
        }
    }
}

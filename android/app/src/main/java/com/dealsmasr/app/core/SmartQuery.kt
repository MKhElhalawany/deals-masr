package com.dealsmasr.app.core

/**
 * Smart search words: what the customer types (Arabic, Franco or English, any spelling) → every word a product
 * title might use. Each concept becomes a group of alternatives; a product must match one word of every group.
 * This list answers instantly; the server's AI adds more words for anything not listed here.
 */
object SmartQuery {
    private val DICT: List<List<String>> = listOf(
        // clothes
        listOf("jacket", "coat", "parka", "puffer", "جاكيت", "جاكت", "جواكت", "بالطو", "بلطو", "جاكيتات"),
        listOf("hoodie", "sweatshirt", "هودي", "هوديز", "سويت شيرت", "سويتشيرت"),
        listOf("sweater", "pullover", "cardigan", "knit", "بلوفر", "بلوفرات", "كارديجان", "تريكو"),
        listOf("t-shirt", "tshirt", "tee", "تيشيرت", "تي شيرت", "تيشرت", "تيشيرتات"),
        listOf("polo", "بولو"),
        listOf("shirt", "قميص", "قمصان", "شميز"),
        listOf("pants", "trousers", "chino", "بنطلون", "بنطال", "بناطيل", "بنطلونات"),
        listOf("jeans", "denim", "جينز", "جينس"),
        listOf("shorts", "short", "شورت", "شورتات"),
        listOf("dress", "فستان", "فساتين"),
        listOf("skirt", "جيبة", "جيب", "تنورة"),
        listOf("blouse", "top", "بلوزة", "بلوزات", "توب"),
        listOf("abaya", "عباية", "عبايات", "اسدال", "إسدال"),
        listOf("hijab", "scarf", "حجاب", "طرحة", "ايشارب", "إيشارب"),
        listOf("pajama", "pyjama", "sleepwear", "بيجامة", "بيجامات", "بيجاما"),
        listOf("underwear", "boxer", "brief", "بوكسر", "داخلي", "اندر"),
        listOf("suit", "blazer", "بدلة", "بدل", "بليزر"),
        listOf("tracksuit", "training", "ترينج", "ترنج", "ترينينج"),
        listOf("socks", "شراب", "شرابات", "جوارب"),
        listOf("sneakers", "sneaker", "trainers", "running shoes", "كوتشي", "كوتشيات", "سنيكرز"),
        listOf("shoes", "shoe", "جزمة", "جزم", "حذاء", "احذية", "أحذية"),
        listOf("sandal", "slipper", "slides", "flip flop", "صندل", "صنادل", "شبشب", "شباشب"),
        listOf("boots", "boot", "بوت", "بوط", "هاف بوت"),
        listOf("heels", "heel", "pumps", "كعب", "كعوب"),
        listOf("bag", "handbag", "tote", "شنطة", "شنط", "حقيبة"),
        listOf("backpack", "شنطة ضهر", "شنطة ظهر", "باك باك"),
        listOf("wallet", "محفظة", "محافظ"),
        listOf("watch", "ساعة", "ساعات"),
        listOf("sunglasses", "glasses", "نظارة", "نضارة", "نظارات"),
        listOf("belt", "حزام", "حزامات"),
        listOf("perfume", "fragrance", "eau de", "برفان", "برفيوم", "عطر", "عطور", "بارفان"),
        // electronics
        listOf("phone", "mobile", "smartphone", "موبايل", "موبايلات", "تليفون", "فون", "جوال", "هاتف"),
        listOf("iphone", "ايفون", "آيفون", "أيفون"),
        listOf("samsung", "galaxy", "سامسونج", "سامسونغ", "جالاكسي"),
        listOf("xiaomi", "redmi", "poco", "شاومي", "ريدمي", "بوكو"),
        listOf("tablet", "ipad", "tab", "تابلت", "ايباد", "آيباد"),
        listOf("laptop", "notebook", "macbook", "لابتوب", "لاب توب", "لابتوبات", "ماك بوك"),
        listOf("headphones", "headphone", "headset", "earbuds", "earphones", "airpods", "سماعة", "سماعات", "ايربودز", "هيدفون"),
        listOf("speaker", "soundbar", "سبيكر", "سماعة بلوتوث", "ساوند بار"),
        listOf("tv", "television", "smart tv", "تلفزيون", "تليفزيون", "شاشة تلفزيون", "تلفاز"),
        listOf("monitor", "شاشة", "شاشات", "مونيتور"),
        listOf("charger", "adapter", "شاحن", "شواحن"),
        listOf("power bank", "powerbank", "باور بانك", "باور"),
        listOf("cable", "كابل", "كابلات", "وصلة"),
        listOf("case", "cover", "جراب", "جرابات", "كفر"),
        listOf("screen protector", "اسكرينة", "سكرينة", "واقي شاشة"),
        listOf("mouse", "ماوس", "فارة"),
        listOf("keyboard", "كيبورد", "لوحة مفاتيح"),
        listOf("playstation", "ps5", "ps4", "بلايستيشن", "بلاي ستيشن"),
        listOf("camera", "كاميرا", "كاميرات"),
        listOf("smartwatch", "smart watch", "ساعة ذكية", "سمارت واتش"),
        listOf("router", "راوتر", "wifi"),
        // home & appliances
        listOf("air fryer", "airfryer", "اير فراير", "إير فراير", "قلاية هوائية", "فراير"),
        listOf("refrigerator", "fridge", "ثلاجة", "تلاجة", "ثلاجات"),
        listOf("washing machine", "washer", "غسالة", "غسالات"),
        listOf("air conditioner", "split", "تكييف", "تكييفات", "مكيف"),
        listOf("microwave", "ميكروويف", "مايكروويف"),
        listOf("blender", "mixer", "خلاط", "خلاطات"),
        listOf("kettle", "كاتل", "غلاية"),
        listOf("coffee", "espresso", "قهوة", "اسبريسو", "كوفي"),
        listOf("vacuum", "مكنسة", "مكنسة كهربائية"),
        listOf("iron", "steam", "مكواة"),
        listOf("heater", "سخان", "دفاية"),
        listOf("fan", "مروحة", "مراوح"),
        listOf("cooker", "stove", "oven", "بوتاجاز", "فرن", "بوتجاز"),
        listOf("pan", "frying pan", "طاسة", "طاسات", "مقلاة"),
        listOf("pot", "cookware", "حلة", "حلل", "طقم حلل"),
        listOf("bed sheet", "sheet", "ملاية", "ملايات", "مفرش", "مفارش"),
        listOf("pillow", "مخدة", "مخدات", "وسادة"),
        listOf("blanket", "duvet", "بطانية", "لحاف", "كوفرتة"),
        listOf("towel", "فوطة", "فوط", "بشكير"),
        // beauty & care
        listOf("shampoo", "شامبو"),
        listOf("cream", "moisturizer", "lotion", "كريم", "مرطب", "لوشن"),
        listOf("serum", "سيروم"),
        listOf("sunscreen", "sunblock", "صن بلوك", "واقي شمس"),
        listOf("lipstick", "روج", "احمر شفايف", "أحمر شفاه"),
        listOf("mascara", "ماسكرا"),
        listOf("shaver", "trimmer", "razor", "ماكينة حلاقة", "شيفر", "تريمر"),
        listOf("toothbrush", "toothpaste", "فرشاة اسنان", "معجون"),
        // kids & misc
        listOf("diapers", "pampers", "بامبرز", "حفاضات", "بامبرز"),
        listOf("toy", "toys", "lego", "لعبة", "لعب", "ليجو"),
        listOf("stroller", "عربية اطفال", "عربة اطفال", "سترولر"),
        listOf("book", "كتاب", "كتب", "رواية"),
        listOf("men", "male", "رجالي", "رجال"),
        listOf("women", "female", "ladies", "حريمي", "نسائي", "ستات"),
        listOf("kids", "children", "boys", "girls", "اطفال", "أطفال", "ولادي", "بناتي"),
    )

    private val FILLER = setOf("عايز", "عاوز", "محتاج", "ابحث", "دور", "على", "عن", "في", "من", "ل", "لو", "سمحت", "please", "for", "the", "a", "an")

    private fun norm(s: String) = s.lowercase().replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ة', 'ه').replace('ى', 'ي').trim()

    /** The customer's words → groups of alternatives (one group per concept). */
    fun groups(query: String): List<List<String>> {
        val q = norm(query)
        if (q.length < 2) return emptyList()
        val out = mutableListOf<List<String>>()
        var rest = " $q "
        // multi-word phrases first ("air fryer", "شنطة ضهر")
        DICT.forEach { g -> g.filter { ' ' in it }.firstOrNull { rest.contains(" ${norm(it)} ") }?.let { hit -> out += g; rest = rest.replace(norm(hit), " ") } }
        rest.split(Regex("\\s+")).filter { it.length >= 2 && it !in FILLER }.forEach { w ->
            val g = DICT.firstOrNull { grp -> grp.any { val n = norm(it); n == w || (w.length >= 4 && (n.startsWith(w) || w.startsWith(n) && n.length >= 4)) } }
            out += g ?: listOf(w)
        }
        return out.distinct().take(3)
    }

    /** Joins the AI's groups with ours (same concept → one bigger group). */
    fun merge(local: List<List<String>>, ai: List<List<String>>): List<List<String>> {
        if (ai.isEmpty()) return local
        val merged = ai.map { g -> (g + (local.firstOrNull { l -> l.any { x -> g.any { norm(it) == norm(x) } } } ?: emptyList())).distinct().take(14) }
        val extra = local.filter { l -> merged.none { m -> m.any { x -> l.any { norm(it) == norm(x) } } } }
        return (merged + extra).take(3)
    }
}

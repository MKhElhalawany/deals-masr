package com.dealsmasr.app.core

import android.net.Uri
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Referral (affiliate) links: the store pays us a small commission on purchases that come from our links,
 * the customer pays the same price. Set on the server in app_config key "affiliate", per store domain, e.g.
 *   {"amazon.eg": {"tag": "lo2ta-21"}, "jumia.com.eg": {"wrap": "https://network.example/?url={url}"}}
 * "wrap" sends the customer through the affiliate network's own redirect; other keys are added to the link.
 * Empty until the owner joins a store's programme — links stay exactly as they are.
 */
/** Our public Telegram deals channel (set automatically on the server when the bot is made its admin). */
object DealsChannel {
    @Volatile var username: String? = null
}

object Affiliate {
    @Volatile private var rules: Map<String, Map<String, String>> = emptyMap()

    fun load(cfg: JsonObject?) {
        rules = cfg?.mapNotNull { (host, v) ->
            runCatching { host.lowercase() to v.jsonObject.mapValues { it.value.jsonPrimitive.contentOrNull.orEmpty() } }.getOrNull()
        }?.toMap().orEmpty()
    }

    fun wrap(url: String): String = runCatching {
        val u = Uri.parse(url)
        val host = u.host?.lowercase()?.removePrefix("www.") ?: return url
        val r = rules.entries.firstOrNull { host == it.key || host.endsWith("." + it.key) }?.value ?: return url
        r["wrap"]?.takeIf { it.contains("{url}") }?.let { return it.replace("{url}", Uri.encode(url)) }
        val b = u.buildUpon()
        r.filterKeys { it != "wrap" }.forEach { (k, v) -> if (v.isNotBlank() && u.getQueryParameter(k) == null) b.appendQueryParameter(k, v) }
        b.build().toString()
    }.getOrDefault(url)
}

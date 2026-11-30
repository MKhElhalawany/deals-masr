package com.dealsmasr.app.ui.shein

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import com.dealsmasr.app.MainActivity
import com.dealsmasr.app.R

/**
 * SHEIN Saudi in the phone's real Chrome (Custom Tab): full speed, SHEIN's own search, photo search and camera work
 * exactly like in Chrome. A button in its toolbar ("اطلب من عروض مصر") sends the product the user is looking at back
 * to our app, which prices it in EGP and takes the order.
 */
object SheinTabs {
    const val ACTION_PRICE = "com.dealsmasr.app.SHEIN_PRICE"
    const val HOME = "https://ar.shein.com/"

    private fun browser(ctx: Context): String? = CustomTabsClient.getPackageName(ctx, null)
    fun available(ctx: Context) = browser(ctx) != null
    /** SHEIN opens by itself the first time the SHEIN tab is shown in an app session */
    var autoOpened = false

    /** start Chrome early so SHEIN opens instantly */
    fun warmUp(ctx: Context) { browser(ctx)?.let { runCatching { CustomTabsClient.connectAndInitialize(ctx.applicationContext, it) } } }

    private fun icon(ctx: Context): Bitmap {
        val d = ContextCompat.getDrawable(ctx, R.drawable.ic_order_bag)!!
        val px = (24 * ctx.resources.displayMetrics.density).toInt()
        return Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also { b -> d.setBounds(0, 0, px, px); d.draw(Canvas(b)) }
    }

    /** @return false when the phone has no browser that supports this (then the in-app SHEIN view is used) */
    fun open(ctx: Context, url: String = HOME): Boolean {
        val pkg = browser(ctx) ?: return false
        // Chrome fills in the page the user is on when the button is tapped
        val back = PendingIntent.getActivity(ctx, 7, Intent(ctx, MainActivity::class.java).setAction(ACTION_PRICE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        val colors = CustomTabColorSchemeParams.Builder().setToolbarColor(0xFF1E1B4B.toInt()).setNavigationBarColor(0xFF1E1B4B.toInt()).build()
        val tab = CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(colors)
            .setShowTitle(true)
            .setUrlBarHidingEnabled(true)
            .setActionButton(icon(ctx), "اطلب بالجنيه من عروض مصر", back, true)
            .addMenuItem("🛍️ احسب السعر بالجنيه واطلب", back)
            .build()
        tab.intent.setPackage(pkg)
        return runCatching { tab.launchUrl(ctx, Uri.parse(url)); true }.getOrDefault(false)
    }
}

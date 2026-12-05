package com.dealsmasr.app.core

import android.app.Activity
import android.content.Context
import com.google.android.play.core.review.ReviewManagerFactory

/**
 * «قيّم لُقطة»: Google Play's own rating card, shown inside the app (the user rates without leaving it and the
 * rating goes straight to the Play Store). Asked at a happy moment — back in the app after visiting a deal — only
 * after a few days of use, at most once a month. Google decides whether the card actually appears (its own quota),
 * and it appears only for copies installed from Google Play. No own "rate 5 stars" pre-prompt: Play policy forbids it.
 */
object RateApp {
    private const val P = "rate_app"
    fun dealOpened(ctx: Context) {
        val sp = ctx.getSharedPreferences(P, Context.MODE_PRIVATE)
        sp.edit().putInt("opens", sp.getInt("opens", 0) + 1).putBoolean("pending", true).apply()
    }

    fun maybeAsk(a: Activity) {
        val sp = a.getSharedPreferences(P, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val first = sp.getLong("first", 0L).takeIf { it > 0 } ?: now.also { sp.edit().putLong("first", it).apply() }
        if (!sp.getBoolean("pending", false)) return
        sp.edit().putBoolean("pending", false).apply()
        if (now - first < 3 * 86_400_000L || sp.getInt("opens", 0) < 3) return
        if (now - sp.getLong("asked", 0L) < 30 * 86_400_000L) return
        sp.edit().putLong("asked", now).apply()
        val m = ReviewManagerFactory.create(a)
        m.requestReviewFlow().addOnCompleteListener { t ->
            if (t.isSuccessful && !a.isFinishing) m.launchReviewFlow(a, t.result)
        }
    }
}

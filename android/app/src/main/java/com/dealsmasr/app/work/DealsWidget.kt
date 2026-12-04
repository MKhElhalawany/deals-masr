package com.dealsmasr.app.work

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.dealsmasr.app.DealsApp
import com.dealsmasr.app.MainActivity
import com.dealsmasr.app.R
import com.dealsmasr.app.core.Money
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Home-screen widget: the 3 strongest deals of the last 24 h; tap one → its page in the app. */
class DealsWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try { render(ctx, mgr, ids) } finally { pending.finish() }
        }
    }

    companion object {
        /** called after every refresh of the deals (worker / app) */
        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, DealsWidget::class.java))
            if (ids.isEmpty()) return
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { runCatching { render(ctx, mgr, ids) } }
        }

        private suspend fun render(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
            val c = (ctx.applicationContext as DealsApp).container
            val top = runCatching { c.deals.widgetDeals(3) }.getOrDefault(emptyList())
            val rows = listOf(R.id.w_d1, R.id.w_d2, R.id.w_d3)
            for (id in ids) {
                val v = RemoteViews(ctx.packageName, R.layout.widget_deals)
                v.setOnClickPendingIntent(R.id.w_title, open(ctx, null, 0))
                rows.forEachIndexed { i, row ->
                    val d = top.getOrNull(i)
                    if (d == null) v.setTextViewText(row, if (i == 0) "افتح لُقطة عشان نجيب العروض" else "")
                    else {
                        v.setTextViewText(row, "🔥 -${d.discountPct.toInt()}% · ${Money.egp(d.currentPrice)} — ${d.title.take(60)}")
                        v.setOnClickPendingIntent(row, open(ctx, "product/${d.id}", i + 1))
                    }
                }
                mgr.updateAppWidget(id, v)
            }
        }

        private fun open(ctx: Context, route: String?, code: Int): PendingIntent {
            val i = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            route?.let { i.putExtra(Notifier.EXTRA_ROUTE, it) }
            return PendingIntent.getActivity(ctx, 7300 + code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }
}

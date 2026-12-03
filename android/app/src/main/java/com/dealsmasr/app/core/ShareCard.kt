package com.dealsmasr.app.core

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.dealsmasr.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * «شارك العرض»: a ready-made picture (product photo, price, old price, discount, the app's name) for WhatsApp /
 * Facebook / Instagram, plus the text with the deal link and the app link.
 */
object ShareCard {
    private const val W = 1080
    private const val H = 1350

    suspend fun share(ctx: Context, title: String, image: String?, price: Double, oldPrice: Double?, pct: Int, store: String, text: String) {
        val file = runCatching { render(ctx, title, image, price, oldPrice, pct, store) }.getOrNull()
        val i = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, text)
        if (file != null) {
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
            i.setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else i.setType("text/plain")
        ctx.startActivity(Intent.createChooser(i, "شارك العرض").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private suspend fun render(ctx: Context, title: String, image: String?, price: Double, oldPrice: Double?, pct: Int, store: String): File =
        withContext(Dispatchers.Default) {
            val photo = image?.let {
                (ctx.imageLoader.execute(ImageRequest.Builder(ctx).data(it).allowHardware(false).size(900).build()) as? SuccessResult)
                    ?.drawable?.let { d -> (d as? android.graphics.drawable.BitmapDrawable)?.bitmap }
            }
            val font = runCatching { ResourcesCompat.getFont(ctx, R.font.cairo) }.getOrNull() ?: Typeface.DEFAULT_BOLD
            val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            // night background with a gold → violet glow (the app's look)
            c.drawColor(0xFF09080F.toInt())
            val glow = Paint().apply { shader = LinearGradient(0f, 0f, W.toFloat(), H.toFloat(), 0x556D5BFF, 0x33E9B949, Shader.TileMode.CLAMP) }
            c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), glow)
            // white photo card
            val card = RectF(60f, 60f, W - 60f, 860f)
            c.drawRoundRect(card, 48f, 48f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() })
            photo?.let { b ->
                val s = minOf((card.width() - 80) / b.width, (card.height() - 80) / b.height)
                val w = b.width * s; val h = b.height * s
                val l = card.centerX() - w / 2; val t = card.centerY() - h / 2
                c.drawBitmap(b, null, RectF(l, t, l + w, t + h), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            // discount badge
            if (pct > 0) {
                val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, 0f, 300f, 0f, 0xFFFF3D7F.toInt(), 0xFFFF7A45.toInt(), Shader.TileMode.CLAMP) }
                c.drawRoundRect(RectF(W - 330f, 90f, W - 90f, 200f), 60f, 60f, bp)
                c.drawText("-$pct%", W - 210f, 168f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0xFFFFFFFF.toInt(); textSize = 64f; typeface = font; textAlign = Paint.Align.CENTER; isFakeBoldText = true })
            }
            // title (right-to-left, 2 lines)
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 50f; typeface = font }
            val layout = StaticLayout.Builder.obtain(title, 0, title.length, tp, W - 140).setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(2).setEllipsize(android.text.TextUtils.TruncateAt.END).build()
            c.save(); c.translate(70f, 900f); layout.draw(c); c.restore()
            // price
            val pp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE9B949.toInt(); textSize = 110f; typeface = font; isFakeBoldText = true; textAlign = Paint.Align.RIGHT }
            c.drawText(Money.egp(price), W - 70f, 1140f, pp)
            oldPrice?.takeIf { it > price }?.let {
                val op = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9A98B0.toInt(); textSize = 52f; typeface = font; isStrikeThruText = true; textAlign = Paint.Align.LEFT }
                c.drawText(Money.egp(it), 70f, 1130f, op)
            }
            // footer: store + app name
            val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFBDB8FF.toInt(); textSize = 40f; typeface = font; textAlign = Paint.Align.RIGHT }
            c.drawText("على $store", W - 70f, 1215f, fp)
            val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE9B949.toInt(); textSize = 58f; typeface = font; isFakeBoldText = true; textAlign = Paint.Align.LEFT }
            c.drawText("⚡ لُقطة", 70f, 1290f, lp)
            c.drawText("أكبر خصومات مصر", W - 70f, 1290f, fp)
            val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            File(dir, "lo2ta_${System.currentTimeMillis()}.jpg").also { f -> f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        }
}

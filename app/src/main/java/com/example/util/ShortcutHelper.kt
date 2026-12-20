package com.example.util

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.data.model.WebAppEntry

object ShortcutHelper {

    const val EXTRA_SHORTCUT_URL = "palladium_shortcut_url"
    const val EXTRA_SHORTCUT_ID = "palladium_shortcut_id"
    const val EXTRA_SHORTCUT_NAME = "palladium_shortcut_name"

    fun isPinSupported(context: Context): Boolean {
        return ShortcutManagerCompat.isRequestPinShortcutSupported(context)
    }

    fun pinWebAppShortcut(
        context: Context,
        entry: WebAppEntry,
        favicon: Bitmap?
    ): Boolean {
        if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
            return false
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(EXTRA_SHORTCUT_URL, entry.url)
            putExtra(EXTRA_SHORTCUT_ID, entry.id)
            putExtra(EXTRA_SHORTCUT_NAME, entry.name)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

        val iconBitmap = buildShortcutIconBitmap(entry, favicon)
        val shortcut = ShortcutInfoCompat.Builder(context, "webapp_${entry.id}")
            .setShortLabel(entry.name.take(24))
            .setLongLabel(entry.name)
            .setIcon(IconCompat.createWithBitmap(iconBitmap))
            .setIntent(launchIntent)
            .build()

        return ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    }

    private fun buildShortcutIconBitmap(entry: WebAppEntry, favicon: Bitmap?): Bitmap {
        val size = 192
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1E1E1E.toInt()
        }
        val radius = size * 0.24f
        canvas.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), radius, radius, bgPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            color = 0x33FFFFFF
        }
        canvas.drawRoundRect(RectF(2f, 2f, size - 2f, size - 2f), radius, radius, borderPaint)

        if (favicon != null && favicon.width > 0 && favicon.height > 0) {
            val pad = (size * 0.22f).toInt()
            val dest = Rect(pad, pad, size - pad, size - pad)
            canvas.drawBitmap(favicon, null, dest, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        } else {
            val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = entry.accentHex.toInt()
                alpha = 46
            }
            canvas.drawCircle(size / 2f, size / 2f, size * 0.30f, accentPaint)

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFF5F5F5.toInt()
                textSize = size * 0.40f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val fm = textPaint.fontMetrics
            val baseline = size / 2f - (fm.ascent + fm.descent) / 2f
            canvas.drawText(entry.monogram, size / 2f, baseline, textPaint)
        }

        return output
    }
}

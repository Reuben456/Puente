package com.joy.puente

import android.graphics.Rect
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.Canvas
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.max
import kotlin.math.min

/** A recognized text block, its box in image pixels, and what to paint over it. */
data class OverlayItem(
    val box: Rect,
    val source: String,
    val translation: String,
    val refined: Boolean = false,
)

enum class FitMode { FILL, FIT }

/** Paints translations over the original text, like a sign that has been re-lettered. */
@androidx.compose.runtime.Composable
fun TextOverlay(
    items: List<OverlayItem>,
    imageWidth: Int,
    imageHeight: Int,
    fit: FitMode,
    modifier: Modifier = Modifier,
    accent: Color,
) {
    val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.rgb(20, 20, 20) }
    Canvas(modifier) {
        if (imageWidth <= 0 || imageHeight <= 0) return@Canvas
        val sx = size.width / imageWidth
        val sy = size.height / imageHeight
        val scale = if (fit == FitMode.FILL) max(sx, sy) else min(sx, sy)
        val dx = (size.width - imageWidth * scale) / 2f
        val dy = (size.height - imageHeight * scale) / 2f

        for (item in items) {
            if (item.translation.isBlank()) continue
            val left = dx + item.box.left * scale - 4
            val top = dy + item.box.top * scale - 4
            val w = item.box.width() * scale + 8
            val h = item.box.height() * scale + 8
            if (w < 8 || h < 8) continue

            drawRoundRect(Color.White, Offset(left, top), Size(w, h), CornerRadius(8f))
            if (item.refined) {
                drawRoundRect(accent, Offset(left, top), Size(w, h), CornerRadius(8f), style = Stroke(3f))
            }

            // Shrink the font until the translation fits inside the original box.
            val maxW = (w - 8).toInt().coerceAtLeast(10)
            var textSize = min(h * 0.8f, 64f)
            var layout: StaticLayout
            while (true) {
                paint.textSize = textSize
                layout = StaticLayout.Builder.obtain(item.translation, 0, item.translation.length, paint, maxW)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setIncludePad(false)
                    .build()
                if (layout.height <= h - 4 || textSize <= 9f) break
                textSize *= 0.88f
            }
            drawContext.canvas.nativeCanvas.apply {
                save()
                translate(left + 4, top + max(2f, (h - layout.height) / 2f))
                clipRect(0f, 0f, w.toFloat(), h.toFloat())
                layout.draw(this)
                restore()
            }
        }
    }
}

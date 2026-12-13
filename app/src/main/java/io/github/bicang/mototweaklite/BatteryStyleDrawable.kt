package io.github.bicang.mototweaklite

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import kotlin.math.roundToInt

/** 自定义电池图标绘制（圆形电量环 / 药丸电量条 / 纯数字）。 */
internal class BatteryStyleDrawable(
    context: Context,
    val style: BatteryIconStyle,
    private var level: Int,
    private var charging: Boolean,
    private var tint: Int,
    private var showPercent: Boolean
) : Drawable() {
    private val density = context.resources.displayMetrics.density
    private val size = requireNotNull(BatteryIconSize.forStyle(style))
    private val isCircle = style == BatteryIconStyle.CIRCLE || style == BatteryIconStyle.CIRCLE_NUM
    private val isPercentOnly = style == BatteryIconStyle.PERCENT_ONLY
    private val viewportWidth = if (isCircle) 22f else if (isPercentOnly) 24f else 32f
    private val viewportHeight = if (isCircle) 22f else if (isPercentOnly) 16f else 20f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val ring = RectF(1.4f, 1.4f, 20.6f, 20.6f)
    private val body = RectF(0.9f, 2f, 29f, 18f)
    private val terminal = RectF(28.5f, 7f, 31.5f, 13f)
    private val fill = RectF()
    private val clip = Path().apply { addRoundRect(body, 3.2f, 3.2f, Path.Direction.CW) }
    private var alphaValue = 255

    fun update(level: Int, charging: Boolean, tint: Int, showPercent: Boolean) {
        if (this.level == level && this.charging == charging && this.tint == tint && this.showPercent == showPercent) return
        this.level = level
        this.charging = charging
        this.tint = tint
        this.showPercent = showPercent
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        val scale = minOf(bounds.width() / viewportWidth, bounds.height() / viewportHeight)
        val saved = canvas.save()
        try {
            canvas.translate(
                bounds.exactCenterX() - viewportWidth * scale / 2f,
                bounds.exactCenterY() - viewportHeight * scale / 2f
            )
            canvas.scale(scale, scale)
            val percent = level.coerceIn(0, 100)
            // 充电时用绿色，未充电用传入的系统色，一眼区分是否在充电
            val primary = if (charging) COLOR_CHARGING else tint
            paint.color = primary
            textPaint.color = primary
            textPaint.alpha = alphaValue
            when {
                isPercentOnly -> drawPercentOnly(canvas, percent)
                isCircle -> drawCircle(canvas, percent)
                else -> drawBattery(canvas, percent)
            }
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    private fun drawCircle(canvas: Canvas, percent: Int) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.2f
        paint.strokeCap = Paint.Cap.BUTT
        paint.alpha = (alphaValue * 0.24f).roundToInt()
        canvas.drawOval(ring, paint)
        paint.alpha = alphaValue
        canvas.drawArc(ring, -90f, 360f * percent / 100f, false, paint)
        if (showPercent) drawPercentText(canvas, percent, 11f, 11f, 10f, 14.5f)
    }

    /** 只百分比数字：不画外壳，居中显示电量数字。 */
    private fun drawPercentOnly(canvas: Canvas, percent: Int) {
        paint.alpha = alphaValue
        drawPercentText(canvas, percent, viewportWidth / 2f, viewportHeight / 2f, 14f, viewportWidth - 2f)
    }

    private fun drawBattery(canvas: Canvas, percent: Int) {
        paint.style = Paint.Style.FILL
        paint.alpha = (alphaValue * 0.25f).roundToInt()
        canvas.drawRoundRect(body, 3.2f, 3.2f, paint)
        fill.set(body.left, body.top, body.left + body.width() * percent / 100f, body.bottom)
        if (percent > 0) {
            val saved = canvas.save()
            canvas.clipPath(clip)
            paint.alpha = alphaValue
            canvas.drawRect(fill, paint)
            canvas.restoreToCount(saved)
        }
        paint.alpha = (alphaValue * 0.55f).roundToInt()
        canvas.drawRoundRect(terminal, 0.8f, 0.8f, paint)
        if (showPercent) {
            drawPercentText(canvas, percent, body.centerX(), body.centerY(), 13f, 24f)
            if (percent > 0) {
                val saved = canvas.save()
                canvas.clipPath(clip)
                canvas.clipRect(fill)
                // 数字压在已填充部分上时，按填充色深浅选黑/白，保证可读
                val fillColor = if (charging) COLOR_CHARGING else tint
                textPaint.color = if (Color.luminance(fillColor) > 0.5f) Color.BLACK else Color.WHITE
                drawPercentText(canvas, percent, body.centerX(), body.centerY(), 13f, 24f)
                canvas.restoreToCount(saved)
            }
        }
    }

    private fun drawPercentText(canvas: Canvas, percent: Int, cx: Float, cy: Float, textSize: Float, maxWidth: Float) {
        val text = percent.toString()
        textPaint.textSize = textSize
        val textWidth = textPaint.measureText(text)
        if (textWidth > maxWidth) textPaint.textSize *= maxWidth / textWidth
        val metrics = textPaint.fontMetrics
        canvas.drawText(text, cx, cy - (metrics.ascent + metrics.descent) / 2f, textPaint)
    }

    override fun setAlpha(alpha: Int) {
        alphaValue = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        textPaint.colorFilter = if (isCircle) colorFilter else null
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getIntrinsicWidth(): Int = (size.widthDp * density).roundToInt()
    override fun getIntrinsicHeight(): Int = (size.heightDp * density).roundToInt()

    private companion object {
        const val COLOR_CHARGING = 0xFF4CAF50.toInt() // 充电时整体变绿
    }
}

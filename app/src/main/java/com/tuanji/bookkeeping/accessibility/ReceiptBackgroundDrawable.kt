package com.tuanji.bookkeeping.accessibility

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.core.graphics.withClip
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.widget.ReceiptCornerStyle
import com.tuanji.bookkeeping.widget.SystemTouchpointTheme

/** 随四套主题切换形制的小票浮层背景：云岫/玄天切角笺纸、素笺方角宣纸、青碧圆角晶卡。 */
class ReceiptBackgroundDrawable(
    private val density: Float,
    internal val appliedThemeId: AppThemeId = AppThemeId.YUNXIU_JADE
) : Drawable() {
    private val themeStyle = SystemTouchpointTheme.receiptFor(appliedThemeId)
    internal val cornerStyle: ReceiptCornerStyle get() = themeStyle.cornerStyle
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = themeStyle.borderColor
    }
    private val mountainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = themeStyle.mountainColor
    }
    private var alphaScale = 255

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return
        val left = bounds.left.toFloat()
        val top = bounds.top.toFloat()
        val right = bounds.right.toFloat()
        val bottom = bounds.bottom.toFloat()
        val cardPath = when (themeStyle.cornerStyle) {
            ReceiptCornerStyle.ASYMMETRIC_CUT -> {
                val bigCut = 18f * density
                val smallCut = 5f * density
                Path().apply {
                    moveTo(left + bigCut, top)
                    lineTo(right - smallCut, top)
                    lineTo(right, top + smallCut)
                    lineTo(right, bottom - bigCut)
                    lineTo(right - bigCut, bottom)
                    lineTo(left + smallCut, bottom)
                    lineTo(left, bottom - smallCut)
                    lineTo(left, top + bigCut)
                    close()
                }
            }
            ReceiptCornerStyle.SCROLL_SQUARE -> {
                val r = 6f * density
                Path().apply {
                    addRoundRect(RectF(left, top, right, bottom), r, r, Path.Direction.CW)
                }
            }
            ReceiptCornerStyle.CRYSTAL_ROUND -> {
                val r = 20f * density
                Path().apply {
                    addRoundRect(RectF(left, top, right, bottom), r, r, Path.Direction.CW)
                }
            }
        }
        fillPaint.shader = LinearGradient(
            left, top, right, bottom,
            themeStyle.gradientColors,
            floatArrayOf(0f, 0.6f, 1f),
            Shader.TileMode.CLAMP
        )
        fillPaint.alpha = alphaScale
        canvas.drawPath(cardPath, fillPaint)

        val width = right - left
        val height = bottom - top
        val mountain = Path().apply {
            moveTo(left + width * 0.62f, bottom)
            lineTo(left + width * 0.74f, bottom - height * 0.42f)
            cubicTo(
                left + width * 0.80f, bottom - height * 0.16f,
                left + width * 0.84f, bottom - height * 0.48f,
                left + width * 0.90f, bottom - height * 0.30f
            )
            cubicTo(
                left + width * 0.95f, bottom - height * 0.18f,
                left + width * 0.98f, bottom - height * 0.34f,
                right, bottom - height * 0.24f
            )
            lineTo(right, bottom)
            close()
        }
        canvas.withClip(cardPath) {
            drawPath(mountain, mountainPaint)
        }

        strokePaint.color = themeStyle.borderColor
        strokePaint.alpha = (android.graphics.Color.alpha(themeStyle.borderColor) * alphaScale) / 255
        canvas.drawPath(cardPath, strokePaint)
    }

    override fun setAlpha(alpha: Int) {
        alphaScale = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
        mountainPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

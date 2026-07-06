package com.evilgenius79.compasscalibrator

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Animated calibration guide: a phone glides along a figure-8 (lemniscate)
 * path, showing the wrist motion that recalibrates the magnetometer.
 */
class Figure8View @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var t = 0f

    private val pathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = ContextCompat.getColor(context, R.color.figure8_path)
    }
    private val phonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.text_primary)
    }
    private val screenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.background)
    }
    private val lemniscate = Path()
    private val phoneRect = RectF()
    private val screenRect = RectF()

    private var animator: ValueAnimator? = null

    fun startAnimation() {
        if (animator != null) return
        animator = ValueAnimator.ofFloat(0f, (2 * Math.PI).toFloat()).apply {
            duration = 3500L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                t = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun stopAnimation() {
        animator?.cancel()
        animator = null
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }

    private fun pointX(t: Double): Float = (width / 2f) + (width * 0.38f) * sin(t).toFloat()

    private fun pointY(t: Double): Float =
        (height / 2f) + (height * 0.42f) * (sin(2 * t) / 2.0).toFloat()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        val density = resources.displayMetrics.density

        // Trace the lemniscate of Gerono once per size; cheap enough to rebuild each frame.
        pathPaint.strokeWidth = 2f * density
        lemniscate.reset()
        val steps = 120
        for (i in 0..steps) {
            val a = 2 * Math.PI * i / steps
            if (i == 0) lemniscate.moveTo(pointX(a), pointY(a))
            else lemniscate.lineTo(pointX(a), pointY(a))
        }
        canvas.drawPath(lemniscate, pathPaint)

        // Phone position and direction of travel.
        val td = t.toDouble()
        val x = pointX(td)
        val y = pointY(td)
        val dx = cos(td)
        val dy = cos(2 * td)
        val angle = Math.toDegrees(atan2(dy, dx)).toFloat()

        val phoneW = 26f * density
        val phoneH = 48f * density

        canvas.save()
        canvas.rotate(angle, x, y)
        phoneRect.set(x - phoneW / 2, y - phoneH / 2, x + phoneW / 2, y + phoneH / 2)
        canvas.drawRoundRect(phoneRect, 6f * density, 6f * density, phonePaint)
        screenRect.set(
            phoneRect.left + 3f * density,
            phoneRect.top + 6f * density,
            phoneRect.right - 3f * density,
            phoneRect.bottom - 6f * density
        )
        canvas.drawRoundRect(screenRect, 3f * density, 3f * density, screenPaint)
        canvas.restore()
    }
}

package com.evilgenius79.compasscalibrator

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * A rotating compass rose with a fixed index needle at the top.
 * The outer ring is tinted with the current magnetometer accuracy color.
 */
class CompassView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var headingDegrees: Float = 0f
        set(value) {
            field = value
            invalidate()
        }

    var accuracyColor: Int = Color.GRAY
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = ContextCompat.getColor(context, R.color.text_secondary)
    }
    private val majorTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = ContextCompat.getColor(context, R.color.text_primary)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = ContextCompat.getColor(context, R.color.text_primary)
        isFakeBoldText = true
    }
    private val northLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = ContextCompat.getColor(context, R.color.needle)
        isFakeBoldText = true
    }
    private val degreeLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = ContextCompat.getColor(context, R.color.text_secondary)
    }
    private val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.needle)
    }
    private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.text_primary)
    }
    private val needlePath = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val cx = width / 2f
        val cy = height / 2f
        val radius = min(width, height) / 2f * 0.92f
        val density = resources.displayMetrics.density

        // Outer accuracy ring.
        ringPaint.color = accuracyColor
        ringPaint.strokeWidth = 3f * density
        canvas.drawCircle(cx, cy, radius, ringPaint)

        val tickOuter = radius * 0.96f
        labelPaint.textSize = radius * 0.16f
        northLabelPaint.textSize = radius * 0.16f
        degreeLabelPaint.textSize = radius * 0.09f
        tickPaint.strokeWidth = 1.5f * density
        majorTickPaint.strokeWidth = 2.5f * density

        // Tick marks and labels rotate with the rose; text is drawn upright
        // at computed positions instead of rotating the canvas.
        for (deg in 0 until 360 step 5) {
            val angleRad = Math.toRadians((deg - headingDegrees).toDouble())
            val s = sin(angleRad).toFloat()
            val c = -cos(angleRad).toFloat()
            val major = deg % 90 == 0
            val medium = deg % 30 == 0
            val tickInner = tickOuter - radius * (if (major) 0.10f else if (medium) 0.07f else 0.04f)
            canvas.drawLine(
                cx + tickOuter * s, cy + tickOuter * c,
                cx + tickInner * s, cy + tickInner * c,
                if (major) majorTickPaint else tickPaint
            )

            if (major) {
                val label = when (deg) {
                    0 -> "N"; 90 -> "E"; 180 -> "S"; else -> "W"
                }
                val paint = if (deg == 0) northLabelPaint else labelPaint
                val lr = tickOuter - radius * 0.21f
                canvas.drawText(
                    label,
                    cx + lr * s,
                    cy + lr * c - (paint.ascent() + paint.descent()) / 2f,
                    paint
                )
            } else if (medium) {
                val lr = tickOuter - radius * 0.17f
                canvas.drawText(
                    deg.toString(),
                    cx + lr * s,
                    cy + lr * c - (degreeLabelPaint.ascent() + degreeLabelPaint.descent()) / 2f,
                    degreeLabelPaint
                )
            }
        }

        // Fixed index needle at the top pointing at the current heading.
        val needleWidth = radius * 0.09f
        val needleTop = cy - radius * 1.02f
        needlePath.reset()
        needlePath.moveTo(cx, needleTop + radius * 0.16f)
        needlePath.lineTo(cx - needleWidth, needleTop)
        needlePath.lineTo(cx + needleWidth, needleTop)
        needlePath.close()
        canvas.drawPath(needlePath, needlePaint)

        canvas.drawCircle(cx, cy, 4f * density, centerPaint)
    }
}

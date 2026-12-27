package com.github.billsix.hanoi

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat

/**
 * A figure of the one rule of the puzzle: on the left a smaller disc on a larger one,
 * which is allowed; on the right a larger disc on a smaller one, struck through, which is
 * not. Each half has a caption.
 */
class LegalMoveDiagramView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    private val density: Float = resources.displayMetrics.density
    private val discPaint: Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ContextCompat.getColor(context, R.color.diagram_disc)
        }
    private val accentPaint: Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = CAPTION_DP * density
            strokeWidth = STRIKE_DP * density
        }
    private val rect: RectF = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val half: Float = width / 2f
        drawExample(canvas, 0f, half, isLegal = true)
        drawExample(canvas, half, half, isLegal = false)
    }

    /** One two-disc stack centered in the span of [spanWidth] starting at [left]. */
    private fun drawExample(canvas: Canvas, left: Float, spanWidth: Float, isLegal: Boolean) {
        val centre: Float = left + spanWidth / 2f
        val discHeight: Float = DISC_HEIGHT_DP * density
        val top: Float = TOP_DP * density
        val large: Float = minOf(LARGE_DP * density, spanWidth * 0.8f)
        val small: Float = large * 0.55f
        val lower: Float = if (isLegal) large else small
        val upper: Float = if (isLegal) small else large
        val corner: Float = discHeight / 4f
        rect.set(centre - lower / 2f, top + discHeight, centre + lower / 2f, top + 2f * discHeight)
        canvas.drawRoundRect(rect, corner, corner, discPaint)
        rect.set(centre - upper / 2f, top, centre + upper / 2f, top + discHeight - density)
        canvas.drawRoundRect(rect, corner, corner, discPaint)

        accentPaint.color =
            ContextCompat.getColor(context, if (isLegal) R.color.diagram_ok else R.color.diagram_no)
        if (!isLegal) {
            canvas.drawLine(
                centre - large / 2f,
                top - STRIKE_DP * density,
                centre + large / 2f,
                top + discHeight + STRIKE_DP * density,
                accentPaint,
            )
        }
        val caption: String =
            context.getString(if (isLegal) R.string.diagram_legal else R.string.diagram_illegal)
        canvas.drawText(caption, centre, top + 2f * discHeight + 2f * CAPTION_DP * density, accentPaint)
    }

    private companion object {
        const val CAPTION_DP: Float = 14f
        const val STRIKE_DP: Float = 3f
        const val DISC_HEIGHT_DP: Float = 18f
        const val TOP_DP: Float = 16f
        const val LARGE_DP: Float = 96f
    }
}

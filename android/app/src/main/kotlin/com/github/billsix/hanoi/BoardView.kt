package com.github.billsix.hanoi

import android.content.Context
import android.content.res.TypedArray
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import com.github.billsix.hanoi.engine.BoardState
import com.github.billsix.hanoi.engine.Labelling
import com.github.billsix.hanoi.engine.PegState
import kotlin.math.max
import kotlin.math.min

/**
 * The board drawn on a canvas: three pegs, each with its current label in the colour of
 * that label, and the discs, sized and coloured by their number. Under a labelling other
 * than the default, the physical peg numbers are written beneath the labels.
 *
 * Each third of the view is the touch target of one peg; a tap reports the physical peg
 * number to [onPegTapped]. The view decides nothing about the game. Its content
 * description states the board in words, and it offers one accessibility action per peg.
 */
class BoardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    /** Called with the physical number (1 to 3) of a tapped peg. */
    var onPegTapped: ((Int) -> Unit)? = null

    private var board: BoardState? = null
    private var selectedPeg: Int? = null
    private var targetPegs: Set<Int> = emptySet()
    private var tappedPeg: Int? = null
    private var accessibilityActionIds: List<Int> = emptyList()

    private val density: Float = resources.displayMetrics.density
    private val discColors: List<Int> = loadDiscColors()
    private val labelColors: List<Int> =
        listOf(R.color.label_1, R.color.label_2, R.color.label_3).map { id: Int ->
            ContextCompat.getColor(context, id)
        }
    private val fillPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edgePaint: Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = density
            color = ContextCompat.getColor(context, R.color.board_disc_edge)
        }
    private val targetPaint: Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * density
            color = ContextCompat.getColor(context, R.color.board_target_outline)
        }
    private val textPaint: Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
    private val rect: RectF = RectF()

    /**
     * Shows [newBoard], with the peg [newSelectedPeg] (a physical number, or `null`)
     * marked as the picked source and [newTargetPegs] outlined as places its disc may go.
     */
    fun show(newBoard: BoardState, newSelectedPeg: Int?, newTargetPegs: Set<Int>) {
        board = newBoard
        selectedPeg = newSelectedPeg
        targetPegs = newTargetPegs
        contentDescription = describe(newBoard, newSelectedPeg)
        accessibilityActionIds.forEach { id: Int -> ViewCompat.removeAccessibilityAction(this, id) }
        accessibilityActionIds =
            newBoard.pegs.map { peg: PegState ->
                ViewCompat.addAccessibilityAction(
                    this,
                    context.getString(R.string.board_action_tap_peg, peg.label),
                ) { _, _ ->
                    onPegTapped?.invoke(peg.number)
                    true
                }
            }
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean =
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> true
            MotionEvent.ACTION_UP -> {
                tappedPeg = pegAt(event.x)
                performClick()
                true
            }
            else -> super.onTouchEvent(event)
        }

    override fun performClick(): Boolean {
        super.performClick()
        val peg: Int? = tappedPeg
        tappedPeg = null
        if (peg != null) {
            onPegTapped?.invoke(peg)
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val shown: BoardState = board ?: return
        val columnWidth: Float = width / PEG_COUNT.toFloat()
        val labelRadius: Float = min(LABEL_RADIUS_DP * density, columnWidth / 4f)
        val referenceHeight: Float = REFERENCE_TEXT_DP * density * 1.6f
        val baseY: Float = height - (2f * labelRadius + referenceHeight + 3f * GAP_DP * density)
        val top: Float = GAP_DP * density
        val discHeight: Float =
            min(MAX_DISC_HEIGHT_DP * density, max(1f, (baseY - top) / (shown.discCount + 2)))
        val relabelled: Boolean = shown.labelling != Labelling.ONE_TWO_THREE

        shown.pegs.forEachIndexed { index: Int, peg: PegState ->
            val left: Float = index * columnWidth
            val centre: Float = left + columnWidth / 2f
            drawColumnMarks(canvas, peg, left, columnWidth)
            val labelColor: Int = labelColors[(peg.label - 1).coerceIn(labelColors.indices)]

            // The rod, then the base under it.
            fillPaint.color = labelColor
            val rodHalf: Float = ROD_WIDTH_DP * density / 2f
            rect.set(centre - rodHalf, baseY - discHeight * (shown.discCount + 1), centre + rodHalf, baseY)
            canvas.drawRoundRect(rect, rodHalf, rodHalf, fillPaint)
            fillPaint.color = ContextCompat.getColor(context, R.color.board_base)
            rect.set(left + GAP_DP * density, baseY, left + columnWidth - GAP_DP * density, baseY + BASE_DP * density)
            canvas.drawRect(rect, fillPaint)

            drawDiscs(canvas, shown.discCount, peg, centre, columnWidth, baseY, discHeight)

            // The label in its colour, and the physical number beneath when they differ.
            val labelY: Float = baseY + (BASE_DP + GAP_DP) * density + labelRadius
            fillPaint.color = labelColor
            canvas.drawCircle(centre, labelY, labelRadius, fillPaint)
            textPaint.color = ContextCompat.getColor(context, R.color.board_label_text)
            textPaint.textSize = labelRadius * 1.2f
            canvas.drawText(peg.label.toString(), centre, labelY - textCentreOffset(), textPaint)
            if (relabelled) {
                textPaint.color = ContextCompat.getColor(context, R.color.text_secondary)
                textPaint.textSize = REFERENCE_TEXT_DP * density
                canvas.drawText(
                    context.getString(R.string.board_peg_reference, peg.number),
                    centre,
                    labelY + labelRadius + referenceHeight * 0.8f,
                    textPaint,
                )
            }
        }
    }

    /** The highlight of the picked column and the outline of a column a disc may go to. */
    private fun drawColumnMarks(canvas: Canvas, peg: PegState, left: Float, columnWidth: Float) {
        val inset: Float = GAP_DP * density / 2f
        val radius: Float = GAP_DP * density
        rect.set(left + inset, inset, left + columnWidth - inset, height - inset)
        if (peg.number == selectedPeg) {
            fillPaint.color = ContextCompat.getColor(context, R.color.board_selected_column)
            canvas.drawRoundRect(rect, radius, radius, fillPaint)
        }
        if (peg.number in targetPegs) {
            canvas.drawRoundRect(rect, radius, radius, targetPaint)
        }
    }

    /** The discs of [peg], bottom first; the top disc of the picked peg is drawn lifted. */
    private fun drawDiscs(
        canvas: Canvas,
        discCount: Int,
        peg: PegState,
        centre: Float,
        columnWidth: Float,
        baseY: Float,
        discHeight: Float,
    ) {
        val narrowest: Float = columnWidth * NARROWEST_DISC
        val widest: Float = columnWidth * WIDEST_DISC
        val step: Float = if (discCount > 1) (widest - narrowest) / (discCount - 1) else 0f
        peg.discs.forEachIndexed { level: Int, size: Int ->
            val discWidth: Float = if (discCount > 1) narrowest + step * (size - 1) else (narrowest + widest) / 2f
            val isLifted: Boolean = peg.number == selectedPeg && level == peg.discs.lastIndex
            val bottom: Float = baseY - level * discHeight - if (isLifted) discHeight * LIFT else 0f
            rect.set(centre - discWidth / 2f, bottom - discHeight + density, centre + discWidth / 2f, bottom)
            val corner: Float = discHeight / 3f
            fillPaint.color = discColors[(size - 1).mod(discColors.size)]
            canvas.drawRoundRect(rect, corner, corner, fillPaint)
            canvas.drawRoundRect(rect, corner, corner, edgePaint)
            if (discHeight >= MIN_NUMBERED_DISC_DP * density) {
                textPaint.color = ContextCompat.getColor(context, R.color.board_disc_text)
                textPaint.textSize = discHeight * 0.6f
                canvas.drawText(size.toString(), centre, rect.centerY() - textCentreOffset(), textPaint)
            }
        }
    }

    /** How far below the baseline the vertical centre of the current text size lies. */
    private fun textCentreOffset(): Float = (textPaint.descent() + textPaint.ascent()) / 2f

    /** The physical number of the peg whose third of the view holds [x]. */
    private fun pegAt(x: Float): Int {
        val columnWidth: Float = max(1f, width / PEG_COUNT.toFloat())
        return (x / columnWidth).toInt().coerceIn(0, PEG_COUNT - 1) + 1
    }

    private fun describe(shown: BoardState, picked: Int?): String {
        val pegs: List<String> =
            shown.pegs.map { peg: PegState ->
                if (peg.discs.isEmpty()) {
                    context.getString(R.string.board_description_peg_empty, peg.label, peg.number)
                } else {
                    context.getString(
                        R.string.board_description_peg,
                        peg.label,
                        peg.number,
                        peg.discs.joinToString(", "),
                    )
                }
            }
        val pickedPeg: PegState? = shown.pegs.firstOrNull { it.number == picked }
        val selection: List<String> =
            listOfNotNull(
                pickedPeg?.let { peg: PegState ->
                    context.getString(R.string.board_description_selected, peg.label)
                },
            )
        return (pegs + selection).joinToString(" ")
    }

    private fun loadDiscColors(): List<Int> {
        val array: TypedArray = resources.obtainTypedArray(R.array.disc_colors)
        val colors: List<Int> = (0 until array.length()).map { index: Int -> array.getColor(index, 0) }
        array.recycle()
        return colors
    }

    private companion object {
        const val PEG_COUNT: Int = 3
        const val GAP_DP: Float = 8f
        const val BASE_DP: Float = 6f
        const val ROD_WIDTH_DP: Float = 8f
        const val LABEL_RADIUS_DP: Float = 18f
        const val REFERENCE_TEXT_DP: Float = 13f
        const val MAX_DISC_HEIGHT_DP: Float = 36f
        const val MIN_NUMBERED_DISC_DP: Float = 16f
        const val NARROWEST_DISC: Float = 0.25f
        const val WIDEST_DISC: Float = 0.9f
        const val LIFT: Float = 0.6f
    }
}

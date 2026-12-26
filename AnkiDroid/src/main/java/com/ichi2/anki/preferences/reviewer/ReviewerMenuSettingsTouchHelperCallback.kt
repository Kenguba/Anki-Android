// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences.reviewer

import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.view.DragEvent
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.ichi2.anki.common.style.ShareStyleTokens

internal fun moveAction(
    columns: List<MutableList<ViewerAction>>,
    fromCol: Int,
    fromPos: Int,
    toCol: Int,
    toPos: Int,
): Boolean {
    if (fromCol !in columns.indices || toCol !in columns.indices) return false
    val src = columns[fromCol]
    if (fromPos !in src.indices) return false
    val dst = columns[toCol]
    val clamped = toPos.coerceIn(0, if (fromCol == toCol) src.lastIndex else dst.size)
    if (fromCol == toCol && fromPos == clamped) return false
    dst.add(clamped, src.removeAt(fromPos))
    return true
}

internal data class ToolbarColumn(
    val container: View,
    val recyclerView: RecyclerView,
    val adapter: ReviewerMenuSettingsAdapter,
    val baseBg: Drawable,
    val dragBg: Drawable,
)

internal class ReviewerMenuDragController(
    private val columns: List<ToolbarColumn>,
    private val onDrop: () -> Unit,
    private val onPreviewChanged: () -> Unit = {},
) {
    private val ctx = columns.first().container.context
    private val density = ctx.resources.displayMetrics.density
    private val edgeZonePx = ShareStyleTokens.TP_48 * density
    private val scrollStep = (10f * density).toInt().coerceAtLeast(1)
    private var activeAction: ViewerAction? = null
    private var curCol = -1
    private var curPos = -1
    private var hoverCol = -1

    fun attach() = columns.forEachIndexed { i, col ->
        View.OnDragListener { v, e -> handleDrag(i, col, v, e) }.let { col.container.setOnDragListener(it); col.recyclerView.setOnDragListener(it) }
    }

    fun startDrag(
        colIndex: Int,
        cardView: View,
        action: ViewerAction,
    ) {
        if (activeAction != null) return
        val pos = columns[colIndex].adapter.items.indexOf(action)
        if (pos < 0) return
        cardView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        activeAction = action
        curCol = colIndex
        curPos = pos
        setDragged(action)
        val shadow =
            object : View.DragShadowBuilder(cardView) {
                override fun onDrawShadow(canvas: Canvas) {
                    canvas.scale(1.04f, 1.04f, view.width / 2f, view.height / 2f)
                    super.onDrawShadow(canvas)
                }
            }
        if (!ViewCompat.startDragAndDrop(cardView, null, shadow, action, 0)) {
            finishDrag()
        }
    }

    private fun setHover(colIdx: Int) {
        if (hoverCol == colIdx) return
        columns.getOrNull(hoverCol)?.let { it.container.background = it.baseBg }
        hoverCol = colIdx; columns.getOrNull(colIdx)?.let { it.container.background = it.dragBg }
    }

    private fun handleDrag(
        colIdx: Int,
        col: ToolbarColumn,
        target: View,
        e: DragEvent,
    ): Boolean =
        when (e.action) {
            DragEvent.ACTION_DRAG_STARTED -> activeAction != null
            DragEvent.ACTION_DRAG_ENTERED -> { setHover(colIdx); true }
            DragEvent.ACTION_DRAG_EXITED -> { if (target === col.container && hoverCol == colIdx) setHover(-1); true }
            DragEvent.ACTION_DRAG_LOCATION -> {
                setHover(colIdx)
                val rv = col.recyclerView
                val localY = if (target === rv) e.y else e.y - rv.top
                if (localY < edgeZonePx) rv.scrollBy(0, -scrollStep) else if (localY > rv.height - edgeZonePx) rv.scrollBy(0, scrollStep)
                moveToTarget(colIdx, rv, localY)
                true
            }
            DragEvent.ACTION_DROP -> true
            DragEvent.ACTION_DRAG_ENDED -> {
                setHover(-1)
                if (activeAction != null) finishDrag()
                true
            }
            else -> false
        }

    private fun moveToTarget(
        targetCol: Int,
        rv: RecyclerView,
        localY: Float,
    ) {
        var targetPos = columns[targetCol].adapter.items.size
        for (i in 0 until rv.childCount) {
            val child = rv.getChildAt(i)
            if (localY < child.top + child.height / 2f) {
                val pos = rv.getChildAdapterPosition(child)
                if (pos != RecyclerView.NO_POSITION) {
                    targetPos = pos
                    break
                }
            }
        }
        if (targetCol == curCol && targetPos > curPos) targetPos -= 1
        val lists = columns.map { it.adapter.items }
        val fromCol = curCol
        val fromPos = curPos
        val clamped = targetPos.coerceIn(0, if (fromCol == targetCol) lists[fromCol].lastIndex else lists[targetCol].size)
        if (!moveAction(lists, fromCol, fromPos, targetCol, clamped)) return

        if (fromCol == targetCol) {
            columns[fromCol].adapter.notifyItemMoved(fromPos, clamped)
        } else {
            columns[fromCol].adapter.notifyItemRemoved(fromPos)
            columns[targetCol].adapter.notifyItemInserted(clamped)
        }
        curCol = targetCol
        curPos = clamped
        onPreviewChanged()
    }

    private fun finishDrag() {
        activeAction = null
        curCol = -1
        curPos = -1
        setDragged(null)
        onDrop()
    }

    private fun setDragged(action: ViewerAction?) {
        columns.forEach { col ->
            val prev = col.adapter.draggedAction
            col.adapter.draggedAction = action
            prev?.let { col.adapter.items.indexOf(it) }?.takeIf { it >= 0 }?.let { col.adapter.notifyItemChanged(it) }
            action?.let { col.adapter.items.indexOf(it) }?.takeIf { it >= 0 }?.let { col.adapter.notifyItemChanged(it) }
        }
    }
}

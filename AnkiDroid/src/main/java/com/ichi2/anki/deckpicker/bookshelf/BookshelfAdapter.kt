// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker.bookshelf

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ichi2.anki.R
import com.ichi2.anki.deckpicker.DisplayDeckNode
import com.ichi2.anki.libanki.DeckId
import java.text.NumberFormat
import kotlin.math.abs
import com.ichi2.anki.common.style.ShareStyleTokens as S

/** Two-level bookshelf adapter sharing a single [RecyclerView.RecycledViewPool]. */
class BookshelfAdapter(
    private val ctx: Context,
    private val isNight: Boolean,
    private val onSingleTap: (DisplayDeckNode, View) -> Unit,
    private val onDoubleTap: (DisplayDeckNode, View) -> Unit,
    private val onLongPress: (DeckId) -> Unit,
) : ListAdapter<BookshelfAdapter.ShelfRow, BookshelfAdapter.ShelfVH>(SHELF_DIFF) {
    data class ShelfRow(
        val index: Int,
        val books: List<DisplayDeckNode>,
        val isLast: Boolean = false,
    )

    private val pool = RecyclerView.RecycledViewPool().apply { setMaxRecycledViews(0, 24) }
    private val handler = Handler(Looper.getMainLooper())
    private var tapDeckId: DeckId? = null
    private var tapRunnable: Runnable? = null

    fun submitDecks(
        flatDecks: List<DisplayDeckNode>,
        perShelf: Int = DEFAULT_BOOKS_PER_SHELF,
    ) = submitList(groupTopLevelDecksIntoShelves(flatDecks, perShelf))

    fun cancelPendingTap() {
        tapRunnable?.let(handler::removeCallbacks)
        tapRunnable = null
        tapDeckId = null
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ) = ShelfVH(LayoutInflater.from(parent.context).inflate(R.layout.item_bookshelf_row, parent, false))

    override fun onBindViewHolder(
        holder: ShelfVH,
        pos: Int,
    ) = holder.bind(getItem(pos), pos == itemCount - 1)

    override fun onDetachedFromRecyclerView(rv: RecyclerView) {
        super.onDetachedFromRecyclerView(rv)
        cancelPendingTap()
    }

    private fun handleTap(
        node: DisplayDeckNode,
        anchor: View,
    ) {
        if (tapDeckId == node.did && tapRunnable != null) {
            cancelPendingTap()
            onDoubleTap(node, anchor)
            return
        }
        cancelPendingTap()
        tapDeckId = node.did
        tapRunnable =
            Runnable {
                tapDeckId = null
                tapRunnable = null
                onSingleTap(node, anchor)
            }.also { handler.postDelayed(it, DOUBLE_TAP_WINDOW_MS) }
    }

    inner class ShelfVH(
        v: View,
    ) : RecyclerView.ViewHolder(v) {
        private val rv: RecyclerView = v.findViewById(R.id.shelf_books_recycler)
        private val board: View = v.findViewById(R.id.shelf_board)
        private val rowAdapter = BookRowAdapter()

        init {
            rv.layoutManager =
                LinearLayoutManager(v.context, LinearLayoutManager.HORIZONTAL, false).apply {
                    initialPrefetchItemCount = 4
                }
            rv.setRecycledViewPool(pool)
            rv.adapter = rowAdapter
            rv.addOnItemTouchListener(TouchDisambiguator(v.context))
            val c = if (isNight) intArrayOf(S.clCard2(v.context), S.clCard(v.context)) else intArrayOf(0xFFEAE5DC.toInt(), 0xFFD3CCC0.toInt())
            board.background =
                GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, c).apply {
                    cornerRadius = S.RD_6 * v.resources.displayMetrics.density
                }
        }

        fun bind(
            row: ShelfRow,
            isLast: Boolean,
        ) {
            rowAdapter.submitList(row.books)
            board.visibility = if (isLast) View.GONE else View.VISIBLE
        }
    }

    inner class BookRowAdapter : ListAdapter<DisplayDeckNode, BookVH>(BOOK_DIFF) {
        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int,
        ) = BookVH(LayoutInflater.from(parent.context).inflate(R.layout.item_book_card, parent, false))

        override fun onBindViewHolder(
            holder: BookVH,
            pos: Int,
        ) = holder.bind(getItem(pos))
    }

    inner class BookVH(
        v: View,
    ) : RecyclerView.ViewHolder(v) {
        private val cover: View = v.findViewById(R.id.book_cover)
        private val title: TextView = v.findViewById(R.id.book_title)
        private val counts: TextView = v.findViewById(R.id.book_counts)
        private var boundKey: String? = null

        fun bind(node: DisplayDeckNode) {
            val name = node.lastDeckNameComponent
            val sub = node.deckNode.children.size
            val badge = if (sub > 0) "$sub 册" else ""
            val key = "${node.did}|$name|$badge|$isNight"
            if (boundKey != key) {
                boundKey = key
                cover.background = BookCoverDrawable(ctx, node.did, name, badge, isNight)
            }
            title.text = name
            title.setTextColor(S.clTx(ctx))
            counts.text = formatSemanticCounts(node.newCount, node.lrnCount, node.revCount, isNight)
            itemView.setOnClickListener { handleTap(node, cover) }
            itemView.setOnLongClickListener {
                cancelPendingTap()
                onLongPress(node.did)
                true
            }
        }
    }

    private class TouchDisambiguator(
        ctx: Context,
    ) : RecyclerView.SimpleOnItemTouchListener() {
        private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        private var sx = 0f
        private var sy = 0f

        override fun onInterceptTouchEvent(
            rv: RecyclerView,
            e: MotionEvent,
        ): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                sx = e.x
                sy = e.y
            } else if (e.actionMasked == MotionEvent.ACTION_MOVE) {
                val dx = e.x - sx
                val dy = e.y - sy
                if (abs(dx) > slop && abs(dx) > abs(dy)) {
                    val rtl = rv.layoutDirection == View.LAYOUT_DIRECTION_RTL
                    val atEdge = if (rtl) dx < 0 && !rv.canScrollHorizontally(1) else dx > 0 && !rv.canScrollHorizontally(-1)
                    rv.parent?.requestDisallowInterceptTouchEvent(!atEdge)
                }
            }
            return false
        }
    }

    companion object {
        const val DOUBLE_TAP_WINDOW_MS = 300L
        const val DEFAULT_BOOKS_PER_SHELF = 6
        const val COLOR_NEW = 0xFF007AFF.toInt()
        const val COLOR_LEARN = 0xFFFF9500.toInt()
        const val COLOR_REVIEW = 0xFF34C759.toInt()
        const val COLOR_MUTED = 0xFF8E8E93.toInt()

        fun groupTopLevelDecksIntoShelves(
            flat: List<DisplayDeckNode>,
            perShelf: Int = DEFAULT_BOOKS_PER_SHELF,
        ): List<ShelfRow> {
            val top = flat.filter { it.depth == 0 }
            val rows = top.chunked(perShelf.coerceAtLeast(1))
            return rows.mapIndexed { i, l -> ShelfRow(i, l, i == rows.lastIndex) }
        }

        fun formatSemanticCounts(
            newC: Int,
            lrnC: Int,
            revC: Int,
            isNight: Boolean = false,
        ): CharSequence {
            if (newC <= 0 && lrnC <= 0 && revC <= 0) {
                return SpannableStringBuilder("已完成").apply {
                    setSpan(ForegroundColorSpan(COLOR_MUTED), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            val fmt = NumberFormat.getIntegerInstance()
            val sb = SpannableStringBuilder()

            fun add(
                label: String,
                v: Int,
                c: Int,
            ) {
                if (v <= 0) return
                if (sb.isNotEmpty()) sb.append(" · ")
                val s = sb.length
                sb.append(label).append(' ').append(fmt.format(v))
                sb.setSpan(ForegroundColorSpan(c), s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            add("新", newC, if (isNight) 0xFF0A84FF.toInt() else COLOR_NEW)
            add("学", lrnC, if (isNight) 0xFFFF9F0A.toInt() else COLOR_LEARN)
            add("复", revC, if (isNight) 0xFF30D158.toInt() else COLOR_REVIEW)
            return sb
        }

        private fun sameBook(
            a: DisplayDeckNode,
            b: DisplayDeckNode,
        ) = a == b && a.deckNode.node == b.deckNode.node

        private val SHELF_DIFF =
            object : DiffUtil.ItemCallback<ShelfRow>() {
                override fun areItemsTheSame(
                    a: ShelfRow,
                    b: ShelfRow,
                ) = a.index == b.index

                override fun areContentsTheSame(
                    a: ShelfRow,
                    b: ShelfRow,
                ) = a.isLast == b.isLast && a.books.size == b.books.size && a.books.indices.all { sameBook(a.books[it], b.books[it]) }
            }
        private val BOOK_DIFF =
            object : DiffUtil.ItemCallback<DisplayDeckNode>() {
                override fun areItemsTheSame(
                    a: DisplayDeckNode,
                    b: DisplayDeckNode,
                ) = a.did == b.did

                override fun areContentsTheSame(
                    a: DisplayDeckNode,
                    b: DisplayDeckNode,
                ) = sameBook(a, b)
            }
    }
}

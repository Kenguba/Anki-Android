// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker.bookshelf

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ichi2.anki.R
import com.ichi2.anki.deckpicker.DisplayDeckNode
import com.ichi2.anki.libanki.DeckId
import com.ichi2.utils.buildUnifiedRadioListView
import com.ichi2.utils.showUnified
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
        val sectionTitle: String? = null,
    )

    private val pool = RecyclerView.RecycledViewPool().apply { setMaxRecycledViews(0, 24) }
    private val handler = Handler(Looper.getMainLooper())
    private val touchSlop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val txColor = S.clTx(ctx)
    private var lastTapDeckId: DeckId? = null
    private var lastTapUpMs = 0L
    private var lpRunnable: Runnable? = null
    private var lastDecks: List<DisplayDeckNode> = emptyList()
    private val overrides = mutableMapOf<DeckId, String>()
    private var pal = emptyMap<DeckId, Int>()
    fun paletteIndexFor(did: DeckId) = pal[did]

    fun loadOverrides(prefs: SharedPreferences) {
        overrides.clear()
        overrides.putAll(parseLangOverrides(prefs.getString(PREF_LANG_OVERRIDES, null)))
    }

    fun langLabelFor(did: DeckId, name: String): String = langDisplayName(resolveDeckLanguage(did, name, overrides))

    fun showLangDialog(did: DeckId, name: String, prefs: SharedPreferences, onChanged: () -> Unit) {
        val items = arrayOf("自动识别（${langDisplayName(detectDeckLanguage(name))}）") + LANG_ORDER.map { it.second }.toTypedArray()
        val cur = overrides[did]?.let { c -> LANG_ORDER.indexOfFirst { it.first == c } + 1 } ?: 0
        var dlg: AlertDialog? = null
        val listView =
            buildUnifiedRadioListView(ctx, items.toList(), cur) { w ->
                if (w == 0) overrides.remove(did) else overrides[did] = LANG_ORDER[w - 1].first
                prefs.edit { putString(PREF_LANG_OVERRIDES, encodeLangOverrides(overrides)) }
                submitList(groupTopLevelDecksIntoShelves(lastDecks, DEFAULT_BOOKS_PER_SHELF, overrides))
                onChanged()
                dlg?.dismiss()
            }
        dlg = AlertDialog.Builder(ctx).showUnified(ctx) { setTitle("更改书架分类"); setView(listView) }
    }

    fun submitDecks(flatDecks: List<DisplayDeckNode>, perShelf: Int = DEFAULT_BOOKS_PER_SHELF, top: List<DisplayDeckNode> = flatDecks.filter { it.depth == 0 }) {
        lastDecks = flatDecks
        pal = BookCoverDrawable.assignPaletteIndices(top.map { it.did to it.lastDeckNameComponent })
        submitList(groupTopLevelDecksIntoShelves(top, perShelf, overrides, true))
    }

    fun cancelPendingTap() {
        lpRunnable?.let(handler::removeCallbacks)
        lpRunnable = null
        lastTapDeckId = null
        lastTapUpMs = 0L
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        ShelfVH(LayoutInflater.from(parent.context).inflate(R.layout.item_bookshelf_row, parent, false))

    override fun onBindViewHolder(holder: ShelfVH, pos: Int) = holder.bind(getItem(pos))

    override fun onDetachedFromRecyclerView(rv: RecyclerView) {
        super.onDetachedFromRecyclerView(rv)
        cancelPendingTap()
    }

    private fun handleTap(node: DisplayDeckNode, anchor: View) {
        val now = SystemClock.uptimeMillis()
        if (lastTapDeckId == node.did && (now - lastTapUpMs) in 0..DOUBLE_TAP_WINDOW_MS) {
            lastTapDeckId = null
            lastTapUpMs = 0L
            onDoubleTap(node, anchor)
            return
        }
        lastTapDeckId = node.did
        lastTapUpMs = now
        onSingleTap(node, anchor)
    }

    inner class ShelfVH(v: View) : RecyclerView.ViewHolder(v) {
        private val header: TextView = v.findViewById(R.id.bookshelf_section_header)
        private val rv: RecyclerView = v.findViewById(R.id.shelf_books_recycler)
        private val rowAdapter = BookRowAdapter()

        init {
            rv.layoutManager = LinearLayoutManager(v.context, LinearLayoutManager.HORIZONTAL, false).apply { initialPrefetchItemCount = 3 }
            rv.setRecycledViewPool(pool)
            rv.adapter = rowAdapter
            rv.addOnItemTouchListener(TouchDisambiguator(v.context))
            header.fontFeatureSettings = S.FONT_FEATURE_TNUM
        }

        fun bind(row: ShelfRow) {
            val sec = row.sectionTitle
            header.isVisible = !sec.isNullOrEmpty()
            if (sec != null) {
                val idx = sec.indexOf(" · ")
                header.text = if (idx > 0) SpannableStringBuilder(sec).apply {
                    setSpan(ForegroundColorSpan(txColor), 0, idx, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    setSpan(ForegroundColorSpan(COLOR_MUTED), idx, sec.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                } else sec
            }
            rowAdapter.submitList(row.books)
        }
    }

    inner class BookRowAdapter : ListAdapter<DisplayDeckNode, BookVH>(BOOK_DIFF) {
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            BookVH(LayoutInflater.from(parent.context).inflate(R.layout.item_book_card, parent, false))
        override fun onBindViewHolder(holder: BookVH, pos: Int) = holder.bind(getItem(pos))
        override fun onViewRecycled(holder: BookVH) = holder.unbind()
    }

    inner class BookVH(v: View) : RecyclerView.ViewHolder(v) {
        private val cover: View = v.findViewById(R.id.book_cover)
        private val title: TextView = v.findViewById(R.id.book_title)
        private val counts: TextView = v.findViewById(R.id.book_counts)
        private var node: DisplayDeckNode? = null; private var cDid = -1L; private var cName: String? = null; private var cSub = -1; private var cPi: Int? = null
        private var dx = 0f; private var dy = 0f; private var moved = false; private var lpFired = false
        private val lp = object : Runnable { override fun run() { if (lpRunnable === this) lpRunnable = null; lpFired = true; node?.let { onLongPress(it.did) } } }
        private fun clearLp() { if (lpRunnable === lp) { handler.removeCallbacks(lp); lpRunnable = null } }

        init {
            title.setTextColor(txColor); counts.fontFeatureSettings = S.FONT_FEATURE_TNUM
            itemView.setOnClickListener { node?.let { handleTap(it, cover) } }
            itemView.setOnTouchListener { view, e ->
                val n = node ?: return@setOnTouchListener false
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        dx = e.x; dy = e.y; moved = false; lpFired = false; lpRunnable?.let(handler::removeCallbacks); lpRunnable = null
                        if (!(lastTapDeckId == n.did && (SystemClock.uptimeMillis() - lastTapUpMs) in 0..DOUBLE_TAP_WINDOW_MS)) {
                            lpRunnable = lp; handler.postDelayed(lp, LONG_PRESS_TIMEOUT_MS)
                        }
                    }
                    MotionEvent.ACTION_MOVE -> if (!moved && (abs(e.x - dx) > touchSlop || abs(e.y - dy) > touchSlop)) { moved = true; clearLp() }
                    MotionEvent.ACTION_UP -> {
                        clearLp(); if (lpFired) { lpFired = false; return@setOnTouchListener true }
                        if (!moved) { view.performClick(); return@setOnTouchListener true }
                        view.isPressed = false; return@setOnTouchListener true
                    }
                    MotionEvent.ACTION_CANCEL -> { clearLp(); lpFired = false }
                }
                false
            }
        }

        fun unbind() { clearLp(); lpFired = false; node = null }

        fun bind(n: DisplayDeckNode) {
            if (cDid != n.did) { clearLp(); lpFired = false }
            node = n; val name = n.lastDeckNameComponent; val sub = n.deckNode.children.size; val pi = pal[n.did]
            if (cDid != n.did || cName != name || cSub != sub || cPi != pi) {
                cDid = n.did; cName = name; cSub = sub; cPi = pi
                cover.background = BookCoverDrawable(ctx, n.did, name, if (sub > 0) "$sub 册" else "", isNight, pi)
            }
            title.text = name; counts.text = formatSemanticCounts(n.newCount, n.lrnCount, n.revCount, isNight)
        }
    }

    private class TouchDisambiguator(ctx: Context) : RecyclerView.SimpleOnItemTouchListener() {
        private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        private var sx = 0f
        private var sy = 0f

        override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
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
        const val LONG_PRESS_TIMEOUT_MS = 500L
        const val DEFAULT_BOOKS_PER_SHELF = 3
        const val COLOR_NEW = 0xFF0B6B53.toInt()
        const val COLOR_LEARN = 0xFFB45309.toInt()
        const val COLOR_REVIEW = 0xFF64748B.toInt()
        const val COLOR_MUTED = 0xFF94A3B8.toInt()
        const val PREF_LANG_OVERRIDES = "bookshelf_lang_overrides"

        val LANG_ORDER = listOf("en" to "英语", "ja" to "日语", "fr" to "法语", "zh" to "中文", "ko" to "韩语", "de" to "德语", "es" to "西语", "other" to "其他")
        private val CODES = LANG_ORDER.map { it.first }.toSet()
        private val INT_FMT = object : ThreadLocal<NumberFormat>() { override fun initialValue() = NumberFormat.getIntegerInstance() }
        private val PREFIX_RE = Regex("^\\s*\\[(en|ja|fr|zh|ko|de|es)]", RegexOption.IGNORE_CASE)
        private val RULES = arrayOf(
            "ja" to Regex("(?i)[぀-ヿ]|jlpt|日本語|日[语文]|jlab|みんな|五十音|\\bn[1-5]\\b"),
            "ko" to Regex("(?i)[가-힯]|korean|韩[语文]|topik"),
            "fr" to Regex("(?i)[éèêëàâçùûôîïœ]|french|français|法[语文]|d[ae]lf"),
            "de" to Regex("(?i)[äöüß]|german|deutsch|德语|goethe|testdaf"),
            "es" to Regex("(?i)[ñ¿¡]|spanish|español|西班牙语|西语|\\bdele\\b"),
            "en" to Regex("(?i)english|英[语文]|\\b(gre|toefl|ielts|sat|cet)\\b|红宝书|words?|vocab"),
            "zh" to Regex("(?i)chinese|中文|汉语|\\bhsk\\b|语文|古诗"),
        )

        fun langDisplayName(code: String) = LANG_ORDER.firstOrNull { it.first == code }?.second ?: "其他"

        private val LANG_CACHE = java.util.concurrent.ConcurrentHashMap<String, String>()
        fun detectDeckLanguage(name: String) = LANG_CACHE.getOrPut(name) { PREFIX_RE.find(name)?.groupValues?.get(1)?.lowercase() ?: RULES.firstOrNull { it.second.containsMatchIn(name) }?.first ?: "other" }

        fun resolveDeckLanguage(did: DeckId, name: String, overrides: Map<DeckId, String> = emptyMap()) =
            overrides[did]?.takeIf { it in CODES } ?: detectDeckLanguage(name)

        fun parseLangOverrides(raw: String?) =
            raw.orEmpty().split(';').mapNotNull { e ->
                val p = e.split('=')
                p.getOrNull(0)?.toLongOrNull()?.let { d -> p.getOrNull(1)?.takeIf { it in CODES }?.let { d to it } }
            }.toMap(mutableMapOf())

        fun encodeLangOverrides(map: Map<DeckId, String>) =
            map.entries.filter { it.value in CODES }.joinToString(";") { "${it.key}=${it.value}" }

        fun groupTopLevelDecksIntoShelves(
            flat: List<DisplayDeckNode>,
            perShelf: Int = DEFAULT_BOOKS_PER_SHELF,
            overrides: Map<DeckId, String> = emptyMap(),
            topOnly: Boolean = false,
        ): List<ShelfRow> {
            val byLang = (if (topOnly) flat else flat.filter { it.depth == 0 }).groupBy { resolveDeckLanguage(it.did, it.lastDeckNameComponent, overrides) }
            val step = perShelf.coerceAtLeast(1)
            val rows = mutableListOf<ShelfRow>()
            for ((code, label) in LANG_ORDER) {
                val list = byLang[code] ?: continue
                list.chunked(step).forEachIndexed { j, chunk ->
                    rows += ShelfRow(rows.size, chunk, if (j == 0) "$label · ${list.size} 本" else null)
                }
            }
            return rows
        }

        fun formatSemanticCounts(newC: Int, lrnC: Int, revC: Int, isNight: Boolean = false): CharSequence {
            if (newC <= 0 && lrnC <= 0 && revC <= 0) {
                return SpannableStringBuilder("已完成").apply {
                    setSpan(ForegroundColorSpan(COLOR_MUTED), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            val fmt = INT_FMT.get()!!
            val sb = SpannableStringBuilder()
            fun add(label: String, v: Int, c: Int) {
                if (v <= 0) return
                if (sb.isNotEmpty()) {
                    val d = sb.length; sb.append(" · ")
                    sb.setSpan(ForegroundColorSpan(COLOR_MUTED), d, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                val s = sb.length
                sb.append(label).append(' ').append(fmt.format(v))
                sb.setSpan(ForegroundColorSpan(c), s, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            add("新", newC, if (isNight) 0xFF4FD1A5.toInt() else COLOR_NEW)
            add("学", lrnC, if (isNight) 0xFFF59E0B.toInt() else COLOR_LEARN)
            add("复", revC, if (isNight) 0xFF94A3B8.toInt() else COLOR_REVIEW)
            return sb
        }

        private fun sameBook(a: DisplayDeckNode, b: DisplayDeckNode) = a == b && a.deckNode.node == b.deckNode.node

        private val SHELF_DIFF = object : DiffUtil.ItemCallback<ShelfRow>() {
            override fun areItemsTheSame(a: ShelfRow, b: ShelfRow) = a.index == b.index
            override fun areContentsTheSame(a: ShelfRow, b: ShelfRow) =
                a.sectionTitle == b.sectionTitle && a.books.size == b.books.size && a.books.indices.all { sameBook(a.books[it], b.books[it]) }
        }
        private val BOOK_DIFF = object : DiffUtil.ItemCallback<DisplayDeckNode>() {
            override fun areItemsTheSame(a: DisplayDeckNode, b: DisplayDeckNode) = a.did == b.did
            override fun areContentsTheSame(a: DisplayDeckNode, b: DisplayDeckNode) = sameBook(a, b)
        }
    }
}

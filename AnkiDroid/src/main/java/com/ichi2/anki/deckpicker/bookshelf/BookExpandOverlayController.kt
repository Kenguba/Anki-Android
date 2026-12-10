// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker.bookshelf

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils.TruncateAt
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.FrameLayout.LayoutParams as FrameLp
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams as LinearLp
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.isVisible
import com.ichi2.anki.deckpicker.bookshelf.BookshelfAdapter.Companion.COLOR_MUTED
import com.ichi2.anki.deckpicker.bookshelf.BookshelfAdapter.Companion.COLOR_NEW
import com.ichi2.anki.deckpicker.bookshelf.BookshelfAdapter.Companion.formatSemanticCounts
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.libanki.sched.DeckNode
import java.lang.ref.WeakReference

/** Floating book card & full-page overlay with split shadow/clip layers and real-time anchor return. */
class BookExpandOverlayController(
    private val host: FrameLayout,
    private val isNight: Boolean,
    private val animOn: () -> Boolean,
    private val onStudy: (DeckId) -> Unit,
    private val onLongPress: (DeckId) -> Unit,
    private val onActiveChanged: (Boolean) -> Unit,
) {
    data class AnimationGeometry(
        val clipLeft: Int,
        val clipTop: Int,
        val clipRight: Int,
        val clipBottom: Int,
        val startTranslationX: Float,
        val startTranslationY: Float,
    )

    data class LayerAlphas(val maskAlpha: Float, val shadowAlpha: Float, val shellAlpha: Float)

    private val ctx = host.context
    private val d = ctx.resources.displayMetrics.density
    private val clipRect = Rect()
    private val srcRect = Rect()
    private val ease = PathInterpolator(0.32f, 0.72f, 0.24f, 1f)
    private val stack = ArrayDeque<DeckNode>()
    private val fg get() = if (isNight) -1 else 0xFF1C1C1E.toInt()
    private val accent get() = if (isNight) 0xFF0A84FF.toInt() else COLOR_NEW

    private var ready = false
    private var fullPage = false
    private var openId: DeckId? = null
    private var anchorRef: WeakReference<View>? = null
    private var animator: ValueAnimator? = null
    private var token = 0

    private lateinit var mask: View
    private lateinit var shadowLayer: View
    private lateinit var shell: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var crumbRow: LinearLayout
    private lateinit var crumbTv: TextView
    private lateinit var coverView: View
    private lateinit var titleTv: TextView
    private lateinit var countsTv: TextView
    private lateinit var studyBtn: TextView
    private lateinit var tocBox: LinearLayout

    val isOpen: Boolean get() = openId != null

    fun showFloatingCard(node: DeckNode, anchor: View) {
        if (openId == node.did && !fullPage) dismiss() else open(node, anchor, false)
    }

    fun showFullPage(node: DeckNode, anchor: View) = open(node, anchor, true)

    fun handleBack(): Boolean {
        if (!isOpen) return false
        if (stack.size > 1) {
            stack.removeLast()
            bind(-1)
        } else {
            dismiss()
        }
        return true
    }

    fun dismiss(immediate: Boolean = false) {
        if (!isOpen) return
        cancelAnim()
        if (immediate || !animOn() || !host.isLaidOut) {
            closeNow()
        } else {
            resampleAnchor()
            runClip(false)
        }
    }

    fun refresh(tree: DeckNode?) {
        if (!isOpen) return
        val next = stack.mapNotNull { tree?.find(it.did) }
        if (next.isEmpty()) dismiss(true) else { stack.clear(); stack.addAll(next); bind(0) }
    }

    private fun open(node: DeckNode, anchor: View, full: Boolean) {
        initViews()
        cancelAnim()
        fullPage = full
        openId = node.did
        anchorRef = WeakReference(anchor)
        stack.clear()
        stack.addLast(node)
        captureAnchor(anchor)
        val bg = if (isNight) 0xFF1C1C1E.toInt() else -1
        val rad = if (full) 0f else dp(18).toFloat()
        val lp =
            if (full) {
                FrameLp(MATCH_PARENT, MATCH_PARENT)
            } else {
                val p = host.parent as? View
                val hw = if (host.width > 0) host.width else p?.width ?: 0
                val hh = if (host.height > 0) host.height else p?.height ?: 0
                fun dim(s: Int, r: Float, m: Int) = (s * r).toInt().coerceAtLeast(dp(m)).let { if (s > 0) it.coerceAtMost(s) else it }
                FrameLp(dim(hw, 0.88f, 300), dim(hh, 0.68f, 320), Gravity.CENTER)
            }
        shadowLayer.layoutParams = FrameLp(lp)
        shadowLayer.elevation = if (full) 0f else dp(10).toFloat()
        shadowLayer.background = shape(bg, rad)
        shadowLayer.isVisible = !full
        shell.layoutParams = lp
        shell.elevation = if (full) 0f else dp(10).toFloat() + 1f
        shell.background = shape(bg, rad, if (full) 0 else if (isNight) 0xFF38383A.toInt() else 0x1A000000)
        bind(0)
        resetLayers(0f)
        onActiveChanged(true)
        if (!animOn()) {
            mask.alpha = 1f
            shadowLayer.alpha = if (full) 0f else 1f
            shell.alpha = 1f
            shell.isVisible = true
            host.isVisible = true
            return
        }
        shell.visibility = View.INVISIBLE
        host.isVisible = true
        val gen = ++token
        shell.post {
            if (gen == token && isOpen) {
                resampleAnchor()
                runClip(true)
            }
        }
    }

    private fun captureAnchor(anchor: View) {
        val a = IntArray(2)
        val h = IntArray(2)
        anchor.getLocationInWindow(a)
        host.getLocationInWindow(h)
        srcRect.set(a[0] - h[0], a[1] - h[1], a[0] - h[0] + anchor.width, a[1] - h[1] + anchor.height)
    }

    private fun resampleAnchor() {
        val a = anchorRef?.get() ?: return
        if (a.isAttachedToWindow && a.isShown && a.width > 0 && a.height > 0) captureAnchor(a)
    }

    private fun runClip(opening: Boolean) {
        val w = shell.width
        val h = shell.height
        if (w <= 0 || h <= 0) {
            if (opening) {
                mask.alpha = 1f
                shadowLayer.alpha = if (fullPage) 0f else 1f
                shell.alpha = 1f
                shell.isVisible = true
            } else {
                closeNow()
            }
            return
        }
        val geom = computeAnimationGeometry(srcRect, shell.left, shell.top, w, h)
        val gen = ++token
        setHwLayers(View.LAYER_TYPE_HARDWARE)
        val from = if (opening) 0f else 1f
        val to = if (opening) 1f else 0f
        applyFrame(from, geom, w, h)
        shell.isVisible = true
        animator =
            ValueAnimator.ofFloat(from, to).apply {
                duration = if (opening) EXPAND_DURATION_MS else COLLAPSE_DURATION_MS
                interpolator = ease
                addUpdateListener { u -> if (gen == token) applyFrame(u.animatedValue as Float, geom, w, h) }
                addListener(
                    object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(a: Animator) {
                            setHwLayers(View.LAYER_TYPE_NONE)
                            if (gen != token) return
                            animator = null
                            shell.clipBounds = null
                            shell.translationX = 0f
                            shell.translationY = 0f
                            if (!opening) closeNow()
                        }
                        override fun onAnimationCancel(a: Animator) = setHwLayers(View.LAYER_TYPE_NONE)
                    },
                )
                start()
            }
    }

    private fun applyFrame(t: Float, g: AnimationGeometry, w: Int, h: Int) {
        val a = computeLayerAlphas(t)
        mask.alpha = a.maskAlpha
        shadowLayer.alpha = if (fullPage) 0f else a.shadowAlpha
        shell.alpha = a.shellAlpha
        shell.translationX = g.startTranslationX * (1f - t)
        shell.translationY = g.startTranslationY * (1f - t)
        clipRect.set(lerp(g.clipLeft, 0, t), lerp(g.clipTop, 0, t), lerp(g.clipRight, w, t), lerp(g.clipBottom, h, t))
        shell.clipBounds = clipRect
    }

    private fun cancelAnim() {
        token++
        animator?.cancel()
        animator = null
        if (ready) {
            content.animate().cancel()
            content.alpha = 1f
            content.translationX = 0f
            setHwLayers(View.LAYER_TYPE_NONE)
        }
    }

    private fun setHwLayers(type: Int) {
        if (!ready) return
        shell.setLayerType(type, null)
        mask.setLayerType(type, null)
        if (!fullPage || type == View.LAYER_TYPE_NONE) shadowLayer.setLayerType(type, null)
    }

    private fun resetLayers(alpha: Float) {
        shell.clipBounds = null
        shell.translationX = 0f
        shell.translationY = 0f
        mask.alpha = alpha
        shadowLayer.alpha = alpha
        shell.alpha = alpha
    }

    private fun closeNow() {
        openId = null
        anchorRef = null
        stack.clear()
        if (ready) resetLayers(0f)
        host.isVisible = false
        onActiveChanged(false)
    }

    private fun initViews() {
        if (ready) return
        ready = true
        host.isVisible = false
        mask = View(ctx).apply {
            setBackgroundColor(if (isNight) 0x61000000 else 0x2E000000)
            setOnClickListener { dismiss() }
        }
        host.addView(mask, FrameLp(MATCH_PARENT, MATCH_PARENT))
        shadowLayer = View(ctx).apply {
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        host.addView(shadowLayer)
        shell = col().apply {
            isClickable = true
            outlineProvider = null
        }
        content = col()
        crumbRow = row().apply { padDp(16, 12, 16, 8) }
        crumbRow.addView(tv("‹ 返回", 14f, accent).apply { setOnClickListener { handleBack() } })
        crumbTv = tv("", 12f, COLOR_MUTED).apply {
            maxLines = 1
            ellipsize = TruncateAt.START
            padDp(10, 0, 0, 0)
        }
        crumbRow.addView(crumbTv, LinearLp(0, WRAP_CONTENT, 1f))
        content.addView(crumbRow)
        val hdr = row().apply { padDp(16, 10, 16, 12) }
        coverView = View(ctx).apply { elevation = 0f }
        hdr.addView(coverView, LinearLp(dp(84), dp(120)))
        val info = col().apply { padDp(14, 0, 0, 0) }
        titleTv = tv("", 15f, fg, true).apply {
            maxLines = 2
            ellipsize = TruncateAt.END
        }
        countsTv = tv("", 13f, fg).apply { padDp(0, 6, 0, 10) }
        studyBtn = tv("开始学习", 13f, -1, true).apply {
            gravity = Gravity.CENTER
            padDp(16, 8, 16, 8)
            background = shape(accent, dp(9).toFloat())
        }
        info.addView(titleTv)
        info.addView(countsTv)
        info.addView(studyBtn, LinearLp(WRAP_CONTENT, WRAP_CONTENT))
        hdr.addView(info, LinearLp(0, WRAP_CONTENT, 1f))
        content.addView(hdr)
        tocBox = col().apply { padDp(16, 0, 16, 16) }
        val scroll = ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            addView(tocBox)
        }
        content.addView(scroll, LinearLp(MATCH_PARENT, 0, 1f))
        shell.addView(content, LinearLp(MATCH_PARENT, MATCH_PARENT))
        host.addView(shell)
    }

    private fun bind(dir: Int) {
        val cur = stack.lastOrNull() ?: return
        val name = cur.lastDeckNameComponent
        crumbRow.isVisible = fullPage || stack.size > 1
        crumbTv.text = stack.joinToString(" › ") { it.lastDeckNameComponent }
        val badge = if (cur.children.isNotEmpty()) "${cur.children.size} 册" else ""
        coverView.background = BookCoverDrawable(ctx, cur.did, name, badge, isNight)
        titleTv.text = name
        countsTv.text = formatSemanticCounts(cur.newCount, cur.lrnCount, cur.revCount, isNight)
        studyBtn.setOnClickListener {
            dismiss(true)
            onStudy(cur.did)
        }
        tocBox.removeAllViews()
        if (cur.children.isNotEmpty()) {
            tocBox.addView(tv("目录", 12f, COLOR_MUTED).apply { padDp(0, 4, 0, 8) })
            val lv = levelBadgeForDepth(cur.depth + 1)
            for (ch in cur.children) {
                tocBox.addView(tocRow(ch, lv, false))
                for (gc in ch.children) tocBox.addView(tocRow(gc, levelBadgeForDepth(gc.depth), true))
            }
        }
        content.animate().cancel()
        if (dir != 0 && animOn()) {
            content.alpha = 0f
            content.translationX = dp(TOC_SLIDE_OFFSET_DP).toFloat() * if (dir > 0) 1f else -1f
            content.animate().alpha(1f).translationX(0f).setDuration(TOC_TRANSITION_MS).setInterpolator(ease).start()
        } else {
            content.alpha = 1f
            content.translationX = 0f
        }
    }

    private fun tocRow(node: DeckNode, tag: String, sub: Boolean) =
        row().apply {
            padDp(if (sub) 20 else 4, 9, 4, 9)
            setOnClickListener {
                if (node.children.isNotEmpty()) {
                    stack.addLast(node)
                    bind(1)
                } else {
                    dismiss(true)
                    onStudy(node.did)
                }
            }
            setOnLongClickListener {
                onLongPress(node.did)
                true
            }
            if (sub) {
                val guide = View(ctx).apply { setBackgroundColor(if (isNight) 0xFF38383A.toInt() else 0x243C3C43) }
                addView(guide, LinearLp(dp(2), dp(18)).apply { marginEnd = dp(8) })
            }
            addView(tv(tag, 10f, COLOR_MUTED).apply { padDp(0, 0, 6, 0) })
            addView(
                tv(node.lastDeckNameComponent, if (sub) 13.5f else 14.5f, fg).apply {
                    maxLines = 1
                    ellipsize = TruncateAt.END
                },
                LinearLp(0, WRAP_CONTENT, 1f),
            )
            addView(tv(formatSemanticCounts(node.newCount, node.lrnCount, node.revCount, isNight), 12f, fg).apply { padDp(8, 0, 0, 0) })
            if (node.children.isNotEmpty()) addView(tv(" ›", 14f, COLOR_MUTED))
        }

    private fun col() = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun tv(text: CharSequence, sp: Float, color: Int, bold: Boolean = false) =
        TextView(ctx).apply {
            this.text = text
            textSize = sp
            setTextColor(color)
            if (bold) setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    private fun shape(color: Int, radiusPx: Float, strokeColor: Int = 0) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusPx
            if (strokeColor != 0) setStroke(1, strokeColor)
        }
    private fun View.padDp(l: Int, t: Int, r: Int, b: Int) = setPadding(dp(l), dp(t), dp(r), dp(b))
    private fun dp(v: Int) = (v * d + 0.5f).toInt()
    private fun lerp(a: Int, b: Int, t: Float) = (a + (b - a) * t).toInt()

    companion object {
        const val EXPAND_DURATION_MS = 380L
        const val COLLAPSE_DURATION_MS = 320L
        const val TOC_TRANSITION_MS = 200L
        const val TOC_SLIDE_OFFSET_DP = 24
        fun levelBadgeForDepth(depth: Int) = when (depth) {
            0 -> "书"
            1 -> "册"
            2 -> "章"
            else -> "节"
        }
        fun computeAnimationGeometry(
            anchorRect: Rect,
            shellLeft: Int,
            shellTop: Int,
            shellWidth: Int,
            shellHeight: Int,
        ): AnimationGeometry {
            val safeW = shellWidth.coerceAtLeast(1)
            val safeH = shellHeight.coerceAtLeast(1)
            val clipW = anchorRect.width().coerceIn(1, safeW)
            val clipH = anchorRect.height().coerceIn(1, safeH)
            val clipL = (anchorRect.left - shellLeft).coerceIn(0, safeW - clipW)
            val clipT = (anchorRect.top - shellTop).coerceIn(0, safeH - clipH)
            return AnimationGeometry(
                clipL,
                clipT,
                clipL + clipW,
                clipT + clipH,
                (anchorRect.left - (shellLeft + clipL)).toFloat(),
                (anchorRect.top - (shellTop + clipT)).toFloat(),
            )
        }
        fun computeLayerAlphas(progress: Float): LayerAlphas {
            val t = progress.coerceIn(0f, 1f)
            return LayerAlphas(t, t, (t / 0.35f).coerceIn(0f, 1f))
        }
    }
}

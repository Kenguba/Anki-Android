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
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.isVisible
import com.ichi2.anki.deckpicker.bookshelf.BookshelfAdapter.Companion.COLOR_MUTED
import com.ichi2.anki.deckpicker.bookshelf.BookshelfAdapter.Companion.COLOR_NEW
import com.ichi2.anki.deckpicker.bookshelf.BookshelfAdapter.Companion.formatSemanticCounts
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.libanki.sched.DeckNode
import java.lang.ref.WeakReference
import android.widget.FrameLayout.LayoutParams as FrameLp
import android.widget.LinearLayout.LayoutParams as LinearLp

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

    data class LayerAlphas(
        val maskAlpha: Float,
        val shadowAlpha: Float,
        val shellAlpha: Float,
    )

    data class StageState(
        val fly: Float,
        val panel: Float,
        val mask: Float,
        val info: Float,
        val toc: Float,
    )

    private val ctx = host.context
    private val d = ctx.resources.displayMetrics.density
    private val clipRect = Rect()
    private val srcRect = Rect()
    private val ease = PathInterpolator(0.42f, 0f, 0.16f, 1f)
    private val stack = ArrayDeque<DeckNode>()
    private val fg get() = if (isNight) -1 else 0xFF1C1C1E.toInt()
    private val accent get() = if (isNight) 0xFF0A84FF.toInt() else COLOR_NEW

    private var ready = false
    private var fullPage = false
    private var closing = false
    private var openId: DeckId? = null
    private var anchorRef: WeakReference<View>? = null
    private var animator: ValueAnimator? = null
    private var token = 0

    private lateinit var mask: View
    private lateinit var shadowLayer: View
    private lateinit var shell: LinearLayout
    private lateinit var flyingCover: View
    private lateinit var content: LinearLayout
    private lateinit var crumbRow: LinearLayout
    private lateinit var crumbTv: TextView
    private lateinit var coverView: View
    private lateinit var info: LinearLayout
    private lateinit var titleTv: TextView
    private lateinit var countsTv: TextView
    private lateinit var studyBtn: TextView
    private lateinit var scroll: ScrollView
    private lateinit var tocBox: LinearLayout

    val isOpen: Boolean get() = openId != null

    fun showFloatingCard(
        node: DeckNode,
        anchor: View,
    ) {
        if (openId == node.did && !fullPage) dismiss() else open(node, anchor, false)
    }

    fun showFullPage(
        node: DeckNode,
        anchor: View,
    ) = open(node, anchor, true)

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
        if (!isOpen || (closing && !immediate)) return
        if (!immediate && animOn() && host.isLaidOut) resampleAnchor()
        cancelAnim()
        if (immediate || !animOn() || !host.isLaidOut) {
            closeNow()
        } else {
            closing = true
            runAnim(false)
        }
    }

    fun refresh(tree: DeckNode?) {
        if (!isOpen) return
        val next = stack.mapNotNull { tree?.find(it.did) }
        if (next.isEmpty()) {
            dismiss(true)
        } else {
            stack.clear()
            stack.addAll(next)
            bind(0)
        }
    }

    private fun open(
        node: DeckNode,
        anchor: View,
        full: Boolean,
    ) {
        initViews()
        cancelAnim()
        closing = false
        fullPage = full
        openId = node.did
        anchorRef = WeakReference(anchor)
        stack.clear()
        stack.addLast(node)
        locInHost(anchor, srcRect)
        val bg = if (isNight) 0xFF1C1C1E.toInt() else -1
        val rad = if (full) 0f else dp(18).toFloat()
        val lp =
            if (full) {
                FrameLp(MATCH_PARENT, MATCH_PARENT)
            } else {
                val p = host.parent as? View
                val hw = if (host.width > 0) host.width else p?.width ?: 0
                val hh = if (host.height > 0) host.height else p?.height ?: 0

                fun dim(
                    s: Int,
                    r: Float,
                    m: Int,
                ) = (s * r).toInt().coerceAtLeast(dp(m)).let { if (s > 0) it.coerceAtMost(s) else it }
                FrameLp(dim(hw, 0.88f, 300), dim(hh, 0.68f, 320), Gravity.CENTER)
            }
        val el = if (full) 0f else dp(10).toFloat()
        shadowLayer.apply {
            layoutParams = FrameLp(lp)
            elevation = el
            background = shape(bg, rad)
            isVisible = !full
        }
        shell.apply {
            layoutParams = lp
            elevation = if (full) 0f else el + 1f
            background =
                shape(
                    bg,
                    rad,
                    if (full) {
                        0
                    } else if (isNight) {
                        0xFF38383A.toInt()
                    } else {
                        0x1A000000
                    },
                )
        }
        flyingCover.elevation = if (full) 0f else el + 2f
        bind(0)
        resetLayers(0f)
        onActiveChanged(true)
        if (!animOn()) {
            resetLayers(1f)
            host.isVisible = true
            return
        }
        shell.visibility = View.INVISIBLE
        host.isVisible = true
        val gen = ++token
        shell.post {
            if (gen == token && isOpen) {
                resampleAnchor()
                runAnim(true)
            }
        }
    }

    private fun locInHost(
        v: View,
        out: Rect,
    ) {
        val a = IntArray(2)
        val h = IntArray(2)
        v.getLocationInWindow(a)
        host.getLocationInWindow(h)
        out.set(a[0] - h[0], a[1] - h[1], a[0] - h[0] + v.width, a[1] - h[1] + v.height)
    }

    private fun resampleAnchor() {
        val a = anchorRef?.get() ?: return
        if (a.isAttachedToWindow && a.isShown && a.width > 0 && a.height > 0) locInHost(a, srcRect)
    }

    private fun runAnim(opening: Boolean) {
        val w = shell.width
        val h = shell.height
        if (w <= 0 || h <= 0) {
            if (opening) resetLayers(1f) else closeNow()
            return
        }
        val gen = ++token
        val g = if (fullPage) computeAnimationGeometry(srcRect, shell.left, shell.top, w, h) else null
        val cw = dp(CARD_COVER_W_DP)
        val ch = dp(CARD_COVER_H_DP)
        if (!fullPage) {
            if (coverView.isLaidOut) locInHost(coverView, clipRect) else clipRect.set(shell.left + dp(16), shell.top + dp(10), 0, 0)
            flyingCover.background = coverView.background
            anchorRef?.get()?.alpha = 0f
        }
        val cx = clipRect.left
        val cy = clipRect.top
        val sx = if (srcRect.width() > 0) srcRect.width().toFloat() / cw else 1f
        val sy = if (srcRect.height() > 0) srcRect.height().toFloat() / ch else 1f
        val cL = (cx - shell.left).coerceIn(0, w)
        val cT = (cy - shell.top).coerceIn(0, h)
        setHwLayers(View.LAYER_TYPE_HARDWARE)
        val dur =
            when {
                fullPage && opening -> EXPAND_DURATION_MS
                fullPage -> COLLAPSE_DURATION_MS
                opening -> OPEN_DURATION_MS
                else -> CLOSE_DURATION_MS
            }
        val from = if (!fullPage || opening) 0f else 1f
        val to =
            if (!fullPage) {
                dur.toFloat()
            } else if (opening) {
                1f
            } else {
                0f
            }

        fun step(v: Float) {
            if (fullPage) {
                val a = computeLayerAlphas(v)
                mask.alpha = a.maskAlpha
                shell.apply {
                    alpha = a.shellAlpha
                    translationX = g!!.startTranslationX * (1f - v)
                    translationY = g.startTranslationY * (1f - v)
                    clipRect.set(lerp(g.clipLeft, 0, v), lerp(g.clipTop, 0, v), lerp(g.clipRight, w, v), lerp(g.clipBottom, h, v))
                    clipBounds = clipRect
                }
                return
            }
            val s = computeStageState(v.toLong(), opening)

            fun e(x: Float) = if (opening) ease.getInterpolation(x) else 1f - ease.getInterpolation(1f - x)
            val fly = e(s.fly)
            val p = e(s.panel)
            mask.alpha = e(s.mask)
            shadowLayer.alpha = p
            info.alpha = e(s.info)
            scroll.alpha = e(s.toc)
            val flying = s.fly < 1f
            flyingCover.visibility = if (flying) View.VISIBLE else View.INVISIBLE
            if (flying) {
                flyingCover.apply {
                    translationX = srcRect.left + (cx - srcRect.left) * fly
                    translationY = srcRect.top + (cy - srcRect.top) * fly
                    scaleX = sx + (1f - sx) * fly
                    scaleY = sy + (1f - sy) * fly
                }
            }
            coverView.alpha = if (flying) 0f else 1f
            shell.visibility = if (flying) View.INVISIBLE else View.VISIBLE
            if (!flying) {
                shell.alpha = 1f
                clipRect.set(lerp(cL, 0, p), lerp(cT, 0, p), lerp((cL + cw).coerceAtMost(w), w, p), lerp((cT + ch).coerceAtMost(h), h, p))
                shell.clipBounds = clipRect
            }
        }
        step(from)
        if (fullPage) shell.isVisible = true
        animator =
            ValueAnimator.ofFloat(from, to).apply {
                duration = dur
                interpolator = if (fullPage) ease else null
                addUpdateListener { u -> if (gen == token) step(u.animatedValue as Float) }
                addListener(
                    object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(a: Animator) {
                            setHwLayers(View.LAYER_TYPE_NONE)
                            if (gen != token) return
                            animator = null
                            if (opening) resetLayers(1f) else closeNow()
                        }

                        override fun onAnimationCancel(a: Animator) = setHwLayers(View.LAYER_TYPE_NONE)
                    },
                )
                start()
            }
    }

    private fun cancelAnim() {
        token++
        animator?.cancel()
        animator = null
        anchorRef?.get()?.alpha = 1f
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
        if (!fullPage || type == View.LAYER_TYPE_NONE) {
            shadowLayer.setLayerType(type, null)
            flyingCover.setLayerType(type, null)
        }
    }

    private fun resetLayers(alpha: Float) {
        shell.apply {
            clipBounds = null
            translationX = 0f
            translationY = 0f
            this.alpha = alpha
            if (alpha > 0f) isVisible = true
        }
        mask.alpha = alpha
        shadowLayer.alpha = if (fullPage) 0f else alpha
        info.alpha = 1f
        scroll.alpha = 1f
        coverView.alpha = 1f
        flyingCover.visibility = View.INVISIBLE
    }

    private fun closeNow() {
        anchorRef?.get()?.alpha = 1f
        closing = false
        openId = null
        anchorRef = null
        stack.clear()
        if (ready) resetLayers(0f)
        host.isVisible = false
        onActiveChanged(false)
    }

    private fun inertView() =
        View(ctx).apply {
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

    private fun initViews() {
        if (ready) return
        ready = true
        host.isVisible = false
        mask =
            View(ctx).apply {
                setBackgroundColor(if (isNight) 0x61000000 else 0x2E000000)
                setOnClickListener { dismiss() }
            }
        host.addView(mask, FrameLp(MATCH_PARENT, MATCH_PARENT))
        shadowLayer = inertView()
        host.addView(shadowLayer)
        shell =
            col().apply {
                isClickable = true
                outlineProvider = null
            }
        content = col()
        crumbRow = row().apply { padDp(16, 12, 16, 8) }
        crumbRow.addView(tv("‹ 返回", 14f, accent).apply { setOnClickListener { handleBack() } })
        crumbTv =
            tv("", 12f, COLOR_MUTED).apply {
                maxLines = 1
                ellipsize = TruncateAt.START
                padDp(10, 0, 0, 0)
            }
        crumbRow.addView(crumbTv, LinearLp(0, WRAP_CONTENT, 1f))
        content.addView(crumbRow)
        val hdr = row().apply { padDp(16, 10, 16, 12) }
        coverView = View(ctx).apply { elevation = 0f }
        hdr.addView(coverView, LinearLp(dp(CARD_COVER_W_DP), dp(CARD_COVER_H_DP)))
        info = col().apply { padDp(14, 0, 0, 0) }
        titleTv =
            tv("", 15f, fg, true).apply {
                maxLines = 2
                ellipsize = TruncateAt.END
            }
        countsTv = tv("", 13f, fg).apply { padDp(0, 6, 0, 10) }
        studyBtn =
            tv("开始学习", 13f, -1, true).apply {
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
        scroll =
            ScrollView(ctx).apply {
                isVerticalScrollBarEnabled = false
                addView(tocBox)
            }
        content.addView(scroll, LinearLp(MATCH_PARENT, 0, 1f))
        shell.addView(content, LinearLp(MATCH_PARENT, MATCH_PARENT))
        host.addView(shell)
        flyingCover =
            inertView().apply {
                outlineProvider = null
                pivotX = 0f
                pivotY = 0f
                visibility = View.INVISIBLE
            }
        host.addView(flyingCover, FrameLp(dp(CARD_COVER_W_DP), dp(CARD_COVER_H_DP)))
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
            content
                .animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(TOC_TRANSITION_MS)
                .setInterpolator(ease)
                .start()
        } else {
            content.alpha = 1f
            content.translationX = 0f
        }
    }

    private fun tocRow(
        node: DeckNode,
        tag: String,
        sub: Boolean,
    ) = row().apply {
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

    private fun tv(
        text: CharSequence,
        sp: Float,
        color: Int,
        bold: Boolean = false,
    ) = TextView(ctx).apply {
        this.text = text
        textSize = sp
        setTextColor(color)
        if (bold) setTypeface(Typeface.SANS_SERIF, Typeface.BOLD)
    }

    private fun shape(
        color: Int,
        radiusPx: Float,
        strokeColor: Int = 0,
    ) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radiusPx
        if (strokeColor != 0) setStroke(1, strokeColor)
    }

    private fun View.padDp(
        l: Int,
        t: Int,
        r: Int,
        b: Int,
    ) = setPadding(dp(l), dp(t), dp(r), dp(b))

    private fun dp(v: Int) = (v * d + 0.5f).toInt()

    private fun lerp(
        a: Int,
        b: Int,
        t: Float,
    ) = (a + (b - a) * t).toInt()

    companion object {
        const val CARD_COVER_W_DP = 116
        const val CARD_COVER_H_DP = 165
        const val OPEN_DURATION_MS = 600L
        const val CLOSE_DURATION_MS = 500L
        const val EXPAND_DURATION_MS = 380L
        const val COLLAPSE_DURATION_MS = 320L
        const val TOC_TRANSITION_MS = 200L
        const val TOC_SLIDE_OFFSET_DP = 24

        fun levelBadgeForDepth(depth: Int) =
            when (depth) {
                0 -> "书"
                1 -> "册"
                2 -> "章"
                else -> "节"
            }

        fun computeStageState(
            ms: Long,
            open: Boolean,
        ): StageState {
            fun seg(
                a: Int,
                b: Int,
            ) = ((ms - a).toFloat() / (b - a)).coerceIn(0f, 1f)
            return if (open) {
                StageState(seg(0, 200), seg(200, 440), seg(380, 600), seg(360, 530), seg(430, 600))
            } else {
                val c = 1f - seg(0, 110)
                StageState(1f - seg(340, 500), 1f - seg(140, 340), 1f - seg(0, 180), c, c)
            }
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

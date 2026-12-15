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
import com.ichi2.anki.deckpicker.bookshelf.BookshelfAdapter.Companion.formatSemanticCounts
import com.ichi2.anki.libanki.DeckId
import com.ichi2.anki.libanki.sched.DeckNode
import java.lang.ref.WeakReference
import android.widget.FrameLayout.LayoutParams as FrameLp
import android.widget.LinearLayout.LayoutParams as LinearLp
import com.ichi2.anki.common.style.ShareStyleTokens as S

/** Floating book card & full-page overlay with unified single-phase lockstep zoom and anchor return. */
class BookExpandOverlayController(
    private val host: FrameLayout,
    private val isNight: Boolean,
    private val animOn: () -> Boolean,
    private val onStudy: (DeckId) -> Unit,
    private val onLongPress: (DeckId) -> Unit,
    private val onActiveChanged: (Boolean) -> Unit,
    private val onPickLang: ((DeckId, String) -> Unit)? = null,
    private val langLabelFor: ((DeckId, String) -> String)? = null,
) {
    data class FrameState(
        val scale: Float, val tx: Float, val ty: Float,
        val clipLeft: Int, val clipTop: Int, val clipRight: Int, val clipBottom: Int,
        val maskAlpha: Float, val contentAlpha: Float,
    )

    private val ctx = host.context
    private val d = ctx.resources.displayMetrics.density
    private val clipRect = Rect()
    private val srcRect = Rect()
    private val coverRect = Rect()
    private val ease = PathInterpolator(0.42f, 0f, 0.16f, 1f)
    private val stack = ArrayDeque<DeckNode>()
    private val fg get() = S.clTx(ctx)
    private val accent get() = S.clPri(ctx)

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
    private lateinit var content: LinearLayout
    private lateinit var crumbRow: LinearLayout
    private lateinit var crumbTv: TextView
    private lateinit var coverView: View
    private lateinit var info: LinearLayout
    private lateinit var titleTv: TextView
    private lateinit var moreBtn: TextView
    private lateinit var countsTv: TextView
    private lateinit var studyBtn: TextView
    private lateinit var langBtn: TextView
    private lateinit var scroll: ScrollView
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

    private fun open(node: DeckNode, anchor: View, full: Boolean) {
        initViews()
        cancelAnim()
        closing = false
        fullPage = full
        openId = node.did
        anchorRef = WeakReference(anchor)
        stack.clear()
        stack.addLast(node)
        locInHost(anchor, srcRect)
        val bg = S.clDialog(ctx)
        val rad = if (full) 0f else S.dialogCornerPx(ctx, host.rootWindowInsets)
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
            background = shape(bg, rad, if (full) 0 else S.clLn(ctx))
        }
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

    private fun locInHost(v: View, out: Rect) {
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
        val cw = if (coverView.width > 0) coverView.width else dp(CARD_COVER_W_DP)
        val ch = if (coverView.height > 0) coverView.height else dp(CARD_COVER_H_DP)
        if (coverView.isLaidOut) locInHost(coverView, coverRect) else coverRect.set(shell.left + dp(16), shell.top + dp(10), 0, 0)
        val cL = (coverRect.left - shell.left).coerceIn(0, w)
        val cT = (coverRect.top - shell.top).coerceIn(0, h)
        anchorRef?.get()?.alpha = 0f
        for (v in arrayOf(shell, shadowLayer)) {
            v.pivotX = cL.toFloat()
            v.pivotY = cT.toFloat()
        }
        setHwLayers(View.LAYER_TYPE_HARDWARE)

        fun apply(v: View, f: FrameState, a: Float) {
            v.isVisible = true; v.alpha = a; v.scaleX = f.scale; v.scaleY = f.scale
            v.translationX = f.tx; v.translationY = f.ty; v.clipBounds = clipRect
        }

        fun step(p: Float) {
            val f = computeFrame(p, srcRect, shell.left, shell.top, w, h, cL, cT, cw, ch)
            mask.alpha = f.maskAlpha
            info.alpha = f.contentAlpha
            scroll.alpha = f.contentAlpha
            clipRect.set(f.clipLeft, f.clipTop, f.clipRight, f.clipBottom)
            apply(shell, f, 1f)
            if (!fullPage) apply(shadowLayer, f, f.maskAlpha)
        }
        val from = if (opening) 0f else 1f
        val to = if (opening) 1f else 0f
        step(from)
        animator =
            ValueAnimator.ofFloat(from, to).apply {
                duration = if (opening) OPEN_DURATION_MS else CLOSE_DURATION_MS
                interpolator = ease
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
        if (!fullPage || type == View.LAYER_TYPE_NONE) shadowLayer.setLayerType(type, null)
    }

    private fun resetLayers(alpha: Float) {
        for (v in arrayOf(shell, shadowLayer)) { v.clipBounds = null; v.scaleX = 1f; v.scaleY = 1f; v.translationX = 0f; v.translationY = 0f }
        shell.alpha = alpha
        if (alpha > 0f) shell.isVisible = true
        shadowLayer.alpha = if (fullPage) 0f else alpha
        mask.alpha = alpha
        info.alpha = 1f
        scroll.alpha = 1f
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
        hdr.addView(coverView, LinearLp(dp(CARD_COVER_W_DP), dp(CARD_COVER_H_DP)))
        info = col().apply { padDp(14, 0, 0, 0) }
        val titleRow = row()
        titleTv = tv("", 15f, fg, true).apply {
            maxLines = 2
            ellipsize = TruncateAt.END
        }
        moreBtn = tv("⋯", 18f, COLOR_MUTED, true).apply {
            padDp(8, 2, 2, 2)
            contentDescription = "牌组菜单"
        }
        titleRow.addView(titleTv, LinearLp(0, WRAP_CONTENT, 1f))
        titleRow.addView(moreBtn)
        countsTv = tv("", 13f, fg).apply { padDp(0, 6, 0, 10) }
        val btnRow = row()
        studyBtn = tv("开始学习", 13f, -1, true).apply {
            gravity = Gravity.CENTER
            padDp(16, 8, 16, 8)
            background = shape(accent, dp(9).toFloat())
        }
        langBtn = tv("", 12f, fg).apply {
            padDp(10, 7, 10, 7)
            background = shape(S.clCard2(ctx), dp(9).toFloat())
            isVisible = false
        }
        btnRow.addView(studyBtn)
        btnRow.addView(langBtn, LinearLp(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = dp(8) })
        info.addView(titleRow)
        info.addView(countsTv)
        info.addView(btnRow)
        hdr.addView(info, LinearLp(0, WRAP_CONTENT, 1f))
        content.addView(hdr)
        tocBox = col().apply { padDp(16, 0, 16, 16) }
        scroll = ScrollView(ctx).apply {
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
        moreBtn.setOnClickListener { onLongPress(cur.did) }
        countsTv.text = formatSemanticCounts(cur.newCount, cur.lrnCount, cur.revCount, isNight)
        studyBtn.setOnClickListener {
            dismiss(true)
            onStudy(cur.did)
        }
        val showLang = cur.depth == 0 && onPickLang != null
        langBtn.isVisible = showLang
        if (showLang) {
            langBtn.text = "${langLabelFor?.invoke(cur.did, name) ?: "分类"} ▾"
            langBtn.setOnClickListener { onPickLang.invoke(cur.did, name) }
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
            if (sub) addView(View(ctx).apply { setBackgroundColor(S.clLn(ctx)) }, LinearLp(dp(2), dp(18)).apply { marginEnd = dp(8) })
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

    companion object {
        const val CARD_COVER_W_DP = 116
        const val CARD_COVER_H_DP = 165
        const val OPEN_DURATION_MS = 340L
        const val CLOSE_DURATION_MS = 280L
        const val TOC_TRANSITION_MS = 200L
        const val TOC_SLIDE_OFFSET_DP = 24

        fun levelBadgeForDepth(depth: Int) = when (depth) { 0 -> "书"; 1 -> "册"; 2 -> "章"; else -> "节" }

        private fun lerpInt(a: Int, b: Int, t: Float) = (a + (b - a) * t).toInt()

        fun computeFrame(
            progress: Float, src: Rect, shellL: Int, shellT: Int, shellW: Int, shellH: Int,
            coverL: Int, coverT: Int, coverW: Int, coverH: Int,
        ): FrameState {
            val p = progress.coerceIn(0f, 1f)
            val s0 = if (src.width() > 0 && coverW > 0) src.width().toFloat() / coverW else 1f
            return FrameState(
                s0 + (1f - s0) * p,
                (src.left - (shellL + coverL)) * (1f - p),
                (src.top - (shellT + coverT)) * (1f - p),
                lerpInt(coverL, 0, p),
                lerpInt(coverT, 0, p),
                lerpInt((coverL + coverW).coerceAtMost(shellW), shellW, p),
                lerpInt((coverT + coverH).coerceAtMost(shellH), shellH, p),
                p,
                ((p - 0.15f) / 0.70f).coerceIn(0f, 1f),
            )
        }
    }
}

// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewOutlineProvider
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.ActionMenuView
import androidx.appcompat.widget.Toolbar
import androidx.core.animation.doOnEnd
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.children
import androidx.lifecycle.Lifecycle.Event
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.material.color.MaterialColors
import com.ichi2.anki.R
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.drawer.SpringDrawerLayout
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.themes.Themes
import com.ichi2.utils.visibleOverflowItems
import androidx.appcompat.R as AppCompatR
import com.google.android.material.R as MaterialR
import com.ichi2.anki.common.android.R as CommonR
import com.ichi2.anki.common.style.ShareStyleTokens as Tok

/** Host-overlay nested overflow menu. */
class NestedOverflowPopup(
    private val ctx: Context,
    private val onBeforeShow: (() -> Unit)? = null,
    private val onItemSelected: ((Menu, MenuItem) -> Boolean)? = null,
) {
    private class Page(val title: CharSequence?, val tid: Int, val sv: ScrollView, val list: LinearLayout, var sy: Int = 0)

    private val host = findActivity(ctx)
    private val oDesc = ctx.getString(AppCompatR.string.abc_action_menu_overflow_description)
    private val uDesc = ctx.getString(AppCompatR.string.abc_action_bar_up_description)
    private val stack = ArrayDeque<Page>()
    private var onDetach: (() -> Unit)? = null
    private var rebindCb: (() -> Unit)? = null
    private var activeCb: ((Menu, MenuItem) -> Boolean)? = null
    private var anim: ValueAnimator? = null
    private var tint = 0
    private var dir = 0
    private var rtl = false
    private var maxH = 0
    private var oneShot = false
    internal var lockedWidth = 0
    internal var lockedX = 0
    internal var openAbove = false
    internal var anchorEdgeY = 0
    private val stage = FrameLayout(ctx)
    private val scrim = View(ctx).apply { setBackgroundColor(Color.BLACK) }

    internal val cardContainer = FrameLayout(ctx).apply {
        setBackgroundResource(R.drawable.bg_nested_overflow_popup)
        outlineProvider = ViewOutlineProvider.BACKGROUND
        clipToOutline = true
        isClickable = true
        isFocusableInTouchMode = true
        addView(stage, lp(MATCH_PARENT))
    }

    internal val overlayHost: FrameLayout = object : FrameLayout(ctx) {
        override fun onTouchEvent(e: MotionEvent) = true.also { if (e.action == MotionEvent.ACTION_DOWN) dismiss() }

        override fun dispatchKeyEvent(e: KeyEvent): Boolean {
            if (e.keyCode == KeyEvent.KEYCODE_BACK || e.keyCode == KeyEvent.KEYCODE_ESCAPE) {
                if (e.action == KeyEvent.ACTION_UP && !e.isCanceled) handleBack()
                return true
            }
            return super.dispatchKeyEvent(e)
        }
    }.apply { addView(cardContainer, FrameLayout.LayoutParams(0, 0)) }

    private val backCb = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { handleBack() }
    }

    private val eink get() = Themes.currentTheme == DayTheme.EINK || Themes.currentTheme == NightTheme.EINK
    val isShowing get() = overlayHost.parent != null
    val stackDepth get() = stack.size
    internal val currentList get() = stack.lastOrNull()?.list
    internal val currentScroller get() = stack.lastOrNull()?.sv

    init { host?.onBackPressedDispatcher?.addCallback(backCb) }

    fun toggle(anchor: View, menu: Menu, onItemSelected: ((Menu, MenuItem) -> Boolean)? = null) =
        if (isShowing) false.also { dismiss() } else show(anchor, menu, onItemSelected)

    fun show(anchor: View, menu: Menu, onItemSelected: ((Menu, MenuItem) -> Boolean)? = null): Boolean {
        onBeforeShow?.invoke()
        if (menu.visibleOverflowItems().isEmpty()) return false
        val d = host?.window?.decorView as? ViewGroup ?: return false
        if (isShowing) dismiss()
        activeCb = onItemSelected ?: this.onItemSelected
        tint = MaterialColors.getColor(ctx, CommonR.attr.overflowAndPopupMenuIconColor, Color.BLACK)
        val r = ctx.resources
        dir = r.configuration.layoutDirection
        rtl = anchor.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val ek = eink
        val dm = r.displayMetrics
        val m = Tok.SP_8.px()
        val minW = 196.px()
        val maxW = (dm.widthPixels - m * 2).coerceIn(minW, 280.px())
        val root = page(menu, null, 0, false)
        lockedWidth = treeW(menu, root.list, minW, maxW)
        val loc = IntArray(2).also(anchor::getLocationInWindow)
        val fr = Rect().also(anchor::getWindowVisibleDisplayFrame)
        if (fr.isEmpty) fr.set(0, 0, if (d.width > 0) d.width else dm.widthPixels, if (d.height > 0) d.height else dm.heightPixels)
        val rx = if (rtl) loc[0] else loc[0] + anchor.width - lockedWidth
        lockedX = if (fr.width() > lockedWidth + m * 2) rx.coerceIn(fr.left + m, fr.right - m - lockedWidth) else rx
        val y0 = loc[1]
        val y1 = y0 + anchor.height
        val below = (fr.bottom - y1 - m * 2).coerceAtLeast(0)
        val above = (y0 - fr.top - m * 2).coerceAtLeast(0)
        val minH = 96.px()
        val cap = (fr.height() * 0.7f).toInt().coerceAtLeast(minH)
        val rawH = measH(root, cap)
        openAbove = rawH > below && above > below
        maxH = (if (openAbove) above else below).coerceIn(minH, cap)
        anchorEdgeY = (if (openAbove) y0 - m else y1 + m).coerceIn(fr.top + m, fr.bottom - m)
        val h = rawH.coerceAtMost(maxH)
        stack.clear()
        stack.addLast(root)
        settle(root, h)
        d.addView(overlayHost, lp(MATCH_PARENT))
        backCb.isEnabled = true
        pane(null)
        cardContainer.apply {
            elevation = if (ek) 0f else m.toFloat()
            pivotX = if (rtl) 0f else lockedWidth.toFloat()
            pivotY = if (openAbove) h.toFloat() else 0f
            val sc = if (ek) 1f else 0.95f
            scaleX = sc
            scaleY = sc
            alpha = if (ek) 1f else 0f
            if (!ek) animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(Tok.DU_150).setInterpolator(Tok.ezMain()).start()
            requestFocus()
        }
        return true
    }

    fun handleBack(): Boolean {
        if (!isShowing) return false
        if (stack.size > 1) {
            val pop = stack.removeLast()
            val par = stack.last()
            par.sv.scrollTo(0, par.sy)
            swap(par, pop, false, pop.tid)
        } else {
            dismiss()
        }
        return true
    }

    fun dismiss() {
        anim.also { anim = null }?.cancel()
        cardContainer.animate().cancel()
        (overlayHost.parent as? ViewGroup)?.removeView(overlayHost)
        stage.removeAllViews()
        stack.clear()
        backCb.isEnabled = false
        activeCb = null
        if (oneShot) backCb.remove()
    }

    internal fun rebindOverflow() { rebindCb?.invoke() }

    fun detach() {
        dismiss()
        backCb.remove()
        onDetach?.invoke()
        onDetach = null
        rebindCb = null
    }

    private fun swap(under: Page, over: Page, fwd: Boolean, fid: Int) {
        anim.also { anim = null }?.cancel()
        val dst = if (fwd) over else under
        val fromH = cardContainer.layoutParams.height
        val toH = measH(dst, maxH)
        if (eink) {
            settle(dst, toH)
        } else {
            stage.removeAllViews()
            put(under.sv)
            put(scrim)
            put(over.sv)
            val s = if (rtl) -1f else 1f
            fun f(p: Float) {
                val t = if (fwd) p else 1f - p
                over.sv.translationX = s * lockedWidth * (1f - t)
                under.sv.translationX = -s * 0.28f * lockedWidth * t
                scrim.alpha = 0.16f * t
                applyH((fromH + (toH - fromH) * p).toInt())
            }
            f(0f)
            anim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = Tok.DU_300
                interpolator = Tok.ezMain()
                addUpdateListener { f(it.animatedValue as Float) }
                doOnEnd { if (anim === it) settle(dst, toH) }
                start()
            }
        }
        pane(dst.title)
        val v = (if (fid != 0) dst.list.children.firstOrNull { it.tag == fid } else null) ?: dst.list.getChildAt(0) ?: cardContainer
        v.requestFocus()
        v.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED)
    }

    private fun settle(p: Page, h: Int) {
        anim = null
        stage.removeAllViews()
        p.sv.translationX = 0f
        put(p.sv)
        p.sv.scrollTo(0, p.sy)
        applyH(h)
    }

    private fun put(v: View) {
        (v.parent as? ViewGroup)?.removeView(v)
        stage.addView(v, lp(MATCH_PARENT))
    }

    private fun page(m: Menu, t: CharSequence?, id: Int, back: Boolean): Page {
        val l = list(m, t, back)
        val sv = ScrollView(ctx)
        sv.setBackgroundColor(Tok.clDialog(ctx))
        sv.isVerticalScrollBarEnabled = false
        sv.overScrollMode = View.OVER_SCROLL_NEVER
        sv.addView(l, lp(WRAP_CONTENT))
        return Page(t, id, sv, l)
    }

    private fun list(m: Menu, t: CharSequence?, back: Boolean): LinearLayout {
        val ll = LinearLayout(ctx)
        ll.orientation = LinearLayout.VERTICAL
        val sp8 = Tok.SP_8.px()
        ll.setPadding(0, if (back) 0 else sp8, 0, sp8)
        val items = m.visibleOverflowItems()
        if (back) ll.addView(backBand(t, items))
        var prev: Int? = null
        for (i in items) {
            if (prev != null && i.groupId != prev) ll.addView(View(ctx).apply { setBackgroundColor(Tok.clLn(ctx)); layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, Tok.bd05Px(ctx)).apply { marginStart = Tok.PD_16.px(); marginEnd = marginStart } })
            prev = i.groupId
            val s = i.subMenu
            val tr = if (s != null) res(CommonR.drawable.ic_baseline_chevron_right_24) else if (i.isCheckable) res(if (i.isChecked) R.drawable.ic_baseline_check_box_24 else R.drawable.ic_baseline_check_box_outline_blank_24) else null
            val r = row(i.title, i.icon, tr, if (s != null) Tok.IC_16 else Tok.IC_24, items.any { it.icon != null })
            r.tag = i.itemId
            r.isEnabled = i.isEnabled
            r.alpha = if (i.isEnabled) 1f else Tok.OP_DIS
            r.setOnClickListener {
                if (s != null) {
                    val p = stack.lastOrNull() ?: return@setOnClickListener
                    p.sy = p.sv.scrollY
                    val c = page(s, i.title, i.itemId, true)
                    stack.addLast(c)
                    swap(p, c, true, 0)
                } else {
                    val id = i.itemId
                    val cb = activeCb
                    dismiss()
                    if (cb?.invoke(m, i) != true) m.performIdentifierAction(id, 0)
                }
            }
            ll.addView(r)
        }
        return ll
    }

    private fun backBand(
        t: CharSequence?,
        items: List<MenuItem>,
    ): LinearLayout {
        val onPri = MaterialColors.getColor(ctx, MaterialR.attr.colorOnPrimary, Color.WHITE)
        val pad = Tok.PD_16.px()
        val head =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(Tok.clPri(ctx))
                setPadding(pad, pad, pad, pad)
                layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = Tok.SP_8.px() }
                contentDescription = if (t.isNullOrEmpty()) uDesc else "$uDesc, $t"
                setOnClickListener { handleBack() }
            }
        val iv =
            ImageView(ctx).apply {
                id = R.id.icon
                val p = Tok.SP_8.px()
                setPadding(p, p, p, p)
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(ColorUtils.setAlphaComponent(onPri, 56))
                    }
                layoutParams = LinearLayout.LayoutParams(Tok.HT_32.px(), Tok.HT_32.px()).apply { marginEnd = Tok.SP_12.px() }
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                val d = res(R.drawable.ic_baseline_chevron_left_24)?.mutate()
                d?.apply {
                    isAutoMirrored = true
                    layoutDirection = dir
                    setTint(onPri)
                }
                setImageDrawable(d)
            }
        val col =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
            }
        col.addView(
            TextView(ctx).apply {
                id = R.id.title
                text = t ?: ""
                textSize = 18f
                typeface = Tok.semiboldTypeface()
                setTextColor(onPri)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
        )
        val pfx = t?.toString()?.trim().orEmpty()
        val sub =
            items.take(3).mapNotNull { it.title?.toString()?.trim()?.takeIf(String::isNotEmpty) }.joinToString(" · ") { s ->
                if (pfx.isNotEmpty() && s.startsWith(pfx, true) && s.length > pfx.length) {
                    s.substring(pfx.length).trim().replaceFirstChar(Char::uppercase)
                } else {
                    s
                }
            }
        if (sub.isNotEmpty()) {
            col.addView(
                TextView(ctx).apply {
                    tag = "subtitle"
                    text = sub
                    textSize = Tok.FS_CAP
                    setTextColor(ColorUtils.setAlphaComponent(onPri, 217))
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = 2.px() }
                },
            )
        }
        head.addView(iv)
        head.addView(col)
        return head
    }

    private fun row(t: CharSequence?, ic: Drawable?, tr: Drawable?, trDp: Int, keepIcon: Boolean) =
        LayoutInflater.from(ctx).inflate(R.layout.popup_nested_overflow_item, stage, false).apply {
            bind(findViewById(R.id.icon), ic, keepIcon)
            findViewById<TextView>(R.id.title).text = t
            val ch = findViewById<ImageView>(R.id.chevron)
            if (tr != null && trDp > 0) ch.layoutParams.apply {
                width = trDp.px()
                height = width
            }
            bind(ch, tr)
        }

    private fun bind(v: ImageView, src: Drawable?, keepSpace: Boolean = true) {
        val d = (src?.constantState?.newDrawable(ctx.resources, ctx.theme) ?: src)?.mutate()?.apply {
            isAutoMirrored = true
            layoutDirection = dir
            setTint(tint)
        }
        v.visibility = if (d != null) View.VISIBLE else if (keepSpace) View.INVISIBLE else View.GONE
        v.setImageDrawable(d)
    }

    private fun treeW(m: Menu, l: LinearLayout, minW: Int, maxW: Int): Int {
        l.measure(ms(maxW, MeasureSpec.AT_MOST), ms(0, MeasureSpec.UNSPECIFIED))
        var w = l.measuredWidth.coerceIn(minW, maxW)
        for (i in m.visibleOverflowItems()) {
            val s = i.subMenu
            if (s != null && s.visibleOverflowItems().isNotEmpty()) w = maxOf(w, treeW(s, list(s, i.title, true), minW, maxW))
        }
        return w
    }

    private fun measH(p: Page, cap: Int): Int {
        p.list.measure(ms(lockedWidth, MeasureSpec.EXACTLY), ms(0, MeasureSpec.UNSPECIFIED))
        return p.list.measuredHeight.coerceAtMost(cap)
    }

    private fun applyH(h: Int) {
        val p = cardContainer.layoutParams as FrameLayout.LayoutParams
        p.width = lockedWidth
        p.height = h
        p.leftMargin = lockedX
        p.topMargin = if (openAbove) anchorEdgeY - h else anchorEdgeY
        cardContainer.requestLayout()
    }

    private fun attachTo(act: ComponentActivity, hv: View, drawer: SpringDrawerLayout?) = apply {
        val tb = hv as? Toolbar
        var bound: View? = null
        fun rebind() {
            if (bound?.isShown == false) dismiss()
            val mv = (hv as? ActionMenuView) ?: tb?.children?.filterIsInstance<ActionMenuView>()?.firstOrNull() ?: return
            val btn = mv.children.firstOrNull { (it.layoutParams as? ActionMenuView.LayoutParams)?.isOverflowButton == true || (it.id == View.NO_ID && it.contentDescription?.contentEquals(oDesc) == true) } ?: return
            if (btn === bound && btn.isAttachedToWindow) return
            bound = btn
            btn.setOnTouchListener(null)
            btn.setOnClickListener {
                if (isShowing) dismiss() else if (!show(btn, tb?.menu ?: mv.menu)) tb?.showOverflowMenu() ?: mv.showOverflowMenu()
            }
        }
        rebindCb = ::rebind
        val ll = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> rebind() }
        val hl = object : ViewGroup.OnHierarchyChangeListener { override fun onChildViewAdded(p: View?, c: View?) = rebind(); override fun onChildViewRemoved(p: View?, c: View?) = rebind() }
        val prev = drawer?.drawerListener
        val dl = object : SpringDrawerLayout.DrawerListener {
            override fun onDrawerSlide(drawerView: View, slideOffset: Float) { prev?.onDrawerSlide(drawerView, slideOffset) }
            override fun onDrawerOpened(drawerView: View) { prev?.onDrawerOpened(drawerView) }
            override fun onDrawerClosed(drawerView: View) { prev?.onDrawerClosed(drawerView) }
            override fun onDrawerActiveChanged(active: Boolean) {
                prev?.onDrawerActiveChanged(active)
                if (active) dismiss()
            }
        }
        val lo = LifecycleEventObserver { _, e ->
            if (e == Event.ON_DESTROY) detach() else if (e == Event.ON_PAUSE || e == Event.ON_STOP) dismiss()
        }
        val lc = act.lifecycle
        hv.addOnLayoutChangeListener(ll)
        (hv as? ViewGroup)?.setOnHierarchyChangeListener(hl)
        drawer?.drawerListener = dl
        lc.addObserver(lo)
        onDetach = {
            bound = null
            hv.removeOnLayoutChangeListener(ll)
            (hv as? ViewGroup)?.setOnHierarchyChangeListener(null)
            if (drawer?.drawerListener === dl) drawer.drawerListener = prev
            lc.removeObserver(lo)
        }
        rebind()
    }

    private fun pane(t: CharSequence?) = ViewCompat.setAccessibilityPaneTitle(cardContainer, t ?: oDesc)
    private fun lp(h: Int) = FrameLayout.LayoutParams(MATCH_PARENT, h)
    private fun ms(v: Int, m: Int) = MeasureSpec.makeMeasureSpec(v, m)
    private fun res(id: Int) = AppCompatResources.getDrawable(ctx, id)
    private fun Int.px() = dp.toPx(ctx)

    companion object {
        internal tailrec fun findActivity(c: Context?): ComponentActivity? = when (c) {
            is ComponentActivity -> c
            is ContextWrapper -> findActivity(c.baseContext)
            else -> null
        }

        fun show(anchor: View, menu: Menu, onItemSelected: (Menu, MenuItem) -> Boolean) =
            NestedOverflowPopup(anchor.context, onItemSelected = onItemSelected).apply {
                oneShot = true
                if (!show(anchor, menu)) detach()
            }

        fun attach(activity: ComponentActivity, toolbar: Toolbar, drawerLayout: SpringDrawerLayout? = null, onBeforeShow: (() -> Unit)? = null) =
            NestedOverflowPopup(activity, onBeforeShow).attachTo(activity, toolbar, drawerLayout)

        fun attach(activity: ComponentActivity, actionMenuView: ActionMenuView, drawerLayout: SpringDrawerLayout? = null, onBeforeShow: (() -> Unit)? = null, onItemSelected: ((Menu, MenuItem) -> Boolean)? = null) =
            NestedOverflowPopup(activity, onBeforeShow, onItemSelected).attachTo(activity, actionMenuView, drawerLayout)
    }
}

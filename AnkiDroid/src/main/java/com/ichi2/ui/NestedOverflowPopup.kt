// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewOutlineProvider
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import androidx.annotation.VisibleForTesting
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.ActionMenuView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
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
import com.ichi2.anki.common.android.R as CommonR

/** Single-[PopupWindow] overflow menu swapping submenu pages in place with a back stack. */
class NestedOverflowPopup(
    private val context: Context,
    private val onBeforeShow: (() -> Unit)? = null,
    private val onItemSelected: ((Menu, MenuItem) -> Boolean)? = null,
) {
    private data class Page(
        val menu: Menu,
        val title: CharSequence?,
        val triggerId: Int = 0,
    )

    private val overflowDesc = context.getString(AppCompatR.string.abc_action_menu_overflow_description)
    private val upDesc = context.getString(AppCompatR.string.abc_action_bar_up_description)
    private val stack = ArrayDeque<Page>()
    private var anchorView: View? = null
    private var onDetach: (() -> Unit)? = null
    private var iconTint = 0
    private var layoutDir = 0

    private val list =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 8.px(), 0, 8.px())
        }

    private val scroller =
        ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(list, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

    @VisibleForTesting
    internal val contentRoot: FrameLayout =
        object : FrameLayout(context) {
            override fun dispatchKeyEvent(e: KeyEvent): Boolean {
                if (e.keyCode == KeyEvent.KEYCODE_BACK || e.keyCode == KeyEvent.KEYCODE_ESCAPE) {
                    if (e.action == KeyEvent.ACTION_UP && !e.isCanceled) handleBack()
                    return true
                }
                return super.dispatchKeyEvent(e)
            }
        }.apply {
            setBackgroundResource(R.drawable.bg_nested_overflow_popup)
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = true
            isFocusableInTouchMode = true
            addView(scroller, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

    @VisibleForTesting
    internal val popupWindow: PopupWindow =
        PopupWindow(contentRoot, WRAP_CONTENT, WRAP_CONTENT, true).apply {
            isOutsideTouchable = true
            isClippingEnabled = true
            animationStyle = 0
            enterTransition = null
            exitTransition = null
            setBackgroundDrawable(res(R.drawable.bg_nested_overflow_popup))
            setOnDismissListener(::clearState)
        }

    val isShowing: Boolean get() = popupWindow.isShowing
    val stackDepth: Int get() = stack.size

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Api33Back.install(contentRoot, ::handleBack)
    }

    fun toggle(
        anchor: View,
        menu: Menu,
    ) = if (popupWindow.isShowing) dismiss() else show(anchor, menu)

    fun show(
        anchor: View,
        menu: Menu,
    ) {
        if (menu.visibleOverflowItems().isEmpty()) return
        onBeforeShow?.invoke()
        anchorView = anchor
        stack.clear()
        stack.addLast(Page(menu, null))
        val eink = Themes.currentTheme == DayTheme.EINK || Themes.currentTheme == NightTheme.EINK
        popupWindow.elevation = if (eink) 0f else 8.px().toFloat()
        render(focus = false)
        val (w, h, x) = measure(anchor)
        popupWindow.width = w
        popupWindow.height = h
        popupWindow.showAsDropDown(anchor, x, 0)
        contentRoot.requestFocus()
    }

    fun handleBack(): Boolean {
        if (!popupWindow.isShowing) return false
        if (stack.size > 1) {
            val popped = stack.removeLast()
            render(focus = true, focusItemId = popped.triggerId)
            resize()
        } else {
            dismiss()
        }
        return true
    }

    fun dismiss() = if (popupWindow.isShowing) popupWindow.dismiss() else clearState()

    private fun clearState() {
        stack.clear()
        anchorView = null
    }

    fun detach() {
        dismiss()
        onDetach?.invoke()
        onDetach = null
    }

    private fun render(
        focus: Boolean,
        focusItemId: Int = 0,
    ) {
        val page = stack.lastOrNull() ?: return
        iconTint = MaterialColors.getColor(context, CommonR.attr.overflowAndPopupMenuIconColor, Color.BLACK)
        layoutDir = context.resources.configuration.layoutDirection
        list.removeAllViews()
        scroller.scrollTo(0, 0)
        var restored: View? = null
        if (stack.size > 1) {
            val back = row(page.title ?: "", res(R.drawable.ic_baseline_chevron_left_24), null, true)
            back.contentDescription = if (page.title.isNullOrEmpty()) upDesc else "$upDesc, ${page.title}"
            back.setOnClickListener { handleBack() }
            list.addView(back)
        }
        for (item in page.menu.visibleOverflowItems()) {
            val sub = if (item.hasSubMenu()) item.subMenu else null
            val chev = if (sub != null) res(CommonR.drawable.ic_baseline_chevron_right_24) else null
            val r =
                row(item.title, item.icon, chev, false).apply {
                    isEnabled = item.isEnabled
                    alpha = if (item.isEnabled) 1f else 0.38f
                    setOnClickListener {
                        if (sub != null) {
                            stack.addLast(Page(sub, item.title, item.itemId))
                            render(focus = true)
                            resize()
                        } else {
                            val id = item.itemId
                            dismiss()
                            if (onItemSelected?.invoke(page.menu, item) != true) page.menu.performIdentifierAction(id, 0)
                        }
                    }
                }
            if (focusItemId != 0 && item.itemId == focusItemId) restored = r
            list.addView(r)
        }
        ViewCompat.setAccessibilityPaneTitle(contentRoot, page.title ?: overflowDesc)
        if (focus) {
            val target = restored ?: list.getChildAt(0) ?: contentRoot
            target.requestFocus()
            target.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED)
        }
    }

    private fun row(
        title: CharSequence?,
        icon: Drawable?,
        chevron: Drawable?,
        bold: Boolean,
    ): View =
        LayoutInflater.from(context).inflate(R.layout.popup_nested_overflow_item, list, false).apply {
            bindIcon(findViewById(R.id.icon), icon)
            findViewById<TextView>(R.id.title).apply {
                text = title
                if (bold) setTypeface(typeface, Typeface.BOLD)
            }
            bindIcon(findViewById(R.id.chevron), chevron)
        }

    private fun bindIcon(
        view: ImageView,
        src: Drawable?,
    ) {
        val copy =
            (src?.constantState?.newDrawable(context.resources, context.theme) ?: src)?.mutate()?.apply {
                isAutoMirrored = true
                layoutDirection = layoutDir
                setTint(iconTint)
            }
        view.isVisible = copy != null
        view.setImageDrawable(copy)
    }

    private fun res(id: Int) = AppCompatResources.getDrawable(context, id)

    private fun Int.px() = dp.toPx(context)

    private fun resize() = anchorView?.let { a -> measure(a).let { (w, h, x) -> popupWindow.update(a, x, 0, w, h) } }

    private fun measure(anchor: View): Triple<Int, Int, Int> {
        val dm = context.resources.displayMetrics
        val margin = 8.px()
        val minW = 196.px()
        val maxW = (dm.widthPixels - margin * 2).coerceAtMost(280.px()).coerceAtLeast(minW)
        val maxH = (dm.heightPixels * 0.7f).toInt().coerceAtLeast(96.px())
        val unspec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        list.measure(MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST), unspec)
        val w = list.measuredWidth.coerceIn(minW, maxW)
        list.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), unspec)
        val rtl = anchor.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val loc = IntArray(2).also { anchor.getLocationInWindow(it) }
        val frame = Rect().also { anchor.getWindowVisibleDisplayFrame(it) }
        val rawX = if (rtl) loc[0] else loc[0] + anchor.width - w
        val clamped = if (frame.width() > w + margin * 2) rawX.coerceIn(frame.left + margin, frame.right - margin - w) else rawX
        val xOff = if (rtl) (clamped + w) - (loc[0] + anchor.width) else clamped - loc[0]
        return Triple(w, list.measuredHeight.coerceAtMost(maxH), xOff)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private object Api33Back {
        fun install(
            view: View,
            onBack: () -> Boolean,
        ) {
            val cb = OnBackInvokedCallback { onBack() }
            var reg: OnBackInvokedDispatcher? = null
            view.addOnAttachStateChangeListener(
                object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {
                        reg = v.findOnBackInvokedDispatcher()
                        reg?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, cb)
                    }

                    override fun onViewDetachedFromWindow(v: View) {
                        reg?.unregisterOnBackInvokedCallback(cb)
                        reg = null
                    }
                },
            )
        }
    }

    companion object {
        fun attach(
            activity: ComponentActivity,
            toolbar: Toolbar,
            drawerLayout: SpringDrawerLayout? = null,
            onBeforeShow: (() -> Unit)? = null,
        ): NestedOverflowPopup {
            val popup = NestedOverflowPopup(activity, onBeforeShow = onBeforeShow)
            val desc = activity.getString(AppCompatR.string.abc_action_menu_overflow_description)
            var bound: View? = null

            fun rebind() {
                if (bound?.isShown == false) popup.dismiss()
                val mv = toolbar.children.filterIsInstance<ActionMenuView>().firstOrNull() ?: return
                val btn =
                    mv.children.firstOrNull {
                        (it.layoutParams as? ActionMenuView.LayoutParams)?.isOverflowButton == true ||
                            it.contentDescription?.contentEquals(desc) == true
                    } ?: return
                if (btn === bound && btn.isAttachedToWindow) return
                bound = btn
                btn.setOnTouchListener(null)
                btn.setOnClickListener { if (toolbar.menu.visibleOverflowItems().isEmpty()) toolbar.showOverflowMenu() else popup.toggle(btn, toolbar.menu) }
            }

            val ll = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> rebind() }
            val previousListener = drawerLayout?.drawerListener
            val dl =
                object : SpringDrawerLayout.DrawerListener {
                    override fun onDrawerSlide(
                        drawerView: View,
                        slideOffset: Float,
                    ) {
                        previousListener?.onDrawerSlide(drawerView, slideOffset)
                    }

                    override fun onDrawerOpened(drawerView: View) {
                        previousListener?.onDrawerOpened(drawerView)
                    }

                    override fun onDrawerClosed(drawerView: View) {
                        previousListener?.onDrawerClosed(drawerView)
                    }

                    override fun onDrawerActiveChanged(active: Boolean) {
                        previousListener?.onDrawerActiveChanged(active)
                        if (active) popup.dismiss()
                    }
                }
            val lo =
                LifecycleEventObserver { _, e ->
                    if (e == Lifecycle.Event.ON_PAUSE || e == Lifecycle.Event.ON_STOP) popup.dismiss()
                    if (e == Lifecycle.Event.ON_DESTROY) popup.detach()
                }
            toolbar.addOnLayoutChangeListener(ll)
            if (drawerLayout != null) drawerLayout.drawerListener = dl
            activity.lifecycle.addObserver(lo)
            popup.onDetach = {
                bound = null
                toolbar.removeOnLayoutChangeListener(ll)
                if (drawerLayout?.drawerListener === dl) drawerLayout.drawerListener = previousListener
                activity.lifecycle.removeObserver(lo)
            }
            rebind()
            return popup
        }
    }
}

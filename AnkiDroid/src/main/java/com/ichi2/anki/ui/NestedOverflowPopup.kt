// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.annotation.VisibleForTesting
import androidx.appcompat.view.ContextThemeWrapper
import androidx.appcompat.widget.ActionMenuView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import com.google.android.material.color.MaterialColors
import com.ichi2.anki.R
import com.ichi2.anki.common.utils.dp
import com.ichi2.utils.visibleOverflowItems
import com.ichi2.anki.common.android.R as CommonR

/**
 * Single-window in-place nested overflow popup for Toolbar menus.
 *
 * Replaces the stock ActionMenu overflow popup so submenus navigate in-place inside the same
 * [PopupWindow] instance with a back header, rounded 24dp corners, RTL support, API 33+ back
 * dispatch, E-Ink flat styling, and accessibility announcements.
 */
class NestedOverflowPopup(
    private val anchorContext: Context,
    private val menuProvider: () -> Menu?,
    private val onBeforeShow: () -> Unit = {},
) {
    private data class Page(
        val title: CharSequence?,
        val menu: Menu,
        val isRoot: Boolean,
    )

    private val pageStack = ArrayDeque<Page>()
    private var popupWindow: PopupWindow? = null
    private var listContainer: LinearLayout? = null
    private var rootContainer: ScrollView? = null
    private var currentAnchor: View? = null
    private var boundToolbar: Toolbar? = null
    private var boundActionMenuView: ActionMenuView? = null
    private var boundOverflowButton: View? = null
    private var backCallback: OnBackInvokedCallback? = null
    private var backDispatcher: OnBackInvokedDispatcher? = null

    private val toolbarHierarchyListener =
        object : ViewGroup.OnHierarchyChangeListener {
            override fun onChildViewAdded(
                parent: View?,
                child: View?,
            ) {
                if (child is ActionMenuView) bindActionMenuView(child)
            }

            override fun onChildViewRemoved(
                parent: View?,
                child: View?,
            ) {
                if (child === boundActionMenuView) unbindActionMenuView()
            }
        }

    private val actionMenuHierarchyListener =
        object : ViewGroup.OnHierarchyChangeListener {
            override fun onChildViewAdded(
                parent: View?,
                child: View?,
            ) {
                rebindOverflowButton()
            }

            override fun onChildViewRemoved(
                parent: View?,
                child: View?,
            ) {
                if (child === boundOverflowButton) boundOverflowButton = null
                rebindOverflowButton()
            }
        }

    val isShowing: Boolean
        get() = popupWindow?.isShowing == true

    @VisibleForTesting
    internal val activePopupWindow: PopupWindow?
        get() = popupWindow

    @VisibleForTesting
    internal val depth: Int
        get() = pageStack.size

    fun attach(toolbar: Toolbar) {
        if (boundToolbar === toolbar) {
            rebindOverflowButton()
            return
        }
        detach()
        boundToolbar = toolbar
        toolbar.setOnHierarchyChangeListener(toolbarHierarchyListener)
        toolbar.children.filterIsInstance<ActionMenuView>().firstOrNull()?.let {
            bindActionMenuView(it)
        }
    }

    fun detach() {
        dismiss()
        unbindActionMenuView()
        boundToolbar?.setOnHierarchyChangeListener(null)
        boundToolbar = null
    }

    fun show(anchor: View): Boolean {
        val menu = menuProvider() ?: return false
        val rootItems = menu.visibleOverflowItems()
        if (rootItems.isEmpty()) return false

        onBeforeShow()
        dismiss()

        val themedContext = ContextThemeWrapper(anchorContext, R.style.ActionBar_Popup)
        val isEInk = resolveStrokeWidthPx(themedContext) > 0
        val container = createRootContainer(themedContext)
        val list = LinearLayout(themedContext).apply {
            orientation = LinearLayout.VERTICAL
            val verticalPadding = 8f.dp.toPx(themedContext)
            setPadding(0, verticalPadding, 0, verticalPadding)
        }
        container.addView(
            list,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        val window =
            PopupWindow(
                container,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                true,
            ).apply {
                isOutsideTouchable = true
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                elevation = if (isEInk) 0f else 8f.dp.toPx(themedContext).toFloat()
                animationStyle = if (isEInk) 0 else android.R.style.Animation_Dialog
                setOnDismissListener { cleanupWindowState() }
            }

        container.isFocusableInTouchMode = true
        container.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_UP &&
                (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_ESCAPE)
            ) {
                navigateBackOrDismiss()
                true
            } else {
                false
            }
        }
        container.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    registerBackCallback(v)
                }

                override fun onViewDetachedFromWindow(v: View) {
                    unregisterBackCallback()
                }
            },
        )

        popupWindow = window
        listContainer = list
        rootContainer = container
        currentAnchor = anchor

        pageStack.clear()
        pageStack.addLast(Page(title = null, menu = menu, isRoot = true))
        renderCurrentPage(themedContext, moveAccessibilityFocus = false)

        val (widthPx, heightPx) = measurePopup(themedContext, container)
        window.width = widthPx
        window.height = heightPx

        val marginPx = 8f.dp.toPx(themedContext)
        val isRtl = anchor.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val xOff = if (isRtl) marginPx else anchor.width - widthPx - marginPx
        window.showAsDropDown(anchor, xOff, 0, Gravity.TOP or Gravity.START)
        return true
    }

    fun dismiss() {
        val window = popupWindow ?: return
        if (window.isShowing) {
            window.dismiss()
        } else {
            cleanupWindowState()
        }
    }

    @VisibleForTesting
    internal fun navigateBackOrDismiss() {
        if (pageStack.size > 1) {
            pageStack.removeLast()
            val themedContext = rootContainer?.context ?: anchorContext
            renderCurrentPage(themedContext, moveAccessibilityFocus = true)
            updateWindowSize(themedContext)
        } else {
            dismiss()
        }
    }

    private fun renderCurrentPage(
        themedContext: Context,
        moveAccessibilityFocus: Boolean,
    ) {
        val list = listContainer ?: return
        val page = pageStack.lastOrNull() ?: return
        list.removeAllViews()

        val inflater = LayoutInflater.from(themedContext)
        val iconTint =
            MaterialColors.getColor(themedContext, CommonR.attr.overflowAndPopupMenuIconColor, 0)
        val layoutDir = themedContext.resources.configuration.layoutDirection

        if (!page.isRoot) {
            val backRow = inflater.inflate(R.layout.popup_nested_overflow_item, list, false)
            val backIcon = backRow.findViewById<ImageView>(R.id.nested_overflow_icon)
            val backTitle = backRow.findViewById<TextView>(R.id.nested_overflow_title)
            backIcon.isVisible = true
            backIcon.setImageResource(R.drawable.ic_baseline_chevron_left_24)
            backIcon.drawable?.mutate()?.apply {
                setTint(iconTint)
                layoutDirection = layoutDir
            }
            backTitle.text = page.title.orEmpty()
            val upLabel = themedContext.getString(androidx.appcompat.R.string.abc_action_bar_up_description)
            backRow.contentDescription =
                if (page.title.isNullOrEmpty()) upLabel else "$upLabel, ${page.title}"
            backRow.setOnClickListener { navigateBackOrDismiss() }
            list.addView(backRow)

            val divider =
                View(themedContext).apply {
                    layoutParams =
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            1f.dp.toPx(themedContext).coerceAtLeast(1),
                        )
                    setBackgroundColor(
                        MaterialColors.getColor(
                            themedContext,
                            com.google.android.material.R.attr.colorOutlineVariant,
                            Color.LTGRAY,
                        ),
                    )
                }
            list.addView(divider)
        }

        val items =
            if (page.isRoot) {
                page.menu.visibleOverflowItems()
            } else {
                buildList {
                    for (i in 0 until page.menu.size()) {
                        val item = page.menu.getItem(i)
                        if (item.isVisible) add(item)
                    }
                }
            }

        for (item in items) {
            val row = inflater.inflate(R.layout.popup_nested_overflow_item, list, false)
            val iconView = row.findViewById<ImageView>(R.id.nested_overflow_icon)
            val titleView = row.findViewById<TextView>(R.id.nested_overflow_title)
            val chevronView = row.findViewById<ImageView>(R.id.nested_overflow_chevron)

            titleView.text = item.title
            row.isEnabled = item.isEnabled
            row.alpha = if (item.isEnabled) 1f else 0.38f

            val rawIcon = item.icon
            if (rawIcon != null) {
                val copy = rawIcon.constantState?.newDrawable(themedContext.resources)?.mutate()
                    ?: rawIcon.mutate()
                copy.setTint(iconTint)
                copy.layoutDirection = layoutDir
                iconView.setImageDrawable(copy)
                iconView.isVisible = true
            }

            val subMenu = item.subMenu
            val hasSubMenu = subMenu != null && subMenu.size() > 0
            if (hasSubMenu) {
                chevronView.isVisible = true
                chevronView.drawable?.mutate()?.apply {
                    setTint(iconTint)
                    layoutDirection = layoutDir
                }
            }

            row.setOnClickListener {
                if (!item.isEnabled) return@setOnClickListener
                if (hasSubMenu && subMenu != null) {
                    pageStack.addLast(Page(title = item.title, menu = subMenu, isRoot = false))
                    renderCurrentPage(themedContext, moveAccessibilityFocus = true)
                    updateWindowSize(themedContext)
                } else {
                    val targetMenu = page.menu
                    val itemId = item.itemId
                    dismiss()
                    targetMenu.performIdentifierAction(itemId, 0)
                }
            }
            list.addView(row)
        }

        val paneTitle =
            page.title ?: themedContext.getString(
                androidx.appcompat.R.string.abc_action_menu_overflow_description,
            )
        rootContainer?.let { ViewCompat.setAccessibilityPaneTitle(it, paneTitle) }
        if (moveAccessibilityFocus) {
            list.getChildAt(0)?.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED)
        }
    }

    private fun createRootContainer(themedContext: Context): ScrollView =
        ScrollView(themedContext).apply {
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            setBackgroundResource(R.drawable.bg_nested_overflow_popup)
            clipToOutline = true
        }

    private fun measurePopup(
        themedContext: Context,
        container: View,
    ): Pair<Int, Int> {
        val dm = themedContext.resources.displayMetrics
        val minWidthPx = 196f.dp.toPx(themedContext)
        val maxWidthPx = (dm.widthPixels - 32f.dp.toPx(themedContext)).coerceAtLeast(minWidthPx)
        val maxHeightPx = (dm.heightPixels * 0.7f).toInt().coerceAtLeast(160f.dp.toPx(themedContext))

        container.measure(
            View.MeasureSpec.makeMeasureSpec(maxWidthPx, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(maxHeightPx, View.MeasureSpec.AT_MOST),
        )
        val width = container.measuredWidth.coerceIn(minWidthPx, maxWidthPx)
        val height = container.measuredHeight.coerceAtMost(maxHeightPx)
        return width to height
    }

    private fun updateWindowSize(themedContext: Context) {
        val window = popupWindow ?: return
        val container = rootContainer ?: return
        if (!window.isShowing) return
        val (widthPx, heightPx) = measurePopup(themedContext, container)
        window.update(widthPx, heightPx)
    }

    private fun bindActionMenuView(amv: ActionMenuView) {
        if (boundActionMenuView === amv) {
            rebindOverflowButton()
            return
        }
        unbindActionMenuView()
        boundActionMenuView = amv
        amv.setOnHierarchyChangeListener(actionMenuHierarchyListener)
        rebindOverflowButton()
    }

    private fun unbindActionMenuView() {
        boundOverflowButton?.setOnClickListener(null)
        boundOverflowButton = null
        boundActionMenuView?.setOnHierarchyChangeListener(null)
        boundActionMenuView = null
    }

    private fun rebindOverflowButton() {
        val amv = boundActionMenuView ?: return
        val overflowDesc =
            anchorContext.getString(androidx.appcompat.R.string.abc_action_menu_overflow_description)
        val candidate =
            amv.children.firstOrNull { child ->
                child.contentDescription == overflowDesc ||
                    child.javaClass.simpleName.contains("OverflowMenuButton", ignoreCase = true)
            } ?: return

        if (candidate === boundOverflowButton) return
        boundOverflowButton = candidate
        // Clear ForwardingListener so drag-to-open cannot trigger the stock overflow popup.
        candidate.setOnTouchListener(null)
        candidate.setOnClickListener { show(candidate) }
    }

    private fun registerBackCallback(view: View) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        unregisterBackCallback()
        val dispatcher = view.findOnBackInvokedDispatcher() ?: return
        val callback = OnBackInvokedCallback { navigateBackOrDismiss() }
        dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
        backDispatcher = dispatcher
        backCallback = callback
    }

    private fun unregisterBackCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val callback = backCallback
        val dispatcher = backDispatcher
        if (callback != null && dispatcher != null) {
            dispatcher.unregisterOnBackInvokedCallback(callback)
        }
        backCallback = null
        backDispatcher = null
    }

    private fun cleanupWindowState() {
        unregisterBackCallback()
        pageStack.clear()
        popupWindow = null
        listContainer = null
        rootContainer = null
        currentAnchor = null
    }

    private fun resolveStrokeWidthPx(context: Context): Int {
        val tv = TypedValue()
        return if (context.theme.resolveAttribute(CommonR.attr.widgetStrokeWidth, tv, true)) {
            TypedValue.complexToDimensionPixelSize(tv.data, context.resources.displayMetrics)
        } else {
            0
        }
    }
}

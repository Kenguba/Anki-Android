// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.topbar

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.Toolbar
import androidx.core.content.withStyledAttributes
import androidx.core.view.MenuItemCompat
import androidx.core.view.forEach
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import com.ichi2.anki.R
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.ui.topbar.MyTopAppBarTokens.NavMode
import androidx.appcompat.R as AppCompatR
import com.ichi2.anki.common.android.R as CommonR

/**
 * Shared custom top app bar for all View-based settings and account screens.
 * Matches the clean flat Emerald Sage specification (44dp content height,
 * zero elevation, seamless page background, 48dp touch targets).
 */
class MyTopAppBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {
    private val row: LinearLayout
    private val navButton: ImageView
    private val titleColumn: LinearLayout
    private val titleView: TextView
    private val subtitleView: TextView
    val trailingSlot: LinearLayout

    var heightDp: Int = ShareStyleTokens.HT_44
        set(value) {
            field = value
            row.layoutParams.height = value.dp.toPx(context)
            row.requestLayout()
        }

    var applyStatusBarInsets: Boolean = true
        set(value) {
            field = value
            if (!value) {
                updatePadding(top = 0)
            } else {
                ViewCompat.requestApplyInsets(this)
            }
        }

    var navMode: NavMode = NavMode.BACK
        private set

    var title: CharSequence
        get() = titleView.text
        set(value) {
            titleView.text = value
        }

    var subtitle: CharSequence?
        get() = subtitleView.text
        set(value) {
            subtitleView.text = value
            subtitleView.isVisible = !value.isNullOrBlank()
        }

    init {
        setBackgroundColor(ShareStyleTokens.clBg(context))
        elevation = 0f
        clipChildren = false

        row =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                clipChildren = false
                setPaddingRelative(4.dp.toPx(context), 0, 4.dp.toPx(context), 0)
            }

        navButton = createIconButton(row)

        titleColumn =
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
            }

        titleView =
            TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, ShareStyleTokens.FS_17)
                setTextColor(ShareStyleTokens.clTx(context))
                typeface = Typeface.DEFAULT_BOLD
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
        subtitleView =
            TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, ShareStyleTokens.FS_CAP)
                setTextColor(ShareStyleTokens.clTx2(context))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                isVisible = false
            }
        titleColumn.addView(titleView)
        titleColumn.addView(subtitleView)
        row.addView(
            titleColumn,
            LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 4.dp.toPx(context)
            },
        )

        trailingSlot =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
        row.addView(trailingSlot, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))

        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, heightDp.dp.toPx(context)))

        if (attrs != null) {
            context.withStyledAttributes(attrs, R.styleable.MyTopAppBarView) {
                getText(R.styleable.MyTopAppBarView_myTopBarTitle)?.let { title = it }
                getText(R.styleable.MyTopAppBarView_myTopBarSubtitle)?.let { subtitle = it }
                val modeOrdinal = getInt(R.styleable.MyTopAppBarView_myTopBarNavMode, 1)
                navMode = NavMode.entries.getOrElse(modeOrdinal) { NavMode.BACK }
                applyStatusBarInsets = getBoolean(R.styleable.MyTopAppBarView_myTopBarApplyStatusBarInsets, true)
            }
        }
        applyNavMode()

        ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
            if (applyStatusBarInsets) {
                val top =
                    insets.getInsets(
                        WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout(),
                    ).top
                view.updatePadding(top = top)
            }
            insets
        }
    }

    fun setNavigationMode(mode: NavMode) {
        navMode = mode
        applyNavMode()
    }

    fun setOnNavigationClickListener(listener: OnClickListener?) {
        navButton.setOnClickListener(listener)
    }

    fun clearActions() {
        trailingSlot.removeAllViews()
    }

    fun setTrailingView(view: View) {
        trailingSlot.removeAllViews()
        trailingSlot.addView(view)
    }

    fun addActionIcon(
        @DrawableRes iconRes: Int,
        contentDescription: CharSequence?,
        onClick: () -> Unit,
    ): ImageView =
        createIconButton(trailingSlot).apply {
            setImageResource(iconRes)
            this.contentDescription = contentDescription
            setOnClickListener { onClick() }
        }

    private fun createIconButton(container: LinearLayout): ImageView {
        val pad = 12.dp.toPx(context)
        val size = ShareStyleTokens.TP_48.dp.toPx(context)
        return ImageView(context).apply {
            setPadding(pad, pad, pad, pad)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            isClickable = true
            isFocusable = true
            background = resolveBorderlessRipple(context)
            imageTintList = ColorStateList.valueOf(ShareStyleTokens.clTx(context))
            container.addView(this, LinearLayout.LayoutParams(size, size))
        }
    }

    private fun applyNavMode() {
        val lp = titleColumn.layoutParams as LinearLayout.LayoutParams
        when (navMode) {
            NavMode.CLOSE -> {
                navButton.isVisible = true
                navButton.setImageResource(R.drawable.close_icon)
                navButton.contentDescription = context.getString(CommonR.string.close)
                lp.marginStart = 4.dp.toPx(context)
            }
            NavMode.BACK -> {
                navButton.isVisible = true
                navButton.setImageResource(R.drawable.ic_baseline_arrow_back_24)
                navButton.contentDescription = context.getString(AppCompatR.string.abc_action_bar_up_description)
                lp.marginStart = 4.dp.toPx(context)
            }
            NavMode.NONE -> {
                navButton.isVisible = false
                lp.marginStart = 12.dp.toPx(context)
            }
        }
        titleColumn.layoutParams = lp
    }

    private fun resolveBorderlessRipple(context: Context) =
        TypedValue().let { out ->
            if (context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, out, true) &&
                out.resourceId != 0
            ) {
                AppCompatResources.getDrawable(context, out.resourceId)
            } else {
                null
            }
        }

    companion object {
        fun applyShareStyle(
            toolbar: Toolbar,
            container: View? = null,
            keepBg: Boolean = false,
        ) = with(toolbar) {
            val t = ShareStyleTokens
            val h = t.HT_44.dp.toPx(context)
            val pad = t.SP_4.dp.toPx(context)
            listOfNotNull(container, this).forEach { v ->
                if (!keepBg) v.setBackgroundColor(t.clBg(context))
                v.elevation = 0f
                if (v is ViewGroup) {
                    v.clipChildren = false
                    v.clipToPadding = false
                }
            }
            minimumHeight = h
            layoutParams?.height = h
            requestLayout()
            titleMarginTop = 0
            titleMarginBottom = 0
            titleMarginStart = pad
            setContentInsetsRelative(t.PD_16.dp.toPx(context), pad)
            contentInsetStartWithNavigation = 0
            setTitleTextAppearance(context, R.style.MyTopAppBar_TitleText)
            setSubtitleTextAppearance(context, AppCompatR.style.TextAppearance_AppCompat_Caption)
            if (!keepBg) {
                val ink = t.clTx(context)
                setTitleTextColor(ink)
                setSubtitleTextColor(t.clTx2(context))
                navigationIcon?.mutate()?.setTint(ink)
                overflowIcon?.mutate()?.setTint(ink)
            }
        }

        fun alignOpticalCenter(tv: TextView, sample: CharSequence? = tv.text): Int {
            val s = sample?.toString()?.ifEmpty { "搜" } ?: "搜"
            val r = android.graphics.Rect()
            tv.paint.getTextBounds(s, 0, s.length, r)
            val lay = tv.layout
            val lineSpan = if (lay != null && lay.lineCount > 0) {
                lay.height - 2 * lay.getLineBaseline(0)
            } else {
                tv.paint.fontMetricsInt.let { it.ascent + it.descent }
            }
            val dy = lineSpan - r.top - r.bottom
            tv.setPaddingRelative(tv.paddingStart, maxOf(dy, 0), tv.paddingEnd, maxOf(-dy, 0))
            return dy
        }

        fun applySearchBar(tv: TextView, sample: CharSequence?, tint: Int, padDp: Int = ShareStyleTokens.SP_8, cursorGapDp: Int = 0, iconOffsetRatio: Float = 1.413f) {
            val d = tv.resources.displayMetrics.density
            val ic = (ShareStyleTokens.IC_16 * d + 0.5f).toInt()
            tv.includeFontPadding = false; tv.setElegantTextHeight(false)
            if (Build.VERSION.SDK_INT >= 28) tv.isFallbackLineSpacing = false
            tv.compoundDrawablePadding = (padDp * d + 0.5f).toInt()
            val icon = tv.context.getDrawable(CommonR.drawable.ic_search_white)?.mutate()?.apply { setTint(tint) } ?: return
            var dy = 0
            if (Build.VERSION.SDK_INT >= 29) {
                val ch = (tv.textSize * 1.15f + 0.5f).toInt(); val cw = (2 * d).toInt(); val gap = (cursorGapDp * d + 0.5f).toInt()
                tv.textCursorDrawable = object : GradientDrawable() { override fun setBounds(l: Int, t: Int, r: Int, b: Int) { val c = (t + b - dy) / 2; val x = (if (cursorGapDp > 0 && tv.text.isNullOrEmpty() && !tv.hint.isNullOrEmpty()) if (tv.layoutDirection == View.LAYOUT_DIRECTION_RTL) l + gap else l - cw - gap else l).coerceAtLeast(0); super.setBounds(x, c - ch / 2, x + cw, c - ch / 2 + ch) } }.apply { setColor(ShareStyleTokens.clPri(tv.context)); setSize(cw, ch) }
            }
            tv.doOnLayout {
                dy = alignOpticalCenter(tv, sample)
                val iy = Math.round(ic * iconOffsetRatio / 24f - dy / 2f)
                icon.setBounds(0, iy, ic, ic + iy)
                tv.setCompoundDrawablesRelative(icon, null, null, null)
            }
        }

        fun styleSearchView(sv: View) {
            sv.layoutParams?.height = -1
            for (id in intArrayOf(AppCompatR.id.search_bar, AppCompatR.id.search_edit_frame, AppCompatR.id.search_plate)) {
                sv.findViewById<View>(id)?.apply {
                    layoutParams?.height = -1
                    (layoutParams as? ViewGroup.MarginLayoutParams)?.setMargins(0, 0, 0, 0)
                    background = null
                    setPadding(0, 0, 0, 0)
                    (this as? LinearLayout)?.gravity = Gravity.CENTER_VERTICAL
                }
            }
            sv.findViewById<View>(AppCompatR.id.search_mag_icon)?.isVisible = false
            sv.findViewById<TextView>(AppCompatR.id.search_src_text)?.apply {
                val raw = (sv as? SearchView)?.queryHint ?: hint?.toString()?.trimStart()
                layoutParams?.height = -1
                minHeight = 0
                background = null
                gravity = Gravity.CENTER_VERTICAL
                textSize = 14f
                hint = raw
                applySearchBar(this, raw, ShareStyleTokens.clTx2(context), padDp = ShareStyleTokens.SP_6)
            }
            sv.findViewById<View>(AppCompatR.id.search_close_btn)?.apply {
                layoutParams?.height = -1
                setPadding(paddingLeft, 0, paddingRight, 0)
            }
        }

        fun tintMenuIcons(
            menu: Menu,
            context: Context,
        ) {
            val tint = ColorStateList.valueOf(ShareStyleTokens.clTx(context))
            menu.forEach { item ->
                if (item.icon != null) MenuItemCompat.setIconTintList(item, tint)
            }
        }
    }
}

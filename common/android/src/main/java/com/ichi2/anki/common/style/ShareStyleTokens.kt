// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.common.style

import android.animation.TimeInterpolator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.RoundedCorner
import android.view.View
import android.view.ViewGroup
import android.app.Activity
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.EditText
import android.widget.ImageView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.PopupWindow
import android.widget.TextView
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.appcompat.widget.SearchView
import androidx.core.content.ContextCompat
import androidx.core.view.doOnNextLayout
import androidx.core.widget.doAfterTextChanged
import com.ichi2.anki.common.android.R
import com.ichi2.anki.common.utils.ext.findActivity
import java.nio.ByteBuffer
import androidx.appcompat.R as AppCompatR
import androidx.appcompat.R.id as Aid
import com.google.android.material.R as MaterialR

/** Single source of truth for `shareStyle` numeric style variables and theme-resolved colors. */
object ShareStyleTokens {
    const val PD_16 = 16
    const val PD_48 = 48
    const val SP_2 = 2
    const val SP_4 = 4
    const val SP_6 = 6
    const val SP_8 = 8
    const val SP_12 = 12
    const val SP_TITLE_16 = 16
    const val SP_TITLE_20 = 20
    const val SP_BAR = SP_8

    const val RD_6 = 6
    const val RD_16 = 16
    const val RD_24 = 24
    const val RD_28 = 28
    const val RD_36 = 36
    const val RD_DLG = RD_28
    const val DLG_FULL_PCT = 80
    const val RD_FULL = 999

    const val HT_32 = 32
    const val HT_44 = 44
    const val HT_56 = 56
    const val W_64 = 64
    const val IC_16 = 16
    const val IC_24 = 24
    const val TP_48 = 48

    data class AnkiStylePack(val slTrack: Int = 12, val slThumb: Int = 28, val bd2: Int = 2, val tp48: Int = TP_48)
    @Volatile var pack = AnkiStylePack()

    const val FS_16 = 16f
    const val FS_17 = 17f
    const val FS_CAP = 12f
    const val FONT_FEATURE_TNUM = "tnum"

    const val OP_MASK = 0.32f
    const val TAG_POPUP_MASK = "share_style_popup_mask"
    const val OP_56 = 0.56f
    const val OP_DIS = 0.38f
    const val SC_DLG_IN = 0.95f
    const val DU_150 = 150L
    const val DU_300 = 300L

    fun semiboldTypeface() = if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, 600, false) else Typeface.create("sans-serif-medium", Typeface.NORMAL)

    fun ezMain(): TimeInterpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)

    fun ezSpring(): TimeInterpolator = PathInterpolator(0.34f, 1.56f, 0.64f, 1f)

    fun bd05Px(context: Context): Int = (0.5f * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)

    @ColorInt fun maskColor(): Int = Color.argb((255f * OP_MASK + 0.5f).toInt(), 0, 0, 0)

    fun applyWindowMask(window: Window?) {
        window ?: return
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(OP_MASK)
    }

    private fun View.onWin(inFn: (() -> Unit)? = null, outFn: (() -> Unit)? = null): View.OnAttachStateChangeListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) { if (inFn != null) { v.removeOnAttachStateChangeListener(this); inFn() } }
        override fun onViewDetachedFromWindow(v: View) { v.removeOnAttachStateChangeListener(this); outFn?.invoke() }
    }.also(::addOnAttachStateChangeListener)

    fun attachPopupMask(anchor: View?): () -> Unit {
        val host = (anchor?.rootView?.takeIf { it is ViewGroup } ?: anchor?.context?.findActivity<Activity>()?.window?.decorView) as? ViewGroup ?: return {}
        val scrim = View(host.context).apply { tag = TAG_POPUP_MASK; setBackgroundColor(maskColor()); isClickable = false; isFocusable = false }
        host.addView(scrim, FrameLayout.LayoutParams(-1, -1))
        var done = false; var l: View.OnAttachStateChangeListener? = null
        val clear = { if (!done) { done = true; l?.let { anchor?.removeOnAttachStateChangeListener(it) }; (scrim.parent as? ViewGroup)?.removeView(scrim) } }
        if (anchor != null && anchor !== host) l = anchor.onWin(outFn = clear)
        return clear
    }

    @Suppress("DEPRECATION")
    fun syncPopupBars(popup: PopupWindow?, anchor: View? = null) {
        val c = popup?.contentView ?: return
        val h = anchor?.rootView ?: c.context.findActivity<Activity>()?.window?.decorView ?: return
        fun sync() {
            val pr = c.rootView ?: return
            val f = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or if (Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
            pr.systemUiVisibility = (pr.systemUiVisibility and f.inv()) or (h.systemUiVisibility and f)
            if (Build.VERSION.SDK_INT >= 30) {
                val m = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                h.windowInsetsController?.systemBarsAppearance?.let { pr.windowInsetsController?.setSystemBarsAppearance(it and m, m) }
            }
        }
        sync()
        if (!c.isAttachedToWindow) c.onWin(inFn = ::sync)
    }

    fun applyPopupMask(popup: PopupWindow?, anchor: View? = null) {
        val c = popup?.contentView ?: return
        val clear = attachPopupMask(anchor ?: c.context.findActivity<Activity>()?.window?.decorView)
        syncPopupBars(popup, anchor)
        c.onWin(outFn = clear)
    }

    fun showPopupMenuWithMask(popupMenu: PopupMenu, anchor: View, onDismiss: (() -> Unit)? = null) {
        val clear = attachPopupMask(anchor)
        popupMenu.setOnDismissListener { clear(); onDismiss?.invoke() }
        popupMenu.show()
    }

    fun dialogCornerPx(rawPx: Int?, density: Float): Float =
        if (rawPx != null && rawPx > 0) rawPx.toFloat().coerceAtMost(RD_36 * density) else RD_DLG * density

    fun dialogCornerPx(context: Context, insets: WindowInsets? = null): Float =
        dialogCornerPx(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                maxOf(
                    insets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: 0,
                    insets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius ?: 0,
                )
            } else null,
            context.resources.displayMetrics.density,
        )

    @ColorInt fun clBg(context: Context) = context.color(android.R.attr.colorBackground, Color.WHITE)

    @ColorInt fun clCard(context: Context) = context.color(MaterialR.attr.colorSurface, Color.WHITE)

    @ColorInt fun clCard2(context: Context) = context.color(MaterialR.attr.colorSurfaceContainer, Color.WHITE)

    @ColorInt fun clCard3(context: Context) = context.color(MaterialR.attr.colorSurfaceContainerHigh, Color.WHITE)

    @ColorInt fun clDialog(context: Context) = context.color(R.attr.dialogBackground, clCard(context))

    @ColorInt fun clColBg(context: Context) = if (context.isNight()) 0xFF2E3332.toInt() else 0xFFE8ECEA.toInt()

    @ColorInt fun clColTx(context: Context) = if (context.isNight()) 0xFFD6DDDA.toInt() else 0xFF33413B.toInt()

    @ColorInt fun clPri(context: Context) = context.color(AppCompatR.attr.colorPrimary, 0xFF0B6B53.toInt())

    @ColorInt fun clPriSoft(context: Context) = context.color(MaterialR.attr.colorPrimaryContainer, 0xFFE2F0EC.toInt())

    @ColorInt fun clOnPriContainer(context: Context) = context.color(MaterialR.attr.colorOnPrimaryContainer, clPri(context))

    @ColorInt fun clTx(context: Context) = context.color(MaterialR.attr.colorOnSurface, 0xFF0F172A.toInt())

    @ColorInt fun clTx2(context: Context) = context.color(MaterialR.attr.colorOnSurfaceVariant, 0xFF475569.toInt())

    @ColorInt fun clLn(context: Context) = context.color(MaterialR.attr.colorOutlineVariant, 0xFFE2DED6.toInt())

    @ColorInt fun clErr(context: Context) = context.color(AppCompatR.attr.colorError, 0xFFDC2626.toInt())

    fun widgetStrokeWidthPx(context: Context): Int =
        context.attr(R.attr.widgetStrokeWidth)?.let { TypedValue.complexToDimensionPixelSize(it.data, context.resources.displayMetrics) } ?: 0

    @ColorInt fun widgetStrokeColor(context: Context) = context.color(R.attr.widgetStrokeColor, Color.TRANSPARENT)

    private fun View.px(dp: Int) = (dp * resources.displayMetrics.density + 0.5f).toInt()

    private fun View.once() = (getTag(R.id.share_style_search_bound) == true).also { if (!it) setTag(R.id.share_style_search_bound, true) }

    private fun metrics(tv: TextView, sample: CharSequence?): IntArray {
        val s = sample?.toString()?.ifEmpty { "搜" } ?: "搜"; val r = Rect(); tv.paint.getTextBounds(s, 0, s.length, r)
        val fm = tv.paint.fontMetricsInt; return intArrayOf(fm.ascent + fm.descent - r.top - r.bottom, fm.descent - fm.ascent, if (r.height() > 0) r.height() else (tv.textSize * 0.9f).toInt())
    }

    private fun padY(tv: TextView, dy: Int, maxP: Int): Int {
        val d = if (tv.height > 0) dy.coerceIn(-maxP, maxP) else dy; val pt = maxOf(d, 0); val pb = maxOf(-d, 0)
        if (tv.paddingTop != pt || tv.paddingBottom != pb) tv.setPaddingRelative(tv.paddingStart, pt, tv.paddingEnd, pb); return d
    }

    fun alignOpticalCenter(tv: TextView, sample: CharSequence? = tv.text, offY: Int = 0): Int = metrics(tv, sample).let { padY(tv, it[0] + offY * 2, (tv.height - it[1]).coerceAtLeast(0)) }

    fun applySearchCursor(tv: TextView, hRatio: Float = 1.16f, wDp: Int = 2, offY: Int = 0, color: Int = clPri(tv.context)) {
        if (tv !is EditText || Build.VERSION.SDK_INT < 29) return
        val ch = (tv.textSize * hRatio + 0.5f).toInt(); val cw = tv.px(wDp).coerceAtLeast(1)
        tv.textCursorDrawable = object : GradientDrawable() { override fun setBounds(l: Int, t: Int, r: Int, b: Int) { val y = (t + b - tv.paddingTop + tv.paddingBottom) / 2 + offY - ch / 2; val x = l.coerceAtLeast(0); super.setBounds(x, y, x + cw, y + ch) } }.apply { setColor(color); setSize(cw, ch) }
    }

    private val inkCache = android.util.LruCache<String, IntArray>(16)

    fun applySearchBar(tv: TextView, sample: CharSequence? = tv.hint ?: tv.text, tint: Int = clTx2(tv.context), padDp: Int = SP_8, iconRatio: Float = 1.38f, iconOffRatio: Float = 0.26f, iconOffY: Int = 0, textOffY: Int = 0, cursorRatio: Float = 1.16f, cursorWDp: Int = 2, cursorOffY: Int = 0, cursorColor: Int = clPri(tv.context), showIcon: Boolean = true): Unit = with(tv) {
        if (once()) return
        gravity = gravity and Gravity.VERTICAL_GRAVITY_MASK.inv() or Gravity.CENTER_VERTICAL
        includeFontPadding = false; setElegantTextHeight(false); if (Build.VERSION.SDK_INT >= 28) isFallbackLineSpacing = false
        applySearchCursor(this, cursorRatio, cursorWDp, cursorOffY, cursorColor)
        var cal = false
        var inkH = 0
        val icon = if (showIcon) { compoundDrawablePadding = px(padDp); context.getDrawable(R.drawable.ic_search_white)?.mutate()?.apply { setTint(tint); setCompoundDrawablesRelative(this, null, null, null) } } else null
        fun inkY(): IntArray? {
            val w = width; val h = height; if (w <= 0 || h <= 0) return null
            val key = "$h|${textSize.toRawBits()}|${this is EditText}|${text?.ifEmpty { hint } ?: sample}"
            inkCache.get(key)?.let { return it }
            val bg = background; val ba = bg?.alpha ?: 0; val et = this as? EditText; val cv = et?.isCursorVisible ?: false; val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
            return try {
                bg?.mutate()?.alpha = 0; icon?.alpha = 0; et?.isCursorVisible = false; draw(Canvas(bm))
                val rb = bm.rowBytes; val p = ByteArray(rb * h); bm.copyPixelsToBuffer(ByteBuffer.wrap(p))
                val f = p.indexOfFirst { it.toInt() and 0xFF > 47 }; if (f < 0) return null
                val t = f / rb; val b = p.indexOfLast { it.toInt() and 0xFF > 47 } / rb
                if (b - t + 1 >= textSize * 0.5f) intArrayOf(t + b, b - t + 1).also { inkCache.put(key, it) } else null
            } finally { bg?.alpha = ba; icon?.alpha = 255; et?.isCursorVisible = cv; bm.recycle() }
        }
        fun sync(retry: Boolean) {
            val ink = if (retry) inkY() else null; if (ink != null) { cal = true; inkH = ink[1] }; val m = metrics(this, text?.ifEmpty { hint } ?: sample); val cur = paddingTop - paddingBottom
            val refH = ink?.get(1) ?: inkH.takeIf { it > 0 } ?: m[1]
            val maxP = (if (this is EditText) (height - maxOf(m[1], (textSize * cursorRatio + 0.5f).toInt())) / 2 else height - refH).coerceAtLeast(0)
            val dy = padY(this, if (ink != null) (height - 1 + textOffY * 2 - ink[0]).let { if (it !in -1..1) cur + it else cur } else if (!retry && cal) cur else m[0] + textOffY * 2, maxP)
            icon?.let {
                val ic = if (iconRatio > 0f) ((ink?.get(1) ?: inkH.takeIf { it > 0 } ?: m[2]) * iconRatio + 0.5f).toInt().coerceAtLeast(1) else px(IC_16)
                val chg = ic != it.bounds.width(); val iy = Math.round(ic * iconOffRatio / 24f - (dy - ((height - dy - ic) and 1)) / 2f) + iconOffY; it.setBounds(0, iy, ic, ic + iy)
                if (chg) setCompoundDrawablesRelative(it, null, null, null)
            }
            invalidate()
            if (retry && dy != cur) post { requestLayout(); doOnNextLayout { sync(false) } }
            else if (!cal) { cal = true; var tw: TextWatcher? = null; tw = doAfterTextChanged { if (!it.isNullOrBlank()) { removeTextChangedListener(tw); post { sync(true) } } } }
        }
        fun bind() { if (width > 0 && height > 0) sync(true) else doOnNextLayout { bind() } }; bind()
    }

    fun alignSearchField(v: View, id: Int, textOffY: Int = 0, cursorRatio: Float = 1.16f, cursorWDp: Int = 2, cursorOffY: Int = 0) {
        v.findViewById<TextView>(id)?.apply {
            val lead = (parent as? ViewGroup)?.getChildAt(0)?.takeIf { it is ImageView && it.id < 0 }
            if (lead != null) { lead.visibility = View.GONE; if (paddingStart == 0) setPaddingRelative(px(PD_16), 0, paddingEnd, 0) }
            layoutParams?.height = -1; applySearchBar(this, padDp = SP_12, textOffY = textOffY, cursorRatio = cursorRatio, cursorWDp = cursorWDp, cursorOffY = cursorOffY, showIcon = lead != null)
        }
    }

    fun styleSearchView(sv: View, textSizeSp: Float = 14f, padDp: Int = SP_6, tint: Int = clTx2(sv.context), iconRatio: Float = 1.38f, iconOffRatio: Float = 0.26f, iconOffY: Int = 0, textOffY: Int = 0, cursorRatio: Float = 1.16f, cursorWDp: Int = 2, cursorOffY: Int = 0, cursorColor: Int = clPri(sv.context)) {
        fun f(id: Int) = sv.findViewById<View>(id)
        val src = f(Aid.search_src_text) as? TextView; val raw = (sv as? SearchView)?.queryHint ?: src?.hint?.toString()?.trimStart()
        if (sv.once()) { src?.hint = raw; return }
        sv.layoutParams?.height = -1; f(Aid.search_mag_icon)?.visibility = View.GONE
        for (id in intArrayOf(Aid.search_bar, Aid.search_edit_frame, Aid.search_plate)) f(id)?.apply { layoutParams?.height = -1; (layoutParams as? ViewGroup.MarginLayoutParams)?.setMargins(0, 0, 0, 0); background = null; setPadding(0, 0, 0, 0); (this as? LinearLayout)?.gravity = Gravity.CENTER_VERTICAL }
        src?.apply {
            layoutParams?.height = -1; minHeight = 0; background = null; setPaddingRelative(paddingStart, 0, paddingEnd, 0); textSize = textSizeSp; hint = raw
            if (tint != clTx2(context)) { setTextColor(tint); setHintTextColor((tint and 0xFFFFFF) or 0xB3000000.toInt()) }
            applySearchBar(this, raw, tint, padDp, iconRatio, iconOffRatio, iconOffY, textOffY, cursorRatio, cursorWDp, cursorOffY, cursorColor)
        }
        f(Aid.search_close_btn)?.apply { layoutParams?.height = -1; setPadding(paddingLeft, 0, paddingRight, 0) }
    }

    private fun Context.isNight() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private fun Context.attr(@AttrRes attr: Int): TypedValue? = TypedValue().takeIf { theme.resolveAttribute(attr, it, true) }

    @ColorInt
    private fun Context.color(
        @AttrRes attr: Int,
        @ColorInt fallback: Int,
    ): Int = attr(attr)?.let { if (it.resourceId != 0) ContextCompat.getColor(this, it.resourceId) else it.data } ?: fallback
}

// SPDX-License-Identifier: GPL-3.0-or-later
package com.ichi2.anki.noteeditor

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.*
import android.view.*
import android.widget.*
import android.widget.LinearLayout.LayoutParams as LP
import com.ichi2.anki.CommonString as CS
import com.ichi2.anki.common.android.R.drawable as CD
import com.ichi2.anki.common.style.ShareStyleTokens as S
import com.ichi2.anki.noteeditor.R.drawable as ND
import com.ichi2.anki.noteeditor.presentation.ToolbarLayoutMode as M
import com.ichi2.anki.noteeditor.presentation.label
import com.ichi2.anki.settings.enums.*
import com.ichi2.themes.Themes

internal class NoteEditorMenuPopup(
    private val c: Context,
    add: Boolean, copy: Boolean, copyOn: Boolean, cap: Boolean, pv: Boolean, pvOn: Boolean, sel: M,
    onAdd: () -> Unit, onCopy: () -> Unit, onFs: () -> Unit, onCap: () -> Unit, onPv: () -> Unit,
    private val onLay: (M) -> Unit,
) {
    private fun dp(v: Int) = (v * c.resources.displayMetrics.density + .5f).toInt()
    private fun lp(w: Int, h: Int, wt: Float = 0f, f: LP.() -> Unit = {}) = LP(w, h, wt).apply(f)
    private fun ll(o: Int = 0, f: LinearLayout.() -> Unit) = LinearLayout(c).apply { orientation = o; f() }
    private fun bg(f: Int, r: Int, st: Int = 0, sw: Int = 0) = GradientDrawable().apply { cornerRadius = r.toFloat(); setColor(f); if (sw > 0) setStroke(sw, st) }
    private val card = S.clCard(c); private val tx = S.clTx(c); private val tx2 = S.clTx2(c)
    private val pri = S.clPri(c); private val soft = S.clPriSoft(c); private val ln = S.clLn(c)
    private val eink = Themes.currentTheme == DayTheme.EINK || Themes.currentTheme == NightTheme.EINK
    val root = ll(1) { setPadding(0, dp(S.SP_8), 0, dp(S.SP_8)); background = bg(card, dp(S.SP_TITLE_20), ln, S.bd05Px(c)); elevation = dp(12).toFloat() }
    val popup = PopupWindow(root, dp(288), -2, true).apply { setBackgroundDrawable(ColorDrawable(0)); isOutsideTouchable = true; elevation = dp(12).toFloat() }

    init {
        if (add) row(CS.menu_add, true, null, onAdd)
        if (copy) row(CS.note_editor_copy_note, copyOn, null, onCopy)
        if (add || copy) div()
        row(CS.menu_font_size, true, null, onFs)
        row(CS.note_editor_capitalize, true, cap, onCap)
        if (pv) row(if (pvOn) CS.note_editor_hide_previewer else CS.note_editor_show_previewer, true, pvOn, onPv)
        div()
        root.addView(TextView(c).apply { setText(CS.note_editor_toolbar_layout); textSize = 16f; setTextColor(tx); setPadding(dp(20), dp(10), dp(20), dp(8)) })
        root.addView(ll { setPadding(dp(16), 0, dp(16), dp(12)); M.entries.forEachIndexed { i, m -> addView(card(m, m == sel), lp(0, -2, 1f) { if (i > 0) marginStart = dp(S.SP_8) }) } })
    }

    private fun div() = root.addView(View(c).apply { setBackgroundColor(ln) }, lp(-1, dp(1)) { marginStart = dp(20); marginEnd = dp(20); topMargin = dp(S.SP_6); bottomMargin = dp(S.SP_6) })

    private fun row(t: Int, en: Boolean, chk: Boolean?, act: () -> Unit) {
        val r = ll { gravity = 16; minimumHeight = dp(48); setPadding(dp(20), 0, dp(20), 0); isEnabled = en; alpha = if (en) 1f else .4f; if (en) setOnClickListener { dismiss(); act() } }
        r.addView(TextView(c).apply { setText(t); textSize = 16f; setTextColor(tx) }, lp(0, -2, 1f))
        if (chk != null) r.addView(TextView(c).apply { gravity = 17; text = if (chk) "✓" else ""; textSize = 13f; setTextColor(if (chk) card else 0); background = bg(if (chk) pri else 0, dp(6), if (chk) pri else ln, dp(2)) }, lp(dp(22), dp(22)))
        root.addView(r, lp(-1, -2))
    }

    private fun card(m: M, sel: Boolean) = ll(1) {
        val lb = c.getString(m.label())
        gravity = 1; setPadding(dp(4), dp(6), dp(4), dp(8)); background = bg(if (sel && !eink) soft else card, dp(14), if (sel) pri else 0, dp(2))
        isSelected = sel; contentDescription = lb
        addView(thumb(m), lp(-1, dp(56)))
        addView(TextView(c).apply { text = lb; textSize = 12f; gravity = 17; setTextColor(if (sel) pri else tx2); setTypeface(typeface, if (sel) Typeface.BOLD else Typeface.NORMAL) }, lp(-1, -2) { topMargin = dp(6) })
        setOnClickListener { dismiss(); onLay(m) }
    }

    private fun thumb(m: M) = ll(1) {
        setPadding(dp(6), dp(6), dp(6), dp(4)); background = bg(card, dp(8), ln, dp(1))
        repeat(if (m == M.HIDDEN) 4 else 2) { i -> addView(View(c).apply { background = bg(ln, dp(2)) }, lp(dp(if (i % 2 == 0) 36 else 24), dp(3)) { bottomMargin = dp(4) }) }
        if (m != M.HIDDEN) {
            addView(View(c), lp(-1, 0, 1f))
            val ic = intArrayOf(ND.ic_format_bold_black_24dp, ND.ic_format_italic_black_24dp, ND.ic_format_underlined_black_24dp, ND.ic_horizontal_rule_black_24dp, ND.ic_format_title_black_24dp, ND.ic_format_font_size_24dp, ND.ic_add_equation_black_24dp, ND.ic_add_toolbar_icon)
            if (m == M.SCROLL) addView(iRow(ic.copyOfRange(0, 3), CD.ic_baseline_chevron_right_24))
            else { addView(iRow(ic.copyOfRange(0, 4), null)); addView(iRow(ic.copyOfRange(4, 8), null)) }
        }
    }

    private fun iRow(ids: IntArray, tail: Int?) = ll {
        gravity = 16
        fun iv(r: Int, cl: Int) = ImageView(c).apply { setImageResource(r); imageTintList = ColorStateList.valueOf(cl); scaleType = ImageView.ScaleType.FIT_CENTER }
        ids.forEach { addView(iv(it, tx2), lp(0, dp(11), 1f)) }
        tail?.let { addView(iv(it, pri), lp(0, dp(11), 1f)) }
    }

    fun show(anchor: View) { popup.showAsDropDown(anchor, anchor.width - dp(288), dp(4)); S.applyPopupMask(popup) }
    fun dismiss() { if (popup.isShowing) popup.dismiss() }
}

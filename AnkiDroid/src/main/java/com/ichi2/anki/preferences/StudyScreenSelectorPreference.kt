// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.TextView
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.CHECKED_STATE_FALSE
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.CHECKED_STATE_TRUE
import androidx.core.view.isVisible
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.common.utils.dp
import com.google.android.material.R as MaterialR

class StudyScreenSelectorPreference : Preference {
    private var isNewDefault = false
    var onSetDefault: ((Boolean) -> Unit)? = null
    var onEnterNow: ((Boolean) -> Unit)? = null

    constructor(context: Context) : this(context, null)
    constructor(context: Context, attrs: AttributeSet?) : this(context, attrs, 0)
    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) : super(context, attrs, defStyleAttr) {
        layoutResource = R.layout.view_study_screen_selector
        isSelectable = false
        isPersistent = false
    }

    fun setNewDefault(useNew: Boolean) {
        if (isNewDefault == useNew) return
        isNewDefault = useNew
        notifyChanged()
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        bind(
            holder,
            R.id.study_screen_card_classic,
            CommonString.study_screen_classic_title,
            CommonString.study_screen_classic_summary,
            false,
        )
        bind(
            holder,
            R.id.study_screen_card_modern,
            CommonString.study_screen_modern_title,
            CommonString.study_screen_modern_summary,
            true,
        )
    }

    private fun bind(
        holder: PreferenceViewHolder,
        cardId: Int,
        titleRes: Int,
        summaryRes: Int,
        useNew: Boolean,
    ) {
        val card = holder.findViewById(cardId) as MaterialCardView
        val active = useNew == isNewDefault
        card.isSelected = active
        card.strokeWidth = (if (active) 2 else 1).dp.toPx(context)
        val strokeAttr = if (active) androidx.appcompat.R.attr.colorPrimary else MaterialR.attr.colorOutlineVariant
        val bgAttr = if (active) MaterialR.attr.colorSecondaryContainer else MaterialR.attr.colorSurfaceContainerLow
        card.strokeColor = MaterialColors.getColor(card, strokeAttr, 0)
        card.setCardBackgroundColor(MaterialColors.getColor(card, bgAttr, 0))
        card.findViewById<TextView>(R.id.card_title).setText(titleRes)
        card.findViewById<TextView>(R.id.card_desc).setText(summaryRes)
        card.findViewById<View>(R.id.card_badge).isVisible = active
        card.findViewById<View>(R.id.card_btn_default).apply {
            isVisible = !active
            setOnClickListener { onSetDefault?.invoke(useNew) }
        }
        card.findViewById<View>(R.id.card_btn_enter).setOnClickListener { onEnterNow?.invoke(useNew) }
        ViewCompat.setAccessibilityDelegate(card, cardA11yDelegate)
    }

    companion object {
        private val cardA11yDelegate =
            object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(
                    host: View,
                    info: AccessibilityNodeInfoCompat,
                ) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.isCheckable = true
                    info.setChecked(if (host.isSelected) CHECKED_STATE_TRUE else CHECKED_STATE_FALSE)
                }
            }
    }
}

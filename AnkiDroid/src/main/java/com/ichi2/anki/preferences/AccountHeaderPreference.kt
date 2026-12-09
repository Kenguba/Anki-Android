// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.anki.ui.topbar.MyTopAppBarTokens

/**
 * Top sync-account identity card rendered at the top of the Settings home screen.
 * Intentionally declares no `android:key` so it does not pollute PreferencesAnalyticsTest.
 */
class AccountHeaderPreference @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : Preference(context, attrs) {
    init {
        layoutResource = R.layout.preference_account_header_card
        isPersistent = false
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val container = holder.itemView
        val avatarBg = holder.findViewById(R.id.account_avatar_bg)
        val avatarIcon = holder.findViewById(R.id.account_avatar_icon) as ImageView
        val titleView = holder.findViewById(R.id.account_card_title) as TextView
        val subtitleView = holder.findViewById(R.id.account_card_subtitle) as TextView
        val badgeView = holder.findViewById(R.id.account_card_badge) as TextView

        val strokeWidthPx = ShareStyleTokens.widgetStrokeWidthPx(context)
        val strokeColor = ShareStyleTokens.widgetStrokeColor(context)
        container.background =
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = ShareStyleTokens.RD_28.dp.toPx(context).toFloat()
                setColor(MyTopAppBarTokens.cardSurface(context))
                if (strokeWidthPx > 0) setStroke(strokeWidthPx, strokeColor)
            }
        avatarBg.background =
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(MyTopAppBarTokens.accentContainer(context))
            }
        avatarIcon.imageTintList = ColorStateList.valueOf(MyTopAppBarTokens.onAccentContainer(context))
        titleView.setTextColor(MyTopAppBarTokens.inkPrimary(context))
        subtitleView.setTextColor(MyTopAppBarTokens.inkSecondary(context))

        val username = Prefs.username
        if (!username.isNullOrBlank()) {
            titleView.text = username
            subtitleView.text =
                if (Prefs.isCustomSyncEnabled && !Prefs.customSyncUri.isNullOrBlank()) {
                    Prefs.customSyncUri
                } else {
                    with(context) { TR.sentenceCase.ankiWebAccount }
                }
            badgeView.isVisible = false
        } else {
            titleView.text = with(context) { TR.sentenceCase.ankiWebAccount }
            subtitleView.text = context.getString(CommonString.sync_account_summ_logged_out)
            badgeView.text = with(context) { TR.sentenceCase.logIn }
            badgeView.setTextColor(MyTopAppBarTokens.onAccentContainer(context))
            badgeView.background =
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = ShareStyleTokens.RD_FULL.dp.toPx(context).toFloat()
                    setColor(MyTopAppBarTokens.accentContainer(context))
                }
            badgeView.isVisible = true
        }
    }
}

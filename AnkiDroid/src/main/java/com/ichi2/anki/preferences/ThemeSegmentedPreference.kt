// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import com.google.android.material.color.MaterialColors
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.common.utils.android.systemIsInNightMode
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.AppTheme
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.settings.enums.NightTheme

/**
 * Unified 3-in-1 segmented theme selector (Day / Night / Follow System) with an inline
 * 32dp Day/Night variant pill strip inside the same card.
 *
 * Intentionally declares no `android:key` so the three invisible `ListPreference`s remain the
 * single source of truth for `PrefsRobolectricTest` and `PreferencesAnalyticsTest`.
 */
class ThemeSegmentedPreference
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : Preference(context, attrs) {
        var onAppThemeSelected: ((AppTheme) -> Unit)? = null
        var onDayThemeSelected: ((DayTheme) -> Unit)? = null
        var onNightThemeSelected: ((NightTheme) -> Unit)? = null

        init {
            layoutResource = R.layout.preference_theme_segmented
            isSelectable = false
            isPersistent = false
        }

        fun refresh() {
            notifyChanged()
        }

        override fun onBindViewHolder(holder: PreferenceViewHolder) {
            super.onBindViewHolder(holder)
            val root = holder.itemView

            val currentAppTheme = Prefs.appTheme
            val effectiveNightMode =
                currentAppTheme == AppTheme.NIGHT ||
                    (currentAppTheme == AppTheme.FOLLOW_SYSTEM && systemIsInNightMode(context))

            val activeSegmentFg =
                MaterialColors.getColor(
                    root,
                    com.google.android.material.R.attr.colorOnPrimaryContainer,
                )
            val inactiveSegmentFg =
                MaterialColors.getColor(
                    root,
                    com.google.android.material.R.attr.colorOnSurfaceVariant,
                )

            bindSegment(
                container = root.findViewById(R.id.segment_day),
                icon = root.findViewById(R.id.segment_day_icon),
                label = root.findViewById(R.id.segment_day_label),
                selected = currentAppTheme == AppTheme.DAY,
                activeFg = activeSegmentFg,
                inactiveFg = inactiveSegmentFg,
            ) {
                onAppThemeSelected?.invoke(AppTheme.DAY)
            }

            bindSegment(
                container = root.findViewById(R.id.segment_night),
                icon = root.findViewById(R.id.segment_night_icon),
                label = root.findViewById(R.id.segment_night_label),
                selected = currentAppTheme == AppTheme.NIGHT,
                activeFg = activeSegmentFg,
                inactiveFg = inactiveSegmentFg,
            ) {
                onAppThemeSelected?.invoke(AppTheme.NIGHT)
            }

            val autoSegment = root.findViewById<View>(R.id.segment_auto)
            val supportsFollowSystem = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            autoSegment.isVisible = supportsFollowSystem
            if (supportsFollowSystem) {
                bindSegment(
                    container = autoSegment,
                    icon = root.findViewById(R.id.segment_auto_icon),
                    label = root.findViewById(R.id.segment_auto_label),
                    selected = currentAppTheme == AppTheme.FOLLOW_SYSTEM,
                    activeFg = activeSegmentFg,
                    inactiveFg = inactiveSegmentFg,
                ) {
                    onAppThemeSelected?.invoke(AppTheme.FOLLOW_SYSTEM)
                }
            }

            val variantLabel = root.findViewById<TextView>(R.id.theme_variant_label)
            val pills =
                listOf<TextView>(
                    root.findViewById(R.id.variant_pill_0),
                    root.findViewById(R.id.variant_pill_1),
                    root.findViewById(R.id.variant_pill_2),
                )
            val activeVariantFg =
                MaterialColors.getColor(
                    root,
                    com.google.android.material.R.attr.colorOnSecondaryContainer,
                )

            if (effectiveNightMode) {
                variantLabel.setText(CommonString.night_theme)
                val labels = context.resources.getStringArray(R.array.night_theme_labels)
                val variants = listOf(NightTheme.BLACK, NightTheme.DARK, NightTheme.EINK)
                val selectedVariant = Prefs.nightTheme
                pills.forEachIndexed { idx, pill ->
                    val variant = variants[idx]
                    bindVariantPill(
                        pill = pill,
                        text = labels.getOrElse(idx) { variant.name },
                        selected = selectedVariant == variant,
                        activeFg = activeVariantFg,
                        inactiveFg = inactiveSegmentFg,
                    ) {
                        onNightThemeSelected?.invoke(variant)
                    }
                }
            } else {
                variantLabel.setText(CommonString.day_theme)
                val labels = context.resources.getStringArray(R.array.day_theme_labels)
                val variants = listOf(DayTheme.LIGHT, DayTheme.PLAIN, DayTheme.EINK)
                val selectedVariant = Prefs.dayTheme
                pills.forEachIndexed { idx, pill ->
                    val variant = variants[idx]
                    bindVariantPill(
                        pill = pill,
                        text = labels.getOrElse(idx) { variant.name },
                        selected = selectedVariant == variant,
                        activeFg = activeVariantFg,
                        inactiveFg = inactiveSegmentFg,
                    ) {
                        onDayThemeSelected?.invoke(variant)
                    }
                }
            }
        }

        private fun bindSegment(
            container: View,
            icon: ImageView,
            label: TextView,
            selected: Boolean,
            activeFg: Int,
            inactiveFg: Int,
            onClick: () -> Unit,
        ) {
            container.isSelected = selected
            container.setBackgroundResource(if (selected) R.drawable.bg_theme_pill_selected else 0)
            val fg = if (selected) activeFg else inactiveFg
            icon.imageTintList = ColorStateList.valueOf(fg)
            label.setTextColor(fg)
            label.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
            container.setOnClickListener { onClick() }
        }

        private fun bindVariantPill(
            pill: TextView,
            text: String,
            selected: Boolean,
            activeFg: Int,
            inactiveFg: Int,
            onClick: () -> Unit,
        ) {
            pill.text = text
            pill.isSelected = selected
            pill.setBackgroundResource(
                if (selected) R.drawable.bg_theme_variant_selected else R.drawable.bg_theme_variant_unselected,
            )
            pill.setTextColor(if (selected) activeFg else inactiveFg)
            pill.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
            pill.setOnClickListener { onClick() }
        }
    }

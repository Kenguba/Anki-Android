// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.drawer

import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.ichi2.anki.R

enum class TouchZonePage(
    val key: String,
    @StringRes val labelResId: Int,
) {
    DECK_PICKER("deck_picker", R.string.tz_p_decks),
    REVIEWER("reviewer", R.string.tz_p_rev),
    CARD_BROWSER("card_browser", R.string.tz_p_brow),
}

interface TouchZoneStorage {
    var edgePercent: Int
    var edgeSensitivity: Int
    var edgeDamping: Float
    var edgeStiffness: Float

    fun pageRatio(page: TouchZonePage): Int?

    fun setPageRatio(page: TouchZonePage, percent: Int)

    fun clearPageRatio(page: TouchZonePage)

    fun effectivePercent(page: TouchZonePage?): Int = page?.let(::pageRatio) ?: edgePercent
}

object TouchZoneConfig {
    const val DEFAULT_ZONE_PERCENT = 30
    const val DEFAULT_SENSITIVITY = 100
    const val DEFAULT_DAMPING = 0.88f
    const val DEFAULT_STIFFNESS = 14.0f
    const val ACCENT_BLUE = 0xFF006BFF.toInt()
    const val PREDICTIVE_BACK_GUARD_PX = 16f
    const val SETTLE_VELOCITY_FACTOR = 0.2f
    const val OPEN_INITIAL_VELOCITY = 100f
    const val RELEASE_VELOCITY_FACTOR = 0.45f
    const val MAX_RELEASE_VELOCITY_PX = 2000f
    const val PREF_GLOBAL_PERCENT = "edgeTouchRatioPercent"
    const val PREF_SENSITIVITY = "edgeTouchSensitivity"
    const val PREF_DAMPING = "edgeTouchDampingRatio"
    const val PREF_STIFFNESS = "edgeTouchStiffness"
    const val PREF_PAGE_OVERRIDES = "edgeTouchPageRatioOverrides"
    const val PREF_NAV_MODE = "navigationDrawerMode"
    const val PREF_NAV_RATIOS = "navigationDrawerRatios"
    const val PREF_OV_PRESET = "overlayPreset"
    const val PREF_OV_SCALE = "overlaySinkScale"
    const val PREF_OV_MASK = "overlayMaskAlpha"
    const val P_SHALLOW = "shallow"
    const val P_DEEP = "deep"
    val SHALLOW = OverlayCfg(P_SHALLOW, .02f, .30f, 90)
    val DEEP = OverlayCfg(P_DEEP, .14f, .30f, 94)
    val PLAIN = OverlayCfg("custom", 0f, .25f, 90)
    data class OverlayCfg(val overlayPreset: String, val overlayScale: Float, val overlayMask: Float, val ratio: Int = 90)
    fun preset(p: String?) = if (p == P_DEEP) DEEP else SHALLOW
    fun clampScale(v: Float, d: Float = SHALLOW.overlayScale) = if (v.isFinite()) v.coerceIn(0f, .25f) else d
    fun clampMask(v: Float, d: Float = SHALLOW.overlayMask) = if (v.isFinite()) v.coerceIn(0f, .70f) else d
    fun clampPercent(v: Int) = v.coerceIn(0, 100)

    fun clampSensitivity(v: Int) = v.coerceIn(0, 100)

    fun clampDamping(v: Float) = if (v.isFinite()) v.coerceIn(0.2f, 1.2f) else DEFAULT_DAMPING

    fun clampStiffness(v: Float) = if (v.isFinite()) v.coerceIn(3.0f, 14.0f) else DEFAULT_STIFFNESS

    fun positionThresholdFraction(s: Int) =
        clampSensitivity(s).let { if (it <= 50) 0.5f - 0.0088f * it else 0.06f - 0.0006f * (it - 50) }

    fun velocityThresholdDp(s: Int) =
        clampSensitivity(s).let { if (it <= 50) 500f - 8.8f * it else 60f - 0.6f * (it - 50) }

    fun pagePrefKey(p: TouchZonePage) = "edgeTouchPageRatioOverrides_${p.key}"

}

class PrefsTouchZoneStorage(
    private val prefs: SharedPreferences,
) : TouchZoneStorage {
    private val cfg = TouchZoneConfig

    override var edgePercent: Int
        get() = cfg.clampPercent(prefs.getInt(cfg.PREF_GLOBAL_PERCENT, cfg.DEFAULT_ZONE_PERCENT))
        set(v) = prefs.edit { putInt(cfg.PREF_GLOBAL_PERCENT, cfg.clampPercent(v)) }

    override var edgeSensitivity: Int
        get() = cfg.clampSensitivity(prefs.getInt(cfg.PREF_SENSITIVITY, cfg.DEFAULT_SENSITIVITY))
        set(v) = prefs.edit { putInt(cfg.PREF_SENSITIVITY, cfg.clampSensitivity(v)) }

    override var edgeDamping: Float
        get() = cfg.clampDamping(prefs.getFloat(cfg.PREF_DAMPING, cfg.DEFAULT_DAMPING))
        set(v) = prefs.edit { putFloat(cfg.PREF_DAMPING, cfg.clampDamping(v)) }

    override var edgeStiffness: Float
        get() = cfg.clampStiffness(prefs.getFloat(cfg.PREF_STIFFNESS, cfg.DEFAULT_STIFFNESS))
        set(v) = prefs.edit { putFloat(cfg.PREF_STIFFNESS, cfg.clampStiffness(v)) }

    override fun pageRatio(page: TouchZonePage): Int? =
        cfg.pagePrefKey(page).let { k -> if (prefs.contains(k)) cfg.clampPercent(prefs.getInt(k, edgePercent)) else null }

    override fun setPageRatio(page: TouchZonePage, percent: Int) =
        prefs.edit { putInt(cfg.pagePrefKey(page), cfg.clampPercent(percent)) }

    override fun clearPageRatio(page: TouchZonePage) =
        prefs.edit { remove(cfg.pagePrefKey(page)) }
}

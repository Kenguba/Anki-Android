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
    var globalPercent: Int
    var sensitivity: Int
    var damping: Float
    var stiffness: Float

    fun pageOverride(page: TouchZonePage): Int?

    fun setPageOverride(page: TouchZonePage, percent: Int)

    fun clearPageOverride(page: TouchZonePage)

    fun effectivePercent(page: TouchZonePage?): Int = page?.let(::pageOverride) ?: globalPercent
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
    data class OverlayCfg(val preset: String, val scale: Float, val mask: Float, val ratio: Int = 90)
    fun preset(p: String?) = if (p == P_DEEP) DEEP else SHALLOW
    fun clampScale(v: Float, d: Float = SHALLOW.scale) = if (v.isFinite()) v.coerceIn(0f, .25f) else d
    fun clampMask(v: Float, d: Float = SHALLOW.mask) = if (v.isFinite()) v.coerceIn(0f, .70f) else d
    fun clampPercent(v: Int) = v.coerceIn(0, 100)

    fun clampSensitivity(v: Int) = v.coerceIn(0, 100)

    fun clampDamping(v: Float) = if (v.isFinite()) v.coerceIn(0.2f, 1.2f) else DEFAULT_DAMPING

    fun clampStiffness(v: Float) = if (v.isFinite()) v.coerceIn(3.0f, 14.0f) else DEFAULT_STIFFNESS

    fun positionThresholdFraction(s: Int) =
        clampSensitivity(s).let { if (it <= 50) 0.5f - 0.0088f * it else 0.06f - 0.0006f * (it - 50) }

    fun velocityThresholdDp(s: Int) =
        clampSensitivity(s).let { if (it <= 50) 500f - 8.8f * it else 60f - 0.6f * (it - 50) }

    fun pagePrefKey(p: TouchZonePage) = "edgeTouchPageRatioOverrides_${p.key}"

    fun toExportMap(st: TouchZoneStorage, navMode: String? = null, navRatios: Map<String, Int>? = null, ov: OverlayCfg? = null): Map<String, Any> =
        linkedMapOf<String, Any>(PREF_GLOBAL_PERCENT to clampPercent(st.globalPercent), PREF_SENSITIVITY to clampSensitivity(st.sensitivity), PREF_DAMPING to clampDamping(st.damping), PREF_STIFFNESS to clampStiffness(st.stiffness), PREF_PAGE_OVERRIDES to buildMap { TouchZonePage.entries.forEach { p -> st.pageOverride(p)?.let { put(p.key, clampPercent(it)) } } }).apply {
            navMode?.let { put(PREF_NAV_MODE, it) }; navRatios?.let { put(PREF_NAV_RATIOS, it) }
            ov?.let { put(PREF_OV_PRESET, it.preset); put(PREF_OV_SCALE, clampScale(it.scale)); put(PREF_OV_MASK, clampMask(it.mask)) }
        }

    fun applyImportMap(st: TouchZoneStorage, data: Map<String, Any?>, onNav: ((String?, Map<String, Int>, OverlayCfg?) -> Unit)? = null) {
        val ui = (data["ui"] as? Map<*, *>) ?: data
        (ui[PREF_GLOBAL_PERCENT] as? Number)?.let { st.globalPercent = clampPercent(it.toInt()) }
        (ui[PREF_SENSITIVITY] as? Number)?.let { st.sensitivity = clampSensitivity(it.toInt()) }
        (ui[PREF_DAMPING] as? Number)?.let { st.damping = clampDamping(it.toFloat()) }
        (ui[PREF_STIFFNESS] as? Number)?.let { st.stiffness = clampStiffness(it.toFloat()) }
        (((data["pages"] as? Map<*, *>)?.get(PREF_PAGE_OVERRIDES) ?: ui[PREF_PAGE_OVERRIDES]) as? Map<*, *>)?.let { pg ->
            TouchZonePage.entries.forEach { p -> (pg[p.key] as? Number)?.let { st.setPageOverride(p, clampPercent(it.toInt())) } ?: st.clearPageOverride(p) }
        }
        onNav?.let { cb ->
            val m = (ui[PREF_NAV_MODE] ?: ui["drawer_mode"])?.toString()?.let { when (it) { "0", "push" -> "push"; "1", "overlay" -> "overlay"; else -> "full_page" } }
            val r = linkedMapOf<String, Int>()
            (ui[PREF_NAV_RATIOS] as? Map<*, *>)?.forEach { (k, v) -> (v as? Number)?.let { r[k.toString()] = it.toInt().coerceIn(1, 100) } }
            listOf("full_page" to "FullPage", "overlay" to "Overlay", "push" to "Push").forEach { (k, n) -> if (k !in r) (ui["navigationDrawer${n}RatioPercent"] as? Number)?.let { r[k] = it.toInt().coerceIn(1, 100) } }
            val s = (ui[PREF_OV_SCALE] as? Number)?.toFloat(); val a = (ui[PREF_OV_MASK] as? Number)?.toFloat()
            cb(m, r, if (s != null || a != null) preset(ui[PREF_OV_PRESET]?.toString()).let { p -> OverlayCfg(p.preset, clampScale(s ?: p.scale, p.scale), clampMask(a ?: p.mask, p.mask)) } else null)
        }
    }
}

class PrefsTouchZoneStorage(
    private val prefs: SharedPreferences,
) : TouchZoneStorage {
    private val cfg = TouchZoneConfig

    override var globalPercent: Int
        get() = cfg.clampPercent(prefs.getInt(cfg.PREF_GLOBAL_PERCENT, cfg.DEFAULT_ZONE_PERCENT))
        set(v) = prefs.edit { putInt(cfg.PREF_GLOBAL_PERCENT, cfg.clampPercent(v)) }

    override var sensitivity: Int
        get() = cfg.clampSensitivity(prefs.getInt(cfg.PREF_SENSITIVITY, cfg.DEFAULT_SENSITIVITY))
        set(v) = prefs.edit { putInt(cfg.PREF_SENSITIVITY, cfg.clampSensitivity(v)) }

    override var damping: Float
        get() = cfg.clampDamping(prefs.getFloat(cfg.PREF_DAMPING, cfg.DEFAULT_DAMPING))
        set(v) = prefs.edit { putFloat(cfg.PREF_DAMPING, cfg.clampDamping(v)) }

    override var stiffness: Float
        get() = cfg.clampStiffness(prefs.getFloat(cfg.PREF_STIFFNESS, cfg.DEFAULT_STIFFNESS))
        set(v) = prefs.edit { putFloat(cfg.PREF_STIFFNESS, cfg.clampStiffness(v)) }

    override fun pageOverride(page: TouchZonePage): Int? =
        cfg.pagePrefKey(page).let { k -> if (prefs.contains(k)) cfg.clampPercent(prefs.getInt(k, globalPercent)) else null }

    override fun setPageOverride(page: TouchZonePage, percent: Int) =
        prefs.edit { putInt(cfg.pagePrefKey(page), cfg.clampPercent(percent)) }

    override fun clearPageOverride(page: TouchZonePage) =
        prefs.edit { remove(cfg.pagePrefKey(page)) }
}

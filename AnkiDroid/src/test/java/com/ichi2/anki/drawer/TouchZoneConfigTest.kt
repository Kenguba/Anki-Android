// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.drawer

import org.junit.Assert.assertEquals
import kotlin.test.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for CF-PAGE-02 TouchZoneConfig, sensitivity mapping,
 * zero-zone behavior, clamping, x-sl-pages overrides, and import/export.
 */
class TouchZoneConfigTest {
    private class MemoryTouchZoneStorage : TouchZoneStorage {
        private var global = TouchZoneConfig.DEFAULT_ZONE_PERCENT
        private var sens = TouchZoneConfig.DEFAULT_SENSITIVITY
        private var damp = TouchZoneConfig.DEFAULT_DAMPING
        private var stiff = TouchZoneConfig.DEFAULT_STIFFNESS
        private val overrides = mutableMapOf<TouchZonePage, Int>()

        override var globalPercent: Int
            get() = global
            set(value) {
                global = TouchZoneConfig.clampPercent(value)
            }

        override var sensitivity: Int
            get() = sens
            set(value) {
                sens = TouchZoneConfig.clampSensitivity(value)
            }

        override var damping: Float
            get() = damp
            set(value) {
                damp = TouchZoneConfig.clampDamping(value)
            }

        override var stiffness: Float
            get() = stiff
            set(value) {
                stiff = TouchZoneConfig.clampStiffness(value)
            }

        override fun pageOverride(page: TouchZonePage): Int? = overrides[page]

        override fun setPageOverride(
            page: TouchZonePage,
            percent: Int,
        ) {
            overrides[page] = TouchZoneConfig.clampPercent(percent)
        }

        override fun clearPageOverride(page: TouchZonePage) {
            overrides.remove(page)
        }
    }

    @Test
    fun `locked CF-PAGE-02 defaults and constants match specification`() {
        assertEquals(30, TouchZoneConfig.DEFAULT_ZONE_PERCENT)
        assertEquals(100, TouchZoneConfig.DEFAULT_SENSITIVITY)
        assertEquals(0.88f, TouchZoneConfig.DEFAULT_DAMPING, 0.0001f)
        assertEquals(14.0f, TouchZoneConfig.DEFAULT_STIFFNESS, 0.0001f)
        assertEquals(0xFF006BFF.toInt(), TouchZoneConfig.ACCENT_BLUE)
        assertEquals(16f, TouchZoneConfig.PREDICTIVE_BACK_GUARD_PX, 0.0001f)
        assertEquals(100f, TouchZoneConfig.OPEN_INITIAL_VELOCITY, 0.0001f)
        assertEquals(0.45f, TouchZoneConfig.RELEASE_VELOCITY_FACTOR, 0.0001f)
        assertEquals(2000f, TouchZoneConfig.MAX_RELEASE_VELOCITY_PX, 0.0001f)
        assertEquals(
            listOf("deck_picker", "reviewer", "card_browser"),
            TouchZonePage.entries.map { it.key },
        )
    }

    @Test
    fun `sensitivity mapping matches 50 standard, 100 halved, 0 dullest`() {
        assertEquals(0.06f, TouchZoneConfig.positionThresholdFraction(50), 0.0001f)
        assertEquals(60f, TouchZoneConfig.velocityThresholdDp(50), 0.01f)

        assertEquals(0.03f, TouchZoneConfig.positionThresholdFraction(100), 0.0001f)
        assertEquals(30f, TouchZoneConfig.velocityThresholdDp(100), 0.01f)

        assertEquals(0.5f, TouchZoneConfig.positionThresholdFraction(0), 0.0001f)
        assertEquals(500f, TouchZoneConfig.velocityThresholdDp(0), 0.01f)

        var prevPos = Float.MAX_VALUE
        var prevVel = Float.MAX_VALUE
        for (s in 0..100 step 10) {
            val pos = TouchZoneConfig.positionThresholdFraction(s)
            val vel = TouchZoneConfig.velocityThresholdDp(s)
            assertTrue("Position threshold decreases with sensitivity", pos < prevPos)
            assertTrue("Velocity threshold decreases with sensitivity", vel < prevVel)
            prevPos = pos
            prevVel = vel
        }
    }

    @Test
    fun `clamping handles out-of-range and non-finite inputs`() {
        assertEquals(0, TouchZoneConfig.clampPercent(-25))
        assertEquals(100, TouchZoneConfig.clampPercent(180))
        assertEquals(0, TouchZoneConfig.clampSensitivity(-1))
        assertEquals(100, TouchZoneConfig.clampSensitivity(999))
        assertEquals(0.2f, TouchZoneConfig.clampDamping(-5f), 0.0001f)
        assertEquals(1.2f, TouchZoneConfig.clampDamping(9f), 0.0001f)
        assertEquals(0.75f, TouchZoneConfig.clampDamping(Float.NaN), 0.0001f)
        assertEquals(0.75f, TouchZoneConfig.clampDamping(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(3.0f, TouchZoneConfig.clampStiffness(0.1f), 0.0001f)
        assertEquals(14.0f, TouchZoneConfig.clampStiffness(99f), 0.0001f)
        assertEquals(14.0f, TouchZoneConfig.clampStiffness(Float.NaN), 0.0001f)
    }

    @Test
    fun `per-page overrides support zero-zone and follow-global reset`() {
        val storage = MemoryTouchZoneStorage()
        assertEquals(30, storage.effectivePercent(TouchZonePage.DECK_PICKER))
        assertEquals(30, storage.effectivePercent(null))

        storage.setPageOverride(TouchZonePage.REVIEWER, 0)
        assertEquals(0, storage.pageOverride(TouchZonePage.REVIEWER))
        assertEquals(0, storage.effectivePercent(TouchZonePage.REVIEWER))
        assertEquals(30, storage.effectivePercent(TouchZonePage.DECK_PICKER))

        storage.clearPageOverride(TouchZonePage.REVIEWER)
        assertNull(storage.pageOverride(TouchZonePage.REVIEWER))
        assertEquals(30, storage.effectivePercent(TouchZonePage.REVIEWER))
    }

    @Test
    fun `export and import round-trip clamps invalid values safely`() {
        val src = MemoryTouchZoneStorage()
        src.globalPercent = 42
        src.sensitivity = 75
        src.damping = 0.95f
        src.stiffness = 8.5f
        src.setPageOverride(TouchZonePage.CARD_BROWSER, 0)

        val exported = TouchZoneConfig.toExportMap(src)
        val dst = MemoryTouchZoneStorage()
        TouchZoneConfig.applyImportMap(dst, exported)
        assertEquals(42, dst.globalPercent)
        assertEquals(75, dst.sensitivity)
        assertEquals(0.95f, dst.damping, 0.0001f)
        assertEquals(8.5f, dst.stiffness, 0.0001f)
        assertEquals(0, dst.pageOverride(TouchZonePage.CARD_BROWSER))
        assertNull(dst.pageOverride(TouchZonePage.DECK_PICKER))

        TouchZoneConfig.applyImportMap(
            dst,
            mapOf(
                TouchZoneConfig.PREF_GLOBAL_PERCENT to 250,
                TouchZoneConfig.PREF_SENSITIVITY to -20,
                TouchZoneConfig.PREF_DAMPING to 9.9f,
                TouchZoneConfig.PREF_STIFFNESS to 1.0f,
                TouchZoneConfig.PREF_PAGE_OVERRIDES to mapOf("reviewer" to -5),
            ),
        )
        assertEquals(100, dst.globalPercent)
        assertEquals(0, dst.sensitivity)
        assertEquals(1.2f, dst.damping, 0.0001f)
        assertEquals(3.0f, dst.stiffness, 0.0001f)
        assertEquals(0, dst.pageOverride(TouchZonePage.REVIEWER))
        assertNull(dst.pageOverride(TouchZonePage.CARD_BROWSER))
    }
}

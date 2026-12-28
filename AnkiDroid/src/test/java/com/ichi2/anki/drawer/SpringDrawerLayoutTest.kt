// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.drawer

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.core.view.GravityCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.setIntroductionSlidesShown
import com.ichi2.anki.settings.enums.DrawerMode
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.closeTo
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.greaterThan
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.instanceOf
import org.hamcrest.Matchers.lessThan
import org.hamcrest.Matchers.nullValue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class SpringDrawerLayoutTest : RobolectricTest() {
    private fun createHost(
        mode: DrawerMode = DrawerMode.OVERLAY,
        widthPx: Int = 400,
        heightPx: Int = 800,
        ratioPercent: Int = 90,
        rtl: Boolean = false,
    ): Triple<SpringDrawerLayout, View, View> {
        val host = SpringDrawerLayout(targetContext)
        host.layoutDirection = if (rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        val content = View(targetContext)
        val drawer = View(targetContext)
        val drawerW = widthPx * ratioPercent / 100
        host.addView(content, FrameLayout.LayoutParams(widthPx, heightPx))
        host.addView(drawer, FrameLayout.LayoutParams(drawerW, heightPx, Gravity.START))
        host.bindDrawer(drawer, modeProvider = { mode }, onViewportChanged = {})
        host.animationEnabled = false
        host.configureDrawer(drawerW, ratioPercent)
        host.measure(
            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
        )
        host.layout(0, 0, widthPx, heightPx)
        return Triple(host, content, drawer)
    }

    @Test
    fun `open and close snap toggles visibility, callbacks, and TalkBack hiding`() {
        val (host, content, drawer) = createHost(mode = DrawerMode.OVERLAY)
        var opened = 0
        var closed = 0
        host.drawerListener =
            object : SpringDrawerLayout.DrawerListener {
                override fun onDrawerSlide(
                    drawerView: View,
                    slideOffset: Float,
                ) {}

                override fun onDrawerOpened(drawerView: View) {
                    opened++
                }

                override fun onDrawerClosed(drawerView: View) {
                    closed++
                }
            }
        host.openDrawer(GravityCompat.START, false)
        assertThat(host.isDrawerOpen, equalTo(true))
        assertThat(drawer.isInvisible, equalTo(false))
        assertThat(host.getChildAt(1).isVisible, equalTo(false))
        assertThat(host.getChildAt(2).isVisible, equalTo(true))
        assertThat(host.getChildAt(3).isVisible, equalTo(false))
        assertThat(drawer.elevation, equalTo(0f))
        assertThat(content.importantForAccessibility, equalTo(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS))
        assertThat(opened, equalTo(1))

        host.getChildAt(2).performClick()
        assertThat(host.isDrawerOpen, equalTo(false))
        assertThat(drawer.isInvisible, equalTo(true))
        assertThat(content.importantForAccessibility, equalTo(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO))
        assertThat(closed, equalTo(1))
    }

    @Test
    fun `push mode tucks drawer behind zero-elevation content with pure translation`() {
        val (host, content, drawer) = createHost(mode = DrawerMode.PUSH, ratioPercent = 90)
        val dim = 0xFFF4F5F9.toInt()
        host.configureTheme(dim, Color.WHITE, 0xFF0077CC.toInt(), Color.BLACK, isNight = false, isEink = false)
        assertThat(host.background, nullValue())

        host.applyProgress(0.5f, notify = false)
        assertThat((host.background as ColorDrawable).color, equalTo(Color.WHITE))
        assertThat(content.background, instanceOf(GradientDrawable::class.java))
        assertThat(content.elevation, equalTo(0f))
        assertThat(drawer.elevation, equalTo(0f))
        assertThat(drawer.translationZ, equalTo(-1f))
        assertThat(content.scaleX, equalTo(1f))
        assertThat(content.translationX.toDouble(), closeTo(180.0, 0.01))
        assertThat((content.background as GradientDrawable).cornerRadius, equalTo(0f))
        assertThat(content.clipToOutline, equalTo(false))
        assertThat(drawer.clipBounds, nullValue())
        val scrim = host.getChildAt(2)
        assertThat((scrim.background as GradientDrawable).color?.defaultColor, equalTo(0x20000000))
        assertThat(scrim.isLongClickable, equalTo(false))
        assertThat(scrim.translationX.toDouble(), closeTo(180.0, 0.01))
        assertThat(host.getChildAt(3).isVisible, equalTo(false))

        host.applyProgress(1f, notify = false)
        assertThat(content.scaleX, equalTo(1f))
        assertThat(content.translationX.toDouble(), closeTo(360.0, 0.01))
        assertThat((content.background as GradientDrawable).cornerRadius, equalTo(0f))
        assertThat((scrim.background as GradientDrawable).color?.defaultColor, equalTo(0x40000000))

        host.applyProgress(1.3f, notify = false)
        assertThat(content.scaleX, equalTo(1f))
        assertThat((scrim.background as GradientDrawable).color?.defaultColor, equalTo(0x40000000))

        host.applyProgress(0f, notify = false)
        assertThat(host.background, nullValue())
        assertThat(content.background, nullValue())
        assertThat(host.getChildAt(3).isVisible, equalTo(false))
    }

    @Test
    fun `overlay mode sinks by 1-0_14r with screen corner radius and 25 percent black mask`() {
        val (host, content, _) = createHost(mode = DrawerMode.OVERLAY, ratioPercent = 90)
        val dp =
            host.resources.displayMetrics.density
                .toDouble()
        host.applyProgress(0.5f, notify = false)
        assertThat(content.scaleX.toDouble(), closeTo(0.937, 0.0001))
        assertThat((content.background as GradientDrawable).cornerRadius.toDouble(), closeTo(12.6 * dp, 0.1))
        assertThat(content.clipToOutline, equalTo(true))
        host.applyProgress(1f, notify = false)
        assertThat(content.scaleX.toDouble(), closeTo(0.874, 0.0001))
        assertThat(content.scaleY.toDouble(), closeTo(0.874, 0.0001))
        assertThat(content.pivotX.toDouble(), closeTo(200.0, 0.01))
        assertThat(content.translationX, equalTo(0f))
        assertThat((content.background as GradientDrawable).cornerRadius.toDouble(), closeTo(25.2 * dp, 0.1))
        val scrim = host.getChildAt(2)
        assertThat((scrim.background as GradientDrawable).color?.defaultColor, equalTo(0x40000000))
        assertThat(scrim.scaleX.toDouble(), closeTo(0.874, 0.0001))
    }

    @Test
    fun `full page mode translates at 1x scale with rounded corners and unified 25 percent black mask`() {
        val (host, content, drawer) = createHost(mode = DrawerMode.FULL_PAGE, ratioPercent = 100)
        host.applyProgress(0.5f, notify = false)
        assertThat(content.scaleX, equalTo(1f))
        assertThat(content.translationX.toDouble(), closeTo(200.0, 0.01))
        assertThat(content.clipToOutline, equalTo(false))
        assertThat(content.elevation, equalTo(0f))
        assertThat(drawer.elevation, equalTo(0f))
        assertThat(drawer.translationZ, equalTo(0f))
        assertThat((host.getChildAt(2).background as GradientDrawable).color?.defaultColor, equalTo(0x20000000))
        assertThat(host.getChildAt(3).isVisible, equalTo(false))
    }

    @Test
    fun `zero touch zone falls back to minimal edge strip to prevent lockout`() {
        val (host, _, _) = createHost(mode = DrawerMode.FULL_PAGE, ratioPercent = 100)
        host.touchZonePercent = 0
        val t0 = SystemClock.uptimeMillis()
        // Edge swipe just inside predictive back guard still opens drawer (anti-lockout)
        val edgeDown = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 20f, 300f, 0)
        val edgeMove = MotionEvent.obtain(t0, t0 + 16, MotionEvent.ACTION_MOVE, 160f, 300f, 0)
        // Mid-screen swipe remains ignored when touchZonePercent is 0
        val midDown = MotionEvent.obtain(t0 + 100, t0 + 100, MotionEvent.ACTION_DOWN, 200f, 300f, 0)
        val midMove = MotionEvent.obtain(t0 + 100, t0 + 116, MotionEvent.ACTION_MOVE, 360f, 300f, 0)
        try {
            host.onInterceptTouchEvent(edgeDown)
            assertThat(host.onInterceptTouchEvent(edgeMove), equalTo(true))
        } finally {
            edgeDown.recycle()
            edgeMove.recycle()
        }
        host.closeDrawer(false)
        try {
            host.onInterceptTouchEvent(midDown)
            assertThat(host.onInterceptTouchEvent(midMove), equalTo(false))
        } finally {
            midDown.recycle()
            midMove.recycle()
        }
    }

    @Test
    fun `pull glow lights only while dragging open from closed, not when closing`() {
        val (host, _, _) = createHost(mode = DrawerMode.FULL_PAGE, ratioPercent = 100)
        host.configureTheme(0xFFF4F5F9.toInt(), Color.WHITE, 0xFF1A73E8.toInt(), Color.BLACK, isNight = false, isEink = false)
        val t0 = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 20f, 300f, 0)
        val move = MotionEvent.obtain(t0, t0 + 16, MotionEvent.ACTION_MOVE, 160f, 300f, 0)
        try {
            host.onInterceptTouchEvent(down)
            assertThat(host.onInterceptTouchEvent(move), equalTo(true))
            assertThat(host.getChildAt(1).isVisible, equalTo(true))
            assertThat(host.getChildAt(1).alpha.toDouble(), greaterThan(0.0))
        } finally {
            down.recycle()
            move.recycle()
        }

        // Open snap then drag toward close: glow must stay off.
        host.openDrawer(false)
        val down2 = MotionEvent.obtain(t0 + 100, t0 + 100, MotionEvent.ACTION_DOWN, 300f, 300f, 0)
        val move2 = MotionEvent.obtain(t0 + 100, t0 + 116, MotionEvent.ACTION_MOVE, 160f, 300f, 0)
        try {
            host.onInterceptTouchEvent(down2)
            host.onInterceptTouchEvent(move2)
            assertThat(host.getChildAt(1).isVisible, equalTo(false))
        } finally {
            down2.recycle()
            move2.recycle()
        }
    }

    @Test
    fun `pull glow renders feathered blue 0x00BEFF and syncs content transform`() {
        val (host, content, drawer) = createHost(mode = DrawerMode.FULL_PAGE, ratioPercent = 100)
        val surface = 0xFFEEF3F1.toInt()
        host.configureTheme(0xFFF4F5F9.toInt(), surface, 0xFF1A73E8.toInt(), Color.BLACK, isNight = false, isEink = false)
        val t0 = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 20f, 300f, 0)
        val move = MotionEvent.obtain(t0, t0 + 16, MotionEvent.ACTION_MOVE, 160f, 300f, 0)
        try {
            host.onInterceptTouchEvent(down)
            assertThat(host.onInterceptTouchEvent(move), equalTo(true))
            val glow = host.getChildAt(1)
            assertThat(glow.isVisible, equalTo(true))
            assertThat(host.indexOfChild(glow), lessThan(host.indexOfChild(drawer)))
            host.measure(
                View.MeasureSpec.makeMeasureSpec(host.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(host.height, View.MeasureSpec.EXACTLY),
            )
            host.layout(0, 0, host.width, host.height)
            assertThat(glow.height, equalTo(host.height))
            assertThat(glow.translationX, equalTo(content.translationX))
            val bmp = androidx.core.graphics.createBitmap(host.width, host.height)
            glow.draw(android.graphics.Canvas(bmp))
            val gradField = glow.javaClass.getDeclaredField("grad").apply { isAccessible = true }
            val grad = gradField.get(glow) as android.graphics.LinearGradient
            val startField = glow.javaClass.getDeclaredField("gradStart").apply { isAccessible = true }
            val edgeField = glow.javaClass.getDeclaredField("gradEdge").apply { isAccessible = true }
            val cField = glow.javaClass.getDeclaredField("gradC16").apply { isAccessible = true }
            val seamX = kotlin.math.abs(content.translationX)
            val peakColor = cField.getInt(glow)
            assertThat(grad.javaClass.simpleName, equalTo("LinearGradient"))
            assertThat(startField.getFloat(glow).toDouble(), lessThan(seamX.toDouble()))
            assertThat(edgeField.getFloat(glow).toDouble(), greaterThan(seamX.toDouble()))
            assertThat(peakColor and 0xFFFFFF, equalTo(0x00BEFF))
            assertThat((peakColor ushr 24) and 0xFF, equalTo(41))
        } finally {
            down.recycle()
            move.recycle()
        }
    }

    @Test
    fun `drawer content background matches window colorBackground with zero white-jump or gray-flash`() {
        setIntroductionSlidesShown(true)
        val controller = startActivityControllerNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent())
        val activity = controller.get()
        val ta = activity.obtainStyledAttributes(intArrayOf(android.R.attr.colorBackground))
        val expectedBg = ta.getColor(0, Color.WHITE)
        ta.recycle()
        val host = activity.drawerLayout
        assertThat(host.background, nullValue())
        host.applyProgress(0.5f, notify = false)
        assertThat((host.background as ColorDrawable).color, equalTo(expectedBg))
        host.applyProgress(0f, notify = false)
        assertThat(host.background, nullValue())
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.Q])
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.Q)
    fun `system gesture exclusion rect clears immediately when swipe locked`() {
        val (host, _, _) = createHost(mode = DrawerMode.FULL_PAGE)
        assertThat(host.systemGestureExclusionRects, hasSize(1))
        host.swipeEnabled = false
        assertThat(host.systemGestureExclusionRects, empty())
        host.swipeEnabled = true
        assertThat(host.systemGestureExclusionRects, hasSize(1))
    }

    @Test
    fun `rtl translation and eink seam configure correctly`() {
        val (host, content, drawer) = createHost(mode = DrawerMode.PUSH, ratioPercent = 90, rtl = false)
        host.configureTheme(0xFF0C0C0C.toInt(), Color.BLACK, Color.BLUE, Color.WHITE, isNight = true, isEink = false)
        host.applyProgress(1f, notify = false)
        assertThat(host.getChildAt(3).isVisible, equalTo(false))

        host.layoutDirection = View.LAYOUT_DIRECTION_RTL
        host.applyProgress(1f, notify = false)
        assertThat(content.translationX.toDouble(), closeTo(-360.0, 0.01))

        host.configureTheme(Color.WHITE, Color.WHITE, Color.BLACK, Color.BLACK, isNight = false, isEink = true)
        host.applyProgress(0.5f, notify = false)
        assertThat(drawer.elevation, equalTo(0f))
        assertThat(content.clipToOutline, equalTo(false))
        assertThat(host.getChildAt(3).isVisible, equalTo(true))
        assertThat(host.getChildAt(3).alpha, equalTo(1f))
        assertThat(host.getChildAt(3).layoutParams.width, equalTo(2.dp.toPx(targetContext)))
        assertThat(host.getChildAt(1).isVisible, equalTo(false))
        assertThat((host.getChildAt(2).background as GradientDrawable).color?.defaultColor, equalTo(Color.TRANSPARENT))
    }

    @Test
    fun `rule 3 clicking drawer item keeps drawer open and onSaveInstanceState persists open state`() {
        setIntroductionSlidesShown(true)
        val controller = startActivityControllerNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent())
        val activity = controller.get()
        activity.drawerLayout.openDrawer(GravityCompat.START, false)
        activity.findViewById<View>(R.id.nav_drawer_settings).performClick()
        assertThat(activity.isDrawerOpen, equalTo(true))
        val out = Bundle()
        controller.saveInstanceState(out)
        assertThat(out.getBoolean("drawerOpen"), equalTo(true))
    }

    @Test
    fun `flash fix clamps overshoot aligns drawer pixels and toggles hardware layer safely`() {
        val (host, _, drawer) = createHost(mode = DrawerMode.FULL_PAGE, ratioPercent = 90)
        host.applyProgress(0.3333f, notify = false)
        assertThat(drawer.translationX, equalTo(kotlin.math.floor(drawer.translationX.toDouble()).toFloat()))
        assertThat(drawer.layerType, equalTo(View.LAYER_TYPE_NONE))

        host.applyProgress(1.08f, notify = false)
        assertThat(drawer.translationX.toDouble(), closeTo(0.0, 0.01))
        assertThat(drawer.isInvisible, equalTo(false))

        host.openDrawer(animate = true)
        host.applyProgress(0.5f, notify = false)
        assertThat(drawer.layerType, equalTo(View.LAYER_TYPE_HARDWARE))

        host.closeDrawer(animate = false)
        assertThat(drawer.layerType, equalTo(View.LAYER_TYPE_NONE))
        assertThat(drawer.isInvisible, equalTo(true))
    }

    @Test
    fun `pull glow matches jmail layering and content transform across all three drawer modes`() {
        for (mode in listOf(DrawerMode.FULL_PAGE, DrawerMode.OVERLAY, DrawerMode.PUSH)) {
            val ratio = if (mode == DrawerMode.FULL_PAGE) 100 else 90
            val (host, content, drawer) = createHost(mode = mode, ratioPercent = ratio)
            host.applyProgress(0.5f, notify = false)
            val glow = host.getChildAt(1)
            val scrim = host.getChildAt(2)
            assertThat(host.indexOfChild(content), equalTo(0))
            assertThat(host.indexOfChild(glow), equalTo(1))
            assertThat(host.indexOfChild(scrim), equalTo(2))
            assertThat(host.indexOfChild(drawer), equalTo(4))
            assertThat(glow.translationX, equalTo(content.translationX))
            assertThat(glow.pivotX, equalTo(content.pivotX))
            assertThat(glow.scaleX, equalTo(content.scaleX))
            assertThat(glow.scaleY, equalTo(content.scaleY))
            assertThat(glow.translationZ, equalTo(0f))
            assertThat(drawer.translationZ, equalTo(if (mode == DrawerMode.PUSH) -1f else 0f))
        }
    }
}

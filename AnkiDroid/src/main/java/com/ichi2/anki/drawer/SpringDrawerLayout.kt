// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.drawer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.accessibility.AccessibilityEvent
import android.widget.FrameLayout
import androidx.annotation.ColorInt
import androidx.annotation.RequiresApi
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.ichi2.anki.CommonString
import com.ichi2.anki.settings.enums.DrawerMode
import kotlin.math.max

/**
 * Spring drawer host driven by [DrawerMotionController] (replaces DrawerLayout).
 * Features native 36dp pull zone (zero reflection), lock-aware system gesture
 * exclusion, open-drag glow, 0.86 center sink + 18dp corners (OVERLAY/PUSH), 3-mode 56% black mask,
 * PUSH drawer peek clip, zero content elevation, backdrop & E-Ink 2dp divider.
 * Child order: 0 = content, 1 = dismiss scrim, 2 = seam, 3 = pull glow, 4 = drawer.
 */
class SpringDrawerLayout : FrameLayout {
    constructor(context: Context) : this(context, null)
    constructor(context: Context, attrs: AttributeSet?) : this(context, attrs, 0)
    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) : super(context, attrs, defStyleAttr)

    interface DrawerListener {
        fun onDrawerSlide(
            drawerView: View,
            slideOffset: Float,
        )

        fun onDrawerOpened(drawerView: View)

        fun onDrawerClosed(drawerView: View)

        fun onDrawerActiveChanged(active: Boolean) {}
    }

    private val geometry = DrawerMotionController.Geometry()
    private val drawerClip = Rect()
    private val exclusionZone = Rect()
    private val exclusionList = listOf(exclusionZone)
    private val dismissView =
        View(context).apply {
            isVisible = false
            isClickable = true
            isFocusable = false
            contentDescription = context.getString(CommonString.drawer_close)
            setOnClickListener { closeDrawer() }
        }
    private val contentPageBg = GradientDrawable().apply { setColor(Color.WHITE) }
    private val seamDrawable = GradientDrawable().apply { colors = LIGHT_SEAM }
    private val seamRadii = FloatArray(8)
    private val seamView =
        View(context).apply {
            isVisible = false
            isClickable = false
            isFocusable = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            background = seamDrawable
        }
    private val glowDrawable = GradientDrawable().apply { colors = intArrayOf(0x40000000, 0x00000000) }
    private val glowView =
        View(context).apply {
            isVisible = false
            isClickable = false
            isFocusable = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            background = glowDrawable
        }

    private var drawerView: View? = null
    private var modeProvider: () -> DrawerMode = { DrawerMode.FULL_PAGE }
    private var onViewportChanged: (() -> Unit)? = null
    private var surfaceDimColor = 0xFFF4F5F9.toInt()
    private var isEink = false
    private var pageBorder = 0
    private var drawerClipped = false
    private var hostBgActive = false
    private var ownsContentBg = false
    private var lastSeamRtl: Boolean? = null
    private var lastSeamRadius = -1f
    private var targetOpen = false
    private var settledOpen = false
    private var draggingFromClosed = false
    private var childBlocked = false
    private var savedA11y: Int? = null
    private var gestureLeft = 0
    private var gestureRight = 0
    private var bottomInset = 0

    var drawerListener: DrawerListener? = null
    var animationEnabled = true
    var fullScreenSwipe = false
    var touchZonePercent: Int = TouchZoneConfig.DEFAULT_ZONE_PERCENT
        set(value) {
            field = TouchZoneConfig.clampPercent(value)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isLaidOut) updateGestureExclusion()
        }
    var swipeEnabled = true
        set(value) {
            field = value
            if (!value) motion.excludeGesture()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isLaidOut) updateGestureExclusion()
        }
    var isUpdatingVisuals = false
        private set

    val isDrawerOpen: Boolean
        get() = targetOpen || (settledOpen && motion.progress() > 0f)

    val motion: DrawerMotionController =
        DrawerMotionController(
            this,
            object : DrawerMotionController.Listener {
                override fun onProgress(progress: Float) = applyProgress(progress, notify = true)

                override fun onDragStart() {
                    draggingFromClosed = !targetOpen && motion.progress() < 0.5f
                    drawerListener?.onDrawerActiveChanged(true)
                }

                override fun onRelease(open: Boolean) {
                    draggingFromClosed = false
                    targetOpen = open
                    glowView.isVisible = false
                    drawerListener?.onDrawerActiveChanged(open || motion.progress() > 0f)
                }
            },
        )

    init {
        clipChildren = false
        isClickable = true
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val g = insets.getInsets(WindowInsetsCompat.Type.systemGestures())
            val b = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            gestureLeft = g.left
            gestureRight = g.right
            bottomInset = max(b.bottom, ime.bottom)
            insets
        }
    }

    fun bindDrawer(
        drawer: View,
        modeProvider: () -> DrawerMode,
        onViewportChanged: () -> Unit,
    ) {
        drawerView = drawer
        this.modeProvider = modeProvider
        this.onViewportChanged = onViewportChanged
        if (dismissView.parent == null) {
            addView(dismissView, indexOfChild(drawer).coerceAtLeast(0), LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        if (seamView.parent == null) {
            addView(seamView, indexOfChild(drawer).coerceAtLeast(0), LayoutParams(seamWidthPx(), MATCH_PARENT, GravityCompat.START))
        }
        if (glowView.parent == null) {
            val glowW = (PULL_ZONE_DP * GLOW_RATIO * resources.displayMetrics.density + 0.5f).toInt()
            addView(glowView, indexOfChild(drawer).coerceAtLeast(0), LayoutParams(glowW, MATCH_PARENT, GravityCompat.START))
        }
        drawer.isInvisible = motion.progress() <= 0f
    }

    fun configureTheme(
        @ColorInt surfaceDim: Int,
        @ColorInt surface: Int,
        @ColorInt primary: Int,
        @ColorInt einkStroke: Int,
        isNight: Boolean,
        isEink: Boolean,
    ) {
        surfaceDimColor = surfaceDim
        this.isEink = isEink
        pageBorder =
            when {
                rgbSum(surfaceDim) >= 48 || rgbSum(surface) >= 48 -> 0
                isEink -> einkStroke
                else -> 0xFF2E2E2E.toInt()
            }
        contentPageBg.setColor(surface)
        val stroke = if (hostBgActive && pageBorder != 0) max(1, (resources.displayMetrics.density + 0.5f).toInt()) else 0
        contentPageBg.setStroke(stroke, pageBorder)
        if (hostBgActive) setBackgroundColor(surfaceDim)
        val primaryRgb = TouchZoneConfig.ACCENT_BLUE and 0x00FFFFFF
        glowDrawable.colors = intArrayOf(GLOW_MAX_ALPHA or primaryRgb, primaryRgb)
        if (isEink) {
            seamDrawable.setColor(einkStroke)
        } else {
            val dimBrighter = isNight && rgbSum(surfaceDim) > rgbSum(surface)
            seamDrawable.colors =
                when {
                    dimBrighter -> (surfaceDim and 0x00FFFFFF).let { intArrayOf(0xD8000000.toInt() or it, 0x48000000 or it, it) }
                    isNight -> DARK_SEAM
                    else -> LIGHT_SEAM
                }
        }
        val w = seamWidthPx()
        if (seamView.layoutParams != null && seamView.layoutParams.width != w) seamView.updateLayoutParams { width = w }
        lastSeamRtl = null
        lastSeamRadius = -1f
        applyProgress(motion.progress(), notify = false)
    }

    fun configureTouchZone(
        zonePercent: Int,
        sensitivity: Int,
        damping: Float,
        stiffness: Float,
    ) {
        touchZonePercent = zonePercent
        motion.configureFeel(sensitivity, damping, stiffness)
    }

    fun configureDrawer(
        widthPx: Int,
        ratioPercent: Int,
    ) {
        val limit = if (ratioPercent <= 0) 0f else 1f
        motion.configure(max(1, widthPx).toFloat(), limit)
        if (limit == 0f) {
            targetOpen = false
            motion.snap(0f)
        } else {
            applyProgress(motion.progress(), notify = false)
        }
    }

    fun openDrawer(animate: Boolean = animationEnabled) {
        if (motion.limit() <= 0f) return
        draggingFromClosed = false
        targetOpen = true
        drawerListener?.onDrawerActiveChanged(true)
        if (animate && animationEnabled) motion.animate(true, null) else motion.snap(motion.limit())
    }

    fun openDrawer(
        gravity: Int,
        animate: Boolean,
    ) {
        if (gravity == GravityCompat.START) openDrawer(animate)
    }

    fun closeDrawer(animate: Boolean = animationEnabled) {
        draggingFromClosed = false
        targetOpen = false
        if (animate && animationEnabled) motion.animate(false, null) else motion.snap(0f)
    }

    fun applyProgress(
        progress: Float,
        notify: Boolean = false,
    ) {
        val drawer = drawerView ?: return
        val content = getChildAt(0)?.takeIf { it !== drawer && it !== dismissView && it !== seamView && it !== glowView } ?: return
        val mode = modeProvider()
        val dp = resources.displayMetrics.density
        val drawerW = drawer.width.takeIf { it > 0 } ?: drawer.layoutParams.width.coerceAtLeast(0)
        val limit = if (notify) motion.limit() else 1f
        geometry.update(mode, progress, limit, drawerW.toFloat(), dp, width.toFloat())

        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val sign = if (rtl) -1f else 1f
        val visible = progress > 0f && limit > 0f
        val push = mode == DrawerMode.PUSH
        val overlay = mode == DrawerMode.OVERLAY
        val fraction = geometry.fraction

        // Opaque backdrop covers sink margins & over-drag; null at rest.
        if (visible != hostBgActive) {
            hostBgActive = visible
            if (visible) {
                setBackgroundColor(surfaceDimColor)
                if (pageBorder != 0) contentPageBg.setStroke(max(1, (dp + 0.5f).toInt()), pageBorder)
                if (content.background == null) {
                    content.background = contentPageBg
                    ownsContentBg = true
                }
            } else {
                background = null
                if (pageBorder != 0) contentPageBg.setStroke(0, 0)
                if (ownsContentBg && content.background === contentPageBg) {
                    content.background = null
                    ownsContentBg = false
                }
            }
        }

        // Only OVERLAY elevates; PUSH tucks drawer behind content.
        drawer.isInvisible = !visible
        drawer.translationX = geometry.menuX * sign
        drawer.translationY = geometry.menuY
        drawer.translationZ = if (push) -1f else 0f
        drawer.pivotX = if (rtl) drawer.width.toFloat() else 0f
        drawer.pivotY = height / 2f - drawer.top
        drawer.scaleX = geometry.menuScale
        drawer.scaleY = geometry.menuScale
        drawer.elevation = if (overlay && !isEink) 18f * dp * fraction else 0f
        val dw = drawer.width
        val clipW = if (push && visible && dw > 0) ((geometry.pageX - geometry.menuX) / geometry.menuScale).toInt().coerceAtLeast(0) else dw
        if (push && visible && clipW < dw) {
            drawerClip.set(if (rtl) dw - clipW else 0, 0, if (rtl) dw else clipW, drawer.height)
            drawer.clipBounds = drawerClip
            drawerClipped = true
        } else if (drawerClipped) {
            drawer.clipBounds = null
            drawerClipped = false
        }
        val radius = if (mode != DrawerMode.FULL_PAGE && !isEink && visible) 18f * dp * fraction else 0f
        val gather = if (push) (1f - geometry.pageScale) * content.width / 2f else 0f
        content.translationX = (geometry.pageX - gather) * sign
        content.pivotX =
            if (mode != DrawerMode.FULL_PAGE) {
                content.width / 2f
            } else if (rtl) {
                0f
            } else {
                content.width.toFloat()
            }
        content.pivotY = height / 2f - content.top
        content.scaleX = geometry.pageScale
        content.scaleY = geometry.pageScale
        content.elevation = 0f
        if (contentPageBg.cornerRadius != radius) {
            contentPageBg.cornerRadius = radius
            content.clipToOutline = radius > 0f
            content.invalidateOutline()
        }

        if (lastSeamRtl != rtl) {
            lastSeamRtl = rtl
            lastSeamRadius = -1f
            val orient = if (rtl) GradientDrawable.Orientation.RIGHT_LEFT else GradientDrawable.Orientation.LEFT_RIGHT
            glowDrawable.orientation = orient
            if (!isEink) seamDrawable.orientation = orient
        }

        val showSeam = visible && !overlay
        seamView.isVisible = showSeam
        if (showSeam) {
            if (lastSeamRadius != radius) {
                lastSeamRadius = radius
                val l = if (rtl) 0f else radius
                val r = if (rtl) radius else 0f
                for (i in 0..7) seamRadii[i] = if (i in 2..5) r else l
                seamDrawable.cornerRadii = seamRadii
            }
            val cw = content.width.takeIf { it > 0 } ?: width
            seamView.pivotX = if (rtl) seamView.width.toFloat() else 0f
            seamView.pivotY = height / 2f - seamView.top
            seamView.scaleX = geometry.pageScale
            seamView.scaleY = geometry.pageScale
            seamView.translationX = (if (push) geometry.pageX else cw * (1f - geometry.pageScale) + geometry.pageX) * sign
            seamView.alpha = if (isEink) 1f else fraction
        }

        val showGlow = draggingFromClosed && motion.isDragging() && visible && !isEink
        glowView.isVisible = showGlow
        if (showGlow) {
            glowView.alpha = (fraction * 3f).coerceAtMost(1f) * (1f - fraction)
        }

        dismissView.isVisible = visible
        dismissView.translationX = if (overlay) 0f else max(0f, geometry.pageX) * sign
        val a = if (isEink) 0 else (geometry.shade * 255f + 0.5f).toInt().coerceIn(0, 255)
        dismissView.setBackgroundColor(if (a == 0) Color.TRANSPARENT else (a shl 24) or SCRIM_RGB)

        if (!notify) return
        isUpdatingVisuals = true
        try {
            drawerListener?.onDrawerSlide(drawer, progress)
            if (!motion.isDragging() && !motion.isRunning()) {
                draggingFromClosed = false
                glowView.isVisible = false
                if (limit > 0f && progress >= limit && !settledOpen) {
                    settledOpen = true
                    setContentA11y(content, drawer, open = true)
                    drawerListener?.onDrawerOpened(drawer)
                } else if (progress <= 0f && settledOpen) {
                    settledOpen = false
                    setContentA11y(content, drawer, open = false)
                    drawerListener?.onDrawerClosed(drawer)
                } else if (progress <= 0f) {
                    drawerListener?.onDrawerActiveChanged(false)
                }
            }
        } finally {
            isUpdatingVisuals = false
        }
    }

    private fun seamWidthPx(): Int = ((if (isEink) 2 else 28) * resources.displayMetrics.density + 0.5f).toInt()

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun updateGestureExclusion() {
        if (!swipeEnabled || touchZonePercent <= 0 || width <= 0 || height <= 0) {
            systemGestureExclusionRects = emptyList()
            return
        }
        val zonePx = (width * touchZonePercent / 100f + 0.5f).toInt().coerceAtLeast(1)
        if (layoutDirection == LAYOUT_DIRECTION_RTL) {
            exclusionZone.set(width - zonePx, 0, width, height)
        } else {
            exclusionZone.set(0, 0, zonePx, height)
        }
        systemGestureExclusionRects = exclusionList
    }

    // Mirrors DrawerLayout settle announcement; pane title would change TalkBack output
    @SuppressLint("AccessibilityWindowStateChangedEvent")
    private fun setContentA11y(
        content: View,
        drawer: View,
        open: Boolean,
    ) {
        if (open) {
            if (savedA11y == null) savedA11y = content.importantForAccessibility
            content.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            drawer.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        } else {
            content.importantForAccessibility = savedA11y ?: IMPORTANT_FOR_ACCESSIBILITY_AUTO
            savedA11y = null
            content.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        }
    }

    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        childBlocked = disallowIntercept
        super.requestDisallowInterceptTouchEvent(disallowIntercept)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val action = ev.actionMasked
        if (action == MotionEvent.ACTION_DOWN) childBlocked = false
        val handled = super.dispatchTouchEvent(ev)
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (childBlocked && !motion.isDragging() && !motion.isRunning()) motion.excludeGesture()
            childBlocked = false
        }
        return handled
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean =
        motion.handle(ev, canSwipe(ev), targetOpen) || super.onInterceptTouchEvent(ev)

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val handled = motion.handle(event, canSwipe(event), targetOpen)
        if (event.actionMasked == MotionEvent.ACTION_UP && !handled) performClick()
        return handled || super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun canSwipe(e: MotionEvent): Boolean {
        if (!swipeEnabled || width <= 0 || e.y >= height - bottomInset) return false
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val guard = TouchZoneConfig.PREDICTIVE_BACK_GUARD_PX
        if (motion.progress() > 0f) {
            val dw = drawerView?.width?.takeIf { it > 0 }?.toFloat() ?: width.toFloat()
            val onDrawer = if (rtl) e.x >= width - dw else e.x <= dw
            return onDrawer && e.x > max(guard, gestureLeft.toFloat()) && e.x < width - max(guard, gestureRight.toFloat())
        }
        if (touchZonePercent <= 0) return false
        val zone = if (fullScreenSwipe) width.toFloat() else width * touchZonePercent / 100f
        if (rtl) {
            if (gestureRight > 0 && e.x > width - guard) return false
            return e.x >= width - zone
        }
        if (gestureLeft > 0 && e.x < guard) return false
        return e.x <= zone
    }

    override fun onSizeChanged(
        w: Int,
        h: Int,
        oldw: Int,
        oldh: Int,
    ) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw) {
            onViewportChanged?.invoke()
            motion.snap(if (targetOpen) motion.limit() else 0f)
        } else {
            applyProgress(motion.progress(), notify = false)
        }
    }

    override fun onLayout(
        changed: Boolean,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ) {
        super.onLayout(changed, left, top, right, bottom)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) updateGestureExclusion()
        if (changed) applyProgress(motion.progress(), notify = false)
    }

    override fun onDetachedFromWindow() {
        motion.stop()
        super.onDetachedFromWindow()
    }

    companion object {
        const val SCRIM_RGB = 0x000000
        const val PULL_ZONE_DP = 36f
        private const val GLOW_RATIO = 1.8f
        private const val GLOW_MAX_ALPHA = 0x48000000
        private val LIGHT_SEAM = intArrayOf(0x24020813, 0x0B020813, 0x00020813)
        private val DARK_SEAM = intArrayOf(0x38000000, 0x12000000, 0x00000000)

        private fun rgbSum(
            @ColorInt color: Int,
        ): Int = Color.red(color) + Color.green(color) + Color.blue(color)
    }
}

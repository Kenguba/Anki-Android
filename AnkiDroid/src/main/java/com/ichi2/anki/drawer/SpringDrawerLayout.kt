// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.drawer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.SystemClock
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
import com.ichi2.anki.CommonString
import com.ichi2.anki.settings.enums.DrawerMode
import kotlin.math.max

/** Spring drawer host driven by [DrawerMotionController] (replaces DrawerLayout). */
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
    private val exclusionZone = Rect()
    private val exclusionList = listOf(exclusionZone)
    private val dismissBg = GradientDrawable(); private var lastDc = 0
    private val dismissView =
        View(context).apply {
            isVisible = false
            isClickable = true
            isLongClickable = false
            isFocusable = false
            contentDescription = context.getString(CommonString.drawer_close)
            background = dismissBg
            setOnClickListener { closeDrawer() }
        }
    private val contentPageBg = GradientDrawable().apply { setColor(Color.WHITE) }
    private val seamDrawable = GradientDrawable()
    private val seamView =
        View(context).apply {
            isVisible = false
            isClickable = false
            isFocusable = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            background = seamDrawable
        }
    private val glowView = ZoneGlowView(context)

    private var drawerView: View? = null
    private var modeProvider: () -> DrawerMode = { DrawerMode.FULL_PAGE }
    private var onViewportChanged: (() -> Unit)? = null
    private var surfaceDimColor = 0xFFF4F5F9.toInt()
    private var surfaceColor = Color.WHITE
    private var isEink = false
    private var pageBorder = 0
    private var hostBgActive = false
    private var ownsContentBg = false
    private var screenCornerPx = -1f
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
                    glowView.setActive(false, 0f)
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
            if (paddingTop > 0) setPadding(paddingLeft, 0, paddingRight, paddingBottom)
            screenCornerPx = -1f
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
        val idx = indexOfChild(drawer).coerceAtLeast(0)
        if (dismissView.parent == null) addView(dismissView, idx, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        if (seamView.parent == null) {
            addView(seamView, indexOfChild(drawer).coerceAtLeast(0), LayoutParams((2f * resources.displayMetrics.density + 0.5f).toInt(), MATCH_PARENT, GravityCompat.START))
        }
        if (glowView.parent == null) addView(glowView, idx, LayoutParams(MATCH_PARENT, MATCH_PARENT))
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
        surfaceColor = surface
        this.isEink = isEink
        pageBorder = if (isEink) einkStroke else 0
        contentPageBg.setColor(surface)
        contentPageBg.setStroke(if (hostBgActive && pageBorder != 0) max(1, (resources.displayMetrics.density + 0.5f).toInt()) else 0, pageBorder)
        if (hostBgActive) setBackgroundColor(surfaceColor)
        if (isEink) seamDrawable.setColor(einkStroke)
        applyProgress(motion.progress(), notify = false)
    }

    fun configureTouchZone(
        zonePercent: Int,
        edgeSensitivity: Int,
        edgeDamping: Float,
        edgeStiffness: Float,
    ) {
        touchZonePercent = zonePercent
        motion.configureFeel(edgeSensitivity, edgeDamping, edgeStiffness)
    }

    private var overlayScale = TouchZoneConfig.SHALLOW.overlayScale
    private var overlayMask = TouchZoneConfig.SHALLOW.overlayMask

    fun configureDrawer(
        widthPx: Int,
        ratioPercent: Int,
        sinkScale: Float = overlayScale,
        maskAlpha: Float = overlayMask,
    ) {
        overlayScale = TouchZoneConfig.clampScale(sinkScale)
        overlayMask = TouchZoneConfig.clampMask(maskAlpha)
        val limit = if (ratioPercent <= 0) 0f else 1f
        motion.configure(max(1, widthPx).toFloat(), limit)
        if (limit == 0f) {
            targetOpen = false
            motion.snap(0f)
        } else {
            applyProgress(motion.progress(), notify = false)
        }
    }

    fun setBackPeekProgress(progress: Float) {
        val limit = motion.limit()
        if (limit <= 0f) return
        motion.stop()
        val pos = limit * (1f - progress.coerceIn(0f, 1f))
        motion.spring.position = pos
        motion.spring.target = pos
        motion.spring.velocity = 0f
        applyProgress(pos, notify = false)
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
        val limit = motion.limit()
        geometry.update(mode, progress, limit, drawerW.toFloat(), dp, width.toFloat(), overlayScale, overlayMask)

        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val sign = if (rtl) -1f else 1f
        val visible = progress > 0f && limit > 0f
        val push = mode == DrawerMode.PUSH
        val overlay = mode == DrawerMode.OVERLAY

        if (visible != hostBgActive) {
            hostBgActive = visible
            if (visible) {
                setBackgroundColor(surfaceColor)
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

        val layer = if (visible && (motion.isRunning() || motion.isDragging())) LAYER_TYPE_HARDWARE else LAYER_TYPE_NONE
        if (drawer.layerType != layer) drawer.setLayerType(layer, null)
        drawer.translationX = (if (overlay) geometry.menuX else kotlin.math.floor(geometry.menuX.toDouble()).toFloat()) * sign
        drawer.translationY = geometry.menuY
        drawer.translationZ = if (push) -1f else 0f
        drawer.pivotX = if (rtl) drawer.width.toFloat() else 0f
        drawer.pivotY = height / 2f - drawer.top
        drawer.scaleX = geometry.menuScale
        drawer.scaleY = geometry.menuScale
        if (drawer.elevation != 0f) drawer.elevation = 0f
        drawer.isInvisible = !visible

        val radius = if (!isEink && visible && overlay) screenCornerPx() * geometry.ratio else 0f
        content.translationX = (if (overlay) geometry.pageX else kotlin.math.floor(geometry.pageX.toDouble()).toFloat()) * sign
        content.pivotX = content.width / 2f
        content.pivotY = height / 2f - content.top
        content.scaleX = geometry.pageScale
        content.scaleY = geometry.pageScale
        if (content.elevation != 0f) content.elevation = 0f
        if (contentPageBg.cornerRadius != radius) {
            contentPageBg.cornerRadius = radius
            content.clipToOutline = radius > 0f
            content.invalidateOutline()
        }

        val showSeam = visible && !overlay && isEink
        seamView.isVisible = showSeam
        if (showSeam) {
            seamView.translationX = geometry.pageX * sign
            seamView.alpha = 1f
        }

        val seamX = if (overlay) drawerW * progress.coerceIn(0f, 1f) else kotlin.math.abs(content.translationX)
        glowView.setActive(draggingFromClosed && motion.isDragging() && visible && !isEink, seamX)

        dismissView.isVisible = visible
        fun sync(v: View) {
            v.translationX = content.translationX
            v.pivotX = content.pivotX
            v.pivotY = height / 2f - v.top
            v.scaleX = content.scaleX
            v.scaleY = content.scaleY
        }
        sync(glowView)
        sync(dismissView)
        val a = if (isEink) 0 else (geometry.shade * 255f + 0.5f).toInt().coerceIn(0, 255)
        val dc = if (a == 0) 0 else (a shl 24) or SCRIM_RGB; if (lastDc != dc) { lastDc = dc; dismissBg.setColor(dc) }
        if (dismissBg.cornerRadius != radius) dismissBg.cornerRadius = radius

        if (!notify) return
        isUpdatingVisuals = true
        try {
            drawerListener?.onDrawerSlide(drawer, progress)
            if (!motion.isDragging() && !motion.isRunning()) {
                draggingFromClosed = false
                glowView.setActive(false, 0f)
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

    private fun screenCornerPx(): Float {
        if (screenCornerPx >= 0f) return screenCornerPx
        val dp = resources.displayMetrics.density
        val raw =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                rootWindowInsets?.let { w ->
                    (0..3).maxOf { w.getRoundedCorner(it)?.radius ?: 0 }
                } ?: 0
            } else {
                0
            }
        screenCornerPx = if (raw > 0) raw.toFloat().coerceIn(4f * dp, 40f * dp) else 28f * dp
        return screenCornerPx
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun updateGestureExclusion() {
        val guard = TouchZoneConfig.PREDICTIVE_BACK_GUARD_PX.toInt()
        val zonePx =
            if (touchZonePercent <= 0) {
                guard + (24f * resources.displayMetrics.density).toInt()
            } else {
                (width * touchZonePercent / 100f + 0.5f).toInt()
            }
        if (!swipeEnabled || width <= 0 || height <= 0 || zonePx <= guard) {
            systemGestureExclusionRects = emptyList()
            return
        }
        if (layoutDirection == LAYOUT_DIRECTION_RTL) exclusionZone.set(width - zonePx, 0, width - guard, height)
        else exclusionZone.set(guard, 0, zonePx, height)
        systemGestureExclusionRects = exclusionList
    }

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
        val progress = motion.progress()
        if (progress > 0f) {
            val dw = drawerView?.width?.takeIf { it > 0 }?.toFloat() ?: width.toFloat()
            val visW = dw * progress.coerceIn(0f, 1f)
            val onDrawer = if (rtl) e.x >= width - visW else e.x <= visW
            return onDrawer && e.x > max(guard, gestureLeft.toFloat()) && e.x < width - max(guard, gestureRight.toFloat())
        }
        val zone =
            when {
                touchZonePercent <= 0 -> guard + 24f * resources.displayMetrics.density
                else -> width * touchZonePercent / 100f
            }
        return if (rtl) e.x <= width - guard && e.x >= width - zone else e.x >= guard && e.x <= zone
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
        glowView.reset()
        drawerView?.setLayerType(LAYER_TYPE_NONE, null)
        super.onDetachedFromWindow()
    }

    private inner class ZoneGlowView(
        ctx: Context,
    ) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private var grad: LinearGradient? = null
        private var gradStart = -1f
        private var gradEdge = -1f
        private var gradC16 = 0; private val gc = intArrayOf(0, 0, GLOW_RGB); private val gs = floatArrayOf(0f, 0f, 1f)
        private var active = false
        private var pullPx = 0f
        private var fade = 0f
        private var fadeStartMs = 0L
        private val fadeTick = Runnable { stepFade() }

        init {
            isVisible = false
            isClickable = false
            isFocusable = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        fun setActive(
            on: Boolean,
            pull: Float,
        ) {
            if (on) {
                if (active && pullPx == pull && fade == 1f) return
                removeCallbacks(fadeTick)
                active = true
                pullPx = pull
                fade = 1f
                isVisible = true
                invalidate()
            } else if (active) {
                active = false
                if (!animationEnabled || isEink) {
                    reset()
                } else {
                    fadeStartMs = SystemClock.uptimeMillis()
                    postOnAnimation(fadeTick)
                }
            }
        }

        fun reset() {
            removeCallbacks(fadeTick)
            active = false
            fade = 0f
            isVisible = false
        }

        private fun stepFade() {
            if (active) return
            fade = (1f - (SystemClock.uptimeMillis() - fadeStartMs) / 300f).coerceIn(0f, 1f)
            if (fade <= 0f) {
                isVisible = false
            } else {
                invalidate()
                postOnAnimation(fadeTick)
            }
        }

        override fun onDraw(canvas: Canvas) {
            if (fade <= 0f || width <= 0 || height <= 0) return
            val stripW = width * touchZonePercent / 100f
            val cap = 56f * resources.displayMetrics.density
            val bulge = if (pullPx > 0f) cap * (1f - 1f / (0.55f * pullPx / cap + 1f)) * fade else 0f
            val edge = stripW + bulge
            if (edge <= 0f) return
            val h = height.toFloat()
            val c16 = ((0.16f * fade * 255f + 0.5f).toInt().coerceIn(0, 255) shl 24) or GLOW_RGB
            if (grad == null || gradStart != stripW || gradEdge != edge || gradC16 != c16) {
                gc[0] = c16; gc[1] = c16; gs[1] = (0.85f * stripW / edge).coerceIn(0f, 1f)
                grad = LinearGradient(0f, 0f, edge, 0f, gc, gs, Shader.TileMode.CLAMP)
                gradStart = stripW
                gradEdge = edge
                gradC16 = c16
            }
            paint.shader = grad
            path.reset()
            path.moveTo(0f, 0f)
            path.lineTo(stripW, 0f)
            if (bulge > 0f) path.cubicTo(edge, h * 0.3f, edge, h * 0.7f, stripW, h) else path.lineTo(stripW, h)
            path.lineTo(0f, h)
            path.close()
            val rtl = this@SpringDrawerLayout.layoutDirection == LAYOUT_DIRECTION_RTL
            if (rtl) {
                canvas.save()
                canvas.scale(-1f, 1f, width / 2f, 0f)
            }
            canvas.drawPath(path, paint)
            if (rtl) canvas.restore()
        }
    }

    companion object {
        const val SCRIM_RGB = 0x000000
        private const val GLOW_RGB = 0x00BEFF
    }
}

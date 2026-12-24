// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.drawer

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.settings.enums.DrawerMode
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.withSign

/** One frame clock, gesture recognizer and Jmail-aligned geometry model for both drawer surfaces. */
class DrawerMotionController(
    private val view: View,
    private val listener: Listener,
) {
    interface Listener {
        fun onProgress(progress: Float)

        fun onDragStart()

        fun onRelease(open: Boolean)
    }

    /** Units are fractions of the original drawer width, and fractions/second. */
    class Spring {
        var position = 0f
        var velocity = 0f
        var target = 0f
        var omega = TouchZoneConfig.DEFAULT_STIFFNESS
        var zeta = TouchZoneConfig.DEFAULT_DAMPING

        fun step(seconds: Float): Boolean {
            val dt = max(.004f, min(.35f, seconds))
            val steps = max(2, ceil(dt / .008f).toInt())
            val h = dt / steps
            repeat(steps) {
                velocity += (-omega * omega * (position - target) - 2 * zeta * omega * velocity) * h
                position += velocity * h
            }
            if (abs(position - target) < .0015f && abs(velocity) < .018f) {
                position = target
                velocity = 0f
                return false
            }
            return true
        }
    }

    /** Reused geometry output shared by real drawer and preview. */
    class Geometry {
        var pageX = 0f
        var pageScale = 0f
        var menuX = 0f
        var menuY = 0f
        var menuScale = 0f
        var shade = 0f
        var fraction = 0f
        var ratio = 0f

        fun update(
            mode: DrawerMode,
            progress: Float,
            limit: Float,
            width: Float,
            density: Float,
            viewportWidth: Float = width,
            sinkScale: Float = 0.14f,
            maskAlpha: Float = 0.25f,
        ) {
            fraction = if (limit <= 0) 0f else clamp(progress / limit, 0f, 1f)
            ratio = if (viewportWidth > 0f) clamp(width * fraction / viewportWidth, 0f, 1f) else fraction
            pageX = if (mode == DrawerMode.OVERLAY) 0f else width * min(progress, limit)
            pageScale = if (mode == DrawerMode.OVERLAY) 1f - sinkScale * ratio else 1f
            menuX = if (mode == DrawerMode.PUSH) 0f else width * (min(progress, limit) - 1f)
            menuY = 0f
            menuScale = 1f
            shade = maskAlpha * fraction
        }
    }

    val spring = Spring()
    private val frameRunnable = Runnable { frame() }
    private val density: Float = view.resources.displayMetrics.density
    private val slop: Float = ViewConfiguration.get(view.context).scaledTouchSlop.toFloat()
    private val times = LongArray(24)
    private val fingers = FloatArray(24)
    private val positions = FloatArray(24)
    private var width = 1f
    private var limit = 1f
    private var edgeSensitivity = TouchZoneConfig.DEFAULT_SENSITIVITY
    private var downX = 0f
    private var downY = 0f
    private var rawStart = 0f
    private var downTarget = 0f
    private var downVelocity = 0f
    private var stretch = 0f
    private var coefficient = .35f
    private var preview = false
    private var pointer = -1
    private var samples = 0
    private var eligible = false
    private var dragging = false
    private var running = false
    private var heldAnimation = false
    private var consumed = false
    private var lastFrame = 0L
    private var lastEventTime = -1L
    private var suppressClickUntil = 0L
    private var lastAction = -1
    private var lastEventX = 0f
    private var after: Runnable? = null
    private var closingTime = -1f
    private var closingStart = 0f

    fun progress(): Float = spring.position

    fun limit(): Float = limit

    fun isDragging(): Boolean = dragging

    fun isRunning(): Boolean = running

    private fun dragV() = velocity(if (preview) fingers else positions) / width

    fun excludeGesture() {
        if (dragging || heldAnimation) settle(downTarget, if (dragging) dragV() else spring.velocity, null)
        eligible = false
        pointer = -1
    }

    fun configure(
        width: Float,
        limit: Float,
    ) {
        this.width = max(1f, width)
        this.limit = clamp(limit, 0f, 1f)
    }

    fun configureFeel(
        edgeSensitivity: Int,
        edgeDamping: Float,
        edgeStiffness: Float,
    ) {
        this.edgeSensitivity = TouchZoneConfig.clampSensitivity(edgeSensitivity)
        if (!preview) {
            spring.zeta = TouchZoneConfig.clampDamping(edgeDamping)
            spring.omega = TouchZoneConfig.clampStiffness(edgeStiffness)
        }
    }

    fun configurePreview(
        width: Float,
        ratio: Float,
    ) {
        preview = true
        configure(width, if (ratio == 0f) 0f else 1f)
        stretch = if (ratio == 0f) 0f else min(.065f, 1 - ratio) / ratio
        coefficient = if (stretch > 0) .35f / stretch else .35f
        spring.omega = 26f
        spring.zeta = .87f
    }

    fun stop() {
        view.removeCallbacks(frameRunnable)
        running = false
        after = null
        closingTime = -1f
        pointer = -1
        dragging = false
        eligible = false
        heldAnimation = false
    }

    fun snap(progress: Float) {
        stop()
        spring.position = clamp(progress, 0f, limit)
        spring.target = spring.position
        spring.velocity = 0f
        listener.onProgress(spring.position)
    }

    fun animate(
        open: Boolean,
        completion: Runnable?,
    ) = settle(if (open) limit else 0f, if (running) spring.velocity * TouchZoneConfig.SETTLE_VELOCITY_FACTOR else if (open && spring.position <= 0f) TouchZoneConfig.OPEN_INITIAL_VELOCITY else 0f, completion)

    fun closeThen(next: Runnable) {
        stop()
        if (!animationsEnabled(view.context)) {
            snap(0f)
            next.run()
            return
        }
        closingStart = spring.position
        closingTime = 0f
        after = next
        running = true
        lastFrame = System.nanoTime()
        view.postOnAnimation(frameRunnable)
    }

    private fun settle(
        target: Float,
        velocity: Float,
        completion: Runnable?,
    ) {
        stop()
        spring.target = target
        spring.velocity = velocity
        after = completion
        if (!animationsEnabled(view.context) || limit == 0f) {
            spring.position = target
            spring.velocity = 0f
            listener.onProgress(spring.position)
            val done = after
            after = null
            done?.run()
            return
        }
        running = true
        lastFrame = System.nanoTime()
        view.postOnAnimation(frameRunnable)
    }

    private fun frame() {
        if (!running) return
        val now = System.nanoTime()
        val seconds = (now - lastFrame) / 1_000_000_000f
        var more: Boolean
        if (closingTime >= 0) {
            closingTime += seconds
            val t = min(1f, closingTime / .13f)
            spring.position = closingStart * (1 - t * t * (3 - 2 * t))
            spring.velocity = -closingStart * 6 * t * (1 - t) / .13f
            more = t < 1
        } else {
            more = spring.step(seconds)
        }
        if (preview && spring.position < 0) {
            spring.position = 0f
            spring.velocity = 0f
            more = spring.target > 0
        }
        lastFrame = now
        if (!more) running = false
        listener.onProgress(spring.position)
        if (more) {
            view.postOnAnimation(frameRunnable)
        } else {
            val done = after
            after = null
            done?.run()
        }
    }

    /** Safe when interception and touch dispatch deliver the same event twice. */
    fun handle(
        event: MotionEvent,
        canStart: Boolean,
        open: Boolean,
    ): Boolean {
        val action = event.actionMasked
        if (event.eventTime == lastEventTime && action == lastAction && event.x == lastEventX) return consumed
        lastEventTime = event.eventTime
        lastAction = action
        lastEventX = event.x
        consumed = false
        val dir = if (!preview && view.layoutDirection == View.LAYOUT_DIRECTION_RTL) -1f else 1f
        if (action == MotionEvent.ACTION_DOWN) {
            eligible = canStart && limit > 0
            pointer = event.getPointerId(0)
            dragging = false
            samples = 0
            downX = event.x
            downY = event.y
            downTarget = if (preview) spring.position else if (open) limit else 0f
            rawStart = if (preview) unRubber(spring.position, limit, stretch, coefficient) else clamp(spring.position, 0f, limit)
            downVelocity = spring.velocity
            heldAnimation = running && eligible
            if (eligible) {
                view.removeCallbacks(frameRunnable)
                running = false
                closingTime = -1f
                after = null
            }
            sample(event.eventTime, downX * dir)
            return false
        }
        if (pointer < 0) return preview
        val index = event.findPointerIndex(pointer)
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN ||
            index < 0 || action == MotionEvent.ACTION_POINTER_UP
        ) {
            consumed = preview || dragging
            if (dragging || heldAnimation) {
                listener.onRelease(downTarget > 0)
                settle(downTarget, if (dragging) dragV() else spring.velocity, null)
            }
            eligible = false
            pointer = -1
            return consumed
        }
        val x = event.getX(index)
        val dx = (x - downX) * dir
        val dy = event.getY(index) - downY
        val th = if (preview) 5 * density else slop
        if (eligible && !dragging && (abs(dx) > th || abs(dy) > th)) {
            if (abs(dy) > CONE_TAN * abs(dx)) {
                eligible = false
                if (heldAnimation) settle(downTarget, downVelocity, null)
            } else if (action == MotionEvent.ACTION_MOVE && (preview || (open && dx < 0) || (!open && dx > 0))) {
                dragging = true
                heldAnimation = false
                listener.onDragStart()
                view.parent?.requestDisallowInterceptTouchEvent(true)
            } else if (action == MotionEvent.ACTION_MOVE) {
                eligible = false
                if (heldAnimation) settle(downTarget, downVelocity, null)
            }
        }
        if (dragging) {
            val raw = rawStart + dx / width
            spring.position = if (preview) rubber(raw, limit, stretch, coefficient) else clamp(raw, 0f, limit)
            sample(event.eventTime, x * dir)
            listener.onProgress(spring.position)
            consumed = true
        }
        if (action == MotionEvent.ACTION_UP) {
            if (dragging) {
                val fv = velocity(fingers)
                val posLine = limit * TouchZoneConfig.positionThresholdFraction(edgeSensitivity)
                val velLine = TouchZoneConfig.velocityThresholdDp(edgeSensitivity) * density
                val target =
                    if (preview) {
                        if (abs(fv) > 320 * density && abs(dx) > 7 * density) fv > 0
                        else if (abs(dx) > 24 * density) dx > 0
                        else spring.position > limit * .5f
                    } else if (!open) {
                        (fv >= velLine && dx > 0) || spring.position >= posLine
                    } else {
                        !((-fv >= velLine && dx < 0) || (limit - spring.position) >= posLine)
                    }
                val rawV = clamp(fv * TouchZoneConfig.RELEASE_VELOCITY_FACTOR, -TouchZoneConfig.MAX_RELEASE_VELOCITY_PX, TouchZoneConfig.MAX_RELEASE_VELOCITY_PX)
                val v = if (preview) dragV() else if ((target && rawV < 0f) || (!target && rawV > 0f)) 0f else rawV / width
                suppressClickUntil = event.eventTime + 320
                listener.onRelease(target)
                settle(if (target) limit else 0f, v, null)
            } else {
                consumed = (preview && !eligible) || (eligible && event.eventTime < suppressClickUntil)
                if (heldAnimation) settle(downTarget, downVelocity, null)
            }
            pointer = -1
        }
        return consumed
    }

    private fun sample(
        time: Long,
        finger: Float,
    ) {
        if (samples > 0 && times[samples - 1] == time) samples--
        if (samples == times.size) {
            System.arraycopy(times, 1, times, 0, samples - 1)
            System.arraycopy(fingers, 1, fingers, 0, samples - 1)
            System.arraycopy(positions, 1, positions, 0, samples - 1)
            samples--
        }
        times[samples] = time
        fingers[samples] = finger
        positions[samples++] = spring.position * width
    }

    private fun velocity(values: FloatArray): Float {
        if (samples < 2) return 0f
        val last = samples - 1
        val t1 = times[last]
        var start = 0
        while (start < last && t1 - times[start] > 100L) start++
        val netDx = values[last] - values[start]
        if (abs(netDx) < 6f) return 0f
        val dir = if (netDx > 0f) 1f else -1f
        var best = 0f
        for (j in 1..last) {
            val tj = times[j]
            if (t1 - tj > 70L) continue
            for (i in j - 1 downTo 0) {
                val dt = (tj - times[i]).toFloat()
                if (dt > 90f) break
                val segDx = values[j] - values[i]
                if (dt >= 25f && segDx * dir > 0f && abs(segDx) >= 6f) {
                    val v = segDx / dt * 1000f
                    if (abs(v) > abs(best)) best = v
                }
            }
        }
        if (best != 0f) return best
        val dt = (t1 - times[start]).toFloat()
        return if (dt <= 0f) 0f else netDx / dt * 1000f
    }

    companion object {
        private const val CONE_TAN = 1.7320508f

        fun clamp(
            value: Float,
            min: Float,
            max: Float,
        ): Float = max(min, min(max, value))

        fun rubber(
            raw: Float,
            limit: Float,
        ): Float = rubber(raw, limit, .05f, .35f)

        private fun rubber(
            raw: Float,
            limit: Float,
            maxStretch: Float,
            coefficient: Float,
        ): Float {
            val edge = if (raw < 0) 0f else limit
            if (raw >= 0 && raw <= limit) return raw
            val stretch = maxStretch * (1 - 1 / (1 + abs(raw - edge) * coefficient))
            return edge + stretch.withSign(raw - edge)
        }

        private fun unRubber(
            shown: Float,
            limit: Float,
            stretch: Float,
            coefficient: Float,
        ): Float {
            if (stretch <= 0) return clamp(shown, 0f, limit)
            val edge = if (shown < 0) 0f else limit
            if (shown >= 0 && shown <= limit) return shown
            val distance = min(stretch * .998f, abs(shown - edge))
            return edge + ((1 / (1 - distance / stretch) - 1) / coefficient).withSign(shown - edge)
        }

        fun animationsEnabled(context: Context): Boolean =
            runCatching { Animations.areAnimationsEnabled(context) }.getOrElse { Animations.areSystemAnimationsEnabled(context) }
    }
}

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

/**
 * One frame clock, gesture recognizer and geometry model for both drawer surfaces.
 *
 * 1:1 Kotlin port of jpdict's DrawerMotionController (the real drawer there and
 * its settings-page preview share this engine; here it drives the preview, and
 * its [Geometry] also drives the real drawer's content transforms).
 * Necessary adaptations: jpdict's DrawerStyleSettings.Mode is AnkiDroid's
 * [DrawerMode], and the system animator-scale check reuses
 * [Animations.areSystemAnimationsEnabled] instead of a local copy. Geometry
 * gives FULL_PAGE a .028 scale depth (jpdict has 0 there) so every mode
 * scales the page as a whole; OVERLAY and PUSH sink the page to .86 around
 * its centre, and every mode shades the page up to .56 of black, strictly
 * in proportion to the clamped open fraction (ken's rules, 2026-12-07).
 */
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

    /** Reused output; the preview scales the same real-window geometry. */
    class Geometry {
        var pageX = 0f
        var pageScale = 0f
        var menuX = 0f
        var menuY = 0f
        var menuScale = 0f
        var shade = 0f
        var fraction = 0f

        fun update(
            mode: DrawerMode,
            progress: Float,
            limit: Float,
            width: Float,
            density: Float,
            viewportWidth: Float = width,
        ) {
            fraction = if (limit <= 0) 0f else clamp(progress / limit, 0f, 1f)
            val r = if (viewportWidth > 0f) clamp(width / viewportWidth, 0f, 1f) else 1f
            pageX = if (mode == DrawerMode.OVERLAY) 0f else width * progress
            pageScale = 1f - .14f * r * fraction
            menuX = -width * (1 - progress)
            menuY = 0f
            menuScale = 1f
            shade = .25f * fraction
            if (mode == DrawerMode.PUSH) {
                menuX = -12 * density * (1 - fraction)
                menuY = 10 * density * (1 - fraction)
                menuScale = 1 - .042f * (1 - fraction)
            }
        }
    }

    val spring = Spring()
    private val frameRunnable = Runnable { frame() }
    private val density: Float = view.resources.displayMetrics.density
    private val slop: Float = ViewConfiguration.get(view.context).scaledTouchSlop.toFloat()
    private val times = LongArray(18)
    private val fingers = FloatArray(18)
    private val positions = FloatArray(18)
    private var width = 1f
    private var limit = 1f
    private var sensitivity = TouchZoneConfig.DEFAULT_SENSITIVITY
    private var downX = 0f
    private var downY = 0f
    private var rawStart = 0f
    private var downTarget = 0f
    private var downVelocity = 0f
    private var stretch = .05f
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

    fun excludeGesture() {
        if (dragging || heldAnimation) settle(downTarget, spring.velocity, null)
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
        sensitivity: Int,
        damping: Float,
        stiffness: Float,
    ) {
        this.sensitivity = TouchZoneConfig.clampSensitivity(sensitivity)
        if (!preview) {
            spring.zeta = TouchZoneConfig.clampDamping(damping)
            spring.omega = TouchZoneConfig.clampStiffness(stiffness)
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
    ) {
        val velocity =
            if (running) {
                spring.velocity
            } else if (open) {
                .8f
            } else {
                -.8f
            }
        settle(if (open) limit else 0f, velocity, completion)
    }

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
            downTarget =
                if (preview) {
                    spring.position
                } else if (open) {
                    limit
                } else {
                    0f
                }
            rawStart = unRubber(spring.position, limit, stretch, coefficient)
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
                settle(downTarget, spring.velocity, null)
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
            if (abs(dy) >= abs(dx)) {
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
            spring.position = rubber(rawStart + dx / width, limit, stretch, coefficient)
            sample(event.eventTime, x * dir)
            spring.velocity = velocity(if (preview) fingers else positions) / width
            listener.onProgress(spring.position)
            consumed = true
        }
        if (action == MotionEvent.ACTION_UP) {
            if (dragging) {
                val fingerVelocity = velocity(fingers)
                val posLine = limit * TouchZoneConfig.positionThresholdFraction(sensitivity)
                val velLine = TouchZoneConfig.velocityThresholdDp(sensitivity) * density
                val target =
                    if (preview) {
                        if (abs(fingerVelocity) > 320 * density && abs(dx) > 7 * density) fingerVelocity > 0
                        else if (abs(dx) > 24 * density) dx > 0
                        else spring.position > limit * .5f
                    } else if (!open) {
                        (fingerVelocity >= velLine && dx > 0) || spring.position >= posLine
                    } else {
                        !((-fingerVelocity >= velLine && dx < 0) || (limit - spring.position) >= posLine)
                    }
                val velocity =
                    if (preview) {
                        spring.velocity
                    } else {
                        clamp(
                            fingerVelocity * TouchZoneConfig.RELEASE_VELOCITY_FACTOR,
                            -TouchZoneConfig.MAX_RELEASE_VELOCITY_PX,
                            TouchZoneConfig.MAX_RELEASE_VELOCITY_PX,
                        ) / width
                    }
                suppressClickUntil = event.eventTime + 320
                listener.onRelease(target)
                settle(if (target) limit else 0f, velocity, null)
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
        var first = last
        while (first > 0 && times[last] - times[first - 1] <= 95) first--
        val elapsed = times[last] - times[first]
        return if (elapsed > 0) (values[last] - values[first]) * 1000 / elapsed else 0f
    }

    companion object {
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

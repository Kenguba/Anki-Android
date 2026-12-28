// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.os.PowerManager
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.graphics.ColorUtils
import com.ichi2.anki.common.style.ShareStyleTokens as S
import kotlin.math.PI
import kotlin.math.sin

/**
 * Borderless circular water-fill progress view with an animated dual-sine lake-surface wave.
 * Idle state draws nothing (no water, no gray ring); syncing state fills with rising translucent
 * blue water driven by real progress (0..100) and fades smoothly back to idle on completion.
 */
class SyncWaterFillView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {
    var progress: Int = 0
        private set

    var isSyncing: Boolean = false
        private set

    private var displayedProgress: Float = 0f
    private var wavePhase: Float = 0f
    private val clipPath = Path()
    private val wavePath = Path()
    private val backWavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val frontWavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private var waveAnimator: ValueAnimator? = null
    private var levelAnimator: ValueAnimator? = null

    private fun isDarkSurface(): Boolean = ColorUtils.calculateLuminance(S.clCard(context)) < 0.35

    private fun updateWaveColors() {
        val dark = isDarkSurface()
        val base = S.clPri(context)
        backWavePaint.color = ColorUtils.setAlphaComponent(base, if (dark) 0x55 else 0x48)
        frontWavePaint.color = ColorUtils.setAlphaComponent(base, if (dark) 0x99 else 0x85)
    }

    internal fun canAnimate(): Boolean =
        (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled()) &&
            context.getSystemService(PowerManager::class.java)?.isPowerSaveMode != true &&
            S.widgetStrokeWidthPx(context) == 0

    fun setSyncState(running: Boolean, pct: Int = -1) {
        if (!running) {
            isSyncing = false
            progress = 0
            displayedProgress = 0f
            wavePhase = 0f
            levelAnimator?.cancel()
            levelAnimator = null
            animate().cancel()
            stopWave()
            alpha = 1f
            visibility = GONE
            invalidate()
            return
        }

        val target = if (pct in 0..100) pct else progress.coerceIn(0, 100)
        val wasRunning = isSyncing
        isSyncing = true
        progress = target
        if (!wasRunning) updateWaveColors()
        animate().cancel()
        alpha = 1f
        if (visibility != VISIBLE) visibility = VISIBLE

        if (!wasRunning || !isAttachedToWindow || width <= 0 || !canAnimate()) {
            levelAnimator?.cancel()
            displayedProgress = target.toFloat()
            if (!canAnimate()) wavePhase = 0f
            invalidate()
        } else {
            levelAnimator?.cancel()
            levelAnimator =
                ValueAnimator.ofFloat(displayedProgress, target.toFloat()).apply {
                    duration = S.DU_300
                    interpolator = S.ezMain()
                    addUpdateListener {
                        displayedProgress = it.animatedValue as Float
                        if (waveAnimator?.isRunning != true) invalidate()
                    }
                    start()
                }
        }
        startWave()
    }

    private fun startWave() {
        if (!canAnimate()) { stopWave(); wavePhase = 0f; return }
        if (waveAnimator?.isRunning == true || !isAttachedToWindow) return
        waveAnimator =
            ValueAnimator.ofFloat(0f, (2.0 * PI).toFloat()).apply {
                duration = WAVE_PERIOD_MS
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    wavePhase = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
    }

    private fun stopWave() {
        waveAnimator?.cancel()
        waveAnimator = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isSyncing && visibility == VISIBLE) startWave()
    }

    override fun onDetachedFromWindow() {
        stopWave()
        levelAnimator?.cancel()
        animate().cancel()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        clipPath.reset()
        val r = minOf(w, h) / 2f
        if (r > 0f) clipPath.addCircle(w / 2f, h / 2f, r, Path.Direction.CW)
    }

    override fun onDraw(canvas: Canvas) {
        if (!isSyncing || visibility != VISIBLE) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val frac = (MIN_FILL_FRAC + (displayedProgress.coerceIn(0f, 100f) / 100f) * (MAX_SYNC_FILL_FRAC - MIN_FILL_FRAC)).coerceIn(MIN_FILL_FRAC, MAX_SYNC_FILL_FRAC)
        val baseY = h * (1f - frac)
        val amp = if (canAnimate()) (h * 0.065f).coerceAtLeast(1.5f) else 0f

        canvas.save()
        canvas.clipPath(clipPath)
        drawWave(canvas, w, h, baseY, amp * 0.85f, -wavePhase * 0.85f + 1.4f, backWavePaint)
        drawWave(canvas, w, h, baseY, amp, wavePhase, frontWavePaint)
        canvas.restore()
    }

    private fun drawWave(
        canvas: Canvas,
        w: Float,
        h: Float,
        baseY: Float,
        amp: Float,
        phase: Float,
        paint: Paint,
    ) {
        wavePath.reset()
        val step = (w / 16f).coerceAtLeast(2f)
        wavePath.moveTo(0f, h)
        var x = 0f
        while (x <= w + step) {
            val clampedX = x.coerceAtMost(w)
            val rad = (clampedX / w) * (2.0 * PI) + phase
            val y = baseY + (sin(rad) * amp).toFloat()
            wavePath.lineTo(clampedX, y)
            x += step
        }
        wavePath.lineTo(w, h)
        wavePath.close()
        canvas.drawPath(wavePath, paint)
    }

    companion object {
        const val WAVE_PERIOD_MS = 2800L
        const val MIN_FILL_FRAC = 0.16f
        const val MAX_SYNC_FILL_FRAC = 0.90f
    }
}

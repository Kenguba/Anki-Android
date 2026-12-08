// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.drawer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import com.ichi2.anki.settings.enums.DrawerMode
import kotlin.math.max
import com.ichi2.anki.common.android.R as CommonR

/**
 * Lightweight native scene: no query, clipboard, WebView, or second physics engine.
 *
 * 1:1 Kotlin port of jpdict's DrawerPreviewView, including its forest home-page
 * scene (drawn by [DrawerWaterfallPreview]) and the fixed 20%-reveal card
 * thumbnails. Necessary adaptations: jpdict's AppTheme resolves through
 * [DrawerPalette] (dark values mapped to AnkiDroid's theme), and the preview's
 * content description comes from string resources.
 */
@SuppressLint("ViewConstructor") // Programmatically created scenes, never inflated from XML.
class DrawerPreviewView(
    context: Context,
    private val interactive: Boolean,
) : View(context) {
    fun interface ProgressListener {
        fun changed(progress: Float)
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val phone = RectF()
    private val clip = Path()
    private val pageClip = Path()
    private val geometry = DrawerMotionController.Geometry()
    private val motion: DrawerMotionController
    private var mode = DrawerMode.FULL_PAGE
    private var limit = 1f
    private var ratio = 100f
    private var travel = 0f
    private var scale = 0f
    private var density: Float
    private var open = true
    private var touching = false
    private var modeChange: Runnable? = null
    private var touchX = 0f
    private var touchY = 0f
    private var aura = 0f
    private var auraTime = 0L
    private var touchAura: Bitmap? = null
    private var cardAura: Shader? = null
    private var progressListener: ProgressListener? = null
    private var waterfall: DrawerWaterfallPreview? = null
    private var menuGradient: Shader? = null
    private var thumbnailMenu: Shader? = null
    private var thumbnailHome: Shader? = null
    private var thumbnailFrame: Shader? = null
    private var thumbnailLines: Shader? = null

    init {
        density = resources.displayMetrics.density
        if (interactive) {
            touchAura = createTouchAura()
            cardAura =
                RadialGradient(
                    0f,
                    0f,
                    75.6f * density,
                    0x2af5b446,
                    0x00f5b446,
                    Shader.TileMode.CLAMP,
                )
        }
        isClickable = interactive
        isFocusable = interactive
        contentDescription = context.getString(CommonR.string.drawer_preview_description)
        if (!interactive) importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        motion =
            DrawerMotionController(
                this,
                object : DrawerMotionController.Listener {
                    override fun onProgress(progress: Float) {
                        val wf = waterfall
                        if (wf != null && !touching) {
                            if (motion.isRunning()) wf.pause() else wf.resume()
                        }
                        invalidate()
                        progressListener?.changed(this@DrawerPreviewView.progress())
                    }

                    override fun onDragStart() {}

                    override fun onRelease(open: Boolean) {
                        this@DrawerPreviewView.open = open
                    }
                },
            )
        updateColors()
    }

    private fun updateColors() {
        val dark = DrawerPalette.isDark(context)
        menuGradient =
            android.graphics.LinearGradient(
                0f,
                0f,
                max(1f, travel),
                max(1f, phone.height()),
                if (dark) DrawerPalette.color(context, 0xff40516b.toInt()) else 0xffe9f0fa.toInt(),
                if (dark) DrawerPalette.color(context, 0xff293950.toInt()) else 0xffdce7f7.toInt(),
                Shader.TileMode.CLAMP,
            )
        if (!interactive) {
            thumbnailMenu =
                gradient(
                    156f,
                    if (dark) {
                        intArrayOf(
                            DrawerPalette.color(context, 0xff536e90.toInt()),
                            DrawerPalette.color(context, 0xff496080.toInt()),
                            DrawerPalette.color(context, 0xff435874.toInt()),
                        )
                    } else {
                        intArrayOf(0xffe9f0fa.toInt(), 0xffe2ebf8.toInt(), 0xffdce7f7.toInt())
                    },
                    floatArrayOf(0f, .64f, 1f),
                )
            thumbnailHome =
                gradient(
                    160f,
                    if (dark) {
                        intArrayOf(
                            DrawerPalette.color(context, 0xff8b95a2.toInt()),
                            DrawerPalette.color(context, 0xff6d7785.toInt()),
                            DrawerPalette.color(context, 0xff5f6975.toInt()),
                        )
                    } else {
                        intArrayOf(0xfffcfcfc.toInt(), 0xffedf1f6.toInt(), 0xffdce3ed.toInt())
                    },
                    floatArrayOf(0f, .6f, 1f),
                )
            thumbnailFrame =
                gradient(
                    160f,
                    if (dark) {
                        intArrayOf(
                            DrawerPalette.color(context, 0xff0e1b2e.toInt()),
                            DrawerPalette.color(context, 0xff111f31.toInt()),
                        )
                    } else {
                        intArrayOf(0xffd9e4f3.toInt(), 0xffcbd9ec.toInt())
                    },
                    null,
                )
            thumbnailLines =
                gradient(
                    90f,
                    if (dark) {
                        intArrayOf(
                            DrawerPalette.color(context, 0xffacbfd9.toInt()),
                            DrawerPalette.color(context, 0xff95accb.toInt()),
                        )
                    } else {
                        intArrayOf(0xffa4bcda.toInt(), 0xff8faacb.toInt())
                    },
                    null,
                )
        }
        invalidate()
    }

    private fun gradient(
        angle: Float,
        colors: IntArray,
        stops: FloatArray?,
    ): Shader {
        val radians = Math.toRadians(angle.toDouble())
        val x = kotlin.math.sin(radians).toFloat()
        val y = -kotlin.math.cos(radians).toFloat()
        val extent = max(1f, kotlin.math.abs(phone.width() * x) + kotlin.math.abs(phone.height() * y)) / 2
        return android.graphics.LinearGradient(
            phone.width() / 2 - x * extent,
            phone.height() / 2 - y * extent,
            phone.width() / 2 + x * extent,
            phone.height() / 2 + y * extent,
            colors,
            stops,
            Shader.TileMode.CLAMP,
        )
    }

    fun setProgressListener(listener: ProgressListener?) {
        progressListener = listener
    }

    fun setWaterfallPreview(waterfall: DrawerWaterfallPreview?) {
        this.waterfall = waterfall
        invalidate()
    }

    fun progress(): Float = DrawerMotionController.clamp(motion.progress(), 0f, 1f) * ratio / 100f

    fun show(
        mode: DrawerMode,
        percent: Int,
        animate: Boolean,
    ) {
        if (animate && interactive) {
            modeChange =
                Runnable {
                    show(mode, percent, false)
                    motion.snap(0f)
                    motion.animate(open, null)
                }
            motion.closeThen(modeChange!!)
            return
        }
        modeChange = null
        this.mode = mode
        ratio = DrawerMotionController.clamp(percent.toFloat(), 0f, 100f)
        limit = if (ratio == 0f) 0f else 1f
        travel = phone.width() * ratio / 100f
        motion.configurePreview(travel, ratio / 100f)
        open = limit > 0
        updateColors()
        motion.snap(if (open) limit else 0f)
    }

    fun seek(percent: Int) {
        open = percent > 0 && limit > 0
        motion.snap(if (ratio == 0f) 0f else percent / ratio)
    }

    fun pause() {
        touching = false
        motion.snap(motion.progress())
    }

    override fun onSizeChanged(
        w: Int,
        h: Int,
        oldw: Int,
        oldh: Int,
    ) {
        val c = resources.configuration
        val inset = if (c.screenWidthDp <= 365) 12f else 14f
        val width =
            if (interactive) {
                val base =
                    if (c.screenHeightDp <= 740) {
                        153
                    } else if (c.screenWidthDp <= 365) {
                        162
                    } else {
                        174
                    }
                base * density
            } else {
                w - inset * density
            }
        val height =
            if (interactive) {
                val base =
                    if (c.screenHeightDp <= 740) {
                        154
                    } else if (c.screenWidthDp <= 365) {
                        164
                    } else {
                        173
                    }
                base * density
            } else {
                h - inset * density
            }
        val top = if (interactive) (if (c.screenHeightDp <= 740) 34 else 36) * density else (h - height) / 2
        phone.set((w - width) / 2, top, (w + width) / 2, top + height)
        if (interactive) phone.inset(6 * density, 6 * density)
        val realWidth = resources.displayMetrics.widthPixels.toFloat()
        scale = phone.width() / realWidth
        travel = phone.width() * ratio / 100f
        updateColors()
        motion.configurePreview(travel, ratio / 100f)
        if (!motion.isRunning() && !motion.isDragging()) motion.snap(if (open) limit else 0f)
        clip.reset()
        clip.addRoundRect(phone, (if (interactive) 23 else 7) * density, (if (interactive) 23 else 7) * density, Path.Direction.CW)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (phone.isEmpty) return
        paint.style = Paint.Style.FILL
        paint.shader = null
        if (!interactive) {
            drawThumbnail(canvas)
            return
        }
        val now = android.os.SystemClock.uptimeMillis()
        val target = if (touching && motion.isDragging()) 1f else 0f
        aura =
            if (DrawerMotionController.animationsEnabled(context)) {
                DrawerMotionController.clamp(aura + (target * 2 - 1) * (now - auraTime) / 160f, 0f, 1f)
            } else {
                target
            }
        auraTime = now
        if (aura > 0 && aura < 1) postInvalidateOnAnimation()
        drawAura(canvas, false)
        val glow =
            if (touching && motion.isDragging() && limit > 0) {
                DrawerMotionController.clamp((motion.progress() / limit - .5f) * 12.5f, 0f, 1f)
            } else {
                0f
            }
        val centerX = width / 2f
        val centerY = height / 2f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density * .65f
        for (i in 0 until 2) {
            val inner = i == 0
            val dark = DrawerPalette.isDark(context)
            val baseAlpha = if (inner) (if (dark) 0x16 else 0x2e) else (if (dark) 0x13 else 0x22)
            val alpha = if (inner) Math.round(baseAlpha + (0x48 - baseAlpha) * glow) else baseAlpha
            paint.color = (alpha shl 24) or (if (inner && glow > 0) 0xffd187 else 0xc8d2e4)
            if (inner && glow > 0) paint.setShadowLayer(12 * density * glow, 0f, 0f, 0x44ffb947)
            val radius = density * (if (inner) 112f else 157.5f) * (if (inner) 1 + .015f * glow else 1f)
            canvas.drawCircle(centerX, centerY, radius, paint)
            paint.clearShadowLayer()
        }
        paint.style = Paint.Style.FILL
        paint.color = if (DrawerPalette.isDark(context)) 0x18ffb51c else 0x18006bff
        canvas.drawCircle(20 * density, 20 * density, 11 * density, paint)
        paint.color = DrawerPalette.color(context, DrawerPalette.ACCENT)
        canvas.drawCircle(20 * density, 20 * density, 4.5f * density, paint)
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 11 * density
        paint.color = DrawerPalette.ink(context, DrawerPalette.MUTED)
        canvas.drawText("L I V E  P R E V I E W", 36 * density, 24 * density, paint)
        paint.color = if (DrawerPalette.isDark(context)) 0x38435e7c else 0x28405f8f
        val rim = (if (interactive) 6 else 5) * density
        val rimRadius = (if (interactive) 29 else 14) * density
        canvas.drawRoundRect(
            phone.left - rim - density,
            phone.top - rim - density,
            phone.right + rim + density,
            phone.bottom + rim + 2 * density,
            rimRadius,
            rimRadius,
            paint,
        )
        paint.setShadowLayer(6 * density, 0f, 4 * density, if (DrawerPalette.isDark(context)) 0x44030b15 else 0x20426388)
        paint.color = DrawerPalette.color(context, DrawerPalette.RIM)
        canvas.drawRoundRect(phone.left - rim, phone.top - rim, phone.right + rim, phone.bottom + rim, rimRadius, rimRadius, paint)
        paint.clearShadowLayer()
        canvas.withClip(clip) {
            canvas.translate(phone.left, phone.top)
            geometry.update(
                mode,
                DrawerMotionController.clamp(motion.progress(), 0f, 100 / max(1f, ratio)),
                limit,
                travel,
                this@DrawerPreviewView.density * scale,
            )
            canvas.drawColor(DrawerPalette.color(context, DrawerPalette.STAGE))
            if (mode == DrawerMode.PUSH) drawMenu(canvas)
            drawPage(canvas)
            if (geometry.shade > 0) {
                paint.color = ((255 * geometry.shade).toInt() shl 24) or 0x020813
                canvas.drawRect(geometry.pageX, 0f, phone.width(), phone.height(), paint)
            }
            if (mode != DrawerMode.PUSH) drawMenu(canvas)
        }
        drawAura(canvas, true)
    }

    private fun drawAura(
        canvas: Canvas,
        front: Boolean,
    ) {
        if (aura <= 0) return
        canvas.withTranslation(touchX, touchY) {
            paint.alpha = Math.round(255 * aura * (if (front) .85f else 1f))
            if (front) {
                val auraBitmap = touchAura!!
                canvas.drawBitmap(auraBitmap, -auraBitmap.width / 2f, -auraBitmap.height / 2f, paint)
            } else {
                paint.shader = cardAura
                canvas.drawCircle(0f, 0f, 105 * this@DrawerPreviewView.density, paint)
                paint.shader = null
            }
            paint.alpha = 255
        }
    }

    private fun createTouchAura(): Bitmap {
        val size = Math.round(122 * density)
        val bitmap = createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.translate(size / 2f, size / 2f)
        canvas.scale(density, density)
        paint.color = 0x0bffc261
        canvas.drawCircle(0f, 0f, 35.5f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = 0x7cf9c06a
        paint.setShadowLayer(35f, 0f, 0f, 0x4cffc261)
        canvas.drawCircle(0f, 0f, 25f, paint)
        paint.clearShadowLayer()
        paint.style = Paint.Style.FILL
        paint.color = 0xffffffff.toInt()
        paint.shader = RadialGradient(0f, 0f, 17.85f, 0x2bffd77d, 0x00ffd77d, Shader.TileMode.CLAMP)
        canvas.drawCircle(0f, 0f, 25.5f, paint)
        paint.shader = null
        paint.color = 0xfffff2cf.toInt()
        paint.setShadowLayer(14f, 0f, 0f, 0xffffc86c.toInt())
        canvas.drawCircle(0f, 0f, 6.5f, paint)
        paint.clearShadowLayer()
        return bitmap
    }

    /** HTML selector illustrations use a fixed 20% reveal, independent of the saved live progress. */
    private fun drawThumbnail(canvas: Canvas) {
        val width = phone.width()
        val height = phone.height()
        val reveal = width * .2f
        paint.color = 0xffffffff.toInt()
        paint.shader = thumbnailFrame
        canvas.drawRoundRect(0f, 0f, getWidth().toFloat(), getHeight().toFloat(), 11 * density, 11 * density, paint)
        paint.shader = null
        paint.color = if (DrawerPalette.isDark(context)) 0x18bdd3ef else 0x408aa3c4
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        canvas
            .drawRoundRect(
                density / 2,
                density / 2,
                getWidth() - density / 2,
                getHeight() - density / 2,
                11 * density,
                11 * density,
                paint,
            )
        paint.style = Paint.Style.FILL
        canvas.save()
        canvas.clipPath(clip)
        canvas.translate(phone.left, phone.top)
        paint.color = 0xffffffff.toInt()
        paint.shader = thumbnailHome
        canvas.drawRect(0f, 0f, width, height, paint)
        canvas.save()
        if (mode != DrawerMode.PUSH) canvas.translate(-reveal, 0f)
        paint.shader = thumbnailMenu
        val radius = if (mode == DrawerMode.FULL_PAGE) 0f else 6 * density
        if (mode == DrawerMode.OVERLAY) {
            paint.shader = null
            paint.color = 0x4b061426
            paint.setShadowLayer(9 * density, 4 * density, 0f, 0x4b061426)
            canvas.drawRoundRect(0f, 0f, width, height, radius, radius, paint)
            paint.clearShadowLayer()
            paint.color = 0xffffffff.toInt()
            paint.shader = thumbnailMenu
        }
        canvas.drawRoundRect(0f, 0f, width, height, radius, radius, paint)
        val left = 13 * density + (if (mode == DrawerMode.PUSH) 0f else reveal)
        val available = width - left - 8 * density
        paint.shader = thumbnailLines
        for (i in 0 until 3) {
            val y = (height - 27 * density) / 2 + i * 11 * density
            val fraction =
                if (i == 0) {
                    .64f
                } else if (i == 1) {
                    .55f
                } else {
                    .47f
                }
            canvas.drawRoundRect(left, y, left + available * fraction, y + 5 * density, 10 * density, 10 * density, paint)
        }
        canvas.restore()
        if (mode == DrawerMode.PUSH) {
            val edge = width - reveal
            paint.shader = null
            paint.color = 0x4b061426
            paint.setShadowLayer(9 * density, -4 * density, 0f, 0x4b061426)
            canvas.drawRoundRect(edge, 0f, edge + width, height, 6 * density, 6 * density, paint)
            paint.clearShadowLayer()
            paint.color = 0xffffffff.toInt()
            paint.shader = thumbnailHome
            canvas.drawRoundRect(edge, 0f, edge + width, height, 6 * density, 6 * density, paint)
        }
        paint.shader = null
        canvas.restore()
    }

    private fun drawPage(canvas: Canvas) {
        val shift = geometry.pageX - if (mode == DrawerMode.PUSH) (1 - geometry.pageScale) * phone.width() / 2 else 0f
        canvas.withTranslation(shift, 0f) {
            val density = this@DrawerPreviewView.density
            val pivotX = if (mode == DrawerMode.FULL_PAGE) 0f else phone.width() / 2
            canvas.scale(geometry.pageScale, geometry.pageScale, pivotX, phone.height() / 2)
            val radius = if (mode == DrawerMode.FULL_PAGE) 0f else 18 * density * scale * geometry.fraction
            paint.color = if (DrawerPalette.isDark(context)) 0xff122036.toInt() else 0xffced8e5.toInt()
            canvas.drawRoundRect(-3 * density, 0f, phone.width(), phone.height(), radius, radius, paint)
            paint.color = DrawerPalette.color(context, DrawerPalette.PAPER)
            canvas.drawRoundRect(0f, 0f, phone.width(), phone.height(), radius, radius, paint)
            val wf = waterfall
            if (interactive && wf != null) {
                if (radius > 0f) {
                    pageClip.reset()
                    pageClip.addRoundRect(0f, 0f, phone.width(), phone.height(), radius, radius, Path.Direction.CW)
                    canvas.withClip(pageClip) { wf.draw(canvas, phone.width(), phone.height()) }
                } else {
                    wf.draw(canvas, phone.width(), phone.height())
                }
            }
            if (interactive) {
                paint.color = 0xfff4f6fd.toInt()
                paint.textSize = 9 * density
                paint.typeface = Typeface.DEFAULT_BOLD
                paint.setShadowLayer(4 * density, 0f, density, 0x990b2125.toInt())
                val baseline = phone.height() * .42f + paint.textSize
                canvas.drawText("光落林间", 10 * density, baseline, paint)
                canvas.drawText("开启今日学习", 10 * density, baseline + paint.textSize * 1.3f, paint)
                paint.clearShadowLayer()
            } else {
                for (i in 0 until 3) {
                    paint.color = if (DrawerPalette.isDark(context)) 0xffb0bed0.toInt() else 0xffb7cae4.toInt()
                    val y = phone.height() * (.28f + i * .2f)
                    canvas.drawRoundRect(
                        phone.width() * .22f,
                        y,
                        phone.width() * (if (i == 1) .65f else .76f),
                        y + 4 * density,
                        2 * density,
                        2 * density,
                        paint,
                    )
                }
            }
        }
    }

    private fun drawMenu(canvas: Canvas) {
        if (motion.progress() <= 0) return
        canvas.withTranslation(geometry.menuX, geometry.menuY) {
            val density = this@DrawerPreviewView.density
            canvas.scale(geometry.menuScale, geometry.menuScale, 0f, phone.height() / 2)
            canvas.clipRect(0f, 0f, travel, phone.height())
            paint.color = 0xffffffff.toInt()
            paint.shader = menuGradient
            val radius = if (mode == DrawerMode.FULL_PAGE) 0f else 8 * density * scale
            canvas.drawRoundRect(0f, 0f, travel, phone.height(), radius, radius, paint)
            paint.shader = null
            if (interactive) {
                paint.color = DrawerPalette.ink(context, DrawerPalette.INK)
                paint.textSize = 12 * density
                paint.typeface = Typeface.DEFAULT_BOLD
                canvas.drawText("JPDict", 12 * density, 25 * density, paint)
            }
            val count = if (interactive) 5 else 3
            for (i in 0 until count) {
                val y = phone.height() * (if (interactive) .23f + i * .135f else .22f + i * .22f)
                val shift = -(1 - geometry.fraction) * (3 + i * 2.4f) * density * scale
                val rowHeight = phone.height() * .105f
                if (interactive) {
                    paint.color = if (DrawerPalette.isDark(context)) 0x143f5678 else 0x70ffffff
                    canvas.drawRoundRect(
                        10 * density + shift,
                        y,
                        travel - 10 * density + shift,
                        y + rowHeight,
                        6 * density,
                        6 * density,
                        paint,
                    )
                    paint.color = if (DrawerPalette.isDark(context)) 0xffa4bad5.toInt() else 0xff8faacb.toInt()
                    canvas.drawRoundRect(
                        17 * density + shift,
                        y + (rowHeight - 7 * density) / 2,
                        24 * density + shift,
                        y + (rowHeight + 7 * density) / 2,
                        2 * density,
                        2 * density,
                        paint,
                    )
                }
                paint.color = if (DrawerPalette.isDark(context)) 0xff91a9c6.toInt() else 0xff95b0d2.toInt()
                val left = if (interactive) 31 * density else travel * .18f
                val factor =
                    if (i == 2) {
                        .77f
                    } else if (i == 4) {
                        .66f
                    } else {
                        .60f
                    }
                val right = travel * factor
                canvas.drawRoundRect(
                    left + shift,
                    y + rowHeight * .4f,
                    right + shift,
                    y + rowHeight * .4f + (if (interactive) 4f else 4.5f) * density,
                    3 * density,
                    3 * density,
                    paint,
                )
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            auraTime = android.os.SystemClock.uptimeMillis()
            modeChange?.run()
            touching = true
            if (waterfall != null) waterfall?.pause()
        }
        if (!touching) return false
        touchX = event.x
        touchY = event.y
        invalidate()
        val consumed = motion.handle(event, true, open)
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            touching = false
            if (!consumed) performClick()
            if (waterfall != null && !motion.isRunning()) waterfall?.resume()
        } else if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
            touching = false
            if (waterfall != null && !motion.isRunning()) waterfall?.resume()
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        open = !open && limit > 0
        motion.animate(open, null)
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (interactive) {
            info.className = "android.widget.Button"
            info.isCheckable = true
            AccessibilityNodeInfoCompat.wrap(info).setChecked(
                if (open) AccessibilityNodeInfoCompat.CHECKED_STATE_TRUE else AccessibilityNodeInfoCompat.CHECKED_STATE_FALSE,
            )
        }
    }

    override fun onDetachedFromWindow() {
        motion.stop()
        waterfall?.pause()
        super.onDetachedFromWindow()
    }
}

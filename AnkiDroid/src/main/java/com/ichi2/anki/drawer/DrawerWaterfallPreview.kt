// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.drawer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withSave
import com.ichi2.anki.R
import com.ichi2.anki.common.time.TimeManager
import java.time.Instant
import java.time.ZoneId
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Native port of Sunbeam's pool and soft fireflies; the existing forest has no waterfall.
 *
 * 1:1 Kotlin port of jpdict's DrawerWaterfallPreview, including the forest
 * artwork (R.drawable.drawer_preview_forest, copied from jpdict unchanged).
 */
class DrawerWaterfallPreview(
    private val context: Context,
    private val target: View,
) : Runnable {
    private var forest: Bitmap? = BitmapFactory.decodeResource(context.resources, R.drawable.drawer_preview_forest)
    private var released = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val source = Rect()
    private val destination = RectF()
    private val path = Path()
    private val pool = Pool()
    private val flies = Array(28) { FloatArray(9) }
    private val sprites = arrayOfNulls<Bitmap>(2)
    private val light = PorterDuffXfermode(PorterDuff.Mode.ADD)
    private val weather = Weather()
    private var backdrop: Bitmap? = null
    private var worldBottom = 0f
    private var scale = 0f
    private var started = 0L
    private var elapsed = 0L
    private var running = false
    private var animated = false

    init {
        sprites[0] = sprite(132, 228, 42, 188, 244, 88, 222, 250, 138)
        sprites[1] = sprite(218, 172, 38, 242, 212, 88, 250, 232, 142)
        val random = Rng(88217)
        for (i in flies.indices) {
            val f = flies[i]
            if (i < 14) {
                f[0] = (i % 4 - 1.5f) * 112 + (random.next() - .5f) * 84
                f[1] = -355f + (i / 4) * 72 + (random.next() - .5f) * 48
                f[8] = 1.15f + random.next() * .72f
            } else if (i < 22) {
                val band = (i - 14) / 2
                f[0] = (if (i % 2 == 0) -1 else 1) * (86 + band * 28 + (random.next() - .5f) * 36)
                f[1] = -122f + band * 40 + (random.next() - .5f) * 30
                f[8] = 1.32f + random.next() * .76f
            } else {
                f[0] = (if (i % 2 == 0) -1 else 1) * (80 + random.next() * 142)
                f[1] = 42 + random.next() * 64
                f[8] = 1.45f + random.next() * .78f
            }
            f[2] = 11 + random.next() * 19
            f[3] = 7 + random.next() * 13
            f[4] = .36f + random.next() * .44f
            f[5] = .30f + random.next() * .40f
            f[6] = random.next() * TAU
            f[7] = 1.3f + random.next() * 1.4f
        }
    }

    fun resume() {
        if (running || released) return
        animated = DrawerMotionController.animationsEnabled(context)
        running = true
        started = SystemClock.uptimeMillis()
        target.postOnAnimation(this)
    }

    fun pause() {
        if (running && animated) elapsed += SystemClock.uptimeMillis() - started
        running = false
        target.removeCallbacks(this)
    }

    fun release() {
        released = true
        pause()
        backdrop?.recycle()
        backdrop = null
        forest?.recycle()
        forest = null
        for (i in sprites.indices) {
            sprites[i]?.recycle()
            sprites[i] = null
        }
        pool.release()
    }

    fun draw(
        canvas: Canvas,
        width: Float,
        height: Float,
    ) {
        draw(canvas, width, height, TimeManager.time.intTimeMS())
    }

    fun draw(
        canvas: Canvas,
        width: Float,
        height: Float,
        wallTime: Long,
    ) {
        if (released || width <= 0 || height <= 0) return
        val w = maxOf(1, width.roundToInt())
        val h = maxOf(1, height.roundToInt())
        var back = backdrop
        if (back == null || back.isRecycled || back.width != w || back.height != h) {
            back?.recycle()
            back = createBitmap(w, h, Bitmap.Config.ARGB_8888)
            backdrop = back
            val background = Canvas(back)
            paint.color = 0xffffffff.toInt()
            val forestBitmap = forest
            if (forestBitmap != null) {
                val crop = maxOf(width / forestBitmap.width, height / forestBitmap.height)
                val cw = width / crop
                val ch = height / crop
                source.set(
                    ((forestBitmap.width - cw) / 2).roundToInt(),
                    ((forestBitmap.height - ch) / 2).roundToInt(),
                    ((forestBitmap.width + cw) / 2).roundToInt(),
                    ((forestBitmap.height + ch) / 2).roundToInt(),
                )
                destination.set(0f, 0f, w.toFloat(), h.toFloat())
                background.drawBitmap(forestBitmap, source, destination, paint)
            } else {
                background.drawColor(0xff173833.toInt())
            }
            scale = width / 540
            worldBottom = height / (2 * scale)
            pool.resize(worldBottom, width / context.resources.displayMetrics.density / 540 * 1.35f)
        }
        var time = (elapsed + (if (running && animated) SystemClock.uptimeMillis() - started else 0)) / 1000f
        if (running) time = floor(time * 30) / 30
        paint.color = 0xffffffff.toInt()
        canvas.drawBitmap(back, 0f, 0f, paint)
        canvas.withClip(0f, 0f, width, height) {
            canvas.translate(width / 2, height / 2)
            canvas.scale(scale, scale)
            pool.draw(canvas, time * .68f)
            weather.update(wallTime)
            canvas.drawColor(weather.tint, PorterDuff.Mode.MULTIPLY)
            if (weather.rain > 0) canvas.drawColor(rgba(12f, 30f, 42f, weather.rain * 38))
            drawFlies(canvas, time)
            weather.draw(canvas, time, worldBottom)
        }
    }

    private fun drawFlies(
        canvas: Canvas,
        t: Float,
    ) {
        paint.xfermode = light
        for (i in flies.indices) {
            val f = flies[i]
            val x = f[0] + sin(t * f[4] + f[6]) * f[2] + cos(t * .28f + f[6] * 1.7f) * f[2] * .4f
            val y = f[1] + cos(t * f[5] + f[6]) * f[3] + sin(t * .22f + f[6] * 2.1f) * f[3] * .4f
            val glow = .24f + .54f * pow(.5f + .5f * sin(t * f[7] + f[6]), 1.45)
            val r = f[8] * (4.2f + glow * 2)
            paint.color = 0xffffffff.toInt()
            paint.alpha = (min(.64f, glow * .78f) * 255).roundToInt()
            destination.set(x - r, y - r, x + r, y + r)
            canvas.drawBitmap(sprites[i % 2]!!, null, destination, paint)
            paint.color = if (i % 2 == 0) 0xffd2f67a.toInt() else 0xfff6de7e.toInt()
            paint.alpha = (min(.36f, glow * .42f) * .82f * 255).roundToInt()
            canvas.drawCircle(x, y, f[8] * (.38f + glow * .14f), paint)
            if (y > 36 && y < 124) {
                val ry = if (y < 94) 95 + (94 - y) * .5f else y + 6
                val shift = sin(t * 3.1f + i * 1.9f) * 2.2f
                val rx = f[8] * (3.2f + glow * 1.5f)
                val rh = f[8] * (.95f + glow * .42f)
                paint.color = 0xffffffff.toInt()
                paint.alpha = (min(.2f, glow * .22f) * 255).roundToInt()
                destination.set(x + shift - rx, ry - rh, x + shift + rx, ry + rh)
                canvas.drawBitmap(sprites[i % 2]!!, null, destination, paint)
            }
        }
        paint.xfermode = null
        paint.color = 0xffffffff.toInt()
    }

    /** The HTML pool's cached perspective grids, noise, refraction and moving wave crests. */
    private inner class Pool {
        private var image: Bitmap? = null
        private var width = 0
        private var height = 0
        private var span = 0f
        private var lastTime = -1f
        private var pixels = IntArray(0)
        private var u = FloatArray(0)
        private var depth = FloatArray(0)
        private var radial = FloatArray(0)
        private var mask = FloatArray(0)
        private var plume = FloatArray(0)
        private var y3d = FloatArray(0)
        private val crests = Array(28) { FloatArray(6) }

        init {
            val random = Rng(90421)
            for (i in crests.indices) {
                val lane = i % 5
                val c = crests[i]
                c[0] =
                    if (lane == 0) {
                        -135 + random.next() * 90
                    } else if (lane == 1) {
                        -55 + (random.next() - .5f) * 65
                    } else if (lane == 2) {
                        -10 + (random.next() - .5f) * 85
                    } else if (lane == 3) {
                        65 + (random.next() - .5f) * 90
                    } else {
                        -95 + random.next() * 210
                    }
                c[1] = (c[0] + 12) * .36f + (random.next() - .5f) * 42
                c[2] = random.next()
                c[3] = .12f + random.next() * .1f
                c[4] = 20 + random.next() * 38
                c[5] = .35f + random.next() * .6f
            }
        }

        fun release() {
            image?.recycle()
            image = null
            width = 0
            height = 0
            lastTime = -1f
            pixels = IntArray(0)
            u = FloatArray(0)
            depth = FloatArray(0)
            radial = FloatArray(0)
            mask = FloatArray(0)
            plume = FloatArray(0)
            y3d = FloatArray(0)
        }

        fun resize(
            bottom: Float,
            resolution: Float,
        ) {
            span = maxOf(180f, bottom - 86 + 8)
            width = maxOf(128, min(320, (556 * resolution).roundToInt()))
            height = maxOf(72, min(380, (width * span / 556 * .85f).roundToInt()))
            image?.recycle()
            image = createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val size = width * height
            pixels = IntArray(size)
            u = FloatArray(size)
            depth = FloatArray(size)
            radial = FloatArray(size)
            mask = FloatArray(size)
            plume = FloatArray(size)
            y3d = FloatArray(size)
            for (py in 0 until height) {
                val wy = 86 + (py + .5f) / height * span
                val z = maxOf(.006f, (wy - 86) / 260)
                for (px in 0 until width) {
                    val i = py * width + px
                    val wx = -278 + (px + .5f) / width * 556
                    val bank = bank(wx)
                    mask[i] = smooth(bank - 3, bank + 6, wy)
                    y3d[i] = pow(z, .52) * 26
                    depth[i] = clamp((wy - 92) / 310)
                    u[i] = (wx + 8) / (165 * (.52f + z * .58f))
                    radial[i] = hypot((wx + 4) * .15f, maxOf(0f, wy - 92) * .95f) * .14f
                    val dx = (wx - (-4 + z * 14)) / (158 + z * 130)
                    plume[i] = min(1.1f, (exp(-dx * dx * 1.04) * exp(-z * 1.6)).toFloat())
                }
            }
            lastTime = -1f
        }

        fun draw(
            canvas: Canvas,
            t: Float,
        ) {
            reflect(canvas, t)
            if (lastTime != t) {
                val flow = t * 1.02f
                for (i in pixels.indices) {
                    if (mask[i] < .004f) continue
                    val a = u[i]
                    val y = y3d[i]
                    val p = plume[i]
                    val d = depth[i]
                    val warp = (NOISE.fast(a * 1.5 + 17, y * .48 - t * .26) - .5f) * .6f
                    val w1 = 1 - abs2(2 * NOISE.fast(a * 1.65 + warp * .55 + 11, y * 1.85 - flow * .72 + radial[i] * .55) - 1)
                    val w2 = 1 - abs2(2 * NOISE.fast(a * 2.95 - warp * .45 + 47, y * 2.9 - flow * .95 + radial[i] * .35) - 1)
                    val w3 = NOISE.fast(a * 5.6 + 83, y * 4.4 - flow * 1.18 + warp * .75)
                    val ridge = pow(clamp(w1 * .52f + w2 * .34f + w3 * .14f), 1.8)
                    val trough = smooth(.45f, .15f, w1 * .55f + w2 * .45f)
                    val glint = smooth(.6f, .86f, ridge * .65f + w3 * .35f) * (.32f + p * .48f + (1 - d) * .2f)
                    val cell = 1 - abs2(2 * NOISE.fast(a * 2.9 + warp * .6 + 29, y * 2.15 - flow * .8) - 1)
                    val fine = NOISE.fast(a * 5.8 - warp * .5 + 71, y * 3.6 - flow * 1.05)
                    val lace = smooth(.47f - p * .24f, .77f - p * .15f, cell * .58f + fine * .42f) * p
                    var r = 37 - trough * 15 + ridge * 39
                    var g = 79 - trough * 15 + ridge * 37
                    var b = 73 - trough * 13 + ridge * 41
                    val shallow = smooth(.32f, .92f, d)
                    if (shallow > .01f) {
                        val refract = (ridge - .35f) * .11f
                        val pu = a + refract
                        val py = y + refract * .75f
                        val ca = 1 - abs2(2 * NOISE.fast(pu * 5.2 + 13, py * 1.75 + 7) - 1)
                        val cb = 1 - abs2(2 * NOISE.fast(pu * 11.2 - 29, py * 3.6 + 19) - 1)
                        val pebble = NOISE.fast((pu * 22 + 5).toDouble(), py * 6.8 - 11)
                        val shape = smooth(.22f, .78f, ca * .54f + cb * .32f + pebble * .14f)
                        val hue = NOISE.fast(pu * 3.4 + 41, py * 1.1 - 17)
                        val visibility = shallow * (.8f - ridge * .48f)
                        r = mix(r, 24 + shape * (42 + hue * 30), visibility)
                        g = mix(g, 52 + shape * (42 + (1 - hue) * 18), visibility)
                        b = mix(b, 26 + shape * (24 + (1 - hue) * 16), visibility)
                    }
                    pixels[i] =
                        rgba(r + lace * 84 + glint * 58, g + lace * 75 + glint * 52, b + lace * 78 + glint * 56, mask[i] * .96f * 255)
                }
                image!!.setPixels(pixels, 0, width, 0, 0, width, height)
                lastTime = t
            }
            paint.color = 0xffffffff.toInt()
            destination.set(-278f, 86f, 278f, 86 + span)
            canvas.drawBitmap(image!!, null, destination, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            for (i in crests.indices) {
                val c = crests[i]
                val age = (t * c[3] + c[2]) % 1
                val z = pow(age, 1.32)
                val y = 98 + z * 175
                val x = c[0] + c[1] * z + sin(age * TAU + i) * 9 * z
                val half = c[4] * (.36f + z * .92f)
                val bow = 1 + z * 2.5f
                val alpha = sin(age * Math.PI) * (.1f + c[5] * .14f) * (1 - z * .25f)
                paint.color = if (c[5] > .68f) rgba(206f, 236f, 228f, alpha * 255) else rgba(116f, 178f, 168f, alpha * 255)
                paint.strokeWidth = .6f + z * 1.1f
                path.reset()
                path.moveTo(x - half, y - bow * .35f)
                path.cubicTo(x - half * .3f, y + bow, x + half * .3f, y + bow, x + half, y - bow * .35f)
                canvas.drawPath(path, paint)
            }
            paint.style = Paint.Style.FILL
        }

        private fun reflect(
            canvas: Canvas,
            t: Float,
        ) {
            val back = backdrop ?: return
            canvas.withSave {
                path.reset()
                path.moveTo(-270f, worldBottom)
                var x = -270
                while (x <= 282) {
                    path.lineTo(x.toFloat(), bank(x.toFloat()) + 1)
                    x += 12
                }
                path.lineTo(270f, worldBottom)
                path.close()
                canvas.clipPath(path)
                val step = maxOf(1.8f, 1.6f / scale)
                var y = 92f
                while (y < min(worldBottom, 270f)) {
                    val dist = y - 94
                    val sy = (92 - dist * 1.25f + worldBottom) * scale
                    if (sy >= 0 && sy < back.height - 2) {
                        val drift =
                            sin(y * .28f - t * 1.8f) * (1.5f + dist * .03f) +
                                (NOISE.fast(y * .14 - t * .25, t * .18) - .5f) * 7
                        val fade = (1 - smooth(124f, 264f, y)) * .18f
                        source.set(0, sy.toInt(), back.width, min(back.height, sy.toInt() + 2))
                        destination.set(-280 + drift, y, 280 + drift, y + step + .25f)
                        paint.color = 0xffffffff.toInt()
                        paint.alpha = (fade * 255).roundToInt()
                        canvas.drawBitmap(back, source, destination, paint)
                    }
                    y += step
                }
                paint.color = 0xffffffff.toInt()
            }
        }
    }

    /** Local weather changes independently of the retained animation clock and app theme. */
    private class Weather {
        private val random = java.util.Random()
        private val drops = Array(96) { FloatArray(4) }
        private var next = 0L
        private var changed = 0L
        private var sampled = Long.MIN_VALUE
        private var from = 0f
        private var to = 0f
        var rain = 0f
            private set
        var tint = 0
            private set
        private val brush = Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            for (drop in drops) {
                drop[0] = random.nextFloat()
                drop[1] = random.nextFloat() * 20
                drop[2] = random.nextFloat()
                drop[3] = random.nextFloat()
            }
        }

        fun update(now: Long) {
            if (sampled != now / 1000) {
                sampled = now / 1000
                val local = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalTime()
                tint =
                    tintAt(
                        local.hour + local.minute / 60f +
                            local.second / 3600f,
                    )
            }
            if (next == 0L || now >= next || now < changed) {
                from = rain
                to = if (random.nextFloat() < .4f) .35f + random.nextFloat() * .65f else 0f
                changed = now
                next = now + 300_000 + random.nextInt(600_001)
            }
            rain = mix(from, to, smooth(0f, 20_000f, (now - changed).toFloat()))
        }

        fun draw(
            canvas: Canvas,
            t: Float,
            bottom: Float,
        ) {
            if (rain <= .005f) return
            val wind = -26 + sin(t * .11f) * 12
            for (i in drops.indices) {
                val d = drops[i]
                if (i > rain * drops.size) continue
                val speed = 200 + d[2] * 330
                val landing = 94 + d[3] * maxOf(0f, bottom - 94)
                val flight = (landing + bottom + 20) / speed
                val age = (t + d[1]) % (flight + .55f)
                var x = d[0] * 540 - 270
                val depth = .4f + d[2] * .6f
                brush.strokeWidth = .55f + d[2] * .8f
                brush.style = Paint.Style.STROKE
                if (age < flight) {
                    val y = -bottom - 20 + age * speed
                    var length = 8 + d[2] * 16
                    length = min(length, landing - y)
                    x += wind * (age - flight)
                    brush.color = rgba(167f, 212f, 216f, depth * rain * 150)
                    canvas.drawLine(x, y, x + wind * length / speed, y + length, brush)
                } else {
                    val hit = (age - flight) / .55f
                    val r = (2 + hit * 18) * depth
                    brush.color = rgba(187f, 226f, 218f, (1 - hit) * rain * 110)
                    canvas.drawOval(x - r, landing - r * .16f, x + r, landing + r * .16f, brush)
                }
            }
        }

        companion object {
            private val HOURS = intArrayOf(0, 3, 5, 7, 10, 12, 15, 18, 20, 24)

            // Opaque multiply filters preserve the forest's colors and alpha.
            private val FILTERS =
                intArrayOf(
                    0xff515b73.toInt(),
                    0xff454d63.toInt(),
                    0xff8a95a4.toInt(),
                    0xfffff9f0.toInt(),
                    0xfff7f7f7.toInt(),
                    0xffffffff.toInt(),
                    0xfffffcf8.toInt(),
                    0xffd5cdc9.toInt(),
                    0xff66718b.toInt(),
                    0xff515b73.toInt(),
                )

            fun tintAt(hourIn: Float): Int {
                var hour = hourIn
                hour = ((hour % 24) + 24) % 24
                var i = 0
                while (i < HOURS.size - 2 && hour >= HOURS[i + 1]) i++
                val t = smooth(HOURS[i].toFloat(), HOURS[i + 1].toFloat(), hour)
                val a = FILTERS[i]
                val b = FILTERS[i + 1]
                return rgba(
                    mix(((a shr 16) and 255).toFloat(), ((b shr 16) and 255).toFloat(), t),
                    mix(((a shr 8) and 255).toFloat(), ((b shr 8) and 255).toFloat(), t),
                    mix((a and 255).toFloat(), (b and 255).toFloat(), t),
                    255f,
                )
            }
        }
    }

    override fun run() {
        if (!running) return
        target.invalidate()
        target.postDelayed(this, if (animated) 33 else 60_000)
    }

    companion object {
        private const val TAU = (Math.PI * 2).toFloat()
        private val NOISE = Noise(271828)

        private fun sprite(
            ro: Int,
            go: Int,
            bo: Int,
            rm: Int,
            gm: Int,
            bm: Int,
            rc: Int,
            gc: Int,
            bc: Int,
        ): Bitmap {
            val pixels = IntArray(64 * 64)
            for (y in 0 until 64) {
                for (x in 0 until 64) {
                    val dist = hypot((x + .5f - 32).toDouble(), (y + .5f - 32).toDouble()).toFloat() / 32
                    if (dist >= 1) continue
                    val core = exp(-dist * dist * 24) * .74f
                    val corona = exp(-dist * dist * 7.8).toFloat() * .56f
                    val halo = pow(1 - dist, 2.2) * .38f
                    val tc = clamp(core * 1.25f)
                    val tm = clamp(corona * 1.3f)
                    pixels[y * 64 + x] =
                        rgba(
                            mix(mix(ro.toFloat(), rm.toFloat(), tm), rc.toFloat(), tc),
                            mix(mix(go.toFloat(), gm.toFloat(), tm), gc.toFloat(), tc),
                            mix(mix(bo.toFloat(), bm.toFloat(), tm), bc.toFloat(), tc),
                            min(.92f, core + corona + halo) * 255,
                        )
                }
            }
            return Bitmap.createBitmap(pixels, 64, 64, Bitmap.Config.ARGB_8888)
        }

        private fun bank(x: Float): Float = 92 + smooth(-180f, 180f, x) * 4 + (NOISE.fast(x * .014 + 4.2, 2.7) - .5f) * 6

        private fun clamp(value: Float): Float = maxOf(0f, min(1f, value))

        private fun smooth(
            a: Float,
            b: Float,
            value: Float,
        ): Float {
            val t = clamp((value - a) / (b - a))
            return t * t * (3 - 2 * t)
        }

        private fun mix(
            a: Float,
            b: Float,
            t: Float,
        ): Float = a + (b - a) * t

        private fun sin(x: Float): Float = kotlin.math.sin(x)

        private fun sin(x: Double): Float = kotlin.math.sin(x).toFloat()

        private fun cos(x: Float): Float = kotlin.math.cos(x)

        private fun cos(x: Double): Float = kotlin.math.cos(x).toFloat()

        private fun pow(
            x: Float,
            n: Double,
        ): Float = Math.pow(x.toDouble(), n).toFloat()

        private fun abs2(x: Float): Float = kotlin.math.abs(x)

        private fun rgba(
            r: Float,
            g: Float,
            b: Float,
            a: Float,
        ): Int =
            (clamp(a / 255) * 255).roundToInt() shl 24 or
                ((clamp(r / 255) * 255).roundToInt() shl 16) or
                ((clamp(g / 255) * 255).roundToInt() shl 8) or
                (clamp(b / 255) * 255).roundToInt()

        private class Rng(
            seedIn: Int,
        ) {
            private var seed = seedIn

            fun next(): Float {
                seed += 0x6d2b79f5
                var t = (seed xor (seed ushr 15)) * (1 or seed)
                t = (t + ((t xor (t ushr 7)) * (61 or t))) xor t
                return ((t xor (t ushr 14)).toLong() and 0xffffffffL).toFloat() / 4294967296f
            }
        }

        private class Noise(
            seed: Int,
        ) {
            private val table = FloatArray(512 * 512)

            init {
                val r = Rng(seed)
                for (i in table.indices) table[i] = r.next()
            }

            fun fast(
                x: Double,
                y: Double,
            ): Float {
                val ix = floor(x).toInt()
                val iy = floor(y).toInt()
                var u = (x - ix).toFloat()
                var v = (y - iy).toFloat()
                u = u * u * (3 - 2 * u)
                v = v * v * (3 - 2 * v)
                val a = (iy and 511) * 512
                val b = ((iy + 1) and 511) * 512
                return mix(
                    mix(table[a + (ix and 511)], table[a + ((ix + 1) and 511)], u),
                    mix(table[b + (ix and 511)], table[b + ((ix + 1) and 511)], u),
                    v,
                )
            }
        }
    }
}

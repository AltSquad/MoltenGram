package dev.supergooey.materialglass.glass

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.os.Build
import android.util.LruCache
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal class GlassSdfData(
    val shader: BitmapShader,
    val texWidth: Int,
    val texHeight: Int,
    val padFrac: Float,
    val rangePx: Float,
    /** Deepest interior point normalized in [-1, 1] relative to shape half-size. */
    val anchorNormX: Float = 0f,
    val anchorNormY: Float = 0f,
    /** Safe interior radius as a fraction of min(halfWidth, halfHeight). */
    val anchorRadiusFrac: Float = 0f,
)

/**
 * Exact Signed Distance Field generator using the 2-pass Felzenszwalb-Huttenlocher
 * 1D squared Euclidean Distance Transform over a padded 96x96 canvas.
 *
 * Positive values lie inside the shape, negative values lie outside, normalized
 * to [0, 1] (0.5 = boundary) and encoded as opaque ARGB_8888 grayscale so Adreno
 * and Mali drivers never hit ALPHA_8 RuntimeShader quirks.
 */
internal object GlassSdf {
    const val TEX_SIZE = 96
    const val PAD_FRAC = 0.30f
    private const val INF = 1.0e20f
    private const val INF_THRESHOLD = INF * 0.5f
    private const val CACHE_SIZE = 64

    private val cache = LruCache<String, GlassSdfData>(CACHE_SIZE)

    val dummy: GlassSdfData by lazy {
        val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        bmp.setPixel(0, 0, Color.argb(255, 0, 0, 0))
        val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shader.filterMode = BitmapShader.FILTER_MODE_NEAREST
        }
        GlassSdfData(
            shader = shader,
            texWidth = 1,
            texHeight = 1,
            padFrac = PAD_FRAC,
            rangePx = 1f,
        )
    }

    private class Scratch {
        val count = TEX_SIZE * TEX_SIZE
        val maskBitmap = Bitmap.createBitmap(TEX_SIZE, TEX_SIZE, Bitmap.Config.ARGB_8888)
        val maskCanvas = Canvas(maskBitmap)
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        }
        val pixels = IntArray(count)
        val alpha = IntArray(count)
        val outSq = FloatArray(count)
        val inSq = FloatArray(count)
        val f = FloatArray(TEX_SIZE)
        val d = FloatArray(TEX_SIZE)
        val v = IntArray(TEX_SIZE)
        val z = FloatArray(TEX_SIZE + 1)
    }

    private val scratchLocal = object : ThreadLocal<Scratch>() {
        override fun initialValue(): Scratch = Scratch()
    }

    private const val SIZE_QUANT_PX = 8f

    private fun quantizePx(value: Float): Int =
        (((value / SIZE_QUANT_PX).roundToInt()).coerceAtLeast(1) * SIZE_QUANT_PX.toInt())

    private fun cacheKey(key: String, widthPx: Float, heightPx: Float): String =
        "$key|${quantizePx(widthPx)}x${quantizePx(heightPx)}"

    fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            cache.evictAll()
        } else if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            cache.trimToSize(CACHE_SIZE / 4)
        }
    }

    fun get(key: String, widthPx: Float, heightPx: Float): GlassSdfData? {
        if (widthPx <= 0.5f || heightPx <= 0.5f) return null
        return cache.get(cacheKey(key, widthPx, heightPx))
    }

    fun fromPath(key: String?, path: Path, widthPx: Float, heightPx: Float): GlassSdfData {
        if (widthPx <= 0.5f || heightPx <= 0.5f) return dummy
        val fullKey = if (key != null) cacheKey(key, widthPx, heightPx) else null
        if (fullKey != null) {
            cache.get(fullKey)?.let { return it }
        }

        val s = scratchLocal.get() ?: Scratch()
        val n = TEX_SIZE
        val paddedW = widthPx * (1f + 2f * PAD_FRAC)
        val paddedH = heightPx * (1f + 2f * PAD_FRAC)
        val stepX = paddedW / n
        val stepY = paddedH / n
        val avgStep = 0.5f * (stepX + stepY)
        val scaleX = n / paddedW
        val scaleY = n / paddedH

        s.maskBitmap.eraseColor(Color.TRANSPARENT)
        s.maskCanvas.save()
        s.maskCanvas.scale(scaleX, scaleY)
        s.maskCanvas.translate(widthPx * PAD_FRAC, heightPx * PAD_FRAC)
        s.maskCanvas.drawPath(path, s.maskPaint)
        s.maskCanvas.restore()

        s.maskBitmap.getPixels(s.pixels, 0, n, 0, 0, n, n)

        var anyInside = false
        var anyOutside = false
        val total = s.count
        for (i in 0 until total) {
            val a = (s.pixels[i] ushr 24) and 0xFF
            s.alpha[i] = a
            if (a >= 128) {
                anyInside = true
                s.outSq[i] = INF
                s.inSq[i] = 0f
            } else {
                anyOutside = true
                s.outSq[i] = 0f
                s.inSq[i] = INF
            }
        }
        if (!anyInside || !anyOutside) {
            return dummy
        }

        edt2d(s.outSq, n, stepX, stepY, s)
        edt2d(s.inSq, n, stepX, stepY, s)

        val rangePx = maxOf(widthPx, heightPx) * 0.5f
        val invTwoRange = 1f / (2f * rangePx).coerceAtLeast(1e-3f)
        val halfStep = 0.5f * avgStep
        val halfW = widthPx * 0.5f
        val halfH = heightPx * 0.5f

        var maxInDist = 0f
        var maxInX = 0
        var maxInY = 0

        for (y in 0 until n) {
            val row = y * n
            for (x in 0 until n) {
                val i = row + x
                val a = s.alpha[i]
                val sd = if (a in 1..254) {
                    (a / 255f - 0.5f) * avgStep
                } else if (a >= 128) {
                    val dist = sqrt(s.outSq[i]) - halfStep
                    if (dist > maxInDist) {
                        maxInDist = dist
                        maxInX = x
                        maxInY = y
                    }
                    dist
                } else {
                    -(sqrt(s.inSq[i]) - halfStep)
                }
                val norm = (sd * invTwoRange + 0.5f).coerceIn(0f, 1f)
                val v = (norm * 255f).roundToInt().coerceIn(0, 255)
                s.pixels[i] = Color.argb(255, v, v, v)
            }
        }

        val bitmap = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(s.pixels, 0, n, 0, 0, n, n)
        val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shader.filterMode = BitmapShader.FILTER_MODE_NEAREST
        }

        val anchorNormX: Float
        val anchorNormY: Float
        val anchorRadiusFrac: Float
        if (maxInDist > 1.5f) {
            val worldX = ((maxInX + 0.5f) / n - 0.5f) * paddedW
            val worldY = ((maxInY + 0.5f) / n - 0.5f) * paddedH
            anchorNormX = (worldX / halfW).coerceIn(-1f, 1f)
            anchorNormY = (worldY / halfH).coerceIn(-1f, 1f)
            anchorRadiusFrac = ((maxInDist - 1.5f) / minOf(halfW, halfH)).coerceIn(0f, 0.85f)
        } else {
            anchorNormX = 0f
            anchorNormY = 0f
            anchorRadiusFrac = 0f
        }

        val result = GlassSdfData(
            shader = shader,
            texWidth = n,
            texHeight = n,
            padFrac = PAD_FRAC,
            rangePx = rangePx,
            anchorNormX = anchorNormX,
            anchorNormY = anchorNormY,
            anchorRadiusFrac = anchorRadiusFrac,
        )
        if (fullKey != null) {
            cache.put(fullKey, result)
        }
        return result
    }

    private fun edt2d(grid: FloatArray, n: Int, stepX: Float, stepY: Float, s: Scratch) {
        val f = s.f
        val d = s.d
        val v = s.v
        val z = s.z
        val sX2 = stepX * stepX
        val invSX2 = 1f / sX2
        val sY2 = stepY * stepY
        val invSY2 = 1f / sY2

        // Pass 1: columns (Y axis)
        for (x in 0 until n) {
            for (y in 0 until n) {
                f[y] = grid[y * n + x]
            }
            edt1d(f, d, v, z, n, sY2, invSY2)
            for (y in 0 until n) {
                grid[y * n + x] = d[y]
            }
        }

        // Pass 2: rows (X axis)
        for (y in 0 until n) {
            val row = y * n
            for (x in 0 until n) {
                f[x] = grid[row + x]
            }
            edt1d(f, d, v, z, n, sX2, invSX2)
            for (x in 0 until n) {
                grid[row + x] = d[x]
            }
        }
    }

    private fun edt1d(
        f: FloatArray,
        d: FloatArray,
        v: IntArray,
        z: FloatArray,
        n: Int,
        stepSq: Float,
        invStepSq: Float,
    ) {
        var k = 0
        v[0] = 0
        z[0] = -INF
        z[1] = INF
        for (q in 1 until n) {
            val fq = f[q]
            if (fq >= INF_THRESHOLD) continue
            var s: Float
            while (true) {
                val r = v[k]
                val fr = f[r]
                s = if (fr >= INF_THRESHOLD) {
                    -INF
                } else {
                    ((fq - fr) * invStepSq + (q * q - r * r)) / (2f * (q - r))
                }
                if (s <= z[k] && k > 0) {
                    k--
                } else {
                    break
                }
            }
            if (f[v[k]] >= INF_THRESHOLD) {
                v[k] = q
                z[k] = -INF
                z[k + 1] = INF
            } else {
                k++
                v[k] = q
                z[k] = s
                z[k + 1] = INF
            }
        }
        var idx = 0
        for (q in 0 until n) {
            while (z[idx + 1] < q) {
                idx++
            }
            val r = v[idx]
            val delta = q - r
            d[q] = delta * delta * stepSq + f[r]
        }
    }
}

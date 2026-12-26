package dev.supergooey.materialglass.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A spring with a name's worth of meaning, usable in and out of Compose.
 *
 * In Compose, animate with [spec]: a real spring, which carries its velocity
 * through interruptions. That's what the components do, and nothing below
 * replaces it there. For everything else (CSS, a View animator, a design
 * tool, After Effects) there are two stand-ins for a run from rest:
 *
 * - [bezier]: a cubic-bezier and a duration, fitted to the spring's curve.
 *   Within 2% of the travel for every damping ratio from 0.55 up. A bezier
 *   can cross its end only once, so for a bouncier spring it has the
 *   overshoot but not the dip back after it. [bezierError] says how far off.
 * - [easing] over [durationMillis], or [cssLinear]: the curve itself, sampled,
 *   with every bounce.
 *
 * Mass is 1, as in Compose, so [stiffness] and [dampingRatio] are the same
 * numbers [spring] takes.
 *
 * @param dampingRatio over 0; 1 doesn't overshoot, lower bounces.
 */
@Immutable
data class GlassSpring(
    val dampingRatio: Float,
    val stiffness: Float,
    val visibilityThreshold: Float? = null,
) {
    init {
        require(dampingRatio > 0f && stiffness > 0f) { "A spring needs damping and stiffness above 0" }
    }

    /** This spring for a [Float], with its [visibilityThreshold]. */
    fun spec(): SpringSpec<Float> = spring(dampingRatio, stiffness, visibilityThreshold)

    /** This spring for any type, e.g. `specOf<Dp>()`. */
    fun <T> specOf(visibilityThreshold: T? = null): SpringSpec<T> = spring(dampingRatio, stiffness, visibilityThreshold)

    /** Where the spring is [seconds] after starting from rest at 0 toward 1. */
    fun valueAt(seconds: Float): Float {
        if (seconds <= 0f) return 0f
        val w = sqrt(stiffness.toDouble())
        val z = dampingRatio.toDouble()
        val t = seconds.toDouble()
        return when {
            z < 1.0 -> {
                val wd = w * sqrt(1 - z * z)
                1 - exp(-z * w * t) * (cos(wd * t) + z * w / wd * sin(wd * t))
            }
            z == 1.0 -> 1 - (1 + w * t) * exp(-w * t)
            else -> {
                val root = sqrt(z * z - 1)
                val slow = w * (z - root)
                val fast = w * (z + root)
                1 - (fast * exp(-slow * t) - slow * exp(-fast * t)) / (fast - slow)
            }
        }.toFloat()
    }

    /** The highest it gets, from 0 to 1: 1 without a bounce, 1.2 for a fifth past its end. */
    val peak: Float
        get() {
            if (dampingRatio >= 1f) return 1f
            val z = dampingRatio.toDouble()
            return (1 + exp(-Math.PI * z / sqrt(1 - z * z))).toFloat()
        }

    /** How long until it stays within half a percent of its end. */
    val durationMillis: Int
        get() {
            // Backwards from well past the end, in steps of a millisecond at most.
            val span = 60.0 / sqrt(stiffness.toDouble()) / minOf(1.0, dampingRatio.toDouble() * 2)
            val steps = max(2000, (span * 1000).toInt())
            for (i in steps downTo 0) {
                val t = span * i / steps
                if (abs(valueAt(t.toFloat()) - 1f) > SettleTolerance) return (t * 1000).roundToInt()
            }
            return 0
        }

    /** The curve itself as an easing over [durationMillis], every bounce included. */
    val easing: Easing
        get() {
            val seconds = durationMillis / 1000f
            // The last half percent is dropped, so it ends exactly on 1.
            return Easing { f -> if (f >= 1f) 1f else valueAt(f * seconds) }
        }

    /** The cubic-bezier that comes closest to this spring, and how long to run it. */
    val bezier: GlassBezier
        get() = fitBezier(dampingRatio, stiffness)

    /** The furthest [bezier] gets from the spring at any moment, as a fraction of the travel. */
    val bezierError: Float
        get() {
            val curve = bezier
            val easing = curve.easing
            val end = max(durationMillis, curve.durationMillis)
            var worst = 0f
            for (i in 0..ErrorSamples) {
                val ms = end * i / ErrorSamples.toFloat()
                val f = (ms / curve.durationMillis).coerceIn(0f, 1f)
                worst = max(worst, abs(easing.transform(f) - valueAt(ms / 1000f)))
            }
            return worst
        }

    /**
     * The curve as a CSS `linear()` easing with [points] stops, for a
     * transition of [durationMillis].
     */
    fun cssLinear(points: Int = 24): String {
        val easing = easing
        return (0..points).joinToString(prefix = "linear(", postfix = ")") { i ->
            val v = String.format(Locale.ROOT, "%.3f", easing.transform(i / points.toFloat()))
            v.trimEnd('0').trimEnd('.')
        }
    }

    private companion object {
        const val SettleTolerance = 0.005f
        const val ErrorSamples = 400
    }
}

/** A cubic-bezier with its duration: `transition: transform 455ms cubic-bezier(...)`. */
@Immutable
data class GlassBezier(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val durationMillis: Int,
) {
    val easing: Easing get() = CubicBezierEasing(x1, y1, x2, y2)

    fun <T> spec(delayMillis: Int = 0): TweenSpec<T> = tween(durationMillis, delayMillis, easing)

    /** `cubic-bezier(x1, y1, x2, y2)`. The same four numbers make a `PathInterpolator`. */
    val css: String
        get() = listOf(x1, y1, x2, y2).joinToString(prefix = "cubic-bezier(", postfix = ")") {
            String.format(Locale.ROOT, "%.3f", it).trimEnd('0').trimEnd('.')
        }
}

/**
 * A spring's shape depends only on its damping ratio; stiffness just runs it
 * faster, by its square root. So one fitted bezier per damping ratio covers
 * every spring: these minimize the largest distance to the curve. The last
 * number is the duration in seconds at stiffness 1. In between, interpolated.
 */
private val Fits = listOf(
    floatArrayOf(0.40f, 0.309f, 0.193f, 0.318f, 1.866f, 5.33f),
    floatArrayOf(0.45f, 0.303f, 0.201f, 0.297f, 1.742f, 5.45f),
    floatArrayOf(0.50f, 0.298f, 0.212f, 0.275f, 1.630f, 5.59f),
    floatArrayOf(0.55f, 0.304f, 0.252f, 0.222f, 1.517f, 5.91f),
    floatArrayOf(0.60f, 0.292f, 0.234f, 0.196f, 1.433f, 6.10f),
    floatArrayOf(0.65f, 0.282f, 0.230f, 0.186f, 1.363f, 6.27f),
    floatArrayOf(0.70f, 0.268f, 0.213f, 0.180f, 1.303f, 6.41f),
    floatArrayOf(0.75f, 0.256f, 0.194f, 0.181f, 1.250f, 6.48f),
    floatArrayOf(0.80f, 0.242f, 0.164f, 0.190f, 1.195f, 6.45f),
    floatArrayOf(0.85f, 0.229f, 0.074f, 0.309f, 1.000f, 4.94f),
    floatArrayOf(0.90f, 0.228f, 0.102f, 0.238f, 1.000f, 5.61f),
    floatArrayOf(0.95f, 0.227f, 0.146f, 0.177f, 1.020f, 6.52f),
    floatArrayOf(1.00f, 0.226f, 0.170f, 0.149f, 0.997f, 7.00f),
)

private fun fitBezier(dampingRatio: Float, stiffness: Float): GlassBezier {
    val z = dampingRatio.coerceIn(Fits.first()[0], Fits.last()[0])
    val i = Fits.indexOfLast { it[0] <= z + 1e-6f }.coerceIn(0, Fits.size - 2)
    val a = Fits[i]
    val b = Fits[i + 1]
    val t = ((z - a[0]) / (b[0] - a[0])).coerceIn(0f, 1f)
    fun at(k: Int) = a[k] + (b[k] - a[k]) * t
    return GlassBezier(at(1), at(2), at(3), at(4), (at(5) * 1000f / sqrt(stiffness)).roundToInt())
}

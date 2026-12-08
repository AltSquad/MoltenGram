package app.exteraless.components;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Material 3 Expressive Loading Indicator Drawable.
 * Smoothly morphs between 7 expressive geometric shapes (SoftBurst -> Cookie9 -> Pentagon ->
 * Pill -> Sunny -> Cookie4 -> Oval) with a spring-like overshoot curve and continuous rotation,
 * plus interactive pull-to-refresh progress support.
 */
public class Md3ExpressiveLoadingDrawable extends Drawable implements Animatable {

    private static final int SAMPLES = 64;
    private static final int SHAPE_COUNT = 7;
    private static final long MORPH_DURATION_MS = 650L;

    // Precomputed normalized (x, y) contours in [-1, 1] for all 7 M3 Expressive shapes
    private static final float[][][] SHAPES = buildShapes();

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float[] curX = new float[SAMPLES];
    private final float[] curY = new float[SAMPLES];

    private boolean running;
    private long startTimeMs;
    private float pullProgress = 1f;
    private float pullOver = 0f;
    private float baseRotationDeg = 0f;

    public Md3ExpressiveLoadingDrawable(@ColorInt int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
    }

    public void setColor(@ColorInt int color) {
        if (paint.getColor() != color) {
            paint.setColor(color);
            invalidateSelf();
        }
    }

    /**
     * Interactive pull-to-refresh state before releasing.
     * @param progress 0..1 drag progress to trigger threshold
     * @param overPull >=0 extra drag beyond trigger threshold
     */
    public void setPullProgress(float progress, float overPull) {
        this.pullProgress = Math.max(0f, Math.min(1f, progress));
        this.pullOver = Math.max(0f, overPull);
        if (!running) {
            invalidateSelf();
        }
    }

    @Override
    public void start() {
        if (!running) {
            running = true;
            baseRotationDeg = (pullProgress * 110f + pullOver * 140f) % 360f;
            startTimeMs = SystemClock.uptimeMillis();
            invalidateSelf();
        }
    }

    @Override
    public void stop() {
        if (running) {
            running = false;
            invalidateSelf();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public void draw(@NonNull Canvas canvas) {
        Rect b = getBounds();
        if (b.isEmpty()) return;

        float cx = b.exactCenterX();
        float cy = b.exactCenterY();
        float maxRadius = Math.min(b.width(), b.height()) * 0.44f;

        int fromIdx;
        int toIdx;
        float morphT;
        float rotationDeg;
        float scale;

        if (running) {
            long elapsed = Math.max(0L, SystemClock.uptimeMillis() - startTimeMs);
            long step = elapsed / MORPH_DURATION_MS;
            float rawT = (elapsed % MORPH_DURATION_MS) / (float) MORPH_DURATION_MS;
            fromIdx = (int) (step % SHAPE_COUNT);
            toIdx = (fromIdx + 1) % SHAPE_COUNT;
            morphT = springOvershoot(rawT);
            // Continuous spin + expressive quarter-turn acceleration per morph step
            float stepRotation = (step * 90f) + (easeInOutCubic(rawT) * 90f);
            float driftRotation = (elapsed * 0.045f);
            rotationDeg = (baseRotationDeg + stepRotation + driftRotation) % 360f;
            scale = 1f;
        } else {
            fromIdx = 0;
            toIdx = 1;
            morphT = easeInOutCubic(pullProgress);
            rotationDeg = (pullProgress * 110f + pullOver * 140f) % 360f;
            scale = 0.48f + 0.52f * pullProgress;
        }

        float r = maxRadius * scale;
        float[] fx = SHAPES[fromIdx][0];
        float[] fy = SHAPES[fromIdx][1];
        float[] tx = SHAPES[toIdx][0];
        float[] ty = SHAPES[toIdx][1];

        for (int i = 0; i < SAMPLES; i++) {
            curX[i] = (fx[i] + (tx[i] - fx[i]) * morphT) * r;
            curY[i] = (fy[i] + (ty[i] - fy[i]) * morphT) * r;
        }

        path.rewind();
        float startMidX = (curX[SAMPLES - 1] + curX[0]) * 0.5f;
        float startMidY = (curY[SAMPLES - 1] + curY[0]) * 0.5f;
        path.moveTo(startMidX, startMidY);
        for (int i = 0; i < SAMPLES; i++) {
            int next = (i + 1) % SAMPLES;
            float midX = (curX[i] + curX[next]) * 0.5f;
            float midY = (curY[i] + curY[next]) * 0.5f;
            path.quadTo(curX[i], curY[i], midX, midY);
        }
        path.close();

        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(rotationDeg);
        canvas.drawPath(path, paint);
        canvas.restore();

        if (running) {
            invalidateSelf();
        }
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override
    public void setColorFilter(@Nullable ColorFilter colorFilter) {
        paint.setColorFilter(colorFilter);
        invalidateSelf();
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    /**
     * Expressive spring-like curve: snappy acceleration with a subtle ~6% overshoot and smooth settle.
     */
    private static float springOvershoot(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        // Damped harmonic approximation (zeta ~ 0.62, omega ~ 10.5) normalized to [0, 1]
        double decay = Math.exp(-6.2 * t);
        double osc = Math.cos(8.4 * t) + 0.35 * Math.sin(8.4 * t);
        float val = (float) (1.0 - decay * osc);
        // Smooth blend to exact 1.0 near the end
        if (t > 0.85f) {
            float k = (t - 0.85f) / 0.15f;
            val = val + (1f - val) * k * k;
        }
        return val;
    }

    private static float easeInOutCubic(float t) {
        if (t < 0.5f) {
            return 4f * t * t * t;
        }
        float f = -2f * t + 2f;
        return 1f - (f * f * f) * 0.5f;
    }

    private static float[][][] buildShapes() {
        float[][][] out = new float[SHAPE_COUNT][2][SAMPLES];
        for (int i = 0; i < SAMPLES; i++) {
            double theta = (2.0 * Math.PI * i) / SAMPLES;
            double cos = Math.cos(theta);
            double sin = Math.sin(theta);

            // 0: SoftBurst (10-lobed expressive flower)
            double r0 = 0.83 + 0.17 * Math.cos(10.0 * theta);
            out[0][0][i] = (float) (r0 * cos);
            out[0][1][i] = (float) (r0 * sin);

            // 1: Cookie9Sided (9 soft scallops)
            double r1 = 0.87 + 0.13 * Math.cos(9.0 * theta);
            out[1][0][i] = (float) (r1 * cos);
            out[1][1][i] = (float) (r1 * sin);

            // 2: Rounded Pentagon
            double r2 = roundedPolygonRadius(theta, 5, 0.24);
            out[2][0][i] = (float) (r2 * cos);
            out[2][1][i] = (float) (r2 * sin);

            // 3: Pill (rounded capsule)
            double px = cos;
            double py = sin;
            double pillScale = 1.0 / Math.pow(Math.pow(Math.abs(px / 1.02), 3.6) + Math.pow(Math.abs(py / 0.62), 3.6), 1.0 / 3.6);
            out[3][0][i] = (float) (px * pillScale);
            out[3][1][i] = (float) (py * pillScale);

            // 4: Sunny (8-ray expressive sun)
            double r4 = 0.80 + 0.20 * Math.cos(8.0 * theta);
            out[4][0][i] = (float) (r4 * cos);
            out[4][1][i] = (float) (r4 * sin);

            // 5: Cookie4Sided (4-lobed clover)
            double r5 = 0.82 + 0.18 * Math.cos(4.0 * theta);
            out[5][0][i] = (float) (r5 * cos);
            out[5][1][i] = (float) (r5 * sin);

            // 6: Oval
            out[6][0][i] = (float) (0.98 * cos);
            out[6][1][i] = (float) (0.72 * sin);
        }
        return out;
    }

    private static double roundedPolygonRadius(double theta, int sides, double roundness) {
        double sector = (2.0 * Math.PI) / sides;
        double half = sector * 0.5;
        double local = ((theta % sector) + sector) % sector - half;
        double poly = Math.cos(half) / Math.cos(local);
        // Blend sharp polygon with unit circle for smooth M3 Expressive rounded corners
        double r = poly * (1.0 - roundness) + 1.0 * roundness;
        return Math.min(1.0, r * 0.96);
    }
}

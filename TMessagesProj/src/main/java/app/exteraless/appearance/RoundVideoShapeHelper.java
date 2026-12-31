package app.exteraless.appearance;

import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import android.graphics.RectF;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Clean-room shape contour helper for round video messages.
 *
 * Generates smooth, anti-aliased {@link Path} contours for circle, squircle,
 * hexagon, and heart shapes without relying on external shape libraries or
 * per-frame allocations when callers supply a reusable scratch path.
 */
public final class RoundVideoShapeHelper {

    public static final int SHAPE_CIRCLE = 0;
    public static final int SHAPE_SQUIRCLE = 1;
    public static final int SHAPE_HEXAGON = 2;
    public static final int SHAPE_HEART = 3;
    public static final int SHAPE_COUNT = 4;

    private static final int SQUIRCLE_SAMPLES = 96;
    private static final float SQUIRCLE_EXPONENT = 4.0f;
    private static final float HEX_CORNER_RATIO = 0.14f;

    private static final int[] SHAPE_LABEL_RES = {
            R.string.RoundVideoShapeCircle,
            R.string.RoundVideoShapeSquircle,
            R.string.RoundVideoShapeHexagon,
            R.string.RoundVideoShapeHeart
    };

    private static final ThreadLocal<RectF> SCRATCH_RECT = ThreadLocal.withInitial(RectF::new);
    private static final ThreadLocal<Path> SCRATCH_PATH = ThreadLocal.withInitial(Path::new);
    private static final ThreadLocal<Paint> SCRATCH_PAINT = ThreadLocal.withInitial(() -> {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setFilterBitmap(true);
        return p;
    });

    private RoundVideoShapeHelper() {
    }

    /** Returns the active shape clamped to a valid constant, defaulting to circle. */
    public static int getActiveShape() {
        return normalizeShape(AppearanceConfig.getRoundVideoShape());
    }

    /** Normalizes any arbitrary preference value to a valid shape constant. */
    public static int normalizeShape(int shape) {
        if (shape < SHAPE_CIRCLE || shape >= SHAPE_COUNT) {
            return SHAPE_CIRCLE;
        }
        return shape;
    }

    /** Returns {@code true} when a non-circular custom contour is selected. */
    public static boolean isCustomShape() {
        return getActiveShape() != SHAPE_CIRCLE;
    }

    /** Returns the localized human-readable label for a shape constant. */
    @NonNull
    public static String getShapeName(int shape) {
        return LocaleController.getString(SHAPE_LABEL_RES[normalizeShape(shape)]);
    }

    /** Returns a copy of the ordered localized display labels for picker dialogs. */
    @NonNull
    public static String[] getShapeLabels() {
        String[] labels = new String[SHAPE_LABEL_RES.length];
        for (int i = 0; i < SHAPE_LABEL_RES.length; i++) {
            labels[i] = LocaleController.getString(SHAPE_LABEL_RES[i]);
        }
        return labels;
    }

    /**
     * Builds a smooth closed contour inside the given bounds.
     *
     * @param out   destination path (cleared via {@link Path#rewind()})
     * @param shape shape constant ({@link #SHAPE_CIRCLE}..{@link #SHAPE_HEART})
     */
    public static void buildPath(
            @NonNull Path out,
            int shape,
            float left,
            float top,
            float right,
            float bottom
    ) {
        out.rewind();
        float w = right - left;
        float h = bottom - top;
        if (w <= 0f || h <= 0f) {
            return;
        }

        int resolved = normalizeShape(shape);
        float cx = (left + right) * 0.5f;
        float cy = (top + bottom) * 0.5f;
        float rx = w * 0.5f;
        float ry = h * 0.5f;

        switch (resolved) {
            case SHAPE_SQUIRCLE:
                buildSquirclePath(out, cx, cy, rx, ry);
                break;
            case SHAPE_HEXAGON:
                buildHexagonPath(out, cx, cy, Math.min(rx, ry));
                break;
            case SHAPE_HEART:
                buildHeartPath(out, left, top, w, h);
                break;
            case SHAPE_CIRCLE:
            default:
                RectF rect = SCRATCH_RECT.get();
                rect.set(left, top, right, bottom);
                out.addOval(rect, Path.Direction.CW);
                break;
        }
    }

    /** Convenience overload that builds a contour for the currently selected shape. */
    public static void buildActivePath(
            @NonNull Path out,
            float left,
            float top,
            float right,
            float bottom
    ) {
        buildPath(out, getActiveShape(), left, top, right, bottom);
    }

    /**
     * Clips {@code canvas} to the active shape contour if a custom shape is enabled.
     * Callers must pair a {@code true} return value with {@link Canvas#restore()}.
     *
     * @return {@code true} if the canvas was saved and clipped; {@code false} for circle fallback
     */
    public static boolean clipCanvasIfCustom(
            @NonNull Canvas canvas,
            float left,
            float top,
            float right,
            float bottom,
            @Nullable Path scratchPath
    ) {
        int shape = getActiveShape();
        if (shape == SHAPE_CIRCLE || right <= left || bottom <= top) {
            return false;
        }
        Path path = scratchPath != null ? scratchPath : SCRATCH_PATH.get();
        buildPath(path, shape, left, top, right, bottom);
        if (path.isEmpty()) {
            return false;
        }
        canvas.save();
        canvas.clipPath(path);
        return true;
    }

    /**
     * Draws the active shape contour with anti-aliasing enabled, falling back cleanly
     * to {@link Canvas#drawCircle(float, float, float, Paint)} for {@link #SHAPE_CIRCLE}.
     */
    public static void drawActiveShape(
            @NonNull Canvas canvas,
            float cx,
            float cy,
            float radius,
            @Nullable Paint paint,
            @Nullable Path scratchPath
    ) {
        if (radius <= 0f) {
            return;
        }
        Paint drawPaint = paint != null ? paint : SCRATCH_PAINT.get();
        boolean restoreAa = !drawPaint.isAntiAlias();
        if (restoreAa) {
            drawPaint.setAntiAlias(true);
        }
        try {
            int shape = getActiveShape();
            if (shape == SHAPE_CIRCLE) {
                canvas.drawCircle(cx, cy, radius, drawPaint);
                return;
            }
            Path path = scratchPath != null ? scratchPath : SCRATCH_PATH.get();
            buildPath(path, shape, cx - radius, cy - radius, cx + radius, cy + radius);
            if (!path.isEmpty()) {
                canvas.drawPath(path, drawPaint);
            } else {
                canvas.drawCircle(cx, cy, radius, drawPaint);
            }
        } finally {
            if (restoreAa) {
                drawPaint.setAntiAlias(false);
            }
        }
    }

    /**
     * Applies the active shape outline to a {@link android.view.ViewOutlineProvider} outline.
     * Falls back to an oval or rounded-rectangle outline when a contour is non-convex
     * (such as the heart shape) on Android versions that restrict {@link Outline#setConvexPath}.
     */
    public static void applyOutline(@NonNull Outline outline, int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        int shape = getActiveShape();
        if (shape == SHAPE_CIRCLE) {
            outline.setOval(0, 0, width, height);
            return;
        }
        if (shape == SHAPE_SQUIRCLE) {
            // Smooth rounded-rect approximation keeps hardware clip fast and glitch-free.
            float radius = Math.min(width, height) * 0.30f;
            outline.setRoundRect(0, 0, width, height, radius);
            return;
        }
        Path path = SCRATCH_PATH.get();
        buildPath(path, shape, 0f, 0f, width, height);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                outline.setPath(path);
            } else {
                outline.setConvexPath(path);
            }
        } catch (IllegalArgumentException ignored) {
            // Non-convex path (e.g. heart on API < 30): fall back cleanly to oval.
            outline.setOval(0, 0, width, height);
        }
    }

    /** Creates an anti-aliased paint configured for shape masking or background fills. */
    @NonNull
    public static Paint createAntiAliasPaint() {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setFilterBitmap(true);
        paint.setDither(true);
        return paint;
    }

    /**
     * C2-continuous superellipse contour (|x/rx|^p + |y/ry|^p = 1, p = 4).
     */
    private static void buildSquirclePath(@NonNull Path out, float cx, float cy, float rx, float ry) {
        double invExp = 2.0 / SQUIRCLE_EXPONENT;
        double step = (Math.PI * 2.0) / SQUIRCLE_SAMPLES;
        for (int i = 0; i < SQUIRCLE_SAMPLES; i++) {
            double theta = i * step;
            double cosT = Math.cos(theta);
            double sinT = Math.sin(theta);
            float x = cx + (float) (Math.copySign(Math.pow(Math.abs(cosT), invExp), cosT) * rx);
            float y = cy + (float) (Math.copySign(Math.pow(Math.abs(sinT), invExp), sinT) * ry);
            if (i == 0) {
                out.moveTo(x, y);
            } else {
                out.lineTo(x, y);
            }
        }
        out.close();
    }

    /**
     * Regular pointy-top hexagon with smooth quadratic rounded corners.
     */
    private static void buildHexagonPath(@NonNull Path out, float cx, float cy, float radius) {
        float[] vx = new float[6];
        float[] vy = new float[6];
        for (int i = 0; i < 6; i++) {
            double angle = Math.toRadians(60.0 * i - 90.0);
            vx[i] = cx + (float) (Math.cos(angle) * radius);
            vy[i] = cy + (float) (Math.sin(angle) * radius);
        }
        for (int i = 0; i < 6; i++) {
            int prev = (i + 5) % 6;
            int next = (i + 1) % 6;
            float startX = vx[i] + (vx[prev] - vx[i]) * HEX_CORNER_RATIO;
            float startY = vy[i] + (vy[prev] - vy[i]) * HEX_CORNER_RATIO;
            float endX = vx[i] + (vx[next] - vx[i]) * HEX_CORNER_RATIO;
            float endY = vy[i] + (vy[next] - vy[i]) * HEX_CORNER_RATIO;
            if (i == 0) {
                out.moveTo(startX, startY);
            } else {
                out.lineTo(startX, startY);
            }
            out.quadTo(vx[i], vy[i], endX, endY);
        }
        out.close();
    }

    /**
     * Symmetric cubic Bezier heart normalized neatly into the provided bounding box.
     */
    private static void buildHeartPath(@NonNull Path out, float left, float top, float w, float h) {
        float insetX = w * 0.04f;
        float insetY = h * 0.06f;
        float x0 = left + insetX;
        float y0 = top + insetY;
        float bw = w - insetX * 2f;
        float bh = h - insetY * 2f;

        float centerX = x0 + bw * 0.5f;
        float topCleftY = y0 + bh * 0.24f;
        float bottomTipY = y0 + bh * 0.96f;

        out.moveTo(centerX, bottomTipY);
        out.cubicTo(
                x0 + bw * 0.14f, y0 + bh * 0.72f,
                x0, y0 + bh * 0.44f,
                x0, y0 + bh * 0.28f
        );
        out.cubicTo(
                x0, y0 + bh * 0.08f,
                x0 + bw * 0.17f, y0,
                x0 + bw * 0.31f, y0
        );
        out.cubicTo(
                x0 + bw * 0.41f, y0,
                x0 + bw * 0.47f, y0 + bh * 0.08f,
                centerX, topCleftY
        );
        out.cubicTo(
                x0 + bw * 0.53f, y0 + bh * 0.08f,
                x0 + bw * 0.59f, y0,
                x0 + bw * 0.69f, y0
        );
        out.cubicTo(
                x0 + bw * 0.83f, y0,
                x0 + bw, y0 + bh * 0.08f,
                x0 + bw, y0 + bh * 0.28f
        );
        out.cubicTo(
                x0 + bw, y0 + bh * 0.44f,
                x0 + bw * 0.86f, y0 + bh * 0.72f,
                centerX, bottomTipY
        );
        out.close();
    }
}

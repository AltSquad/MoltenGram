package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * What the attach sheet draws itself, under and over its layouts, from {@link AttachSheetMetrics} alone: its one
 * background (never with a layout's alpha), the handle, and the shape the layouts are clipped to while they are switched.
 */
final class AttachSheetChrome {

    /** The radius of the sheet's top corners while it is round (M3 Expressive extra-large corner). */
    static final int CORNER_DP = 28;
    /**
     * How far the sheet's rounded top corner reaches down from its edge and in from its side: covers the full
     * 28dp M3 Expressive arc cleanly in every density.
     */
    static final int CORNER_EXTENT_DP = 32;

    private final Drawable background;
    private final int backgroundPaddingTop;
    private final Paint cornerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint surfacePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path clipPath = new Path();
    private final float[] clipRadii = new float[8];
    private float clipPathTop = Float.NaN, clipPathRadius, clipPathLeft, clipPathRight, clipPathBottom;
    private final Path surfacePath = new Path();
    private final float[] surfaceRadii = new float[8];
    private float surfacePathTop = Float.NaN, surfacePathRadius, surfacePathLeft, surfacePathRight, surfacePathBottom;

    AttachSheetChrome(@NonNull Drawable background, int backgroundPaddingTop) {
        this.background = background;
        this.backgroundPaddingTop = backgroundPaddingTop;
    }

    /**
     * The sheet's background from its edge down past the container's bottom, opaque wherever its color is; as the sheet
     * squares at the top of the screen its corners fill in, except {@code hole}, which a layout covers itself. Then the
     * handle.
     */
    void drawBehind(@NonNull Canvas canvas, @NonNull AttachSheetMetrics m, int width, float handleAlpha, int handleColor, @Nullable RectF hole) {
        final int top = Math.round(m.sheetTop);
        if (hole == null) {
            drawBackground(canvas, m, width, top);
        } else {
            // around a layout that covers the hole itself (see ChatAttachAlert#getSheetBackgroundHole): in rectangles, a
            // clip without a hole in it is a scissor, one with a hole needs a stencil pass
            final float bottom = m.containerHeight + dp(45) + backgroundPaddingTop;
            drawBackgroundPart(canvas, m, width, top, 0, top - backgroundPaddingTop, width, hole.top);
            drawBackgroundPart(canvas, m, width, top, 0, hole.bottom, width, bottom);
            drawBackgroundPart(canvas, m, width, top, 0, hole.top, hole.left, hole.bottom);
            drawBackgroundPart(canvas, m, width, top, hole.right, hole.top, width, hole.bottom);
        }
        final int baseHandleAlpha = Math.max(Color.alpha(handleColor), 120);
        final int alpha = (int) (baseHandleAlpha * handleAlpha * m.round);
        if (alpha > 0) {
            final float y = top + dp(10);
            final int w = dp(36);
            final int h = dp(4);
            rect.set((width - w) / 2f, y, (width + w) / 2f, y + h);
            handlePaint.setColor(handleColor);
            handlePaint.setAlpha(Math.min(255, alpha));
            canvas.drawRoundRect(rect, h / 2f, h / 2f, handlePaint);
        }
    }

    private void drawBackgroundPart(@NonNull Canvas canvas, @NonNull AttachSheetMetrics m, int width, int top, float left, float partTop, float right, float partBottom) {
        if (right <= left || partBottom <= partTop) {
            return;
        }
        canvas.save();
        canvas.clipRect(left, partTop, right, partBottom);
        drawBackground(canvas, m, width, top);
        canvas.restore();
    }

    private void drawBackground(@NonNull Canvas canvas, @NonNull AttachSheetMetrics m, int width, int top) {
        final float bottom = m.containerHeight + dp(45);
        background.setAlpha(255);
        background.setBounds(0, top - backgroundPaddingTop, width, m.containerHeight + dp(45) + backgroundPaddingTop);
        background.draw(canvas);
        final int bgAlpha = Color.alpha(m.backgroundColor);
        if (bgAlpha > 0) {
            final float radius = dp(CORNER_DP) * m.round;
            surfacePaint.setColor(m.backgroundColor);
            surfacePaint.setAlpha(bgAlpha);
            if (radius < 1f) {
                canvas.drawRect(m.columnLeft, top, m.columnRight, bottom, surfacePaint);
            } else {
                if (surfacePathTop != top || surfacePathRadius != radius || surfacePathLeft != m.columnLeft || surfacePathRight != m.columnRight || surfacePathBottom != bottom) {
                    surfacePathTop = top;
                    surfacePathRadius = radius;
                    surfacePathLeft = m.columnLeft;
                    surfacePathRight = m.columnRight;
                    surfacePathBottom = bottom;
                    surfacePath.rewind();
                    rect.set(m.columnLeft, top, m.columnRight, bottom);
                    surfaceRadii[0] = surfaceRadii[1] = surfaceRadii[2] = surfaceRadii[3] = radius;
                    surfacePath.addRoundRect(rect, surfaceRadii, Path.Direction.CW);
                }
                canvas.drawPath(surfacePath, surfacePaint);
            }
        }
        if (m.round < 1f) {
            cornerPaint.setColor(m.backgroundColor);
            cornerPaint.setAlpha((int) (bgAlpha * (1f - m.round)));
            final int extent = dp(CORNER_EXTENT_DP);
            canvas.drawRect(m.columnLeft, top, m.columnLeft + extent, top + extent, cornerPaint);
            canvas.drawRect(m.columnRight - extent, top, m.columnRight, top + extent, cornerPaint);
        }
    }

    /** Clips {@code canvas} (the container's) to the sheet's body: nothing of a layout above its edge or outside its column. */
    void clipToBody(@NonNull Canvas canvas, @NonNull AttachSheetMetrics m) {
        final float radius = dp(CORNER_DP) * m.round;
        final float bottom = m.containerHeight + dp(45);
        if (radius < 1f) {
            canvas.clipRect(m.columnLeft, m.sheetTop, m.columnRight, bottom);
            return;
        }
        if (clipPathTop != m.sheetTop || clipPathRadius != radius || clipPathLeft != m.columnLeft || clipPathRight != m.columnRight || clipPathBottom != bottom) {
            clipPathTop = m.sheetTop;
            clipPathRadius = radius;
            clipPathLeft = m.columnLeft;
            clipPathRight = m.columnRight;
            clipPathBottom = bottom;
            clipPath.rewind();
            rect.set(m.columnLeft, m.sheetTop, m.columnRight, bottom);
            clipRadii[0] = clipRadii[1] = clipRadii[2] = clipRadii[3] = radius;
            clipPath.addRoundRect(rect, clipRadii, Path.Direction.CW);
        }
        canvas.clipPath(clipPath);
    }
}

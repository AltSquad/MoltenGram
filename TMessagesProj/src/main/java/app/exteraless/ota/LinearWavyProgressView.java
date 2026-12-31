package app.exteraless.ota;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Material 3 Expressive Linear Wavy Progress Indicator.
 * Draws an animated sinusoidal wave on the loaded portion and a straight track
 * with an opaque stop indicator dot inscribed in the track end cap.
 */
public class LinearWavyProgressView extends View {

    private static final float TAU = (float) (Math.PI * 2);

    private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stopDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    private float progress = 0f;
    private float animatedProgress = 0f;
    private float phase = 0f;
    private long lastFrameTime = 0;
    private boolean isAnimating = true;

    private int activeColor = 0;
    private int trackColor = 0;

    public LinearWavyProgressView(Context context) {
        super(context);
        init();
    }

    public LinearWavyProgressView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        int defColor = org.telegram.ui.ActionBar.Theme.getColor(org.telegram.ui.ActionBar.Theme.key_featuredStickers_addButton);
        if (defColor == 0) {
            defColor = 0xFF2196F3;
        }
        activeColor = defColor;
        trackColor = androidx.core.graphics.ColorUtils.setAlphaComponent(defColor, 56);

        float strokeW = dp(4.0f);

        wavePaint.setStyle(Paint.Style.STROKE);
        wavePaint.setStrokeWidth(strokeW);
        wavePaint.setStrokeCap(Paint.Cap.ROUND);
        wavePaint.setStrokeJoin(Paint.Join.ROUND);
        wavePaint.setColor(activeColor);

        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeWidth(strokeW);
        trackPaint.setStrokeCap(Paint.Cap.ROUND);
        trackPaint.setColor(trackColor);

        stopDotPaint.setStyle(Paint.Style.FILL);
        stopDotPaint.setColor(activeColor);
    }

    public void setColors(int active, int track) {
        this.activeColor = active;
        this.trackColor = track;
        wavePaint.setColor(active);
        trackPaint.setColor(track);
        stopDotPaint.setColor(active | 0xFF000000);
        invalidate();
    }

    public void setProgress(float prog) {
        this.progress = Math.max(0f, Math.min(1f, prog));
        if (!isAnimating) {
            this.animatedProgress = this.progress;
        }
        invalidate();
    }

    public float getProgress() {
        return progress;
    }

    public void setAnimating(boolean animating) {
        if (this.isAnimating != animating) {
            this.isAnimating = animating;
            if (animating) {
                lastFrameTime = 0;
                invalidate();
            } else {
                animatedProgress = progress;
                invalidate();
            }
        } else if (!animating && animatedProgress != progress) {
            animatedProgress = progress;
            invalidate();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        lastFrameTime = 0;
        if (isAnimating) {
            postInvalidateOnAnimation();
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);

        if (isAnimating) {
            long now = SystemClock.elapsedRealtime();
            float dt = lastFrameTime == 0 ? 0.016f : Math.min(0.05f, (now - lastFrameTime) / 1000f);
            lastFrameTime = now;

            // Smooth progress interpolation
            animatedProgress += (progress - animatedProgress) * Math.min(1f, dt * 10f);

            phase = (phase + 6f * dt) % TAU;
        } else {
            animatedProgress = progress;
        }

        float strokeW = dp(4.0f);
        wavePaint.setStrokeWidth(strokeW);
        trackPaint.setStrokeWidth(strokeW);

        float cy = getHeight() / 2f;
        float capRadius = strokeW / 2f;
        float left = dp(3) + capRadius;
        float right = getWidth() - dp(3) - capRadius;
        float w = right - left;
        if (w <= 0) return;

        float x = left + animatedProgress * w;
        float amplitude = dp(2.6f);
        float lambda = dp(22.0f);
        float step = dp(1.5f);

        float waveEnd = Math.max(left, x);

        if (waveEnd > left + dp(1)) {
            path.rewind();
            boolean first = true;
            for (float px = left; ; px += step) {
                boolean last = px >= waveEnd;
                float cx = last ? waveEnd : px;
                float y = cy + amplitude * (float) Math.sin(TAU * cx / lambda - phase);
                if (first) {
                    path.moveTo(cx, y);
                    first = false;
                } else {
                    path.lineTo(cx, y);
                }
                if (last) break;
            }
            canvas.drawPath(path, wavePaint);
        }

        // Draw remaining inactive track and opaque stop dot inscribed in the track end cap
        float stopX = right;
        float restX = Math.min(stopX, waveEnd + dp(6));
        if (restX < stopX) {
            canvas.drawLine(restX, cy, stopX, cy, trackPaint);
            canvas.drawCircle(stopX, cy, capRadius, stopDotPaint);
        }

        if (isAnimating && isShown() && getWindowVisibility() == VISIBLE) {
            postInvalidateOnAnimation();
        }
    }
}

/*
 * MaterialGlass optics, sizing, readability, and motion helpers for MoltenGram.
 *
 * Adapted from MaterialGlass (MIT License):
 *   Copyright (c) 2026 Rikin Marfatia (Rahkeen/MaterialGlass)
 *   Extensions referenced from dev-limucc/MaterialGlass (GlassMotion, GlassSpring.bezier)
 *   and FammasMaz/MaterialGlass (settle luminance compression, edge shade, contrast check).
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package app.exteraless.glass;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.AnimationUtils;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.CubicBezierInterpolator;

/**
 * Pure-View port of MaterialGlass styling and M3 Expressive spring choreography,
 * active only when both Liquid Glass and the {@code materialGlassMd3} toggle are enabled.
 */
public final class MaterialGlassStyle {

    /** MaterialGlass motion constants (from GlassMotion). */
    public static final float PRESS_SCALE = 1.12f;
    public static final float CHIP_PRESS_SCALE = 1.08f;
    public static final float BAR_PRESS_SCALE = 1.025f;
    public static final float PRESS_RELEASE_THRESHOLD = 0.75f;

    /** Travel choreography constants (single expansion driver 0..1). */
    public static final float SHRINK_DELAY = 0.35f;
    public static final float WIDEN_DELAY = 0.60f;
    public static final float CONTENT_FADE_END = 0.20f;
    public static final long STAGGER_DELAY_MS = 40L;

    /** Surface edge shade & hairline (from FammasMaz/MaterialGlass). */
    public static final float EDGE_SHADE_ALPHA = 0.16f;
    public static final float EDGE_WIDTH_DP = 1.2f;
    public static final float GLOW_RADIUS_DP = 72f;
    public static final float GLASS_SQUEEZE = 0.55f;

    /** Corner steps used when squishing pressed shapes (dp). */
    private static final float[] CORNER_STEPS_DP = {8f, 12f, 16f, 20f, 24f};

    /** SizedAnchors from GlassAppearance.sizedFor(height): {heightDp, bevelDp, extrusionDp}. */
    private static final float[][] SIZED_ANCHORS_DP = {
            {32f, 6f, 2.5f},
            {40f, 8f, 3f},
            {56f, 12f, 4f},
            {96f, 20f, 6f},
    };

    /**
     * Fitted cubic-bezier curves equivalent to GlassMotion springs (from dev-limucc/MaterialGlass).
     * Durations are computed from 1000 * fitDur / sqrt(stiffness).
     */
    public static final CubicBezierInterpolator PRESS_INTERPOLATOR =
            new CubicBezierInterpolator(0.242f, 0.164f, 0.190f, 1.195f); // z=0.80, k=200
    public static final int PRESS_DURATION_MS = 456;

    public static final CubicBezierInterpolator SQUISH_INTERPOLATOR =
            new CubicBezierInterpolator(0.292f, 0.234f, 0.196f, 1.433f); // z=0.60, k=800
    public static final int SQUISH_DURATION_MS = 216;

    public static final CubicBezierInterpolator SHOVE_INTERPOLATOR =
            new CubicBezierInterpolator(0.303f, 0.201f, 0.297f, 1.742f); // z=0.45, k=60
    public static final int SHOVE_DURATION_MS = 704;

    public static final CubicBezierInterpolator CHECKED_INTERPOLATOR =
            new CubicBezierInterpolator(0.228f, 0.102f, 0.238f, 1.000f); // z=0.90, k=400
    public static final int CHECKED_DURATION_MS = 281;

    private static final Paint shadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF tmpRect = new RectF();

    static {
        shadePaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStyle(Paint.Style.STROKE);
    }

    private MaterialGlassStyle() {
    }

    public static boolean isEnabled() {
        return LiquidGlassConfig.isMaterialGlassMd3Enabled();
    }

    /**
     * Bevel width in dp scaled to glass height using MaterialGlass anchors.
     * Interpolates between anchors, clamps at 32dp, and extrapolates the 56..96dp slope above 96dp.
     */
    public static float bevelWidthDp(float heightDp) {
        return interpolateAnchor(heightDp, 1);
    }

    /** Extrusion height in dp scaled to glass height using MaterialGlass anchors. */
    public static float extrusionDp(float heightDp) {
        return interpolateAnchor(heightDp, 2);
    }

    public static float bevelWidthPx(float heightPx) {
        final float density = Math.max(0.5f, AndroidUtilities.density);
        return bevelWidthDp(heightPx / density) * density;
    }

    public static float extrusionPx(float heightPx) {
        final float density = Math.max(0.5f, AndroidUtilities.density);
        return extrusionDp(heightPx / density) * density;
    }

    private static float interpolateAnchor(float heightDp, int valueIndex) {
        final float[] first = SIZED_ANCHORS_DP[0];
        if (heightDp <= first[0]) {
            return first[valueIndex];
        }
        final float[] last = SIZED_ANCHORS_DP[SIZED_ANCHORS_DP.length - 1];
        float[] lo;
        float[] hi;
        if (heightDp >= last[0]) {
            lo = SIZED_ANCHORS_DP[SIZED_ANCHORS_DP.length - 2];
            hi = last;
        } else {
            lo = first;
            hi = last;
            for (int i = 0; i < SIZED_ANCHORS_DP.length - 1; i++) {
                if (heightDp <= SIZED_ANCHORS_DP[i + 1][0]) {
                    lo = SIZED_ANCHORS_DP[i];
                    hi = SIZED_ANCHORS_DP[i + 1];
                    break;
                }
            }
        }
        final float t = (heightDp - lo[0]) / (hi[0] - lo[0]);
        return lo[valueIndex] + (hi[valueIndex] - lo[valueIndex]) * t;
    }

    /** Travel merge bell: 4t(1-t), 0 at both ends and 1 midway; clamped so overshoot never blobs. */
    public static float bell(float t) {
        final float v = 4f * t * (1f - t);
        return Math.max(0f, Math.min(1f, v));
    }

    /** Remaps a sub-phase [from, to] inside a single 0..1 expansion driver. */
    public static float phase(float t, float from, float to) {
        return Math.max(0f, Math.min(1f, (t - from) / (to - from)));
    }

    public static float shrink(float expansion) {
        return phase(1f - expansion, SHRINK_DELAY, 1f);
    }

    public static float widen(float expansion) {
        return phase(expansion, WIDEN_DELAY, 1f);
    }

    public static float contentAlpha(float expansion) {
        return 1f - phase(1f - expansion, 0f, CONTENT_FADE_END);
    }

    /** Returns the pressed corner radius in dp from the MaterialGlass 8/12/16/20/24dp ladder. */
    public static float pressedCornerDp(float restHeightDp) {
        final float target = Math.max(8f, Math.min(24f, restHeightDp * 0.25f));
        float best = CORNER_STEPS_DP[0];
        float bestDist = Math.abs(target - best);
        for (int i = 1; i < CORNER_STEPS_DP.length; i++) {
            float d = Math.abs(target - CORNER_STEPS_DP[i]);
            if (d < bestDist) {
                best = CORNER_STEPS_DP[i];
                bestDist = d;
            }
        }
        return best;
    }

    /**
     * Produces a thin, luminance-settled glass fill color (inspired by FammasMaz's settle()).
     * Pulls the base color slightly toward the surface polarity so foreground text stays readable
     * without making the glass opaque.
     */
    public static int settleTintColor(int baseTint, boolean dark, float alphaFactor) {
        final int anchor = dark ? 0xFF14161A : 0xFFF7F8FB;
        final int opaque = baseTint | 0xFF000000;
        final int settled = ColorUtils.blendARGB(opaque, anchor, 1f - GLASS_SQUEEZE);
        final int finalColor = SolegramGlass.tint(settled);
        final float baseAlpha = Math.max(0.14f, Math.min(0.68f, (LiquidGlassConfig.glassOpacity / 100f) * alphaFactor));
        return ColorUtils.setAlphaComponent(finalColor, Math.round(255f * baseAlpha));
    }

    /** Ensures foreground text/icon meets WCAG contrast (>= 4.5:1) against a glass surface color. */
    public static int ensureReadableColor(int fg, int surface, boolean dark) {
        final int opaqueFg = fg | 0xFF000000;
        final int opaqueBg = surface | 0xFF000000;
        if (ColorUtils.calculateContrast(opaqueFg, opaqueBg) >= 4.5) {
            return fg;
        }
        final int white = 0xFFFFFFFF;
        final int ink = 0xFF14161A;
        final double cw = ColorUtils.calculateContrast(white, opaqueBg);
        final double ci = ColorUtils.calculateContrast(ink, opaqueBg);
        if (cw >= ci) {
            return white;
        }
        return dark ? 0xFFEAECEF : ink;
    }

    /** Draws FammasMaz's 1.2dp edge shade + directional top-left/bottom-right mirrored rim on a rounded rect. */
    public static void drawGlassRimAndShade(@NonNull Canvas canvas, @NonNull RectF rect, float radius, boolean dark) {
        if (rect.width() <= 2f || rect.height() <= 2f) {
            return;
        }
        final float edgeW = Math.max(1f, dpf2(EDGE_WIDTH_DP));
        final float r = Math.max(0f, Math.min(radius, Math.min(rect.width(), rect.height()) / 2f));
        tmpRect.set(rect);
        tmpRect.inset(edgeW * 0.5f, edgeW * 0.5f);

        shadePaint.setStrokeWidth(edgeW);
        shadePaint.setShader(new LinearGradient(
                tmpRect.left, tmpRect.top, tmpRect.right, tmpRect.bottom,
                new int[]{
                        dark ? 0x1A000000 : 0x18000000,
                        dark ? 0x24000000 : 0x28000000
                },
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(tmpRect, Math.max(0f, r - edgeW * 0.5f), Math.max(0f, r - edgeW * 0.5f), shadePaint);
        shadePaint.setShader(null);

        final int hiAlpha = dark ? 0x52 : 0xA8;
        final int midAlpha = dark ? 0x10 : 0x22;
        final int farAlpha = dark ? 0x38 : 0x72;
        rimPaint.setStrokeWidth(Math.max(1f, dpf2(0.95f)));
        rimPaint.setShader(new LinearGradient(
                tmpRect.left, tmpRect.top, tmpRect.right, tmpRect.bottom,
                new int[]{
                        (hiAlpha << 24) | 0xFFFFFF,
                        (midAlpha << 24) | 0xFFFFFF,
                        (farAlpha << 24) | 0xFFFFFF
                },
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(tmpRect, Math.max(0f, r - edgeW * 0.5f), Math.max(0f, r - edgeW * 0.5f), rimPaint);
        rimPaint.setShader(null);
    }

    /** Draws the same directional rim + 1.2dp edge shade along an arbitrary clipped vector path (e.g. MD3 FAB). */
    public static void drawGlassRimAndShade(@NonNull Canvas canvas, @NonNull Path path, float w, float h, boolean dark) {
        if (w <= 2f || h <= 2f) {
            return;
        }
        final float edgeW = Math.max(1f, dpf2(EDGE_WIDTH_DP)) * 2f; // clipped to path: inner half remains visible
        shadePaint.setStrokeWidth(edgeW);
        shadePaint.setShader(new LinearGradient(
                0f, 0f, w, h,
                new int[]{
                        dark ? 0x1A000000 : 0x1E000000,
                        dark ? 0x2E000000 : 0x30000000
                },
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, shadePaint);
        shadePaint.setShader(null);

        final int hiAlpha = dark ? 0x5C : 0xB8;
        final int midAlpha = dark ? 0x14 : 0x26;
        final int farAlpha = dark ? 0x3E : 0x7A;
        rimPaint.setStrokeWidth(Math.max(1f, dpf2(0.95f)) * 2f);
        rimPaint.setShader(new LinearGradient(
                0f, 0f, w, h,
                new int[]{
                        (hiAlpha << 24) | 0xFFFFFF,
                        (midAlpha << 24) | 0xFFFFFF,
                        (farAlpha << 24) | 0xFFFFFF
                },
                new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawPath(path, rimPaint);
        rimPaint.setShader(null);
    }

    /**
     * Damped press spring enforcing MaterialGlass's 0.75 release threshold so quick taps
     * still play almost the whole press growth before springing back.
     */
    public static final class PressMorph {
        private final LiquidControls.GlassSpring scaleSpring;
        private final LiquidControls.GlassSpring squishSpring;
        private boolean held;
        private boolean pendingRelease;
        private long lastFrameMs;

        public PressMorph() {
            scaleSpring = new LiquidControls.GlassSpring(0f).params(0.44f, 0.80f).rest(0.002f);
            squishSpring = new LiquidControls.GlassSpring(0f).params(0.22f, 0.60f).rest(0.002f);
        }

        public void setPressed(boolean pressed, @NonNull View host) {
            if (!isEnabled()) {
                held = false;
                pendingRelease = false;
                lastFrameMs = 0L;
                scaleSpring.set(0f);
                squishSpring.set(0f);
                host.invalidate();
                return;
            }
            if (pressed == held) {
                return;
            }
            held = pressed;
            if (pressed) {
                pendingRelease = false;
                scaleSpring.to(1f);
                squishSpring.to(1f);
            } else {
                if (scaleSpring.value < PRESS_RELEASE_THRESHOLD) {
                    pendingRelease = true;
                    scaleSpring.to(1f);
                    squishSpring.to(1f);
                } else {
                    pendingRelease = false;
                    scaleSpring.to(0f);
                    squishSpring.to(0f);
                }
            }
            if (lastFrameMs == 0L) {
                lastFrameMs = AnimationUtils.currentAnimationTimeMillis();
            }
            host.invalidate();
        }

        /** Advances both springs; returns press progress in [0..~1.1]. Requests another frame while active. */
        public float step(@NonNull View host) {
            if (!isEnabled()) {
                if (scaleSpring.value != 0f || squishSpring.value != 0f) {
                    held = false;
                    pendingRelease = false;
                    lastFrameMs = 0L;
                    scaleSpring.set(0f);
                    squishSpring.set(0f);
                }
                return 0f;
            }
            final boolean needStep = scaleSpring.isActive() || squishSpring.isActive() || pendingRelease;
            if (!needStep) {
                lastFrameMs = 0L;
                return scaleSpring.value;
            }
            final long now = AnimationUtils.currentAnimationTimeMillis();
            final float dt = lastFrameMs == 0L ? (1f / 60f) : Math.max(0.001f, Math.min(0.033f, (now - lastFrameMs) / 1000f));
            lastFrameMs = now;
            final boolean sActive = scaleSpring.step(dt);
            final boolean qActive = squishSpring.step(dt);
            if (pendingRelease && scaleSpring.value >= PRESS_RELEASE_THRESHOLD) {
                pendingRelease = false;
                scaleSpring.to(0f);
                squishSpring.to(0f);
                host.invalidate();
                return scaleSpring.value;
            }
            if (sActive || qActive || pendingRelease) {
                host.invalidate();
            } else {
                lastFrameMs = 0L;
            }
            return scaleSpring.value;
        }

        public float getScale(float maxScale) {
            return 1f + (maxScale - 1f) * scaleSpring.value;
        }

        public float getSquish() {
            return Math.max(0f, Math.min(1f, squishSpring.value));
        }

        public float getCornerRadiusPx(float restRadiusPx, float restHeightDp) {
            final float pressedPx = dp(pressedCornerDp(restHeightDp));
            return restRadiusPx + (pressedPx - restRadiusPx) * getSquish();
        }
    }
}

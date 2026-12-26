/*
 * MaterialGlass optics, sizing, readability, and motion helpers for MoltenGram.
 *
 * Adapted from MaterialGlass (MIT License):
 *   Copyright (c) 2026 Rikin Marfatia (Rahkeen/MaterialGlass)
 *   Extensions referenced from dev-limucc/MaterialGlass (GlassMotion, GlassSpring.bezier, GlassChip)
 *   and FammasMaz/MaterialGlass (dp-scaled refraction, Contrast.kt).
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

import android.graphics.Color;
import android.view.View;
import android.view.animation.AnimationUtils;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.CubicBezierInterpolator;

/**
 * Appearance constants, sizing, contrast checks, and spring motion for the MaterialGlass + MD3
 * prototype (gated on {@link LiquidGlassConfig#isMaterialGlassMd3Enabled()}).
 */
public final class MaterialGlassStyle {

    /** MaterialGlass appearance defaults (docs/appearance.md + FammasMaz dp tuning). */
    public static final float TINT_ALPHA = 0.75f;
    public static final float ACTIVE_TINT_ALPHA = 0.86f;
    public static final float BLUR_DP = 2.0f;
    public static final float STRENGTH_DP = 34.0f;
    public static final float ABERRATION_DP = 10.0f;
    public static final float CHIP_SELECTED_CORNER_DP = 10.0f;
    public static final float FAB_BASELINE_CORNER_DP = 16.0f;

    /** MaterialGlass motion constants (GlassMotion). */
    public static final float PRESS_SCALE = 1.12f;
    public static final float CHIP_PRESS_SCALE = 1.08f;
    public static final float BAR_PRESS_SCALE = 1.025f;
    public static final float PRESS_RELEASE_THRESHOLD = 0.75f;
    public static final float TRAVEL_MERGE_DP = 60.0f;

    /** Travel choreography constants (single expansion driver 0..1). */
    public static final float SHRINK_DELAY = 0.35f;
    public static final float WIDEN_DELAY = 0.60f;
    public static final float CONTENT_FADE_END = 0.20f;
    public static final long STAGGER_DELAY_MS = 40L;

    /** Corner steps used when squishing pressed shapes (dp). */
    private static final float[] CORNER_STEPS_DP = {8f, 12f, 16f, 20f, 24f};

    /** SizedAnchors from GlassAppearance.sizedFor(height): {heightDp, bevelDp, extrusionDp}. */
    private static final float[][] SIZED_ANCHORS_DP = {
            {32f, 6f, 2.5f},
            {40f, 8f, 3f},
            {56f, 12f, 4f},
            {96f, 20f, 6f},
    };

    /** Fitted cubic-bezier curves from dev-limucc/MaterialGlass GlassMotion. */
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

    private MaterialGlassStyle() {
    }

    public static boolean isEnabled() {
        return LiquidGlassConfig.isMaterialGlassMd3Enabled();
    }

    /** Bevel width in dp scaled to glass height using MaterialGlass anchors. */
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

    /** Refraction displacement in px driven by MaterialGlass defaults + user slider (when > 0). */
    public static float strengthPx() {
        final float scale = LiquidGlassConfig.glassRefraction > 0
                ? Math.max(0.45f, Math.min(2.0f, LiquidGlassConfig.glassRefraction / 35f))
                : 1.0f;
        return dp(STRENGTH_DP) * scale;
    }

    /** Chromatic aberration in px driven by MaterialGlass defaults + user dispersion slider. */
    public static float aberrationPx() {
        final float scale = LiquidGlassConfig.glassDispersion > 0
                ? Math.max(0.4f, Math.min(2.0f, LiquidGlassConfig.glassDispersion / 40f))
                : 1.0f;
        return dp(ABERRATION_DP) * scale;
    }

    /** Backdrop pre-blur radius in px (always at least 2dp unless user requests stronger blur). */
    public static float blurPx() {
        final float user = LiquidGlassConfig.glassBlur > 0
                ? BLUR_DP * Math.max(0.75f, Math.min(3.0f, LiquidGlassConfig.glassBlur / 45f))
                : BLUR_DP;
        return dp(user);
    }

    /** Optional tint opacity scaled gently around MaterialGlass's 0.75 default. */
    public static float containerTintAlpha() {
        return TINT_ALPHA;
    }

    /** Active/accent tint opacity keeping MaterialGlass transparency while preserving crisp text contrast. */
    public static float activeTintAlpha() {
        return ACTIVE_TINT_ALPHA;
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

    /** Ensures foreground text/icon meets WCAG contrast (>= 4.5:1) against a composited tinted glass surface. */
    public static int ensureContrastOverTint(int fg, int tintRgb, float tintAlpha, int approxBackdrop) {
        final int tintWithAlpha = ColorUtils.setAlphaComponent(tintRgb | 0xFF000000, Math.round(255f * Math.max(0f, Math.min(1f, tintAlpha))));
        final int composited = ColorUtils.compositeColors(tintWithAlpha, approxBackdrop | 0xFF000000);
        final int opaqueFg = fg | 0xFF000000;
        if (ColorUtils.calculateContrast(opaqueFg, composited) >= 4.5) {
            return opaqueFg;
        }
        final int white = 0xFFFFFFFF;
        final int ink = 0xFF14161A;
        return ColorUtils.calculateContrast(white, composited) >= ColorUtils.calculateContrast(ink, composited) ? white : ink;
    }

    /** Dual-spring sliding pill indicator (GlassFloatingToolbar SelectionLeading + SelectionTrailing). */
    public static final class SelectionPillSpring {
        private final LiquidControls.GlassSpring leading;
        private final LiquidControls.GlassSpring trailing;
        private boolean initialized;
        private long lastFrameMs;

        public SelectionPillSpring() {
            // k=700, d=0.7 -> response ~0.237s; k=300, d=0.8 -> response ~0.363s
            leading = new LiquidControls.GlassSpring(0f).params(0.237f, 0.70f).rest(0.25f);
            trailing = new LiquidControls.GlassSpring(0f).params(0.363f, 0.80f).rest(0.25f);
        }

        public void setTarget(float targetLeft, float targetRight, boolean animated) {
            if (!initialized || !animated) {
                leading.set(targetLeft);
                trailing.set(targetRight);
                initialized = true;
                lastFrameMs = 0L;
                return;
            }
            final float curCenter = (leading.value + trailing.value) * 0.5f;
            final float tgtCenter = (targetLeft + targetRight) * 0.5f;
            final boolean movingRight = tgtCenter >= curCenter;
            if (movingRight) {
                trailing.params(0.363f, 0.80f).to(targetLeft);
                leading.params(0.237f, 0.70f).to(targetRight);
            } else {
                leading.params(0.237f, 0.70f).to(targetLeft);
                trailing.params(0.363f, 0.80f).to(targetRight);
            }
            if (lastFrameMs == 0L) {
                lastFrameMs = AnimationUtils.currentAnimationTimeMillis();
            }
        }

        public boolean step(@NonNull View host) {
            if (!initialized || (!leading.isActive() && !trailing.isActive())) {
                lastFrameMs = 0L;
                return false;
            }
            final long now = AnimationUtils.currentAnimationTimeMillis();
            final float dt = lastFrameMs == 0L ? (1f / 60f) : Math.max(0.001f, Math.min(0.033f, (now - lastFrameMs) / 1000f));
            lastFrameMs = now;
            final boolean a = leading.step(dt);
            final boolean b = trailing.step(dt);
            if (a || b) {
                host.invalidate();
                return true;
            }
            lastFrameMs = 0L;
            return false;
        }

        public float getLeft() {
            return Math.min(leading.value, trailing.value);
        }

        public float getRight() {
            return Math.max(leading.value, trailing.value);
        }

        public boolean isInitialized() {
            return initialized;
        }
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

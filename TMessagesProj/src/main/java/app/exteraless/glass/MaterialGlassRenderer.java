/*
 * Android View renderer for MaterialGlass (material_glass_shader.agsl).
 * Adapted from Rahkeen/MaterialGlass GlassScopeNode.kt & GlassShader.kt (MIT License).
 *
 * Copyright (c) 2026 Rikin Marfatia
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

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;

/**
 * Renders up to {@link #MAX_SHAPES} smooth-union rounded-rect shapes as one real MaterialGlass
 * surface using {@code R.raw.material_glass_shader} chained over an optional backdrop blur.
 * Keep one instance per view/component.
 */
public final class MaterialGlassRenderer {

    public static final int MAX_SHAPES = 8;

    public interface BackdropDrawer {
        /** Draws the backdrop behind the glass in local view coordinates (covering {@code [-pad..viewW+pad]}). */
        void draw(@NonNull Canvas canvas, float pad);
    }

    private Object impl;
    private boolean failed;

    private int shapeCount;
    private final float[] centers = new float[MAX_SHAPES * 2];
    private final float[] halfSizes = new float[MAX_SHAPES * 2];
    private final float[] cornerRadii = new float[MAX_SHAPES * 4];
    private final float[] tints = new float[MAX_SHAPES * 4];
    private final float[] mergeRadii = new float[MAX_SHAPES];

    public void resetShapes() {
        shapeCount = 0;
    }

    public void addShape(
            float cx, float cy,
            float halfW, float halfH,
            float rTopLeft, float rTopRight, float rBottomRight, float rBottomLeft,
            int tintRgb, float tintAlpha,
            float mergeRadiusPx
    ) {
        if (shapeCount >= MAX_SHAPES || halfW <= 0f || halfH <= 0f) {
            return;
        }
        final int i = shapeCount++;
        centers[i * 2] = cx;
        centers[i * 2 + 1] = cy;
        halfSizes[i * 2] = halfW;
        halfSizes[i * 2 + 1] = halfH;
        cornerRadii[i * 4] = rTopLeft;
        cornerRadii[i * 4 + 1] = rTopRight;
        cornerRadii[i * 4 + 2] = rBottomRight;
        cornerRadii[i * 4 + 3] = rBottomLeft;
        tints[i * 4] = Color.red(tintRgb) / 255f;
        tints[i * 4 + 1] = Color.green(tintRgb) / 255f;
        tints[i * 4 + 2] = Color.blue(tintRgb) / 255f;
        tints[i * 4 + 3] = Math.max(0f, Math.min(1f, tintAlpha));
        mergeRadii[i] = Math.max(0f, mergeRadiusPx);
    }

    public void addUniformShape(
            float left, float top, float right, float bottom,
            float radiusPx, int tintRgb, float tintAlpha, float mergeRadiusPx
    ) {
        addShape(
                (left + right) * 0.5f, (top + bottom) * 0.5f,
                (right - left) * 0.5f, (bottom - top) * 0.5f,
                radiusPx, radiusPx, radiusPx, radiusPx,
                tintRgb, tintAlpha, mergeRadiusPx
        );
    }

    /**
     * Renders all queued shapes in one GPU shader pass.
     *
     * @return {@code true} if the real AGSL shader drew successfully, {@code false} if unavailable.
     */
    public boolean draw(
            @NonNull Canvas canvas,
            int viewW, int viewH,
            float bevelPx, float extrusionPx,
            float strengthPx, float aberrationPx,
            float blurPx,
            @NonNull BackdropDrawer backdrop
    ) {
        if (failed || shapeCount <= 0 || Build.VERSION.SDK_INT < 33 || !canvas.isHardwareAccelerated() || viewW <= 0 || viewH <= 0) {
            return false;
        }
        try {
            if (impl == null) {
                impl = new Api33Impl();
            }
            ((Api33Impl) impl).draw(
                    canvas, viewW, viewH,
                    bevelPx, extrusionPx, strengthPx, aberrationPx, blurPx,
                    shapeCount, centers, halfSizes, cornerRadii, tints, mergeRadii,
                    backdrop
            );
            return true;
        } catch (Throwable e) {
            FileLog.e(e);
            failed = true;
            impl = null;
            return false;
        }
    }

    @RequiresApi(33)
    private static final class Api33Impl {
        private final RenderNode node = new RenderNode("materialGlass");
        private final RuntimeShader shader = new RuntimeShader(AndroidUtilities.readRes(R.raw.material_glass_shader));
        private final float[] shiftedCenters = new float[MAX_SHAPES * 2];
        private float lastPad = Float.NaN;
        private int lastW = -1, lastH = -1;
        private float lastBlur = Float.NaN;
        private RenderEffect cachedEffect;

        void draw(
                @NonNull Canvas canvas,
                int viewW, int viewH,
                float bevelPx, float extrusionPx,
                float strengthPx, float aberrationPx,
                float blurPx,
                int count,
                float[] centers, float[] halfSizes, float[] cornerRadii, float[] tints, float[] mergeRadii,
                @NonNull BackdropDrawer backdrop
        ) {
            float maxMerge = 0f;
            for (int i = 0; i < count; i++) {
                if (mergeRadii[i] > maxMerge) {
                    maxMerge = mergeRadii[i];
                }
            }
            final float safeBlur = Math.max(0f, blurPx);
            final float pad = (float) Math.ceil(Math.min(AndroidUtilities.dp(48), maxMerge + strengthPx + aberrationPx + safeBlur));
            final int nodeW = viewW + (int) (pad * 2f);
            final int nodeH = viewH + (int) (pad * 2f);

            if (lastW != nodeW || lastH != nodeH || lastPad != pad) {
                lastW = nodeW;
                lastH = nodeH;
                lastPad = pad;
                node.setPosition(0, 0, nodeW, nodeH);
            }

            final RecordingCanvas rc = node.beginRecording(nodeW, nodeH);
            try {
                rc.translate(pad, pad);
                backdrop.draw(rc, pad);
            } finally {
                node.endRecording();
            }

            for (int i = 0; i < count; i++) {
                shiftedCenters[i * 2] = centers[i * 2] + pad;
                shiftedCenters[i * 2 + 1] = centers[i * 2 + 1] + pad;
            }
            for (int i = count; i < MAX_SHAPES; i++) {
                shiftedCenters[i * 2] = 0f;
                shiftedCenters[i * 2 + 1] = 0f;
            }

            shader.setIntUniform("count", count);
            shader.setFloatUniform("centers", shiftedCenters);
            shader.setFloatUniform("halfSizes", halfSizes);
            shader.setFloatUniform("cornerRadii", cornerRadii);
            shader.setFloatUniform("tints", tints);
            shader.setFloatUniform("mergeRadii", mergeRadii);
            shader.setFloatUniform("extrusion", Math.max(0.5f, extrusionPx));
            shader.setFloatUniform("bevelWidth", Math.max(1f, bevelPx));
            shader.setFloatUniform("strength", Math.max(0f, strengthPx));
            shader.setFloatUniform("aberration", Math.max(0f, aberrationPx));
            shader.setFloatUniform("lightAngle", (float) (Math.PI * 0.25));
            shader.setFloatUniform("fresnelPower", 1f);
            shader.setFloatUniform("rimSharpness", 4f);
            shader.setFloatUniform("rimStrength", 1f);
            shader.setFloatUniform("rimFloor", 0.15f);

            final RenderEffect refraction = RenderEffect.createRuntimeShaderEffect(shader, "background");
            if (safeBlur > 0.1f) {
                cachedEffect = RenderEffect.createChainEffect(
                        refraction,
                        RenderEffect.createBlurEffect(safeBlur, safeBlur, Shader.TileMode.CLAMP)
                );
            } else {
                cachedEffect = refraction;
            }
            lastBlur = safeBlur;
            node.setRenderEffect(cachedEffect);

            canvas.save();
            canvas.translate(-pad, -pad);
            canvas.drawRenderNode(node);
            canvas.restore();
        }
    }
}

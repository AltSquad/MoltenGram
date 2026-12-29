package org.telegram.utils.glass.source;

import android.graphics.Canvas;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.telegram.ui.Components.blur3.DownscaleScrollableNoiseSuppressor;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.RenderNodeWithHash;
import org.telegram.ui.Components.blur3.capture.IBlur3Hash;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.utils.glass.GlassCaptureSourceCanvas;
import org.telegram.utils.glass.fade.GlassFadeBlurredDrawable;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

import me.vkryl.core.reference.ReferenceList;

@RequiresApi(api = Build.VERSION_CODES.Q)
public final class GlassSourceRenderNode implements GlassSource, BlurredBackgroundDrawableViewFactory.DrawableOwner, GlassFadeBlurredDrawable.GlassFadeDownsampledSource {
    private final GlassSource fallbackSource;
    private final RenderNode renderNode;
    private RenderNodeWithHash renderNodeWithHash;

    private DownscaleScrollableNoiseSuppressor scrollableNoiseSuppressor;
    private int scrollableNoiseSuppressorIndex;
    public GlassSource underSource;

    private GlassSource glassCaptureSourceCanvas;
    private GlassCaptureSourceCanvas rawGlassCaptureSourceCanvas;

    private final AtomicLong invalidationVersion = new AtomicLong(0L);
    private final CopyOnWriteArrayList<Runnable> invalidationListeners = new CopyOnWriteArrayList<>();
    private boolean renderNodeWithHashUpdated;

    private boolean noClip;
    private final Rect tmpClipRect = new Rect();

    public GlassSourceRenderNode(GlassSource fallbackSource) {
        this.fallbackSource = fallbackSource;

        renderNode = new RenderNode(null);
    }

    public long getInvalidationVersion() {
        return invalidationVersion.get();
    }

    public void addInvalidationListener(@Nullable Runnable listener) {
        if (listener != null) {
            invalidationListeners.addIfAbsent(listener);
        }
    }

    public void removeInvalidationListener(@Nullable Runnable listener) {
        if (listener != null) {
            invalidationListeners.remove(listener);
        }
    }

    public void notifyInvalidated() {
        invalidationVersion.incrementAndGet();
        if (invalidationListeners.isEmpty()) {
            return;
        }
        for (Runnable listener : invalidationListeners) {
            if (listener != null) {
                listener.run();
            }
        }
    }

    public void setupRenderer(RenderNodeWithHash.Renderer renderer) {
        if (renderNodeWithHash == null) {
            final RenderNodeWithHash.Renderer wrapped = new RenderNodeWithHash.Renderer() {
                @Override
                public void renderNodeUpdateDisplayList(Canvas canvas) {
                    renderNodeWithHashUpdated = true;
                    renderer.renderNodeUpdateDisplayList(canvas);
                }

                @Override
                public void renderNodeCalculateHash(IBlur3Hash hash) {
                    renderer.renderNodeCalculateHash(hash);
                }
            };
            renderNodeWithHash = new RenderNodeWithHash(renderNode, wrapped);
        }
    }

    public void updateDisplayListIfNeeded() {
        if (renderNodeWithHash == null || inRecording) {
            return;
        }
        renderNodeWithHashUpdated = false;
        inRecording = true;
        try {
            renderNodeWithHash.updateDisplayListIfNeeded();
        } finally {
            inRecording = false;
        }
        if (renderNodeWithHashUpdated) {
            renderNodeWithHashUpdated = false;
            notifyInvalidated();
        }
    }

    public void invalidateRenderer() {
        renderNodeWithHash.invalidate();
    }

    public void setSize(int width, int height) {
        renderNode.setPosition(0, 0, width, height);
    }

    public void setScrollableNoiseSuppressor(DownscaleScrollableNoiseSuppressor scrollableNoiseSuppressor, int index) {
        if (this.scrollableNoiseSuppressor != null && this.scrollableNoiseSuppressor != scrollableNoiseSuppressor) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                this.scrollableNoiseSuppressor.detachSource(this);
            }
        }
        this.scrollableNoiseSuppressor = scrollableNoiseSuppressor;
        this.scrollableNoiseSuppressorIndex = index;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && scrollableNoiseSuppressor != null) {
            scrollableNoiseSuppressor.attachSource(this);
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    public void setGlassCaptureSourceCanvas(GlassCaptureSourceCanvas glassCaptureSourceCanvas, GlassCaptureSourceCanvas.SourceIndex sourceIndex) {
        if (this.rawGlassCaptureSourceCanvas != null && this.rawGlassCaptureSourceCanvas != glassCaptureSourceCanvas) {
            this.rawGlassCaptureSourceCanvas.detachSource(this);
        }
        this.rawGlassCaptureSourceCanvas = glassCaptureSourceCanvas;
        this.glassCaptureSourceCanvas = glassCaptureSourceCanvas != null ? glassCaptureSourceCanvas.getSource(sourceIndex) : null;
        if (glassCaptureSourceCanvas != null) {
            glassCaptureSourceCanvas.attachSource(this);
        }
    }

    public void setUnderSource(GlassSource underSource) {
        this.underSource = underSource;
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    public void setBlur(float radius) {
        renderNode.setRenderEffect(radius > 0 ? RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP) : null);
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    public void setBlur(float radius, RenderEffect effect) {
        renderNode.setRenderEffect(RenderEffect.createChainEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP), effect));
    }



    public void noClip() {
        this.noClip = true;
    }

    private boolean inRecording;
    private RecordingCanvas recordingCanvas;

    public boolean needUpdateDisplayList(int width, int height) {
        return !renderNode.hasDisplayList() || renderNode.getWidth() != width || renderNode.getHeight() != height;
    }

    public RecordingCanvas beginRecording(int width, int height) {
        if (inRecording) {
            throw new IllegalStateException();
        }

        inRecording = true;

        renderNode.setPosition(0, 0, width, height);
        recordingCanvas = renderNode.beginRecording(width, height);
        return recordingCanvas;
    }

    public void endRecording() {
        if (!inRecording) {
            throw new IllegalStateException();
        }

        renderNode.endRecording();
        inRecording = false;
        recordingCanvas = null;
        notifyInvalidated();
    }

    public boolean isRecordingCanvas(Canvas canvas) {
        return canvas != null && canvas == recordingCanvas;
    }

    public boolean inRecording() {
        return inRecording;
    }

    public boolean isInRecording() {
        return inRecording;
    }

    private void drawUnderSourceSharp(@NonNull Canvas canvas, float left, float top, float right, float bottom) {
        if (underSource == null) {
            return;
        }
        if (underSource instanceof GlassSourceRenderNode) {
            ((GlassSourceRenderNode) underSource).drawSharp(canvas, left, top, right, bottom);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && underSource instanceof GlassCaptureSourceCanvas.Source) {
            // Never draw a potentially pre-blurred capture source under a sharp pass.
            return;
        } else {
            underSource.draw(canvas, left, top, right, bottom);
        }
    }

    /**
     * Draws this source's unblurred (sharp) GPU display list onto {@code canvas}.
     * Returns {@code true} iff a sharp GPU display list was actually drawn.
     */
    public boolean drawSharp(@NonNull Canvas canvas, float left, float top, float right, float bottom) {
        if (!canvas.isHardwareAccelerated() || inRecording) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && rawGlassCaptureSourceCanvas != null) {
            if (!rawGlassCaptureSourceCanvas.hasSharpDisplayList(left, top, right, bottom)) {
                return false;
            }
            drawUnderSourceSharp(canvas, left, top, right, bottom);
            canvas.save();
            if (!noClip) {
                canvas.clipRect(left, top, right, bottom);
            }
            final boolean drew = rawGlassCaptureSourceCanvas.drawInline(canvas, GlassCaptureSourceCanvas.SourceIndex.SHARP, left, top, right, bottom);
            canvas.restore();
            return drew;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && scrollableNoiseSuppressor != null) {
            float reqLeft = left;
            float reqTop = top;
            float reqRight = right;
            float reqBottom = bottom;
            if (canvas.getClipBounds(tmpClipRect)) {
                reqLeft = Math.max(reqLeft, tmpClipRect.left);
                reqTop = Math.max(reqTop, tmpClipRect.top);
                reqRight = Math.min(reqRight, tmpClipRect.right);
                reqBottom = Math.min(reqBottom, tmpClipRect.bottom);
            } else {
                return false;
            }
            if (reqRight <= reqLeft || reqBottom <= reqTop) {
                return false;
            }
            if (!scrollableNoiseSuppressor.hasSharpDisplayList(reqLeft, reqTop, reqRight, reqBottom)) {
                return false;
            }
            drawUnderSourceSharp(canvas, left, top, right, bottom);
            canvas.save();
            if (!noClip) {
                canvas.clipRect(left, top, right, bottom);
            }
            final boolean drew = scrollableNoiseSuppressor.drawSharpInline(canvas, reqLeft, reqTop, reqRight, reqBottom);
            canvas.restore();
            return drew;
        }
        if (!renderNode.hasDisplayList() || renderNode.getWidth() <= 0 || renderNode.getHeight() <= 0) {
            return false;
        }
        drawUnderSourceSharp(canvas, left, top, right, bottom);
        canvas.save();
        if (!noClip) {
            canvas.clipRect(left, top, right, bottom);
        }
        canvas.drawRenderNode(renderNode);
        canvas.restore();
        return true;
    }

    @Override
    public void draw(@NonNull Canvas canvas, float left, float top, float right, float bottom) {
        if (!canvas.isHardwareAccelerated()) {
            if (fallbackSource != null) {
                fallbackSource.draw(canvas, left, top, right, bottom);
            }
            return;
        }

        if (inRecording) {
            throw new IllegalStateException();
        }

        if (underSource != null) {
            underSource.draw(canvas, left, top, right, bottom);
        }
        canvas.save();
        if (!noClip) {
            canvas.clipRect(left, top, right, bottom);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && glassCaptureSourceCanvas != null) {
            glassCaptureSourceCanvas.draw(canvas, left, top, right, bottom);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && scrollableNoiseSuppressor != null) {
            scrollableNoiseSuppressor.drawInline(canvas, scrollableNoiseSuppressorIndex);
        } else {
            canvas.drawRenderNode(renderNode);
        }

        canvas.restore();
    }

    /* Downsampled, for the lens */

    @Nullable
    private GlassFadeBlurredDrawable.GlassFadeDownsampledSource getDownsampledCapture() {
        return glassCaptureSourceCanvas instanceof GlassFadeBlurredDrawable.GlassFadeDownsampledSource
            ? (GlassFadeBlurredDrawable.GlassFadeDownsampledSource) glassCaptureSourceCanvas : null;
    }

    @Override
    public boolean isDownsampledSourceSupported() {
        return getDownsample() > 1;
    }

    @Override
    public int getDownsample() {
        final GlassFadeBlurredDrawable.GlassFadeDownsampledSource capture = getDownsampledCapture();
        if (capture != null) {
            return capture.getDownsample();
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && scrollableNoiseSuppressor != null) {
            return scrollableNoiseSuppressor.getDownsample(scrollableNoiseSuppressorIndex);
        }
        return 1;
    }

    @Override
    public int getDownsampleOffsetX() {
        final GlassFadeBlurredDrawable.GlassFadeDownsampledSource capture = getDownsampledCapture();
        return capture != null ? capture.getDownsampleOffsetX() : 0;
    }

    @Override
    public int getDownsampleOffsetY() {
        final GlassFadeBlurredDrawable.GlassFadeDownsampledSource capture = getDownsampledCapture();
        return capture != null ? capture.getDownsampleOffsetY() : 0;
    }

    @Override
    public void drawDownsampled(@NonNull Canvas canvas, @NonNull RectF boundsRelativeRoot, int targetDownsample, float targetOriginX, float targetOriginY) {
        final GlassFadeBlurredDrawable.GlassFadeDownsampledSource capture = getDownsampledCapture();
        if (underSource != null || capture == null) {
            canvas.save();
            canvas.scale(1f / targetDownsample, 1f / targetDownsample);
            canvas.translate(-targetOriginX, -targetOriginY);
            if (underSource != null) {
                // the node goes beyond the bounds by its padding
                final int outset = targetDownsample * 2;
                underSource.draw(canvas, boundsRelativeRoot.left - outset, boundsRelativeRoot.top - outset, boundsRelativeRoot.right + outset, boundsRelativeRoot.bottom + outset);
            }
            if (capture == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && scrollableNoiseSuppressor != null) {
                scrollableNoiseSuppressor.drawInline(canvas, scrollableNoiseSuppressorIndex);
            }
            canvas.restore();
        }
        if (capture != null) {
            capture.drawDownsampled(canvas, boundsRelativeRoot, targetDownsample, targetOriginX, targetOriginY);
        }
    }

    public GlassSource getFallbackSource() {
        return fallbackSource;
    }

    private final ReferenceList<BlurredBackgroundDrawable> drawables = new ReferenceList<>();

    /** Re-records the drawables of this source, e.g. when what is behind them changed without a scroll (wallpaper, theme). */
    public void invalidateDisplayListForDrawables() {
        for (BlurredBackgroundDrawable d : drawables) {
            d.invalidateDisplayList();
        }
        notifyInvalidated();
    }

    /** A glass drawable over this source: it draws the node itself, so it can show the liquid glass effect. */
    @Override
    public BlurredBackgroundDrawable createDrawable() {
        final BlurredBackgroundDrawable d = new BlurredBackgroundDrawable(this);
        attachDrawable(d);
        return d;
    }

    @Override
    public void attachDrawable(BlurredBackgroundDrawable drawable) {
        drawables.add(drawable);
    }
}

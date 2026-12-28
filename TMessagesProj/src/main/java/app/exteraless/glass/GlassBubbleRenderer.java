package app.exteraless.glass;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.LruCache;

import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.ChatBackgroundDrawable;
import org.telegram.utils.wallpaper.drawable.MotionBackgroundDrawable;
import org.telegram.utils.glass.source.GlassSourceBitmap;

/**
 * Shared wallpaper snapshot cache + API 33+ AGSL RuntimeShader renderer
 * for Liquid Glass chat message bubbles.
 */
public final class GlassBubbleRenderer {

    private static final int MAX_SNAPSHOT_SIDE = 720;
    private static final LruCache<String, Bitmap> SNAPSHOT_CACHE = new LruCache<>(3);
    private static String cachedShaderSource;

    private GlassBubbleRenderer() {
    }

    public static final class SnapshotResult {
        public final Bitmap bitmap;
        public final Matrix baseMatrix;
        public final boolean matrixIsInContainerSpace;

        SnapshotResult(Bitmap bitmap, Matrix baseMatrix, boolean matrixIsInContainerSpace) {
            this.bitmap = bitmap;
            this.baseMatrix = baseMatrix;
            this.matrixIsInContainerSpace = matrixIsInContainerSpace;
        }
    }

    public static final class CellState {
        RuntimeShader shader;
        boolean shaderFailed;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Bitmap lastBitmap;
        BitmapShader bitmapShader;
        final Matrix matrix = new Matrix();
    }

    public static void clearSnapshotCache() {
        SNAPSHOT_CACHE.evictAll();
    }

    @Nullable
    public static SnapshotResult resolveWallpaperSnapshot(
            @Nullable Theme.ResourcesProvider resourcesProvider,
            @Nullable GlassSourceBitmap bitmapSource,
            int containerW,
            int containerH
    ) {
        boolean liquid = (LiquidGlassConfig.isLiquidGlassEnabled() || LiquidGlassConfig.isMaterialGlassComposeEnabled())
                && LiquidGlassConfig.glassMessages;
        return resolveWallpaperSnapshot(resourcesProvider, bitmapSource, containerW, containerH, liquid);
    }

    @Nullable
    public static SnapshotResult resolveWallpaperSnapshot(
            @Nullable Theme.ResourcesProvider resourcesProvider,
            @Nullable GlassSourceBitmap bitmapSource,
            int containerW,
            int containerH,
            boolean liquidGlassOn
    ) {
        Drawable wallpaperDrawable = null;
        if (resourcesProvider instanceof ChatActivity.ThemeDelegate) {
            wallpaperDrawable = ((ChatActivity.ThemeDelegate) resourcesProvider).getWallpaperDrawable();
        }
        int cW = containerW > 0 ? containerW : (AndroidUtilities.displaySize.x > 0 ? AndroidUtilities.displaySize.x : 1080);
        int cH = containerH > 0 ? containerH : (AndroidUtilities.displaySize.y > 0 ? AndroidUtilities.displaySize.y : 1920);

        boolean composeParity = LiquidGlassConfig.isMaterialGlassComposeEnabled() && LiquidGlassConfig.glassMessages;
        float blurScale = SolegramGlass.blurScale();
        int blurRadius = composeParity
                ? Math.max(0, Math.min(14, Math.round(LiquidGlassConfig.materialGlassBlurDp())))
                : (liquidGlassOn
                        ? Math.max(0, Math.min(8, Math.round(4f * blurScale)))
                        : Math.max(3, Math.min(26, Math.round(16f * blurScale))));

        if (wallpaperDrawable != null) {
            boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
            String key = buildWallpaperSignature(wallpaperDrawable, cW, cH, blurRadius, liquidGlassOn, composeParity, isDark);
            Bitmap snap = SNAPSHOT_CACHE.get(key);
            if (snap == null || snap.isRecycled()) {
                snap = captureAndBlurWallpaper(wallpaperDrawable, cW, cH, blurRadius);
                if (snap != null) {
                    SNAPSHOT_CACHE.put(key, snap);
                }
            }
            if (snap != null && !snap.isRecycled()) {
                Matrix m = new Matrix();
                float sx = cW / Math.max(1f, (float) snap.getWidth());
                float sy = cH / Math.max(1f, (float) snap.getHeight());
                float scale = Math.max(sx, sy);
                float dx = (cW - snap.getWidth() * scale) * 0.5f;
                float dy = (cH - snap.getHeight() * scale) * 0.5f;
                m.setScale(scale, scale);
                m.postTranslate(dx, dy);
                return new SnapshotResult(snap, m, true);
            }
        }

        if (bitmapSource != null) {
            Bitmap srcBmp = bitmapSource.getBitmap();
            if (srcBmp != null && !srcBmp.isRecycled()) {
                return new SnapshotResult(srcBmp, new Matrix(bitmapSource.getMatrix()), true);
            }
        }
        return null;
    }

    private static String buildWallpaperSignature(Drawable drawable, int cW, int cH, int blurRadius, boolean liquidGlassOn, boolean composeParity, boolean isDark) {
        StringBuilder sb = new StringBuilder(96);
        sb.append(System.identityHashCode(drawable))
                .append('|').append(composeParity ? 'M' : (liquidGlassOn ? 'L' : 'F'))
                .append('|').append(isDark ? 1 : 0)
                .append('|').append(blurRadius)
                .append('|').append(cW / 64).append('x').append(cH / 64);
        if (drawable instanceof ChatBackgroundDrawable) {
            ChatBackgroundDrawable chatBg = (ChatBackgroundDrawable) drawable;
            Drawable inner = chatBg.getFullResDrawable();
            sb.append("|cbg:").append(inner != null ? System.identityHashCode(inner) : 0);
            if (inner instanceof BitmapDrawable) {
                Bitmap b = ((BitmapDrawable) inner).getBitmap();
                sb.append(':').append(b != null ? System.identityHashCode(b) : 0);
            } else if (inner instanceof MotionBackgroundDrawable) {
                appendMotionSignature(sb, (MotionBackgroundDrawable) inner);
            } else if (inner instanceof ColorDrawable) {
                sb.append("|col:").append(((ColorDrawable) inner).getColor());
            }
        } else if (drawable instanceof MotionBackgroundDrawable) {
            appendMotionSignature(sb, (MotionBackgroundDrawable) drawable);
        } else if (drawable instanceof ColorDrawable) {
            sb.append("|col:").append(((ColorDrawable) drawable).getColor());
        } else if (drawable instanceof BitmapDrawable) {
            Bitmap b = ((BitmapDrawable) drawable).getBitmap();
            sb.append("|bmp:").append(b != null ? System.identityHashCode(b) : 0);
        }
        return sb.toString();
    }

    private static void appendMotionSignature(StringBuilder sb, MotionBackgroundDrawable mb) {
        int[] colors = mb.getColors();
        Bitmap bmp = mb.getBitmap();
        Bitmap pat = mb.getPatternBitmap();
        sb.append("|mb:")
                .append(mb.getIntensity())
                .append(':').append(mb.getPhase())
                .append(':').append(Math.round(mb.getPosAnimationProgress() * 16f))
                .append(':').append(bmp != null ? System.identityHashCode(bmp) : 0)
                .append(':').append(pat != null ? System.identityHashCode(pat) : 0);
        if (colors != null) {
            for (int c : colors) {
                sb.append(':').append(c);
            }
        }
    }

    @Nullable
    private static Bitmap captureAndBlurWallpaper(Drawable drawable, int cW, int cH, int blurRadius) {
        try {
            float aspect = Math.max(0.25f, Math.min(4f, cW / (float) Math.max(1, cH)));
            int snapW;
            int snapH;
            if (aspect >= 1f) {
                snapW = MAX_SNAPSHOT_SIDE;
                snapH = Math.max(48, Math.round(MAX_SNAPSHOT_SIDE / aspect));
            } else {
                snapH = MAX_SNAPSHOT_SIDE;
                snapW = Math.max(48, Math.round(MAX_SNAPSHOT_SIDE * aspect));
            }

            Bitmap bmp = Bitmap.createBitmap(snapW, snapH, Bitmap.Config.ARGB_8888);
            Canvas snapCanvas = new Canvas(bmp);

            Rect savedBounds = new Rect(drawable.getBounds());
            int savedAlpha = drawable.getAlpha();
            try {
                drawable.setAlpha(255);
                drawable.setBounds(0, 0, snapW, snapH);
                drawable.draw(snapCanvas);
            } finally {
                drawable.setAlpha(savedAlpha);
                if (!savedBounds.isEmpty()) {
                    drawable.setBounds(savedBounds);
                }
            }

            if (blurRadius > 0) {
                Utilities.stackBlurBitmap(bmp, blurRadius);
            }
            return bmp;
        } catch (Throwable t) {
            FileLog.e(t);
            return null;
        }
    }

    public static boolean drawRuntimeGlassBubble(
            Canvas canvas,
            CellState state,
            Path bubblePath,
            RectF rect,
            float[] radii,
            Bitmap bitmap,
            Matrix containerMatrix,
            float offsetX,
            float offsetY,
            float thicknessNorm,
            float refractionNorm,
            int foregroundVeilColor,
            float alphaInternal,
            boolean liquidGlassOn
    ) {
        if (Build.VERSION.SDK_INT < 33 || !canvas.isHardwareAccelerated() || state == null || bitmap == null || bitmap.isRecycled()) {
            return false;
        }
        try {
            if (state.shader == null && !state.shaderFailed) {
                if (cachedShaderSource == null) {
                    cachedShaderSource = AndroidUtilities.readRes(R.raw.solegram_glass_shader);
                }
                if (cachedShaderSource != null && !cachedShaderSource.isEmpty()) {
                    state.shader = new RuntimeShader(cachedShaderSource);
                } else {
                    state.shaderFailed = true;
                    return false;
                }
            }
            if (state.shader == null) {
                return false;
            }

            if (state.lastBitmap != bitmap || state.bitmapShader == null) {
                state.lastBitmap = bitmap;
                state.bitmapShader = new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                state.bitmapShader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                state.shader.setInputShader("img", state.bitmapShader);
            }

            state.matrix.set(containerMatrix);
            state.matrix.postTranslate(-offsetX, -offsetY);
            state.bitmapShader.setLocalMatrix(state.matrix);
            // Rebind input shader so HWUI picks up updated BitmapShader localMatrix deterministically.
            state.shader.setInputShader("img", state.bitmapShader);

            float bw = Math.max(2f, rect.width());
            float bh = Math.max(2f, rect.height());
            float cx = (rect.left + rect.right) * 0.5f;
            float cy = (rect.top + rect.bottom) * 0.5f;

            float topLeft = radii[0];
            float topRight = radii[2];
            float bottomRight = radii[4];
            float bottomLeft = radii[6];

            boolean composeParity = LiquidGlassConfig.isMaterialGlassComposeEnabled() && LiquidGlassConfig.glassMessages;
            float effectiveThickness;
            float effectiveIntensity;
            float index;
            float dispersion;
            float rim;
            int veilColor = foregroundVeilColor;

            if (composeParity) {
                float bevelScale = LiquidGlassConfig.materialGlassBevelScale();
                effectiveThickness = Math.max(1.5f, Math.min(AndroidUtilities.dpf2(11f) * bevelScale, Math.min(bw, bh) * 0.42f));
                float refractScale = Math.max(0f, Math.min(2.4f, Math.max(0, Math.min(300, LiquidGlassConfig.glassRefraction)) / 85f));
                effectiveIntensity = Math.max(0.01f, Math.min(2.0f, 0.75f * refractScale));
                index = Math.max(1.01f, Math.min(3.0f, LiquidGlassConfig.glassIndex / 100f));
                float dispScale = Math.max(0f, Math.min(2.5f, Math.max(0, Math.min(100, LiquidGlassConfig.glassDispersion)) / 38f));
                dispersion = Math.max(0f, Math.min(0.5f, 0.19f * dispScale));
                rim = Math.max(0f, Math.min(0.52f, LiquidGlassConfig.materialGlassRimScale() * 0.35f));

                int opacity = Math.max(0, Math.min(100, LiquidGlassConfig.glassOpacity));
                float clarityFactor = opacity <= 38
                        ? Math.max(0.1333f, opacity / 38f)
                        : 1.0f + 0.25f * ((opacity - 38) / 62f);
                float mgAlpha = Math.max(0.08f, Math.min(0.82f, 0.42f * clarityFactor));
                int rgb = ColorUtils.setAlphaComponent(foregroundVeilColor, 255);
                int tintColor = SolegramGlass.tintColor(null);
                if (tintColor != 0 && LiquidGlassConfig.glassTintAmount > 0) {
                    float tintBlend = Math.max(0.18f, Math.min(0.85f, LiquidGlassConfig.glassTintAmount / 60f));
                    rgb = ColorUtils.blendARGB(rgb, tintColor | 0xFF000000, tintBlend);
                }
                veilColor = ColorUtils.setAlphaComponent(rgb, Math.round(mgAlpha * 255f));
            } else {
                effectiveThickness = liquidGlassOn
                        ? Math.max(
                                1.5f,
                                Math.min(SolegramGlass.thickness(AndroidUtilities.dpf2(11f)), SolegramGlass.thicknessLimit(Math.min(bw, bh)))
                        )
                        : Math.max(1.5f, Math.min(AndroidUtilities.dpf2(11f) * thicknessNorm, Math.min(bw, bh) * 0.4f));
                effectiveIntensity = liquidGlassOn
                        ? Math.max(0.01f, SolegramGlass.intensity(0.75f))
                        : Math.max(0.01f, 0.32f * Math.max(0.25f, refractionNorm));
                index = liquidGlassOn ? SolegramGlass.index(1.5f) : 1.5f;
                dispersion = liquidGlassOn ? SolegramGlass.dispersion() : 0f;
                rim = liquidGlassOn ? SolegramGlass.rim() : 0f;
            }

            float fa = Color.alpha(veilColor) / 255f;
            float fr = (Color.red(veilColor) / 255f) * fa;
            float fg = (Color.green(veilColor) / 255f) * fa;
            float fb = (Color.blue(veilColor) / 255f) * fa;

            state.shader.setFloatUniform("center", cx, cy);
            state.shader.setFloatUniform("size", bw * 0.5f, bh * 0.5f);
            state.shader.setFloatUniform("radius", bottomRight, topRight, bottomLeft, topLeft);
            state.shader.setFloatUniform("thickness", effectiveThickness);
            state.shader.setFloatUniform("refract_intensity", effectiveIntensity);
            state.shader.setFloatUniform("refract_index", index);
            state.shader.setFloatUniform("foreground_color_premultiplied", fr, fg, fb, fa);
            state.shader.setFloatUniform("dispersion", dispersion);
            state.shader.setFloatUniform("rim", rim);

            state.paint.setShader(state.shader);
            state.paint.setStyle(Paint.Style.FILL);
            state.paint.setAlpha(Math.max(0, Math.min(255, Math.round(255f * alphaInternal))));
            canvas.drawPath(bubblePath, state.paint);
            return true;
        } catch (Throwable t) {
            state.shaderFailed = true;
            FileLog.e(t);
            return false;
        }
    }
}

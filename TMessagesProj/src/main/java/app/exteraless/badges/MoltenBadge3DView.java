package app.exteraless.badges;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.Gravity;
import android.widget.FrameLayout;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Premium.GLIcon.GLIconRenderer;
import org.telegram.ui.Components.Premium.GLIcon.GLIconTextureView;
import org.telegram.ui.Components.Premium.GLIcon.Icon3D;
import org.telegram.ui.Components.Premium.StarParticlesView;

public final class MoltenBadge3DView extends FrameLayout {

    public final GLIconTextureView iconView;
    public final StarParticlesView particlesView;
    public final int color1;
    public final int color2;
    private boolean externalEnterAnimation;

    public MoltenBadge3DView(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        setClipChildren(false);
        setClipToPadding(false);

        final int particlesCount = switch (SharedConfig.getDevicePerformanceClass()) {
            case SharedConfig.PERFORMANCE_CLASS_HIGH -> 90;
            case SharedConfig.PERFORMANCE_CLASS_AVERAGE -> 50;
            default -> 25;
        };
        particlesView = new StarParticlesView(context, particlesCount) {
            @Override
            protected void configure() {
                super.configure();
                drawable.useGradient = false;
                drawable.useBlur = false;
                drawable.forceMaxAlpha = true;
                drawable.checkBounds = true;
                drawable.colorKey = Theme.key_featuredStickers_addButton;
                drawable.resourcesProvider = resourcesProvider;
                drawable.init();
            }
        };
        addView(particlesView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 190, Gravity.CENTER));

        final int accentColor = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider);
        color1 = shiftColor(accentColor, -10f, .75f, 1.15f);
        color2 = shiftColor(accentColor, 18f, .6f, 1.1f);
        int edgeColor = ColorUtils.blendARGB(accentColor, Theme.getColor(Theme.key_dialogBackground, resourcesProvider), 0.5f);
        iconView = createIcon(context, resourcesProvider, color1, color2, edgeColor);
        iconView.setStarParticlesView(particlesView);
        addView(iconView, LayoutHelper.createFrame(160, 160, Gravity.CENTER));
    }

    public void setExternalEnterAnimation(boolean enabled) {
        externalEnterAnimation = enabled;
        if (enabled) {
            iconView.setAlpha(0f);
            iconView.setScaleX(0.14f);
            iconView.setScaleY(0.14f);
            particlesView.setAlpha(0f);
            particlesView.setScaleX(0.32f);
            particlesView.setScaleY(0.32f);
            if (iconView.mRenderer != null) {
                iconView.mRenderer.angleX = -390f;
                iconView.mRenderer.angleY = -22f;
            }
        }
    }

    private GLIconTextureView createIcon(
            Context context,
            Theme.ResourcesProvider resourcesProvider,
            int color1,
            int color2,
            int edgeColor
    ) {
        GLIconTextureView view = new GLIconTextureView(context, GLIconRenderer.DIALOG_STYLE, Icon3D.TYPE_MOLTEN_BADGE) {
            @Override
            protected void onAttachedToWindow() {
                super.onAttachedToWindow();
                setPaused(false);
                if (!externalEnterAnimation) {
                    startEnterAnimation(-360, 100);
                }
            }

            @Override
            protected void onDetachedFromWindow() {
                super.onDetachedFromWindow();
                setPaused(true);
            }
        };
        Bitmap bitmap = Bitmap.createBitmap(50, 50, Bitmap.Config.ARGB_8888);
        new Canvas(bitmap).drawColor(edgeColor);
        view.setBackgroundBitmap(bitmap);
        view.mRenderer.resourcesProvider = resourcesProvider;
        view.mRenderer.setColors(color1, color2);
        return view;
    }

    public void setEngravingText(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            final Bitmap mask = MoltenBadgeEngraving.createMask(text);
            AndroidUtilities.runOnUIThread(() -> iconView.mRenderer.setEngraving(mask));
        });
    }

    static int shiftColor(int color, float hueShift, float saturationScale, float valueScale) {
        final float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[0] = (hsv[0] + hueShift + 360f) % 360f;
        hsv[1] = Math.min(1f, hsv[1] * saturationScale);
        hsv[2] = Math.min(1f, hsv[2] * valueScale);
        return Color.HSVToColor(Color.alpha(color), hsv);
    }
}

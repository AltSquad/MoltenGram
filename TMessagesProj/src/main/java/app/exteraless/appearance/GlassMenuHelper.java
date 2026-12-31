package app.exteraless.appearance;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.ReactionsContainerLayout;
import org.telegram.ui.Components.ScrimOptions;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProvider;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProviderBuilder;
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl;
import org.telegram.ui.Components.blur3.utils.Blur3Utils;
import org.telegram.utils.glass.source.GlassSourceBitmap;
import org.telegram.utils.glass.source.GlassSourceColor;

import app.exteraless.glass.LiquidGlassConfig;
import app.exteraless.glass.SolegramGlass;
import app.exteraless.glass.SolegramLiveGlass;

/**
 * Elevated Glass helper for message context menus and the reactions bar.
 *
 * <p>Uses MoltenGram's canonical {@link SolegramGlass} menu radius, translucent fill, rim outline,
 * and elevation shadow. Blur can be toggled independently via
 * {@link AppearanceConfig#glassMessageMenuBlur()} without sacrificing RenderNode cycle safety.
 */
public abstract class GlassMenuHelper {

    private GlassMenuHelper() {
    }

    public static boolean isEnabled(int currentAccount, Theme.ResourcesProvider resourcesProvider) {
        return AppearanceConfig.glassMessageMenu();
    }

    public static boolean isBlurEnabled(int currentAccount, Theme.ResourcesProvider resourcesProvider) {
        return AppearanceConfig.glassMessageMenu()
            && AppearanceConfig.glassMessageMenuBlur()
            && BlurredBackgroundProviderImpl.checkBlurEnabled(currentAccount, resourcesProvider);
    }

    public static boolean usesExternalLiveGlass(int currentAccount, Theme.ResourcesProvider resourcesProvider) {
        if (!isBlurEnabled(currentAccount, resourcesProvider)) {
            return false;
        }
        return SolegramLiveGlass.menusOn()
            || (LiquidGlassConfig.isMaterialGlassComposeEnabled() && LiquidGlassConfig.glassMenus);
    }

    private static BlurredBackgroundProviderBuilder scrimMenuGlass(Theme.ResourcesProvider resourcesProvider) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, isDark) -> SolegramGlass.menuFill(
                Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, r), isDark))
            .setStrokeColorTop(SolegramGlass.MENU_RIM_TOP_LIGHT, SolegramGlass.MENU_RIM_TOP_DARK)
            .setStrokeColorBottom(SolegramGlass.menuEdgeBottomRaw(false), SolegramGlass.menuEdgeBottomRaw(true))
            .setStrokeWidth(
                AndroidUtilities.dpf2(SolegramGlass.MENU_RIM_WIDTH_DP),
                AndroidUtilities.dpf2(SolegramGlass.MENU_EDGE_BOTTOM_WIDTH_DP));
    }

    public static BlurredBackgroundProvider scrimMenuBackground(Theme.ResourcesProvider resourcesProvider) {
        return scrimMenuGlass(resourcesProvider)
            .setShadowColor(SolegramGlass.MENU_SHADOW_LIGHT, SolegramGlass.MENU_SHADOW_DARK)
            .setShadowLayer(
                AndroidUtilities.dpf2(SolegramGlass.MENU_SHADOW_RADIUS_DP),
                0.0f,
                AndroidUtilities.dpf2(SolegramGlass.MENU_SHADOW_DY_DP))
            .build();
    }

    public static BlurredBackgroundProvider scrimMenuBackgroundFill(Theme.ResourcesProvider resourcesProvider) {
        return scrimMenuGlass(resourcesProvider)
            .setShadowColor(0, 0)
            .build();
    }

    public static BlurredBackgroundDrawable createPanelBackground(BlurredBackgroundDrawableViewFactory factory,
                                                                  Theme.ResourcesProvider resourcesProvider,
                                                                  View view) {
        return factory.create(view, true)
            .setColorProvider(scrimMenuBackground(resourcesProvider))
            .setRadius(SolegramGlass.menuRadius())
            .setPadding(AndroidUtilities.dp(8.0f))
            .setHasPadding(true);
    }

    /**
     * Elevated Glass surface without live blur sampling or RenderNode recording.
     * Used when {@link AppearanceConfig#glassMessageMenuBlur()} is disabled or system blur is unavailable.
     */
    public static BlurredBackgroundDrawable createSolidElevatedBackground(Theme.ResourcesProvider resourcesProvider,
                                                                        View view) {
        final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
        final int baseColor = Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, resourcesProvider);
        final GlassSourceColor source = new GlassSourceColor();
        source.setColor(baseColor | 0xFF000000);
        final BlurredBackgroundProvider solidProvider = new BlurredBackgroundProviderBuilder(resourcesProvider)
            .setBackgroundColor((r, dark) -> SolegramGlass.menuFill(
                Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, r), dark) | 0xE6000000)
            .setStrokeColorTop(SolegramGlass.MENU_RIM_TOP_LIGHT, SolegramGlass.MENU_RIM_TOP_DARK)
            .setStrokeColorBottom(SolegramGlass.menuEdgeBottomRaw(false), SolegramGlass.menuEdgeBottomRaw(true))
            .setShadowColor(SolegramGlass.MENU_SHADOW_LIGHT, SolegramGlass.MENU_SHADOW_DARK)
            .setShadowLayer(
                AndroidUtilities.dpf2(SolegramGlass.MENU_SHADOW_RADIUS_DP),
                0.0f,
                AndroidUtilities.dpf2(SolegramGlass.MENU_SHADOW_DY_DP))
            .setStrokeWidth(
                AndroidUtilities.dpf2(SolegramGlass.MENU_RIM_WIDTH_DP),
                AndroidUtilities.dpf2(SolegramGlass.MENU_EDGE_BOTTOM_WIDTH_DP))
            .build();
        final BlurredBackgroundDrawable drawable = new BlurredBackgroundDrawableViewFactory(source)
            .create(view, solidProvider, false);
        drawable.setRadius(SolegramGlass.menuRadius());
        drawable.setPadding(AndroidUtilities.dp(8.0f));
        drawable.setHasPadding(true);
        drawable.setColorProvider(solidProvider);
        if (isDark) {
            drawable.invalidateDisplayList();
        }
        return drawable;
    }

    public static BlurredBackgroundDrawable createFill(BlurredBackgroundDrawableViewFactory factory,
                                                       Theme.ResourcesProvider resourcesProvider,
                                                       View view) {
        return factory.create(view, true).setColorProvider(scrimMenuBackgroundFill(resourcesProvider));
    }

    public static void draw(BlurredBackgroundDrawable drawable, Canvas canvas, RectF rect, float radius, int alpha) {
        draw(drawable, canvas, rect, radius, alpha, 0.0f, 0.0f);
    }

    public static void draw(BlurredBackgroundDrawable drawable, Canvas canvas, RectF rect,
                            float radius, int alpha, float offsetX, float offsetY) {
        final boolean translate = offsetX != 0.0f || offsetY != 0.0f;
        if (translate) {
            canvas.save();
            canvas.translate(-offsetX, -offsetY);
        }
        drawable.setRadius(radius);
        drawable.setAlpha(alpha);
        drawable.setBounds(
            Math.round(rect.left + offsetX),
            Math.round(rect.top + offsetY),
            Math.round(rect.right + offsetX),
            Math.round(rect.bottom + offsetY));
        drawable.draw(canvas);
        if (translate) {
            canvas.restore();
        }
    }

    public static void applyToGaps(View view, int color) {
        applyToGaps(view, color, false);
    }

    public static void applyToGaps(View view, int color, boolean dividerVisible) {
        if (view instanceof ActionBarPopupWindow.GapView) {
            final ActionBarPopupWindow.GapView gapView = (ActionBarPopupWindow.GapView) view;
            gapView.setColor(color);
            gapView.setDividerVisible(dividerVisible);
        } else if (view instanceof ViewGroup) {
            final ViewGroup viewGroup = (ViewGroup) view;
            for (int i = 0; i < viewGroup.getChildCount(); i++) {
                applyToGaps(viewGroup.getChildAt(i), color, dividerVisible);
            }
        }
    }

    public static void applyToPopup(BlurredBackgroundDrawableViewFactory factory,
                                    Theme.ResourcesProvider resourcesProvider,
                                    ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout) {
        applyToPopup(factory, resourcesProvider, popupLayout, true);
    }

    public static void applyToPopup(BlurredBackgroundDrawableViewFactory factory,
                                    Theme.ResourcesProvider resourcesProvider,
                                    ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout,
                                    boolean withBlur) {
        if (withBlur && factory != null) {
            popupLayout.setBackground(createPanelBackground(factory, resourcesProvider, popupLayout));
            popupLayout.setGlassBackgroundFactory(factory);
            if (popupLayout.getSwipeBack() != null) {
                popupLayout.getSwipeBack().setForegroundDrawable(createFill(factory, resourcesProvider, popupLayout.getSwipeBack()));
            }
        } else {
            popupLayout.setGlassBackgroundFactory(null);
            popupLayout.setBackground(createSolidElevatedBackground(resourcesProvider, popupLayout));
            if (popupLayout.getSwipeBack() != null) {
                popupLayout.getSwipeBack().setForegroundDrawable(null);
            }
        }
    }

    public static void applyToReactions(BlurredBackgroundDrawableViewFactory factory,
                                        Theme.ResourcesProvider resourcesProvider,
                                        ReactionsContainerLayout reactionsContainerLayout) {
        reactionsContainerLayout.setGlassBackground(factory, scrimMenuBackgroundFill(resourcesProvider));
    }

    public static void applyToReusedMenu(BlurredBackgroundDrawableViewFactory factory,
                                         GlassSourceBitmap sourceBitmap,
                                         Theme.ResourcesProvider resourcesProvider,
                                         ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout,
                                         View rootView,
                                         boolean glass) {
        applyToReusedMenu(factory, resourcesProvider, popupLayout, glass);
        if (popupLayout != null && glass && AppearanceConfig.glassMessageMenuBlur()) {
            captureBlur(sourceBitmap, factory, rootView);
        }
    }

    public static void applyToReusedMenu(BlurredBackgroundDrawableViewFactory factory,
                                         Theme.ResourcesProvider resourcesProvider,
                                         ActionBarPopupWindow.ActionBarPopupWindowLayout popupLayout,
                                         boolean glass) {
        if (popupLayout == null) {
            return;
        }
        if (glass) {
            applyToPopup(factory, resourcesProvider, popupLayout, AppearanceConfig.glassMessageMenuBlur());
            applyToGaps(popupLayout, separatorColor(true, resourcesProvider));
        } else {
            popupLayout.setGlassBackgroundFactory(null);
            final Drawable background = popupLayout.getResources().getDrawable(R.drawable.popup_fixed_alert4).mutate();
            popupLayout.setBackgroundDrawable(background);
            popupLayout.setBackgroundColor(Theme.getColor(Theme.key_actionBarDefaultSubmenuBackground, resourcesProvider));
            if (popupLayout.getSwipeBack() != null) {
                popupLayout.getSwipeBack().setForegroundDrawable(null);
            }
            applyToGaps(popupLayout, separatorColor(false, resourcesProvider), true);
        }
    }

    public static void captureBlur(final GlassSourceBitmap sourceBitmap,
                                   final BlurredBackgroundDrawableViewFactory factory,
                                   final View view) {
        if (!AppearanceConfig.glassMessageMenuBlur() || sourceBitmap == null || factory == null || view == null) {
            return;
        }
        ScrimOptions.makeGlobalBlurBitmaps((bitmapBg, bitmapOptions) -> {
            sourceBitmap.setBitmap(bitmapOptions);
            Blur3Utils.checkBitmapSourceMatrixScale(sourceBitmap, view);
            factory.invalidateAllLinkedViews();
        });
    }

    public static int separatorColor(boolean glass, Theme.ResourcesProvider resourcesProvider) {
        if (!glass) {
            return Theme.getColor(Theme.key_actionBarDefaultSubmenuSeparator, resourcesProvider);
        }
        final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
        return Theme.multAlpha(Theme.getColor(Theme.key_actionBarDefaultSubmenuItem, resourcesProvider),
            isDark ? 0.04f : 0.07f);
    }
}

package app.exteraless.player;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Build;

import androidx.core.graphics.ColorUtils;

import com.google.android.material.color.utilities.DynamicScheme;
import com.google.android.material.color.utilities.Hct;
import com.google.android.material.color.utilities.QuantizerCelebi;
import com.google.android.material.color.utilities.Score;

import org.telegram.ui.ActionBar.Theme;

import java.util.List;
import java.util.Map;

import tw.nekomimi.nekogram.helpers.MonetHelper;

public final class PlayerColors {

    public final boolean dark;
    public final int surface;
    public final int surfaceLow;
    public final int surfaceContainer;
    public final int surfaceHigh;
    public final int onSurface;
    public final int onSurfaceVariant;
    public final int outlineVariant;
    public final int primary;
    public final int onPrimary;
    public final int primaryContainer;
    public final int onPrimaryContainer;
    public final int secondaryContainer;
    public final int onSecondaryContainer;

    private PlayerColors(boolean dark, int[] c) {
        this.dark = dark;
        surface = c[0];
        surfaceLow = c[1];
        surfaceContainer = c[2];
        surfaceHigh = c[3];
        onSurface = c[4];
        onSurfaceVariant = c[5];
        outlineVariant = c[6];
        primary = c[7];
        onPrimary = c[8];
        primaryContainer = c[9];
        onPrimaryContainer = c[10];
        secondaryContainer = c[11];
        onSecondaryContainer = c[12];
    }

    private int[] values() {
        return new int[]{surface, surfaceLow, surfaceContainer, surfaceHigh, onSurface, onSurfaceVariant, outlineVariant,
                primary, onPrimary, primaryContainer, onPrimaryContainer, secondaryContainer, onSecondaryContainer};
    }

    public static PlayerColors fromSeed(int seed, boolean dark) {
        int palette = app.exteraless.appearance.AppearanceConfig.playerPaletteStyle();
        boolean isAmoled = dark && app.exteraless.appearance.AppearanceConfig.isCurrentThemeAmoled();
        boolean followTheme = palette == app.exteraless.appearance.AppearanceConfig.MONET_PALETTE_FOLLOW_THEME
                && app.exteraless.appearance.AppearanceConfig.playerColorStyle() == 1;
        if (followTheme) {
            Theme.ThemeInfo activeTheme = Theme.getActiveTheme();
            if (Build.VERSION.SDK_INT >= 31 && activeTheme != null && activeTheme.isMonet()) {
                String suffix = dark ? "_dark" : "_light";
                Integer surf = MonetHelper.getColorOrNull("surface" + suffix);
                Integer surfLow = MonetHelper.getColorOrNull("surface_container_low" + suffix);
                Integer surfCont = MonetHelper.getColorOrNull("surface_container" + suffix);
                Integer surfHigh = MonetHelper.getColorOrNull("surface_container_high" + suffix);
                Integer onSurf = MonetHelper.getColorOrNull("on_surface" + suffix);
                Integer onSurfVar = MonetHelper.getColorOrNull("on_surface_variant" + suffix);
                Integer outVar = MonetHelper.getColorOrNull("outline_variant" + suffix);
                Integer prim = MonetHelper.getColorOrNull("primary" + suffix);
                Integer onPrim = MonetHelper.getColorOrNull("on_primary" + suffix);
                Integer primCont = MonetHelper.getColorOrNull("primary_container" + suffix);
                Integer onPrimCont = MonetHelper.getColorOrNull("on_primary_container" + suffix);
                Integer secCont = MonetHelper.getColorOrNull("secondary_container" + suffix);
                Integer onSecCont = MonetHelper.getColorOrNull("on_secondary_container" + suffix);
                if (surf != null && prim != null && onSurf != null) {
                    int resolvedSurface = isAmoled ? 0xff000000 : surf;
                    int resolvedLow = isAmoled
                            ? Hct.from(Hct.fromInt(surf | 0xff000000).getHue(), Math.min(8.0, Hct.fromInt(surf | 0xff000000).getChroma()), 6.0).toInt() | 0xff000000
                            : (surfLow != null ? surfLow : surf);
                    int resolvedContainer = isAmoled
                            ? Hct.from(Hct.fromInt(surf | 0xff000000).getHue(), Math.min(8.0, Hct.fromInt(surf | 0xff000000).getChroma()), 10.0).toInt() | 0xff000000
                            : (surfCont != null ? surfCont : surf);
                    int resolvedHigh = isAmoled
                            ? Hct.from(Hct.fromInt(surf | 0xff000000).getHue(), Math.min(10.0, Hct.fromInt(surf | 0xff000000).getChroma()), 15.0).toInt() | 0xff000000
                            : (surfHigh != null ? surfHigh : surf);
                    return new PlayerColors(dark, new int[]{
                            resolvedSurface,
                            resolvedLow,
                            resolvedContainer,
                            resolvedHigh,
                            onSurf,
                            onSurfVar != null ? onSurfVar : onSurf,
                            outVar != null ? outVar : onSurf,
                            prim,
                            onPrim != null ? onPrim : resolvedSurface,
                            primCont != null ? primCont : prim,
                            onPrimCont != null ? onPrimCont : onSurf,
                            secCont != null ? secCont : (primCont != null ? primCont : resolvedSurface),
                            onSecCont != null ? onSecCont : onSurf
                    });
                }
            }
            if (dark == Theme.isCurrentThemeDark()) {
                return fromActiveTheme(seed, dark, isAmoled);
            }
        }
        int effectivePalette;
        if (palette == app.exteraless.appearance.AppearanceConfig.MONET_PALETTE_FOLLOW_THEME) {
            if (followTheme) {
                int globalPalette = app.exteraless.appearance.AppearanceConfig.monetPaletteStyle();
                effectivePalette = globalPalette == app.exteraless.appearance.AppearanceConfig.MONET_PALETTE_FOLLOW_THEME
                        ? app.exteraless.appearance.AppearanceConfig.MONET_PALETTE_TONAL_SPOT
                        : globalPalette;
            } else {
                effectivePalette = app.exteraless.appearance.AppearanceConfig.MONET_PALETTE_EXPRESSIVE;
            }
        } else {
            effectivePalette = palette;
        }
        DynamicScheme s = app.exteraless.appearance.AppearanceConfig.createDynamicScheme(
                effectivePalette, Hct.fromInt(seed | 0xff000000), dark, 0.0);
        // Use monotonic HCT tonal elevation directly from DynamicScheme (no sRGB blendARGB distortion)
        // with true-black AMOLED tonal scale when AMOLED mode is active.
        int surface = isAmoled ? 0xff000000 : s.getSurface();
        int surfaceLow = isAmoled ? s.neutralPalette.tone(6) : s.getSurfaceContainerLow();
        int surfaceContainer = isAmoled ? s.neutralPalette.tone(10) : s.getSurfaceContainer();
        int surfaceHigh = isAmoled ? s.neutralPalette.tone(15) : s.getSurfaceContainerHigh();
        return new PlayerColors(dark, new int[]{
                surface, surfaceLow, surfaceContainer, surfaceHigh,
                s.getOnSurface(), s.getOnSurfaceVariant(), s.getOutlineVariant(),
                s.getPrimary(), s.getOnPrimary(), s.getPrimaryContainer(), s.getOnPrimaryContainer(),
                s.getSecondaryContainer(), s.getOnSecondaryContainer()
        });
    }

    private static PlayerColors fromActiveTheme(int seed, boolean dark, boolean isAmoled) {
        int rawSurf = Theme.getColor(Theme.key_windowBackgroundWhite);
        int surf = Color.alpha(rawSurf) != 0 ? (rawSurf | 0xff000000) : (dark ? 0xff1c1b1f : 0xfffef7ff);
        int rawGray = Theme.getColor(Theme.key_windowBackgroundGray);
        int gray = Color.alpha(rawGray) != 0 ? (rawGray | 0xff000000) : surf;
        int rawOnSurf = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
        int onSurf = Color.alpha(rawOnSurf) != 0 ? (rawOnSurf | 0xff000000) : (dark ? 0xffffffff : 0xff1c1b1f);
        int rawOnSurfVar = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText);
        int onSurfVar = Color.alpha(rawOnSurfVar) != 0 ? (rawOnSurfVar | 0xff000000)
                : ColorUtils.blendARGB(onSurf, surf, 0.35f);
        int rawDivider = Theme.getColor(Theme.key_divider);
        int outVar = Color.alpha(rawDivider) != 0 ? rawDivider
                : ColorUtils.setAlphaComponent(onSurf, dark ? 0x2e : 0x22);
        int rawPrim = Theme.getColor(Theme.key_featuredStickers_addButton);
        int prim = Color.alpha(rawPrim) != 0 ? (rawPrim | 0xff000000)
                : (Color.alpha(seed) != 0 ? (seed | 0xff000000) : 0xff4285f4);
        int rawOnPrim = Theme.getColor(Theme.key_featuredStickers_buttonText);
        int onPrim = (Color.alpha(rawOnPrim) != 0
                && ColorUtils.calculateContrast(rawOnPrim | 0xff000000, prim) >= 4.5)
                ? (rawOnPrim | 0xff000000)
                : app.exteraless.appearance.AppearanceConfig.contrastOnAccent(prim);

        int resolvedSurface = isAmoled ? 0xff000000 : surf;
        Hct surfHct = Hct.fromInt(surf);
        int resolvedLow = isAmoled
                ? (Hct.from(surfHct.getHue(), Math.min(8.0, surfHct.getChroma()), 6.0).toInt() | 0xff000000)
                : gray;
        int resolvedContainer = isAmoled
                ? (Hct.from(surfHct.getHue(), Math.min(8.0, surfHct.getChroma()), 10.0).toInt() | 0xff000000)
                : ColorUtils.blendARGB(resolvedSurface, onSurf, dark ? 0.06f : 0.04f);
        int resolvedHigh = isAmoled
                ? (Hct.from(surfHct.getHue(), Math.min(10.0, surfHct.getChroma()), 15.0).toInt() | 0xff000000)
                : ColorUtils.blendARGB(resolvedSurface, onSurf, dark ? 0.10f : 0.07f);
        int primCont = ColorUtils.blendARGB(resolvedSurface, prim, dark ? 0.24f : 0.14f) | 0xff000000;
        int onPrimCont = app.exteraless.appearance.AppearanceConfig.contrastOnAccent(primCont);
        int secCont = ColorUtils.blendARGB(resolvedSurface, prim, dark ? 0.16f : 0.10f) | 0xff000000;
        int onSecCont = app.exteraless.appearance.AppearanceConfig.contrastOnAccent(secCont);
        return new PlayerColors(dark, new int[]{
                resolvedSurface,
                resolvedLow,
                resolvedContainer,
                resolvedHigh,
                onSurf,
                onSurfVar,
                outVar,
                prim,
                onPrim,
                primCont,
                onPrimCont,
                secCont,
                onSecCont
        });
    }

    public static PlayerColors lerp(PlayerColors a, PlayerColors b, float t) {
        if (t <= 0f) {
            return a;
        }
        if (t >= 1f) {
            return b;
        }
        int[] from = a.values();
        int[] to = b.values();
        int[] out = new int[from.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = ColorUtils.blendARGB(from[i], to[i], t);
        }
        return new PlayerColors(b.dark, out);
    }

    public static Bitmap sample(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled() || bitmap.getWidth() <= 0 || bitmap.getHeight() <= 0) {
            return null;
        }
        try {
            Bitmap source = bitmap;
            if (Build.VERSION.SDK_INT >= 26 && bitmap.getConfig() == Bitmap.Config.HARDWARE) {
                source = bitmap.copy(Bitmap.Config.ARGB_8888, false);
                if (source == null) {
                    return null;
                }
            }
            int w = source.getWidth();
            int h = source.getHeight();
            float k = Math.min(1f, 112f / Math.max(w, h));
            int sw = Math.max(1, Math.round(w * k));
            int sh = Math.max(1, Math.round(h * k));
            Bitmap small = Bitmap.createScaledBitmap(source, sw, sh, true);
            if (small == source) {
                small = source.copy(Bitmap.Config.ARGB_8888, false);
            }
            return small;
        } catch (Throwable e) {
            return null;
        }
    }

    public static int seedFromSample(Bitmap small, int fallback) {
        if (small == null) {
            return fallback;
        }
        try {
            int w = small.getWidth();
            int h = small.getHeight();
            int[] pixels = new int[w * h];
            small.getPixels(pixels, 0, w, 0, 0, w, h);
            Map<Integer, Integer> quantized = QuantizerCelebi.quantize(pixels, 128);
            List<Integer> ranked = Score.score(quantized, 1, fallback, true);
            return ranked.isEmpty() ? fallback : ranked.get(0);
        } catch (Throwable e) {
            return fallback;
        }
    }

    public static boolean isDark(Theme.ResourcesProvider resourcesProvider) {
        return ColorUtils.calculateLuminance(Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider)) < 0.5;
    }

    public static int noCoverSeed(Theme.ResourcesProvider resourcesProvider) {
        if (Build.VERSION.SDK_INT >= 31 && Theme.getActiveTheme() != null && Theme.getActiveTheme().isMonet()) {
            Integer monet = MonetHelper.getColorOrNull("a1_500");
            if (monet != null && Color.alpha(monet) != 0) {
                return monet | 0xff000000;
            }
        }
        return fallbackSeed(resourcesProvider);
    }

    public static int fallbackSeed(Theme.ResourcesProvider resourcesProvider) {
        int color = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider);
        return Color.alpha(color) == 0 ? 0xff4285f4 : color | 0xff000000;
    }

    public boolean lightStatusBar() {
        return ColorUtils.calculateLuminance(surface) > 0.5;
    }

    public int scrim() {
        return dark ? 0x8c000000 : 0x52000000;
    }

    public int shadow() {
        return 0x22000000;
    }

    public int ripple() {
        return ColorUtils.setAlphaComponent(onSurface, 0x1f);
    }

    public Theme.ResourcesProvider provider(Theme.ResourcesProvider base) {
        return new Theme.ResourcesProvider() {
            @Override
            public int getColor(int key) {
                if (key == Theme.key_actionBarDefaultSubmenuBackground || key == Theme.key_dialogBackground) {
                    return surfaceContainer;
                } else if (key == Theme.key_actionBarDefaultSubmenuItem || key == Theme.key_dialogTextBlack
                        || key == Theme.key_windowBackgroundWhiteBlackText) {
                    return onSurface;
                } else if (key == Theme.key_actionBarDefaultSubmenuItemIcon || key == Theme.key_dialogTextGray2
                        || key == Theme.key_windowBackgroundWhiteGrayText) {
                    return onSurfaceVariant;
                } else if (key == Theme.key_actionBarDefaultSubmenuSeparator || key == Theme.key_windowBackgroundGray) {
                    return surfaceLow;
                } else if (key == Theme.key_dialogButtonSelector || key == Theme.key_listSelector) {
                    return ripple();
                } else if (key == Theme.key_windowBackgroundWhite) {
                    return surface;
                } else if (key == Theme.key_featuredStickers_addButton || key == Theme.key_windowBackgroundWhiteBlueText) {
                    return primary;
                }
                return Theme.getColor(key, base);
            }

            @Override
            public boolean isDark() {
                return dark;
            }
        };
    }
}

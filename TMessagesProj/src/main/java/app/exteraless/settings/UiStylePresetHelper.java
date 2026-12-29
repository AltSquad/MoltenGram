package app.exteraless.settings;

import android.content.SharedPreferences;
import android.os.Build;

import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.Switch;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.MainTabsLayout;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.glass.GlassBubbleRenderer;
import app.exteraless.glass.LiquidGlassConfig;
import app.exteraless.player.VideoSeekBarConfig;
import tw.nekomimi.nekogram.NekoConfig;
import xyz.nextalone.nagram.NaConfig;

/**
 * Isolated helper managing MoltenGram's master UI style presets and granular surface state:
 * Classic Telegram / Classic MD3 / Material 3 Expressive / Liquid Glass / Custom.
 *
 * Applies every preset live across Theme, GlassEngine, Blur3, QrGlass, PlayerMiniView,
 * MainTabsLayout, folder chips, seekbars, and active fragments so switching never leaves
 * a stale visual style behind.
 */
public final class UiStylePresetHelper {

    public static final int PRESET_CLASSIC = 0;
    public static final int PRESET_MD3_CLASSIC = 1;
    public static final int PRESET_MD3 = 2;
    public static final int PRESET_LIQUID_GLASS = 3;
    public static final int PRESET_CUSTOM = 4;

    private static final String KEY_LAST_PRESET = "MG_uiStylePreset";
    private static final int STYLE_MD3 = 2;

    private UiStylePresetHelper() {
    }

    private static SharedPreferences prefs() {
        return NekoConfig.getPreferences();
    }

    private static boolean isRussian() {
        try {
            LocaleController.LocaleInfo info = LocaleController.getInstance().getCurrentLocaleInfo();
            String code = info == null ? null : info.getLangCode();
            return code != null && code.toLowerCase(java.util.Locale.US).startsWith("ru");
        } catch (Throwable ignore) {
            return false;
        }
    }

    public static String getSectionTitle() {
        return isRussian() ? "Стиль интерфейса" : "Interface Style";
    }

    public static String getPresetRowTitle() {
        return isRussian() ? "Пресет оформления" : "UI Style Preset";
    }

    public static String getPresetSubtitle() {
        return isRussian()
                ? "Мгновенное переключение между классическим Telegram, классическим MD3, Material 3 Expressive и Liquid Glass без перезапуска."
                : "Instantly switch between Classic Telegram, Classic MD3, Material 3 Expressive, and Liquid Glass without restarting.";
    }

    public static String getPresetName(int preset) {
        boolean ru = isRussian();
        switch (preset) {
            case PRESET_CLASSIC:
                return ru ? "Классический Telegram" : "Classic Telegram";
            case PRESET_MD3_CLASSIC:
                return ru ? "Классический MD3" : "Classic MD3";
            case PRESET_MD3:
                return "Material 3 Expressive";
            case PRESET_LIQUID_GLASS:
                return "Liquid Glass";
            case PRESET_CUSTOM:
            default:
                return ru ? "Пользовательский" : "Custom";
        }
    }

    public static String[] getSelectablePresetNames() {
        return new String[]{
                getPresetName(PRESET_CLASSIC),
                getPresetName(PRESET_MD3_CLASSIC),
                getPresetName(PRESET_MD3),
                getPresetName(PRESET_LIQUID_GLASS)
        };
    }

    public static String getCurrentPresetName() {
        return getPresetName(detectCurrentPreset());
    }

    /**
     * Inspects live configuration flags so the displayed preset always matches reality
     * (automatically returning {@link #PRESET_CUSTOM} when the user customizes individual surfaces).
     */
    public static int detectCurrentPreset() {
        AppearanceConfig.init();
        if (isClassicState()) {
            return PRESET_CLASSIC;
        }
        if (isLiquidGlassState()) {
            return PRESET_LIQUID_GLASS;
        }
        if (isMd3ExpressiveState()) {
            return PRESET_MD3;
        }
        if (isMd3ClassicState()) {
            return PRESET_MD3_CLASSIC;
        }
        return PRESET_CUSTOM;
    }

    public static boolean isClassicState() {
        AppearanceConfig.init();
        boolean anyGlass = LiquidGlassConfig.glassOn
                || LiquidGlassConfig.materialGlassCompose
                || AppearanceConfig.glassMessages.Bool()
                || AppearanceConfig.liquidGlassNavBar.Bool()
                || AppearanceConfig.liquidGlassFab.Bool();
        if (anyGlass) {
            return false;
        }
        boolean anyMd3 = AppearanceConfig.squareFab.Bool()
                || AppearanceConfig.md3FabSpeedDial.Bool()
                || AppearanceConfig.sectionRadius.Int() > 0
                || AppearanceConfig.separateHeaders.Bool()
                || AppearanceConfig.newLoadingStyle.Bool()
                || AppearanceConfig.newChatHeaderStyle.Bool()
                || AppearanceConfig.newNavigationBarStyle.Bool()
                || AppearanceConfig.m3ListItems.Bool()
                || AppearanceConfig.newProfileActionsStyle.Bool()
                || AppearanceConfig.md3Player.Bool()
                || AppearanceConfig.md3MiniPlayer.Bool()
                || AppearanceConfig.chipFoldersEnabled.Bool()
                || MainTabsLayout.isBottomNavigationFloating()
                || MainTabsLayout.isBottomNavigationExpressive()
                || NaConfig.INSTANCE.getSwitchStyle().Int() != Switch.SWITCH_STYLE_DEFAULT
                || NaConfig.INSTANCE.getSliderStyle().Int() != 0;
        return !anyMd3;
    }

    private static boolean isLiquidGlassState() {
        return LiquidGlassConfig.glassOn
                && !LiquidGlassConfig.materialGlassCompose
                && LiquidGlassConfig.glassHeaderButtons
                && LiquidGlassConfig.frostedHeaders
                && LiquidGlassConfig.glassMenus
                && LiquidGlassConfig.glassSheets
                && LiquidGlassConfig.glassMiniPlayer
                && LiquidGlassConfig.glassBlur > 0
                && !AppearanceConfig.newNavigationBarStyle.Bool()
                && !AppearanceConfig.newChatHeaderStyle.Bool();
    }

    private static boolean isMd3ExpressiveState() {
        return !LiquidGlassConfig.glassOn
                && !LiquidGlassConfig.materialGlassCompose
                && !AppearanceConfig.glassMessages.Bool()
                && AppearanceConfig.squareFab.Bool()
                && AppearanceConfig.md3FabSpeedDial.Bool()
                && AppearanceConfig.sectionRadius.Int() > 0
                && AppearanceConfig.newLoadingStyle.Bool()
                && AppearanceConfig.newChatHeaderStyle.Bool()
                && AppearanceConfig.newNavigationBarStyle.Bool()
                && AppearanceConfig.m3ListItems.Bool()
                && AppearanceConfig.newProfileActionsStyle.Bool()
                && AppearanceConfig.md3Player.Bool()
                && AppearanceConfig.md3MiniPlayer.Bool()
                && AppearanceConfig.chipFoldersEnabled.Bool()
                && AppearanceConfig.playerWavy.Bool()
                && MainTabsLayout.isBottomNavigationExpressive()
                && NaConfig.INSTANCE.getSwitchStyle().Int() == Switch.SWITCH_STYLE_EXPRESSIVE
                && NaConfig.INSTANCE.getSliderStyle().Int() == STYLE_MD3;
    }

    private static boolean isMd3ClassicState() {
        return !LiquidGlassConfig.glassOn
                && !LiquidGlassConfig.materialGlassCompose
                && !AppearanceConfig.glassMessages.Bool()
                && AppearanceConfig.squareFab.Bool()
                && !AppearanceConfig.md3FabSpeedDial.Bool()
                && AppearanceConfig.sectionRadius.Int() > 0
                && AppearanceConfig.newChatHeaderStyle.Bool()
                && AppearanceConfig.newNavigationBarStyle.Bool()
                && AppearanceConfig.m3ListItems.Bool()
                && AppearanceConfig.newProfileActionsStyle.Bool()
                && AppearanceConfig.md3Player.Bool()
                && AppearanceConfig.md3MiniPlayer.Bool()
                && AppearanceConfig.chipFoldersEnabled.Bool()
                && !AppearanceConfig.playerWavy.Bool()
                && !MainTabsLayout.isBottomNavigationExpressive()
                && !MainTabsLayout.isBottomNavigationFloating()
                && NaConfig.INSTANCE.getSwitchStyle().Int() == Switch.SWITCH_STYLE_MD3
                && NaConfig.INSTANCE.getSliderStyle().Int() == STYLE_MD3;
    }

    /**
     * Applies one of the master presets atomically and refreshes all open UI surfaces live.
     */
    public static void applyPreset(int preset, @Nullable BaseFragment host) {
        AppearanceConfig.init();
        switch (preset) {
            case PRESET_CLASSIC:
                applyClassic();
                break;
            case PRESET_MD3_CLASSIC:
                applyMd3Classic();
                break;
            case PRESET_MD3:
                applyMd3Expressive();
                break;
            case PRESET_LIQUID_GLASS:
                applyLiquidGlass();
                break;
            default:
                return;
        }
        prefs().edit().putInt(KEY_LAST_PRESET, preset).apply();
        dispatchLiveStyleRefresh(host);
    }

    private static void disableAllGlass() {
        LiquidGlassConfig.setAllGlassEnabled(false);
        AppearanceConfig.glassMessages.setConfigBool(false);
        AppearanceConfig.glassMessageMenu.setConfigBool(false);
        AppearanceConfig.liquidGlassNavBar.setConfigBool(false);
        AppearanceConfig.liquidGlassFab.setConfigBool(false);
        AppearanceConfig.glassOutlineStyle.setConfigInt(2); // HIDDEN
        AppearanceConfig.headerBlurStyle.setConfigInt(0);
    }

    private static void applyClassic() {
        // 100% disable Liquid Glass across all surfaces
        disableAllGlass();

        // 100% disable MD3, MD3 Expressive & iOS style overrides
        AppearanceConfig.squareFab.setConfigBool(false);
        AppearanceConfig.fabShape.setConfigInt(0);
        AppearanceConfig.fabActiveShape.setConfigInt(0);
        AppearanceConfig.md3FabSpeedDial.setConfigBool(false);
        AppearanceConfig.sectionRadius.setConfigInt(0);
        AppearanceConfig.separateHeaders.setConfigBool(false);
        AppearanceConfig.dividerStyle.setConfigInt(1);
        AppearanceConfig.switchExpressiveColors.setConfigBool(false);
        NaConfig.INSTANCE.getSwitchStyle().setConfigInt(Switch.SWITCH_STYLE_DEFAULT);
        NaConfig.INSTANCE.getSliderStyle().setConfigInt(0);
        AppearanceConfig.newLoadingStyle.setConfigBool(false);
        AppearanceConfig.newChatHeaderStyle.setConfigBool(false);
        AppearanceConfig.newNavigationBarStyle.setConfigBool(false);
        AppearanceConfig.iosNavigationBarStyle.setConfigBool(false);
        AppearanceConfig.iosChatHeader.setConfigBool(false);
        AppearanceConfig.m3ListItems.setConfigBool(false);
        AppearanceConfig.newProfileActionsStyle.setConfigBool(false);
        AppearanceConfig.md3Player.setConfigBool(false);
        AppearanceConfig.md3MiniPlayer.setConfigBool(false);
        AppearanceConfig.playerWavy.setConfigBool(false);
        AppearanceConfig.playerSeekbarStyle.setConfigInt(1);
        AppearanceConfig.playerMiniWavy.setConfigBool(false);
        AppearanceConfig.videoSeekbarMode.setConfigInt(VideoSeekBarConfig.MODE_DEFAULT);
        AppearanceConfig.md3QrScanner.setConfigBool(false);
        AppearanceConfig.md3Dictation.setConfigBool(false);
        AppearanceConfig.md3QrShare.setConfigBool(false);
        AppearanceConfig.md3QrCode.setConfigBool(false);
        AppearanceConfig.mediaGroupCarousel.setConfigBool(false);
        AppearanceConfig.chipFoldersEnabled.setConfigBool(false);
        AppearanceConfig.gooeyAvatarAnimation.setConfigBool(false);
        if (MainTabsLayout.isBottomNavigationFloating() || MainTabsLayout.isBottomNavigationExpressive()) {
            MainTabsLayout.setBottomNavigationMode(MainTabsLayout.BOTTOM_NAVIGATION_MODE_SHOW);
        }
    }

    private static void applyMd3Classic() {
        // Clean Material Design 3 without Expressive wavy/floating/speed-dial flourishes
        disableAllGlass();

        AppearanceConfig.squareFab.setConfigBool(true);
        AppearanceConfig.fabShape.setConfigInt(1);
        AppearanceConfig.fabActiveShape.setConfigInt(1);
        AppearanceConfig.md3FabSpeedDial.setConfigBool(false);
        AppearanceConfig.sectionRadius.setConfigInt(16);
        AppearanceConfig.separateHeaders.setConfigBool(true);
        AppearanceConfig.dividerStyle.setConfigInt(1);
        AppearanceConfig.switchExpressiveColors.setConfigBool(false);
        NaConfig.INSTANCE.getSwitchStyle().setConfigInt(Switch.SWITCH_STYLE_MD3);
        NaConfig.INSTANCE.getSliderStyle().setConfigInt(STYLE_MD3);
        AppearanceConfig.newLoadingStyle.setConfigBool(false);
        AppearanceConfig.newChatHeaderStyle.setConfigBool(true);
        AppearanceConfig.newNavigationBarStyle.setConfigBool(true);
        AppearanceConfig.iosNavigationBarStyle.setConfigBool(false);
        AppearanceConfig.iosChatHeader.setConfigBool(false);
        AppearanceConfig.m3ListItems.setConfigBool(true);
        AppearanceConfig.newProfileActionsStyle.setConfigBool(true);
        AppearanceConfig.md3Player.setConfigBool(true);
        AppearanceConfig.md3MiniPlayer.setConfigBool(true);
        AppearanceConfig.playerWavy.setConfigBool(false);
        AppearanceConfig.playerSeekbarStyle.setConfigInt(1);
        AppearanceConfig.playerMiniWavy.setConfigBool(false);
        AppearanceConfig.videoSeekbarMode.setConfigInt(VideoSeekBarConfig.MODE_MD3);
        AppearanceConfig.md3QrScanner.setConfigBool(true);
        AppearanceConfig.md3Dictation.setConfigBool(true);
        AppearanceConfig.md3QrShare.setConfigBool(true);
        AppearanceConfig.md3QrCode.setConfigBool(true);
        AppearanceConfig.mediaGroupCarousel.setConfigBool(false);
        AppearanceConfig.gooeyAvatarAnimation.setConfigBool(false);
        AppearanceConfig.chipFoldersEnabled.setConfigBool(true);
        AppearanceConfig.chipFoldersStyle.setConfigInt(0);
        AppearanceConfig.chipFoldersMd3Colors.setConfigBool(true);
        if (!MainTabsLayout.isBottomNavigationHidden()) {
            MainTabsLayout.setBottomNavigationMode(MainTabsLayout.BOTTOM_NAVIGATION_MODE_SHOW);
        }
    }

    private static void applyMd3Expressive() {
        // Turn off Liquid Glass cleanly
        disableAllGlass();

        // Full Material 3 Expressive across navbar, folders, player, mini-player, seekbars & controls
        AppearanceConfig.squareFab.setConfigBool(true);
        AppearanceConfig.fabShape.setConfigInt(1);
        AppearanceConfig.fabActiveShape.setConfigInt(1);
        AppearanceConfig.md3FabSpeedDial.setConfigBool(true);
        AppearanceConfig.sectionRadius.setConfigInt(20);
        AppearanceConfig.separateHeaders.setConfigBool(true);
        AppearanceConfig.dividerStyle.setConfigInt(1);
        AppearanceConfig.switchExpressiveColors.setConfigBool(true);
        NaConfig.INSTANCE.getSwitchStyle().setConfigInt(Switch.SWITCH_STYLE_EXPRESSIVE);
        NaConfig.INSTANCE.getSliderStyle().setConfigInt(STYLE_MD3);
        AppearanceConfig.newLoadingStyle.setConfigBool(true);
        AppearanceConfig.newChatHeaderStyle.setConfigBool(true);
        AppearanceConfig.newNavigationBarStyle.setConfigBool(true);
        AppearanceConfig.iosNavigationBarStyle.setConfigBool(false);
        AppearanceConfig.iosChatHeader.setConfigBool(false);
        AppearanceConfig.m3ListItems.setConfigBool(true);
        AppearanceConfig.newProfileActionsStyle.setConfigBool(true);
        AppearanceConfig.md3Player.setConfigBool(true);
        AppearanceConfig.md3MiniPlayer.setConfigBool(true);
        AppearanceConfig.playerWavy.setConfigBool(true);
        AppearanceConfig.playerSeekbarStyle.setConfigInt(0);
        AppearanceConfig.playerMiniWavy.setConfigBool(true);
        AppearanceConfig.playerMiniColors.setConfigInt(1);
        AppearanceConfig.videoSeekbarMode.setConfigInt(VideoSeekBarConfig.MODE_WAVY);
        AppearanceConfig.md3QrScanner.setConfigBool(true);
        AppearanceConfig.md3Dictation.setConfigBool(true);
        AppearanceConfig.md3QrShare.setConfigBool(true);
        AppearanceConfig.md3QrCode.setConfigBool(true);
        AppearanceConfig.mediaGroupCarousel.setConfigBool(true);
        AppearanceConfig.gooeyAvatarAnimation.setConfigBool(true);
        AppearanceConfig.chipFoldersEnabled.setConfigBool(true);
        AppearanceConfig.chipFoldersStyle.setConfigInt(0);
        AppearanceConfig.chipFoldersShape.setConfigInt(5);
        AppearanceConfig.chipFoldersMd3Colors.setConfigBool(true);
        if (!MainTabsLayout.isBottomNavigationHidden()) {
            MainTabsLayout.setBottomNavigationMode(MainTabsLayout.BOTTOM_NAVIGATION_MODE_EXPRESSIVE);
        }
    }

    private static void applyLiquidGlass() {
        // Ensure blur is active for glass surfaces
        if (SharedConfig.canBlurChat() && !SharedConfig.chatBlurEnabled()) {
            SharedConfig.toggleChatBlur();
        }
        // Ensure native Liquid Glass disables MaterialGlass Compose before applying preset defaults.
        if (LiquidGlassConfig.materialGlassCompose) {
            LiquidGlassConfig.setMaterialGlassComposeEnabled(false);
        }
        // Automatically configure balanced optical parameters & enable all glass surfaces
        LiquidGlassConfig.applyPresetDefaults();
        AppearanceConfig.glassMessages.setConfigBool(true);
        AppearanceConfig.glassMessageMenu.setConfigBool(true);
        AppearanceConfig.liquidGlassNavBar.setConfigBool(true);
        AppearanceConfig.liquidGlassFab.setConfigBool(true);
        AppearanceConfig.glassOutlineStyle.setConfigInt(0); // GLARE
        AppearanceConfig.headerBlurStyle.setConfigInt(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? 1 : 0);

        // Disable conflicting MD3 surfaces so Glass navbar, FAB & headers render cleanly
        AppearanceConfig.sectionRadius.setConfigInt(20);
        AppearanceConfig.separateHeaders.setConfigBool(true);
        AppearanceConfig.squareFab.setConfigBool(false);
        AppearanceConfig.md3FabSpeedDial.setConfigBool(false);
        AppearanceConfig.newNavigationBarStyle.setConfigBool(false);
        AppearanceConfig.newChatHeaderStyle.setConfigBool(false);
        AppearanceConfig.iosNavigationBarStyle.setConfigBool(false);
        AppearanceConfig.iosChatHeader.setConfigBool(false);
        AppearanceConfig.chipFoldersEnabled.setConfigBool(false);
        AppearanceConfig.switchExpressiveColors.setConfigBool(false);
        AppearanceConfig.gooeyAvatarAnimation.setConfigBool(false);
        if (!MainTabsLayout.isBottomNavigationHidden()) {
            MainTabsLayout.setBottomNavigationMode(MainTabsLayout.BOTTOM_NAVIGATION_MODE_FLOATING);
        }
    }

    /**
     * Broadcasts all theme, glass, blur3, QR, player, and layout invalidations so every
     * visible surface updates immediately without stale cached styles.
     */
    public static void dispatchLiveStyleRefresh(@Nullable BaseFragment host) {
        try {
            NaConfig.INSTANCE.getHideDividers().setConfigBool(AppearanceConfig.dividerStyle.Int() == AppearanceConfig.DIVIDER_HIDDEN);
        AppearanceConfig.invalidateDividerStyle();
        } catch (Throwable ignore) {
        }
        try {
            org.telegram.ui.QrShare.QrGlass.clearCache();
        } catch (Throwable ignore) {
        }
        try {
            GlassBubbleRenderer.clearSnapshotCache();
        } catch (Throwable ignore) {
        }
        try {
            LiquidGlassConfig.notifyChanged();
        } catch (Throwable ignore) {
        }
        try {
            Theme.applyCommonTheme();
        } catch (Throwable ignore) {
        }
        AndroidUtilities.runOnUIThread(() -> {
            try {
                NotificationCenter.getGlobalInstance().postNotificationName(
                        NotificationCenter.didSetNewTheme,
                        Theme.isCurrentThemeDark(),
                        false,
                        true);
            } catch (Throwable ignore) {
            }
            try {
                INavigationLayout layout = host != null ? host.getParentLayout() : null;
                if (layout != null) {
                    layout.rebuildFragments(INavigationLayout.REBUILD_FLAG_REBUILD_LAST);
                } else if (LaunchActivity.instance != null && LaunchActivity.instance.getActionBarLayout() != null) {
                    LaunchActivity.instance.getActionBarLayout().rebuildFragments(INavigationLayout.REBUILD_FLAG_REBUILD_LAST);
                }
            } catch (Throwable ignore) {
            }
        });
    }
}

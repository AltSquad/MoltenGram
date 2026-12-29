package app.exteraless.glass;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LiteMode;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.blur3.GlassOutlineStyle;
import org.telegram.ui.LaunchActivity;
import org.telegram.utils.glass.GlassEngine;

import java.util.concurrent.CopyOnWriteArrayList;

import tw.nekomimi.nekogram.NekoConfig;

/**
 * Configuration for Solegram-ported Liquid Glass material, lens controls, live popups, and optional glass headers.
 * Stored in {@link NekoConfig#getPreferences()} with {@code MG_*} keys.
 */
public final class LiquidGlassConfig {

    private static final String PREFIX = "MG_";
    private static final String KEY_DEFAULTS_VERSION = PREFIX + "glassDefaultsVersion";
    private static final int GLASS_DEFAULTS_VERSION = 8;

    public static volatile int version = 1;

    public interface Listener {
        void onLiquidGlassConfigChanged();
    }

    private static final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    public static void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public static void removeListener(Listener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    public static boolean isLiquidGlassEnabled() {
        return Build.VERSION.SDK_INT >= 33 && glassOn && LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS);
    }

    public static boolean isMaterialGlassComposeEnabled() {
        return Build.VERSION.SDK_INT >= 34 && materialGlassCompose;
    }

    public static boolean isPureNativeLiquidGlassEnabled() {
        return isLiquidGlassEnabled() && !isMaterialGlassComposeEnabled();
    }

    public static boolean materialGlassCompose = false;
    public static int glassClarity = 40; // 0 = Clear, 100 = Tinted (iOS 26.1 style)
    public static boolean glassAdvancedOpen = false;
    public static boolean glassOn = false;
    public static int glassThickness = 100;
    public static int glassRefraction = 85;
    public static int glassIndex = 150;
    public static int glassDispersion = 38;
    public static int glassRim = 0;
    public static int materialGlassRim = 100;
    public static int glassOpacity = 38;
    public static int glassBlur = 44;
    public static int glassHighlight = 0;
    public static int glassTint = 0;
    public static int glassTintAmount = 25;
    public static boolean glassShadow = false;
    public static boolean glassVibrancy = false;
    public static boolean glassPreviewLook = false;
    public static boolean liquidControls = false;
    public static boolean glassHeaderButtons = false;
    public static boolean frostedHeaders = false;
    public static boolean glassMenus = false;
    public static boolean glassDialogs = false;
    public static boolean glassSheets = false;
    public static boolean glassFab = false;
    public static boolean glassMiniPlayer = false;
    public static boolean glassMessages = false;
    public static boolean glassMainHeader = false;
    public static boolean glassFolders = true;

    static {
        init();
    }

    private static SharedPreferences prefs() {
        return NekoConfig.getPreferences();
    }

    private static void init() {
        try {
            final SharedPreferences p = prefs();
            final int savedVer = p.getInt(KEY_DEFAULTS_VERSION, 0);
            if (savedVer < GLASS_DEFAULTS_VERSION) {
                final SharedPreferences.Editor editor = p.edit();
                if (savedVer == 0) {
                    writeGlassDefaults(editor);
                } else {
                    // Work out the effective compose flag instead of reading prefs() back: writes
                    // queued on this Editor are not visible to SharedPreferences until commit().
                    final boolean compose = savedVer >= 3 && p.getBoolean(PREFIX + "materialGlassCompose", false);
                    if (savedVer < 2) {
                        editor.putBoolean(PREFIX + "liquidControls", false);
                    }
                    if (savedVer < 3) {
                        editor.putBoolean(PREFIX + "materialGlassCompose", false)
            .putInt(PREFIX + "glassClarity", 40)
            .putBoolean(PREFIX + "glassOn", false);
                    }
                    if (savedVer < 4) {
                        editor.putInt(PREFIX + "glassRim", 0);
                        editor.putInt(PREFIX + "glassBlur", 0);
                        editor.putBoolean(PREFIX + "glassShadow", false);
                    }
                    if (savedVer < 5) {
                        editor.putBoolean(PREFIX + "glassShadow", false);
                        editor.putBoolean(PREFIX + "glassPreviewLook", false);
                    }
                    if (savedVer < 6) {
                        editor.putInt(PREFIX + "materialGlassRim", 100);
                        if (savedVer < 4 || !p.contains(PREFIX + "glassBlur")) {
                            editor.putInt(PREFIX + "glassBlur", 44);
                        }
                        if (compose && !p.contains(PREFIX + "glassFolders")) {
                            editor.putBoolean(PREFIX + "glassFolders", true);
                        }
                    }
                    // Only auto-enable the standard surface set when the user has never configured
                    // any surface: an explicit "all off" has stored false values and must be kept.
                    boolean anySurfaceConfigured = p.contains(PREFIX + "glassMainHeader")
                            || p.contains(PREFIX + "glassHeaderButtons")
                            || p.contains(PREFIX + "glassFolders")
                            || p.contains(PREFIX + "glassFab")
                            || p.contains(PREFIX + "glassMiniPlayer")
                            || p.contains(PREFIX + "glassMessages")
                            || p.contains(PREFIX + "glassMenus")
                            || p.contains(PREFIX + "glassDialogs")
                            || p.contains(PREFIX + "glassSheets");
                    if (savedVer < 7) {
                        if (p.getInt(PREFIX + "glassIndex", 150) < 101) {
                            editor.putInt(PREFIX + "glassIndex", 150);
                        }
                    }
                    // v7 and v8 both want unconfigured compose users to get the standard set once.
                    if (savedVer < 8 && compose && !anySurfaceConfigured) {
                        editor.putBoolean(PREFIX + "glassMainHeader", true)
                                .putBoolean(PREFIX + "glassHeaderButtons", true)
                                .putBoolean(PREFIX + "glassFolders", true)
                                .putBoolean(PREFIX + "glassFab", true)
                                .putBoolean(PREFIX + "glassMiniPlayer", true)
                                .putBoolean(PREFIX + "glassMenus", true)
                                .putBoolean(PREFIX + "glassDialogs", true)
                                .putBoolean(PREFIX + "glassSheets", true);
                    }
                }
                editor.putInt(KEY_DEFAULTS_VERSION, GLASS_DEFAULTS_VERSION).commit();
            }
            reload();
            if (!glassOn) {
                disableTexturedGlass();
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static void reload() {
        final SharedPreferences p = prefs();
        materialGlassCompose = p.getBoolean(PREFIX + "materialGlassCompose", false);
        glassClarity = p.getInt(PREFIX + "glassClarity", 40);
        glassOn = p.getBoolean(PREFIX + "glassOn", false);
        glassThickness = p.getInt(PREFIX + "glassThickness", 100);
        glassRefraction = p.getInt(PREFIX + "glassRefraction", 85);
        glassIndex = p.getInt(PREFIX + "glassIndex", 150);
        glassDispersion = p.getInt(PREFIX + "glassDispersion", 38);
        glassRim = p.getInt(PREFIX + "glassRim", 0);
        materialGlassRim = p.getInt(PREFIX + "materialGlassRim", 100);
        glassOpacity = p.getInt(PREFIX + "glassOpacity", 38);
        glassBlur = p.getInt(PREFIX + "glassBlur", 44);
        glassHighlight = 0;
        glassTint = p.getInt(PREFIX + "glassTint", 0);
        glassTintAmount = p.getInt(PREFIX + "glassTintAmount", 25);
        glassShadow = false;
        glassVibrancy = false;
        glassPreviewLook = false;
        liquidControls = p.getBoolean(PREFIX + "liquidControls", glassOn);
        glassHeaderButtons = p.getBoolean(PREFIX + "glassHeaderButtons", false);
        frostedHeaders = p.getBoolean(PREFIX + "frostedHeaders", false);
        glassMenus = p.getBoolean(PREFIX + "glassMenus", false);
        glassDialogs = p.getBoolean(PREFIX + "glassDialogs", false);
        glassSheets = p.getBoolean(PREFIX + "glassSheets", false);
        glassFab = p.getBoolean(PREFIX + "glassFab", false);
        glassMiniPlayer = p.getBoolean(PREFIX + "glassMiniPlayer", false);
        glassMessages = p.getBoolean(PREFIX + "glassMessages", false);
        glassMainHeader = p.getBoolean(PREFIX + "glassMainHeader", false);
        glassFolders = p.getBoolean(PREFIX + "glassFolders", true);
    }

    private static void writeGlassDefaults(SharedPreferences.Editor editor) {
        editor.putBoolean(PREFIX + "materialGlassCompose", false)
            .putInt(PREFIX + "glassClarity", 40)
            .putBoolean(PREFIX + "glassOn", false)
            .putInt(PREFIX + "glassThickness", 100)
            .putInt(PREFIX + "glassRefraction", 85)
            .putInt(PREFIX + "glassIndex", 150)
            .putInt(PREFIX + "glassDispersion", 38)
            .putInt(PREFIX + "glassRim", 0)
            .putInt(PREFIX + "materialGlassRim", 100)
            .putInt(PREFIX + "glassOpacity", 38)
            .putInt(PREFIX + "glassBlur", 44)
            .putInt(PREFIX + "glassHighlight", 0)
            .putInt(PREFIX + "glassTint", 0)
            .putInt(PREFIX + "glassTintAmount", 25)
            .putBoolean(PREFIX + "glassShadow", false)
            .putBoolean(PREFIX + "glassVibrancy", false)
            .putBoolean(PREFIX + "glassPreviewLook", false)
            .putBoolean(PREFIX + "glassHeaderButtons", false)
            .putBoolean(PREFIX + "frostedHeaders", false)
            .putBoolean(PREFIX + "glassMenus", false)
            .putBoolean(PREFIX + "glassDialogs", false)
            .putBoolean(PREFIX + "glassSheets", false)
            .putBoolean(PREFIX + "glassFab", false)
            .putBoolean(PREFIX + "glassMiniPlayer", false)
            .putBoolean(PREFIX + "glassMessages", false)
            .putBoolean(PREFIX + "glassMainHeader", false)
            .putBoolean(PREFIX + "glassFolders", true);
    }

    private static final Runnable postThemeChangedRunnable = () -> {
        NotificationCenter.getGlobalInstance().postNotificationName(
                NotificationCenter.didSetNewTheme,
                Theme.isCurrentThemeDark(),
                false,
                true);
    };

    private static void scheduleThemeBroadcast(boolean immediate) {
        AndroidUtilities.cancelRunOnUIThread(postThemeChangedRunnable);
        if (immediate) {
            AndroidUtilities.runOnUIThread(postThemeChangedRunnable);
        } else {
            AndroidUtilities.runOnUIThread(postThemeChangedRunnable, 60);
        }
    }

    public static void putInt(String key, int value) {
        if ("glassHighlight".equals(key)) {
            value = 0;
        }
        prefs().edit().putInt(PREFIX + key, value).apply();
        reload();
        notifyChanged();
        scheduleThemeBroadcast("glassTint".equals(key));
    }

    /**
     * Single iOS 26.1-style Clear <-> Tinted slider (0 = ultra-clear refracting glass, 100 = soft tinted frosted glass).
     * Drives both native blur3 glass and Compose :materialglass parameters together.
     */
    public static void applyGlassClarity(int clarity) {
        final int c = Math.max(0, Math.min(100, clarity));
        final float t = c / 100f;
        final int opacity = Math.round(16f + (82f - 16f) * t);
        final int blur = Math.round(12f + (176f - 12f) * t);
        final int refraction = Math.round(135f + (55f - 135f) * t);
        final int thickness = Math.round(105f + (75f - 105f) * t);
        final int dispersion = Math.round(55f + (15f - 55f) * t);
        prefs().edit()
                .putInt(PREFIX + "glassClarity", c)
                .putInt(PREFIX + "glassOpacity", opacity)
                .putInt(PREFIX + "glassBlur", blur)
                .putInt(PREFIX + "glassRefraction", refraction)
                .putInt(PREFIX + "glassThickness", thickness)
                .putInt(PREFIX + "glassDispersion", dispersion)
                .putInt(PREFIX + "glassHighlight", 0)
                .putBoolean(PREFIX + "glassShadow", false)
                .putBoolean(PREFIX + "glassPreviewLook", false)
                .apply();
        reload();
        notifyChanged();
        scheduleThemeBroadcast(false);
    }

    public static float materialGlassTintAlpha() {
        final float opacity = Math.max(0, Math.min(100, glassOpacity));
        final float alpha;
        if (opacity <= 16f) {
            alpha = 0.10f + (opacity / 16f) * 0.08f;
        } else if (opacity <= 38f) {
            alpha = 0.18f + ((opacity - 16f) / 22f) * 0.20f;
        } else if (opacity <= 82f) {
            alpha = 0.38f + ((opacity - 38f) / 44f) * 0.38f;
        } else {
            alpha = 0.76f + ((opacity - 82f) / 18f) * 0.12f;
        }
        return Math.max(0.10f, Math.min(0.88f, alpha));
    }

    public static float materialGlassBlurDp() {
        return Math.max(0f, Math.min(14f, glassBlur / 22f));
    }

    public static float materialGlassStrength() {
        return Math.max(0f, Math.min(240f, glassRefraction * (100f / 85f)));
    }

    public static float materialGlassAberration() {
        return Math.max(0f, Math.min(80f, glassDispersion * (32f / 38f)));
    }

    public static float materialGlassBevelScale() {
        return Math.max(0.4f, Math.min(2.0f, glassThickness / 100f));
    }

    public static float materialGlassRimScale() {
        return Math.max(0f, Math.min(1.5f, materialGlassRim / 100f));
    }

    private static void syncGlassMessagesSetting(boolean value) {
        try {
            app.exteraless.appearance.AppearanceConfig.glassMessages.setConfigBool(value);
        } catch (Throwable ignore) {
        }
    }

    public static void putBoolean(String key, boolean value) {
        if ("glassShadow".equals(key) || "glassPreviewLook".equals(key) || "glassVibrancy".equals(key)) {
            value = false;
        }
        if ("materialGlassCompose".equals(key)) {
            setMaterialGlassComposeEnabled(value);
            return;
        }
        final SharedPreferences.Editor editor = prefs().edit().putBoolean(PREFIX + key, value);
        if ("glassMessages".equals(key)) {
            editor.apply();
            syncGlassMessagesSetting(value);
        } else if ("glassOn".equals(key)) {
            if (value) {
                editor.putBoolean(PREFIX + "materialGlassCompose", false);
                if (!prefs().contains(PREFIX + "liquidControls")) {
                    editor.putBoolean(PREFIX + "liquidControls", true);
                }
                editor.apply();
                enableTexturedGlass();
            } else {
                // Keep both storage locations in sync; otherwise MG_glassMessages stays true
                // and the next reload() resurrects glass messages together with glassOn.
                editor.putBoolean(PREFIX + "glassMessages", false).apply();
                disableTexturedGlass();
                syncGlassMessagesSetting(false);
            }
        } else {
            editor.apply();
        }
        reload();
        notifyChanged();
        scheduleThemeBroadcast(true);
    }

    /**
     * Toggles Compose MaterialGlass in a single prefs commit/reload instead of 8-9 heavy
     * putBoolean() calls. When enabling and the user has no compose surface selected, enables
     * the standard surface set (glassFolders is on by default and is not treated as a choice).
     */
    public static void setMaterialGlassComposeEnabled(boolean enabled) {
        final SharedPreferences.Editor editor = prefs().edit()
                .putBoolean(PREFIX + "materialGlassCompose", enabled);
        if (enabled) {
            editor.putBoolean(PREFIX + "glassOn", false);
            final SharedPreferences current = prefs();
            // glassFolders defaults to true, so it cannot be used as evidence that the user
            // picked a compose surface; the other seven flags can.
            boolean anySurface = current.getBoolean(PREFIX + "glassMainHeader", false)
                    || current.getBoolean(PREFIX + "glassHeaderButtons", false)
                    || current.getBoolean(PREFIX + "glassFab", false)
                    || current.getBoolean(PREFIX + "glassMiniPlayer", false)
                    || current.getBoolean(PREFIX + "glassMenus", false)
                    || current.getBoolean(PREFIX + "glassDialogs", false)
                    || current.getBoolean(PREFIX + "glassSheets", false);
            if (!anySurface) {
                editor.putBoolean(PREFIX + "glassMainHeader", true)
                        .putBoolean(PREFIX + "glassHeaderButtons", true)
                        .putBoolean(PREFIX + "glassFolders", true)
                        .putBoolean(PREFIX + "glassFab", true)
                        .putBoolean(PREFIX + "glassMiniPlayer", true)
                        .putBoolean(PREFIX + "glassMenus", true)
                        .putBoolean(PREFIX + "glassDialogs", true)
                        .putBoolean(PREFIX + "glassSheets", true);
            }
        }
        editor.commit();
        if (enabled) {
            disableTexturedGlass();
        }
        reload();
        notifyChanged();
        scheduleThemeBroadcast(true);
    }

    public static void enableTexturedGlass() {
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                LiteMode.toggleFlag(LiteMode.FLAG_LIQUID_GLASS, true);
            }
            if (SharedConfig.canBlurChat()) {
                LiteMode.toggleFlag(LiteMode.FLAG_CHAT_BLUR, true);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    public static void disableTexturedGlass() {
        try {
            if (Build.VERSION.SDK_INT >= 33 && LiteMode.isEnabled(LiteMode.FLAG_LIQUID_GLASS)) {
                LiteMode.toggleFlag(LiteMode.FLAG_LIQUID_GLASS, false);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    /**
     * Atomically enables or disables Liquid Glass and all per-surface toggles so switching
     * presets never leaves any individual glass surface stuck on.
     */
    public static void setAllGlassEnabled(boolean enabled) {
        final SharedPreferences.Editor editor = prefs().edit();
        editor.putBoolean(PREFIX + "glassOn", enabled)
                .putBoolean(PREFIX + "materialGlassCompose", false)
                .putBoolean(PREFIX + "glassPreviewLook", false)
                .putBoolean(PREFIX + "glassShadow", false)
                .putBoolean(PREFIX + "glassVibrancy", false)
                .putBoolean(PREFIX + "liquidControls", enabled)
                .putBoolean(PREFIX + "glassHeaderButtons", enabled)
                .putBoolean(PREFIX + "frostedHeaders", enabled)
                .putBoolean(PREFIX + "glassMenus", enabled)
                .putBoolean(PREFIX + "glassDialogs", enabled)
                .putBoolean(PREFIX + "glassSheets", enabled)
                .putBoolean(PREFIX + "glassFab", enabled)
                .putBoolean(PREFIX + "glassMiniPlayer", enabled)
                .putBoolean(PREFIX + "glassMessages", enabled)
                .putBoolean(PREFIX + "glassMainHeader", enabled)
                .putBoolean(PREFIX + "glassFolders", enabled);
        editor.commit();
        reload();
        syncGlassMessagesSetting(enabled);
        if (enabled) {
            enableTexturedGlass();
        } else {
            disableTexturedGlass();
        }
        notifyChanged();
        scheduleThemeBroadcast(true);
    }

    /**
     * Applies balanced, ready-to-use optical parameters and enables all Liquid Glass
     * surfaces in one atomic transaction for the Liquid Glass UI preset.
     */
    public static void applyPresetDefaults() {
        final SharedPreferences.Editor editor = prefs().edit();
        editor.putBoolean(PREFIX + "glassOn", true)
                .putBoolean(PREFIX + "materialGlassCompose", false)
                .putInt(PREFIX + "glassClarity", 40)
                .putInt(PREFIX + "glassThickness", 100)
                .putInt(PREFIX + "glassRefraction", 85)
                .putInt(PREFIX + "glassIndex", 150)
                .putInt(PREFIX + "glassDispersion", 38)
                .putInt(PREFIX + "glassRim", 0)
                .putInt(PREFIX + "materialGlassRim", 100)
                .putInt(PREFIX + "glassOpacity", 38)
                .putInt(PREFIX + "glassBlur", 44)
                .putInt(PREFIX + "glassHighlight", 0)
                .putInt(PREFIX + "glassTint", 0)
                .putInt(PREFIX + "glassTintAmount", 25)
                .putBoolean(PREFIX + "glassPreviewLook", false)
                .putBoolean(PREFIX + "glassShadow", false)
                .putBoolean(PREFIX + "glassVibrancy", false)
                .putBoolean(PREFIX + "liquidControls", true)
                .putBoolean(PREFIX + "glassHeaderButtons", true)
                .putBoolean(PREFIX + "frostedHeaders", true)
                .putBoolean(PREFIX + "glassMenus", true)
                .putBoolean(PREFIX + "glassDialogs", true)
                .putBoolean(PREFIX + "glassSheets", true)
                .putBoolean(PREFIX + "glassFab", true)
                .putBoolean(PREFIX + "glassMiniPlayer", true)
                .putBoolean(PREFIX + "glassMessages", true)
                .putBoolean(PREFIX + "glassMainHeader", true)
                .putBoolean(PREFIX + "glassFolders", true);
        editor.commit();
        reload();
        syncGlassMessagesSetting(true);
        enableTexturedGlass();
        notifyChanged();
        scheduleThemeBroadcast(true);
    }

    public static void resetGlass() {
        final SharedPreferences.Editor editor = prefs().edit();
        writeGlassDefaults(editor);
        editor.remove(PREFIX + "liquidControls");
        editor.commit();
        reload();
        syncGlassMessagesSetting(false);
        disableTexturedGlass();
        notifyChanged();
        scheduleThemeBroadcast(true);
    }

    public static void notifyChanged() {
        version++;
        GlassBubbleRenderer.clearSnapshotCache();
        ThemeBind.updateAll();
        Context reloadContext = LaunchActivity.instance != null
                ? LaunchActivity.instance
                : ApplicationLoader.applicationContext;
        if (reloadContext != null) {
            Theme.reloadAllResources(reloadContext);
        }
        GlassOutlineStyle.dispatchChange();
        GlassEngine.bumpGeneration();
        app.exteraless.player.PlayerMiniView.styleChanged();
        for (Listener listener : listeners) {
            try {
                listener.onLiquidGlassConfigChanged();
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
    }

    public static boolean canBlurWindows() {
        return Build.VERSION.SDK_INT >= 31 && LaunchActivity.systemBlurEnabled;
    }

    public static int blurBehindRadius() {
        return AndroidUtilities.dp(Math.max(4, Math.round(18 * SolegramGlass.blurScale())));
    }

    private LiquidGlassConfig() {
    }
}

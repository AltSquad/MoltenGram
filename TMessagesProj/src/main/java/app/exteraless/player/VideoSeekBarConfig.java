package app.exteraless.player;

import android.content.SharedPreferences;

import app.exteraless.appearance.AppearanceConfig;
import tw.nekomimi.nekogram.NekoConfig;

/**
 * Isolated configuration helper for the video player seekbar in PhotoViewer.
 * Backed by {@link NekoConfig#getPreferences()} using {@code OEAppearance*} keys
 * so it can be bridged directly into {@link AppearanceConfig} without migration.
 */
public final class VideoSeekBarConfig {

    public static final int MODE_FOLLOW_AUDIO = 0;
    public static final int MODE_DEFAULT = 1;
    public static final int MODE_MD3 = 2;
    public static final int MODE_WAVY = 3;

    public static final int INDICATOR_CIRCLE = 0;
    public static final int INDICATOR_BAR = 1;
    public static final int INDICATOR_HIDDEN = 2;

    public static final String KEY_MODE = "OEAppearanceVideoSeekbarMode";
    public static final String KEY_AMPLITUDE = "OEAppearanceVideoWaveAmplitude";
    public static final String KEY_SPEED = "OEAppearanceVideoWaveSpeed";
    public static final String KEY_THICKNESS = "OEAppearanceVideoSeekbarThickness";
    public static final String KEY_INDICATOR = "OEAppearanceVideoSeekbarIndicator";

    public static final int DEFAULT_MODE = MODE_FOLLOW_AUDIO;
    public static final int DEFAULT_AMPLITUDE_DP = 4;
    public static final int DEFAULT_SPEED = 6;
    public static final int DEFAULT_THICKNESS_DP = 4;
    public static final int DEFAULT_INDICATOR = INDICATOR_BAR;

    private VideoSeekBarConfig() {
    }

    private static SharedPreferences prefs() {
        return NekoConfig.getPreferences();
    }

    public static int getMode() {
        int v = prefs().getInt(KEY_MODE, DEFAULT_MODE);
        return (v >= MODE_FOLLOW_AUDIO && v <= MODE_WAVY) ? v : DEFAULT_MODE;
    }

    public static void setMode(int mode) {
        int clamped = (mode >= MODE_FOLLOW_AUDIO && mode <= MODE_WAVY) ? mode : DEFAULT_MODE;
        prefs().edit().putInt(KEY_MODE, clamped).apply();
    }

    public static int getAmplitudeDp() {
        int v = prefs().getInt(KEY_AMPLITUDE, DEFAULT_AMPLITUDE_DP);
        return (v >= 1 && v <= 16) ? v : DEFAULT_AMPLITUDE_DP;
    }

    public static void setAmplitudeDp(int dp) {
        int clamped = Math.max(1, Math.min(16, dp));
        prefs().edit().putInt(KEY_AMPLITUDE, clamped).apply();
    }

    public static int getWaveSpeed() {
        int v = prefs().getInt(KEY_SPEED, DEFAULT_SPEED);
        return (v >= 1 && v <= 20) ? v : DEFAULT_SPEED;
    }

    public static void setWaveSpeed(int speed) {
        int clamped = Math.max(1, Math.min(20, speed));
        prefs().edit().putInt(KEY_SPEED, clamped).apply();
    }

    public static int getThicknessDp() {
        int v = prefs().getInt(KEY_THICKNESS, DEFAULT_THICKNESS_DP);
        return (v >= 2 && v <= 16) ? v : DEFAULT_THICKNESS_DP;
    }

    public static void setThicknessDp(int dp) {
        int clamped = Math.max(2, Math.min(16, dp));
        prefs().edit().putInt(KEY_THICKNESS, clamped).apply();
    }

    public static int getIndicator() {
        int v = prefs().getInt(KEY_INDICATOR, DEFAULT_INDICATOR);
        return (v >= INDICATOR_CIRCLE && v <= INDICATOR_HIDDEN) ? v : DEFAULT_INDICATOR;
    }

    public static void setIndicator(int indicator) {
        int clamped = (indicator >= INDICATOR_CIRCLE && indicator <= INDICATOR_HIDDEN) ? indicator : DEFAULT_INDICATOR;
        prefs().edit().putInt(KEY_INDICATOR, clamped).apply();
    }

    /**
     * Resolves the effective seekbar rendering mode ({@link #MODE_DEFAULT},
     * {@link #MODE_MD3}, or {@link #MODE_WAVY}).
     */
    public static int getEffectiveStyle() {
        int mode = getMode();
        if (mode != MODE_FOLLOW_AUDIO) {
            return mode;
        }
        int audioStyle = AppearanceConfig.playerSeekbarStyle();
        if (audioStyle == 0 && AppearanceConfig.playerWavy.Bool()) {
            return MODE_WAVY;
        }
        return MODE_MD3;
    }

    public static int getEffectiveAmplitudeDp() {
        if (getMode() == MODE_FOLLOW_AUDIO) {
            return AppearanceConfig.playerWaveAmplitude();
        }
        return getAmplitudeDp();
    }

    public static float getEffectiveWaveSpeed() {
        if (getMode() == MODE_FOLLOW_AUDIO) {
            return AppearanceConfig.playerWaveSpeed();
        }
        return getWaveSpeed();
    }

    public static int getEffectiveThicknessDp() {
        if (getMode() == MODE_FOLLOW_AUDIO) {
            return AppearanceConfig.playerSeekbarThickness();
        }
        return getThicknessDp();
    }

    public static int getEffectiveIndicator() {
        if (getMode() == MODE_FOLLOW_AUDIO) {
            return AppearanceConfig.playerSeekbarIndicator();
        }
        return getIndicator();
    }
}

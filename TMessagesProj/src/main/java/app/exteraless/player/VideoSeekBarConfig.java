package app.exteraless.player;

import app.exteraless.appearance.AppearanceConfig;

/**
 * Isolated configuration helper for the video player seekbar in PhotoViewer.
 * Delegates directly to {@link AppearanceConfig} so in-memory ConfigItem state
 * and persisted SharedPreferences are always a single source of truth.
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

    public static int getMode() {
        return AppearanceConfig.videoSeekbarMode();
    }

    public static void setMode(int mode) {
        int clamped = (mode >= MODE_FOLLOW_AUDIO && mode <= MODE_WAVY) ? mode : DEFAULT_MODE;
        AppearanceConfig.videoSeekbarMode.setConfigInt(clamped);
    }

    public static int getAmplitudeDp() {
        return AppearanceConfig.videoWaveAmplitude();
    }

    public static void setAmplitudeDp(int dp) {
        int clamped = Math.max(1, Math.min(16, dp));
        AppearanceConfig.videoWaveAmplitude.setConfigInt(clamped);
    }

    public static int getWaveSpeed() {
        return AppearanceConfig.videoWaveSpeed();
    }

    public static void setWaveSpeed(int speed) {
        int clamped = Math.max(1, Math.min(20, speed));
        AppearanceConfig.videoWaveSpeed.setConfigInt(clamped);
    }

    public static int getThicknessDp() {
        return AppearanceConfig.videoSeekbarThickness();
    }

    public static void setThicknessDp(int dp) {
        int clamped = Math.max(2, Math.min(16, dp));
        AppearanceConfig.videoSeekbarThickness.setConfigInt(clamped);
    }

    public static int getIndicator() {
        return AppearanceConfig.videoSeekbarIndicator();
    }

    public static void setIndicator(int indicator) {
        int clamped = (indicator >= INDICATOR_CIRCLE && indicator <= INDICATOR_HIDDEN) ? indicator : DEFAULT_INDICATOR;
        AppearanceConfig.videoSeekbarIndicator.setConfigInt(clamped);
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
        if (AppearanceConfig.classicPlayerSeekbarEnabled() || AppearanceConfig.chatMediaSeekbarEnabled()) {
            return MODE_MD3;
        }
        return MODE_DEFAULT;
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

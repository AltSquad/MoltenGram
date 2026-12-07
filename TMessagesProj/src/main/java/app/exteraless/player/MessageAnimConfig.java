package app.exteraless.player;

import android.content.SharedPreferences;

import org.telegram.messenger.LiteMode;

import tw.nekomimi.nekogram.NekoConfig;

/**
 * Isolated configuration helper for chat message delete animations.
 * Backed by {@link NekoConfig#getPreferences()} using {@code OEChats*} keys
 * so it can be bridged directly into {@code ChatsConfig} without migration.
 */
public final class MessageAnimConfig {

    public static final int DELETE_ANIM_OFF = 0;
    public static final int DELETE_ANIM_MD3_SPRING = 1;
    public static final int DELETE_ANIM_DISSOLVE = 2;
    public static final int DELETE_ANIM_FADE = 3;
    public static final int DELETE_ANIM_SLIDE = 4;
    public static final int DELETE_ANIM_SHRINK = 5;
    public static final int DELETE_ANIM_DROP = 6;
    public static final int DELETE_ANIM_POP_OUT = 7;
    public static final int DELETE_ANIM_MAX = DELETE_ANIM_POP_OUT;

    /** Threshold above which delete animations automatically drop to lightweight batch mode. */
    public static final int BATCH_LIGHTWEIGHT_THRESHOLD = 10;

    public static final String KEY_DELETE_ANIM_STYLE = "OEChatsDeleteAnimationStyle";
    public static final int DEFAULT_DELETE_ANIM_STYLE = DELETE_ANIM_MD3_SPRING;

    private MessageAnimConfig() {
    }

    private static SharedPreferences prefs() {
        return NekoConfig.getPreferences();
    }

    public static int getDeleteAnimationStyle() {
        int v = prefs().getInt(KEY_DELETE_ANIM_STYLE, DEFAULT_DELETE_ANIM_STYLE);
        return (v >= DELETE_ANIM_OFF && v <= DELETE_ANIM_MAX) ? v : DEFAULT_DELETE_ANIM_STYLE;
    }

    public static void setDeleteAnimationStyle(int style) {
        int clamped = (style >= DELETE_ANIM_OFF && style <= DELETE_ANIM_MAX) ? style : DEFAULT_DELETE_ANIM_STYLE;
        prefs().edit().putInt(KEY_DELETE_ANIM_STYLE, clamped).apply();
    }

    /**
     * Returns true when deleting a large batch (&gt; 10 messages) or when
     * Telegram's Power Saver / Lite Mode is active.
     */
    public static boolean isLightweightBatch(int removalCount) {
        return removalCount > BATCH_LIGHTWEIGHT_THRESHOLD || LiteMode.isPowerSaverApplied();
    }
}

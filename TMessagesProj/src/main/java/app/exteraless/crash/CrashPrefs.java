package app.exteraless.crash;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;

/**
 * Isolated SharedPreferences helper for crash report preferences.
 * Never stores or embeds any Telegram bot token.
 */
public final class CrashPrefs {

    public static final String PREFS_NAME = "molten_crash_prefs";
    public static final String KEY_AUTO_SEND_BOT = "crash_auto_send_bot";

    private static volatile Boolean cachedAutoSend;

    private CrashPrefs() {
    }

    public static boolean isAutoSendEnabled() {
        Boolean cached = cachedAutoSend;
        if (cached != null) {
            return cached;
        }
        boolean enabled = false;
        Context context = ApplicationLoader.applicationContext;
        if (context != null) {
            try {
                SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                enabled = prefs.getBoolean(KEY_AUTO_SEND_BOT, false);
            } catch (Throwable ignore) {
            }
        }
        cachedAutoSend = enabled;
        return enabled;
    }

    public static void setAutoSendEnabled(boolean enabled) {
        cachedAutoSend = enabled;
        Context context = ApplicationLoader.applicationContext;
        if (context != null) {
            try {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean(KEY_AUTO_SEND_BOT, enabled)
                        .apply();
            } catch (Throwable ignore) {
            }
        }
    }
}

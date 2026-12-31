package app.exteraless.search;

import android.text.TextUtils;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Lightweight parser for direct Telegram links (t.me, tg://) and raw numeric user/chat IDs
 * entered in the global search bar.
 */
public final class DirectSearchTarget {

    public static final int TYPE_LINK = 1;
    public static final int TYPE_ID = 2;

    private static final Pattern NUMERIC_ID_PATTERN = Pattern.compile("^-?\\d{5,16}$");
    private static final Pattern TG_HOST_PATTERN = Pattern.compile("^(?:https?://)?(?:www\\.)?(?:t\\.me|telegram\\.me|telegram\\.dog)/\\S+$", Pattern.CASE_INSENSITIVE);

    public final int type;
    public final String rawQuery;
    public final String url;
    public final long numericId;

    private DirectSearchTarget(int type, String rawQuery, String url, long numericId) {
        this.type = type;
        this.rawQuery = rawQuery;
        this.url = url;
        this.numericId = numericId;
    }

    public boolean isLink() {
        return type == TYPE_LINK;
    }

    public boolean isId() {
        return type == TYPE_ID;
    }

    public static DirectSearchTarget parse(String input) {
        if (TextUtils.isEmpty(input)) {
            return null;
        }
        String trimmed = input.trim();
        if (trimmed.isEmpty() || trimmed.contains(" ") || trimmed.contains("\n")) {
            return null;
        }
        String lower = trimmed.toLowerCase(Locale.US);
        if (lower.startsWith("tg://") && trimmed.length() > 5) {
            return new DirectSearchTarget(TYPE_LINK, trimmed, trimmed, 0L);
        }
        if (TG_HOST_PATTERN.matcher(trimmed).matches()) {
            String normalized = (lower.startsWith("http://") || lower.startsWith("https://"))
                    ? trimmed
                    : "https://" + trimmed;
            return new DirectSearchTarget(TYPE_LINK, trimmed, normalized, 0L);
        }
        if (NUMERIC_ID_PATTERN.matcher(trimmed).matches()) {
            try {
                long id = Long.parseLong(trimmed);
                if (id != 0L) {
                    return new DirectSearchTarget(TYPE_ID, trimmed, null, id);
                }
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}

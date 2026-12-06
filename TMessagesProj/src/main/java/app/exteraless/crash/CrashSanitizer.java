package app.exteraless.crash;

import androidx.annotation.Nullable;

import java.util.regex.Pattern;

/**
 * Strips PII and secrets from crash reports before display, clipboard copy, or user-initiated
 * sharing to @moltengrambot.
 */
public final class CrashSanitizer {

    // Telegram bot tokens: 8-11 digits + ':' + 30-50 base64url chars
    private static final Pattern TELEGRAM_BOT_TOKEN = Pattern.compile(
            "\\b\\d{8,11}:[A-Za-z0-9_-]{30,50}\\b"
    );

    // Authorization headers (Bearer / Basic / Token)
    private static final Pattern AUTH_HEADER = Pattern.compile(
            "(?i)(authorization\\s*[:=]\\s*(?:bearer|basic|token)\\s+)[^\\s,;\"'\\]}]+"
    );

    // Common API key / token / secret key-value pairs
    private static final Pattern LABELED_API_SECRET = Pattern.compile(
            "(?i)((?:api[_-]?key|access[_-]?token|refresh[_-]?token|secret[_-]?key|client[_-]?secret|bot[_-]?token|x-api-key|token)\\s*[:=]\\s*[\"']?)[^\\s,;\"'&}\\]]+"
    );

    // Known provider API key prefixes (OpenAI, Google, GitHub, Slack)
    private static final Pattern KNOWN_API_KEY = Pattern.compile(
            "\\b(?:sk-[A-Za-z0-9_-]{20,}|AIza[0-9A-Za-z_-]{35}|gh[pousr]_[A-Za-z0-9]{30,}|xox[baprs]-[A-Za-z0-9-]{20,})\\b"
    );

    // JSON Web Tokens
    private static final Pattern JWT_TOKEN = Pattern.compile(
            "\\beyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\b"
    );

    // MTProto auth_key / session / salt / password fields
    private static final Pattern AUTH_SESSION_SECRET = Pattern.compile(
            "(?i)((?:auth_?key(?:_id)?|session(?:_?id|_?key|_?secret|_?string)?|mtproto_?key|dc_?auth_?key|server_?salt|passcode|password)\\s*[:=]\\s*[\"']?)[^\\s,;\"'&}\\]]+"
    );

    // Long hex dumps (64+ hex chars, typical of 256-bit+ auth_key / session keys)
    private static final Pattern LONG_HEX_SECRET = Pattern.compile(
            "(?i)(?<![0-9a-f])[0-9a-f]{64,}(?![0-9a-f])"
    );

    // International phone numbers starting with '+' (7 to 15 digits, allowing separators)
    private static final Pattern INTERNATIONAL_PHONE = Pattern.compile(
            "(?<![\\w.])\\+[1-9][\\d\\s().-]{6,18}\\d(?![\\w.])"
    );

    // Labeled phone numbers (e.g., phone=+1234567890 or phoneNumber: 89991234567)
    private static final Pattern LABELED_PHONE = Pattern.compile(
            "(?i)((?:phone(?:_?number)?|tel|msisdn)\\s*[:=]\\s*[\"']?)\\+?\\d[\\d\\s().-]{5,18}\\d"
    );

    // Local Android user storage & app private data paths (preserving /system, /apex, /data/app lib paths)
    private static final Pattern STORAGE_EMULATED_PATH = Pattern.compile(
            "/storage/emulated/\\d+/[^\\s:,\"')\\]}]+"
    );
    private static final Pattern SDCARD_PATH = Pattern.compile(
            "/sdcard/[^\\s:,\"')\\]}]+"
    );
    private static final Pattern DATA_USER_PATH = Pattern.compile(
            "/data/(?:user|user_de)/\\d+/([^/\\s:,\"')\\]}]+)/[^\\s:,\"')\\]}]+"
    );
    private static final Pattern DATA_DATA_PATH = Pattern.compile(
            "/data/data/([^/\\s:,\"')\\]}]+)/[^\\s:,\"')\\]}]+"
    );
    private static final Pattern MNT_USER_PATH = Pattern.compile(
            "/mnt/user/\\d+/[^\\s:,\"')\\]}]+"
    );
    private static final Pattern HOST_HOME_PATH = Pattern.compile(
            "(?:/Users/|/home/|C:\\\\Users\\\\)[^/\\s\\\\:,\"')\\]}]+"
    );

    private CrashSanitizer() {
    }

    @Nullable
    public static String sanitize(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return raw;
        }
        String out = raw;
        out = TELEGRAM_BOT_TOKEN.matcher(out).replaceAll("[REDACTED_BOT_TOKEN]");
        out = AUTH_HEADER.matcher(out).replaceAll("$1[REDACTED_TOKEN]");
        out = LABELED_API_SECRET.matcher(out).replaceAll("$1[REDACTED_SECRET]");
        out = KNOWN_API_KEY.matcher(out).replaceAll("[REDACTED_API_KEY]");
        out = JWT_TOKEN.matcher(out).replaceAll("[REDACTED_JWT]");
        out = AUTH_SESSION_SECRET.matcher(out).replaceAll("$1[REDACTED_SECRET]");
        out = LONG_HEX_SECRET.matcher(out).replaceAll("[REDACTED_HEX_KEY]");
        out = LABELED_PHONE.matcher(out).replaceAll("$1[REDACTED_PHONE]");
        out = INTERNATIONAL_PHONE.matcher(out).replaceAll("[REDACTED_PHONE]");
        out = STORAGE_EMULATED_PATH.matcher(out).replaceAll("/storage/emulated/<user>/<redacted>");
        out = SDCARD_PATH.matcher(out).replaceAll("/sdcard/<redacted>");
        out = DATA_USER_PATH.matcher(out).replaceAll("/data/user/<id>/$1/<redacted>");
        out = DATA_DATA_PATH.matcher(out).replaceAll("/data/data/$1/<redacted>");
        out = MNT_USER_PATH.matcher(out).replaceAll("/mnt/user/<id>/<redacted>");
        out = HOST_HOME_PATH.matcher(out).replaceAll("<user_home>");
        return out;
    }
}

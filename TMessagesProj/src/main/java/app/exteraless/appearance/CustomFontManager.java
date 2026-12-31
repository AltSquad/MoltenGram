package app.exteraless.appearance;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.fonts.FontVariationAxis;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import tw.nekomimi.nekogram.NekoConfig;

/**
 * Manages custom local TTF/OTF fonts (static and OpenType variable fonts with fvar axes)
 * and optional Google Fonts downloads independently for Headers/Titles, Body text, and
 * Monospace/Code, with per-slot weight/style overrides, API 26+ FontVariationAxis support,
 * atomic file validation, and safe fallback to default fonts on failure.
 */
public final class CustomFontManager {

    public static final int SLOT_BODY = 0;
    public static final int SLOT_HEADER = 1;
    public static final int SLOT_MONO = 2;

    public static final int[] SUPPORTED_WEIGHTS = {300, 400, 500, 600, 700, 800};

    public static final String[] GOOGLE_FONT_PRESETS = {
            "Inter",
            "Roboto Flex",
            "Plus Jakarta Sans",
            "Manrope",
            "Space Grotesk",
            "IBM Plex Sans",
            "JetBrains Mono",
            "Fira Code"
    };

    private static final long MAX_FONT_FILE_BYTES = 25L * 1024L * 1024L;
    private static final int CONNECT_TIMEOUT_MS = 12_000;
    private static final int READ_TIMEOUT_MS = 20_000;
    private static final Pattern GSTATIC_FONT_URL_PATTERN =
            Pattern.compile("url\\((https://fonts\\.gstatic\\.com/[^)\\s'\"]+\\.(?:ttf|otf)(?:\\?[^)\\s'\"]*)?)\\)",
                    Pattern.CASE_INSENSITIVE);

    private static final String KEY_BODY_PATH = "OECustomFontBodyPath";
    private static final String KEY_BODY_NAME = "OECustomFontBodyName";
    private static final String KEY_BODY_ENABLED = "OECustomFontBodyEnabled";

    private static final String KEY_HEADER_PATH = "OECustomFontHeaderPath";
    private static final String KEY_HEADER_NAME = "OECustomFontHeaderName";
    private static final String KEY_HEADER_ENABLED = "OECustomFontHeaderEnabled";

    private static final String KEY_MONO_PATH = "OECustomFontMonoPath";
    private static final String KEY_MONO_NAME = "OECustomFontMonoName";
    private static final String KEY_MONO_ENABLED = "OECustomFontMonoEnabled";

    private static final String KEY_WEIGHT_PREFIX = "OECustomFontWeight_";
    private static final String KEY_ITALIC_PREFIX = "OECustomFontItalic_";
    private static final String KEY_AXIS_PREFIX = "OECustomFontAxis_";

    private static final ConcurrentHashMap<String, Typeface> CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, List<FontAxis>> AXIS_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Integer, String> LAST_ERRORS = new ConcurrentHashMap<>();

    public interface DownloadCallback {
        void onSuccess(@NonNull String fontDisplayName);
        void onError(@NonNull String errorMessage);
    }

    public static final class FontAxis {
        @NonNull public final String tag;
        public final float minValue;
        public final float defaultValue;
        public final float maxValue;

        public FontAxis(@NonNull String tag, float minValue, float defaultValue, float maxValue) {
            this.tag = tag;
            this.minValue = minValue;
            this.defaultValue = defaultValue;
            this.maxValue = maxValue;
        }

        public int minInt() {
            return Math.round(minValue);
        }

        public int defaultInt() {
            return Math.round(defaultValue);
        }

        public int maxInt() {
            return Math.round(maxValue);
        }
    }

    private CustomFontManager() {}

    private static SharedPreferences prefs() {
        return NekoConfig.getPreferences();
    }

    public static void clearCache() {
        CACHE.clear();
    }

    private static String pathKey(int slot) {
        return slot == SLOT_HEADER ? KEY_HEADER_PATH : slot == SLOT_MONO ? KEY_MONO_PATH : KEY_BODY_PATH;
    }

    private static String nameKey(int slot) {
        return slot == SLOT_HEADER ? KEY_HEADER_NAME : slot == SLOT_MONO ? KEY_MONO_NAME : KEY_BODY_NAME;
    }

    private static String enabledKey(int slot) {
        return slot == SLOT_HEADER ? KEY_HEADER_ENABLED : slot == SLOT_MONO ? KEY_MONO_ENABLED : KEY_BODY_ENABLED;
    }

    private static String weightKey(int slot) {
        return KEY_WEIGHT_PREFIX + slot;
    }

    private static String italicKey(int slot) {
        return KEY_ITALIC_PREFIX + slot;
    }

    private static String axisKey(int slot, String tag) {
        return KEY_AXIS_PREFIX + slot + "_" + tag;
    }

    private static String slotFilePrefix(int slot) {
        return slot == SLOT_HEADER ? "header" : slot == SLOT_MONO ? "mono" : "body";
    }

    // ---- Custom font file, style & enabled state ----

    public static String getCustomFontPath(int slot) {
        return prefs().getString(pathKey(slot), "");
    }

    public static String getCustomFontName(int slot) {
        return prefs().getString(nameKey(slot), "");
    }

    @Nullable
    public static String getLastError(int slot) {
        return LAST_ERRORS.get(slot);
    }

    public static void clearLastError(int slot) {
        LAST_ERRORS.remove(slot);
    }

    public static boolean hasCustomFontFile(int slot) {
        String path = getCustomFontPath(slot);
        return !TextUtils.isEmpty(path) && new File(path).isFile();
    }

    public static boolean isCustomFontEnabled(int slot) {
        if (!hasCustomFontFile(slot)) {
            return false;
        }
        return prefs().getBoolean(enabledKey(slot), true);
    }

    public static void setCustomFontEnabled(int slot, boolean enabled) {
        prefs().edit().putBoolean(enabledKey(slot), enabled).apply();
        if (enabled) {
            clearLastError(slot);
            resolveConflictsForSlot(slot);
        }
        clearCache();
    }

    public static int getDefaultWeight(int slot) {
        return slot == SLOT_HEADER ? 600 : 400;
    }

    public static int getBaseWeight(int slot) {
        int raw = prefs().getInt(weightKey(slot), getDefaultWeight(slot));
        return clamp(raw, 100, 900);
    }

    public static void setBaseWeight(int slot, int weight) {
        prefs().edit().putInt(weightKey(slot), clamp(weight, 100, 900)).apply();
        clearCache();
    }

    public static boolean isForceItalic(int slot) {
        return prefs().getBoolean(italicKey(slot), false);
    }

    public static void setForceItalic(int slot, boolean italic) {
        prefs().edit().putBoolean(italicKey(slot), italic).apply();
        clearCache();
    }

    /**
     * Returns true when a custom font is both present and active for the given slot.
     */
    public static boolean hasCustomFont(int slot) {
        return isCustomFontEnabled(slot);
    }

    public static boolean hasCustomBodyOrGsf() {
        return hasCustomFont(SLOT_BODY);
    }

    public static boolean hasCustomHeaderOrGsf() {
        return hasCustomFont(SLOT_HEADER);
    }

    /**
     * Ensures mutually exclusive font toggles never fight each other:
     * - Enabling System Fonts disables active custom Body font.
     * - Enabling Ndot Headers disables active custom Header font.
     * - Enabling/importing custom Body font disables System Fonts.
     * - Enabling/importing custom Header font disables Ndot Headers.
     */
    private static void resolveConflictsForSlot(int slot) {
        if (slot == SLOT_BODY && NekoConfig.typeface.Bool()) {
            NekoConfig.typeface.setConfigBool(false);
        } else if (slot == SLOT_HEADER && AppearanceConfig.ndotFontHeaders()) {
            AppearanceConfig.ndotFontHeaders.setConfigBool(false);
        }
    }

    public static void setUseSystemFonts(boolean enabled) {
        if (NekoConfig.typeface.Bool() != enabled) {
            NekoConfig.typeface.setConfigBool(enabled);
        }
        if (enabled && isCustomFontEnabled(SLOT_BODY)) {
            prefs().edit().putBoolean(enabledKey(SLOT_BODY), false).apply();
        }
        clearCache();
    }

    public static void setNdotFontHeaders(boolean enabled) {
        if (AppearanceConfig.ndotFontHeaders() != enabled) {
            AppearanceConfig.ndotFontHeaders.setConfigBool(enabled);
        }
        if (enabled && isCustomFontEnabled(SLOT_HEADER)) {
            prefs().edit().putBoolean(enabledKey(SLOT_HEADER), false).apply();
        }
        clearCache();
    }

    // ---- Generic OpenType fvar axis inspection & preferences ----

    @NonNull
    public static List<FontAxis> getVariableAxes(int slot) {
        if (!hasCustomFontFile(slot)) {
            return Collections.emptyList();
        }
        File f = new File(getCustomFontPath(slot));
        return parseVariableAxes(f);
    }

    @NonNull
    public static List<FontAxis> parseVariableAxes(@Nullable File fontFile) {
        if (fontFile == null || !fontFile.isFile()) {
            return Collections.emptyList();
        }
        String cacheKey = fontFile.getAbsolutePath() + ":" + fontFile.lastModified() + ":" + fontFile.length();
        List<FontAxis> cached = AXIS_CACHE.get(cacheKey);
        if (cached != null) {
            return cached;
        }
        List<FontAxis> result = readFvarAxes(fontFile);
        AXIS_CACHE.put(cacheKey, result);
        return result;
    }

    private static final int SFNT_MAGIC_WOFF = 0x774F4646;   // 'wOFF'
    private static final int SFNT_MAGIC_WOFF2 = 0x774F4632;  // 'wOF2'
    private static final int SFNT_MAGIC_TTCF = 0x74746366;   // 'ttcf'
    private static final String CYRILLIC_SAMPLE_CHARS = "АБВабвГДгдЖжЯяЁё";

    /**
     * Validates that the file is a single TrueType/OpenType SFNT font and returns a clear,
     * format-specific error message when WOFF, WOFF2, or TTCF collections are selected.
     */
    @Nullable
    public static String validateSfntFormat(@Nullable File fontFile) {
        if (fontFile == null || !fontFile.isFile()) {
            return "Invalid or missing font file";
        }
        long fileLen = fontFile.length();
        if (fileLen < 12) {
            return "Invalid or corrupted TTF/OTF file";
        }
        if (fileLen > MAX_FONT_FILE_BYTES) {
            return "Font file is too large (max 25 MB)";
        }
        try (RandomAccessFile raf = new RandomAccessFile(fontFile, "r")) {
            int sfntVersion = raf.readInt();
            // 0x00010000 (TrueType), 'OTTO' (CFF/OpenType), 'true' (Apple TrueType)
            if (sfntVersion == 0x00010000 || sfntVersion == 0x4F54544F || sfntVersion == 0x74727565) {
                return null;
            }
            if (sfntVersion == SFNT_MAGIC_WOFF) {
                return "WOFF web fonts are not supported. Please select a .ttf or .otf file.";
            }
            if (sfntVersion == SFNT_MAGIC_WOFF2) {
                return "WOFF2 web fonts are not supported. Please select a .ttf or .otf file.";
            }
            if (sfntVersion == SFNT_MAGIC_TTCF) {
                return "TTCF/TTC font collections are not supported. Please extract a single .ttf or .otf file.";
            }
            return "Invalid or corrupted TTF/OTF file";
        } catch (Throwable ignore) {
            return "Invalid or corrupted TTF/OTF file";
        }
    }

    public static boolean isValidSfntFile(@Nullable File fontFile) {
        return validateSfntFormat(fontFile) == null;
    }

    /**
     * Lightweight Cyrillic glyph coverage check for body/header font selection.
     * Returns true if API < 23 or if the typeface appears to cover the Cyrillic sample set.
     */
    public static boolean hasCyrillicCoverage(@Nullable Typeface typeface) {
        if (typeface == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return true;
        }
        try {
            Paint paint = new Paint();
            paint.setTypeface(typeface);
            int missing = 0;
            int total = CYRILLIC_SAMPLE_CHARS.length();
            for (int i = 0; i < total; i++) {
                if (!paint.hasGlyph(CYRILLIC_SAMPLE_CHARS.substring(i, i + 1))) {
                    missing++;
                }
            }
            return missing < total / 2;
        } catch (Throwable ignore) {
            return true;
        }
    }

    public static boolean hasCyrillicCoverage(int slot) {
        String path = getCustomFontPath(slot);
        if (TextUtils.isEmpty(path)) {
            return true;
        }
        try {
            File f = new File(path);
            if (!f.isFile()) {
                return true;
            }
            return hasCyrillicCoverage(Typeface.createFromFile(f));
        } catch (Throwable ignore) {
            return true;
        }
    }

    @NonNull
    private static List<FontAxis> readFvarAxes(File fontFile) {
        try (RandomAccessFile raf = new RandomAccessFile(fontFile, "r")) {
            long fileLen = raf.length();
            if (fileLen < 12) {
                return Collections.emptyList();
            }
            int sfntVersion = raf.readInt();
            // 0x00010000 (TrueType), 'OTTO' (CFF), 'true'
            if (sfntVersion != 0x00010000 && sfntVersion != 0x4F54544F && sfntVersion != 0x74727565) {
                return Collections.emptyList();
            }
            int numTables = raf.readUnsignedShort();
            raf.skipBytes(6); // searchRange, entrySelector, rangeShift

            long fvarOffset = -1;
            long fvarLength = 0;
            byte[] tagBuf = new byte[4];
            for (int i = 0; i < numTables; i++) {
                if (raf.getFilePointer() + 16 > fileLen) {
                    break;
                }
                raf.readFully(tagBuf);
                raf.skipBytes(4); // checksum
                long offset = raf.readInt() & 0xFFFFFFFFL;
                long length = raf.readInt() & 0xFFFFFFFFL;
                if (tagBuf[0] == 'f' && tagBuf[1] == 'v' && tagBuf[2] == 'a' && tagBuf[3] == 'r') {
                    fvarOffset = offset;
                    fvarLength = length;
                    break;
                }
            }
            if (fvarOffset < 0 || fvarLength < 16 || fvarOffset + fvarLength > fileLen) {
                return Collections.emptyList();
            }

            raf.seek(fvarOffset);
            int majorVersion = raf.readUnsignedShort();
            raf.readUnsignedShort(); // minorVersion
            int axesArrayOffset = raf.readUnsignedShort();
            raf.readUnsignedShort(); // reserved
            int axisCount = raf.readUnsignedShort();
            int axisSize = raf.readUnsignedShort();
            if (majorVersion != 1 || axisCount <= 0 || axisSize < 20) {
                return Collections.emptyList();
            }

            long arrayStart = fvarOffset + axesArrayOffset;
            List<FontAxis> axes = new ArrayList<>(Math.min(axisCount, 16));
            for (int i = 0; i < axisCount && i < 16; i++) {
                long recordPos = arrayStart + (long) i * axisSize;
                if (recordPos + 20 > fileLen) {
                    break;
                }
                raf.seek(recordPos);
                raf.readFully(tagBuf);
                String tag = new String(tagBuf, StandardCharsets.US_ASCII);
                float minVal = raf.readInt() / 65536.0f;
                float defVal = raf.readInt() / 65536.0f;
                float maxVal = raf.readInt() / 65536.0f;
                // Skip degenerate axes where min >= max
                if (Math.round(maxVal) > Math.round(minVal)) {
                    axes.add(new FontAxis(tag, minVal, defVal, maxVal));
                }
            }
            return Collections.unmodifiableList(axes);
        } catch (Throwable t) {
            FileLog.e("CustomFontManager: readFvarAxes failed for " + fontFile.getName(), t);
            return Collections.emptyList();
        }
    }

    public static int getAxisValue(int slot, @NonNull FontAxis axis) {
        return Math.round(getAxisFloatValue(slot, axis));
    }

    public static float getAxisFloatValue(int slot, @NonNull FontAxis axis) {
        int raw = prefs().getInt(axisKey(slot, axis.tag), axis.defaultInt());
        return clampFloat(raw, axis.minValue, axis.maxValue);
    }

    public static void setAxisValue(int slot, @NonNull String tag, int value) {
        prefs().edit().putInt(axisKey(slot, tag), value).apply();
        clearCache();
    }

    public static void clearAxes(int slot) {
        SharedPreferences p = prefs();
        String prefix = KEY_AXIS_PREFIX + slot + "_";
        SharedPreferences.Editor editor = p.edit();
        for (String k : p.getAll().keySet()) {
            if (k.startsWith(prefix)) {
                editor.remove(k);
            }
        }
        editor.apply();
    }

    // ---- Import (File / Uri / Stream) & Google Fonts Download ----

    @Nullable
    public static String importFontFile(Context context, File source, int slot) {
        if (source == null || !source.isFile()) {
            return "File not found";
        }
        if (source.length() > MAX_FONT_FILE_BYTES) {
            return "Font file is too large (max 25 MB)";
        }
        try (InputStream in = new FileInputStream(source)) {
            return importFontStream(context, in, source.getName(), slot);
        } catch (Throwable t) {
            FileLog.e("CustomFontManager: importFontFile failed", t);
            return t.getLocalizedMessage() != null ? t.getLocalizedMessage() : "Failed to load font";
        }
    }

    @Nullable
    public static String importFontUri(Context context, Uri uri, String displayName, int slot) {
        if (context == null || uri == null) {
            return "Invalid font URI";
        }
        String name = !TextUtils.isEmpty(displayName) ? displayName : uri.getLastPathSegment();
        if (TextUtils.isEmpty(name)) {
            name = "custom_font.ttf";
        }
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                return "Unable to open selected file";
            }
            return importFontStream(context, in, name, slot);
        } catch (Throwable t) {
            FileLog.e("CustomFontManager: importFontUri failed", t);
            return t.getLocalizedMessage() != null ? t.getLocalizedMessage() : "Failed to load font";
        }
    }

    @Nullable
    public static String importFontStream(Context context, InputStream input, String displayName, int slot) {
        if (context == null || input == null) {
            return "Invalid font source";
        }
        String safeName = !TextUtils.isEmpty(displayName) ? displayName : "custom_font.ttf";
        String lower = safeName.toLowerCase(Locale.US);
        if (lower.endsWith(".woff2")) {
            return "WOFF2 web fonts are not supported. Please select a .ttf or .otf file.";
        }
        if (lower.endsWith(".woff")) {
            return "WOFF web fonts are not supported. Please select a .ttf or .otf file.";
        }
        if (lower.endsWith(".ttc") || lower.endsWith(".otc") || lower.endsWith(".ttcf")) {
            return "TTCF/TTC font collections are not supported. Please extract a single .ttf or .otf file.";
        }
        if (!lower.endsWith(".ttf") && !lower.endsWith(".otf")) {
            return "Only .ttf and .otf font files are supported";
        }
        if (context == null) {
            return "Context unavailable";
        }
        File temp = null;
        try {
            File filesDir = context.getFilesDir();
            if (filesDir == null) {
                return "Fonts directory unavailable";
            }
            File dir = new File(filesDir, "custom_fonts");
            if (!dir.exists() && !dir.mkdirs()) {
                return "Failed to create fonts directory";
            }
            String ext = lower.endsWith(".otf") ? ".otf" : ".ttf";
            String prefix = slotFilePrefix(slot);
            temp = new File(dir, prefix + ".tmp" + ext);
            File dest = new File(dir, prefix + ext);

            long total = 0;
            try (OutputStream out = new FileOutputStream(temp)) {
                byte[] buf = new byte[16384];
                int len;
                while ((len = input.read(buf)) > 0) {
                    total += len;
                    if (total > MAX_FONT_FILE_BYTES) {
                        throw new IllegalArgumentException("Font file is too large (max 25 MB)");
                    }
                    out.write(buf, 0, len);
                }
            }

            String sfntError = validateSfntFormat(temp);
            if (sfntError != null) {
                temp.delete();
                return sfntError;
            }
            Typeface test = Typeface.createFromFile(temp);
            if (test == null) {
                temp.delete();
                return "Invalid font file";
            }

            // Replace atomically so an existing working font is preserved on failure.
            if (dest.exists() && !dest.delete()) {
                File backup = new File(dir, prefix + ".bak" + ext);
                dest.renameTo(backup);
                if (!temp.renameTo(dest)) {
                    backup.renameTo(dest);
                    temp.delete();
                    return "Failed to save font file";
                }
                backup.delete();
            } else if (!temp.renameTo(dest)) {
                temp.delete();
                return "Failed to save font file";
            }

            // Remove stale alternate extension if user switched between .ttf and .otf
            File alt = new File(dir, prefix + (".otf".equals(ext) ? ".ttf" : ".otf"));
            if (alt.exists()) {
                alt.delete();
            }

            clearAxes(slot);
            clearLastError(slot);
            AXIS_CACHE.clear();
            prefs().edit()
                    .putString(pathKey(slot), dest.getAbsolutePath())
                    .putString(nameKey(slot), safeName)
                    .putBoolean(enabledKey(slot), true)
                    .remove(weightKey(slot))
                    .remove(italicKey(slot))
                    .apply();
            resolveConflictsForSlot(slot);
            clearCache();
            return null;
        } catch (Throwable t) {
            if (temp != null && temp.exists()) {
                temp.delete();
            }
            FileLog.e("CustomFontManager: importFontStream failed", t);
            return t.getLocalizedMessage() != null ? t.getLocalizedMessage() : "Failed to load font";
        }
    }

    /**
     * Downloads a TTF/OTF font from Google Fonts CSS2 API in the background and installs it
     * atomically into the target slot. Falls back harmlessly to the current/default font on error.
     */
    public static void downloadGoogleFontAsync(
            @NonNull Context context,
            @NonNull String rawFamilyName,
            int weight,
            int slot,
            @NonNull DownloadCallback callback
    ) {
        final String family = rawFamilyName.trim();
        if (TextUtils.isEmpty(family)) {
            AndroidUtilities.runOnUIThread(() -> callback.onError("Font family name is empty"));
            return;
        }
        final Context appContext = context.getApplicationContext();
        final int targetWeight = clamp(weight, 100, 900);

        Utilities.globalQueue.postRunnable(() -> {
            HttpURLConnection cssConn = null;
            HttpURLConnection fontConn = null;
            try {
                String encoded = URLEncoder.encode(family, "UTF-8").replace("+", "%20");
                String cssUrl = "https://fonts.googleapis.com/css2?family="
                        + encoded + ":wght@" + targetWeight + "&display=swap";
                cssConn = openConnection(cssUrl);
                // Older generic UA instructs Google Fonts CSS2 API to serve direct .ttf/.otf URLs.
                cssConn.setRequestProperty("User-Agent", "Mozilla/5.0");

                int code = cssConn.getResponseCode();
                if (code != HttpURLConnection.HTTP_OK) {
                    final String msg = "Google Fonts returned HTTP " + code + " for \"" + family + "\"";
                    LAST_ERRORS.put(slot, msg);
                    AndroidUtilities.runOnUIThread(() -> callback.onError(msg));
                    return;
                }

                String css;
                try (InputStream in = cssConn.getInputStream()) {
                    css = readUtf8String(in, 256 * 1024);
                }

                Matcher matcher = GSTATIC_FONT_URL_PATTERN.matcher(css);
                if (!matcher.find()) {
                    final String msg = "No TTF/OTF file found for \"" + family + "\" (weight " + targetWeight + ")";
                    LAST_ERRORS.put(slot, msg);
                    AndroidUtilities.runOnUIThread(() -> callback.onError(msg));
                    return;
                }

                String fontUrl = matcher.group(1);
                String ext = fontUrl.toLowerCase(Locale.US).contains(".otf") ? ".otf" : ".ttf";
                String displayName = family.replaceAll("[^A-Za-z0-9 _-]", "").trim().replace(' ', '_')
                        + "-" + targetWeight + ext;

                fontConn = openConnection(fontUrl);
                int fontCode = fontConn.getResponseCode();
                if (fontCode != HttpURLConnection.HTTP_OK) {
                    final String msg = "Font download failed (HTTP " + fontCode + ")";
                    LAST_ERRORS.put(slot, msg);
                    AndroidUtilities.runOnUIThread(() -> callback.onError(msg));
                    return;
                }

                String err;
                try (InputStream fontIn = fontConn.getInputStream()) {
                    err = importFontStream(appContext, fontIn, displayName, slot);
                }
                if (err != null) {
                    LAST_ERRORS.put(slot, err);
                    final String finalErr = err;
                    AndroidUtilities.runOnUIThread(() -> callback.onError(finalErr));
                } else {
                    setBaseWeight(slot, targetWeight);
                    AndroidUtilities.runOnUIThread(() -> callback.onSuccess(displayName));
                }
            } catch (Throwable t) {
                FileLog.e("CustomFontManager: Google Fonts download failed for " + family, t);
                final String msg = t.getLocalizedMessage() != null
                        ? t.getLocalizedMessage()
                        : "Failed to download font";
                LAST_ERRORS.put(slot, msg);
                AndroidUtilities.runOnUIThread(() -> callback.onError(msg));
            } finally {
                if (fontConn != null) {
                    fontConn.disconnect();
                }
                if (cssConn != null) {
                    cssConn.disconnect();
                }
            }
        });
    }

    private static HttpURLConnection openConnection(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestMethod("GET");
        return conn;
    }

    private static String readUtf8String(InputStream in, int maxBytes) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int len;
        int total = 0;
        while ((len = in.read(buf)) > 0) {
            total += len;
            if (total > maxBytes) {
                break;
            }
            out.write(buf, 0, len);
        }
        return out.toString(StandardCharsets.UTF_8.name());
    }

    public static void clearCustomFont(int slot) {
        String path = getCustomFontPath(slot);
        if (!TextUtils.isEmpty(path)) {
            try {
                new File(path).delete();
            } catch (Throwable ignore) {}
        }
        clearAxes(slot);
        clearLastError(slot);
        AXIS_CACHE.clear();
        prefs().edit()
                .remove(pathKey(slot))
                .remove(nameKey(slot))
                .remove(enabledKey(slot))
                .remove(weightKey(slot))
                .remove(italicKey(slot))
                .apply();
        clearCache();
    }

    public static void resetAll() {
        clearCustomFont(SLOT_BODY);
        clearCustomFont(SLOT_HEADER);
        clearCustomFont(SLOT_MONO);
        if (NekoConfig.typeface.Bool()) {
            NekoConfig.typeface.setConfigBool(false);
        }
        if (AppearanceConfig.ndotFontHeaders()) {
            AppearanceConfig.ndotFontHeaders.setConfigBool(false);
        }
        clearCache();
    }

    // ---- Typeface Resolution ----

    @Nullable
    public static Typeface resolveBodyTypeface(String assetPath) {
        if (assetPath == null) {
            return null;
        }
        if (AndroidUtilities.TYPEFACE_ROBOTO_MONO.equals(assetPath)) {
            if (hasCustomFont(SLOT_MONO)) {
                return loadCustomFile(SLOT_MONO, getCustomFontPath(SLOT_MONO), 0, isForceItalic(SLOT_MONO), -1);
            }
            return null;
        }

        boolean isBodyFont = AndroidUtilities.TYPEFACE_ROBOTO_REGULAR.equals(assetPath)
                || AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM.equals(assetPath)
                || AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM_ITALIC.equals(assetPath)
                || AndroidUtilities.TYPEFACE_RITALIC.equals(assetPath)
                || AndroidUtilities.TYPEFACE_ROBOTO_EXTRA_BOLD.equals(assetPath)
                || AndroidUtilities.TYPEFACE_RCONDENSED_BOLD.equals(assetPath);
        if (!isBodyFont) {
            return null;
        }

        if (!hasCustomFont(SLOT_BODY)) {
            return null;
        }

        int weightDelta = 0;
        boolean italic = isForceItalic(SLOT_BODY);
        int widthOverride = -1;

        if (AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM.equals(assetPath)) {
            weightDelta = 150;
        } else if (AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM_ITALIC.equals(assetPath)) {
            weightDelta = 150;
            italic = true;
        } else if (AndroidUtilities.TYPEFACE_RITALIC.equals(assetPath)) {
            italic = true;
        } else if (AndroidUtilities.TYPEFACE_ROBOTO_EXTRA_BOLD.equals(assetPath)) {
            weightDelta = 300;
        } else if (AndroidUtilities.TYPEFACE_RCONDENSED_BOLD.equals(assetPath)) {
            weightDelta = 200;
            widthOverride = 85;
        }

        return loadCustomFile(SLOT_BODY, getCustomFontPath(SLOT_BODY), weightDelta, italic, widthOverride);
    }

    @Nullable
    public static Typeface resolveHeaderTypeface() {
        if (hasCustomFont(SLOT_HEADER)) {
            return loadCustomFile(SLOT_HEADER, getCustomFontPath(SLOT_HEADER), 0, isForceItalic(SLOT_HEADER), -1);
        }
        return null;
    }

    @Nullable
    private static Typeface loadCustomFile(int slot, String path, int weightDelta, boolean italic, int widthOverride) {
        try {
            File f = new File(path);
            if (!isValidSfntFile(f)) {
                LAST_ERRORS.put(slot, "Custom font file missing or invalid; using default");
                return null;
            }
            int baseWeight = getBaseWeight(slot);
            int targetWeight = clamp(baseWeight + weightDelta, 100, 900);
            List<FontAxis> axes = parseVariableAxes(f);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !axes.isEmpty()) {
                List<FontVariationAxis> variationAxes = new ArrayList<>(axes.size());
                StringBuilder keyBuilder = new StringBuilder();
                boolean hasItalicAxis = false;

                for (int i = 0; i < axes.size(); i++) {
                    FontAxis axis = axes.get(i);
                    float val = getAxisFloatValue(slot, axis);
                    if ("wght".equals(axis.tag)) {
                        if (weightDelta != 0) {
                            val = clampFloat(val + weightDelta, axis.minValue, axis.maxValue);
                        } else if (baseWeight != getDefaultWeight(slot)) {
                            val = clampFloat(baseWeight, axis.minValue, axis.maxValue);
                        }
                    } else if ("wdth".equals(axis.tag) && widthOverride > 0) {
                        val = clampFloat(widthOverride, axis.minValue, axis.maxValue);
                    } else if ("slnt".equals(axis.tag) && italic) {
                        val = axis.minValue;
                        hasItalicAxis = true;
                    } else if ("ital".equals(axis.tag) && italic) {
                        val = axis.maxValue;
                        hasItalicAxis = true;
                    }
                    variationAxes.add(new FontVariationAxis(axis.tag, val));
                    if (i > 0) {
                        keyBuilder.append(',');
                    }
                    keyBuilder.append(axis.tag).append('=').append(val);
                }

                String key = "var|" + path + "|" + keyBuilder + "|" + (italic && !hasItalicAxis ? 1 : 0);
                Typeface cached = CACHE.get(key);
                if (cached != null) {
                    return cached;
                }
                Typeface tf = new Typeface.Builder(f)
                        .setFontVariationSettings(variationAxes.toArray(new FontVariationAxis[0]))
                        .setWeight(targetWeight)
                        .setItalic(italic)
                        .build();
                if (tf != null && italic && !hasItalicAxis) {
                    tf = Typeface.create(tf, Typeface.ITALIC);
                }
                if (tf != null) {
                    CACHE.put(key, tf);
                    clearLastError(slot);
                }
                return tf;
            }

            String key = "file|" + path + "|" + targetWeight + "|" + (italic ? 1 : 0);
            Typeface cached = CACHE.get(key);
            if (cached != null) {
                return cached;
            }
            Typeface base;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                base = new Typeface.Builder(f)
                        .setWeight(targetWeight)
                        .setItalic(italic)
                        .build();
            } else {
                base = Typeface.createFromFile(f);
            }
            if (base != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && (targetWeight >= 550 || italic)) {
                base = Typeface.create(base, targetWeight, italic);
            } else if (base != null && (targetWeight >= 550 || italic)) {
                int style = (targetWeight >= 550 ? Typeface.BOLD : 0) | (italic ? Typeface.ITALIC : 0);
                base = Typeface.create(base, style);
            }
            if (base != null) {
                CACHE.put(key, base);
                clearLastError(slot);
            }
            return base;
        } catch (Throwable t) {
            FileLog.e("CustomFontManager: loadCustomFile failed for " + path, t);
            LAST_ERRORS.put(slot, "Failed to render font; using default");
            return null;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float clampFloat(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}

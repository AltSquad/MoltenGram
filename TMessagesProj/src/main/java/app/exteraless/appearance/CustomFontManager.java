package app.exteraless.appearance;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Build;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

import tw.nekomimi.nekogram.NekoConfig;

/**
 * Manages custom local TTF/OTF fonts (static and OpenType variable fonts with fvar axes)
 * independently for Headers/Titles, Body text, and Monospace/Code, while keeping toggles
 * mutually exclusive with system fonts and Ndot headers.
 */
public final class CustomFontManager {

    public static final int SLOT_BODY = 0;
    public static final int SLOT_HEADER = 1;
    public static final int SLOT_MONO = 2;

    private static final String KEY_BODY_PATH = "OECustomFontBodyPath";
    private static final String KEY_BODY_NAME = "OECustomFontBodyName";
    private static final String KEY_BODY_ENABLED = "OECustomFontBodyEnabled";

    private static final String KEY_HEADER_PATH = "OECustomFontHeaderPath";
    private static final String KEY_HEADER_NAME = "OECustomFontHeaderName";
    private static final String KEY_HEADER_ENABLED = "OECustomFontHeaderEnabled";

    private static final String KEY_MONO_PATH = "OECustomFontMonoPath";
    private static final String KEY_MONO_NAME = "OECustomFontMonoName";
    private static final String KEY_MONO_ENABLED = "OECustomFontMonoEnabled";

    private static final String KEY_AXIS_PREFIX = "OECustomFontAxis_";

    private static final ConcurrentHashMap<String, Typeface> CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, List<FontAxis>> AXIS_CACHE = new ConcurrentHashMap<>();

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

    private static String axisKey(int slot, String tag) {
        return KEY_AXIS_PREFIX + slot + "_" + tag;
    }

    // ---- Custom font file & enabled state ----

    public static String getCustomFontPath(int slot) {
        return prefs().getString(pathKey(slot), "");
    }

    public static String getCustomFontName(int slot) {
        return prefs().getString(nameKey(slot), "");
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
            resolveConflictsForSlot(slot);
        }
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
        int raw = prefs().getInt(axisKey(slot, axis.tag), axis.defaultInt());
        return clamp(raw, axis.minInt(), axis.maxInt());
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

    // ---- Import & Reset ----

    @Nullable
    public static String importFontFile(Context context, File source, int slot) {
        if (source == null || !source.isFile()) {
            return "File not found";
        }
        String lower = source.getName().toLowerCase(Locale.US);
        if (!lower.endsWith(".ttf") && !lower.endsWith(".otf")) {
            return "Only .ttf and .otf font files are supported";
        }
        try {
            File dir = new File(context.getFilesDir(), "custom_fonts");
            if (!dir.exists() && !dir.mkdirs()) {
                return "Failed to create fonts directory";
            }
            String ext = lower.endsWith(".otf") ? ".otf" : ".ttf";
            String slotName = slot == SLOT_HEADER ? "header" : slot == SLOT_MONO ? "mono" : "body";
            File dest = new File(dir, slotName + ext);
            try (InputStream in = new FileInputStream(source); OutputStream out = new FileOutputStream(dest)) {
                byte[] buf = new byte[16384];
                int len;
                while ((len = in.read(buf)) > 0) {
                    out.write(buf, 0, len);
                }
            }
            Typeface test = Typeface.createFromFile(dest);
            if (test == null) {
                dest.delete();
                return "Invalid font file";
            }
            clearAxes(slot);
            AXIS_CACHE.clear();
            prefs().edit()
                    .putString(pathKey(slot), dest.getAbsolutePath())
                    .putString(nameKey(slot), source.getName())
                    .putBoolean(enabledKey(slot), true)
                    .apply();
            resolveConflictsForSlot(slot);
            clearCache();
            return null;
        } catch (Throwable t) {
            FileLog.e("CustomFontManager: importFontFile failed", t);
            return t.getLocalizedMessage() != null ? t.getLocalizedMessage() : "Failed to load font";
        }
    }

    public static void clearCustomFont(int slot) {
        String path = getCustomFontPath(slot);
        if (!TextUtils.isEmpty(path)) {
            try {
                new File(path).delete();
            } catch (Throwable ignore) {}
        }
        clearAxes(slot);
        AXIS_CACHE.clear();
        prefs().edit()
                .remove(pathKey(slot))
                .remove(nameKey(slot))
                .remove(enabledKey(slot))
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
                return loadCustomFile(SLOT_MONO, getCustomFontPath(SLOT_MONO), 0, false, -1);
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
        boolean italic = false;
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
            return loadCustomFile(SLOT_HEADER, getCustomFontPath(SLOT_HEADER), 0, false, -1);
        }
        return null;
    }

    @Nullable
    private static Typeface loadCustomFile(int slot, String path, int weightDelta, boolean italic, int widthOverride) {
        try {
            File f = new File(path);
            if (!f.isFile()) {
                return null;
            }
            List<FontAxis> axes = parseVariableAxes(f);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !axes.isEmpty()) {
                StringBuilder varBuilder = new StringBuilder();
                boolean hasItalicAxis = false;
                for (int i = 0; i < axes.size(); i++) {
                    FontAxis axis = axes.get(i);
                    int val = getAxisValue(slot, axis);
                    if ("wght".equals(axis.tag) && weightDelta != 0) {
                        val = clamp(val + weightDelta, axis.minInt(), axis.maxInt());
                    } else if ("wdth".equals(axis.tag) && widthOverride > 0) {
                        val = clamp(widthOverride, axis.minInt(), axis.maxInt());
                    } else if ("slnt".equals(axis.tag) && italic) {
                        val = axis.minInt();
                        hasItalicAxis = true;
                    } else if ("ital".equals(axis.tag) && italic) {
                        val = axis.maxInt();
                        hasItalicAxis = true;
                    }
                    if (i > 0) {
                        varBuilder.append(", ");
                    }
                    varBuilder.append('\'').append(axis.tag).append("' ").append(val);
                }
                String variation = varBuilder.toString();
                String key = "var|" + path + "|" + variation + "|" + (italic && !hasItalicAxis ? 1 : 0);
                Typeface cached = CACHE.get(key);
                if (cached != null) {
                    return cached;
                }
                Typeface tf = new Typeface.Builder(f)
                        .setFontVariationSettings(variation)
                        .build();
                if (tf != null && italic && !hasItalicAxis) {
                    tf = Typeface.create(tf, Typeface.ITALIC);
                }
                if (tf != null) {
                    CACHE.put(key, tf);
                }
                return tf;
            }

            int baseWeight = slot == SLOT_HEADER ? 600 : 400;
            int weight = clamp(baseWeight + weightDelta, 100, 900);
            String key = "file|" + path + "|" + weight + "|" + (italic ? 1 : 0);
            Typeface cached = CACHE.get(key);
            if (cached != null) {
                return cached;
            }
            Typeface base;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                base = new Typeface.Builder(f)
                        .setWeight(weight)
                        .setItalic(italic)
                        .build();
            } else {
                base = Typeface.createFromFile(f);
            }
            if (base != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && (weight >= 550 || italic)) {
                base = Typeface.create(base, weight, italic);
            } else if (base != null && (weight >= 550 || italic)) {
                int style = (weight >= 550 ? Typeface.BOLD : 0) | (italic ? Typeface.ITALIC : 0);
                base = Typeface.create(base, style);
            }
            if (base != null) {
                CACHE.put(key, base);
            }
            return base;
        } catch (Throwable t) {
            FileLog.e("CustomFontManager: loadCustomFile failed for " + path, t);
            return null;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}

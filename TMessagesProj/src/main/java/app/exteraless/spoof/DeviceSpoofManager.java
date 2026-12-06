package app.exteraless.spoof;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.NativeLoader;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Manages user-space client-side device spoofing for MTProto connection parameters.
 * Does not require Root or Shizuku, as it overrides outgoing network metadata directly
 * without touching system-level android.os.Build fields.
 */
public class DeviceSpoofManager {

    private static final String PREFS_NAME = "device_spoof_prefs";
    private static final String KEY_ENABLED = "spoof_enabled";
    private static final String KEY_SELECTED_ID = "selected_preset_id";
    private static final String KEY_CUSTOM_PRESETS = "custom_presets_json";

    public static final String PRESET_MOLTENSTAR = "moltenstar_moltengram";
    public static final int MAX_TITLE_LENGTH = 80;
    public static final int MAX_FIELD_LENGTH = 64;
    private static final int MAX_CUSTOM_PRESETS = 100;
    private static final long RECONNECT_DEBOUNCE_MS = 400L;

    private static volatile DeviceSpoofManager instance;

    private final Object lock = new Object();
    private volatile SharedPreferences preferences;
    private final List<DeviceSpoofPreset> builtInPresets = new ArrayList<>();
    private final List<DeviceSpoofPreset> customPresets = new ArrayList<>();
    private boolean customPresetsLoaded = false;

    private final Runnable applyConnectionsRunnable = this::applyToAllConnectionsInternal;

    public static DeviceSpoofManager getInstance() {
        DeviceSpoofManager localInstance = instance;
        if (localInstance == null) {
            synchronized (DeviceSpoofManager.class) {
                localInstance = instance;
                if (localInstance == null) {
                    instance = localInstance = new DeviceSpoofManager();
                }
            }
        }
        return localInstance;
    }

    private SharedPreferences getPreferences() {
        SharedPreferences prefs = preferences;
        if (prefs != null) {
            return prefs;
        }
        synchronized (lock) {
            if (preferences != null) {
                return preferences;
            }
            Context context = ApplicationLoader.applicationContext;
            if (context != null) {
                preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
                return preferences;
            }
            return null;
        }
    }

    private DeviceSpoofManager() {
        synchronized (lock) {
            getPreferences();
            initBuiltInPresetsLocked();
            loadCustomPresetsLocked();
        }
    }

    public static String sanitizeField(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(Math.min(value.length(), maxLength));
        boolean prevSpace = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            // Reject NUL, ASCII control characters, DEL, and Unicode control/format chars.
            if (c < 0x20 || c == 0x7F || Character.isISOControl(c) || Character.getType(c) == Character.FORMAT) {
                if (c == '\t' || c == '\r' || c == '\n') {
                    if (!prevSpace && sb.length() > 0) {
                        sb.append(' ');
                        prevSpace = true;
                    }
                }
                continue;
            }
            if (Character.isWhitespace(c)) {
                if (!prevSpace && sb.length() > 0) {
                    sb.append(' ');
                    prevSpace = true;
                }
                continue;
            }
            sb.append(c);
            prevSpace = false;
            if (sb.length() >= maxLength) {
                break;
            }
        }
        int end = sb.length();
        while (end > 0 && sb.charAt(end - 1) == ' ') {
            end--;
        }
        return sb.substring(0, end);
    }

    private static String defaultHardwareModel() {
        String mfr = sanitizeField(Build.MANUFACTURER, MAX_FIELD_LENGTH);
        String mdl = sanitizeField(Build.MODEL, MAX_FIELD_LENGTH);
        if (!mfr.isEmpty() && !mdl.isEmpty()) {
            return mfr + " " + mdl;
        }
        if (!mdl.isEmpty()) {
            return mdl;
        }
        if (!mfr.isEmpty()) {
            return mfr;
        }
        return "Android unknown";
    }

    private static String defaultSystemVersion() {
        return "SDK " + Build.VERSION.SDK_INT;
    }

    private void initBuiltInPresetsLocked() {
        builtInPresets.clear();

        // 1. Futuristic Flagship: MoltenStar / MoltenGram branding
        builtInPresets.add(new DeviceSpoofPreset(
                PRESET_MOLTENSTAR,
                "MoltenStar",
                "MoltenStar",
                "MoltenGram",
                "SDK 36",
                "MoltenStar",
                false
        ));

        // 2. Google Pixel Lineup (from Pixel 11 down to original Pixel)
        builtInPresets.add(new DeviceSpoofPreset("pixel_11_pro_fold", "Google Pixel 11 Pro Fold", "Google", "Pixel 11 Pro Fold", "SDK 36", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_11_pro_xl", "Google Pixel 11 Pro XL", "Google", "Pixel 11 Pro XL", "SDK 36", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_11_pro", "Google Pixel 11 Pro", "Google", "Pixel 11 Pro", "SDK 36", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_11", "Google Pixel 11", "Google", "Pixel 11", "SDK 36", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_10_pro_fold", "Google Pixel 10 Pro Fold", "Google", "Pixel 10 Pro Fold", "SDK 36", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_10_pro_xl", "Google Pixel 10 Pro XL", "Google", "Pixel 10 Pro XL", "SDK 36", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_10_pro", "Google Pixel 10 Pro", "Google", "Pixel 10 Pro", "SDK 36", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_10", "Google Pixel 10", "Google", "Pixel 10", "SDK 36", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_9a", "Google Pixel 9a", "Google", "Pixel 9a", "SDK 35", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_9_pro_fold", "Google Pixel 9 Pro Fold", "Google", "Pixel 9 Pro Fold", "SDK 35", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_9_pro_xl", "Google Pixel 9 Pro XL", "Google", "Pixel 9 Pro XL", "SDK 35", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_9_pro", "Google Pixel 9 Pro", "Google", "Pixel 9 Pro", "SDK 35", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_9", "Google Pixel 9", "Google", "Pixel 9", "SDK 35", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_8a", "Google Pixel 8a", "Google", "Pixel 8a", "SDK 35", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_8_pro", "Google Pixel 8 Pro", "Google", "Pixel 8 Pro", "SDK 35", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_8", "Google Pixel 8", "Google", "Pixel 8", "SDK 35", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_fold", "Google Pixel Fold", "Google", "Pixel Fold", "SDK 35", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_7a", "Google Pixel 7a", "Google", "Pixel 7a", "SDK 35", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_7_pro", "Google Pixel 7 Pro", "Google", "Pixel 7 Pro", "SDK 35", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_7", "Google Pixel 7", "Google", "Pixel 7", "SDK 35", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_6a", "Google Pixel 6a", "Google", "Pixel 6a", "SDK 34", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_6_pro", "Google Pixel 6 Pro", "Google", "Pixel 6 Pro", "SDK 34", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_6", "Google Pixel 6", "Google", "Pixel 6", "SDK 34", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_5a", "Google Pixel 5a", "Google", "Pixel 5a", "SDK 34", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_5", "Google Pixel 5", "Google", "Pixel 5", "SDK 34", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_4a_5g", "Google Pixel 4a (5G)", "Google", "Pixel 4a (5G)", "SDK 33", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_4a", "Google Pixel 4a", "Google", "Pixel 4a", "SDK 33", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_4_xl", "Google Pixel 4 XL", "Google", "Pixel 4 XL", "SDK 33", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_4", "Google Pixel 4", "Google", "Pixel 4", "SDK 33", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_3a_xl", "Google Pixel 3a XL", "Google", "Pixel 3a XL", "SDK 32", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_3a", "Google Pixel 3a", "Google", "Pixel 3a", "SDK 32", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_3_xl", "Google Pixel 3 XL", "Google", "Pixel 3 XL", "SDK 31", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_3", "Google Pixel 3", "Google", "Pixel 3", "SDK 31", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_2_xl", "Google Pixel 2 XL", "Google", "Pixel 2 XL", "SDK 30", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_2", "Google Pixel 2", "Google", "Pixel 2", "SDK 30", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_xl", "Google Pixel XL", "Google", "Pixel XL", "SDK 29", "Google Pixel", false));
        builtInPresets.add(new DeviceSpoofPreset("pixel_1", "Google Pixel", "Google", "Pixel", "SDK 29", "Google Pixel", false));

        // 3. Nothing Lineup (Реальные модели: 4b, 4a Pro, 4a, 3, 3a Pro, 3a Plus, 3a, 3a Lite, 2a Plus, 2a, 2, 1, CMF)
        builtInPresets.add(new DeviceSpoofPreset("nothing_phone_4b", "Nothing Phone (4b)", "Nothing", "Phone (4b)", "SDK 36", "Nothing", false));
        builtInPresets.add(new DeviceSpoofPreset("nothing_phone_4a_pro", "Nothing Phone (4a Pro)", "Nothing", "Phone (4a Pro)", "SDK 36", "Nothing", false));
        builtInPresets.add(new DeviceSpoofPreset("nothing_phone_4a", "Nothing Phone (4a)", "Nothing", "Phone (4a)", "SDK 36", "Nothing", false));
        builtInPresets.add(new DeviceSpoofPreset("nothing_phone_3", "Nothing Phone (3)", "Nothing", "Phone (3)", "SDK 35", "Nothing", false));
        builtInPresets.add(new DeviceSpoofPreset("nothing_phone_3a_pro", "Nothing Phone (3a Pro)", "Nothing", "Phone (3a Pro)", "SDK 35", "Nothing", false));
        builtInPresets.add(new DeviceSpoofPreset("nothing_phone_3a_plus", "Nothing Phone (3a) Plus", "Nothing", "Phone (3a) Plus", "SDK 35", "Nothing", false));
        builtInPresets.add(new DeviceSpoofPreset("nothing_phone_3a", "Nothing Phone (3a)", "Nothing", "Phone (3a)", "SDK 35", "Nothing", false));
        builtInPresets.add(new DeviceSpoofPreset("nothing_phone_3a_lite", "Nothing Phone (3a) Lite", "Nothing", "Phone (3a) Lite", "SDK 35", "Nothing", false));
        builtInPresets.add(new DeviceSpoofPreset("nothing_phone_2a_plus", "Nothing Phone (2a) Plus", "Nothing", "Phone (2a) Plus", "SDK 34", "Nothing", false));
        builtInPresets.add(new DeviceSpoofPreset("nothing_phone_2a", "Nothing Phone (2a)", "Nothing", "Phone (2a)", "SDK 34", "Nothing", false));
        builtInPresets.add(new DeviceSpoofPreset("nothing_phone_2", "Nothing Phone (2)", "Nothing", "Phone (2)", "SDK 34", "Nothing", false));
        builtInPresets.add(new DeviceSpoofPreset("nothing_phone_1", "Nothing Phone (1)", "Nothing", "Phone (1)", "SDK 34", "Nothing", false));
        builtInPresets.add(new DeviceSpoofPreset("nothing_cmf_phone_2_pro", "Nothing CMF Phone 2 Pro", "Nothing", "CMF Phone 2 Pro", "SDK 35", "Nothing", false));
        builtInPresets.add(new DeviceSpoofPreset("nothing_cmf_phone_1", "Nothing CMF Phone 1", "Nothing", "CMF Phone 1", "SDK 34", "Nothing", false));
    }

    private void loadCustomPresetsLocked() {
        customPresets.clear();
        SharedPreferences prefs = getPreferences();
        if (prefs == null) {
            return;
        }
        customPresetsLoaded = true;
        String jsonStr = prefs.getString(KEY_CUSTOM_PRESETS, null);
        if (TextUtils.isEmpty(jsonStr)) {
            return;
        }
        try {
            JSONArray array = new JSONArray(jsonStr);
            int limit = Math.min(array.length(), MAX_CUSTOM_PRESETS);
            for (int i = 0; i < limit; i++) {
                JSONObject obj = array.optJSONObject(i);
                DeviceSpoofPreset preset = DeviceSpoofPreset.fromJson(obj);
                if (preset == null) {
                    continue;
                }
                preset.id = sanitizeField(preset.id, MAX_FIELD_LENGTH);
                preset.title = sanitizeField(preset.title, MAX_TITLE_LENGTH);
                preset.manufacturer = sanitizeField(preset.manufacturer, MAX_FIELD_LENGTH);
                preset.model = sanitizeField(preset.model, MAX_FIELD_LENGTH);
                preset.systemVersion = sanitizeField(preset.systemVersion, MAX_FIELD_LENGTH);
                if (TextUtils.isEmpty(preset.id) || TextUtils.isEmpty(preset.model)) {
                    continue;
                }
                if (TextUtils.isEmpty(preset.title)) {
                    preset.title = preset.getFormattedDeviceModel();
                }
                if (TextUtils.isEmpty(preset.systemVersion)) {
                    preset.systemVersion = defaultSystemVersion();
                }
                preset.group = "Custom";
                preset.isCustom = true;
                customPresets.add(preset);
            }
        } catch (JSONException ignore) {
        }
    }

    private void saveCustomPresetsLocked() {
        SharedPreferences prefs = getPreferences();
        if (prefs == null) {
            return;
        }
        JSONArray array = new JSONArray();
        for (DeviceSpoofPreset preset : customPresets) {
            array.put(preset.toJson());
        }
        prefs.edit().putString(KEY_CUSTOM_PRESETS, array.toString()).apply();
    }

    public boolean isSpoofingEnabled() {
        SharedPreferences prefs = getPreferences();
        if (prefs == null) {
            return false;
        }
        return prefs.getBoolean(KEY_ENABLED, false);
    }

    public void setSpoofingEnabled(boolean enabled) {
        SharedPreferences prefs = getPreferences();
        if (prefs != null) {
            prefs.edit().putBoolean(KEY_ENABLED, enabled).apply();
        }
        applyToAllConnections();
    }

    public String getSelectedPresetId() {
        SharedPreferences prefs = getPreferences();
        if (prefs == null) {
            return PRESET_MOLTENSTAR;
        }
        String id = prefs.getString(KEY_SELECTED_ID, PRESET_MOLTENSTAR);
        return TextUtils.isEmpty(id) ? PRESET_MOLTENSTAR : id;
    }

    public void setSelectedPresetId(String id) {
        String cleanId = sanitizeField(id, MAX_FIELD_LENGTH);
        if (TextUtils.isEmpty(cleanId)) {
            cleanId = PRESET_MOLTENSTAR;
        }
        SharedPreferences prefs = getPreferences();
        if (prefs != null) {
            prefs.edit().putString(KEY_SELECTED_ID, cleanId).apply();
        }
        applyToAllConnections();
    }

    public void selectPresetAndEnable(String id) {
        String cleanId = sanitizeField(id, MAX_FIELD_LENGTH);
        if (TextUtils.isEmpty(cleanId)) {
            cleanId = PRESET_MOLTENSTAR;
        }
        SharedPreferences prefs = getPreferences();
        if (prefs != null) {
            prefs.edit()
                    .putString(KEY_SELECTED_ID, cleanId)
                    .putBoolean(KEY_ENABLED, true)
                    .apply();
        }
        applyToAllConnections();
    }

    public DeviceSpoofPreset getActivePreset() {
        String activeId = getSelectedPresetId();
        synchronized (lock) {
            if (!customPresetsLoaded) {
                loadCustomPresetsLocked();
            }
            for (DeviceSpoofPreset p : customPresets) {
                if (activeId.equals(p.id)) {
                    return p;
                }
            }
            for (DeviceSpoofPreset p : builtInPresets) {
                if (activeId.equals(p.id)) {
                    return p;
                }
            }
            return !builtInPresets.isEmpty() ? builtInPresets.get(0) : null;
        }
    }

    public DeviceSpoofPreset getCurrentPreset() {
        return getActivePreset();
    }

    public List<DeviceSpoofPreset> getBuiltInPresets() {
        synchronized (lock) {
            if (builtInPresets.isEmpty()) {
                initBuiltInPresetsLocked();
            }
            return Collections.unmodifiableList(new ArrayList<>(builtInPresets));
        }
    }

    public List<DeviceSpoofPreset> getCustomPresets() {
        synchronized (lock) {
            if (!customPresetsLoaded) {
                loadCustomPresetsLocked();
            }
            return Collections.unmodifiableList(new ArrayList<>(customPresets));
        }
    }

    public List<DeviceSpoofPreset> getAllPresets() {
        synchronized (lock) {
            if (builtInPresets.isEmpty()) {
                initBuiltInPresetsLocked();
            }
            if (!customPresetsLoaded) {
                loadCustomPresetsLocked();
            }
            List<DeviceSpoofPreset> all = new ArrayList<>(builtInPresets.size() + customPresets.size());
            all.addAll(builtInPresets);
            all.addAll(customPresets);
            return all;
        }
    }

    public DeviceSpoofPreset addCustomPreset(String title, String manufacturer, String model, String systemVersion) {
        String cleanModel = sanitizeField(model, MAX_FIELD_LENGTH);
        if (TextUtils.isEmpty(cleanModel)) {
            return null;
        }
        String cleanManufacturer = sanitizeField(manufacturer, MAX_FIELD_LENGTH);
        String cleanTitle = sanitizeField(title, MAX_TITLE_LENGTH);
        if (TextUtils.isEmpty(cleanTitle)) {
            cleanTitle = (!cleanManufacturer.isEmpty() ? cleanManufacturer + " " : "") + cleanModel;
        }
        String cleanSdk = sanitizeField(systemVersion, MAX_FIELD_LENGTH);
        if (TextUtils.isEmpty(cleanSdk)) {
            cleanSdk = defaultSystemVersion();
        }
        String id = "custom_" + UUID.randomUUID().toString().substring(0, 8);
        DeviceSpoofPreset preset = new DeviceSpoofPreset(id, cleanTitle, cleanManufacturer, cleanModel, cleanSdk, "Custom", true);
        synchronized (lock) {
            if (!customPresetsLoaded) {
                loadCustomPresetsLocked();
            }
            if (customPresets.size() >= MAX_CUSTOM_PRESETS) {
                return null;
            }
            customPresets.add(preset);
            saveCustomPresetsLocked();
        }
        return preset;
    }

    public boolean updateCustomPreset(String id, String title, String manufacturer, String model, String systemVersion) {
        if (TextUtils.isEmpty(id)) {
            return false;
        }
        String cleanModel = sanitizeField(model, MAX_FIELD_LENGTH);
        if (TextUtils.isEmpty(cleanModel)) {
            return false;
        }
        String cleanManufacturer = sanitizeField(manufacturer, MAX_FIELD_LENGTH);
        String cleanTitle = sanitizeField(title, MAX_TITLE_LENGTH);
        String cleanSdk = sanitizeField(systemVersion, MAX_FIELD_LENGTH);

        boolean updated = false;
        synchronized (lock) {
            if (!customPresetsLoaded) {
                loadCustomPresetsLocked();
            }
            for (DeviceSpoofPreset preset : customPresets) {
                if (id.equals(preset.id)) {
                    preset.title = !cleanTitle.isEmpty() ? cleanTitle : ((!cleanManufacturer.isEmpty() ? cleanManufacturer + " " : "") + cleanModel);
                    preset.manufacturer = cleanManufacturer;
                    preset.model = cleanModel;
                    preset.systemVersion = !cleanSdk.isEmpty() ? cleanSdk : defaultSystemVersion();
                    saveCustomPresetsLocked();
                    updated = true;
                    break;
                }
            }
        }
        if (updated && id.equals(getSelectedPresetId())) {
            applyToAllConnections();
        }
        return updated;
    }

    public boolean deleteCustomPreset(String id) {
        if (TextUtils.isEmpty(id)) {
            return false;
        }
        boolean removed = false;
        synchronized (lock) {
            if (!customPresetsLoaded) {
                loadCustomPresetsLocked();
            }
            for (int i = 0; i < customPresets.size(); i++) {
                if (id.equals(customPresets.get(i).id)) {
                    customPresets.remove(i);
                    saveCustomPresetsLocked();
                    removed = true;
                    break;
                }
            }
        }
        if (removed && id.equals(getSelectedPresetId())) {
            setSelectedPresetId(PRESET_MOLTENSTAR);
        }
        return removed;
    }

    /**
     * Returns the device model string to be sent to MTProto servers in TL_initConnection.
     * When spoofing is disabled, returns actual hardware values (Build.MANUFACTURER + " " + Build.MODEL).
     */
    public String getDeviceModel() {
        if (!isSpoofingEnabled()) {
            return defaultHardwareModel();
        }
        DeviceSpoofPreset preset = getActivePreset();
        if (preset != null) {
            String formatted = sanitizeField(preset.getFormattedDeviceModel(), MAX_FIELD_LENGTH);
            if (!formatted.isEmpty()) {
                return formatted;
            }
        }
        return defaultHardwareModel();
    }

    /**
     * Returns the system version string to be sent to MTProto servers.
     * When spoofing is disabled, returns "SDK " + Build.VERSION.SDK_INT.
     */
    public String getSystemVersion() {
        if (!isSpoofingEnabled()) {
            return defaultSystemVersion();
        }
        DeviceSpoofPreset preset = getActivePreset();
        if (preset != null) {
            String ver = sanitizeField(preset.systemVersion, MAX_FIELD_LENGTH);
            if (!ver.isEmpty()) {
                return ver;
            }
        }
        return defaultSystemVersion();
    }

    /**
     * Returns the manufacturer string (if needed for diagnostics/logs).
     */
    public String getManufacturer() {
        if (!isSpoofingEnabled()) {
            String mfr = sanitizeField(Build.MANUFACTURER, MAX_FIELD_LENGTH);
            return !mfr.isEmpty() ? mfr : "Android";
        }
        DeviceSpoofPreset preset = getActivePreset();
        if (preset != null) {
            String mfr = sanitizeField(preset.manufacturer, MAX_FIELD_LENGTH);
            if (!mfr.isEmpty()) {
                return mfr;
            }
        }
        String mfr = sanitizeField(Build.MANUFACTURER, MAX_FIELD_LENGTH);
        return !mfr.isEmpty() ? mfr : "Android";
    }

    /**
     * Debounces and propagates updated device spoofing parameters to all active MTProto
     * ConnectionsManager instances on a serialized background queue.
     */
    public void applyToAllConnections() {
        if (ApplicationLoader.applicationContext == null || !NativeLoader.loaded()) {
            return;
        }
        if (Utilities.stageQueue != null) {
            Utilities.stageQueue.cancelRunnable(applyConnectionsRunnable);
            Utilities.stageQueue.postRunnable(applyConnectionsRunnable, RECONNECT_DEBOUNCE_MS);
        }
    }

    private void applyToAllConnectionsInternal() {
        if (ApplicationLoader.applicationContext == null || !NativeLoader.loaded()) {
            return;
        }
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            try {
                UserConfig userConfig = UserConfig.getInstance(a);
                if (userConfig == null || !userConfig.isClientActivated()) {
                    continue;
                }
                ConnectionsManager cm = ConnectionsManager.getInstance(a);
                if (cm != null) {
                    cm.updateDeviceModel();
                }
            } catch (Throwable t) {
                FileLog.e("DeviceSpoofManager: failed to update account " + a, t);
            }
        }
    }
}

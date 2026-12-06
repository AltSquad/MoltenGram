package app.exteraless.spoof;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/**
 * Data model for a device spoofing preset.
 */
public class DeviceSpoofPreset {
    public String id;
    public String title;
    public String manufacturer;
    public String model;
    public String systemVersion;
    public String group;
    public boolean isCustom;

    public DeviceSpoofPreset() {
    }

    public DeviceSpoofPreset(String id, String title, String manufacturer, String model, String systemVersion, String group, boolean isCustom) {
        this.id = id;
        this.title = title;
        this.manufacturer = manufacturer;
        this.model = model;
        this.systemVersion = systemVersion;
        this.group = group;
        this.isCustom = isCustom;
    }

    public String getFormattedDeviceModel() {
        String cleanModel = model != null ? model.trim() : "";
        String cleanManufacturer = manufacturer != null ? manufacturer.trim() : "";
        if (cleanModel.isEmpty()) {
            return !cleanManufacturer.isEmpty() ? cleanManufacturer : "Android unknown";
        }
        if (!cleanManufacturer.isEmpty()) {
            if (cleanModel.toLowerCase(Locale.ROOT).startsWith(cleanManufacturer.toLowerCase(Locale.ROOT))) {
                return cleanModel;
            }
            return cleanManufacturer + " " + cleanModel;
        }
        return cleanModel;
    }

    public JSONObject toJson() {
        JSONObject json = new JSONObject();
        try {
            json.put("id", id != null ? id : "");
            json.put("title", title != null ? title : "");
            json.put("manufacturer", manufacturer != null ? manufacturer : "");
            json.put("model", model != null ? model : "");
            json.put("systemVersion", systemVersion != null ? systemVersion : "");
            json.put("group", group != null ? group : "Custom");
            json.put("isCustom", isCustom);
        } catch (JSONException ignore) {
        }
        return json;
    }

    public static DeviceSpoofPreset fromJson(JSONObject json) {
        if (json == null) {
            return null;
        }
        DeviceSpoofPreset preset = new DeviceSpoofPreset();
        preset.id = json.optString("id", "").trim();
        preset.title = json.optString("title", "").trim();
        preset.manufacturer = json.optString("manufacturer", "").trim();
        preset.model = json.optString("model", "").trim();
        preset.systemVersion = json.optString("systemVersion", "SDK 35").trim();
        preset.group = json.optString("group", "Custom").trim();
        preset.isCustom = json.optBoolean("isCustom", true);
        return preset;
    }
}

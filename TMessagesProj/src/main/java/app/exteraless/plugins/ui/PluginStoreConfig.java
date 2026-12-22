package app.exteraless.plugins.ui;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;

import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class PluginStoreConfig {

    public static final int SORT_DATE_DESC = 0;
    public static final int SORT_DATE_ASC = 1;
    public static final int SORT_NAME_ASC = 2;
    public static final int SORT_NAME_DESC = 3;
    public static final int SORT_SIZE_DESC = 4;

    public static final int DEFAULT_PAGE_SIZE = 10;
    public static final int MIN_PAGE_SIZE = 1;
    public static final int MAX_PAGE_SIZE = 100;

    public static final int MAX_REPO_URL_LENGTH = 2048;
    public static final int MAX_REPO_JSON_BYTES = 4 * 1024 * 1024;
    private static final String PREF_JSON_REPOS = "json_repo_urls";

    public static final List<String> DEFAULT_CHANNELS = Collections.unmodifiableList(Arrays.asList(
            "2349438816",
            "3490813925",
            "2329949330",
            "2443058177",
            "2467705421",
            "2475313399",
            "2521243181",
            "2554450010",
            "2618027830",
            "2672610568",
            "2782987927",
            "2813564336"
    ));

    public static final java.util.Map<String, String> KNOWN_CHANNEL_USERNAMES;
    public static final java.util.Map<String, String> KNOWN_CHANNEL_NAMES;
    static {
        java.util.Map<String, String> uMap = new java.util.HashMap<>();
        uMap.put("2349438816", "mishabotov");
        uMap.put("3490813925", "anivPlugins");
        uMap.put("2329949330", "ytilities");
        uMap.put("2443058177", "PESSDES_Plugins");
        uMap.put("2467705421", "CactusPlugins");
        uMap.put("2475313399", "shikaatuxplugins");
        uMap.put("2521243181", "zwyPlugins");
        uMap.put("2554450010", "TheDotted");
        uMap.put("2618027830", "bleizixPlugins");
        uMap.put("2672610568", "meeownnews");
        uMap.put("2782987927", "swagnonher");
        uMap.put("2813564336", "RnPlugins");
        KNOWN_CHANNEL_USERNAMES = Collections.unmodifiableMap(uMap);

        java.util.Map<String, String> tMap = new java.util.HashMap<>();
        tMap.put("2349438816", "ми ха ил котики и плагины");
        tMap.put("3490813925", "aniv Plugins");
        tMap.put("2329949330", "Ytilities");
        tMap.put("2443058177", "PESSDES Plugins");
        tMap.put("2467705421", "Колючие дополнения!");
        tMap.put("2475313399", "ШИШКИНЫ ЗАМЫСЛЫ");
        tMap.put("2521243181", "zwyPlugins");
        tMap.put("2554450010", "Dotted");
        tMap.put("2618027830", "bleizix's plugins");
        tMap.put("2672610568", "мяуньюс. / новости и плагины");
        tMap.put("2782987927", "SWAGA");
        tMap.put("2813564336", "RnDev");
        KNOWN_CHANNEL_NAMES = Collections.unmodifiableMap(tMap);
    }

    public static String getKnownUsernameForId(long id) {
        return KNOWN_CHANNEL_USERNAMES.get(String.valueOf(id));
    }

    public static String getKnownTitleForId(long id) {
        return KNOWN_CHANNEL_NAMES.get(String.valueOf(id));
    }

    public void saveChannelMeta(long id, String username, String title, long accessHash) {
        if (prefs == null || id == 0) return;
        SharedPreferences.Editor ed = prefs.edit();
        if (!TextUtils.isEmpty(username)) {
            String cleanUser = username.trim();
            if (cleanUser.startsWith("@")) cleanUser = cleanUser.substring(1);
            if (!cleanUser.isEmpty()) {
                ed.putString("ch_meta_user_" + id, cleanUser);
            }
        }
        if (!TextUtils.isEmpty(title)) {
            ed.putString("ch_meta_title_" + id, title.trim());
        }
        if (accessHash != 0L) {
            ed.putLong("ch_meta_hash_" + id, accessHash);
        }
        ed.apply();
    }

    public String getCachedUsernameForId(long id) {
        if (id == 0) return null;
        String known = KNOWN_CHANNEL_USERNAMES.get(String.valueOf(id));
        if (!TextUtils.isEmpty(known)) return known;
        if (prefs == null) return null;
        String saved = prefs.getString("ch_meta_user_" + id, null);
        return TextUtils.isEmpty(saved) ? null : saved;
    }

    public String getCachedTitleForId(long id) {
        if (id == 0) return null;
        String known = KNOWN_CHANNEL_NAMES.get(String.valueOf(id));
        if (!TextUtils.isEmpty(known)) return known;
        if (prefs == null) return null;
        String saved = prefs.getString("ch_meta_title_" + id, null);
        return TextUtils.isEmpty(saved) ? null : saved;
    }

    public long getCachedAccessHashForId(long id) {
        if (id == 0 || prefs == null) return 0L;
        return prefs.getLong("ch_meta_hash_" + id, 0L);
    }

    /**
     * Extracts a clean channel username or numeric ID from raw input, including
     * https://t.me/MoltenPluginRepo?c=channel, https://t.me/exteraPluginRepo?c=channel,
     * tg://resolve?domain=MoltenPluginRepo&c=channel, https://t.me/channel, @channel, or numeric ID.
     */
    public static String parseChannelInput(String rawInput) {
        if (TextUtils.isEmpty(rawInput)) return "";
        String clean = rawInput.trim();
        try {
            if (clean.contains("://") || clean.startsWith("t.me/")) {
                String normalized = clean.startsWith("t.me/") ? ("https://" + clean) : clean;
                android.net.Uri uri = android.net.Uri.parse(normalized);
                if (uri != null) {
                    String host = uri.getHost();
                    String path = uri.getPath();
                    if (host != null && (host.equalsIgnoreCase("t.me") || host.equalsIgnoreCase("telegram.me") || host.equalsIgnoreCase("telegram.dog"))) {
                        String seg = path != null ? path.replaceAll("^/+|/+$", "") : "";
                        if (seg.equalsIgnoreCase("MoltenPluginRepo") || seg.equalsIgnoreCase("exteraPluginRepo")) {
                            String cParam = uri.getQueryParameter("c");
                            if (!TextUtils.isEmpty(cParam)) {
                                clean = cParam.trim();
                            }
                        } else if (!seg.isEmpty() && !seg.contains("/")) {
                            clean = seg;
                        }
                    } else if ("tg".equalsIgnoreCase(uri.getScheme()) && "resolve".equalsIgnoreCase(host)) {
                        String domain = uri.getQueryParameter("domain");
                        String cParam = uri.getQueryParameter("c");
                        if (!TextUtils.isEmpty(domain)
                                && (domain.equalsIgnoreCase("MoltenPluginRepo") || domain.equalsIgnoreCase("exteraPluginRepo"))
                                && !TextUtils.isEmpty(cParam)) {
                            clean = cParam.trim();
                        } else if (!TextUtils.isEmpty(domain)) {
                            clean = domain.trim();
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        if (clean.startsWith("https://t.me/")) clean = clean.substring("https://t.me/".length());
        else if (clean.startsWith("http://t.me/")) clean = clean.substring("http://t.me/".length());
        else if (clean.startsWith("t.me/")) clean = clean.substring("t.me/".length());
        if (clean.startsWith("@")) clean = clean.substring(1);
        int qIdx = clean.indexOf('?');
        if (qIdx >= 0) clean = clean.substring(0, qIdx);
        int sIdx = clean.indexOf('/');
        if (sIdx >= 0) clean = clean.substring(0, sIdx);
        return clean.trim();
    }

    public static String buildRepoShareLink(String channelUsernameOrId) {
        String clean = parseChannelInput(channelUsernameOrId);
        if (TextUtils.isEmpty(clean)) return null;
        return "https://t.me/MoltenPluginRepo?c=" + clean;
    }

    public static String getKnownIdForUsername(String username) {
        if (TextUtils.isEmpty(username)) return null;
        String clean = username.trim();
        if (clean.startsWith("@")) clean = clean.substring(1);
        for (java.util.Map.Entry<String, String> entry : KNOWN_CHANNEL_USERNAMES.entrySet()) {
            if (entry.getValue().equalsIgnoreCase(clean)) {
                return entry.getKey();
            }
        }
        return null;
    }

    private static volatile PluginStoreConfig instance;
    private final SharedPreferences prefs;

    public static PluginStoreConfig getInstance() {
        if (instance == null) {
            synchronized (PluginStoreConfig.class) {
                if (instance == null) {
                    instance = new PluginStoreConfig();
                }
            }
        }
        return instance;
    }

    private PluginStoreConfig() {
        prefs = ApplicationLoader.applicationContext.getSharedPreferences("plugin_store_config", Context.MODE_PRIVATE);
        checkMigration();
    }

    private void checkMigration() {
        if (prefs == null) return;
        if (prefs.getInt("channels_schema_version", 0) < 3) {
            Set<String> custom = getStringSetSafe("custom_channels");
            Set<String> newCustom = new HashSet<>();
            if (custom != null) {
                for (String c : custom) {
                    if (TextUtils.isEmpty(c)) continue;
                    String clean = c.trim();
                    if (clean.startsWith("@")) clean = clean.substring(1);
                    String mappedId = getKnownIdForUsername(clean);
                    if (mappedId == null && clean.matches("\\d+")) {
                        newCustom.add(clean);
                    }
                }
            }
            prefs.edit()
                    .putInt("channels_schema_version", 3)
                    .putStringSet("custom_channels", newCustom)
                    .remove("removed_channels")
                    .apply();
        }
    }

    private Set<String> getStringSetSafe(String key) {
        try {
            return prefs.getStringSet(key, null);
        } catch (ClassCastException e) {
            // Was previously saved as a plain String (e.g. from backup restore bug) — clear and migrate
            org.telegram.messenger.FileLog.e("PluginStoreConfig: key '" + key + "' was String, clearing", e);
            prefs.edit().remove(key).apply();
            return null;
        }
    }

    private Set<String> getStringSafeFallback(String key) {
        Set<String> val = getStringSetSafe(key);
        return val != null ? val : new HashSet<>();
    }

    public List<String> getSourceChannels() {
        Set<String> custom = getStringSetSafe("custom_channels");
        Set<String> removed = getStringSetSafe("removed_channels");
        if (removed == null) removed = Collections.emptySet();

        List<String> result = new ArrayList<>();
        for (String c : DEFAULT_CHANNELS) {
            if (!removed.contains(c.toLowerCase(Locale.ROOT))) {
                result.add(c);
            }
        }
        if (custom != null) {
            for (String c : custom) {
                if (!result.contains(c) && !removed.contains(c.toLowerCase(Locale.ROOT))) {
                    result.add(c);
                }
            }
        }
        return result;
    }

    public boolean addSourceChannel(String rawUsername) {
        if (TextUtils.isEmpty(rawUsername)) return false;
        String clean = parseChannelInput(rawUsername);
        if (clean.isEmpty() || clean.contains("/") || clean.contains("?")) return false;

        String mappedId = getKnownIdForUsername(clean);
        if (mappedId != null) {
            clean = mappedId;
        }

        Set<String> custom = new HashSet<>(getStringSafeFallback("custom_channels"));
        custom.add(clean);
        prefs.edit().putStringSet("custom_channels", custom).apply();

        // Also remove from removed set if it was previously removed
        Set<String> removed = getStringSetSafe("removed_channels");
        if (removed != null) {
            String lower = clean.toLowerCase(Locale.ROOT);
            if (removed.contains(lower) || (mappedId != null && removed.contains(mappedId.toLowerCase(Locale.ROOT)))) {
                Set<String> newRemoved = new HashSet<>(removed);
                newRemoved.remove(lower);
                if (mappedId != null) newRemoved.remove(mappedId.toLowerCase(Locale.ROOT));
                prefs.edit().putStringSet("removed_channels", newRemoved).apply();
            }
        }
        return true;
    }

    public void removeSourceChannel(String channel) {
        if (TextUtils.isEmpty(channel)) return;
        String clean = channel.trim();
        if (clean.startsWith("@")) clean = clean.substring(1);
        String mappedId = getKnownIdForUsername(clean);

        Set<String> custom = getStringSetSafe("custom_channels");
        if (custom != null && (custom.contains(clean) || (mappedId != null && custom.contains(mappedId)))) {
            Set<String> newCustom = new HashSet<>(custom);
            newCustom.remove(clean);
            if (mappedId != null) newCustom.remove(mappedId);
            prefs.edit().putStringSet("custom_channels", newCustom).apply();
        }

        Set<String> removed = new HashSet<>(getStringSafeFallback("removed_channels"));
        removed.add(clean.toLowerCase(Locale.ROOT));
        if (mappedId != null) removed.add(mappedId.toLowerCase(Locale.ROOT));
        prefs.edit().putStringSet("removed_channels", removed).apply();
    }

    public boolean isCustomChannel(String channel) {
        if (TextUtils.isEmpty(channel)) return false;
        String clean = channel.trim();
        if (clean.startsWith("@")) clean = clean.substring(1);
        String mappedId = getKnownIdForUsername(clean);
        for (String def : DEFAULT_CHANNELS) {
            if (def.equalsIgnoreCase(clean) || (mappedId != null && def.equalsIgnoreCase(mappedId))) return false;
        }
        return true;
    }

    public int getSortMode() {
        return prefs.getInt("sort_mode", SORT_DATE_DESC);
    }

    public void setSortMode(int mode) {
        prefs.edit().putInt("sort_mode", mode).apply();
    }

    public boolean isDeepSearchEnabled() {
        return prefs.getBoolean("deep_search", true);
    }

    public void setDeepSearchEnabled(boolean enabled) {
        prefs.edit().putBoolean("deep_search", enabled).apply();
    }

    public boolean isHideOldVersionsEnabled() {
        return prefs.getBoolean("hide_old_versions", true);
    }

    public void setHideOldVersionsEnabled(boolean enabled) {
        prefs.edit().putBoolean("hide_old_versions", enabled).apply();
    }

    public boolean isAutoUpdateEnabled() {
        return prefs.getBoolean("auto_update_plugins", true);
    }

    public void setAutoUpdateEnabled(boolean enabled) {
        prefs.edit().putBoolean("auto_update_plugins", enabled).apply();
    }

    public boolean isShowClosedSourceEnabled() {
        return prefs.getBoolean("show_closed_source", false);
    }

    public void setShowClosedSourceEnabled(boolean enabled) {
        prefs.edit().putBoolean("show_closed_source", enabled).apply();
    }

    public int getPageSize() {
        int size = prefs.getInt("page_size", DEFAULT_PAGE_SIZE);
        if (size < MIN_PAGE_SIZE) {
            return MIN_PAGE_SIZE;
        }
        if (size > MAX_PAGE_SIZE) {
            return MAX_PAGE_SIZE;
        }
        return size;
    }

    public void setPageSize(int size) {
        if (size < MIN_PAGE_SIZE) {
            size = MIN_PAGE_SIZE;
        } else if (size > MAX_PAGE_SIZE) {
            size = MAX_PAGE_SIZE;
        }
        prefs.edit().putInt("page_size", size).apply();
    }

    public void clearCache() {
        try {
            File cache = new File(ApplicationLoader.applicationContext.getCacheDir(), "packit_plugins_cache.json");
            if (cache.exists()) {
                cache.delete();
            }
        } catch (Exception ignored) {}
    }

    // ---------- HTTPS JSON plugin repository catalog ----------

    public static final class JsonRepoEntry {
        public final String path;
        public final String id;
        public final String version;
        public final String category;
        public final String sha256;

        public JsonRepoEntry(String path, String id, String version, String category, String sha256) {
            this.path = path;
            this.id = id;
            this.version = version;
            this.category = category;
            this.sha256 = sha256;
        }
    }

    public static final class JsonRepoCatalog {
        public final String name;
        public final List<JsonRepoEntry> plugins;

        public JsonRepoCatalog(String name, List<JsonRepoEntry> plugins) {
            this.name = name;
            this.plugins = plugins == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(plugins));
        }
    }

    public static boolean isValidJsonRepoUrl(String rawUrl) {
        return normalizeJsonRepoUrl(rawUrl) != null;
    }

    public static String normalizeJsonRepoUrl(String rawUrl) {
        if (TextUtils.isEmpty(rawUrl)) {
            return null;
        }
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_REPO_URL_LENGTH) {
            return null;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c <= 0x20 || c == 0x7F) {
                return null;
            }
        }
        try {
            URI uri = new URI(trimmed);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || !"https".equalsIgnoreCase(scheme)) {
                return null;
            }
            if (TextUtils.isEmpty(host)) {
                return null;
            }
            if (!TextUtils.isEmpty(uri.getRawUserInfo())) {
                return null;
            }
            return trimmed;
        } catch (Exception e) {
            return null;
        }
    }

    public List<String> getJsonRepoUrls() {
        Set<String> saved = getStringSetSafe(PREF_JSON_REPOS);
        if (saved == null || saved.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> urls = new ArrayList<>();
        for (String url : saved) {
            String normalized = normalizeJsonRepoUrl(url);
            if (normalized != null && !urls.contains(normalized)) {
                urls.add(normalized);
            }
        }
        Collections.sort(urls);
        return urls;
    }

    public boolean addJsonRepoUrl(String rawUrl) {
        String normalized = normalizeJsonRepoUrl(rawUrl);
        if (normalized == null || prefs == null) {
            return false;
        }
        Set<String> updated = new HashSet<>(getStringSafeFallback(PREF_JSON_REPOS));
        updated.add(normalized);
        prefs.edit().putStringSet(PREF_JSON_REPOS, updated).apply();
        return true;
    }

    public boolean removeJsonRepoUrl(String rawUrl) {
        if (TextUtils.isEmpty(rawUrl) || prefs == null) {
            return false;
        }
        Set<String> existing = getStringSetSafe(PREF_JSON_REPOS);
        if (existing == null || existing.isEmpty()) {
            return false;
        }
        String trimmed = rawUrl.trim();
        String normalized = normalizeJsonRepoUrl(trimmed);
        Set<String> updated = new HashSet<>(existing);
        boolean removed = updated.remove(trimmed);
        if (normalized != null) {
            removed = updated.remove(normalized) || removed;
        }
        if (removed) {
            prefs.edit().putStringSet(PREF_JSON_REPOS, updated).apply();
        }
        return removed;
    }

    public void clearJsonRepoUrls() {
        if (prefs == null) {
            return;
        }
        prefs.edit().remove(PREF_JSON_REPOS).apply();
    }

    public static JsonRepoCatalog parseJsonRepoCatalog(byte[] jsonBytes) {
        if (jsonBytes == null) {
            throw new IllegalArgumentException("repository JSON is null");
        }
        if (jsonBytes.length > MAX_REPO_JSON_BYTES) {
            throw new IllegalArgumentException("repository JSON exceeds " + MAX_REPO_JSON_BYTES + " bytes");
        }
        return parseJsonRepoCatalog(new String(jsonBytes, StandardCharsets.UTF_8));
    }

    public static JsonRepoCatalog parseJsonRepoCatalog(String json) {
        if (json == null) {
            throw new IllegalArgumentException("repository JSON is null");
        }
        if (json.getBytes(StandardCharsets.UTF_8).length > MAX_REPO_JSON_BYTES) {
            throw new IllegalArgumentException("repository JSON exceeds " + MAX_REPO_JSON_BYTES + " bytes");
        }
        try {
            JSONObject root = new JSONObject(json);
            String name = optNullableString(root, "name");
            JSONArray array = root.optJSONArray("plugins");
            if (array == null) {
                throw new IllegalArgumentException("repository JSON is missing plugins array");
            }
            List<JsonRepoEntry> entries = new ArrayList<>(array.length());
            for (int i = 0; i < array.length(); i++) {
                JSONObject item = array.optJSONObject(i);
                if (item == null) {
                    continue;
                }
                String path = optNullableString(item, "path");
                if (!isSafeEntryPath(path)) {
                    continue;
                }
                entries.add(new JsonRepoEntry(
                        path,
                        optNullableString(item, "id"),
                        optNullableString(item, "version"),
                        optNullableString(item, "category"),
                        normalizeSha256(optNullableString(item, "sha256"))
                ));
            }
            return new JsonRepoCatalog(name, entries);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("invalid repository JSON: " + e.getMessage(), e);
        }
    }

    public static String resolveJsonRepoEntryUrl(String repoUrl, String entryPath) {
        if (!isSafeEntryPath(entryPath)) {
            return null;
        }
        if (entryPath.regionMatches(true, 0, "https://", 0, 8)) {
            return normalizeJsonRepoUrl(entryPath);
        }
        String normalizedRepo = normalizeJsonRepoUrl(repoUrl);
        if (normalizedRepo == null) {
            return null;
        }
        try {
            URI base = new URI(normalizedRepo);
            URI resolved = base.resolve(entryPath);
            return normalizeJsonRepoUrl(resolved.toString());
        } catch (Exception e) {
            return null;
        }
    }

    private static String optNullableString(JSONObject obj, String key) {
        if (obj == null || key == null || obj.isNull(key)) {
            return null;
        }
        String value = obj.optString(key, null);
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static boolean isSafeEntryPath(String path) {
        if (TextUtils.isEmpty(path)) {
            return false;
        }
        if (path.length() > MAX_REPO_URL_LENGTH) {
            return false;
        }
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                return false;
            }
        }
        if (path.contains("://")) {
            return normalizeJsonRepoUrl(path) != null;
        }
        if (path.startsWith("/") || path.startsWith("\\")) {
            return false;
        }
        String[] segments = path.split("[/\\\\]");
        for (String seg : segments) {
            if ("..".equals(seg)) {
                return false;
            }
        }
        return true;
    }

    private static String normalizeSha256(String value) {
        if (TextUtils.isEmpty(value)) {
            return null;
        }
        String lower = value.trim().toLowerCase(Locale.ROOT);
        if (lower.length() != 64) {
            return null;
        }
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
            if (!hex) {
                return null;
            }
        }
        return lower;
    }
}

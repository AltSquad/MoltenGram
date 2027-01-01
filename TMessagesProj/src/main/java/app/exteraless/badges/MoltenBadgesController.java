package app.exteraless.badges;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.util.LongSparseArray;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.TypefaceSpan;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import app.exteraless.general.GeneralConfig;

/**
 * Transparent, open-registry badge controller for MoltenGram.
 *
 * Fetches {@code badges.json} from the public GitHub repository
 * {@code AltSquad/MoltenGram-Badges} (via jsDelivr CDN with raw.githubusercontent.com fallback),
 * caches both the registry JSON (with ETag) and resolved custom emoji document IDs from the
 * official {@code t.me/addemoji/MoltenGram} sticker set, and provides O(1) lookups with zero
 * reflection overhead.
 */
public final class MoltenBadgesController {

    public static final String REGISTRY_HTML_URL = "https://github.com/AltSquad/MoltenGram-Badges/blob/main/badges.json";
    public static final String DEFAULT_PACK_SHORT_NAME = "MoltenGram";

    private static final String[] REGISTRY_URLS = new String[]{
            "https://raw.githubusercontent.com/AltSquad/MoltenGram-Badges/main/badges.json",
            "https://cdn.jsdelivr.net/gh/AltSquad/MoltenGram-Badges@main/badges.json"
    };

    public static final int DISPLAY_MODE_AFTER_NAME = 0;   // emoji_status (exteraGram style)
    public static final int DISPLAY_MODE_BEFORE_NAME = 1;  // bot_verification_icon
    public static final int DISPLAY_MODE_BOTH = 2;         // both positions

    private static final String PREFS_NAME = "molten_badges_registry_v1";
    private static final String KEY_JSON = "badges_json";
    private static final String KEY_ETAG = "badges_etag";
    private static final String KEY_LAST_SYNC_MS = "badges_last_sync_ms";
    private static final String KEY_PACK_DOCS = "pack_doc_ids";
    private static final String KEY_PACK_NAME = "pack_name";

    private static final long SYNC_INTERVAL_MS = 2L * 60L * 1000L;
    private static final int HTTP_TIMEOUT_MS = 12_000;

    private static final int UPDATE_MASK_BADGE_REFRESH =
            MessagesController.UPDATE_MASK_NAME
                    | MessagesController.UPDATE_MASK_STATUS
                    | MessagesController.UPDATE_MASK_EMOJI_STATUS;

    private static final String KEY_CUSTOM_PACK_PREFIX = "custom_pack_docs_";

    public static final class BadgeInfo {
        public final long entityId;
        public final String entityType;
        public final String role;
        public final int packIndex;
        public final long explicitDocumentId;
        public final String text;
        public final int number;
        public final String customPack;

        public BadgeInfo(long entityId, String entityType, String role, int packIndex,
                         long explicitDocumentId, String text, int number) {
            this(entityId, entityType, role, packIndex, explicitDocumentId, text, number, null);
        }

        public BadgeInfo(long entityId, String entityType, String role, int packIndex,
                         long explicitDocumentId, String text, int number, String customPack) {
            this.entityId = entityId;
            this.entityType = entityType;
            this.role = role;
            this.packIndex = packIndex;
            this.explicitDocumentId = explicitDocumentId;
            this.text = text;
            this.number = number;
            this.customPack = customPack;
        }
    }

    private static final Object LOCK = new Object();
    private static volatile boolean initialized = false;
    private static final AtomicBoolean syncingRegistry = new AtomicBoolean(false);
    private static final AtomicBoolean resolvingPack = new AtomicBoolean(false);

    private static volatile LongSparseArray<BadgeInfo> badgesMap = new LongSparseArray<>();
    private static HashMap<String, Integer> roleToPackIndex = new HashMap<>();
    private static HashMap<String, Long> roleToDocumentId = new HashMap<>();
    private static HashMap<String, String> roleToPack = new HashMap<>();
    private static HashMap<String, String> roleToTitle = new HashMap<>();
    private static final HashMap<String, long[]> customPackDocuments = new HashMap<>();
    private static final HashSet<String> resolvingCustomPacks = new HashSet<>();
    private static volatile String packShortName = DEFAULT_PACK_SHORT_NAME;
    private static volatile long[] packDocumentIds = new long[0];
    private static volatile long lastSyncMs = 0L;

    static {
        roleToPackIndex.put("VERIFIED", 0);
        roleToPackIndex.put("OFFICIAL", 1);
        roleToPackIndex.put("DEVELOPER", 2);
        roleToPackIndex.put("DESIGNER", 3);
        roleToPackIndex.put("PLUGIN_DEV", 4);
        roleToPackIndex.put("SUPPORTER", 5);

        roleToTitle.put("VERIFIED", "Подтверждённый аккаунт MoltenGram");
        roleToTitle.put("OFFICIAL", "Официальный ресурс MoltenGram");
        roleToTitle.put("DEVELOPER", "Разработчик MoltenGram");
        roleToTitle.put("DESIGNER", "Дизайнер MoltenGram");
        roleToTitle.put("PLUGIN_DEV", "Разработчик плагинов MoltenGram");
        roleToTitle.put("SUPPORTER", "Поддерживает MoltenGram");
    }

    private MoltenBadgesController() {
    }

    public static boolean isEnabled() {
        GeneralConfig.init();
        return GeneralConfig.moltenBadgesEnabled.Bool();
    }

    public static int getDisplayMode() {
        GeneralConfig.init();
        int mode = GeneralConfig.moltenBadgesDisplayMode.Int();
        if (mode < DISPLAY_MODE_AFTER_NAME || mode > DISPLAY_MODE_BEFORE_NAME) {
            return DISPLAY_MODE_AFTER_NAME;
        }
        return mode;
    }

    public static void ensureInitialized() {
        if (initialized) {
            maybeScheduleSync(false);
            return;
        }
        synchronized (LOCK) {
            if (initialized) {
                return;
            }
            loadFromDiskLocked();
            initialized = true;
        }
        maybeScheduleSync(false);
        maybeResolveEmojiPack(false);
    }

    public static long normalizeEntityId(long rawId) {
        if (rawId == 0L) return 0L;
        if (rawId < 0L) {
            long abs = Math.abs(rawId);
            String s = Long.toString(abs);
            if (s.startsWith("100") && s.length() > 10) {
                try {
                    return Long.parseLong(s.substring(3));
                } catch (Exception ignored) {
                }
            }
            return abs;
        }
        return rawId;
    }

    public static BadgeInfo getBadge(long rawEntityId) {
        if (!isEnabled() || rawEntityId == 0L) {
            return null;
        }
        ensureInitialized();
        long id = normalizeEntityId(rawEntityId);
        return badgesMap.get(id);
    }

    public static long resolveDocumentId(BadgeInfo info) {
        if (info == null) return 0L;
        if (info.explicitDocumentId > 0L) {
            return info.explicitDocumentId;
        }
        String roleKey = !TextUtils.isEmpty(info.role) ? info.role.toUpperCase(Locale.US) : "";
        String targetPack = info.customPack;
        if (TextUtils.isEmpty(targetPack) && !TextUtils.isEmpty(roleKey)) {
            Long roleDoc = roleToDocumentId.get(roleKey);
            if (roleDoc != null && roleDoc > 0L && info.packIndex < 0) {
                return roleDoc;
            }
            targetPack = roleToPack.get(roleKey);
        }
        if (!TextUtils.isEmpty(targetPack)) {
            int idx = info.packIndex >= 0 ? info.packIndex : 0;
            long[] customDocs;
            synchronized (LOCK) {
                customDocs = customPackDocuments.get(targetPack);
            }
            if (customDocs != null && idx < customDocs.length && customDocs[idx] > 0L) {
                return customDocs[idx];
            }
            maybeResolveCustomPack(targetPack, false);
            return 0L;
        }
        int idx = info.packIndex;
        if (idx < 0 && !TextUtils.isEmpty(roleKey)) {
            Integer mapped = roleToPackIndex.get(roleKey);
            if (mapped != null) {
                idx = mapped;
            }
        }
        long[] docs = packDocumentIds;
        if (idx >= 0 && idx < docs.length && docs[idx] > 0L) {
            return docs[idx];
        }
        if (docs.length == 0) {
            maybeResolveEmojiPack(false);
        }
        return 0L;
    }

    /** Returns badge documentId for after-name (emoji_status) slot, or 0 if not applicable. */
    public static long getEmojiStatusBadgeId(long rawEntityId) {
        if (!isEnabled() || rawEntityId == 0L) return 0L;
        int mode = getDisplayMode();
        if (mode != DISPLAY_MODE_AFTER_NAME && mode != DISPLAY_MODE_BOTH) {
            return 0L;
        }
        BadgeInfo info = getBadge(rawEntityId);
        return resolveDocumentId(info);
    }

    /** Returns badge documentId for before-name (bot_verification_icon) slot, or 0 if not applicable. */
    public static long getVerificationBadgeId(long rawEntityId) {
        if (!isEnabled() || rawEntityId == 0L) return 0L;
        int mode = getDisplayMode();
        if (mode != DISPLAY_MODE_BEFORE_NAME && mode != DISPLAY_MODE_BOTH) {
            return 0L;
        }
        BadgeInfo info = getBadge(rawEntityId);
        return resolveDocumentId(info);
    }

    public static int getLoadedCount() {
        ensureInitialized();
        synchronized (LOCK) {
            return badgesMap.size();
        }
    }

    public static String formatDescription(BadgeInfo info, String entityName, boolean isChat) {
        return formatDescriptionSpannable(info, entityName, isChat).toString();
    }

    public static CharSequence formatDescriptionSpannable(BadgeInfo info, String entityName, boolean isChat) {
        if (info == null) return "";
        String safeName = entityName == null ? "" : entityName.trim();
        String subject = TextUtils.isEmpty(safeName) ? (isChat ? "Ресурс" : "Пользователь") : safeName;
        if (!TextUtils.isEmpty(info.text)) {
            String raw = info.text.trim();
            int placeholderIdx = raw.indexOf("{name}");
            if (placeholderIdx > 0) {
                SpannableStringBuilder custom = new SpannableStringBuilder();
                custom.append(raw.substring(0, placeholderIdx));
                int start = custom.length();
                custom.append(subject);
                custom.setSpan(new TypefaceSpan(AndroidUtilities.bold()), start, custom.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                custom.append(raw.substring(placeholderIdx + "{name}".length()));
                return custom;
            }
        }
        String suffix = resolveDescriptionSuffix(info, isChat);
        SpannableStringBuilder sb = new SpannableStringBuilder();
        sb.append(subject);
        sb.setSpan(new TypefaceSpan(AndroidUtilities.bold()), 0, subject.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append(" ");
        sb.append(suffix);
        return sb;
    }

    private static String resolveDescriptionSuffix(BadgeInfo info, boolean isChat) {
        if (!TextUtils.isEmpty(info.text)) {
            String raw = info.text.trim();
            String tail = raw;
            if (tail.startsWith("{name}")) {
                tail = tail.substring("{name}".length()).trim();
            }
            // Strip leading dashes/em-dashes (e.g. "{name} — официальный канал MoltenGram")
            while (tail.startsWith("—") || tail.startsWith("–") || tail.startsWith("-") || tail.startsWith(":")) {
                tail = tail.substring(1).trim();
            }
            // Also strip trailing period for normalization
            String normalized = tail.endsWith(".") ? tail.substring(0, tail.length() - 1).trim() : tail;
            String lower = normalized.toLowerCase(Locale.ROOT);
            if (lower.equals("официальный канал moltengram")) {
                return "является официальным ресурсом MoltenGram.";
            } else if (lower.equals("официальный ресурс moltengram")) {
                return "является официальным ресурсом MoltenGram.";
            } else if (lower.equals("официальный чат moltengram")) {
                return "является официальным чатом MoltenGram.";
            } else if (lower.equals("официальный бот moltengram")) {
                return "является официальным ботом MoltenGram.";
            } else if (lower.equals("разработчик moltengram")) {
                return "является разработчиком MoltenGram.";
            } else if (lower.equals("разработчик плагинов moltengram")) {
                return "является разработчиком плагинов MoltenGram.";
            } else if (lower.equals("дизайнер moltengram")) {
                return "является дизайнером MoltenGram.";
            } else if (lower.equals("поддерживает moltengram") || lower.equals("спонсор moltengram")) {
                return "поддерживает MoltenGram.";
            } else if (!TextUtils.isEmpty(normalized)) {
                return normalized + ".";
            }
        }
        String role = info.role == null ? "" : info.role.toUpperCase(Locale.US);
        switch (role) {
            case "OFFICIAL":
                return "является официальным ресурсом MoltenGram.";
            case "DEVELOPER":
                return "является разработчиком MoltenGram.";
            case "SUPPORTER":
                return "поддерживает MoltenGram.";
            case "DESIGNER":
                return "является дизайнером MoltenGram.";
            case "PLUGIN_DEV":
                return "является разработчиком плагинов MoltenGram.";
            case "VERIFIED":
                return "подтверждён в MoltenGram.";
            default: {
                String roleTitle = !TextUtils.isEmpty(role) ? roleToTitle.get(role) : null;
                if (!TextUtils.isEmpty(roleTitle)) {
                    String t = roleTitle.trim();
                    if (t.endsWith(".")) t = t.substring(0, t.length() - 1).trim();
                    return "является участником MoltenGram (" + t + ").";
                }
                return isChat
                        ? "является официальным ресурсом MoltenGram."
                        : "подтверждён в MoltenGram.";
            }
        }
    }

    public static boolean isSupporterRole(BadgeInfo info) {
        return info != null && info.role != null && "SUPPORTER".equalsIgnoreCase(info.role.trim());
    }

    public static void showBadgeInfoDialog(BaseFragment fragment, long rawEntityId, String entityName, boolean isChat) {
        if (fragment == null || fragment.getParentActivity() == null) return;
        BadgeInfo info = getBadge(rawEntityId);
        if (info == null) return;
        if (isSupporterRole(info)) {
            MoltenBadgeSheet.show(
                    fragment,
                    rawEntityId,
                    entityName,
                    isChat,
                    resolveDocumentId(info),
                    fragment.getResourceProvider(),
                    UserConfig.selectedAccount
            );
            return;
        }
        String desc = formatDescription(info, entityName, isChat);
        String roleLabel = !TextUtils.isEmpty(info.role) ? info.role : "VERIFIED";
        String body = desc + "\n\nРоль: " + roleLabel + "\nИсточник: открытый реестр AltSquad/MoltenGram-Badges";
        AlertDialog.Builder builder = new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider());
        builder.setTitle("MoltenGram Badges");
        builder.setMessage(body);
        builder.setPositiveButton("Открыть реестр", (dialog, which) ->
                Browser.openUrl(fragment.getParentActivity(), REGISTRY_HTML_URL));
        builder.setNegativeButton("Закрыть", null);
        fragment.showDialog(builder.create());
    }

    public static void forceSync(Runnable onComplete) {
        ensureInitialized();
        maybeResolveEmojiPack(true);
        resolveReferencedCustomPacks(true);
        syncRegistryAsync(true, onComplete);
    }

    private static void maybeScheduleSync(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && lastSyncMs > 0L && (now - lastSyncMs) < SYNC_INTERVAL_MS) {
            return;
        }
        syncRegistryAsync(force, null);
    }

    private static void syncRegistryAsync(boolean force, Runnable onComplete) {
        if (!syncingRegistry.compareAndSet(false, true)) {
            if (onComplete != null) {
                AndroidUtilities.runOnUIThread(onComplete);
            }
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            boolean updated = false;
            try {
                SharedPreferences prefs = getPrefs();
                String savedEtag = force || prefs == null ? null : prefs.getString(KEY_ETAG, null);

                for (String urlStr : REGISTRY_URLS) {
                    HttpURLConnection conn = null;
                    try {
                        URL url = new URL(urlStr);
                        conn = (HttpURLConnection) url.openConnection();
                        conn.setConnectTimeout(HTTP_TIMEOUT_MS);
                        conn.setReadTimeout(HTTP_TIMEOUT_MS);
                        conn.setUseCaches(false);
                        conn.setRequestMethod("GET");
                        conn.setRequestProperty("Accept", "application/json");
                        conn.setRequestProperty("Cache-Control", "no-cache");
                        conn.setRequestProperty("User-Agent", "MoltenGram/" + org.telegram.messenger.BuildVars.BUILD_VERSION_STRING);
                        if (!TextUtils.isEmpty(savedEtag)) {
                            conn.setRequestProperty("If-None-Match", savedEtag);
                        }
                        int code = conn.getResponseCode();
                        if (code == HttpURLConnection.HTTP_NOT_MODIFIED) {
                            lastSyncMs = System.currentTimeMillis();
                            if (prefs != null) {
                                prefs.edit().putLong(KEY_LAST_SYNC_MS, lastSyncMs).apply();
                            }
                            break;
                        }
                        if (code >= 200 && code < 300) {
                            StringBuilder sb = new StringBuilder();
                            try (BufferedReader reader = new BufferedReader(
                                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                                String line;
                                while ((line = reader.readLine()) != null) {
                                    sb.append(line).append('\n');
                                }
                            }
                            String jsonText = sb.toString();
                            String etag = conn.getHeaderField("ETag");
                            synchronized (LOCK) {
                                if (parseRegistryJsonLocked(jsonText)) {
                                    lastSyncMs = System.currentTimeMillis();
                                    if (prefs != null) {
                                        SharedPreferences.Editor ed = prefs.edit()
                                                .putString(KEY_JSON, jsonText)
                                                .putLong(KEY_LAST_SYNC_MS, lastSyncMs);
                                        if (!TextUtils.isEmpty(etag)) {
                                            ed.putString(KEY_ETAG, etag);
                                        }
                                        ed.apply();
                                    }
                                    updated = true;
                                }
                            }
                            break;
                        }
                    } catch (Throwable e) {
                        FileLog.e("MoltenBadgesController sync failed for " + urlStr, e);
                    } finally {
                        if (conn != null) {
                            try {
                                conn.disconnect();
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                }
            } finally {
                syncingRegistry.set(false);
                maybeResolveEmojiPack(false);
                resolveReferencedCustomPacks(false);
                if (updated) {
                    notifyAllAccountsUiRefresh();
                }
                if (onComplete != null) {
                    AndroidUtilities.runOnUIThread(onComplete);
                }
            }
        });
    }

    private static void maybeResolveEmojiPack(boolean force) {
        if (!force && packDocumentIds.length > 0) {
            return;
        }
        if (!resolvingPack.compareAndSet(false, true)) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            try {
                int account = UserConfig.selectedAccount;
                if (!UserConfig.getInstance(account).isClientActivated()) {
                    resolvingPack.set(false);
                    return;
                }
                String shortName = TextUtils.isEmpty(packShortName) ? DEFAULT_PACK_SHORT_NAME : packShortName;
                TLMethod_messages_getStickerSet req = new TLMethod_messages_getStickerSet();
                TLGen_InputStickerSet_inputStickerSetShortName input = new TLGen_InputStickerSet_inputStickerSetShortName();
                input.short_name = shortName;
                req.stickerset = input;
                ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> {
                    boolean changed = false;
                    try {
                        if (response instanceof TLRPC.TL_messages_stickerSet) {
                            TLRPC.TL_messages_stickerSet set = (TLRPC.TL_messages_stickerSet) response;
                            if (set.documents != null && !set.documents.isEmpty()) {
                                long[] ids = new long[set.documents.size()];
                                StringBuilder csv = new StringBuilder();
                                for (int i = 0; i < set.documents.size(); i++) {
                                    TLRPC.Document doc = set.documents.get(i);
                                    ids[i] = doc != null ? doc.id : 0L;
                                    if (i > 0) csv.append(',');
                                    csv.append(ids[i]);
                                }
                                packDocumentIds = ids;
                                SharedPreferences prefs = getPrefs();
                                if (prefs != null) {
                                    prefs.edit()
                                            .putString(KEY_PACK_NAME, shortName)
                                            .putString(KEY_PACK_DOCS, csv.toString())
                                            .apply();
                                }
                                changed = true;
                            }
                        }
                    } catch (Throwable e) {
                        FileLog.e("MoltenBadgesController resolve pack error", e);
                    } finally {
                        resolvingPack.set(false);
                        if (changed) {
                            notifyAllAccountsUiRefresh();
                        }
                    }
                });
            } catch (Throwable e) {
                resolvingPack.set(false);
                FileLog.e("MoltenBadgesController resolve pack dispatch error", e);
            }
        });
    }

    private static void resolveReferencedCustomPacks(boolean force) {
        HashSet<String> packs = new HashSet<>();
        synchronized (LOCK) {
            for (int i = 0; i < badgesMap.size(); i++) {
                BadgeInfo info = badgesMap.valueAt(i);
                if (info != null && !TextUtils.isEmpty(info.customPack)) {
                    packs.add(info.customPack);
                }
            }
            for (String p : roleToPack.values()) {
                if (!TextUtils.isEmpty(p)) {
                    packs.add(p);
                }
            }
        }
        for (String shortName : packs) {
            maybeResolveCustomPack(shortName, force);
        }
    }

    private static void maybeResolveCustomPack(String shortName, boolean force) {
        if (TextUtils.isEmpty(shortName)) return;
        final String cleanName = shortName.trim();
        synchronized (LOCK) {
            if (!force) {
                long[] cached = customPackDocuments.get(cleanName);
                if (cached != null && cached.length > 0) {
                    return;
                }
            }
            if (!resolvingCustomPacks.add(cleanName)) {
                return;
            }
        }
        AndroidUtilities.runOnUIThread(() -> {
            try {
                int account = UserConfig.selectedAccount;
                if (!UserConfig.getInstance(account).isClientActivated()) {
                    synchronized (LOCK) {
                        resolvingCustomPacks.remove(cleanName);
                    }
                    return;
                }
                TLMethod_messages_getStickerSet req = new TLMethod_messages_getStickerSet();
                TLGen_InputStickerSet_inputStickerSetShortName input = new TLGen_InputStickerSet_inputStickerSetShortName();
                input.short_name = cleanName;
                req.stickerset = input;
                ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> {
                    boolean changed = false;
                    try {
                        if (response instanceof TLRPC.TL_messages_stickerSet) {
                            TLRPC.TL_messages_stickerSet set = (TLRPC.TL_messages_stickerSet) response;
                            if (set.documents != null && !set.documents.isEmpty()) {
                                long[] ids = new long[set.documents.size()];
                                StringBuilder csv = new StringBuilder();
                                for (int i = 0; i < set.documents.size(); i++) {
                                    TLRPC.Document doc = set.documents.get(i);
                                    ids[i] = doc != null ? doc.id : 0L;
                                    if (i > 0) csv.append(',');
                                    csv.append(ids[i]);
                                }
                                synchronized (LOCK) {
                                    customPackDocuments.put(cleanName, ids);
                                }
                                SharedPreferences prefs = getPrefs();
                                if (prefs != null) {
                                    prefs.edit()
                                            .putString(KEY_CUSTOM_PACK_PREFIX + cleanName, csv.toString())
                                            .apply();
                                }
                                changed = true;
                            }
                        }
                    } catch (Throwable e) {
                        FileLog.e("MoltenBadgesController resolve custom pack error: " + cleanName, e);
                    } finally {
                        synchronized (LOCK) {
                            resolvingCustomPacks.remove(cleanName);
                        }
                        if (changed) {
                            notifyAllAccountsUiRefresh();
                        }
                    }
                });
            } catch (Throwable e) {
                synchronized (LOCK) {
                    resolvingCustomPacks.remove(cleanName);
                }
                FileLog.e("MoltenBadgesController resolve custom pack dispatch error: " + cleanName, e);
            }
        });
    }

    private static long parseDocumentIdField(JSONObject obj) {
        if (obj == null) return 0L;
        String[] keys = new String[]{"documentId", "customEmojiId", "emojiId", "badgeDocumentId", "badgeId", "emoji"};
        for (String key : keys) {
            if (!obj.has(key) || obj.isNull(key)) continue;
            long val = obj.optLong(key, 0L);
            if (val > 0L) return val;
            String raw = obj.optString(key, "").trim();
            if (TextUtils.isEmpty(raw)) continue;
            if (raw.startsWith("tg://emoji?id=")) {
                raw = raw.substring("tg://emoji?id=".length()).trim();
                int amp = raw.indexOf('&');
                if (amp > 0) raw = raw.substring(0, amp);
            }
            try {
                long parsed = Long.parseLong(raw);
                if (parsed > 0L) return parsed;
            } catch (Exception ignored) {
            }
        }
        return 0L;
    }

    private static String parsePackShortName(JSONObject obj) {
        if (obj == null) return null;
        String[] keys = new String[]{"pack", "packShortName", "emojiPack", "packUrl"};
        for (String key : keys) {
            if (!obj.has(key) || obj.isNull(key)) continue;
            String raw = obj.optString(key, "").trim();
            if (TextUtils.isEmpty(raw)) continue;
            int idx = raw.indexOf("addemoji/");
            if (idx >= 0) {
                raw = raw.substring(idx + "addemoji/".length());
            } else {
                idx = raw.indexOf("addstickers/");
                if (idx >= 0) {
                    raw = raw.substring(idx + "addstickers/".length());
                }
            }
            int slash = raw.indexOf('/');
            if (slash > 0) raw = raw.substring(0, slash);
            int q = raw.indexOf('?');
            if (q > 0) raw = raw.substring(0, q);
            raw = raw.trim();
            if (!TextUtils.isEmpty(raw)) {
                return raw;
            }
        }
        return null;
    }

    private static void loadCustomPackCacheLocked(SharedPreferences prefs, String shortName) {
        if (prefs == null || TextUtils.isEmpty(shortName) || customPackDocuments.containsKey(shortName)) {
            return;
        }
        String csv = prefs.getString(KEY_CUSTOM_PACK_PREFIX + shortName, null);
        if (TextUtils.isEmpty(csv)) return;
        String[] parts = csv.split(",");
        long[] ids = new long[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                ids[i] = Long.parseLong(parts[i].trim());
            } catch (Exception ignored) {
            }
        }
        customPackDocuments.put(shortName, ids);
    }

    private static void loadFromDiskLocked() {
        // Seed built-in fallback entry so developer badge works even offline on first launch
        badgesMap.put(8451302032L, new BadgeInfo(
                8451302032L, "USER", "DEVELOPER", 2, 0L, "{name} — разработчик MoltenGram", 1));
        badgesMap.put(8673163423L, new BadgeInfo(
                8673163423L, "USER", "DEVELOPER", 2, 0L, "{name} — разработчик MoltenGram", 2));
        badgesMap.put(3901438388L, new BadgeInfo(
                3901438388L, "CHANNEL", "OFFICIAL", 1, 0L, "{name} — официальный канал MoltenGram", 0));
        badgesMap.put(3874815541L, new BadgeInfo(
                3874815541L, "CHANNEL", "OFFICIAL", 1, 0L, "{name} — официальный чат MoltenGram", 0));
        badgesMap.put(5774929090L, new BadgeInfo(
                5774929090L, "CHANNEL", "OFFICIAL", 1, 0L, "{name} — официальный канал AltSquad", 0));
        badgesMap.put(8877945448L, new BadgeInfo(
                8877945448L, "USER", "OFFICIAL", 1, 0L, "{name} — официальный бот техподдержки MoltenGram", 0));
        badgesMap.put(8688424653L, new BadgeInfo(
                8688424653L, "USER", "OFFICIAL", 1, 0L, "{name} — официальный бот облачного хранилища MoltenGram", 0));
        badgesMap.put(5923660205L, new BadgeInfo(
                5923660205L, "USER", "SUPPORTER", 5, 0L, "{name} поддерживает MoltenGram", 1));
        badgesMap.put(8639261352L, new BadgeInfo(
                8639261352L, "USER", "SUPPORTER", 5, 0L, "{name} поддерживает MoltenGram", 2));

        SharedPreferences prefs = getPrefs();
        if (prefs == null) return;
        // Keep lastSyncMs = 0 on cold start so a fresh process immediately checks ETag for new badges
        lastSyncMs = 0L;

        String savedPackName = prefs.getString(KEY_PACK_NAME, DEFAULT_PACK_SHORT_NAME);
        if (!TextUtils.isEmpty(savedPackName)) {
            packShortName = savedPackName;
        }
        String docsCsv = prefs.getString(KEY_PACK_DOCS, null);
        if (!TextUtils.isEmpty(docsCsv)) {
            String[] parts = docsCsv.split(",");
            long[] ids = new long[parts.length];
            for (int i = 0; i < parts.length; i++) {
                try {
                    ids[i] = Long.parseLong(parts[i].trim());
                } catch (Exception ignored) {
                }
            }
            packDocumentIds = ids;
        }

        String cachedJson = prefs.getString(KEY_JSON, null);
        if (!TextUtils.isEmpty(cachedJson)) {
            parseRegistryJsonLocked(cachedJson);
        }
    }

    private static boolean parseRegistryJsonLocked(String jsonText) {
        if (TextUtils.isEmpty(jsonText)) return false;
        try {
            JSONObject root = new JSONObject(jsonText);
            String pack = root.optString("pack", DEFAULT_PACK_SHORT_NAME);
            if (!TextUtils.isEmpty(pack)) {
                packShortName = pack.trim();
            }

            SharedPreferences prefs = getPrefs();
            JSONObject rolesObj = root.optJSONObject("roles");
            if (rolesObj != null) {
                Iterator<String> keys = rolesObj.keys();
                while (keys.hasNext()) {
                    String roleKey = keys.next();
                    JSONObject roleVal = rolesObj.optJSONObject(roleKey);
                    if (roleVal != null) {
                        String normKey = roleKey.trim().toUpperCase(Locale.US);
                        if (roleVal.has("packIndex")) {
                            roleToPackIndex.put(normKey, roleVal.optInt("packIndex", -1));
                        }
                        long roleDocId = parseDocumentIdField(roleVal);
                        if (roleDocId > 0L) {
                            roleToDocumentId.put(normKey, roleDocId);
                        }
                        String rolePack = parsePackShortName(roleVal);
                        if (!TextUtils.isEmpty(rolePack)) {
                            roleToPack.put(normKey, rolePack);
                            loadCustomPackCacheLocked(prefs, rolePack);
                        }
                        String title = roleVal.optString("title", "");
                        if (!TextUtils.isEmpty(title)) {
                            roleToTitle.put(normKey, title);
                        }
                    }
                }
            }

            LongSparseArray<BadgeInfo> parsed = new LongSparseArray<>();
            JSONArray profiles = root.optJSONArray("profiles");
            if (profiles != null) {
                int supporterSeq = 0;
                for (int i = 0; i < profiles.length(); i++) {
                    JSONObject item = profiles.optJSONObject(i);
                    if (item == null || item.optBoolean("deleted", false)) continue;
                    long id = normalizeEntityId(item.optLong("id", 0L));
                    if (id == 0L) continue;
                    String type = item.optString("type", "USER").trim().toUpperCase(Locale.US);
                    String role = item.optString("role", item.optString("status", "VERIFIED")).trim().toUpperCase(Locale.US);
                    String customPack = parsePackShortName(item);
                    int packIdx = item.has("packIndex") ? item.optInt("packIndex", -1) : (!TextUtils.isEmpty(customPack) ? 0 : -1);
                    long docId = parseDocumentIdField(item);
                    String text = item.optString("text", "");
                    int number;
                    if ("SUPPORTER".equals(role)) {
                        int explicitNum = item.optInt("supporterNumber", 0);
                        if (explicitNum <= 0) {
                            explicitNum = item.optInt("number", 0);
                        }
                        if (explicitNum > 0) {
                            number = explicitNum;
                            if (explicitNum > supporterSeq) {
                                supporterSeq = explicitNum;
                            }
                        } else {
                            supporterSeq++;
                            number = supporterSeq;
                        }
                    } else {
                        number = item.optInt("number", 0);
                    }
                    if (!TextUtils.isEmpty(customPack)) {
                        loadCustomPackCacheLocked(prefs, customPack);
                    }
                    parsed.put(id, new BadgeInfo(id, type, role, packIdx, docId, text, number, customPack));
                }
            }
            if (parsed.size() > 0) {
                badgesMap = parsed;
            }
            return true;
        } catch (Throwable e) {
            FileLog.e("MoltenBadgesController parse error", e);
            return false;
        }
    }

    private static SharedPreferences getPrefs() {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return null;
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static void notifyAllAccountsUiRefresh() {
        AndroidUtilities.runOnUIThread(() -> {
            for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                if (UserConfig.getInstance(a).isClientActivated()) {
                    NotificationCenter.getInstance(a).postNotificationName(
                            NotificationCenter.updateInterfaces, UPDATE_MASK_BADGE_REFRESH);
                }
            }
        });
    }
}

package app.exteraless.feed;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 100% client-side backend-free data loader for Telegram 13.4.4's native NewsActivity.
 * Works fully without Telegram Premium and adapts to "Interesting" / "Not Interested" feedback:
 * - Subscriptions (page 1): MessagesController dialogs + batched messages.getHistory (up to 40 channels)
 * - For You (page 0): personalized channels.getChannelRecommendations + 2-hop expansion +
 *   history pagination + topic-based messages.searchGlobal fallback
 * - Search (page 2): messages.searchGlobal (broadcasts_only = true)
 */
public final class ClientNewsFeedLoader {

    private static final int MAX_SUBSCRIPTION_CHANNELS = 40;
    private static final int SUBSCRIPTION_CONCURRENCY = 5;
    private static final int FOR_YOU_BATCH_CHANNELS = 8;
    private static final int FOR_YOU_POSTS_PER_CHANNEL = 6;
    private static final int FOR_YOU_CONCURRENCY = 4;
    private static final int FOR_YOU_SEED_CHANNELS = 6;
    private static final int FOR_YOU_HOP_SEEDS = 4;
    private static final int MAX_HIDDEN_POSTS = 300;
    private static final int MAX_STORED_TOPICS = 60;
    private static final long RECS_CACHE_TTL_MS = 4L * 60L * 60L * 1000L;

    private static final Pattern HASHTAG_PATTERN = Pattern.compile("#([\\p{L}\\p{N}_]{2,32})");
    private static final Pattern WORD_SPLIT_PATTERN = Pattern.compile("[^\\p{L}\\p{N}]+");

    private static final ForYouCache[] forYouCaches = new ForYouCache[UserConfig.MAX_ACCOUNT_COUNT];
    private static final UserFeedPrefs[] userPrefs = new UserFeedPrefs[UserConfig.MAX_ACCOUNT_COUNT];

    private static final class ForYouCache {
        final ArrayList<TLGen_Chat> channels = new ArrayList<>();
        final HashSet<Long> channelIdSet = new HashSet<>();
        final HashSet<Long> expandedSeedIds = new HashSet<>();
        final HashMap<Long, Integer> channelMinMsgId = new HashMap<>();
        final HashSet<String> seenPostKeys = new HashSet<>();
        long loadedAt;
        int cursor;
        int hopWaves;
        int topicCursor;
    }

    private static final class UserFeedPrefs {
        final HashMap<Long, Float> channelScores = new HashMap<>();
        final HashSet<Long> dislikedChannels = new HashSet<>();
        final LinkedHashSet<Long> likedChannels = new LinkedHashSet<>();
        final HashMap<String, Float> topicWeights = new HashMap<>();
        final LinkedHashSet<String> hiddenPosts = new LinkedHashSet<>();
        boolean loaded;
    }

    private ClientNewsFeedLoader() {
    }

    private static ForYouCache getForYouCache(int account) {
        if (account < 0 || account >= forYouCaches.length) {
            return new ForYouCache();
        }
        synchronized (forYouCaches) {
            if (forYouCaches[account] == null) {
                forYouCaches[account] = new ForYouCache();
            }
            return forYouCaches[account];
        }
    }

    private static UserFeedPrefs getUserPrefs(int account) {
        if (account < 0 || account >= userPrefs.length) {
            return new UserFeedPrefs();
        }
        UserFeedPrefs prefs;
        synchronized (userPrefs) {
            if (userPrefs[account] == null) {
                userPrefs[account] = new UserFeedPrefs();
            }
            prefs = userPrefs[account];
        }
        synchronized (prefs) {
            if (!prefs.loaded) {
                loadPrefsLocked(account, prefs);
                prefs.loaded = true;
            }
        }
        return prefs;
    }

    private static SharedPreferences getSharedPrefs(int account) {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) return null;
        return ctx.getSharedPreferences("molten_news_prefs_" + account, Context.MODE_PRIVATE);
    }

    private static void loadPrefsLocked(int account, UserFeedPrefs prefs) {
        SharedPreferences sp = getSharedPrefs(account);
        if (sp == null) return;
        String raw = sp.getString("state_json", null);
        if (TextUtils.isEmpty(raw)) return;
        try {
            JSONObject root = new JSONObject(raw);
            JSONObject scores = root.optJSONObject("scores");
            if (scores != null) {
                Iterator<String> it = scores.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    try {
                        prefs.channelScores.put(Long.parseLong(k), (float) scores.optDouble(k, 0.0));
                    } catch (Exception ignored) {}
                }
            }
            JSONArray disliked = root.optJSONArray("disliked");
            if (disliked != null) {
                for (int i = 0; i < disliked.length(); i++) {
                    long id = disliked.optLong(i, 0L);
                    if (id > 0) prefs.dislikedChannels.add(id);
                }
            }
            JSONArray liked = root.optJSONArray("liked");
            if (liked != null) {
                for (int i = 0; i < liked.length(); i++) {
                    long id = liked.optLong(i, 0L);
                    if (id > 0) prefs.likedChannels.add(id);
                }
            }
            JSONObject topics = root.optJSONObject("topics");
            if (topics != null) {
                Iterator<String> it = topics.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    prefs.topicWeights.put(k, (float) topics.optDouble(k, 0.0));
                }
            }
            JSONArray hidden = root.optJSONArray("hidden");
            if (hidden != null) {
                for (int i = 0; i < hidden.length(); i++) {
                    String key = hidden.optString(i, null);
                    if (!TextUtils.isEmpty(key)) prefs.hiddenPosts.add(key);
                }
            }
        } catch (Exception ignored) {}
    }

    private static void savePrefsLocked(int account, UserFeedPrefs prefs) {
        SharedPreferences sp = getSharedPrefs(account);
        if (sp == null) return;
        try {
            JSONObject root = new JSONObject();

            JSONObject scores = new JSONObject();
            for (Map.Entry<Long, Float> e : prefs.channelScores.entrySet()) {
                scores.put(String.valueOf(e.getKey()), e.getValue());
            }
            root.put("scores", scores);

            JSONArray disliked = new JSONArray();
            for (Long id : prefs.dislikedChannels) disliked.put(id);
            root.put("disliked", disliked);

            JSONArray liked = new JSONArray();
            for (Long id : prefs.likedChannels) liked.put(id);
            root.put("liked", liked);

            // Keep top-N topics by absolute weight
            ArrayList<Map.Entry<String, Float>> topicList = new ArrayList<>(prefs.topicWeights.entrySet());
            Collections.sort(topicList, (a, b) -> Float.compare(Math.abs(b.getValue()), Math.abs(a.getValue())));
            JSONObject topics = new JSONObject();
            int topicCap = Math.min(topicList.size(), MAX_STORED_TOPICS);
            for (int i = 0; i < topicCap; i++) {
                Map.Entry<String, Float> e = topicList.get(i);
                if (Math.abs(e.getValue()) >= 0.25f) {
                    topics.put(e.getKey(), e.getValue());
                }
            }
            root.put("topics", topics);

            JSONArray hidden = new JSONArray();
            int skip = Math.max(0, prefs.hiddenPosts.size() - MAX_HIDDEN_POSTS);
            int idx = 0;
            for (String key : prefs.hiddenPosts) {
                if (idx++ >= skip) hidden.put(key);
            }
            root.put("hidden", hidden);

            sp.edit().putString("state_json", root.toString()).apply();
        } catch (Exception ignored) {}
    }

    private static ArrayList<String> extractTopics(String text) {
        ArrayList<String> out = new ArrayList<>();
        if (TextUtils.isEmpty(text)) return out;
        HashSet<String> seen = new HashSet<>();
        Matcher m = HASHTAG_PATTERN.matcher(text);
        while (m.find() && out.size() < 8) {
            String tag = m.group(1);
            if (!TextUtils.isEmpty(tag)) {
                String norm = "#" + tag.toLowerCase(Locale.ROOT);
                if (seen.add(norm)) out.add(norm);
            }
        }
        String[] words = WORD_SPLIT_PATTERN.split(text.toLowerCase(Locale.ROOT));
        for (String w : words) {
            if (out.size() >= 14) break;
            if (w.length() >= 5 && w.length() <= 24 && !isStopWord(w) && seen.add(w)) {
                out.add(w);
            }
        }
        return out;
    }

    private static boolean isStopWord(String w) {
        return "https".equals(w) || "http".equals(w) || "www".equals(w) || "tme".equals(w)
                || "чтобы".equals(w) || "также".equals(w) || "через".equals(w) || "после".equals(w)
                || "более".equals(w) || "очень".equals(w) || "просто".equals(w) || "только".equals(w)
                || "которые".equals(w) || "который".equals(w) || "которая".equals(w) || "будет".equals(w)
                || "может".equals(w) || "можно".equals(w) || "этого".equals(w) || "about".equals(w)
                || "their".equals(w) || "there".equals(w) || "which".equals(w) || "would".equals(w)
                || "could".equals(w) || "should".equals(w) || "where".equals(w) || "other".equals(w);
    }

    /**
     * Records "Interesting" / "Not Interested" feedback locally so recommendations adapt
     * immediately without Telegram Premium or server-side feed RPCs.
     */
    public static void recordFeedback(int account, MessageObject message, boolean interesting) {
        if (message == null || message.messageOwner == null) return;
        long dialogId = message.getDialogId();
        if (dialogId == 0) {
            dialogId = MessageObject.getDialogId(message.messageOwner);
        }
        long channelId = Math.abs(dialogId);
        if (channelId == 0) return;

        String postKey = dialogId + ":" + message.getId();
        String text = message.messageOwner.message;
        ArrayList<String> topics = extractTopics(text);

        UserFeedPrefs prefs = getUserPrefs(account);
        synchronized (prefs) {
            if (interesting) {
                prefs.dislikedChannels.remove(channelId);
                prefs.likedChannels.remove(channelId);
                prefs.likedChannels.add(channelId);
                float prev = prefs.channelScores.containsKey(channelId) ? prefs.channelScores.get(channelId) : 0f;
                prefs.channelScores.put(channelId, Math.min(20f, Math.max(3f, prev + 3.0f)));
                for (String t : topics) {
                    float tw = prefs.topicWeights.containsKey(t) ? prefs.topicWeights.get(t) : 0f;
                    prefs.topicWeights.put(t, Math.min(15f, tw + (t.startsWith("#") ? 2.0f : 1.0f)));
                }
            } else {
                prefs.hiddenPosts.add(postKey);
                prefs.likedChannels.remove(channelId);
                prefs.dislikedChannels.add(channelId);
                prefs.channelScores.put(channelId, -10f);
                for (String t : topics) {
                    float tw = prefs.topicWeights.containsKey(t) ? prefs.topicWeights.get(t) : 0f;
                    prefs.topicWeights.put(t, Math.max(-10f, tw - (t.startsWith("#") ? 1.5f : 0.7f)));
                }
            }
            savePrefsLocked(account, prefs);
        }

        ForYouCache cache = getForYouCache(account);
        if (!interesting) {
            synchronized (cache) {
                cache.channelIdSet.remove(channelId);
                for (int i = cache.channels.size() - 1; i >= 0; i--) {
                    if (cache.channels.get(i).id == channelId) {
                        cache.channels.remove(i);
                        if (i < cache.cursor) {
                            cache.cursor = Math.max(0, cache.cursor - 1);
                        }
                    }
                }
            }
        } else {
            boostSimilarChannels(account, channelId);
        }
    }

    public static boolean isPostHidden(int account, long dialogId, int msgId) {
        if (dialogId == 0 || msgId <= 0) return false;
        UserFeedPrefs prefs = getUserPrefs(account);
        String key = dialogId + ":" + msgId;
        synchronized (prefs) {
            return prefs.hiddenPosts.contains(key);
        }
    }

    public static boolean isChannelDisliked(int account, long channelId) {
        long absId = Math.abs(channelId);
        if (absId == 0) return false;
        UserFeedPrefs prefs = getUserPrefs(account);
        synchronized (prefs) {
            return prefs.dislikedChannels.contains(absId);
        }
    }

    private static float scoreChannel(UserFeedPrefs prefs, long channelId) {
        synchronized (prefs) {
            Float s = prefs.channelScores.get(channelId);
            return s != null ? s : 0f;
        }
    }

    private static float scoreMessage(UserFeedPrefs prefs, TLRPC.Message msg) {
        if (msg == null) return 0f;
        long channelId = Math.abs(MessageObject.getDialogId(msg));
        float score = scoreChannel(prefs, channelId) * 2.0f;
        if (!TextUtils.isEmpty(msg.message)) {
            ArrayList<String> topics = extractTopics(msg.message);
            if (!topics.isEmpty()) {
                synchronized (prefs) {
                    for (String t : topics) {
                        Float tw = prefs.topicWeights.get(t);
                        if (tw != null) score += tw;
                    }
                }
            }
        }
        // Mild recency boost (newer posts preferred within similar interest tier)
        int nowSec = (int) (System.currentTimeMillis() / 1000L);
        int ageHours = Math.max(0, (nowSec - msg.date) / 3600);
        score += Math.max(0f, 4.0f - ageHours * 0.05f);
        return score;
    }

    private static ArrayList<String> getTopInterestQueries(UserFeedPrefs prefs) {
        ArrayList<Map.Entry<String, Float>> list;
        synchronized (prefs) {
            list = new ArrayList<>(prefs.topicWeights.entrySet());
        }
        Collections.sort(list, (a, b) -> Float.compare(b.getValue(), a.getValue()));
        ArrayList<String> queries = new ArrayList<>();
        for (Map.Entry<String, Float> e : list) {
            if (e.getValue() >= 1.5f) {
                queries.add(e.getKey());
                if (queries.size() >= 10) break;
            }
        }
        return queries;
    }

    /**
     * Immediately fetches similar channels for a liked ("Interesting") channel and injects them
     * right at the front of the upcoming For You queue.
     */
    private static void boostSimilarChannels(int account, long likedChannelId) {
        MessagesController mc = MessagesController.getInstance(account);
        TLGen_Chat chat = mc.getChat(likedChannelId);
        if (chat == null || chat.access_hash == 0) return;

        TLMethod_channels_getChannelRecommendations req = new TLMethod_channels_getChannelRecommendations();
        req.flags = 1;
        TLGen_InputChannel_inputChannel inputChannel = new TLGen_InputChannel_inputChannel();
        inputChannel.channel_id = chat.id;
        inputChannel.access_hash = chat.access_hash;
        req.channel = inputChannel;

        UserFeedPrefs prefs = getUserPrefs(account);
        ForYouCache cache = getForYouCache(account);

        ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> {
            if (!(response instanceof TLGen_messages_Chats)) return;
            TLGen_messages_Chats res = (TLGen_messages_Chats) response;
            if (res.chats == null || res.chats.isEmpty()) return;

            ArrayList<TLGen_Chat> fresh = new ArrayList<>();
            for (TLGen_Chat c : res.chats) {
                if (c == null || !ChatObject.isChannelAndNotMegaGroup(c) || c.access_hash == 0) continue;
                if (isChannelDisliked(account, c.id)) continue;
                fresh.add(c);
            }
            if (fresh.isEmpty()) return;
            mc.putChats(fresh, false);

            synchronized (prefs) {
                for (TLGen_Chat c : fresh) {
                    float prev = prefs.channelScores.containsKey(c.id) ? prefs.channelScores.get(c.id) : 0f;
                    if (prev < 2.0f) {
                        prefs.channelScores.put(c.id, Math.max(prev, 1.5f));
                    }
                }
            }

            synchronized (cache) {
                cache.expandedSeedIds.add(likedChannelId);
                int insertAt = Math.min(cache.cursor, cache.channels.size());
                for (TLGen_Chat c : fresh) {
                    if (cache.channelIdSet.add(c.id)) {
                        cache.channels.add(insertAt, c);
                        insertAt++;
                    }
                }
            }
        });
    }

    public static void invalidateForYouCache(int account) {
        if (account < 0 || account >= forYouCaches.length) {
            return;
        }
        synchronized (forYouCaches) {
            if (forYouCaches[account] != null) {
                ForYouCache cache = forYouCaches[account];
                synchronized (cache) {
                    cache.loadedAt = 0;
                    cache.cursor = 0;
                    cache.hopWaves = 0;
                    cache.topicCursor = 0;
                    cache.channels.clear();
                    cache.channelIdSet.clear();
                    cache.expandedSeedIds.clear();
                    cache.channelMinMsgId.clear();
                    cache.seenPostKeys.clear();
                }
            }
        }
    }

    private static final class SubscribedChannel {
        final long dialogId;
        final TLGen_Chat chat;
        final int lastDate;

        SubscribedChannel(long dialogId, TLGen_Chat chat, int lastDate) {
            this.dialogId = dialogId;
            this.chat = chat;
            this.lastDate = lastDate;
        }
    }

    private static ArrayList<SubscribedChannel> collectSubscribedChannels(int account, boolean respectFeedConfig) {
        MessagesController mc = MessagesController.getInstance(account);
        FeedConfig config = FeedConfig.getInstance(account);
        boolean includeArchived = !respectFeedConfig || config.getIncludeArchived();
        ArrayList<TLGen_Dialog> dialogs = new ArrayList<>(mc.getAllDialogs());
        ArrayList<SubscribedChannel> result = new ArrayList<>();
        HashSet<Long> seen = new HashSet<>();
        for (int i = 0; i < dialogs.size(); i++) {
            TLGen_Dialog d = dialogs.get(i);
            if (d == null || d.id >= 0) continue;
            if (!includeArchived && d.folder_id == 1) continue;
            if (respectFeedConfig && config.isHiddenFromAll(d.id)) continue;
            if (!seen.add(d.id)) continue;
            TLGen_Chat chat = mc.getChat(-d.id);
            if (chat == null || !ChatObject.isChannelAndNotMegaGroup(chat) || ChatObject.isNotInChat(chat)) continue;
            result.add(new SubscribedChannel(d.id, chat, d.last_message_date));
        }
        Collections.sort(result, (a, b) -> Integer.compare(b.lastDate, a.lastDate));
        return result;
    }

    /**
     * Loads a chronological page of posts from the user's subscribed channels.
     */
    public static void loadSubscriptionsFeed(
            int account,
            TLGen_FeedPosition offset,
            int limit,
            Utilities.Callback<TLGen_feed_FeedMessages_feedMessages> callback
    ) {
        ArrayList<SubscribedChannel> allChannels = collectSubscribedChannels(account, true);
        if (allChannels.isEmpty()) {
            TLGen_feed_FeedMessages_feedMessages empty = new TLGen_feed_FeedMessages_feedMessages();
            AndroidUtilities.runOnUIThread(() -> callback.run(empty));
            return;
        }

        int channelCount = Math.min(allChannels.size(), MAX_SUBSCRIPTION_CHANNELS);
        ArrayList<SubscribedChannel> targets = new ArrayList<>(allChannels.subList(0, channelCount));
        int perChannelLimit = Math.max(4, Math.min(12, (limit * 2) / Math.max(1, Math.min(channelCount, 12))));
        int offsetDate = offset != null ? offset.date : 0;

        MessagesController mc = MessagesController.getInstance(account);
        ConnectionsManager cm = ConnectionsManager.getInstance(account);

        final Object lock = new Object();
        final ArrayList<TLRPC.Message> collected = new ArrayList<>();
        final HashMap<Long, TLGen_Chat> chatsMap = new HashMap<>();
        final HashMap<Long, TLGen_User> usersMap = new HashMap<>();
        for (SubscribedChannel sc : targets) {
            chatsMap.put(sc.chat.id, sc.chat);
        }

        final AtomicInteger nextIndex = new AtomicInteger(0);
        final AtomicInteger completed = new AtomicInteger(0);
        final int total = targets.size();

        Runnable finish = () -> {
            HashSet<String> seenKeys = new HashSet<>();
            ArrayList<TLRPC.Message> filtered = new ArrayList<>();
            synchronized (lock) {
                for (int i = 0; i < collected.size(); i++) {
                    TLRPC.Message msg = collected.get(i);
                    if (msg == null || msg.id <= 0 || msg.peer_id == null) continue;
                    if (msg instanceof TLRPC.TL_messageService || msg instanceof TLRPC.TL_messageEmpty) continue;
                    if (offsetDate > 0 && msg.date >= offsetDate) continue;
                    long dialogId = MessageObject.getDialogId(msg);
                    if (isPostHidden(account, dialogId, msg.id)) continue;
                    String key = dialogId + ":" + msg.id;
                    if (seenKeys.add(key)) {
                        filtered.add(msg);
                    }
                }
            }

            Collections.sort(filtered, (a, b) -> {
                int cmp = Integer.compare(b.date, a.date);
                if (cmp != 0) return cmp;
                return Integer.compare(b.id, a.id);
            });

            int targetSize = Math.max(limit, 30);
            ArrayList<TLRPC.Message> pageMessages = new ArrayList<>(Math.min(filtered.size(), targetSize + 10));
            long lastGroupedId = 0;
            for (int i = 0; i < filtered.size(); i++) {
                TLRPC.Message msg = filtered.get(i);
                if (pageMessages.size() >= targetSize) {
                    if (lastGroupedId != 0 && msg.grouped_id == lastGroupedId) {
                        pageMessages.add(msg);
                        continue;
                    }
                    break;
                }
                pageMessages.add(msg);
                lastGroupedId = msg.grouped_id;
            }

            TLGen_feed_FeedMessages_feedMessages result = new TLGen_feed_FeedMessages_feedMessages();
            result.messages.addAll(pageMessages);
            synchronized (lock) {
                result.chats.addAll(chatsMap.values());
                result.users.addAll(usersMap.values());
            }
            if (!pageMessages.isEmpty()) {
                TLRPC.Message first = pageMessages.get(0);
                result.max_position = new TLGen_FeedPosition();
                result.max_position.date = first.date;
                result.max_position.peer = first.peer_id;
                result.max_position.id = first.id;

                TLRPC.Message last = pageMessages.get(pageMessages.size() - 1);
                result.min_position = new TLGen_FeedPosition();
                result.min_position.date = last.date;
                result.min_position.peer = last.peer_id;
                result.min_position.id = last.id;
            }

            AndroidUtilities.runOnUIThread(() -> callback.run(result));
        };

        Runnable[] pump = new Runnable[1];
        pump[0] = () -> {
            int idx = nextIndex.getAndIncrement();
            if (idx >= total) {
                return;
            }
            SubscribedChannel sc = targets.get(idx);
            TLGen_InputPeer inputPeer = mc.getInputPeer(sc.dialogId);
            if (inputPeer == null || inputPeer instanceof TLGen_InputPeer_inputPeerEmpty) {
                if (completed.incrementAndGet() == total) {
                    finish.run();
                } else {
                    pump[0].run();
                }
                return;
            }

            TLMethod_messages_getHistory req = new TLMethod_messages_getHistory();
            req.peer = inputPeer;
            req.offset_date = offsetDate;
            req.limit = perChannelLimit;
            cm.sendRequest(req, (response, error) -> {
                if (response instanceof TLGen_messages_Messages) {
                    TLGen_messages_Messages res = (TLGen_messages_Messages) response;
                    synchronized (lock) {
                        if (res.messages != null) collected.addAll(res.messages);
                        if (res.chats != null) {
                            for (TLGen_Chat c : res.chats) chatsMap.put(c.id, c);
                        }
                        if (res.users != null) {
                            for (TLGen_User u : res.users) usersMap.put(u.id, u);
                        }
                    }
                }
                if (completed.incrementAndGet() == total) {
                    finish.run();
                } else {
                    pump[0].run();
                }
            });
        };

        int initialWorkers = Math.min(SUBSCRIPTION_CONCURRENCY, total);
        for (int i = 0; i < initialWorkers; i++) {
            pump[0].run();
        }
    }

    /**
     * Loads a personalized page of recommended posts without requiring Telegram Premium.
     */
    public static void loadForYouFeed(
            int account,
            boolean refresh,
            int limit,
            Utilities.Callback<TLGen_feed_ForYouFeed> callback
    ) {
        ForYouCache cache = getForYouCache(account);
        UserFeedPrefs prefs = getUserPrefs(account);
        long now = System.currentTimeMillis();
        boolean cacheValid;
        synchronized (cache) {
            cacheValid = !cache.channels.isEmpty() && (now - cache.loadedAt) < RECS_CACHE_TTL_MS;
            if (refresh) {
                cache.seenPostKeys.clear();
                cache.channelMinMsgId.clear();
                cache.topicCursor = 0;
            }
        }

        if (cacheValid) {
            if (refresh) {
                synchronized (cache) {
                    cache.cursor = 0;
                    // Keep liked/high-score channels prioritized, shuffle the rest for freshness
                    sortChannelsByPreference(cache.channels, prefs, true);
                }
            }
            fetchForYouBatchOrExpand(account, cache, prefs, callback);
            return;
        }

        // Build diverse seed list: liked channels first, then rotated active subscriptions
        ArrayList<SubscribedChannel> subscribed = collectSubscribedChannels(account, false);
        HashSet<Long> subscribedChatIds = new HashSet<>();
        for (SubscribedChannel sc : subscribed) {
            subscribedChatIds.add(sc.chat.id);
        }

        MessagesController mc = MessagesController.getInstance(account);
        ArrayList<TLGen_Chat> seeds = new ArrayList<>();
        HashSet<Long> seedIds = new HashSet<>();

        synchronized (prefs) {
            ArrayList<Long> likedList = new ArrayList<>(prefs.likedChannels);
            Collections.reverse(likedList); // most recently liked first
            for (Long id : likedList) {
                if (seeds.size() >= FOR_YOU_SEED_CHANNELS / 2) break;
                TLGen_Chat c = mc.getChat(id);
                if (c != null && c.access_hash != 0 && ChatObject.isChannelAndNotMegaGroup(c) && seedIds.add(c.id)) {
                    seeds.add(c);
                }
            }
        }

        ArrayList<TLGen_Chat> subPool = new ArrayList<>();
        for (int i = 0; i < Math.min(subscribed.size(), 24); i++) {
            TLGen_Chat c = subscribed.get(i).chat;
            if (c.access_hash != 0 && !isChannelDisliked(account, c.id) && !seedIds.contains(c.id)) {
                subPool.add(c);
            }
        }
        Collections.shuffle(subPool, Utilities.random);
        for (TLGen_Chat c : subPool) {
            if (seeds.size() >= FOR_YOU_SEED_CHANNELS) break;
            if (seedIds.add(c.id)) {
                seeds.add(c);
            }
        }

        ConnectionsManager cm = ConnectionsManager.getInstance(account);
        int totalReqs = 1 + seeds.size();
        final AtomicInteger done = new AtomicInteger(0);
        final Object lock = new Object();
        final LinkedHashMap<Long, TLGen_Chat> recMap = new LinkedHashMap<>();

        Runnable onAllRecsDone = () -> {
            ArrayList<TLGen_Chat> recList = new ArrayList<>(recMap.values());
            if (recList.isEmpty() && !subscribed.isEmpty()) {
                // Non-Premium fallback: if Telegram returns no unsubscribed recommendations,
                // populate For You from non-disliked subscribed channels so the feed is never empty.
                for (SubscribedChannel sc : subscribed) {
                    if (sc.chat != null && sc.chat.access_hash != 0 && !isChannelDisliked(account, sc.chat.id)) {
                        recList.add(sc.chat);
                    }
                }
            }
            if (!recList.isEmpty()) {
                mc.putChats(recList, false);
            }
            sortChannelsByPreference(recList, prefs, true);
            synchronized (cache) {
                cache.channels.clear();
                cache.channelIdSet.clear();
                cache.expandedSeedIds.clear();
                cache.channelMinMsgId.clear();
                cache.hopWaves = 0;
                for (TLGen_Chat s : seeds) {
                    cache.expandedSeedIds.add(s.id);
                }
                for (TLGen_Chat c : recList) {
                    if (cache.channelIdSet.add(c.id)) {
                        cache.channels.add(c);
                    }
                }
                cache.loadedAt = System.currentTimeMillis();
                cache.cursor = 0;
            }
            fetchForYouBatchOrExpand(account, cache, prefs, callback);
        };

        // 1. General recommendations for current user
        TLMethod_channels_getChannelRecommendations generalReq = new TLMethod_channels_getChannelRecommendations();
        generalReq.flags = 0;
        cm.sendRequest(generalReq, (response, error) -> {
            collectRecs(account, response, subscribedChatIds, lock, recMap);
            if (done.incrementAndGet() == totalReqs) {
                onAllRecsDone.run();
            }
        });

        // 2. Seed recommendations based on liked + active channels
        for (int i = 0; i < seeds.size(); i++) {
            TLGen_Chat seed = seeds.get(i);
            TLMethod_channels_getChannelRecommendations seedReq = new TLMethod_channels_getChannelRecommendations();
            seedReq.flags = 1;
            TLGen_InputChannel_inputChannel inputChannel = new TLGen_InputChannel_inputChannel();
            inputChannel.channel_id = seed.id;
            inputChannel.access_hash = seed.access_hash;
            seedReq.channel = inputChannel;
            cm.sendRequest(seedReq, (response, error) -> {
                collectRecs(account, response, subscribedChatIds, lock, recMap);
                if (done.incrementAndGet() == totalReqs) {
                    onAllRecsDone.run();
                }
            });
        }
    }

    private static void collectRecs(
            int account,
            org.telegram.tgnet.TLObject response,
            HashSet<Long> subscribedChatIds,
            Object lock,
            LinkedHashMap<Long, TLGen_Chat> recMap
    ) {
        if (!(response instanceof TLGen_messages_Chats)) return;
        TLGen_messages_Chats res = (TLGen_messages_Chats) response;
        if (res.chats == null) return;
        synchronized (lock) {
            for (TLGen_Chat c : res.chats) {
                if (c != null && !subscribedChatIds.contains(c.id)
                        && !isChannelDisliked(account, c.id)
                        && ChatObject.isChannelAndNotMegaGroup(c) && c.access_hash != 0) {
                    recMap.put(c.id, c);
                }
            }
        }
    }

    private static void sortChannelsByPreference(ArrayList<TLGen_Chat> list, UserFeedPrefs prefs, boolean addJitter) {
        if (list.size() <= 1) return;
        HashMap<Long, Float> sortKeys = new HashMap<>(list.size());
        for (TLGen_Chat c : list) {
            float base = scoreChannel(prefs, c.id);
            float jitter = addJitter ? (Utilities.random.nextFloat() * 2.5f) : 0f;
            sortKeys.put(c.id, base + jitter);
        }
        Collections.sort(list, (a, b) -> Float.compare(sortKeys.get(b.id), sortKeys.get(a.id)));
    }

    private static void fetchForYouBatchOrExpand(
            int account,
            ForYouCache cache,
            UserFeedPrefs prefs,
            Utilities.Callback<TLGen_feed_ForYouFeed> callback
    ) {
        ArrayList<TLGen_Chat> batch = new ArrayList<>();
        boolean needExpand = false;
        boolean needDeepHistory = false;
        synchronized (cache) {
            while (cache.cursor < cache.channels.size() && batch.size() < FOR_YOU_BATCH_CHANNELS) {
                TLGen_Chat c = cache.channels.get(cache.cursor++);
                if (!isChannelDisliked(account, c.id)) {
                    batch.add(c);
                }
            }
            if (batch.isEmpty()) {
                if (cache.hopWaves < 2 && !cache.channels.isEmpty()) {
                    needExpand = true;
                } else if (!cache.channels.isEmpty()) {
                    needDeepHistory = true;
                }
            }
        }

        if (!batch.isEmpty()) {
            fetchForYouBatch(account, cache, prefs, batch, false, callback);
            return;
        }

        if (needExpand) {
            expandSecondHopRecommendations(account, cache, prefs, callback);
            return;
        }

        if (needDeepHistory) {
            // Reset cursor to fetch older unseen history from top channels (keeps For You infinite without Premium)
            synchronized (cache) {
                cache.cursor = 0;
                sortChannelsByPreference(cache.channels, prefs, true);
                while (cache.cursor < cache.channels.size() && batch.size() < FOR_YOU_BATCH_CHANNELS) {
                    TLGen_Chat c = cache.channels.get(cache.cursor++);
                    if (!isChannelDisliked(account, c.id)) {
                        batch.add(c);
                    }
                }
            }
            if (!batch.isEmpty()) {
                fetchForYouBatch(account, cache, prefs, batch, true, callback);
                return;
            }
        }

        // Last-resort fallback (e.g., non-Premium user with 0 subscriptions): topic search
        loadTopicFallbackFeed(account, cache, prefs, callback);
    }

    private static void expandSecondHopRecommendations(
            int account,
            ForYouCache cache,
            UserFeedPrefs prefs,
            Utilities.Callback<TLGen_feed_ForYouFeed> callback
    ) {
        ArrayList<TLGen_Chat> hopSeeds = new ArrayList<>();
        synchronized (cache) {
            cache.hopWaves++;
            for (int i = 0; i < cache.channels.size() && hopSeeds.size() < FOR_YOU_HOP_SEEDS; i++) {
                TLGen_Chat c = cache.channels.get(i);
                if (c.access_hash != 0 && !isChannelDisliked(account, c.id) && cache.expandedSeedIds.add(c.id)) {
                    hopSeeds.add(c);
                }
            }
        }

        if (hopSeeds.isEmpty()) {
            loadTopicFallbackFeed(account, cache, prefs, callback);
            return;
        }

        ArrayList<SubscribedChannel> subscribed = collectSubscribedChannels(account, false);
        HashSet<Long> subscribedChatIds = new HashSet<>();
        for (SubscribedChannel sc : subscribed) subscribedChatIds.add(sc.chat.id);

        ConnectionsManager cm = ConnectionsManager.getInstance(account);
        MessagesController mc = MessagesController.getInstance(account);
        final AtomicInteger done = new AtomicInteger(0);
        final int total = hopSeeds.size();
        final Object lock = new Object();
        final LinkedHashMap<Long, TLGen_Chat> recMap = new LinkedHashMap<>();

        for (TLGen_Chat seed : hopSeeds) {
            TLMethod_channels_getChannelRecommendations req = new TLMethod_channels_getChannelRecommendations();
            req.flags = 1;
            TLGen_InputChannel_inputChannel inputChannel = new TLGen_InputChannel_inputChannel();
            inputChannel.channel_id = seed.id;
            inputChannel.access_hash = seed.access_hash;
            req.channel = inputChannel;
            cm.sendRequest(req, (response, error) -> {
                collectRecs(account, response, subscribedChatIds, lock, recMap);
                if (done.incrementAndGet() == total) {
                    ArrayList<TLGen_Chat> added = new ArrayList<>();
                    synchronized (lock) {
                        added.addAll(recMap.values());
                    }
                    if (!added.isEmpty()) {
                        mc.putChats(added, false);
                        sortChannelsByPreference(added, prefs, true);
                        synchronized (cache) {
                            for (TLGen_Chat c : added) {
                                if (cache.channelIdSet.add(c.id)) {
                                    cache.channels.add(c);
                                }
                            }
                        }
                    }
                    fetchForYouBatchOrExpand(account, cache, prefs, callback);
                }
            });
        }
    }

    private static void loadTopicFallbackFeed(
            int account,
            ForYouCache cache,
            UserFeedPrefs prefs,
            Utilities.Callback<TLGen_feed_ForYouFeed> callback
    ) {
        ArrayList<String> queries = getTopInterestQueries(prefs);
        if (queries.isEmpty()) {
            TLGen_feed_ForYouFeed empty = new TLGen_feed_ForYouFeed();
            AndroidUtilities.runOnUIThread(() -> callback.run(empty));
            return;
        }
        String query;
        synchronized (cache) {
            query = queries.get(cache.topicCursor % queries.size());
            cache.topicCursor++;
        }
        loadSearchFeed(account, query, 24, feed -> {
            // Filter out disliked channels and hidden/seen posts
            TLGen_feed_ForYouFeed filtered = new TLGen_feed_ForYouFeed();
            filtered.chats.addAll(feed.chats);
            filtered.users.addAll(feed.users);
            for (TLGen_FeedItem item : feed.items) {
                TLRPC.Message sample = getFirstMessage(item);
                if (sample == null) continue;
                long dialogId = MessageObject.getDialogId(sample);
                if (isChannelDisliked(account, dialogId) || isPostHidden(account, dialogId, sample.id)) continue;
                String key = dialogId + ":" + sample.id;
                synchronized (cache) {
                    if (!cache.seenPostKeys.add(key)) continue;
                }
                filtered.items.add(item);
            }
            callback.run(filtered);
        });
    }

    private static void fetchForYouBatch(
            int account,
            ForYouCache cache,
            UserFeedPrefs prefs,
            ArrayList<TLGen_Chat> batch,
            boolean useOffsetId,
            Utilities.Callback<TLGen_feed_ForYouFeed> callback
    ) {
        ConnectionsManager cm = ConnectionsManager.getInstance(account);
        final Object lock = new Object();
        final ArrayList<ArrayList<TLGen_FeedItem>> perChannelItems = new ArrayList<>(batch.size());
        for (int i = 0; i < batch.size(); i++) {
            perChannelItems.add(new ArrayList<>());
        }
        final HashMap<Long, TLGen_Chat> chatsMap = new HashMap<>();
        final HashMap<Long, TLGen_User> usersMap = new HashMap<>();
        for (TLGen_Chat c : batch) {
            chatsMap.put(c.id, c);
        }

        final AtomicInteger nextIndex = new AtomicInteger(0);
        final AtomicInteger completed = new AtomicInteger(0);
        final int total = batch.size();

        Runnable finish = () -> {
            TLGen_feed_ForYouFeed feed = new TLGen_feed_ForYouFeed();
            synchronized (lock) {
                // Sort each channel's items by personalized score, then round-robin interleave
                for (ArrayList<TLGen_FeedItem> list : perChannelItems) {
                    if (list.size() > 1) {
                        Collections.sort(list, (a, b) -> Float.compare(
                                scoreMessage(prefs, getFirstMessage(b)),
                                scoreMessage(prefs, getFirstMessage(a))
                        ));
                    }
                }
                int maxLen = 0;
                for (ArrayList<TLGen_FeedItem> list : perChannelItems) {
                    if (list.size() > maxLen) maxLen = list.size();
                }
                for (int round = 0; round < maxLen; round++) {
                    for (int ch = 0; ch < perChannelItems.size(); ch++) {
                        ArrayList<TLGen_FeedItem> list = perChannelItems.get(ch);
                        if (round < list.size()) {
                            feed.items.add(list.get(round));
                        }
                    }
                }
                feed.chats.addAll(chatsMap.values());
                feed.users.addAll(usersMap.values());
            }
            if (feed.items.isEmpty() && !useOffsetId) {
                loadTopicFallbackFeed(account, cache, prefs, callback);
            } else {
                AndroidUtilities.runOnUIThread(() -> callback.run(feed));
            }
        };

        Runnable[] pump = new Runnable[1];
        pump[0] = () -> {
            int idx = nextIndex.getAndIncrement();
            if (idx >= total) {
                return;
            }
            TLGen_Chat chat = batch.get(idx);
            TLGen_InputPeer_inputPeerChannel peer = new TLGen_InputPeer_inputPeerChannel();
            peer.channel_id = chat.id;
            peer.access_hash = chat.access_hash;

            TLMethod_messages_getHistory req = new TLMethod_messages_getHistory();
            req.peer = peer;
            req.limit = FOR_YOU_POSTS_PER_CHANNEL;
            if (useOffsetId) {
                synchronized (cache) {
                    Integer minId = cache.channelMinMsgId.get(chat.id);
                    if (minId != null && minId > 1) {
                        req.offset_id = minId;
                    }
                }
            }
            cm.sendRequest(req, (response, error) -> {
                if (response instanceof TLGen_messages_Messages) {
                    TLGen_messages_Messages res = (TLGen_messages_Messages) response;
                    ArrayList<TLRPC.Message> visible = new ArrayList<>();
                    int lowestId = Integer.MAX_VALUE;
                    if (res.messages != null) {
                        for (TLRPC.Message msg : res.messages) {
                            if (msg == null || msg.id <= 0 || msg.peer_id == null) continue;
                            if (msg.id < lowestId) lowestId = msg.id;
                            if (msg instanceof TLRPC.TL_messageService || msg instanceof TLRPC.TL_messageEmpty) continue;
                            long dialogId = MessageObject.getDialogId(msg);
                            if (isChannelDisliked(account, dialogId) || isPostHidden(account, dialogId, msg.id)) continue;
                            String key = dialogId + ":" + msg.id;
                            synchronized (cache) {
                                if (!cache.seenPostKeys.add(key)) continue;
                            }
                            visible.add(msg);
                        }
                    }
                    if (lowestId < Integer.MAX_VALUE) {
                        synchronized (cache) {
                            Integer prevMin = cache.channelMinMsgId.get(chat.id);
                            if (prevMin == null || lowestId < prevMin) {
                                cache.channelMinMsgId.put(chat.id, lowestId);
                            }
                        }
                    }
                    ArrayList<TLGen_FeedItem> grouped = groupMessagesToFeedItems(visible);
                    synchronized (lock) {
                        perChannelItems.set(idx, grouped);
                        if (res.chats != null) {
                            for (TLGen_Chat c : res.chats) chatsMap.put(c.id, c);
                        }
                        if (res.users != null) {
                            for (TLGen_User u : res.users) usersMap.put(u.id, u);
                        }
                    }
                }
                if (completed.incrementAndGet() == total) {
                    finish.run();
                } else {
                    pump[0].run();
                }
            });
        };

        int initialWorkers = Math.min(FOR_YOU_CONCURRENCY, total);
        for (int i = 0; i < initialWorkers; i++) {
            pump[0].run();
        }
    }

    private static TLRPC.Message getFirstMessage(TLGen_FeedItem item) {
        if (item instanceof TLGen_FeedItem_feedItemMessage) {
            return ((TLGen_FeedItem_feedItemMessage) item).message;
        } else if (item instanceof TLGen_FeedItem_feedItemMessageGroup) {
            ArrayList<TLRPC.Message> msgs = ((TLGen_FeedItem_feedItemMessageGroup) item).messages;
            return msgs != null && !msgs.isEmpty() ? msgs.get(0) : null;
        }
        return null;
    }

    /**
     * Searches global broadcast channel posts via standard messages.searchGlobal.
     */
    public static void loadSearchFeed(
            int account,
            String query,
            int limit,
            Utilities.Callback<TLGen_feed_ForYouFeed> callback
    ) {
        if (TextUtils.isEmpty(query)) {
            TLGen_feed_ForYouFeed empty = new TLGen_feed_ForYouFeed();
            AndroidUtilities.runOnUIThread(() -> callback.run(empty));
            return;
        }
        TLMethod_messages_searchGlobal req = new TLMethod_messages_searchGlobal();
        req.flags = 2; // broadcasts_only bit
        req.broadcasts_only = true;
        req.q = query;
        req.filter = new TLGen_MessagesFilter_inputMessagesFilterEmpty();
        req.offset_peer = new TLGen_InputPeer_inputPeerEmpty();
        req.limit = Math.max(limit, 30);

        ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> {
            TLGen_feed_ForYouFeed feed = new TLGen_feed_ForYouFeed();
            if (response instanceof TLGen_messages_Messages) {
                TLGen_messages_Messages res = (TLGen_messages_Messages) response;
                feed.items.addAll(groupMessagesToFeedItems(res.messages));
                if (res.chats != null) feed.chats.addAll(res.chats);
                if (res.users != null) feed.users.addAll(res.users);
            }
            AndroidUtilities.runOnUIThread(() -> callback.run(feed));
        });
    }

    private static ArrayList<TLGen_FeedItem> groupMessagesToFeedItems(List<TLRPC.Message> messages) {
        ArrayList<TLGen_FeedItem> items = new ArrayList<>();
        if (messages == null || messages.isEmpty()) {
            return items;
        }
        LinkedHashMap<Long, TLGen_FeedItem_feedItemMessageGroup> groups = new LinkedHashMap<>();
        for (int i = 0; i < messages.size(); i++) {
            TLRPC.Message msg = messages.get(i);
            if (msg == null || msg.id <= 0 || msg.peer_id == null) continue;
            if (msg instanceof TLRPC.TL_messageService || msg instanceof TLRPC.TL_messageEmpty) continue;
            if (msg.grouped_id != 0) {
                TLGen_FeedItem_feedItemMessageGroup group = groups.get(msg.grouped_id);
                if (group == null) {
                    group = new TLGen_FeedItem_feedItemMessageGroup();
                    groups.put(msg.grouped_id, group);
                    items.add(group);
                }
                group.messages.add(msg);
            } else {
                TLGen_FeedItem_feedItemMessage item = new TLGen_FeedItem_feedItemMessage();
                item.message = msg;
                items.add(item);
            }
        }
        return items;
    }
}

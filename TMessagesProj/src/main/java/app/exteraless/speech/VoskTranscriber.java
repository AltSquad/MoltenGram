package app.exteraless.speech;

import android.text.TextUtils;

import org.json.JSONObject;
import org.telegram.messenger.FileLog;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

import app.exteraless.addons.RuntimeAddonManager;
import app.exteraless.addons.api.VoskAddonApi;

public final class VoskTranscriber {

    private static final int TARGET_RATE = AudioPcmDecoder.TARGET_RATE;

    private static final long IDLE_RELEASE_MS = 60_000;

    private static final ScheduledThreadPoolExecutor executor = createExecutor();

    private static Object cachedModel;
    private static VoskAddonApi cachedApi;
    private static String cachedCode;
    private static int activeCount;
    private static boolean pendingRelease;
    private static ScheduledFuture<?> idleRelease;

    static {
        RuntimeAddonManager.getInstance().registerPreUnloadCallback(
                RuntimeAddonManager.ADDON_VOSK,
                VoskTranscriber::releaseModel
        );
    }

    private VoskTranscriber() {
    }

    public static boolean isAddonInstalled() {
        return RuntimeAddonManager.getInstance().isInstalled(RuntimeAddonManager.ADDON_VOSK);
    }

    public static boolean isReady() {
        return isAddonInstalled() && VoskManager.isInstalled(VoskManager.getLanguage());
    }

    private static ScheduledThreadPoolExecutor createExecutor() {
        ScheduledThreadPoolExecutor scheduled = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "vosk-transcriber");
            thread.setDaemon(true);
            return thread;
        });
        scheduled.setRemoveOnCancelPolicy(true);
        return scheduled;
    }

    public static synchronized void releaseModel() {
        cancelIdleRelease();
        if (activeCount > 0) {
            pendingRelease = true;
            return;
        }
        closeModel();
    }

    private static void cancelIdleRelease() {
        if (idleRelease != null) {
            idleRelease.cancel(false);
            idleRelease = null;
        }
    }

    private static synchronized void releaseIfIdle() {
        idleRelease = null;
        if (activeCount == 0) {
            closeModel();
        }
    }

    private static synchronized Object acquireModel(String code, VoskAddonApi api) throws IOException {
        cancelIdleRelease();
        Object model = obtainModel(code, api);
        activeCount++;
        return model;
    }

    private static synchronized void releaseUse() {
        if (activeCount > 0) {
            activeCount--;
        }
        if (activeCount > 0) {
            return;
        }
        if (pendingRelease) {
            closeModel();
            return;
        }
        cancelIdleRelease();
        if (cachedModel != null) {
            try {
                idleRelease = executor.schedule(VoskTranscriber::releaseIfIdle, IDLE_RELEASE_MS, TimeUnit.MILLISECONDS);
            } catch (Exception e) {
                FileLog.e(e);
            }
        }
    }

    private static void closeModel() {
        pendingRelease = false;
        if (cachedModel != null) {
            try {
                if (cachedApi != null) {
                    cachedApi.closeModel(cachedModel);
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
            cachedModel = null;
            cachedApi = null;
            cachedCode = null;
        }
    }

    private static synchronized Object obtainModel(String code, VoskAddonApi api) throws IOException {
        if (cachedModel != null && cachedApi == api && code.equals(cachedCode)) {
            return cachedModel;
        }
        if (activeCount > 0) {
            throw new IOException("model busy");
        }
        closeModel();
        File dir = VoskManager.getModelDir(code);
        if (dir == null || !dir.exists()) {
            throw new IOException("model not installed");
        }
        cachedModel = api.openModel(dir.getAbsolutePath());
        cachedApi = api;
        cachedCode = code;
        return cachedModel;
    }

    public static void transcribe(String path, BiConsumer<String, Exception> callback) {
        executor.submit(() -> {
            try {
                String text = run(path);
                callback.accept(text, null);
            } catch (Exception e) {
                callback.accept(null, e);
            } catch (Throwable e) {
                callback.accept(null, new Exception(e));
            }
        });
    }

    private static String run(String path) throws Exception {
        if (TextUtils.isEmpty(path) || !new File(path).exists()) {
            throw new IOException("no audio file");
        }
        if (!isAddonInstalled()) {
            throw new IOException("vosk addon not installed");
        }
        VoskAddonApi api = RuntimeAddonManager.getInstance().loadVoskApi();
        String code = VoskManager.getLanguage();
        Object model = acquireModel(code, api);
        StringBuilder text = new StringBuilder();
        Object recognizer = null;
        try {
            recognizer = api.createRecognizer(model, TARGET_RATE);
            final Object rec = recognizer;
            AudioPcmDecoder.decode(path, samples -> {
                if (api.acceptWaveForm(rec, samples, samples.length)) {
                    appendResult(text, api.getResult(rec));
                }
            });
            appendResult(text, api.getFinalResult(rec));
        } finally {
            if (recognizer != null) {
                try {
                    api.closeRecognizer(recognizer);
                } catch (Throwable t) {
                    FileLog.e(t);
                }
            }
            releaseUse();
        }
        return text.toString().trim();
    }

    private static void appendResult(StringBuilder builder, String json) {
        if (TextUtils.isEmpty(json)) {
            return;
        }
        try {
            String part = new JSONObject(json).optString("text", "").trim();
            if (!part.isEmpty()) {
                if (builder.length() > 0) {
                    builder.append(' ');
                }
                builder.append(part);
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }
}

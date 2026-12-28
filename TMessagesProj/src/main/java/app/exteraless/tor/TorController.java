package app.exteraless.tor;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.exteraless.addons.RuntimeAddonManager;
import app.exteraless.addons.api.TorAddonApi;

/**
 * Built-in Tor controller backed by the optional runtime Tor addon pack
 * ({@link RuntimeAddonManager#ADDON_TOR}) loaded via {@link TorAddonApi} and {@link TorHostService}.
 */
public class TorController {

    private static volatile TorController instance;

    public static TorController getInstance() {
        if (instance == null) {
            synchronized (TorController.class) {
                if (instance == null) {
                    instance = new TorController();
                }
            }
        }
        return instance;
    }

    public static final int STATUS_STOPPED = 0;
    public static final int STATUS_STARTING = 1;
    public static final int STATUS_CONNECTING = 2;
    public static final int STATUS_CONNECTED = 3;
    public static final int STATUS_STOPPING = 4;
    public static final int STATUS_ERROR = 5;

    public static final int BRIDGE_DIRECT = 0;
    public static final int BRIDGE_CUSTOM = 1;

    public static final int DEFAULT_SOCKS_PORT = 9050;
    public static final int DEFAULT_CONTROL_PORT = 9051;

    private static final String EVENT_STATUS_CLIENT = "STATUS_CLIENT";

    private static final String DEFAULT_STUN_SERVER = "stun:stun.l.google.com:19302,stun:stun.antisip.com:3478,stun:stun.bluesip.net:3478,stun:stun.dus.net:3478,stun:stun.sonetel.com:28901,stun:stun.sonetel.net:28901,stun:stun.voipgate.com:3478,stun:stun.voys.nl:3478";
    private static final String DEFAULT_FRONT_DOMAIN = "cdn.sstatic.net,foursquare.com,github.githubassets.com";
    private static final String DEFAULT_SNOWFLAKE_BROKER = "https://snowflake-broker.torproject.net/";
    private static final String DEFAULT_AMP_CACHE = "https://amp.cloudflare.com/";

    private static final String[] DEFAULT_OBFS4_BRIDGES = new String[]{
            "obfs4 193.224.70.70:80 439FAD336D0872E77402F0B9C6FF6EB4B022B86E cert=5vW62x8hG7z5KkYf6J6k5g89z4W0Y5L9e5V1m8q9P3Y iat-mode=0",
            "obfs4 192.95.36.142:443 CDF2E852BF539BEA3DAE4F123456789012345678 cert=ks0XkP077rO6r99sS7m8k+Z1n2L3m4p5q6r7s8t9u0 iat-mode=0"
    };

    public interface Listener {
        void onStatusChanged(int status, int progress, String message);

        void onLog(String line);
    }

    public interface ExitNodeListener {
        void onExitNodeInfoUpdated(String ip, String country, String flag, long ping);
    }

    private final List<Listener> listeners = new ArrayList<>();
    private final List<ExitNodeListener> exitNodeListeners = new ArrayList<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Runnable stallWatchdogRunnable;

    private int currentStatus = STATUS_STOPPED;
    private int currentProgress = 0;
    private String currentStatusMessage = "";

    private String currentExitIp = "";
    private String currentExitCountry = "";
    private String currentExitCountryCode = "";
    private String currentExitFlag = "";
    private long currentPing = -1;
    private boolean isCheckingExitNode = false;

    private static volatile boolean torServiceLaunchedInProcess = false;
    private volatile boolean isDormant = false;
    private volatile boolean stopRequestedWhileStarting = false;
    private volatile boolean stallRetryDone = false;
    private volatile boolean serviceBound = false;

    private TorHostService boundHostService;
    private volatile TorAddonApi.TorServiceSession torSession;

    private final Object ptLock = new Object();
    private TorAddonApi.PtControllerSession ptController;
    private int ptSnowflakePort = -1;
    private int ptObfs4Port = -1;
    private int ptWebtunnelPort = -1;

    private SharedConfig.ProxyInfo previousProxy;
    private boolean previousProxyEnabled;

    private static final Pattern BOOTSTRAP_PATTERN = Pattern.compile("BOOTSTRAP PROGRESS=(\\d+)(?:.*SUMMARY=\"([^\"]+)\")?");

    private final TorAddonApi.TorStatusCallback torStatusCallback = new TorAddonApi.TorStatusCallback() {
        @Override
        public void onStatus(String status) {
            if (TorAddonApi.STATUS_STARTING.equals(status)) {
                if (currentStatus != STATUS_CONNECTING) {
                    updateStatus(STATUS_CONNECTING, Math.max(currentProgress, 15), "Запуск подсистемы Tor...");
                }
            } else if (TorAddonApi.STATUS_ON.equals(status)) {
                onTorConnected();
            } else if (TorAddonApi.STATUS_STOPPING.equals(status)) {
                updateStatus(STATUS_STOPPING, 0, "Остановка Tor...");
            } else if (TorAddonApi.STATUS_OFF.equals(status)) {
                if (currentStatus != STATUS_STOPPED) {
                    updateStatus(STATUS_STOPPED, 0, "Отключено");
                    restorePreviousProxyState();
                }
            }
        }

        @Override
        public void onError(String message) {
            postLog("Tor ошибка: " + message);
            updateStatus(STATUS_ERROR, 0, message != null ? message : "Ошибка службы Tor");
            restorePreviousProxyState();
        }
    };

    private final ServiceConnection serviceConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            if (!(service instanceof TorHostService.LocalBinder)) {
                return;
            }
            boundHostService = ((TorHostService.LocalBinder) service).getService();
            new Thread(() -> {
                try {
                    torSession = boundHostService.startTorSession(torStatusCallback);
                    if (stopRequestedWhileStarting) {
                        try {
                            torSession.stop();
                            isDormant = true;
                        } catch (Throwable ignored) {
                        }
                    }
                    setupControlConnectionFromSession();
                } catch (Throwable t) {
                    FileLog.e(t);
                    TorDiagnostics.getInstance().logThrowable("HOST_START_ERR", t);
                    postLog("Ошибка запуска Tor addon: " + t.getMessage());
                    updateStatus(STATUS_ERROR, 0, t.getMessage());
                    stopPluggableTransports();
                    restorePreviousProxyState();
                }
            }, "TorHostSessionStarter").start();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            boundHostService = null;
            torSession = null;
        }
    };

    private TorController() {
        RuntimeAddonManager.getInstance().registerPreUnloadCallback(
                RuntimeAddonManager.ADDON_TOR,
                this::prepareForAddonUninstall
        );
    }

    private SharedPreferences getPrefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("tor_config", Context.MODE_PRIVATE);
    }

    public boolean isAddonInstalled() {
        return RuntimeAddonManager.getInstance().isInstalled(RuntimeAddonManager.ADDON_TOR);
    }

    /**
     * Stops Tor (if active), releases addon references, and uninstalls the Tor runtime pack.
     *
     * @return true if native Tor libraries were loaded in this process and a restart is recommended.
     */
    public boolean uninstallAddon() {
        getPrefs().edit()
                .putBoolean("tor_enabled", false)
                .putInt("tor_rapid_starts", 0)
                .apply();
        return RuntimeAddonManager.getInstance().uninstall(RuntimeAddonManager.ADDON_TOR);
    }

    private void prepareForAddonUninstall() {
        stopStallWatchdog();
        stopRequestedWhileStarting = true;
        stopPluggableTransports();
        TorAddonApi.TorServiceSession session = torSession;
        if (session != null) {
            try {
                session.stop();
            } catch (Throwable ignored) {
            }
            torSession = null;
            isDormant = true;
        }
        Context context = ApplicationLoader.applicationContext;
        if (context != null && serviceBound) {
            try {
                context.unbindService(serviceConnection);
            } catch (Throwable ignored) {
            }
            serviceBound = false;
            boundHostService = null;
        }
        restorePreviousProxyState();
        currentExitIp = "";
        currentExitCountry = "";
        currentExitCountryCode = "";
        currentExitFlag = "";
        currentPing = -1;
        isCheckingExitNode = false;
        notifyExitNodeListeners();
        updateStatus(STATUS_STOPPED, 0, "Отключено");
    }

    public boolean isEnabled() {
        return getPrefs().getBoolean("tor_enabled", false);
    }

    public void setEnabled(boolean enabled) {
        if (enabled && !isAddonInstalled()) {
            updateStatus(STATUS_ERROR, 0, LocaleController.getString(R.string.TorAddonInstallRequired));
            return;
        }
        getPrefs().edit()
                .putBoolean("tor_enabled", enabled)
                .putInt("tor_rapid_starts", 0)
                .apply();
        if (enabled) {
            start();
        } else {
            stop();
        }
    }

    public int getBridgeType() {
        int val = getPrefs().getInt("tor_bridge_type", BRIDGE_CUSTOM);
        return val == BRIDGE_DIRECT ? BRIDGE_DIRECT : BRIDGE_CUSTOM;
    }

    public void setBridgeType(int type) {
        int finalType = type == BRIDGE_DIRECT ? BRIDGE_DIRECT : BRIDGE_CUSTOM;
        getPrefs().edit()
                .putInt("tor_bridge_type", finalType)
                .putBoolean("tor_bridge_explicitly_set", true)
                .apply();
        if (currentStatus == STATUS_CONNECTED || currentStatus == STATUS_CONNECTING) {
            reconfigureLive();
        }
    }

    public String getExitCountry() {
        return getPrefs().getString("tor_exit_country", "");
    }

    public void setExitCountry(String country) {
        getPrefs().edit().putString("tor_exit_country", country != null ? country.toLowerCase() : "").apply();
        if (torSession != null && torSession.isControlConnected()) {
            updateExitCountryViaControl(country);
        } else if (currentStatus == STATUS_CONNECTED || currentStatus == STATUS_CONNECTING) {
            reconfigureLive();
        }
    }

    public String getCustomBridges() {
        return getPrefs().getString("tor_custom_bridges", "");
    }

    public void setCustomBridges(String bridges) {
        getPrefs().edit().putString("tor_custom_bridges", bridges != null ? bridges : "").apply();
        if (getBridgeType() == BRIDGE_CUSTOM && (currentStatus == STATUS_CONNECTED || currentStatus == STATUS_CONNECTING)) {
            reconfigureLive();
        }
    }

    public String getEffectiveBridges() {
        String custom = getCustomBridges();
        if (!TextUtils.isEmpty(custom.trim())) {
            return custom.trim();
        }
        StringBuilder sb = new StringBuilder();
        for (String b : DEFAULT_OBFS4_BRIDGES) {
            sb.append(b).append("\n");
        }
        return sb.toString().trim();
    }

    public int getStatus() {
        return currentStatus;
    }

    public int getProgress() {
        return currentProgress;
    }

    public String getStatusMessage() {
        return currentStatusMessage;
    }

    public void addListener(Listener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
            listener.onStatusChanged(currentStatus, currentProgress, currentStatusMessage);
        }
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public void addExitNodeListener(ExitNodeListener listener) {
        if (!exitNodeListeners.contains(listener)) {
            exitNodeListeners.add(listener);
            listener.onExitNodeInfoUpdated(currentExitIp, currentExitCountry, currentExitFlag, currentPing);
        }
    }

    public void removeExitNodeListener(ExitNodeListener listener) {
        exitNodeListeners.remove(listener);
    }

    private void notifyExitNodeListeners() {
        mainHandler.post(() -> {
            for (ExitNodeListener l : new ArrayList<>(exitNodeListeners)) {
                l.onExitNodeInfoUpdated(currentExitIp, currentExitCountry, currentExitFlag, currentPing);
            }
        });
    }

    public String getExitNodeIp() {
        return currentExitIp;
    }

    public String getExitNodeCountry() {
        return currentExitCountry;
    }

    public String getExitNodeCountryCode() {
        return currentExitCountryCode;
    }

    public String getExitNodeFlag() {
        return currentExitFlag;
    }

    public long getExitNodePing() {
        return currentPing;
    }

    public boolean isCheckingExitNode() {
        return isCheckingExitNode;
    }

    public static String getCountryFlag(String countryCode) {
        if (TextUtils.isEmpty(countryCode) || countryCode.length() != 2) return "🌐";
        try {
            int firstChar = Character.toUpperCase(countryCode.charAt(0)) - 'A' + 0x1F1E6;
            int secondChar = Character.toUpperCase(countryCode.charAt(1)) - 'A' + 0x1F1E6;
            return new String(Character.toChars(firstChar)) + new String(Character.toChars(secondChar));
        } catch (Exception e) {
            return "🌐";
        }
    }

    private int getActiveSocksPort() {
        TorAddonApi.TorServiceSession session = torSession;
        if (session != null) {
            int sp = session.getSocksPort();
            if (sp > 0) {
                return sp;
            }
        }
        return DEFAULT_SOCKS_PORT;
    }

    public void checkExitNodeInfo() {
        if (currentStatus != STATUS_CONNECTED || isCheckingExitNode) {
            return;
        }
        isCheckingExitNode = true;
        notifyExitNodeListeners();

        new Thread(() -> {
            int port = getActiveSocksPort();
            Proxy proxy = new Proxy(Proxy.Type.SOCKS, new InetSocketAddress("127.0.0.1", port));
            String fetchedIp = null;
            String fetchedCountry = null;
            String fetchedCode = null;
            String fetchedFlag = null;
            long pingMs = -1;

            try {
                long start = SystemClock.elapsedRealtime();
                URL url = new URL("https://ipwho.is/");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection(proxy);
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                if (conn.getResponseCode() == 200) {
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                        StringBuilder sb = new StringBuilder();
                        String line;
                        while ((line = reader.readLine()) != null) sb.append(line);
                        JSONObject json = new JSONObject(sb.toString());
                        if (json.optBoolean("success", true)) {
                            fetchedIp = json.optString("ip");
                            fetchedCountry = json.optString("country");
                            fetchedCode = json.optString("country_code");
                            JSONObject flagObj = json.optJSONObject("flag");
                            if (flagObj != null) {
                                fetchedFlag = flagObj.optString("emoji");
                            }
                            pingMs = SystemClock.elapsedRealtime() - start;
                        }
                    }
                }
                conn.disconnect();
            } catch (Exception e) {
                FileLog.e("ipwho.is check failed: " + e.getMessage());
            }

            if (TextUtils.isEmpty(fetchedIp)) {
                try {
                    long start = SystemClock.elapsedRealtime();
                    URL url = new URL("http://ip-api.com/json");
                    HttpURLConnection conn = (HttpURLConnection) url.openConnection(proxy);
                    conn.setConnectTimeout(5000);
                    conn.setReadTimeout(5000);
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0");
                    if (conn.getResponseCode() == 200) {
                        try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                            StringBuilder sb = new StringBuilder();
                            String line;
                            while ((line = reader.readLine()) != null) sb.append(line);
                            JSONObject json = new JSONObject(sb.toString());
                            if ("success".equalsIgnoreCase(json.optString("status"))) {
                                fetchedIp = json.optString("query");
                                fetchedCountry = json.optString("country");
                                fetchedCode = json.optString("countryCode");
                                pingMs = SystemClock.elapsedRealtime() - start;
                            }
                        }
                    }
                    conn.disconnect();
                } catch (Exception e) {
                    FileLog.e("ip-api.com check failed: " + e.getMessage());
                }
            }

            if (TextUtils.isEmpty(fetchedFlag) && !TextUtils.isEmpty(fetchedCode)) {
                fetchedFlag = getCountryFlag(fetchedCode);
            }

            final String finalIp = fetchedIp;
            final String finalCountry = fetchedCountry;
            final String finalCode = fetchedCode;
            final String finalFlag = !TextUtils.isEmpty(fetchedFlag) ? fetchedFlag : "🌐";
            final long finalPing = pingMs;

            mainHandler.post(() -> {
                isCheckingExitNode = false;
                if (!TextUtils.isEmpty(finalIp)) {
                    currentExitIp = finalIp;
                    currentExitCountry = finalCountry != null ? finalCountry : "";
                    currentExitCountryCode = finalCode != null ? finalCode : "";
                    currentExitFlag = finalFlag;
                    currentPing = finalPing;
                }
                notifyExitNodeListeners();
            });
        }, "TorExitNodeChecker").start();
    }

    private void startStallWatchdog() {
        stopStallWatchdog();
        stallWatchdogRunnable = () -> {
            if (currentStatus == STATUS_CONNECTING && currentProgress <= 15) {
                int bridge = getBridgeType();
                TorAddonApi.TorServiceSession session = torSession;
                if (bridge == BRIDGE_DIRECT) {
                    postLog("Обнаружена блокировка прямого подключения Tor. Автоматическое переключение на мосты...");
                    setBridgeType(BRIDGE_CUSTOM);
                } else if (!stallRetryDone && session != null && session.isControlConnected()) {
                    stallRetryDone = true;
                    postLog("Таймаут первичного рукопожатия Tor. Перезапуск мостов без остановки libtor...");
                    reconfigureLive();
                } else {
                    postLog("Таймаут первичного рукопожатия Tor. Ожидание соединения...");
                    if (session != null && session.isControlConnected() && !isDormant) {
                        new Thread(() -> {
                            try {
                                session.signal("ACTIVE");
                            } catch (Throwable ignored) {
                            }
                        }, "TorActivePoke").start();
                    }
                }
            }
        };
        mainHandler.postDelayed(stallWatchdogRunnable, 18000);
    }

    private void stopStallWatchdog() {
        if (stallWatchdogRunnable != null) {
            mainHandler.removeCallbacks(stallWatchdogRunnable);
            stallWatchdogRunnable = null;
        }
    }

    private void updateStatus(int status, int progress, String message) {
        currentStatus = status;
        currentProgress = progress;
        currentStatusMessage = message != null ? message : "";
        TorDiagnostics.getInstance().logEvent("STATUS", "State " + status + " (" + progress + "%): " + currentStatusMessage);
        if (progress > 15 || status == STATUS_CONNECTED || status == STATUS_STOPPED || status == STATUS_ERROR) {
            stopStallWatchdog();
        }
        mainHandler.post(() -> {
            for (Listener l : new ArrayList<>(listeners)) {
                try {
                    l.onStatusChanged(status, progress, currentStatusMessage);
                } catch (Throwable t) {
                    FileLog.e(t);
                }
            }
        });
    }

    private void postLog(String log) {
        TorDiagnostics.getInstance().logEvent("TOR_LOG", log);
        mainHandler.post(() -> {
            for (Listener l : new ArrayList<>(listeners)) {
                try {
                    l.onLog(log);
                } catch (Throwable t) {
                    FileLog.e(t);
                }
            }
        });
    }

    public synchronized void start() {
        if (currentStatus == STATUS_STARTING || currentStatus == STATUS_CONNECTING
                || currentStatus == STATUS_CONNECTED || currentStatus == STATUS_STOPPING) {
            return;
        }
        if (!isAddonInstalled()) {
            updateStatus(STATUS_ERROR, 0, LocaleController.getString(R.string.TorAddonInstallRequired));
            return;
        }
        stopRequestedWhileStarting = false;
        stallRetryDone = false;

        SharedPreferences prefs = getPrefs();
        long now = System.currentTimeMillis();
        long lastStart = prefs.getLong("tor_last_start_ts", 0);
        int rapidStarts = prefs.getInt("tor_rapid_starts", 0);

        if (!torServiceLaunchedInProcess) {
            if (now - lastStart < 30000) {
                rapidStarts++;
            } else {
                rapidStarts = 1;
            }
            prefs.edit()
                    .putLong("tor_last_start_ts", now)
                    .putInt("tor_rapid_starts", rapidStarts)
                    .apply();
        } else {
            rapidStarts = 0;
        }

        TorDiagnostics.getInstance().logEvent("START", "Tor start initiated (rapid attempt=" + rapidStarts + ", alreadyLaunched=" + torServiceLaunchedInProcess + ")");

        if (rapidStarts >= 3) {
            TorDiagnostics.getInstance().logEvent("CRASH_GUARD", "Rapid crash loop detected (" + rapidStarts + " attempts). Auto-disabling Tor.");
            prefs.edit()
                    .putBoolean("tor_enabled", false)
                    .putInt("tor_rapid_starts", 0)
                    .apply();
            updateStatus(STATUS_ERROR, 0, "Tor автоматически отключен из-за повторных сбоев при запуске");
            return;
        }

        final boolean shouldPurgeCache = rapidStarts >= 2 && !torServiceLaunchedInProcess;
        updateStatus(STATUS_STARTING, 5, "Инициализация Tor...");
        savePreviousProxyState();

        new Thread(() -> {
            try {
                Context context = ApplicationLoader.applicationContext;
                File ptStateDir = new File(context.getFilesDir(), "pt_state");
                if (!ptStateDir.exists()) {
                    ptStateDir.mkdirs();
                }

                TorAddonApi api = RuntimeAddonManager.getInstance().loadTorApi();

                // Tor (libtor.so / TorService) is NOT re-entrant in the same OS process:
                // calling tor_run_main() twice aborts in pubsub_install / subsystems_add_pubsub_upto.
                if (torServiceLaunchedInProcess) {
                    int bridgeType = getBridgeType();
                    TorAddonApi.TorServiceSession session = torSession;
                    if (session != null && session.isControlConnected()) {
                        startPluggableTransports(api, ptStateDir, bridgeType);
                        generateTorrc(context, api, bridgeType);
                        updateStatus(STATUS_CONNECTING, 15, "Возобновление подключения Tor...");
                        isDormant = false;
                        applyLiveConfigAndResume(session, bridgeType);
                        return;
                    }
                    if (session != null) {
                        startPluggableTransports(api, ptStateDir, bridgeType);
                        generateTorrc(context, api, bridgeType);
                        updateStatus(STATUS_CONNECTING, 15, "Подключение к сети Tor...");
                        setupControlConnectionFromSession();
                        startStallWatchdog();
                        return;
                    }
                    String msg = LocaleController.getString(R.string.TorAddonRestartToReconnect);
                    TorDiagnostics.getInstance().logEvent("SINGLETON_GUARD", "Skipped duplicate TorService start in same process to prevent libtor SIGABRT");
                    postLog(msg);
                    updateStatus(STATUS_ERROR, 0, msg);
                    restorePreviousProxyState();
                    return;
                }

                if (shouldPurgeCache) {
                    purgeTorCache(context);
                } else {
                    cleanupStaleControlSocket(context);
                }

                int bridgeType = getBridgeType();
                startPluggableTransports(api, ptStateDir, bridgeType);
                generateTorrc(context, api, bridgeType);

                torServiceLaunchedInProcess = true;
                isDormant = false;
                Intent serviceIntent = new Intent(context, TorHostService.class);
                serviceIntent.setAction(TorHostService.ACTION_START);
                try {
                    context.startService(serviceIntent);
                } catch (Throwable t) {
                    FileLog.e("TorHostService startService failed, relying on bindService: " + t.getMessage());
                }
                serviceBound = context.bindService(serviceIntent, serviceConnection, Context.BIND_AUTO_CREATE);
                updateStatus(STATUS_CONNECTING, 15, "Подключение к сети Tor...");
                startStallWatchdog();
            } catch (Throwable e) {
                FileLog.e(e);
                TorDiagnostics.getInstance().logThrowable("START_ERR", e);
                postLog("Ошибка старта Tor: " + e.getMessage());
                updateStatus(STATUS_ERROR, 0, e.getMessage());
                stopPluggableTransports();
                restorePreviousProxyState();
            }
        }, "TorStarter").start();
    }

    public synchronized void stop() {
        if (currentStatus == STATUS_STOPPED || currentStatus == STATUS_STOPPING) {
            return;
        }

        stopStallWatchdog();
        stopRequestedWhileStarting = true;
        updateStatus(STATUS_STOPPING, 0, "Остановка Tor...");

        new Thread(() -> {
            try {
                TorAddonApi.TorServiceSession session = torSession;
                if (session != null && session.isControlConnected()) {
                    try {
                        session.setConf("DisableNetwork", "1");
                        isDormant = true;
                        TorDiagnostics.getInstance().logEvent("STOP", "Tor paused via DisableNetwork=1 (avoiding non-reentrant libtor restart)");
                    } catch (Throwable t) {
                        FileLog.e("Tor DisableNetwork=1 failed: " + t.getMessage());
                    }
                }
                stopPluggableTransports();
                restorePreviousProxyState();

                currentExitIp = "";
                currentExitCountry = "";
                currentExitCountryCode = "";
                currentExitFlag = "";
                currentPing = -1;
                isCheckingExitNode = false;
                notifyExitNodeListeners();

                updateStatus(STATUS_STOPPED, 0, "Отключено");
            } catch (Exception e) {
                FileLog.e(e);
                updateStatus(STATUS_STOPPED, 0, "Отключено");
            }
        }, "TorStopper").start();
    }

    public void restart() {
        reconfigureLive();
    }

    private void reconfigureLive() {
        new Thread(() -> {
            try {
                if (!isAddonInstalled()) {
                    updateStatus(STATUS_ERROR, 0, LocaleController.getString(R.string.TorAddonInstallRequired));
                    return;
                }
                Context context = ApplicationLoader.applicationContext;
                if (context == null) {
                    return;
                }
                File ptStateDir = new File(context.getFilesDir(), "pt_state");
                if (!ptStateDir.exists()) {
                    ptStateDir.mkdirs();
                }
                TorAddonApi api = RuntimeAddonManager.getInstance().loadTorApi();
                int bridgeType = getBridgeType();
                stopRequestedWhileStarting = false;
                startPluggableTransports(api, ptStateDir, bridgeType);
                generateTorrc(context, api, bridgeType);

                TorAddonApi.TorServiceSession session = torSession;
                if (session != null && session.isControlConnected()) {
                    isDormant = false;
                    updateStatus(STATUS_CONNECTING, Math.max(currentProgress, 15), "Применение настроек Tor...");
                    applyLiveConfigAndResume(session, bridgeType);
                } else if (!torServiceLaunchedInProcess) {
                    start();
                } else if (session != null) {
                    setupControlConnectionFromSession();
                    startStallWatchdog();
                } else {
                    String msg = LocaleController.getString(R.string.TorAddonRestartToReconnect);
                    TorDiagnostics.getInstance().logEvent("SINGLETON_GUARD", "Skipped TorService restart in same process to prevent libtor SIGABRT");
                    postLog(msg);
                    updateStatus(STATUS_ERROR, 0, msg);
                    restorePreviousProxyState();
                }
            } catch (Throwable t) {
                FileLog.e(t);
                TorDiagnostics.getInstance().logThrowable("RECONF_ERR", t);
                postLog("Ошибка применения настроек Tor: " + t.getMessage());
            }
        }, "TorReconfigurer").start();
    }

    private void applyLiveConfigAndResume(TorAddonApi.TorServiceSession session, int bridgeType) {
        List<String> kvList = new ArrayList<>();
        if (bridgeType == BRIDGE_CUSTOM) {
            String bridges = getEffectiveBridges();
            if (!TextUtils.isEmpty(bridges)) {
                kvList.add("UseBridges 1");
                if (ptObfs4Port > 0) {
                    kvList.add("ClientTransportPlugin obfs4 socks5 127.0.0.1:" + ptObfs4Port);
                }
                if (ptSnowflakePort > 0) {
                    kvList.add("ClientTransportPlugin snowflake socks5 127.0.0.1:" + ptSnowflakePort);
                }
                if (ptWebtunnelPort > 0) {
                    kvList.add("ClientTransportPlugin webtunnel socks5 127.0.0.1:" + ptWebtunnelPort);
                }
                String[] lines = bridges.split("\\r?\\n");
                for (String line : lines) {
                    String trimmed = line.trim();
                    if (!trimmed.isEmpty()) {
                        if (trimmed.toLowerCase().startsWith("bridge ")) {
                            kvList.add("Bridge " + trimmed.substring(7).trim());
                        } else {
                            kvList.add("Bridge " + trimmed);
                        }
                    }
                }
            } else {
                kvList.add("UseBridges 0");
            }
        } else {
            kvList.add("UseBridges 0");
        }
        try {
            session.setConf(kvList);
        } catch (Throwable t) {
            FileLog.e("Tor live setConf(bridges) failed: " + t.getMessage());
            TorDiagnostics.getInstance().logThrowable("RECONF_BRIDGES_ERR", t);
        }
        try {
            String country = getExitCountry();
            if (TextUtils.isEmpty(country)) {
                session.setConf("ExitNodes", "");
                session.setConf("StrictNodes", "0");
            } else {
                session.setConf("ExitNodes", "{" + country.toLowerCase() + "}");
                session.setConf("StrictNodes", "1");
            }
        } catch (Throwable t) {
            FileLog.e("Tor live setConf(exit) failed: " + t.getMessage());
        }
        try {
            session.setConf("DisableNetwork", "0");
            session.signal("NEWNYM");
        } catch (Throwable t) {
            FileLog.e("Tor resume DisableNetwork=0 failed: " + t.getMessage());
            TorDiagnostics.getInstance().logThrowable("RESUME_ERR", t);
        }
        startStallWatchdog();
        try {
            String phase = session.getInfo("status/bootstrap-phase");
            if (phase != null && phase.contains("PROGRESS=100")) {
                onTorConnected();
            }
        } catch (Throwable ignored) {
        }
    }

    public void newIdentity() {
        new Thread(() -> {
            try {
                TorAddonApi.TorServiceSession session = torSession;
                if (session != null && session.isControlConnected()) {
                    session.signal("NEWNYM");
                    postLog("Смена цепи Tor: получена новая личность");
                    mainHandler.post(() -> AndroidUtilities.runOnUIThread(() ->
                            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged)));
                }
                mainHandler.postDelayed(this::checkExitNodeInfo, 1500);
            } catch (Exception e) {
                FileLog.e(e);
            }
        }, "TorNewNym").start();
    }

    private void setupControlConnectionFromSession() {
        new Thread(() -> {
            try {
                for (int i = 0; i < 60; i++) {
                    TorAddonApi.TorServiceSession session = torSession;
                    if (session != null && session.isControlConnected()) {
                        TorDiagnostics.getInstance().logEvent("CONTROL", "TorControlConnection obtained from TorAddon session");
                        boolean attached = session.attachControlListener((keyword, data) -> {
                            try {
                                postLog(keyword + ": " + data);
                                if (EVENT_STATUS_CLIENT.equals(keyword) && data != null) {
                                    Matcher matcher = BOOTSTRAP_PATTERN.matcher(data);
                                    if (matcher.find()) {
                                        int progress = Integer.parseInt(matcher.group(1));
                                        String summary = matcher.group(2);
                                        updateStatus(STATUS_CONNECTING, progress, summary != null ? summary : "Подключение: " + progress + "%");
                                        if (progress == 100) {
                                            onTorConnected();
                                        }
                                    }
                                }
                            } catch (Throwable t) {
                                TorDiagnostics.getInstance().logThrowable("EVENT_ERR", t);
                            }
                        });
                        if (attached) {
                            postLog("Tor Control connection успешно подключен");
                        }
                        if (stopRequestedWhileStarting) {
                            try {
                                session.setConf("DisableNetwork", "1");
                                isDormant = true;
                            } catch (Throwable ignored) {
                            }
                        }
                        break;
                    }
                    Thread.sleep(150);
                }
            } catch (Throwable e) {
                FileLog.e(e);
                TorDiagnostics.getInstance().logThrowable("CONTROL_ERR", e);
            }
        }, "TorControlAttacher").start();
    }

    private void onTorConnected() {
        if (stopRequestedWhileStarting || isDormant) {
            return;
        }
        getPrefs().edit().putInt("tor_rapid_starts", 0).apply();
        TorDiagnostics.getInstance().logEvent("HEALTH", "Tor connected successfully (100%)");

        int port = getActiveSocksPort();
        updateStatus(STATUS_CONNECTED, 100, "Подключено к Tor");
        final int finalPort = port;
        AndroidUtilities.runOnUIThread(() -> {
            SharedConfig.ProxyInfo torProxy = new SharedConfig.ProxyInfo("127.0.0.1", finalPort, "", "", "");
            SharedConfig.currentProxy = torProxy;
            SharedConfig.setProxyEnable(true);
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
        });
        checkExitNodeInfo();
    }

    private void startPluggableTransports(TorAddonApi api, File ptStateDir, int bridgeType) {
        synchronized (ptLock) {
            stopPluggableTransportsLocked();
            if (bridgeType == BRIDGE_DIRECT) {
                return;
            }

            try {
                String bridges = getEffectiveBridges();
                boolean needSnowflake = bridges.contains("snowflake");
                boolean needWebtunnel = bridges.contains("webtunnel");
                boolean needObfs4 = bridges.contains("obfs4") || (!needSnowflake && !needWebtunnel);

                ptController = api.createPtController(ptStateDir.getAbsolutePath(), true, false, "INFO");

                if (needSnowflake) {
                    ptController.setSnowflakeIceServers(DEFAULT_STUN_SERVER);
                    ptController.setSnowflakeFrontDomains(DEFAULT_FRONT_DOMAIN);
                    ptController.setSnowflakeBrokerUrl(DEFAULT_SNOWFLAKE_BROKER);
                    ptController.setSnowflakeAmpCacheUrl(DEFAULT_AMP_CACHE);
                    ptController.start("snowflake", "");
                    ptSnowflakePort = ptController.port("snowflake");
                    postLog("Snowflake запущен на локальном порту " + ptSnowflakePort);
                }

                if (needWebtunnel) {
                    try {
                        ptController.start("webtunnel", "");
                        ptWebtunnelPort = ptController.port("webtunnel");
                        postLog("WebTunnel запущен на локальном порту " + ptWebtunnelPort);
                    } catch (Throwable t) {
                        FileLog.e(t);
                        postLog("Предупреждение запуска webtunnel: " + t.getMessage());
                    }
                }

                if (needObfs4) {
                    ptController.start("obfs4", "");
                    ptObfs4Port = ptController.port("obfs4");
                    postLog("obfs4 запущен на локальном порту " + ptObfs4Port);
                }
            } catch (Throwable t) {
                FileLog.e(t);
                postLog("Предупреждение запуска моста: " + t.getMessage());
            }
        }
    }

    private void stopPluggableTransports() {
        synchronized (ptLock) {
            stopPluggableTransportsLocked();
        }
    }

    private void stopPluggableTransportsLocked() {
        if (ptController != null) {
            try {
                if (ptSnowflakePort > 0) {
                    ptController.stop("snowflake");
                }
            } catch (Exception ignored) {
            }
            try {
                if (ptWebtunnelPort > 0) {
                    ptController.stop("webtunnel");
                }
            } catch (Exception ignored) {
            }
            try {
                if (ptObfs4Port > 0) {
                    ptController.stop("obfs4");
                }
            } catch (Exception ignored) {
            }
            ptController = null;
            ptSnowflakePort = -1;
            ptWebtunnelPort = -1;
            ptObfs4Port = -1;
        }
    }

    private static void cleanupStaleControlSocket(Context context) {
        if (context == null) return;
        try {
            File torDir = context.getDir("TorService", Context.MODE_PRIVATE);
            if (torDir != null && torDir.exists()) {
                File sock = new File(new File(torDir, "data"), "control.socket");
                if (sock.exists()) {
                    sock.delete();
                }
            }
        } catch (Throwable ignored) {
        }
    }

    public static void purgeTorCache(Context context) {
        if (context == null) return;
        try {
            File torDir = context.getDir("TorService", Context.MODE_PRIVATE);
            if (torDir != null && torDir.exists()) {
                File dataDir = new File(torDir, "data");
                if (dataDir.exists()) {
                    File[] files = dataDir.listFiles();
                    if (files != null) {
                        for (File f : files) {
                            String name = f.getName();
                            if (name.startsWith("cached-") || name.startsWith("unverified-") || name.startsWith("diff-cache") || name.equals("control.socket")) {
                                f.delete();
                            }
                        }
                    }
                }
            }
            File cacheDir = new File(context.getCacheDir(), "TorService");
            if (cacheDir != null && cacheDir.exists()) {
                File[] files = cacheDir.listFiles();
                if (files != null) {
                    for (File f : files) {
                        f.delete();
                    }
                }
            }
            File standaloneDir = new File(context.getFilesDir(), "tor");
            if (standaloneDir != null && standaloneDir.exists()) {
                File[] files = standaloneDir.listFiles();
                if (files != null) {
                    for (File f : files) {
                        String name = f.getName();
                        if (name.startsWith("cached-") || name.startsWith("unverified-") || name.startsWith("diff-cache")) {
                            f.delete();
                        }
                    }
                }
            }
            TorDiagnostics.getInstance().logEvent("CLEANUP", "Tor cache files purged");
        } catch (Throwable t) {
            TorDiagnostics.getInstance().logThrowable("CLEANUP_ERR", t);
        }
    }

    private File generateTorrc(Context context, TorAddonApi api, int bridgeType) throws Exception {
        File torrcFile = api.getTorrc(context);
        File parent = torrcFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }

        try (PrintWriter writer = new PrintWriter(new FileOutputStream(torrcFile))) {
            writer.println("SocksPort 127.0.0.1:" + DEFAULT_SOCKS_PORT + " IsolateDestAddr");
            writer.println("KeepalivePeriod 45");
            writer.println("Log notice stdout");

            writer.println("ClientOnly 1");
            writer.println("AvoidDiskWrites 1");
            writer.println("UseMicrodescriptors 1");
            writer.println("NumEntryGuards 3");
            writer.println("NumDirectoryGuards 2");
            writer.println("CircuitBuildTimeout 15");
            writer.println("LearnCircuitBuildTimeout 1");
            writer.println("OptimisticData 1");
            writer.println("ConnectionPadding 0");
            writer.println("ReducedConnectionPadding 1");
            writer.println("DormantCanceledByStartup 1");
            writer.println("DormantOnFirstStartup 0");
            writer.println("MaxCircuitDirtiness 600");
            writer.println("NewCircuitPeriod 30");

            String country = getExitCountry();
            if (!TextUtils.isEmpty(country)) {
                writer.println("ExitNodes {" + country.toLowerCase() + "}");
                writer.println("StrictNodes 1");
            }

            if (bridgeType == BRIDGE_CUSTOM) {
                String bridges = getEffectiveBridges();
                if (!TextUtils.isEmpty(bridges)) {
                    writer.println("UseBridges 1");
                    if (ptObfs4Port > 0) {
                        writer.println("ClientTransportPlugin obfs4 socks5 127.0.0.1:" + ptObfs4Port);
                    }
                    if (ptSnowflakePort > 0) {
                        writer.println("ClientTransportPlugin snowflake socks5 127.0.0.1:" + ptSnowflakePort);
                    }
                    if (ptWebtunnelPort > 0) {
                        writer.println("ClientTransportPlugin webtunnel socks5 127.0.0.1:" + ptWebtunnelPort);
                    }
                    String[] lines = bridges.split("\\r?\\n");
                    for (String line : lines) {
                        String trimmed = line.trim();
                        if (!trimmed.isEmpty()) {
                            if (!trimmed.toLowerCase().startsWith("bridge ")) {
                                writer.println("Bridge " + trimmed);
                            } else {
                                writer.println(trimmed);
                            }
                        }
                    }
                }
            }
        }
        return torrcFile;
    }

    private void updateExitCountryViaControl(String country) {
        new Thread(() -> {
            try {
                TorAddonApi.TorServiceSession session = torSession;
                if (session != null && session.isControlConnected()) {
                    if (TextUtils.isEmpty(country)) {
                        session.setConf("ExitNodes", "");
                        session.setConf("StrictNodes", "0");
                    } else {
                        session.setConf("ExitNodes", "{" + country.toLowerCase() + "}");
                        session.setConf("StrictNodes", "1");
                    }
                    postLog("Выходной узел обновлен: " + (TextUtils.isEmpty(country) ? "Авто" : country.toUpperCase()));
                }
            } catch (Exception e) {
                FileLog.e(e);
            }
        }).start();
    }

    private void savePreviousProxyState() {
        previousProxy = SharedConfig.currentProxy;
        previousProxyEnabled = SharedConfig.isProxyEnabled();
    }

    private void restorePreviousProxyState() {
        AndroidUtilities.runOnUIThread(() -> {
            int activePort = getActiveSocksPort();
            if (SharedConfig.currentProxy != null &&
                    "127.0.0.1".equals(SharedConfig.currentProxy.address) &&
                    (SharedConfig.currentProxy.port == DEFAULT_SOCKS_PORT || SharedConfig.currentProxy.port == activePort)) {
                SharedConfig.currentProxy = previousProxy;
                SharedConfig.setProxyEnable(previousProxyEnabled && previousProxy != null);
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
            }
        });
    }
}

package app.exteraless.addons.tor;

import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.IBinder;

import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import net.freehaven.tor.control.TorControlCommands;
import net.freehaven.tor.control.TorControlConnection;

import org.torproject.jni.TorService;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import app.exteraless.addons.api.TorAddonApi;

public final class TorAddonEntry implements TorAddonApi {

    private static volatile boolean libsLoaded = false;

    public TorAddonEntry() {
    }

    @Override
    public void init(String nativeLibDir) {
        if (libsLoaded || nativeLibDir == null || nativeLibDir.isEmpty()) {
            return;
        }
        synchronized (TorAddonEntry.class) {
            if (libsLoaded) {
                return;
            }
            loadIfPresent(nativeLibDir, "libc++_shared.so");
            loadIfPresent(nativeLibDir, "libtor.so");
            loadIfPresent(nativeLibDir, "libgojni.so");
            libsLoaded = true;
        }
    }

    private static void loadIfPresent(String dir, String fileName) {
        File so = new File(dir, fileName);
        if (so.isFile()) {
            System.load(so.getAbsolutePath());
        }
    }

    @Override
    public TorServiceSession createTorSession(Service hostService, TorStatusCallback callback) {
        return new EmbeddedTorSession(hostService, callback);
    }

    @Override
    public PtControllerSession createPtController(String stateDir, boolean enableLogging, boolean unsafeLogging, String logLevel) throws Exception {
        IPtProxy.Controller controller = new IPtProxy.Controller(stateDir, enableLogging, unsafeLogging, logLevel, null);
        return new PtControllerWrapper(controller);
    }

    @Override
    public File getTorrc(Context context) {
        return TorService.getTorrc(context);
    }

    private static final class EmbeddedTorService extends TorService {
        private final Service hostService;

        EmbeddedTorService(Service hostService) {
            this.hostService = hostService;
        }

        void attach(Context ctx) {
            attachBaseContext(ctx);
        }

        @Override
        public void stopSelf() {
            if (hostService != null) {
                hostService.stopSelf();
            }
        }

        @Override
        public void stopSelf(int startId) {
            if (hostService != null) {
                hostService.stopSelf(startId);
            }
        }

        @Override
        public boolean stopSelfResult(int startId) {
            return hostService != null && hostService.stopSelfResult(startId);
        }
    }

    private static final class EmbeddedTorSession implements TorServiceSession {
        private final Service hostService;
        private final TorStatusCallback callback;
        private EmbeddedTorService torService;
        private BroadcastReceiver statusReceiver;
        private boolean receiverRegistered;
        private boolean started;
        private volatile TorControlConnection attachedConnection;

        EmbeddedTorSession(Service hostService, TorStatusCallback callback) {
            this.hostService = hostService;
            this.callback = callback;
        }

        @Override
        public synchronized void start() {
            if (started) {
                return;
            }
            registerReceiver();
            torService = new EmbeddedTorService(hostService);
            torService.attach(hostService);
            torService.onCreate();
            Intent intent = new Intent(hostService, TorService.class);
            intent.setAction(TorService.ACTION_START);
            torService.onStartCommand(intent, 0, 1);
            IBinder binder = torService.onBind(intent);
            if (binder instanceof TorService.LocalBinder) {
                torService = (EmbeddedTorService) ((TorService.LocalBinder) binder).getService();
            }
            started = true;
        }

        @Override
        public synchronized void stop() {
            if (!started || torService == null) {
                return;
            }
            try {
                TorControlConnection conn = torService.getTorControlConnection();
                if (conn != null) {
                    conn.setConf("DisableNetwork", "1");
                }
            } catch (Throwable ignored) {
            }
        }

        @Override
        public synchronized void destroy() {
            unregisterReceiver();
            attachedConnection = null;
            if (torService != null) {
                try {
                    torService.onDestroy();
                } catch (Throwable ignored) {
                }
                torService = null;
            }
            started = false;
        }

        @Override
        public int getSocksPort() {
            EmbeddedTorService svc = torService;
            if (svc == null) {
                return -1;
            }
            try {
                return svc.getSocksPort();
            } catch (Throwable ignored) {
                return -1;
            }
        }

        @Override
        public boolean isControlConnected() {
            return getControlConnection() != null;
        }

        private TorControlConnection getControlConnection() {
            EmbeddedTorService svc = torService;
            if (svc == null) {
                return null;
            }
            try {
                return svc.getTorControlConnection();
            } catch (Throwable ignored) {
                return null;
            }
        }

        @Override
        public boolean attachControlListener(RawEventCallback eventCallback) {
            TorControlConnection conn = getControlConnection();
            if (conn == null) {
                return false;
            }
            if (conn == attachedConnection) {
                return true;
            }
            try {
                conn.setEvents(Arrays.asList(
                        TorControlCommands.EVENT_STATUS_CLIENT,
                        TorControlCommands.EVENT_NOTICE_MSG,
                        TorControlCommands.EVENT_WARN_MSG,
                        TorControlCommands.EVENT_ERR_MSG
                ));
                conn.addRawEventListener((keyword, data) -> {
                    if (eventCallback != null) {
                        eventCallback.onEvent(keyword, data);
                    }
                });
                attachedConnection = conn;
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }

        @Override
        public void setConf(String key, String value) throws IOException {
            TorControlConnection conn = getControlConnection();
            if (conn == null) {
                throw new IOException("TorControlConnection unavailable");
            }
            conn.setConf(key, value);
        }

        @Override
        public void setConf(List<String> kvList) throws IOException {
            TorControlConnection conn = getControlConnection();
            if (conn == null) {
                throw new IOException("TorControlConnection unavailable");
            }
            conn.setConf(kvList);
        }

        @Override
        public void signal(String signal) throws IOException {
            TorControlConnection conn = getControlConnection();
            if (conn == null) {
                throw new IOException("TorControlConnection unavailable");
            }
            conn.signal(signal);
        }

        @Override
        public String getInfo(String key) throws IOException {
            TorControlConnection conn = getControlConnection();
            if (conn == null) {
                throw new IOException("TorControlConnection unavailable");
            }
            return conn.getInfo(key);
        }

        private void registerReceiver() {
            if (receiverRegistered || hostService == null) {
                return;
            }
            statusReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (intent == null || callback == null) {
                        return;
                    }
                    String action = intent.getAction();
                    if (TorService.ACTION_STATUS.equals(action)) {
                        String status = intent.getStringExtra(TorService.EXTRA_STATUS);
                        if (TorService.STATUS_STARTING.equals(status)) {
                            callback.onStatus(TorAddonApi.STATUS_STARTING);
                        } else if (TorService.STATUS_ON.equals(status)) {
                            callback.onStatus(TorAddonApi.STATUS_ON);
                        } else if (TorService.STATUS_STOPPING.equals(status)) {
                            callback.onStatus(TorAddonApi.STATUS_STOPPING);
                        } else if (TorService.STATUS_OFF.equals(status)) {
                            callback.onStatus(TorAddonApi.STATUS_OFF);
                        }
                    } else if (TorService.ACTION_ERROR.equals(action)) {
                        callback.onError(intent.getStringExtra(Intent.EXTRA_TEXT));
                    }
                }
            };
            IntentFilter filter = new IntentFilter();
            filter.addAction(TorService.ACTION_STATUS);
            filter.addAction(TorService.ACTION_ERROR);
            LocalBroadcastManager.getInstance(hostService).registerReceiver(statusReceiver, filter);
            receiverRegistered = true;
        }

        private void unregisterReceiver() {
            if (receiverRegistered && hostService != null && statusReceiver != null) {
                try {
                    LocalBroadcastManager.getInstance(hostService).unregisterReceiver(statusReceiver);
                } catch (Throwable ignored) {
                }
                receiverRegistered = false;
                statusReceiver = null;
            }
        }
    }

    private static final class PtControllerWrapper implements PtControllerSession {
        private final IPtProxy.Controller controller;

        PtControllerWrapper(IPtProxy.Controller controller) {
            this.controller = controller;
        }

        @Override
        public void setSnowflakeIceServers(String iceServers) {
            controller.setSnowflakeIceServers(iceServers);
        }

        @Override
        public void setSnowflakeFrontDomains(String frontDomains) {
            controller.setSnowflakeFrontDomains(frontDomains);
        }

        @Override
        public void setSnowflakeBrokerUrl(String brokerUrl) {
            controller.setSnowflakeBrokerUrl(brokerUrl);
        }

        @Override
        public void setSnowflakeAmpCacheUrl(String ampCacheUrl) {
            controller.setSnowflakeAmpCacheUrl(ampCacheUrl);
        }

        @Override
        public void start(String transport, String proxy) throws Exception {
            controller.start(transport, proxy);
        }

        @Override
        public void stop(String transport) {
            try {
                controller.stop(transport);
            } catch (Throwable ignored) {
            }
        }

        @Override
        public int port(String transport) {
            return (int) controller.port(transport);
        }
    }
}

package app.exteraless.tor;

import android.app.Service;
import android.content.Intent;
import android.os.Binder;
import android.os.IBinder;

import androidx.annotation.Nullable;

import org.telegram.messenger.FileLog;

import app.exteraless.addons.RuntimeAddonManager;
import app.exteraless.addons.api.TorAddonApi;

public class TorHostService extends Service {

    public static final String ACTION_START = "app.exteraless.tor.HOST_START";
    public static final String ACTION_STOP = "app.exteraless.tor.HOST_STOP";

    public final class LocalBinder extends Binder {
        public TorHostService getService() {
            return TorHostService.this;
        }
    }

    private final IBinder binder = new LocalBinder();
    private volatile TorAddonApi.TorServiceSession session;

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopTorSession();
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    public synchronized TorAddonApi.TorServiceSession startTorSession(TorAddonApi.TorStatusCallback callback) throws Exception {
        if (session != null) {
            return session;
        }
        TorAddonApi api = RuntimeAddonManager.getInstance().loadTorApi();
        TorAddonApi.TorServiceSession created = api.createTorSession(this, callback);
        created.start();
        session = created;
        return created;
    }

    @Nullable
    public TorAddonApi.TorServiceSession getSession() {
        return session;
    }

    public synchronized void stopTorSession() {
        TorAddonApi.TorServiceSession current = session;
        if (current != null) {
            try {
                current.stop();
            } catch (Throwable t) {
                FileLog.e(t);
            }
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        TorAddonApi.TorServiceSession current = session;
        session = null;
        if (current != null) {
            try {
                current.destroy();
            } catch (Throwable t) {
                FileLog.e(t);
            }
        }
    }
}

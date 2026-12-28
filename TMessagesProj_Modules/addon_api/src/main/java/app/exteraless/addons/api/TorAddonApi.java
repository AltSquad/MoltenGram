package app.exteraless.addons.api;

import android.app.Service;
import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.util.List;

public interface TorAddonApi {

    String STATUS_STARTING = "STARTING";
    String STATUS_ON = "ON";
    String STATUS_STOPPING = "STOPPING";
    String STATUS_OFF = "OFF";

    void init(String nativeLibDir);

    TorServiceSession createTorSession(Service hostService, TorStatusCallback callback);

    PtControllerSession createPtController(String stateDir, boolean enableLogging, boolean unsafeLogging, String logLevel) throws Exception;

    File getTorrc(Context context);

    interface TorStatusCallback {
        void onStatus(String status);

        void onError(String message);
    }

    interface RawEventCallback {
        void onEvent(String keyword, String data);
    }

    interface TorServiceSession {
        void start();

        void stop();

        void destroy();

        int getSocksPort();

        boolean isControlConnected();

        boolean attachControlListener(RawEventCallback callback);

        void setConf(String key, String value) throws IOException;

        void setConf(List<String> kvList) throws IOException;

        void signal(String signal) throws IOException;

        String getInfo(String key) throws IOException;
    }

    interface PtControllerSession {
        void setSnowflakeIceServers(String iceServers);

        void setSnowflakeFrontDomains(String frontDomains);

        void setSnowflakeBrokerUrl(String brokerUrl);

        void setSnowflakeAmpCacheUrl(String ampCacheUrl);

        void start(String transport, String proxy) throws Exception;

        void stop(String transport);

        int port(String transport);
    }
}

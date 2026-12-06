package app.exteraless.plugins;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Handles manual and automatic background updates of the Python Plugin SDK into {@code files/pysdk}.
 */
public final class PythonSdkUpdater {

    public static final String VERSION_URL =
            "https://raw.githubusercontent.com/AltSquad/MoltenGram/main/TMessagesProj/src/main/python/version.txt";
    public static final String ARCHIVE_URL =
            "https://github.com/AltSquad/MoltenGram/archive/refs/heads/main.zip";

    private static final String REPO_PYTHON_PREFIX = "TMessagesProj/src/main/python/";
    private static final long AUTO_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L; // 12 hours

    private static final AtomicBoolean AUTO_CHECK_RUNNING = new AtomicBoolean(false);

    public interface CheckCallback {
        void onResult(@Nullable String remoteVersion, @Nullable String zipUrl);
    }

    public interface InstallCallback {
        void onResult(boolean success, @Nullable String error);
    }

    private PythonSdkUpdater() {}

    @NonNull
    public static String getActiveSdkVersion(@Nullable Context context) {
        if (context != null) {
            File vFile = new File(context.getFilesDir(), "pysdk/version.txt");
            if (vFile.exists()) {
                try (BufferedReader reader = new BufferedReader(new FileReader(vFile))) {
                    String line = reader.readLine();
                    if (line != null && !line.trim().isEmpty()) {
                        return line.trim();
                    }
                } catch (Throwable ignored) {}
            }
        }
        return PluginsConstants.SDK_VERSION;
    }

    public static boolean hasCustomSdk(@Nullable Context context) {
        if (context == null) {
            return false;
        }
        File dir = new File(context.getFilesDir(), "pysdk");
        return dir.exists() && dir.isDirectory();
    }

    public static void resetCustomSdk(@Nullable Context context) {
        if (context == null) {
            return;
        }
        deleteRecursive(new File(context.getFilesDir(), "pysdk"));
    }

    /**
     * Triggers a silent background SDK update check when auto-update is enabled
     * and the cooldown interval has elapsed.
     */
    public static void checkInBackgroundIfNeeded(@Nullable Context context) {
        if (context == null) {
            return;
        }
        Context appCtx = context.getApplicationContext();
        PluginsController controller = PluginsController.getInstance();
        if (!controller.isEngineEnabled() || controller.isSafeMode() || !controller.isSdkAutoUpdateEnabled()) {
            return;
        }
        SharedPreferences prefs = appCtx.getSharedPreferences(PluginsConstants.PREFS_NAME, Context.MODE_PRIVATE);
        long lastCheck = prefs.getLong(PluginsConstants.KEY_SDK_LAST_AUTO_CHECK, 0L);
        long now = System.currentTimeMillis();
        if (now - lastCheck < AUTO_CHECK_INTERVAL_MS) {
            return;
        }
        if (!AUTO_CHECK_RUNNING.compareAndSet(false, true)) {
            return;
        }
        Utilities.globalQueue.postRunnable(() -> {
            try {
                prefs.edit().putLong(PluginsConstants.KEY_SDK_LAST_AUTO_CHECK, System.currentTimeMillis()).apply();
                String remoteVersion = fetchRemoteVersion();
                if (remoteVersion == null) {
                    return;
                }
                String current = getActiveSdkVersion(appCtx);
                if (current.equals(remoteVersion)) {
                    return;
                }
                FileLog.d("PythonSdkUpdater: auto-updating SDK " + current + " -> " + remoteVersion);
                downloadAndInstallSync(appCtx, ARCHIVE_URL, remoteVersion);
                FileLog.d("PythonSdkUpdater: auto-update installed SDK v" + remoteVersion);
            } catch (Throwable t) {
                FileLog.e("PythonSdkUpdater: background auto-update failed", t);
            } finally {
                AUTO_CHECK_RUNNING.set(false);
            }
        });
    }

    public static void checkOnline(@NonNull CheckCallback callback) {
        Utilities.globalQueue.postRunnable(() -> {
            String remoteVersion = fetchRemoteVersion();
            String zipUrl = remoteVersion != null ? ARCHIVE_URL : null;
            AndroidUtilities.runOnUIThread(() -> callback.onResult(remoteVersion, zipUrl));
        });
    }

    public static void downloadAndInstall(@NonNull Context context, @NonNull String zipUrl,
                                          @Nullable String version, @NonNull InstallCallback callback) {
        Context appCtx = context.getApplicationContext();
        Utilities.globalQueue.postRunnable(() -> {
            try {
                downloadAndInstallSync(appCtx, zipUrl, version);
                AndroidUtilities.runOnUIThread(() -> callback.onResult(true, null));
            } catch (Throwable t) {
                FileLog.e("PythonSdkUpdater: downloadAndInstall failed", t);
                String err = t.getMessage();
                AndroidUtilities.runOnUIThread(() -> callback.onResult(false, err));
            }
        });
    }

    public static void installFromUri(@NonNull Context context, @NonNull Uri uri, @NonNull InstallCallback callback) {
        Context appCtx = context.getApplicationContext();
        Utilities.globalQueue.postRunnable(() -> {
            File tmp = new File(appCtx.getCacheDir(), "sdk_upload");
            try {
                try (InputStream in = appCtx.getContentResolver().openInputStream(uri);
                     FileOutputStream out = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[8192];
                    int read;
                    while (in != null && (read = in.read(buf)) > 0) {
                        out.write(buf, 0, read);
                    }
                }

                File targetDir = new File(appCtx.getFilesDir(), "pysdk");
                targetDir.mkdirs();

                boolean isZip = false;
                try (ZipInputStream zis = new ZipInputStream(new FileInputStream(tmp))) {
                    if (zis.getNextEntry() != null) {
                        isZip = true;
                    }
                } catch (Throwable ignored) {}

                if (isZip) {
                    unzipSdk(tmp, targetDir);
                } else {
                    String name = "custom_module.py";
                    try (Cursor cursor = appCtx.getContentResolver().query(uri, null, null, null, null)) {
                        if (cursor != null && cursor.moveToFirst()) {
                            int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                            if (idx >= 0) {
                                name = cursor.getString(idx);
                            }
                        }
                    } catch (Throwable ignored) {}
                    copyFile(tmp, new File(targetDir, name));
                }
                tmp.delete();
                AndroidUtilities.runOnUIThread(() -> callback.onResult(true, null));
            } catch (Throwable t) {
                tmp.delete();
                FileLog.e("PythonSdkUpdater: installFromUri failed", t);
                String err = t.getMessage();
                AndroidUtilities.runOnUIThread(() -> callback.onResult(false, err));
            }
        });
    }

    @Nullable
    private static String fetchRemoteVersion() {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(VERSION_URL);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.connect();
            if (conn.getResponseCode() == 200) {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    String line = reader.readLine();
                    if (line != null && !line.trim().isEmpty()) {
                        return line.trim();
                    }
                }
            }
        } catch (Throwable t) {
            FileLog.e("PythonSdkUpdater: fetchRemoteVersion failed", t);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
        return null;
    }

    private static void downloadAndInstallSync(Context context, String zipUrl, @Nullable String version) throws IOException {
        File tmpZip = new File(context.getCacheDir(), "sdk_download.zip");
        HttpURLConnection conn = null;
        try {
            URL url = new URL(zipUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setInstanceFollowRedirects(true);
            conn.connect();
            int code = conn.getResponseCode();
            if (code != 200) {
                throw new IOException("HTTP " + code);
            }
            try (InputStream in = conn.getInputStream();
                 FileOutputStream out = new FileOutputStream(tmpZip)) {
                byte[] buf = new byte[8192];
                int r;
                while ((r = in.read(buf)) != -1) {
                    out.write(buf, 0, r);
                }
            }
            File targetDir = new File(context.getFilesDir(), "pysdk");
            targetDir.mkdirs();
            unzipSdk(tmpZip, targetDir);
            if (version != null) {
                File vFile = new File(targetDir, "version.txt");
                try (FileOutputStream vOut = new FileOutputStream(vFile)) {
                    vOut.write(version.getBytes(StandardCharsets.UTF_8));
                }
            }
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
            tmpZip.delete();
        }
    }

    private static void copyFile(File src, File dst) throws IOException {
        try (InputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) > 0) {
                out.write(buf, 0, len);
            }
        }
    }

    /**
     * Unzips either a full GitHub repo archive (extracting only TMessagesProj/src/main/python/*)
     * or a direct SDK zip archive into targetDir, with Zip Slip protection.
     */
    private static void unzipSdk(File zipFile, File targetDir) throws IOException {
        targetDir.mkdirs();
        String canonicalTarget = targetDir.getCanonicalPath() + File.separator;

        boolean hasRepoPythonPrefix = false;
        try (ZipInputStream probe = new ZipInputStream(new FileInputStream(zipFile))) {
            ZipEntry e;
            while ((e = probe.getNextEntry()) != null) {
                String n = stripTopDir(e.getName());
                if (n.startsWith(REPO_PYTHON_PREFIX)) {
                    hasRepoPythonPrefix = true;
                    break;
                }
            }
        }

        byte[] buffer = new byte[8192];
        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                if (name.contains("..")) {
                    zis.closeEntry();
                    continue;
                }
                name = stripTopDir(name);
                if (hasRepoPythonPrefix) {
                    if (!name.startsWith(REPO_PYTHON_PREFIX)) {
                        zis.closeEntry();
                        continue;
                    }
                    name = name.substring(REPO_PYTHON_PREFIX.length());
                }
                if (name.isEmpty()) {
                    zis.closeEntry();
                    continue;
                }
                File file = new File(targetDir, name);
                String canonicalFile = file.getCanonicalPath();
                if (!canonicalFile.startsWith(canonicalTarget)) {
                    zis.closeEntry();
                    continue;
                }
                if (entry.isDirectory()) {
                    file.mkdirs();
                } else {
                    File parent = file.getParentFile();
                    if (parent != null) {
                        parent.mkdirs();
                    }
                    try (FileOutputStream fos = new FileOutputStream(file)) {
                        int len;
                        while ((len = zis.read(buffer)) > 0) {
                            fos.write(buffer, 0, len);
                        }
                    }
                }
                zis.closeEntry();
            }
        }
    }

    private static String stripTopDir(String name) {
        int slashIdx = name.indexOf('/');
        return slashIdx >= 0 ? name.substring(slashIdx + 1) : name;
    }

    private static void deleteRecursive(File fileOrDir) {
        if (fileOrDir != null && fileOrDir.exists()) {
            if (fileOrDir.isDirectory()) {
                File[] children = fileOrDir.listFiles();
                if (children != null) {
                    for (File c : children) {
                        deleteRecursive(c);
                    }
                }
            }
            fileOrDir.delete();
        }
    }
}

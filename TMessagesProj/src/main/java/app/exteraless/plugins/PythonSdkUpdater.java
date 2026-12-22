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
import java.io.ByteArrayOutputStream;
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
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Handles manual and automatic background updates of the Python Plugin SDK into {@code files/pysdk}.
 */
public final class PythonSdkUpdater {

    public static final String VERSION_URL =
            "https://raw.githubusercontent.com/AltSquad/MoltenGram/main/TMessagesProj/src/main/python/version.txt";
    public static final String SHA256_URL =
            "https://raw.githubusercontent.com/AltSquad/MoltenGram/main/TMessagesProj/src/main/python/sdk_sha256.txt";
    public static final String ARCHIVE_URL =
            "https://github.com/AltSquad/MoltenGram/archive/refs/heads/main.zip";

    private static final String REPO_PYTHON_PREFIX = "TMessagesProj/src/main/python/";
    private static final long AUTO_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L; // 12 hours
    private static final long MAX_DOWNLOAD_SIZE = 16L * 1024 * 1024; // 16 MB
    private static final long MAX_EXTRACTED_SIZE = 64L * 1024 * 1024; // 64 MB
    private static final long MAX_SHA256_SIDECAR_SIZE = 4096L;
    private static final char[] HEX_CHARS = "0123456789abcdef".toCharArray();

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
            File stagingDir = new File(appCtx.getFilesDir(), "pysdk_staging_uri");
            try {
                try (InputStream in = appCtx.getContentResolver().openInputStream(uri);
                     FileOutputStream out = new FileOutputStream(tmp)) {
                    if (in == null) {
                        throw new IOException("Cannot open input stream");
                    }
                    byte[] buf = new byte[8192];
                    long totalRead = 0;
                    int read;
                    while ((read = in.read(buf)) > 0) {
                        totalRead += read;
                        if (totalRead > MAX_DOWNLOAD_SIZE) {
                            throw new IOException("SDK file exceeds maximum size of " + MAX_DOWNLOAD_SIZE + " bytes");
                        }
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
                    deleteRecursive(stagingDir);
                    unzipSdk(tmp, stagingDir);
                    copyDirectorySafe(stagingDir, targetDir);
                    deleteRecursive(stagingDir);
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
                    if (name == null || name.isEmpty() || name.contains("/") || name.contains("\\")
                            || name.contains("..") || name.indexOf('\0') >= 0) {
                        throw new IOException("Invalid SDK file name");
                    }
                    String canonicalTarget = canonicalDirPath(targetDir);
                    File dest = new File(targetDir, name);
                    if (!dest.getCanonicalPath().startsWith(canonicalTarget)) {
                        throw new IOException("Refusing to write outside SDK directory");
                    }
                    copyFile(tmp, dest);
                }
                tmp.delete();
                AndroidUtilities.runOnUIThread(() -> callback.onResult(true, null));
            } catch (Throwable t) {
                tmp.delete();
                deleteRecursive(stagingDir);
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

    @Nullable
    private static String fetchExpectedSha256(@NonNull String zipUrl) {
        String[] candidates = buildSha256CandidateUrls(zipUrl);
        if (candidates.length == 0) {
            return null;
        }
        String expectedFileName = extractFileName(zipUrl);
        for (String candidateUrl : candidates) {
            String body = fetchSmallText(candidateUrl, MAX_SHA256_SIDECAR_SIZE);
            if (body != null) {
                String digest = parseSha256Digest(body, expectedFileName);
                if (digest != null) {
                    return digest;
                }
                FileLog.e("PythonSdkUpdater: invalid SHA-256 sidecar content from " + candidateUrl);
            }
        }
        return null;
    }

    @NonNull
    private static String[] buildSha256CandidateUrls(@NonNull String zipUrl) {
        if (ARCHIVE_URL.equals(zipUrl)) {
            return new String[]{SHA256_URL};
        }
        try {
            URL parsed = new URL(zipUrl);
            if (!"https".equalsIgnoreCase(parsed.getProtocol())) {
                return new String[0];
            }
            String base = zipUrl;
            int queryIdx = base.indexOf('?');
            if (queryIdx >= 0) {
                base = base.substring(0, queryIdx);
            }
            int fragIdx = base.indexOf('#');
            if (fragIdx >= 0) {
                base = base.substring(0, fragIdx);
            }
            int lastSlash = base.lastIndexOf('/');
            if (lastSlash < "https://".length()) {
                return new String[0];
            }
            String dir = base.substring(0, lastSlash + 1);
            return new String[]{dir + "sdk_sha256.txt", dir + "sha256"};
        } catch (Throwable t) {
            FileLog.e("PythonSdkUpdater: invalid SDK URL for sidecar lookup", t);
            return new String[0];
        }
    }

    @Nullable
    private static String extractFileName(@NonNull String urlStr) {
        String base = urlStr;
        int queryIdx = base.indexOf('?');
        if (queryIdx >= 0) {
            base = base.substring(0, queryIdx);
        }
        int fragIdx = base.indexOf('#');
        if (fragIdx >= 0) {
            base = base.substring(0, fragIdx);
        }
        int lastSlash = base.lastIndexOf('/');
        if (lastSlash >= 0 && lastSlash + 1 < base.length()) {
            return base.substring(lastSlash + 1);
        }
        return null;
    }

    @Nullable
    private static String fetchSmallText(@NonNull String urlStr, long maxBytes) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            if (!"https".equalsIgnoreCase(url.getProtocol())) {
                FileLog.e("PythonSdkUpdater: refusing non-HTTPS sidecar URL " + urlStr);
                return null;
            }
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setInstanceFollowRedirects(true);
            conn.connect();
            if (!"https".equalsIgnoreCase(conn.getURL().getProtocol())) {
                FileLog.e("PythonSdkUpdater: refusing non-HTTPS redirect for sidecar " + urlStr);
                return null;
            }
            if (conn.getResponseCode() != 200) {
                return null;
            }
            long contentLength = conn.getContentLengthLong();
            if (contentLength > maxBytes) {
                FileLog.e("PythonSdkUpdater: SHA-256 sidecar exceeds size limit from " + urlStr);
                return null;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = conn.getInputStream()) {
                byte[] buf = new byte[1024];
                long total = 0;
                int r;
                while ((r = in.read(buf)) != -1) {
                    total += r;
                    if (total > maxBytes) {
                        FileLog.e("PythonSdkUpdater: SHA-256 sidecar exceeds size limit from " + urlStr);
                        return null;
                    }
                    out.write(buf, 0, r);
                }
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            FileLog.e("PythonSdkUpdater: fetchSmallText failed for " + urlStr, t);
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    @Nullable
    private static String parseSha256Digest(@NonNull String text, @Nullable String expectedFileName) {
        String[] lines = text.split("\\r?\\n");
        String singleBareDigest = null;
        int validCount = 0;
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.regionMatches(true, 0, "sha256:", 0, 7)) {
                line = line.substring(7).trim();
            }
            String[] parts = line.split("\\s+", 2);
            String candidate = parts[0].trim();
            if (!isValidHexSha256(candidate)) {
                continue;
            }
            String normalized = candidate.toLowerCase(Locale.ROOT);
            if (parts.length == 1) {
                validCount++;
                singleBareDigest = normalized;
            } else {
                String filePart = parts[1].trim();
                if (filePart.startsWith("*")) {
                    filePart = filePart.substring(1).trim();
                }
                String baseName = filePart;
                int slash = Math.max(filePart.lastIndexOf('/'), filePart.lastIndexOf('\\'));
                if (slash >= 0) {
                    baseName = filePart.substring(slash + 1);
                }
                validCount++;
                if (expectedFileName != null && (expectedFileName.equals(filePart) || expectedFileName.equals(baseName))) {
                    return normalized;
                }
            }
        }
        if (validCount == 1 && singleBareDigest != null) {
            return singleBareDigest;
        }
        return null;
    }

    private static boolean isValidHexSha256(@Nullable String s) {
        if (s == null || s.length() != 64) {
            return false;
        }
        for (int i = 0; i < 64; i++) {
            char c = s.charAt(i);
            boolean hex = (c >= '0' && c <= '9')
                    || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F');
            if (!hex) {
                return false;
            }
        }
        return true;
    }

    private static byte[] hexToBytes(@NonNull String hex) {
        int len = hex.length();
        byte[] out = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            int hi = Character.digit(hex.charAt(i), 16);
            int lo = Character.digit(hex.charAt(i + 1), 16);
            out[i / 2] = (byte) ((hi << 4) | lo);
        }
        return out;
    }

    private static String bytesToHex(@NonNull byte[] bytes) {
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int v = bytes[i] & 0xFF;
            out[i * 2] = HEX_CHARS[v >>> 4];
            out[i * 2 + 1] = HEX_CHARS[v & 0x0F];
        }
        return new String(out);
    }

    private static void downloadAndInstallSync(Context context, String zipUrl, @Nullable String version) throws IOException {
        URL url = new URL(zipUrl);
        if (!"https".equalsIgnoreCase(url.getProtocol())) {
            FileLog.e("PythonSdkUpdater: refusing non-HTTPS SDK URL " + zipUrl);
            throw new IOException("Refusing non-HTTPS SDK download URL");
        }
        String expectedSha256 = fetchExpectedSha256(zipUrl);
        if (expectedSha256 == null) {
            FileLog.e("PythonSdkUpdater: missing or invalid SHA-256 digest for " + zipUrl + "; aborting install");
            throw new IOException("Missing or invalid SHA-256 digest; refusing to install SDK");
        }
        byte[] expectedBytes = hexToBytes(expectedSha256);

        File tmpZip = new File(context.getCacheDir(), "sdk_download.zip");
        File stagingDir = new File(context.getFilesDir(), "pysdk_staging");
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setInstanceFollowRedirects(true);
            conn.connect();
            if (!"https".equalsIgnoreCase(conn.getURL().getProtocol())) {
                throw new IOException("Refusing non-HTTPS redirect for SDK download");
            }
            int code = conn.getResponseCode();
            if (code != 200) {
                throw new IOException("HTTP " + code);
            }
            long contentLength = conn.getContentLengthLong();
            if (contentLength > MAX_DOWNLOAD_SIZE) {
                throw new IOException("SDK archive exceeds maximum size of " + MAX_DOWNLOAD_SIZE + " bytes");
            }
            MessageDigest sha256;
            try {
                sha256 = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException e) {
                throw new IOException("SHA-256 algorithm unavailable", e);
            }
            long totalRead = 0;
            try (InputStream in = conn.getInputStream();
                 FileOutputStream out = new FileOutputStream(tmpZip)) {
                byte[] buf = new byte[8192];
                int r;
                while ((r = in.read(buf)) != -1) {
                    totalRead += r;
                    if (totalRead > MAX_DOWNLOAD_SIZE) {
                        throw new IOException("SDK archive exceeds maximum size of " + MAX_DOWNLOAD_SIZE + " bytes");
                    }
                    sha256.update(buf, 0, r);
                    out.write(buf, 0, r);
                }
            }
            byte[] actualBytes = sha256.digest();
            if (!MessageDigest.isEqual(actualBytes, expectedBytes)) {
                String actualHex = bytesToHex(actualBytes);
                FileLog.e("PythonSdkUpdater: SHA-256 mismatch for " + zipUrl
                        + " (expected=" + expectedSha256 + ", actual=" + actualHex + "); aborting install");
                throw new IOException("SDK SHA-256 verification failed");
            }
            deleteRecursive(stagingDir);
            unzipSdk(tmpZip, stagingDir);
            if (version != null) {
                File vFile = new File(stagingDir, "version.txt");
                try (FileOutputStream vOut = new FileOutputStream(vFile)) {
                    vOut.write(version.getBytes(StandardCharsets.UTF_8));
                }
            }
            File targetDir = new File(context.getFilesDir(), "pysdk");
            replaceDirectory(stagingDir, targetDir);
        } catch (IOException e) {
            deleteRecursive(stagingDir);
            throw e;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
            tmpZip.delete();
        }
    }

    private static String canonicalDirPath(File dir) throws IOException {
        String path = dir.getCanonicalPath();
        return path.endsWith(File.separator) ? path : path + File.separator;
    }

    private static void replaceDirectory(File stagingDir, File targetDir) throws IOException {
        File backupDir = new File(targetDir.getParentFile(), targetDir.getName() + ".bak");
        deleteRecursive(backupDir);
        boolean hadExisting = targetDir.exists();
        if (hadExisting && !targetDir.renameTo(backupDir)) {
            throw new IOException("Failed to move existing SDK directory aside");
        }
        if (!stagingDir.renameTo(targetDir)) {
            if (hadExisting) {
                backupDir.renameTo(targetDir);
            }
            throw new IOException("Failed to activate staged SDK directory");
        }
        deleteRecursive(backupDir);
    }

    private static void copyDirectorySafe(File srcDir, File dstDir) throws IOException {
        dstDir.mkdirs();
        String canonicalDst = canonicalDirPath(dstDir);
        copyDirectorySafeRecursive(srcDir, dstDir, canonicalDst, new long[]{0L});
    }

    private static void copyDirectorySafeRecursive(File src, File dst, String canonicalDstRoot, long[] totalBytes) throws IOException {
        File[] children = src.listFiles();
        if (children == null) {
            return;
        }
        for (File child : children) {
            File target = new File(dst, child.getName());
            if (!target.getCanonicalPath().startsWith(canonicalDstRoot)) {
                throw new IOException("Zip Slip escape blocked while installing SDK: " + child.getName());
            }
            if (child.isDirectory()) {
                target.mkdirs();
                copyDirectorySafeRecursive(child, target, canonicalDstRoot, totalBytes);
            } else {
                File parent = target.getParentFile();
                if (parent != null) {
                    parent.mkdirs();
                }
                totalBytes[0] += copyFileWithLimit(child, target, MAX_EXTRACTED_SIZE - totalBytes[0]);
            }
        }
    }

    private static void copyFile(File src, File dst) throws IOException {
        copyFileWithLimit(src, dst, MAX_DOWNLOAD_SIZE);
    }

    private static long copyFileWithLimit(File src, File dst, long limit) throws IOException {
        long total = 0;
        try (InputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = in.read(buf)) > 0) {
                total += len;
                if (total > limit) {
                    throw new IOException("SDK file exceeds maximum allowed size");
                }
                out.write(buf, 0, len);
            }
        }
        return total;
    }

    /**
     * Unzips either a full GitHub repo archive (extracting only TMessagesProj/src/main/python/*)
     * or a direct SDK zip archive into targetDir, with Zip Slip protection and total size cap.
     */
    private static void unzipSdk(File zipFile, File targetDir) throws IOException {
        targetDir.mkdirs();
        String canonicalTarget = canonicalDirPath(targetDir);

        boolean hasRepoPythonPrefix = false;
        try (ZipInputStream probe = new ZipInputStream(new FileInputStream(zipFile))) {
            ZipEntry e;
            while ((e = probe.getNextEntry()) != null) {
                String raw = e.getName();
                if (raw != null && raw.indexOf('\0') < 0 && !raw.contains("\\") && !raw.startsWith("/")) {
                    String n = stripTopDir(raw);
                    if (n.startsWith(REPO_PYTHON_PREFIX)) {
                        hasRepoPythonPrefix = true;
                        break;
                    }
                }
            }
        }

        byte[] buffer = new byte[8192];
        long totalExtracted = 0;
        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String rawName = entry.getName();
                if (rawName == null || rawName.indexOf('\0') >= 0 || rawName.contains("\\") || rawName.startsWith("/")) {
                    if (!hasRepoPythonPrefix) {
                        throw new IOException("Unsafe ZIP entry path");
                    }
                    zis.closeEntry();
                    continue;
                }
                if (!hasRepoPythonPrefix && rawName.contains("..")) {
                    throw new IOException("Unsafe ZIP entry path: " + rawName);
                }
                String name = stripTopDir(rawName);
                if (hasRepoPythonPrefix) {
                    if (!name.startsWith(REPO_PYTHON_PREFIX)) {
                        zis.closeEntry();
                        continue;
                    }
                    if (rawName.contains("..")) {
                        throw new IOException("Unsafe ZIP entry path: " + rawName);
                    }
                    name = name.substring(REPO_PYTHON_PREFIX.length());
                }
                if (name.isEmpty()) {
                    zis.closeEntry();
                    continue;
                }
                if (name.contains("..") || name.startsWith("/")) {
                    throw new IOException("Unsafe ZIP entry path: " + name);
                }
                File file = new File(targetDir, name);
                String canonicalFile = file.getCanonicalPath();
                if (!canonicalFile.startsWith(canonicalTarget)) {
                    throw new IOException("Zip Slip escape blocked: " + name);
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
                            totalExtracted += len;
                            if (totalExtracted > MAX_EXTRACTED_SIZE) {
                                throw new IOException("SDK archive exceeds maximum extracted size of " + MAX_EXTRACTED_SIZE + " bytes");
                            }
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

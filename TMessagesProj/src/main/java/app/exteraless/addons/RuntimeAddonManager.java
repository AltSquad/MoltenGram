package app.exteraless.addons;

import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import app.exteraless.addons.api.TorAddonApi;
import app.exteraless.addons.api.VoskAddonApi;
import dalvik.system.DexClassLoader;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import tw.nekomimi.nekogram.utils.HttpClient;

public final class RuntimeAddonManager {

    public static final String ADDON_TOR = "tor";
    public static final String ADDON_VOSK = "vosk";

    public static final String MANIFEST_URL =
            "https://github.com/AltSquad/MoltenGram/releases/download/addons-v1/addons-manifest.json";

    private static final String READY_MARKER = ".ready";
    private static final String MANIFEST_FILE = "manifest.json";
    private static final int BUFFER_SIZE = 64 * 1024;
    private static final int MAX_REDIRECTS = 8;
    private static final long MAX_MANIFEST_BYTES = 1024 * 1024;
    private static final long MAX_ZIP_BYTES = 150L * 1024 * 1024;
    private static final long MAX_EXTRACTED_BYTES = 250L * 1024 * 1024;
    private static final int MAX_ZIP_ENTRIES = 64;

    private static final Pattern DEX_ENTRY_PATTERN = Pattern.compile("^dex/classes\\d*\\.dex$");
    private static final Pattern LIB_ENTRY_PATTERN = Pattern.compile("^lib/[A-Za-z0-9._+-]+\\.so$");
    private static final Pattern SHA256_PATTERN = Pattern.compile("^[0-9a-fA-F]{64}$");

    public interface InstallListener {
        void onProgress(long done, long total);

        void onFinished(boolean success, @Nullable Throwable error);
    }

    public static final class AddonInfo {
        public final String addonId;
        public final String version;
        public final String abi;
        public final String entryClass;
        public final long diskSizeBytes;

        AddonInfo(String addonId, String version, String abi, String entryClass, long diskSizeBytes) {
            this.addonId = addonId;
            this.version = version;
            this.abi = abi;
            this.entryClass = entryClass;
            this.diskSizeBytes = diskSizeBytes;
        }
    }

    public static final class RemoteAddonPackage {
        public final String addonId;
        public final String version;
        public final String abi;
        public final String url;
        public final String sha256;
        public final long size;

        RemoteAddonPackage(String addonId, String version, String abi, String url, String sha256, long size) {
            this.addonId = addonId;
            this.version = version;
            this.abi = abi;
            this.url = url;
            this.sha256 = sha256;
            this.size = size;
        }
    }

    private static final RuntimeAddonManager INSTANCE = new RuntimeAddonManager();

    public static RuntimeAddonManager getInstance() {
        return INSTANCE;
    }

    private final ExecutorService executor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "runtime-addon-io");
        t.setDaemon(true);
        return t;
    });

    private final Map<String, Object> apiLocks = new ConcurrentHashMap<>();
    private final Map<String, Object> loadedApis = new ConcurrentHashMap<>();
    private final Map<String, DexClassLoader> loadedClassLoaders = new ConcurrentHashMap<>();
    private final Set<String> nativeLoadedAddons = ConcurrentHashMap.newKeySet();
    private final Map<String, Runnable> preUnloadCallbacks = new ConcurrentHashMap<>();
    private final Map<String, AtomicBoolean> activeCancels = new ConcurrentHashMap<>();
    private final Map<String, Long> activeDownloaded = new ConcurrentHashMap<>();
    private final Map<String, Long> activeTotals = new ConcurrentHashMap<>();
    private final Map<String, List<InstallListener>> listeners = new ConcurrentHashMap<>();

    private RuntimeAddonManager() {
    }

    private Object lockFor(String addonId) {
        return apiLocks.computeIfAbsent(addonId, k -> new Object());
    }

    @Nullable
    public static String getSupportedAbi() {
        String[] abis = Build.SUPPORTED_ABIS;
        if (abis == null) {
            return null;
        }
        for (String abi : abis) {
            if ("arm64-v8a".equals(abi) || "x86_64".equals(abi)) {
                return abi;
            }
        }
        return null;
    }

    public static File getAddonsRootDir() {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx == null) {
            return null;
        }
        File dir = new File(ctx.getFilesDir(), "addons");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    public static File getAddonDir(String addonId) {
        validateAddonId(addonId);
        File root = getAddonsRootDir();
        return root == null ? null : new File(root, addonId);
    }

    private static void validateAddonId(String addonId) {
        if (!ADDON_TOR.equals(addonId) && !ADDON_VOSK.equals(addonId)) {
            throw new IllegalArgumentException("Unknown addon id: " + addonId);
        }
    }

    public void registerPreUnloadCallback(String addonId, Runnable callback) {
        validateAddonId(addonId);
        if (callback == null) {
            preUnloadCallbacks.remove(addonId);
        } else {
            preUnloadCallbacks.put(addonId, callback);
        }
    }

    public void addListener(String addonId, InstallListener listener) {
        validateAddonId(addonId);
        if (listener == null) {
            return;
        }
        synchronized (listeners) {
            List<InstallListener> list = listeners.computeIfAbsent(addonId, k -> new ArrayList<>());
            if (!list.contains(listener)) {
                list.add(listener);
            }
        }
    }

    public void removeListener(String addonId, InstallListener listener) {
        if (addonId == null || listener == null) {
            return;
        }
        synchronized (listeners) {
            List<InstallListener> list = listeners.get(addonId);
            if (list != null) {
                list.remove(listener);
            }
        }
    }

    private void notifyProgress(String addonId, long done, long total) {
        activeDownloaded.put(addonId, done);
        activeTotals.put(addonId, total);
        AndroidUtilities.runOnUIThread(() -> {
            List<InstallListener> snapshot;
            synchronized (listeners) {
                List<InstallListener> list = listeners.get(addonId);
                if (list == null || list.isEmpty()) {
                    return;
                }
                snapshot = new ArrayList<>(list);
            }
            for (InstallListener l : snapshot) {
                try {
                    l.onProgress(done, total);
                } catch (Throwable t) {
                    FileLog.e(t);
                }
            }
        });
    }

    private void notifyFinished(String addonId, boolean success, @Nullable Throwable error) {
        activeCancels.remove(addonId);
        activeDownloaded.remove(addonId);
        activeTotals.remove(addonId);
        AndroidUtilities.runOnUIThread(() -> {
            List<InstallListener> snapshot;
            synchronized (listeners) {
                List<InstallListener> list = listeners.get(addonId);
                if (list == null || list.isEmpty()) {
                    return;
                }
                snapshot = new ArrayList<>(list);
            }
            for (InstallListener l : snapshot) {
                try {
                    l.onFinished(success, error);
                } catch (Throwable t) {
                    FileLog.e(t);
                }
            }
        });
    }

    public boolean isInstalling(String addonId) {
        return activeCancels.containsKey(addonId);
    }

    public long getDownloadedBytes(String addonId) {
        Long val = activeDownloaded.get(addonId);
        return val != null ? val : 0L;
    }

    public long getTotalBytes(String addonId) {
        Long val = activeTotals.get(addonId);
        return val != null ? val : 0L;
    }

    public void cancelInstall(String addonId) {
        AtomicBoolean flag = activeCancels.get(addonId);
        if (flag != null) {
            flag.set(true);
        }
    }

    public boolean isInstalled(String addonId) {
        File dir = getAddonDir(addonId);
        if (dir == null || !new File(dir, READY_MARKER).isFile()) {
            return false;
        }
        File manifestFile = new File(dir, MANIFEST_FILE);
        File dexDir = new File(dir, "dex");
        File libDir = new File(dir, "lib");
        if (!manifestFile.isFile() || !dexDir.isDirectory() || !libDir.isDirectory()) {
            return false;
        }
        String[] dexFiles = dexDir.list((d, name) -> name.endsWith(".dex"));
        String[] soFiles = libDir.list((d, name) -> name.endsWith(".so"));
        return dexFiles != null && dexFiles.length > 0 && soFiles != null && soFiles.length > 0;
    }

    public boolean isLoadedInProcess(String addonId) {
        return nativeLoadedAddons.contains(addonId);
    }

    @Nullable
    public AddonInfo getInstalledInfo(String addonId) {
        if (!isInstalled(addonId)) {
            return null;
        }
        File dir = getAddonDir(addonId);
        try {
            JSONObject manifest = readJsonFile(new File(dir, MANIFEST_FILE));
            return new AddonInfo(
                    manifest.optString("addonId", addonId),
                    manifest.optString("version", ""),
                    manifest.optString("abi", ""),
                    manifest.optString("entryClass", ""),
                    directorySize(dir)
            );
        } catch (Throwable t) {
            FileLog.e(t);
            return null;
        }
    }

    public long getInstalledSize(String addonId) {
        File dir = getAddonDir(addonId);
        return dir != null && dir.exists() ? directorySize(dir) : 0L;
    }

    public void installOnline(String addonId) {
        validateAddonId(addonId);
        AtomicBoolean cancelFlag = new AtomicBoolean(false);
        if (activeCancels.putIfAbsent(addonId, cancelFlag) != null) {
            return;
        }
        activeDownloaded.put(addonId, 0L);
        activeTotals.put(addonId, 0L);

        executor.submit(() -> {
            File tempZip = null;
            try {
                String abi = getSupportedAbi();
                if (abi == null) {
                    throw new IOException("Unsupported ABI: " + Arrays.toString(Build.SUPPORTED_ABIS));
                }
                RemoteAddonPackage pkg = fetchRemotePackage(addonId, abi, cancelFlag);
                File root = getAddonsRootDir();
                if (root == null) {
                    throw new IOException("Addons directory unavailable");
                }
                tempZip = new File(root, addonId + ".download.tmp");
                if (tempZip.exists()) {
                    tempZip.delete();
                }

                String actualSha256 = downloadAllowedHttpsFile(pkg.url, tempZip, pkg.size, addonId, cancelFlag);
                if (!pkg.sha256.equalsIgnoreCase(actualSha256)) {
                    throw new IOException("Archive SHA-256 verification failed");
                }
                extractAndVerifyZip(addonId, abi, tempZip, cancelFlag);
                notifyFinished(addonId, true, null);
            } catch (Throwable t) {
                if (!(t instanceof InterruptedException)) {
                    FileLog.e(t);
                }
                notifyFinished(addonId, false, t);
            } finally {
                if (tempZip != null && tempZip.exists()) {
                    tempZip.delete();
                }
            }
        });
    }

    public void installFromUri(String addonId, Uri uri) {
        validateAddonId(addonId);
        if (uri == null) {
            return;
        }
        AtomicBoolean cancelFlag = new AtomicBoolean(false);
        if (activeCancels.putIfAbsent(addonId, cancelFlag) != null) {
            return;
        }
        activeDownloaded.put(addonId, 0L);
        activeTotals.put(addonId, 0L);

        executor.submit(() -> {
            File tempZip = null;
            try {
                String abi = getSupportedAbi();
                if (abi == null) {
                    throw new IOException("Unsupported ABI: " + Arrays.toString(Build.SUPPORTED_ABIS));
                }
                Context ctx = ApplicationLoader.applicationContext;
                if (ctx == null) {
                    throw new IOException("Application context unavailable");
                }
                File root = getAddonsRootDir();
                if (root == null) {
                    throw new IOException("Addons directory unavailable");
                }
                tempZip = new File(root, addonId + ".import.tmp");
                if (tempZip.exists()) {
                    tempZip.delete();
                }
                try (InputStream in = ctx.getContentResolver().openInputStream(uri);
                     OutputStream out = new FileOutputStream(tempZip)) {
                    if (in == null) {
                        throw new IOException("Unable to open selected file");
                    }
                    byte[] buffer = new byte[BUFFER_SIZE];
                    long copied = 0;
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        if (cancelFlag.get()) {
                            throw new InterruptedException("cancelled");
                        }
                        copied += read;
                        if (copied > MAX_ZIP_BYTES) {
                            throw new IOException("Addon archive exceeds size limit");
                        }
                        out.write(buffer, 0, read);
                    }
                }
                extractAndVerifyZip(addonId, abi, tempZip, cancelFlag);
                notifyFinished(addonId, true, null);
            } catch (Throwable t) {
                if (!(t instanceof InterruptedException)) {
                    FileLog.e(t);
                }
                notifyFinished(addonId, false, t);
            } finally {
                if (tempZip != null && tempZip.exists()) {
                    tempZip.delete();
                }
            }
        });
    }

    /**
     * Uninstalls an addon cleanly and reversibly.
     *
     * @return true if native libraries from this addon were loaded in this process
     *         (meaning a process restart is recommended to fully release them).
     */
    public boolean uninstall(String addonId) {
        validateAddonId(addonId);
        cancelInstall(addonId);

        Runnable preUnload = preUnloadCallbacks.get(addonId);
        if (preUnload != null) {
            try {
                preUnload.run();
            } catch (Throwable t) {
                FileLog.e(t);
            }
        }

        boolean restartRecommended;
        synchronized (lockFor(addonId)) {
            loadedApis.remove(addonId);
            loadedClassLoaders.remove(addonId);
            restartRecommended = nativeLoadedAddons.remove(addonId);
            File dir = getAddonDir(addonId);
            if (dir != null && dir.exists()) {
                deleteRecursiveWritable(dir);
            }
        }
        return restartRecommended;
    }

    @NonNull
    public TorAddonApi loadTorApi() throws IOException {
        return loadApi(ADDON_TOR, TorAddonApi.class);
    }

    @NonNull
    public VoskAddonApi loadVoskApi() throws IOException {
        return loadApi(ADDON_VOSK, VoskAddonApi.class);
    }

    @NonNull
    private <T> T loadApi(String addonId, Class<T> apiInterface) throws IOException {
        validateAddonId(addonId);
        Object cached = loadedApis.get(addonId);
        if (apiInterface.isInstance(cached)) {
            return apiInterface.cast(cached);
        }
        synchronized (lockFor(addonId)) {
            cached = loadedApis.get(addonId);
            if (apiInterface.isInstance(cached)) {
                return apiInterface.cast(cached);
            }
            if (!isInstalled(addonId)) {
                throw new IOException("Addon not installed: " + addonId);
            }
            File addonDir = getAddonDir(addonId);
            File dexDir = new File(addonDir, "dex");
            File libDir = new File(addonDir, "lib");
            JSONObject manifest = readJsonFile(new File(addonDir, MANIFEST_FILE));

            String manifestAddonId = manifest.optString("addonId", "");
            String manifestAbi = manifest.optString("abi", "");
            String entryClassName = manifest.optString("entryClass", "");
            String deviceAbi = getSupportedAbi();

            if (!addonId.equals(manifestAddonId)) {
                throw new IOException("Addon manifest id mismatch");
            }
            if (deviceAbi == null || !deviceAbi.equals(manifestAbi)) {
                throw new IOException("Addon ABI mismatch: " + manifestAbi + " vs " + deviceAbi);
            }
            if (!isAllowedEntryClass(addonId, entryClassName)) {
                throw new IOException("Invalid addon entry class: " + entryClassName);
            }

            File[] dexArray = dexDir.listFiles((d, name) -> name.endsWith(".dex") || name.endsWith(".jar"));
            if (dexArray == null || dexArray.length == 0) {
                throw new IOException("No dex files found for addon: " + addonId);
            }
            Arrays.sort(dexArray, Comparator.comparing(File::getName));

            StringBuilder dexPaths = new StringBuilder();
            for (File dexFile : dexArray) {
                // Android 14–17 (targetSdk 36) enforces read-only DCL files.
                ensureReadOnly(dexFile);
                if (dexFile.canWrite()) {
                    throw new IOException("Refusing to load writable dex file: " + dexFile.getName());
                }
                if (dexPaths.length() > 0) {
                    dexPaths.append(File.pathSeparator);
                }
                dexPaths.append(dexFile.getAbsolutePath());
            }

            try {
                String optimizedDir = null;
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O && ApplicationLoader.applicationContext != null) {
                    optimizedDir = ApplicationLoader.applicationContext.getCodeCacheDir().getAbsolutePath();
                }
                DexClassLoader classLoader = new DexClassLoader(
                        dexPaths.toString(),
                        optimizedDir,
                        libDir.getAbsolutePath(),
                        RuntimeAddonManager.class.getClassLoader()
                );
                Class<?> entryClass = classLoader.loadClass(entryClassName);
                Object instance = entryClass.getDeclaredConstructor().newInstance();
                if (!apiInterface.isInstance(instance)) {
                    throw new IOException("Addon entry does not implement " + apiInterface.getName());
                }
                T api = apiInterface.cast(instance);
                if (api instanceof TorAddonApi) {
                    ((TorAddonApi) api).init(libDir.getAbsolutePath());
                } else if (api instanceof VoskAddonApi) {
                    ((VoskAddonApi) api).init(libDir.getAbsolutePath());
                }
                nativeLoadedAddons.add(addonId);
                loadedClassLoaders.put(addonId, classLoader);
                loadedApis.put(addonId, api);
                return api;
            } catch (IOException ioe) {
                throw ioe;
            } catch (Throwable t) {
                throw new IOException("Failed to load addon " + addonId + ": " + t.getMessage(), t);
            }
        }
    }

    private static boolean isAllowedEntryClass(String addonId, String entryClass) {
        if (TextUtils.isEmpty(entryClass)) {
            return false;
        }
        if (ADDON_TOR.equals(addonId)) {
            return "app.exteraless.addons.tor.TorAddonEntry".equals(entryClass);
        }
        if (ADDON_VOSK.equals(addonId)) {
            return "app.exteraless.addons.vosk.VoskAddonEntry".equals(entryClass);
        }
        return false;
    }

    private RemoteAddonPackage fetchRemotePackage(String addonId, String abi, AtomicBoolean cancelFlag) throws Exception {
        byte[] jsonBytes = downloadAllowedHttpsBytes(MANIFEST_URL, MAX_MANIFEST_BYTES, cancelFlag);
        JSONObject root = new JSONObject(new String(jsonBytes, "UTF-8"));
        JSONObject addons = root.optJSONObject("addons");
        if (addons == null) {
            throw new IOException("Invalid addons manifest (missing addons object)");
        }
        JSONObject addonObj = addons.optJSONObject(addonId);
        if (addonObj == null) {
            throw new IOException("Addon not listed in manifest: " + addonId);
        }
        String version = addonObj.optString("version", "");
        JSONObject packages = addonObj.optJSONObject("packages");
        if (packages == null) {
            throw new IOException("Addon has no packages in manifest: " + addonId);
        }
        JSONObject pkgObj = packages.optJSONObject(abi);
        if (pkgObj == null) {
            throw new IOException("No addon package for ABI " + abi);
        }
        String url = pkgObj.optString("url", "").trim();
        String sha256 = pkgObj.optString("sha256", "").trim();
        long size = pkgObj.optLong("size", 0L);

        HttpUrl parsedUrl = HttpUrl.parse(url);
        if (!isAllowedHttpsUrl(parsedUrl)) {
            throw new IOException("Disallowed addon download URL: " + url);
        }
        if (!SHA256_PATTERN.matcher(sha256).matches()) {
            throw new IOException("Missing or invalid SHA-256 in manifest");
        }
        return new RemoteAddonPackage(addonId, version, abi, url, sha256, size);
    }

    private OkHttpClient createRestrictedClient() {
        return HttpClient.INSTANCE.getInstance().newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.SECONDS)
                .callTimeout(0, TimeUnit.SECONDS)
                .build();
    }

    private static boolean isAllowedHttpsUrl(@Nullable HttpUrl url) {
        if (url == null || !"https".equalsIgnoreCase(url.scheme())) {
            return false;
        }
        String host = url.host().toLowerCase(Locale.US);
        return "github.com".equals(host)
                || host.endsWith(".github.com")
                || "githubusercontent.com".equals(host)
                || host.endsWith(".githubusercontent.com");
    }

    private Response executeAllowedHttpsGet(OkHttpClient client, String initialUrl, AtomicBoolean cancelFlag) throws Exception {
        HttpUrl current = HttpUrl.parse(initialUrl);
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (cancelFlag.get()) {
                throw new InterruptedException("cancelled");
            }
            if (!isAllowedHttpsUrl(current)) {
                throw new IOException("Blocked non-allowlisted URL: " + current);
            }
            Request request = new Request.Builder()
                    .url(current)
                    .header("User-Agent", "MoltenGram-Addons")
                    .build();
            Response response = client.newCall(request).execute();
            int code = response.code();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String location = response.header("Location");
                response.close();
                if (TextUtils.isEmpty(location)) {
                    throw new IOException("Redirect without Location header");
                }
                HttpUrl next = current.resolve(location);
                if (!isAllowedHttpsUrl(next)) {
                    throw new IOException("Blocked redirect to disallowed host: " + next);
                }
                current = next;
                continue;
            }
            if (!response.isSuccessful()) {
                response.close();
                throw new IOException("HTTP " + code);
            }
            return response;
        }
        throw new IOException("Too many redirects");
    }

    private byte[] downloadAllowedHttpsBytes(String url, long maxBytes, AtomicBoolean cancelFlag) throws Exception {
        OkHttpClient client = createRestrictedClient();
        try (Response response = executeAllowedHttpsGet(client, url, cancelFlag)) {
            ResponseBody body = response.body();
            if (body == null) {
                throw new IOException("Empty manifest body");
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[16 * 1024];
            long total = 0;
            try (InputStream in = body.byteStream()) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    if (cancelFlag.get()) {
                        throw new InterruptedException("cancelled");
                    }
                    total += read;
                    if (total > maxBytes) {
                        throw new IOException("Manifest exceeds size limit");
                    }
                    out.write(buffer, 0, read);
                }
            }
            return out.toByteArray();
        }
    }

    private String downloadAllowedHttpsFile(String url, File dest, long expectedSize, String addonId, AtomicBoolean cancelFlag) throws Exception {
        OkHttpClient client = createRestrictedClient();
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (Response response = executeAllowedHttpsGet(client, url, cancelFlag)) {
            ResponseBody body = response.body();
            if (body == null) {
                throw new IOException("Empty download body");
            }
            long totalSize = expectedSize > 0 ? expectedSize : body.contentLength();
            if (totalSize > MAX_ZIP_BYTES) {
                throw new IOException("Addon archive exceeds size limit");
            }
            byte[] buffer = new byte[BUFFER_SIZE];
            long done = 0;
            long lastPublished = 0;
            try (InputStream in = body.byteStream();
                 OutputStream out = new FileOutputStream(dest)) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    if (cancelFlag.get()) {
                        throw new InterruptedException("cancelled");
                    }
                    done += read;
                    if (done > MAX_ZIP_BYTES) {
                        throw new IOException("Addon archive exceeds size limit");
                    }
                    out.write(buffer, 0, read);
                    digest.update(buffer, 0, read);
                    if (done - lastPublished >= 256 * 1024 || (totalSize > 0 && done >= totalSize)) {
                        lastPublished = done;
                        notifyProgress(addonId, done, totalSize);
                    }
                }
            }
        }
        return toHex(digest.digest());
    }

    private void extractAndVerifyZip(String addonId, String expectedAbi, File zipFile, AtomicBoolean cancelFlag) throws Exception {
        File root = getAddonsRootDir();
        if (root == null) {
            throw new IOException("Addons directory unavailable");
        }
        File target = new File(root, addonId);
        File staging = new File(root, addonId + ".staging");
        File backup = new File(root, addonId + ".backup");

        deleteRecursiveWritable(staging);
        deleteRecursiveWritable(backup);

        if (!staging.mkdirs()) {
            throw new IOException("Failed to create staging directory");
        }

        String canonicalStaging = staging.getCanonicalPath() + File.separator;
        Map<String, String> extractedHashes = new HashMap<>();
        long totalExtracted = 0;
        int entryCount = 0;

        try {
            byte[] buffer = new byte[BUFFER_SIZE];
            try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(new FileInputStream(zipFile), BUFFER_SIZE))) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    if (cancelFlag.get()) {
                        throw new InterruptedException("cancelled");
                    }
                    entryCount++;
                    if (entryCount > MAX_ZIP_ENTRIES) {
                        throw new IOException("Too many entries in addon archive");
                    }
                    String name = entry.getName();
                    if (entry.isDirectory()) {
                        continue;
                    }
                    if (!isAllowedArchiveEntry(name)) {
                        throw new IOException("Disallowed archive entry: " + name);
                    }
                    File outFile = new File(staging, name);
                    if (!outFile.getCanonicalPath().startsWith(canonicalStaging)) {
                        throw new IOException("Zip Slip detected: " + name);
                    }
                    File parent = outFile.getParentFile();
                    if (parent != null && !parent.exists() && !parent.mkdirs()) {
                        throw new IOException("Failed to create directory: " + parent.getName());
                    }

                    MessageDigest sha = MessageDigest.getInstance("SHA-256");
                    try (OutputStream out = new FileOutputStream(outFile)) {
                        int read;
                        while ((read = zis.read(buffer)) != -1) {
                            if (cancelFlag.get()) {
                                throw new InterruptedException("cancelled");
                            }
                            totalExtracted += read;
                            if (totalExtracted > MAX_EXTRACTED_BYTES) {
                                throw new IOException("Extracted addon exceeds size limit");
                            }
                            out.write(buffer, 0, read);
                            sha.update(buffer, 0, read);
                        }
                    }
                    if (extractedHashes.put(name, toHex(sha.digest())) != null) {
                        throw new IOException("Duplicate archive entry: " + name);
                    }
                }
            }

            File manifestFile = new File(staging, MANIFEST_FILE);
            if (!manifestFile.isFile()) {
                throw new IOException("Missing manifest.json in addon archive");
            }
            JSONObject manifest = readJsonFile(manifestFile);
            String manifestAddonId = manifest.optString("addonId", "");
            String manifestAbi = manifest.optString("abi", "");
            String entryClass = manifest.optString("entryClass", "");
            JSONObject filesObj = manifest.optJSONObject("files");

            if (!addonId.equals(manifestAddonId)) {
                throw new IOException("Archive addonId mismatch: " + manifestAddonId);
            }
            if (!expectedAbi.equals(manifestAbi)) {
                throw new IOException("Archive ABI mismatch: " + manifestAbi + " (expected " + expectedAbi + ")");
            }
            if (!isAllowedEntryClass(addonId, entryClass)) {
                throw new IOException("Invalid entryClass in manifest: " + entryClass);
            }
            if (filesObj == null || filesObj.length() == 0) {
                throw new IOException("Manifest files map is empty");
            }

            Set<String> expectedFiles = new HashSet<>();
            boolean hasDex = false;
            boolean hasSo = false;
            Iterator<String> keys = filesObj.keys();
            while (keys.hasNext()) {
                String path = keys.next();
                String expectedSha = filesObj.optString(path, "").trim();
                if (!SHA256_PATTERN.matcher(expectedSha).matches()) {
                    throw new IOException("Invalid sha256 entry for " + path);
                }
                if (!isAllowedPayloadEntry(path)) {
                    throw new IOException("Invalid payload entry in manifest: " + path);
                }
                String actualSha = extractedHashes.get(path);
                if (actualSha == null) {
                    throw new IOException("Missing expected file from archive: " + path);
                }
                if (!expectedSha.equalsIgnoreCase(actualSha)) {
                    throw new IOException("SHA-256 mismatch for " + path);
                }
                expectedFiles.add(path);
                if (DEX_ENTRY_PATTERN.matcher(path).matches()) {
                    hasDex = true;
                } else if (LIB_ENTRY_PATTERN.matcher(path).matches()) {
                    hasSo = true;
                }
            }
            if (!hasDex || !hasSo) {
                throw new IOException("Addon archive missing dex or native libraries");
            }

            // Ensure no unexpected extra payload files were smuggled in.
            for (String extractedPath : extractedHashes.keySet()) {
                if (!MANIFEST_FILE.equals(extractedPath) && !expectedFiles.contains(extractedPath)) {
                    throw new IOException("Unexpected unlisted file in archive: " + extractedPath);
                }
            }

            // Android 14–17 (targetSdk 36) DCL requirement: mark every .dex/.jar read-only BEFORE swap.
            File dexDir = new File(staging, "dex");
            File[] dexFiles = dexDir.listFiles((d, name) -> name.endsWith(".dex") || name.endsWith(".jar"));
            if (dexFiles == null || dexFiles.length == 0) {
                throw new IOException("No dex files present in staging");
            }
            for (File dexFile : dexFiles) {
                ensureReadOnly(dexFile);
                if (dexFile.canWrite()) {
                    throw new IOException("Failed to mark dex file read-only: " + dexFile.getName());
                }
            }

            File readyMarker = new File(staging, READY_MARKER);
            if (!readyMarker.createNewFile() && !readyMarker.isFile()) {
                throw new IOException("Failed to create ready marker");
            }

            // Atomic swap under per-addon lock (never replace while a previous instance is mid-load).
            synchronized (lockFor(addonId)) {
                loadedApis.remove(addonId);
                loadedClassLoaders.remove(addonId);
                if (target.exists()) {
                    makeWritableRecursive(target);
                    if (!target.renameTo(backup)) {
                        deleteRecursiveWritable(target);
                    }
                }
                if (!staging.renameTo(target)) {
                    if (backup.exists()) {
                        backup.renameTo(target);
                    }
                    throw new IOException("Failed to move staged addon into place");
                }
                deleteRecursiveWritable(backup);
            }
        } catch (Throwable t) {
            deleteRecursiveWritable(staging);
            deleteRecursiveWritable(backup);
            throw t;
        }
    }

    private static boolean isAllowedArchiveEntry(String name) {
        return MANIFEST_FILE.equals(name) || isAllowedPayloadEntry(name);
    }

    private static boolean isAllowedPayloadEntry(String name) {
        if (TextUtils.isEmpty(name) || name.contains("..") || name.startsWith("/") || name.contains("\\")) {
            return false;
        }
        return DEX_ENTRY_PATTERN.matcher(name).matches() || LIB_ENTRY_PATTERN.matcher(name).matches();
    }

    private static void ensureReadOnly(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        file.setWritable(false, false);
        file.setReadOnly();
    }

    private static void makeWritableRecursive(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        file.setWritable(true, false);
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    makeWritableRecursive(child);
                }
            }
        }
    }

    private static void deleteRecursiveWritable(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        file.setWritable(true, false);
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursiveWritable(child);
                }
            }
        }
        file.delete();
    }

    private static long directorySize(File file) {
        if (file == null || !file.exists()) {
            return 0L;
        }
        if (file.isFile()) {
            return file.length();
        }
        long size = 0L;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                size += directorySize(child);
            }
        }
        return size;
    }

    private static JSONObject readJsonFile(File file) throws IOException {
        try (FileInputStream fis = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            long total = 0;
            int read;
            while ((read = fis.read(buffer)) != -1) {
                total += read;
                if (total > MAX_MANIFEST_BYTES) {
                    throw new IOException("Manifest too large");
                }
                out.write(buffer, 0, read);
            }
            return new JSONObject(out.toString("UTF-8"));
        } catch (IOException e) {
            throw e;
        } catch (Throwable t) {
            throw new IOException("Invalid JSON manifest: " + t.getMessage(), t);
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format(Locale.US, "%02x", b & 0xff));
        }
        return sb.toString();
    }

    public static List<String> getSupportedAbisDescription() {
        String[] abis = Build.SUPPORTED_ABIS;
        return abis != null ? Arrays.asList(abis) : Collections.emptyList();
    }
}

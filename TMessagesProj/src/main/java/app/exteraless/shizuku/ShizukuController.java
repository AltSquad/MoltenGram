package app.exteraless.shizuku;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Build;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import app.exteraless.plugins.PluginSinkGate;
import rikka.shizuku.Shizuku;

public class ShizukuController {

    public enum RootManagerType {
        NONE,
        GENERIC,
        MAGISK,
        KITSUNE,
        KERNELSU,
        KERNELSU_NEXT,
        SUKISU,
        APATCH,
        SUPERSU
    }

    public interface Listener {
        void onShizukuStateChanged();
    }

    private static volatile ShizukuController instance;

    public static final int REQUEST_CODE_SHIZUKU = 9001;

    private final ArrayList<Listener> listeners = new ArrayList<>();

    private final Shizuku.OnBinderReceivedListener binderReceivedListener = () -> {
        AndroidUtilities.runOnUIThread(this::notifyStateChanged);
    };

    private final Shizuku.OnBinderDeadListener binderDeadListener = () -> {
        AndroidUtilities.runOnUIThread(this::notifyStateChanged);
    };

    public static ShizukuController getInstance() {
        if (PluginSinkGate.refuseFromPlugin("ShizukuController.getInstance", false)) return null;
        if (instance == null) {
            synchronized (ShizukuController.class) {
                if (instance == null) {
                    instance = new ShizukuController();
                }
            }
        }
        return instance;
    }

    private static final String[] SU_CANDIDATES = {
            "su",
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/data/adb/ksu/bin/su",
            "/data/adb/ap/bin/su",
            "/data/adb/magisk/su"
    };

    private volatile Boolean rootGranted = null;
    private volatile String resolvedSuPath = "su";
    private volatile String rootManagerName = "Root";
    private volatile RootManagerType rootManagerType = RootManagerType.NONE;
    private volatile boolean rootCheckInFlight = false;

    private ShizukuController() {
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener);
            Shizuku.addBinderDeadListener(binderDeadListener);
        } catch (Throwable t) {
            FileLog.e(t);
        }
        refreshRootAsync(null);
    }

    public void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) {
            listeners.add(l);
        }
    }

    public void removeListener(Listener l) {
        if (l != null) {
            listeners.remove(l);
        }
    }

    public void notifyStateChanged() {
        for (Listener l : new ArrayList<>(listeners)) {
            try {
                l.onShizukuStateChanged();
            } catch (Throwable ignored) {}
        }
    }

    public boolean isShizukuAppInstalled() {
        try {
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx == null) return false;
            PackageManager pm = ctx.getPackageManager();
            return isPkgInstalled(pm, "moe.shizuku.privileged.api")
                    || isPkgInstalled(pm, "moe.shizuku.manager");
        } catch (Throwable ignored) {
            return false;
        }
    }

    public boolean isShizukuAvailable() {
        if (!ShizukuConfig.getInstance().isShizukuEnabled()) {
            return false;
        }
        try {
            if (!isShizukuAppInstalled()) {
                return false;
            }
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean hasShizukuPermission() {
        if (!ShizukuConfig.getInstance().isShizukuEnabled()) {
            return false;
        }
        try {
            if (!isShizukuAvailable()) return false;
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean isRootBinaryPresent() {
        for (int i = 1; i < SU_CANDIDATES.length; i++) {
            try {
                File f = new File(SU_CANDIDATES[i]);
                if (f.exists() && f.canExecute()) {
                    return true;
                }
            } catch (Throwable ignored) {}
        }
        try {
            String pathEnv = System.getenv("PATH");
            if (!TextUtils.isEmpty(pathEnv)) {
                for (String dir : pathEnv.split(":")) {
                    if (TextUtils.isEmpty(dir)) continue;
                    File f = new File(dir, "su");
                    if (f.exists() && f.canExecute()) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    public boolean isRootGrantedRaw() {
        return Boolean.TRUE.equals(rootGranted);
    }

    public boolean hasRootPermission() {
        return ShizukuConfig.getInstance().isRootEnabled() && Boolean.TRUE.equals(rootGranted);
    }

    public RootManagerType getRootManagerType() {
        return rootManagerType != null ? rootManagerType : RootManagerType.NONE;
    }

    public String getRootManagerName() {
        return !TextUtils.isEmpty(rootManagerName) ? rootManagerName : "Root";
    }

    public int getRootManagerIconRes() {
        switch (getRootManagerType()) {
            case SUKISU:
                return R.drawable.ic_root_sukisu;
            case KERNELSU_NEXT:
                return R.drawable.ic_root_ksunext;
            case KERNELSU:
                return R.drawable.ic_root_kernelsu;
            case APATCH:
                return R.drawable.ic_root_apatch;
            case MAGISK:
            case KITSUNE:
                return R.drawable.ic_root_magisk;
            default:
                return R.drawable.msg_root_su;
        }
    }

    public int getStatusIconRes() {
        if (hasRootPermission()) {
            return getRootManagerIconRes();
        }
        if (hasShizukuPermission() || isShizukuAvailable()) {
            return R.drawable.ic_root_shizuku;
        }
        return R.drawable.msg_permissions;
    }

    private static String runVersionProbe(String suBin, String flag) {
        Process p = null;
        try {
            p = Runtime.getRuntime().exec(new String[]{suBin, flag});
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append(' ');
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                p.waitFor(2, TimeUnit.SECONDS);
            } else {
                p.waitFor();
            }
            return sb.toString().trim();
        } catch (Throwable ignored) {
            return "";
        } finally {
            if (p != null) {
                try { p.destroy(); } catch (Throwable ignored) {}
            }
        }
    }

    private void detectRootManager(String suBin) {
        String verRaw = runVersionProbe(suBin, "-v") + " " + runVersionProbe(suBin, "-V");
        String v = verRaw.toLowerCase(Locale.ROOT);

        Context ctx = ApplicationLoader.applicationContext;
        PackageManager pm = ctx != null ? ctx.getPackageManager() : null;

        // 1. Check explicit KernelSU forks & managers first (forks often report "KernelSU" in su -v)
        if (v.contains("resukisu") || (pm != null && (isPkgInstalled(pm, "com.resukisu.resukisu")
                || isPkgInstalled(pm, "org.bakasu.bakasu")))) {
            rootManagerType = RootManagerType.SUKISU;
            rootManagerName = "ReSukiSU";
            return;
        }
        if (v.contains("sukisu") || (pm != null && (isPkgInstalled(pm, "com.sukisu.nova")
                || isPkgInstalled(pm, "com.sukisu.nova.pr")
                || isPkgInstalled(pm, "com.sukisu.ultra")
                || isPkgInstalled(pm, "me.shirk.sukisu")
                || isPkgInstalled(pm, "com.shirk.sukisu")
                || isPkgInstalled(pm, "com.shirk.neko.kernelsu")
                || isPkgInstalled(pm, "com.shirkneko.kernelsu")))) {
            rootManagerType = RootManagerType.SUKISU;
            rootManagerName = "SukiSU Ultra";
            return;
        }
        if (v.contains("ksun") || v.contains("next") || (pm != null && (isPkgInstalled(pm, "com.rifsxd.ksunext")
                || isPkgInstalled(pm, "com.rifsxd.ksunext.debug")))) {
            rootManagerType = RootManagerType.KERNELSU_NEXT;
            rootManagerName = "KernelSU Next";
            return;
        }
        if (v.contains("rksu") || (pm != null && (isPkgInstalled(pm, "me.rsuntk.kernelsu")
                || isPkgInstalled(pm, "com.rsuntk.kernelsu")))) {
            rootManagerType = RootManagerType.KERNELSU;
            rootManagerName = "RKSU";
            return;
        }
        if (v.contains("wild") || (pm != null && (isPkgInstalled(pm, "com.wild.kernelsu")
                || isPkgInstalled(pm, "me.wild.kernelsu")))) {
            rootManagerType = RootManagerType.KERNELSU;
            rootManagerName = "Wild KSU";
            return;
        }
        if (v.contains("apatch") || (pm != null && (isPkgInstalled(pm, "me.bmax.apatch")
                || isPkgInstalled(pm, "me.bmax.apatch.next")))) {
            rootManagerType = RootManagerType.APATCH;
            rootManagerName = "APatch";
            return;
        }
        if (v.contains("kitsune") || v.contains("delta") || (pm != null && isPkgInstalled(pm, "io.github.huskydg.magisk"))) {
            rootManagerType = RootManagerType.KITSUNE;
            rootManagerName = "Kitsune Mask";
            return;
        }

        // 2. Check KernelSU packages that reuse me.weishu.kernelsu (e.g. MKSU, KowSU, custom forks) via their app label
        if (pm != null) {
            for (String ksuPkg : new String[]{"me.weishu.kernelsu", "me.weishu.kernelsu.pr", "com.weishu.kernelsu"}) {
                if (isPkgInstalled(pm, ksuPkg)) {
                    String label = getInstalledAppLabel(pm, ksuPkg);
                    String lower = label != null ? label.toLowerCase(Locale.ROOT) : "";
                    if (lower.contains("resukisu")) {
                        rootManagerType = RootManagerType.SUKISU;
                        rootManagerName = "ReSukiSU";
                    } else if (lower.contains("sukisu")) {
                        rootManagerType = RootManagerType.SUKISU;
                        rootManagerName = label;
                    } else if (lower.contains("next") || lower.contains("ksun")) {
                        rootManagerType = RootManagerType.KERNELSU_NEXT;
                        rootManagerName = label;
                    } else if (!TextUtils.isEmpty(label) && !"kernelsu".equalsIgnoreCase(label)) {
                        rootManagerType = RootManagerType.KERNELSU;
                        rootManagerName = label;
                    } else if (v.contains("mksu")) {
                        rootManagerType = RootManagerType.KERNELSU;
                        rootManagerName = "MKSU";
                    } else if (v.contains("kowsu")) {
                        rootManagerType = RootManagerType.KERNELSU;
                        rootManagerName = "KowSU";
                    } else {
                        rootManagerType = RootManagerType.KERNELSU;
                        rootManagerName = "KernelSU";
                    }
                    return;
                }
            }
        }

        if (v.contains("mksu")) {
            rootManagerType = RootManagerType.KERNELSU;
            rootManagerName = "MKSU";
            return;
        }
        if (v.contains("kowsu")) {
            rootManagerType = RootManagerType.KERNELSU;
            rootManagerName = "KowSU";
            return;
        }
        if (v.contains("kernelsu") || v.contains("ksu") || "/data/adb/ksu/bin/su".equals(suBin)) {
            rootManagerType = RootManagerType.KERNELSU;
            rootManagerName = "KernelSU";
            return;
        }
        if (v.contains("magisk") || "/data/adb/magisk/su".equals(suBin)
                || (pm != null && (isPkgInstalled(pm, "com.topjohnwu.magisk") || isPkgInstalled(pm, "io.github.vvb2060.magisk")))) {
            rootManagerType = RootManagerType.MAGISK;
            rootManagerName = (pm != null && isPkgInstalled(pm, "io.github.vvb2060.magisk")) ? "Magisk Alpha" : "Magisk";
            return;
        }
        if (v.contains("supersu") || (pm != null && isPkgInstalled(pm, "eu.chainfire.supersu"))) {
            rootManagerType = RootManagerType.SUPERSU;
            rootManagerName = "SuperSU";
            return;
        }

        rootManagerType = RootManagerType.GENERIC;
        rootManagerName = "Root";
    }

    private static String getInstalledAppLabel(PackageManager pm, String pkg) {
        try {
            CharSequence cs = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            return cs != null ? cs.toString().trim() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isPkgInstalled(PackageManager pm, String pkg) {
        try {
            pm.getPackageInfo(pkg, 0);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public boolean checkRootSync() {
        if (PluginSinkGate.refuseFromPlugin("ShizukuController.checkRootSync", false)) return false;
        if (!ShizukuConfig.getInstance().isRootEnabled()) {
            rootGranted = Boolean.FALSE;
            rootManagerType = RootManagerType.NONE;
            return false;
        }
        for (String suBin : SU_CANDIDATES) {
            if (!"su".equals(suBin)) {
                try {
                    File f = new File(suBin);
                    if (!f.exists()) continue;
                } catch (Throwable ignored) {
                    continue;
                }
            }
            Process p = null;
            try {
                p = Runtime.getRuntime().exec(new String[]{suBin, "-c", "id"});
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        sb.append(line);
                    }
                }
                boolean finished;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    finished = p.waitFor(4, TimeUnit.SECONDS);
                } else {
                    p.waitFor();
                    finished = true;
                }
                if (finished && p.exitValue() == 0 && sb.toString().contains("uid=0")) {
                    resolvedSuPath = suBin;
                    detectRootManager(suBin);
                    rootGranted = Boolean.TRUE;
                    return true;
                }
            } catch (Throwable ignored) {
            } finally {
                if (p != null) {
                    try { p.destroy(); } catch (Throwable ignored) {}
                }
            }
        }
        rootGranted = Boolean.FALSE;
        rootManagerType = RootManagerType.NONE;
        return false;
    }

    public void refreshRootAsync(Utilities.Callback<Boolean> callback) {
        if (!ShizukuConfig.getInstance().isRootEnabled()) {
            rootGranted = Boolean.FALSE;
            rootManagerType = RootManagerType.NONE;
            if (callback != null) {
                AndroidUtilities.runOnUIThread(() -> callback.run(false));
            }
            return;
        }
        if (rootCheckInFlight) {
            if (callback != null) {
                AndroidUtilities.runOnUIThread(() -> callback.run(hasRootPermission()));
            }
            return;
        }
        rootCheckInFlight = true;
        Utilities.globalQueue.postRunnable(() -> {
            boolean prev = hasRootPermission();
            String prevName = rootManagerName;
            boolean granted = checkRootSync();
            rootCheckInFlight = false;
            AndroidUtilities.runOnUIThread(() -> {
                if (prev != granted || !TextUtils.equals(prevName, rootManagerName)) {
                    notifyStateChanged();
                }
                if (callback != null) {
                    callback.run(granted);
                }
            });
        });
    }

    public void requestRootPermission(Utilities.Callback<Boolean> callback) {
        if (PluginSinkGate.refuseFromPlugin("ShizukuController.requestRootPermission", false)) return;
        ShizukuConfig.getInstance().setRootEnabled(true);
        Utilities.globalQueue.postRunnable(() -> {
            boolean granted = checkRootSync();
            AndroidUtilities.runOnUIThread(() -> {
                notifyStateChanged();
                if (callback != null) {
                    callback.run(granted);
                }
            });
        });
    }

    public boolean isAvailable() {
        return isShizukuAvailable()
                || (ShizukuConfig.getInstance().isRootEnabled() && (hasRootPermission() || isRootBinaryPresent()));
    }

    public boolean hasPermission() {
        return hasShizukuPermission() || hasRootPermission();
    }

    public void requestPermission(int requestCode) {
        if (PluginSinkGate.refuseFromPlugin("ShizukuController.requestPermission", false)) return;
        try {
            if (isShizukuAvailable()) {
                Shizuku.requestPermission(requestCode);
            } else if (ShizukuConfig.getInstance().isRootEnabled()) {
                requestRootPermission(null);
            }
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    // --- Strict security allowlist for privileged commands ---

    private static final Pattern SAFE_PKG = Pattern.compile("^[A-Za-z0-9_.]+$");
    private static final Pattern ALLOWED_PM_INSTALL_STREAM = Pattern.compile(
            "^pm install -r (--bypass-low-target-sdk-block )?-S [1-9][0-9]{0,11}$"
    );
    private static final Pattern ALLOWED_APPOPS = Pattern.compile(
            "^cmd appops set [A-Za-z0-9_.]+ (RUN_IN_BACKGROUND|RUN_ANY_IN_BACKGROUND|START_FOREGROUND|WAKE_LOCK) allow$"
    );
    private static final Pattern ALLOWED_GLYPH_STRIP = Pattern.compile(
            "^if \\[ -e /sys/class/leds/led_strips/operating_mode \\]; then echo 1 > /sys/class/leds/led_strips/operating_mode 2>/dev/null; fi; "
                    + "if \\[ -e /sys/class/leds/led_strips/single_brightness \\]; then echo \"(13 255|13 0)\" > /sys/class/leds/led_strips/single_brightness 2>/dev/null; "
                    + "echo \"(33 255|33 0)\" > /sys/class/leds/led_strips/single_brightness 2>/dev/null; fi$"
    );
    private static final Pattern ALLOWED_GLYPH_RED = Pattern.compile(
            "^for p in /sys/class/leds/red/brightness /sys/class/leds/led:red/brightness /sys/class/leds/aw20036:led_red/brightness /sys/class/leds/rec_led/brightness; do "
                    + "if \\[ -e \"\\$p\" \\]; then echo (255|0) > \"\\$p\" 2>/dev/null; fi; done$"
    );

    private static boolean hasShellMeta(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == ';' || c == '|' || c == '&' || c == '$' || c == '`'
                    || c == '<' || c == '>' || c == '(' || c == ')'
                    || c == '\n' || c == '\r' || c == '\0') {
                return true;
            }
        }
        return false;
    }

    private static boolean isAllowedCommand(String script) {
        if (TextUtils.isEmpty(script)) return false;
        if (script.indexOf('\n') >= 0 || script.indexOf('\r') >= 0
                || script.indexOf('\0') >= 0 || script.indexOf('`') >= 0 || script.contains("$(")) {
            return false;
        }

        // Exact Nothing Glyph sysfs commands (hardcoded, no dynamic input)
        if (ALLOWED_GLYPH_STRIP.matcher(script).matches()) return true;
        if (ALLOWED_GLYPH_RED.matcher(script).matches()) return true;

        // Every other command must be completely free of shell metacharacters
        if (hasShellMeta(script)) return false;

        if ("pm trim-caches 999999999999999999".equals(script)) return true;
        if (ALLOWED_PM_INSTALL_STREAM.matcher(script).matches()) return true;

        String pkg = ApplicationLoader.applicationContext != null
                ? ApplicationLoader.applicationContext.getPackageName() : null;
        if (!TextUtils.isEmpty(pkg) && SAFE_PKG.matcher(pkg).matches()) {
            if (("cmd deviceidle whitelist +" + pkg).equals(script)) return true;
            if (("dumpsys deviceidle whitelist +" + pkg).equals(script)) return true;
            if (("am set-standby-bucket " + pkg + " active").equals(script)) return true;
            if (("cmd package compile -m speed-profile " + pkg).equals(script)) return true;
            if (script.startsWith("cmd appops set " + pkg + " ") && ALLOWED_APPOPS.matcher(script).matches()) return true;
        }

        int uid = -1;
        try {
            if (ApplicationLoader.applicationContext != null && ApplicationLoader.applicationContext.getApplicationInfo() != null) {
                uid = ApplicationLoader.applicationContext.getApplicationInfo().uid;
            }
        } catch (Throwable ignored) {}
        if (uid > 0 && ("cmd netpolicy add restrict-background-whitelist " + uid).equals(script)) {
            return true;
        }
        return false;
    }

    private static String extractScript(String[] cmd) {
        if (cmd == null || cmd.length == 0) return null;
        if (cmd.length == 3 && ("sh".equals(cmd[0]) || "/system/bin/sh".equals(cmd[0])) && "-c".equals(cmd[1])) {
            return cmd[2];
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cmd.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(cmd[i]);
        }
        return sb.toString();
    }

    private Process execRoot(String[] cmd) {
        if (PluginSinkGate.refuseFromPlugin("ShizukuController.execRoot", false)) return null;
        if (!hasRootPermission()) return null;
        String script = extractScript(cmd);
        if (!isAllowedCommand(script)) {
            FileLog.e("ShizukuController: blocked non-allowlisted root command");
            return null;
        }
        try {
            String suBin = !TextUtils.isEmpty(resolvedSuPath) ? resolvedSuPath : "su";
            return Runtime.getRuntime().exec(new String[]{suBin, "-c", script});
        } catch (Throwable t) {
            FileLog.e(t);
            return null;
        }
    }

    private Process exec(String[] cmd) {
        if (PluginSinkGate.refuseFromPlugin("ShizukuController.exec", false)) return null;
        String script = extractScript(cmd);
        if (!isAllowedCommand(script)) {
            FileLog.e("ShizukuController: blocked non-allowlisted command");
            return null;
        }
        if (hasShizukuPermission()) {
            try {
                Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
                m.setAccessible(true);
                Process p = (Process) m.invoke(null, cmd, null, null);
                if (p != null) {
                    return p;
                }
            } catch (Throwable t) {
                FileLog.e(t);
            }
        }
        if (hasRootPermission()) {
            return execRoot(cmd);
        }
        return null;
    }

    private String runCommand(String cmd) {
        if (PluginSinkGate.refuseFromPlugin("ShizukuController.runCommand", false)) return null;
        if (!isAllowedCommand(cmd)) {
            FileLog.e("ShizukuController: blocked non-allowlisted command");
            return null;
        }
        try {
            Process p = exec(new String[]{"sh", "-c", cmd});
            if (p == null) return null;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append("\n");
                }
            }
            p.waitFor();
            return sb.toString().trim();
        } catch (Throwable t) {
            FileLog.e(t);
            return null;
        }
    }

    // --- APK signing & integrity verification ---

    private static Set<String> extractCertDigests(PackageInfo info) {
        Set<String> digests = new HashSet<>();
        if (info == null) return digests;
        try {
            Signature[] sigs = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                SigningInfo si = info.signingInfo;
                if (si != null) {
                    sigs = si.hasMultipleSigners() ? si.getApkContentsSigners() : si.getSigningCertificateHistory();
                }
            }
            if ((sigs == null || sigs.length == 0) && info.signatures != null) {
                sigs = info.signatures;
            }
            if (sigs != null) {
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                for (Signature s : sigs) {
                    if (s == null) continue;
                    byte[] hash = md.digest(s.toByteArray());
                    StringBuilder hex = new StringBuilder(hash.length * 2);
                    for (byte b : hash) {
                        hex.append(String.format(Locale.US, "%02x", b & 0xFF));
                    }
                    digests.add(hex.toString());
                }
            }
        } catch (Throwable t) {
            FileLog.e("ShizukuController: failed to extract cert digests", t);
        }
        return digests;
    }

    @SuppressWarnings("deprecation")
    private static PackageInfo getArchiveInfoWithSigs(PackageManager pm, String apkPath) {
        int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? PackageManager.GET_SIGNING_CERTIFICATES
                : PackageManager.GET_SIGNATURES;
        PackageInfo info = pm.getPackageArchiveInfo(apkPath, flags);
        if (info == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info = pm.getPackageArchiveInfo(apkPath, PackageManager.GET_SIGNATURES);
        }
        return info;
    }

    @SuppressWarnings("deprecation")
    private static PackageInfo getInstalledInfoWithSigs(PackageManager pm, String pkgName) {
        try {
            int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? PackageManager.GET_SIGNING_CERTIFICATES
                    : PackageManager.GET_SIGNATURES;
            return pm.getPackageInfo(pkgName, flags);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Verifies that an OTA APK matches the running MoltenGram package name,
     * has the exact same signing certificate SHA-256, and is not a downgrade.
     */
    public static boolean verifySelfUpdateApk(Context context, File apkFile, boolean requireStrictlyNewer) {
        if (context == null || apkFile == null || !apkFile.exists() || apkFile.length() <= 0) {
            return false;
        }
        try {
            PackageManager pm = context.getPackageManager();
            String selfPkg = context.getPackageName();
            PackageInfo archiveInfo = getArchiveInfoWithSigs(pm, apkFile.getAbsolutePath());
            if (archiveInfo == null || !TextUtils.equals(selfPkg, archiveInfo.packageName)) {
                FileLog.e("ShizukuController: OTA APK package mismatch");
                return false;
            }
            long apkCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                    ? archiveInfo.getLongVersionCode()
                    : archiveInfo.versionCode;
            if (requireStrictlyNewer ? (apkCode <= BuildConfig.VERSION_CODE) : (apkCode < BuildConfig.VERSION_CODE)) {
                FileLog.e("ShizukuController: OTA APK version downgrade rejected (" + apkCode + " vs " + BuildConfig.VERSION_CODE + ")");
                return false;
            }
            PackageInfo selfInfo = getInstalledInfoWithSigs(pm, selfPkg);
            Set<String> selfSigs = extractCertDigests(selfInfo);
            Set<String> apkSigs = extractCertDigests(archiveInfo);
            if (selfSigs.isEmpty() || apkSigs.isEmpty()) {
                FileLog.e("ShizukuController: missing signing certificates on OTA APK");
                return false;
            }
            boolean matched = false;
            for (String s : apkSigs) {
                if (selfSigs.contains(s)) {
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                FileLog.e("ShizukuController: OTA APK signing certificate mismatch");
                return false;
            }
            return true;
        } catch (Throwable t) {
            FileLog.e("ShizukuController: verifySelfUpdateApk failed", t);
            return false;
        }
    }

    public interface InstallListener {
        void onProgress(int percent);
        void onInstalling();
        void onSuccess();
        void onError(String message);
    }

    /**
     * Silently installs a verified self-update OTA APK via stdin streaming (no temp file in /data/local/tmp, no downgrade flag).
     */
    public boolean silentInstallSelfUpdate(File apkFile, InstallListener listener) {
        if (PluginSinkGate.refuseFromPlugin("ShizukuController.silentInstallSelfUpdate", false)) {
            if (listener != null) listener.onError("Blocked for plugins");
            return false;
        }
        if (!ShizukuConfig.getInstance().isSilentUpdatesEnabled()) {
            if (listener != null) listener.onError("Silent updates disabled");
            return false;
        }
        if (!verifySelfUpdateApk(ApplicationLoader.applicationContext, apkFile, false)) {
            if (listener != null) listener.onError("APK signature or package verification failed");
            return false;
        }
        return streamPmInstall(apkFile, false, listener);
    }

    /**
     * Silently installs an APK from chat via stdin streaming (no /data/local/tmp TOCTOU, no -d downgrade).
     * Refuses to overwrite MoltenGram itself unless signing certificate matches.
     */
    public boolean silentInstallApk(File apkFile, InstallListener listener) {
        if (PluginSinkGate.refuseFromPlugin("ShizukuController.silentInstallApk", false)) {
            if (listener != null) listener.onError("Blocked for plugins");
            return false;
        }
        if (!ShizukuConfig.getInstance().isSilentApkEnabled()) {
            if (listener != null) listener.onError("Silent APK install disabled");
            return false;
        }
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx != null && apkFile != null && apkFile.exists()) {
            try {
                PackageInfo archiveInfo = getArchiveInfoWithSigs(ctx.getPackageManager(), apkFile.getAbsolutePath());
                if (archiveInfo != null && TextUtils.equals(ctx.getPackageName(), archiveInfo.packageName)) {
                    if (!verifySelfUpdateApk(ctx, apkFile, false)) {
                        if (listener != null) listener.onError("Refused unsigned or mismatched self-package APK");
                        return false;
                    }
                }
            } catch (Throwable t) {
                FileLog.e(t);
            }
        }
        return streamPmInstall(apkFile, Build.VERSION.SDK_INT >= 34, listener);
    }

    private boolean streamPmInstall(File apkFile, boolean bypassLowTargetSdk, InstallListener listener) {
        if (apkFile == null || !apkFile.exists() || apkFile.length() <= 0) {
            if (listener != null) listener.onError("APK file not found or empty");
            return false;
        }
        if (!hasPermission()) {
            if (listener != null) listener.onError("No Root or Shizuku permission");
            return false;
        }
        long totalBytes = apkFile.length();
        String bypass = bypassLowTargetSdk ? "--bypass-low-target-sdk-block " : "";
        String installCmd = "pm install -r " + bypass + "-S " + totalBytes;

        Process pmProcess = null;
        try {
            pmProcess = exec(new String[]{"sh", "-c", installCmd});
            if (pmProcess == null) {
                if (listener != null) listener.onError("Failed to start pm install");
                return false;
            }

            final Process proc = pmProcess;
            StringBuilder out = new StringBuilder();
            StringBuilder err = new StringBuilder();
            Thread tOut = new Thread(() -> {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream()))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        out.append(line).append("\n");
                    }
                } catch (Throwable ignored) {}
            });
            Thread tErr = new Thread(() -> {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(proc.getErrorStream()))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        err.append(line).append("\n");
                    }
                } catch (Throwable ignored) {}
            });
            tOut.start();
            tErr.start();

            long written = 0;
            int lastPercent = -1;
            try (OutputStream os = pmProcess.getOutputStream();
                 FileInputStream fis = new FileInputStream(apkFile)) {
                byte[] buf = new byte[65536];
                int read;
                while ((read = fis.read(buf)) != -1) {
                    os.write(buf, 0, read);
                    written += read;
                    int percent = (int) (written * 100 / totalBytes);
                    if (percent != lastPercent && listener != null) {
                        lastPercent = percent;
                        listener.onProgress(percent);
                    }
                }
                os.flush();
            }

            if (listener != null) {
                listener.onInstalling();
            }

            int exitCode = pmProcess.waitFor();
            try { tOut.join(1500); } catch (InterruptedException ignored) {}
            try { tErr.join(1500); } catch (InterruptedException ignored) {}

            String output = out.toString().trim();
            String error = err.toString().trim();

            if (exitCode == 0 || output.contains("Success")) {
                if (listener != null) listener.onSuccess();
                return true;
            } else {
                String failMsg = !TextUtils.isEmpty(error) ? error : (!TextUtils.isEmpty(output) ? output : "Exit code " + exitCode);
                FileLog.e("ShizukuController pm install failed: " + failMsg);
                if (listener != null) listener.onError(failMsg);
                return false;
            }
        } catch (Throwable t) {
            FileLog.e("ShizukuController install exception", t);
            if (listener != null) listener.onError(t.getMessage());
            return false;
        } finally {
            if (pmProcess != null) {
                try { pmProcess.destroy(); } catch (Throwable ignored) {}
            }
        }
    }

    public boolean silentInstallApk(File apkFile) {
        return silentInstallApk(apkFile, null);
    }

    public boolean setUnrestrictedBackground() {
        return boostNotificationPerformance();
    }

    public boolean boostNotificationPerformance() {
        if (PluginSinkGate.refuseFromPlugin("ShizukuController.boostNotificationPerformance", false)) return false;
        if (!hasPermission()) {
            return false;
        }
        try {
            String pkg = ApplicationLoader.applicationContext.getPackageName();
            runCommand("cmd deviceidle whitelist +" + pkg);
            runCommand("dumpsys deviceidle whitelist +" + pkg);
            runCommand("am set-standby-bucket " + pkg + " active");
            runCommand("cmd appops set " + pkg + " RUN_IN_BACKGROUND allow");
            runCommand("cmd appops set " + pkg + " RUN_ANY_IN_BACKGROUND allow");
            runCommand("cmd appops set " + pkg + " START_FOREGROUND allow");
            runCommand("cmd appops set " + pkg + " WAKE_LOCK allow");

            try {
                int uid = ApplicationLoader.applicationContext.getApplicationInfo().uid;
                runCommand("cmd netpolicy add restrict-background-whitelist " + uid);
            } catch (Throwable ignored) {}

            return true;
        } catch (Throwable t) {
            FileLog.e(t);
            return false;
        }
    }

    public boolean isNotificationBoostActive() {
        if (!hasPermission()) {
            return false;
        }
        try {
            android.os.PowerManager pm = (android.os.PowerManager) ApplicationLoader.applicationContext.getSystemService(Context.POWER_SERVICE);
            boolean batteryOk = pm == null || pm.isIgnoringBatteryOptimizations(ApplicationLoader.applicationContext.getPackageName());
            if (!batteryOk) {
                return false;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                android.app.usage.UsageStatsManager usm = (android.app.usage.UsageStatsManager)
                        ApplicationLoader.applicationContext.getSystemService(Context.USAGE_STATS_SERVICE);
                if (usm != null) {
                    int bucket = usm.getAppStandbyBucket();
                    return bucket <= 20;
                }
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean trimCaches() {
        if (PluginSinkGate.refuseFromPlugin("ShizukuController.trimCaches", false)) return false;
        try {
            String res = runCommand("pm trim-caches 999999999999999999");
            return res != null;
        } catch (Throwable t) {
            FileLog.e(t);
            return false;
        }
    }

    public boolean optimizeDex() {
        if (PluginSinkGate.refuseFromPlugin("ShizukuController.optimizeDex", false)) return false;
        try {
            String pkg = ApplicationLoader.applicationContext.getPackageName();
            String res = runCommand("cmd package compile -m speed-profile " + pkg);
            return res != null;
        } catch (Throwable t) {
            FileLog.e(t);
            return false;
        }
    }

    public void setGlyphRedLed(boolean active) {
        if (PluginSinkGate.refuseFromPlugin("ShizukuController.setGlyphRedLed", false)) return;
        if (!hasPermission()) return;
        final String payload = active ? "255" : "0";
        final String stripPayload1 = active ? "13 255" : "13 0";
        final String stripPayload2 = active ? "33 255" : "33 0";
        String stripCmd = "if [ -e /sys/class/leds/led_strips/operating_mode ]; then echo 1 > /sys/class/leds/led_strips/operating_mode 2>/dev/null; fi; "
                + "if [ -e /sys/class/leds/led_strips/single_brightness ]; then echo \"" + stripPayload1 + "\" > /sys/class/leds/led_strips/single_brightness 2>/dev/null; "
                + "echo \"" + stripPayload2 + "\" > /sys/class/leds/led_strips/single_brightness 2>/dev/null; fi";
        String shellCmd = "for p in /sys/class/leds/red/brightness /sys/class/leds/led:red/brightness /sys/class/leds/aw20036:led_red/brightness /sys/class/leds/rec_led/brightness; do "
                + "if [ -e \"$p\" ]; then echo " + payload + " > \"$p\" 2>/dev/null; fi; done";
        runCommand(stripCmd);
        runCommand(shellCmd);
    }

    public void openShizukuApp(Context context) {
        if (context == null) return;
        try {
            Intent intent = context.getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
            if (intent != null) {
                context.startActivity(intent);
                return;
            }
        } catch (Exception ignored) {}
        try {
            Browser.openUrl(context, "https://shizuku.rikka.app/");
        } catch (Exception ignored) {}
    }
}

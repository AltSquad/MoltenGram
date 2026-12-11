package app.exteraless.shizuku;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.browser.Browser;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import app.exteraless.plugins.PluginSinkGate;
import rikka.shizuku.Shizuku;

public class ShizukuController {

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

    public boolean isShizukuAvailable() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    public boolean hasShizukuPermission() {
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

    public boolean hasRootPermission() {
        return Boolean.TRUE.equals(rootGranted);
    }

    public String getRootManagerName() {
        return !TextUtils.isEmpty(rootManagerName) ? rootManagerName : "Root";
    }

    private String detectRootManager(String suBin) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{suBin, "-v"});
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
            String v = sb.toString().toLowerCase();
            if (v.contains("kernelsu") || v.contains("ksu")) return "KernelSU";
            if (v.contains("apatch")) return "APatch";
            if (v.contains("magisk")) return "Magisk";
            if (v.contains("supersu")) return "SuperSU";
        } catch (Throwable ignored) {}
        try {
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx != null) {
                PackageManager pm = ctx.getPackageManager();
                if (isPkgInstalled(pm, "com.rifsxd.ksunext")) return "KernelSU-Next";
                if (isPkgInstalled(pm, "me.weishu.kernelsu")) return "KernelSU";
                if (isPkgInstalled(pm, "me.bmax.apatch")) return "APatch";
                if (isPkgInstalled(pm, "com.topjohnwu.magisk") || isPkgInstalled(pm, "io.github.huskydg.magisk")) return "Magisk";
            }
        } catch (Throwable ignored) {}
        return "Root";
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
                    rootManagerName = detectRootManager(suBin);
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
        return false;
    }

    public void refreshRootAsync(Utilities.Callback<Boolean> callback) {
        if (rootCheckInFlight) {
            if (callback != null) {
                AndroidUtilities.runOnUIThread(() -> callback.run(hasRootPermission()));
            }
            return;
        }
        rootCheckInFlight = true;
        Utilities.globalQueue.postRunnable(() -> {
            boolean prev = hasRootPermission();
            boolean granted = checkRootSync();
            rootCheckInFlight = false;
            AndroidUtilities.runOnUIThread(() -> {
                if (prev != granted) {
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
        return isShizukuAvailable() || hasRootPermission() || isRootBinaryPresent();
    }

    public boolean hasPermission() {
        return hasShizukuPermission() || hasRootPermission();
    }

    public void requestPermission(int requestCode) {
        if (PluginSinkGate.refuseFromPlugin("ShizukuController.requestPermission", false)) return;
        try {
            if (isShizukuAvailable()) {
                Shizuku.requestPermission(requestCode);
            } else {
                requestRootPermission(null);
            }
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    private static String shellQuote(String arg) {
        if (arg == null) return "''";
        return "'" + arg.replace("'", "'\"'\"'") + "'";
    }

    private static final Pattern ALLOWED_TMP_CAT = Pattern.compile("^cat > /data/local/tmp/shizuku_install_[0-9]+\\.apk$");
    private static final Pattern ALLOWED_TMP_RM = Pattern.compile("^rm -f /data/local/tmp/shizuku_install_[0-9]+\\.apk$");
    private static final Pattern ALLOWED_PM_INSTALL = Pattern.compile(
            "^chmod 644 /data/local/tmp/shizuku_install_[0-9]+\\.apk; pm install -r -d (--bypass-low-target-sdk-block )?/data/local/tmp/shizuku_install_[0-9]+\\.apk; RES=\\$\\?; rm -f /data/local/tmp/shizuku_install_[0-9]+\\.apk; exit \\$RES$"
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

    private static boolean isAllowedCommand(String script) {
        if (TextUtils.isEmpty(script)) return false;
        if (script.indexOf('\n') >= 0 || script.indexOf('\r') >= 0 || script.indexOf('`') >= 0 || script.contains("$(")) {
            return false;
        }
        String pkg = ApplicationLoader.applicationContext != null
                ? ApplicationLoader.applicationContext.getPackageName() : null;
        int uid = -1;
        try {
            if (ApplicationLoader.applicationContext != null && ApplicationLoader.applicationContext.getApplicationInfo() != null) {
                uid = ApplicationLoader.applicationContext.getApplicationInfo().uid;
            }
        } catch (Throwable ignored) {}

        if ("pm trim-caches 999999999999999999".equals(script)) return true;
        if (ALLOWED_TMP_CAT.matcher(script).matches()) return true;
        if (ALLOWED_TMP_RM.matcher(script).matches()) return true;
        if (ALLOWED_PM_INSTALL.matcher(script).matches()) return true;
        if (ALLOWED_GLYPH_STRIP.matcher(script).matches()) return true;
        if (ALLOWED_GLYPH_RED.matcher(script).matches()) return true;

        if (!TextUtils.isEmpty(pkg)) {
            if (("cmd deviceidle whitelist +" + pkg).equals(script)) return true;
            if (("dumpsys deviceidle whitelist +" + pkg).equals(script)) return true;
            if (("am set-standby-bucket " + pkg + " active").equals(script)) return true;
            if (("cmd package compile -m speed-profile " + pkg).equals(script)) return true;
            if (script.startsWith("cmd appops set " + pkg + " ") && ALLOWED_APPOPS.matcher(script).matches()) return true;
        }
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
        if (cmd.length == 3 && "rm".equals(cmd[0]) && "-f".equals(cmd[1]) && cmd[2] != null) {
            return "rm -f " + cmd[2];
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cmd.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(shellQuote(cmd[i]));
        }
        return sb.toString();
    }

    private Process execRoot(String[] cmd) {
        if (PluginSinkGate.refuseFromPlugin("ShizukuController.execRoot", false)) return null;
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

    public interface InstallListener {
        void onProgress(int percent);
        void onInstalling();
        void onSuccess();
        void onError(String message);
    }

    public boolean silentInstallApk(File apkFile, InstallListener listener) {
        if (PluginSinkGate.refuseFromPlugin("ShizukuController.silentInstallApk", false)) {
            if (listener != null) listener.onError("Blocked for plugins");
            return false;
        }
        if (apkFile == null || !apkFile.exists() || apkFile.length() <= 0) {
            if (listener != null) listener.onError("APK file not found or empty");
            return false;
        }
        String tmpName = "/data/local/tmp/shizuku_install_" + System.currentTimeMillis() + ".apk";
        try {
            Process catProcess = exec(new String[]{"sh", "-c", "cat > " + tmpName});
            if (catProcess == null) {
                if (listener != null) listener.onError("Failed to start Shizuku process");
                return false;
            }

            long totalBytes = apkFile.length();
            long written = 0;
            int lastPercent = -1;

            try (OutputStream os = catProcess.getOutputStream();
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

            int catExit = catProcess.waitFor();
            if (catExit != 0) {
                exec(new String[]{"rm", "-f", tmpName});
                if (listener != null) listener.onError("Failed to copy APK (exit code: " + catExit + ")");
                return false;
            }

            if (listener != null) {
                listener.onInstalling();
            }

            String bypass = Build.VERSION.SDK_INT >= 34 ? "--bypass-low-target-sdk-block " : "";
            String installCmd = "chmod 644 " + tmpName + "; pm install -r -d " + bypass + tmpName + "; RES=$?; rm -f " + tmpName + "; exit $RES";
            Process pmProcess = exec(new String[]{"sh", "-c", installCmd});
            if (pmProcess == null) {
                exec(new String[]{"rm", "-f", tmpName});
                if (listener != null) listener.onError("Failed to start pm install via Shizuku");
                return false;
            }

            StringBuilder out = new StringBuilder();
            StringBuilder err = new StringBuilder();
            Thread tOut = new Thread(() -> {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(pmProcess.getInputStream()))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        out.append(line).append("\n");
                    }
                } catch (Throwable ignored) {}
            });
            Thread tErr = new Thread(() -> {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(pmProcess.getErrorStream()))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        err.append(line).append("\n");
                    }
                } catch (Throwable ignored) {}
            });
            tOut.start();
            tErr.start();

            int exitCode = pmProcess.waitFor();
            try { tOut.join(1000); } catch (InterruptedException ignored) {}
            try { tErr.join(1000); } catch (InterruptedException ignored) {}

            String output = out.toString().trim();
            String error = err.toString().trim();

            if (exitCode == 0 || output.contains("Success")) {
                if (listener != null) listener.onSuccess();
                return true;
            } else {
                String failMsg = !TextUtils.isEmpty(error) ? error : (!TextUtils.isEmpty(output) ? output : "Exit code " + exitCode);
                FileLog.e("Shizuku pm install failed: " + failMsg);
                if (listener != null) listener.onError(failMsg);
                return false;
            }
        } catch (Throwable t) {
            FileLog.e("Shizuku install exception", t);
            try { exec(new String[]{"rm", "-f", tmpName}); } catch (Throwable ignored) {}
            if (listener != null) listener.onError(t.getMessage());
            return false;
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
            // Whitelist from battery optimization / Doze (deep & light doze)
            runCommand("cmd deviceidle whitelist +" + pkg);
            runCommand("dumpsys deviceidle whitelist +" + pkg);

            // Set app standby bucket to active (bucket 10: no delays, unmetered alarms/jobs)
            runCommand("am set-standby-bucket " + pkg + " active");

            // Lift AppOps background, wake lock, and foreground restrictions
            runCommand("cmd appops set " + pkg + " RUN_IN_BACKGROUND allow");
            runCommand("cmd appops set " + pkg + " RUN_ANY_IN_BACKGROUND allow");
            runCommand("cmd appops set " + pkg + " START_FOREGROUND allow");
            runCommand("cmd appops set " + pkg + " WAKE_LOCK allow");

            // Allow background network under Data Saver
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
                    return bucket <= 20; // active or exempted or working_set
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

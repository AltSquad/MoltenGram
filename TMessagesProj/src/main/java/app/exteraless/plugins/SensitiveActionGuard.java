package app.exteraless.plugins;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLObject;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.LaunchActivity;

import java.util.Locale;

/**
 * Runtime confirmation guard for sensitive Telegram TL requests initiated by plugins
 * (spending Telegram Stars, transferring/upgrading gifts, changing account security/sessions).
 */
public final class SensitiveActionGuard {

    public interface DecisionCallback {
        void onDecision(boolean allowed);
    }

    private SensitiveActionGuard() {}

    public static boolean isSensitiveRequest(@Nullable TLObject request) {
        return describeAction(request) != null;
    }

    /**
     * Returns a human-readable description of the sensitive action, or {@code null}
     * if the request is not considered sensitive.
     */
    @Nullable
    public static String describeAction(@Nullable TLObject request) {
        if (request == null) {
            return null;
        }
        String name = request.getClass().getSimpleName();
        String lower = name.toLowerCase(Locale.US);
        boolean isRu = isRussian();

        // Telegram Stars & Gifts
        if (lower.contains("sendstarsform")
                || lower.contains("sendpaymentform")
                || lower.contains("refundstarscharge")
                || lower.contains("buygiftupgrade")) {
            return isRu ? "Трата Telegram Stars / оплата (" + name + ")"
                    : "Spend Telegram Stars / payment (" + name + ")";
        }
        if (lower.contains("transferstargift")
                || lower.contains("convertstargift")
                || lower.contains("upgradestargift")
                || lower.contains("sendgift")) {
            return isRu ? "Передача или изменение подарка (" + name + ")"
                    : "Transfer or modify a gift (" + name + ")";
        }

        // Account security, sessions, 2FA, deletion, login tokens
        if (lower.contains("deleteaccount")) {
            return isRu ? "Удаление аккаунта (" + name + ")"
                    : "Delete Telegram account (" + name + ")";
        }
        if (lower.contains("resetauthorization")
                || lower.contains("changeauthorizationsettings")
                || lower.contains("auth_logout")) {
            return isRu ? "Управление активными сессиями (" + name + ")"
                    : "Modify or terminate sessions (" + name + ")";
        }
        if (lower.contains("updatepasswordsettings")
                || lower.contains("declinepasswordreset")
                || lower.contains("changephone")
                || lower.contains("setaccountttl")) {
            return isRu ? "Изменение настроек безопасности аккаунта (" + name + ")"
                    : "Change account security settings (" + name + ")";
        }
        if (lower.contains("exportlogintoken") || lower.contains("acceptlogintoken")) {
            return isRu ? "Экспорт или подтверждение токена входа (" + name + ")"
                    : "Export or accept login token (" + name + ")";
        }
        return null;
    }

    /**
     * Checks whether the request requires user confirmation. If not sensitive or the guard
     * toggle is disabled, immediately invokes {@code callback.onDecision(true)} synchronously
     * and returns {@code false}. Otherwise shows a confirmation dialog on the UI thread and
     * returns {@code true}.
     */
    public static boolean interceptIfNeeded(@Nullable String pluginId, @Nullable TLObject request,
                                            @NonNull DecisionCallback callback) {
        if (!PluginsController.getInstance().isConfirmSensitiveActionsEnabled()) {
            callback.onDecision(true);
            return false;
        }
        String actionDesc = describeAction(request);
        if (actionDesc == null) {
            callback.onDecision(true);
            return false;
        }

        String displayPlugin = resolvePluginDisplayName(pluginId);
        FileLog.w("SensitiveActionGuard: intercepting " + actionDesc + " from plugin " + displayPlugin);

        AndroidUtilities.runOnUIThread(() -> {
            Activity activity = findActivity();
            if (activity == null || activity.isFinishing()) {
                FileLog.w("SensitiveActionGuard: no active UI to confirm, denying " + actionDesc);
                callback.onDecision(false);
                return;
            }
            boolean[] decided = new boolean[]{false};
            AlertDialog.Builder builder = new AlertDialog.Builder(activity);
            builder.setTitle(getString(R.string.PluginsConfirmSensitiveTitle));
            builder.setMessage(LocaleController.formatString(
                    R.string.PluginsConfirmSensitiveMessage, displayPlugin, actionDesc));
            builder.setPositiveButton(getString(R.string.PluginsConfirmSensitiveAllow), (d, w) -> {
                if (!decided[0]) {
                    decided[0] = true;
                    callback.onDecision(true);
                }
            });
            builder.setNegativeButton(getString(R.string.PluginsConfirmSensitiveDeny), (d, w) -> {
                if (!decided[0]) {
                    decided[0] = true;
                    callback.onDecision(false);
                }
            });
            builder.setOnDismissListener(d -> {
                if (!decided[0]) {
                    decided[0] = true;
                    callback.onDecision(false);
                }
            });
            AlertDialog dialog = builder.create();
            dialog.setCanceledOnTouchOutside(false);
            dialog.show();
            dialog.redPositive();
        });
        return true;
    }

    private static String resolvePluginDisplayName(@Nullable String pluginId) {
        if (pluginId == null || pluginId.isEmpty()) {
            return "Unknown plugin";
        }
        try {
            Plugin p = PluginsController.getInstance().getPlugin(pluginId);
            if (p != null && p.name != null && !p.name.isEmpty()) {
                return p.name;
            }
        } catch (Throwable ignored) {}
        return pluginId;
    }

    @Nullable
    private static Activity findActivity() {
        try {
            BaseFragment frag = LaunchActivity.getSafeLastFragment();
            if (frag != null && frag.getParentActivity() != null) {
                return frag.getParentActivity();
            }
        } catch (Throwable ignored) {}
        return LaunchActivity.instance;
    }

    private static boolean isRussian() {
        try {
            String lang = LocaleController.getInstance().getCurrentLocale().getLanguage();
            return "ru".equalsIgnoreCase(lang) || "uk".equalsIgnoreCase(lang) || "be".equalsIgnoreCase(lang);
        } catch (Throwable ignored) {
            return false;
        }
    }
}

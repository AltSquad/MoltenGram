package app.exteraless.crash;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.LaunchActivity;

import app.exteraless.plugins.PluginsWatchdog;

public final class CrashReportDialog {

    public static final String CRASH_BOT_USERNAME = "moltengrambot";
    private static final int MAX_DEEPLINK_TEXT_CHARS = 3200;

    private static boolean shown;

    private CrashReportDialog() {
    }

    public static void showIfPending(Activity activity) {
        if (shown || activity == null || activity.isFinishing()) {
            return;
        }
        final String report = CrashLog.take();
        if (TextUtils.isEmpty(report)) {
            return;
        }
        shown = true;
        final String sanitized = CrashSanitizer.sanitize(report);
        if (TextUtils.isEmpty(sanitized)) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            if (activity.isFinishing()) {
                return;
            }
            if (CrashPrefs.isAutoSendEnabled() && sendToBot(activity, sanitized)) {
                return;
            }
            show(activity, sanitized);
        }, 400);
    }

    private static void show(Activity activity, String report) {
        if (activity.isFinishing()) {
            return;
        }
        final Context context = activity;

        final TextView textView = new TextView(context);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        textView.setTypeface(android.graphics.Typeface.MONOSPACE);
        textView.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        textView.setText(report);
        textView.setTextIsSelectable(true);
        textView.setPadding(AndroidUtilities.dp(22), AndroidUtilities.dp(4), AndroidUtilities.dp(22), AndroidUtilities.dp(4));

        final ScrollView scrollView = new ScrollView(context);
        scrollView.addView(textView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        final LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        final String notice = PluginsWatchdog.consumeStartupNotice();
        if (!TextUtils.isEmpty(notice)) {
            final TextView noticeView = new TextView(context);
            noticeView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            noticeView.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
            noticeView.setText(notice);
            noticeView.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(4), AndroidUtilities.dp(24), AndroidUtilities.dp(12));
            container.addView(noticeView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }
        container.addView(scrollView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,
                (int) (AndroidUtilities.displaySize.y * 0.4f / AndroidUtilities.density)));

        final CheckBox autoSendCheck = new CheckBox(context);
        autoSendCheck.setChecked(CrashPrefs.isAutoSendEnabled());
        autoSendCheck.setText("Auto-open @" + CRASH_BOT_USERNAME + " on crash");
        autoSendCheck.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        autoSendCheck.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        autoSendCheck.setGravity(Gravity.CENTER_VERTICAL);
        autoSendCheck.setPadding(AndroidUtilities.dp(8), AndroidUtilities.dp(6), AndroidUtilities.dp(8), AndroidUtilities.dp(6));
        autoSendCheck.setOnCheckedChangeListener((buttonView, isChecked) -> CrashPrefs.setAutoSendEnabled(isChecked));
        container.addView(autoSendCheck, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 18, 8, 18, 0));

        final AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle(LocaleController.getString(R.string.OECrashTitle));
        builder.setView(container);
        builder.setPositiveButton("Send to @" + CRASH_BOT_USERNAME, (dialog, which) -> {
            sendToBot(context, report);
            dialog.dismiss();
        });
        builder.setNeutralButton(LocaleController.getString(R.string.Copy), (dialog, which) -> {
            copy(context, report, true);
            dialog.dismiss();
        });
        builder.setNegativeButton(LocaleController.getString(R.string.Close), (dialog, which) -> dialog.dismiss());
        builder.show();
    }

    /**
     * Copies the full sanitized crash report to clipboard and opens @moltengrambot in Telegram
     * via a user-initiated deep link (no embedded bot token).
     */
    public static boolean sendToBot(Context context, String report) {
        if (context == null || TextUtils.isEmpty(report)) {
            return false;
        }
        final String sanitized = CrashSanitizer.sanitize(report);
        if (TextUtils.isEmpty(sanitized)) {
            return false;
        }
        copy(context, sanitized, false);

        String prefill = sanitized;
        if (prefill.length() > MAX_DEEPLINK_TEXT_CHARS) {
            prefill = prefill.substring(0, MAX_DEEPLINK_TEXT_CHARS)
                    + "\n... [truncated; full sanitized log copied to clipboard]";
        }
        final String deepLink = "tg://resolve?domain=" + CRASH_BOT_USERNAME
                + "&text=" + Uri.encode(prefill);
        try {
            Browser.openUrl(context, deepLink);
            return true;
        } catch (Throwable ignore) {
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=" + CRASH_BOT_USERNAME));
            if (!(context instanceof Activity)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            context.startActivity(intent);
            return true;
        } catch (Throwable ignore) {
            return false;
        }
    }

    private static void copy(Context context, String report, boolean showBulletin) {
        try {
            final ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("MoltenGram crash", report));
            }
        } catch (Throwable ignore) {
            return;
        }
        if (showBulletin && LaunchActivity.getLastFragment() != null) {
            BulletinFactory.of(LaunchActivity.getLastFragment())
                    .createCopyBulletin(LocaleController.getString(R.string.TextCopied)).show();
        }
    }
}

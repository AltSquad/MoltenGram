package app.exteraless.plugins.ui.components;

import android.app.Activity;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.StickerImageView;
import org.telegram.ui.Components.Switch;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import app.exteraless.plugins.Plugin;
import app.exteraless.plugins.PluginsController;
import app.exteraless.plugins.PluginsWatchdog;

/**
 * MoltenGram Safe Mode recovery sheet for MoltenHook + PythonPluginsEngine.
 * Displays the suspected crash culprit (when captured) and lets users toggle
 * installed plugins before restarting outside safe mode.
 *
 * Keeps the public constructor {@code SafeModeBottomSheet(BaseFragment)} for
 * compatibility with existing callers.
 */
public class SafeModeBottomSheet extends BottomSheet {

    private static final String STICKER_PACK = "AnimatedEmojies";
    private static final int STICKER_NUM = 12;

    public SafeModeBottomSheet(BaseFragment fragment) {
        super(fragment.getParentActivity(), false, fragment.getResourceProvider());
        Activity activity = fragment.getParentActivity();
        fixNavigationBar();

        PluginsController controller = PluginsController.getInstance();
        PluginsWatchdog watchdog = controller.getWatchdog();
        final String culpritId = watchdog != null ? watchdog.getSuspectedCulprit() : null;

        FrameLayout container = new FrameLayout(activity);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        container.addView(content);

        StickerImageView sticker = new StickerImageView(activity, currentAccount);
        sticker.setStickerPackName(STICKER_PACK);
        sticker.setStickerNum(STICKER_NUM);
        sticker.getImageReceiver().setAutoRepeat(1);
        content.addView(sticker, LayoutHelper.createLinear(96, 96,
                Gravity.CENTER_HORIZONTAL, 0, 14, 0, 0));

        TextView title = new TextView(activity);
        title.setGravity(Gravity.CENTER);
        title.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        title.setTypeface(AndroidUtilities.bold());
        title.setText(LocaleController.getString(R.string.PluginsSafeMode));
        content.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT, 32, 12, 32, 0));

        TextView info = new TextView(activity);
        info.setGravity(Gravity.CENTER);
        info.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        info.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        info.setText(LocaleController.getString(R.string.PluginsSafeModeSummary));
        content.addView(info, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT, 24, 6, 24, 0));

        if (!TextUtils.isEmpty(culpritId)) {
            String culpritName = watchdog.getDisplayName(culpritId);
            LinearLayout culpritCard = new LinearLayout(activity);
            culpritCard.setOrientation(LinearLayout.VERTICAL);
            culpritCard.setBackground(Theme.createRoundRectDrawable(
                    AndroidUtilities.dp(12),
                    Theme.multAlpha(getThemedColor(Theme.key_text_RedRegular), 0.12f)));
            culpritCard.setPadding(
                    AndroidUtilities.dp(14), AndroidUtilities.dp(10),
                    AndroidUtilities.dp(14), AndroidUtilities.dp(10));

            TextView culpritLabel = new TextView(activity);
            culpritLabel.setTextColor(getThemedColor(Theme.key_text_RedRegular));
            culpritLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            culpritLabel.setTypeface(AndroidUtilities.bold());
            culpritLabel.setText(LocaleController.formatString(
                    R.string.PluginsSafeModeCulprit, culpritName, culpritId));
            culpritCard.addView(culpritLabel, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            content.addView(culpritCard, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 16, 14, 16, 0));
        }

        List<Plugin> plugins = new ArrayList<>(controller.getPluginsSnapshot());
        if (!plugins.isEmpty()) {
            Collections.sort(plugins, (a, b) -> {
                boolean aCulprit = culpritId != null && culpritId.equals(a.id);
                boolean bCulprit = culpritId != null && culpritId.equals(b.id);
                if (aCulprit != bCulprit) {
                    return aCulprit ? -1 : 1;
                }
                return a.getDisplayName().compareToIgnoreCase(b.getDisplayName());
            });

            TextView header = new TextView(activity);
            header.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            header.setTypeface(AndroidUtilities.bold());
            header.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlueHeader));
            header.setText(LocaleController.getString(R.string.PluginsSafeModePluginsHeader));
            content.addView(header, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 20, 14, 20, 6));

            LinearLayout listLayout = new LinearLayout(activity);
            listLayout.setOrientation(LinearLayout.VERTICAL);

            for (int i = 0; i < plugins.size(); i++) {
                final Plugin plugin = plugins.get(i);
                final boolean isCulprit = culpritId != null && culpritId.equals(plugin.id);
                listLayout.addView(createPluginToggleRow(activity, controller, plugin, isCulprit),
                        LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            }

            final int maxListHeight = Math.min(
                    AndroidUtilities.dp(240),
                    (int) (AndroidUtilities.displaySize.y * 0.36f));
            ScrollView scrollView = new ScrollView(activity) {
                @Override
                protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                    int cappedHeight = MeasureSpec.makeMeasureSpec(maxListHeight, MeasureSpec.AT_MOST);
                    super.onMeasure(widthMeasureSpec, cappedHeight);
                }
            };
            scrollView.addView(listLayout, LayoutHelper.createFrame(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            content.addView(scrollView, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 8, 0, 8, 0));
        }

        if (!TextUtils.isEmpty(culpritId) && controller.isPluginEnabledInPrefs(culpritId)) {
            ButtonWithCounterView disableCulpritBtn = new ButtonWithCounterView(activity, false, resourcesProvider);
            disableCulpritBtn.setText(LocaleController.getString(R.string.PluginsSafeModeDisableCulprit), false);
            disableCulpritBtn.setOnClickListener(v -> {
                controller.setPluginEnabledInPrefs(culpritId, false);
                if (watchdog != null) {
                    watchdog.clearSuspectedCulprit();
                }
                dismiss();
                controller.restart(false);
            });
            content.addView(disableCulpritBtn, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, 48, 16, 16, 16, 0));
        }

        ButtonWithCounterView exitButton = new ButtonWithCounterView(activity, true, resourcesProvider);
        exitButton.setText(LocaleController.getString(R.string.PluginsSafeModeExitAndRestart), false);
        exitButton.setOnClickListener(v -> {
            if (watchdog != null) {
                watchdog.clearSuspectedCulprit();
            }
            dismiss();
            controller.restart(false);
        });
        content.addView(exitButton, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, 48, 16, 10, 16, 16));

        setCustomView(container);
    }

    private View createPluginToggleRow(Activity activity, PluginsController controller,
                                       Plugin plugin, boolean isCulprit) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(
                AndroidUtilities.dp(12), AndroidUtilities.dp(8),
                AndroidUtilities.dp(12), AndroidUtilities.dp(8));
        row.setBackground(Theme.getSelectorDrawable(false));

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView nameView = new TextView(activity);
        nameView.setSingleLine(true);
        nameView.setEllipsize(TextUtils.TruncateAt.END);
        nameView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        nameView.setTextColor(isCulprit
                ? getThemedColor(Theme.key_text_RedRegular)
                : getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        String displayName = plugin.getDisplayName();
        if (isCulprit) {
            displayName += " · " + LocaleController.getString(R.string.PluginsSafeModeCulpritBadge);
        }
        nameView.setText(displayName);
        textCol.addView(nameView, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        TextView subView = new TextView(activity);
        subView.setSingleLine(true);
        subView.setEllipsize(TextUtils.TruncateAt.END);
        subView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        subView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        String subtitle = plugin.id;
        if (!TextUtils.isEmpty(plugin.version)) {
            subtitle += " · v" + plugin.version;
        }
        subView.setText(subtitle);
        textCol.addView(subView, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

        row.addView(textCol, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1.0f, 0, 0, 12, 0));

        final Switch toggle = new Switch(activity, resourcesProvider);
        toggle.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked,
                Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
        toggle.setChecked(controller.isPluginEnabledInPrefs(plugin.id), false);
        row.addView(toggle, LayoutHelper.createLinear(37, 20, Gravity.CENTER_VERTICAL));

        row.setOnClickListener(v -> {
            boolean next = !toggle.isChecked();
            toggle.setChecked(next, true);
            controller.setPluginEnabledInPrefs(plugin.id, next);
        });

        return row;
    }
}

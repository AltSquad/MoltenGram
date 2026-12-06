package app.exteraless.plugins.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import app.exteraless.plugins.PythonPluginsEngine;

/**
 * Builds the inline static analysis summary card for {@link PluginInstallBottomSheet}
 * and the detailed findings dialog using {@code extera_utils.static_analyzer}.
 */
public final class PluginStaticAnalysisHelper {

    public static final int SEVERITY_NONE = -1;
    public static final int SEVERITY_INFO = 0;
    public static final int SEVERITY_CAUTION = 1;
    public static final int SEVERITY_DANGER = 2;
    public static final int SEVERITY_CRITICAL = 3;

    public static final class Evidence {
        public final String file;
        public final int line;
        public final String excerpt;

        Evidence(String file, int line, String excerpt) {
            this.file = file;
            this.line = line;
            this.excerpt = excerpt;
        }
    }

    public static final class Finding {
        public final String id;
        public final int severity;
        public final String category;
        public final String titleRu;
        public final String titleEn;
        public final List<Evidence> evidence;

        Finding(String id, int severity, String category, String titleRu, String titleEn, List<Evidence> evidence) {
            this.id = id;
            this.severity = severity;
            this.category = category;
            this.titleRu = titleRu;
            this.titleEn = titleEn;
            this.evidence = evidence;
        }

        public String localizedTitle() {
            return isRussian() ? titleRu : titleEn;
        }
    }

    public static final class Report {
        public final int maxSeverity;
        public final List<Finding> findings;

        Report(int maxSeverity, List<Finding> findings) {
            this.maxSeverity = maxSeverity;
            this.findings = findings;
        }
    }

    private PluginStaticAnalysisHelper() {}

    @NonNull
    public static View createAnalysisCard(Context context, Theme.ResourcesProvider resourcesProvider,
                                          File pluginFile, int cardBgColor, int primaryTextColor, int secondaryTextColor) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(16), cardBgColor,
                Theme.blendOver(cardBgColor, Theme.multAlpha(primaryTextColor, 0.08f))));

        FrameLayout iconBox = new FrameLayout(context);
        iconBox.setBackground(Theme.createRoundRectDrawable(dp(10), Theme.multAlpha(primaryTextColor, 0.12f)));
        ImageView iconView = new ImageView(context);
        iconView.setScaleType(ImageView.ScaleType.CENTER);
        iconView.setImageResource(R.drawable.msg_info);
        iconView.setColorFilter(new PorterDuffColorFilter(secondaryTextColor, PorterDuff.Mode.SRC_IN));
        iconBox.addView(iconView, LayoutHelper.createFrame(22, 22, Gravity.CENTER));
        card.addView(iconBox, LayoutHelper.createLinear(38, 38, Gravity.CENTER_VERTICAL, 0, 0, 12, 0));

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(primaryTextColor);
        titleView.setText(getString(R.string.PluginsStaticAnalysisRunning));
        textCol.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        TextView subView = new TextView(context);
        subView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        subView.setTextColor(secondaryTextColor);
        subView.setText(getString(R.string.PluginsStaticAnalysisTitle));
        textCol.addView(subView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

        card.addView(textCol, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        ImageView arrowView = new ImageView(context);
        arrowView.setImageResource(R.drawable.arrow_more);
        arrowView.setColorFilter(new PorterDuffColorFilter(secondaryTextColor, PorterDuff.Mode.SRC_IN));
        arrowView.setVisibility(View.GONE);
        card.addView(arrowView, LayoutHelper.createLinear(20, 20, Gravity.CENTER_VERTICAL, 8, 0, 0, 0));

        Utilities.globalQueue.postRunnable(() -> {
            Report report = runAnalysis(pluginFile);
            AndroidUtilities.runOnUIThread(() -> {
                if (report == null) {
                    titleView.setText(getString(R.string.PluginsStaticAnalysisUnavailable));
                    subView.setText(getString(R.string.PluginsStaticAnalysisTitle));
                    return;
                }
                int accent = severityColor(report.maxSeverity);
                iconBox.setBackground(Theme.createRoundRectDrawable(dp(10), Theme.multAlpha(accent, 0.16f)));
                iconView.setImageResource(report.maxSeverity >= SEVERITY_DANGER
                        ? R.drawable.msg_warning
                        : (report.maxSeverity <= SEVERITY_INFO ? R.drawable.msg_select : R.drawable.msg_info));
                iconView.setColorFilter(new PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN));

                if (report.maxSeverity <= SEVERITY_NONE || report.findings.isEmpty()) {
                    titleView.setText(getString(R.string.PluginsStaticAnalysisClean));
                    subView.setText(getString(R.string.PluginsStaticAnalysisCleanDesc));
                } else if (report.maxSeverity == SEVERITY_INFO || report.maxSeverity == SEVERITY_CAUTION) {
                    titleView.setText(getString(R.string.PluginsStaticAnalysisWarnings));
                    subView.setText(getString(R.string.PluginsStaticAnalysisNoDanger));
                } else if (report.maxSeverity == SEVERITY_DANGER) {
                    titleView.setText(getString(R.string.PluginsStaticAnalysisDanger));
                    subView.setText(getString(R.string.PluginsStaticAnalysisTapDetails));
                } else {
                    titleView.setText(getString(R.string.PluginsStaticAnalysisCritical));
                    subView.setText(getString(R.string.PluginsStaticAnalysisTapDetails));
                }

                if (!report.findings.isEmpty()) {
                    arrowView.setVisibility(View.VISIBLE);
                    card.setOnClickListener(v -> showDetailsDialog(context, resourcesProvider, report));
                }
            });
        });

        return card;
    }

    @Nullable
    private static Report runAnalysis(@Nullable File file) {
        if (file == null || !file.isFile()) {
            return null;
        }
        try {
            String raw = PythonPluginsEngine.getInstance().analyzePluginJson(file.getAbsolutePath());
            if (raw == null || raw.isEmpty()) {
                return null;
            }
            JSONObject obj = new JSONObject(raw);
            int maxSev = obj.optInt("max_severity", SEVERITY_NONE);
            JSONArray arr = obj.optJSONArray("findings");
            List<Finding> list = new ArrayList<>();
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject item = arr.optJSONObject(i);
                    if (item == null) continue;
                    List<Evidence> evList = new ArrayList<>();
                    JSONArray evArr = item.optJSONArray("evidence");
                    if (evArr != null) {
                        for (int j = 0; j < evArr.length(); j++) {
                            JSONObject e = evArr.optJSONObject(j);
                            if (e == null) continue;
                            evList.add(new Evidence(
                                    e.optString("file", ""),
                                    e.optInt("line", 0),
                                    e.optString("excerpt", "")
                            ));
                        }
                    }
                    list.add(new Finding(
                            item.optString("id", ""),
                            item.optInt("severity", SEVERITY_INFO),
                            item.optString("category", ""),
                            item.optString("title_ru", item.optString("id", "")),
                            item.optString("title_en", item.optString("id", "")),
                            evList
                    ));
                }
            }
            return new Report(maxSev, list);
        } catch (Throwable t) {
            FileLog.e("PluginStaticAnalysisHelper: parse failed", t);
            return null;
        }
    }

    private static void showDetailsDialog(Context context, Theme.ResourcesProvider resourcesProvider, Report report) {
        ScrollView scroll = new ScrollView(context);
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(22), dp(8), dp(22), dp(8));

        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (int i = 0; i < report.findings.size(); i++) {
            Finding f = report.findings.get(i);
            if (i > 0) {
                sb.append("\n\n");
            }
            String badge = "[" + severityLabel(f.severity) + "] ";
            int start = sb.length();
            sb.append(badge);
            sb.setSpan(new ForegroundColorSpan(severityColor(f.severity)), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append(f.localizedTitle());

            for (Evidence e : f.evidence) {
                sb.append("\n  ");
                int evStart = sb.length();
                sb.append(e.file);
                if (e.line > 0) {
                    sb.append(":").append(String.valueOf(e.line));
                }
                if (e.excerpt != null && !e.excerpt.isEmpty()) {
                    sb.append(" — ").append(e.excerpt);
                }
                sb.setSpan(new TypefaceSpan("monospace"), evStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new ForegroundColorSpan(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider)),
                        evStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }

        TextView textView = new TextView(context);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        textView.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider));
        textView.setText(sb);
        textView.setTextIsSelectable(true);
        body.addView(textView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        scroll.addView(body);

        AlertDialog.Builder builder = new AlertDialog.Builder(context, resourcesProvider);
        builder.setTitle(getString(R.string.PluginsStaticAnalysisTitle));
        builder.setView(scroll);
        builder.setPositiveButton(getString(R.string.OK), null);
        builder.show();
    }

    private static int severityColor(int severity) {
        switch (severity) {
            case SEVERITY_CRITICAL: return 0xFFE53935;
            case SEVERITY_DANGER:   return 0xFFFB8C00;
            case SEVERITY_CAUTION:  return 0xFFFBC02D;
            default:                return 0xFF43A047;
        }
    }

    private static String severityLabel(int severity) {
        boolean ru = isRussian();
        switch (severity) {
            case SEVERITY_CRITICAL: return ru ? "КРИТИЧНО" : "CRITICAL";
            case SEVERITY_DANGER:   return ru ? "ОПАСНО" : "DANGER";
            case SEVERITY_CAUTION:  return ru ? "ВНИМАНИЕ" : "CAUTION";
            default:                return ru ? "ИНФО" : "INFO";
        }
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

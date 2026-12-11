package app.exteraless.plugins.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RadialProgressView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import app.exteraless.plugins.PythonPluginsEngine;

/**
 * Builds the inline static analysis summary card (with category chips) for
 * {@link PluginInstallBottomSheet} and the expandable MD3 report {@link BottomSheet}
 * powered by the open-source {@code extera_utils.static_analyzer}.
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
        public final String descRu;
        public final String titleEn;
        public final String descEn;
        public final List<Evidence> evidence;

        Finding(String id, int severity, String category,
                String titleRu, String descRu,
                String titleEn, String descEn,
                List<Evidence> evidence) {
            this.id = id;
            this.severity = severity;
            this.category = category;
            this.titleRu = titleRu;
            this.descRu = descRu;
            this.titleEn = titleEn;
            this.descEn = descEn;
            this.evidence = evidence;
        }

        public String localizedTitle() {
            return isRussian() ? titleRu : titleEn;
        }

        public String localizedDesc() {
            return isRussian() ? descRu : descEn;
        }
    }

    public static final class Report {
        public final int maxSeverity;
        public final List<Finding> findings;

        Report(int maxSeverity, List<Finding> findings) {
            this.maxSeverity = maxSeverity;
            this.findings = findings;
        }

        public int countSeverity(int severity) {
            int n = 0;
            for (Finding f : findings) {
                if (f.severity == severity) n++;
            }
            return n;
        }
    }

    private static final ConcurrentHashMap<String, Report> fileReportCache = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Report> keyReportCache = new ConcurrentHashMap<>();

    private PluginStaticAnalysisHelper() {}

    @Nullable
    public static Report getCachedReport(@Nullable String cacheKey) {
        if (TextUtils.isEmpty(cacheKey)) {
            return null;
        }
        return keyReportCache.get(cacheKey);
    }

    public static void cacheReportForKey(@Nullable String cacheKey, @Nullable Report report) {
        if (!TextUtils.isEmpty(cacheKey) && report != null) {
            keyReportCache.put(cacheKey, report);
        }
    }

    /** Maps a report to a 4-level risk scale: 0 = Safe, 1 = Medium, 2 = High, 3 = Critical. */
    public static int getRiskLevel(@Nullable Report report) {
        if (report == null || report.findings.isEmpty() || report.maxSeverity <= SEVERITY_INFO) {
            return 0;
        }
        if (report.maxSeverity == SEVERITY_CAUTION) {
            return 1;
        }
        if (report.maxSeverity == SEVERITY_DANGER) {
            return 2;
        }
        return 3;
    }

    public static String getRiskLabel(int riskLevel) {
        boolean ru = isRussian();
        switch (riskLevel) {
            case 3:
                return ru ? "Критический риск" : "Critical risk";
            case 2:
                return ru ? "Высокий риск" : "High risk";
            case 1:
                return ru ? "Средний риск" : "Medium risk";
            default:
                return ru ? "Безопасно" : "Safe";
        }
    }

    public static String getCompactRiskLabel(int riskLevel) {
        boolean ru = isRussian();
        switch (riskLevel) {
            case 3:
                return ru ? "Критично" : "Critical";
            case 2:
                return ru ? "Опасно" : "High risk";
            case 1:
                return ru ? "Средний риск" : "Caution";
            default:
                return ru ? "Безопасно" : "Safe";
        }
    }

    public static int getRiskColor(int riskLevel, @Nullable Theme.ResourcesProvider resourcesProvider) {
        switch (riskLevel) {
            case 3:
                return severityColor(SEVERITY_CRITICAL, resourcesProvider);
            case 2:
                return severityColor(SEVERITY_DANGER, resourcesProvider);
            case 1:
                return severityColor(SEVERITY_CAUTION, resourcesProvider);
            default:
                return safeColor(resourcesProvider);
        }
    }

    public static void analyzeInBackground(@Nullable File pluginFile, @Nullable String cacheKey,
                                           @Nullable Utilities.Callback<Report> callback) {
        if (!TextUtils.isEmpty(cacheKey)) {
            Report cached = keyReportCache.get(cacheKey);
            if (cached != null) {
                if (callback != null) {
                    AndroidUtilities.runOnUIThread(() -> callback.run(cached));
                }
                return;
            }
        }
        Utilities.globalQueue.postRunnable(() -> {
            Report report = runAnalysis(pluginFile);
            if (report != null && !TextUtils.isEmpty(cacheKey)) {
                keyReportCache.put(cacheKey, report);
            }
            if (callback != null) {
                AndroidUtilities.runOnUIThread(() -> callback.run(report));
            }
        });
    }

    public static final class AnalysisCardHandle {
        public final View view;
        private final Utilities.Callback<Report> applyReport;
        private final Utilities.Callback<File> bindFileCallback;
        private final Runnable markUnavailableCallback;

        AnalysisCardHandle(View view,
                           Utilities.Callback<Report> applyReport,
                           Utilities.Callback<File> bindFileCallback,
                           Runnable markUnavailableCallback) {
            this.view = view;
            this.applyReport = applyReport;
            this.bindFileCallback = bindFileCallback;
            this.markUnavailableCallback = markUnavailableCallback;
        }

        public void bindFile(@Nullable File pluginFile) {
            bindFileCallback.run(pluginFile);
        }

        public void applyCachedReport(@Nullable Report report) {
            applyReport.run(report);
        }

        public void markUnavailable() {
            markUnavailableCallback.run();
        }
    }

    @NonNull
    public static View createAnalysisCard(Context context, Theme.ResourcesProvider resourcesProvider,
                                          File pluginFile, int cardBgColor, int primaryTextColor, int secondaryTextColor) {
        AnalysisCardHandle handle = createPendingAnalysisCard(
                context, resourcesProvider, null, cardBgColor, primaryTextColor, secondaryTextColor, null);
        handle.bindFile(pluginFile);
        return handle.view;
    }

    @NonNull
    public static AnalysisCardHandle createPendingAnalysisCard(
            Context context,
            Theme.ResourcesProvider resourcesProvider,
            @Nullable String cacheKey,
            int cardBgColor,
            int primaryTextColor,
            int secondaryTextColor,
            @Nullable Utilities.Callback<Report> onReportReady) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(12), dp(12), dp(12));
        card.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(16), cardBgColor,
                Theme.blendOver(cardBgColor, Theme.multAlpha(primaryTextColor, 0.08f))));

        // Top summary row: [iconBox] [title + subtitle] [>]
        LinearLayout topRow = new LinearLayout(context);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        FrameLayout iconBox = new FrameLayout(context);
        int runningColor = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider);
        iconBox.setBackground(Theme.createRoundRectDrawable(dp(10), Theme.multAlpha(runningColor, 0.14f)));

        RadialProgressView progressView = new RadialProgressView(context, resourcesProvider);
        progressView.setSize(dp(18));
        progressView.setStrokeWidth(2.2f);
        progressView.setProgressColor(runningColor);
        iconBox.addView(progressView, LayoutHelper.createFrame(22, 22, Gravity.CENTER));

        ImageView iconView = new ImageView(context);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iconView.setVisibility(View.GONE);
        iconBox.addView(iconView, LayoutHelper.createFrame(20, 20, Gravity.CENTER));

        topRow.addView(iconBox, LayoutHelper.createLinear(40, 40, Gravity.CENTER_VERTICAL, 0, 0, 12, 0));

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(primaryTextColor);
        titleView.setText(getString(R.string.PluginsStaticAnalysisRunning));
        textCol.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        TextView subView = new TextView(context);
        subView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        subView.setTextColor(secondaryTextColor);
        subView.setText(getString(R.string.PluginsStaticAnalysisTitle));
        textCol.addView(subView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

        topRow.addView(textCol, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        ImageView arrowView = new ImageView(context);
        arrowView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        arrowView.setImageResource(R.drawable.ic_chevron_right_black_18dp);
        arrowView.setColorFilter(new PorterDuffColorFilter(secondaryTextColor, PorterDuff.Mode.SRC_IN));
        arrowView.setVisibility(View.GONE);
        topRow.addView(arrowView, LayoutHelper.createLinear(20, 20, Gravity.CENTER_VERTICAL, 8, 0, 2, 0));

        card.addView(topRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        // 4-segment Danger Scale meter (populated once report finishes)
        LinearLayout riskScaleBlock = new LinearLayout(context);
        riskScaleBlock.setOrientation(LinearLayout.VERTICAL);
        riskScaleBlock.setVisibility(View.GONE);

        LinearLayout scaleHeader = new LinearLayout(context);
        scaleHeader.setOrientation(LinearLayout.HORIZONTAL);
        scaleHeader.setGravity(Gravity.CENTER_VERTICAL);

        TextView scaleLabel = new TextView(context);
        scaleLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        scaleLabel.setTextColor(secondaryTextColor);
        scaleLabel.setText(isRussian() ? "Уровень опасности" : "Risk level");
        scaleHeader.addView(scaleLabel, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        TextView scaleBadge = new TextView(context);
        scaleBadge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        scaleBadge.setTypeface(AndroidUtilities.bold());
        scaleBadge.setPadding(dp(8), dp(2), dp(8), dp(2));
        scaleHeader.addView(scaleBadge, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        riskScaleBlock.addView(scaleHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        LinearLayout meterRow = new LinearLayout(context);
        meterRow.setOrientation(LinearLayout.HORIZONTAL);
        View[] segments = new View[4];
        for (int i = 0; i < 4; i++) {
            View seg = new View(context);
            segments[i] = seg;
            meterRow.addView(seg, LayoutHelper.createLinear(0, 5, 1f, i == 0 ? 0 : 4, 0, 0, 0));
        }
        riskScaleBlock.addView(meterRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));
        card.addView(riskScaleBlock, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 12, 0, 0));

        // Category chips wrap grid (populated once report finishes)
        FlowLayout chipsFlow = new FlowLayout(context, dp(8), dp(8));
        chipsFlow.setVisibility(View.GONE);
        card.addView(chipsFlow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 0));

        final Utilities.Callback<Report> applyReport = report -> {
            progressView.setVisibility(View.GONE);
            iconView.setVisibility(View.VISIBLE);

            if (report == null) {
                int warnColor = severityColor(SEVERITY_DANGER, resourcesProvider);
                iconBox.setBackground(Theme.createRoundRectDrawable(dp(10), Theme.multAlpha(warnColor, 0.16f)));
                iconView.setImageResource(R.drawable.msg_info_filled);
                iconView.setColorFilter(new PorterDuffColorFilter(warnColor, PorterDuff.Mode.SRC_IN));
                titleView.setText(getString(R.string.PluginsStaticAnalysisUnavailable));
                subView.setText(getString(R.string.PluginsStaticAnalysisTitle));
                riskScaleBlock.setVisibility(View.GONE);
                chipsFlow.setVisibility(View.GONE);
                arrowView.setVisibility(View.GONE);
                card.setOnClickListener(null);
                return;
            }

            if (!TextUtils.isEmpty(cacheKey)) {
                keyReportCache.put(cacheKey, report);
            }

            int riskLevel = getRiskLevel(report);
            boolean hasThreats = report.maxSeverity >= SEVERITY_DANGER;
            boolean hasWarnings = report.maxSeverity == SEVERITY_CAUTION;
            int accent = getRiskColor(riskLevel, resourcesProvider);

            iconBox.setBackground(Theme.createRoundRectDrawable(dp(10), Theme.multAlpha(accent, 0.16f)));
            iconView.setImageResource(riskLevel == 0
                    ? R.drawable.outline_shield_check
                    : R.drawable.msg_info_filled);
            iconView.setColorFilter(new PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN));

            if (hasThreats) {
                titleView.setText(getString(R.string.PluginsStaticAnalysisThreats));
                subView.setText(buildThreatCountSubtitle(report, resourcesProvider, primaryTextColor));
            } else if (hasWarnings) {
                titleView.setText(getString(R.string.PluginsStaticAnalysisWarnings));
                subView.setText(getString(R.string.PluginsStaticAnalysisNoDanger));
            } else {
                titleView.setText(getString(R.string.PluginsStaticAnalysisClean));
                subView.setText(getString(R.string.PluginsStaticAnalysisCleanDesc));
            }

            // Update 4-segment risk meter
            scaleBadge.setText(getRiskLabel(riskLevel));
            scaleBadge.setTextColor(accent);
            scaleBadge.setBackground(Theme.createRoundRectDrawable(dp(8), Theme.multAlpha(accent, 0.16f)));
            int activeSegments = riskLevel + 1; // 1..4
            int inactiveColor = Theme.multAlpha(primaryTextColor, 0.10f);
            for (int i = 0; i < 4; i++) {
                segments[i].setBackground(Theme.createRoundRectDrawable(dp(3), i < activeSegments ? accent : inactiveColor));
            }
            riskScaleBlock.setVisibility(View.VISIBLE);

            // Populate wrapped category chips sorted by highest severity per category
            if (!report.findings.isEmpty()) {
                Map<String, Integer> catMaxSev = new LinkedHashMap<>();
                for (Finding f : report.findings) {
                    String cat = normalizeCategory(f.category);
                    Integer prev = catMaxSev.get(cat);
                    if (prev == null || f.severity > prev) {
                        catMaxSev.put(cat, f.severity);
                    }
                }
                List<Map.Entry<String, Integer>> entries = new ArrayList<>(catMaxSev.entrySet());
                Collections.sort(entries, (a, b) -> Integer.compare(b.getValue(), a.getValue()));

                chipsFlow.removeAllViews();
                for (Map.Entry<String, Integer> entry : entries) {
                    chipsFlow.addView(createCategoryChip(context, resourcesProvider, entry.getKey(), entry.getValue()));
                }
                chipsFlow.setVisibility(View.VISIBLE);

                arrowView.setVisibility(View.VISIBLE);
                card.setOnClickListener(v -> showReportSheet(context, resourcesProvider, report, cardBgColor, primaryTextColor, secondaryTextColor));
            } else {
                chipsFlow.setVisibility(View.GONE);
                arrowView.setVisibility(View.GONE);
                card.setOnClickListener(null);
            }

            if (onReportReady != null) {
                onReportReady.run(report);
            }
        };

        final Utilities.Callback<File> bindFileCallback = pluginFile -> {
            if (pluginFile == null || !pluginFile.isFile()) {
                AndroidUtilities.runOnUIThread(() -> applyReport.run(null));
                return;
            }
            Utilities.globalQueue.postRunnable(() -> {
                Report report = runAnalysis(pluginFile);
                AndroidUtilities.runOnUIThread(() -> applyReport.run(report));
            });
        };

        final Runnable markUnavailableCallback = () -> AndroidUtilities.runOnUIThread(() -> applyReport.run(null));

        return new AnalysisCardHandle(card, applyReport, bindFileCallback, markUnavailableCallback);
    }

    private static View createCategoryChip(Context context, Theme.ResourcesProvider resourcesProvider, String category, int maxSeverity) {
        int chipColor = maxSeverity <= SEVERITY_INFO
                ? severityColor(SEVERITY_CAUTION, resourcesProvider)
                : severityColor(maxSeverity, resourcesProvider);

        LinearLayout chip = new LinearLayout(context);
        chip.setOrientation(LinearLayout.HORIZONTAL);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(10), 0, dp(10), 0);
        chip.setMinimumHeight(dp(32));
        chip.setBackground(Theme.createRoundRectDrawable(dp(10), Theme.multAlpha(chipColor, 0.14f)));

        ImageView iv = new ImageView(context);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImageResource(categoryIcon(category));
        iv.setColorFilter(new PorterDuffColorFilter(chipColor, PorterDuff.Mode.SRC_IN));
        chip.addView(iv, LayoutHelper.createLinear(16, 16, Gravity.CENTER_VERTICAL, 0, 0, 6, 0));

        TextView tv = new TextView(context);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setTextColor(chipColor);
        tv.setSingleLine(true);
        tv.setText(categoryLabel(category));
        chip.addView(tv, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL));

        return chip;
    }

    private static CharSequence buildThreatCountSubtitle(Report report, Theme.ResourcesProvider resourcesProvider, int primaryTextColor) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        int crit = report.countSeverity(SEVERITY_CRITICAL);
        int dang = report.countSeverity(SEVERITY_DANGER);
        if (crit > 0) {
            appendCountSegment(sb, crit, true, primaryTextColor);
        }
        if (dang > 0) {
            if (sb.length() > 0) sb.append(", ");
            appendCountSegment(sb, dang, false, primaryTextColor);
        }
        if (sb.length() == 0) {
            sb.append(getString(R.string.PluginsStaticAnalysisTapDetails));
        }
        return sb;
    }

    private static void appendCountSegment(SpannableStringBuilder sb, int count, boolean critical, int numColor) {
        int start = sb.length();
        String num = String.valueOf(count);
        sb.append(num);
        sb.setSpan(new ForegroundColorSpan(numColor), start, start + num.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append(" ");
        if (isRussian()) {
            sb.append(formatRuThreatWord(count, critical));
        } else {
            sb.append(critical ? "critical" : "dangerous");
        }
    }

    private static String formatRuThreatWord(int count, boolean critical) {
        int mod100 = count % 100;
        int mod10 = count % 10;
        if (mod100 >= 11 && mod100 <= 14) {
            return critical ? "критических" : "опасных";
        }
        if (mod10 == 1) {
            return critical ? "критическая" : "опасная";
        }
        if (mod10 >= 2 && mod10 <= 4) {
            return critical ? "критические" : "опасные";
        }
        return critical ? "критических" : "опасных";
    }

    private static void showReportSheet(Context context, Theme.ResourcesProvider resourcesProvider,
                                        Report report, int cardBgColor, int primaryTextColor, int secondaryTextColor) {
        int sheetBg = Theme.getColor(Theme.key_windowBackgroundGray, resourcesProvider);
        if (sheetBg == 0) {
            sheetBg = Theme.getColor(Theme.key_dialogBackground, resourcesProvider);
        }

        BottomSheet sheet = new BottomSheet(context, false, resourcesProvider);
        sheet.setBackgroundColor(sheetBg);
        sheet.fixNavigationBar(sheetBg);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);

        // Drag handle
        View handle = new View(context);
        handle.setBackground(Theme.createRoundRectDrawable(dp(2), Theme.multAlpha(primaryTextColor, 0.22f)));
        root.addView(handle, LayoutHelper.createLinear(36, 4, Gravity.CENTER_HORIZONTAL, 0, 10, 0, 6));

        ScrollView scroll = new ScrollView(context);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalScrollBarEnabled(false);

        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(4), dp(16), dp(20));

        int[] severityOrder = {SEVERITY_CRITICAL, SEVERITY_DANGER, SEVERITY_CAUTION, SEVERITY_INFO};
        int headerColor = Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader, resourcesProvider);
        if (headerColor == 0) headerColor = primaryTextColor;

        for (int sev : severityOrder) {
            List<Finding> group = new ArrayList<>();
            for (Finding f : report.findings) {
                if (f.severity == sev) group.add(f);
            }
            if (group.isEmpty()) continue;

            TextView sectionHeader = new TextView(context);
            sectionHeader.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            sectionHeader.setTypeface(AndroidUtilities.bold());
            sectionHeader.setTextColor(headerColor);
            sectionHeader.setText(severitySectionTitle(sev));
            body.addView(sectionHeader, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 6, 14, 6, 8));

            LinearLayout groupCard = new LinearLayout(context);
            groupCard.setOrientation(LinearLayout.VERTICAL);
            groupCard.setBackground(Theme.createRoundRectDrawable(dp(16), cardBgColor));

            int dividerColor = Theme.multAlpha(primaryTextColor, 0.08f);
            for (int i = 0; i < group.size(); i++) {
                if (i > 0) {
                    View div = new View(context);
                    div.setBackgroundColor(dividerColor);
                    groupCard.addView(div, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 14, 0, 14, 0));
                }
                groupCard.addView(createFindingRow(context, resourcesProvider, group.get(i),
                        cardBgColor, primaryTextColor, secondaryTextColor),
                        LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            }

            body.addView(groupCard, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        // Bottom disclaimer
        TextView disclaimer = new TextView(context);
        disclaimer.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        disclaimer.setTextColor(secondaryTextColor);
        disclaimer.setLineSpacing(dp(2), 1f);
        disclaimer.setText(getString(R.string.PluginsStaticAnalysisDisclaimer));
        body.addView(disclaimer, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 6, 16, 6, 4));

        scroll.addView(body, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        root.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        sheet.setCustomView(root);
        sheet.show();
    }

    private static View createFindingRow(Context context, Theme.ResourcesProvider resourcesProvider,
                                         Finding finding, int cardBgColor, int primaryTextColor, int secondaryTextColor) {
        LinearLayout rowContainer = new LinearLayout(context);
        rowContainer.setOrientation(LinearLayout.VERTICAL);

        int accent = finding.severity <= SEVERITY_INFO
                ? Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, resourcesProvider)
                : severityColor(finding.severity, resourcesProvider);
        if (finding.severity == SEVERITY_INFO) {
            accent = severityColor(SEVERITY_INFO, resourcesProvider);
        }

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12), dp(12), dp(12), dp(12));

        FrameLayout iconBox = new FrameLayout(context);
        iconBox.setBackground(Theme.createRoundRectDrawable(dp(10), Theme.multAlpha(accent, 0.16f)));
        ImageView iconView = new ImageView(context);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iconView.setImageResource(categoryIcon(normalizeCategory(finding.category)));
        iconView.setColorFilter(new PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN));
        iconBox.addView(iconView, LayoutHelper.createFrame(20, 20, Gravity.CENTER));
        header.addView(iconBox, LayoutHelper.createLinear(38, 38, Gravity.CENTER_VERTICAL, 0, 0, 12, 0));

        LinearLayout textCol = new LinearLayout(context);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(primaryTextColor);
        titleView.setText(finding.localizedTitle());
        textCol.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        String desc = finding.localizedDesc();
        if (desc != null && !desc.isEmpty()) {
            TextView descView = new TextView(context);
            descView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            descView.setTextColor(secondaryTextColor);
            descView.setLineSpacing(dp(1.5f), 1f);
            descView.setText(desc);
            textCol.addView(descView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        }

        header.addView(textCol, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        boolean hasEvidence = finding.evidence != null && !finding.evidence.isEmpty();
        ImageView chevron = null;
        if (hasEvidence) {
            chevron = new ImageView(context);
            chevron.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            chevron.setImageResource(R.drawable.arrow_more);
            chevron.setColorFilter(new PorterDuffColorFilter(secondaryTextColor, PorterDuff.Mode.SRC_IN));
            header.addView(chevron, LayoutHelper.createLinear(18, 18, Gravity.CENTER_VERTICAL, 8, 0, 2, 0));
        }

        rowContainer.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        if (hasEvidence) {
            LinearLayout evBox = new LinearLayout(context);
            evBox.setOrientation(LinearLayout.VERTICAL);
            evBox.setPadding(dp(12), dp(2), dp(12), dp(12));
            evBox.setVisibility(View.GONE);

            int codeBg = Theme.multAlpha(primaryTextColor, 0.06f);
            for (int i = 0; i < finding.evidence.size(); i++) {
                Evidence e = finding.evidence.get(i);
                LinearLayout lineCard = new LinearLayout(context);
                lineCard.setOrientation(LinearLayout.VERTICAL);
                lineCard.setPadding(dp(10), dp(7), dp(10), dp(7));
                lineCard.setBackground(Theme.createRoundRectDrawable(dp(8), codeBg));

                String loc = e.line > 0 ? (e.file + ":" + e.line) : e.file;
                if (loc != null && !loc.isEmpty()) {
                    TextView locTv = new TextView(context);
                    locTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
                    locTv.setTypeface(AndroidUtilities.bold());
                    locTv.setTextColor(accent);
                    locTv.setSingleLine(true);
                    locTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                    locTv.setText(loc);
                    lineCard.addView(locTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
                }

                if (e.excerpt != null && !e.excerpt.isEmpty()) {
                    TextView codeTv = new TextView(context);
                    codeTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
                    codeTv.setTypeface(Typeface.MONOSPACE);
                    codeTv.setTextColor(primaryTextColor);
                    codeTv.setText(e.excerpt);
                    lineCard.addView(codeTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
                }

                final String copyPayload = (loc != null && !loc.isEmpty() ? loc + "\n" : "") + (e.excerpt != null ? e.excerpt : "");
                lineCard.setOnClickListener(v -> {
                    if (AndroidUtilities.addToClipboard(copyPayload)) {
                        Toast.makeText(context, getString(R.string.TextCopied), Toast.LENGTH_SHORT).show();
                    }
                });

                evBox.addView(lineCard, LayoutHelper.createLinear(
                        LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, i == 0 ? 0 : 6, 0, 0));
            }

            rowContainer.addView(evBox, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            final ImageView finalChevron = chevron;
            header.setBackground(Theme.createSimpleSelectorRoundRectDrawable(0, Color.TRANSPARENT,
                    Theme.multAlpha(primaryTextColor, 0.06f)));
            header.setOnClickListener(v -> {
                boolean expanding = evBox.getVisibility() != View.VISIBLE;
                evBox.setVisibility(expanding ? View.VISIBLE : View.GONE);
                if (finalChevron != null) {
                    finalChevron.animate()
                            .rotation(expanding ? 180f : 0f)
                            .setDuration(200)
                            .setInterpolator(new DecelerateInterpolator())
                            .start();
                }
            });
        }

        return rowContainer;
    }

    @Nullable
    private static Report runAnalysis(@Nullable File file) {
        if (file == null || !file.isFile()) {
            return null;
        }
        String fileKey = file.getAbsolutePath() + ":" + file.lastModified() + ":" + file.length();
        Report cached = fileReportCache.get(fileKey);
        if (cached != null) {
            return cached;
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
                            item.optString("category", "other"),
                            item.optString("title_ru", item.optString("id", "")),
                            item.optString("desc_ru", ""),
                            item.optString("title_en", item.optString("id", "")),
                            item.optString("desc_en", ""),
                            evList
                    ));
                }
            }
            Report result = new Report(maxSev, list);
            fileReportCache.put(fileKey, result);
            return result;
        } catch (Throwable t) {
            FileLog.e("PluginStaticAnalysisHelper: parse failed", t);
            return null;
        }
    }

    private static String normalizeCategory(String cat) {
        if (cat == null || cat.isEmpty()) return "other";
        switch (cat) {
            case "device":
            case "system":
            case "privacy":
                return "device";
            case "app":
            case "code":
            case "stealth":
            case "messages":
            case "files":
            case "network":
            case "security":
            case "payments":
                return cat;
            default:
                return "other";
        }
    }

    @DrawableRes
    private static int categoryIcon(String cat) {
        switch (cat) {
            case "device":   return R.drawable.menu_devices;
            case "app":      return R.drawable.device_phone_android;
            case "code":     return R.drawable.iv_code;
            case "stealth":  return R.drawable.msg_spoiler_off;
            case "messages": return R.drawable.msg_msgbubble;
            case "files":    return R.drawable.baseline_insert_drive_file_16;
            case "network":  return R.drawable.msg_link2;
            case "security": return R.drawable.msg_secret;
            case "payments": return R.drawable.menu_stars_gift;
            default:         return R.drawable.msg_info_filled;
        }
    }

    private static String categoryLabel(String cat) {
        switch (cat) {
            case "device":   return getString(R.string.PluginsAnalysisCatDevice);
            case "app":      return getString(R.string.PluginsAnalysisCatApp);
            case "code":     return getString(R.string.PluginsAnalysisCatCode);
            case "stealth":  return getString(R.string.PluginsAnalysisCatStealth);
            case "messages": return getString(R.string.PluginsAnalysisCatMessages);
            case "files":    return getString(R.string.PluginsAnalysisCatFiles);
            case "network":  return getString(R.string.PluginsAnalysisCatNetwork);
            case "security": return getString(R.string.PluginsAnalysisCatSecurity);
            case "payments": return getString(R.string.PluginsAnalysisCatPayments);
            default:         return getString(R.string.PluginsAnalysisCatOther);
        }
    }

    private static String severitySectionTitle(int severity) {
        switch (severity) {
            case SEVERITY_CRITICAL: return getString(R.string.PluginsAnalysisSecCritical);
            case SEVERITY_DANGER:   return getString(R.string.PluginsAnalysisSecDanger);
            case SEVERITY_CAUTION:  return getString(R.string.PluginsAnalysisSecCaution);
            default:                return getString(R.string.PluginsAnalysisSecOther);
        }
    }

    private static int safeColor(Theme.ResourcesProvider resourcesProvider) {
        return Theme.getColor(Theme.key_windowBackgroundWhiteGreenText, resourcesProvider);
    }

    private static int severityColor(int severity, Theme.ResourcesProvider resourcesProvider) {
        int red = Theme.getColor(Theme.key_text_RedRegular, resourcesProvider);
        int green = Theme.getColor(Theme.key_windowBackgroundWhiteGreenText, resourcesProvider);
        switch (severity) {
            case SEVERITY_CRITICAL:
                return red;
            case SEVERITY_DANGER:
                return ensureReadable(blendHue(red, green, 0.25f), resourcesProvider);
            case SEVERITY_CAUTION:
                return ensureReadable(blendHue(red, green, 0.38f), resourcesProvider);
            default:
                return Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, resourcesProvider);
        }
    }

    private static int blendHue(int from, int to, float ratio) {
        float[] a = new float[3];
        float[] b = new float[3];
        float[] out = new float[3];
        ColorUtils.colorToHSL(from, a);
        ColorUtils.colorToHSL(to, b);
        ColorUtils.blendHSL(a, b, ratio, out);
        return ColorUtils.HSLToColor(out);
    }

    private static int ensureReadable(int color, Theme.ResourcesProvider resourcesProvider) {
        int bg = ColorUtils.setAlphaComponent(Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider), 255);
        if (ColorUtils.calculateLuminance(bg) <= 0.5) {
            return color;
        }
        float[] hsl = new float[3];
        ColorUtils.colorToHSL(color, hsl);
        int result = color;
        while (ColorUtils.calculateContrast(result, bg) < 3.0 && hsl[2] > 0.05f) {
            hsl[2] -= 0.02f;
            result = ColorUtils.HSLToColor(hsl);
        }
        return result;
    }

    private static boolean isRussian() {
        try {
            String lang = LocaleController.getInstance().getCurrentLocale().getLanguage();
            return "ru".equalsIgnoreCase(lang) || "uk".equalsIgnoreCase(lang) || "be".equalsIgnoreCase(lang);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Lightweight wrapping layout for category chips inside the summary card. */
    private static final class FlowLayout extends ViewGroup {
        private final int hGap;
        private final int vGap;

        FlowLayout(Context context, int hGap, int vGap) {
            super(context);
            this.hGap = hGap;
            this.vGap = vGap;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int maxWidth = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
                    ? Integer.MAX_VALUE
                    : MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight();

            int curX = 0;
            int curY = 0;
            int rowHeight = 0;
            int maxUsedWidth = 0;

            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                child.measure(
                        MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (curX > 0 && curX + cw > maxWidth) {
                    curY += rowHeight + vGap;
                    curX = 0;
                    rowHeight = 0;
                }
                curX += cw;
                if (curX > maxUsedWidth) maxUsedWidth = curX;
                curX += hGap;
                if (ch > rowHeight) rowHeight = ch;
            }

            int totalHeight = curY + rowHeight + getPaddingTop() + getPaddingBottom();
            int resolvedWidth = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY
                    ? MeasureSpec.getSize(widthMeasureSpec)
                    : maxUsedWidth + getPaddingLeft() + getPaddingRight();
            setMeasuredDimension(resolvedWidth, resolveSize(totalHeight, heightMeasureSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int maxWidth = (r - l) - getPaddingLeft() - getPaddingRight();
            int startX = getPaddingLeft();
            int curX = 0;
            int curY = getPaddingTop();
            int rowHeight = 0;

            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (curX > 0 && curX + cw > maxWidth) {
                    curY += rowHeight + vGap;
                    curX = 0;
                    rowHeight = 0;
                }
                child.layout(startX + curX, curY, startX + curX + cw, curY + ch);
                curX += cw + hGap;
                if (ch > rowHeight) rowHeight = ch;
            }
        }
    }
}

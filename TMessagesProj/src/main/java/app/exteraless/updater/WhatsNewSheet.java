package app.exteraless.updater;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.widget.NestedScrollView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.BuildVars;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.Components.TypefaceSpan;
import org.telegram.ui.LaunchActivity;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.exteraless.icons.IconShapeHelper;
import app.exteraless.ota.MoltenGramOtaManager;
import app.exteraless.settings.AboutHeaderCell;
import tw.nekomimi.nekogram.helpers.SettingsHelper;

/**
 * Material 3 Expressive bottom sheet displaying release notes ("What's New")
 * with segmented tonal section cards, nested scrolling that never hijacks scroll gestures,
 * and clickable pill buttons for tg://moltengram/<screen>?row=<rowId> deep links.
 */
public class WhatsNewSheet extends BottomSheet {

    private static final String MOLTENGRAM_RELEASES_URL = "https://github.com/AltSquad/MoltenGram/releases";
    private static final Pattern HEADING_PATTERN = Pattern.compile("^\\s{0,3}#{1,6}\\s+(.+?)\\s*#*\\s*$");
    private static final Pattern BULLET_PATTERN = Pattern.compile("^\\s*[-*+•]\\s+(.*)$");
    private static final Pattern LINK_PATTERN = Pattern.compile("\\[([^\\]]+)]\\(((?:https?|tg)://[^)\\s]+)\\)");

    private static WeakReference<WhatsNewSheet> activeSheetRef;

    private final Activity activity;
    private final BaseFragment parentFragment;
    private final int accent;
    private final int surfaceBg;
    private final int textPrimary;
    private final int textSecondary;
    private final List<View> animatedCards = new ArrayList<>();

    public static void show(Activity activity) {
        if (activity == null || activity.isFinishing()) {
            return;
        }
        WhatsNewSheet existing = activeSheetRef != null ? activeSheetRef.get() : null;
        if (existing != null && existing.isShowing()) {
            return;
        }
        BaseFragment fragment = LaunchActivity.getSafeLastFragment();
        Theme.ResourcesProvider provider = fragment != null ? fragment.getResourceProvider() : null;
        WhatsNewSheet sheet = new WhatsNewSheet(activity, fragment, provider, null, null);
        activeSheetRef = new WeakReference<>(sheet);
        sheet.show();
    }

    public WhatsNewSheet(BaseFragment fragment) {
        this(fragment.getParentActivity(), fragment, fragment.getResourceProvider(), null, null);
    }

    public WhatsNewSheet(Activity activity, BaseFragment parentFragment, Theme.ResourcesProvider resourcesProvider,
                         String customVersion, String customNotes) {
        super(activity, false, resourcesProvider);
        this.activity = activity;
        this.parentFragment = parentFragment;
        fixNavigationBar();
        setAllowNestedScroll(true);

        Context context = getContext();
        accent = getThemedColor(Theme.key_featuredStickers_addButton);
        surfaceBg = getThemedColor(Theme.key_dialogBackground);
        textPrimary = getThemedColor(Theme.key_dialogTextBlack);
        textSecondary = ColorUtils.blendARGB(textPrimary, surfaceBg, 0.24f);

        String resolvedVersion = resolveVersion(customVersion);
        String resolvedNotes = resolveNotes(customNotes);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(10), dp(16), dp(16));

        View handle = new View(context);
        handle.setBackground(Theme.createRoundRectDrawable(dp(2.5f),
                ColorUtils.setAlphaComponent(getThemedColor(Theme.key_dialogTextGray2), 0x66)));
        root.addView(handle, LayoutHelper.createLinear(36, 4, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 12));

        LinearLayout scrollContent = new LinearLayout(context);
        scrollContent.setOrientation(LinearLayout.VERTICAL);
        scrollContent.setPadding(0, 0, 0, dp(8));

        View heroCard = buildHeroCard(context, resolvedVersion);
        scrollContent.addView(heroCard, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));
        animatedCards.add(heroCard);

        List<Section> sections = parseSections(resolvedNotes);
        int sectionCount = sections.size();
        for (int i = 0; i < sectionCount; i++) {
            boolean isFirst = i == 0;
            boolean isLast = i == sectionCount - 1;
            View card = buildSectionCard(context, sections.get(i), isFirst, isLast);
            scrollContent.addView(card, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                    0, 0, 0, isLast ? 0 : 4));
            animatedCards.add(card);
        }

        NestedScrollView scrollView = new NestedScrollView(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                int maxH = (int) (AndroidUtilities.displaySize.y * 0.64f);
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST));
            }
        };
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scrollView.setVerticalFadingEdgeEnabled(true);
        scrollView.setFadingEdgeLength(dp(18));
        scrollView.setNestedScrollingEnabled(true);
        scrollView.addView(scrollContent, new FrameLayout.LayoutParams(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        this.nestedScrollChild = scrollView;
        root.addView(scrollView, LayoutHelper.createLinear(
                LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        TextView gotItButton = new TextView(context);
        gotItButton.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        gotItButton.setTypeface(AndroidUtilities.bold());
        gotItButton.setTextColor(getThemedColor(Theme.key_featuredStickers_buttonText));
        gotItButton.setGravity(Gravity.CENTER);
        gotItButton.setText(getString(R.string.OpenExteraWhatsNewGotIt));
        gotItButton.setBackground(Theme.AdaptiveRipple.filledRect(accent, 26));
        ScaleStateListAnimator.apply(gotItButton, 0.025f, 1.5f);
        gotItButton.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            dismiss();
        });
        root.addView(gotItButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 50));

        LinearLayout releasesButton = new LinearLayout(context);
        releasesButton.setOrientation(LinearLayout.HORIZONTAL);
        releasesButton.setGravity(Gravity.CENTER);
        int tonalBg = ColorUtils.blendARGB(surfaceBg, accent, 0.11f);
        releasesButton.setBackground(Theme.AdaptiveRipple.filledRect(tonalBg, 22));
        ScaleStateListAnimator.apply(releasesButton, 0.025f, 1.5f);

        ImageView ghIcon = new ImageView(context);
        Drawable ghDrawable = ContextCompat.getDrawable(context, R.drawable.ic_open_source_outline);
        if (ghDrawable != null) {
            ghDrawable = ghDrawable.mutate();
            ghDrawable.setColorFilter(new PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN));
            ghIcon.setImageDrawable(ghDrawable);
            releasesButton.addView(ghIcon, LayoutHelper.createLinear(18, 18, Gravity.CENTER_VERTICAL, 0, 0, 7, 0));
        }

        TextView releasesLabel = new TextView(context);
        releasesLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
        releasesLabel.setTypeface(AndroidUtilities.bold());
        releasesLabel.setTextColor(accent);
        releasesLabel.setText(getString(R.string.OEUpdaterAllReleases));
        releasesButton.addView(releasesLabel, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL));

        releasesButton.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            dismiss();
            Browser.openUrl(context, MOLTENGRAM_RELEASES_URL);
        });
        root.addView(releasesButton, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 42, 0, 8, 0, 0));

        setCustomView(root);
        animateCardsEntrance();
    }

    @Override
    protected boolean canDismissWithSwipe() {
        // Delegate vertical drag dismissal to NestedScrollView so scrolling changelog
        // content never hijacks the touch and accidentally dismisses the sheet.
        return false;
    }

    @Override
    public void dismiss() {
        if (activeSheetRef != null && activeSheetRef.get() == this) {
            activeSheetRef = null;
        }
        super.dismiss();
    }

    private void animateCardsEntrance() {
        for (int i = 0; i < animatedCards.size(); i++) {
            View card = animatedCards.get(i);
            card.setAlpha(0f);
            card.setTranslationY(dp(12));
            card.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setStartDelay(35L + Math.min(i, 5) * 32L)
                    .setDuration(260)
                    .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                    .start();
        }
    }

    private View buildHeroCard(Context context, String resolvedVersion) {
        LinearLayout hero = new LinearLayout(context);
        hero.setOrientation(LinearLayout.HORIZONTAL);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setPadding(dp(16), dp(16), dp(16), dp(16));
        int heroSurface = ColorUtils.blendARGB(surfaceBg, accent, 0.11f);
        hero.setBackground(Theme.createRoundRectDrawable(dp(26), heroSurface));

        FrameLayout logoHolder = new FrameLayout(context);
        int haloColor = ColorUtils.setAlphaComponent(accent, 0x22);
        logoHolder.setBackground(Theme.createRoundRectDrawable(dp(20), haloColor));
        logoHolder.setPadding(dp(4), dp(4), dp(4), dp(4));
        logoHolder.addView(createLogo(context), LayoutHelper.createFrame(54, 54, Gravity.CENTER));
        hero.addView(logoHolder, LayoutHelper.createLinear(62, 62, Gravity.CENTER_VERTICAL, 0, 0, 14, 0));

        LinearLayout titleColumn = new LinearLayout(context);
        titleColumn.setOrientation(LinearLayout.VERTICAL);

        TextView titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 22);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setLetterSpacing(-0.015f);
        titleView.setTextColor(textPrimary);
        titleView.setText(getString(R.string.OpenExteraWhatsNew));
        titleColumn.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        TextView versionBadge = new TextView(context);
        versionBadge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        versionBadge.setTypeface(AndroidUtilities.bold());
        versionBadge.setTextColor(accent);
        versionBadge.setSingleLine(true);
        versionBadge.setEllipsize(TextUtils.TruncateAt.END);
        versionBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        versionBadge.setBackground(Theme.createRoundRectDrawable(dp(14), ColorUtils.setAlphaComponent(accent, 0x1E)));
        versionBadge.setText(resolvedVersion);
        titleColumn.addView(versionBadge, LayoutHelper.createLinear(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));

        hero.addView(titleColumn, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        return hero;
    }

    private View createLogo(Context context) {
        final Path[] shape = new Path[1];
        ImageView logo = new ImageView(context) {
            @Override
            public void draw(Canvas canvas) {
                if (shape[0] == null) {
                    shape[0] = IconShapeHelper.getFinalIconShapePath(54, 54, 15);
                }
                canvas.save();
                canvas.clipPath(shape[0]);
                super.draw(canvas);
                canvas.restore();
            }
        };
        logo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        logo.setBackgroundColor(AboutHeaderCell.LOGO_BACKGROUND);
        logo.setImageResource(R.drawable.exteraless_icon);
        return logo;
    }

    private Drawable createSegmentedCardBackground(boolean isFirst, boolean isLast) {
        float outer = dp(24);
        float inner = dp(6);
        float topR = isFirst ? outer : inner;
        float bottomR = isLast ? outer : inner;
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(ColorUtils.blendARGB(surfaceBg, accent, 0.055f));
        bg.setCornerRadii(new float[] {
                topR, topR,
                topR, topR,
                bottomR, bottomR,
                bottomR, bottomR
        });
        return bg;
    }

    private static int resolveSectionIcon(String title) {
        if (TextUtils.isEmpty(title)) {
            return R.drawable.msg_info;
        }
        String lower = title.toLowerCase(Locale.ROOT);
        if (lower.contains("значк") || lower.contains("бейдж") || lower.contains("badge") || lower.contains("3d")) {
            return R.drawable.msg_fave;
        }
        if (lower.contains("плеер") || lower.contains("видео") || lower.contains("медиа")
                || lower.contains("player") || lower.contains("video") || lower.contains("media")) {
            return R.drawable.msg_media;
        }
        if (lower.contains("оформлен") || lower.contains("лента") || lower.contains("glyph")
                || lower.contains("appearance") || lower.contains("feed") || lower.contains("дизайн")) {
            return R.drawable.msg_theme;
        }
        if (lower.contains("плагин") || lower.contains("plugin") || lower.contains("безопас") || lower.contains("security")) {
            return R.drawable.msg_plugins;
        }
        if (lower.contains("moltengram") || lower.contains("база") || lower.contains("core") || lower.contains("base")) {
            return R.drawable.msg_settings_old;
        }
        return R.drawable.msg_info;
    }

    private View buildSectionCard(Context context, Section section, boolean isFirst, boolean isLast) {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(createSegmentedCardBackground(isFirst, isLast));
        card.setPadding(dp(16), dp(15), dp(16), dp(15));

        if (!TextUtils.isEmpty(section.title)) {
            LinearLayout titleRow = new LinearLayout(context);
            titleRow.setOrientation(LinearLayout.HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);

            FrameLayout iconBox = new FrameLayout(context);
            iconBox.setBackground(Theme.createRoundRectDrawable(dp(10), ColorUtils.setAlphaComponent(accent, 0x1E)));
            ImageView iconView = new ImageView(context);
            Drawable icon = ContextCompat.getDrawable(context, resolveSectionIcon(section.title));
            if (icon != null) {
                icon = icon.mutate();
                icon.setColorFilter(new PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN));
                iconView.setImageDrawable(icon);
            }
            iconBox.addView(iconView, LayoutHelper.createFrame(16, 16, Gravity.CENTER));
            titleRow.addView(iconBox, LayoutHelper.createLinear(28, 28, Gravity.CENTER_VERTICAL, 0, 0, 10, 0));

            TextView heading = new TextView(context);
            heading.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f);
            heading.setTypeface(AndroidUtilities.bold());
            heading.setTextColor(textPrimary);
            heading.setText(Emoji.replaceEmoji(section.title, heading.getPaint().getFontMetricsInt(), false));
            titleRow.addView(heading, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            card.addView(titleRow, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT,
                    0, 0, 0, section.lines.isEmpty() ? 0 : 10));
        }

        if (!section.lines.isEmpty()) {
            for (int i = 0; i < section.lines.size(); i++) {
                String rawLine = section.lines.get(i);
                Matcher bulletMatcher = BULLET_PATTERN.matcher(rawLine);
                boolean isBullet = bulletMatcher.matches();
                String contentLine = isBullet ? bulletMatcher.group(1) : rawLine;

                SpannableStringBuilder lineBuilder = new SpannableStringBuilder();
                appendFormattedLine(lineBuilder, contentLine, section.deepLinks);

                TextView itemView = new TextView(context);
                itemView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.8f);
                itemView.setLineSpacing(dp(3), 1f);
                itemView.setTextColor(textSecondary);
                itemView.setLinkTextColor(getThemedColor(Theme.key_dialogTextLink));
                itemView.setMovementMethod(LinkMovementMethod.getInstance());
                itemView.setHighlightColor(ColorUtils.setAlphaComponent(accent, 0x22));
                itemView.setText(Emoji.replaceEmoji(lineBuilder, itemView.getPaint().getFontMetricsInt(), false));

                int bottomMargin = i == section.lines.size() - 1 ? 0 : 8;
                if (isBullet) {
                    LinearLayout row = new LinearLayout(context);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.TOP);

                    View dot = new View(context);
                    dot.setBackground(Theme.createRoundRectDrawable(dp(3), ColorUtils.setAlphaComponent(accent, 0xCC)));
                    row.addView(dot, LayoutHelper.createLinear(6, 6, Gravity.TOP, 2, 7, 10, 0));
                    row.addView(itemView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
                    card.addView(row, LayoutHelper.createLinear(
                            LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, bottomMargin));
                } else {
                    card.addView(itemView, LayoutHelper.createLinear(
                            LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, bottomMargin));
                }
            }
        }

        if (!section.deepLinks.isEmpty()) {
            PillFlowLayout pillsLayout = new PillFlowLayout(context, dp(6), dp(6));
            for (DeepLinkAction action : section.deepLinks) {
                pillsLayout.addView(createDeepLinkPill(context, action));
            }
            card.addView(pillsLayout, LayoutHelper.createLinear(
                    LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 12, 0, 0));
        }

        return card;
    }

    private TextView createDeepLinkPill(Context context, DeepLinkAction action) {
        TextView pill = new TextView(context);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
        pill.setTypeface(AndroidUtilities.bold());
        pill.setTextColor(accent);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setSingleLine(true);
        pill.setEllipsize(TextUtils.TruncateAt.END);
        pill.setPadding(dp(12), dp(7), dp(10), dp(7));
        pill.setText(action.label);
        pill.setBackground(Theme.AdaptiveRipple.filledRect(ColorUtils.setAlphaComponent(accent, 0x1A), 20));
        ScaleStateListAnimator.apply(pill, 0.04f, 1.5f);

        Drawable arrow = ContextCompat.getDrawable(context, R.drawable.msg_arrow_forward);
        if (arrow != null) {
            arrow = arrow.mutate();
            arrow.setColorFilter(new PorterDuffColorFilter(accent, PorterDuff.Mode.SRC_IN));
            arrow.setBounds(0, 0, dp(15), dp(15));
            pill.setCompoundDrawables(null, null, arrow, null);
            pill.setCompoundDrawablePadding(dp(4));
        }

        pill.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            dismiss();
            openDeepLink(activity, parentFragment, action.url);
        });
        return pill;
    }

    private static final Pattern TRAILING_DEEPLINKS_PATTERN = Pattern.compile(
            "\\s*[—–-]\\s*(?:\\[[^\\]]+]\\((?:tg://|tg:)[^)\\s]+\\)(?:\\s*(?:,|и|and)\\s*)?)+\\s*$");

    private void appendFormattedLine(SpannableStringBuilder out, String line, List<DeepLinkAction> collectedDeepLinks) {
        String text = line == null ? "" : line;

        Matcher trailing = TRAILING_DEEPLINKS_PATTERN.matcher(text);
        if (trailing.find()) {
            Matcher tailLinks = LINK_PATTERN.matcher(trailing.group());
            while (tailLinks.find()) {
                String label = tailLinks.group(1);
                String url = tailLinks.group(2);
                if (isDeepLinkUrl(url)) {
                    addUniqueDeepLink(collectedDeepLinks, label, url);
                }
            }
            text = text.substring(0, trailing.start());
        }

        int lineStart = out.length();
        Matcher linkMatcher = LINK_PATTERN.matcher(text);
        int last = 0;
        while (linkMatcher.find()) {
            String before = text.substring(last, linkMatcher.start());
            String label = linkMatcher.group(1);
            String url = linkMatcher.group(2);
            if (isDeepLinkUrl(url)) {
                addUniqueDeepLink(collectedDeepLinks, label, url);
                String trimmedBefore = before.replaceAll("\\s*[—–-]\\s*$", "");
                if (linkMatcher.end() == text.length() && !trimmedBefore.isEmpty()) {
                    out.append(trimmedBefore);
                    last = linkMatcher.end();
                    continue;
                }
            }
            out.append(before);
            int spanStart = out.length();
            out.append(label);
            int spanEnd = out.length();
            out.setSpan(new ClickableSpan() {
                @Override
                public void onClick(@NonNull View widget) {
                    if (isDeepLinkUrl(url)) {
                        dismiss();
                        openDeepLink(activity, parentFragment, url);
                    } else {
                        Browser.openUrl(widget.getContext(), url);
                    }
                }

                @Override
                public void updateDrawState(@NonNull TextPaint ds) {
                    ds.setColor(getThemedColor(Theme.key_dialogTextLink));
                    ds.setUnderlineText(false);
                }
            }, spanStart, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            last = linkMatcher.end();
        }
        out.append(text.substring(last));

        applyInlineMarker(out, lineStart, "`", true, textPrimary);
        applyInlineMarker(out, lineStart, "**", false, textPrimary);
    }

    private static void applyInlineMarker(SpannableStringBuilder builder, int fromIndex, String marker, boolean monospace, int boldColor) {
        int from = fromIndex;
        while (true) {
            String current = builder.toString();
            int start = current.indexOf(marker, from);
            if (start < 0) {
                return;
            }
            int end = current.indexOf(marker, start + marker.length());
            if (end < 0) {
                return;
            }
            builder.delete(end, end + marker.length());
            builder.delete(start, start + marker.length());
            int spanEnd = end - marker.length();
            if (spanEnd > start) {
                if (monospace) {
                    builder.setSpan(new TypefaceSpan(Typeface.MONOSPACE), start, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else {
                    builder.setSpan(new StyleSpan(Typeface.BOLD), start, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    builder.setSpan(new ForegroundColorSpan(boldColor), start, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            from = spanEnd;
        }
    }

    private static void addUniqueDeepLink(List<DeepLinkAction> list, String label, String url) {
        for (DeepLinkAction existing : list) {
            if (TextUtils.equals(existing.url, url)) {
                return;
            }
        }
        list.add(new DeepLinkAction(label, url));
    }

    public static boolean isDeepLinkUrl(String url) {
        if (TextUtils.isEmpty(url)) {
            return false;
        }
        String lower = url.toLowerCase();
        return lower.startsWith("tg://moltengram/")
                || lower.startsWith("tg:moltengram/")
                || lower.startsWith("tg://settings/moltengram/");
    }

    public static void openDeepLink(Context context, BaseFragment fragment, String url) {
        if (TextUtils.isEmpty(url)) {
            return;
        }
        Activity targetActivity = context instanceof Activity ? (Activity) context : LaunchActivity.instance;
        if (targetActivity == null && fragment != null) {
            targetActivity = fragment.getParentActivity();
        }
        if (targetActivity == null) {
            return;
        }

        Uri normalized = normalizeDeepLinkUri(url);
        if (normalized == null) {
            Browser.openUrl(targetActivity, url);
            return;
        }

        final Activity finalActivity = targetActivity;
        SettingsHelper.processDeepLink(finalActivity, normalized, dest -> AndroidUtilities.runOnUIThread(() -> {
            if (fragment != null) {
                fragment.presentFragment(dest);
            } else if (finalActivity instanceof LaunchActivity) {
                ((LaunchActivity) finalActivity).presentFragment(dest, false, false);
            }
        }), () -> AndroidUtilities.runOnUIThread(() -> {
            BaseFragment last = fragment != null ? fragment : LaunchActivity.getSafeLastFragment();
            if (last != null) {
                BulletinFactory.of(last).createErrorBulletin(
                        getString("UnknownNekoSettingsOption", R.string.UnknownNekoSettingsOption)).show();
            }
        }));
    }

    private static Uri normalizeDeepLinkUri(String url) {
        String lower = url.toLowerCase();
        String path;
        if (lower.startsWith("tg://settings/")) {
            path = url.substring("tg://settings/".length());
        } else if (lower.startsWith("tg://")) {
            path = url.substring("tg://".length());
        } else if (lower.startsWith("tg:")) {
            path = url.substring("tg:".length());
        } else {
            return null;
        }
        return Uri.parse("https://t.me/" + path);
    }

    private static boolean matchesCurrentBuild(String text) {
        if (TextUtils.isEmpty(text)) {
            return false;
        }
        String lower = text.toLowerCase();
        if (!TextUtils.isEmpty(BuildVars.BUILD_VERSION_STRING)
                && !lower.contains(BuildVars.BUILD_VERSION_STRING.toLowerCase())) {
            return false;
        }
        if (!TextUtils.isEmpty(BuildVars.BUILD_CHANNEL)
                && !lower.contains(BuildVars.BUILD_CHANNEL.toLowerCase())) {
            return false;
        }
        if (!TextUtils.isEmpty(BuildVars.BUILD_CODENAME)
                && !lower.contains(BuildVars.BUILD_CODENAME.toLowerCase())) {
            return false;
        }
        return true;
    }

    private static String resolveVersion(String customVersion) {
        if (!TextUtils.isEmpty(customVersion)) {
            return customVersion;
        }
        String otaVer = MoltenGramOtaManager.getInstance().getDisplayVersion();
        if (matchesCurrentBuild(otaVer)) {
            return otaVer;
        }
        String ghVer = GitHubUpdater.getCachedReleaseVersion();
        if (matchesCurrentBuild(ghVer)) {
            return ghVer;
        }
        StringBuilder sb = new StringBuilder();
        if (!TextUtils.isEmpty(BuildVars.BUILD_CODENAME)) {
            sb.append(BuildVars.BUILD_CODENAME).append(" · ");
        }
        sb.append("v").append(BuildVars.BUILD_VERSION_STRING).append(" (").append(BuildConfig.VERSION_CODE).append(")");
        if (!TextUtils.isEmpty(BuildVars.BUILD_CHANNEL)) {
            sb.append(" · ").append(BuildVars.BUILD_CHANNEL);
        }
        return sb.toString();
    }

    private static boolean isRichChangelog(String notes) {
        if (TextUtils.isEmpty(notes)) {
            return false;
        }
        String trimmed = notes.trim();
        if (trimmed.length() < 120) {
            return false;
        }
        String lower = trimmed.toLowerCase();
        if (lower.contains("tg://moltengram/") || lower.contains("tg:moltengram/")) {
            return true;
        }
        int bullets = 0;
        for (String line : trimmed.split("\n")) {
            if (BULLET_PATTERN.matcher(line.trim()).matches()) {
                bullets++;
            }
        }
        return bullets >= 2;
    }

    private static String resolveNotes(String customNotes) {
        if (!TextUtils.isEmpty(customNotes)) {
            return customNotes;
        }
        String otaNotes = MoltenGramOtaManager.getInstance().getDisplayChangelog();
        if (isRichChangelog(otaNotes) && matchesCurrentBuild(otaNotes)) {
            return otaNotes;
        }
        String ghNotes = GitHubUpdater.getCachedReleaseBody();
        if (isRichChangelog(ghNotes) && matchesCurrentBuild(ghNotes)) {
            return ghNotes;
        }
        return getLocalFallbackChangelog();
    }

    private static String getLocalFallbackChangelog() {
        String lang = LocaleController.getInstance().getCurrentLocaleInfo() != null
                ? LocaleController.getInstance().getCurrentLocaleInfo().pluralLangCode : "en";
        boolean ru = "ru".equals(lang) || "uk".equals(lang) || "be".equals(lang);
        String channelSuffix = !TextUtils.isEmpty(BuildVars.BUILD_CHANNEL) ? (" · " + BuildVars.BUILD_CHANNEL) : "";
        String verLabel = BuildVars.BUILD_VERSION_STRING + (!TextUtils.isEmpty(BuildVars.BUILD_CODENAME) ? (" " + BuildVars.BUILD_CODENAME) : "");
        if (ru) {
            String header = "## MoltenGram " + verLabel + channelSuffix + "\n";
            return header
                    + "- **Стабильность запуска и производительность:** исправлен вылет на старте debug-сборок до `ApplicationLoader.onCreate()`, устранены `StackOverflowError` в Monet и `clinit` NPE в `Theme`/`AppearanceConfig`, снижен риск ANR и расход памяти при пушах и отрисовке стекла — [Основные](tg://moltengram/general)\n"
                    + "- **Ускорение сети (v13+):** буст загрузки и отправки адаптирован под новый byte-budget планировщик, исправлен зависший индикатор загрузки в MD3-карусели медиа и гонка EOS при конвертации видео — [Чаты](tg://moltengram/chats)\n\n"
                    + "## Liquid Glass, Интерфейс и Тактильность\n"
                    + "- **Исправления Liquid Glass:** починено размытие верхней панели и поля ввода, предотвращены циклы `RenderNode` (`RenderThread` stack overflow), а шапка и панель ввода остаются чёткими при открытом scrim меню — [Оформление](tg://moltengram/appearance)\n"
                    + "- **MD3 Expressive и меню:** переработано окно «Что нового» и встроенная карточка OTA, починены палитра активной пилюли и выравнивание FAB, нижняя панель контактов без FAB, синхронизация карусели после `PhotoViewer` и плавная работа с чипами — [Навигация](tg://moltengram/navigation) и [Обновления](tg://moltengram/updates)\n"
                    + "- **Тактильность и профиль:** исправлен ползунок силы вибрации на всех устройствах и в UI, улучшена оценка даты регистрации и добавлены настройки стиля текста и кнопок профиля — [Оформление](tg://moltengram/appearance)\n\n"
                    + "## Плагины и Безопасность\n"
                    + "- **Защита SDK и изоляция по умолчанию:** добавлена SHA-256 верификация обновлений Python SDK (fail-closed), уровень доверия новых плагинов по умолчанию переведён в `ISOLATED`, ограничены лимиты резервных копий и усилена блокировка Root/Shizuku/`Unsafe` — [Плагины](tg://moltengram/plugins) и [Магазин](tg://moltengram/plugin_store)\n"
                    + "- **Совместимость и метаданные:** добавлены строгие проверки PEP 440, обновлённый парсер метаданных, JSON-хелперы для репозиториев и шкала риска в магазине плагинов — [Магазин](tg://moltengram/plugin_store)\n\n"
                    + "## Root, Shizuku и OTA\n"
                    + "- **Прямая работа с Root:** улучшено распознавание Magisk, KernelSU, KernelSU-Next и APatch, добавлены официальные иконки менеджеров, волнистый прогресс-бар OTA и усилена безопасность команд — [Shizuku и Root](tg://moltengram/shizuku) и [Обновления](tg://moltengram/updates)";
        }
        String header = "## MoltenGram " + verLabel + channelSuffix + "\n";
        return header
                + "- **Startup Stability & Performance:** fixed debug startup NPE before `ApplicationLoader.onCreate()`, resolved Monet `StackOverflowError` and `Theme`/`AppearanceConfig` `clinit` NPEs, and reduced ANR risk and memory pressure on pushes and glass draws — [General](tg://moltengram/general)\n"
                + "- **Network Boost (v13+):** adapted download and upload boost to the byte-budget scheduler, fixed stuck upload progress in the MD3 media carousel, and resolved video conversion EOS/retry races — [Chats](tg://moltengram/chats)\n\n"
                + "## Liquid Glass, UI & Haptics\n"
                + "- **Liquid Glass Fixes:** repaired top and input bar blur, prevented `RenderNode` cycles (`RenderThread` stack overflow), and kept headers and input bars crisp behind context menu scrims — [Appearance](tg://moltengram/appearance)\n"
                + "- **MD3 Expressive & Navigation:** redesigned What's New sheet and inline OTA card, fixed Expressive toolbar pill palette and FAB alignment, centered Contacts bar without FAB, and synced media carousel scroll after closing `PhotoViewer` — [Navigation](tg://moltengram/navigation) and [Updates](tg://moltengram/updates)\n"
                + "- **Haptics & Profile:** fixed haptic intensity slider scaling across devices and UI, improved account creation date estimation, and added text style and profile button options — [Appearance](tg://moltengram/appearance)\n\n"
                + "## Plugins & Security\n"
                + "- **Verified SDK & Isolated Default:** added fail-closed SHA-256 verification for Python SDK updates, switched default trust for new plugins to `ISOLATED`, capped backup payloads, and hardened Root/Shizuku/`Unsafe` restrictions — [Plugins](tg://moltengram/plugins) and [Store](tg://moltengram/plugin_store)\n"
                + "- **Compatibility & Metadata:** added PEP 440 version constraint checks, upgraded metadata parsing, JSON repository helpers, and plugin store risk indicators — [Store](tg://moltengram/plugin_store)\n\n"
                + "## Root, Shizuku & OTA\n"
                + "- **Enhanced Root Integration:** improved Magisk, KernelSU, KernelSU-Next, and APatch detection with official manager icons, refined wavy OTA progress bar, and stricter command allowlisting — [Shizuku & Root](tg://moltengram/shizuku) and [Updates](tg://moltengram/updates)";
    }

    private static List<Section> parseSections(String markdown) {
        List<Section> sections = new ArrayList<>();
        Section current = new Section(null);
        String[] lines = (markdown == null ? "" : markdown).replace("\r\n", "\n").replace('\r', '\n').split("\n");
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            Matcher heading = HEADING_PATTERN.matcher(line);
            if (heading.matches()) {
                if (!current.isEmpty()) {
                    sections.add(current);
                }
                current = new Section(heading.group(1).trim());
            } else {
                current.lines.add(line);
            }
        }
        if (!current.isEmpty()) {
            sections.add(current);
        }
        if (sections.isEmpty()) {
            Section fallback = new Section(null);
            fallback.lines.add(markdown == null ? "" : markdown);
            sections.add(fallback);
        }
        return sections;
    }

    private static final class Section {
        final String title;
        final List<String> lines = new ArrayList<>();
        final List<DeepLinkAction> deepLinks = new ArrayList<>();

        Section(String title) {
            this.title = title;
        }

        boolean isEmpty() {
            return TextUtils.isEmpty(title) && lines.isEmpty() && deepLinks.isEmpty();
        }
    }

    private static final class DeepLinkAction {
        final String label;
        final String url;

        DeepLinkAction(String label, String url) {
            this.label = label;
            this.url = url;
        }
    }

    private static final class PillFlowLayout extends ViewGroup {
        private final int horizontalSpacing;
        private final int verticalSpacing;

        PillFlowLayout(Context context, int horizontalSpacing, int verticalSpacing) {
            super(context);
            this.horizontalSpacing = horizontalSpacing;
            this.verticalSpacing = verticalSpacing;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int maxWidth = MeasureSpec.getSize(widthMeasureSpec);
            int widthMode = MeasureSpec.getMode(widthMeasureSpec);
            int x = 0;
            int y = 0;
            int rowHeight = 0;
            int usedWidth = 0;

            int count = getChildCount();
            for (int i = 0; i < count; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) {
                    continue;
                }
                measureChild(child,
                        MeasureSpec.makeMeasureSpec(maxWidth, widthMode == MeasureSpec.UNSPECIFIED ? MeasureSpec.UNSPECIFIED : MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > 0 && widthMode != MeasureSpec.UNSPECIFIED && x + cw > maxWidth) {
                    x = 0;
                    y += rowHeight + verticalSpacing;
                    rowHeight = 0;
                }
                x += cw + horizontalSpacing;
                rowHeight = Math.max(rowHeight, ch);
                usedWidth = Math.max(usedWidth, x - horizontalSpacing);
            }
            int totalHeight = y + rowHeight;
            setMeasuredDimension(
                    widthMode == MeasureSpec.EXACTLY ? maxWidth : Math.min(maxWidth, usedWidth),
                    resolveSize(totalHeight, heightMeasureSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int maxWidth = r - l;
            int x = 0;
            int y = 0;
            int rowHeight = 0;
            int count = getChildCount();
            for (int i = 0; i < count; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) {
                    continue;
                }
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > 0 && x + cw > maxWidth) {
                    x = 0;
                    y += rowHeight + verticalSpacing;
                    rowHeight = 0;
                }
                child.layout(x, y, x + cw, y + ch);
                x += cw + horizontalSpacing;
                rowHeight = Math.max(rowHeight, ch);
            }
        }
    }
}

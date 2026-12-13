package app.exteraless.settings;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.util.Pair;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.SettingsSearchCell;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.function.Supplier;

import tw.nekomimi.nekogram.helpers.SettingsHelper;
import tw.nekomimi.nekogram.helpers.SettingsSearchResult;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;

/**
 * Unified MoltenGram Settings Search Index.
 *
 * Indexes every MoltenGram settings screen (Appearance, Liquid Glass, General, Chats,
 * App Navigation, Hide Elements, Media & Camera, Menus & Buttons, Chat Feed, Tools,
 * Voice Changer, Ayu Moments, Cloud, Updates, Other, Fonts, Swipe Actions) alongside
 * upstream Neko settings, deduplicated and searchable in EN + RU with auto-scroll and
 * row highlight on navigation.
 */
public final class MoltenSettingsIndex {

    public static final class IndexEntry {
        public final String title;
        public final String path1;
        @Nullable
        public final String path2;
        public final String keywords;
        public final int iconResId;
        public final Runnable openAction;

        public IndexEntry(String title, String path1, @Nullable String path2, String keywords, int iconResId, Runnable openAction) {
            this.title = title;
            this.path1 = path1;
            this.path2 = path2;
            this.keywords = keywords == null ? "" : keywords;
            this.iconResId = iconResId;
            this.openAction = openAction;
        }
    }

    private MoltenSettingsIndex() {
    }

    /**
     * Opens a target {@link BaseNekoSettingsActivity}, waits until its view is laid out,
     * and auto-scrolls + highlights the matched row (expanding any collapsed group if needed).
     */
    public static void openAndHighlightRow(
            @NonNull BaseFragment host,
            @NonNull Supplier<BaseNekoSettingsActivity> factory,
            @Nullable String rowKey
    ) {
        BaseNekoSettingsActivity fragment = factory.get();
        if (fragment == null) {
            return;
        }
        host.presentFragment(fragment);
        if (!TextUtils.isEmpty(rowKey)) {
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    fragment.scrollToRow(rowKey, null);
                } catch (Throwable ignore) {
                }
            }, 180);
        }
    }

    /**
     * Opens {@link LiquidGlassSettingsActivity} and auto-scrolls + highlights the matched UItem id.
     */
    public static void openLiquidGlassAndHighlight(@NonNull BaseFragment host, int itemId) {
        LiquidGlassSettingsActivity fragment = new LiquidGlassSettingsActivity();
        host.presentFragment(fragment);
        if (itemId != 0) {
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    fragment.scrollToItemId(itemId);
                } catch (Throwable ignore) {
                }
            }, 180);
        }
    }

    /**
     * Opens {@link OpenExteraAppNavigationActivity} and auto-scrolls + highlights the matched UItem id.
     */
    public static void openAppNavigationAndHighlight(@NonNull BaseFragment host, int itemId) {
        OpenExteraAppNavigationActivity fragment = new OpenExteraAppNavigationActivity();
        host.presentFragment(fragment);
        if (itemId != 0) {
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    fragment.scrollToItemId(itemId);
                } catch (Throwable ignore) {
                }
            }, 180);
        }
    }

    /**
     * Builds the complete, deduplicated MoltenGram + Neko settings index.
     */
    public static ArrayList<IndexEntry> buildIndex(@NonNull BaseFragment host) {
        final ArrayList<IndexEntry> entries = new ArrayList<>(128);
        final HashSet<String> seen = new HashSet<>();

        final String root = safeStr(R.string.OpenExtera, "MoltenGram");
        final String catGeneral = safeStr(R.string.OpenExteraGeneral, "General");
        final String catAppearance = safeStr(R.string.OpenExteraAppearance, "Appearance");
        final String catChats = safeStr(R.string.OpenExteraChats, "Chats");
        final String catPrivacy = safeStr(R.string.OpenExteraPrivacy, "Privacy");
        final String catAi = safeStr(R.string.OpenExteraAiAndTranslate, "AI & Translate");
        final String catOther = safeStr(R.string.OpenExteraOther, "Other");
        final String catGlass = safeStr(R.string.SG_GlassSettings, "Liquid Glass");
        final String catNav = safeStr(R.string.OEAppNavigation, "App Navigation");
        final String catHide = safeStr(R.string.OEAppearanceHiding, "Hide Elements");
        final String catMedia = safeStr(R.string.OEChatsMedia, "Media & Camera");
        final String catMenus = safeStr(R.string.OEChatsMenus, "Menus & Buttons");

        // --- UI Style Preset & Appearance ---
        add(entries, seen, UiStylePresetHelper.getPresetRowTitle(), root, catAppearance,
                "preset classic telegram material md3 expressive liquid glass style custom пресет стиль классический",
                R.drawable.msg_theme,
                () -> openAndHighlightRow(host, OpenExteraAppearanceActivity::new, "stylePreset"));
        add(entries, seen, safeStr(R.string.OEAppearanceNavBarStyle, "Navigation Bar Style"), root, catAppearance,
                "navbar navigation bottom tabs material md3 expressive ios навигация панель",
                R.drawable.msg_theme,
                () -> openAndHighlightRow(host, OpenExteraAppearanceActivity::new, "navBarStyle"));
        add(entries, seen, safeStr(R.string.OEAppearanceSwitchStyle, "Switch Style"), root, catAppearance,
                "switch toggle md3 expressive переключатель",
                R.drawable.msg_theme,
                () -> openAndHighlightRow(host, OpenExteraAppearanceActivity::new, "md3Switch"));
        add(entries, seen, safeStr(R.string.OEAppearanceMonetContrast, "Monet Contrast"), root, catAppearance,
                "monet contrast palette theme colors монет контраст цвета",
                R.drawable.msg_palette,
                () -> openAndHighlightRow(host, OpenExteraAppearanceActivity::new, "monetContrast"));
        add(entries, seen, safeStr(R.string.OEAppearanceMaterialDesign3, "Material Design 3"), root, catAppearance,
                "md3 material expressive loading slider chat header list items profile player qr dictation carousel",
                R.drawable.msg_theme,
                () -> openAndHighlightRow(host, OpenExteraAppearanceActivity::new, "md3Styles"));
        add(entries, seen, safeStr(R.string.OEAppearanceIosDesign, "iOS Style"), root, catAppearance,
                "ios chat header apple стиль шапка",
                R.drawable.msg_theme,
                () -> openAndHighlightRow(host, OpenExteraAppearanceActivity::new, "iosStyles"));
        add(entries, seen, safeStr(R.string.OEAppearanceSectionRadius, "Section Corner Radius"), root, catAppearance,
                "section cards radius rounded flat classic секции скругление карточки",
                R.drawable.msg_theme,
                () -> openAndHighlightRow(host, OpenExteraAppearanceActivity::new, "sectionRadius"));
        add(entries, seen, safeStr(R.string.OEAppearanceAvatarCorners, "Avatar Corners"), root, catAppearance,
                "avatar corners shape circle square squircle аватар углы форма",
                R.drawable.msg_contacts,
                () -> openAndHighlightRow(host, OpenExteraAppearanceActivity::new, "avatarCorners"));
        add(entries, seen, safeStr(R.string.OEAppearanceForceSnow, "Force Snow"), root, catAppearance,
                "snow winter decoration снег",
                R.drawable.msg_theme,
                () -> openAndHighlightRow(host, OpenExteraAppearanceActivity::new, "forceSnow"));
        add(entries, seen, safeStr(R.string.OEAppearanceCenterTitle, "Center Title"), root, catAppearance,
                "center title actionbar header заголовок центр",
                R.drawable.msg_theme,
                () -> openAndHighlightRow(host, OpenExteraAppearanceActivity::new, "centerTitle"));
        add(entries, seen, safeStr(R.string.OEAppearanceGlassOutline, "Glass Outline Style"), root, catAppearance,
                "glass outline glare solid hidden rim контур стекло",
                R.drawable.msg_photo_blur,
                () -> openAndHighlightRow(host, OpenExteraAppearanceActivity::new, "glassOutline"));
        add(entries, seen, safeStr(R.string.OEAppearanceGlassMessageMenu, "Glass Message Menu"), root, catAppearance,
                "glass message menu popup blur меню сообщений стекло",
                R.drawable.msg_photo_blur,
                () -> openAndHighlightRow(host, OpenExteraAppearanceActivity::new, "glassMessageMenu"));

        // --- Liquid Glass ---
        add(entries, seen, catGlass, root, catAppearance,
                "liquid glass blur refraction dispersion rim frost стекло размытие преломление",
                R.drawable.msg_photo_blur,
                () -> openLiquidGlassAndHighlight(host, LiquidGlassSettingsActivity.ID_GLASS_ON));
        add(entries, seen, safeStr(R.string.SG_GlassEnable, "Enable Liquid Glass"), root, catGlass,
                "liquid glass master toggle disable enable стекло включить отключить",
                R.drawable.msg_photo_blur,
                () -> openLiquidGlassAndHighlight(host, LiquidGlassSettingsActivity.ID_GLASS_ON));
        add(entries, seen, safeStr(R.string.SG_LiquidControls, "Liquid Controls"), root, catGlass,
                "liquid controls switch slider lens контролы переключатели линза",
                R.drawable.msg_photo_blur,
                () -> openLiquidGlassAndHighlight(host, LiquidGlassSettingsActivity.ID_LIQUID_CONTROLS));
        add(entries, seen, safeStr(R.string.SG_GlassMessages, "Glass Message Bubbles"), root, catGlass,
                "glass messages bubbles chat blur сообщения пузыри стекло",
                R.drawable.msg_photo_blur,
                () -> openLiquidGlassAndHighlight(host, LiquidGlassSettingsActivity.ID_GLASS_MESSAGES));
        add(entries, seen, safeStr(R.string.SG_FrostedHeaders, "Frosted Headers"), root, catGlass,
                "frosted headers blur actionbar шапка размытие",
                R.drawable.msg_photo_blur,
                () -> openLiquidGlassAndHighlight(host, LiquidGlassSettingsActivity.ID_FROSTED_HEADERS));
        add(entries, seen, safeStr(R.string.SG_HeaderButtons, "Glass Header Buttons"), root, catGlass,
                "header buttons pill actionbar glass кнопки шапки",
                R.drawable.msg_photo_blur,
                () -> openLiquidGlassAndHighlight(host, LiquidGlassSettingsActivity.ID_HEADER_BUTTONS));
        add(entries, seen, safeStr(R.string.SG_GlassMenus, "Glass Menus"), root, catGlass,
                "glass menus popup context меню стекло",
                R.drawable.msg_photo_blur,
                () -> openLiquidGlassAndHighlight(host, LiquidGlassSettingsActivity.ID_GLASS_MENUS));
        add(entries, seen, safeStr(R.string.SG_GlassDialogs, "Glass Dialogs"), root, catGlass,
                "glass dialogs alert popup диалоги стекло",
                R.drawable.msg_photo_blur,
                () -> openLiquidGlassAndHighlight(host, LiquidGlassSettingsActivity.ID_GLASS_DIALOGS));
        add(entries, seen, safeStr(R.string.SG_GlassSheets, "Glass Bottom Sheets"), root, catGlass,
                "glass sheets bottomsheet шторки стекло",
                R.drawable.msg_photo_blur,
                () -> openLiquidGlassAndHighlight(host, LiquidGlassSettingsActivity.ID_GLASS_SHEETS));
        add(entries, seen, safeStr(R.string.SG_GlassFab, "Glass FAB"), root, catGlass,
                "glass fab floating button кнопка стекло",
                R.drawable.msg_photo_blur,
                () -> openLiquidGlassAndHighlight(host, LiquidGlassSettingsActivity.ID_GLASS_FAB));
        add(entries, seen, safeStr(R.string.SG_GlassMiniPlayer, "Glass Mini Player"), root, catGlass,
                "glass mini player music плеер стекло",
                R.drawable.msg_photo_blur,
                () -> openLiquidGlassAndHighlight(host, LiquidGlassSettingsActivity.ID_GLASS_MINI_PLAYER));
        add(entries, seen, safeStr(R.string.SG_GlassTintColor, "Glass Tint Color"), root, catGlass,
                "glass tint color accent оттенок цвет стекло",
                R.drawable.msg_palette,
                () -> openLiquidGlassAndHighlight(host, LiquidGlassSettingsActivity.ID_GLASS_TINT));

        // --- App Navigation ---
        add(entries, seen, catNav, root, catAppearance,
                "navigation drawer bottom bar fab predictive back tablet навигация шторка назад планшет",
                R.drawable.msg_newphone,
                () -> openAppNavigationAndHighlight(host, 0));
        add(entries, seen, safeStr(R.string.OEBackAnimation, "Back Animation"), root, catNav,
                "back animation predictive spring classic анимация назад жесты",
                R.drawable.msg_newphone,
                () -> openAppNavigationAndHighlight(host, -102));
        add(entries, seen, safeStr(R.string.OEBottomNavigationBarMode, "Bottom Navigation Bar"), root, catNav,
                "bottom navigation bar floating expressive show hide нижняя панель",
                R.drawable.msg_newphone,
                () -> openAppNavigationAndHighlight(host, -106));
        add(entries, seen, safeStr(R.string.OENavigationDrawer, "Navigation Drawer"), root, catNav,
                "navigation drawer menu immersive боковое меню",
                R.drawable.msg_newphone,
                () -> openAppNavigationAndHighlight(host, -104));

        // --- Dedicated Sub-Screens ---
        add(entries, seen, catHide, root, catAppearance,
                "hide stories status fab search bar ai summary premium help accounts скрыть истории поиск премиум",
                R.drawable.msg_archive_hide,
                () -> openAndHighlightRow(host, OpenExteraHideElementsActivity::new, null));
        add(entries, seen, catMedia, root, catChats,
                "camera video photo hd bitrate decoder voice transcribe stt whisper камера видео фото голос расшифровка",
                R.drawable.msg_camera,
                () -> openAndHighlightRow(host, OpenExteraMediaCameraActivity::new, null));
        add(entries, seen, catMenus, root, catChats,
                "message menu chat menu actionbar buttons admin shortcuts delete меню кнопки действия",
                R.drawable.msg_list,
                () -> openAndHighlightRow(host, OpenExteraMenusButtonsActivity::new, null));
        add(entries, seen, safeStr(R.string.OEVoiceChanger, "Voice Changer"), root, catMedia,
                "voice changer pitch robot echo голос модулятор",
                R.drawable.msg_voicechat,
                () -> host.presentFragment(new OpenExteraVoiceChangerActivity()));
        add(entries, seen, safeStr(R.string.OECloudTitle, "Cloud Sync"), root, catOther,
                "cloud sync backup restore export import облако резервная копия",
                R.drawable.cloud_sync,
                () -> host.presentFragment(new OpenExteraCloudActivity()));
        add(entries, seen, safeStr(R.string.OpenExteraUpdates, "Updates"), root, catGeneral,
                "updates ota canary beta stable channel auto download shizuku silent check обновления канал автозагрузка",
                R.drawable.baseline_system_update_24,
                () -> openAndHighlightRow(host, OpenExteraGeneralActivity::new, "updatesHeader"));
        add(entries, seen, safeStr(R.string.CustomFontsTitle, "Custom Fonts"), root, catAppearance,
                "fonts typeface custom шрифты",
                R.drawable.msg_photo_text_regular,
                () -> host.presentFragment(new FontSettingsActivity()));
        add(entries, seen, safeStr(R.string.SwipeActions, "Swipe Actions"), root, catChats,
                "swipe actions reply forward delete свайпы жесты",
                R.drawable.msg_discussion,
                () -> host.presentFragment(new SwipeActionsPreferencesActivity()));

        // --- Top-level Categories ---
        add(entries, seen, catGeneral, root, null,
                "general speed boost badges downloads updates network storage profile maps notifications glyph общие ускорение бейджи обновления сеть профиль уведомления",
                R.drawable.msg_media,
                () -> openAndHighlightRow(host, OpenExteraGeneralActivity::new, null));
        add(entries, seen, catChats, root, null,
                "chats stickers reactions messages feed double tap links чаты стикеры реакции сообщения лента ссылки",
                R.drawable.msg_discussion,
                () -> openAndHighlightRow(host, OpenExteraChatsActivity::new, null));
        add(entries, seen, catPrivacy, root, null,
                "privacy ayu ghost deleted messages history read status hide phone screenshots bot privacy sensitive blur tor spoof regex database приватность призрак удаленные скриншоты скрыть номер тор спуфинг",
                R.drawable.ayu_ghost,
                () -> openAndHighlightRow(host, OpenExteraAyuMomentsActivity::new, null));
        add(entries, seen, catAi, root, null,
                "ai assistant translate translator llm sheet ии ассистент переводчик перевод",
                R.drawable.ai_chat,
                () -> openAndHighlightRow(host, OpenExteraAiHubActivity::new, null));
        add(entries, seen, catOther, root, null,
                "other experimental shizuku root backup cloud export import reset delete account прочее экспериментальные шизуку рут облако бэкап сброс",
                R.drawable.msg_fave,
                () -> openAndHighlightRow(host, OpenExteraOtherActivity::new, null));

        // --- Merge upstream Neko/OpenExtera auto-discovered rows (deduplicated) ---
        try {
            ArrayList<SettingsSearchResult> legacy = SettingsHelper.onCreateSearchArray(fragment -> AndroidUtilities.runOnUIThread(() -> {
                try {
                    host.presentFragment(fragment);
                } catch (Throwable ignore) {
                }
            }));
            if (legacy != null) {
                for (SettingsSearchResult r : legacy) {
                    if (r == null || TextUtils.isEmpty(r.searchTitle)) {
                        continue;
                    }
                    add(entries, seen, r.searchTitle,
                            TextUtils.isEmpty(r.path1) ? root : r.path1,
                            r.path2,
                            "",
                            r.iconResId != 0 ? r.iconResId : R.drawable.msg_settings_old,
                            r.openRunnable);
                }
            }
        } catch (Throwable ignore) {
        }

        return entries;
    }

    private static void add(
            ArrayList<IndexEntry> out,
            HashSet<String> seen,
            String title,
            String path1,
            @Nullable String path2,
            String keywords,
            int iconResId,
            @Nullable Runnable openAction
    ) {
        if (TextUtils.isEmpty(title) || openAction == null) {
            return;
        }
        String dedupKey = (title.trim().toLowerCase(Locale.ROOT) + "|"
                + (path1 == null ? "" : path1.trim().toLowerCase(Locale.ROOT)) + "|"
                + (path2 == null ? "" : path2.trim().toLowerCase(Locale.ROOT)));
        if (!seen.add(dedupKey)) {
            return;
        }
        out.add(new IndexEntry(title, path1, path2, keywords, iconResId, openAction));
    }

    private static String safeStr(int resId, String fallback) {
        try {
            String s = getString(resId);
            return TextUtils.isEmpty(s) ? fallback : s;
        } catch (Throwable ignore) {
            return fallback;
        }
    }

    /**
     * Displays the unified MoltenGram Settings search dialog with algorithm chips
     * (Hybrid / Exact / Fuzzy), highlighted query matches, and auto-scroll + row highlight.
     */
    public static void showSearchDialog(@NonNull BaseFragment host) {
        try {
            Activity parent = host.getParentActivity();
            if (parent == null) {
                return;
            }
            Theme.ResourcesProvider rp = host.getResourceProvider();
            final ArrayList<IndexEntry> allEntries = new ArrayList<>();
            final ArrayList<IndexEntry> filtered = new ArrayList<>();
            final String[] currentQuery = new String[]{""};
            final int[] searchGeneration = new int[]{0};
            final Runnable[] pendingSearch = new Runnable[1];

            final int searchHeight = dp(36);
            final int clearSize = dp(36);
            final int pad = dp(12);

            LinearLayout containerLayout = new LinearLayout(parent);
            containerLayout.setOrientation(LinearLayout.VERTICAL);
            containerLayout.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));

            FrameLayout searchFrame = new FrameLayout(parent);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, searchHeight + dp(12));
            lp.leftMargin = dp(10);
            lp.rightMargin = dp(10);
            lp.topMargin = dp(6);
            lp.bottomMargin = dp(2);
            searchFrame.setLayoutParams(lp);
            searchFrame.setClipToPadding(true);
            searchFrame.setClipChildren(true);

            ImageView searchIcon = new ImageView(parent);
            searchIcon.setScaleType(ImageView.ScaleType.CENTER);
            searchIcon.setImageResource(R.drawable.msg_search);
            searchIcon.setColorFilter(new PorterDuffColorFilter(
                    Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, rp), PorterDuff.Mode.MULTIPLY));
            searchFrame.addView(searchIcon, LayoutHelper.createFrame(48, 48, Gravity.LEFT | Gravity.CENTER_VERTICAL));

            EditTextBoldCursor searchField = new EditTextBoldCursor(parent);
            searchField.setHint(getString(R.string.Search));
            searchField.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, rp));
            searchField.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText, rp));
            searchField.setSingleLine(true);
            searchField.setBackground(null);
            searchField.setInputType(InputType.TYPE_CLASS_TEXT);
            searchField.setLineColors(
                    Theme.getColor(Theme.key_windowBackgroundWhiteInputField, rp),
                    Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated, rp),
                    Theme.getColor(Theme.key_text_RedRegular, rp));
            searchField.setPadding(dp(61), pad / 2, dp(48), pad / 2);
            searchField.setLayoutParams(new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER_VERTICAL));
            searchFrame.addView(searchField);

            ImageView clearButton = new ImageView(parent);
            clearButton.setScaleType(ImageView.ScaleType.CENTER);
            clearButton.setImageResource(R.drawable.ic_close_white);
            clearButton.setBackground(Theme.createSelectorDrawable(
                    Theme.getColor(Theme.key_listSelector, rp), Theme.RIPPLE_MASK_CIRCLE_20DP));
            clearButton.setColorFilter(new PorterDuffColorFilter(
                    Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, rp), PorterDuff.Mode.MULTIPLY));
            clearButton.setLayoutParams(new FrameLayout.LayoutParams(clearSize, clearSize, Gravity.END | Gravity.CENTER_VERTICAL));
            searchFrame.addView(clearButton);
            containerLayout.addView(searchFrame);

            HorizontalScrollView algoScroll = new HorizontalScrollView(parent);
            algoScroll.setHorizontalScrollBarEnabled(false);
            algoScroll.setClipToPadding(false);
            algoScroll.setPadding(dp(12), dp(2), dp(12), dp(6));
            LinearLayout algoRow = new LinearLayout(parent);
            algoRow.setOrientation(LinearLayout.HORIZONTAL);
            algoRow.setGravity(Gravity.CENTER_VERTICAL);
            algoScroll.addView(algoRow, new HorizontalScrollView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            final int[] searchAlgos = {
                    SettingsHelper.SEARCH_ALGO_HYBRID,
                    SettingsHelper.SEARCH_ALGO_EXACT,
                    SettingsHelper.SEARCH_ALGO_FUZZY
            };
            final int[] searchAlgoLabels = {
                    R.string.OESearchAlgoHybrid,
                    R.string.OESearchAlgoExact,
                    R.string.OESearchAlgoFuzzy
            };
            final TextView[] algoChips = new TextView[searchAlgos.length];
            final Runnable[] runSearchRef = new Runnable[1];
            final Runnable updateAlgoChips = () -> {
                int activeAlgo = SettingsHelper.getSearchAlgorithm();
                int activeBg = Theme.getColor(Theme.key_featuredStickers_addButton, rp);
                int activeText = Theme.getColor(Theme.key_featuredStickers_buttonText, rp);
                int inactiveBg = Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp), 0.08f);
                int inactiveText = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp);
                for (int i = 0; i < searchAlgos.length; i++) {
                    boolean active = searchAlgos[i] == activeAlgo;
                    algoChips[i].setTextColor(active ? activeText : inactiveText);
                    algoChips[i].setBackground(Theme.createRoundRectDrawable(dp(16), active ? activeBg : inactiveBg));
                }
            };
            for (int i = 0; i < searchAlgos.length; i++) {
                final int algo = searchAlgos[i];
                TextView chip = new TextView(parent);
                chip.setText(getString(searchAlgoLabels[i]));
                chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
                chip.setTypeface(AndroidUtilities.bold());
                chip.setPadding(dp(14), dp(7), dp(14), dp(7));
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setOnClickListener(v -> {
                    if (SettingsHelper.getSearchAlgorithm() != algo) {
                        SettingsHelper.setSearchAlgorithm(algo);
                        updateAlgoChips.run();
                        if (runSearchRef[0] != null) {
                            runSearchRef[0].run();
                        }
                    }
                });
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                if (i > 0) {
                    clp.leftMargin = dp(8);
                }
                algoRow.addView(chip, clp);
                algoChips[i] = chip;
            }
            updateAlgoChips.run();
            containerLayout.addView(algoScroll, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

            AlertDialog.Builder builder = new AlertDialog.Builder(parent, rp);
            builder.setView(containerLayout);
            builder.setNegativeButton(getString(R.string.Close), null);
            final AlertDialog dialog = builder.create();
            dialog.setOnShowListener(d -> {
                try {
                    searchField.requestFocus();
                    AndroidUtilities.showKeyboard(searchField);
                } catch (Throwable ignore) {
                }
            });

            RecyclerListView searchListView = new RecyclerListView(parent);
            searchListView.setOverScrollMode(View.OVER_SCROLL_NEVER);
            searchListView.setLayoutManager(new LinearLayoutManager(parent, LinearLayoutManager.VERTICAL, false));

            final int highlightColor = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4, rp);
            RecyclerListView.SelectionAdapter adapter = new RecyclerListView.SelectionAdapter() {
                @Override
                public boolean isEnabled(RecyclerView.ViewHolder holder) {
                    return true;
                }

                @NonNull
                @Override
                public RecyclerListView.Holder onCreateViewHolder(@NonNull ViewGroup p, int viewType) {
                    View view = new SettingsSearchCell(parent);
                    view.setLayoutParams(new RecyclerView.LayoutParams(
                            RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
                    return new RecyclerListView.Holder(view);
                }

                @Override
                public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
                    SettingsSearchCell cell = (SettingsSearchCell) holder.itemView;
                    IndexEntry item = filtered.get(position);
                    String[] path = item.path2 != null ? new String[]{item.path1, item.path2} : new String[]{item.path1};
                    CharSequence titleToSet = item.title == null ? "" : item.title;
                    String q = currentQuery[0];
                    if (q != null && !q.isEmpty() && titleToSet.length() > 0) {
                        SpannableStringBuilder ss = new SpannableStringBuilder(titleToSet);
                        String lower = titleToSet.toString().toLowerCase(Locale.ROOT);
                        for (String part : q.split("\\s+")) {
                            if (part.isEmpty()) continue;
                            int idx = 0;
                            while (true) {
                                int found = lower.indexOf(part, idx);
                                if (found == -1) break;
                                ss.setSpan(new ForegroundColorSpan(highlightColor), found, found + part.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                                idx = found + part.length();
                            }
                        }
                        titleToSet = ss;
                    }
                    cell.setTextAndValueAndIcon(titleToSet, path, item.iconResId, position < filtered.size() - 1);
                }

                @Override
                public int getItemCount() {
                    return filtered.size();
                }
            };

            searchListView.setAdapter(adapter);
            searchListView.setOnItemClickListener((v, position) -> {
                if (position < 0 || position >= filtered.size()) {
                    return;
                }
                IndexEntry item = filtered.get(position);
                dialog.dismiss();
                AndroidUtilities.hideKeyboard(searchField);
                try {
                    item.openAction.run();
                } catch (Throwable ignore) {
                }
            });

            containerLayout.addView(searchListView, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT));

            runSearchRef[0] = () -> {
                final String q = searchField.getText() == null ? "" : searchField.getText().toString().trim();
                final String qLower = q.toLowerCase(Locale.ROOT);
                currentQuery[0] = qLower;
                searchIcon.setVisibility(q.length() > 20 ? View.GONE : View.VISIBLE);
                clearButton.setVisibility(q.isEmpty() ? View.GONE : View.VISIBLE);

                final int gen = ++searchGeneration[0];
                if (pendingSearch[0] != null) {
                    org.telegram.messenger.Utilities.searchQueue.cancelRunnable(pendingSearch[0]);
                    pendingSearch[0] = null;
                }
                if (q.isEmpty()) {
                    filtered.clear();
                    filtered.addAll(allEntries);
                    adapter.notifyDataSetChanged();
                    return;
                }
                final ArrayList<IndexEntry> snapshot = new ArrayList<>(allEntries);
                final int algo = SettingsHelper.getSearchAlgorithm();
                org.telegram.messenger.Utilities.searchQueue.postRunnable(pendingSearch[0] = () -> {
                    ArrayList<Pair<Double, IndexEntry>> scored = new ArrayList<>();
                    for (int i = 0, n = snapshot.size(); i < n; i++) {
                        IndexEntry item = snapshot.get(i);
                        String[] pathParts = item.path2 != null
                                ? new String[]{item.path1, item.path2, item.keywords}
                                : new String[]{item.path1, item.keywords};
                        SettingsHelper.SearchMatchResult match = SettingsHelper.matchSearchItem(
                                item.title == null ? "" : item.title, pathParts, q, algo, highlightColor);
                        if (match != null && match.score > 0) {
                            scored.add(new Pair<>(match.score, item));
                        }
                    }
                    Collections.sort(scored, (a, b) -> Double.compare(b.first, a.first));
                    ArrayList<IndexEntry> out = new ArrayList<>(scored.size());
                    for (int i = 0, n = scored.size(); i < n; i++) {
                        out.add(scored.get(i).second);
                    }
                    AndroidUtilities.runOnUIThread(() -> {
                        if (gen != searchGeneration[0]) return;
                        filtered.clear();
                        filtered.addAll(out);
                        adapter.notifyDataSetChanged();
                    });
                }, 50);
            };

            searchField.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @SuppressLint("NotifyDataSetChanged")
                @Override
                public void afterTextChanged(Editable s) {
                    runSearchRef[0].run();
                }
            });

            clearButton.setOnClickListener(v -> {
                searchField.setText("");
                searchField.requestFocus();
                AndroidUtilities.showKeyboard(searchField);
            });
            clearButton.setVisibility(View.GONE);

            host.showDialog(dialog);

            org.telegram.messenger.Utilities.searchQueue.postRunnable(() -> {
                final ArrayList<IndexEntry> built = buildIndex(host);
                AndroidUtilities.runOnUIThread(() -> {
                    allEntries.clear();
                    allEntries.addAll(built);
                    runSearchRef[0].run();
                });
            });
        } catch (Throwable ignore) {
        }
    }
}

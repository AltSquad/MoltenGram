package app.exteraless.settings;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.SeekBarView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;
import java.util.Arrays;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.appearance.MoltenTabBar;
import app.exteraless.glass.LiquidGlassConfig;
import app.exteraless.glass.SolegramGlass;
import app.exteraless.glass.SolegramGlassPreview;
import app.exteraless.glass.SolegramLiveGlass;
import app.exteraless.haptics.MoltenHaptics;
import tw.nekomimi.nekogram.helpers.AppRestartHelper;

/**
 * Apple iOS 26.1-inspired Liquid Glass settings screen:
 * live rounded preview card, horizontal category chips bar, crisp icon-flanked sliders,
 * inline tint swatches, minimal surface toggles, zero drop shadows.
 */
public class LiquidGlassSettingsActivity extends BaseFragment {

    public static final int ID_GLASS_ON = 1;
    public static final int ID_LIQUID_CONTROLS = 5;
    public static final int ID_HEADER_BUTTONS = 6;
    public static final int ID_FROSTED_HEADERS = 7;
    public static final int ID_GLASS_MENUS = 8;
    public static final int ID_GLASS_DIALOGS = 9;
    public static final int ID_GLASS_SHEETS = 10;
    public static final int ID_GLASS_TINT = 11;
    public static final int ID_GLASS_RESTART = 12;
    public static final int ID_GLASS_RESET = 13;
    public static final int ID_GLASS_FAB = 14;
    public static final int ID_GLASS_MINI_PLAYER = 15;
    public static final int ID_GLASS_MESSAGES = 16;
    public static final int ID_GLASS_MAIN_HEADER = 17;
    public static final int ID_GLASS_FOLDERS = 18;
    public static final int ID_STYLE_PRESET = 19;
    public static final int ID_MATERIAL_GLASS_DEMO = 20;
    public static final int ID_MATERIAL_GLASS_COMPOSE = 21;

    private static final int ID_SLIDER_CLARITY = 110;
    private static final int ID_SLIDER_BLUR = 107;
    private static final int ID_SLIDER_THICKNESS = 101;
    private static final int ID_SLIDER_REFRACTION = 102;
    private static final int ID_SLIDER_DISPERSION = 104;
    private static final int ID_SLIDER_RIM = 105;
    private static final int ID_SLIDER_TINT_AMOUNT = 109;

    private static final int TAB_OPACITY = 0;
    private static final int TAB_OPTICS = 1;
    private static final int TAB_TINT = 2;
    private static final int TAB_SURFACES = 3;

    private int activeTab = TAB_OPACITY;

    private FrameLayout rootView;
    private LinearLayout contentColumn;
    private LinearLayout topHeader;
    private SolegramGlassPreview glassPreview;
    private MoltenTabBar tabBar;
    private UniversalRecyclerView listView;

    private IconSliderCell claritySlider;
    private IconSliderCell blurSlider;
    private IconSliderCell thicknessSlider;
    private IconSliderCell refractionSlider;
    private IconSliderCell dispersionSlider;
    private IconSliderCell rimSlider;
    private TintSwatchesCell tintSwatchesCell;
    private IconSliderCell tintAmountSlider;

    private int lastSyncedVersion = Integer.MIN_VALUE;
    private int lastSyncedBg = 0;

    private final LiquidGlassConfig.Listener configListener = () -> AndroidUtilities.runOnUIThread(() -> {
        if (lastSyncedVersion != LiquidGlassConfig.version) {
            syncControlsFromConfig();
        }
    });

    @Override
    public View createView(Context context) {
        AppearanceConfig.init();

        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.SG_GlassSettings));
        actionBar.setCastShadows(false);
        actionBar.setElevation(0f);
        actionBar.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        rootView = new FrameLayout(context);
        rootView.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));

        contentColumn = new LinearLayout(context);
        contentColumn.setOrientation(LinearLayout.VERTICAL);
        contentColumn.setClipChildren(true);
        contentColumn.setClipToPadding(true);

        topHeader = new LinearLayout(context);
        topHeader.setOrientation(LinearLayout.VERTICAL);
        topHeader.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        topHeader.setClipChildren(true);
        topHeader.setClipToPadding(true);

        glassPreview = new SolegramGlassPreview(context);
        topHeader.addView(glassPreview, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, SolegramGlassPreview.HEIGHT_DP, 12, 8, 12, 8));

        tabBar = new MoltenTabBar(context, getResourceProvider());
        tabBar.setEqualWidth(false);
        tabBar.setCompactChips(true);
        tabBar.setShowBottomDivider(false);
        tabBar.setEdgePaddingDp(8);
        tabBar.setTabs(Arrays.asList(
                new MoltenTabBar.TabItem(TAB_OPACITY, getString(R.string.SG_TabOpacity), R.drawable.baseline_opacity_18),
                new MoltenTabBar.TabItem(TAB_OPTICS, getString(R.string.SG_TabOptics), R.drawable.baseline_tune_24),
                new MoltenTabBar.TabItem(TAB_TINT, getString(R.string.SG_TabTint), R.drawable.baseline_palette_24),
                new MoltenTabBar.TabItem(TAB_SURFACES, getString(R.string.SG_TabSurfaces), R.drawable.baseline_layers_24)
        ), activeTab);
        tabBar.setOnTabSelectedListener((index, item) -> switchTab(index));
        topHeader.addView(tabBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, tabBar.getRecommendedHeightDp(), 0, 0, 0, 6));

        contentColumn.addView(topHeader, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        buildControls(context);

        listView = new UniversalRecyclerView(this, this::fillItems, this::onItemClick, null);
        listView.applyPaddingToSections = true;
        listView.setSections();
        listView.setClipChildren(true);
        listView.setClipToPadding(true);
        listView.setItemAnimator(null);
        listView.setVerticalScrollBarEnabled(false);
        contentColumn.addView(listView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        rootView.addView(contentColumn, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        applyTopPadding(mSystemInsets.left, mSystemInsets.top, mSystemInsets.right, mSystemInsets.bottom);

        LiquidGlassConfig.addListener(configListener);

        fragmentView = rootView;
        return fragmentView;
    }

    private void buildControls(Context context) {
        // Hero iOS 26.1 Clear <-> Tinted slider: pure icons, zero text clutter.
        claritySlider = new IconSliderCell(
                context,
                null,
                AppleGlyphView.GLYPH_CLEAR,
                AppleGlyphView.GLYPH_TINTED,
                0,
                100,
                LiquidGlassConfig.glassClarity,
                getString(R.string.SG_GlassClarity),
                v -> {
                    LiquidGlassConfig.applyGlassClarity(v);
                    if (blurSlider != null) {
                        blurSlider.setValue(LiquidGlassConfig.glassBlur, false);
                    }
                    if (thicknessSlider != null) {
                        thicknessSlider.setValue(LiquidGlassConfig.glassThickness, false);
                    }
                    if (refractionSlider != null) {
                        refractionSlider.setValue(LiquidGlassConfig.glassRefraction, false);
                    }
                    if (dispersionSlider != null) {
                        dispersionSlider.setValue(LiquidGlassConfig.glassDispersion, false);
                    }
                    if (glassPreview != null) {
                        glassPreview.refresh();
                    }
                }
        );

        blurSlider = new IconSliderCell(
                context,
                getString(R.string.SG_GlassOptBlur),
                AppleGlyphView.GLYPH_BLUR_OFF,
                AppleGlyphView.GLYPH_BLUR_ON,
                0,
                300,
                LiquidGlassConfig.glassBlur,
                getString(R.string.SG_GlassOptBlur),
                v -> {
                    LiquidGlassConfig.putInt("glassBlur", v);
                    if (glassPreview != null) {
                        glassPreview.refresh();
                    }
                }
        );

        thicknessSlider = new IconSliderCell(
                context,
                getString(R.string.SG_GlassOptThickness),
                AppleGlyphView.GLYPH_THICKNESS_THIN,
                AppleGlyphView.GLYPH_THICKNESS_THICK,
                25,
                300,
                LiquidGlassConfig.glassThickness,
                getString(R.string.SG_GlassOptThickness),
                v -> {
                    LiquidGlassConfig.putInt("glassThickness", v);
                    if (glassPreview != null) {
                        glassPreview.refresh();
                    }
                }
        );

        refractionSlider = new IconSliderCell(
                context,
                getString(R.string.SG_GlassOptRefraction),
                AppleGlyphView.GLYPH_REFRACT_FLAT,
                AppleGlyphView.GLYPH_REFRACT_BEND,
                0,
                300,
                LiquidGlassConfig.glassRefraction,
                getString(R.string.SG_GlassOptRefraction),
                v -> {
                    LiquidGlassConfig.putInt("glassRefraction", v);
                    if (glassPreview != null) {
                        glassPreview.refresh();
                    }
                }
        );

        dispersionSlider = new IconSliderCell(
                context,
                getString(R.string.SG_GlassOptDispersion),
                AppleGlyphView.GLYPH_PRISM_OFF,
                AppleGlyphView.GLYPH_PRISM_ON,
                0,
                100,
                LiquidGlassConfig.glassDispersion,
                getString(R.string.SG_GlassOptDispersion),
                v -> {
                    LiquidGlassConfig.putInt("glassDispersion", v);
                    if (glassPreview != null) {
                        glassPreview.refresh();
                    }
                }
        );

        final boolean composeRim = LiquidGlassConfig.isMaterialGlassComposeEnabled();
        rimSlider = new IconSliderCell(
                context,
                getString(R.string.SG_GlassOptRim),
                AppleGlyphView.GLYPH_RIM_OFF,
                AppleGlyphView.GLYPH_RIM_ON,
                0,
                composeRim ? 150 : 100,
                composeRim ? LiquidGlassConfig.materialGlassRim : LiquidGlassConfig.glassRim,
                getString(R.string.SG_GlassOptRim),
                v -> {
                    if (LiquidGlassConfig.isMaterialGlassComposeEnabled()) {
                        LiquidGlassConfig.putInt("materialGlassRim", v);
                        if (LiquidGlassConfig.glassOn) {
                            LiquidGlassConfig.putInt("glassRim", Math.min(100, v));
                        }
                    } else {
                        LiquidGlassConfig.putInt("glassRim", v);
                    }
                    if (glassPreview != null) {
                        glassPreview.refresh();
                    }
                }
        );

        tintSwatchesCell = new TintSwatchesCell(context, selectedIndex -> {
            LiquidGlassConfig.putInt("glassTint", selectedIndex);
            updateTintAmountState();
            if (glassPreview != null) {
                glassPreview.refresh();
            }
        });

        tintAmountSlider = new IconSliderCell(
                context,
                getString(R.string.SG_GlassOptTintStrength),
                AppleGlyphView.GLYPH_TINT_OFF,
                AppleGlyphView.GLYPH_TINT_ON,
                0,
                60,
                LiquidGlassConfig.glassTintAmount,
                getString(R.string.SG_GlassOptTintStrength),
                v -> {
                    LiquidGlassConfig.putInt("glassTintAmount", v);
                    if (glassPreview != null) {
                        glassPreview.refresh();
                    }
                }
        );
        updateTintAmountState();
    }

    private void updateTintAmountState() {
        if (tintAmountSlider == null) {
            return;
        }
        final boolean hasTint = LiquidGlassConfig.glassTint != SolegramGlass.TINT_NONE;
        tintAmountSlider.setSliderEnabled(hasTint);
        tintAmountSlider.setValue(LiquidGlassConfig.glassTintAmount, false);
    }

    private void syncControlsFromConfig() {
        lastSyncedVersion = LiquidGlassConfig.version;
        if (claritySlider != null && !claritySlider.isDragging()) {
            claritySlider.setValue(LiquidGlassConfig.glassClarity, false);
        }
        if (blurSlider != null && !blurSlider.isDragging()) {
            blurSlider.setValue(LiquidGlassConfig.glassBlur, false);
        }
        if (thicknessSlider != null && !thicknessSlider.isDragging()) {
            thicknessSlider.setValue(LiquidGlassConfig.glassThickness, false);
        }
        if (refractionSlider != null && !refractionSlider.isDragging()) {
            refractionSlider.setValue(LiquidGlassConfig.glassRefraction, false);
        }
        if (dispersionSlider != null && !dispersionSlider.isDragging()) {
            dispersionSlider.setValue(LiquidGlassConfig.glassDispersion, false);
        }
        if (rimSlider != null && !rimSlider.isDragging()) {
            final boolean composeRim = LiquidGlassConfig.isMaterialGlassComposeEnabled();
            rimSlider.setRangeAndValue(
                    0,
                    composeRim ? 150 : 100,
                    composeRim ? LiquidGlassConfig.materialGlassRim : LiquidGlassConfig.glassRim,
                    false
            );
        }
        if (tintSwatchesCell != null) {
            tintSwatchesCell.setSelectedIndex(LiquidGlassConfig.glassTint);
        }
        if (tintAmountSlider != null && !tintAmountSlider.isDragging()) {
            updateTintAmountState();
        }
        final int grayBg = Theme.getColor(Theme.key_windowBackgroundGray);
        if (grayBg != lastSyncedBg) {
            lastSyncedBg = grayBg;
            updateThemeColors();
        }
    }

    private void updateThemeColors() {
        final int grayBg = Theme.getColor(Theme.key_windowBackgroundGray);
        if (rootView != null) {
            rootView.setBackgroundColor(grayBg);
        }
        if (topHeader != null) {
            topHeader.setBackgroundColor(grayBg);
        }
        if (actionBar != null) {
            actionBar.setBackgroundColor(grayBg);
        }
        if (tabBar != null) {
            tabBar.refreshStyle();
            tabBar.updateColors();
            ViewGroup.LayoutParams lp = tabBar.getLayoutParams();
            int targetH = dp(tabBar.getRecommendedHeightDp());
            if (lp != null && lp.height != targetH) {
                lp.height = targetH;
                tabBar.setLayoutParams(lp);
            }
        }
        if (claritySlider != null) claritySlider.updateColors();
        if (blurSlider != null) blurSlider.updateColors();
        if (thicknessSlider != null) thicknessSlider.updateColors();
        if (refractionSlider != null) refractionSlider.updateColors();
        if (dispersionSlider != null) dispersionSlider.updateColors();
        if (rimSlider != null) rimSlider.updateColors();
        if (tintSwatchesCell != null) tintSwatchesCell.updateColors();
        if (tintAmountSlider != null) tintAmountSlider.updateColors();
    }

    @Override
    protected void onViewCreated(View view) {
        super.onViewCreated(view);
        applyTopPadding(mSystemInsets.left, mSystemInsets.top, mSystemInsets.right, mSystemInsets.bottom);
    }

    @Override
    public void onInsets(int left, int top, int right, int bottom) {
        super.onInsets(left, top, right, bottom);
        applyTopPadding(left, top, right, bottom);
    }

    private void applyTopPadding(int left, int top, int right, int bottom) {
        // ActionBarLayout already positions fragmentView below ActionBar when fitsSystemWindows is false.
        if (contentColumn != null) {
            contentColumn.setPadding(left, 0, right, 0);
        }
        if (listView != null) {
            listView.setPadding(0, dp(4), 0, Math.max(dp(16), bottom + dp(12)));
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        lastSyncedBg = 0;
        syncControlsFromConfig();
        if (glassPreview != null) {
            glassPreview.refresh();
        }
    }

    @Override
    public void onFragmentDestroy() {
        LiquidGlassConfig.removeListener(configListener);
        super.onFragmentDestroy();
    }

    private void switchTab(int index) {
        final int clamped = Math.max(TAB_OPACITY, Math.min(TAB_SURFACES, index));
        if (activeTab == clamped) {
            return;
        }
        activeTab = clamped;
        if (listView != null && listView.adapter != null) {
            listView.animate().cancel();
            listView.setAlpha(0.55f);
            listView.adapter.update(false);
            listView.scrollToPosition(0);
            listView.animate().alpha(1f).setDuration(150).start();
        }
    }

    private UItem customSliderItem(int id, IconSliderCell cell) {
        final UItem item = UItem.asCustom(id, cell);
        item.intValue = cell.getRecommendedHeightDp();
        item.checked = true; // disable clipping on wrapper FrameLayout so lens thumbs expand cleanly
        return item;
    }

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        final boolean composeGlass = LiquidGlassConfig.isMaterialGlassComposeEnabled();
        final boolean anyGlass = LiquidGlassConfig.glassOn || composeGlass;

        if (anyGlass) {
            switch (activeTab) {
                case TAB_OPACITY:
                    items.add(customSliderItem(ID_SLIDER_CLARITY, claritySlider));
                    items.add(UItem.asShadow());
                    items.add(customSliderItem(ID_SLIDER_BLUR, blurSlider));
                    break;
                case TAB_OPTICS:
                    items.add(customSliderItem(ID_SLIDER_THICKNESS, thicknessSlider));
                    items.add(customSliderItem(ID_SLIDER_REFRACTION, refractionSlider));
                    items.add(customSliderItem(ID_SLIDER_DISPERSION, dispersionSlider));
                    items.add(customSliderItem(ID_SLIDER_RIM, rimSlider));
                    break;
                case TAB_TINT: {
                    final UItem swatchItem = UItem.asCustom(ID_GLASS_TINT, tintSwatchesCell);
                    swatchItem.intValue = TintSwatchesCell.HEIGHT_DP;
                    swatchItem.checked = true;
                    items.add(swatchItem);
                    items.add(customSliderItem(ID_SLIDER_TINT_AMOUNT, tintAmountSlider));
                    break;
                }
                case TAB_SURFACES:
                    items.add(UItem.asCheck(ID_GLASS_MAIN_HEADER, getString(R.string.SG_SurfaceHeader))
                            .setChecked(LiquidGlassConfig.glassMainHeader));
                    items.add(UItem.asCheck(ID_HEADER_BUTTONS, getString(R.string.SG_HeaderButtons))
                            .setChecked(LiquidGlassConfig.glassHeaderButtons));
                    items.add(UItem.asCheck(ID_GLASS_FOLDERS, getString(R.string.SG_SurfaceFolders))
                            .setChecked(LiquidGlassConfig.glassFolders));
                    items.add(UItem.asCheck(ID_GLASS_FAB, getString(R.string.SG_SurfaceFab))
                            .setChecked(LiquidGlassConfig.glassFab));
                    items.add(UItem.asCheck(ID_GLASS_MINI_PLAYER, getString(R.string.SG_SurfaceMiniPlayer))
                            .setChecked(LiquidGlassConfig.glassMiniPlayer));
                    items.add(UItem.asCheck(ID_GLASS_MESSAGES, getString(R.string.SG_SurfaceMessages))
                            .setChecked(LiquidGlassConfig.glassMessages || AppearanceConfig.glassMessages()));
                    if (SolegramLiveGlass.available() || Build.VERSION.SDK_INT >= 33) {
                        items.add(UItem.asCheck(ID_GLASS_MENUS, getString(R.string.SG_SurfaceMenus))
                                .setChecked(LiquidGlassConfig.glassMenus));
                        items.add(UItem.asCheck(ID_GLASS_DIALOGS, getString(R.string.SG_SurfaceDialogs))
                                .setChecked(LiquidGlassConfig.glassDialogs));
                        items.add(UItem.asCheck(ID_GLASS_SHEETS, getString(R.string.SG_SurfaceSheets))
                                .setChecked(LiquidGlassConfig.glassSheets));
                    }
                    break;
            }
            items.add(UItem.asShadow());
        }

        items.add(UItem.asButton(ID_STYLE_PRESET, R.drawable.msg_theme,
                UiStylePresetHelper.getPresetRowTitle(), UiStylePresetHelper.getCurrentPresetName()));
        if (Build.VERSION.SDK_INT >= 34) {
            items.add(UItem.asCheck(ID_MATERIAL_GLASS_COMPOSE, getString(R.string.SG_MaterialGlassCompose))
                    .setChecked(LiquidGlassConfig.materialGlassCompose));
            items.add(UItem.asButton(ID_MATERIAL_GLASS_DEMO, R.drawable.msg_photo_blur,
                    getString(R.string.SG_MaterialGlassDemo)));
        }
        items.add(UItem.asCheck(ID_GLASS_ON, getString(R.string.SG_Glass))
                .setChecked(LiquidGlassConfig.glassOn));

        items.add(UItem.asShadow());
        items.add(UItem.asButton(ID_GLASS_RESTART, R.drawable.msg_retry, getString(R.string.SG_RestartNow)).accent());
        items.add(UItem.asButton(ID_GLASS_RESET, R.drawable.msg_reset, getString(R.string.SG_GlassResetDefaults)).red());
    }

    private void onItemClick(UItem item, View view, int position, float x, float y) {
        if (item == null) {
            return;
        }
        switch (item.id) {
            case ID_STYLE_PRESET:
                showStylePresetSelector();
                break;
            case ID_MATERIAL_GLASS_COMPOSE: {
                final boolean enable = !LiquidGlassConfig.materialGlassCompose;
                LiquidGlassConfig.putBoolean("materialGlassCompose", enable);
                if (enable) {
                    boolean anyCoreSurface = LiquidGlassConfig.glassMainHeader
                            || LiquidGlassConfig.glassHeaderButtons
                            || LiquidGlassConfig.glassFolders
                            || LiquidGlassConfig.glassFab
                            || LiquidGlassConfig.glassMiniPlayer
                            || LiquidGlassConfig.glassMenus
                            || LiquidGlassConfig.glassDialogs
                            || LiquidGlassConfig.glassSheets;
                    if (!anyCoreSurface) {
                        LiquidGlassConfig.putBoolean("glassMainHeader", true);
                        LiquidGlassConfig.putBoolean("glassHeaderButtons", true);
                        LiquidGlassConfig.putBoolean("glassFolders", true);
                        LiquidGlassConfig.putBoolean("glassFab", true);
                        LiquidGlassConfig.putBoolean("glassMiniPlayer", true);
                        LiquidGlassConfig.putBoolean("glassMenus", true);
                        LiquidGlassConfig.putBoolean("glassDialogs", true);
                        LiquidGlassConfig.putBoolean("glassSheets", true);
                    }
                    if (LiquidGlassConfig.glassOn) {
                        LiquidGlassConfig.putInt("glassRim", Math.min(100, LiquidGlassConfig.materialGlassRim));
                    }
                }
                UiStylePresetHelper.dispatchLiveStyleRefresh(this);
                refreshList();
                break;
            }
            case ID_MATERIAL_GLASS_DEMO: {
                Activity activity = getParentActivity();
                if (activity != null && Build.VERSION.SDK_INT >= 34) {
                    activity.startActivity(new Intent(activity, app.exteraless.glass.MaterialGlassShowcaseActivity.class));
                }
                break;
            }
            case ID_GLASS_ON: {
                final boolean enable = !LiquidGlassConfig.glassOn;
                LiquidGlassConfig.putBoolean("glassOn", enable);
                if (enable && LiquidGlassConfig.materialGlassCompose) {
                    LiquidGlassConfig.putInt("glassRim", Math.min(100, LiquidGlassConfig.materialGlassRim));
                }
                UiStylePresetHelper.dispatchLiveStyleRefresh(this);
                refreshList();
                break;
            }
            case ID_GLASS_MAIN_HEADER:
                LiquidGlassConfig.putBoolean("glassMainHeader", !LiquidGlassConfig.glassMainHeader);
                refreshList();
                break;
            case ID_HEADER_BUTTONS:
                LiquidGlassConfig.putBoolean("glassHeaderButtons", !LiquidGlassConfig.glassHeaderButtons);
                refreshList();
                break;
            case ID_GLASS_FOLDERS:
                LiquidGlassConfig.putBoolean("glassFolders", !LiquidGlassConfig.glassFolders);
                refreshList();
                break;
            case ID_GLASS_FAB:
                LiquidGlassConfig.putBoolean("glassFab", !LiquidGlassConfig.glassFab);
                refreshList();
                break;
            case ID_GLASS_MINI_PLAYER:
                LiquidGlassConfig.putBoolean("glassMiniPlayer", !LiquidGlassConfig.glassMiniPlayer);
                app.exteraless.player.PlayerMiniView.styleChanged();
                refreshList();
                break;
            case ID_GLASS_MESSAGES: {
                AppearanceConfig.init();
                boolean enable = !(LiquidGlassConfig.glassMessages || AppearanceConfig.glassMessages());
                if (enable && !SharedConfig.chatBlurEnabled()) {
                    SharedConfig.toggleChatBlur();
                }
                AppearanceConfig.glassMessages.setConfigBool(enable);
                LiquidGlassConfig.putBoolean("glassMessages", enable);
                refreshList();
                break;
            }
            case ID_GLASS_MENUS:
                LiquidGlassConfig.putBoolean("glassMenus", !LiquidGlassConfig.glassMenus);
                refreshList();
                break;
            case ID_GLASS_DIALOGS:
                LiquidGlassConfig.putBoolean("glassDialogs", !LiquidGlassConfig.glassDialogs);
                refreshList();
                break;
            case ID_GLASS_SHEETS:
                LiquidGlassConfig.putBoolean("glassSheets", !LiquidGlassConfig.glassSheets);
                refreshList();
                break;
            case ID_GLASS_RESTART: {
                Activity activity = getParentActivity();
                if (activity != null) {
                    AppRestartHelper.triggerRebirth(activity, new Intent(activity, LaunchActivity.class));
                }
                break;
            }
            case ID_GLASS_RESET:
                if (getParentActivity() == null) {
                    return;
                }
                AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
                builder.setTitle(getString(R.string.SG_GlassResetDefaults));
                builder.setMessage(getString(R.string.SG_GlassResetConfirm));
                builder.setPositiveButton(getString(R.string.SG_Reset), (dialog, which) -> {
                    AppearanceConfig.init();
                    AppearanceConfig.glassMessages.setConfigBool(false);
                    LiquidGlassConfig.resetGlass();
                    syncControlsFromConfig();
                    refreshList();
                });
                builder.setNegativeButton(getString(R.string.Cancel), null);
                showDialog(builder.create());
                break;
        }
    }

    private void refreshList() {
        syncControlsFromConfig();
        if (listView != null && listView.adapter != null) {
            listView.adapter.update(false);
        }
        if (glassPreview != null) {
            glassPreview.refresh();
        }
    }

    public void scrollToItemId(int itemId) {
        int targetTab = activeTab;
        int targetId = itemId;
        switch (itemId) {
            case ID_GLASS_TINT:
            case ID_SLIDER_TINT_AMOUNT:
                targetTab = TAB_TINT;
                break;
            case ID_SLIDER_THICKNESS:
            case ID_SLIDER_REFRACTION:
            case ID_SLIDER_DISPERSION:
                targetTab = TAB_OPTICS;
                break;
            case ID_HEADER_BUTTONS:
            case ID_FROSTED_HEADERS:
                targetTab = TAB_SURFACES;
                targetId = ID_GLASS_MAIN_HEADER;
                break;
            case ID_GLASS_MAIN_HEADER:
            case ID_HEADER_BUTTONS:
            case ID_GLASS_FOLDERS:
            case ID_GLASS_FAB:
            case ID_GLASS_MINI_PLAYER:
            case ID_GLASS_MESSAGES:
            case ID_GLASS_MENUS:
            case ID_GLASS_DIALOGS:
            case ID_GLASS_SHEETS:
                targetTab = TAB_SURFACES;
                break;
            case ID_LIQUID_CONTROLS:
                targetTab = TAB_OPACITY;
                targetId = ID_GLASS_ON;
                break;
            case ID_SLIDER_CLARITY:
            case ID_SLIDER_BLUR:
                targetTab = TAB_OPACITY;
                break;
        }
        if (targetTab != activeTab) {
            activeTab = targetTab;
            if (tabBar != null) {
                tabBar.setSelectedIndex(targetTab, false);
            }
            if (listView != null && listView.adapter != null) {
                listView.adapter.update(false);
            }
        }
        if (listView == null || listView.adapter == null) {
            return;
        }
        int found = -1;
        int count = listView.adapter.getItemCount();
        for (int i = 0; i < count; i++) {
            UItem item = listView.adapter.getItem(i);
            if (item != null && item.id == targetId) {
                found = i;
                break;
            }
        }
        if (found >= 0) {
            final int pos = found;
            listView.highlightRow(() -> {
                if (listView.layoutManager != null) {
                    listView.layoutManager.scrollToPositionWithOffset(pos, dp(24));
                }
                return pos;
            });
        }
    }

    private void showStylePresetSelector() {
        if (getParentActivity() == null) {
            return;
        }
        int current = UiStylePresetHelper.detectCurrentPreset();
        int selected = current <= UiStylePresetHelper.PRESET_LIQUID_GLASS ? current : -1;
        showDialog(AlertsCreator.createSingleChoiceDialog(
                getParentActivity(),
                UiStylePresetHelper.getSelectablePresetNames(),
                UiStylePresetHelper.getPresetRowTitle(),
                selected,
                (d, which) -> {
                    UiStylePresetHelper.applyPreset(which, LiquidGlassSettingsActivity.this);
                    refreshList();
                }));
    }

    public static String glassTintName(int index) {
        final int[] names = {
                R.string.SG_TintNone, R.string.SG_TintAccent, R.string.SG_TintPink, R.string.SG_TintPurple,
                R.string.SG_TintIndigo, R.string.SG_TintBlue, R.string.SG_TintTeal, R.string.SG_TintGreen,
                R.string.SG_TintOrange, R.string.SG_TintYellow, R.string.SG_TintWhite, R.string.SG_TintGrey,
                R.string.SG_TintBlack
        };
        return getString(names[Math.max(0, Math.min(names.length - 1, index))]);
    }

    /**
     * Apple iOS 26.1-style icon-flanked slider row wrapping Telegram's {@link SeekBarView}
     * (which automatically upgrades to Compose GlassSlider or LiquidControls when enabled).
     * When {@code label} is null, renders pure `[icon] ———(o)——— [icon]` with zero text clutter.
     */
    private static final class IconSliderCell extends FrameLayout {

        private final TextView labelView;
        private final TextView valueView;
        private final AppleGlyphView leftIcon;
        private final AppleGlyphView rightIcon;
        private final SeekBarView seekBarView;
        private int min;
        private int max;
        private final String contentDesc;
        private final boolean compactCaption;
        private int currentValue;
        private boolean sliderEnabled = true;

        IconSliderCell(
                Context context,
                CharSequence label,
                int leftGlyph,
                int rightGlyph,
                int min,
                int max,
                int initialValue,
                String contentDesc,
                Utilities.Callback<Integer> onChanged
        ) {
            super(context);
            this.min = min;
            this.max = Math.max(min + 1, max);
            this.contentDesc = contentDesc;
            this.compactCaption = !TextUtils.isEmpty(label);
            this.currentValue = clamp(initialValue);

            setClipChildren(false);
            setClipToPadding(false);

            final LinearLayout column = new LinearLayout(context);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setGravity(Gravity.CENTER_VERTICAL);
            column.setClipChildren(false);
            column.setClipToPadding(false);

            if (compactCaption) {
                final LinearLayout captionRow = new LinearLayout(context);
                captionRow.setOrientation(LinearLayout.HORIZONTAL);
                captionRow.setGravity(Gravity.CENTER_VERTICAL);
                captionRow.setPadding(dp(18), dp(8), dp(18), 0);

                labelView = new TextView(context);
                labelView.setText(label);
                labelView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
                labelView.setSingleLine(true);
                labelView.setEllipsize(TextUtils.TruncateAt.END);
                captionRow.addView(labelView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

                valueView = new TextView(context);
                valueView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f);
                valueView.setSingleLine(true);
                valueView.setGravity(Gravity.END);
                captionRow.addView(valueView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 8, 0, 0, 0));

                column.addView(captionRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            } else {
                labelView = null;
                valueView = null;
            }

            final LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setClipChildren(false);
            row.setClipToPadding(false);
            row.setPadding(dp(14), compactCaption ? 0 : dp(6), dp(14), compactCaption ? dp(4) : dp(6));

            leftIcon = new AppleGlyphView(context, leftGlyph);
            row.addView(leftIcon, LayoutHelper.createLinear(24, 24, Gravity.CENTER_VERTICAL, 2, 0, 8, 0));

            seekBarView = new SeekBarView(context) {
                @Override
                public boolean onTouchEvent(MotionEvent event) {
                    if (!sliderEnabled) {
                        return false;
                    }
                    return super.onTouchEvent(event);
                }

                @Override
                public boolean onInterceptTouchEvent(MotionEvent ev) {
                    if (!sliderEnabled) {
                        return false;
                    }
                    return super.onInterceptTouchEvent(ev);
                }
            };
            seekBarView.setClipChildren(false);
            seekBarView.setClipToPadding(false);
            seekBarView.setReportChanges(true);
            seekBarView.setDelegate(new SeekBarView.SeekBarViewDelegate() {
                @Override
                public void onSeekBarDrag(boolean stop, float progress) {
                    if (!sliderEnabled) {
                        return;
                    }
                    final int next = clamp(Math.round(IconSliderCell.this.min + (IconSliderCell.this.max - IconSliderCell.this.min) * progress));
                    if (next != currentValue) {
                        if ((next == IconSliderCell.this.min || next == IconSliderCell.this.max)
                                && currentValue != IconSliderCell.this.min
                                && currentValue != IconSliderCell.this.max) {
                            AndroidUtilities.vibrateCursor(seekBarView);
                        }
                        currentValue = next;
                        updateValueLabel();
                        if (onChanged != null) {
                            onChanged.run(currentValue);
                        }
                    }
                }

                @Override
                public CharSequence getContentDescription() {
                    return IconSliderCell.this.contentDesc;
                }
            });
            row.addView(seekBarView, LayoutHelper.createLinear(0, 48, 1f, Gravity.CENTER_VERTICAL));

            rightIcon = new AppleGlyphView(context, rightGlyph);
            row.addView(rightIcon, LayoutHelper.createLinear(24, 24, Gravity.CENTER_VERTICAL, 8, 0, 2, 0));

            column.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            addView(column, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER_VERTICAL));

            setValue(currentValue, false);
            updateColors();
        }

        int getRecommendedHeightDp() {
            return compactCaption ? 76 : 62;
        }

        private int clamp(int v) {
            return Math.max(min, Math.min(max, v));
        }

        boolean isDragging() {
            return seekBarView.isDragging();
        }

        void setRangeAndValue(int min, int max, int value, boolean animated) {
            this.min = min;
            this.max = Math.max(min + 1, max);
            setValue(value, animated);
        }

        void setValue(int value, boolean animated) {
            currentValue = clamp(value);
            final float frac = (currentValue - min) / (float) (max - min);
            seekBarView.setProgress(frac, animated);
            updateValueLabel();
        }

        void setSliderEnabled(boolean enabled) {
            sliderEnabled = enabled;
            seekBarView.setEnabled(enabled);
            setAlpha(enabled ? 1f : 0.42f);
            seekBarView.requestLayout();
            seekBarView.invalidate();
        }

        private void updateValueLabel() {
            if (valueView != null) {
                valueView.setText(currentValue + "%");
            }
        }

        void updateColors() {
            final boolean dark = Theme.isCurrentThemeDark();
            final int iconColor = Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon);
            final int mutedText = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText);
            final int fallbackAccent = Theme.getColor(Theme.key_player_progress);
            int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
            if (accent == 0) {
                accent = fallbackAccent != 0 ? fallbackAccent : 0xFF007AFF;
            }
            final int inactiveTrack = ColorUtils.setAlphaComponent(iconColor != 0 ? iconColor : (dark ? Color.WHITE : Color.BLACK), dark ? 58 : 38);

            leftIcon.setColor(iconColor != 0 ? iconColor : (dark ? 0xB3FFFFFF : 0x99000000));
            rightIcon.setColor(iconColor != 0 ? iconColor : (dark ? 0xE6FFFFFF : 0xCC000000));
            seekBarView.setColors(inactiveTrack, accent);

            if (labelView != null) {
                labelView.setTextColor(ColorUtils.setAlphaComponent(mutedText, 210));
            }
            if (valueView != null) {
                valueView.setTextColor(ColorUtils.setAlphaComponent(mutedText, 190));
            }
        }
    }

    /**
     * Inline horizontal row of Apple-style circular tint swatches with an outer selection ring.
     */
    private static final class TintSwatchesCell extends FrameLayout {

        static final int HEIGHT_DP = 64;

        private final HorizontalScrollView scrollView;
        private final LinearLayout row;
        private final ArrayList<SwatchView> swatches = new ArrayList<>();
        private int selectedIndex = LiquidGlassConfig.glassTint;

        TintSwatchesCell(Context context, Utilities.Callback<Integer> onSelected) {
            super(context);
            setClipChildren(false);
            setClipToPadding(false);

            final int touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            scrollView = new HorizontalScrollView(context) {
                private float downX;
                private float downY;
                private boolean released;

                @Override
                public boolean onInterceptTouchEvent(MotionEvent ev) {
                    final int action = ev.getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN) {
                        downX = ev.getRawX();
                        downY = ev.getRawY();
                        released = false;
                        if (downX >= dp(40) && getParent() != null) {
                            getParent().requestDisallowInterceptTouchEvent(true);
                        }
                    } else if (action == MotionEvent.ACTION_MOVE && !released) {
                        final float dx = Math.abs(ev.getRawX() - downX);
                        final float dy = Math.abs(ev.getRawY() - downY);
                        if (dy > touchSlop && dy > dx * 1.2f) {
                            released = true;
                            if (getParent() != null) {
                                getParent().requestDisallowInterceptTouchEvent(false);
                            }
                        }
                    } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        released = false;
                        if (getParent() != null) {
                            getParent().requestDisallowInterceptTouchEvent(false);
                        }
                    }
                    return super.onInterceptTouchEvent(ev);
                }
            };
            scrollView.setHorizontalScrollBarEnabled(false);
            scrollView.setOverScrollMode(OVER_SCROLL_NEVER);
            scrollView.setClipChildren(false);
            scrollView.setClipToPadding(false);

            row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(8), dp(14), dp(8));

            for (int i = 0; i < SolegramGlass.TINT_COLORS.length; i++) {
                final int index = i;
                final SwatchView swatch = new SwatchView(context, index);
                swatch.setContentDescription(glassTintName(index));
                swatch.setSelected(index == selectedIndex);
                swatch.setOnClickListener(v -> {
                    MoltenHaptics.tick(v);
                    setSelectedIndex(index);
                    if (onSelected != null) {
                        onSelected.run(index);
                    }
                });
                swatches.add(swatch);
                row.addView(swatch, LayoutHelper.createLinear(42, 42, Gravity.CENTER_VERTICAL, index == 0 ? 0 : 4, 0, 0, 0));
            }

            scrollView.addView(row, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
            ));
            addView(scrollView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER_VERTICAL));
        }

        void setSelectedIndex(int index) {
            selectedIndex = Math.max(0, Math.min(swatches.size() - 1, index));
            for (int i = 0; i < swatches.size(); i++) {
                swatches.get(i).setSelected(i == selectedIndex);
            }
        }

        void updateColors() {
            for (int i = 0; i < swatches.size(); i++) {
                swatches.get(i).invalidate();
            }
        }

        private static final class SwatchView extends View {
            private final int index;
            private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private boolean selected;

            SwatchView(Context context, int index) {
                super(context);
                this.index = index;
                setClickable(true);
                setFocusable(true);
                strokePaint.setStyle(Paint.Style.STROKE);
            }

            @Override
            public void setSelected(boolean selected) {
                if (this.selected != selected) {
                    this.selected = selected;
                    invalidate();
                }
            }

            @Override
            protected void onDraw(@NonNull Canvas canvas) {
                final float cx = getWidth() * 0.5f;
                final float cy = getHeight() * 0.5f;
                final float circleR = dpf2(13.5f);
                final boolean dark = Theme.isCurrentThemeDark();
                int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
                if (accent == 0) {
                    accent = 0xFF007AFF;
                }

                if (index == SolegramGlass.TINT_NONE) {
                    strokePaint.setStrokeWidth(dpf2(1.8f));
                    strokePaint.setColor(dark ? 0x66FFFFFF : 0x55000000);
                    canvas.drawCircle(cx, cy, circleR - dpf2(0.9f), strokePaint);
                    final float d = circleR * 0.62f;
                    canvas.drawLine(cx - d, cy + d, cx + d, cy - d, strokePaint);
                } else if (index == SolegramGlass.TINT_ACCENT) {
                    fillPaint.setColor(accent);
                    canvas.drawCircle(cx, cy, circleR, fillPaint);
                    strokePaint.setStrokeWidth(dpf2(2f));
                    strokePaint.setColor(dark ? 0x99000000 : 0xCCFFFFFF);
                    canvas.drawCircle(cx, cy, circleR * 0.42f, strokePaint);
                } else {
                    final int color = SolegramGlass.TINT_COLORS[index];
                    fillPaint.setColor(color);
                    canvas.drawCircle(cx, cy, circleR, fillPaint);
                    if (color == 0xFFFFFFFF || color == 0xFF000000) {
                        strokePaint.setStrokeWidth(dpf2(1f));
                        strokePaint.setColor(dark ? 0x44FFFFFF : 0x26000000);
                        canvas.drawCircle(cx, cy, circleR, strokePaint);
                    }
                }

                if (selected) {
                    strokePaint.setStrokeWidth(dpf2(2.2f));
                    strokePaint.setColor(accent);
                    canvas.drawCircle(cx, cy, dpf2(18f), strokePaint);
                }
            }
        }
    }

    /**
     * Crisp geometric vector glyphs drawn on Canvas matching Apple iOS 26.1 slider flanking icons
     * (zero external drawable dependency, pixel-crisp at every DPI and theme).
     */
    private static final class AppleGlyphView extends View {

        static final int GLYPH_CLEAR = 0;
        static final int GLYPH_TINTED = 1;
        static final int GLYPH_BLUR_OFF = 2;
        static final int GLYPH_BLUR_ON = 3;
        static final int GLYPH_THICKNESS_THIN = 4;
        static final int GLYPH_THICKNESS_THICK = 5;
        static final int GLYPH_REFRACT_FLAT = 6;
        static final int GLYPH_REFRACT_BEND = 7;
        static final int GLYPH_PRISM_OFF = 8;
        static final int GLYPH_PRISM_ON = 9;
        static final int GLYPH_TINT_OFF = 10;
        static final int GLYPH_TINT_ON = 11;
        static final int GLYPH_RIM_OFF = 12;
        static final int GLYPH_RIM_ON = 13;

        private final int glyph;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Path path = new Path();
        private int color = 0xFF8E8E93;

        AppleGlyphView(Context context, int glyph) {
            super(context);
            this.glyph = glyph;
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            fill.setStyle(Paint.Style.FILL);
        }

        void setColor(int color) {
            this.color = color;
            invalidate();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            final float w = getWidth();
            final float h = getHeight();
            if (w <= 0f || h <= 0f) {
                return;
            }
            final float s = Math.min(w, h) / 24f;
            canvas.save();
            canvas.translate((w - 24f * s) * 0.5f, (h - 24f * s) * 0.5f);
            canvas.scale(s, s);

            stroke.setColor(color);
            fill.setColor(color);

            switch (glyph) {
                case GLYPH_CLEAR:
                    // Apple iOS 26.1 Clear icon: two overlapping hollow rounded squares.
                    stroke.setStrokeWidth(1.55f);
                    rect.set(3.5f, 3.5f, 14.5f, 14.5f);
                    canvas.drawRoundRect(rect, 3.2f, 3.2f, stroke);
                    rect.set(9.5f, 9.5f, 20.5f, 20.5f);
                    canvas.drawRoundRect(rect, 3.2f, 3.2f, stroke);
                    break;

                case GLYPH_TINTED:
                    // Apple iOS 26.1 Tinted icon: overlapping squares with frosted filled back/front.
                    fill.setColor(ColorUtils.setAlphaComponent(color, Math.round(Color.alpha(color) * 0.85f)));
                    rect.set(3.5f, 3.5f, 14.5f, 14.5f);
                    canvas.drawRoundRect(rect, 3.2f, 3.2f, fill);
                    stroke.setStrokeWidth(1.65f);
                    fill.setColor(ColorUtils.setAlphaComponent(color, Math.round(Color.alpha(color) * 0.35f)));
                    rect.set(9.5f, 9.5f, 20.5f, 20.5f);
                    canvas.drawRoundRect(rect, 3.2f, 3.2f, fill);
                    canvas.drawRoundRect(rect, 3.2f, 3.2f, stroke);
                    break;

                case GLYPH_BLUR_OFF:
                    stroke.setStrokeWidth(1.6f);
                    canvas.drawCircle(12f, 12f, 6.2f, stroke);
                    break;

                case GLYPH_BLUR_ON:
                    fill.setColor(ColorUtils.setAlphaComponent(color, Math.round(Color.alpha(color) * 0.22f)));
                    canvas.drawCircle(12f, 12f, 9.2f, fill);
                    fill.setColor(ColorUtils.setAlphaComponent(color, Math.round(Color.alpha(color) * 0.40f)));
                    canvas.drawCircle(12f, 12f, 6.4f, fill);
                    fill.setColor(ColorUtils.setAlphaComponent(color, Math.round(Color.alpha(color) * 0.78f)));
                    canvas.drawCircle(12f, 12f, 3.8f, fill);
                    break;

                case GLYPH_THICKNESS_THIN:
                    stroke.setStrokeWidth(1.25f);
                    rect.set(4f, 6.5f, 20f, 17.5f);
                    canvas.drawRoundRect(rect, 5.5f, 5.5f, stroke);
                    break;

                case GLYPH_THICKNESS_THICK:
                    stroke.setStrokeWidth(3.2f);
                    rect.set(4.5f, 7f, 19.5f, 17f);
                    canvas.drawRoundRect(rect, 5f, 5f, stroke);
                    break;

                case GLYPH_REFRACT_FLAT:
                    stroke.setStrokeWidth(1.6f);
                    canvas.drawLine(12f, 4f, 12f, 20f, stroke);
                    canvas.drawLine(4.5f, 9f, 19.5f, 9f, stroke);
                    canvas.drawLine(4.5f, 15f, 19.5f, 15f, stroke);
                    break;

                case GLYPH_REFRACT_BEND:
                    stroke.setStrokeWidth(1.6f);
                    rect.set(7.5f, 4f, 16.5f, 20f);
                    canvas.drawRoundRect(rect, 4.5f, 4.5f, stroke);
                    path.reset();
                    path.moveTo(3f, 8.5f);
                    path.lineTo(7.5f, 8.5f);
                    path.lineTo(16.5f, 11.2f);
                    path.lineTo(21f, 11.2f);
                    canvas.drawPath(path, stroke);
                    path.reset();
                    path.moveTo(3f, 15.5f);
                    path.lineTo(7.5f, 15.5f);
                    path.lineTo(16.5f, 12.8f);
                    path.lineTo(21f, 12.8f);
                    canvas.drawPath(path, stroke);
                    break;

                case GLYPH_PRISM_OFF:
                    stroke.setStrokeWidth(1.6f);
                    path.reset();
                    path.moveTo(12f, 4.5f);
                    path.lineTo(20f, 18.5f);
                    path.lineTo(4f, 18.5f);
                    path.close();
                    canvas.drawPath(path, stroke);
                    break;

                case GLYPH_PRISM_ON:
                    stroke.setStrokeWidth(1.5f);
                    path.reset();
                    path.moveTo(10.5f, 4.5f);
                    path.lineTo(17f, 18.5f);
                    path.lineTo(4f, 18.5f);
                    path.close();
                    canvas.drawPath(path, stroke);
                    canvas.drawLine(2f, 12f, 6.2f, 12f, stroke);
                    canvas.drawLine(14.5f, 11.2f, 21.5f, 8f, stroke);
                    canvas.drawLine(15.2f, 12.8f, 21.5f, 12.5f, stroke);
                    canvas.drawLine(15.9f, 14.4f, 21.5f, 17f, stroke);
                    break;

                case GLYPH_TINT_OFF:
                    stroke.setStrokeWidth(1.6f);
                    rect.set(6f, 8.5f, 18f, 20.5f);
                    path.reset();
                    path.moveTo(12f, 3.8f);
                    path.cubicTo(12f, 3.8f, 6f, 10.6f, 6f, 14.5f);
                    path.arcTo(rect, 180f, -180f, false);
                    path.cubicTo(18f, 10.6f, 12f, 3.8f, 12f, 3.8f);
                    path.close();
                    canvas.drawPath(path, stroke);
                    break;

                case GLYPH_TINT_ON:
                    rect.set(6f, 8.5f, 18f, 20.5f);
                    path.reset();
                    path.moveTo(12f, 3.8f);
                    path.cubicTo(12f, 3.8f, 6f, 10.6f, 6f, 14.5f);
                    path.arcTo(rect, 180f, -180f, false);
                    path.cubicTo(18f, 10.6f, 12f, 3.8f, 12f, 3.8f);
                    path.close();
                    canvas.drawPath(path, fill);
                    break;

                case GLYPH_RIM_OFF:
                    stroke.setStrokeWidth(1.2f);
                    stroke.setPathEffect(new android.graphics.DashPathEffect(new float[]{2.4f, 2.6f}, 0f));
                    rect.set(4.5f, 6f, 19.5f, 18f);
                    canvas.drawRoundRect(rect, 5f, 5f, stroke);
                    stroke.setPathEffect(null);
                    break;

                case GLYPH_RIM_ON:
                    stroke.setStrokeWidth(2.4f);
                    rect.set(4.5f, 6f, 19.5f, 18f);
                    canvas.drawRoundRect(rect, 5f, 5f, stroke);
                    break;
            }
            canvas.restore();
        }
    }
}

package app.exteraless.settings;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

import org.telegram.messenger.LiteMode;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;
import java.util.Locale;

import app.exteraless.glass.LiquidGlassConfig;
import app.exteraless.glass.SolegramGlass;
import app.exteraless.glass.SolegramGlassPreview;
import app.exteraless.glass.SolegramLiveGlass;
import tw.nekomimi.nekogram.helpers.AppRestartHelper;

/**
 * Liquid Glass settings screen ported from Solegram and adapted for MoltenGram.
 */
public class LiquidGlassSettingsActivity extends BaseFragment {

    public static final int ID_GLASS_ON = 1;
    public static final int ID_GLASS_PREVIEW_LOOK = 2;
    public static final int ID_GLASS_SHADOW = 3;
    public static final int ID_GLASS_VIBRANCY = 4;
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
    public static final int ID_TOGGLE_ADVANCED = 22;
    private static final int ID_GLASS_PREVIEW = 100;
    private static final int ID_SLIDER_CLARITY = 110;
    private static final int ID_SLIDER_THICKNESS = 101;
    private static final int ID_SLIDER_REFRACTION = 102;
    private static final int ID_SLIDER_INDEX = 103;
    private static final int ID_SLIDER_DISPERSION = 104;
    private static final int ID_SLIDER_RIM = 105;
    private static final int ID_SLIDER_OPACITY = 106;
    private static final int ID_SLIDER_BLUR = 107;
    private static final int ID_SLIDER_HIGHLIGHT = 108;
    private static final int ID_SLIDER_TINT_AMOUNT = 109;

    private UniversalRecyclerView listView;
    private SolegramGlassPreview glassPreview;

    @Override
    public View createView(Context context) {
        app.exteraless.appearance.AppearanceConfig.init();
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.SG_GlassSettings));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        FrameLayout frameLayout = new FrameLayout(context);
        frameLayout.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));

        glassPreview = new SolegramGlassPreview(context);

        listView = new UniversalRecyclerView(this, this::fillItems, this::onItemClick, null);
        listView.setSections();
        androidx.recyclerview.widget.DefaultItemAnimator itemAnimator = new androidx.recyclerview.widget.DefaultItemAnimator();
        itemAnimator.setChangeDuration(320);
        itemAnimator.setInterpolator(org.telegram.ui.Components.CubicBezierInterpolator.EASE_OUT_QUINT);
        itemAnimator.setDelayAnimations(false);
        itemAnimator.setSupportsChangeAnimations(false);
        listView.setItemAnimator(itemAnimator);
        frameLayout.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        actionBar.setAdaptiveBackground(listView);

        fragmentView = frameLayout;
        return fragmentView;
    }

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        final boolean composeGlass = LiquidGlassConfig.isMaterialGlassComposeEnabled();
        final boolean anyGlass = LiquidGlassConfig.glassOn || composeGlass;

        items.add(UItem.asCustom(ID_GLASS_PREVIEW, glassPreview));
        items.add(UItem.asShadow(getString(R.string.SG_GlassPreviewInfo)));

        items.add(UItem.asHeader(UiStylePresetHelper.getSectionTitle()));
        items.add(UItem.asButton(ID_STYLE_PRESET, R.drawable.msg_theme,
                UiStylePresetHelper.getPresetRowTitle(), UiStylePresetHelper.getCurrentPresetName()));
        if (Build.VERSION.SDK_INT >= 34) {
            items.add(UItem.asButtonCheck(ID_MATERIAL_GLASS_COMPOSE,
                    getString(R.string.SG_MaterialGlassCompose),
                    getString(R.string.SG_MaterialGlassComposeInfo))
                    .setChecked(LiquidGlassConfig.materialGlassCompose));
            items.add(UItem.asButton(ID_MATERIAL_GLASS_DEMO, R.drawable.msg_photo_blur,
                    getString(R.string.SG_MaterialGlassDemo)));
        }
        items.add(UItem.asShadow(UiStylePresetHelper.getPresetSubtitle()));

        items.add(UItem.asHeader(getString(R.string.SG_Glass)));
        items.add(UItem.asButtonCheck(ID_GLASS_ON, getString(R.string.SG_GlassEnable), getString(R.string.SG_GlassInfo))
                .setChecked(LiquidGlassConfig.glassOn));

        if (anyGlass) {
            items.add(UItem.asShadow());
            items.add(UItem.asHeader(getString(R.string.SG_GlassClarity)));
            items.add(UItem.asIntSlideView(ID_SLIDER_CLARITY, 0, LiquidGlassConfig.glassClarity, 100,
                    v -> {
                        if (v <= 20) return getString(R.string.SG_GlassClarityClear) + " · " + v + "%";
                        if (v >= 80) return getString(R.string.SG_GlassClarityTinted) + " · " + v + "%";
                        return getString(R.string.SG_GlassClarityBalanced) + " · " + v + "%";
                    },
                    v -> {
                        LiquidGlassConfig.applyGlassClarity(v);
                        if (glassPreview != null) {
                            glassPreview.refresh();
                        }
                    }));
            items.add(UItem.asShadow(getString(R.string.SG_GlassClarityInfo)));

            items.add(UItem.asHeader(getString(R.string.SG_GlassElsewhere)));
            items.add(UItem.asCheck(ID_LIQUID_CONTROLS, getString(R.string.SG_LiquidControls))
                    .setChecked(LiquidGlassConfig.liquidControls));
            items.add(UItem.asCheck(ID_GLASS_FAB, getString(R.string.SG_GlassFab))
                    .setChecked(LiquidGlassConfig.glassFab));
            items.add(UItem.asCheck(ID_GLASS_MINI_PLAYER, getString(R.string.SG_GlassMiniPlayer))
                    .setChecked(LiquidGlassConfig.glassMiniPlayer));
            items.add(UItem.asCheck(ID_GLASS_MESSAGES, getString(R.string.SG_GlassMessages))
                    .setChecked(LiquidGlassConfig.glassMessages || app.exteraless.appearance.AppearanceConfig.glassMessages()));
            items.add(UItem.asCheck(ID_HEADER_BUTTONS, getString(R.string.SG_HeaderButtons))
                    .setChecked(LiquidGlassConfig.glassHeaderButtons));
            items.add(UItem.asCheck(ID_FROSTED_HEADERS, getString(R.string.SG_FrostedHeaders))
                    .setChecked(LiquidGlassConfig.frostedHeaders));
            items.add(UItem.asCheck(ID_GLASS_MAIN_HEADER, getString(R.string.SG_GlassMainHeader))
                    .setChecked(LiquidGlassConfig.glassMainHeader));
            items.add(UItem.asCheck(ID_GLASS_FOLDERS, getString(R.string.SG_GlassFolders))
                    .setChecked(LiquidGlassConfig.glassFolders));
            if (SolegramLiveGlass.available() || Build.VERSION.SDK_INT >= 33) {
                items.add(UItem.asCheck(ID_GLASS_MENUS, getString(R.string.SG_GlassMenus))
                        .setChecked(LiquidGlassConfig.glassMenus));
                items.add(UItem.asCheck(ID_GLASS_DIALOGS, getString(R.string.SG_GlassDialogs))
                        .setChecked(LiquidGlassConfig.glassDialogs));
                items.add(UItem.asCheck(ID_GLASS_SHEETS, getString(R.string.SG_GlassSheets))
                        .setChecked(LiquidGlassConfig.glassSheets));
            }
            items.add(UItem.asShadow());

            items.add(UItem.asButton(ID_TOGGLE_ADVANCED, R.drawable.msg_settings,
                    getString(R.string.SG_GlassAdvanced),
                    getString(LiquidGlassConfig.glassAdvancedOpen ? R.string.SG_Hide : R.string.SG_Show)));

            if (LiquidGlassConfig.glassAdvancedOpen) {
                if (Build.VERSION.SDK_INT >= 33) {
                    glassSlider(items, ID_SLIDER_THICKNESS, R.string.SG_GlassThickness, "glassThickness", 25, 300, LiquidGlassConfig.glassThickness, v -> v + "%");
                    glassSlider(items, ID_SLIDER_REFRACTION, R.string.SG_GlassRefraction, "glassRefraction", 0, 300, LiquidGlassConfig.glassRefraction, v -> v == 0 ? getString(R.string.SG_Off) : v + "%");
                    glassSlider(items, ID_SLIDER_INDEX, R.string.SG_GlassIndex, "glassIndex", 100, 250, LiquidGlassConfig.glassIndex, v -> String.format(Locale.US, "%.2f", v / 100f));
                    glassSlider(items, ID_SLIDER_DISPERSION, R.string.SG_GlassDispersion, "glassDispersion", 0, 100, LiquidGlassConfig.glassDispersion, v -> v == 0 ? getString(R.string.SG_Off) : v + "%");
                    glassSlider(items, ID_SLIDER_RIM, R.string.SG_GlassRim, "glassRim", 0, 100, LiquidGlassConfig.glassRim, v -> v == 0 ? getString(R.string.SG_Off) : v + "%");
                }
                glassSlider(items, ID_SLIDER_OPACITY, R.string.SG_GlassOpacity, "glassOpacity", 10, 100, LiquidGlassConfig.glassOpacity, v -> v + "%");
                glassSlider(items, ID_SLIDER_BLUR, R.string.SG_GlassBlur, "glassBlur", 0, 300, LiquidGlassConfig.glassBlur, v -> v + "%");
                glassSlider(items, ID_SLIDER_HIGHLIGHT, R.string.SG_GlassHighlight, "glassHighlight", 0, 300, LiquidGlassConfig.glassHighlight, v -> v == 0 ? getString(R.string.SG_Off) : v + "%");
                items.add(UItem.asButtonCheck(ID_GLASS_PREVIEW_LOOK, getString(R.string.SG_GlassPreviewLook), getString(R.string.SG_GlassPreviewLookInfo))
                        .setChecked(LiquidGlassConfig.glassPreviewLook));
                items.add(UItem.asCheck(ID_GLASS_SHADOW, getString(R.string.SG_GlassShadow))
                        .setChecked(LiquidGlassConfig.glassShadow));
                if (Build.VERSION.SDK_INT >= 33) {
                    items.add(UItem.asButtonCheck(ID_GLASS_VIBRANCY, getString(R.string.SG_GlassVibrancy), getString(R.string.SG_GlassVibrancyInfo))
                            .setChecked(LiquidGlassConfig.glassVibrancy));
                }
                items.add(UItem.asButton(ID_GLASS_TINT, R.drawable.msg_palette, getString(R.string.SG_GlassTintColor), glassTintName(LiquidGlassConfig.glassTint)));
                if (LiquidGlassConfig.glassTint != SolegramGlass.TINT_NONE) {
                    glassSlider(items, ID_SLIDER_TINT_AMOUNT, R.string.SG_GlassTintAmount, "glassTintAmount", 0, 60, LiquidGlassConfig.glassTintAmount, v -> v + "%");
                }
            }
        }

        items.add(UItem.asShadow(getString(R.string.SG_GlassApplyInfo)));
        items.add(UItem.asButton(ID_GLASS_RESTART, R.drawable.msg_retry, getString(R.string.SG_RestartNow)).accent());
        items.add(UItem.asShadow());
        items.add(UItem.asButton(ID_GLASS_RESET, R.drawable.msg_reset, getString(R.string.SG_GlassResetDefaults)).red());
        items.add(UItem.asShadow());
    }

    private void glassSlider(ArrayList<UItem> items, int id, int title, String key, int min, int max, int value, Utilities.CallbackReturn<Integer, CharSequence> format) {
        items.add(UItem.asHeader(getString(title)));
        items.add(UItem.asIntSlideView(id, min, value, max, format, v -> {
            LiquidGlassConfig.putInt(key, v);
            if (glassPreview != null) {
                glassPreview.refresh();
            }
        }));
    }

    private void onItemClick(UItem item, View view, int position, float x, float y) {
        if (item == null) {
            return;
        }
        switch (item.id) {
            case ID_STYLE_PRESET:
                showStylePresetSelector();
                break;
            case ID_MATERIAL_GLASS_COMPOSE:
                LiquidGlassConfig.putBoolean("materialGlassCompose", !LiquidGlassConfig.materialGlassCompose);
                UiStylePresetHelper.dispatchLiveStyleRefresh(this);
                refreshList();
                break;
            case ID_TOGGLE_ADVANCED:
                LiquidGlassConfig.glassAdvancedOpen = !LiquidGlassConfig.glassAdvancedOpen;
                refreshList();
                break;
            case ID_MATERIAL_GLASS_DEMO: {
                Activity activity = getParentActivity();
                if (activity != null && Build.VERSION.SDK_INT >= 34) {
                    activity.startActivity(new Intent(activity, app.exteraless.glass.MaterialGlassShowcaseActivity.class));
                }
                break;
            }
            case ID_GLASS_ON:
                LiquidGlassConfig.putBoolean("glassOn", !LiquidGlassConfig.glassOn);
                UiStylePresetHelper.dispatchLiveStyleRefresh(this);
                refreshList();
                break;
            case ID_GLASS_PREVIEW_LOOK:
                LiquidGlassConfig.putBoolean("glassPreviewLook", !LiquidGlassConfig.glassPreviewLook);
                refreshList();
                break;
            case ID_GLASS_SHADOW:
                LiquidGlassConfig.putBoolean("glassShadow", !LiquidGlassConfig.glassShadow);
                refreshList();
                break;
            case ID_GLASS_VIBRANCY:
                LiquidGlassConfig.putBoolean("glassVibrancy", !LiquidGlassConfig.glassVibrancy);
                refreshList();
                break;
            case ID_LIQUID_CONTROLS:
                LiquidGlassConfig.putBoolean("liquidControls", !LiquidGlassConfig.liquidControls);
                refreshList();
                break;
            case ID_HEADER_BUTTONS:
                LiquidGlassConfig.putBoolean("glassHeaderButtons", !LiquidGlassConfig.glassHeaderButtons);
                refreshList();
                break;
            case ID_FROSTED_HEADERS:
                LiquidGlassConfig.putBoolean("frostedHeaders", !LiquidGlassConfig.frostedHeaders);
                if (LiquidGlassConfig.frostedHeaders && !SharedConfig.chatBlurEnabled()) {
                    SharedConfig.toggleChatBlur();
                }
                refreshList();
                break;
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
            case ID_GLASS_MAIN_HEADER:
                LiquidGlassConfig.putBoolean("glassMainHeader", !LiquidGlassConfig.glassMainHeader);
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
                app.exteraless.appearance.AppearanceConfig.init();
                boolean enable = !(LiquidGlassConfig.glassMessages || app.exteraless.appearance.AppearanceConfig.glassMessages());
                if (enable && !SharedConfig.chatBlurEnabled()) {
                    SharedConfig.toggleChatBlur();
                }
                app.exteraless.appearance.AppearanceConfig.glassMessages.setConfigBool(enable);
                LiquidGlassConfig.putBoolean("glassMessages", enable);
                refreshList();
                break;
            }
            case ID_GLASS_TINT:
                showGlassTintSelector();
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
                    app.exteraless.appearance.AppearanceConfig.init();
                    app.exteraless.appearance.AppearanceConfig.glassMessages.setConfigBool(false);
                    LiquidGlassConfig.resetGlass();
                    refreshList();
                });
                builder.setNegativeButton(getString(R.string.Cancel), null);
                showDialog(builder.create());
                break;
        }
    }

    private void refreshList() {
        if (listView != null && listView.adapter != null) {
            listView.adapter.update(true);
        }
        if (glassPreview != null) {
            glassPreview.refresh();
        }
    }

    public void scrollToItemId(int itemId) {
        if (listView == null || listView.adapter == null) {
            return;
        }
        int found = -1;
        int count = listView.adapter.getItemCount();
        for (int i = 0; i < count; i++) {
            UItem item = listView.adapter.getItem(i);
            if (item != null && item.id == itemId) {
                found = i;
                break;
            }
        }
        if (found >= 0) {
            final int pos = found;
            listView.highlightRow(() -> {
                if (listView.layoutManager != null) {
                    listView.layoutManager.scrollToPositionWithOffset(pos, org.telegram.messenger.AndroidUtilities.dp(60));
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

    private void showGlassTintSelector() {
        if (getParentActivity() == null) {
            return;
        }
        String[] names = new String[SolegramGlass.TINT_COLORS.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = glassTintName(i);
        }
        showDialog(AlertsCreator.createSingleChoiceDialog(getParentActivity(), names, getString(R.string.SG_GlassTintColor), LiquidGlassConfig.glassTint, (d, which) -> {
            LiquidGlassConfig.putInt("glassTint", which);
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
}

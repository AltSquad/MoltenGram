package app.exteraless.plugins.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import me.vkryl.android.animator.BoolAnimator;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalRecyclerView;
import org.telegram.ui.Components.ColoredImageSpan;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.ScaleStateListAnimator;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProviderThemed;
import org.telegram.ui.ProfileActivity;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;
import org.telegram.utils.glass.BaseFragmentSimpleGlass;
import org.telegram.utils.glass.source.GlassSourceColor;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import app.exteraless.plugins.Plugin;
import app.exteraless.plugins.PluginInstallHelper;
import app.exteraless.plugins.PluginsController;
import app.exteraless.plugins.PythonPluginsEngine;
import app.exteraless.plugins.PluginsWatchdog;
import app.exteraless.plugins.ui.components.PluginCell;
import app.exteraless.plugins.ui.components.PluginCellDelegate;
import app.exteraless.plugins.ui.components.PluginPermissionsDelegate;
import app.exteraless.plugins.ui.components.PluginSettingsLinkDelegate;
import app.exteraless.plugins.ui.components.SafeModeBottomSheet;

/**
 * Экран «Plugins». Порт
 * {@code com/exteragram/messenger/plugins/ui/PluginsActivity.java}.
 *
 * Устройство повторяет exteraGram: в шапке — поиск и кнопка (i), ведущая на
 * {@link PluginsInfoActivity}; в списке — крупный переключатель движка
 * ({@code UItem.asRippleCheck}) и сами плагины, а при пустом списке —
 * подсказка со ссылкой на канал. Настройки движка (developer/safe/compatibility)
 * живут на втором экране, а не свалены сюда: раньше всё было одним списком, и
 * это ощутимо расходилось с оригиналом.
 */
public class PluginsActivity extends BaseFragment {

    private static final int MENU_SEARCH = 0;
    private static final int MENU_INFO = 1;
    private static final int MENU_STORE = 2;
    private static final int MENU_OTHER = 10;
    private static final int MENU_EXPORT_LOGS = 3;
    private static final int MENU_CLEAR_LOGS = 4;
    private static final int MENU_CHECK_UPDATES = 5;
    private static final int MENU_EXPORT_PLUGINS = 6;
    private static final int MENU_IMPORT_PLUGINS = 7;
    private static final int MENU_SORT_PLUGINS = 8;

    private static final int SORT_BY_NAME = 0;
    private static final int SORT_BY_ENABLED = 1;
    private static final int SORT_BY_RECENT = 2;
    private static final int REQUEST_CODE_IMPORT_PLUGINS = 9801;

    private static final int ID_ENGINE_TOGGLE = -1;
    private static final int ID_SAFE_MODE_BANNER = -2;

    private static final int REQUEST_CODE_PICK_PLUGIN = 9781;

    private static final int STORE_BUTTON_HEIGHT = 60;

    private UniversalRecyclerView listView;
    private final List<Plugin> plugins = new ArrayList<>();
    private PluginsEmptyCell emptyCell;
    private String searchQuery;
    private boolean searching = false;
    private ProfileActivity.Button2 storeButton;
    private boolean storeButtonScrollShown = true;
    private int storeButtonInset = 0;
    private final BoolAnimator storeButtonVisibility = new BoolAnimator(
            0,
            (id, factor, fraction, callee) -> updateStoreButtonPosition(),
            CubicBezierInterpolator.EASE_OUT_QUINT,
            380L
    );

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(getString(R.string.OpenExteraPlugins));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == MENU_INFO) {
                    presentFragment(new PluginsInfoActivity());
                } else if (id == MENU_STORE) {
                    openPluginStore();
                } else if (id == MENU_CHECK_UPDATES) {
                    PluginStoreActivity store = new PluginStoreActivity();
                    store.setInitialFilter(PluginStoreActivity.FILTER_UPDATES);
                    presentFragment(store);
                } else if (id == MENU_EXPORT_LOGS) {
                    exportPluginLogs();
                } else if (id == MENU_EXPORT_PLUGINS) {
                    exportPlugins();
                } else if (id == MENU_IMPORT_PLUGINS) {
                    openImportPicker();
                } else if (id == MENU_SORT_PLUGINS) {
                    showSortDialog();
                } else if (id == MENU_CLEAR_LOGS) {
                    app.exteraless.plugins.PluginLog.clear();
                    BulletinFactory.of(PluginsActivity.this)
                            .createSimpleBulletin(R.raw.done, getString(R.string.PluginsLogsCleared))
                            .show();
                }
            }
        });

        org.telegram.ui.ActionBar.ActionBarMenu menu = actionBar.createMenu();
        final org.telegram.ui.ActionBar.ActionBarMenuItem[] extraMenuItems = new org.telegram.ui.ActionBar.ActionBarMenuItem[2];
        org.telegram.ui.ActionBar.ActionBarMenuItem search =
                menu.addItem(MENU_SEARCH, R.drawable.msg_search)
                        .setIsSearchField(true)
                        .setActionBarMenuItemSearchListener(
                                new org.telegram.ui.ActionBar.ActionBarMenuItem.ActionBarMenuItemSearchListener() {
                                    @Override
                                    public void onSearchExpand() {
                                        searching = true;
                                        for (org.telegram.ui.ActionBar.ActionBarMenuItem item : extraMenuItems) {
                                            if (item != null) item.setVisibility(View.GONE);
                                        }
                                        updateStoreButton(true);
                                    }

                                    @Override
                                    public void onSearchCollapse() {
                                        searching = false;
                                        searchQuery = null;
                                        storeButtonScrollShown = true;
                                        for (org.telegram.ui.ActionBar.ActionBarMenuItem item : extraMenuItems) {
                                            if (item != null) item.setVisibility(View.VISIBLE);
                                        }
                                        updateRows();
                                        updateStoreButton(true);
                                    }

                                    @Override
                                    public void onTextChanged(android.widget.EditText editText) {
                                        searchQuery = editText.getText().toString();
                                        updateRows();
                                    }
                                });
        search.setSearchFieldHint(getString(R.string.Search));
        extraMenuItems[0] = menu.addItem(MENU_INFO, R.drawable.msg_info);
        org.telegram.ui.ActionBar.ActionBarMenuItem other =
                menu.addItem(MENU_OTHER, R.drawable.ic_ab_other);
        extraMenuItems[1] = other;
        other.addSubItem(MENU_STORE, R.drawable.menu_shop, getString(R.string.PluginsStoreTitle));
        other.addSubItem(MENU_CHECK_UPDATES, R.drawable.msg_retry, getString(R.string.PluginsStoreUpdate));
        addSortSubmenu(other);
        other.addSubItem(MENU_EXPORT_LOGS, R.drawable.msg_share, getString(R.string.PluginsExportLogs));
        other.addSubItem(MENU_CLEAR_LOGS, R.drawable.msg_delete, getString(R.string.PluginsClearLogs));

        FrameLayout contentView = new FrameLayout(context);
        contentView.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));

        refreshPlugins(false);
        emptyCell = new PluginsEmptyCell(context, getCurrentAccount());
        emptyCell.setOnStoreClick(() -> {
            if (!TextUtils.isEmpty(searchQuery) && !searchQuery.trim().isEmpty()) {
                openPluginStoreWithQuery(searchQuery.trim());
            } else {
                openPluginStore();
            }
        });
        listView = new UniversalRecyclerView(this, this::fillItems, this::onItemClick,
                this::onItemLongClick) {
            @Override
            protected boolean canHighlightChildAt(View child, float x, float y) {
                return !(child instanceof PluginCell)
                        && super.canHighlightChildAt(child, x, y);
            }
        };
        listView.setSections();
        listView.adapter.setApplyBackground(false);
        contentView.addView(listView,
                LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        SpannableStringBuilder storeText = new SpannableStringBuilder("C " + getString(R.string.PluginsStoreTitle));
        storeText.setSpan(new ColoredImageSpan(R.drawable.menu_shop), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        GlassSourceColor blurSource = new GlassSourceColor();
        blurSource.setColor(getThemedColor(Theme.key_windowBackgroundWhite));

        storeButton = new ProfileActivity.Button2(context);
        storeButton.setBackground(
                new BlurredBackgroundDrawableViewFactory(blurSource)
                        .create(storeButton, new BlurredBackgroundColorProviderThemed(resourceProvider, Theme.key_windowBackgroundWhite))
                        .setPadding(dp(8))
                        .setRadius(dp(22))
        );
        ScaleStateListAnimator.apply(storeButton, 0.02f, 1.2f);
        ButtonWithCounterView innerButton = new ButtonWithCounterView(context, resourceProvider);
        innerButton.setUseWrapContent(true);
        innerButton.setPadding(dp(16), 0, dp(16), 0);
        innerButton.setRoundRadius(19);
        innerButton.setText(storeText, false);
        innerButton.setStateListAnimator(null);
        storeButton.addView(innerButton,
                LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER));
        storeButton.setOnClickListener(v -> openPluginStore());
        contentView.addView(storeButton,
                LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, STORE_BUTTON_HEIGHT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        updateStoreButton(false);
        updateStoreButtonPosition();

        listView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING && getParentActivity() != null) {
                    AndroidUtilities.hideKeyboard(getParentActivity().getCurrentFocus());
                }
            }

            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy != 0) {
                    storeButtonScrollShown = dy < 0;
                }
                updateStoreButton(true);
            }
        });

        fragmentView = contentView;
        return fragmentView;
    }

    private void openPluginStore() {
        PluginStoreActivity store = new PluginStoreActivity();
        if (PluginStoreActivity.getCachedUpdatesCount() > 0) {
            store.setInitialFilter(PluginStoreActivity.FILTER_UPDATES);
        }
        presentFragment(store);
    }

    private void openPluginStoreWithQuery(String query) {
        PluginStoreActivity store = new PluginStoreActivity(query);
        presentFragment(store);
    }

    // ---------- список ----------

    private void refreshPlugins(boolean rescan) {
        PluginsController controller = PluginsController.getInstance();
        plugins.clear();
        plugins.addAll(controller.getPluginsSnapshot());
        final Set<String> pinnedIds = new HashSet<>();
        for (Plugin plugin : plugins) {
            if (controller.isPluginPinned(plugin.id)) {
                pinnedIds.add(plugin.id);
            }
        }
        final int sortMode = getSortMode();
        final java.util.Map<String, Long> modifiedMap = new java.util.HashMap<>();
        if (sortMode == SORT_BY_RECENT) {
            for (Plugin p : plugins) {
                long m = 0L;
                if (!TextUtils.isEmpty(p.path)) {
                    try {
                        m = new java.io.File(p.path).lastModified();
                    } catch (Throwable ignore) {
                    }
                }
                modifiedMap.put(p.id, m);
            }
        }
        plugins.sort((a, b) -> {
            boolean pinnedA = pinnedIds.contains(a.id);
            boolean pinnedB = pinnedIds.contains(b.id);
            if (pinnedA != pinnedB) {
                return pinnedA ? -1 : 1;
            }
            if (sortMode == SORT_BY_ENABLED && a.enabled != b.enabled) {
                return a.enabled ? -1 : 1;
            }
            if (sortMode == SORT_BY_RECENT) {
                long ma = modifiedMap.containsKey(a.id) ? modifiedMap.get(a.id) : 0L;
                long mb = modifiedMap.containsKey(b.id) ? modifiedMap.get(b.id) : 0L;
                if (ma != mb) {
                    return Long.compare(mb, ma);
                }
            }
            return String.CASE_INSENSITIVE_ORDER.compare(a.getDisplayName(), b.getDisplayName());
        });
        if (rescan && controller.isEngineEnabled()) {
            // Never block the UI thread on synchronized rescanPlugins(); refresh on completion.
            controller.rescanPlugins(() -> {
                if (fragmentView == null) {
                    return;
                }
                refreshPlugins(false);
                updateRows();
            });
        }
    }

    private org.telegram.ui.ActionBar.ActionBarMenuSubItem sortItemName;
    private org.telegram.ui.ActionBar.ActionBarMenuSubItem sortItemEnabled;
    private org.telegram.ui.ActionBar.ActionBarMenuSubItem sortItemRecent;

    private void addSortSubmenu(org.telegram.ui.ActionBar.ActionBarMenuItem menu) {
        final org.telegram.ui.Components.PopupSwipeBackLayout swipeBack = menu.getPopupLayout().getSwipeBack();
        final org.telegram.ui.ActionBar.ActionBarPopupWindow.ActionBarPopupWindowLayout sortLayout =
                new org.telegram.ui.ActionBar.ActionBarPopupWindow.ActionBarPopupWindowLayout(menu.getContext(), 0, getResourceProvider());
        sortLayout.setFitItems(true);
        org.telegram.ui.ActionBar.ActionBarMenuItem.addItem(sortLayout, R.drawable.msg_arrow_back, getString(R.string.Back), false, getResourceProvider())
                .setOnClickListener(view -> swipeBack.closeForeground());
        org.telegram.ui.ActionBar.ActionBarMenuItem.addColoredGap(sortLayout, getResourceProvider());
        sortItemName = addSortAction(menu, sortLayout, R.string.PluginsSortName, SORT_BY_NAME);
        sortItemEnabled = addSortAction(menu, sortLayout, R.string.PluginsSortEnabled, SORT_BY_ENABLED);
        sortItemRecent = addSortAction(menu, sortLayout, R.string.PluginsSortRecent, SORT_BY_RECENT);
        updateSortChecks();
        menu.addSwipeBackItem(R.drawable.msg_contacts_name, null, getString(R.string.PluginsSort), sortLayout);
    }

    private org.telegram.ui.ActionBar.ActionBarMenuSubItem addSortAction(
            org.telegram.ui.ActionBar.ActionBarMenuItem menu,
            org.telegram.ui.ActionBar.ActionBarPopupWindow.ActionBarPopupWindowLayout layout,
            int titleRes,
            int mode) {
        final org.telegram.ui.ActionBar.ActionBarMenuSubItem item =
                org.telegram.ui.ActionBar.ActionBarMenuItem.addItem(layout, 0, getString(titleRes), true, getResourceProvider());
        item.setOnClickListener(view -> {
            org.telegram.messenger.ApplicationLoader.applicationContext
                    .getSharedPreferences("exteraless_plugins_ui", Context.MODE_PRIVATE)
                    .edit().putInt("sort_mode", mode).apply();
            updateSortChecks();
            refreshPlugins(false);
            updateRows();
            menu.closeSubMenu();
        });
        return item;
    }

    private void updateSortChecks() {
        int current = getSortMode();
        if (sortItemName != null) sortItemName.setChecked(current == SORT_BY_NAME);
        if (sortItemEnabled != null) sortItemEnabled.setChecked(current == SORT_BY_ENABLED);
        if (sortItemRecent != null) sortItemRecent.setChecked(current == SORT_BY_RECENT);
    }

    private int getSortMode() {
        return org.telegram.messenger.ApplicationLoader.applicationContext
                .getSharedPreferences("exteraless_plugins_ui", Context.MODE_PRIVATE)
                .getInt("sort_mode", SORT_BY_NAME);
    }

    private void showSortDialog() {
        android.app.Activity activity = getParentActivity();
        if (activity == null) return;
        int current = getSortMode();
        CharSequence[] options = {
                getString(R.string.PluginsSortName),
                getString(R.string.PluginsSortEnabled),
                getString(R.string.PluginsSortRecent)
        };
        int[] icons = {
                current == SORT_BY_NAME ? R.drawable.msg_select : 0,
                current == SORT_BY_ENABLED ? R.drawable.msg_select : 0,
                current == SORT_BY_RECENT ? R.drawable.msg_select : 0
        };
        new org.telegram.ui.ActionBar.AlertDialog.Builder(activity)
                .setTitle(getString(R.string.PluginsSort))
                .setItems(options, icons, (d, which) -> {
                    org.telegram.messenger.ApplicationLoader.applicationContext
                            .getSharedPreferences("exteraless_plugins_ui", Context.MODE_PRIVATE)
                            .edit().putInt("sort_mode", which).apply();
                    refreshPlugins(false);
                    updateRows();
                })
                .show();
    }

    private List<Plugin> visiblePlugins() {
        if (TextUtils.isEmpty(searchQuery) || searchQuery.trim().isEmpty()) {
            return plugins;
        }
        String query = searchQuery.trim().toLowerCase(Locale.ROOT);
        List<Plugin> filtered = new ArrayList<>();
        for (Plugin plugin : plugins) {
            if (plugin.getDisplayName().toLowerCase(Locale.ROOT).contains(query)
                    || (plugin.id != null && plugin.id.toLowerCase(Locale.ROOT).contains(query))
                    || (plugin.author != null && plugin.author.toLowerCase(Locale.ROOT).contains(query))
                    || (plugin.description != null && plugin.description.toLowerCase(Locale.ROOT).contains(query))) {
                filtered.add(plugin);
            }
        }
        return filtered;
    }

    private void exportPlugins() {
        final android.app.Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
            final File file = app.exteraless.plugins.PluginsBackup.export();
            AndroidUtilities.runOnUIThread(() -> {
                if (file == null) {
                    BulletinFactory.of(this).createErrorBulletin(getString(R.string.PluginsNotFound)).show();
                    return;
                }
                tw.nekomimi.nekogram.utils.ShareUtil.shareFile(activity, file);
            });
        });
    }

    private void openImportPicker() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQUEST_CODE_IMPORT_PLUGINS);
        } catch (Exception e) {
            FileLog.e("PluginsActivity: no document picker", e);
        }
    }

    private void importPluginsFromUri(Uri uri) {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        File archive = new File(activity.getCacheDir(), "plugins_backup.zip");
        try (InputStream in = activity.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(archive)) {
            byte[] buffer = new byte[8192];
            int read;
            while (in != null && (read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
        } catch (Exception e) {
            FileLog.e("PluginsActivity: cannot read backup", e);
            BulletinFactory.of(this).createErrorBulletin(getString(R.string.PluginsImportInvalid)).show();
            return;
        }
        List<app.exteraless.plugins.PluginsBackup.Entry> entries = app.exteraless.plugins.PluginsBackup.read(archive);
        if (entries == null || entries.isEmpty()) {
            BulletinFactory.of(this).createErrorBulletin(getString(R.string.PluginsImportInvalid)).show();
            return;
        }
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < entries.size() && i < 12; i++) {
            names.append("\n• ").append(entries.get(i).name);
        }
        if (entries.size() > 12) {
            names.append("\n…");
        }
        showDialog(new AlertDialog.Builder(activity)
                .setTitle(getString(R.string.PluginsImportAll))
                .setMessage(LocaleController.formatString(R.string.PluginsImportConfirm, entries.size()) + "\n" + names)
                .setPositiveButton(getString(R.string.Import), (d, w) -> app.exteraless.plugins.PluginsBackup.importAll(archive, entries, (imported, total) -> {
                    archive.delete();
                    refreshPlugins(false);
                    updateRows();
                    BulletinFactory.of(this).createSimpleBulletin(imported > 0 ? R.raw.contact_check : R.raw.error,
                            LocaleController.formatString(R.string.PluginsImportDone, imported, total)).show();
                }))
                .setNegativeButton(getString(R.string.Cancel), null)
                .create());
    }

    private void exportPluginLogs() {
        final android.app.Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
            final File file = app.exteraless.plugins.PluginLog.export();
            AndroidUtilities.runOnUIThread(() -> {
                if (file == null) {
                    BulletinFactory.of(this).createErrorBulletin(getString(R.string.ErrorOccurred)).show();
                    return;
                }
                tw.nekomimi.nekogram.utils.ShareUtil.shareFile(activity, file);
            });
        });
    }

    private void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        PluginsController controller = PluginsController.getInstance();
        boolean engineEnabled = controller.isEngineEnabled();

        items.add(PluginUiItem.engineToggle(ID_ENGINE_TOGGLE,
                getString(R.string.EnablePluginsEngine), engineEnabled));
        if (!engineEnabled) {
            return;
        }
        if (app.exteraless.plugins.PluginsController.getInstance(currentAccount).isSafeMode()) {
            PluginsWatchdog wd = app.exteraless.plugins.PluginsController.getInstance(currentAccount).getWatchdog();
            String culprit = wd != null ? wd.getSuspectedCulprit() : null;
            String bannerSub = !TextUtils.isEmpty(culprit)
                    ? LocaleController.formatString(
                            R.string.PluginsSafeModeCulprit,
                            wd.getDisplayName(culprit),
                            culprit)
                    : getString(R.string.PluginsSafeModeBannerSub);
            items.add(UItem.asButtonWithSubtext(ID_SAFE_MODE_BANNER, R.drawable.msg_info,
                    getString(R.string.PluginsSafeMode),
                    bannerSub, 64, 60).red());
        }
        items.add(UItem.asSpace(dp(8)));

        List<Plugin> visible = visiblePlugins();
        if (visible.isEmpty()) {
            boolean isSearching = !TextUtils.isEmpty(searchQuery) && !searchQuery.trim().isEmpty();
            CharSequence title = isSearching ? null : getString(R.string.PluginsEmptyTitle);
            CharSequence hint = isSearching
                    ? getString(R.string.PluginsNotFound)
                    : getString(R.string.PluginsEmptySubtitle);
            if (isSearching) {
                String trimmed = searchQuery.trim();
                String shortQ = trimmed.length() > 24 ? trimmed.substring(0, 24) + "…" : trimmed;
                emptyCell.setStoreButtonText("Искать «" + shortQ + "» в магазине");
            } else {
                emptyCell.setStoreButtonText(getString(R.string.PluginsEmptyOpenStore));
            }
            emptyCell.setState(engineEnabled, title, hint, true, listView != null);
            items.add(PluginUiItem.fullscreen(emptyCell, dp(74), true));
            return;
        }
        for (Plugin plugin : visible) {
            items.add(PluginCell.Factory.asPlugin(plugin, new PluginRowDelegate(plugin)));
        }
        items.add(UItem.asSpace(dp(searching ? 4 : STORE_BUTTON_HEIGHT - 8)));
    }


    // ---------- действия карточки ----------

    /**
     * Кнопки под описанием плагина. Раньше всё это жило в меню по долгому
     * нажатию: пункт, о существовании которого нельзя догадаться.
     */
    private final class PluginRowDelegate implements PluginCellDelegate, PluginPermissionsDelegate, PluginSettingsLinkDelegate {

        private final Plugin plugin;

        PluginRowDelegate(Plugin plugin) {
            this.plugin = plugin;
        }

        @Override
        public void togglePlugin(View view) {
            PluginsActivity.this.togglePlugin(plugin);
        }

        @Override
        public void sharePlugin() {
            PluginsActivity.this.sharePlugin(plugin);
        }

        @Override
        public void pinPlugin(View view) {
            PluginsController controller = PluginsController.getInstance();
            boolean pinned = !controller.isPluginPinned(plugin.id);
            controller.setPluginPinned(plugin.id, pinned);
            refreshPlugins(false);
            updateRows();
            if (getContext() != null) {
                org.telegram.ui.Components.BulletinFactory.of(PluginsActivity.this)
                        .createSimpleBulletin(pinned ? R.raw.ic_pin : R.raw.ic_unpin,
                                getString(pinned ? R.string.PluginsPinned : R.string.PluginsUnpinned))
                        .show();
            }
        }

        @Override
        public void openPluginSettings() {
            PythonPluginsEngine.getInstance().openPluginSettings(plugin, PluginsActivity.this);
        }

        @Override
        public void copyPluginSettingsLink() {
            AndroidUtilities.addToClipboard(PluginsController.settingsLink(plugin.id, null));
            if (AndroidUtilities.shouldShowClipboardToast()) {
                org.telegram.ui.Components.BulletinFactory.of(PluginsActivity.this).createCopyLinkBulletin().show();
            }
        }

        @Override
        public void openPluginPermissions() {
            presentFragment(new PluginPermissionsActivity(plugin.id));
        }

        @Override
        public void deletePlugin() {
            showDeleteDialog(plugin);
        }

        @Override
        public void openInExternalApp() {
        }

        @Override
        public boolean canOpenInExternalApp() {
            return false;
        }
    }

    /**
     * Отдать файл плагина наружу.
     *
     * Копируем в кэш, а не отдаём из filesDir/plugins: FileProvider наружу
     * этот каталог не публикует, а расширять ему видимость ради «поделиться»
     * значит открыть чужим приложениям всю папку плагинов.
     */
    private void sharePlugin(Plugin plugin) {
        Activity activity = getParentActivity();
        if (activity == null || plugin == null || plugin.path == null) {
            return;
        }
        int format = PluginsController.getInstance().getPluginExportFormat();
        if (format == app.exteraless.plugins.PluginsConstants.EXPORT_FORMAT_ASK) {
            AlertDialog.Builder builder = new AlertDialog.Builder(activity);
            builder.setTitle(getString(R.string.PluginsExportFormat));
            CharSequence[] formats = new CharSequence[]{
                    getString(R.string.PluginsExportFormatPlugin),
                    getString(R.string.PluginsExportFormatPy)
            };
            builder.setItems(formats, (dialog, which) -> {
                doSharePlugin(plugin, which == 0 ? app.exteraless.plugins.PluginsConstants.EXPORT_FORMAT_PLUGIN : app.exteraless.plugins.PluginsConstants.EXPORT_FORMAT_PY);
            });
            showDialog(builder.create());
        } else {
            doSharePlugin(plugin, format);
        }
    }

    private void doSharePlugin(Plugin plugin, int exportFormat) {
        Activity activity = getParentActivity();
        if (activity == null || plugin == null || plugin.path == null) {
            return;
        }
        try {
            File source = new File(plugin.path);
            if (!source.exists()) {
                return;
            }
            File dir = new File(activity.getCacheDir(), "share");
            dir.mkdirs();
            String nameLower = source.getName().toLowerCase(Locale.ROOT);
            String ext;
            if (nameLower.endsWith(".elyx")) {
                ext = ".elyx";
            } else if (nameLower.endsWith(".eaf")) {
                ext = ".eaf";
            } else {
                ext = (exportFormat == app.exteraless.plugins.PluginsConstants.EXPORT_FORMAT_PY)
                        ? app.exteraless.plugins.PluginsConstants.PLUGIN_EXT_PY
                        : app.exteraless.plugins.PluginsConstants.PLUGIN_EXT;
            }
            File copy = new File(dir, plugin.id + ext);
            try (InputStream in = new java.io.FileInputStream(source);
                 FileOutputStream out = new FileOutputStream(copy)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) > 0) {
                    out.write(buffer, 0, read);
                }
            }
            Uri uri = androidx.core.content.FileProvider.getUriForFile(activity,
                    org.telegram.messenger.ApplicationLoader.getApplicationId() + ".provider", copy);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(Intent.createChooser(intent,
                    getString(R.string.PluginsShare)));
        } catch (Exception e) {
            FileLog.e("PluginsActivity: cannot share plugin", e);
        }
    }

    /**
     * Включить или выключить плагин.
     *
     * setPluginEnabled возвращает «получилось ли», а не новое состояние,
     * поэтому спрашиваем сам плагин: при неудачной загрузке он останется
     * выключенным, и тумблер должен показать именно это.
     */
    private void togglePlugin(Plugin plugin) {
        PluginsController controller = PluginsController.getInstance();
        if (!controller.isEngineEnabled()) {
            return;
        }
        controller.setPluginEnabled(plugin.id, !plugin.enabled, failedId -> {
            Plugin updated = controller.getPlugin(plugin.id);
            updateRows();
            if (failedId != null && updated != null && updated.loadError != null && getParentActivity() != null) {
                showPluginInfo(updated);
            }
        });
    }

    private void updateRows() {
        if (listView != null) {
            listView.adapter.update(true);
        }
        updateStoreButton(true);
    }

    private boolean hasStoreButton() {
        return PluginsController.getInstance().isEngineEnabled() && !searching && !plugins.isEmpty();
    }

    private void updateStoreButton(boolean animated) {
        boolean canScrollDown = listView != null && listView.canScrollVertically(1);
        storeButtonVisibility.setValue(hasStoreButton() && (storeButtonScrollShown || !canScrollDown), animated);
    }

    private void updateStoreButtonPosition() {
        if (storeButton == null) {
            return;
        }
        float factor = storeButtonVisibility.getFloatValue();
        storeButton.setTranslationY(-storeButtonInset + dp(STORE_BUTTON_HEIGHT) * (1f - factor));
        storeButton.setAlpha(factor);
        storeButton.setVisibility(factor > 0f ? View.VISIBLE : View.INVISIBLE);
    }

    // ---------- клики ----------

    private void onItemClick(UItem item, View view, int position, float x, float y) {
        PluginsController controller = PluginsController.getInstance();
        if (item.id == ID_ENGINE_TOGGLE) {
            boolean enabling = !controller.isEngineEnabled();
            controller.setEngineEnabled(enabling);
            updateRows();
            if (enabling) {
                // Python поднимается асинхронно (около 240 мс на Pixel 7), а
                // rescanPlugins до его старта выходит рано. Сканируем на фоновом
                // потоке движка до возврата на UI-поток.
                PythonPluginsEngine.getInstance().ensureStarted(
                        org.telegram.messenger.ApplicationLoader.applicationContext,
                        ok -> {
                            if (ok) {
                                controller.rescanPlugins();
                            }
                            AndroidUtilities.runOnUIThread(() -> {
                                if (getParentActivity() != null && fragmentView != null) {
                                    refreshPlugins(false);
                                    updateRows();
                                }
                            });
                        });
            }
            return;
        }
        if (item.id == ID_SAFE_MODE_BANNER) {
            if (getParentActivity() != null) {
                new SafeModeBottomSheet(this).show();
            }
            return;
        }
        // По карточке кликов не ждём: у неё свои кнопки и свой тумблер.
        // Когда здесь стояло переключение, один тап по тумблеру доходил и до
        // него, и до строки списка — плагин включался и тут же выключался
        // обратно, а в prefs оставалось false при уже загруженном модуле.
    }

    private boolean onItemLongClick(UItem item, View view, int position, float x, float y) {
        Plugin plugin = pluginOf(item);
        if (plugin == null) {
            return false;
        }
        showPluginMenu(plugin);
        return true;
    }

    private Plugin pluginOf(UItem item) {
        if (!(item.object instanceof Plugin)) {
            return null;
        }
        return PluginsController.getInstance().getPlugin(((Plugin) item.object).id);
    }

    // ---------- диалоги ----------

    private void showPluginInfo(Plugin plugin) {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        SpannableStringBuilder message = new SpannableStringBuilder();
        if (!TextUtils.isEmpty(plugin.description)) {
            message.append(com.exteragram.messenger.utils.text.LocaleUtils
                    .fullyFormatText(plugin.description)).append("\n\n");
        }
        message.append(plugin.getSubtitle());
        if (plugin.requirements != null && !plugin.requirements.isEmpty()) {
            message.append('\n').append(getString(R.string.PluginsInfoRequirements))
                    .append(": ").append(TextUtils.join(", ", plugin.requirements));
        }
        if (plugin.loadError != null) {
            message.append('\n').append(plugin.loadError);
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(activity)
                .setTitle(plugin.getDisplayName())
                .setMessage(message)
                .setPositiveButton(getString(R.string.OK), null);
        // Разбираться с падением будет автор плагина в другом чате — отдаём
        // ему traceback целиком, а на экране оставляем короткую строку.
        final String report = plugin.loadDebug != null ? plugin.loadDebug : plugin.loadError;
        if (report != null && !report.isEmpty()) {
            builder.setNeutralButton(getString(R.string.PluginsInstallCopyReport),
                    (dialog, which) -> {
                        AndroidUtilities.addToClipboard(report);
                        BulletinFactory.of(this).createCopyBulletin(
                                getString(R.string.TextCopied)).show();
                    });
        }
        showDialog(builder.create());
    }

    private void showPluginMenu(Plugin plugin) {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        PluginsController controller = PluginsController.getInstance();
        ArrayList<CharSequence> labels = new ArrayList<>();
        ArrayList<Integer> actions = new ArrayList<>();
        if (plugin.hasSettings && plugin.loaded) {
            labels.add(getString(R.string.PluginsMenuOpenSettings));
            actions.add(0);
        }
        if (controller.isDeveloperMode()) {
            labels.add(getString(R.string.PluginsMenuReload));
            actions.add(1);
        }
        // Разрешения — рядом с настройками плагина: это второе, что о плагине
        // хотят узнать после того, что он умеет настраивать.
        labels.add(getString(R.string.PluginPermissions));
        actions.add(4);
        labels.add(getString(R.string.PluginsMenuInfo));
        actions.add(5);
        labels.add(getString(R.string.PluginsMenuCopyId));
        actions.add(2);
        labels.add(getString(R.string.PluginsMenuDelete));
        actions.add(3);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle(plugin.getDisplayName());
        builder.setItems(labels.toArray(new CharSequence[0]), (dialog, which) -> {
            int action = actions.get(which);
            if (action == 0) {
                PythonPluginsEngine.getInstance().openPluginSettings(plugin, this);
            } else if (action == 1) {
                controller.reloadPlugin(plugin.id, () -> {
                    refreshPlugins(false);
                    updateRows();
                });
            } else if (action == 2) {
                AndroidUtilities.addToClipboard(plugin.id);
            } else if (action == 3) {
                showDeleteDialog(plugin);
            } else if (action == 4) {
                presentFragment(new PluginPermissionsActivity(plugin.id));
            } else if (action == 5) {
                showPluginInfo(plugin);
            }
        });
        showDialog(builder.create());
    }

    private void showDeleteDialog(Plugin plugin) {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(activity);
        builder.setTitle(getString(R.string.PluginsMenuDelete));
        builder.setMessage(LocaleController.formatString(R.string.PluginsDeleteConfirm,
                plugin.getDisplayName()));
        builder.setPositiveButton(getString(R.string.Delete), (dialog, which) -> {
            PluginsController.getInstance().uninstallPlugin(plugin.id);
            refreshPlugins(false);
            updateRows();
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        AlertDialog dialog = builder.create();
        showDialog(dialog);
        View button = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (button instanceof android.widget.TextView) {
            ((android.widget.TextView) button).setTextColor(Theme.getColor(Theme.key_text_RedBold));
        }
    }

    // ---------- установка из файла ----------

    /** Зовётся и отсюда, и с экрана движка: пункт «Установить из файла» живёт там. */
    static void openPluginPicker(BaseFragment fragment) {
        Activity activity = fragment.getParentActivity();
        if (activity == null) {
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            fragment.startActivityForResult(intent, REQUEST_CODE_PICK_PLUGIN);
        } catch (Exception e) {
            FileLog.e("PluginsActivity: no document picker", e);
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQUEST_CODE_IMPORT_PLUGINS) {
            if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
                importPluginsFromUri(data.getData());
            }
            return;
        }
        if (requestCode != REQUEST_CODE_PICK_PLUGIN || resultCode != Activity.RESULT_OK
                || data == null || data.getData() == null) {
            return;
        }
        installFromUri(data.getData());
    }

    /** content:// из системного пикера копируем в кэш — движку нужен обычный читаемый файл. */
    private void installFromUri(Uri uri) {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        // Расширение обязано пережить копирование: движок по нему отличает
        // .elyx/.eaf (ZIP-архивы) от обычного .py-модуля.
        String name = resolveFileName(activity, uri);
        if (name != null && (name.toLowerCase(Locale.ROOT).endsWith(app.exteraless.plugins.PluginsConstants.PLUGIN_EXT_BACKUP)
                || name.toLowerCase(Locale.ROOT).endsWith(".zip"))) {
            app.exteraless.plugins.PluginsBackupHelper.restoreBackup(this, uri, () -> {
                refreshPlugins(true);
                updateRows();
            });
            return;
        }
        String ext = ".py";
        for (String candidate : new String[]{".elyx", ".eaf", ".plugin", ".py"}) {
            if (name != null && name.toLowerCase(Locale.ROOT).endsWith(candidate)) {
                ext = candidate;
                break;
            }
        }
        File tmp = new File(activity.getCacheDir(), "plugin_upload" + ext);
        boolean copied = false;
        try (InputStream in = activity.getContentResolver().openInputStream(uri);
             FileOutputStream out = new FileOutputStream(tmp)) {
            byte[] buffer = new byte[8192];
            int read;
            while (in != null && (read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            copied = true;
        } catch (Exception e) {
            FileLog.e("PluginsActivity: cannot read picked file", e);
        }
        if (!copied) {
            showDialog(new AlertDialog.Builder(activity)
                    .setTitle(getString(R.string.PluginsInstallError))
                    .setMessage(getString(R.string.PluginsInstallReadError))
                    .setPositiveButton(getString(R.string.OK), null)
                    .create());
            return;
        }
        // Через диалог согласия, а не installPlugin напрямую: иначе выбор файла
        // на этом экране выдавал бы плагину все объявленные разрешения молча,
        // в обход единственного места, где пользователь их видит.
        final File fileToInstall = (PluginsController.getInstance().isBetaImportPyEnabled() && ext.equals(".py"))
                ? app.exteraless.plugins.PluginAutoConverter.autoConvertIfNeeded(tmp)
                : tmp;
        PluginsController.getInstance().showInstallDialog(this, fileToInstall.getAbsolutePath(), false);
    }

    /** Имя файла за content://-ссылкой; нужно только ради расширения. */
    private static String resolveFileName(Activity activity, Uri uri) {
        try (android.database.Cursor cursor = activity.getContentResolver()
                .query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (index >= 0) {
                    return cursor.getString(index);
                }
            }
        } catch (Exception e) {
            FileLog.e("PluginsActivity: cannot resolve file name", e);
        }
        return uri.getLastPathSegment();
    }

    @Override
    public void onPause() {
        super.onPause();
        clearNewBadges();
    }

    private void clearNewBadges() {
        for (Plugin plugin : plugins) {
            if (PluginsController.isPluginNew(plugin.id)) {
                PluginsController.setPluginNew(plugin.id, false);
            }
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (app.exteraless.plugins.PluginsController.getInstance(currentAccount).isSafeMode()) {
            PluginsWatchdog wd = app.exteraless.plugins.PluginsController.getInstance(currentAccount).getWatchdog();
            if (wd != null && wd.consumeSafeModePrompt() && getParentActivity() != null) {
                AndroidUtilities.runOnUIThread(() -> {
                    if (getParentActivity() != null && app.exteraless.plugins.PluginsController.getInstance(currentAccount).isSafeMode()) {
                        new SafeModeBottomSheet(this).show();
                    }
                });
            }
        }
        // Однократное уведомление о плагине, отключённом watchdog'ом после падений.
        PluginsWatchdog watchdog = PluginsController.getInstance().getWatchdog();
        if (watchdog != null && getParentActivity() != null && watchdog.consumeAutoSafeMode()) {
            showDialog(new AlertDialog.Builder(getParentActivity())
                    .setTitle(getString(R.string.PluginsSafeMode))
                    .setMessage(getString(R.string.PluginsAutoSafeMode))
                    .setPositiveButton(getString(R.string.OK), null)
                    .create());
        }
        String crashed = watchdog != null ? watchdog.consumeCrashedPlugin() : null;
        if (crashed != null && getParentActivity() != null) {
            showDialog(new AlertDialog.Builder(getParentActivity())
                    .setTitle(getString(R.string.PluginsCrashedTitle))
                    .setMessage(LocaleController.formatString(R.string.PluginsCrashedMessage, crashed))
                    .setPositiveButton(getString(R.string.OK), null)
                    .create());
        }
        refreshPlugins(false);
        updateRows();
        if (PluginsController.getInstance().isEngineEnabled()) {
            PluginsController.getInstance().rescanPlugins(() -> {
                if (fragmentView == null) {
                    return;
                }
                refreshPlugins(false);
                updateRows();
            });
        }
    }

    @Override
    protected RecyclerListView getListViewForSimpleGlass() {
        return listView;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    public void onInsets(int left, int top, int right, int bottom) {
        storeButtonInset = bottom;
        updateStoreButtonPosition();
        if (listView != null) {
            BaseFragmentSimpleGlass.setListViewParams(listView, top, bottom, ActionBar.getCurrentActionBarHeight(), 0);
            listView.setClipToPadding(false);
        }
    }
}

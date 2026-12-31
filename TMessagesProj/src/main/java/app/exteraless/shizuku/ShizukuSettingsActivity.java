package app.exteraless.shizuku;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.pm.PackageManager;
import android.view.View;

import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Components.BulletinFactory;

import rikka.shizuku.Shizuku;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;

public class ShizukuSettingsActivity extends BaseNekoSettingsActivity implements ShizukuController.Listener {

    private int statusHeaderRow = -1;
    private int statusRow = -1;
    private int rootToggleRow = -1;
    private int shizukuToggleRow = -1;
    private int actionRow = -1;
    private int rootActionRow = -1;
    private int statusDividerRow = -1;

    private int featuresHeaderRow = -1;
    private int silentUpdatesRow = -1;
    private int silentApkRow = -1;
    private int unrestrictedBgRow = -1;
    private int notificationBoostRow = -1;
    private int silentPluginsRow = -1;
    private int featuresDividerRow = -1;

    private int systemHeaderRow = -1;
    private int trimCachesRow = -1;
    private int optimizeDexRow = -1;
    private int systemDividerRow = -1;
    private int infoRow = -1;

    private final ShizukuController shizuku = ShizukuController.getInstance();
    private final ShizukuConfig config = ShizukuConfig.getInstance();

    private boolean isUiActive() {
        android.app.Activity activity = getParentActivity();
        return !isFinished && fragmentView != null && activity != null
                && !activity.isFinishing() && !activity.isDestroyed();
    }

    private final Shizuku.OnRequestPermissionResultListener permissionListener = (requestCode, grantResult) -> {
        AndroidUtilities.runOnUIThread(() -> {
            if (!isUiActive()) {
                return;
            }
            if (grantResult == PackageManager.PERMISSION_GRANTED) {
                shizuku.setUnrestrictedBackground();
                BulletinFactory.of(this).createSimpleBulletin(R.raw.done, getString(R.string.ShizukuOptimizationsApplied)).show();
            }
            updateRows();
            if (listAdapter != null) {
                listAdapter.notifyDataSetChanged();
            }
        });
    };

    @Override
    public boolean onFragmentCreate() {
        try {
            Shizuku.addRequestPermissionResultListener(permissionListener);
            shizuku.addListener(this);
        } catch (Throwable t) {
            FileLog.e(t);
        }
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        super.onFragmentDestroy();
        try {
            Shizuku.removeRequestPermissionResultListener(permissionListener);
            shizuku.removeListener(this);
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    @Override
    public void onShizukuStateChanged() {
        AndroidUtilities.runOnUIThread(() -> {
            updateRows();
            if (listAdapter != null) {
                listAdapter.notifyDataSetChanged();
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (config.isRootEnabled()) {
            shizuku.refreshRootAsync(null);
        }
        updateRows();
        if (listAdapter != null) {
            listAdapter.notifyDataSetChanged();
        }
    }

    @Override
    protected String getKey() {
        return "shizuku_settings";
    }

    @Override
    protected void updateRows() {
        super.updateRows();

        statusHeaderRow = addRow("statusHeader");
        statusRow = addRow("status");
        rootToggleRow = addRow("rootToggle");
        shizukuToggleRow = addRow("shizukuToggle");
        actionRow = (shizuku.isShizukuAppInstalled() || (!shizuku.hasRootPermission() && config.isShizukuEnabled()))
                ? addRow("action") : -1;
        rootActionRow = config.isRootEnabled() ? addRow("rootAction") : -1;
        statusDividerRow = addRow();

        featuresHeaderRow = addRow("featuresHeader");
        silentUpdatesRow = addRow("silentUpdates");
        silentApkRow = addRow("silentApk");
        unrestrictedBgRow = addRow("unrestrictedBg");
        notificationBoostRow = addRow("notificationBoost");
        silentPluginsRow = addRow("silentPlugins");
        featuresDividerRow = addRow();

        systemHeaderRow = addRow("systemHeader");
        trimCachesRow = addRow("trimCaches");
        optimizeDexRow = addRow("optimizeDex");
        systemDividerRow = addRow();
        infoRow = addRow("info");
    }

    @Override
    protected String getActionBarTitle() {
        return isRussianLocale() ? "Shizuku и Root" : "Shizuku & Root";
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position == rootToggleRow) {
            boolean next = !config.isRootEnabled();
            config.setRootEnabled(next);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(next);
            }
            if (next) {
                shizuku.refreshRootAsync(null);
            }
            shizuku.notifyStateChanged();
            updateRows();
            if (listAdapter != null) {
                listAdapter.notifyDataSetChanged();
            }
        } else if (position == shizukuToggleRow) {
            boolean next = !config.isShizukuEnabled();
            config.setShizukuEnabled(next);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(next);
            }
            shizuku.notifyStateChanged();
            updateRows();
            if (listAdapter != null) {
                listAdapter.notifyDataSetChanged();
            }
        } else if (position == actionRow) {
            if (!shizuku.isShizukuAvailable()) {
                shizuku.openShizukuApp(getParentActivity());
            } else if (!shizuku.hasShizukuPermission()) {
                shizuku.requestPermission(ShizukuController.REQUEST_CODE_SHIZUKU);
            } else {
                shizuku.openShizukuApp(getParentActivity());
            }
        } else if (position == rootActionRow) {
            shizuku.requestRootPermission(granted -> {
                boolean ru = isRussianLocale();
                if (granted) {
                    String mgr = shizuku.getRootManagerName();
                    Utilities.globalQueue.postRunnable(() -> {
                        shizuku.setUnrestrictedBackground();
                        AndroidUtilities.runOnUIThread(() -> {
                            if (isUiActive()) {
                                BulletinFactory.of(this).createSimpleBulletin(R.raw.done,
                                        ru ? (mgr + ": доступ получен, оптимизации применены") : (mgr + ": access granted, optimizations applied")).show();
                            }
                        });
                    });
                } else {
                    AndroidUtilities.runOnUIThread(() -> {
                        if (isUiActive()) {
                            BulletinFactory.of(this).createErrorBulletin(
                                    ru ? "Root-доступ не предоставлен (Magisk / KernelSU / SukiSU / APatch)" : "Root access not granted (Magisk / KernelSU / SukiSU / APatch)").show();
                        }
                    });
                }
                AndroidUtilities.runOnUIThread(() -> {
                    if (!isUiActive()) {
                        return;
                    }
                    updateRows();
                    if (listAdapter != null) {
                        listAdapter.notifyDataSetChanged();
                    }
                });
            });
        } else if (position == silentUpdatesRow) {
            boolean next = !config.isSilentUpdatesEnabled();
            config.setSilentUpdatesEnabled(next);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(next);
            }
        } else if (position == silentApkRow) {
            boolean next = !config.isSilentApkEnabled();
            config.setSilentApkEnabled(next);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(next);
            }
        } else if (position == unrestrictedBgRow) {
            boolean next = !config.isUnrestrictedBackgroundEnabled();
            config.setUnrestrictedBackgroundEnabled(next);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(next);
            }
            if (next && shizuku.hasPermission()) {
                Utilities.globalQueue.postRunnable(() -> {
                    shizuku.setUnrestrictedBackground();
                    AndroidUtilities.runOnUIThread(() -> {
                        if (isUiActive()) {
                            BulletinFactory.of(this).createSimpleBulletin(R.raw.done, getString(R.string.ShizukuOptimizationsApplied)).show();
                        }
                    });
                });
            }
        } else if (position == notificationBoostRow) {
            boolean next = !config.isNotificationBoostEnabled();
            config.setNotificationBoostEnabled(next);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(next);
            }
            if (next && shizuku.hasPermission()) {
                Utilities.globalQueue.postRunnable(() -> {
                    shizuku.boostNotificationPerformance();
                    AndroidUtilities.runOnUIThread(() -> {
                        if (isUiActive()) {
                            BulletinFactory.of(this).createSimpleBulletin(R.raw.done, getString(R.string.OEGeneralShizukuNotificationBoostApplied)).show();
                        }
                    });
                });
            }
        } else if (position == silentPluginsRow) {
            boolean next = !config.isSilentPluginUpdatesEnabled();
            config.setSilentPluginUpdatesEnabled(next);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(next);
            }
        } else if (position == trimCachesRow) {
            if (!shizuku.hasPermission()) {
                shizuku.requestPermission(ShizukuController.REQUEST_CODE_SHIZUKU);
                return;
            }
            Utilities.globalQueue.postRunnable(() -> {
                shizuku.trimCaches();
                AndroidUtilities.runOnUIThread(() -> {
                    if (isUiActive()) {
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.done, getString(R.string.ShizukuTrimCachesDone)).show();
                    }
                });
            });
        } else if (position == optimizeDexRow) {
            if (!shizuku.hasPermission()) {
                shizuku.requestPermission(ShizukuController.REQUEST_CODE_SHIZUKU);
                return;
            }
            Utilities.globalQueue.postRunnable(() -> {
                shizuku.optimizeDex();
                AndroidUtilities.runOnUIThread(() -> {
                    if (isUiActive()) {
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.done, getString(R.string.ShizukuOptimizationsApplied)).show();
                    }
                });
            });
        }
    }

    private class ListAdapter extends BaseListAdapter {

        public ListAdapter(Context context) {
            super(context);
        }

        @Override
        public int getItemViewType(int position) {
            if (position == statusHeaderRow || position == featuresHeaderRow || position == systemHeaderRow) {
                return TYPE_HEADER;
            } else if (position == rootToggleRow || position == shizukuToggleRow
                    || position == silentUpdatesRow || position == silentApkRow
                    || position == unrestrictedBgRow || position == notificationBoostRow
                    || position == silentPluginsRow) {
                return TYPE_CHECK;
            } else if (position == statusRow || position == actionRow || position == rootActionRow || position == trimCachesRow || position == optimizeDexRow) {
                return TYPE_TEXT;
            } else if (position == infoRow) {
                return TYPE_INFO_PRIVACY;
            } else if (position == statusDividerRow || position == featuresDividerRow || position == systemDividerRow) {
                return TYPE_SHADOW;
            }
            return TYPE_TEXT;
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position, boolean partial) {
            boolean ru = isRussianLocale();
            switch (holder.getItemViewType()) {
                case TYPE_HEADER: {
                    HeaderCell cell = (HeaderCell) holder.itemView;
                    if (position == statusHeaderRow) {
                        cell.setText(getString(R.string.ShizukuStatusHeader));
                    } else if (position == featuresHeaderRow) {
                        cell.setText(getString(R.string.Features));
                    } else if (position == systemHeaderRow) {
                        cell.setText(getString(R.string.ShizukuMaintenanceHeader));
                    }
                    break;
                }
                case TYPE_TEXT: {
                    TextCell cell = (TextCell) holder.itemView;
                    if (position == statusRow) {
                        boolean hasShizuku = shizuku.hasShizukuPermission();
                        boolean hasRoot = shizuku.hasRootPermission();
                        String mgr = shizuku.getRootManagerName();
                        String statusText;
                        if (hasShizuku && hasRoot) {
                            statusText = mgr + " + Shizuku";
                        } else if (hasRoot) {
                            statusText = mgr;
                        } else if (hasShizuku) {
                            statusText = "Shizuku";
                        } else if (shizuku.isShizukuAvailable()) {
                            statusText = getString(R.string.ShizukuStatusPermissionRequired);
                        } else if (!config.isRootEnabled() && !config.isShizukuEnabled()) {
                            statusText = ru ? "Отключено" : "Disabled";
                        } else {
                            statusText = getString(R.string.ShizukuStatusDisconnected);
                        }
                        cell.setTextAndValueAndIcon(ru ? "Статус" : "Status", statusText, shizuku.getStatusIconRes(), true);
                    } else if (position == actionRow) {
                        boolean hasDivider = rootActionRow != -1;
                        if (!shizuku.isShizukuAvailable()) {
                            cell.setTextAndIcon(getString(R.string.ShizukuOpenApp), R.drawable.ic_root_shizuku, hasDivider);
                        } else if (!shizuku.hasShizukuPermission()) {
                            cell.setTextAndIcon(getString(R.string.ShizukuRequestPermission), R.drawable.ic_root_shizuku, hasDivider);
                        } else {
                            cell.setTextAndIcon(getString(R.string.ShizukuOpenApp), R.drawable.ic_root_shizuku, hasDivider);
                        }
                    } else if (position == rootActionRow) {
                        boolean hasRoot = shizuku.hasRootPermission();
                        String title = hasRoot
                                ? (ru ? "Перепроверить Root-доступ" : "Re-check Root access")
                                : (ru ? "Запросить Root-доступ" : "Request Root access");
                        String val = hasRoot ? shizuku.getRootManagerName() : (shizuku.isRootBinaryPresent() ? (ru ? "Доступен" : "Available") : "");
                        int rootIcon = shizuku.getRootManagerIconRes();
                        if (val.isEmpty()) {
                            cell.setTextAndIcon(title, rootIcon, false);
                        } else {
                            cell.setTextAndValueAndIcon(title, val, rootIcon, false);
                        }
                    } else if (position == trimCachesRow) {
                        cell.setTextAndIcon(getString(R.string.ShizukuTrimCaches), R.drawable.msg_delete, true);
                    } else if (position == optimizeDexRow) {
                        cell.setTextAndIcon(getString(R.string.Speed), R.drawable.msg_speed, false);
                    }
                    break;
                }
                case TYPE_CHECK: {
                    TextCheckCell cell = (TextCheckCell) holder.itemView;
                    if (position == rootToggleRow) {
                        cell.setTextAndCheck(ru ? "Использовать Root" : "Use Root", config.isRootEnabled(), true);
                    } else if (position == shizukuToggleRow) {
                        boolean hasDivider = actionRow != -1 || rootActionRow != -1;
                        cell.setTextAndCheck(ru ? "Использовать Shizuku" : "Use Shizuku", config.isShizukuEnabled(), hasDivider);
                    } else if (position == silentUpdatesRow) {
                        cell.setTextAndCheck(getString(R.string.ShizukuSilentUpdates), config.isSilentUpdatesEnabled(), true);
                    } else if (position == silentApkRow) {
                        cell.setTextAndCheck(getString(R.string.ShizukuSilentApk), config.isSilentApkEnabled(), true);
                    } else if (position == unrestrictedBgRow) {
                        cell.setTextAndCheck(getString(R.string.ShizukuUnrestrictedBackground), config.isUnrestrictedBackgroundEnabled(), true);
                    } else if (position == notificationBoostRow) {
                        cell.setTextAndCheck(ru ? "Ускорение пушей" : "Push boost", config.isNotificationBoostEnabled(), true);
                    } else if (position == silentPluginsRow) {
                        cell.setTextAndCheck(getString(R.string.ShizukuSilentPlugins), config.isSilentPluginUpdatesEnabled(), false);
                    }
                    break;
                }
                case TYPE_INFO_PRIVACY: {
                    TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;
                    if (position == infoRow) {
                        String rootNote = ru
                                ? "Поддерживаются Magisk, Kitsune Mask, KernelSU, KernelSU Next, SukiSU Ultra, APatch и Shizuku. Разрешён только строгий список команд обслуживания; OTA-обновления проверяются по пакету и подписи сертификата."
                                : "Supports Magisk, Kitsune Mask, KernelSU, KernelSU Next, SukiSU Ultra, APatch, and Shizuku. Only a strict allowlist of maintenance commands is permitted; OTA updates verify package name and signing certificate.";
                        cell.setText(getString(R.string.ShizukuSilentUpdatesDesc) + "\n\n" + getString(R.string.ShizukuUnrestrictedBackgroundDesc) + "\n\n" + rootNote);
                    }
                    break;
                }
            }
        }
    }

    private static boolean isRussianLocale() {
        String lang = LocaleController.getInstance().getCurrentLocaleInfo() != null
                ? LocaleController.getInstance().getCurrentLocaleInfo().pluralLangCode : "en";
        return "ru".equals(lang) || "uk".equals(lang) || "be".equals(lang);
    }
}

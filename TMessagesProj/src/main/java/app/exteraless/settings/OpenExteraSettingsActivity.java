package app.exteraless.settings;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.formatString;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.io.File;

import app.exteraless.appearance.Md3AvatarShapes;
import app.exteraless.ota.LinearWavyProgressView;
import app.exteraless.ota.MoltenGramOtaManager;
import app.exteraless.ota.ShapeBadgeView;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;

/**
 * Root MoltenGram settings screen with 7 clean categories and an inline
 * Material 3 Expressive OTA update card.
 */
public class OpenExteraSettingsActivity extends BaseNekoSettingsActivity implements NotificationCenter.NotificationCenterDelegate {

    private static final int MENU_CLOUD = 1;
    private static final int MENU_SEARCH = 2;

    private static final int TYPE_ABOUT = 100;
    private static final int TYPE_UPDATE_CARD = 101;

    private final MoltenGramOtaManager otaManager = MoltenGramOtaManager.getInstance();
    private MoltenGramOtaManager.DownloadCallback activeDownloadCallback;

    private int aboutRow;
    private int updateCardRow = -1;

    private int categoriesHeaderRow;
    private int generalRow;
    private int appearanceRow;
    private int chatsRow;
    private int privacyRow;
    private int aiHubRow;
    private int pluginsRow;
    private int otherRow;
    private int categoriesDividerRow;

    private int linksHeaderRow;
    private int whatsNewRow;
    private int channelRow;
    private int sourceRow;
    private int linksDividerRow;

    private int creditsHeaderRow;
    private int creditsExteralessRow;
    private int creditsNagramXRow;
    private int creditsDividerRow;

    @Override
    public boolean onFragmentCreate() {
        otaManager.dismissUpdateNotification();
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.appUpdateAvailable);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didSetNewTheme);
        if (otaManager.isOtaEnabled()
                && !otaManager.isUpdateAvailable()
                && !otaManager.isChecking()
                && !otaManager.isDownloading()
                && !otaManager.isInstalling()) {
            otaManager.checkUpdates(false, getParentActivity(), (u, err) -> refreshOtaUi());
        }
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        if (activeDownloadCallback != null) {
            otaManager.clearDownloadCallback(activeDownloadCallback);
            activeDownloadCallback = null;
        }
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.appUpdateAvailable);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewTheme);
        super.onFragmentDestroy();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.appUpdateAvailable || id == NotificationCenter.didSetNewTheme) {
            refreshOtaUi();
        }
    }

    private boolean shouldShowUpdateCard() {
        return otaManager.isUpdateAvailable()
                || otaManager.isDownloading()
                || otaManager.isDownloadPaused()
                || otaManager.isDownloaded()
                || otaManager.isInstalling();
    }

    private void refreshOtaUi() {
        AndroidUtilities.runOnUIThread(() -> {
            if (listAdapter == null) {
                return;
            }
            boolean hadCard = updateCardRow != -1;
            boolean hasCard = shouldShowUpdateCard();
            if (hadCard != hasCard) {
                updateRows();
                listAdapter.notifyDataSetChanged();
            } else {
                if (aboutRow != -1) {
                    listAdapter.notifyItemChanged(aboutRow);
                }
                if (updateCardRow != -1) {
                    listAdapter.notifyItemChanged(updateCardRow);
                }
            }
        });
    }

    @Override
    protected void updateRows() {
        super.updateRows();

        aboutRow = addRow("about");
        updateCardRow = shouldShowUpdateCard() ? addRow("updateCard", "updates") : -1;

        categoriesHeaderRow = addRow("categoriesHeader");
        generalRow = addRow("general");
        appearanceRow = addRow("appearance");
        chatsRow = addRow("chats");
        privacyRow = addRow("privacy", "ayuMoments");
        aiHubRow = addRow("aiHub", "aiAndTranslate");
        pluginsRow = addRow("plugins");
        otherRow = addRow("other");
        categoriesDividerRow = addRow();

        linksHeaderRow = addRow("linksHeader");
        whatsNewRow = addRow("whatsNew");
        channelRow = addRow("channel");
        sourceRow = addRow("source");
        linksDividerRow = addRow();

        creditsHeaderRow = addRow("creditsHeader");
        creditsExteralessRow = addRow("creditsExteraless");
        creditsNagramXRow = addRow("creditsNagramX");
        creditsDividerRow = addRow();
    }

    @Override
    public View createView(Context context) {
        View view = super.createView(context);
        getMessagesController().getContentSettings(null);
        if (actionBar != null && fragmentView instanceof FrameLayout) {
            actionBar.setBackground(null);
            actionBar.setCastShadows(false);
            actionBar.setAddToContainer(false);
            if (actionBar.getTitleTextView() != null) {
                actionBar.getTitleTextView().setAlpha(0f);
            }
            ((FrameLayout) fragmentView).addView(actionBar,
                    LayoutHelper.createFrame(
                            LayoutHelper.MATCH_PARENT,
                            LayoutHelper.WRAP_CONTENT,
                            Gravity.TOP));
        }
        if (actionBar != null) {
            final org.telegram.ui.ActionBar.ActionBarMenu menu = actionBar.createMenu();
            menu.addItem(MENU_SEARCH, R.drawable.outline_header_search, getResourceProvider());
            menu.addItem(MENU_CLOUD, R.drawable.cloud_sync, getResourceProvider());
            actionBar.setActionBarMenuOnItemClick(new org.telegram.ui.ActionBar.ActionBar.ActionBarMenuOnItemClick() {
                @Override
                public void onItemClick(int id) {
                    if (id == -1) {
                        finishFragment();
                    } else if (id == MENU_CLOUD) {
                        presentFragment(new OpenExteraCloudActivity());
                    } else if (id == MENU_SEARCH) {
                        showSettingsSearchDialog();
                    }
                }
            });
        }
        return view;
    }

    @Override
    protected void setupAdaptiveBackground() {
    }

    @Override
    protected boolean needActionBarBlur() {
        return false;
    }

    @Override
    protected boolean hasTransparentActionBar() {
        return true;
    }

    @Override
    public void onInsets(int left, int top, int right, int bottom) {
        if (listView != null) {
            listView.setPadding(0, top, 0, bottom);
            listView.setClipToPadding(false);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshOtaUi();
    }

    @Override
    protected String getActionBarTitle() {
        return getString(R.string.OpenExtera);
    }

    @Override
    public int getSearchGuid() {
        return 24000;
    }

    @Override
    public int getSearchIcon() {
        return R.drawable.msg_settings_old;
    }

    @Override
    public String getSearchPrefix() {
        return "OpenExtera";
    }

    @Override
    protected String getKey() {
        return "exteraless";
    }

    @Override
    protected void showSettingsSearchDialog() {
        MoltenSettingsIndex.showSearchDialog(this);
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    private void triggerManualUpdateCheck() {
        if (otaManager.isChecking() || otaManager.isDownloading() || otaManager.isInstalling()) {
            return;
        }
        otaManager.checkUpdates(true, getParentActivity(), (update, error) -> {
            refreshOtaUi();
            if (!TextUtils.isEmpty(error)) {
                BulletinFactory.of(OpenExteraSettingsActivity.this).createErrorBulletin(error).show();
            } else if (update != null) {
                BulletinFactory.of(OpenExteraSettingsActivity.this).createSimpleBulletin(
                        R.raw.ic_download,
                        getString(R.string.OpenExteraUpdatesAvailable) + ": " + update.version).show();
            } else {
                BulletinFactory.of(OpenExteraSettingsActivity.this).createSimpleBulletin(
                        R.raw.done,
                        getString(R.string.OpenExteraUpdatesLatest)).show();
            }
        });
        refreshOtaUi();
    }

    private void startOtaDownload() {
        MoltenGramOtaManager.DownloadCallback callback = new MoltenGramOtaManager.DownloadCallback() {
            @Override
            public void onProgress(float progress) {
                if (isFinished) {
                    return;
                }
                refreshOtaUi();
            }

            @Override
            public void onComplete(File file) {
                if (activeDownloadCallback == this) {
                    activeDownloadCallback = null;
                }
                if (isFinished || getParentActivity() == null) {
                    return;
                }
                refreshOtaUi();
                BulletinFactory.of(OpenExteraSettingsActivity.this).createSimpleBulletin(
                        R.raw.done, getString(R.string.OpenExteraUpdatesInstallNow)).show();
            }

            @Override
            public void onError(String error) {
                if (activeDownloadCallback == this) {
                    activeDownloadCallback = null;
                }
                if (isFinished || getParentActivity() == null) {
                    return;
                }
                refreshOtaUi();
                if (!TextUtils.isEmpty(error)) {
                    BulletinFactory.of(OpenExteraSettingsActivity.this).createErrorBulletin(error).show();
                }
            }
        };
        activeDownloadCallback = callback;
        otaManager.startDownload(callback);
        refreshOtaUi();
    }

    private void openUpdateChangelog() {
        MoltenGramOtaManager.OtaUpdate pending = otaManager.getPendingUpdate();
        if (pending != null && getParentActivity() != null) {
            otaManager.showUpdateAvailableDialog(getParentActivity(), pending);
        } else {
            showDialog(new app.exteraless.updater.WhatsNewSheet(OpenExteraSettingsActivity.this));
        }
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position == generalRow) {
            presentFragment(new OpenExteraGeneralActivity());
        } else if (position == appearanceRow) {
            presentFragment(new OpenExteraAppearanceActivity());
        } else if (position == chatsRow) {
            presentFragment(new OpenExteraChatsActivity());
        } else if (position == privacyRow) {
            presentFragment(new OpenExteraAyuMomentsActivity());
        } else if (position == aiHubRow) {
            presentFragment(new OpenExteraAiHubActivity());
        } else if (position == pluginsRow) {
            presentFragment(new app.exteraless.plugins.ui.PluginsActivity());
        } else if (position == otherRow) {
            presentFragment(new OpenExteraOtherActivity());
        } else if (position == whatsNewRow) {
            showDialog(new app.exteraless.updater.WhatsNewSheet(OpenExteraSettingsActivity.this));
        } else if (position == channelRow) {
            getMessagesController().openByUserName("MoltenGram", this, 1);
        } else if (position == sourceRow) {
            org.telegram.messenger.browser.Browser.openUrl(getParentActivity(),
                    "https://github.com/AltSquad/MoltenGram");
        } else if (position == creditsExteralessRow) {
            getMessagesController().openByUserName("exteraless", this, 1);
        } else if (position == creditsNagramXRow) {
            getMessagesController().openByUserName("NagramX", this, 1);
        }
    }

    /**
     * Inline Material 3 Expressive OTA card displayed directly below AboutHeaderCell.
     */
    private class OtaUpdateCardView extends FrameLayout {

        private final LinearLayout card;
        private final LinearLayout headerRow;
        private final ShapeBadgeView badgeView;
        private final TextView titleView;
        private final TextView subtitleView;
        private final LinearWavyProgressView wavyProgressView;
        private final LinearLayout actionsRow;
        private final TextView primaryButton;
        private final TextView secondaryButton;

        OtaUpdateCardView(Context context) {
            super(context);
            setPadding(dp(16), 0, dp(16), dp(14));

            card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(18), dp(16), dp(18), dp(16));
            addView(card, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            headerRow = new LinearLayout(context);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);
            headerRow.setOnClickListener(v -> openUpdateChangelog());
            card.addView(headerRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
            int badgeBg = ColorUtils.setAlphaComponent(accent, 42);
            badgeView = new ShapeBadgeView(context, Md3AvatarShapes.SHAPE_COOKIE_9,
                    badgeBg, R.drawable.baseline_system_update_24, accent);
            headerRow.addView(badgeView, LayoutHelper.createLinear(44, 44, Gravity.CENTER_VERTICAL, 0, 0, 14, 0));

            LinearLayout textColumn = new LinearLayout(context);
            textColumn.setOrientation(LinearLayout.VERTICAL);
            headerRow.addView(textColumn, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            titleView = new TextView(context);
            titleView.setTypeface(AndroidUtilities.bold());
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            titleView.setSingleLine(true);
            titleView.setEllipsize(TextUtils.TruncateAt.END);
            textColumn.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            subtitleView = new TextView(context);
            subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            subtitleView.setMaxLines(2);
            subtitleView.setEllipsize(TextUtils.TruncateAt.END);
            textColumn.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

            wavyProgressView = new LinearWavyProgressView(context);
            card.addView(wavyProgressView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 18, 0, 14, 0, 0));

            actionsRow = new LinearLayout(context);
            actionsRow.setOrientation(LinearLayout.HORIZONTAL);
            actionsRow.setGravity(Gravity.CENTER_VERTICAL);
            card.addView(actionsRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 14, 0, 0));

            primaryButton = new TextView(context);
            primaryButton.setTypeface(AndroidUtilities.bold());
            primaryButton.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            primaryButton.setGravity(Gravity.CENTER);
            primaryButton.setSingleLine(true);
            primaryButton.setPadding(dp(20), 0, dp(20), 0);
            actionsRow.addView(primaryButton, LayoutHelper.createLinear(0, 40, 1f));

            secondaryButton = new TextView(context);
            secondaryButton.setTypeface(AndroidUtilities.bold());
            secondaryButton.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            secondaryButton.setGravity(Gravity.CENTER);
            secondaryButton.setSingleLine(true);
            secondaryButton.setPadding(dp(16), 0, dp(16), 0);
            actionsRow.addView(secondaryButton, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 40, 10, 0, 0, 0));
        }

        void bind() {
            int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
            if (accent == 0) {
                accent = 0xFF2196F3;
            }
            int onAccent = Theme.getColor(Theme.key_featuredStickers_buttonText);
            int windowBg = Theme.getColor(Theme.key_windowBackgroundWhite);
            int primaryText = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText);
            int secondaryText = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText);
            boolean dark = Theme.isCurrentThemeDark();

            int surfaceColor = ColorUtils.blendARGB(windowBg, accent, dark ? 0.14f : 0.08f);
            int badgeBg = ColorUtils.setAlphaComponent(accent, dark ? 56 : 36);
            int tonalBg = ColorUtils.setAlphaComponent(accent, dark ? 52 : 30);

            card.setBackground(Theme.createRoundRectDrawable(dp(24), surfaceColor));
            badgeView.setBadgeColor(badgeBg);
            badgeView.setIconTint(accent);
            titleView.setTextColor(primaryText);
            subtitleView.setTextColor(secondaryText);
            wavyProgressView.setColors(accent, ColorUtils.setAlphaComponent(accent, 48));

            String displayVer = otaManager.getDisplayVersion();
            MoltenGramOtaManager.OtaUpdate pending = otaManager.getPendingUpdate();
            String verLabel = !TextUtils.isEmpty(displayVer)
                    ? displayVer
                    : (pending != null && !TextUtils.isEmpty(pending.version) ? "MoltenGram " + pending.version : getString(R.string.OpenExteraUpdatesAvailable));

            if (otaManager.isInstalling()) {
                titleView.setText(getString(R.string.OpenExteraUpdatesInstalling));
                subtitleView.setText(verLabel);
                wavyProgressView.setVisibility(VISIBLE);
                wavyProgressView.setProgress(0.65f);
                wavyProgressView.setAnimating(true);
                actionsRow.setVisibility(GONE);
                return;
            }

            if (otaManager.isDownloading() || otaManager.isDownloadPaused()) {
                boolean paused = otaManager.isDownloadPaused();
                float prog = otaManager.getDownloadProgress();
                int pct = Math.max(0, Math.min(100, (int) (prog * 100f)));

                titleView.setText(verLabel);
                subtitleView.setText(paused
                        ? formatString("OpenExteraUpdatesPaused", R.string.OpenExteraUpdatesPaused, pct)
                        : formatString("OpenExteraUpdatesDownloading", R.string.OpenExteraUpdatesDownloading, pct));

                wavyProgressView.setVisibility(VISIBLE);
                wavyProgressView.setProgress(prog);
                wavyProgressView.setAnimating(!paused);

                actionsRow.setVisibility(VISIBLE);
                primaryButton.setText(getString(paused ? R.string.OpenExteraUpdatesResume : R.string.OpenExteraUpdatesPause));
                primaryButton.setTextColor(accent);
                primaryButton.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(20), tonalBg, ColorUtils.setAlphaComponent(accent, 64)));
                primaryButton.setOnClickListener(v -> {
                    if (otaManager.isDownloadPaused()) {
                        otaManager.resumeDownload();
                    } else {
                        otaManager.pauseDownload();
                    }
                    refreshOtaUi();
                });

                secondaryButton.setVisibility(VISIBLE);
                secondaryButton.setText(getString(R.string.Cancel));
                secondaryButton.setTextColor(secondaryText);
                secondaryButton.setBackground(Theme.createSimpleSelectorRoundRectDrawable(
                        dp(20), ColorUtils.setAlphaComponent(primaryText, dark ? 22 : 14),
                        ColorUtils.setAlphaComponent(primaryText, 36)));
                secondaryButton.setOnClickListener(v -> {
                    otaManager.cancelDownload();
                    refreshOtaUi();
                });
                return;
            }

            if (otaManager.isDownloaded()) {
                titleView.setText(verLabel);
                subtitleView.setText(getString(R.string.OpenExteraUpdatesTapChangelog));
                wavyProgressView.setVisibility(GONE);
                wavyProgressView.setAnimating(false);

                actionsRow.setVisibility(VISIBLE);
                secondaryButton.setVisibility(GONE);
                primaryButton.setText(getString(R.string.OpenExteraUpdatesActionInstall));
                primaryButton.setTextColor(onAccent);
                primaryButton.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(20), accent, ColorUtils.setAlphaComponent(onAccent, 40)));
                primaryButton.setOnClickListener(v -> {
                    if (getParentActivity() != null) {
                        otaManager.installUpdate(getParentActivity(), null);
                        refreshOtaUi();
                    }
                });
                return;
            }

            // Update available, ready to download
            titleView.setText(verLabel);
            String sizeStr = pending != null && pending.fileSize > 0
                    ? AndroidUtilities.formatFileSize(pending.fileSize) + " · "
                    : "";
            subtitleView.setText(sizeStr + getString(R.string.OpenExteraUpdatesTapChangelog));
            wavyProgressView.setVisibility(GONE);
            wavyProgressView.setAnimating(false);

            actionsRow.setVisibility(VISIBLE);
            secondaryButton.setVisibility(GONE);
            primaryButton.setText(getString(R.string.OpenExteraUpdatesActionUpdate));
            primaryButton.setTextColor(onAccent);
            primaryButton.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(20), accent, ColorUtils.setAlphaComponent(onAccent, 40)));
            primaryButton.setOnClickListener(v -> startOtaDownload());
        }
    }

    private class ListAdapter extends BaseListAdapter {

        public ListAdapter(Context context) {
            super(context);
        }

        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            if (viewType == TYPE_ABOUT) {
                AboutHeaderCell view = new AboutHeaderCell(mContext);
                view.setOnLogoClickListener(v -> showDialog(new app.exteraless.updater.UpdaterSheet(OpenExteraSettingsActivity.this)));
                view.setOnVersionClickListener(v -> triggerManualUpdateCheck());
                view.setTag(RecyclerListView.TAG_NOT_SECTION);
                view.setLayoutParams(new RecyclerView.LayoutParams(
                        RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
                return new RecyclerListView.Holder(view);
            }
            if (viewType == TYPE_UPDATE_CARD) {
                OtaUpdateCardView view = new OtaUpdateCardView(mContext);
                view.setTag(RecyclerListView.TAG_NOT_SECTION);
                view.setLayoutParams(new RecyclerView.LayoutParams(
                        RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
                return new RecyclerListView.Holder(view);
            }
            return super.onCreateViewHolder(parent, viewType);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position, boolean partial) {
            switch (holder.getItemViewType()) {
                case TYPE_ABOUT: {
                    AboutHeaderCell cell = (AboutHeaderCell) holder.itemView;
                    cell.updateThemeColors();
                    cell.setCheckingUpdates(otaManager.isChecking());
                    break;
                }
                case TYPE_UPDATE_CARD: {
                    ((OtaUpdateCardView) holder.itemView).bind();
                    break;
                }
                case TYPE_HEADER: {
                    HeaderCell cell = (HeaderCell) holder.itemView;
                    if (position == creditsHeaderRow) {
                        cell.setText(getString(R.string.OpenExteraCreditsSection));
                    } else if (position == categoriesHeaderRow) {
                        cell.setText(getString(R.string.OpenExteraCategories));
                    } else if (position == linksHeaderRow) {
                        cell.setText(getString(R.string.OpenExteraLinks));
                    }
                    break;
                }
                case TYPE_TEXT: {
                    TextCell cell = (TextCell) holder.itemView;
                    if (position == generalRow) {
                        cell.setTextAndIcon(getString(R.string.OpenExteraGeneral), R.drawable.msg_media, true);
                    } else if (position == appearanceRow) {
                        cell.setTextAndIcon(getString(R.string.OpenExteraAppearance), R.drawable.msg_theme, true);
                    } else if (position == chatsRow) {
                        cell.setTextAndIcon(getString(R.string.OpenExteraChats), R.drawable.msg_discussion, true);
                    } else if (position == privacyRow) {
                        cell.setTextAndIcon(getString(R.string.OpenExteraPrivacy), R.drawable.ayu_ghost, true);
                    } else if (position == aiHubRow) {
                        cell.setTextAndIcon(getString(R.string.OpenExteraAiAndTranslate), R.drawable.ai_chat, true);
                    } else if (position == pluginsRow) {
                        cell.setTextAndIcon(getString(R.string.OpenExteraPlugins), R.drawable.msg_plugins, true);
                    } else if (position == otherRow) {
                        cell.setTextAndIcon(getString(R.string.OpenExteraOther), R.drawable.msg_fave, false);
                    } else if (position == whatsNewRow) {
                        String versionValue = org.telegram.messenger.BuildVars.BUILD_VERSION_STRING
                                + (!TextUtils.isEmpty(org.telegram.messenger.BuildVars.BUILD_CHANNEL)
                                        ? " · " + org.telegram.messenger.BuildVars.BUILD_CHANNEL : "");
                        cell.setTextAndValueAndIcon(getString(R.string.OpenExteraWhatsNew),
                                versionValue, R.drawable.msg_info, true);
                    } else if (position == channelRow) {
                        cell.setTextAndValueAndIcon(getString(R.string.ProfileChannel),
                                "@MoltenGram", R.drawable.msg_channel, true);
                    } else if (position == sourceRow) {
                        cell.setTextAndValueAndIcon(getString(R.string.OpenExteraSource),
                                "GitHub", R.drawable.ic_open_source_outline, false);
                    } else if (position == creditsExteralessRow) {
                        cell.setTextAndValueAndIcon("exteraless",
                                "@exteraless", R.drawable.msg_channel, true);
                    } else if (position == creditsNagramXRow) {
                        cell.setTextAndValueAndIcon("NagramX",
                                "@NagramX", R.drawable.msg_channel, false);
                    }
                    cell.setImageLeft(21);
                    cell.setOffsetFromImage(71);
                    break;
                }
                case TYPE_INFO_PRIVACY: {
                    TextInfoPrivacyCell cell = (TextInfoPrivacyCell) holder.itemView;
                    if (position == creditsDividerRow) {
                        cell.setText(null);
                        cell.setBackground(Theme.getThemedDrawable(mContext,
                                R.drawable.greydivider_bottom, Theme.key_windowBackgroundGrayShadow));
                    }
                    break;
                }
            }
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return holder.getItemViewType() == TYPE_TEXT;
        }

        @Override
        public int getItemViewType(int position) {
            if (position == aboutRow) {
                return TYPE_ABOUT;
            } else if (position == updateCardRow) {
                return TYPE_UPDATE_CARD;
            } else if (position == categoriesHeaderRow || position == linksHeaderRow
                    || position == creditsHeaderRow) {
                return TYPE_HEADER;
            } else if (position == categoriesDividerRow || position == linksDividerRow) {
                return TYPE_SHADOW;
            } else if (position == creditsDividerRow) {
                return TYPE_INFO_PRIVACY;
            }
            return TYPE_TEXT;
        }
    }
}

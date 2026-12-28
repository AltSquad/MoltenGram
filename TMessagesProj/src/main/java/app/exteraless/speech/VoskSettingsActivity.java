package app.exteraless.speech;

import static org.telegram.messenger.LocaleController.getString;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextInfoPrivacyCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.util.List;
import java.util.Locale;

import app.exteraless.addons.RuntimeAddonManager;
import app.exteraless.appearance.AppearanceConfig;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;

public class VoskSettingsActivity extends BaseNekoSettingsActivity implements VoskManager.DownloadListener {

    private static final int TYPE_ADDON_CARD = 101;
    private static final int REQ_IMPORT_VOSK_ZIP = 4201;

    private final List<VoskModel> models = VoskModels.all();

    private int addonCardRow;
    private int addonShadowRow;
    private int languagesHeaderRow;
    private int languagesStartRow;
    private int languagesEndRow;
    private int languagesInfoRow;

    private VoskAddonCard currentAddonCard;

    private final RuntimeAddonManager.InstallListener addonListener = new RuntimeAddonManager.InstallListener() {
        @Override
        public void onProgress(long done, long total) {
            if (currentAddonCard != null) {
                currentAddonCard.update();
            }
        }

        @Override
        public void onFinished(boolean success, @Nullable Throwable error) {
            if (currentAddonCard != null) {
                currentAddonCard.update();
            }
            if (success) {
                BulletinFactory.of(VoskSettingsActivity.this)
                        .createSimpleBulletin(R.raw.done, getString(R.string.AddonInstallSuccess))
                        .show();
            } else if (error != null && !(error instanceof InterruptedException)) {
                String msg = !TextUtils.isEmpty(error.getMessage()) ? error.getMessage() : error.getClass().getSimpleName();
                BulletinFactory.of(VoskSettingsActivity.this)
                        .createErrorBulletin(LocaleController.formatString(R.string.AddonInstallFailed, msg))
                        .show();
            }
        }
    };

    @Override
    public boolean onFragmentCreate() {
        VoskManager.addListener(this);
        RuntimeAddonManager.getInstance().addListener(RuntimeAddonManager.ADDON_VOSK, addonListener);
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        VoskManager.removeListener(this);
        RuntimeAddonManager.getInstance().removeListener(RuntimeAddonManager.ADDON_VOSK, addonListener);
        currentAddonCard = null;
        super.onFragmentDestroy();
    }

    @Override
    protected void updateRows() {
        super.updateRows();
        addonCardRow = addRow("voskAddonCard");
        addonShadowRow = addRow();
        languagesHeaderRow = addRow("voskLanguagesHeader");
        languagesStartRow = rowCount;
        rowCount += models.size();
        languagesEndRow = rowCount;
        languagesInfoRow = addRow();
    }

    @Override
    protected String getActionBarTitle() {
        return getString(R.string.VoskTitle);
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position < languagesStartRow || position >= languagesEndRow) {
            return;
        }
        VoskModel model = models.get(position - languagesStartRow);
        if (model.code.equals(VoskManager.getDownloadingCode())) {
            VoskManager.cancelDownload();
            return;
        }
        if (VoskManager.isInstalled(model.code)) {
            VoskManager.setLanguage(model.code);
            if (listAdapter != null) {
                listAdapter.notifyItemRangeChanged(languagesStartRow, models.size());
            }
            return;
        }
        if (VoskManager.getDownloadingCode() != null) {
            BulletinFactory.of(this).createErrorBulletin(getString(R.string.VoskDownloadBusy)).show();
            return;
        }
        VoskManager.download(model);
        if (listAdapter != null) {
            listAdapter.notifyItemChanged(position);
        }
    }

    @Override
    protected boolean onItemLongClick(View view, int position, float x, float y) {
        if (position < languagesStartRow || position >= languagesEndRow) {
            return false;
        }
        VoskModel model = models.get(position - languagesStartRow);
        if (!VoskManager.isInstalled(model.code) || getParentActivity() == null) {
            return false;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity());
        builder.setTitle(model.language);
        builder.setMessage(getString(R.string.VoskDeleteModelConfirm));
        builder.setPositiveButton(getString(R.string.Delete), (dialog, which) -> {
            VoskManager.delete(model.code);
            if (listAdapter != null) {
                listAdapter.notifyItemRangeChanged(languagesStartRow, models.size());
            }
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        AlertDialog dialog = builder.create();
        showDialog(dialog);
        View button = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (button != null) {
            ((TextView) button).setTextColor(Theme.getColor(Theme.key_text_RedBold));
        }
        return true;
    }

    private void pickAddonZip() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream"});
            startActivityForResult(intent, REQ_IMPORT_VOSK_ZIP);
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        super.onActivityResultFragment(requestCode, resultCode, data);
        if (requestCode == REQ_IMPORT_VOSK_ZIP && resultCode == Activity.RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri != null) {
                RuntimeAddonManager.getInstance().installFromUri(RuntimeAddonManager.ADDON_VOSK, uri);
                if (currentAddonCard != null) {
                    currentAddonCard.update();
                }
            }
        }
    }

    private void confirmUninstallAddon() {
        if (getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), resourcesProvider);
        builder.setTitle(getString(R.string.VoskAddonUninstallTitle));
        builder.setMessage(getString(R.string.VoskAddonUninstallMessage));
        builder.setPositiveButton(getString(R.string.VoskAddonKeepModels), (dialog, which) -> {
            boolean restart = RuntimeAddonManager.getInstance().uninstall(RuntimeAddonManager.ADDON_VOSK);
            if (currentAddonCard != null) {
                currentAddonCard.update();
            }
            BulletinFactory.of(this)
                    .createSimpleBulletin(R.raw.info, getString(restart ? R.string.AddonRestartRecommended : R.string.AddonRemoved))
                    .show();
        });
        builder.setNeutralButton(getString(R.string.VoskAddonDeleteModels), (dialog, which) -> {
            boolean restart = RuntimeAddonManager.getInstance().uninstall(RuntimeAddonManager.ADDON_VOSK);
            for (VoskModel model : models) {
                if (VoskManager.isInstalled(model.code)) {
                    VoskManager.delete(model.code);
                }
            }
            if (currentAddonCard != null) {
                currentAddonCard.update();
            }
            if (listAdapter != null) {
                listAdapter.notifyItemRangeChanged(languagesStartRow, models.size());
            }
            BulletinFactory.of(this)
                    .createSimpleBulletin(R.raw.info, getString(restart ? R.string.AddonRestartRecommended : R.string.AddonRemoved))
                    .show();
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        AlertDialog dialog = builder.create();
        showDialog(dialog);
        View neutral = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (neutral instanceof TextView) {
            ((TextView) neutral).setTextColor(Theme.getColor(Theme.key_text_RedBold, resourcesProvider));
        }
    }

    @Override
    public void onProgress(long done, long total) {
        String code = VoskManager.getDownloadingCode();
        if (code == null || listAdapter == null) {
            return;
        }
        for (int i = 0; i < models.size(); i++) {
            if (models.get(i).code.equals(code)) {
                listAdapter.notifyItemChanged(languagesStartRow + i, PARTIAL);
                break;
            }
        }
    }

    @Override
    public void onFinished(VoskModel model, Throwable error) {
        if (error != null && !(error instanceof InterruptedException)) {
            BulletinFactory.of(this).createErrorBulletin(getString(R.string.VoskDownloadFailed)).show();
        } else if (error == null) {
            VoskManager.setLanguage(model.code);
        }
        if (listAdapter != null) {
            listAdapter.notifyItemRangeChanged(languagesStartRow, models.size());
        }
    }

    private CharSequence stateOf(VoskModel model) {
        if (model.code.equals(VoskManager.getDownloadingCode())) {
            long total = VoskManager.getTotalBytes();
            int percent = total > 0 ? (int) (VoskManager.getDownloadedBytes() * 100 / total) : 0;
            return String.format(Locale.US, "%d%%", percent);
        }
        if (VoskManager.isInstalled(model.code)) {
            return model.code.equals(VoskManager.getLanguage())
                    ? getString(R.string.VoskModelSelected)
                    : AndroidUtilities.formatFileSize(VoskManager.installedSize(model.code));
        }
        return AndroidUtilities.formatFileSize(model.size);
    }

    private static class AddonProgressBar extends View {
        private float progress;
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final Theme.ResourcesProvider resourcesProvider;

        AddonProgressBar(Context context, Theme.ResourcesProvider resourcesProvider) {
            super(context);
            this.resourcesProvider = resourcesProvider;
            trackPaint.setStyle(Paint.Style.FILL);
            fillPaint.setStyle(Paint.Style.FILL);
        }

        void setProgress(float value) {
            progress = Math.max(0f, Math.min(1f, value));
            invalidate();
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), AndroidUtilities.dp(4));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) {
                return;
            }
            float r = h / 2f;
            int accent = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider);
            trackPaint.setColor(Theme.multAlpha(accent, 0.18f));
            rect.set(0, 0, w, h);
            canvas.drawRoundRect(rect, r, r, trackPaint);
            if (progress > 0f) {
                fillPaint.setColor(accent);
                rect.set(0, 0, Math.max(h, w * progress), h);
                canvas.drawRoundRect(rect, r, r, fillPaint);
            }
        }
    }

    private class VoskAddonCard extends FrameLayout {
        private final TextView titleView;
        private final TextView subtitleView;
        private final AddonProgressBar progressBar;
        private final LinearLayout buttonsRow;
        private final TextView primaryBtn;
        private final TextView secondaryBtn;

        VoskAddonCard(Context context) {
            super(context);
            setTag(RecyclerListView.TAG_NOT_SECTION);

            int radius = AndroidUtilities.dp(Math.max(14, AppearanceConfig.sectionRadius()));
            setBackground(Theme.createRoundRectDrawable(radius, getThemedColor(Theme.key_windowBackgroundWhite)));
            setElevation(AndroidUtilities.dpf2(1.5f));
            setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                }
            });
            setClipToOutline(true);

            LinearLayout col = new LinearLayout(context);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(14), AndroidUtilities.dp(16), AndroidUtilities.dp(14));
            addView(col, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            titleView = new TextView(context);
            titleView.setText(getString(R.string.VoskAddonCardTitle));
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
            titleView.setTypeface(AndroidUtilities.bold());
            titleView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
            col.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            subtitleView = new TextView(context);
            subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            subtitleView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
            col.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

            progressBar = new AddonProgressBar(context, resourcesProvider);
            col.addView(progressBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 4, 0, 10, 0, 0));

            buttonsRow = new LinearLayout(context);
            buttonsRow.setOrientation(LinearLayout.HORIZONTAL);
            buttonsRow.setGravity(Gravity.CENTER_VERTICAL);
            col.addView(buttonsRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 12, 0, 0));

            primaryBtn = new TextView(context);
            primaryBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            primaryBtn.setTypeface(AndroidUtilities.bold());
            primaryBtn.setGravity(Gravity.CENTER);
            primaryBtn.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(8), AndroidUtilities.dp(14), AndroidUtilities.dp(8));
            buttonsRow.addView(primaryBtn, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 8, 0));

            secondaryBtn = new TextView(context);
            secondaryBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            secondaryBtn.setTypeface(AndroidUtilities.bold());
            secondaryBtn.setGravity(Gravity.CENTER);
            secondaryBtn.setPadding(AndroidUtilities.dp(14), AndroidUtilities.dp(8), AndroidUtilities.dp(14), AndroidUtilities.dp(8));
            buttonsRow.addView(secondaryBtn, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

            update();
        }

        void update() {
            RuntimeAddonManager mgr = RuntimeAddonManager.getInstance();
            int accent = getThemedColor(Theme.key_featuredStickers_addButton);
            int danger = getThemedColor(Theme.key_text_RedBold);
            boolean installing = mgr.isInstalling(RuntimeAddonManager.ADDON_VOSK);
            boolean installed = mgr.isInstalled(RuntimeAddonManager.ADDON_VOSK);

            if (installing) {
                long done = mgr.getDownloadedBytes(RuntimeAddonManager.ADDON_VOSK);
                long total = mgr.getTotalBytes(RuntimeAddonManager.ADDON_VOSK);
                int pct = total > 0 ? (int) (done * 100 / total) : 0;
                subtitleView.setText(total > 0
                        ? LocaleController.formatString(R.string.AddonDownloadingProgressBytes,
                        AndroidUtilities.formatFileSize(done), AndroidUtilities.formatFileSize(total), pct)
                        : getString(R.string.AddonInstalling));
                progressBar.setVisibility(View.VISIBLE);
                progressBar.setProgress(total > 0 ? (float) done / total : 0f);

                primaryBtn.setText(getString(R.string.AddonCancel));
                primaryBtn.setTextColor(accent);
                primaryBtn.setBackground(Theme.createSimpleSelectorRoundRectDrawable(
                        AndroidUtilities.dp(10), Theme.multAlpha(accent, 0.12f), Theme.multAlpha(accent, 0.24f)));
                primaryBtn.setOnClickListener(v -> mgr.cancelInstall(RuntimeAddonManager.ADDON_VOSK));
                primaryBtn.setVisibility(View.VISIBLE);
                secondaryBtn.setVisibility(View.GONE);
            } else if (installed) {
                RuntimeAddonManager.AddonInfo info = mgr.getInstalledInfo(RuntimeAddonManager.ADDON_VOSK);
                String size = AndroidUtilities.formatFileSize(info != null ? info.diskSizeBytes : mgr.getInstalledSize(RuntimeAddonManager.ADDON_VOSK));
                String version = info != null && !TextUtils.isEmpty(info.version) ? info.version : "installed";
                subtitleView.setText(LocaleController.formatString(R.string.VoskAddonCardSubtitleInstalled, version, size));
                progressBar.setVisibility(View.GONE);

                primaryBtn.setText(getString(R.string.AddonUninstall));
                primaryBtn.setTextColor(danger);
                primaryBtn.setBackground(Theme.createSimpleSelectorRoundRectDrawable(
                        AndroidUtilities.dp(10), Theme.multAlpha(danger, 0.12f), Theme.multAlpha(danger, 0.24f)));
                primaryBtn.setOnClickListener(v -> confirmUninstallAddon());
                primaryBtn.setVisibility(View.VISIBLE);
                secondaryBtn.setVisibility(View.GONE);
            } else {
                String abi = RuntimeAddonManager.getSupportedAbi();
                subtitleView.setText(abi != null
                        ? getString(R.string.VoskAddonCardSubtitleNotInstalled)
                        : getString(R.string.AddonUnsupportedAbi));
                progressBar.setVisibility(View.GONE);

                primaryBtn.setText(getString(R.string.AddonInstall));
                primaryBtn.setTextColor(getThemedColor(Theme.key_featuredStickers_buttonText));
                primaryBtn.setBackground(Theme.createSimpleSelectorRoundRectDrawable(
                        AndroidUtilities.dp(10), accent, Theme.multAlpha(accent, 0.8f)));
                primaryBtn.setEnabled(abi != null);
                primaryBtn.setAlpha(abi != null ? 1f : 0.5f);
                primaryBtn.setOnClickListener(v -> {
                    mgr.installOnline(RuntimeAddonManager.ADDON_VOSK);
                    update();
                });
                primaryBtn.setVisibility(View.VISIBLE);

                secondaryBtn.setText(getString(R.string.AddonInstallFromZip));
                secondaryBtn.setTextColor(accent);
                secondaryBtn.setBackground(Theme.createSimpleSelectorRoundRectDrawable(
                        AndroidUtilities.dp(10), Theme.multAlpha(accent, 0.12f), Theme.multAlpha(accent, 0.24f)));
                secondaryBtn.setOnClickListener(v -> pickAddonZip());
                secondaryBtn.setVisibility(View.VISIBLE);
            }
        }
    }

    private class ListAdapter extends BaseListAdapter {

        public ListAdapter(Context context) {
            super(context);
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int pos = holder.getAdapterPosition();
            return pos >= languagesStartRow && pos < languagesEndRow;
        }

        @Override
        public int getItemViewType(int position) {
            if (position == addonCardRow) {
                return TYPE_ADDON_CARD;
            }
            if (position == addonShadowRow) {
                return TYPE_SHADOW;
            }
            if (position == languagesHeaderRow) {
                return TYPE_HEADER;
            }
            if (position == languagesInfoRow) {
                return TYPE_INFO_PRIVACY;
            }
            return TYPE_SETTINGS;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == TYPE_ADDON_CARD) {
                VoskAddonCard card = new VoskAddonCard(mContext);
                currentAddonCard = card;
                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMargins(AndroidUtilities.dp(12), AndroidUtilities.dp(8), AndroidUtilities.dp(12), AndroidUtilities.dp(8));
                card.setLayoutParams(lp);
                return new RecyclerListView.Holder(card);
            }
            return super.onCreateViewHolder(parent, viewType);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position, boolean partial) {
            switch (holder.getItemViewType()) {
                case TYPE_ADDON_CARD: {
                    if (holder.itemView instanceof VoskAddonCard) {
                        currentAddonCard = (VoskAddonCard) holder.itemView;
                        currentAddonCard.update();
                    }
                    break;
                }
                case TYPE_HEADER: {
                    ((HeaderCell) holder.itemView).setText(getString(R.string.VoskLanguages));
                    break;
                }
                case TYPE_INFO_PRIVACY: {
                    ((TextInfoPrivacyCell) holder.itemView).setText(getString(R.string.VoskLanguagesInfo));
                    break;
                }
                case TYPE_SETTINGS: {
                    TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                    int index = position - languagesStartRow;
                    if (index < 0 || index >= models.size()) {
                        break;
                    }
                    VoskModel model = models.get(index);
                    cell.setTextAndValue(model.language, stateOf(model), partial, position != languagesEndRow - 1);
                    boolean selected = VoskManager.isInstalled(model.code)
                            && model.code.equals(VoskManager.getLanguage());
                    cell.setTextValueColor(Theme.getColor(selected
                            ? Theme.key_windowBackgroundWhiteBlueText4
                            : Theme.key_windowBackgroundWhiteGrayText2, resourcesProvider));
                    break;
                }
            }
        }
    }
}

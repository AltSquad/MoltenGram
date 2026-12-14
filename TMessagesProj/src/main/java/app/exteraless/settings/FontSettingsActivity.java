package app.exteraless.settings;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Build;
import android.text.TextUtils;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.DocumentSelectActivity;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.appearance.AvatarCornersSeekBar;
import app.exteraless.appearance.CustomFontManager;
import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;

/**
 * Unified Fonts settings screen:
 * - General font toggles (System Fonts, Ndot Headers), mutually exclusive with custom slots.
 * - Custom .ttf/.otf file pickers for Headers, Regular Text, and Monospace.
 * - Automatic OpenType variable-font (fvar) axis sliders whenever a selected font exposes axes.
 */
public class FontSettingsActivity extends BaseNekoSettingsActivity {

    private static final int TYPE_PREVIEW = 100;
    private static final int TYPE_AXIS_SLIDER = 101;

    private static final class AxisRowInfo {
        final int slot;
        final CustomFontManager.FontAxis axis;

        AxisRowInfo(int slot, CustomFontManager.FontAxis axis) {
            this.slot = slot;
            this.axis = axis;
        }
    }

    private int previewRow;
    private int previewDividerRow;

    private int generalSectionRow;
    private int useSystemFontsRow;
    private int ndotFontHeadersRow;
    private int generalDividerRow;

    private int headerSectionRow;
    private int customHeaderToggleRow;
    private int customHeaderPickRow;
    private int customHeaderResetRow;
    private int headerDividerRow;

    private int bodySectionRow;
    private int customBodyToggleRow;
    private int customBodyPickRow;
    private int customBodyResetRow;
    private int bodyDividerRow;

    private int monoSectionRow;
    private int customMonoToggleRow;
    private int customMonoPickRow;
    private int customMonoResetRow;
    private int monoDividerRow;

    private int resetAllRow;
    private int resetDividerRow;

    private final SparseArray<AxisRowInfo> axisRows = new SparseArray<>();

    private FontPreviewCell previewCell;
    private boolean changed;

    @Override
    protected void updateRows() {
        super.updateRows();
        axisRows.clear();

        previewRow = addRow("fontPreview");
        previewDividerRow = addRow();

        // General
        generalSectionRow = addRow("fontGeneralSec");
        useSystemFontsRow = addRow("useSystemFonts");
        ndotFontHeadersRow = addRow("ndotFontHeaders");
        generalDividerRow = addRow();

        // Headers
        headerSectionRow = addRow("fontHeaderSec");
        customHeaderToggleRow = CustomFontManager.hasCustomFontFile(CustomFontManager.SLOT_HEADER)
                ? addRow("customHeaderToggle") : -1;
        addVariableAxisRows(CustomFontManager.SLOT_HEADER);
        customHeaderPickRow = addRow("customHeaderPick");
        customHeaderResetRow = CustomFontManager.hasCustomFontFile(CustomFontManager.SLOT_HEADER)
                ? addRow("customHeaderReset") : -1;
        headerDividerRow = addRow();

        // Body
        bodySectionRow = addRow("fontBodySec");
        customBodyToggleRow = CustomFontManager.hasCustomFontFile(CustomFontManager.SLOT_BODY)
                ? addRow("customBodyToggle") : -1;
        addVariableAxisRows(CustomFontManager.SLOT_BODY);
        customBodyPickRow = addRow("customBodyPick");
        customBodyResetRow = CustomFontManager.hasCustomFontFile(CustomFontManager.SLOT_BODY)
                ? addRow("customBodyReset") : -1;
        bodyDividerRow = addRow();

        // Monospace
        monoSectionRow = addRow("fontMonoSec");
        customMonoToggleRow = CustomFontManager.hasCustomFontFile(CustomFontManager.SLOT_MONO)
                ? addRow("customMonoToggle") : -1;
        addVariableAxisRows(CustomFontManager.SLOT_MONO);
        customMonoPickRow = addRow("customMonoPick");
        customMonoResetRow = CustomFontManager.hasCustomFontFile(CustomFontManager.SLOT_MONO)
                ? addRow("customMonoReset") : -1;
        monoDividerRow = addRow();

        // Reset all
        resetAllRow = addRow("fontResetAll");
        resetDividerRow = addRow();
    }

    private void addVariableAxisRows(int slot) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !CustomFontManager.isCustomFontEnabled(slot)) {
            return;
        }
        List<CustomFontManager.FontAxis> axes = CustomFontManager.getVariableAxes(slot);
        for (CustomFontManager.FontAxis axis : axes) {
            int row = addRow("fontAxis_" + slot + "_" + axis.tag);
            axisRows.put(row, new AxisRowInfo(slot, axis));
        }
    }

    @Override
    protected String getActionBarTitle() {
        return getString(R.string.CustomFontsTitle);
    }

    @Override
    protected String getKey() {
        return "custom_fonts";
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position == useSystemFontsRow) {
            CustomFontManager.setUseSystemFonts(!NekoConfig.typeface.Bool());
            onFontChanged(true);
        } else if (position == ndotFontHeadersRow) {
            CustomFontManager.setNdotFontHeaders(!AppearanceConfig.ndotFontHeaders());
            onFontChanged(true);
        } else if (position == customHeaderToggleRow) {
            CustomFontManager.setCustomFontEnabled(CustomFontManager.SLOT_HEADER,
                    !CustomFontManager.isCustomFontEnabled(CustomFontManager.SLOT_HEADER));
            onFontChanged(true);
        } else if (position == customBodyToggleRow) {
            CustomFontManager.setCustomFontEnabled(CustomFontManager.SLOT_BODY,
                    !CustomFontManager.isCustomFontEnabled(CustomFontManager.SLOT_BODY));
            onFontChanged(true);
        } else if (position == customMonoToggleRow) {
            CustomFontManager.setCustomFontEnabled(CustomFontManager.SLOT_MONO,
                    !CustomFontManager.isCustomFontEnabled(CustomFontManager.SLOT_MONO));
            onFontChanged(true);
        } else if (position == customHeaderPickRow) {
            pickFontFile(CustomFontManager.SLOT_HEADER);
        } else if (position == customBodyPickRow) {
            pickFontFile(CustomFontManager.SLOT_BODY);
        } else if (position == customMonoPickRow) {
            pickFontFile(CustomFontManager.SLOT_MONO);
        } else if (position == customHeaderResetRow) {
            CustomFontManager.clearCustomFont(CustomFontManager.SLOT_HEADER);
            onFontChanged(true);
        } else if (position == customBodyResetRow) {
            CustomFontManager.clearCustomFont(CustomFontManager.SLOT_BODY);
            onFontChanged(true);
        } else if (position == customMonoResetRow) {
            CustomFontManager.clearCustomFont(CustomFontManager.SLOT_MONO);
            onFontChanged(true);
        } else if (position == resetAllRow) {
            CustomFontManager.resetAll();
            onFontChanged(true);
        }
    }

    private void pickFontFile(int slot) {
        Activity activity = getParentActivity();
        if (activity == null) {
            return;
        }
        try {
            if (Build.VERSION.SDK_INT >= 23 && Build.VERSION.SDK_INT <= 28
                    && activity.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                activity.requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, 4);
                return;
            }
        } catch (Throwable ignore) {}

        DocumentSelectActivity fragment = new DocumentSelectActivity(false);
        fragment.setMaxSelectedFiles(1);
        fragment.setAllowPhoto(false);
        fragment.setDelegate(new DocumentSelectActivity.DocumentSelectActivityDelegate() {
            @Override
            public void didSelectFiles(DocumentSelectActivity act, ArrayList<String> files, String caption, boolean notify, int scheduleDate) {
                act.finishFragment();
                if (files == null || files.isEmpty() || getParentActivity() == null) {
                    return;
                }
                String err = CustomFontManager.importFontFile(getParentActivity(), new File(files.get(0)), slot);
                if (err != null) {
                    BulletinFactory.of(FontSettingsActivity.this).createErrorBulletin(err).show();
                } else {
                    onFontChanged(true);
                    BulletinFactory.of(FontSettingsActivity.this)
                            .createSimpleBulletin(R.raw.done, getString(R.string.CustomFontsApplied))
                            .show();
                }
            }

            @Override
            public void didSelectPhotos(ArrayList<SendMessagesHelper.SendingMediaInfo> photos, boolean notify, int scheduleDate) {}

            @Override
            public void startDocumentSelectActivity() {}
        });
        presentFragment(fragment);
    }

    private void onFontChanged(boolean rebuildRows) {
        changed = true;
        AndroidUtilities.clearTypefaceCache();
        Theme.reloadTypefaces();
        if (rebuildRows) {
            updateRows();
            if (listAdapter != null) {
                listAdapter.notifyDataSetChanged();
            }
        }
        if (previewCell != null) {
            previewCell.updatePreview();
        }
    }

    @Override
    public void onFragmentDestroy() {
        super.onFragmentDestroy();
        if (changed) {
            AndroidUtilities.clearTypefaceCache();
            Theme.reloadTypefaces();
            Activity act = getParentActivity();
            if (act == null) {
                act = org.telegram.ui.LaunchActivity.instance;
            }
            if (act != null) {
                Theme.reloadAllResources(act);
            }
            NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.reloadInterface);
        }
    }

    @Override
    public ArrayList<org.telegram.ui.ActionBar.ThemeDescription> getThemeDescriptions() {
        ArrayList<org.telegram.ui.ActionBar.ThemeDescription> themeDescriptions = super.getThemeDescriptions();
        org.telegram.ui.ActionBar.ThemeDescription.ThemeDescriptionDelegate delegate = () -> {
            if (previewCell != null) {
                previewCell.updateColors();
            }
            if (listView != null) {
                for (int i = 0, count = listView.getChildCount(); i < count; i++) {
                    View child = listView.getChildAt(i);
                    if (child instanceof FontPreviewCell) {
                        ((FontPreviewCell) child).updateColors();
                    } else if (child instanceof DynamicAxisSeekBarCell) {
                        ((DynamicAxisSeekBarCell) child).updateColors();
                    } else if (child instanceof TextCell) {
                        child.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                    }
                }
            }
        };
        themeDescriptions.add(new org.telegram.ui.ActionBar.ThemeDescription(
                listView, 0, new Class[]{FontPreviewCell.class, DynamicAxisSeekBarCell.class},
                null, null, delegate, Theme.key_windowBackgroundWhite));
        themeDescriptions.add(new org.telegram.ui.ActionBar.ThemeDescription(
                listView, org.telegram.ui.ActionBar.ThemeDescription.FLAG_BACKGROUND,
                new Class[]{TextCell.class}, null, null, null, Theme.key_windowBackgroundWhite));
        themeDescriptions.add(new org.telegram.ui.ActionBar.ThemeDescription(
                listView, 0, new Class[]{TextCell.class}, new String[]{"textView"},
                null, null, null, Theme.key_windowBackgroundWhiteBlackText));
        themeDescriptions.add(new org.telegram.ui.ActionBar.ThemeDescription(
                listView, 0, new Class[]{TextCell.class}, new String[]{"valueTextView"},
                null, null, null, Theme.key_windowBackgroundWhiteValueText));
        themeDescriptions.add(new org.telegram.ui.ActionBar.ThemeDescription(
                listView, 0, new Class[]{TextCell.class}, new String[]{"imageView"},
                null, null, null, Theme.key_windowBackgroundWhiteBlueIcon));
        return themeDescriptions;
    }

    private static String getAxisDisplayName(String tag) {
        switch (tag) {
            case "wght": return getString(R.string.CustomFontsAxisWeight);
            case "ROND": return getString(R.string.CustomFontsAxisRoundness);
            case "GRAD": return getString(R.string.CustomFontsAxisGrade);
            case "wdth": return getString(R.string.CustomFontsAxisWidth);
            case "opsz": return getString(R.string.CustomFontsAxisOpticalSize);
            case "slnt": return getString(R.string.CustomFontsAxisSlant);
            case "ital": return getString(R.string.CustomFontsAxisItalic);
            case "CASL": return getString(R.string.CustomFontsAxisCasual);
            case "MONO": return getString(R.string.CustomFontsAxisMono);
            default: return tag;
        }
    }

    private static String formatAxisBound(String tag, int bound) {
        if ("wdth".equals(tag)) {
            return bound + "%";
        }
        return String.valueOf(bound);
    }

    private static class DynamicAxisSeekBarCell extends FrameLayout {
        private String boundKey;
        private AvatarCornersSeekBar seekBar;

        DynamicAxisSeekBarCell(Context context) {
            super(context);
            setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
            setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        void bind(int slot, CustomFontManager.FontAxis axis, int currentValue, AvatarCornersSeekBar.OnDrag onDrag) {
            String key = slot + "|" + axis.tag + "|" + axis.minInt() + "|" + axis.maxInt();
            if (!key.equals(boundKey) || seekBar == null) {
                boundKey = key;
                removeAllViews();
                seekBar = new AvatarCornersSeekBar(
                        getContext(),
                        onDrag,
                        axis.minInt(),
                        axis.maxInt(),
                        getAxisDisplayName(axis.tag),
                        formatAxisBound(axis.tag, axis.minInt()),
                        formatAxisBound(axis.tag, axis.maxInt())
                );
                seekBar.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
                addView(seekBar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            }
            updateColors();
            seekBar.setValue(currentValue);
        }

        void updateColors() {
            int bg = Theme.getColor(Theme.key_windowBackgroundWhite);
            setBackgroundColor(bg);
            if (seekBar != null) {
                seekBar.setBackgroundColor(bg);
                seekBar.invalidate();
            }
        }
    }

    private static class FontPreviewCell extends LinearLayout {
        private final TextView headerView;
        private final TextView bodyView;
        private final TextView monoView;

        FontPreviewCell(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setPadding(dp(20), dp(16), dp(20), dp(16));
            setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));

            headerView = new TextView(context);
            headerView.setText("MoltenGram · Header 123");
            headerView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
            headerView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            addView(headerView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

            bodyView = new TextView(context);
            bodyView.setText("The quick brown fox jumps over the lazy dog. Съешь ещё этих мягких французских булок, 0123456789.");
            bodyView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            bodyView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
            addView(bodyView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));

            monoView = new TextView(context);
            monoView.setText("const font = \"MoltenGram\"; // 0xFF");
            monoView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            monoView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText));
            addView(monoView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            updatePreview();
        }

        void updateColors() {
            setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
            headerView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
            bodyView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
            monoView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText));
        }

        void updatePreview() {
            updateColors();
            Typeface h = AndroidUtilities.headerTypeface();
            headerView.setTypeface(h != null ? h : Typeface.DEFAULT_BOLD);
            Typeface b = AndroidUtilities.regular();
            bodyView.setTypeface(b != null ? b : Typeface.DEFAULT);
            Typeface m = AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_MONO);
            monoView.setTypeface(m != null ? m : Typeface.MONOSPACE);
        }
    }

    private class ListAdapter extends BaseListAdapter {

        ListAdapter(Context context) {
            super(context);
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == TYPE_PREVIEW) {
                previewCell = new FontPreviewCell(mContext);
                previewCell.setLayoutParams(new RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                return new RecyclerListView.Holder(previewCell);
            } else if (viewType == TYPE_AXIS_SLIDER) {
                return new RecyclerListView.Holder(new DynamicAxisSeekBarCell(mContext));
            }
            return super.onCreateViewHolder(parent, viewType);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position, boolean partial) {
            switch (holder.getItemViewType()) {
                case TYPE_PREVIEW:
                    ((FontPreviewCell) holder.itemView).updatePreview();
                    break;
                case TYPE_AXIS_SLIDER: {
                    AxisRowInfo info = axisRows.get(position);
                    if (info != null) {
                        int val = CustomFontManager.getAxisValue(info.slot, info.axis);
                        ((DynamicAxisSeekBarCell) holder.itemView).bind(info.slot, info.axis, val, v -> {
                            CustomFontManager.setAxisValue(info.slot, info.axis.tag, v);
                            onFontChanged(false);
                        });
                    }
                    break;
                }
                case TYPE_HEADER: {
                    HeaderCell cell = (HeaderCell) holder.itemView;
                    if (position == generalSectionRow) cell.setText(getString(R.string.CustomFontsGeneralSection));
                    else if (position == headerSectionRow) cell.setText(getString(R.string.CustomFontsHeadersSection));
                    else if (position == bodySectionRow) cell.setText(getString(R.string.CustomFontsBodySection));
                    else if (position == monoSectionRow) cell.setText(getString(R.string.CustomFontsMonoSection));
                    break;
                }
                case TYPE_CHECK: {
                    TextCheckCell cell = (TextCheckCell) holder.itemView;
                    if (position == useSystemFontsRow) {
                        cell.setTextAndCheck(getString(R.string.OEAppearanceUseSystemFonts), NekoConfig.typeface.Bool(), true);
                    } else if (position == ndotFontHeadersRow) {
                        cell.setTextAndCheck(getString(R.string.OEAppearanceNdotFontHeaders), AppearanceConfig.ndotFontHeaders(), false);
                    } else if (position == customHeaderToggleRow) {
                        bindCustomToggle(cell, CustomFontManager.SLOT_HEADER);
                    } else if (position == customBodyToggleRow) {
                        bindCustomToggle(cell, CustomFontManager.SLOT_BODY);
                    } else if (position == customMonoToggleRow) {
                        bindCustomToggle(cell, CustomFontManager.SLOT_MONO);
                    }
                    break;
                }
                case TYPE_TEXT: {
                    TextCell cell = (TextCell) holder.itemView;
                    if (position == customHeaderPickRow) {
                        bindPickRow(cell, CustomFontManager.SLOT_HEADER, customHeaderResetRow != -1);
                    } else if (position == customBodyPickRow) {
                        bindPickRow(cell, CustomFontManager.SLOT_BODY, customBodyResetRow != -1);
                    } else if (position == customMonoPickRow) {
                        bindPickRow(cell, CustomFontManager.SLOT_MONO, customMonoResetRow != -1);
                    } else if (position == customHeaderResetRow || position == customBodyResetRow || position == customMonoResetRow) {
                        cell.setTextAndIcon(getString(R.string.CustomFontsResetSlot), R.drawable.msg_delete, false);
                        cell.setColors(Theme.key_text_RedRegular, Theme.key_text_RedRegular);
                    } else if (position == resetAllRow) {
                        cell.setTextAndIcon(getString(R.string.ResetSettings), R.drawable.msg_reset, false);
                        cell.setColors(Theme.key_text_RedRegular, Theme.key_text_RedRegular);
                    }
                    break;
                }
            }
        }

        private void bindCustomToggle(TextCheckCell cell, int slot) {
            String name = CustomFontManager.getCustomFontName(slot);
            String label = !TextUtils.isEmpty(name) ? name : getString(R.string.CustomFontsUseCustom);
            cell.setTextAndCheck(label, CustomFontManager.isCustomFontEnabled(slot), true);
        }

        private void bindPickRow(TextCell cell, int slot, boolean divider) {
            boolean hasFile = CustomFontManager.hasCustomFontFile(slot);
            String name = CustomFontManager.getCustomFontName(slot);
            String val = hasFile && !TextUtils.isEmpty(name) ? name : getString(R.string.Default);
            cell.setTextAndValueAndIcon(getString(R.string.CustomFontsPickFile), val, R.drawable.msg_view_file, divider);
            cell.setColors(Theme.key_windowBackgroundWhiteBlueIcon, Theme.key_windowBackgroundWhiteBlackText);
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int type = holder.getItemViewType();
            return type == TYPE_CHECK || type == TYPE_TEXT;
        }

        @Override
        public int getItemViewType(int position) {
            if (position == previewRow) return TYPE_PREVIEW;
            if (axisRows.get(position) != null) return TYPE_AXIS_SLIDER;
            if (position == generalSectionRow || position == headerSectionRow
                    || position == bodySectionRow || position == monoSectionRow) return TYPE_HEADER;
            if (position == useSystemFontsRow || position == ndotFontHeadersRow
                    || position == customHeaderToggleRow || position == customBodyToggleRow
                    || position == customMonoToggleRow) return TYPE_CHECK;
            if (position == customHeaderPickRow || position == customHeaderResetRow
                    || position == customBodyPickRow || position == customBodyResetRow
                    || position == customMonoPickRow || position == customMonoResetRow
                    || position == resetAllRow) return TYPE_TEXT;
            return TYPE_SHADOW;
        }
    }
}

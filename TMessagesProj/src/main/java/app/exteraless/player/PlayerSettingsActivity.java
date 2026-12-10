package app.exteraless.player;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;
import org.telegram.messenger.LocaleController;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.audiofx.AudioEffect;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import android.text.InputType;
import android.text.TextUtils;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.CheckBoxCell;
import org.telegram.ui.Cells.SlideIntChooseView;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextDetailSettingsCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.Switch;
import org.telegram.ui.Components.VideoPlayerSeekBar;
import org.telegram.ui.PhotoViewer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.appearance.Md3AvatarShapes;
import app.exteraless.appearance.Md3AvatarShapesActivity;
import tw.nekomimi.nekogram.settings.BaseNekoSettingsActivity;
import tw.nekomimi.nekogram.ui.cells.HeaderCell;

public class PlayerSettingsActivity extends BaseNekoSettingsActivity {

    private static final int TAB_PLAYER = 0;
    private static final int TAB_SEEKBARS = 1;
    private static final int TAB_LYRICS = 2;
    private static final int TAB_AUDIO = 3;

    private static final int TYPE_SLIDER = 101;
    private static final int TYPE_VIDEO_PREVIEW = 102;
    private static final int TYPE_CHIPS = 103;

    private int activeTab = TAB_PLAYER;

    // Animated segmented tab bar views
    private FrameLayout tabBarHost;
    private FrameLayout tabPillContainer;
    private View tabPillIndicator;
    private final TextView[] tabLabels = new TextView[4];
    private ValueAnimator tabPillAnimator;
    private float tabPillVisualIndex = 0f;
    private VideoSeekBarPreviewCell videoPreviewCell;

    // Player tab rows
    private int appearanceHeaderRow;
    private int bgStyleRow;
    private int colorStyleRow;
    private int monetPaletteRow;
    private int coverShapeRow;
    private int miniCoverShapeRow;
    private int swipeTrackRow;
    private int cropCoverRow;
    private int keepScreenOnRow;
    private int actionButtonsRow;
    private int appearanceShadowRow;

    // Seekbars tab rows
    private int videoPreviewRow;
    private int videoSeekbarHeaderRow;
    private int videoSeekbarModeRow;
    private int videoSeekbarWaveAmplitudeRow;
    private int videoSeekbarWaveSpeedRow;
    private int videoSeekbarThicknessRow;
    private int videoSeekbarIndicatorRow;
    private int videoSeekbarShadowRow;

    private int musicSeekbarHeaderRow;
    private int seekbarWavyRow;
    private int seekbarWaveAmplitudeRow;
    private int seekbarWaveSpeedRow;
    private int seekbarThicknessRow;
    private int seekbarIndicatorRow;
    private int miniPlayerWavyRow;
    private int musicSeekbarShadowRow;

    private int chatSeekbarHeaderRow;
    private int chatMediaSeekbarRow;
    private int classicPlayerSeekbarRow;
    private int mediaSeekbarStyleRow;
    private int mediaSeekbarIndicatorRow;
    private int chatSeekbarShadowRow;

    // Lyrics tab rows
    private int lyricsHeaderRow;
    private int lyricsStyleRow;
    private int lyricsAlignmentRow;
    private int lyricsTextSizeRow;
    private int lyricsAutoscrollRow;
    private int lyricsTranslateRow;
    private int lyricsSourcesRow;
    private int lyricsPriorityRow;
    private int lyricsExperimentalRow;
    private int lyricsShadowRow;

    private int recognitionHeaderRow;
    private int lyricsAudioRecognitionRow;
    private int songrecFetchCoverRow;
    private int songrecBackgroundRecognitionRow;
    private int recognitionShadowRow;

    // Audio tab rows
    private int audioHeaderRow;
    private int pauseOnMuteRow;
    private int resumeOnBluetoothRow;
    private int crossfadeRow;
    private int crossfadeDurationRow;
    private int playlistsRow;
    private int sleepTimerRow;
    private int audioShadowRow;

    @Override
    protected String getKey() {
        return "player_settings";
    }

    @Override
    protected int getListTopExtraPadding() {
        return dp(56);
    }

    @Override
    protected String getActionBarTitle() {
        return getString(R.string.OEAppearancePlayerSettings);
    }

    @Override
    public View createView(Context context) {
        View root = super.createView(context);
        if (root instanceof FrameLayout && listView != null) {
            FrameLayout frameLayout = (FrameLayout) root;

            tabBarHost = new FrameLayout(context);
            tabBarHost.setPadding(dp(12), dp(8), dp(12), dp(8));

            int surfaceBg = getThemedColor(Theme.key_windowBackgroundWhite);
            int accentColor = getThemedColor(Theme.key_featuredStickers_addButton);
            boolean isDark = Theme.isCurrentThemeDark();
            int pillBg = ColorUtils.setAlphaComponent(
                    ColorUtils.blendARGB(surfaceBg, isDark ? Color.WHITE : Color.BLACK, isDark ? 0.10f : 0.04f),
                    242
            );
            int strokeColor = ColorUtils.setAlphaComponent(
                    isDark ? Color.WHITE : Color.BLACK,
                    isDark ? 24 : 18
            );

            tabPillContainer = new FrameLayout(context) {
                @Override
                protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                    super.onLayout(changed, left, top, right, bottom);
                    updateTabPillBounds(tabPillVisualIndex);
                }
            };
            GradientDrawable containerBg = new GradientDrawable();
            containerBg.setColor(pillBg);
            containerBg.setCornerRadius(dp(20));
            containerBg.setStroke(dp(0.66f), strokeColor);
            tabPillContainer.setBackground(containerBg);
            tabPillContainer.setPadding(dp(3), dp(3), dp(3), dp(3));
            tabPillContainer.setElevation(dp(2));

            tabPillIndicator = new View(context);
            GradientDrawable indBg = new GradientDrawable();
            indBg.setColor(accentColor);
            indBg.setCornerRadius(dp(17));
            tabPillIndicator.setBackground(indBg);
            tabPillContainer.addView(tabPillIndicator, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));

            LinearLayout labelsRow = new LinearLayout(context);
            labelsRow.setOrientation(LinearLayout.HORIZONTAL);
            int[] tabTitles = {
                    R.string.OEPlayerTabPlayer,
                    R.string.OEPlayerTabSeekbars,
                    R.string.OEPlayerTabLyrics,
                    R.string.OEPlayerTabAudio
            };
            for (int i = 0; i < 4; i++) {
                final int index = i;
                TextView tv = new TextView(context);
                tv.setText(getString(tabTitles[i]));
                tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
                tv.setTypeface(AndroidUtilities.bold());
                tv.setGravity(Gravity.CENTER);
                tv.setSingleLine(true);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tv.setOnClickListener(v -> switchTab(index));
                tabLabels[i] = tv;
                labelsRow.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            }
            tabPillContainer.addView(labelsRow, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
            tabBarHost.addView(tabPillContainer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));

            frameLayout.addView(tabBarHost, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56), Gravity.TOP));
            updateTabLabelColors();
        }
        return root;
    }

    private void updateTabBarTopMargin(int topInset) {
        if (tabBarHost == null) return;
        int safeTop = (actionBar != null && actionBar.getOccupyStatusBar())
                ? Math.max(topInset, AndroidUtilities.statusBarHeight)
                : topInset;
        int headerBottom = safeTop
                + org.telegram.ui.ActionBar.ActionBar.getCurrentActionBarHeight()
                + (actionBar != null ? actionBar.getExtraHeight() : 0);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) tabBarHost.getLayoutParams();
        if (lp != null && lp.topMargin != headerBottom) {
            lp.topMargin = headerBottom;
            tabBarHost.setLayoutParams(lp);
        }
    }

    @Override
    protected void onViewCreated(View view) {
        super.onViewCreated(view);
        updateTabBarTopMargin(mSystemInsets.top);
    }

    @Override
    public void onInsets(int left, int top, int right, int bottom) {
        super.onInsets(left, top, right, bottom);
        updateTabBarTopMargin(top);
    }

    private void updateTabPillBounds(float visualIndex) {
        if (tabPillContainer == null || tabPillIndicator == null) return;
        int innerW = tabPillContainer.getWidth() - tabPillContainer.getPaddingLeft() - tabPillContainer.getPaddingRight();
        if (innerW <= 0) return;
        float tabW = innerW / 4f;
        ViewGroup.LayoutParams lp = tabPillIndicator.getLayoutParams();
        int targetW = Math.round(tabW);
        if (lp.width != targetW) {
            lp.width = targetW;
            tabPillIndicator.setLayoutParams(lp);
        }
        tabPillIndicator.setTranslationX(visualIndex * tabW);
    }

    private void updateTabLabelColors() {
        int activeTextColor = getThemedColor(Theme.key_featuredStickers_buttonText);
        int inactiveTextColor = getThemedColor(Theme.key_windowBackgroundWhiteGrayText);
        for (int i = 0; i < tabLabels.length; i++) {
            if (tabLabels[i] != null) {
                tabLabels[i].setTextColor(i == activeTab ? activeTextColor : inactiveTextColor);
            }
        }
    }

    private void switchTab(int newTab) {
        if (newTab == activeTab) return;
        int direction = newTab > activeTab ? 1 : -1;
        activeTab = newTab;
        updateTabLabelColors();

        if (tabPillAnimator != null) {
            tabPillAnimator.cancel();
        }
        float start = tabPillVisualIndex;
        tabPillAnimator = ValueAnimator.ofFloat(start, (float) newTab);
        tabPillAnimator.setDuration(260);
        tabPillAnimator.setInterpolator(new OvershootInterpolator(0.85f));
        tabPillAnimator.addUpdateListener(anim -> {
            tabPillVisualIndex = (float) anim.getAnimatedValue();
            updateTabPillBounds(tabPillVisualIndex);
        });
        tabPillAnimator.start();

        updateRows();
        if (listAdapter != null) {
            listAdapter.notifyDataSetChanged();
        }
        if (listView != null) {
            listView.scrollToPosition(0);
            listView.animate().cancel();
            listView.setAlpha(0f);
            listView.setTranslationX(direction * dp(16));
            listView.animate()
                    .alpha(1f)
                    .translationX(0f)
                    .setDuration(200)
                    .setInterpolator(new DecelerateInterpolator(1.6f))
                    .start();
        }
    }

    private void notifyVideoSeekbarChanged() {
        if (videoPreviewCell != null) {
            videoPreviewCell.invalidateSeekBar();
        }
        if (PhotoViewer.hasInstance()) {
            PhotoViewer.getInstance().invalidateVideoSeekbar();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (listAdapter != null) {
            updateRows();
            listAdapter.notifyDataSetChanged();
        }
    }

    private static boolean isPlayerSeekbarWavy() {
        return AppearanceConfig.playerSeekbarStyle() != 1 && AppearanceConfig.playerWavy.Bool();
    }

    private void resetRowIds() {
        appearanceHeaderRow = -1;
        bgStyleRow = -1;
        colorStyleRow = -1;
        monetPaletteRow = -1;
        coverShapeRow = -1;
        miniCoverShapeRow = -1;
        swipeTrackRow = -1;
        cropCoverRow = -1;
        keepScreenOnRow = -1;
        actionButtonsRow = -1;
        appearanceShadowRow = -1;

        videoPreviewRow = -1;
        videoSeekbarHeaderRow = -1;
        videoSeekbarModeRow = -1;
        videoSeekbarWaveAmplitudeRow = -1;
        videoSeekbarWaveSpeedRow = -1;
        videoSeekbarThicknessRow = -1;
        videoSeekbarIndicatorRow = -1;
        videoSeekbarShadowRow = -1;

        musicSeekbarHeaderRow = -1;
        seekbarWavyRow = -1;
        seekbarWaveAmplitudeRow = -1;
        seekbarWaveSpeedRow = -1;
        seekbarThicknessRow = -1;
        seekbarIndicatorRow = -1;
        miniPlayerWavyRow = -1;
        musicSeekbarShadowRow = -1;

        chatSeekbarHeaderRow = -1;
        chatMediaSeekbarRow = -1;
        classicPlayerSeekbarRow = -1;
        mediaSeekbarStyleRow = -1;
        mediaSeekbarIndicatorRow = -1;
        chatSeekbarShadowRow = -1;

        lyricsHeaderRow = -1;
        lyricsStyleRow = -1;
        lyricsAlignmentRow = -1;
        lyricsTextSizeRow = -1;
        lyricsAutoscrollRow = -1;
        lyricsTranslateRow = -1;
        lyricsSourcesRow = -1;
        lyricsPriorityRow = -1;
        lyricsExperimentalRow = -1;
        lyricsShadowRow = -1;

        recognitionHeaderRow = -1;
        lyricsAudioRecognitionRow = -1;
        songrecFetchCoverRow = -1;
        songrecBackgroundRecognitionRow = -1;
        recognitionShadowRow = -1;

        audioHeaderRow = -1;
        pauseOnMuteRow = -1;
        resumeOnBluetoothRow = -1;
        crossfadeRow = -1;
        crossfadeDurationRow = -1;
        playlistsRow = -1;
        sleepTimerRow = -1;
        audioShadowRow = -1;
    }

    @Override
    protected void updateRows() {
        super.updateRows();
        resetRowIds();

        if (activeTab == TAB_PLAYER) {
            appearanceHeaderRow = addRow("appearanceHeader");
            bgStyleRow = addRow("bgStyle");
            colorStyleRow = addRow("colorStyle");
            monetPaletteRow = addRow("monetPalette");
            coverShapeRow = addRow("coverShape");
            miniCoverShapeRow = addRow("miniCoverShape");
            actionButtonsRow = addRow("actionButtons");
            swipeTrackRow = addRow("swipeTrack");
            cropCoverRow = addRow("cropCover");
            keepScreenOnRow = addRow("keepScreenOn");
            appearanceShadowRow = addRow();
        } else if (activeTab == TAB_SEEKBARS) {
            videoPreviewRow = addRow("videoPreview");

            videoSeekbarHeaderRow = addRow("videoSeekbarHeader");
            videoSeekbarModeRow = addRow("videoSeekbarMode");
            int videoMode = AppearanceConfig.videoSeekbarMode();
            if (videoMode == VideoSeekBarConfig.MODE_WAVY) {
                videoSeekbarWaveAmplitudeRow = addRow("videoSeekbarWaveAmplitude");
                videoSeekbarWaveSpeedRow = addRow("videoSeekbarWaveSpeed");
            }
            if (videoMode == VideoSeekBarConfig.MODE_MD3 || videoMode == VideoSeekBarConfig.MODE_WAVY) {
                videoSeekbarThicknessRow = addRow("videoSeekbarThickness");
                videoSeekbarIndicatorRow = addRow("videoSeekbarIndicator");
            }
            videoSeekbarShadowRow = addRow();

            musicSeekbarHeaderRow = addRow("musicSeekbarHeader");
            seekbarWavyRow = addRow("seekbarWavy");
            if (isPlayerSeekbarWavy()) {
                seekbarWaveAmplitudeRow = addRow("seekbarWaveAmplitude");
                seekbarWaveSpeedRow = addRow("seekbarWaveSpeed");
            }
            seekbarThicknessRow = addRow("seekbarThickness");
            seekbarIndicatorRow = addRow("seekbarIndicator");
            miniPlayerWavyRow = addRow("miniPlayerWavy");
            musicSeekbarShadowRow = addRow();

            chatSeekbarHeaderRow = addRow("chatSeekbarHeader");
            chatMediaSeekbarRow = addRow("chatMediaSeekbar");
            classicPlayerSeekbarRow = addRow("classicPlayerSeekbar");
            if (AppearanceConfig.chatMediaSeekbarEnabled() || AppearanceConfig.classicPlayerSeekbarEnabled()) {
                mediaSeekbarStyleRow = addRow("mediaSeekbarStyle");
                mediaSeekbarIndicatorRow = addRow("mediaSeekbarIndicator");
            }
            chatSeekbarShadowRow = addRow();
        } else if (activeTab == TAB_LYRICS) {
            lyricsHeaderRow = addRow("lyricsHeader");
            lyricsStyleRow = addRow("lyricsStyle");
            lyricsAlignmentRow = addRow("lyricsAlignment");
            lyricsTextSizeRow = addRow("lyricsTextSize");
            lyricsAutoscrollRow = addRow("lyricsAutoscroll");
            lyricsTranslateRow = addRow("lyricsTranslate");
            lyricsSourcesRow = addRow("lyricsSources");
            lyricsPriorityRow = addRow("lyricsPriority");
            lyricsExperimentalRow = addRow("lyricsExperimental");
            lyricsShadowRow = addRow();

            recognitionHeaderRow = addRow("recognitionHeader");
            lyricsAudioRecognitionRow = addRow("lyricsAudioRecognition");
            if (AppearanceConfig.playerLyricsAudioRecognition()) {
                songrecFetchCoverRow = addRow("songrecFetchCover");
                songrecBackgroundRecognitionRow = addRow("songrecBackgroundRecognition");
            }
            recognitionShadowRow = addRow();
        } else if (activeTab == TAB_AUDIO) {
            audioHeaderRow = addRow("audioHeader");
            pauseOnMuteRow = addRow("pauseOnMute");
            resumeOnBluetoothRow = addRow("resumeOnBluetooth");
            crossfadeRow = addRow("crossfade");
            if (AppearanceConfig.playerCrossfade()) {
                crossfadeDurationRow = addRow("crossfadeDuration");
            }
            playlistsRow = addRow("playlists");
            sleepTimerRow = addRow("sleepTimer");
            audioShadowRow = addRow();
        }
    }

    @Override
    protected BaseListAdapter createAdapter(Context context) {
        return new ListAdapter(context);
    }

    @Override
    protected void onItemClick(View view, int position, float x, float y) {
        if (position == bgStyleRow) {
            CharSequence[] options = {
                    getString(R.string.OEAppearancePlayerBackgroundStyleTheme),
                    getString(R.string.OEAppearancePlayerBackgroundStyleBlur),
                    getString(R.string.OEAppearancePlayerBackgroundStyleGradient)
            };
            showSelector(getString(R.string.OEAppearancePlayerBackgroundStyle), options, which -> {
                AppearanceConfig.playerBackgroundStyle.setConfigInt(which);
                refreshPlayerUi();
                if (listAdapter != null) listAdapter.notifyItemChanged(bgStyleRow);
            });
        } else if (position == actionButtonsRow) {
            showActionButtonsDialog();
        } else if (position == seekbarWavyRow) {
            boolean nextVal = !isPlayerSeekbarWavy();
            AppearanceConfig.playerWavy.setConfigBool(nextVal);
            AppearanceConfig.playerSeekbarStyle.setConfigInt(nextVal ? 0 : 1);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(nextVal);
            }
            updateRows();
            if (listAdapter != null) listAdapter.notifyDataSetChanged();
            refreshPlayerUi();
            notifyVideoSeekbarChanged();
        } else if (position == miniPlayerWavyRow) {
            boolean nextVal = !AppearanceConfig.playerMiniWavy();
            AppearanceConfig.playerMiniWavy.setConfigBool(nextVal);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(nextVal);
            }
            refreshPlayerUi();
        } else if (position == seekbarIndicatorRow) {
            CharSequence[] options = {
                    getString(R.string.OEPlayerSeekbarIndicatorDot),
                    getString(R.string.OEPlayerSeekbarIndicatorBar),
                    getString(R.string.OEPlayerSeekbarIndicatorNone)
            };
            showSelector(getString(R.string.OEPlayerSeekbarIndicator), options, which -> {
                AppearanceConfig.playerSeekbarIndicator.setConfigInt(which);
                if (listAdapter != null) listAdapter.notifyItemChanged(seekbarIndicatorRow);
                notifyVideoSeekbarChanged();
            });
        } else if (position == chatMediaSeekbarRow) {
            boolean nextVal = !AppearanceConfig.chatMediaSeekbarEnabled();
            AppearanceConfig.chatMediaSeekbarEnabled.setConfigBool(nextVal);
            updateRows();
            if (listAdapter != null) listAdapter.notifyDataSetChanged();
            refreshPlayerUi();
            notifyVideoSeekbarChanged();
        } else if (position == classicPlayerSeekbarRow) {
            boolean nextVal = !AppearanceConfig.classicPlayerSeekbarEnabled();
            AppearanceConfig.classicPlayerSeekbarEnabled.setConfigBool(nextVal);
            updateRows();
            if (listAdapter != null) listAdapter.notifyDataSetChanged();
            refreshPlayerUi();
            notifyVideoSeekbarChanged();
        } else if (position == mediaSeekbarStyleRow) {
            CharSequence[] options = {
                    getString(R.string.OEAppearancePlayerSeekbarWavy),
                    getString(R.string.OEAppearancePlayerSeekbarStraight)
            };
            showSelector(getString(R.string.OEAppearancePlayerMediaSeekbarStyle), options, which -> {
                AppearanceConfig.mediaSeekbarStyle.setConfigInt(which);
                if (listAdapter != null) listAdapter.notifyItemChanged(mediaSeekbarStyleRow);
            });
        } else if (position == mediaSeekbarIndicatorRow) {
            CharSequence[] options = {
                    getString(R.string.OEPlayerSeekbarIndicatorBar),
                    getString(R.string.OEPlayerSeekbarIndicatorDot),
                    getString(R.string.OEPlayerSeekbarIndicatorNone)
            };
            showSelector(getString(R.string.OEAppearancePlayerMediaSeekbarIndicator), options, which -> {
                AppearanceConfig.mediaSeekbarIndicator.setConfigInt(which);
                if (listAdapter != null) listAdapter.notifyItemChanged(mediaSeekbarIndicatorRow);
            });
        } else if (position == videoSeekbarModeRow) {
            CharSequence[] options = {
                    getString(R.string.OEAppearancePlayerVideoSeekbarFollowAudio),
                    getString(R.string.OEAppearancePlayerVideoSeekbarDefault),
                    getString(R.string.OEAppearancePlayerVideoSeekbarMd3),
                    getString(R.string.OEAppearancePlayerVideoSeekbarWavy)
            };
            showSelector(getString(R.string.OEAppearancePlayerVideoSeekbarMode), options, which -> {
                VideoSeekBarConfig.setMode(which);
                updateRows();
                if (listAdapter != null) listAdapter.notifyDataSetChanged();
                notifyVideoSeekbarChanged();
            });
        } else if (position == videoSeekbarIndicatorRow) {
            CharSequence[] options = {
                    getString(R.string.OEPlayerSeekbarIndicatorDot),
                    getString(R.string.OEPlayerSeekbarIndicatorBar),
                    getString(R.string.OEPlayerSeekbarIndicatorNone)
            };
            showSelector(getString(R.string.OEAppearancePlayerVideoSeekbarIndicator), options, which -> {
                VideoSeekBarConfig.setIndicator(which);
                if (listAdapter != null) listAdapter.notifyItemChanged(videoSeekbarIndicatorRow);
                notifyVideoSeekbarChanged();
            });
        } else if (position == pauseOnMuteRow) {
            boolean nextVal = !AppearanceConfig.playerPauseOnMute();
            AppearanceConfig.playerPauseOnMute.setConfigBool(nextVal);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(nextVal);
            }
        } else if (position == resumeOnBluetoothRow) {
            boolean nextVal = !AppearanceConfig.playerResumeOnBluetooth();
            AppearanceConfig.playerResumeOnBluetooth.setConfigBool(nextVal);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(nextVal);
            }
        } else if (position == lyricsAudioRecognitionRow) {
            boolean nextVal = !AppearanceConfig.playerLyricsAudioRecognition();
            AppearanceConfig.playerLyricsAudioRecognition.setConfigBool(nextVal);
            updateRows();
            if (listAdapter != null) listAdapter.notifyDataSetChanged();
            if (nextVal) preloadNow();
        } else if (position == songrecFetchCoverRow) {
            boolean nextVal = !AppearanceConfig.songrecFetchCover();
            AppearanceConfig.songrecFetchCover.setConfigBool(nextVal);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(nextVal);
            }
            if (nextVal) preloadNow();
            refreshPlayerUi();
        } else if (position == songrecBackgroundRecognitionRow) {
            boolean nextVal = !AppearanceConfig.songrecBackgroundRecognition();
            AppearanceConfig.songrecBackgroundRecognition.setConfigBool(nextVal);
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(nextVal);
            }
            if (nextVal) preloadNow();
        } else if (position == colorStyleRow) {
            CharSequence[] options = {
                    getString(R.string.OEAppearancePlayerColorStyleCover),
                    getString(R.string.OEAppearancePlayerColorStyleTheme)
            };
            showSelector(getString(R.string.OEAppearancePlayerColorStyle), options, which -> {
                AppearanceConfig.playerColorStyle.setConfigInt(which);
                refreshPlayerUi();
                if (listAdapter != null) listAdapter.notifyItemChanged(colorStyleRow);
            });
        } else if (position == monetPaletteRow) {
            CharSequence[] options = {
                    getString(R.string.MonetPaletteFollowTheme),
                    getString(R.string.MonetPaletteTonalSpot),
                    getString(R.string.MonetPaletteNeutral),
                    getString(R.string.MonetPaletteVibrant),
                    getString(R.string.MonetPaletteExpressive),
                    getString(R.string.MonetPaletteRainbow),
                    getString(R.string.MonetPaletteFruitSalad),
                    getString(R.string.MonetPaletteMonochrome),
                    getString(R.string.MonetPaletteFidelity),
                    getString(R.string.MonetPaletteContent)
            };
            showSelector(getString(R.string.MonetPaletteHeader), options, which -> {
                int paletteVal = which - 1;
                AppearanceConfig.monetPaletteStyle.setConfigInt(paletteVal);
                tw.nekomimi.nekogram.helpers.MonetHelper.invalidateCache();
                Theme.ThemeInfo activeTheme = Theme.getActiveTheme();
                if (activeTheme != null) {
                    Theme.applyTheme(activeTheme, false, Theme.isCurrentThemeNight());
                }
                refreshPlayerUi();
                if (listAdapter != null) listAdapter.notifyItemChanged(monetPaletteRow);
            });
        } else if (position == coverShapeRow) {
            CharSequence[] options = {
                    getString(R.string.OEAppearancePlayerCoverShapeDisabled),
                    getString(R.string.OEAppearancePlayerCoverShapeCycle),
                    getString(R.string.OEAppearancePlayerCoverShapeRandom),
                    getString(R.string.OEAppearancePlayerCoverShapeCustom)
            };
            showSelector(getString(R.string.OEAppearancePlayerCoverShape), options, which -> {
                if (which == 0) {
                    AppearanceConfig.playerCoverShape.setConfigInt(AppearanceConfig.COVER_SHAPE_DISABLED);
                    PlayerArt.clearTrackShapesCache();
                    NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.audioInfoLoaded);
                    if (listAdapter != null) listAdapter.notifyItemChanged(coverShapeRow);
                } else if (which == 1) {
                    AppearanceConfig.playerCoverShape.setConfigInt(AppearanceConfig.COVER_SHAPE_CYCLE);
                    PlayerArt.clearTrackShapesCache();
                    NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.audioInfoLoaded);
                    if (listAdapter != null) listAdapter.notifyItemChanged(coverShapeRow);
                } else if (which == 2) {
                    AppearanceConfig.playerCoverShape.setConfigInt(AppearanceConfig.COVER_SHAPE_RANDOM);
                    PlayerArt.clearTrackShapesCache();
                    NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.audioInfoLoaded);
                    if (listAdapter != null) listAdapter.notifyItemChanged(coverShapeRow);
                } else if (which == 3) {
                    int currentShape = AppearanceConfig.playerCoverShape();
                    if (currentShape < 0) currentShape = 0;
                    Md3AvatarShapesActivity.openShapePicker(getContext(), getResourceProvider(), getString(R.string.OEAppearancePlayerCoverShape), currentShape, shapeId -> {
                        AppearanceConfig.playerCoverShape.setConfigInt(shapeId);
                        PlayerArt.clearTrackShapesCache();
                        NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.audioInfoLoaded);
                        if (listAdapter != null) listAdapter.notifyItemChanged(coverShapeRow);
                    });
                }
            });
        } else if (position == miniCoverShapeRow) {
            CharSequence[] options = {
                    getString(R.string.OEAppearancePlayerCoverShapeFollow),
                    getString(R.string.OEAppearancePlayerCoverShapeDisabled),
                    getString(R.string.OEAppearancePlayerCoverShapeCycle),
                    getString(R.string.OEAppearancePlayerCoverShapeRandom),
                    getString(R.string.OEAppearancePlayerCoverShapeCustom)
            };
            showSelector(getString(R.string.OEAppearancePlayerMiniCoverShape), options, which -> {
                if (which == 0) {
                    AppearanceConfig.playerMiniCoverShape.setConfigInt(AppearanceConfig.COVER_SHAPE_FOLLOW);
                    PlayerArt.clearTrackShapesCache();
                    NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.audioInfoLoaded);
                    if (listAdapter != null) listAdapter.notifyItemChanged(miniCoverShapeRow);
                } else if (which == 1) {
                    AppearanceConfig.playerMiniCoverShape.setConfigInt(AppearanceConfig.COVER_SHAPE_DISABLED);
                    PlayerArt.clearTrackShapesCache();
                    NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.audioInfoLoaded);
                    if (listAdapter != null) listAdapter.notifyItemChanged(miniCoverShapeRow);
                } else if (which == 2) {
                    AppearanceConfig.playerMiniCoverShape.setConfigInt(AppearanceConfig.COVER_SHAPE_CYCLE);
                    PlayerArt.clearTrackShapesCache();
                    NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.audioInfoLoaded);
                    if (listAdapter != null) listAdapter.notifyItemChanged(miniCoverShapeRow);
                } else if (which == 3) {
                    AppearanceConfig.playerMiniCoverShape.setConfigInt(AppearanceConfig.COVER_SHAPE_RANDOM);
                    PlayerArt.clearTrackShapesCache();
                    NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.audioInfoLoaded);
                    if (listAdapter != null) listAdapter.notifyItemChanged(miniCoverShapeRow);
                } else if (which == 4) {
                    int currentShape = AppearanceConfig.playerMiniCoverShape();
                    if (currentShape < 0) currentShape = 0;
                    Md3AvatarShapesActivity.openShapePicker(getContext(), getResourceProvider(), getString(R.string.OEAppearancePlayerMiniCoverShape), currentShape, shapeId -> {
                        AppearanceConfig.playerMiniCoverShape.setConfigInt(shapeId);
                        PlayerArt.clearTrackShapesCache();
                        NotificationCenter.getInstance(currentAccount).postNotificationName(NotificationCenter.audioInfoLoaded);
                        if (listAdapter != null) listAdapter.notifyItemChanged(miniCoverShapeRow);
                    });
                }
            });
        } else if (position == swipeTrackRow) {
            AppearanceConfig.playerSwipeTrack.setConfigBool(!AppearanceConfig.playerSwipeTrack());
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(AppearanceConfig.playerSwipeTrack());
            }
        } else if (position == cropCoverRow) {
            AppearanceConfig.playerCropCover.setConfigBool(!AppearanceConfig.playerCropCover());
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(AppearanceConfig.playerCropCover());
            }
            refreshPlayerUi();
        } else if (position == keepScreenOnRow) {
            AppearanceConfig.playerKeepScreenOn.setConfigBool(!AppearanceConfig.playerKeepScreenOn());
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(AppearanceConfig.playerKeepScreenOn());
            }
        } else if (position == lyricsStyleRow) {
            showLyricsStyleDialog();
        } else if (position == lyricsExperimentalRow) {
            AppearanceConfig.playerLyricsExperimental.setConfigBool(!AppearanceConfig.playerLyricsExperimental());
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(AppearanceConfig.playerLyricsExperimental());
            }
            refreshPlayerUi();
        } else if (position == lyricsSourcesRow) {
            showLyricsSourcesDialog();
        } else if (position == lyricsPriorityRow) {
            showLyricsPriorityDialog();
        } else if (position == lyricsTranslateRow) {
            AppearanceConfig.playerLyricsTranslate.setConfigBool(!AppearanceConfig.playerLyricsTranslate());
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(AppearanceConfig.playerLyricsTranslate());
            }
            refreshPlayerUi();
        } else if (position == lyricsAlignmentRow) {
            CharSequence[] options = {
                    getString(R.string.OEAppearancePlayerLyricsAlignmentCenter),
                    getString(R.string.OEAppearancePlayerLyricsAlignmentLeft)
            };
            showSelector(getString(R.string.OEAppearancePlayerLyricsAlignment), options, which -> {
                AppearanceConfig.playerLyricsAlignment.setConfigInt(which);
                refreshPlayerUi();
                if (listAdapter != null) listAdapter.notifyItemChanged(lyricsAlignmentRow);
            });
        } else if (position == lyricsAutoscrollRow) {
            AppearanceConfig.playerLyricsAutoScroll.setConfigBool(!AppearanceConfig.playerLyricsAutoScroll());
            if (view instanceof TextCheckCell) {
                ((TextCheckCell) view).setChecked(AppearanceConfig.playerLyricsAutoScroll());
            }
            refreshPlayerUi();
        } else if (position == lyricsTextSizeRow) {
            CharSequence[] options = {
                    getString(R.string.OEAppearancePlayerLyricsTextSizeNormal),
                    getString(R.string.OEAppearancePlayerLyricsTextSizeLarge),
                    getString(R.string.OEAppearancePlayerLyricsTextSizeHuge)
            };
            showSelector(getString(R.string.OEAppearancePlayerLyricsTextSize), options, which -> {
                AppearanceConfig.playerLyricsTextSize.setConfigInt(which);
                refreshPlayerUi();
                if (listAdapter != null) listAdapter.notifyItemChanged(lyricsTextSizeRow);
            });
        } else if (position == crossfadeRow) {
            AppearanceConfig.playerCrossfade.setConfigBool(!AppearanceConfig.playerCrossfade());
            updateRows();
            if (listAdapter != null) listAdapter.notifyDataSetChanged();
        } else if (position == crossfadeDurationRow) {
            showCrossfadeDurationDialog();
        } else if (position == playlistsRow) {
            LocalPlaylistsController.getInstance().showPlaylistsDialog(getParentActivity(), getResourceProvider());
        } else if (position == sleepTimerRow) {
            SleepTimer.showDialog(getContext(), getResourceProvider());
        }
    }

    private class VideoSeekBarPreviewCell extends FrameLayout {

        private final View seekBarView;
        private final VideoPlayerSeekBar seekBar;
        private final TextView timeView;
        private final TextView modePill;
        private final View playPauseIcon;
        private final View centerPauseOverlay;
        private boolean isPlayingPreview = true;
        private boolean isDragging = false;
        private float currentProgress = 0.38f;
        private long lastTickMs = 0L;

        private final Runnable playbackTicker = new Runnable() {
            @Override
            public void run() {
                if (!isAttachedToWindow() || !isPlayingPreview) {
                    lastTickMs = 0L;
                    return;
                }
                long now = android.os.SystemClock.uptimeMillis();
                if (lastTickMs != 0L && !isDragging) {
                    float dt = Math.min(0.1f, (now - lastTickMs) / 1000f);
                    currentProgress += dt / 16f;
                    if (currentProgress >= 1f) {
                        currentProgress -= 1f;
                    }
                    seekBar.setProgress(currentProgress);
                    updateTimeText();
                    seekBarView.invalidate();
                }
                lastTickMs = now;
                postOnAnimation(this);
            }
        };

        public VideoSeekBarPreviewCell(Context context) {
            super(context);
            setPadding(dp(12), dp(4), dp(12), dp(8));
            setClipChildren(false);
            setClipToPadding(false);

            final int accent = getThemedColor(Theme.key_featuredStickers_addButton);
            final int radiusDp = Math.max(18, AppearanceConfig.sectionRadius());

            FrameLayout card = new FrameLayout(context) {
                private final android.graphics.Paint glowPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                private int lastW, lastH;

                @Override
                protected void onDraw(Canvas canvas) {
                    super.onDraw(canvas);
                    int w = getWidth();
                    int h = getHeight();
                    if (w > 0 && h > 0) {
                        if (w != lastW || h != lastH) {
                            lastW = w;
                            lastH = h;
                            glowPaint.setShader(new android.graphics.RadialGradient(
                                    w * 0.5f, h * 0.42f, Math.max(w, h) * 0.55f,
                                    ColorUtils.setAlphaComponent(accent, 46),
                                    0x00000000,
                                    android.graphics.Shader.TileMode.CLAMP
                            ));
                        }
                        canvas.drawRect(0, 0, w, h, glowPaint);
                    }
                }
            };
            card.setWillNotDraw(false);
            card.setClipToOutline(true);
            card.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(radiusDp));
                }
            });
            GradientDrawable cardBg = new GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    new int[]{0xFF171922, 0xFF0C0D12}
            );
            cardBg.setCornerRadius(dp(radiusDp));
            cardBg.setStroke(dp(1), 0x1EFFFFFF);
            card.setBackground(cardBg);

            // Bottom gradient scrim like real Telegram PhotoViewer video overlay
            View bottomScrim = new View(context);
            GradientDrawable scrimBg = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x00000000, 0xB8000000}
            );
            bottomScrim.setBackground(scrimBg);
            card.addView(bottomScrim, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 76, Gravity.BOTTOM));

            LinearLayout topRow = new LinearLayout(context);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);
            topRow.setPadding(dp(14), dp(12), dp(14), 0);

            modePill = new TextView(context);
            modePill.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
            modePill.setTypeface(AndroidUtilities.bold());
            modePill.setTextColor(0xE6FFFFFF);
            modePill.setPadding(dp(10), dp(4), dp(10), dp(4));
            GradientDrawable pillBg = new GradientDrawable();
            pillBg.setColor(0x28FFFFFF);
            pillBg.setCornerRadius(dp(12));
            modePill.setBackground(pillBg);
            topRow.addView(modePill, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

            View spacer = new View(context);
            topRow.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

            final android.graphics.Paint iconPaint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            iconPaint.setColor(0xF0FFFFFF);
            iconPaint.setStyle(android.graphics.Paint.Style.FILL);
            final android.graphics.Path playPath = new android.graphics.Path();
            playPauseIcon = new View(context) {
                @Override
                protected void onDraw(Canvas canvas) {
                    float cx = getWidth() / 2f;
                    float cy = getHeight() / 2f;
                    if (isPlayingPreview) {
                        float barW = dp(2.6f);
                        float barH = dp(10.5f);
                        float gap = dp(3.4f);
                        float r = dp(1.2f);
                        canvas.drawRoundRect(cx - gap / 2f - barW, cy - barH / 2f, cx - gap / 2f, cy + barH / 2f, r, r, iconPaint);
                        canvas.drawRoundRect(cx + gap / 2f, cy - barH / 2f, cx + gap / 2f + barW, cy + barH / 2f, r, r, iconPaint);
                    } else {
                        playPath.rewind();
                        float s = dp(5.4f);
                        float ox = dp(1f);
                        playPath.moveTo(cx - s * 0.7f + ox, cy - s);
                        playPath.lineTo(cx + s + ox, cy);
                        playPath.lineTo(cx - s * 0.7f + ox, cy + s);
                        playPath.close();
                        canvas.drawPath(playPath, iconPaint);
                    }
                }
            };
            GradientDrawable btnBg = new GradientDrawable();
            btnBg.setColor(0x28FFFFFF);
            btnBg.setShape(GradientDrawable.OVAL);
            playPauseIcon.setBackground(btnBg);
            topRow.addView(playPauseIcon, LayoutHelper.createLinear(32, 32));
            card.addView(topRow, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP));

            // Subtle centered play indicator when paused
            final android.graphics.Path bigPlayPath = new android.graphics.Path();
            centerPauseOverlay = new View(context) {
                @Override
                protected void onDraw(Canvas canvas) {
                    float cx = getWidth() / 2f;
                    float cy = getHeight() / 2f;
                    bigPlayPath.rewind();
                    float s = dp(8.5f);
                    float ox = dp(1.5f);
                    bigPlayPath.moveTo(cx - s * 0.7f + ox, cy - s);
                    bigPlayPath.lineTo(cx + s + ox, cy);
                    bigPlayPath.lineTo(cx - s * 0.7f + ox, cy + s);
                    bigPlayPath.close();
                    canvas.drawPath(bigPlayPath, iconPaint);
                }
            };
            GradientDrawable centerBg = new GradientDrawable();
            centerBg.setColor(0x44000000);
            centerBg.setShape(GradientDrawable.OVAL);
            centerBg.setStroke(dp(1), 0x2AFFFFFF);
            centerPauseOverlay.setBackground(centerBg);
            centerPauseOverlay.setAlpha(0f);
            centerPauseOverlay.setScaleX(0.8f);
            centerPauseOverlay.setScaleY(0.8f);
            card.addView(centerPauseOverlay, LayoutHelper.createFrame(44, 44, Gravity.CENTER, 0, 0, 0, 14));

            FrameLayout barRow = new FrameLayout(context);
            barRow.setClipChildren(false);
            barRow.setClipToPadding(false);

            seekBarView = new View(context) {
                @Override
                protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                    super.onSizeChanged(w, h, oldw, oldh);
                    if (w > 0 && h > 0) {
                        seekBar.setSize(w, h);
                        seekBar.setProgress(currentProgress);
                    }
                }

                @Override
                protected void onDraw(Canvas canvas) {
                    seekBar.setPlaying(isPlayingPreview);
                    seekBar.draw(canvas, this);
                }

                @Override
                public boolean onTouchEvent(MotionEvent event) {
                    int act = event.getAction();
                    if (act == MotionEvent.ACTION_DOWN) {
                        isDragging = true;
                    } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                        isDragging = false;
                    }
                    if (seekBar.onTouch(act, event.getX(), event.getY())) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                        invalidate();
                        return true;
                    }
                    return super.onTouchEvent(event);
                }
            };

            seekBar = new VideoPlayerSeekBar(seekBarView);
            seekBar.setHorizontalPadding(dp(4));
            seekBar.setColors(0x33FFFFFF, 0x4DFFFFFF, Color.WHITE, Color.WHITE, Color.WHITE, 0x59FFFFFF);
            seekBar.setBufferedProgress(0.82f);
            seekBar.setProgress(currentProgress);
            seekBar.setPlaying(true);
            seekBar.setDelegate(new VideoPlayerSeekBar.SeekBarDelegate() {
                @Override
                public void onSeekBarDrag(float progress) {
                    currentProgress = progress;
                    isDragging = false;
                    updateTimeText();
                }

                @Override
                public void onSeekBarContinuousDrag(float progress) {
                    currentProgress = progress;
                    updateTimeText();
                }
            });

            timeView = new TextView(context);
            timeView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f);
            timeView.setTypeface(AndroidUtilities.bold());
            timeView.setTextColor(0xCCFFFFFF);
            timeView.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);

            barRow.addView(seekBarView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 48, Gravity.CENTER_VERTICAL | Gravity.START, 10, 0, 84, 0));
            barRow.addView(timeView, LayoutHelper.createFrame(74, 48, Gravity.CENTER_VERTICAL | Gravity.END, 0, 0, 14, 0));
            card.addView(barRow, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 52, Gravity.BOTTOM, 0, 0, 0, 6));

            card.setOnClickListener(v -> {
                isPlayingPreview = !isPlayingPreview;
                seekBar.setPlaying(isPlayingPreview);
                updatePlaybackUi(true);
                seekBarView.invalidate();
                if (isPlayingPreview) {
                    lastTickMs = 0L;
                    removeCallbacks(playbackTicker);
                    postOnAnimation(playbackTicker);
                } else {
                    removeCallbacks(playbackTicker);
                }
            });

            addView(card, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 148));
            updateTimeText();
            updateModePill();
            updatePlaybackUi(false);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (isPlayingPreview) {
                lastTickMs = 0L;
                removeCallbacks(playbackTicker);
                postOnAnimation(playbackTicker);
            }
        }

        @Override
        protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            removeCallbacks(playbackTicker);
            lastTickMs = 0L;
        }

        private void updateTimeText() {
            int sec = Math.min(16, Math.max(0, Math.round(currentProgress * 16f)));
            timeView.setText(String.format(java.util.Locale.US, "00:%02d / 00:16", sec));
        }

        private void updateModePill() {
            int eff = VideoSeekBarConfig.getEffectiveStyle();
            String label;
            if (eff == VideoSeekBarConfig.MODE_WAVY) {
                label = getString(R.string.OEAppearancePlayerVideoSeekbarWavy) + " · " + VideoSeekBarConfig.getEffectiveThicknessDp() + " dp";
            } else if (eff == VideoSeekBarConfig.MODE_MD3) {
                label = getString(R.string.OEAppearancePlayerVideoSeekbarMd3) + " · " + VideoSeekBarConfig.getEffectiveThicknessDp() + " dp";
            } else {
                label = getString(R.string.OEAppearancePlayerVideoSeekbarDefault);
            }
            modePill.setText(label);
        }

        private void updatePlaybackUi(boolean animate) {
            playPauseIcon.invalidate();
            float targetAlpha = isPlayingPreview ? 0f : 1f;
            float targetScale = isPlayingPreview ? 0.8f : 1f;
            if (animate) {
                centerPauseOverlay.animate().cancel();
                centerPauseOverlay.animate()
                        .alpha(targetAlpha)
                        .scaleX(targetScale)
                        .scaleY(targetScale)
                        .setDuration(180)
                        .setInterpolator(new DecelerateInterpolator(1.5f))
                        .start();
            } else {
                centerPauseOverlay.setAlpha(targetAlpha);
                centerPauseOverlay.setScaleX(targetScale);
                centerPauseOverlay.setScaleY(targetScale);
            }
        }

        public void invalidateSeekBar() {
            updateModePill();
            seekBar.setPlaying(isPlayingPreview);
            seekBarView.invalidate();
        }
    }

    private class InlineChipsCell extends LinearLayout {

        private final TextView titleView;
        private final LinearLayout chipsRow;
        private final View dividerView;

        public InlineChipsCell(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setPadding(dp(16), dp(12), dp(16), 0);

            titleView = new TextView(context);
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            titleView.setTypeface(AndroidUtilities.bold());
            titleView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
            addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

            chipsRow = new LinearLayout(context);
            chipsRow.setOrientation(HORIZONTAL);
            addView(chipsRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 36, 0, 0, 0, 12));

            dividerView = new View(context);
            dividerView.setBackgroundColor(getThemedColor(Theme.key_divider));
            addView(dividerView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1));
        }

        public void bind(String title, String[] labels, int selectedIndex, boolean showDivider, Utilities.Callback<Integer> onSelect) {
            titleView.setText(title);
            titleView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
            dividerView.setVisibility(showDivider ? VISIBLE : GONE);
            dividerView.setBackgroundColor(getThemedColor(Theme.key_divider));

            chipsRow.removeAllViews();
            int accent = getThemedColor(Theme.key_featuredStickers_addButton);
            int activeText = getThemedColor(Theme.key_featuredStickers_buttonText);
            int inactiveText = getThemedColor(Theme.key_windowBackgroundWhiteBlackText);
            boolean isDark = Theme.isCurrentThemeDark();
            int inactiveBg = ColorUtils.setAlphaComponent(isDark ? Color.WHITE : Color.BLACK, isDark ? 22 : 14);

            for (int i = 0; i < labels.length; i++) {
                final int idx = i;
                boolean selected = idx == selectedIndex;
                TextView chip = new TextView(getContext());
                chip.setText(labels[i]);
                chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f);
                chip.setTypeface(selected ? AndroidUtilities.bold() : AndroidUtilities.getTypeface(AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM));
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setEllipsize(TextUtils.TruncateAt.END);
                chip.setPadding(dp(6), 0, dp(6), 0);
                chip.setTextColor(selected ? activeText : inactiveText);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(selected ? accent : inactiveBg);
                bg.setCornerRadius(dp(14));
                chip.setBackground(bg);
                chip.setOnClickListener(v -> {
                    if (idx != selectedIndex && onSelect != null) {
                        onSelect.run(idx);
                    }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (i > 0) {
                    lp.leftMargin = dp(6);
                }
                chipsRow.addView(chip, lp);
            }
        }
    }

    private class ListAdapter extends BaseListAdapter {

        public ListAdapter(Context context) {
            super(context);
        }

        @Override
        protected boolean isSectionContent(int viewType) {
            if (viewType == TYPE_SLIDER || viewType == TYPE_CHIPS || viewType == TYPE_COLLAPSIBLE_HEADER) {
                return true;
            }
            if (viewType == TYPE_VIDEO_PREVIEW) {
                return false;
            }
            return super.isSectionContent(viewType);
        }

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            int type = holder.getItemViewType();
            if (type == TYPE_VIDEO_PREVIEW || type == TYPE_SLIDER || type == TYPE_CHIPS) {
                return false;
            }
            return type == TYPE_CHECK || type == TYPE_SETTINGS || type == TYPE_DETAIL_SETTINGS || type == TYPE_COLLAPSIBLE_HEADER || super.isEnabled(holder);
        }

        @Override
        public int getItemViewType(int position) {
            if (position == videoPreviewRow) {
                return TYPE_VIDEO_PREVIEW;
            } else if (position == videoSeekbarModeRow || position == videoSeekbarIndicatorRow) {
                return TYPE_CHIPS;
            } else if (position == appearanceHeaderRow || position == videoSeekbarHeaderRow
                    || position == musicSeekbarHeaderRow || position == chatSeekbarHeaderRow
                    || position == lyricsHeaderRow || position == recognitionHeaderRow
                    || position == audioHeaderRow) {
                return TYPE_HEADER;
            } else if (position == seekbarThicknessRow || position == seekbarWaveAmplitudeRow
                    || position == seekbarWaveSpeedRow || position == videoSeekbarThicknessRow
                    || position == videoSeekbarWaveAmplitudeRow || position == videoSeekbarWaveSpeedRow) {
                return TYPE_SLIDER;
            } else if (position == swipeTrackRow || position == cropCoverRow || position == keepScreenOnRow
                    || position == seekbarWavyRow || position == miniPlayerWavyRow
                    || position == chatMediaSeekbarRow || position == classicPlayerSeekbarRow
                    || position == pauseOnMuteRow || position == resumeOnBluetoothRow
                    || position == lyricsAudioRecognitionRow || position == songrecFetchCoverRow
                    || position == songrecBackgroundRecognitionRow || position == lyricsExperimentalRow
                    || position == lyricsTranslateRow || position == lyricsAutoscrollRow || position == crossfadeRow) {
                return TYPE_CHECK;
            } else if (position == bgStyleRow || position == colorStyleRow || position == monetPaletteRow
                    || position == coverShapeRow || position == miniCoverShapeRow
                    || position == actionButtonsRow || position == seekbarIndicatorRow
                    || position == mediaSeekbarStyleRow || position == mediaSeekbarIndicatorRow
                    || position == videoSeekbarModeRow || position == videoSeekbarIndicatorRow
                    || position == lyricsStyleRow || position == lyricsSourcesRow || position == lyricsPriorityRow
                    || position == lyricsAlignmentRow || position == lyricsTextSizeRow
                    || position == crossfadeDurationRow || position == playlistsRow || position == sleepTimerRow) {
                return TYPE_SETTINGS;
            } else if (position == appearanceShadowRow || position == videoSeekbarShadowRow
                    || position == musicSeekbarShadowRow || position == chatSeekbarShadowRow
                    || position == lyricsShadowRow || position == recognitionShadowRow
                    || position == audioShadowRow) {
                return TYPE_SHADOW;
            }
            return TYPE_SETTINGS;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == TYPE_VIDEO_PREVIEW) {
                videoPreviewCell = new VideoSeekBarPreviewCell(mContext);
                videoPreviewCell.setLayoutParams(new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
                return new RecyclerListView.Holder(videoPreviewCell);
            }
            if (viewType == TYPE_CHIPS) {
                InlineChipsCell cell = new InlineChipsCell(mContext);
                cell.setLayoutParams(new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
                return new RecyclerListView.Holder(cell);
            }
            if (viewType == TYPE_SLIDER) {
                SlideIntChooseView cell = new SlideIntChooseView(mContext, getResourceProvider());
                cell.setLayoutParams(new RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT));
                return new RecyclerListView.Holder(cell);
            }
            return super.onCreateViewHolder(parent, viewType);
        }

        @Override
        public void onBindViewHolder(RecyclerView.ViewHolder holder, int position, boolean partial) {
            int type = holder.getItemViewType();
            if (type == TYPE_VIDEO_PREVIEW) {
                ((VideoSeekBarPreviewCell) holder.itemView).invalidateSeekBar();
            } else if (type == TYPE_CHIPS) {
                InlineChipsCell cell = (InlineChipsCell) holder.itemView;
                if (position == videoSeekbarModeRow) {
                    String[] labels = {
                            getString(R.string.OEPlayerVideoChipMusic),
                            getString(R.string.OEPlayerVideoChipClassic),
                            "MD3",
                            getString(R.string.OEPlayerVideoChipWave)
                    };
                    boolean hasMore = videoSeekbarIndicatorRow != -1 || videoSeekbarThicknessRow != -1;
                    cell.bind(getString(R.string.OEAppearancePlayerVideoSeekbarMode), labels, VideoSeekBarConfig.getMode(), hasMore, which -> {
                        VideoSeekBarConfig.setMode(which);
                        updateRows();
                        if (listAdapter != null) listAdapter.notifyDataSetChanged();
                        notifyVideoSeekbarChanged();
                    });
                } else if (position == videoSeekbarIndicatorRow) {
                    String[] labels = {
                            getString(R.string.OEPlayerSeekbarIndicatorDot),
                            getString(R.string.OEPlayerSeekbarIndicatorBar),
                            getString(R.string.OEPlayerSeekbarIndicatorNone)
                    };
                    cell.bind(getString(R.string.OEAppearancePlayerVideoSeekbarIndicator), labels, VideoSeekBarConfig.getIndicator(), false, which -> {
                        VideoSeekBarConfig.setIndicator(which);
                        if (listAdapter != null) listAdapter.notifyItemChanged(videoSeekbarIndicatorRow);
                        notifyVideoSeekbarChanged();
                    });
                }
            } else if (type == TYPE_SLIDER) {
                if (position == seekbarThicknessRow) {
                    SlideIntChooseView cell = (SlideIntChooseView) holder.itemView;
                    SlideIntChooseView.Options options = SlideIntChooseView.Options.make(0, 2, 16, val -> val + " dp");
                    String thickLabel = getString(R.string.OEPlayerSeekbarThickness);
                    options.toString = (typ, val) -> typ == 0 ? (thickLabel + ": " + val + " dp") : (val + " dp");
                    cell.setLabel(thickLabel);
                    cell.set(AppearanceConfig.playerSeekbarThickness(), options, newValue -> {
                        AppearanceConfig.playerSeekbarThickness.setConfigInt(newValue);
                        refreshPlayerUi();
                        notifyVideoSeekbarChanged();
                    });
                } else if (position == seekbarWaveAmplitudeRow) {
                    SlideIntChooseView cell = (SlideIntChooseView) holder.itemView;
                    SlideIntChooseView.Options options = SlideIntChooseView.Options.make(0, 1, 16, val -> val + " dp");
                    options.toString = (typ, val) -> typ == 0 ? (getString(R.string.OEPlayerWaveAmplitude) + ": " + val + " dp") : (val + " dp");
                    cell.setLabel(getString(R.string.OEPlayerWaveAmplitude));
                    cell.set(AppearanceConfig.playerWaveAmplitude(), options, newValue -> {
                        AppearanceConfig.playerWaveAmplitude.setConfigInt(newValue);
                        refreshPlayerUi();
                        notifyVideoSeekbarChanged();
                    });
                } else if (position == seekbarWaveSpeedRow) {
                    SlideIntChooseView cell = (SlideIntChooseView) holder.itemView;
                    SlideIntChooseView.Options options = SlideIntChooseView.Options.make(0, 1, 20, String::valueOf);
                    options.toString = (typ, val) -> typ == 0 ? (getString(R.string.OEPlayerWaveSpeed) + ": " + val) : String.valueOf(val);
                    cell.setLabel(getString(R.string.OEPlayerWaveSpeed));
                    cell.set(AppearanceConfig.playerWaveSpeed(), options, newValue -> {
                        AppearanceConfig.playerWaveSpeed.setConfigInt(newValue);
                        refreshPlayerUi();
                        notifyVideoSeekbarChanged();
                    });
                } else if (position == videoSeekbarThicknessRow) {
                    SlideIntChooseView cell = (SlideIntChooseView) holder.itemView;
                    SlideIntChooseView.Options options = SlideIntChooseView.Options.make(0, 2, 10, val -> val + " dp");
                    String thickLabel = getString(R.string.OEAppearancePlayerVideoSeekbarThickness);
                    options.toString = (typ, val) -> typ == 0 ? (thickLabel + ": " + val + " dp") : (val + " dp");
                    cell.setLabel(thickLabel);
                    int curThick = Math.max(2, Math.min(10, VideoSeekBarConfig.getThicknessDp()));
                    cell.set(curThick, options, newValue -> {
                        VideoSeekBarConfig.setThicknessDp(newValue);
                        notifyVideoSeekbarChanged();
                    });
                } else if (position == videoSeekbarWaveAmplitudeRow) {
                    SlideIntChooseView cell = (SlideIntChooseView) holder.itemView;
                    SlideIntChooseView.Options options = SlideIntChooseView.Options.make(0, 1, 8, val -> val + " dp");
                    String ampLabel = getString(R.string.OEAppearancePlayerVideoWaveAmplitude);
                    options.toString = (typ, val) -> typ == 0 ? (ampLabel + ": " + val + " dp") : (val + " dp");
                    cell.setLabel(ampLabel);
                    int curAmp = Math.max(1, Math.min(8, VideoSeekBarConfig.getAmplitudeDp()));
                    cell.set(curAmp, options, newValue -> {
                        VideoSeekBarConfig.setAmplitudeDp(newValue);
                        notifyVideoSeekbarChanged();
                    });
                } else if (position == videoSeekbarWaveSpeedRow) {
                    SlideIntChooseView cell = (SlideIntChooseView) holder.itemView;
                    SlideIntChooseView.Options options = SlideIntChooseView.Options.make(0, 1, 20, String::valueOf);
                    String spdLabel = getString(R.string.OEAppearancePlayerVideoWaveSpeed);
                    options.toString = (typ, val) -> typ == 0 ? (spdLabel + ": " + val) : String.valueOf(val);
                    cell.setLabel(spdLabel);
                    cell.set(VideoSeekBarConfig.getWaveSpeed(), options, newValue -> {
                        VideoSeekBarConfig.setWaveSpeed(newValue);
                        notifyVideoSeekbarChanged();
                    });
                }
            } else if (type == TYPE_HEADER) {
                HeaderCell cell = (HeaderCell) holder.itemView;
                if (position == appearanceHeaderRow) {
                    cell.setText(getString(R.string.OEAppearancePlayerAppearanceHeader));
                } else if (position == videoSeekbarHeaderRow) {
                    cell.setText(getString(R.string.OEPlayerSeekbarsVideoHeader));
                } else if (position == musicSeekbarHeaderRow) {
                    cell.setText(getString(R.string.OEPlayerSeekbarsMusicHeader));
                } else if (position == chatSeekbarHeaderRow) {
                    cell.setText(getString(R.string.OEPlayerSeekbarsChatHeader));
                } else if (position == lyricsHeaderRow) {
                    cell.setText(getString(R.string.OEAppearancePlayerLyricsHeader));
                } else if (position == recognitionHeaderRow) {
                    cell.setText(getString(R.string.OEPlayerLyricsRecognitionHeader));
                } else if (position == audioHeaderRow) {
                    cell.setText(getString(R.string.OEAppearancePlayerAudioHeader));
                }
            } else if (type == TYPE_CHECK) {
                TextCheckCell cell = (TextCheckCell) holder.itemView;
                if (position == swipeTrackRow) {
                    cell.setTextAndCheck(getString(R.string.OEAppearancePlayerSwipeTrack), AppearanceConfig.playerSwipeTrack(), true);
                } else if (position == cropCoverRow) {
                    cell.setTextAndCheck(getString(R.string.OEAppearancePlayerCropCover), AppearanceConfig.playerCropCover(), true);
                } else if (position == keepScreenOnRow) {
                    cell.setTextAndCheck(getString(R.string.OEAppearancePlayerKeepScreenOn), AppearanceConfig.playerKeepScreenOn(), false);
                } else if (position == seekbarWavyRow) {
                    cell.setTextAndCheck(getString(R.string.OEPlayerShowWave), isPlayerSeekbarWavy(), true);
                } else if (position == miniPlayerWavyRow) {
                    cell.setTextAndCheck(getString(R.string.OEPlayerMiniWavy), AppearanceConfig.playerMiniWavy(), false);
                } else if (position == chatMediaSeekbarRow) {
                    cell.setTextAndCheck(getString(R.string.OEAppearancePlayerChatSeekbar), AppearanceConfig.chatMediaSeekbarEnabled(), true);
                } else if (position == classicPlayerSeekbarRow) {
                    boolean hasMore = mediaSeekbarStyleRow != -1;
                    cell.setTextAndCheck(getString(R.string.OEAppearancePlayerClassicSeekbar), AppearanceConfig.classicPlayerSeekbarEnabled(), hasMore);
                } else if (position == pauseOnMuteRow) {
                    cell.setTextAndCheck(getString(R.string.OEAppearancePlayerPauseOnMute), AppearanceConfig.playerPauseOnMute(), true);
                } else if (position == resumeOnBluetoothRow) {
                    cell.setTextAndCheck(getString(R.string.OEAppearancePlayerResumeOnBluetooth), AppearanceConfig.playerResumeOnBluetooth(), true);
                } else if (position == lyricsAudioRecognitionRow) {
                    boolean hasMore = songrecFetchCoverRow != -1;
                    cell.setTextAndCheck(getString(R.string.OEAppearancePlayerLyricsAudioRecognition), AppearanceConfig.playerLyricsAudioRecognition(), hasMore);
                } else if (position == songrecFetchCoverRow) {
                    cell.setTextAndCheck(getString(R.string.OEAppearanceSongrecFetchCover), AppearanceConfig.songrecFetchCover(), true);
                } else if (position == songrecBackgroundRecognitionRow) {
                    cell.setTextAndCheck(getString(R.string.OEAppearanceSongrecBackgroundRecognition), AppearanceConfig.songrecBackgroundRecognition(), false);
                } else if (position == lyricsExperimentalRow) {
                    cell.setTextAndCheck(getString(R.string.OEAppearancePlayerLyricsExperimental), AppearanceConfig.playerLyricsExperimental(), false);
                } else if (position == lyricsTranslateRow) {
                    cell.setTextAndCheck(getString(R.string.OEAppearancePlayerLyricsTranslate), AppearanceConfig.playerLyricsTranslate(), true);
                } else if (position == lyricsAutoscrollRow) {
                    cell.setTextAndCheck(getString(R.string.OEAppearancePlayerLyricsAutoScroll), AppearanceConfig.playerLyricsAutoScroll(), true);
                } else if (position == crossfadeRow) {
                    cell.setTextAndCheck(getString(R.string.OEAppearancePlayerCrossfade), AppearanceConfig.playerCrossfade(), true);
                }
            } else if (type == TYPE_SETTINGS) {
                TextSettingsCell cell = (TextSettingsCell) holder.itemView;
                cell.setIcon(0);
                if (position == bgStyleRow) {
                    int bgStyle = AppearanceConfig.playerBackgroundStyle();
                    String bgStyleName = bgStyle == 1 ? getString(R.string.OEAppearancePlayerBackgroundStyleBlur) : bgStyle == 2 ? getString(R.string.OEAppearancePlayerBackgroundStyleGradient) : getString(R.string.OEAppearancePlayerBackgroundStyleTheme);
                    cell.setTextAndValue(getString(R.string.OEAppearancePlayerBackgroundStyle), bgStyleName, true);
                } else if (position == actionButtonsRow) {
                    String active = AppearanceConfig.playerActionButtons();
                    String[] parts = (active != null && !active.isEmpty()) ? active.split(",") : new String[]{"speed", "lyrics", "playlist", "sleep", "queue"};
                    List<String> names = new ArrayList<>();
                    for (String raw : parts) {
                        String a = raw.trim();
                        if ("speed".equals(a)) names.add(getString(R.string.OEPlayerSpeed));
                        else if ("lyrics".equals(a)) names.add(getString(R.string.OEPlayerLyrics));
                        else if ("playlist".equals(a)) names.add(getString(R.string.AudioAddToPlaylist));
                        else if ("sleep".equals(a)) names.add(getString(R.string.OEAppearancePlayerSleepTimer));
                        else if ("queue".equals(a)) names.add(getString(R.string.OEPlayerQueue));
                        else if ("share".equals(a)) names.add(getString(R.string.Forward));
                        else if ("like".equals(a)) names.add(getString(R.string.AudioSaveToMyProfile));
                    }
                    String summary;
                    if (names.size() <= 2) {
                        summary = TextUtils.join(", ", names);
                    } else {
                        summary = names.get(0) + ", " + names.get(1) + " +" + (names.size() - 2);
                    }
                    cell.setTextAndValue(getString(R.string.OEPlayerActionButtons), summary, true);
                } else if (position == seekbarIndicatorRow) {
                    int ind = AppearanceConfig.playerSeekbarIndicator();
                    String indName = ind == 1 ? getString(R.string.OEPlayerSeekbarIndicatorBar) : ind == 2 ? getString(R.string.OEPlayerSeekbarIndicatorNone) : getString(R.string.OEPlayerSeekbarIndicatorDot);
                    cell.setTextAndValue(getString(R.string.OEPlayerSeekbarIndicator), indName, true);
                } else if (position == mediaSeekbarStyleRow) {
                    int style = AppearanceConfig.mediaSeekbarStyle();
                    String styleName = style == 1 ? getString(R.string.OEAppearancePlayerSeekbarStraight) : getString(R.string.OEAppearancePlayerSeekbarWavy);
                    cell.setTextAndValue(getString(R.string.OEAppearancePlayerMediaSeekbarStyle), styleName, true);
                } else if (position == mediaSeekbarIndicatorRow) {
                    int ind = AppearanceConfig.mediaSeekbarIndicator();
                    String indName = ind == 1 ? getString(R.string.OEPlayerSeekbarIndicatorDot) : ind == 2 ? getString(R.string.OEPlayerSeekbarIndicatorNone) : getString(R.string.OEPlayerSeekbarIndicatorBar);
                    cell.setTextAndValue(getString(R.string.OEAppearancePlayerMediaSeekbarIndicator), indName, false);
                } else if (position == videoSeekbarModeRow) {
                    int mode = VideoSeekBarConfig.getMode();
                    String modeName;
                    if (mode == VideoSeekBarConfig.MODE_DEFAULT) {
                        modeName = getString(R.string.OEAppearancePlayerVideoSeekbarDefault);
                    } else if (mode == VideoSeekBarConfig.MODE_MD3) {
                        modeName = getString(R.string.OEAppearancePlayerVideoSeekbarMd3);
                    } else if (mode == VideoSeekBarConfig.MODE_WAVY) {
                        modeName = getString(R.string.OEAppearancePlayerVideoSeekbarWavy);
                    } else {
                        modeName = getString(R.string.OEAppearancePlayerVideoSeekbarFollowAudio);
                    }
                    boolean hasMore = videoSeekbarIndicatorRow != -1 || videoSeekbarThicknessRow != -1;
                    cell.setTextAndValue(getString(R.string.OEAppearancePlayerVideoSeekbarMode), modeName, hasMore);
                } else if (position == videoSeekbarIndicatorRow) {
                    int ind = VideoSeekBarConfig.getIndicator();
                    String indName = ind == VideoSeekBarConfig.INDICATOR_BAR ? getString(R.string.OEPlayerSeekbarIndicatorBar)
                            : ind == VideoSeekBarConfig.INDICATOR_HIDDEN ? getString(R.string.OEPlayerSeekbarIndicatorNone)
                            : getString(R.string.OEPlayerSeekbarIndicatorDot);
                    cell.setTextAndValue(getString(R.string.OEAppearancePlayerVideoSeekbarIndicator), indName, false);
                } else if (position == colorStyleRow) {
                    int colorStyle = AppearanceConfig.playerColorStyle();
                    String colorName = colorStyle == 1 ? getString(R.string.OEAppearancePlayerColorStyleTheme) : getString(R.string.OEAppearancePlayerColorStyleCover);
                    cell.setTextAndValue(getString(R.string.OEAppearancePlayerColorStyle), colorName, true);
                } else if (position == monetPaletteRow) {
                    int p = AppearanceConfig.monetPaletteStyle();
                    int resId;
                    switch (p) {
                        case AppearanceConfig.MONET_PALETTE_FOLLOW_THEME: resId = R.string.MonetPaletteFollowTheme; break;
                        case AppearanceConfig.MONET_PALETTE_NEUTRAL: resId = R.string.MonetPaletteNeutral; break;
                        case AppearanceConfig.MONET_PALETTE_VIBRANT: resId = R.string.MonetPaletteVibrant; break;
                        case AppearanceConfig.MONET_PALETTE_EXPRESSIVE: resId = R.string.MonetPaletteExpressive; break;
                        case AppearanceConfig.MONET_PALETTE_RAINBOW: resId = R.string.MonetPaletteRainbow; break;
                        case AppearanceConfig.MONET_PALETTE_FRUIT_SALAD: resId = R.string.MonetPaletteFruitSalad; break;
                        case AppearanceConfig.MONET_PALETTE_MONOCHROME: resId = R.string.MonetPaletteMonochrome; break;
                        case AppearanceConfig.MONET_PALETTE_FIDELITY: resId = R.string.MonetPaletteFidelity; break;
                        case AppearanceConfig.MONET_PALETTE_CONTENT: resId = R.string.MonetPaletteContent; break;
                        default: resId = R.string.MonetPaletteTonalSpot; break;
                    }
                    cell.setTextAndValue(getString(R.string.MonetPaletteHeader), getString(resId), true);
                } else if (position == coverShapeRow) {
                    int shapeMode = AppearanceConfig.playerCoverShape();
                    String shapeStr;
                    if (shapeMode == AppearanceConfig.COVER_SHAPE_DISABLED) {
                        shapeStr = getString(R.string.OEAppearancePlayerCoverShapeDisabled);
                    } else if (shapeMode == AppearanceConfig.COVER_SHAPE_CYCLE) {
                        shapeStr = getString(R.string.OEAppearancePlayerCoverShapeCycle);
                    } else if (shapeMode == AppearanceConfig.COVER_SHAPE_RANDOM) {
                        shapeStr = getString(R.string.OEAppearancePlayerCoverShapeRandom);
                    } else if (shapeMode >= 0 && shapeMode < Md3AvatarShapes.SHAPE_NAMES.length) {
                        shapeStr = Md3AvatarShapes.SHAPE_NAMES[shapeMode];
                    } else {
                        shapeStr = getString(R.string.OEAppearancePlayerCoverShapeCycle);
                    }
                    cell.setTextAndValue(getString(R.string.OEAppearancePlayerCoverShape), shapeStr, true);
                } else if (position == miniCoverShapeRow) {
                    int shapeMode = AppearanceConfig.playerMiniCoverShape();
                    String shapeStr;
                    if (shapeMode == AppearanceConfig.COVER_SHAPE_FOLLOW) {
                        shapeStr = getString(R.string.OEAppearancePlayerCoverShapeFollow);
                    } else if (shapeMode == AppearanceConfig.COVER_SHAPE_DISABLED) {
                        shapeStr = getString(R.string.OEAppearancePlayerCoverShapeDisabled);
                    } else if (shapeMode == AppearanceConfig.COVER_SHAPE_CYCLE) {
                        shapeStr = getString(R.string.OEAppearancePlayerCoverShapeCycle);
                    } else if (shapeMode == AppearanceConfig.COVER_SHAPE_RANDOM) {
                        shapeStr = getString(R.string.OEAppearancePlayerCoverShapeRandom);
                    } else if (shapeMode >= 0 && shapeMode < Md3AvatarShapes.SHAPE_NAMES.length) {
                        shapeStr = Md3AvatarShapes.SHAPE_NAMES[shapeMode];
                    } else {
                        shapeStr = getString(R.string.OEAppearancePlayerCoverShapeFollow);
                    }
                    cell.setTextAndValue(getString(R.string.OEAppearancePlayerMiniCoverShape), shapeStr, true);
                } else if (position == lyricsStyleRow) {
                    String styleName = PlayerStyle.isExpressiveLyrics()
                            ? getString(R.string.OEAppearancePlayerLyricsStyleExpressive)
                            : getString(R.string.OEAppearancePlayerLyricsStyleStandard);
                    cell.setTextAndValue(getString(R.string.OEAppearancePlayerLyricsStyle), styleName, true);
                } else if (position == lyricsSourcesRow) {
                    cell.setTextAndValue(getString(R.string.OEAppearancePlayerLyricsSources), getString(R.string.OEAppearancePlayerLyricsSourcesDesc), true);
                } else if (position == lyricsPriorityRow) {
                    cell.setTextAndValue(getString(R.string.OEAppearancePlayerLyricsPriority), getString(R.string.OEAppearancePlayerLyricsPriorityDesc), true);
                } else if (position == lyricsAlignmentRow) {
                    int alignMode = AppearanceConfig.playerLyricsAlignment();
                    String alignName = alignMode == 0 ? getString(R.string.OEAppearancePlayerLyricsAlignmentCenter) : getString(R.string.OEAppearancePlayerLyricsAlignmentLeft);
                    cell.setTextAndValue(getString(R.string.OEAppearancePlayerLyricsAlignment), alignName, true);
                } else if (position == lyricsTextSizeRow) {
                    int textSizeMode = AppearanceConfig.playerLyricsTextSize();
                    String textSizeName = textSizeMode == 0 ? getString(R.string.OEAppearancePlayerLyricsTextSizeNormal) : textSizeMode == 2 ? getString(R.string.OEAppearancePlayerLyricsTextSizeHuge) : getString(R.string.OEAppearancePlayerLyricsTextSizeLarge);
                    cell.setTextAndValue(getString(R.string.OEAppearancePlayerLyricsTextSize), textSizeName, true);
                } else if (position == crossfadeDurationRow) {
                    int fadeIn = AppearanceConfig.playerCrossfadeFadeInDuration();
                    int fadeOut = AppearanceConfig.playerCrossfadeFadeOutDuration();
                    String summary = LocaleController.formatPluralString("Seconds", fadeIn) + " · " + LocaleController.formatPluralString("Seconds", fadeOut);
                    cell.setTextAndValue(getString(R.string.OEAppearancePlayerCrossfadeDuration), summary, true);
                } else if (position == playlistsRow) {
                    cell.setTextAndValue(getString(R.string.OEPlayerLocalPlaylists), getString(R.string.OEPlayerLocalPlaylistsDesc), true);
                } else if (position == sleepTimerRow) {
                    SleepTimer timer = SleepTimer.getInstance();
                    String timerStatus = timer.isRunning() ? timer.getFormattedRemaining() : getString(R.string.OEAppearancePlayerSleepTimerOff);
                    cell.setTextAndValue(getString(R.string.OEAppearancePlayerSleepTimer), timerStatus, false);
                }
            }
        }
    }

    private void showLyricsStyleDialog() {
        if (getContext() == null) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(getContext(), getResourceProvider());
        builder.setTitle(getString(R.string.OEAppearancePlayerLyricsStyle));

        LinearLayout container = new LinearLayout(getContext());
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(20), dp(4), dp(20), dp(8));

        TextView descView = new TextView(getContext());
        descView.setText(getString(R.string.OEAppearancePlayerLyricsStyleDesc));
        descView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        descView.setLineSpacing(0, 1.2f);
        descView.setTextColor(Theme.getColor(Theme.key_dialogTextGray2, getResourceProvider()));
        descView.setPadding(dp(4), 0, dp(4), dp(12));
        container.addView(descView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        int currentStyle = PlayerStyle.lyricsStyle();
        int accent = Theme.getColor(Theme.key_featuredStickers_addButton, getResourceProvider());
        int textColor = Theme.getColor(Theme.key_dialogTextBlack, getResourceProvider());
        boolean isDark = Theme.isCurrentThemeDark();
        String[] labels = {
                getString(R.string.OEAppearancePlayerLyricsStyleStandard),
                getString(R.string.OEAppearancePlayerLyricsStyleExpressive)
        };
        int[] values = {
                PlayerStyle.LYRICS_STYLE_STANDARD,
                PlayerStyle.LYRICS_STYLE_EXPRESSIVE
        };

        final AlertDialog[] dialogRef = new AlertDialog[1];
        for (int i = 0; i < labels.length; i++) {
            final int styleValue = values[i];
            boolean selected = currentStyle == styleValue;
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));
            int rowBgColor = selected
                    ? ColorUtils.setAlphaComponent(accent, isDark ? 44 : 28)
                    : Theme.multAlpha(textColor, 0.05f);
            row.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(14), rowBgColor, Theme.multAlpha(accent, 0.16f)));

            TextView label = new TextView(getContext());
            label.setText(labels[i]);
            label.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            if (selected) {
                label.setTypeface(AndroidUtilities.bold());
            }
            label.setTextColor(selected ? accent : textColor);
            row.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            if (selected) {
                TextView check = new TextView(getContext());
                check.setText("✓");
                check.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
                check.setTypeface(AndroidUtilities.bold());
                check.setTextColor(accent);
                check.setPadding(dp(8), 0, 0, 0);
                row.addView(check, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            }

            row.setOnClickListener(v -> {
                AppearanceConfig.playerLyricsStyle.setConfigInt(styleValue);
                refreshPlayerUi();
                if (listAdapter != null) {
                    listAdapter.notifyItemChanged(lyricsStyleRow);
                }
                if (dialogRef[0] != null) {
                    dialogRef[0].dismiss();
                }
            });

            LinearLayout.LayoutParams rowLp = LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, i == 0 ? 0 : 6, 0, 0);
            container.addView(row, rowLp);
        }

        builder.setView(container);
        builder.setNegativeButton(getString(R.string.Cancel), null);
        dialogRef[0] = builder.create();
        showDialog(dialogRef[0]);
    }

    private void showLyricsSourcesDialog() {
        if (getContext() == null) return;
        android.app.Dialog dialog = new android.app.Dialog(getContext());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(16));

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(24));
        bg.setColor(Theme.getColor(Theme.key_dialogBackground));
        root.setBackground(bg);

        TextView title = new TextView(getContext());
        title.setText(getString(R.string.OEAppearancePlayerLyricsSources));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        title.setTypeface(AndroidUtilities.bold());
        title.setPadding(0, 0, 0, dp(14));
        root.addView(title);

        ScrollView scroll = new ScrollView(getContext());
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout container = new LinearLayout(getContext());
        container.setOrientation(LinearLayout.VERTICAL);

        addSourceToggle(container, getString(R.string.OEAppearancePlayerLyricsProviderLrcLib), getString(R.string.OEAppearancePlayerLyricsProviderLrcLibDesc), AppearanceConfig.playerLyricsLrcLib(), val -> {
            AppearanceConfig.playerLyricsLrcLib.setConfigBool(val);
        });

        addSourceToggle(container, getString(R.string.OEAppearancePlayerLyricsProviderKuGou), getString(R.string.OEAppearancePlayerLyricsProviderKuGouDesc), AppearanceConfig.playerLyricsKuGou(), val -> {
            AppearanceConfig.playerLyricsKuGou.setConfigBool(val);
        });

        addSourceToggle(container, getString(R.string.OEAppearancePlayerLyricsProviderBetterLyrics), getString(R.string.OEAppearancePlayerLyricsProviderBetterLyricsDesc), AppearanceConfig.playerLyricsBetterLyrics(), val -> {
            AppearanceConfig.playerLyricsBetterLyrics.setConfigBool(val);
        });

        addSourceToggle(container, getString(R.string.OEAppearancePlayerLyricsProviderPaxsenix), getString(R.string.OEAppearancePlayerLyricsProviderPaxsenixDesc), AppearanceConfig.playerLyricsPaxsenix(), val -> {
            AppearanceConfig.playerLyricsPaxsenix.setConfigBool(val);
        });

        addSourceToggle(container, getString(R.string.OEAppearancePlayerLyricsProviderLyricsPlus), getString(R.string.OEAppearancePlayerLyricsProviderLyricsPlusDesc), AppearanceConfig.playerLyricsLyricsPlus(), val -> {
            AppearanceConfig.playerLyricsLyricsPlus.setConfigBool(val);
        });

        addSourceToggle(container, getString(R.string.OEAppearancePlayerLyricsProviderZemer), getString(R.string.OEAppearancePlayerLyricsProviderZemerDesc), AppearanceConfig.playerLyricsZemer(), val -> {
            AppearanceConfig.playerLyricsZemer.setConfigBool(val);
        });

        TextView note = new TextView(getContext());
        note.setText(getString(R.string.OEAppearancePlayerLyricsNote));
        note.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        note.setTextColor(Theme.getColor(Theme.key_dialogTextGray2));
        note.setPadding(0, dp(14), 0, dp(14));
        container.addView(note);

        scroll.addView(container);
        root.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView closeBtn = new TextView(getContext());
        closeBtn.setText(getString(R.string.Close));
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
        closeBtn.setTextColor(accent != 0 ? accent : 0xff00d2b4);
        closeBtn.setGravity(Gravity.RIGHT);
        closeBtn.setPadding(dp(16), dp(12), dp(12), dp(8));
        closeBtn.setOnClickListener(v -> dialog.dismiss());
        root.addView(closeBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int dialogWidth = Math.min(AndroidUtilities.displaySize.x - dp(32), dp(350));
            dialog.getWindow().setLayout(dialogWidth, dp(500));
        }
        dialog.show();
    }

    private void addSourceToggle(LinearLayout parent, String name, String desc, boolean checked, Utilities.Callback<Boolean> onToggle) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), dp(4), dp(10));

        LinearLayout textCol = new LinearLayout(getContext());
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView nameView = new TextView(getContext());
        nameView.setText(name);
        nameView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        nameView.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        textCol.addView(nameView);

        TextView descView = new TextView(getContext());
        descView.setText(desc);
        descView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        descView.setTextColor(Theme.getColor(Theme.key_dialogTextGray2));
        textCol.addView(descView);

        row.addView(textCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Switch sw = new Switch(getContext());
        sw.setChecked(checked, false);
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        swLp.leftMargin = dp(14);
        swLp.rightMargin = dp(4);
        row.addView(sw, swLp);

        row.setOnClickListener(v -> {
            boolean next = !sw.isChecked();
            sw.setChecked(next, true);
            onToggle.run(next);
        });

        parent.addView(row);
    }

    private void showLyricsPriorityDialog() {
        if (getContext() == null) return;
        android.app.Dialog dialog = new android.app.Dialog(getContext());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(getContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(20), dp(20), dp(16));

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(24));
        bg.setColor(Theme.getColor(Theme.key_dialogBackground));
        root.setBackground(bg);

        TextView title = new TextView(getContext());
        title.setText(getString(R.string.OEAppearancePlayerLyricsPriority));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        title.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
        title.setTypeface(AndroidUtilities.bold());
        root.addView(title);

        TextView desc = new TextView(getContext());
        desc.setText(getString(R.string.OEAppearancePlayerLyricsPriorityDesc));
        desc.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        desc.setTextColor(Theme.getColor(Theme.key_dialogTextGray2));
        desc.setPadding(0, dp(4), 0, dp(12));
        root.addView(desc);

        String currentOrder = AppearanceConfig.playerLyricsProviderOrder();
        final List<String> list = new ArrayList<>();
        for (String s : currentOrder.split(",")) {
            String trimmed = s.trim();
            if (!trimmed.isEmpty()) {
                list.add(trimmed);
            }
        }

        RecyclerView recycler = new RecyclerView(getContext());
        recycler.setLayoutManager(new LinearLayoutManager(getContext()));
        recycler.setOverScrollMode(View.OVER_SCROLL_NEVER);

        class PriorityViewHolder extends RecyclerView.ViewHolder {
            final TextView number;
            final TextView name;
            final ImageView handle;

            PriorityViewHolder(View itemView) {
                super(itemView);
                number = itemView.findViewById(1);
                name = itemView.findViewById(2);
                handle = itemView.findViewById(3);
            }
        }

        final ItemTouchHelper[] touchHelperRef = new ItemTouchHelper[1];

        RecyclerView.Adapter<PriorityViewHolder> adapter = new RecyclerView.Adapter<PriorityViewHolder>() {
            @NonNull
            @Override
            public PriorityViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                LinearLayout row = new LinearLayout(getContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12), dp(10), dp(12), dp(10));

                GradientDrawable rowBg = new GradientDrawable();
                rowBg.setCornerRadius(dp(12));
                rowBg.setColor(Theme.getColor(Theme.key_dialogBackgroundGray));
                row.setBackground(rowBg);

                TextView numView = new TextView(getContext());
                numView.setId(1);
                numView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
                numView.setTypeface(AndroidUtilities.bold());
                numView.setTextColor(Theme.getColor(Theme.key_dialogTextGray2));
                numView.setGravity(Gravity.CENTER);
                row.addView(numView, new LinearLayout.LayoutParams(dp(24), LinearLayout.LayoutParams.WRAP_CONTENT));

                TextView nameView = new TextView(getContext());
                nameView.setId(2);
                nameView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
                nameView.setTypeface(AndroidUtilities.bold());
                nameView.setTextColor(Theme.getColor(Theme.key_dialogTextBlack));
                LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                nameLp.leftMargin = dp(8);
                nameLp.rightMargin = dp(8);
                row.addView(nameView, nameLp);

                ImageView handleView = new ImageView(getContext());
                handleView.setId(3);
                handleView.setImageResource(R.drawable.msg_reorder);
                handleView.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_dialogTextGray2), PorterDuff.Mode.SRC_IN));
                handleView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                handleView.setPadding(dp(4), dp(4), dp(4), dp(4));
                row.addView(handleView, new LinearLayout.LayoutParams(dp(32), dp(32)));

                RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = dp(6);
                row.setLayoutParams(lp);

                return new PriorityViewHolder(row);
            }

            @Override
            public void onBindViewHolder(@NonNull PriorityViewHolder holder, int position) {
                holder.number.setText(String.valueOf(position + 1));
                String providerName = list.get(position);
                holder.name.setText(providerName);
                holder.handle.setOnTouchListener((v, event) -> {
                    if (event.getActionMasked() == MotionEvent.ACTION_DOWN && touchHelperRef[0] != null) {
                        touchHelperRef[0].startDrag(holder);
                    }
                    return false;
                });
            }

            @Override
            public int getItemCount() {
                return list.size();
            }
        };

        ItemTouchHelper touchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder, @NonNull RecyclerView.ViewHolder target) {
                int from = viewHolder.getAdapterPosition();
                int to = target.getAdapterPosition();
                if (from >= 0 && to >= 0 && from < list.size() && to < list.size() && from != to) {
                    Collections.swap(list, from, to);
                    adapter.notifyItemMoved(from, to);
                    adapter.notifyItemChanged(from);
                    adapter.notifyItemChanged(to);
                    return true;
                }
                return false;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
            }

            @Override
            public boolean isLongPressDragEnabled() {
                return true;
            }
        });
        touchHelperRef[0] = touchHelper;
        touchHelper.attachToRecyclerView(recycler);
        recycler.setAdapter(adapter);

        root.addView(recycler, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView doneBtn = new TextView(getContext());
        doneBtn.setText(getString(R.string.Done));
        doneBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        doneBtn.setTypeface(AndroidUtilities.bold());
        int accent = Theme.getColor(Theme.key_featuredStickers_addButton);
        doneBtn.setTextColor(accent != 0 ? accent : 0xff00d2b4);
        doneBtn.setGravity(Gravity.RIGHT);
        doneBtn.setPadding(dp(16), dp(12), dp(8), dp(4));
        doneBtn.setOnClickListener(v -> {
            String newOrder = String.join(",", list);
            AppearanceConfig.playerLyricsProviderOrder.setConfigString(newOrder);
            dialog.dismiss();
            if (listAdapter != null) listAdapter.notifyItemChanged(lyricsPriorityRow);
            BulletinFactory.of(PlayerSettingsActivity.this).createSimpleBulletin(R.drawable.msg_filled_data_music, getString(R.string.Done)).show();
        });
        root.addView(doneBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int dialogWidth = Math.min(AndroidUtilities.displaySize.x - dp(32), dp(350));
            dialog.getWindow().setLayout(dialogWidth, dp(440));
        }
        dialog.show();
    }

    private void refreshPlayerUi() {
        PlayerSheet.onLyricsSettingsChanged();
        org.telegram.messenger.MessageObject mo = org.telegram.messenger.MediaController.getInstance().getPlayingMessageObject();
        org.telegram.messenger.NotificationCenter nc = org.telegram.messenger.NotificationCenter.getInstance(currentAccount);
        nc.postNotificationName(org.telegram.messenger.NotificationCenter.audioInfoLoaded, mo);
        nc.postNotificationName(org.telegram.messenger.NotificationCenter.updateInterfaces, 0);
    }

    private void preloadNow() {
        org.telegram.messenger.MessageObject mo = org.telegram.messenger.MediaController.getInstance().getPlayingMessageObject();
        if (mo != null) PlayerArt.preloadPlaylistAhead(mo);
    }

    private void showSelector(String title, CharSequence[] options, Utilities.Callback<Integer> onSelected) {
        if (getContext() == null) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(getContext(), getResourceProvider());
        builder.setTitle(title);
        builder.setItems(options, (dialog, which) -> {
            onSelected.run(which);
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        showDialog(builder.create());
    }

    private void showCrossfadeDurationDialog() {
        if (getParentActivity() == null) {
            return;
        }
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            // Android 5.0+ MD3 container
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(getString(R.string.OEAppearancePlayerCrossfadeDuration));

        LinearLayout container = new LinearLayout(getParentActivity());
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(20), dp(12), dp(20), dp(8));

        LinearLayout cardsLayout = new LinearLayout(getParentActivity());
        cardsLayout.setOrientation(LinearLayout.HORIZONTAL);
        cardsLayout.setWeightSum(2f);

        int accentColor = Theme.getColor(Theme.key_featuredStickers_addButton, getResourceProvider());
        boolean isDark = Theme.isCurrentThemeDark();
        int cardBg = ColorUtils.setAlphaComponent(accentColor, isDark ? 42 : 28);

        LinearLayout card1 = new LinearLayout(getParentActivity());
        card1.setOrientation(LinearLayout.VERTICAL);
        card1.setGravity(Gravity.CENTER);
        card1.setPadding(dp(14), dp(10), dp(14), dp(10));
        card1.setBackground(Theme.createRoundRectDrawable(dp(12), cardBg));

        TextView titleText1 = new TextView(getParentActivity());
        titleText1.setText(getString(R.string.OEAppearancePlayerCrossfadeFadeIn));
        titleText1.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        titleText1.setGravity(Gravity.CENTER);
        titleText1.setTextColor(Theme.getColor(Theme.key_dialogTextGray2, getResourceProvider()));
        card1.addView(titleText1, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 4));

        TextView valueText1 = new TextView(getParentActivity());
        valueText1.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        valueText1.setTypeface(AndroidUtilities.bold());
        valueText1.setGravity(Gravity.CENTER);
        valueText1.setTextColor(accentColor);
        card1.addView(valueText1);

        LinearLayout card2 = new LinearLayout(getParentActivity());
        card2.setOrientation(LinearLayout.VERTICAL);
        card2.setGravity(Gravity.CENTER);
        card2.setPadding(dp(14), dp(10), dp(14), dp(10));
        card2.setBackground(Theme.createRoundRectDrawable(dp(12), cardBg));

        TextView titleText2 = new TextView(getParentActivity());
        titleText2.setText(getString(R.string.OEAppearancePlayerCrossfadeFadeOut));
        titleText2.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        titleText2.setGravity(Gravity.CENTER);
        titleText2.setTextColor(Theme.getColor(Theme.key_dialogTextGray2, getResourceProvider()));
        card2.addView(titleText2, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 4));

        TextView valueText2 = new TextView(getParentActivity());
        valueText2.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        valueText2.setTypeface(AndroidUtilities.bold());
        valueText2.setGravity(Gravity.CENTER);
        valueText2.setTextColor(accentColor);
        card2.addView(valueText2);

        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp1.rightMargin = dp(6);
        cardsLayout.addView(card1, lp1);

        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp2.leftMargin = dp(6);
        cardsLayout.addView(card2, lp2);

        container.addView(cardsLayout, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 14));

        Md3RangeSlider slider = new Md3RangeSlider(getParentActivity());
        int currentFadeIn = AppearanceConfig.playerCrossfadeFadeInDuration();
        int currentFadeOut = AppearanceConfig.playerCrossfadeFadeOutDuration();
        slider.setRange(0, 12);
        slider.setValues(currentFadeIn, currentFadeOut);
        slider.setLabels("", "");

        final int[] inVal = new int[]{currentFadeIn};
        final int[] outVal = new int[]{currentFadeOut};

        Runnable updateCards = () -> {
            valueText1.setText(org.telegram.messenger.LocaleController.formatPluralString("Seconds", inVal[0]));
            valueText2.setText(org.telegram.messenger.LocaleController.formatPluralString("Seconds", outVal[0]));
        };
        updateCards.run();

        slider.setOnRangeChangeListener((val1, val2, fromUser) -> {
            inVal[0] = val1;
            outVal[0] = val2;
            updateCards.run();
        });

        container.addView(slider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 8));

        builder.setView(container);
        builder.setPositiveButton(getString(R.string.Save), (dialog, which) -> {
            AppearanceConfig.playerCrossfadeFadeInDuration.setConfigInt(inVal[0]);
            AppearanceConfig.playerCrossfadeFadeOutDuration.setConfigInt(outVal[0]);
            AppearanceConfig.playerCrossfadeDuration.setConfigInt(outVal[0]);
            if (listAdapter != null) {
                listAdapter.notifyItemChanged(crossfadeDurationRow);
            }
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        showDialog(builder.create());
    }

    private void showActionButtonsDialog() {
        if (getParentActivity() == null) return;
        final String[] keys = new String[]{
                "speed",
                "lyrics",
                "playlist",
                "sleep",
                "queue",
                "share",
                "like"
        };
        CharSequence[] items = new CharSequence[]{
                getString(R.string.OEPlayerSpeed),
                getString(R.string.OEPlayerLyrics),
                getString(R.string.AudioAddToPlaylist),
                getString(R.string.OEAppearancePlayerSleepTimer),
                getString(R.string.OEPlayerQueue),
                getString(R.string.Forward),
                getString(R.string.AudioSaveToMyProfile)
        };
        String currentActions = AppearanceConfig.playerActionButtons();
        boolean[] checked = new boolean[keys.length];
        for (int i = 0; i < keys.length; i++) {
            checked[i] = currentActions.contains(keys[i]);
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), getResourceProvider());
        builder.setTitle(getString(R.string.OEPlayerActionButtons));

        ScrollView scrollView = new ScrollView(getParentActivity());
        LinearLayout container = new LinearLayout(getParentActivity());
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(0, dp(8), 0, dp(8));
        scrollView.addView(container);

        CheckBoxCell[] cells = new CheckBoxCell[keys.length];
        for (int i = 0; i < keys.length; i++) {
            final int index = i;
            CheckBoxCell cell = new CheckBoxCell(getParentActivity(), 1, getResourceProvider());
            cell.setBackground(Theme.getSelectorDrawable(false));
            cell.setPadding(dp(12), 0, dp(12), 0);
            cell.setText(items[i], "", checked[i], false);
            cell.setOnClickListener(v -> {
                boolean next = !cells[index].isChecked();
                if (!next) {
                    int count = 0;
                    for (int j = 0; j < cells.length; j++) {
                        if (j == index ? next : cells[j].isChecked()) count++;
                    }
                    if (count < 1) {
                        BulletinFactory.of(PlayerSettingsActivity.this).createSimpleBulletin(R.raw.info, getString(R.string.OEPlayerActionButtonsMin)).show();
                        return;
                    }
                }
                cells[index].setChecked(next, true);
            });
            cells[i] = cell;
            container.addView(cell, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 50, 0, 2, 0, 2));
        }

        builder.setView(scrollView);
        builder.setPositiveButton(getString(R.string.Save), (dialog, which) -> {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < keys.length; i++) {
                if (cells[i].isChecked()) {
                    if (sb.length() > 0) sb.append(",");
                    sb.append(keys[i]);
                }
            }
            AppearanceConfig.playerActionButtons.setConfigString(sb.toString());
            if (listAdapter != null) listAdapter.notifyItemChanged(actionButtonsRow);
        });
        builder.setNegativeButton(getString(R.string.Cancel), null);
        showDialog(builder.create());
    }

    @Override
    public int getSearchGuid() {
        return 31000;
    }

    @Override
    public String getSearchPrefix() {
        return "OEPlayer";
    }

    @Override
    public String getSearchTitle() {
        return LocaleController.getString(R.string.OEAppearancePlayerSettings);
    }

    @Override
    public int getSearchIcon() {
        return R.drawable.msg_filled_data_music;
    }
}

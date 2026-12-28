package app.exteraless.player;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Bitmap;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.audiofx.AudioEffect;
import android.os.Build;
import android.text.TextUtils;
import android.transition.ChangeBounds;
import android.transition.TransitionManager;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.audioinfo.AudioInfo;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AudioPlayerAlert;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProvider;
import org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundProviderBuilder;
import org.telegram.ui.Components.chat.ViewPositionWatcher;
import org.telegram.ui.LaunchActivity;
import org.telegram.utils.glass.source.GlassSourceColor;
import org.telegram.utils.glass.source.GlassSourceRenderNode;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.appearance.Md3AvatarShapesActivity;
import app.exteraless.glass.LiquidGlassConfig;
import app.exteraless.glass.MaterialGlassMediaControlsHost;
import app.exteraless.glass.PlayerGlassPalette;

public class PlayerSheet extends BottomSheet implements NotificationCenter.NotificationCenterDelegate {

    public static PlayerSheet instance;

    private static final float[] SPEEDS = {1f, 1.2f, 1.5f, 1.7f, 2f, 0.5f};
    private static final CubicBezierInterpolator EMPHASIZED = new CubicBezierInterpolator(0.2, 0, 0, 1);
    private static final PathInterpolator BACK_GESTURE = new PathInterpolator(0.1f, 0.1f, 0f, 1f);

    private final LaunchActivity activity;
    private final int account;
    private final boolean dark;
    private final int fallbackSeed;
    private final FrameLayout root;
    private final PlayerLayout layout;
    private final FrameLayout header;
    private final LinearLayout headerCenter;
    private final ImageView collapseButton;
    private final ImageView moreButton;
    private final PlayerIcon collapseIcon = PlayerIcon.stroke(PlayerIcon.CHEVRON_DOWN, 24);
    private final PlayerIcon moreIcon = PlayerIcon.fill(PlayerIcon.MORE, 24);
    private final TextView headerLabel;
    private final TextView headerTitle;
    private final View playerBackdropView;
    private final CoverImage cover;
    private final LinearLayout titleRow;
    private final LinearLayout titles;
    private final View titleSpacer;
    private final TextView titleView;
    private final TextView artistView;
    private final MorphButton likeButton;
    private final PlayerIcon heartIcon = PlayerIcon.stroke(PlayerIcon.HEART, 24);
    private final LinearLayout lyricsPanel;
    private final CoverImage smallCover;
    private final TextView smallTitle;
    private final TextView smallArtist;
    private final LyricsView lyricsView;
    private final TextView sourceView;
    private ImageView translateButton;
    private Lyrics currentLyrics;
    private boolean isTranslatingLyrics;
    private final WavySeekBar seekBar;
    private final TextView bubble;
    private final GradientDrawable bubbleBg = new GradientDrawable();
    private final LinearLayout timeRow;
    private final TextView timeNow;
    private final TextView timeLeft;
    private final ControlsRow controls;
    private MaterialGlassMediaControlsHost.TransportController composeArtworkControls;
    private MaterialGlassMediaControlsHost.IconButtonController composeCollapseButton;
    private MaterialGlassMediaControlsHost.IconButtonController composeMoreButton;
    private MaterialGlassMediaControlsHost.IconButtonController composeLikeButton;
    private MaterialGlassMediaControlsHost.ActionGroupController composeActionGroup;
    private final LinearLayout group;
    private final MorphButton speedButton;
    private final MorphButton lyricsButton;
    private final MorphButton playlistButton;
    private final MorphButton sleepButton;
    private final MorphButton queueButton;
    private final MorphButton shareButton;
    private final MorphButton bottomLikeButton;
    private FrameLayout editorPanel;
    private TextView editorTitle;
    private TextView editorReset;
    private TextView editorDone;
    private PlayerStyleEditor styleEditor;
    private final GradientDrawable editorBackground = new GradientDrawable();
    private final GradientDrawable editorDoneBackground = new GradientDrawable();
    private ValueAnimator editorAnimator;
    private boolean editing;
    private int[] blockOrder = PlayerStyle.order();
    private boolean islandActions;
    private final GradientDrawable islandBackground = new GradientDrawable();
    private float editorFraction;
    private float editScale = 1f;
    private float editTop;
    private final Paint overlayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path previewPath = new Path();
    private final RectF previewRect = new RectF();

    private final SleepTimer.Listener sleepListener = new SleepTimer.Listener() {
        @Override
        public void onTimerTick(long remainingMs) {
            updateSleepButton();
        }

        @Override
        public void onTimerStop() {
            updateSleepButton();
        }
    };

    private void updateSleepButton() {
        if (sleepButton == null) return;
        boolean running = SleepTimer.getInstance().isRunning();
        sleepButton.setActive(running, true);
        if (running) {
            sleepButton.setBadge("•", true);
        } else {
            sleepButton.setBadge(null, true);
        }
        syncComposeAccentAndStates();
    }
    private final Bulletin.Delegate bulletinDelegate = new Bulletin.Delegate() {
        @Override
        public int getBottomOffset(int tag) {
            return getBottomInset();
        }
    };

    private final Paint backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF morphFrom = new RectF();
    private final RectF morphTo = new RectF();
    private final RectF morphCoverFrom = new RectF();
    private final RectF morphCoverTo = new RectF();
    private final RectF morphCoverBase = new RectF();
    private final RectF morphRect = new RectF();
    private final RectF morphCover = new RectF();
    private final Rect morphSrc = new Rect();
    private final Path morphPath = new Path();
    private final Paint morphPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private PlayerMiniView miniSource;
    private View morphCoverView;
    private float morphCoverBaseRadius;
    private boolean backPreview;
    private float backProgress;
    private int backDirection;
    private ValueAnimator backAnimator;
    private boolean skipMorph;
    private boolean closing;
    private boolean detached;
    private ValueAnimator morphAnimator;
    private float morphProgress = -1f;
    private float morphFromRadius;
    private float morphToRadius;
    private float morphCoverFromRadius;
    private float morphCoverToRadius;
    private int morphFromColor;
    private Bitmap morphSnapshot;
    private Bitmap morphCoverBitmap;
    private int morphBarsState = -1;
    private boolean underLightStatus;
    private boolean underLightNav;
    private final RectF backgroundRect = new RectF();
    private android.graphics.LinearGradient bgGradient;
    private int lastGradientSeed = -1;
    private Bitmap cachedBlurredArt;
    private String lastBlurredKey;
    private java.lang.ref.WeakReference<Bitmap> lastBlurredSource;
    private final Rect bgSrcRect = new Rect();
    private final Paint scrimPaint = new Paint();
    private final Path bgPath = new Path();
    private PlayerColors colors;
    private ValueAnimator colorAnimator;
    private MessageObject current;
    private String currentKey;
    private boolean lyricsMode;
    private float lyricsFraction;
    private ValueAnimator lyricsAnimator;
    private String lyricsKey;
    private String lyricsQueryKey;
    private boolean lyricsLoadingInFlight;
    private int lyricsRequestId;
    private Runnable pendingLoadingRunnable;
    private boolean seeking;
    private float seekProgress;
    private Boolean lightBars;
    private boolean touchInLyrics;
    private float dragStartX;
    private float dragStartY;
    private boolean dragTracking;
    private boolean dragActive;
    private boolean coverAnimating;
    private final int touchSlop;
    private static final int GLASS_MAT_NONE = 0;
    private static final int GLASS_MAT_NATIVE = 1;
    private static final int GLASS_MAT_COMPOSE = 2;

    private int playerGlassMaterial = GLASS_MAT_NONE;
    private boolean glassOverlayMode;
    private boolean useComposeTransport;
    private boolean lastCropCover;
    private int lastBackgroundStyle = -1;
    private int lastContentWidthPx;
    private ValueAnimator glassSheetAnimator;
    private GlassSourceColor nativeGlassFallbackColor;
    private GlassSourceRenderNode nativeGlassSource;
    private BlurredBackgroundDrawableViewFactory nativeGlassFactory;
    private ViewPositionWatcher nativeGlassPositionWatcher;
    private boolean nativeGlassSourceDirty = true;
    private float lastNativeGlassBlurPx = -1f;
    private int lastNativeGlassW = -1;
    private int lastNativeGlassH = -1;
    private int lastNativeGlassSurface = -1;
    private int lastNativeGlassPrimaryContainer = -1;
    private final RectF tmpNativeGlassRect = new RectF();
    private BlurredBackgroundDrawable collapseGlassDrawable;
    private BlurredBackgroundDrawable moreGlassDrawable;
    private BlurredBackgroundDrawable likeGlassDrawable;
    private BlurredBackgroundDrawable shuffleGlassDrawable;
    private BlurredBackgroundDrawable repeatGlassDrawable;
    private BlurredBackgroundDrawable prevGlassDrawable;
    private BlurredBackgroundDrawable playGlassDrawable;
    private BlurredBackgroundDrawable nextGlassDrawable;
    private BlurredBackgroundDrawable groupGlassDrawable;
    private final Map<View, BlurredBackgroundDrawable> bottomActionGlassDrawables = new HashMap<>();
    private final LiquidGlassConfig.Listener glassConfigListener = this::onGlassConfigChanged;
    private final Paint artworkBasePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint artworkPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint artworkTopScrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint artworkBottomScrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint artworkLyricsScrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect artworkSrcRect = new Rect();
    private final RectF artworkDstRect = new RectF();
    private final Path artworkClipPath = new Path();
    private android.graphics.LinearGradient artworkBaseGradient;
    private android.graphics.LinearGradient artworkTopScrim;
    private android.graphics.LinearGradient artworkBottomScrim;
    private int lastArtworkBaseH = -1;
    private int lastArtworkBaseSeed = -1;
    private int lastArtworkTopScrimH = -1;
    private int lastArtworkBottomScrimH = -1;
    private int lastArtworkBottomScrimColor = -1;
    private float artworkScale = 1.0f;
    private ValueAnimator artworkScaleAnimator;
    private float artworkDragX;
    private ValueAnimator artworkDragAnimator;
    private final GradientDrawable glassIslandBg = new GradientDrawable();
    private PlayerColors glassDarkLyricsColors;
    private int lastGlassLyricsPrimary = -1;

    public PlayerSheet(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context, false, resourcesProvider);
        Activity found = AndroidUtilities.findActivity(context);
        activity = found instanceof LaunchActivity ? (LaunchActivity) found : LaunchActivity.instance;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        occupyNavigationBar = true;
        drawNavigationBar = false;
        setApplyTopPadding(false);
        setApplyBottomPadding(false);

        MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
        account = playing != null ? playing.currentAccount : UserConfig.selectedAccount;
        currentAccount = account;
        dark = PlayerColors.isDark(resourcesProvider);
        fallbackSeed = PlayerColors.noCoverSeed(resourcesProvider);
        Integer seed = PlayerArt.cachedSeed(playing);
        if (AppearanceConfig.playerColorStyle() == 1) {
            seed = fallbackSeed;
        }
        colors = PlayerColors.fromSeed(seed != null ? seed : fallbackSeed, dark);

        root = new FrameLayout(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(heightMeasureSpec), MeasureSpec.EXACTLY));
            }

            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                if (morphProgress >= 0f || closing) {
                    return true;
                }
                int action = ev.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    touchInLyrics = lyricsMode && lyricsView.getVisibility() == VISIBLE && hitInRoot(lyricsView, ev.getX(), ev.getY());
                }
                boolean result = super.dispatchTouchEvent(ev);
                if ((action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) && touchInLyrics) {
                    touchInLyrics = false;
                    container.requestDisallowInterceptTouchEvent(false);
                }
                return result;
            }

            @Override
            public void setTranslationY(float translationY) {
                super.setTranslationY(translationY);
                invalidate();
            }

            @Override
            protected void dispatchDraw(@NonNull Canvas canvas) {
                if (morphProgress < 0f || glassOverlayMode) {
                    super.dispatchDraw(canvas);
                    return;
                }
                drawMorphBackground(canvas);
                super.dispatchDraw(canvas);
                drawMorphForeground(canvas);
            }

            @Override
            protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                super.onSizeChanged(w, h, oldw, oldh);
                if (editorPanel != null) {
                    post(() -> {
                        measureEditor();
                        setEditorFraction(editorFraction);
                    });
                }
            }

            @Override
            protected void onDraw(@NonNull Canvas canvas) {
                if (morphProgress >= 0f) {
                    return;
                }
                if (editorFraction > 0f) {
                    backgroundPaint.setShader(null);
                    backgroundPaint.setColor(ColorUtils.blendARGB(colors.surface, colors.surfaceLow, editorFraction));
                    canvas.drawRect(0, 0, getWidth(), getHeight(), backgroundPaint);
                }
            }

            @Override
            protected void onAttachedToWindow() {
                super.onAttachedToWindow();
                Bulletin.addDelegate(this, bulletinDelegate);
                if (AppearanceConfig.playerKeepScreenOn() && activity != null && activity.getWindow() != null) {
                    activity.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                }
            }

            @Override
            protected void onDetachedFromWindow() {
                super.onDetachedFromWindow();
                Bulletin.removeDelegate(this);
                if (activity != null && activity.getWindow() != null) {
                    activity.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                }
            }
        };
        root.setWillNotDraw(false);
        containerView = root;

        layout = new PlayerLayout(context);
        root.addView(layout, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        lastCropCover = AppearanceConfig.playerCropCover();
        lastBackgroundStyle = AppearanceConfig.playerBackgroundStyle();

        playerBackdropView = new View(context) {
            @Override
            protected void onDraw(@NonNull Canvas canvas) {
                float r = editorFraction > 0f ? 0f : dp(28) * clamp01(root.getTranslationY() / dp(56));
                backgroundRect.set(0, 0, getWidth(), getHeight() + r);
                drawBackdrop(canvas, backgroundRect, r, true);
            }
        };
        playerBackdropView.setVisibility(View.VISIBLE);
        playerBackdropView.setOnTouchListener(this::onArtworkTouch);
        layout.addView(playerBackdropView, 0);

        header = new FrameLayout(context);
        header.setClipChildren(false);
        header.setClipToPadding(false);
        collapseButton = new ImageView(context);
        collapseButton.setScaleType(ImageView.ScaleType.CENTER);
        collapseButton.setImageDrawable(collapseIcon);
        collapseButton.setContentDescription(getString(R.string.Close));
        collapseButton.setOnClickListener(v -> dismiss());
        header.addView(collapseButton, LayoutHelper.createFrame(48, 48, Gravity.LEFT | Gravity.CENTER_VERTICAL));
        moreButton = new ImageView(context);
        moreButton.setScaleType(ImageView.ScaleType.CENTER);
        moreButton.setImageDrawable(moreIcon);
        moreButton.setContentDescription(getString(R.string.AccDescrMoreOptions));
        moreButton.setOnClickListener(this::showMenu);
        header.addView(moreButton, LayoutHelper.createFrame(48, 48, Gravity.RIGHT | Gravity.CENTER_VERTICAL));
        headerCenter = new LinearLayout(context);
        headerCenter.setOrientation(LinearLayout.VERTICAL);
        headerCenter.setGravity(Gravity.CENTER_HORIZONTAL);
        headerCenter.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(8), 0, ColorUtils.setAlphaComponent(colors.onSurface, 0x1f)));
        headerCenter.setPadding(dp(8), dp(4), dp(8), dp(4));
        headerCenter.setOnClickListener(this::showHeaderMenu);
        headerLabel = new TextView(context);
        headerLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        headerLabel.setLetterSpacing(0.08f);
        headerLabel.setAllCaps(true);
        headerLabel.setSingleLine(true);
        headerLabel.setEllipsize(TextUtils.TruncateAt.END);
        headerCenter.addView(headerLabel, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));
        headerTitle = new TextView(context);
        headerTitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        headerTitle.setTypeface(AndroidUtilities.headerTypeface());
        headerTitle.setSingleLine(true);
        headerTitle.setEllipsize(TextUtils.TruncateAt.END);
        headerCenter.addView(headerTitle, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 0, 2, 0, 0));
        header.addView(headerCenter, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 56, 0, 56, 0));
        layout.addView(header);

        cover = new CoverImage(context, 120);
        cover.setRadius(dp(28));
        cover.setListener(fallbackSeed, new CoverImage.Listener() {
            @Override
            public void onSeed(MessageObject messageObject, int seed) {
                PlayerSheet.this.onSeed(messageObject, seed);
            }

            @Override
            public void onBitmapChanged(MessageObject messageObject, Bitmap bitmap) {
                PlayerSheet.this.onCoverBitmapChanged(messageObject, bitmap);
            }
        });
        cover.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                if (cover.getShapeId() >= 0) {
                    outline.setAlpha(0f);
                    outline.setEmpty();
                } else {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(28));
                }
            }
        });
        cover.setElevation(cover.getShapeId() >= 0 ? 0 : dp(14));
        cover.setOnTouchListener(this::onCoverTouch);
        layout.addView(cover);

        titleRow = new LinearLayout(context);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setClipChildren(false);
        titleRow.setClipToPadding(false);
        titleSpacer = new View(context);
        titleSpacer.setVisibility(View.GONE);
        titleRow.addView(titleSpacer, LayoutHelper.createLinear(48, 48, Gravity.CENTER_VERTICAL, 0, 0, 12, 0));
        titles = new LinearLayout(context);
        titles.setOrientation(LinearLayout.VERTICAL);
        titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 26);
        titleView.setTypeface(AndroidUtilities.headerTypeface());
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        artistView = new TextView(context);
        artistView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        artistView.setSingleLine(true);
        artistView.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(artistView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));
        titleRow.addView(titles, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        likeButton = new MorphButton(context, heartIcon);
        likeButton.setRadius(dp(24), false);
        likeButton.setOnClickListener(v -> toggleProfile());
        likeButton.setOnLongClickListener(v -> {
            AndroidUtilities.vibrateCursor(v);
            saveCurrentToSavedMessages();
            return true;
        });
        titleRow.addView(likeButton, LayoutHelper.createLinear(48, 48, Gravity.CENTER_VERTICAL, 12, 0, 0, 0));
        layout.addView(titleRow);

        lyricsPanel = new LinearLayout(context);
        lyricsPanel.setOrientation(LinearLayout.VERTICAL);
        lyricsPanel.setVisibility(View.GONE);
        LinearLayout smallRow = new LinearLayout(context);
        smallRow.setOrientation(LinearLayout.HORIZONTAL);
        smallRow.setGravity(Gravity.CENTER_VERTICAL);
        smallCover = new CoverImage(context, 28);
        smallCover.setRadius(dp(16));
        smallRow.addView(smallCover, LayoutHelper.createLinear(56, 56));
        LinearLayout smallTitles = new LinearLayout(context);
        smallTitles.setOrientation(LinearLayout.VERTICAL);
        smallTitle = new TextView(context);
        smallTitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        smallTitle.setTypeface(AndroidUtilities.headerTypeface());
        smallTitle.setSingleLine(true);
        smallTitle.setEllipsize(TextUtils.TruncateAt.END);
        smallTitles.addView(smallTitle, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        smallArtist = new TextView(context);
        smallArtist.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        smallArtist.setSingleLine(true);
        smallArtist.setEllipsize(TextUtils.TruncateAt.END);
        smallTitles.addView(smallArtist, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        smallRow.addView(smallTitles, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL, 14, 0, 0, 0));
        translateButton = new ImageView(context);
        translateButton.setImageResource(R.drawable.ic_translate);
        translateButton.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        translateButton.setPadding(dp(8), dp(8), dp(8), dp(8));
        translateButton.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_dialogTextGray2), PorterDuff.Mode.SRC_IN));
        translateButton.setOnClickListener(v -> translateCurrentLyrics(true));
        smallRow.addView(translateButton, LayoutHelper.createLinear(40, 40, Gravity.CENTER_VERTICAL, 8, 0, 0, 0));
        lyricsPanel.addView(smallRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 12, 0, 0));
        lyricsView = new LyricsView(context);
        lyricsView.setDelegate(new LyricsView.Delegate() {
            @Override
            public void onAction(int state) {
                if (state == LyricsView.STATE_OFFER) {
                    AppearanceConfig.lrclibAllowed.setConfigBool(true);
                }
                fetchLyrics();
            }

            @Override
            public void onSeek(long ms) {
                MessageObject mo = current;
                if (mo != null) {
                    MediaController.getInstance().seekToProgressMs(mo, ms);
                }
            }
        });
        lyricsPanel.addView(lyricsView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f, 0, 16, 0, 0));
        sourceView = new TextView(context);
        sourceView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        sourceView.setSingleLine(true);
        lyricsPanel.addView(sourceView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 16, 0, 8, 0, 0));
        layout.addView(lyricsPanel);

        seekBar = new WavySeekBar(context);
        seekBar.setContentDescription(getString(R.string.OEPlayerSeek));
        seekBar.setDelegate(new WavySeekBar.Delegate() {
            @Override
            public void onSeekStart() {
                seeking = true;
                bubble.animate().cancel();
                bubble.setVisibility(View.VISIBLE);
                bubble.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(150).start();
            }

            @Override
            public void onSeekMove(float progress) {
                seekProgress = progress;
                updateTimes();
                layoutBubble();
            }

            @Override
            public void onSeekEnd(float progress, boolean commit) {
                seeking = false;
                MessageObject mo = current;
                if (commit && mo != null) {
                    MediaController.getInstance().seekToProgress(mo, progress);
                    mo.audioProgress = progress;
                    mo.audioProgressSec = (int) (mo.getDuration() * progress);
                }
                bubble.animate().cancel();
                bubble.animate().alpha(0f).scaleX(0.8f).scaleY(0.8f).setDuration(150).withEndAction(() -> bubble.setVisibility(View.GONE)).start();
                updateProgress();
            }
        });
        layout.addView(seekBar);

        timeRow = new LinearLayout(context);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeNow = new TextView(context);
        timeNow.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        timeNow.setFontFeatureSettings("tnum");
        timeRow.addView(timeNow, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        timeLeft = new TextView(context);
        timeLeft.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        timeLeft.setFontFeatureSettings("tnum");
        timeLeft.setGravity(Gravity.RIGHT);
        timeRow.addView(timeLeft, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        layout.addView(timeRow);

        controls = new ControlsRow(context);
        controls.setGlassSyncCallback(() -> {
            if (isNativeGlassActive()) {
                syncNativeGlassOffsets();
                syncNativeGlassRadii();
            }
        });
        controls.shuffle.setOnClickListener(v -> {
            MediaController.getInstance().setPlaybackOrderType(SharedConfig.shuffleMusic ? 0 : 2);
            updateModes(true);
        });
        controls.repeat.setOnClickListener(v -> {
            int mode = SharedConfig.repeatMode;
            SharedConfig.setRepeatMode(mode == 0 ? 1 : mode == 1 ? 2 : 0);
            updateModes(true);
        });
        controls.prev.setOnClickListener(v -> MediaController.getInstance().playPreviousMessage());
        controls.next.setOnClickListener(v -> MediaController.getInstance().playNextMessage());
        controls.play.setOnClickListener(v -> togglePlay());
        controls.shuffle.setContentDescription(getString(R.string.ShuffleList));
        controls.prev.setContentDescription(getString(R.string.AccDescrPrevious));
        controls.next.setContentDescription(getString(R.string.Next));
        layout.addView(controls);

        group = new LinearLayout(context);
        group.setOrientation(LinearLayout.HORIZONTAL);
        speedButton = new MorphButton(context, PlayerIcon.stroke(PlayerIcon.SPEED, 20));
        speedButton.setContentDescription(getString(R.string.OEPlayerSpeed));
        speedButton.setOnClickListener(v -> showSpeedSliderDialog());

        lyricsButton = new MorphButton(context, PlayerIcon.stroke(PlayerIcon.LYRICS, 20));
        lyricsButton.setContentDescription(getString(R.string.OEPlayerLyrics));
        lyricsButton.setOnClickListener(v -> setLyricsMode(!lyricsMode, true));

        playlistButton = new MorphButton(context, PlayerIcon.stroke(PlayerIcon.PLAYLIST_ADD, 20));
        playlistButton.setContentDescription(getString(R.string.AudioAddToPlaylist));
        playlistButton.setOnClickListener(v -> {
            MessageObject mo = current;
            if (mo != null && activity != null) {
                LocalPlaylistsController.getInstance().showAddToPlaylistDialog(activity, mo, colors.provider(resourcesProvider));
            }
        });
        playlistButton.setOnLongClickListener(v -> {
            if (activity != null) {
                AndroidUtilities.vibrateCursor(v);
                LocalPlaylistsController.getInstance().showPlaylistsDialog(activity, colors.provider(resourcesProvider));
                return true;
            }
            return false;
        });

        sleepButton = new MorphButton(context, PlayerIcon.stroke(PlayerIcon.SLEEP, 20));
        sleepButton.setContentDescription(getString(R.string.OEAppearancePlayerSleepTimer));
        sleepButton.setOnClickListener(v -> SleepTimer.showDialog(getContext(), colors.provider(resourcesProvider)));

        queueButton = new MorphButton(context, PlayerIcon.stroke(PlayerIcon.QUEUE, 20));
        queueButton.setContentDescription(getString(R.string.OEPlayerQueue));
        queueButton.setOnClickListener(v -> openQueue());

        shareButton = new MorphButton(context, PlayerIcon.stroke(PlayerIcon.SHARE, 20));
        shareButton.setContentDescription(getString(R.string.Forward));
        shareButton.setOnClickListener(v -> {
            MessageObject mo = current;
            if (mo != null && activity != null) {
                PlayerActions.share(activity, mo);
            }
        });

        bottomLikeButton = new MorphButton(context, PlayerIcon.stroke(PlayerIcon.HEART, 20));
        bottomLikeButton.setContentDescription(getString(R.string.AudioSaveToMyProfile));
        bottomLikeButton.setOnClickListener(v -> toggleProfile());

        group.addView(speedButton, LayoutHelper.createLinear(0, 52, 1f, 0, 0, 2, 0));
        group.addView(lyricsButton, LayoutHelper.createLinear(0, 52, 1f, 2, 0, 2, 0));
        group.addView(playlistButton, LayoutHelper.createLinear(0, 52, 1f, 2, 0, 2, 0));
        group.addView(sleepButton, LayoutHelper.createLinear(0, 52, 1f, 2, 0, 2, 0));
        group.addView(queueButton, LayoutHelper.createLinear(0, 52, 1f, 2, 0, 0, 0));
        rebuildActionButtons();
        layout.addView(group);

        bubble = new TextView(context);
        bubble.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        bubble.setTypeface(AndroidUtilities.bold());
        bubble.setFontFeatureSettings("tnum");
        bubble.setPadding(dp(12), dp(6), dp(12), dp(6));
        bubbleBg.setCornerRadius(dp(16));
        bubble.setBackground(bubbleBg);
        bubble.setVisibility(View.GONE);
        bubble.setAlpha(0f);
        layout.addView(bubble);

        islandBackground.setCornerRadius(dp(28));
        glassIslandBg.setCornerRadius(dp(28));
        syncGlassOverlayMode(false);
        applyStyle(false);
        applyColors(colors);
        bind(playing, false);
    }

    private int computePlayerGlassMaterial() {
        if (!isGlassSurfaceAllowed()) {
            return GLASS_MAT_NONE;
        }
        if (Build.VERSION.SDK_INT >= 34 && LiquidGlassConfig.isMaterialGlassComposeEnabled()) {
            return GLASS_MAT_COMPOSE;
        }
        if (Build.VERSION.SDK_INT >= 33 && LiquidGlassConfig.isLiquidGlassEnabled()) {
            return GLASS_MAT_NATIVE;
        }
        return GLASS_MAT_NONE;
    }

    private boolean isFullBleedArtwork() {
        return AppearanceConfig.playerBackgroundStyle() == 3;
    }

    private boolean isArtworkOrBlurBackdrop() {
        int bgStyle = AppearanceConfig.playerBackgroundStyle();
        return bgStyle == 3 || (bgStyle == 1 && cover != null && cover.getBitmap() != null);
    }

    private boolean isBackdropDark() {
        if (isArtworkOrBlurBackdrop()) {
            return true;
        }
        return colors != null ? colors.dark : dark;
    }

    private boolean isGlassSurfaceAllowed() {
        return LiquidGlassConfig.glassMiniPlayer || LiquidGlassConfig.glassSheets;
    }

    private boolean isGlassOverlayEnabled() {
        return computePlayerGlassMaterial() != GLASS_MAT_NONE;
    }

    private boolean wantsComposeTransport() {
        return playerGlassMaterial == GLASS_MAT_COMPOSE;
    }

    private float clampedComposeControlsScale() {
        float userScale = PlayerStyle.controlsScale();
        int width = lastContentWidthPx > 0 ? lastContentWidthPx : (layout != null && layout.getWidth() > dp(48) ? layout.getWidth() - dp(48) : 0);
        if (width > 0) {
            return Math.max(0.6f, Math.min(userScale, width / (float) dp(296f)));
        }
        return userScale;
    }

    private PlayerGlassPalette currentGlassPalette() {
        if (colors == null) {
            return null;
        }
        return new PlayerGlassPalette(
                colors.primary,
                colors.onPrimary,
                colors.primaryContainer,
                colors.onPrimaryContainer,
                colors.secondaryContainer,
                colors.surfaceHigh,
                colors.onSurface,
                isBackdropDark()
        );
    }

    private int currentComposeAccentArgb() {
        return colors != null ? colors.primary : 0;
    }

    private void invalidateComposeBackdrop() {
        if (composeArtworkControls != null) {
            composeArtworkControls.invalidateBackdrop();
        }
        if (composeCollapseButton != null) {
            composeCollapseButton.invalidateBackdrop();
        }
        if (composeMoreButton != null) {
            composeMoreButton.invalidateBackdrop();
        }
        if (composeLikeButton != null) {
            composeLikeButton.invalidateBackdrop();
        }
        if (composeActionGroup != null) {
            composeActionGroup.invalidateBackdrop();
        }
    }

    private void syncComposeAccentAndStates() {
        int accentArgb = currentComposeAccentArgb();
        PlayerGlassPalette palette = currentGlassPalette();
        float clampedScale = clampedComposeControlsScale();
        if (composeArtworkControls != null) {
            composeArtworkControls.updatePalette(palette);
            composeArtworkControls.updateAccentColor(accentArgb);
            composeArtworkControls.updateScale(clampedScale);
            composeArtworkControls.updateModes(
                    PlayerStyle.showModes(),
                    SharedConfig.shuffleMusic,
                    SharedConfig.playOrderReversed,
                    SharedConfig.repeatMode
            );
        }
        if (composeCollapseButton != null) {
            composeCollapseButton.setPalette(palette);
            composeCollapseButton.setAccentColor(accentArgb);
        }
        if (composeMoreButton != null) {
            composeMoreButton.setPalette(palette);
            composeMoreButton.setAccentColor(accentArgb);
        }
        if (composeLikeButton != null) {
            composeLikeButton.setPalette(palette);
            composeLikeButton.setAccentColor(accentArgb);
            composeLikeButton.setActive(current != null && PlayerActions.isSavedToProfile(current));
        }
        if (composeActionGroup != null) {
            composeActionGroup.setPalette(palette);
            composeActionGroup.setAccentColor(accentArgb);
            float speed = MediaController.getInstance().getPlaybackSpeed(true);
            float pitch = MediaController.getInstance().getPlaybackPitch();
            boolean speedActive = Math.abs(speed - 1.0f) > 0.02f || Math.abs(pitch - 1.0f) > 0.02f;
            boolean sleepActive = SleepTimer.getInstance().isRunning();
            boolean likeActive = current != null && PlayerActions.isSavedToProfile(current);
            composeActionGroup.updateStates(speedActive, lyricsMode, sleepActive, likeActive);
        }
    }

    private void handleComposeAction(String actionId) {
        if ("speed".equals(actionId)) {
            showSpeedSliderDialog();
        } else if ("lyrics".equals(actionId)) {
            setLyricsMode(!lyricsMode, true);
        } else if ("playlist".equals(actionId)) {
            MessageObject mo = current;
            if (mo != null && activity != null) {
                LocalPlaylistsController.getInstance().showAddToPlaylistDialog(activity, mo, colors.provider(resourcesProvider));
            }
        } else if ("sleep".equals(actionId)) {
            SleepTimer.showDialog(getContext(), colors.provider(resourcesProvider));
        } else if ("queue".equals(actionId)) {
            openQueue();
        } else if ("share".equals(actionId)) {
            MessageObject mo = current;
            if (mo != null && activity != null) {
                PlayerActions.share(activity, mo);
            }
        } else if ("like".equals(actionId)) {
            toggleProfile();
        }
    }

    private void handleComposeActionLongClick(String actionId) {
        if ("playlist".equals(actionId) && activity != null) {
            LocalPlaylistsController.getInstance().showPlaylistsDialog(activity, colors.provider(resourcesProvider));
        } else if ("like".equals(actionId)) {
            saveCurrentToSavedMessages();
        }
    }

    private boolean isNativeGlassActive() {
        return playerGlassMaterial == GLASS_MAT_NATIVE && !useComposeTransport && Build.VERSION.SDK_INT >= 33;
    }

    private boolean isComposeGlassSourceActive() {
        return playerGlassMaterial == GLASS_MAT_COMPOSE && useComposeTransport && Build.VERSION.SDK_INT >= 34;
    }

    private void syncComposeGlassSources() {
        final GlassSourceRenderNode source = isComposeGlassSourceActive() ? nativeGlassSource : null;
        if (composeArtworkControls != null) {
            composeArtworkControls.setGlassSource(source);
        }
        if (composeCollapseButton != null) {
            composeCollapseButton.setGlassSource(source);
        }
        if (composeMoreButton != null) {
            composeMoreButton.setGlassSource(source);
        }
        if (composeLikeButton != null) {
            composeLikeButton.setGlassSource(source);
        }
        if (composeActionGroup != null) {
            composeActionGroup.setGlassSource(source);
        }
    }

    private float artworkGlassAlpha(boolean accent) {
        float t = Math.max(0f, Math.min(1f, LiquidGlassConfig.glassClarity / 100f));
        boolean backdropDark = isBackdropDark();
        if (accent) {
            return backdropDark ? (0.28f + t * 0.42f) : (0.34f + t * 0.44f);
        }
        return backdropDark ? (0.20f + t * 0.36f) : (0.24f + t * 0.38f);
    }

    private BlurredBackgroundProvider createArtworkGlassProvider(int role) {
        return new BlurredBackgroundProviderBuilder(resourcesProvider)
                .setBackgroundColor((r, isDark) -> {
                    boolean backdropDark = isBackdropDark();
                    if (role == 1) {
                        int accent = colors != null ? colors.primary : 0xFF4285F4;
                        int base = backdropDark ? ColorUtils.blendARGB(accent, 0xFFFFFFFF, 0.14f) : accent;
                        return ColorUtils.setAlphaComponent(base, Math.round(artworkGlassAlpha(true) * 255f));
                    }
                    if (role == 2) {
                        int neutralBase = colors != null ? colors.surfaceHigh : (backdropDark ? 0xFF141820 : 0xFFF2F4F8);
                        int base = backdropDark ? ColorUtils.blendARGB(neutralBase, 0xFFFFFFFF, 0.18f) : neutralBase;
                        return ColorUtils.setAlphaComponent(base, Math.round(artworkGlassAlpha(false) * 0.90f * 255f));
                    }
                    int neutralBase = colors != null ? colors.surfaceHigh : (backdropDark ? 0xFF141820 : 0xFFF2F4F8);
                    int base = backdropDark ? ColorUtils.blendARGB(neutralBase, 0xFFFFFFFF, 0.22f) : neutralBase;
                    return ColorUtils.setAlphaComponent(base, Math.round(artworkGlassAlpha(false) * 255f));
                })
                .setStrokeColorTop(isBackdropDark() ? 0x66FFFFFF : 0x44000000, isBackdropDark() ? 0x55FFFFFF : 0x33000000)
                .setStrokeColorBottom(isBackdropDark() ? 0x28FFFFFF : 0x1A000000, isBackdropDark() ? 0x20FFFFFF : 0x14000000)
                .setStrokeWidth(AndroidUtilities.dpf2(0.85f), AndroidUtilities.dpf2(0.65f))
                .setShadowColor(0, 0)
                .setShadowLayer(0, 0, 0)
                .build();
    }

    private BlurredBackgroundDrawable createNativeGlassDrawable(View view, int role, int paddingPx, float radiusPx, float intensity) {
        BlurredBackgroundDrawable d = nativeGlassFactory.create(view, createArtworkGlassProvider(role));
        d.setPadding(paddingPx);
        d.setRadius(radiusPx);
        d.setShadowAlpha(0f);
        d.setClipToOutline(true);
        d.setIntensity(intensity);
        d.setLiquidGlassEffectAllowed(true);
        return d;
    }

    private void ensureNativeGlass() {
        final boolean nativeActive = isNativeGlassActive();
        final boolean composeSourceActive = isComposeGlassSourceActive();
        if (Build.VERSION.SDK_INT < 33 || (!nativeActive && !composeSourceActive)) {
            return;
        }
        if (nativeGlassFallbackColor == null) {
            nativeGlassFallbackColor = new GlassSourceColor();
            nativeGlassFallbackColor.setColor(0x4412141A);
        }
        if (nativeGlassSource == null) {
            nativeGlassSource = new GlassSourceRenderNode(nativeGlassFallbackColor);
        }
        if (!nativeActive) {
            return;
        }
        if (nativeGlassPositionWatcher == null) {
            nativeGlassPositionWatcher = new ViewPositionWatcher(layout);
        }
        if (nativeGlassFactory == null) {
            nativeGlassFactory = new BlurredBackgroundDrawableViewFactory(nativeGlassSource);
            nativeGlassFactory.setLiquidGlassEffectAllowed(true);
            nativeGlassFactory.setSourceRootView(nativeGlassPositionWatcher, layout);
        }
        if (collapseGlassDrawable == null) {
            collapseGlassDrawable = createNativeGlassDrawable(collapseButton, 0, dp(4), dp(20), 0.85f);
        }
        if (moreGlassDrawable == null) {
            moreGlassDrawable = createNativeGlassDrawable(moreButton, 0, dp(4), dp(20), 0.85f);
        }
        if (likeGlassDrawable == null) {
            boolean saved = current != null && PlayerActions.isSavedToProfile(current);
            likeGlassDrawable = createNativeGlassDrawable(likeButton, 0, 0, dp(saved ? 14 : 24), 0.85f);
        }
        if (shuffleGlassDrawable == null) {
            boolean shuffleOn = SharedConfig.shuffleMusic || SharedConfig.playOrderReversed;
            shuffleGlassDrawable = createNativeGlassDrawable(controls.shuffle, 0, 0, dp(shuffleOn ? 14 : 24), 0.82f);
        }
        if (repeatGlassDrawable == null) {
            int mode = SharedConfig.repeatMode;
            boolean repeatOn = mode >= 1 && mode <= 3;
            repeatGlassDrawable = createNativeGlassDrawable(controls.repeat, 0, 0, dp(repeatOn ? 14 : 24), 0.82f);
        }
        if (prevGlassDrawable == null) {
            prevGlassDrawable = createNativeGlassDrawable(controls.prev, 0, 0, dp(32), 0.85f);
        }
        if (playGlassDrawable == null) {
            boolean isPlaying = !MediaController.getInstance().isMessagePaused();
            playGlassDrawable = createNativeGlassDrawable(controls.play, 1, 0, dp(isPlaying ? 28 : 44), 1.0f);
        }
        if (nextGlassDrawable == null) {
            nextGlassDrawable = createNativeGlassDrawable(controls.next, 0, 0, dp(32), 0.85f);
        }
        if (groupGlassDrawable == null) {
            groupGlassDrawable = createNativeGlassDrawable(group, 2, 0, dp(28), 0.78f);
        }
    }

    private BlurredBackgroundDrawable getOrCreateBottomGlassDrawable(View v) {
        BlurredBackgroundDrawable d = bottomActionGlassDrawables.get(v);
        if (d == null && Build.VERSION.SDK_INT >= 33 && nativeGlassFactory != null) {
            d = createNativeGlassDrawable(v, 0, 0, dp(20), 0.82f);
            bottomActionGlassDrawables.put(v, d);
        }
        return d;
    }

    private void clearNativeGlassFromView(View v) {
        if (v == null) {
            return;
        }
        if (nativeGlassPositionWatcher != null) {
            nativeGlassPositionWatcher.unsubscribe(v);
        }
        if (v.getBackground() instanceof BlurredBackgroundDrawable) {
            v.setBackground(null);
        }
    }

    private void clearNativeGlassAttachments() {
        boolean hasAny = collapseGlassDrawable != null || moreGlassDrawable != null || likeGlassDrawable != null
                || shuffleGlassDrawable != null || repeatGlassDrawable != null
                || prevGlassDrawable != null || playGlassDrawable != null || nextGlassDrawable != null
                || groupGlassDrawable != null || !bottomActionGlassDrawables.isEmpty();
        if (!hasAny) {
            return;
        }
        clearNativeGlassFromView(collapseButton);
        clearNativeGlassFromView(moreButton);
        clearNativeGlassFromView(likeButton);
        if (controls != null) {
            clearNativeGlassFromView(controls.shuffle);
            clearNativeGlassFromView(controls.repeat);
            clearNativeGlassFromView(controls.prev);
            clearNativeGlassFromView(controls.play);
            clearNativeGlassFromView(controls.next);
        }
        clearNativeGlassFromView(group);
        for (View v : bottomActionGlassDrawables.keySet()) {
            clearNativeGlassFromView(v);
        }
        collapseGlassDrawable = null;
        moreGlassDrawable = null;
        likeGlassDrawable = null;
        shuffleGlassDrawable = null;
        repeatGlassDrawable = null;
        prevGlassDrawable = null;
        playGlassDrawable = null;
        nextGlassDrawable = null;
        groupGlassDrawable = null;
        bottomActionGlassDrawables.clear();
        if (Build.VERSION.SDK_INT >= 23) {
            if (collapseButton != null && collapseButton.getForeground() != null) {
                collapseButton.setForeground(null);
            }
            if (moreButton != null && moreButton.getForeground() != null) {
                moreButton.setForeground(null);
            }
        }
    }

    private void setSourceOffsetForView(View v, BlurredBackgroundDrawable d) {
        if (v == null || d == null || layout == null || v.getVisibility() == View.GONE) {
            return;
        }
        if (ViewPositionWatcher.computeRectInParent(v, layout, tmpNativeGlassRect)) {
            d.setSourceOffset(tmpNativeGlassRect.left, tmpNativeGlassRect.top);
        }
    }

    private void syncNativeGlassOffsets() {
        if (!isNativeGlassActive()) {
            return;
        }
        setSourceOffsetForView(collapseButton, collapseGlassDrawable);
        setSourceOffsetForView(moreButton, moreGlassDrawable);
        setSourceOffsetForView(likeButton, likeGlassDrawable);
        if (controls != null) {
            setSourceOffsetForView(controls.shuffle, shuffleGlassDrawable);
            setSourceOffsetForView(controls.repeat, repeatGlassDrawable);
            setSourceOffsetForView(controls.prev, prevGlassDrawable);
            setSourceOffsetForView(controls.play, playGlassDrawable);
            setSourceOffsetForView(controls.next, nextGlassDrawable);
        }
        if (islandActions) {
            setSourceOffsetForView(group, groupGlassDrawable);
        } else {
            for (Map.Entry<View, BlurredBackgroundDrawable> entry : bottomActionGlassDrawables.entrySet()) {
                View v = entry.getKey();
                if (v.getParent() == group) {
                    setSourceOffsetForView(v, entry.getValue());
                }
            }
        }
    }

    private void syncNativeGlassRadii() {
        if (!isNativeGlassActive()) {
            return;
        }
        if (likeGlassDrawable != null) {
            boolean saved = current != null && PlayerActions.isSavedToProfile(current);
            likeGlassDrawable.setRadius(dp(saved ? 14 : 24));
        }
        if (controls != null) {
            if (shuffleGlassDrawable != null) {
                boolean shuffleOn = SharedConfig.shuffleMusic || SharedConfig.playOrderReversed;
                shuffleGlassDrawable.setRadius(dp(shuffleOn ? 14 : 24));
            }
            if (repeatGlassDrawable != null) {
                int mode = SharedConfig.repeatMode;
                boolean repeatOn = mode >= 1 && mode <= 3;
                repeatGlassDrawable.setRadius(dp(repeatOn ? 14 : 24));
            }
            if (prevGlassDrawable != null) {
                float prevH = controls.prev.getHeight() > 0 ? controls.prev.getHeight() : dp(64);
                prevGlassDrawable.setRadius(prevH * 0.5f);
            }
            if (nextGlassDrawable != null) {
                float nextH = controls.next.getHeight() > 0 ? controls.next.getHeight() : dp(64);
                nextGlassDrawable.setRadius(nextH * 0.5f);
            }
            if (playGlassDrawable != null) {
                float playH = controls.play.getHeight() > 0 ? controls.play.getHeight() : dp(88);
                boolean isPlaying = !MediaController.getInstance().isMessagePaused();
                playGlassDrawable.setRadius(isPlaying ? playH * (28f / 88f) : playH * 0.5f);
            }
        }
        if (groupGlassDrawable != null) {
            groupGlassDrawable.setRadius(dp(28));
        }
    }

    private void updateNativeGlassDrawable(BlurredBackgroundDrawable d, View v) {
        if (d == null) {
            return;
        }
        d.setLiquidGlassEffectAllowed(true);
        d.updateColors();
        d.invalidateDisplayList();
        d.invalidateSelf();
        if (v != null) {
            v.invalidate();
        }
    }

    private void invalidateNativeGlassSource(boolean refreshColors) {
        nativeGlassSourceDirty = true;
        if (!isNativeGlassActive()) {
            if (isComposeGlassSourceActive() && layout != null) {
                layout.invalidate();
            }
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && nativeGlassSource != null) {
            nativeGlassSource.invalidateDisplayListForDrawables();
        }
        if (refreshColors) {
            updateNativeGlassDrawable(collapseGlassDrawable, collapseButton);
            updateNativeGlassDrawable(moreGlassDrawable, moreButton);
            updateNativeGlassDrawable(likeGlassDrawable, likeButton);
            if (controls != null) {
                updateNativeGlassDrawable(shuffleGlassDrawable, controls.shuffle);
                updateNativeGlassDrawable(repeatGlassDrawable, controls.repeat);
                updateNativeGlassDrawable(prevGlassDrawable, controls.prev);
                updateNativeGlassDrawable(playGlassDrawable, controls.play);
                updateNativeGlassDrawable(nextGlassDrawable, controls.next);
            }
            updateNativeGlassDrawable(groupGlassDrawable, group);
            for (Map.Entry<View, BlurredBackgroundDrawable> entry : bottomActionGlassDrawables.entrySet()) {
                updateNativeGlassDrawable(entry.getValue(), entry.getKey());
            }
        } else {
            if (collapseButton != null) collapseButton.invalidate();
            if (moreButton != null) moreButton.invalidate();
            if (likeButton != null) likeButton.invalidate();
            if (controls != null) {
                controls.shuffle.invalidate();
                controls.repeat.invalidate();
                controls.prev.invalidate();
                controls.play.invalidate();
                controls.next.invalidate();
            }
            if (group != null) group.invalidate();
            for (View v : bottomActionGlassDrawables.keySet()) {
                v.invalidate();
            }
        }
    }

    private void recordNativeGlassSourceIfNeeded() {
        final boolean nativeActive = isNativeGlassActive();
        final boolean composeSourceActive = isComposeGlassSourceActive();
        if (Build.VERSION.SDK_INT < 33 || (!nativeActive && !composeSourceActive) || playerBackdropView == null) {
            return;
        }
        ensureNativeGlass();
        if (nativeGlassSource == null || nativeGlassSource.inRecording()) {
            return;
        }
        int w = playerBackdropView.getWidth();
        int h = playerBackdropView.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        // Keep the shared RenderNode strictly unblurred when Compose applies its own blur.
        float blurPx = composeSourceActive ? 0f : AndroidUtilities.dpf2(LiquidGlassConfig.materialGlassBlurDp());
        boolean blurChanged = Math.abs(blurPx - lastNativeGlassBlurPx) > 0.05f;
        if (blurChanged) {
            lastNativeGlassBlurPx = blurPx;
            nativeGlassSource.setBlur(blurPx);
        }
        if (!nativeGlassSourceDirty && !blurChanged && !nativeGlassSource.needUpdateDisplayList(w, h)) {
            return;
        }
        if (nativeGlassFallbackColor != null && colors != null) {
            nativeGlassFallbackColor.setColor(ColorUtils.setAlphaComponent(colors.surface, 0x66));
        }
        Canvas rc = nativeGlassSource.beginRecording(w, h);
        try {
            backgroundRect.set(0, 0, w, h);
            drawBackdrop(rc, backgroundRect, 0f, false);
        } finally {
            nativeGlassSource.endRecording();
        }
        nativeGlassSourceDirty = false;
        if (nativeActive) {
            nativeGlassSource.invalidateDisplayListForDrawables();
        }
    }

    private void cancelGlassSheetAnimator() {
        if (glassSheetAnimator != null) {
            glassSheetAnimator.removeAllListeners();
            glassSheetAnimator.cancel();
            glassSheetAnimator = null;
        }
    }

    private void onGlassConfigChanged() {
        if (detached || closing) {
            return;
        }
        syncGlassOverlayMode(true);
        applyStyle(false);
        invalidateNativeGlassSource(true);
        invalidateComposeBackdrop();
    }

    private void syncGlassOverlayMode(boolean animated) {
        int nextMaterial = computePlayerGlassMaterial();
        boolean nextGlass = nextMaterial != GLASS_MAT_NONE;
        boolean changed = nextGlass != glassOverlayMode || nextMaterial != playerGlassMaterial;
        playerGlassMaterial = nextMaterial;
        glassOverlayMode = nextGlass;
        if (playerBackdropView != null) {
            playerBackdropView.setVisibility(View.VISIBLE);
        }
        boolean wantCompose = wantsComposeTransport();
        PlayerGlassPalette initialPalette = currentGlassPalette();
        if (wantCompose && Build.VERSION.SDK_INT >= 34) {
            if (composeArtworkControls == null) {
                composeArtworkControls = MaterialGlassMediaControlsHost.createArtworkTransportController(
                        layout,
                        playerBackdropView,
                        play -> {
                            MediaController mc = MediaController.getInstance();
                            MessageObject mo = mc.getPlayingMessageObject();
                            if (mo == null || mc.isDownloadingCurrentMessage()) {
                                return;
                            }
                            if (play) {
                                mc.playMessage(mo);
                            } else {
                                mc.pauseMessage(mo);
                            }
                        },
                        () -> MediaController.getInstance().playPreviousMessage(),
                        () -> MediaController.getInstance().playNextMessage(),
                        () -> {
                            MediaController.getInstance().setPlaybackOrderType(SharedConfig.shuffleMusic ? 0 : 2);
                            updateModes(true);
                        },
                        () -> {
                            int mode = SharedConfig.repeatMode;
                            SharedConfig.setRepeatMode(mode == 0 ? 1 : mode == 1 ? 2 : 0);
                            updateModes(true);
                        },
                        initialPalette
                );
                if (composeArtworkControls != null) {
                    View composeView = composeArtworkControls.getView();
                    composeView.setElevation(0f);
                    composeView.setOutlineProvider(null);
                    int insertIdx = bubble != null ? layout.indexOfChild(bubble) : -1;
                    if (insertIdx >= 0) {
                        layout.addView(composeView, insertIdx);
                    } else {
                        layout.addView(composeView);
                    }
                }
            }
            if (composeCollapseButton == null) {
                composeCollapseButton = MaterialGlassMediaControlsHost.createIconButtonController(
                        header,
                        playerBackdropView,
                        MaterialGlassMediaControlsHost.ICON_COLLAPSE,
                        this::dismiss,
                        null,
                        initialPalette
                );
                if (composeCollapseButton != null) {
                    header.addView(composeCollapseButton.getView(), LayoutHelper.createFrame(52, 52, Gravity.LEFT | Gravity.CENTER_VERTICAL, -2, 0, 0, 0));
                }
            }
            if (composeMoreButton == null) {
                composeMoreButton = MaterialGlassMediaControlsHost.createIconButtonController(
                        header,
                        playerBackdropView,
                        MaterialGlassMediaControlsHost.ICON_MORE,
                        () -> showMenu(composeMoreButton != null ? composeMoreButton.getView() : moreButton),
                        null,
                        initialPalette
                );
                if (composeMoreButton != null) {
                    header.addView(composeMoreButton.getView(), LayoutHelper.createFrame(52, 52, Gravity.RIGHT | Gravity.CENTER_VERTICAL, 0, 0, -2, 0));
                }
            }
            if (composeLikeButton == null) {
                composeLikeButton = MaterialGlassMediaControlsHost.createIconButtonController(
                        titleRow,
                        playerBackdropView,
                        MaterialGlassMediaControlsHost.ICON_LIKE,
                        this::toggleProfile,
                        this::saveCurrentToSavedMessages,
                        initialPalette
                );
                if (composeLikeButton != null) {
                    titleRow.addView(composeLikeButton.getView(), LayoutHelper.createLinear(52, 52, Gravity.CENTER_VERTICAL, 10, 0, 0, 0));
                }
            }
            if (composeActionGroup == null) {
                composeActionGroup = MaterialGlassMediaControlsHost.createActionGroupController(
                        layout,
                        playerBackdropView,
                        this::handleComposeAction,
                        this::handleComposeActionLongClick,
                        initialPalette
                );
                if (composeActionGroup != null) {
                    View gv = composeActionGroup.getView();
                    gv.setElevation(0f);
                    gv.setOutlineProvider(null);
                    int insertIdx = bubble != null ? layout.indexOfChild(bubble) : -1;
                    if (insertIdx >= 0) {
                        layout.addView(gv, insertIdx);
                    } else {
                        layout.addView(gv);
                    }
                }
            }
        }
        useComposeTransport = wantCompose && composeArtworkControls != null;
        if (glassOverlayMode && morphProgress >= 0f) {
            restoreMorphCover();
            clearMorph();
        }
        if (isNativeGlassActive()) {
            syncComposeGlassSources();
            ensureNativeGlass();
            invalidateNativeGlassSource(true);
        } else if (isComposeGlassSourceActive()) {
            clearNativeGlassAttachments();
            ensureNativeGlass();
            nativeGlassSourceDirty = true;
            recordNativeGlassSourceIfNeeded();
            syncComposeGlassSources();
        } else {
            clearNativeGlassAttachments();
            syncComposeGlassSources();
        }
        if (composeArtworkControls != null) {
            composeArtworkControls.getView().setVisibility(useComposeTransport ? View.VISIBLE : View.GONE);
            composeArtworkControls.updatePlaying(!MediaController.getInstance().isMessagePaused());
        }
        boolean useComposeHeader = useComposeTransport && composeCollapseButton != null && composeMoreButton != null;
        if (composeCollapseButton != null) {
            composeCollapseButton.getView().setVisibility(useComposeHeader ? View.VISIBLE : View.GONE);
        }
        if (composeMoreButton != null) {
            composeMoreButton.getView().setVisibility(useComposeHeader ? View.VISIBLE : View.GONE);
        }
        collapseButton.setVisibility(useComposeHeader ? View.INVISIBLE : View.VISIBLE);
        moreButton.setVisibility(useComposeHeader ? View.INVISIBLE : View.VISIBLE);
        syncControlsVisibility();
        rebuildActionButtons();
        updateLike(false);
        syncComposeAccentAndStates();
        if (cover != null) {
            boolean hideCover = isFullBleedArtwork() || lyricsFraction >= 1f;
            cover.setVisibility(hideCover ? View.INVISIBLE : View.VISIBLE);
            if (isFullBleedArtwork() || cover.getShapeId() >= 0) {
                cover.setElevation(0f);
            } else {
                cover.setElevation(dp(14));
            }
        }
        if (playerBackdropView != null) {
            playerBackdropView.invalidate();
        }
        if (changed) {
            layout.requestLayout();
            layout.invalidate();
            root.invalidate();
        }
    }

    private void syncControlsVisibility() {
        if (controls == null) {
            return;
        }
        boolean showModes = PlayerStyle.showModes();
        if (useComposeTransport) {
            controls.setVisibility(View.GONE);
        } else {
            controls.setVisibility(View.VISIBLE);
            controls.prev.setVisibility(View.VISIBLE);
            controls.play.setVisibility(View.VISIBLE);
            controls.next.setVisibility(View.VISIBLE);
            controls.shuffle.setVisibility(showModes ? View.VISIBLE : View.GONE);
            controls.repeat.setVisibility(showModes ? View.VISIBLE : View.GONE);
        }
    }

    private android.graphics.drawable.Drawable createGlassCircleButtonDrawable(int fillColor, int strokeColor, int rippleColor) {
        GradientDrawable fill = new GradientDrawable();
        fill.setShape(GradientDrawable.OVAL);
        fill.setColor(fillColor);
        fill.setStroke(Math.max(1, dp(0.75f)), strokeColor);
        GradientDrawable mask = new GradientDrawable();
        mask.setShape(GradientDrawable.OVAL);
        mask.setColor(0xFFFFFFFF);
        android.graphics.drawable.RippleDrawable ripple = new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(rippleColor),
                fill,
                mask
        );
        return new android.graphics.drawable.InsetDrawable(ripple, dp(4));
    }

    private void drawGlassArtworkBackdrop(Canvas canvas, int w, int h, boolean applyCornerClip) {
        if (w <= 0 || h <= 0) {
            return;
        }
        float r = (!applyCornerClip || editorFraction > 0f) ? 0f : dp(28) * clamp01(root.getTranslationY() / dp(56));
        if (r > 0f) {
            artworkClipPath.rewind();
            artworkDstRect.set(0, 0, w, h + r);
            artworkClipPath.addRoundRect(artworkDstRect, r, r, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(artworkClipPath);
        }

        int baseSeed = colors != null ? colors.primaryContainer : 0xFF1F2430;
        if (artworkBaseGradient == null || lastArtworkBaseH != h || lastArtworkBaseSeed != baseSeed) {
            lastArtworkBaseH = h;
            lastArtworkBaseSeed = baseSeed;
            int topCol = ColorUtils.blendARGB(baseSeed, 0xFF0E1117, 0.35f);
            int midCol = ColorUtils.blendARGB(baseSeed, 0xFF0A0C12, 0.58f);
            int botCol = ColorUtils.blendARGB(baseSeed, 0xFF06070A, 0.88f);
            artworkBaseGradient = new android.graphics.LinearGradient(
                    0, 0, 0, h,
                    new int[]{topCol, midCol, botCol},
                    new float[]{0f, 0.52f, 1f},
                    android.graphics.Shader.TileMode.CLAMP
            );
        }
        artworkBasePaint.setShader(artworkBaseGradient);
        canvas.drawRect(0, 0, w, h, artworkBasePaint);

        Bitmap art = cover != null ? cover.getBitmap() : null;
        if (art != null && !art.isRecycled() && art.getWidth() > 0 && art.getHeight() > 0) {
            int bw = art.getWidth();
            int bh = art.getHeight();
            float viewRatio = w / (float) h;
            float bmpRatio = bw / (float) bh;
            if (bmpRatio > viewRatio) {
                int cropW = Math.max(1, Math.round(bh * viewRatio));
                int cropX = (bw - cropW) / 2;
                artworkSrcRect.set(cropX, 0, cropX + cropW, bh);
            } else {
                int cropH = Math.max(1, Math.round(bw / viewRatio));
                int cropY = (bh - cropH) / 2;
                artworkSrcRect.set(0, cropY, bw, cropY + cropH);
            }
            float s = Math.max(1.0f, artworkScale);
            float dw = w * s;
            float dh = h * s;
            float dx = (w - dw) / 2f + artworkDragX * 0.18f;
            float dy = (h - dh) / 2f;
            artworkDstRect.set(dx, dy, dx + dw, dy + dh);
            artworkPaint.setAlpha(255);
            canvas.drawBitmap(art, artworkSrcRect, artworkDstRect, artworkPaint);
        }

        if (lyricsFraction > 0.001f) {
            Bitmap blurred = ensureBlurredArt();
            if (blurred != null && !blurred.isRecycled()) {
                artworkSrcRect.set(0, 0, blurred.getWidth(), blurred.getHeight());
                artworkDstRect.set(0, 0, w, h);
                artworkPaint.setAlpha(Math.min(255, Math.round(255f * clamp01(lyricsFraction * 1.15f))));
                canvas.drawBitmap(blurred, artworkSrcRect, artworkDstRect, artworkPaint);
                artworkPaint.setAlpha(255);
            }
            artworkLyricsScrimPaint.setColor(ColorUtils.setAlphaComponent(0xFF000000, Math.round(160f * lyricsFraction)));
            canvas.drawRect(0, 0, w, h, artworkLyricsScrimPaint);
        }

        int topScrimH = Math.max(dp(96), getStatusBarHeight() + dp(104));
        if (artworkTopScrim == null || lastArtworkTopScrimH != topScrimH) {
            lastArtworkTopScrimH = topScrimH;
            artworkTopScrim = new android.graphics.LinearGradient(
                    0, 0, 0, topScrimH,
                    new int[]{0x7A000000, 0x33000000, 0x00000000},
                    new float[]{0f, 0.55f, 1f},
                    android.graphics.Shader.TileMode.CLAMP
            );
        }
        artworkTopScrimPaint.setShader(artworkTopScrim);
        canvas.drawRect(0, 0, w, topScrimH, artworkTopScrimPaint);

        int scrimTint = ColorUtils.blendARGB(colors != null ? colors.surface : 0xFF0D0F14, 0xFF050609, 0.78f) | 0xFF000000;
        float bottomScrimTop = h * 0.48f;
        if (artworkBottomScrim == null || lastArtworkBottomScrimH != h || lastArtworkBottomScrimColor != scrimTint) {
            lastArtworkBottomScrimH = h;
            lastArtworkBottomScrimColor = scrimTint;
            artworkBottomScrim = new android.graphics.LinearGradient(
                    0, bottomScrimTop, 0, h,
                    new int[]{
                            ColorUtils.setAlphaComponent(scrimTint, 0),
                            ColorUtils.setAlphaComponent(scrimTint, 20),
                            ColorUtils.setAlphaComponent(scrimTint, 52),
                            ColorUtils.setAlphaComponent(scrimTint, 88),
                            ColorUtils.setAlphaComponent(scrimTint, 115)
                    },
                    new float[]{0f, 0.28f, 0.56f, 0.80f, 1f},
                    android.graphics.Shader.TileMode.CLAMP
            );
        }
        artworkBottomScrimPaint.setShader(artworkBottomScrim);
        canvas.drawRect(0, bottomScrimTop, w, h, artworkBottomScrimPaint);

        if (r > 0f) {
            canvas.restore();
        }
    }

    private boolean hitInRoot(View view, float x, float y) {
        float left = 0;
        float top = 0;
        View v = view;
        while (v != null && v != root) {
            left += v.getLeft() + v.getTranslationX();
            top += v.getTop() + v.getTranslationY();
            if (!(v.getParent() instanceof View)) {
                return false;
            }
            v = (View) v.getParent();
        }
        return v == root && x >= left && x < left + view.getWidth() && y >= top && y < top + view.getHeight();
    }

    @Override
    protected void onInsetsChanged() {
        padEditorPanel();
    }

    private void padEditorPanel() {
        if (editorPanel != null) {
            editorPanel.setPadding(getLeftInset(), 0, getRightInset(), 0);
        }
    }

    @Override
    protected boolean canDismissWithSwipe() {
        if (morphProgress >= 0f || closing || editing || editorFraction > 0f) {
            return false;
        }
        return !touchInLyrics || !lyricsView.canScrollUp();
    }

    @Override
    public void show() {
        super.show();
        instance = this;
        NotificationCenter nc = NotificationCenter.getInstance(account);
        nc.addObserver(this, NotificationCenter.messagePlayingDidReset);
        nc.addObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        nc.addObserver(this, NotificationCenter.messagePlayingDidStart);
        nc.addObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        nc.addObserver(this, NotificationCenter.fileLoaded);
        nc.addObserver(this, NotificationCenter.audioInfoLoaded);
        nc.addObserver(this, NotificationCenter.musicIdsLoaded);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.messagePlayingSpeedChanged);
        LiquidGlassConfig.addListener(glassConfigListener);
        SleepTimer.getInstance().addListener(sleepListener);
        syncGlassOverlayMode(false);
        updateSleepButton();
        applySystemBars(true);
    }

    public void setTransitionSource(PlayerMiniView source) {
        miniSource = source;
    }

    public void dismissImmediately() {
        skipMorph = true;
        try {
            dismiss();
        } catch (Throwable ignored) {}
    }

    @Override
    public void dismiss() {
        if (closing) {
            return;
        }
        if (editing && !skipMorph && !isDismissed()) {
            closeEditor();
            return;
        }
        if (!skipMorph && miniSource != null && !isDismissed()) {
            if (morphProgress >= 0f) {
                boolean preview = backPreview;
                closing = true;
                detach();
                cancelBackAnimator();
                if (preview) {
                    backPreview = false;
                    if (morphCoverView != null) {
                        morphCoverView.setVisibility(View.INVISIBLE);
                    }
                }
                startMorph(morphProgress, 0f, preview ? 380 : 300, this::finishMorphClose);
                return;
            }
            float ty = root.getTranslationY();
            root.setTranslationY(0);
            if (prepareMorph(true)) {
                closing = true;
                detach();
                cancelSheetAnimation();
                morphTo.set(0, ty, root.getWidth(), root.getHeight() + ty);
                morphToRadius = dp(28) * clamp01(ty / dp(56));
                morphCoverTo.offset(0, ty);
                startMorph(1f, 0f, 380, this::finishMorphClose);
                return;
            }
            root.setTranslationY(ty);
        }
        detach();
        if (morphAnimator != null) {
            morphAnimator.removeAllListeners();
            morphAnimator.cancel();
            morphAnimator = null;
        }
        cancelGlassSheetAnimator();
        if (morphProgress >= 0f) {
            cancelBackAnimator();
            backPreview = false;
            restoreMorphCover();
            clearMorph();
        }
        if (miniSource != null) {
            miniSource.setTransitionHidden(false);
        }
        closing = true;
        super.dismiss();
    }

    private void finishMorphClose() {
        if (miniSource != null) {
            miniSource.setTransitionHidden(false);
        }
        root.setVisibility(View.INVISIBLE);
        backDrawable.setAlpha(0);
        skipDismissAnimation();
        super.dismiss();
    }

    @Override
    public void dismissInternal() {
        cancelGlassSheetAnimator();
        if (miniSource != null) {
            miniSource.setTransitionHidden(false);
        }
        super.dismissInternal();
    }

    @Override
    protected boolean onCustomCloseAnimation() {
        if (!glassOverlayMode || skipMorph || root == null || root.getWidth() == 0 || root.getHeight() == 0) {
            return false;
        }
        cancelGlassSheetAnimator();
        final float fromY = root.getTranslationY();
        final float endY = Math.max(fromY + dp(180), root.getHeight() * 0.30f);
        final float fromScaleX = root.getScaleX();
        final float fromScaleY = root.getScaleY();
        final float endScale = 0.955f;
        final float fromAlpha = root.getAlpha();
        final int fromDim = backDrawable.getAlpha();
        root.setPivotX(root.getWidth() / 2f);
        root.setPivotY(root.getHeight());
        glassSheetAnimator = ValueAnimator.ofFloat(0f, 1f);
        glassSheetAnimator.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            root.setTranslationY(fromY + (endY - fromY) * t);
            root.setScaleX(fromScaleX + (endScale - fromScaleX) * t);
            root.setScaleY(fromScaleY + (endScale - fromScaleY) * t);
            root.setAlpha(fromAlpha * (1f - t));
            backDrawable.setAlpha((int) (fromDim * (1f - t)));
        });
        glassSheetAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (glassSheetAnimator != animation) {
                    return;
                }
                glassSheetAnimator = null;
                root.setVisibility(View.INVISIBLE);
                backDrawable.setAlpha(0);
                AndroidUtilities.runOnUIThread(() -> {
                    try {
                        dismissInternal();
                    } catch (Exception e) {
                        FileLog.e(e);
                    }
                });
            }
        });
        glassSheetAnimator.setDuration(280);
        glassSheetAnimator.setInterpolator(EMPHASIZED);
        glassSheetAnimator.start();
        return true;
    }

    @Override
    protected boolean onCustomOpenAnimation() {
        root.setTranslationY(0);
        if (glassOverlayMode) {
            if (root.getWidth() == 0 || root.getHeight() == 0) {
                return false;
            }
            cancelGlassSheetAnimator();
            final float startY = Math.max(dp(180), root.getHeight() * 0.28f);
            final float startScale = 0.955f;
            final int targetDim = dimBehind ? dimBehindAlpha : 0;
            root.setPivotX(root.getWidth() / 2f);
            root.setPivotY(root.getHeight());
            root.setTranslationY(startY);
            root.setScaleX(startScale);
            root.setScaleY(startScale);
            root.setAlpha(0f);
            backDrawable.setAlpha(0);
            glassSheetAnimator = ValueAnimator.ofFloat(0f, 1f);
            glassSheetAnimator.addUpdateListener(a -> {
                float t = (float) a.getAnimatedValue();
                root.setTranslationY(startY * (1f - t));
                float s = startScale + (1f - startScale) * t;
                root.setScaleX(s);
                root.setScaleY(s);
                root.setAlpha(clamp01(t * 1.15f));
                backDrawable.setAlpha((int) (targetDim * clamp01(t)));
            });
            glassSheetAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (glassSheetAnimator != animation) {
                        return;
                    }
                    glassSheetAnimator = null;
                    root.setTranslationY(0f);
                    root.setScaleX(1f);
                    root.setScaleY(1f);
                    root.setAlpha(1f);
                    backDrawable.setAlpha(targetDim);
                    applySystemBars(true);
                    invalidateNativeGlassSource(false);
                    invalidateComposeBackdrop();
                    onOpenAnimationEnd();
                    if (delegate != null) {
                        delegate.onOpenAnimationEnd();
                    }
                }
            });
            glassSheetAnimator.setDuration(300);
            glassSheetAnimator.setInterpolator(EMPHASIZED);
            glassSheetAnimator.start();
            return true;
        }
        if (!prepareMorph(true)) {
            return false;
        }
        morphTo.set(0, 0, root.getWidth(), root.getHeight());
        morphToRadius = 0;
        startMorph(0f, 1f, 420, () -> {
            clearMorph();
            restoreMorphCover();
            if (cover.getShapeId() >= 0) {
                cover.setElevation(0);
                cover.setTranslationZ(0);
            } else {
                cover.setTranslationZ(-cover.getElevation());
                cover.animate().translationZ(0).setDuration(250).start();
            }
            morphBarsState = -1;
            applySystemBars(true);
            onOpenAnimationEnd();
            if (delegate != null) {
                delegate.onOpenAnimationEnd();
            }
        });
        return true;
    }

    @Override
    protected boolean onCustomBackStarted(int swipeDirection) {
        if (miniSource == null || skipMorph || editing || editorFraction > 0f) {
            return false;
        }
        if (closing || (morphProgress >= 0f && !backPreview)) {
            return true;
        }
        if (backPreview) {
            cancelBackAnimator();
        } else if (root.getTranslationY() != 0f || !prepareMorph(false)) {
            return false;
        } else {
            morphCoverBase.set(morphCoverTo);
            morphCoverBaseRadius = morphCoverToRadius;
            morphProgress = 1f;
            backProgress = 0f;
            backPreview = true;
        }
        backDirection = swipeDirection;
        applyBackPreview();
        return true;
    }

    @Override
    protected void onCustomBackProgressed(float progress) {
        if (!backPreview || closing) {
            return;
        }
        cancelBackAnimator();
        backProgress = progress;
        applyBackPreview();
    }

    @Override
    protected void onCustomBackCancelled() {
        if (!backPreview || closing) {
            return;
        }
        cancelBackAnimator();
        backAnimator = ValueAnimator.ofFloat(backProgress, 0f);
        backAnimator.addUpdateListener(a -> {
            backProgress = (float) a.getAnimatedValue();
            applyBackPreview();
        });
        backAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                backAnimator = null;
                backPreview = false;
                clearMorph();
                if (miniSource != null) {
                    miniSource.setTransitionHidden(false);
                }
                morphBarsState = -1;
                applySystemBars(true);
            }
        });
        backAnimator.setDuration((long) (250 * clamp01(backProgress)));
        backAnimator.setInterpolator(CubicBezierInterpolator.DEFAULT);
        backAnimator.start();
    }

    private void applyBackPreview() {
        float t = BACK_GESTURE.getInterpolation(clamp01(backProgress));
        float w = root.getWidth();
        float h = root.getHeight();
        float s = 1f - 0.1f * t;
        float inset = (w - w * s) / 2f;
        float left = inset + Math.max(0f, inset - dp(8)) * backDirection;
        float top = Math.max(h / 2f, Math.min(h, morphFrom.centerY())) * (1f - s);
        morphTo.set(left, top, left + w * s, top + h * s);
        morphToRadius = dp(28) * t;
        morphCoverTo.set(left + morphCoverBase.left * s, top + morphCoverBase.top * s, left + morphCoverBase.right * s, top + morphCoverBase.bottom * s);
        morphCoverToRadius = morphCoverBaseRadius * s;
        applyMorph();
    }

    private void cancelBackAnimator() {
        if (backAnimator != null) {
            backAnimator.removeAllListeners();
            backAnimator.cancel();
            backAnimator = null;
        }
    }

    private void restoreMorphCover() {
        if (morphCoverView == cover) {
            cover.setVisibility(isFullBleedArtwork() || lyricsFraction >= 1f ? View.INVISIBLE : View.VISIBLE);
        } else if (morphCoverView != null) {
            morphCoverView.setVisibility(View.VISIBLE);
        }
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static void lerpRect(RectF a, RectF b, float t, RectF out) {
        out.set(a.left + (b.left - a.left) * t, a.top + (b.top - a.top) * t, a.right + (b.right - a.right) * t, a.bottom + (b.bottom - a.bottom) * t);
    }

    private void rectInRoot(View view, RectF out) {
        float x = 0;
        float y = 0;
        View v = view;
        while (v != null && v != root) {
            x += v.getLeft() + v.getTranslationX();
            y += v.getTop() + v.getTranslationY();
            v = v.getParent() instanceof View ? (View) v.getParent() : null;
        }
        float px = view.getPivotX();
        float py = view.getPivotY();
        float sx = view.getScaleX();
        float sy = view.getScaleY();
        out.set(x + px * (1f - sx), y + py * (1f - sy), x + px + (view.getWidth() - px) * sx, y + py + (view.getHeight() - py) * sy);
    }

    private boolean prepareMorph(boolean hideCover) {
        PlayerMiniView mini = miniSource;
        if (glassOverlayMode || skipMorph || editing || editorFraction > 0f || mini == null || !mini.canTransition() || root.getWidth() == 0 || !root.isAttachedToWindow()) {
            return false;
        }
        if (lyricsAnimator != null && lyricsAnimator.isRunning()) {
            lyricsAnimator.end();
        }
        View coverView = lyricsFraction >= 0.5f ? smallCover : cover;
        morphCoverView = coverView;
        int[] loc = new int[2];
        root.getLocationOnScreen(loc);
        mini.getCardRect(morphFrom);
        morphFrom.offset(-loc[0], -loc[1]);
        mini.getCoverRect(morphCoverFrom);
        morphCoverFrom.offset(-loc[0], -loc[1]);
        morphFromRadius = mini.getCardRadius();
        morphCoverFromRadius = mini.getCoverRadius();
        morphFromColor = mini.getCardColor();
        recycleSnapshot();
        morphSnapshot = mini.captureCard();
        Bitmap bitmap = coverView instanceof CoverImage ? ((CoverImage) coverView).getImageReceiver().getBitmap() : null;
        morphCoverBitmap = bitmap != null ? bitmap : mini.getCoverBitmap();
        rectInRoot(coverView, morphCoverTo);
        morphCoverToRadius = coverView == cover ? dp(28) * cover.getScaleX() : dp(16);
        if (activity != null && activity.getWindow() != null) {
            int flags = activity.getWindow().getDecorView().getSystemUiVisibility();
            underLightStatus = (flags & View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) != 0;
            underLightNav = (flags & View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR) != 0;
        }
        morphBarsState = -1;
        mini.setTransitionHidden(true);
        if (hideCover && coverView != null) {
            coverView.setVisibility(View.INVISIBLE);
        }
        layout.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        return true;
    }

    private void startMorph(float from, float to, long duration, Runnable onEnd) {
        if (morphAnimator != null) {
            morphAnimator.removeAllListeners();
            morphAnimator.cancel();
        }
        morphProgress = from;
        applyMorph();
        morphAnimator = ValueAnimator.ofFloat(from, to);
        morphAnimator.addUpdateListener(a -> {
            morphProgress = (float) a.getAnimatedValue();
            applyMorph();
        });
        morphAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                morphAnimator = null;
                onEnd.run();
            }
        });
        morphAnimator.setDuration(duration);
        morphAnimator.setInterpolator(EMPHASIZED);
        morphAnimator.start();
    }

    private void applyMorph() {
        float p = morphProgress;
        lerpRect(morphFrom, morphTo, p, morphRect);
        float s = morphRect.width() / Math.max(1, root.getWidth());
        layout.setPivotX(0);
        layout.setPivotY(0);
        layout.setScaleX(s);
        layout.setScaleY(s);
        layout.setTranslationX(morphRect.left);
        layout.setTranslationY(morphRect.top);
        layout.setAlpha(clamp01((p - 0.35f) / 0.65f));
        backDrawable.setAlpha(dimBehind ? (int) (dimBehindAlpha * clamp01(p)) : 0);
        updateMorphBars();
        root.invalidate();
    }

    private void clearMorph() {
        morphProgress = -1f;
        layout.setScaleX(1f);
        layout.setScaleY(1f);
        layout.setTranslationX(0);
        layout.setTranslationY(0);
        layout.setAlpha(1f);
        layout.setLayerType(View.LAYER_TYPE_NONE, null);
        recycleSnapshot();
        morphCoverBitmap = null;
        root.invalidate();
    }

    private void recycleSnapshot() {
        if (morphSnapshot != null) {
            morphSnapshot.recycle();
            morphSnapshot = null;
        }
    }

    private void updateMorphBars() {
        int state = morphProgress > 0.5f ? 1 : 0;
        if (state == morphBarsState) {
            return;
        }
        morphBarsState = state;
        if (state == 1) {
            boolean light = !isBackdropDark();
            setBars(light, light);
        } else {
            setBars(underLightStatus, underLightNav);
        }
    }

    private void drawMorphBackground(Canvas canvas) {
        float p = morphProgress;
        lerpRect(morphFrom, morphTo, p, morphRect);
        float r = morphFromRadius + (morphToRadius - morphFromRadius) * p;
        morphPath.rewind();
        morphPath.addRoundRect(morphRect, r, r, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(morphPath);
        backgroundPaint.setColor(ColorUtils.blendARGB(morphFromColor, colors.surface, clamp01(p / 0.5f)));
        canvas.drawRect(morphRect, backgroundPaint);
    }

    private void drawMorphForeground(Canvas canvas) {
        float p = morphProgress;
        Bitmap snapshot = morphSnapshot;
        if (snapshot != null && !snapshot.isRecycled()) {
            float a = 1f - clamp01(p / 0.3f);
            if (a > 0f) {
                canvas.save();
                float s = morphRect.width() / snapshot.getWidth();
                canvas.translate(morphRect.left, morphRect.top);
                canvas.scale(s, s);
                morphPaint.setAlpha((int) (255 * a));
                canvas.drawBitmap(snapshot, 0, 0, morphPaint);
                canvas.restore();
            }
        }
        canvas.restore();
        if (backPreview || morphCoverView == null || morphCoverFrom.isEmpty()) {
            return;
        }
        lerpRect(morphCoverFrom, morphCoverTo, p, morphCover);
        if (morphCover.width() <= 0f || morphCover.height() <= 0f) {
            return;
        }
        float r = morphCoverFromRadius + (morphCoverToRadius - morphCoverFromRadius) * p;
        morphPath.rewind();
        int fullShape = morphCoverView instanceof CoverImage ? ((CoverImage) morphCoverView).getShapeId() : -1;
        int miniShape = miniSource != null ? miniSource.getCoverShapeId() : -1;
        if (fullShape >= 0 || miniShape >= 0) {
            Path customShape = null;
            if (miniShape >= 0 && fullShape >= 0) {
                if (miniShape == fullShape) {
                    customShape = app.exteraless.appearance.Md3AvatarShapes.getShapePath(
                            fullShape,
                            morphCover.left,
                            morphCover.top,
                            morphCover.width(),
                            morphCover.height()
                    );
                } else {
                    customShape = app.exteraless.appearance.Md3AvatarShapes.getMorphPath(
                            miniShape,
                            fullShape,
                            p,
                            morphCover.left,
                            morphCover.top,
                            morphCover.width(),
                            morphCover.height()
                    );
                }
            } else if (miniShape >= 0) {
                customShape = app.exteraless.appearance.Md3AvatarShapes.getMorphPath(
                        miniShape,
                        app.exteraless.appearance.Md3AvatarShapes.SHAPE_SQUARE,
                        p,
                        morphCover.left,
                        morphCover.top,
                        morphCover.width(),
                        morphCover.height()
                );
            } else {
                customShape = app.exteraless.appearance.Md3AvatarShapes.getMorphPath(
                        app.exteraless.appearance.Md3AvatarShapes.SHAPE_SQUARE,
                        fullShape,
                        p,
                        morphCover.left,
                        morphCover.top,
                        morphCover.width(),
                        morphCover.height()
                );
            }
            if (customShape != null) {
                morphPath.set(customShape);
            } else {
                float safeR = Math.max(0f, Math.min(Math.min(morphCover.width(), morphCover.height()) * 0.5f, r));
                morphPath.addRoundRect(morphCover, safeR, safeR, Path.Direction.CW);
            }
        } else {
            float safeR = Math.max(0f, Math.min(Math.min(morphCover.width(), morphCover.height()) * 0.5f, r));
            morphPath.addRoundRect(morphCover, safeR, safeR, Path.Direction.CW);
        }
        canvas.save();
        canvas.clipPath(morphPath);
        Bitmap bitmap = morphCoverBitmap;
        if (bitmap != null && !bitmap.isRecycled() && bitmap.getWidth() > 0 && bitmap.getHeight() > 0) {
            int bw = bitmap.getWidth();
            int bh = bitmap.getHeight();
            float ratio = morphCover.width() / Math.max(1f, morphCover.height());
            if (bw / (float) bh > ratio) {
                int w = (int) (bh * ratio);
                int x = (bw - w) / 2;
                morphSrc.set(x, 0, x + w, bh);
            } else {
                int h = (int) (bw / ratio);
                int y = (bh - h) / 2;
                morphSrc.set(0, y, bw, y + h);
            }
            morphPaint.setAlpha(255);
            canvas.drawBitmap(bitmap, morphSrc, morphCover, morphPaint);
        } else {
            backgroundPaint.setColor(colors.primaryContainer);
            canvas.drawRect(morphCover, backgroundPaint);
        }
        canvas.restore();
    }

    private void drawGradientBackground(Canvas canvas, RectF rect, float r) {
        if (bgGradient == null || lastGradientSeed != colors.surface) {
            lastGradientSeed = colors.surface;
            int topColor = colors.surface;
            int bottomColor = ColorUtils.blendARGB(colors.surface, 0xff000000, dark ? 0.45f : 0.25f);
            bgGradient = new android.graphics.LinearGradient(0, 0, 0, rect.bottom, topColor, bottomColor, android.graphics.Shader.TileMode.CLAMP);
        }
        backgroundPaint.setShader(bgGradient);
        canvas.drawRoundRect(rect, r, r, backgroundPaint);
    }

    private void invalidateBlurredBackground() {
        cachedBlurredArt = null;
        lastBlurredKey = null;
        lastBlurredSource = null;
        if (playerBackdropView != null) {
            playerBackdropView.invalidate();
        }
        invalidateNativeGlassSource(false);
        invalidateComposeBackdrop();
        if (root != null) {
            root.invalidate();
        }
    }

    private void onCoverBitmapChanged(MessageObject mo, Bitmap bitmap) {
        if (mo == current || (mo != null && TextUtils.equals(PlayerArt.key(mo), currentKey))) {
            invalidateBlurredBackground();
        }
    }

    private Bitmap ensureBlurredArt() {
        Bitmap art = cover != null ? cover.getBitmap() : null;
        Bitmap prevSource = lastBlurredSource != null ? lastBlurredSource.get() : null;
        if (art != null && !art.isRecycled()) {
            if (cachedBlurredArt == null || cachedBlurredArt.isRecycled() || !TextUtils.equals(currentKey, lastBlurredKey) || prevSource != art) {
                Bitmap src = art;
                boolean copiedSrc = false;
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && art.getConfig() == Bitmap.Config.HARDWARE) {
                        src = art.copy(Bitmap.Config.ARGB_8888, false);
                        copiedSrc = src != null;
                    }
                    if (src != null) {
                        Bitmap small = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888);
                        Canvas blurCanvas = new Canvas(small);
                        bgSrcRect.set(0, 0, src.getWidth(), src.getHeight());
                        Rect dstRect = new Rect(0, 0, 80, 80);
                        Paint scalePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
                        blurCanvas.drawBitmap(src, bgSrcRect, dstRect, scalePaint);
                        org.telegram.messenger.Utilities.stackBlurBitmap(small, 24);
                        cachedBlurredArt = small;
                        lastBlurredKey = currentKey;
                        lastBlurredSource = new java.lang.ref.WeakReference<>(art);
                    } else {
                        cachedBlurredArt = null;
                    }
                } catch (Throwable ignore) {
                    cachedBlurredArt = null;
                } finally {
                    if (copiedSrc && src != null && !src.isRecycled()) {
                        src.recycle();
                    }
                }
            }
        } else {
            cachedBlurredArt = null;
            lastBlurredKey = null;
            lastBlurredSource = null;
        }
        return cachedBlurredArt;
    }

    private void drawBlurredBackground(Canvas canvas, RectF rect, float r) {
        Bitmap blurred = ensureBlurredArt();
        if (blurred != null && !blurred.isRecycled()) {
            canvas.save();
            bgPath.reset();
            bgPath.addRoundRect(rect, r, r, Path.Direction.CW);
            canvas.clipPath(bgPath);
            bgSrcRect.set(0, 0, blurred.getWidth(), blurred.getHeight());
            canvas.drawBitmap(blurred, bgSrcRect, rect, morphPaint);
            scrimPaint.setColor(dark ? 0x99000000 : 0x77000000);
            canvas.drawRect(rect, scrimPaint);
            canvas.restore();
        } else {
            drawGradientBackground(canvas, rect, r);
        }
    }

    private void detach() {
        if (detached) {
            return;
        }
        detached = true;
        if (cover != null) {
            cover.release();
        }
        if (smallCover != null) {
            smallCover.release();
        }
        cachedBlurredArt = null;
        lastBlurredKey = null;
        lastBlurredSource = null;
        try {
            if (getWindow() != null && isShowing()) {
                getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
            }
        } catch (Throwable ignored) {}
        if (instance == this) {
            instance = null;
        }
        NotificationCenter nc = NotificationCenter.getInstance(account);
        nc.removeObserver(this, NotificationCenter.messagePlayingDidReset);
        nc.removeObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        nc.removeObserver(this, NotificationCenter.messagePlayingDidStart);
        nc.removeObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        nc.removeObserver(this, NotificationCenter.fileLoaded);
        nc.removeObserver(this, NotificationCenter.audioInfoLoaded);
        nc.removeObserver(this, NotificationCenter.musicIdsLoaded);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.messagePlayingSpeedChanged);
        LiquidGlassConfig.removeListener(glassConfigListener);
        SleepTimer.getInstance().removeListener(sleepListener);
        if (artworkScaleAnimator != null) {
            artworkScaleAnimator.cancel();
            artworkScaleAnimator = null;
        }
        if (artworkDragAnimator != null) {
            artworkDragAnimator.cancel();
            artworkDragAnimator = null;
        }
        if (nativeGlassPositionWatcher != null) {
            nativeGlassPositionWatcher.shutdown();
            nativeGlassPositionWatcher = null;
        }
        if (colorAnimator != null) {
            colorAnimator.cancel();
        }
        cancelPendingLoading();
        lyricsLoadingInFlight = false;
        isTranslatingLyrics = false;
        lyricsRequestId++;
    }

    public static void onModesChanged() {
        if (instance != null) {
            instance.updateModes(true);
        }
    }

    public static void onStyleSettingsChanged() {
        if (instance != null) {
            instance.applyStyle(true);
        }
    }

    public static void onLyricsSettingsChanged() {
        if (instance != null && instance.lyricsView != null) {
            instance.lyricsView.refreshStyle();
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.messagePlayingDidStart) {
            SleepTimer.getInstance().onTrackFinished();
            MessageObject mo = MediaController.getInstance().getPlayingMessageObject();
            if (mo == null || !mo.isMusic()) {
                dismissImmediately();
                return;
            }
            bind(mo, true);
        } else if (id == NotificationCenter.messagePlayingDidReset) {
            SleepTimer.getInstance().onTrackFinished();
            MessageObject mo = MediaController.getInstance().getPlayingMessageObject();
            if (mo == null || !mo.isMusic()) {
                dismissImmediately();
            } else {
                bind(mo, true);
            }
        } else if (id == NotificationCenter.messagePlayingPlayStateChanged) {
            updatePlayState(true);
            updateProgress();
            if (current != null && MediaController.getInstance().isPlayingMessage(current)) {
                triggerBackgroundRecognition(current);
            }
        } else if (id == NotificationCenter.messagePlayingProgressDidChanged) {
            updateProgress();
        } else if (id == NotificationCenter.audioInfoLoaded) {
            MessageObject mo = current;
            if (mo != null && PlayerArt.isPlaying(mo)) {
                if (args != null && args.length > 0 && args[0] instanceof MessageObject
                        && !TextUtils.equals(PlayerArt.key((MessageObject) args[0]), currentKey)) {
                    return;
                }
                cover.setMessage(mo);
                smallCover.setMessage(mo);
                invalidateBlurredBackground();
                lyricsView.refreshStyle();
                if (lyricsMode && lyricsView.getState() != LyricsView.STATE_LYRICS && lyricsView.getState() != LyricsView.STATE_INSTRUMENTAL) {
                    refreshLyricsIfNeeded(mo);
                }
                triggerBackgroundRecognition(mo);
            }
        } else if (id == NotificationCenter.fileLoaded) {
            MessageObject mo = current;
            if (mo != null && mo.getDocument() != null && TextUtils.equals((String) args[0], FileLoader.getAttachFileName(mo.getDocument()))) {
                cover.setMessage(mo);
                smallCover.setMessage(mo);
                invalidateBlurredBackground();
                lyricsView.refreshStyle();
                if (lyricsMode && lyricsView.getState() != LyricsView.STATE_LYRICS && lyricsView.getState() != LyricsView.STATE_INSTRUMENTAL) {
                    refreshLyricsIfNeeded(mo);
                }
                triggerBackgroundRecognition(mo);
            }
        } else if (id == NotificationCenter.musicIdsLoaded) {
            updateLike(true);
        } else if (id == NotificationCenter.messagePlayingSpeedChanged) {
            updateSpeed();
        }
    }

    private void bind(MessageObject mo, boolean animated) {
        if (mo == null) {
            return;
        }
        String key = PlayerArt.key(mo);
        boolean changed = !TextUtils.equals(key, currentKey);
        current = mo;
        currentKey = key;
        PlayerArt.preloadPlaylistAhead(mo);
        titleView.setText(mo.getMusicTitle());
        artistView.setText(mo.getMusicAuthor());
        smallTitle.setText(mo.getMusicTitle());
        smallArtist.setText(mo.getMusicAuthor());
        int shapeId = PlayerArt.getOrCycleShape(mo);
        cover.setShapeId(shapeId, animated && changed);
        smallCover.setShapeId(shapeId, animated && changed);
        cover.setMessage(mo);
        smallCover.setMessage(mo);
        if (changed) {
            invalidateBlurredBackground();
            seekBar.cancelSeek();
            seekBar.animateResetToZero();
            if (AppearanceConfig.playerColorStyle() == 1) {
                animateColors(PlayerColors.fromSeed(fallbackSeed, dark), animated);
            } else {
                Integer seed = PlayerArt.cachedSeed(mo);
                if (seed != null) {
                    animateColors(PlayerColors.fromSeed(seed, dark), animated);
                } else {
                    animateColors(PlayerColors.fromSeed(fallbackSeed, dark), animated);
                }
            }
            lyricsRequestId++;
            cancelPendingLoading();
            currentLyrics = null;
            lyricsKey = null;
            lyricsQueryKey = null;
            lyricsLoadingInFlight = false;
            isTranslatingLyrics = false;
            if (translateButton != null) {
                translateButton.setAlpha(1.0f);
            }
            sourceView.setText(null);
            if (lyricsMode) {
                loadLyrics();
            } else {
                lyricsView.showState(LyricsView.STATE_OFFER);
            }
        }
        triggerBackgroundRecognition(mo);
        updateHeader();
        updateLike(animated);
        updateModes(animated);
        updateSpeed();
        updatePlayState(animated);
        updateProgress();
    }

    private void onSeed(MessageObject mo, int seed) {
        if (mo == current || (mo != null && TextUtils.equals(PlayerArt.key(mo), currentKey))) {
            invalidateBlurredBackground();
            if (AppearanceConfig.playerColorStyle() != 1) {
                animateColors(PlayerColors.fromSeed(seed, dark), true);
            }
        }
    }

    private void updateHeader() {
        MessageObject mo = current;
        if (mo == null) {
            return;
        }
        LocalPlaylistsController.LocalPlaylist playlist = GlobalPlaylistsStore.getInstance().getPlayingPlaylist();
        if (playlist != null) {
            headerLabel.setText(getString(R.string.OEPlayerFromPlaylist));
            headerTitle.setText(playlist.name != null ? playlist.name : "");
        } else {
            MessagesController.SavedMusicList saved = MediaController.getInstance().currentSavedMusicList;
            if (saved != null) {
                headerLabel.setText(getString(R.string.OEPlayerFromProfile));
                headerTitle.setText(DialogObject.getShortName(saved.currentAccount, saved.dialogId));
            } else if (MediaController.getInstance().currentPlaylistIsGlobalSearch()) {
                headerLabel.setText(getString(R.string.OEPlayerFromSearch));
                headerTitle.setText(getString(R.string.OEPlayerMusic));
            } else {
                long did = mo.getDialogId();
                headerLabel.setText(getString(R.string.OEPlayerFromChat));
                if (did == UserConfig.getInstance(account).getClientUserId()) {
                    headerTitle.setText(getString(R.string.SavedMessages));
                } else {
                    headerTitle.setText(DialogObject.getName(account, did));
                }
            }
        }
    }

    private void updateLike(boolean animated) {
        MessageObject mo = current;
        boolean visible = mo != null && PlayerStyle.showLike() && (!PlayerActions.noForwards(mo) || mo.getDocument() == null);
        boolean useComposeLike = useComposeTransport && composeLikeButton != null;
        likeButton.setVisibility(visible && !useComposeLike ? View.VISIBLE : View.GONE);
        if (composeLikeButton != null) {
            composeLikeButton.getView().setVisibility(visible && useComposeLike ? View.VISIBLE : View.GONE);
        }
        if (titleSpacer != null) {
            titleSpacer.setVisibility(visible && PlayerStyle.titleCentered() ? View.VISIBLE : View.GONE);
        }
        if (!visible) {
            syncComposeAccentAndStates();
            return;
        }
        boolean saved = PlayerActions.isSavedToProfile(mo);
        likeButton.setActive(saved, animated);
        likeButton.setRadius(dp(saved ? 14 : 24), animated);
        if (likeGlassDrawable != null && isNativeGlassActive()) {
            likeGlassDrawable.setRadius(dp(saved ? 14 : 24));
        }
        if (composeLikeButton != null) {
            composeLikeButton.setActive(saved);
        }
        if (bottomLikeButton != null) {
            bottomLikeButton.setActive(saved, animated);
            bottomLikeButton.setRadius(dp(saved ? 14 : 24), animated);
            bottomLikeButton.setContentDescription(getString(saved ? R.string.ProfilePlaylistRemoveFromProfile : R.string.AudioSaveToMyProfile));
        }
        heartIcon.setFillStroke(saved);
        likeButton.setContentDescription(getString(saved ? R.string.ProfilePlaylistRemoveFromProfile : R.string.AudioSaveToMyProfile));
        syncComposeAccentAndStates();
    }

    private void toggleProfile() {
        MessageObject mo = current;
        if (mo == null) {
            return;
        }
        if (mo.getDocument() != null && mo.getDocument().id != 0) {
            if (PlayerActions.isProfileSavePending(mo)) {
                return;
            }
            boolean save = !PlayerActions.isSavedToProfile(mo);
            likeButton.setActive(save, true);
            likeButton.setRadius(dp(save ? 14 : 24), true);
            if (bottomLikeButton != null) {
                bottomLikeButton.setActive(save, true);
                bottomLikeButton.setRadius(dp(save ? 14 : 24), true);
            }
            heartIcon.setFillStroke(save);
            PlayerActions.saveToProfile(mo, save, error -> {
                Theme.ResourcesProvider rp = colors.provider(resourcesProvider);
                if (error != null) {
                    updateLike(true);
                    if ("CLIENT_LOCAL_TRACK_NOT_SUPPORTED".equals(error.text)) {
                        BulletinFactory.of(root, rp).createSimpleBulletin(R.drawable.msg_retry,
                                getString(R.string.OEPlayerLocalTrackNotSupported)).show();
                    } else {
                        BulletinFactory.of(root, rp).showForError(error);
                    }
                    return;
                }
                MessagesController.SavedMusicList list = MediaController.getInstance().currentSavedMusicList;
                if (!save && list != null && list.dialogId == UserConfig.getInstance(mo.currentAccount).getClientUserId()) {
                    list.remove(mo);
                    if (list.list.isEmpty()) {
                        MediaController.getInstance().cleanup();
                        dismissImmediately();
                        return;
                    }
                    NotificationCenter.getInstance(mo.currentAccount).postNotificationName(NotificationCenter.musicListLoaded, list);
                }
                updateLike(true);
                BulletinFactory.of(root, rp).createSimpleBulletin(save ? R.raw.saved_messages : R.raw.ic_delete,
                        getString(save ? R.string.AudioSaveToMyProfileSaved : R.string.AudioSaveToMyProfileUnsaved)).show();
            });
        } else {
            Theme.ResourcesProvider rp = colors.provider(resourcesProvider);
            BulletinFactory.of(root, rp).createSimpleBulletin(R.drawable.msg_retry,
                    getString(R.string.OEPlayerLocalTrackNotSupported)).show();
            LocalPlaylistsController.getInstance().showAddToPlaylistDialog(activity, mo, rp);
        }
    }

    public void saveCurrentToSavedMessages() {
        MessageObject mo = current;
        if (mo == null) {
            return;
        }
        if (mo.getDocument() != null && mo.getId() > 0 && !PlayerActions.noForwards(mo)) {
            PlayerActions.forwardTo(activity, mo, UserConfig.getInstance(mo.currentAccount).getClientUserId());
        }
        Theme.ResourcesProvider rp = colors.provider(resourcesProvider);
        BulletinFactory.of(root, rp)
                .createSimpleBulletin(R.raw.saved_messages, getString(R.string.AudioSaveToSavedMessagesSaved))
                .show();
    }

    private void updateModes(boolean animated) {
        int mode = SharedConfig.repeatMode;
        boolean reversed = SharedConfig.playOrderReversed;
        boolean shuffleActive = SharedConfig.shuffleMusic;
        boolean repeatActive = mode == 1 || mode == 2;
        boolean playOnce = mode == 3;
        controls.setModes(shuffleActive, reversed, repeatActive, mode == 2, playOnce, animated);
        controls.repeat.setContentDescription(getString(
                mode == 2 ? R.string.AccDescrRepeatOne
                        : mode == 1 ? R.string.AccDescrRepeatList
                        : mode == 3 ? R.string.PlayOnce
                        : R.string.AccDescrRepeatOff
        ));
        if (isNativeGlassActive()) {
            if (shuffleGlassDrawable != null) {
                shuffleGlassDrawable.setRadius(dp((shuffleActive || reversed) ? 14 : 24));
                shuffleGlassDrawable.invalidateDisplayList();
            }
            if (repeatGlassDrawable != null) {
                repeatGlassDrawable.setRadius(dp((repeatActive || playOnce) ? 14 : 24));
                repeatGlassDrawable.invalidateDisplayList();
            }
        }
        if (composeArtworkControls != null) {
            composeArtworkControls.updateModes(PlayerStyle.showModes(), shuffleActive, reversed, mode);
        }
    }

    private void updateSpeed() {
        float speed = MediaController.getInstance().getPlaybackSpeed(true);
        float pitch = MediaController.getInstance().getPlaybackPitch();
        DecimalFormat format = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(currentLocale()));
        String label = format.format(speed) + "×";
        speedButton.setContentDescription(getString(R.string.OEPlayerSpeed) + " " + label);
        boolean altered = Math.abs(speed - 1.0f) > 0.02f || Math.abs(pitch - 1.0f) > 0.02f;
        speedButton.setActive(altered, true);
        syncComposeAccentAndStates();
    }

    private static Locale currentLocale() {
        Locale locale = LocaleController.getInstance().getCurrentLocale();
        return locale != null ? locale : Locale.getDefault();
    }

    private void cycleSpeed() {
        float speed = MediaController.getInstance().getPlaybackSpeed(true);
        int index = -1;
        for (int i = 0; i < SPEEDS.length; i++) {
            if (Math.abs(SPEEDS[i] - speed) < 0.01f) {
                index = i;
                break;
            }
        }
        float next = index < 0 ? 1f : SPEEDS[(index + 1) % SPEEDS.length];
        MediaController.getInstance().setPlaybackSpeed(true, next);
        updateSpeed();
    }

    private interface FloatConsumer {
        void accept(float value);
    }

    private void showSpeedSliderDialog() {
        Context ctx = getContext();
        if (ctx == null) return;
        android.app.Dialog dialog = new android.app.Dialog(ctx);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(20), dp(22), dp(18));

        int dialogBgColor = colors != null ? colors.surfaceContainer : Theme.getColor(Theme.key_dialogBackground);
        int textColor = colors != null ? colors.onSurface : Theme.getColor(Theme.key_dialogTextBlack);
        int subtextColor = colors != null ? colors.onSurfaceVariant : Theme.getColor(Theme.key_dialogTextGray2);
        final int accent = colors != null ? colors.primary : (Theme.getColor(Theme.key_featuredStickers_addButton) != 0 ? Theme.getColor(Theme.key_featuredStickers_addButton) : 0xff00d2b4);
        final int contrastOnAccent = colors != null ? colors.onPrimary : (AndroidUtilities.computePerceivedBrightness(accent) > 0.7f ? 0xff101010 : 0xffffffff);
        final int chipBgUnselected = colors != null ? ColorUtils.blendARGB(colors.surfaceContainer, colors.onSurface, 0.08f) : Theme.multAlpha(textColor, 0.08f);
        final int sliderInactive = colors != null ? ColorUtils.blendARGB(colors.surfaceContainer, colors.onSurface, 0.16f) : Theme.multAlpha(textColor, 0.14f);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(28));
        bg.setColor(dialogBgColor);
        root.setBackground(bg);

        // Header: Title with Ndot/header typeface
        TextView title = new TextView(ctx);
        title.setText(getString(R.string.OEPlayerSpeedAndPitch));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        title.setTextColor(textColor);
        title.setTypeface(AndroidUtilities.headerTypeface());
        title.setPadding(0, 0, 0, dp(14));
        root.addView(title);

        // --- SPEED SECTION ---
        LinearLayout speedHeader = new LinearLayout(ctx);
        speedHeader.setOrientation(LinearLayout.HORIZONTAL);
        speedHeader.setGravity(Gravity.CENTER_VERTICAL);

        TextView speedLabel = new TextView(ctx);
        speedLabel.setText(getString(R.string.OEPlayerSpeed));
        speedLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        speedLabel.setTypeface(AndroidUtilities.bold());
        speedLabel.setTextColor(textColor);
        speedHeader.addView(speedLabel, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView speedBadge = new TextView(ctx);
        speedBadge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        speedBadge.setTypeface(AndroidUtilities.bold());
        speedBadge.setTextColor(accent);
        speedHeader.addView(speedBadge, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(speedHeader);

        final float minSpeed = 0.25f;
        final float maxSpeed = 3.0f;
        float currentSpeed = MediaController.getInstance().getPlaybackSpeed(true);
        if (currentSpeed < minSpeed) currentSpeed = minSpeed;
        if (currentSpeed > maxSpeed) currentSpeed = maxSpeed;

        DecimalFormat speedFormat = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(currentLocale()));
        speedBadge.setText(speedFormat.format(currentSpeed) + "×");

        Material3Slider speedBar = new Material3Slider(ctx, accent, sliderInactive, minSpeed, maxSpeed, 0.05f, 1.0f);
        speedBar.setValue(currentSpeed);
        root.addView(speedBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44, 0, 4, 0, 6));

        // Speed preset chips: 0.5x, 0.75x, 1.0x, 1.25x, 1.5x, 2.0x
        LinearLayout speedPresets = new LinearLayout(ctx);
        speedPresets.setOrientation(LinearLayout.HORIZONTAL);
        speedPresets.setGravity(Gravity.CENTER);
        speedPresets.setPadding(0, 0, 0, dp(14));

        final float[] speedPresetValues = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f};
        final TextView[] speedChipViews = new TextView[speedPresetValues.length];

        Runnable updateSpeedChips = () -> {
            float cur = speedBar.getValue();
            for (int i = 0; i < speedPresetValues.length; i++) {
                boolean selected = Math.abs(cur - speedPresetValues[i]) < 0.02f;
                int chipBgColor = selected ? accent : chipBgUnselected;
                int chipTextColor = selected ? contrastOnAccent : textColor;
                speedChipViews[i].setTextColor(chipTextColor);
                speedChipViews[i].setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(14), chipBgColor, Theme.multAlpha(selected ? contrastOnAccent : textColor, 0.15f)));
            }
        };

        speedBar.setCallback((val, fromUser) -> {
            speedBadge.setText(speedFormat.format(val) + "×");
            MediaController.getInstance().setPlaybackSpeed(true, val);
            updateSpeed();
            updateSpeedChips.run();
        });

        for (int i = 0; i < speedPresetValues.length; i++) {
            final float pv = speedPresetValues[i];
            TextView chip = new TextView(ctx);
            chip.setText(speedFormat.format(pv) + "×");
            chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            chip.setTypeface(AndroidUtilities.bold());
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(6), dp(6), dp(6), dp(6));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = dp(2);
            lp.rightMargin = dp(2);
            chip.setOnClickListener(v -> {
                speedBar.setValue(pv);
                speedBadge.setText(speedFormat.format(pv) + "×");
                MediaController.getInstance().setPlaybackSpeed(true, pv);
                updateSpeed();
                updateSpeedChips.run();
            });
            speedChipViews[i] = chip;
            speedPresets.addView(chip, lp);
        }
        updateSpeedChips.run();
        root.addView(speedPresets);

        // Spacing between Speed and Pitch
        View spacer = new View(ctx);
        root.addView(spacer, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 8));

        // --- PITCH SECTION ---
        LinearLayout pitchHeader = new LinearLayout(ctx);
        pitchHeader.setOrientation(LinearLayout.HORIZONTAL);
        pitchHeader.setGravity(Gravity.CENTER_VERTICAL);

        TextView pitchLabel = new TextView(ctx);
        pitchLabel.setText(getString(R.string.OEPlayerPitch));
        pitchLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        pitchLabel.setTypeface(AndroidUtilities.bold());
        pitchLabel.setTextColor(textColor);
        pitchHeader.addView(pitchLabel, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView pitchBadge = new TextView(ctx);
        pitchBadge.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        pitchBadge.setTypeface(AndroidUtilities.bold());
        pitchBadge.setTextColor(accent);
        pitchHeader.addView(pitchBadge, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        root.addView(pitchHeader);

        final float minSemitones = -6f;
        final float maxSemitones = 6f;
        float currentPitch = MediaController.getInstance().getPlaybackPitch();
        float currentSemitones = 0f;
        if (currentPitch > 0.001f && Math.abs(currentPitch - 1.0f) > 0.001f) {
            currentSemitones = (float) (12.0 * Math.log(currentPitch) / Math.log(2.0));
            currentSemitones = Math.max(minSemitones, Math.min(maxSemitones, Math.round(currentSemitones)));
        }

        Material3Slider pitchBar = new Material3Slider(ctx, accent, sliderInactive, minSemitones, maxSemitones, 1.0f, 0.0f);
        pitchBar.setValue(currentSemitones);
        root.addView(pitchBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44, 0, 4, 0, 6));

        // Pitch preset chips: -4, -2, -1, 0, +1, +2, +4
        LinearLayout pitchPresets = new LinearLayout(ctx);
        pitchPresets.setOrientation(LinearLayout.HORIZONTAL);
        pitchPresets.setGravity(Gravity.CENTER);
        pitchPresets.setPadding(0, 0, 0, dp(14));

        final float[] pitchPresetValues = {-4f, -2f, -1f, 0f, 1f, 2f, 4f};
        final TextView[] pitchChipViews = new TextView[pitchPresetValues.length];

        FloatConsumer updatePitchDisplay = (val) -> {
            int st = Math.round(val);
            if (st == 0) {
                pitchBadge.setText("0 (1.0×)");
            } else if (st > 0) {
                pitchBadge.setText("+" + st + " st");
            } else {
                pitchBadge.setText(st + " st");
            }
            for (int i = 0; i < pitchPresetValues.length; i++) {
                boolean selected = Math.abs(val - pitchPresetValues[i]) < 0.2f;
                int chipBgColor = selected ? accent : chipBgUnselected;
                int chipTextColor = selected ? contrastOnAccent : textColor;
                pitchChipViews[i].setTextColor(chipTextColor);
                pitchChipViews[i].setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(14), chipBgColor, Theme.multAlpha(selected ? contrastOnAccent : textColor, 0.15f)));
            }
        };

        pitchBar.setCallback((val, fromUser) -> {
            int st = Math.round(val);
            float pitch = st == 0 ? 1.0f : (float) Math.pow(2.0, st / 12.0);
            MediaController.getInstance().setPlaybackPitch(pitch);
            updateSpeed();
            updatePitchDisplay.accept((float) st);
        });

        for (int i = 0; i < pitchPresetValues.length; i++) {
            final float pv = pitchPresetValues[i];
            int st = Math.round(pv);
            TextView chip = new TextView(ctx);
            chip.setText(st == 0 ? "0" : (st > 0 ? "+" + st : String.valueOf(st)));
            chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            chip.setTypeface(AndroidUtilities.bold());
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(6), dp(6), dp(6), dp(6));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = dp(2);
            lp.rightMargin = dp(2);
            chip.setOnClickListener(v -> {
                pitchBar.setValue(pv);
                float pitch = st == 0 ? 1.0f : (float) Math.pow(2.0, st / 12.0);
                MediaController.getInstance().setPlaybackPitch(pitch);
                updateSpeed();
                updatePitchDisplay.accept(pv);
            });
            pitchChipViews[i] = chip;
            pitchPresets.addView(chip, lp);
        }
        updatePitchDisplay.accept(currentSemitones);
        root.addView(pitchPresets);

        // Bottom row: Reset All and Done
        LinearLayout buttons = new LinearLayout(ctx);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL);

        TextView resetBtn = new TextView(ctx);
        resetBtn.setText(getString(R.string.OEPlayerPitchResetAll));
        resetBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        resetBtn.setTextColor(subtextColor);
        resetBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
        resetBtn.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(8), 0, Theme.multAlpha(textColor, 0.10f)));
        resetBtn.setOnClickListener(v -> {
            speedBar.setValue(1.0f);
            speedBadge.setText("1×");
            MediaController.getInstance().setPlaybackSpeed(true, 1.0f);
            updateSpeed();
            updateSpeedChips.run();

            pitchBar.setValue(0f);
            MediaController.getInstance().setPlaybackPitch(1.0f);
            updateSpeed();
            updatePitchDisplay.accept(0f);
        });
        buttons.addView(resetBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView doneBtn = new TextView(ctx);
        doneBtn.setText(getString(R.string.Done));
        doneBtn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        doneBtn.setTypeface(AndroidUtilities.bold());
        doneBtn.setTextColor(accent);
        doneBtn.setPadding(dp(16), dp(8), dp(16), dp(8));
        doneBtn.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(8), 0, Theme.multAlpha(accent, 0.16f)));
        doneBtn.setOnClickListener(v -> dialog.dismiss());
        buttons.addView(doneBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        root.addView(buttons);

        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.6f);
            int dialogWidth = Math.min(AndroidUtilities.displaySize.x - dp(40), dp(360));
            dialog.getWindow().setLayout(dialogWidth, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();
    }

    public static class Material3Slider extends View {
        private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint inactivePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rectF = new RectF();

        private float min = 0.25f;
        private float max = 3.0f;
        private float step = 0.05f;
        private float snapCenter = 1.0f;
        private float value = 1.0f;
        private boolean isDragging = false;
        private ValueCallback callback;

        public interface ValueCallback {
            void onValueChanged(float value, boolean fromUser);
        }

        public Material3Slider(Context context, int accentColor, int inactiveColor, float min, float max, float step, float snapCenter) {
            super(context);
            this.min = min;
            this.max = max;
            this.step = step;
            this.snapCenter = snapCenter;
            this.value = snapCenter;
            activePaint.setColor(accentColor);
            thumbPaint.setColor(accentColor);
            inactivePaint.setColor(inactiveColor);
        }

        public Material3Slider(Context context, int accentColor, float min, float max, float step, float snapCenter) {
            this(context, accentColor, Theme.multAlpha(Theme.getColor(Theme.key_dialogTextBlack), 0.14f), min, max, step, snapCenter);
        }

        public void setValue(float v) {
            v = Math.max(min, Math.min(max, v));
            this.value = Math.round(v / step) * step;
            this.value = Math.round(this.value * 100f) / 100f;
            invalidate();
        }

        public float getValue() {
            return value;
        }

        public void setCallback(ValueCallback cb) {
            this.callback = cb;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int h = AndroidUtilities.dp(44);
            setMeasuredDimension(w, h);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth() - getPaddingLeft() - getPaddingRight();
            int h = getHeight();
            float cy = h / 2f;
            float trackHeight = AndroidUtilities.dp(16);
            float trackRadius = trackHeight / 2f;
            float thumbWidth = AndroidUtilities.dp(4);
            float thumbHeight = AndroidUtilities.dp(26);
            float thumbRadius = thumbWidth / 2f;
            float gap = AndroidUtilities.dp(6);

            float left = getPaddingLeft() + thumbWidth / 2f;
            float right = left + w - thumbWidth;
            float availableW = right - left;
            float progress = (value - min) / (max - min);
            float thumbX = left + progress * availableW;

            // Inactive track (right of thumb with gap)
            float inactiveLeft = Math.min(right, thumbX + gap);
            if (inactiveLeft < right) {
                canvas.save();
                canvas.clipRect(inactiveLeft, cy - trackRadius, right, cy + trackRadius);
                rectF.set(left, cy - trackRadius, right, cy + trackRadius);
                canvas.drawRoundRect(rectF, trackRadius, trackRadius, inactivePaint);
                canvas.restore();
            }

            // Active track (left of thumb with gap)
            float activeRight = Math.max(left, thumbX - gap);
            if (activeRight > left) {
                canvas.save();
                canvas.clipRect(left, cy - trackRadius, activeRight, cy + trackRadius);
                rectF.set(left, cy - trackRadius, right, cy + trackRadius);
                canvas.drawRoundRect(rectF, trackRadius, trackRadius, activePaint);
                canvas.restore();
            }

            // Zero center marker for bipolar sliders (e.g. pitch)
            if (min < 0 && max > 0) {
                float zeroProgress = (0 - min) / (max - min);
                float zeroX = left + zeroProgress * availableW;
                canvas.drawCircle(zeroX, cy, AndroidUtilities.dp(2f), activePaint);
            }

            // MD3 stop dot at the right end of the track
            float endDotX = right - trackRadius;
            if (endDotX > inactiveLeft + AndroidUtilities.dp(2)) {
                canvas.drawCircle(endDotX, cy, AndroidUtilities.dp(2f), activePaint);
            }

            // MD3 thumb pill
            rectF.set(thumbX - thumbWidth / 2f, cy - thumbHeight / 2f, thumbX + thumbWidth / 2f, cy + thumbHeight / 2f);
            canvas.drawRoundRect(rectF, thumbRadius, thumbRadius, thumbPaint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            float left = getPaddingLeft();
            float right = getWidth() - getPaddingRight();
            float availableW = right - left;
            if (availableW <= 0) return false;

            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    isDragging = true;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    updateFromX(event.getX());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (isDragging) {
                        updateFromX(event.getX());
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    isDragging = false;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
            }
            return super.onTouchEvent(event);
        }

        private void updateFromX(float x) {
            float left = getPaddingLeft();
            float right = getWidth() - getPaddingRight();
            float progress = (x - left) / (right - left);
            progress = Math.max(0f, Math.min(1f, progress));
            float rawValue = min + progress * (max - min);
            float steppedValue = Math.round(rawValue / step) * step;
            steppedValue = Math.max(min, Math.min(max, Math.round(steppedValue * 100f) / 100f));
            if (Math.abs(steppedValue - value) > 0.001f) {
                value = steppedValue;
                if (Math.abs(value - snapCenter) < 0.01f) {
                    AndroidUtilities.vibrateCursor(this);
                }
                invalidate();
                if (callback != null) {
                    callback.onValueChanged(value, true);
                }
            }
        }
    }

    private void togglePlay() {
        MediaController mc = MediaController.getInstance();
        if (mc.isDownloadingCurrentMessage()) {
            return;
        }
        MessageObject mo = mc.getPlayingMessageObject();
        if (mc.isMessagePaused()) {
            mc.playMessage(mo);
        } else {
            mc.pauseMessage(mo);
        }
    }

    private void updatePlayState(boolean animated) {
        boolean playing = !MediaController.getInstance().isMessagePaused();
        controls.setPlaying(playing, animated);
        controls.play.setContentDescription(getString(playing ? R.string.AccActionPause : R.string.AccActionPlay));
        if (composeArtworkControls != null) {
            composeArtworkControls.updatePlaying(playing);
        }
        seekBar.setPlaying(playing);
        lyricsView.setPlaying(playing);
        float targetArtScale = playing ? 1.04f : 1.0f;
        if (artworkScale != targetArtScale) {
            if (artworkScaleAnimator != null) {
                artworkScaleAnimator.cancel();
                artworkScaleAnimator = null;
            }
            if (animated && isFullBleedArtwork()) {
                artworkScaleAnimator = ValueAnimator.ofFloat(artworkScale, targetArtScale);
                artworkScaleAnimator.addUpdateListener(a -> {
                    artworkScale = (float) a.getAnimatedValue();
                    if (playerBackdropView != null) {
                        playerBackdropView.invalidate();
                    }
                    invalidateNativeGlassSource(false);
                    invalidateComposeBackdrop();
                });
                artworkScaleAnimator.setDuration(480);
                artworkScaleAnimator.setInterpolator(EMPHASIZED);
                artworkScaleAnimator.start();
            } else {
                artworkScale = targetArtScale;
                if (isFullBleedArtwork()) {
                    if (playerBackdropView != null) {
                        playerBackdropView.invalidate();
                    }
                    invalidateNativeGlassSource(false);
                }
            }
        }
        if (playGlassDrawable != null && isNativeGlassActive()) {
            float playH = controls.play.getHeight() > 0 ? controls.play.getHeight() : dp(88);
            playGlassDrawable.setRadius(playing ? playH * (28f / 88f) : playH * 0.5f);
            playGlassDrawable.invalidateDisplayList();
            controls.play.invalidate();
        }
        float scale = playing ? 1f : 0.92f;
        if (cover.getScaleX() != scale) {
            if (animated) {
                cover.animate().scaleX(scale).scaleY(scale).setDuration(450).setInterpolator(EMPHASIZED).start();
            } else {
                cover.setScaleX(scale);
                cover.setScaleY(scale);
            }
        }
    }

    private float displayProgress() {
        MessageObject mo = current;
        if (seeking) {
            return seekProgress;
        }
        return mo != null ? mo.audioProgress : 0f;
    }

    private void updateProgress() {
        MessageObject mo = current;
        if (mo == null) {
            return;
        }
        if (!seeking) {
            seekBar.setProgress(mo.audioProgress);
        }
        updateTimes();
        if (lyricsMode) {
            lyricsView.setPosition((long) (mo.audioProgress * mo.getDuration() * 1000));
        }
    }

    private void updateTimes() {
        MessageObject mo = current;
        if (mo == null) {
            return;
        }
        int duration = (int) Math.round(mo.getDuration());
        int progressSec = duration > 0 ? Math.round(mo.audioProgress * duration) : mo.audioProgressSec;
        int now = seeking ? (int) (duration * seekProgress) : Math.min(duration, Math.max(0, progressSec));
        String a = formatTime(now);
        String b = "−" + formatTime(Math.max(0, duration - now));
        if (!TextUtils.equals(timeNow.getText(), a)) {
            timeNow.setText(a);
            bubble.setText(a);
        }
        if (!TextUtils.equals(timeLeft.getText(), b)) {
            timeLeft.setText(b);
        }
    }

    private static String formatTime(int seconds) {
        if (seconds >= 3600) {
            return String.format(Locale.US, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
        }
        return String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60);
    }

    private void layoutBubble() {
        if (bubble.getWidth() == 0) {
            bubble.post(this::layoutBubble);
            return;
        }
        float left = dp(3);
        float right = seekBar.getWidth() - dp(3);
        float x = seekBar.getLeft() + left + displayProgress() * (right - left);
        float tx = x - bubble.getLeft() - bubble.getWidth() / 2f;
        float min = -bubble.getLeft() + dp(8);
        float max = layout.getWidth() - bubble.getLeft() - bubble.getWidth() - dp(8);
        bubble.setTranslationX(Math.max(min, Math.min(max, tx)));
    }

    private void setLyricsMode(boolean value, boolean animated) {
        if (lyricsMode == value) {
            return;
        }
        lyricsMode = value;
        try {
            if (getWindow() != null && isShowing()) {
                if (value && app.exteraless.appearance.AppearanceConfig.playerLyricsHideStatusBar()) {
                    getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
                } else {
                    getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN);
                }
            }
        } catch (Throwable ignored) {}
        lyricsButton.setActive(value, animated);
        lyricsButton.setRadius(dp(value ? 26 : 8), animated);
        if (value) {
            lyricsView.refreshStyle();
            lyricsView.setPlaying(!MediaController.getInstance().isMessagePaused());
            loadLyrics();
            MessageObject mo = current;
            if (mo != null) {
                lyricsView.setPosition((long) (mo.audioProgress * mo.getDuration() * 1000));
            }
        }
        if (lyricsAnimator != null) {
            lyricsAnimator.cancel();
        }
        float target = value ? 1f : 0f;
        if (!animated) {
            lyricsPanel.setVisibility(value ? View.VISIBLE : View.GONE);
            setLyricsFraction(target);
            return;
        }
        lyricsPanel.setVisibility(View.VISIBLE);
        cover.setVisibility(isFullBleedArtwork() ? View.INVISIBLE : View.VISIBLE);
        titleRow.setVisibility(View.VISIBLE);
        lyricsAnimator = ValueAnimator.ofFloat(lyricsFraction, target);
        lyricsAnimator.addUpdateListener(a -> setLyricsFraction((float) a.getAnimatedValue()));
        lyricsAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                setLyricsFraction(target);
            }
        });
        lyricsAnimator.setDuration(360);
        lyricsAnimator.setInterpolator(EMPHASIZED);
        lyricsAnimator.start();
    }

    private void setLyricsFraction(float f) {
        lyricsFraction = f;
        float playerAlpha = Math.max(0f, 1f - f * 1.6f);
        float lyricsAlpha = Math.max(0f, (f - 0.35f) / 0.65f);
        cover.setAlpha(playerAlpha);
        titleRow.setAlpha(playerAlpha);
        cover.setTranslationY(-dp(24) * f);
        titleRow.setTranslationY(-dp(24) * f);
        lyricsPanel.setAlpha(lyricsAlpha);
        lyricsPanel.setTranslationY(dp(24) * (1f - f));
        cover.setVisibility(isFullBleedArtwork() || f >= 1f ? View.INVISIBLE : View.VISIBLE);
        titleRow.setVisibility(f >= 1f ? View.INVISIBLE : View.VISIBLE);
        lyricsPanel.setVisibility(f <= 0f ? View.GONE : View.VISIBLE);
        if (playerBackdropView != null && (isFullBleedArtwork() || AppearanceConfig.playerBackgroundStyle() == 1)) {
            playerBackdropView.invalidate();
            invalidateNativeGlassSource(false);
        }
        if (useComposeTransport) {
            invalidateComposeBackdrop();
            syncComposeAccentAndStates();
        }
    }

    private void drawBackdrop(Canvas canvas, RectF rect, float r, boolean applyCornerClip) {
        int bgStyle = AppearanceConfig.playerBackgroundStyle();
        if (bgStyle == 3) {
            drawGlassArtworkBackdrop(canvas, Math.round(rect.width()), Math.round(rect.height()), applyCornerClip);
        } else if (bgStyle == 1 && cover != null && cover.getBitmap() != null) {
            drawBlurredBackground(canvas, rect, r);
        } else if (bgStyle == 2) {
            drawGradientBackground(canvas, rect, r);
        } else {
            backgroundPaint.setShader(null);
            backgroundPaint.setColor(colors.surface);
            canvas.drawRoundRect(rect, r, r, backgroundPaint);
        }
    }

    public void openEditor() {
        if (editing || closing) {
            return;
        }
        if (lyricsMode) {
            setLyricsMode(false, false);
        }
        if (editorPanel == null) {
            buildEditor();
        } else {
            styleEditor.refresh();
        }
        editing = true;
        editorPanel.setVisibility(View.VISIBLE);
        root.post(() -> {
            measureEditor();
            animateEditor(1f);
        });
    }

    public void closeEditor() {
        if (!editing) {
            return;
        }
        editing = false;
        animateEditor(0f);
    }

    private void animateEditor(float target) {
        if (editorAnimator != null) {
            editorAnimator.cancel();
        }
        editorAnimator = ValueAnimator.ofFloat(editorFraction, target);
        editorAnimator.addUpdateListener(a -> setEditorFraction((float) a.getAnimatedValue()));
        editorAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                editorAnimator = null;
                setEditorFraction(target);
                if (target == 0f && editorPanel != null) {
                    editorPanel.setVisibility(View.GONE);
                }
            }
        });
        editorAnimator.setDuration(420);
        editorAnimator.setInterpolator(EMPHASIZED);
        editorAnimator.start();
    }

    private void measureEditor() {
        if (editorPanel == null) {
            return;
        }
        int width = root.getWidth();
        int height = root.getHeight();
        if (width == 0 || height == 0) {
            return;
        }
        int top = getStatusBarHeight();
        int panelHeight = Math.max(dp(320), Math.min(height - dp(240), Math.round(height * 0.5f)));
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) editorPanel.getLayoutParams();
        if (lp.height != panelHeight) {
            lp.height = panelHeight;
            editorPanel.setLayoutParams(lp);
        }
        float previewHeight = height - panelHeight - top - dp(20);
        editScale = Math.max(0.2f, Math.min(previewHeight / height, (width - dp(32)) / (float) width));
        editTop = top + dp(8);
    }

    private void setEditorFraction(float f) {
        editorFraction = f;
        int width = root.getWidth();
        float s = 1f + (editScale - 1f) * f;
        if (morphProgress < 0f) {
            layout.setPivotX(0);
            layout.setPivotY(0);
            layout.setScaleX(s);
            layout.setScaleY(s);
            layout.setTranslationX((width - width * s) / 2f);
            layout.setTranslationY(editTop * f);
        }
        if (editorPanel != null) {
            int h = editorPanel.getHeight() > 0 ? editorPanel.getHeight() : editorPanel.getLayoutParams().height;
            editorPanel.setTranslationY(h * (1f - f));
        }
        root.invalidate();
        layout.invalidate();
    }

    private void buildEditor() {
        Context context = getContext();
        editorPanel = new FrameLayout(context);
        editorPanel.setClickable(true);
        float r = dp(28);
        editorBackground.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        editorPanel.setBackground(editorBackground);

        FrameLayout bar = new FrameLayout(context);
        editorTitle = new TextView(context);
        editorTitle.setText(getString(R.string.OEPlayerStyleTitle));
        editorTitle.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        editorTitle.setTypeface(AndroidUtilities.bold());
        editorTitle.setSingleLine(true);
        editorTitle.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(editorTitle, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.LEFT, 24, 0, 200, 0));
        editorDone = new TextView(context);
        editorDone.setText(getString(R.string.Done));
        editorDone.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        editorDone.setTypeface(AndroidUtilities.bold());
        editorDone.setGravity(Gravity.CENTER);
        editorDone.setPadding(dp(18), 0, dp(18), 0);
        editorDoneBackground.setCornerRadius(dp(20));
        editorDone.setBackground(editorDoneBackground);
        editorDone.setOnClickListener(v -> closeEditor());
        bar.addView(editorDone, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 40, Gravity.CENTER_VERTICAL | Gravity.RIGHT, 0, 0, 16, 0));
        editorReset = new TextView(context);
        editorReset.setText(getString(R.string.OEPlayerStyleReset));
        editorReset.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        editorReset.setTypeface(AndroidUtilities.bold());
        editorReset.setGravity(Gravity.CENTER);
        editorReset.setPadding(dp(14), 0, dp(14), 0);
        editorReset.setOnClickListener(v -> {
            PlayerStyle.reset();
            PlayerArt.clearTrackShapesCache();
            styleEditor.refresh();
            applyStyle(true);
        });
        bar.addView(editorReset, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 40, Gravity.CENTER_VERTICAL | Gravity.RIGHT, 0, 0, 112, 0));
        editorPanel.addView(bar, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 64, Gravity.TOP, 0, 4, 0, 0));

        ScrollView scroll = new ScrollView(context) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    container.requestDisallowInterceptTouchEvent(true);
                }
                return super.dispatchTouchEvent(ev);
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        styleEditor = new PlayerStyleEditor(context, colors, new PlayerStyleEditor.Listener() {
            @Override
            public void onStyleChanged() {
                applyStyle(true);
            }

            @Override
            public void onOpenCoverShapePicker(boolean mini) {
                int currentShape = mini ? AppearanceConfig.playerMiniCoverShape() : AppearanceConfig.playerCoverShape();
                Md3AvatarShapesActivity.openShapePicker(
                        context,
                        resourcesProvider,
                        getString(mini ? R.string.OEAppearancePlayerMiniCoverShape : R.string.OEAppearancePlayerCoverShape),
                        currentShape,
                        true,
                        mini,
                        shapeId -> {
                            if (mini) {
                                AppearanceConfig.playerMiniCoverShape.setConfigInt(shapeId);
                            } else {
                                AppearanceConfig.playerCoverShape.setConfigInt(shapeId);
                            }
                            PlayerArt.clearTrackShapesCache();
                            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.audioInfoLoaded);
                            if (styleEditor != null) {
                                styleEditor.refresh();
                            }
                            applyStyle(true);
                        }
                );
            }

            @Override
            public void onOpenFullSettings() {
                if (editing) {
                    editing = false;
                    setEditorFraction(0f);
                    if (editorPanel != null) {
                        editorPanel.setVisibility(View.GONE);
                    }
                }
                dismissImmediately();
                if (activity != null) {
                    activity.presentFragment(new PlayerSettingsActivity());
                }
            }
        });
        scroll.addView(styleEditor, new ScrollView.LayoutParams(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, getBottomInset());
        editorPanel.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.TOP, 0, 68, 0, 0));

        root.addView(editorPanel, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 320, Gravity.BOTTOM));
        padEditorPanel();
        editorPanel.setTranslationY(dp(2000));
        bindEditorColors(colors);
    }

    private void bindEditorColors(PlayerColors c) {
        if (editorPanel == null) {
            return;
        }
        editorBackground.setColor(c.surfaceContainer);
        editorTitle.setTextColor(c.onSurface);
        editorDoneBackground.setColor(c.primary);
        editorDone.setTextColor(c.onPrimary);
        editorReset.setTextColor(c.primary);
        editorReset.setBackground(Theme.createSelectorDrawable(c.ripple(), Theme.RIPPLE_MASK_ROUNDRECT_6DP));
        if (styleEditor != null) {
            styleEditor.setColors(c);
        }
    }

    private void updateKeepScreenOn() {
        if (activity != null && activity.getWindow() != null) {
            if (AppearanceConfig.playerKeepScreenOn()) {
                activity.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            } else {
                activity.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }
        }
    }

    private void applyStyle(boolean animated) {
        if (animated && layout.isLaidOut() && morphProgress < 0f) {
            ChangeBounds transition = new ChangeBounds();
            transition.setDuration(380);
            transition.setInterpolator(EMPHASIZED);
            TransitionManager.beginDelayedTransition(layout, transition);
        }
        blockOrder = PlayerStyle.order();

        int titleSize = PlayerStyle.titleSize();
        boolean centered = PlayerStyle.titleCentered();
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, titleSize == 0 ? 22 : titleSize == 2 ? 31 : 26);
        artistView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, titleSize == 0 ? 15 : titleSize == 2 ? 17 : 16);
        titles.setGravity(centered ? Gravity.CENTER_HORIZONTAL : Gravity.START);
        titleView.setGravity(centered ? Gravity.CENTER_HORIZONTAL : Gravity.START);
        artistView.setGravity(centered ? Gravity.CENTER_HORIZONTAL : Gravity.START);
        updateLike(false);
        headerCenter.setVisibility(PlayerStyle.showSource() ? View.VISIBLE : View.INVISIBLE);

        int shapeId = PlayerArt.getOrCycleShape(current);
        cover.setShapeId(shapeId, animated);
        smallCover.setShapeId(shapeId, animated);
        boolean cropCover = AppearanceConfig.playerCropCover();
        if (cropCover != lastCropCover) {
            lastCropCover = cropCover;
            if (current != null) {
                cover.setMessage(current);
                smallCover.setMessage(current);
            }
        }
        boolean fullBleed = isFullBleedArtwork();
        cover.setVisibility(fullBleed || lyricsFraction >= 1f ? View.INVISIBLE : View.VISIBLE);
        cover.setElevation(fullBleed || shapeId >= 0 ? 0 : dp(14));
        cover.invalidateOutline();

        int bgStyle = AppearanceConfig.playerBackgroundStyle();
        if (bgStyle != lastBackgroundStyle) {
            lastBackgroundStyle = bgStyle;
            nativeGlassSourceDirty = true;
            if (playerBackdropView != null) {
                playerBackdropView.invalidate();
            }
        }

        seekBar.setMaxAmplitude(PlayerStyle.wavy() ? dp(PlayerStyle.waveAmplitude()) : 0);
        seekBar.setWaveSpeed(PlayerStyle.waveSpeed());
        seekBar.invalidate();
        controls.setStyle(PlayerStyle.controlsScale(), PlayerStyle.showModes());
        syncControlsVisibility();
        group.setVisibility(PlayerStyle.showActions() ? View.VISIBLE : View.GONE);
        rebuildActionButtons();

        PlayerColors target = colors;
        if (AppearanceConfig.playerColorStyle() == 1) {
            target = PlayerColors.fromSeed(fallbackSeed, dark);
        } else if (current != null) {
            Integer seed = PlayerArt.cachedSeed(current);
            target = PlayerColors.fromSeed(seed != null ? seed : fallbackSeed, dark);
        }
        if (target.primary != colors.primary || target.surface != colors.surface) {
            animateColors(target, animated);
        } else {
            applyColors(colors);
        }
        updateKeepScreenOn();
        updatePlayState(false);
        lyricsView.refreshStyle();
        setLyricsFraction(lyricsFraction);
        invalidateNativeGlassSource(true);
        invalidateComposeBackdrop();
        layout.requestLayout();
        layout.invalidate();
        root.invalidate();
    }

    private static final Map<String, OnlineLyrics.Query> recognizedQueries = new java.util.concurrent.ConcurrentHashMap<>();
    private final Set<String> pendingSongRec = new HashSet<>();

    private void triggerBackgroundRecognition(MessageObject mo) {
        if (mo == null || !AppearanceConfig.songrecBackgroundRecognition()) {
            return;
        }
        String key = PlayerArt.key(mo);
        if (key == null) {
            return;
        }
        if (recognizedQueries.containsKey(key)) {
            return;
        }
        OnlineLyrics.Query artRecognized = PlayerArt.getRecognizedQuery(key);
        if (artRecognized != null && artRecognized.valid()) {
            recognizedQueries.put(key, artRecognized);
            return;
        }
        synchronized (pendingSongRec) {
            if (pendingSongRec.contains(key)) {
                return;
            }
            pendingSongRec.add(key);
        }

        Utilities.globalQueue.postRunnable(() -> {
            try {
                File localFile = null;
                if (mo.messageOwner != null && !TextUtils.isEmpty(mo.messageOwner.attachPath)) {
                    File f = new File(mo.messageOwner.attachPath);
                    if (f.exists()) localFile = f;
                }
                if (localFile == null || !localFile.exists()) {
                    if (mo.messageOwner != null) {
                        File f = FileLoader.getInstance(mo.currentAccount).getPathToMessage(mo.messageOwner);
                        if (f != null && f.exists()) localFile = f;
                    }
                }
                if (localFile == null || !localFile.exists()) {
                    if (mo.getDocument() != null) {
                        File f = FileLoader.getInstance(mo.currentAccount).getPathToAttach(mo.getDocument(), true);
                        if (f != null && f.exists()) localFile = f;
                    }
                }

                if (localFile == null || !localFile.exists()) {
                    synchronized (pendingSongRec) {
                        pendingSongRec.remove(key);
                    }
                    return;
                }

                String rawArtist = mo.getMusicAuthor(false);
                String rawTitle = mo.getMusicTitle(false);
                boolean bogusArtist = TextUtils.isEmpty(rawArtist) || OnlineLyrics.isBogusArtist(rawArtist);
                boolean genericTitle = TextUtils.isEmpty(rawTitle) || isGenericTrackTitle(rawTitle);

                SongRecognizer.Result result = SongRecognizer.recognize(localFile.getAbsolutePath());
                if (result == null) {
                    synchronized (pendingSongRec) {
                        pendingSongRec.remove(key);
                    }
                    return;
                }

                OnlineLyrics.Query recognizedQ = new OnlineLyrics.Query(result.artist, result.title, null, (int) Math.round(mo.getDuration()));
                recognizedQ.filePath = localFile.getAbsolutePath();
                recognizedQueries.put(key, recognizedQ);
                PlayerArt.putRecognizedQuery(key, recognizedQ);

                // 1. Pre-fetch lyrics with recognized artist and title into OnlineLyrics cache
                OnlineLyrics.fetch(recognizedQ, (lyrics, status) -> {
                    if (lyrics != null) {
                        AndroidUtilities.runOnUIThread(() -> {
                            if (!closing && TextUtils.equals(currentKey, key) && lyricsMode && (currentLyrics == null || lyricsView.getState() != LyricsView.STATE_LYRICS)) {
                                lyricsKey = key;
                                lyricsQueryKey = recognizedQ.key();
                                showLyrics(lyrics);
                            }
                        });
                    }
                });

                // 2. If songrecFetchCover is enabled, set recognized cover art on player's album art view / MessageObject
                if (AppearanceConfig.songrecFetchCover() && !TextUtils.isEmpty(result.coverUrl) && PlayerArt.fileCover(mo) == null) {
                    File coverFile = SongRecognizer.downloadAndCacheCover(result.coverUrl);
                    String coverPath = (coverFile != null && coverFile.exists()) ? coverFile.getAbsolutePath() : result.coverUrl;
                    PlayerArt.setSongrecCover(mo, coverPath);
                    AndroidUtilities.runOnUIThread(() -> {
                        if (!closing && TextUtils.equals(currentKey, key)) {
                            cover.setMessage(mo);
                            smallCover.setMessage(mo);
                            invalidateBlurredBackground();
                        }
                    });
                }

                // If track had bogus artist or generic title, update header views
                if (bogusArtist || genericTitle) {
                    AndroidUtilities.runOnUIThread(() -> {
                        if (!closing && TextUtils.equals(currentKey, key)) {
                            if (!TextUtils.isEmpty(result.title)) {
                                titleView.setText(result.title);
                                smallTitle.setText(result.title);
                            }
                            if (!TextUtils.isEmpty(result.artist)) {
                                artistView.setText(result.artist);
                                smallArtist.setText(result.artist);
                            }
                        }
                    });
                }
            } catch (Throwable e) {
                FileLog.e(e);
            } finally {
                synchronized (pendingSongRec) {
                    pendingSongRec.remove(key);
                }
            }
        });
    }

    private OnlineLyrics.Query query(MessageObject mo) {
        if (mo == null) {
            return new OnlineLyrics.Query(null, null, null, 0);
        }
        String key = PlayerArt.key(mo);
        OnlineLyrics.Query recognized = key != null ? recognizedQueries.get(key) : null;
        if (recognized == null && key != null) {
            recognized = PlayerArt.getRecognizedQuery(key);
        }
        if (recognized != null && recognized.valid()) {
            return recognized;
        }
        String album = null;
        String artist = mo.getMusicAuthor(false);
        String title = mo.getMusicTitle(false);
        AudioInfo info = null;
        if (PlayerArt.isPlaying(mo)) {
            info = MediaController.getInstance().getAudioInfo();
        }
        File localFile = null;
        if (mo.messageOwner != null) {
            if (!TextUtils.isEmpty(mo.messageOwner.attachPath)) {
                localFile = new File(mo.messageOwner.attachPath);
            }
            if (localFile == null || !localFile.exists()) {
                localFile = FileLoader.getInstance(mo.currentAccount).getPathToMessage(mo.messageOwner);
            }
            if (localFile == null || !localFile.exists()) {
                if (mo.getDocument() != null) {
                    localFile = FileLoader.getInstance(mo.currentAccount).getPathToAttach(mo.getDocument(), true);
                }
            }
        }
        if (info == null && localFile != null && localFile.exists()) {
            info = AudioInfo.getAudioInfo(localFile);
        }
        if (info != null) {
            if (!TextUtils.isEmpty(info.getAlbum())) {
                album = info.getAlbum();
            }
            if (!TextUtils.isEmpty(info.getArtist())) {
                if (TextUtils.isEmpty(artist) || OnlineLyrics.isBogusArtist(artist) || !OnlineLyrics.isBogusArtist(info.getArtist())) {
                    artist = info.getArtist();
                }
            }
            if (!TextUtils.isEmpty(info.getTitle())) {
                if (TextUtils.isEmpty(title) || isGenericTrackTitle(title)) {
                    title = info.getTitle();
                }
            }
        }
        OnlineLyrics.Query q = new OnlineLyrics.Query(artist, title, album, (int) Math.round(mo.getDuration()));
        if (localFile != null && localFile.exists()) {
            q.filePath = localFile.getAbsolutePath();
        }
        return q;
    }

    private static boolean isGenericTrackTitle(String t) {
        if (t == null) return true;
        String s = t.trim().toLowerCase(java.util.Locale.ROOT);
        return s.endsWith(".mp3") || s.endsWith(".m4a") || s.endsWith(".flac") || s.endsWith(".ogg") || s.endsWith(".opus")
                || s.matches("^track[\\s_-]*\\d+$") || s.matches("^audio[\\s_-]*\\d+$") || s.matches("^sound[\\s_-]*\\d+$");
    }

    private long positionMs() {
        MessageObject mo = current;
        return mo == null ? 0 : (long) (mo.audioProgress * mo.getDuration() * 1000);
    }

    private void cancelPendingLoading() {
        if (pendingLoadingRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(pendingLoadingRunnable);
            pendingLoadingRunnable = null;
        }
    }

    private void scheduleLoadingState(String key, int reqId) {
        cancelPendingLoading();
        if (currentLyrics == null) {
            lyricsView.showState(LyricsView.STATE_LOADING);
            sourceView.setText(null);
            return;
        }
        if (lyricsView.getState() == LyricsView.STATE_LOADING) {
            return;
        }
        pendingLoadingRunnable = () -> {
            pendingLoadingRunnable = null;
            if (!closing && reqId == lyricsRequestId && TextUtils.equals(key, currentKey) && lyricsLoadingInFlight
                    && lyricsView.getState() != LyricsView.STATE_LYRICS
                    && lyricsView.getState() != LyricsView.STATE_INSTRUMENTAL) {
                lyricsView.showState(LyricsView.STATE_LOADING);
                sourceView.setText(null);
            }
        };
        AndroidUtilities.runOnUIThread(pendingLoadingRunnable, 100);
    }

    private void refreshLyricsIfNeeded(MessageObject mo) {
        if (mo == null) {
            return;
        }
        if (lyricsLoadingInFlight && TextUtils.equals(lyricsKey, currentKey)) {
            return;
        }
        if (PlayerArt.isPlaying(mo)) {
            AudioInfo info = MediaController.getInstance().getAudioInfo();
            if (info != null && Lyrics.parse(info.getLyrics(), Lyrics.SOURCE_FILE) != null) {
                lyricsKey = null;
                loadLyrics();
                return;
            }
        }
        OnlineLyrics.Query q = query(mo);
        String qKey = q.valid() ? q.key() : null;
        if (!TextUtils.equals(qKey, lyricsQueryKey)) {
            lyricsKey = null;
            loadLyrics();
        }
    }

    private void loadLyrics() {
        MessageObject mo = current;
        if (mo == null) {
            return;
        }
        String key = currentKey;
        if (TextUtils.equals(lyricsKey, key)) {
            return;
        }
        lyricsKey = key;
        if (PlayerArt.isPlaying(mo)) {
            AudioInfo info = MediaController.getInstance().getAudioInfo();
            Lyrics embedded = info != null ? Lyrics.parse(info.getLyrics(), Lyrics.SOURCE_FILE) : null;
            if (embedded != null) {
                showLyrics(embedded);
                return;
            }
        }
        OnlineLyrics.Query q = query(mo);
        if (!q.valid()) {
            cancelPendingLoading();
            lyricsLoadingInFlight = false;
            lyricsQueryKey = null;
            lyricsView.showState(LyricsView.STATE_NOT_FOUND);
            sourceView.setText(null);
            return;
        }
        lyricsQueryKey = q.key();
        Lyrics cached = OnlineLyrics.cached(q);
        if (cached != null) {
            showLyrics(cached);
            return;
        }
        final int reqId = ++lyricsRequestId;
        lyricsLoadingInFlight = true;
        scheduleLoadingState(key, reqId);
        OnlineLyrics.loadCached(q, (lyrics, status) -> {
            if (closing || reqId != lyricsRequestId || !TextUtils.equals(key, currentKey)) {
                return;
            }
            if (lyrics != null) {
                showLyrics(lyrics);
            } else if (AppearanceConfig.lrclibAllowed.Bool() || AppearanceConfig.hasOnlineLyricsProvider()) {
                fetchLyrics();
            } else {
                cancelPendingLoading();
                lyricsLoadingInFlight = false;
                lyricsView.showState(LyricsView.STATE_OFFER);
                sourceView.setText(null);
            }
        });
    }

    private void fetchLyrics() {
        MessageObject mo = current;
        if (mo == null) {
            return;
        }
        String key = currentKey;
        OnlineLyrics.Query q = query(mo);
        if (!q.valid()) {
            cancelPendingLoading();
            lyricsLoadingInFlight = false;
            lyricsView.showState(LyricsView.STATE_NOT_FOUND);
            return;
        }
        final int reqId = ++lyricsRequestId;
        lyricsQueryKey = q.key();
        lyricsLoadingInFlight = true;
        scheduleLoadingState(key, reqId);
        OnlineLyrics.fetch(q, (lyrics, status) -> {
            if (closing || reqId != lyricsRequestId || !TextUtils.equals(key, currentKey)) {
                return;
            }
            cancelPendingLoading();
            lyricsLoadingInFlight = false;
            if (lyrics != null) {
                showLyrics(lyrics);
            } else {
                lyricsView.showState(status == OnlineLyrics.ERROR ? LyricsView.STATE_ERROR : LyricsView.STATE_NOT_FOUND);
            }
        });
    }

    private void showLyrics(Lyrics lyrics) {
        cancelPendingLoading();
        lyricsLoadingInFlight = false;
        currentLyrics = lyrics;
        if (translateButton != null) {
            translateButton.setAlpha(1.0f);
        }
        if (lyrics == null) {
            return;
        }
        if (lyrics.instrumental) {
            lyricsView.showState(LyricsView.STATE_INSTRUMENTAL);
            sourceView.setText(lyrics.provider);
            return;
        }
        lyricsView.setLyrics(lyrics, positionMs());
        if (lyrics.source == Lyrics.SOURCE_ONLINE) {
            sourceView.setText(LocaleController.formatString(lyrics.synced ? R.string.OEPlayerSourceSynced : R.string.OEPlayerSourcePlain, lyrics.provider));
        } else {
            sourceView.setText(getString(lyrics.synced ? R.string.OEPlayerSourceSyncedFile : R.string.OEPlayerSourcePlainFile));
        }
        if (AppearanceConfig.playerLyricsTranslate() && !lyrics.lines.isEmpty()) {
            translateCurrentLyrics(false);
        }
    }

    private void translateCurrentLyrics(boolean showFeedback) {
        if (currentLyrics == null || currentLyrics.lines.isEmpty() || currentLyrics.instrumental) {
            return;
        }
        if (isTranslatingLyrics) {
            if (showFeedback && root != null) {
                BulletinFactory.of(root, colors.provider(resourcesProvider))
                        .createSimpleBulletin(R.drawable.ic_translate, getString(R.string.OEAppearancePlayerLyricsTranslating))
                        .show();
            }
            return;
        }
        if (currentLyrics.isTranslated) {
            if (showFeedback) {
                currentLyrics.showTranslation = !currentLyrics.showTranslation;
                lyricsView.notifyLyricsChanged();
                if (translateButton != null) {
                    translateButton.setAlpha(currentLyrics.showTranslation ? 1.0f : 0.5f);
                }
            }
            return;
        }

        if (showFeedback && root != null) {
            BulletinFactory.of(root, colors.provider(resourcesProvider))
                    .createSimpleBulletin(R.drawable.ic_translate, getString(R.string.OEAppearancePlayerLyricsTranslating))
                    .show();
        }

        isTranslatingLyrics = true;
        final Lyrics targetLyrics = currentLyrics;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < targetLyrics.lines.size(); i++) {
            if (i > 0) {
                sb.append("\n");
            }
            String t = targetLyrics.lines.get(i).text;
            if (t != null) {
                sb.append(t.replace('\n', ' ').trim());
            }
        }

        tw.nekomimi.nekogram.translate.Translator.translate(sb.toString(), new tw.nekomimi.nekogram.translate.Translator.Companion.TranslateCallBack() {
            @Override
            public void onSuccess(@org.jetbrains.annotations.NotNull String translation) {
                if (closing || currentLyrics != targetLyrics) {
                    return;
                }
                isTranslatingLyrics = false;
                String[] split = translation.split("\n");
                for (int i = 0; i < targetLyrics.lines.size(); i++) {
                    if (i < split.length) {
                        String tr = split[i].trim();
                        targetLyrics.lines.get(i).translation = tr.isEmpty() ? null : tr;
                    }
                }
                targetLyrics.isTranslated = true;
                targetLyrics.showTranslation = true;
                lyricsView.notifyLyricsChanged();
                if (translateButton != null) {
                    translateButton.setAlpha(1.0f);
                }
                if (showFeedback && root != null) {
                    BulletinFactory.of(root, colors.provider(resourcesProvider))
                            .createSimpleBulletin(R.drawable.ic_translate, getString(R.string.OEAppearancePlayerLyricsTranslated))
                            .show();
                }
            }

            @Override
            public void onFailed(boolean unsupported, @org.jetbrains.annotations.NotNull String message) {
                if (closing || currentLyrics != targetLyrics) {
                    return;
                }
                isTranslatingLyrics = false;
                if (showFeedback && root != null) {
                    BulletinFactory.of(root, colors.provider(resourcesProvider))
                            .createSimpleBulletin(R.drawable.ic_translate, message)
                            .show();
                }
            }
        });
    }

    private void openQueue() {
        new PlayerQueueSheet(getContext(), colors, resourcesProvider).show();
    }

    private void openClassic() {
        dismissImmediately();
        if (activity != null) {
            new AudioPlayerAlert(activity, resourcesProvider).show();
        }
    }

    private void showHeaderMenu(View anchor) {
        if (activity == null) return;
        Theme.ResourcesProvider rp = colors.provider(resourcesProvider);
        ItemOptions o = ItemOptions.makeOptions(container, rp, anchor, true);
        o.add(R.drawable.msg_list, getString(R.string.AudioMyPlaylists), () -> {
            o.dismiss();
            LocalPlaylistsController.getInstance().showPlaylistsDialog(activity, rp);
        });
        o.add(R.drawable.msg_message, getString(R.string.OEPlayerReturnToChat), () -> {
            o.dismiss();
            GlobalPlaylistsStore.getInstance().clearPlayingPlaylist();
            MessageObject mo = current;
            if (mo != null && mo.getDialogId() != 0) {
                ArrayList<MessageObject> list = new ArrayList<>();
                list.add(mo);
                MediaController.getInstance().setPlaylist(list, mo, 0, true, null);
            }
            updateHeader();
            BulletinFactory.of(container, rp).createSimpleBulletin(R.raw.contact_check, getString(R.string.OEPlayerReturnToChat)).show();
        });
        o.add(R.drawable.msg_openprofile, getString(R.string.OEPlayerGenerateByArtist), () -> {
            o.dismiss();
            LocalPlaylistsController.getInstance().generatePlaylistsByArtist(activity, rp);
        });
        o.show();
    }

    private void showMenu(View anchor) {
        MessageObject mo = current;
        if (mo == null || activity == null) {
            return;
        }
        boolean noForwards = PlayerActions.noForwards(mo);
        Theme.ResourcesProvider rp = colors.provider(resourcesProvider);
        ItemOptions o = ItemOptions.makeOptions(container, rp, anchor, true);
        if (!noForwards) {
            ItemOptions sub = o.makeSwipeback();
            sub.add(R.drawable.ic_ab_back, getString(R.string.Back), o::closeSwipeback);
            sub.addGap();
            sub.addIf(!PlayerActions.isSavedToProfile(mo), R.drawable.left_status_profile, getString(R.string.AudioSaveToMyProfile), () -> {
                o.dismiss();
                toggleProfile();
            });
            sub.add(R.drawable.msg_saved, getString(R.string.AudioSaveToSavedMessages), () -> {
                o.dismiss();
                if (mo.getDocument() != null && mo.getId() > 0) {
                    PlayerActions.forwardTo(activity, mo, UserConfig.getInstance(mo.currentAccount).getClientUserId());
                }
            });
            sub.add(R.drawable.menu_download_round, getString(R.string.AudioSaveToMusicFolder), () -> {
                o.dismiss();
                PlayerActions.saveToMusic(activity, mo, root, rp);
            });
            sub.addGap();
            sub.addText(getString(R.string.AudioSaveToInfo), 12, dp(200));
            o.add(R.drawable.msg_stories_save, getString(R.string.AudioSaveTo), () -> o.openSwipeback(sub));
            if (o.getLast() != null) {
                o.getLast().setRightIcon(R.drawable.msg_arrowright);
            }
            o.add(R.drawable.msg_forward, getString(R.string.Forward), () -> {
                o.dismiss();
                dismissImmediately();
                PlayerActions.forward(activity, mo);
            });
        } else {
            o.add(R.drawable.menu_download_round, getString(R.string.AudioSaveToMusicFolder), () -> {
                o.dismiss();
                PlayerActions.saveToMusic(activity, mo, root, rp);
            });
        }
        o.add(R.drawable.msg_shareout, getString(R.string.ShareFile), () -> {
            o.dismiss();
            PlayerActions.share(activity, mo);
        });
        o.addIf(mo.getId() > 0, R.drawable.msg_message, getString(R.string.ShowInChat), () -> {
            o.dismiss();
            dismissImmediately();
            PlayerActions.showInChat(activity, mo);
        });
        o.add(R.drawable.msg_list, getString(R.string.AudioMyPlaylists), () -> {
            o.dismiss();
            LocalPlaylistsController.getInstance().showPlaylistsDialog(activity, rp);
        });

        ItemOptions orderSub = o.makeSwipeback();
        orderSub.add(R.drawable.ic_ab_back, getString(R.string.Back), o::closeSwipeback);
        orderSub.addGap();
        orderSub.add(R.drawable.round_repeat_one_24, getString(R.string.RepeatSong), () -> {
            o.dismiss();
            SharedConfig.setRepeatMode(2);
            MediaController.getInstance().setPlaybackOrderType(0);
            updateModes(true);
        });
        orderSub.add(R.drawable.round_repeat_24, getString(R.string.RepeatList), () -> {
            o.dismiss();
            SharedConfig.setRepeatMode(1);
            MediaController.getInstance().setPlaybackOrderType(0);
            updateModes(true);
        });
        orderSub.add(R.drawable.round_shuffle_24, getString(R.string.ShuffleList), () -> {
            o.dismiss();
            SharedConfig.setRepeatMode(0);
            MediaController.getInstance().setPlaybackOrderType(2);
            updateModes(true);
        });
        orderSub.add(R.drawable.player_new_repeat_reverse, getString(R.string.ReverseOrder), () -> {
            o.dismiss();
            SharedConfig.setRepeatMode(0);
            MediaController.getInstance().setPlaybackOrderType(1);
            updateModes(true);
        });
        orderSub.add(R.drawable.player_new_repeat_off, getString(R.string.PlayOnce), () -> {
            o.dismiss();
            SharedConfig.setRepeatMode(3);
            MediaController.getInstance().setPlaybackOrderType(0);
            updateModes(true);
        });
        o.add(R.drawable.round_repeat_24, getString(R.string.OEPlayerPlaybackOrder), () -> o.openSwipeback(orderSub));
        if (o.getLast() != null) {
            o.getLast().setRightIcon(R.drawable.msg_arrowright);
        }

        o.add(R.drawable.msg_customize, getString(R.string.OEPlayerCustomize), () -> {
            o.dismiss();
            openEditor();
        });

        o.addGap();
        o.add(R.drawable.baseline_volume_up_24, getString(R.string.OEAppearancePlayerEqualizer), () -> {
            o.dismiss();
            try {
                Intent eqIntent = new Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL);
                eqIntent.putExtra(AudioEffect.EXTRA_PACKAGE_NAME, getContext().getPackageName());
                eqIntent.putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC);
                if (activity != null && eqIntent.resolveActivity(activity.getPackageManager()) != null) {
                    activity.startActivity(eqIntent);
                } else {
                    BulletinFactory.global().createSimpleBulletin(R.drawable.baseline_volume_up_24, getString(R.string.OEAppearancePlayerEqualizerNotFound)).show();
                }
            } catch (Throwable t) {
                FileLog.e(t);
            }
        });
        o.add(R.drawable.msg_filled_data_music, getString(R.string.OEPlayerClassic), () -> {
            o.dismiss();
            openClassic();
        });
        o.setGravity(LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT);
        o.show();
    }

    private boolean onArtworkTouch(View v, MotionEvent e) {
        if (!isFullBleedArtwork() || !AppearanceConfig.playerSwipeTrack() || coverAnimating || lyricsMode) {
            return false;
        }
        int action = e.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                float rawX = e.getRawX();
                int w = layout.getWidth();
                if (w > dp(96) && (rawX < dp(36) || rawX > w - dp(36))) {
                    dragTracking = false;
                    return false;
                }
                dragStartX = rawX;
                dragStartY = e.getRawY();
                dragTracking = true;
                dragActive = false;
                if (artworkDragAnimator != null) {
                    artworkDragAnimator.cancel();
                    artworkDragAnimator = null;
                }
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!dragTracking) {
                    return false;
                }
                float dx = e.getRawX() - dragStartX;
                float dy = e.getRawY() - dragStartY;
                if (!dragActive) {
                    if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.25f) {
                        dragActive = true;
                        dragStartX = e.getRawX();
                        dx = 0;
                        if (v.getParent() != null) {
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                    } else if (Math.abs(dy) > touchSlop) {
                        dragTracking = false;
                        return false;
                    }
                }
                if (dragActive) {
                    artworkDragX = dx;
                    playerBackdropView.invalidate();
                    invalidateNativeGlassSource(false);
                    invalidateComposeBackdrop();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                float dx = e.getRawX() - dragStartX;
                boolean wasActive = dragActive;
                dragTracking = false;
                dragActive = false;
                if (v.getParent() != null) {
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                }
                if (wasActive) {
                    finishArtworkDrag(action == MotionEvent.ACTION_UP ? dx : 0f);
                }
                return wasActive;
            }
        }
        return false;
    }

    private void finishArtworkDrag(float dx) {
        if (Math.abs(dx) >= dp(70)) {
            if (dx < 0) {
                MediaController.getInstance().playNextMessage();
            } else {
                MessageObject mo = MediaController.getInstance().getPlayingMessageObject();
                if (mo != null) {
                    mo.audioProgressSec = 0;
                }
                MediaController.getInstance().playPreviousMessage();
            }
        }
        if (artworkDragAnimator != null) {
            artworkDragAnimator.cancel();
        }
        artworkDragAnimator = ValueAnimator.ofFloat(artworkDragX, 0f);
        artworkDragAnimator.addUpdateListener(a -> {
            artworkDragX = (float) a.getAnimatedValue();
            if (playerBackdropView != null) {
                playerBackdropView.invalidate();
            }
            invalidateNativeGlassSource(false);
            invalidateComposeBackdrop();
        });
        artworkDragAnimator.setDuration(320);
        artworkDragAnimator.setInterpolator(EMPHASIZED);
        artworkDragAnimator.start();
    }

    private boolean onCoverTouch(View v, MotionEvent e) {
        if (!AppearanceConfig.playerSwipeTrack()) {
            return false;
        }
        if (coverAnimating) {
            return false;
        }
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float rawX = e.getRawX();
                int w = layout.getWidth();
                if (w > dp(96) && (rawX < dp(36) || rawX > w - dp(36))) {
                    dragTracking = false;
                    return false;
                }
                dragStartX = rawX;
                dragStartY = e.getRawY();
                dragTracking = true;
                dragActive = false;
                return true;
            }
            case MotionEvent.ACTION_MOVE: {
                if (!dragTracking) {
                    return false;
                }
                float dx = e.getRawX() - dragStartX;
                float dy = e.getRawY() - dragStartY;
                if (!dragActive) {
                    if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                        dragActive = true;
                        dragStartX = e.getRawX();
                        dx = 0;
                        if (v.getParent() != null) {
                            v.getParent().requestDisallowInterceptTouchEvent(true);
                        }
                    } else if (Math.abs(dy) > touchSlop) {
                        dragTracking = false;
                        return false;
                    }
                }
                if (dragActive) {
                    setCoverDrag(dx);
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                float dx = e.getRawX() - dragStartX;
                boolean wasActive = dragActive;
                dragTracking = false;
                dragActive = false;
                if (wasActive) {
                    finishCoverDrag(e.getActionMasked() == MotionEvent.ACTION_UP ? dx : 0);
                }
                return true;
            }
        }
        return false;
    }

    private void setCoverDrag(float dx) {
        cover.setTranslationX(dx);
        cover.setRotation(dx / dp(40));
        cover.setAlpha(1f - Math.min(Math.abs(dx) / dp(420), 0.4f));
    }

    private void finishCoverDrag(float dx) {
        if (Math.abs(dx) < dp(70)) {
            cover.animate().translationX(0).rotation(0).alpha(1f).setDuration(450).setInterpolator(EMPHASIZED).start();
            return;
        }
        boolean next = dx < 0;
        float out = (next ? -1 : 1) * layout.getWidth();
        coverAnimating = true;
        cover.animate().translationX(out).rotation(out / dp(40) / 4f).alpha(0f).setDuration(180).setInterpolator(CubicBezierInterpolator.EASE_IN).withEndAction(() -> {
            if (next) {
                MediaController.getInstance().playNextMessage();
            } else {
                MessageObject mo = MediaController.getInstance().getPlayingMessageObject();
                if (mo != null) {
                    mo.audioProgressSec = 0;
                }
                MediaController.getInstance().playPreviousMessage();
            }
            cover.setTranslationX(-out * 0.35f);
            cover.setRotation(0);
            cover.animate().translationX(0).alpha(1f).setDuration(450).setInterpolator(EMPHASIZED).withEndAction(() -> coverAnimating = false).start();
        }).start();
    }

    private void animateColors(PlayerColors target, boolean animated) {
        if (colorAnimator != null) {
            colorAnimator.cancel();
            colorAnimator = null;
        }
        if (!animated) {
            applyColors(target);
            return;
        }
        PlayerColors from = colors;
        colorAnimator = ValueAnimator.ofFloat(0f, 1f);
        colorAnimator.addUpdateListener(a -> applyColors(PlayerColors.lerp(from, target, (float) a.getAnimatedValue())));
        colorAnimator.setDuration(600);
        colorAnimator.setInterpolator(EMPHASIZED);
        colorAnimator.start();
    }

    private void applyColors(PlayerColors c) {
        boolean backdropTintChanged = c.surface != lastNativeGlassSurface || c.primaryContainer != lastNativeGlassPrimaryContainer;
        colors = c;
        lastNativeGlassSurface = c.surface;
        lastNativeGlassPrimaryContainer = c.primaryContainer;
        if (backdropTintChanged) {
            nativeGlassSourceDirty = true;
        }
        root.invalidate();
        if (playerBackdropView != null) {
            playerBackdropView.invalidate();
        }
        boolean artworkOrBlur = isArtworkOrBlurBackdrop();
        boolean backdropDark = isBackdropDark();
        int fg = artworkOrBlur ? 0xFFFFFFFF : c.onSurface;
        int fgSub = artworkOrBlur ? 0xCCFFFFFF : c.onSurfaceVariant;
        int fgLabel = artworkOrBlur ? 0xB8FFFFFF : c.onSurfaceVariant;
        int ripple = artworkOrBlur ? 0x33FFFFFF : c.ripple();

        cover.setColors(c.primaryContainer, c.onPrimaryContainer);
        smallCover.setColors(c.primaryContainer, c.onPrimaryContainer);
        if (isFullBleedArtwork() || cover.getShapeId() >= 0) {
            cover.setElevation(0f);
        } else {
            cover.setElevation(dp(14));
            if (Build.VERSION.SDK_INT >= 28) {
                cover.setOutlineSpotShadowColor(c.shadow());
                cover.setOutlineAmbientShadowColor(c.shadow());
            }
        }
        collapseIcon.setColor(fg);
        moreIcon.setColor(fg);
        headerCenter.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(artworkOrBlur ? 12 : 8), 0, ripple));
        headerLabel.setTextColor(fgLabel);
        headerTitle.setTextColor(fg);
        titleView.setTextColor(fg);
        artistView.setTextColor(fgSub);
        smallTitle.setTextColor(fg);
        smallArtist.setTextColor(fgSub);
        if (artworkOrBlur && !c.dark) {
            if (glassDarkLyricsColors == null || lastGlassLyricsPrimary != c.primary) {
                lastGlassLyricsPrimary = c.primary;
                glassDarkLyricsColors = PlayerColors.fromSeed(c.primary, true);
            }
            lyricsView.setColors(glassDarkLyricsColors);
        } else {
            lyricsView.setColors(c);
        }
        if (translateButton != null) {
            translateButton.setColorFilter(new PorterDuffColorFilter(fg, PorterDuff.Mode.SRC_IN));
            translateButton.setBackground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_CIRCLE_20DP));
        }
        sourceView.setTextColor(fgSub);
        if (artworkOrBlur) {
            seekBar.setColors(0xFFFFFFFF, 0x4DFFFFFF);
            bubbleBg.setColor(0xCC12141A);
            bubbleBg.setStroke(useComposeTransport ? 0 : Math.max(1, dp(0.75f)), useComposeTransport ? 0 : 0x38FFFFFF);
            bubble.setTextColor(0xFFFFFFFF);
        } else {
            seekBar.setColors(c.primary, c.secondaryContainer);
            bubbleBg.setStroke(0, 0);
            bubbleBg.setColor(c.onSurface);
            bubble.setTextColor(c.surface);
        }
        timeNow.setTextColor(fgSub);
        timeLeft.setTextColor(fgSub);

        if (glassOverlayMode) {
            boolean nativeGlass = isNativeGlassActive();
            int activeTintAlpha = Math.round(artworkGlassAlpha(true) * 255f);
            int neutralActiveFill = backdropDark ? 0x38FFFFFF : ColorUtils.setAlphaComponent(c.primary, 0x2A);
            int accentActiveFill = ColorUtils.setAlphaComponent(c.primary, activeTintAlpha);
            int accentActiveFg = AndroidUtilities.computePerceivedBrightness(c.primary) > 0.65f ? 0xFF14161A : 0xFFFFFFFF;
            int badgeBg = artworkOrBlur ? 0xFFFFFFFF : c.primary;
            int badgeFg = artworkOrBlur ? 0xFF101218 : c.onPrimary;

            if (useComposeTransport) {
                clearNativeGlassAttachments();
                collapseButton.setBackground(null);
                moreButton.setBackground(null);
                likeButton.setColors(0, fg, 0, fg);
                glassIslandBg.setColor(0);
                glassIslandBg.setStroke(0, 0);
                islandBackground.setColor(0);
                group.setBackground(null);
            } else if (nativeGlass) {
                ensureNativeGlass();
                collapseButton.setBackground(collapseGlassDrawable);
                moreButton.setBackground(moreGlassDrawable);
                if (Build.VERSION.SDK_INT >= 23) {
                    collapseButton.setForeground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_CIRCLE_20DP));
                    moreButton.setForeground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_CIRCLE_20DP));
                }
                likeButton.setBackground(likeGlassDrawable);
                likeButton.setColors(0, fg, accentActiveFill, accentActiveFg);
                controls.shuffle.setBackground(shuffleGlassDrawable);
                controls.repeat.setBackground(repeatGlassDrawable);
                controls.shuffle.setColors(0, fgSub, neutralActiveFill, fg);
                controls.repeat.setColors(0, fgSub, neutralActiveFill, fg);
                controls.repeat.setBadgeColors(badgeBg, badgeFg);
                controls.prev.setBackground(prevGlassDrawable);
                controls.next.setBackground(nextGlassDrawable);
                controls.play.setBackground(playGlassDrawable);
                controls.prev.setColors(0, fg, 0, fg);
                controls.next.setColors(0, fg, 0, fg);
                controls.play.setColors(0, backdropDark ? 0xFFFFFFFF : c.onPrimary, 0, backdropDark ? 0xFFFFFFFF : c.onPrimary);
                speedButton.setColors(0, fg, accentActiveFill, accentActiveFg);
                lyricsButton.setColors(0, fg, accentActiveFill, accentActiveFg);
                playlistButton.setColors(0, fg, neutralActiveFill, fg);
                sleepButton.setColors(0, fg, accentActiveFill, accentActiveFg);
                queueButton.setColors(0, fg, neutralActiveFill, fg);
                shareButton.setColors(0, fg, neutralActiveFill, fg);
                bottomLikeButton.setColors(0, fg, accentActiveFill, accentActiveFg);
                group.setBackground(islandActions ? groupGlassDrawable : null);
                syncNativeGlassRadii();
                syncNativeGlassOffsets();
                invalidateNativeGlassSource(true);
            } else {
                clearNativeGlassAttachments();
                int glassFill = backdropDark ? 0x26FFFFFF : ColorUtils.setAlphaComponent(c.surfaceHigh, 0xCC);
                int glassStroke = backdropDark ? 0x38FFFFFF : ColorUtils.setAlphaComponent(c.outlineVariant, 0x88);
                collapseButton.setBackground(createGlassCircleButtonDrawable(glassFill, glassStroke, ripple));
                moreButton.setBackground(createGlassCircleButtonDrawable(glassFill, glassStroke, ripple));
                likeButton.setColors(glassFill, fg, accentActiveFill, accentActiveFg);
                controls.shuffle.setBackground(null);
                controls.repeat.setBackground(null);
                controls.shuffle.setColors(0, fgSub, neutralActiveFill, fg);
                controls.repeat.setColors(0, fgSub, neutralActiveFill, fg);
                controls.repeat.setBadgeColors(badgeBg, badgeFg);
                controls.prev.setColors(glassFill, fg, neutralActiveFill, fg);
                controls.next.setColors(glassFill, fg, neutralActiveFill, fg);
                controls.play.setColors(c.primary, c.onPrimary, c.primary, c.onPrimary);
                int btnBase = islandActions ? 0 : glassFill;
                speedButton.setColors(btnBase, fg, accentActiveFill, accentActiveFg);
                lyricsButton.setColors(btnBase, fg, accentActiveFill, accentActiveFg);
                playlistButton.setColors(btnBase, fg, neutralActiveFill, fg);
                sleepButton.setColors(btnBase, fg, accentActiveFill, accentActiveFg);
                queueButton.setColors(btnBase, fg, neutralActiveFill, fg);
                shareButton.setColors(btnBase, fg, neutralActiveFill, fg);
                bottomLikeButton.setColors(btnBase, fg, accentActiveFill, accentActiveFg);
                glassIslandBg.setColor(backdropDark ? 0x24FFFFFF : ColorUtils.setAlphaComponent(c.surfaceHigh, 0xCC));
                glassIslandBg.setStroke(Math.max(1, dp(0.75f)), glassStroke);
                group.setBackground(islandActions ? glassIslandBg : null);
            }
            collapseButton.setElevation(0f);
            moreButton.setElevation(0f);
            group.setElevation(0f);
            syncComposeAccentAndStates();
            invalidateComposeBackdrop();
            bindEditorColors(c);
            applySystemBars(false);
            return;
        }
        clearNativeGlassAttachments();
        collapseButton.setBackground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_CIRCLE_20DP));
        moreButton.setBackground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_CIRCLE_20DP));
        if (Build.VERSION.SDK_INT >= 23) {
            collapseButton.setForeground(null);
            moreButton.setForeground(null);
        }
        controls.shuffle.setBackground(null);
        controls.repeat.setBackground(null);
        controls.prev.setBackground(null);
        controls.next.setBackground(null);
        controls.play.setBackground(null);
        likeButton.setBackground(null);
        likeButton.setColors(0, fgSub, c.primaryContainer, c.onPrimaryContainer);
        controls.shuffle.setColors(0, fgSub, artworkOrBlur ? 0x42FFFFFF : c.secondaryContainer, artworkOrBlur ? 0xFFFFFFFF : c.onSecondaryContainer);
        controls.repeat.setColors(0, fgSub, artworkOrBlur ? 0x42FFFFFF : c.secondaryContainer, artworkOrBlur ? 0xFFFFFFFF : c.onSecondaryContainer);
        controls.repeat.setBadgeColors(artworkOrBlur ? 0xFFFFFFFF : c.primary, artworkOrBlur ? 0xFF101218 : c.onPrimary);
        controls.prev.setColors(c.primaryContainer, c.onPrimaryContainer, c.primaryContainer, c.onPrimaryContainer);
        controls.next.setColors(c.primaryContainer, c.onPrimaryContainer, c.primaryContainer, c.onPrimaryContainer);
        controls.play.setColors(c.primary, c.onPrimary, c.primary, c.onPrimary);
        speedButton.setColors(c.surfaceHigh, c.onSurface, c.primary, c.onPrimary);
        lyricsButton.setColors(c.surfaceHigh, c.onSurface, c.primary, c.onPrimary);
        playlistButton.setColors(c.surfaceHigh, c.onSurface, c.surfaceHigh, c.onSurface);
        sleepButton.setColors(c.surfaceHigh, c.onSurface, c.primary, c.onPrimary);
        queueButton.setColors(c.surfaceHigh, c.onSurface, c.surfaceHigh, c.onSurface);
        shareButton.setColors(c.surfaceHigh, c.onSurface, c.surfaceHigh, c.onSurface);
        bottomLikeButton.setColors(c.surfaceHigh, c.onSurface, c.primary, c.onPrimary);
        islandBackground.setColor(c.surfaceHigh);
        group.setBackground(islandActions ? islandBackground : null);
        group.setElevation(islandActions ? dp(2) : 0);
        bindEditorColors(c);
        applySystemBars(false);
    }

    public void updateGroupActions() {
        rebuildActionButtons();
    }

    private void rebuildActionButtons() {
        if (group == null) return;
        group.removeAllViews();
        islandActions = PlayerStyle.actionsIsland();
        boolean useComposeActions = useComposeTransport && composeActionGroup != null;
        boolean useNativeGlass = isNativeGlassActive();
        if (useNativeGlass) {
            ensureNativeGlass();
        }
        boolean showActions = PlayerStyle.showActions();
        group.setGravity(Gravity.CENTER_VERTICAL);
        group.setPadding(islandActions ? dp(6) : 0, 0, islandActions ? dp(6) : 0, 0);
        group.setBackground(!useComposeActions && islandActions ? (useNativeGlass ? groupGlassDrawable : (glassOverlayMode ? glassIslandBg : islandBackground)) : null);
        group.setElevation(glassOverlayMode || useComposeActions ? 0f : (islandActions ? dp(2) : 0));
        group.setVisibility(showActions && !useComposeActions ? View.VISIBLE : View.GONE);

        String active = AppearanceConfig.playerActionButtons();
        String[] actions = (active != null && !active.isEmpty()) ? active.split(",") : new String[]{"speed", "lyrics", "playlist", "sleep", "queue"};
        ArrayList<View> views = new ArrayList<>();
        ArrayList<String> actionIds = new ArrayList<>();
        for (String a : actions) {
            String act = a.trim();
            if ("speed".equals(act)) { views.add(speedButton); actionIds.add(act); }
            else if ("lyrics".equals(act)) { views.add(lyricsButton); actionIds.add(act); }
            else if ("playlist".equals(act)) { views.add(playlistButton); actionIds.add(act); }
            else if ("sleep".equals(act)) { views.add(sleepButton); actionIds.add(act); }
            else if ("queue".equals(act)) { views.add(queueButton); actionIds.add(act); }
            else if ("share".equals(act)) { views.add(shareButton); actionIds.add(act); }
            else if ("like".equals(act)) { views.add(bottomLikeButton); actionIds.add(act); }
        }
        if (views.isEmpty()) {
            views.add(speedButton); actionIds.add("speed");
            views.add(lyricsButton); actionIds.add("lyrics");
            views.add(queueButton); actionIds.add("queue");
        }
        if (composeActionGroup != null) {
            composeActionGroup.updateActions(actionIds, islandActions);
            composeActionGroup.getView().setVisibility(showActions && useComposeActions ? View.VISIBLE : View.GONE);
        }
        for (View bv : new View[]{speedButton, lyricsButton, playlistButton, sleepButton, queueButton, shareButton, bottomLikeButton}) {
            if (bv != null && bv.getBackground() instanceof BlurredBackgroundDrawable) {
                bv.setBackground(null);
            }
        }
        int btnSize = views.size() > 5 ? 38 : 44;
        int gapDp = views.size() > 5 ? 2 : 4;
        for (int i = 0; i < views.size(); i++) {
            View v = views.get(i);
            int leftR;
            int rightR;
            if (islandActions) {
                leftR = dp(btnSize / 2);
                rightR = dp(btnSize / 2);
            } else {
                leftR = (i == 0) ? dp(26) : dp(8);
                rightR = (i == views.size() - 1) ? dp(26) : dp(8);
            }
            if (v instanceof MorphButton) {
                ((MorphButton) v).setRadius(leftR, rightR, false);
            }
            if (useNativeGlass && !islandActions) {
                BlurredBackgroundDrawable bd = getOrCreateBottomGlassDrawable(v);
                if (bd != null) {
                    bd.setRadius(leftR, rightR, rightR, leftR);
                    bd.updateColors();
                    bd.invalidateDisplayList();
                    v.setBackground(bd);
                }
            }
            if (islandActions) {
                group.addView(v, LayoutHelper.createLinear(btnSize, btnSize, Gravity.CENTER_VERTICAL, i == 0 ? 0 : gapDp, 0, 0, 0));
            } else {
                group.addView(v, LayoutHelper.createLinear(0, 52, 1f, i == 0 ? 0 : 3, 0, 0, 0));
            }
        }
        if (useNativeGlass) {
            syncNativeGlassOffsets();
        }
        updateSpeed();
    }

    private void applySystemBars(boolean force) {
        if (morphProgress >= 0f || closing) {
            return;
        }
        boolean light = !isBackdropDark();
        if (!force && lightBars != null && lightBars == light) {
            return;
        }
        lightBars = light;
        setBars(light, light);
    }

    private void setBars(boolean lightStatus, boolean lightNav) {
        try {
            if (getWindow() != null && isShowing()) {
                AndroidUtilities.setLightStatusBar(getWindow(), lightStatus);
                AndroidUtilities.setLightNavigationBar(this, lightNav);
            }
        } catch (Throwable ignored) {}
        if (Build.VERSION.SDK_INT >= 26) {
            AndroidUtilities.setLightStatusBar(container, lightStatus);
            AndroidUtilities.setLightNavigationBar(container, lightNav);
        }
    }

    private class PlayerLayout extends ViewGroup {

        private final int[] blockY = new int[3];
        private int titleY;
        private int coverTop;
        private int coverSize;
        private int stageTop;
        private int stageHeight;
        private float tapX;
        private float tapY;
        private int tapTarget = PlayerStyleEditor.TARGET_NONE;

        PlayerLayout(Context context) {
            super(context);
            setClipChildren(false);
            setClipToPadding(false);
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            if (useComposeTransport) {
                requestLayout();
                post(PlayerSheet.this::invalidateComposeBackdrop);
            }
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            if (editing && styleEditor != null && editorFraction >= 1f) {
                return handleEditorTap(ev);
            }
            if (editing || editorFraction > 0f) {
                return false;
            }
            return super.dispatchTouchEvent(ev);
        }

        private boolean handleEditorTap(MotionEvent ev) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    tapX = ev.getX();
                    tapY = ev.getY();
                    tapTarget = editorTargetAt(tapX, tapY);
                    return tapTarget != PlayerStyleEditor.TARGET_NONE;
                case MotionEvent.ACTION_MOVE:
                    float slop = touchSlop / Math.max(0.2f, getScaleX());
                    if (Math.abs(ev.getX() - tapX) > slop || Math.abs(ev.getY() - tapY) > slop) {
                        tapTarget = PlayerStyleEditor.TARGET_NONE;
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    if (tapTarget != PlayerStyleEditor.TARGET_NONE) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                        styleEditor.focus(tapTarget);
                    }
                    tapTarget = PlayerStyleEditor.TARGET_NONE;
                    return true;
                default:
                    tapTarget = PlayerStyleEditor.TARGET_NONE;
                    return true;
            }
        }

        private int editorTargetAt(float x, float y) {
            if ((useComposeTransport && composeActionGroup != null && hit(composeActionGroup.getView(), x, y)) || hit(group, x, y)) {
                return PlayerStyleEditor.TARGET_ACTIONS;
            }
            if ((useComposeTransport && composeArtworkControls != null && hit(composeArtworkControls.getView(), x, y)) || hit(controls, x, y)) {
                return PlayerStyleEditor.TARGET_CONTROLS;
            }
            if (hit(seekBar, x, y) || hit(timeRow, x, y)) {
                return PlayerStyleEditor.TARGET_PROGRESS;
            }
            if (hit(titleRow, x, y)) {
                return PlayerStyleEditor.TARGET_TITLE;
            }
            if ((isFullBleedArtwork() && hit(playerBackdropView, x, y)) || hit(cover, x, y)) {
                return PlayerStyleEditor.TARGET_COVER;
            }
            return PlayerStyleEditor.TARGET_NONE;
        }

        private boolean hit(View view, float x, float y) {
            return view.getVisibility() == VISIBLE && x >= view.getLeft() && x < view.getRight()
                    && y >= view.getTop() && y < view.getBottom();
        }

        @Override
        protected void dispatchDraw(@NonNull Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            boolean clip = editorFraction > 0f;
            if (clip) {
                float r = dp(26) / Math.max(0.2f, getScaleX());
                previewRect.set(0, 0, w, h);
                previewPath.rewind();
                previewPath.addRoundRect(previewRect, r, r, Path.Direction.CW);
                canvas.save();
                canvas.clipPath(previewPath);
            }
            if (isNativeGlassActive() || isComposeGlassSourceActive()) {
                recordNativeGlassSourceIfNeeded();
            }
            super.dispatchDraw(canvas);
            if (clip) {
                canvas.restore();
                float scale = Math.max(0.2f, getScaleX());
                float r = dp(26) / scale;
                overlayPaint.setShader(null);
                overlayPaint.setStyle(Paint.Style.STROKE);
                overlayPaint.setStrokeWidth(dp(1) / scale);
                overlayPaint.setColor(ColorUtils.setAlphaComponent(colors.outlineVariant, (int) (255 * editorFraction)));
                canvas.drawRoundRect(previewRect, r, r, overlayPaint);
                overlayPaint.setStyle(Paint.Style.FILL);
            }
        }

        private int glassSeekTop;
        private int glassControlsTop;
        private int glassGroupTop;

        private int gapBefore(int block) {
            switch (block) {
                case PlayerStyle.BLOCK_PROGRESS:
                    return dp(6);
                case PlayerStyle.BLOCK_CONTROLS:
                    return Math.round(dp(12) * PlayerStyle.controlsScale());
                default:
                    return dp(16);
            }
        }

        private int composeControlsHeightPx() {
            float s = clampedComposeControlsScale();
            return Math.round(dp(96f * s + (PlayerStyle.showModes() ? 50f : 0f) + 16f));
        }

        private int heightOf(int block) {
            switch (block) {
                case PlayerStyle.BLOCK_PROGRESS:
                    return dp(40) + timeRow.getMeasuredHeight();
                case PlayerStyle.BLOCK_CONTROLS:
                    return useComposeTransport ? composeControlsHeightPx() : controls.getMeasuredHeight();
                default:
                    return dp(islandActions ? 56 : (useComposeTransport && composeActionGroup != null ? 58 : 52));
            }
        }

        private boolean visible(int block) {
            if (block != PlayerStyle.BLOCK_ACTIONS) {
                return true;
            }
            if (useComposeTransport && composeActionGroup != null) {
                return composeActionGroup.getView().getVisibility() != GONE;
            }
            return group.getVisibility() != GONE;
        }

        private int lowerHeight() {
            int sum = 0;
            for (int block : blockOrder) {
                if (visible(block)) {
                    sum += gapBefore(block) + heightOf(block);
                }
            }
            return sum;
        }

        private void placeLower(int startY) {
            int y = startY;
            for (int block : blockOrder) {
                if (!visible(block)) {
                    continue;
                }
                y += gapBefore(block);
                blockY[block] = y;
                y += heightOf(block);
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            int height = MeasureSpec.getSize(heightMeasureSpec);
            int top = getStatusBarHeight();
            int bottom = getBottomInset();
            int side = dp(24);
            int contentW = Math.max(0, width - side * 2);
            lastContentWidthPx = contentW;
            int exactW = MeasureSpec.makeMeasureSpec(contentW, MeasureSpec.EXACTLY);
            playerBackdropView.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            header.measure(MeasureSpec.makeMeasureSpec(contentW + dp(24), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(dp(56), MeasureSpec.EXACTLY));
            seekBar.measure(exactW, MeasureSpec.makeMeasureSpec(dp(40), MeasureSpec.EXACTLY));
            timeRow.measure(exactW, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            controls.measure(exactW, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int composeTransportH = composeControlsHeightPx();
            if (composeArtworkControls != null && useComposeTransport) {
                composeArtworkControls.updateScale(clampedComposeControlsScale());
                View cv = composeArtworkControls.getView();
                cv.measure(
                        MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(composeTransportH, MeasureSpec.EXACTLY)
                );
            }
            if (composeActionGroup != null && useComposeTransport && composeActionGroup.getView().getVisibility() != GONE) {
                View gv = composeActionGroup.getView();
                gv.measure(
                        MeasureSpec.makeMeasureSpec(contentW, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(heightOf(PlayerStyle.BLOCK_ACTIONS), MeasureSpec.EXACTLY)
                );
            }
            group.measure(islandActions ? MeasureSpec.makeMeasureSpec(contentW, MeasureSpec.AT_MOST) : exactW,
                    MeasureSpec.makeMeasureSpec(heightOf(PlayerStyle.BLOCK_ACTIONS), MeasureSpec.EXACTLY));
            titleRow.measure(exactW, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            bubble.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int headerBottom = top + dp(56);
            if (isFullBleedArtwork()) {
                int bottomY = height - bottom - dp(24);
                int lower = lowerHeight();
                placeLower(bottomY - lower);
                glassSeekTop = blockY[PlayerStyle.BLOCK_PROGRESS];
                glassControlsTop = blockY[PlayerStyle.BLOCK_CONTROLS];
                glassGroupTop = blockY[PlayerStyle.BLOCK_ACTIONS];
                int lowestBlockTop = bottomY - lower;
                int titleH = titleRow.getMeasuredHeight();
                titleY = Math.max(headerBottom + dp(16), lowestBlockTop - dp(8) - titleH);
                coverSize = Math.max(dp(96), Math.min(contentW, dp(320)));
                coverTop = headerBottom + dp(12);
                stageTop = headerBottom + dp(4);
                stageHeight = Math.max(dp(120), lowestBlockTop - dp(8) - stageTop);
                int coverSpec = MeasureSpec.makeMeasureSpec(coverSize, MeasureSpec.EXACTLY);
                cover.measure(coverSpec, coverSpec);
                lyricsPanel.measure(exactW, MeasureSpec.makeMeasureSpec(stageHeight, MeasureSpec.EXACTLY));
                setMeasuredDimension(width, height);
                return;
            }
            int bottomY = height - bottom - dp(28);
            int lower = lowerHeight();
            int titleH = titleRow.getMeasuredHeight();
            int available = bottomY - headerBottom - lower;
            coverSize = Math.max(dp(96), Math.min(contentW, available - dp(16) - dp(26) - titleH));
            stageHeight = dp(16) + coverSize + dp(26) + titleH;
            stageTop = headerBottom + Math.max(0, (available - stageHeight) / 2);
            if (PlayerStyle.titleAbove()) {
                titleY = stageTop + dp(16);
                coverTop = titleY + titleH + dp(22);
            } else {
                coverTop = stageTop + dp(16);
                titleY = coverTop + coverSize + dp(26);
            }
            placeLower(Math.max(stageTop + stageHeight, bottomY - lower));
            int coverSpec = MeasureSpec.makeMeasureSpec(coverSize, MeasureSpec.EXACTLY);
            cover.measure(coverSpec, coverSpec);
            lyricsPanel.measure(exactW, MeasureSpec.makeMeasureSpec(stageHeight, MeasureSpec.EXACTLY));
            setMeasuredDimension(width, height);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int width = r - l;
            int height = b - t;
            int top = getStatusBarHeight();
            int side = dp(24);
            int contentW = Math.max(0, width - side * 2);
            boolean fullBleed = isFullBleedArtwork();
            playerBackdropView.layout(0, 0, width, height);
            header.layout(side - dp(12), top, side - dp(12) + header.getMeasuredWidth(), top + dp(56));
            int coverLeft = (width - coverSize) / 2;
            cover.layout(coverLeft, coverTop, coverLeft + coverSize, coverTop + coverSize);
            titleRow.layout(side, titleY, side + contentW, titleY + titleRow.getMeasuredHeight());
            lyricsPanel.layout(side, stageTop, side + contentW, stageTop + stageHeight);
            int seekTop = fullBleed ? glassSeekTop : blockY[PlayerStyle.BLOCK_PROGRESS];
            seekBar.layout(side, seekTop, side + contentW, seekTop + dp(40));
            int bubbleTop = seekTop - dp(36);
            bubble.layout(side, bubbleTop, side + bubble.getMeasuredWidth(), bubbleTop + bubble.getMeasuredHeight());
            int timeTop = seekTop + dp(40);
            timeRow.layout(side, timeTop, side + contentW, timeTop + timeRow.getMeasuredHeight());
            int controlsTop = fullBleed ? glassControlsTop : blockY[PlayerStyle.BLOCK_CONTROLS];
            controls.layout(side, controlsTop, side + contentW, controlsTop + controls.getMeasuredHeight());
            if (composeArtworkControls != null && useComposeTransport) {
                View cv = composeArtworkControls.getView();
                int cw = cv.getMeasuredWidth();
                int ch = cv.getMeasuredHeight();
                int cl = (width - cw) / 2;
                cv.layout(cl, controlsTop, cl + cw, controlsTop + ch);
            }
            int groupTop = fullBleed ? glassGroupTop : blockY[PlayerStyle.BLOCK_ACTIONS];
            if (composeActionGroup != null && useComposeTransport && composeActionGroup.getView().getVisibility() != GONE) {
                View gv = composeActionGroup.getView();
                gv.layout(side, groupTop, side + gv.getMeasuredWidth(), groupTop + gv.getMeasuredHeight());
            }
            if (group.getVisibility() != GONE) {
                int groupLeft = side + (contentW - group.getMeasuredWidth()) / 2;
                group.layout(groupLeft, groupTop, groupLeft + group.getMeasuredWidth(), groupTop + group.getMeasuredHeight());
            }
            if (isNativeGlassActive()) {
                syncNativeGlassRadii();
                syncNativeGlassOffsets();
                if (changed || lastNativeGlassW != width || lastNativeGlassH != height) {
                    lastNativeGlassW = width;
                    lastNativeGlassH = height;
                    invalidateNativeGlassSource(false);
                }
            }
            if (seeking) {
                layoutBubble();
            }
        }
    }
}

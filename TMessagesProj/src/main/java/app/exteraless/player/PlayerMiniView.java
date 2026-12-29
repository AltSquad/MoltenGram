package app.exteraless.player;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;
import static org.telegram.messenger.LocaleController.getString;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.utils.glass.source.GlassSourceRenderNode;

import app.exteraless.appearance.AppearanceConfig;
import app.exteraless.glass.LiquidGlassConfig;
import app.exteraless.glass.MaterialGlassMediaControlsHost;
import app.exteraless.glass.PlayerGlassPalette;

public class PlayerMiniView extends FrameLayout implements NotificationCenter.NotificationCenterDelegate {

    public static final int HEIGHT_DP = 64;

    private final BaseFragment fragment;
    private final Theme.ResourcesProvider resourcesProvider;
    private final boolean preview;
    private boolean dark;
    private int seed;
    private final LinearLayout card;
    private final GradientDrawable cardBg = new GradientDrawable();
    private final CoverImage cover;
    private final LinearLayout texts;
    private final TextView titleView;
    private final TextView artistView;
    private final ImageView prevButton;
    private final RingPlayButton playButton;
    private final ImageView nextButton;
    private final ImageView closeButton;
    private View glassBackdropRoot;
    private View glassSourceRoot;
    private GlassSourceRenderNode glassSource;
    private MaterialGlassMediaControlsHost.MiniPillBackdropController composeMiniPillBackdrop;
    private MaterialGlassMediaControlsHost.MiniButtonsController composeMiniButtons;
    private final PlayerIcon prevIcon = PlayerIcon.fill(PlayerIcon.PREV, 22);
    private final PlayerIcon nextIcon = PlayerIcon.fill(PlayerIcon.NEXT, 24);
    private final PlayerIcon closeIcon = PlayerIcon.stroke(PlayerIcon.CLOSE, 22);
    private final Paint progressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressTrackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF progressRect = new RectF();
    private PlayerColors colors;
    private org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable cardGlassDrawable;
    private static final java.util.concurrent.CopyOnWriteArrayList<java.lang.ref.WeakReference<PlayerMiniView>> instances = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final LiquidGlassConfig.Listener glassConfigListener = this::onGlassConfigChanged;

    private boolean isNativeGlassActive() {
        return LiquidGlassConfig.isPureNativeLiquidGlassEnabled() && LiquidGlassConfig.glassMiniPlayer;
    }

    private boolean isComposeGlassActive() {
        return Build.VERSION.SDK_INT >= 34
                && LiquidGlassConfig.isMaterialGlassComposeEnabled()
                && LiquidGlassConfig.glassMiniPlayer;
    }

    private boolean isGlassCardActive() {
        return !preview && (isNativeGlassActive() || isComposeGlassActive());
    }

    private PlayerGlassPalette currentMiniGlassPalette() {
        if (PlayerStyle.miniThemeColors() || colors == null) {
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
                dark
        );
    }

    private int targetHeightDp() {
        if (PlayerStyle.miniCompact()) {
            return 52;
        }
        return isGlassCardActive() ? 58 : HEIGHT_DP;
    }

    private float cardPillRadiusDp() {
        int shape = PlayerStyle.miniShape();
        int hDp = targetHeightDp();
        if (shape == PlayerStyle.MINI_SHAPE_SQUARE) {
            return isGlassCardActive() ? 12f : 10f;
        }
        if (shape == PlayerStyle.MINI_SHAPE_PILL) {
            return hDp / 2f;
        }
        return 20f;
    }

    private float cardPillRadiusPx() {
        int shape = PlayerStyle.miniShape();
        int h = card != null && card.getHeight() > 0 ? card.getHeight() : dp(targetHeightDp());
        if (shape == PlayerStyle.MINI_SHAPE_SQUARE) {
            return dp(isGlassCardActive() ? 12 : 10);
        }
        if (shape == PlayerStyle.MINI_SHAPE_PILL) {
            return h / 2f;
        }
        return dp(20);
    }

    public void setGlassBackdropRoot(View root) {
        if (glassBackdropRoot == root) {
            return;
        }
        glassBackdropRoot = root;
        if (composeMiniPillBackdrop != null) {
            composeMiniPillBackdrop.setBackdropRoot(root);
        }
        if (composeMiniButtons != null) {
            composeMiniButtons.setBackdropRoot(root);
        }
        invalidateGlass();
    }

    public void setGlassSourceRoot(View root) {
        if (glassSourceRoot == root) {
            return;
        }
        glassSourceRoot = root;
        if (composeMiniPillBackdrop != null) {
            composeMiniPillBackdrop.setGlassSourceRoot(root);
        }
        if (composeMiniButtons != null) {
            composeMiniButtons.setGlassSourceRoot(root);
        }
        invalidateGlass();
    }

    public void setGlassSource(GlassSourceRenderNode source) {
        if (glassSource == source) {
            return;
        }
        glassSource = source;
        if (composeMiniPillBackdrop != null) {
            composeMiniPillBackdrop.setGlassSource(source);
        }
        if (composeMiniButtons != null) {
            composeMiniButtons.setGlassSource(source);
        }
        invalidateGlass();
    }

    public void setGlassFactory(org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory factory) {
        if (preview || factory == null) {
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && factory.getSource() instanceof GlassSourceRenderNode) {
            setGlassSource((GlassSourceRenderNode) factory.getSource());
        }
        cardGlassDrawable = factory.create(card, org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl.topPanel(resourcesProvider));
        cardGlassDrawable.setRadius(cardPillRadiusPx());
        cardGlassDrawable.setShadowAlpha(0f);
        cardGlassDrawable.setLiquidGlassEffectAllowed(true);
        applyColors(colors);
    }

    private void onGlassConfigChanged() {
        applyStyle(false);
        notifyOffset();
    }

    public void invalidateGlass() {
        if (cardGlassDrawable != null) {
            cardGlassDrawable.setRadius(cardPillRadiusPx());
            cardGlassDrawable.updateColors();
            cardGlassDrawable.invalidateDisplayList();
            cardGlassDrawable.invalidateSelf();
        }
        if (composeMiniPillBackdrop != null) {
            composeMiniPillBackdrop.invalidateBackdrop();
        }
        if (composeMiniButtons != null) {
            composeMiniButtons.invalidateBackdrop();
        }
        if (card != null) {
            card.invalidate();
        }
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (!preview && app.exteraless.glass.GlassCaptureGuard.isCapturing()) {
            return;
        }
        super.dispatchDraw(canvas);
    }

    private ValueAnimator showAnimator;
    private MessageObject current;
    private String currentKey;
    private boolean shown;
    private float showProgress;
    private float hostFactor = 1f;
    private float baseTranslation;
    private Runnable offsetListener;
    private boolean bottomOnly;

    public PlayerMiniView(Context context, BaseFragment fragment, Theme.ResourcesProvider resourcesProvider) {
        this(context, fragment, resourcesProvider, false);
    }

    private PlayerMiniView(Context context, BaseFragment fragment, Theme.ResourcesProvider resourcesProvider, boolean preview) {
        super(context);
        this.fragment = fragment;
        this.resourcesProvider = resourcesProvider;
        this.preview = preview;
        dark = PlayerColors.isDark(resourcesProvider);
        seed = PlayerColors.fallbackSeed(resourcesProvider);
        colors = PlayerColors.fromSeed(seed, dark);
        setClipChildren(false);
        setClipToPadding(false);

        card = new LinearLayout(context) {
            @Override
            public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
                if (speedDialMorphProgress > 0.01f && ev.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) {
                    int w = getWidth();
                    int h = getHeight();
                    if (w > 0 && h > 0) {
                        boolean fabLeft = AppearanceConfig.fabAlignment() == AppearanceConfig.FAB_ALIGN_LEFT;
                        int curW = Math.max(h, Math.round(w - (w - h) * speedDialMorphProgress));
                        float left = fabLeft ? (w - curW) : 0f;
                        float right = fabLeft ? w : curW;
                        if (ev.getX() < left || ev.getX() > right) {
                            return false;
                        }
                    }
                }
                return super.dispatchTouchEvent(ev);
            }

            @Override
            protected void dispatchDraw(@NonNull Canvas canvas) {
                super.dispatchDraw(canvas);
                drawCardProgress(canvas);
            }
        };
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setClipChildren(false);
        card.setClipToPadding(false);
        card.setPadding(dp(10), 0, dp(8), 0);
        cardBg.setCornerRadius(cardPillRadiusPx());
        card.setBackground(cardBg);
        card.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (speedDialMorphProgress > 0.001f && ((right - left) != (oldRight - oldLeft) || (bottom - top) != (oldBottom - oldTop))) {
                applySpeedDialMorph(speedDialMorphProgress);
            }
        });
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                int w = view.getWidth();
                int h = view.getHeight();
                if (w <= 0 || h <= 0) {
                    return;
                }
                float baseRadius = cardPillRadiusPx();
                if (speedDialMorphProgress > 0.001f) {
                    boolean fabLeft = AppearanceConfig.fabAlignment() == AppearanceConfig.FAB_ALIGN_LEFT;
                    int compactSize = h;
                    int curW = Math.max(compactSize, Math.round(w - (w - compactSize) * speedDialMorphProgress));
                    int left = fabLeft ? (w - curW) : 0;
                    int right = fabLeft ? w : curW;
                    float radius = baseRadius + (h / 2f - baseRadius) * speedDialMorphProgress;
                    outline.setRoundRect(left, 0, right, h, radius);
                } else {
                    outline.setRoundRect(0, 0, w, h, baseRadius);
                }
            }
        });
        card.setClipToOutline(true);
        card.setElevation(isGlassCardActive() ? 0f : dp(3));
        if (preview) {
            card.setClickable(false);
        }
        card.setContentDescription(getString(R.string.OEPlayerOpen));
        addView(card, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, targetHeightDp(), Gravity.BOTTOM, 12, 0, 12, 12));

        cover = new CoverImage(context, 22);
        cover.setRadius(dp(10));
        card.addView(cover, LayoutHelper.createLinear(40, 40));

        texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        titleView.setTypeface(AndroidUtilities.headerTypeface());
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        artistView = new TextView(context);
        artistView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        artistView.setSingleLine(true);
        artistView.setEllipsize(TextUtils.TruncateAt.END);
        artistView.setAlpha(0.8f);
        texts.addView(artistView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));
        card.addView(texts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 12, 0, 4, 0));

        prevButton = new ImageView(context);
        prevButton.setScaleType(ImageView.ScaleType.CENTER);
        prevButton.setImageDrawable(prevIcon);
        prevButton.setContentDescription(getString(R.string.AccDescrPrevious));
        prevButton.setOnClickListener(v -> MediaController.getInstance().playPreviousMessage());
        card.addView(prevButton, LayoutHelper.createLinear(40, 48));

        playButton = new RingPlayButton(context, 20, 3, 22, 1.3f, 12);
        playButton.setOnClickListener(v -> {
            MediaController mc = MediaController.getInstance();
            MessageObject mo = mc.getPlayingMessageObject();
            if (mo == null || mc.isDownloadingCurrentMessage()) {
                return;
            }
            if (mc.isMessagePaused()) {
                mc.playMessage(mo);
            } else {
                mc.pauseMessage(mo);
            }
        });
        card.addView(playButton, LayoutHelper.createLinear(48, 48));
        if (!preview) {
            card.setOnClickListener(v -> {
                if (speedDialMorphProgress >= 0.8f) {
                    playButton.performClick();
                } else {
                    Md3Player.open(fragment, this);
                }
            });
        }

        nextButton = new ImageView(context);
        nextButton.setScaleType(ImageView.ScaleType.CENTER);
        nextButton.setImageDrawable(nextIcon);
        nextButton.setContentDescription(getString(R.string.Next));
        nextButton.setOnClickListener(v -> MediaController.getInstance().playNextMessage());
        card.addView(nextButton, LayoutHelper.createLinear(42, 48));

        closeButton = new ImageView(context);
        closeButton.setScaleType(ImageView.ScaleType.CENTER);
        closeButton.setImageDrawable(closeIcon);
        closeButton.setContentDescription(getString(R.string.AccDescrClosePlayer));
        closeButton.setOnClickListener(v -> MediaController.getInstance().cleanupPlayer(true, true));
        card.addView(closeButton, LayoutHelper.createLinear(42, 48));

        progressPaint.setStyle(Paint.Style.STROKE);
        progressPaint.setStrokeCap(Paint.Cap.ROUND);
        progressTrackPaint.setStyle(Paint.Style.STROKE);
        progressTrackPaint.setStrokeCap(Paint.Cap.ROUND);

        applyMiniStyleLayout();
        syncComposeMiniGlass();
        applyColors(colors);
        if (preview) {
            shown = true;
            showProgress = 1f;
            hostFactor = 1f;
            setVisibility(VISIBLE);
            update(false);
        } else {
            setVisibility(GONE);
        }
    }

    private void drawCardProgress(Canvas canvas) {
        if (speedDialMorphProgress > 0.05f || current == null) {
            return;
        }
        int mode = PlayerStyle.miniProgress();
        if (mode != PlayerStyle.MINI_PROGRESS_LINE && mode != PlayerStyle.MINI_PROGRESS_BORDER) {
            return;
        }
        float progress = Math.max(0f, Math.min(1f, current.audioProgress));
        int w = card.getWidth();
        int h = card.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        if (mode == PlayerStyle.MINI_PROGRESS_LINE) {
            float stroke = dpf2(2.2f);
            float pad = Math.max(dp(12), cardPillRadiusPx() * 0.55f);
            float y = h - stroke;
            float left = pad;
            float right = w - pad;
            if (right <= left) {
                return;
            }
            progressTrackPaint.setStrokeWidth(stroke);
            progressPaint.setStrokeWidth(stroke);
            canvas.drawLine(left, y, right, y, progressTrackPaint);
            if (progress > 0.005f) {
                canvas.drawLine(left, y, left + (right - left) * progress, y, progressPaint);
            }
        } else {
            float stroke = dpf2(2f);
            float half = stroke / 2f;
            float r = Math.max(0f, cardPillRadiusPx() - half);
            progressRect.set(half, half, w - half, h - half);
            progressTrackPaint.setStrokeWidth(stroke);
            progressPaint.setStrokeWidth(stroke);
            canvas.drawRoundRect(progressRect, r, r, progressTrackPaint);
            if (progress > 0.005f) {
                canvas.save();
                canvas.clipRect(0, 0, w * progress, h);
                canvas.drawRoundRect(progressRect, r, r, progressPaint);
                canvas.restore();
            }
        }
    }

    private void applyMiniStyleLayout() {
        int hDp = targetHeightDp();
        int targetH = dp(hDp);
        boolean compact = PlayerStyle.miniCompact();
        if (card.getLayoutParams() != null && card.getLayoutParams().height != targetH) {
            card.getLayoutParams().height = targetH;
            card.requestLayout();
        }
        if (composeMiniPillBackdrop != null) {
            View pv = composeMiniPillBackdrop.getView();
            if (pv.getLayoutParams() != null && pv.getLayoutParams().height != targetH) {
                pv.getLayoutParams().height = targetH;
                pv.requestLayout();
            }
            composeMiniPillBackdrop.setHeightDp(hDp);
            composeMiniPillBackdrop.setAlignEnd(AppearanceConfig.fabAlignment() == AppearanceConfig.FAB_ALIGN_LEFT);
            composeMiniPillBackdrop.setCornerRadiusDp(cardPillRadiusDp());
        }
        if (composeMiniButtons != null) {
            View cbv = composeMiniButtons.getView();
            if (cbv.getLayoutParams() != null && cbv.getLayoutParams().height != targetH) {
                cbv.getLayoutParams().height = targetH;
                cbv.requestLayout();
            }
        }
        int coverMode = PlayerStyle.miniCover();
        int coverDp = compact ? 34 : 40;
        if (coverMode == PlayerStyle.MINI_COVER_HIDDEN) {
            cover.setVisibility(GONE);
        } else {
            cover.setVisibility(VISIBLE);
            if (cover.getLayoutParams() != null && (cover.getLayoutParams().width != dp(coverDp) || cover.getLayoutParams().height != dp(coverDp))) {
                cover.getLayoutParams().width = dp(coverDp);
                cover.getLayoutParams().height = dp(coverDp);
                cover.requestLayout();
            }
            cover.setRadius(dp(coverMode == PlayerStyle.MINI_COVER_ROUND ? coverDp / 2 : 10));
        }
        artistView.setVisibility(PlayerStyle.miniArtist() ? VISIBLE : GONE);
        playButton.setShowRing(PlayerStyle.miniProgress() == PlayerStyle.MINI_PROGRESS_RING);
        card.setPadding(dp(compact ? 8 : 10), 0, dp(compact ? 6 : 8), 0);
        card.invalidateOutline();
        card.invalidate();
    }

    private void ensureComposeViews() {
        if (preview || Build.VERSION.SDK_INT < 34 || !isComposeGlassActive()) {
            return;
        }
        boolean fabLeft = AppearanceConfig.fabAlignment() == AppearanceConfig.FAB_ALIGN_LEFT;
        if (composeMiniPillBackdrop == null) {
            try {
                composeMiniPillBackdrop = MaterialGlassMediaControlsHost.createMiniPillBackdrop(
                        this,
                        glassBackdropRoot,
                        currentMiniGlassPalette(),
                        targetHeightDp(),
                        fabLeft
                );
            } catch (Throwable ignore) {
                composeMiniPillBackdrop = null;
            }
            if (composeMiniPillBackdrop != null) {
                View pv = composeMiniPillBackdrop.getView();
                pv.setElevation(0f);
                pv.setOutlineProvider(null);
                addView(pv, 0, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, targetHeightDp(), Gravity.BOTTOM, 12, 0, 12, 12));
                bringChildToFront(card);
                composeMiniPillBackdrop.setHeightDp(targetHeightDp());
                composeMiniPillBackdrop.setAlignEnd(fabLeft);
                composeMiniPillBackdrop.setCornerRadiusDp(cardPillRadiusDp());
                composeMiniPillBackdrop.setMorphProgress(speedDialMorphProgress);
                composeMiniPillBackdrop.setGlassSource(glassSource);
                composeMiniPillBackdrop.setGlassSourceRoot(glassSourceRoot);
            }
        }
        if (composeMiniButtons == null) {
            try {
                composeMiniButtons = MaterialGlassMediaControlsHost.createMiniButtons(
                        card,
                        glassBackdropRoot,
                        () -> {
                            MediaController mc = MediaController.getInstance();
                            MessageObject mo = mc.getPlayingMessageObject();
                            if (mo == null || mc.isDownloadingCurrentMessage()) {
                                return;
                            }
                            if (mc.isMessagePaused()) {
                                mc.playMessage(mo);
                            } else {
                                mc.pauseMessage(mo);
                            }
                        },
                        () -> MediaController.getInstance().playNextMessage(),
                        () -> MediaController.getInstance().cleanupPlayer(true, true),
                        () -> MediaController.getInstance().playPreviousMessage(),
                        currentMiniGlassPalette()
                );
            } catch (Throwable ignore) {
                composeMiniButtons = null;
            }
            if (composeMiniButtons != null) {
                View composeView = composeMiniButtons.getView();
                composeView.setElevation(0f);
                composeView.setOutlineProvider(null);
                card.addView(composeView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, targetHeightDp(), Gravity.CENTER_VERTICAL));
                composeMiniButtons.setGlassSource(glassSource);
                composeMiniButtons.setGlassSourceRoot(glassSourceRoot);
            }
        }
    }

    private void updatePlayButtonComposeAnchor(boolean useComposeBackdrop) {
        if (playButton == null || !(playButton.getLayoutParams() instanceof LinearLayout.LayoutParams)) {
            return;
        }
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) playButton.getLayoutParams();
        int desiredLeftMargin = useComposeBackdrop ? -dp(48) : 0;
        if (lp.leftMargin != desiredLeftMargin) {
            lp.leftMargin = desiredLeftMargin;
            playButton.setLayoutParams(lp);
        }
    }

    private void syncComposeMiniGlass() {
        if (isComposeGlassActive()) {
            ensureComposeViews();
        }
        boolean fabLeft = AppearanceConfig.fabAlignment() == AppearanceConfig.FAB_ALIGN_LEFT;
        boolean useComposeBackdrop = !preview && isComposeGlassActive() && composeMiniPillBackdrop != null && composeMiniButtons != null;
        boolean useCompose = useComposeBackdrop && speedDialMorphProgress < 0.2f;
        PlayerGlassPalette miniPalette = currentMiniGlassPalette();
        if (composeMiniPillBackdrop != null) {
            composeMiniPillBackdrop.getView().setVisibility(useComposeBackdrop ? VISIBLE : GONE);
            composeMiniPillBackdrop.setHeightDp(targetHeightDp());
            composeMiniPillBackdrop.setAlignEnd(fabLeft);
            composeMiniPillBackdrop.setCornerRadiusDp(cardPillRadiusDp());
            composeMiniPillBackdrop.setMorphProgress(speedDialMorphProgress);
            composeMiniPillBackdrop.setBackdropRoot(glassBackdropRoot);
            composeMiniPillBackdrop.setGlassSource(glassSource);
            composeMiniPillBackdrop.setGlassSourceRoot(glassSourceRoot);
            composeMiniPillBackdrop.setPalette(miniPalette);
        }
        if (composeMiniButtons != null) {
            View cbv = composeMiniButtons.getView();
            if (!useComposeBackdrop) {
                cbv.setVisibility(GONE);
            } else if (useCompose) {
                cbv.setVisibility(VISIBLE);
                cbv.setAlpha(1f);
                cbv.setScaleX(1f);
                cbv.setScaleY(1f);
                cbv.setEnabled(true);
            } else {
                float contentAlpha = Math.max(0f, 1f - speedDialMorphProgress * 2.2f);
                cbv.setVisibility(contentAlpha > 0.01f ? VISIBLE : INVISIBLE);
                cbv.setEnabled(false);
            }
            int accentArgb = PlayerStyle.miniThemeColors() ? 0 : (colors != null ? colors.primary : 0);
            composeMiniButtons.setBackdropRoot(glassBackdropRoot);
            composeMiniButtons.setGlassSource(glassSource);
            composeMiniButtons.setGlassSourceRoot(glassSourceRoot);
            composeMiniButtons.setPalette(miniPalette);
            composeMiniButtons.updateConfig(
                    PlayerStyle.miniPrevious(),
                    PlayerStyle.miniNext(),
                    PlayerStyle.miniClose(),
                    PlayerStyle.miniProgress() == PlayerStyle.MINI_PROGRESS_RING,
                    AppearanceConfig.playerMiniWavy(),
                    PlayerStyle.miniCompact(),
                    accentArgb
            );
            composeMiniButtons.updatePlaying(!MediaController.getInstance().isMessagePaused());
            if (current != null) {
                composeMiniButtons.updateProgress(current.audioProgress);
            }
        }
        updatePlayButtonComposeAnchor(useComposeBackdrop);
        boolean showPrev = PlayerStyle.miniPrevious();
        boolean showNext = PlayerStyle.miniNext();
        boolean showClose = PlayerStyle.miniClose();
        prevButton.setVisibility(!useComposeBackdrop && showPrev ? VISIBLE : GONE);
        nextButton.setVisibility(!useComposeBackdrop && showNext ? VISIBLE : GONE);
        closeButton.setVisibility(!useComposeBackdrop && showClose ? VISIBLE : GONE);
        if (useCompose) {
            // Keep playButton laid out (INVISIBLE, never GONE) so morphing into the compact orb
            // reads its real left/width without clipping or jumping mid-animation.
            playButton.setVisibility(INVISIBLE);
            playButton.setAlpha(0f);
            playButton.setEnabled(false);
            playButton.setTranslationZ(0f);
        } else if (!useComposeBackdrop) {
            playButton.setVisibility(VISIBLE);
            playButton.setAlpha(1f);
            playButton.setEnabled(true);
            playButton.setTranslationZ(0f);
        }
    }

    public boolean canTransition() {
        return isAttachedToWindow() && getVisibility() == VISIBLE && shown && showProgress >= 1f && hostFactor >= 0.99f && card.getWidth() > 0;
    }

    public void getCardRect(RectF out) {
        locate(card, out);
    }

    public void getCoverRect(RectF out) {
        locate(cover, out);
    }

    private static void locate(View view, RectF out) {
        int[] loc = new int[2];
        view.getLocationOnScreen(loc);
        out.set(loc[0], loc[1], loc[0] + view.getWidth(), loc[1] + view.getHeight());
    }

    public float getCardRadius() {
        return cardPillRadiusPx();
    }

    public float getCoverRadius() {
        return dp(PlayerStyle.miniCover() == PlayerStyle.MINI_COVER_ROUND ? (PlayerStyle.miniCompact() ? 17 : 20) : 10);
    }

    public int getCardColor() {
        return colors.primaryContainer;
    }

    public Bitmap getCoverBitmap() {
        return cover.getImageReceiver().getBitmap();
    }

    public int getCoverShapeId() {
        return cover != null ? cover.getShapeId() : -1;
    }

    public Bitmap captureCard() {
        int w = card.getWidth();
        int h = card.getHeight();
        if (w <= 0 || h <= 0) {
            return null;
        }
        int visibility = cover.getVisibility();
        try {
            Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            cover.setVisibility(INVISIBLE);
            card.setPressed(false);
            card.jumpDrawablesToCurrentState();
            card.draw(canvas);
            return bitmap;
        } catch (Throwable e) {
            return null;
        } finally {
            cover.setVisibility(visibility);
        }
    }

    public void setTransitionHidden(boolean hidden) {
        card.setAlpha(hidden ? 0f : 1f);
        if (composeMiniPillBackdrop != null) {
            composeMiniPillBackdrop.getView().setAlpha(hidden ? 0f : 1f);
        }
    }

    public void setOffsetListener(Runnable listener) {
        offsetListener = listener;
    }

    public void setBottomOnly(boolean value) {
        if (bottomOnly == value) {
            return;
        }
        bottomOnly = value;
        applyTransform();
        notifyOffset();
    }

    public static PlayerMiniView findTransitionSource(Activity activity) {
        for (int i = instances.size() - 1; i >= 0; i--) {
            PlayerMiniView view = instances.get(i).get();
            if (view != null && view.fragment != null && view.fragment.getParentActivity() == activity && view.canTransition()) {
                return view;
            }
        }
        return null;
    }

    public static PlayerMiniView preview(Context context) {
        return new PlayerMiniView(context, null, null, true);
    }

    public static void styleChanged() {
        for (java.lang.ref.WeakReference<PlayerMiniView> ref : instances) {
            PlayerMiniView v = ref.get();
            if (v == null) {
                instances.remove(ref);
            } else {
                v.applyStyle(false);
                v.notifyOffset();
            }
        }
    }

    public void applyStyle(boolean animated) {
        checkThemeColors();
        applyMiniStyleLayout();
        syncComposeMiniGlass();
        if (speedDialMorphProgress > 0f) {
            applySpeedDialMorph(speedDialMorphProgress);
        }
        if (colors != null) {
            applyColors(colors);
        } else {
            invalidateGlass();
        }
        cover.setShapeId(PlayerArt.getOrCycleMiniShape(current), animated);
        playButton.invalidate();
    }

    public void setTopState(float anchor, float zone, float shift, float visibility) {
    }

    public float getVisibleOffset(boolean chats) {
        return getVisibleOffset();
    }

    public int getTargetOffset(boolean chats) {
        return getTargetOffset();
    }

    public int getTargetTopOffset(boolean chats) {
        return 0;
    }

    public float getVisibleOffset() {
        return (dp(targetHeightDp()) + dp(8)) * showProgress * hostFactor;
    }

    public int getTargetOffset() {
        return shown && hostFactor > 0.5f ? dp(targetHeightDp()) + dp(8) : 0;
    }

    public void setHostPosition(float translation, float factor) {
        baseTranslation = translation;
        float old = hostFactor;
        hostFactor = factor;
        applyTransform();
        if (old != factor) {
            notifyOffset();
        }
    }

    private void applyTransform() {
        float p = showProgress * hostFactor;
        setTranslationY(baseTranslation + dp(24) * (1f - p));
        setAlpha(p);
        setVisibility(p > 0f ? VISIBLE : GONE);
    }

    private void notifyOffset() {
        if (offsetListener != null) {
            offsetListener.run();
        }
    }

    private float speedDialMorphProgress;
    private ValueAnimator speedDialMorphAnimator;

    public float getSpeedDialMorphProgress() {
        return speedDialMorphProgress;
    }

    public void setSpeedDialMorphProgress(float progress) {
        progress = Math.max(0f, Math.min(1f, progress));
        if (Math.abs(speedDialMorphProgress - progress) < 0.001f) {
            return;
        }
        speedDialMorphProgress = progress;
        applySpeedDialMorph(progress);
    }

    public void setSpeedDialOpen(boolean open, boolean animated) {
        if (speedDialMorphAnimator != null) {
            speedDialMorphAnimator.cancel();
            speedDialMorphAnimator = null;
        }
        final float target = open ? 1f : 0f;
        if (!animated || !isAttachedToWindow()) {
            setSpeedDialMorphProgress(target);
            return;
        }
        speedDialMorphAnimator = ValueAnimator.ofFloat(speedDialMorphProgress, target);
        speedDialMorphAnimator.setDuration(open ? 300 : 240);
        speedDialMorphAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        speedDialMorphAnimator.addUpdateListener(a -> setSpeedDialMorphProgress((Float) a.getAnimatedValue()));
        speedDialMorphAnimator.start();
    }

    public static void notifySpeedDialMorph(boolean open, boolean animated) {
        for (java.lang.ref.WeakReference<PlayerMiniView> ref : instances) {
            PlayerMiniView v = ref.get();
            if (v != null) {
                v.setSpeedDialOpen(open, animated);
            }
        }
    }

    private void applySpeedDialMorph(float progress) {
        if (card == null) {
            return;
        }
        final boolean fabLeft = AppearanceConfig.fabAlignment() == AppearanceConfig.FAB_ALIGN_LEFT;
        final int cardW = card.getWidth();
        final int compactSize = card.getHeight() > 0 ? card.getHeight() : dp(targetHeightDp());
        final float baseRadius = cardPillRadiusPx();
        final float contentAlpha = Math.max(0f, 1f - progress * 2.2f);
        final float contentScale = 1f - progress * 0.25f;
        final boolean composeGlass = !preview && isComposeGlassActive() && composeMiniPillBackdrop != null && composeMiniButtons != null;

        if (cover != null) {
            cover.setAlpha(contentAlpha);
            cover.setScaleX(contentScale);
            cover.setScaleY(contentScale);
        }
        if (texts != null) {
            texts.setAlpha(contentAlpha);
            texts.setTranslationX((fabLeft ? dp(12) : -dp(12)) * progress);
        }
        if (prevButton != null) {
            prevButton.setAlpha(contentAlpha);
            prevButton.setScaleX(contentScale);
            prevButton.setScaleY(contentScale);
            prevButton.setEnabled(progress < 0.2f);
        }
        if (nextButton != null) {
            nextButton.setAlpha(contentAlpha);
            nextButton.setScaleX(contentScale);
            nextButton.setScaleY(contentScale);
            nextButton.setEnabled(progress < 0.2f);
        }
        if (closeButton != null) {
            closeButton.setAlpha(contentAlpha);
            closeButton.setScaleX(contentScale);
            closeButton.setScaleY(contentScale);
            closeButton.setEnabled(progress < 0.2f);
        }
        if (composeMiniButtons != null) {
            View cbv = composeMiniButtons.getView();
            cbv.setAlpha(contentAlpha);
            cbv.setScaleX(contentScale);
            cbv.setScaleY(contentScale);
            cbv.setEnabled(composeGlass && progress < 0.2f);
            if (composeGlass) {
                // Keep Compose buttons INVISIBLE (never GONE) during morph so playButton stays anchored.
                cbv.setVisibility(contentAlpha > 0.01f ? VISIBLE : INVISIBLE);
            } else {
                cbv.setVisibility(GONE);
            }
        }

        if (playButton != null) {
            updatePlayButtonComposeAnchor(composeGlass);
            if (composeGlass) {
                float playAlpha = Math.max(0f, Math.min(1f, (progress - 0.1f) / 0.35f));
                playButton.setVisibility(progress > 0.1f ? VISIBLE : INVISIBLE);
                playButton.setAlpha(playAlpha);
                playButton.setEnabled(progress >= 0.2f);
                playButton.setTranslationZ(progress > 0.1f ? dp(1) : 0f);
            } else {
                playButton.setVisibility(VISIBLE);
                playButton.setAlpha(1f);
                playButton.setEnabled(true);
                playButton.setTranslationZ(0f);
            }
            if (progress <= 0.001f) {
                playButton.setTranslationX(0f);
            } else {
                int effectiveW = cardW > 0 ? cardW : card.getMeasuredWidth();
                float playCenterX = playButton.getWidth() > 0
                        ? playButton.getLeft() + playButton.getWidth() / 2f
                        : (effectiveW - card.getPaddingRight() - dp(24));
                if (playCenterX > 0f && effectiveW > 0) {
                    float targetCenterX = fabLeft ? (effectiveW - compactSize / 2f) : (compactSize / 2f);
                    playButton.setTranslationX((targetCenterX - playCenterX) * progress);
                } else {
                    card.post(() -> {
                        if (speedDialMorphProgress > 0.001f && playButton != null) {
                            applySpeedDialMorph(speedDialMorphProgress);
                        }
                    });
                }
            }
        }

        float morphedRadius = baseRadius + (compactSize / 2f - baseRadius) * progress;
        cardBg.setCornerRadius(morphedRadius);
        if (cardGlassDrawable != null && isNativeGlassActive() && !composeGlass) {
            cardGlassDrawable.setRadius(morphedRadius);
        }
        card.setContentDescription(progress >= 0.8f && playButton != null
                ? playButton.getContentDescription()
                : getString(R.string.OEPlayerOpen));

        if (composeMiniPillBackdrop != null) {
            View pv = composeMiniPillBackdrop.getView();
            pv.setVisibility(composeGlass ? VISIBLE : GONE);
            pv.setTranslationX(0f);
            composeMiniPillBackdrop.setHeightDp(targetHeightDp());
            composeMiniPillBackdrop.setAlignEnd(fabLeft);
            composeMiniPillBackdrop.setCornerRadiusDp(cardPillRadiusDp());
            composeMiniPillBackdrop.setMorphProgress(progress);
            composeMiniPillBackdrop.invalidateBackdrop();
            if (card.getParent() == this) {
                bringChildToFront(card);
            }
        }
        card.invalidateOutline();
        card.invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (preview) {
            update(false);
            return;
        }
        instances.addIfAbsent(new java.lang.ref.WeakReference<>(this));
        LiquidGlassConfig.addListener(glassConfigListener);
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            NotificationCenter nc = NotificationCenter.getInstance(a);
            nc.addObserver(this, NotificationCenter.messagePlayingDidStart);
            nc.addObserver(this, NotificationCenter.messagePlayingDidReset);
            nc.addObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
            nc.addObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
            nc.addObserver(this, NotificationCenter.fileLoaded);
            nc.addObserver(this, NotificationCenter.audioInfoLoaded);
        }
        update(false);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (preview) {
            return;
        }
        LiquidGlassConfig.removeListener(glassConfigListener);
        for (java.lang.ref.WeakReference<PlayerMiniView> ref : instances) {
            PlayerMiniView v = ref.get();
            if (v == null || v == this) {
                instances.remove(ref);
            }
        }
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            NotificationCenter nc = NotificationCenter.getInstance(a);
            nc.removeObserver(this, NotificationCenter.messagePlayingDidStart);
            nc.removeObserver(this, NotificationCenter.messagePlayingDidReset);
            nc.removeObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
            nc.removeObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
            nc.removeObserver(this, NotificationCenter.fileLoaded);
            nc.removeObserver(this, NotificationCenter.audioInfoLoaded);
        }
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.messagePlayingProgressDidChanged) {
            playButton.progressChanged();
            if (composeMiniButtons != null && current != null) {
                composeMiniButtons.updateProgress(current.audioProgress);
            }
            int progressMode = PlayerStyle.miniProgress();
            if (progressMode == PlayerStyle.MINI_PROGRESS_LINE || progressMode == PlayerStyle.MINI_PROGRESS_BORDER) {
                card.invalidate();
            }
        } else if (id == NotificationCenter.audioInfoLoaded) {
            MessageObject mo = current;
            if (mo != null && PlayerArt.isPlaying(mo)) {
                if (args != null && args.length > 0 && args[0] instanceof MessageObject
                        && !TextUtils.equals(PlayerArt.key((MessageObject) args[0]), currentKey)) {
                    return;
                }
                cover.setMessage(mo);
                refreshCoverColors(mo);
            }
        } else if (id == NotificationCenter.fileLoaded) {
            MessageObject mo = current;
            if (mo != null && mo.getDocument() != null && TextUtils.equals((String) args[0], FileLoader.getAttachFileName(mo.getDocument()))) {
                cover.setMessage(mo);
                refreshCoverColors(mo);
            }
        } else {
            update(true);
        }
    }

    private void refreshCoverColors(MessageObject mo) {
        if (PlayerStyle.miniThemeColors() || mo == null) {
            return;
        }
        Integer artSeed = PlayerArt.cachedSeed(mo);
        if (artSeed != null && artSeed != seed) {
            seed = artSeed;
            applyColors(PlayerColors.fromSeed(seed, dark));
        }
    }

    private void checkThemeColors() {
        boolean themeDark = PlayerColors.isDark(resourcesProvider);
        int themeSeed = (!PlayerStyle.miniThemeColors() && current != null && PlayerArt.cachedSeed(current) != null)
                ? PlayerArt.cachedSeed(current)
                : PlayerColors.fallbackSeed(resourcesProvider);
        if (themeDark != dark || themeSeed != seed) {
            dark = themeDark;
            seed = themeSeed;
            applyColors(PlayerColors.fromSeed(seed, dark));
        }
    }

    public void update(boolean animated) {
        checkThemeColors();
        MessageObject mo = MediaController.getInstance().getPlayingMessageObject();
        if (preview) {
            if (mo != null && mo.isMusic() && mo.getId() != 0) {
                bind(mo, animated);
            } else {
                current = null;
                currentKey = null;
                titleView.setText(getString(R.string.OEPlayerPreviewTitle));
                artistView.setText(getString(R.string.OEPlayerPreviewArtist));
                cover.setShapeId(PlayerArt.getOrCycleMiniShape(null), animated);
                cover.setMessage(null);
            }
            playButton.setPlaying(mo == null || !MediaController.getInstance().isMessagePaused(), animated);
            return;
        }
        boolean want = Md3Player.miniEnabled() && mo != null && mo.isMusic() && mo.getId() != 0;
        if (want) {
            bind(mo, animated && shown);
        }
        playButton.setPlaying(want && !MediaController.getInstance().isMessagePaused(), animated);
        setShown(want, animated);
        if (speedDialMorphProgress > 0f) {
            applySpeedDialMorph(speedDialMorphProgress);
        }
    }

    private void bind(MessageObject mo, boolean animated) {
        String key = PlayerArt.key(mo);
        boolean changed = !TextUtils.equals(key, currentKey);
        current = mo;
        currentKey = key;
        titleView.setText(mo.getMusicTitle());
        artistView.setText(mo.getMusicAuthor());
        cover.setShapeId(PlayerArt.getOrCycleMiniShape(mo), animated && changed);
        cover.setMessage(mo);
        playButton.setMessage(mo);
        playButton.setContentDescription(getString(MediaController.getInstance().isMessagePaused() ? R.string.AccActionPlay : R.string.AccActionPause));
        if (!PlayerStyle.miniThemeColors()) {
            refreshCoverColors(mo);
        }
        syncComposeMiniGlass();
    }

    private void setShown(boolean value, boolean animated) {
        if (shown == value && (showAnimator != null || showProgress == (value ? 1f : 0f))) {
            return;
        }
        shown = value;
        if (showAnimator != null) {
            showAnimator.cancel();
            showAnimator = null;
        }
        float target = value ? 1f : 0f;
        if (!animated || !isAttachedToWindow()) {
            showProgress = target;
            applyTransform();
            notifyOffset();
            return;
        }
        showAnimator = ValueAnimator.ofFloat(showProgress, target);
        showAnimator.addUpdateListener(a -> {
            showProgress = (float) a.getAnimatedValue();
            applyTransform();
            notifyOffset();
        });
        showAnimator.setDuration(value ? 450 : 300);
        showAnimator.setInterpolator(value ? new CubicBezierInterpolator(0.05, 0.7, 0.1, 1) : new CubicBezierInterpolator(0.3, 0, 0.8, 0.15));
        showAnimator.start();
    }

    private void applyColors(PlayerColors c) {
        if (c == null) {
            return;
        }
        colors = c;
        boolean composeActive = !preview && isComposeGlassActive() && composeMiniPillBackdrop != null && composeMiniButtons != null;
        boolean nativeActive = !preview && isNativeGlassActive() && cardGlassDrawable != null && !composeActive;
        boolean glass = composeActive || nativeActive;
        boolean fabLeft = AppearanceConfig.fabAlignment() == AppearanceConfig.FAB_ALIGN_LEFT;
        PlayerGlassPalette miniPalette = currentMiniGlassPalette();
        int hDp = targetHeightDp();
        int targetHeight = dp(hDp);
        if (card.getLayoutParams() != null && card.getLayoutParams().height != targetHeight) {
            card.getLayoutParams().height = targetHeight;
            card.requestLayout();
        }
        if (composeMiniPillBackdrop != null) {
            View pv = composeMiniPillBackdrop.getView();
            if (pv.getLayoutParams() != null && pv.getLayoutParams().height != targetHeight) {
                pv.getLayoutParams().height = targetHeight;
                pv.requestLayout();
            }
            composeMiniPillBackdrop.setHeightDp(hDp);
            composeMiniPillBackdrop.setAlignEnd(fabLeft);
            composeMiniPillBackdrop.setCornerRadiusDp(cardPillRadiusDp());
        }
        if (composeMiniButtons != null) {
            View cbv = composeMiniButtons.getView();
            if (cbv.getLayoutParams() != null && cbv.getLayoutParams().height != targetHeight) {
                cbv.getLayoutParams().height = targetHeight;
                cbv.requestLayout();
            }
        }
        float cornerRadius = cardPillRadiusPx();
        cardBg.setCornerRadius(cornerRadius);
        if (composeActive) {
            cardBg.setStroke(0, 0);
            cardBg.setColor(0);
            card.setBackground(null);
            card.setClipToOutline(true);
            card.setElevation(0f);
            card.invalidateOutline();
            card.invalidate();
            composeMiniPillBackdrop.setPalette(miniPalette);
            composeMiniPillBackdrop.invalidateBackdrop();
        } else if (nativeActive) {
            cardGlassDrawable.setRadius(cornerRadius);
            cardGlassDrawable.setShadowAlpha(0f);
            cardGlassDrawable.setLiquidGlassEffectAllowed(true);
            cardGlassDrawable.updateColors();
            cardGlassDrawable.invalidateDisplayList();
            card.setBackground(cardGlassDrawable);
            card.setClipToOutline(true);
            card.setElevation(0f);
            card.invalidateOutline();
            card.invalidate();
        } else {
            cardBg.setStroke(0, 0);
            cardBg.setColor(c.primaryContainer);
            card.setBackground(cardBg);
            card.setClipToOutline(true);
            card.setElevation(dp(3));
            card.invalidateOutline();
            card.invalidate();
        }
        if (Build.VERSION.SDK_INT >= 28) {
            int shadowColor = glass ? 0x00000000 : 0x22000000;
            card.setOutlineSpotShadowColor(shadowColor);
            card.setOutlineAmbientShadowColor(shadowColor);
        }
        int fg;
        if (nativeActive && PlayerStyle.miniThemeColors()) {
            fg = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider);
        } else {
            fg = c.onPrimaryContainer;
        }
        int subFg = glass ? ColorUtils.setAlphaComponent(fg, 0xB3) : c.onPrimaryContainer;
        int accent = PlayerStyle.miniThemeColors() ? fg : c.primary;
        cover.setColors(c.secondaryContainer, c.onSecondaryContainer);
        titleView.setTextColor(fg);
        artistView.setTextColor(subFg);
        prevIcon.setColor(fg);
        nextIcon.setColor(fg);
        closeIcon.setColor(fg);
        progressPaint.setColor(accent);
        progressTrackPaint.setColor(ColorUtils.setAlphaComponent(fg, 44));
        int ripple = ColorUtils.setAlphaComponent(fg, 0x1f);
        prevButton.setBackground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_CIRCLE_20DP));
        nextButton.setBackground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_CIRCLE_20DP));
        closeButton.setBackground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_CIRCLE_20DP));
        playButton.setBackground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_CIRCLE_20DP));
        playButton.setColors(accent, ColorUtils.setAlphaComponent(fg, 46), fg);
        card.setForeground(Theme.createSelectorDrawable(ripple, Theme.RIPPLE_MASK_ALL));
        if (composeMiniButtons != null) {
            int accentArgb = PlayerStyle.miniThemeColors() ? 0 : c.primary;
            composeMiniButtons.setPalette(miniPalette);
            composeMiniButtons.updateConfig(
                    PlayerStyle.miniPrevious(),
                    PlayerStyle.miniNext(),
                    PlayerStyle.miniClose(),
                    PlayerStyle.miniProgress() == PlayerStyle.MINI_PROGRESS_RING,
                    AppearanceConfig.playerMiniWavy(),
                    PlayerStyle.miniCompact(),
                    accentArgb
            );
            composeMiniButtons.invalidateBackdrop();
        }
    }
}

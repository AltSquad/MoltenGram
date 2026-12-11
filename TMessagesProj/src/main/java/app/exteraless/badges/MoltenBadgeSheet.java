package app.exteraless.badges;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.HapticFeedbackConstants;
import android.view.TextureView;
import android.view.ViewTreeObserver;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.SimpleTextView;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BottomSheetWithRecyclerListView;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.LinkSpanDrawable;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.TypefaceSpan;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Locale;

/**
 * Interactive 3D badge preview sheet for MoltenGram / AltSquad contributors and official resources.
 */
public final class MoltenBadgeSheet extends BottomSheetWithRecyclerListView {

    private static final String BADGE_BOT_USERNAME = "Altbadgebot";
    private static final int BOTTOM_FADE = 16;

    private static final long FLY_DURATION_MS = 820L;
    private static final long LANDING_DURATION_MS = 650L;

    private final BaseFragment parentFragment;
    private final MoltenBadge3DView badge3DView;
    private final View headerSpacer;
    private final ArrayList<View> views = new ArrayList<>();
    private final WeakReference<SimpleTextView> hiddenAnchorBadgeRef;
    private final float anchorScreenX;
    private final float anchorScreenY;
    private final int[] spacerLoc = new int[2];
    private final int[] containerLoc = new int[2];
    private UniversalAdapter adapter;
    private CharSequence sheetTitle;
    private boolean touched;
    private boolean flyAnimating = true;
    private boolean flyStarted = false;
    private boolean landingStarted = false;
    private float flyProgress = 0f;
    private ValueAnimator flyAnimator;
    private ViewTreeObserver.OnPreDrawListener preDrawListener;

    public static void show(
            @Nullable BaseFragment fragment,
            long rawEntityId,
            @Nullable String entityName,
            boolean isChat,
            long documentId,
            @Nullable Theme.ResourcesProvider resourcesProvider,
            int account
    ) {
        show(fragment, rawEntityId, entityName, isChat, documentId, resourcesProvider, account, null);
    }

    public static void show(
            @Nullable BaseFragment fragment,
            long rawEntityId,
            @Nullable String entityName,
            boolean isChat,
            long documentId,
            @Nullable Theme.ResourcesProvider resourcesProvider,
            int account,
            @Nullable View anchorView
    ) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        float ax = Float.NaN;
        float ay = Float.NaN;
        if (anchorView != null && anchorView.isAttachedToWindow()) {
            int[] loc = new int[2];
            anchorView.getLocationOnScreen(loc);
            if (anchorView instanceof SimpleTextView) {
                SimpleTextView stv = (SimpleTextView) anchorView;
                if (stv.rightDrawable2X > 0 || stv.rightDrawable2Y > 0) {
                    ax = loc[0] + stv.rightDrawable2X * anchorView.getScaleX();
                    ay = loc[1] + stv.rightDrawable2Y * anchorView.getScaleY();
                }
            }
            if (Float.isNaN(ax)) {
                ax = loc[0] + anchorView.getWidth() * anchorView.getScaleX() * 0.5f;
                ay = loc[1] + anchorView.getHeight() * anchorView.getScaleY() * 0.5f;
            }
        }
        MoltenBadgesController.BadgeInfo info = MoltenBadgesController.getBadge(rawEntityId);
        SimpleTextView anchorStv = anchorView instanceof SimpleTextView ? (SimpleTextView) anchorView : null;
        if (anchorStv != null) {
            anchorStv.setRightDrawable2Hidden(true);
        }
        MoltenBadgeSheet sheet = new MoltenBadgeSheet(
                fragment,
                info,
                entityName,
                isChat,
                account >= 0 ? account : UserConfig.selectedAccount,
                resourcesProvider != null ? resourcesProvider : fragment.getResourceProvider(),
                anchorStv,
                ax,
                ay
        );
        fragment.showDialog(sheet);
    }

    private MoltenBadgeSheet(
            @NonNull BaseFragment fragment,
            @Nullable MoltenBadgesController.BadgeInfo info,
            @Nullable String entityName,
            boolean isChat,
            int account,
            @Nullable Theme.ResourcesProvider resourcesProvider,
            @Nullable SimpleTextView anchorStv,
            float anchorScreenX,
            float anchorScreenY
    ) {
        super(fragment.getParentActivity(), fragment, false, false, false, true, ActionBarType.FADING, resourcesProvider);
        this.parentFragment = fragment;
        this.currentAccount = account;
        this.hiddenAnchorBadgeRef = anchorStv != null ? new WeakReference<>(anchorStv) : null;
        this.anchorScreenX = anchorScreenX;
        this.anchorScreenY = anchorScreenY;

        final Context context = fragment.getParentActivity();
        occupyNavigationBar = true;
        setApplyBottomPadding(false);
        topPadding = 0.2f;
        fixNavigationBar(getThemedColor(Theme.key_dialogBackground));

        recyclerListView.setClipToPadding(false);
        recyclerListView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        recyclerListView.setPadding(backgroundPaddingLeft, 0, backgroundPaddingLeft, 0);
        recyclerListView.addOnItemTouchListener(new RecyclerView.SimpleOnItemTouchListener() {
            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    touched = true;
                }
                return false;
            }
        });
        recyclerListView.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            if (!touched && recyclerListView.canScrollVertically(-1)) {
                layoutManager.scrollToPositionWithOffset(0, 0);
            }
        });

        // Reserve space in RecyclerView; the 3D badge itself lives in the fullscreen
        // BottomSheet container so it can fly seamlessly out of the profile badge icon
        // above the rising sheet without clipping or recreating the GL TextureView.
        FrameLayout header = new FrameLayout(context);
        header.setClipChildren(false);
        headerSpacer = new View(context);
        header.addView(headerSpacer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 190, Gravity.TOP, 0, 10, 0, 0));

        badge3DView = new MoltenBadge3DView(context, resourcesProvider);
        badge3DView.setExternalEnterAnimation(true);
        if (info != null && info.number > 0) {
            badge3DView.setEngravingText("#" + info.number);
        } else {
            badge3DView.setEngravingText("ALTSQUAD");
        }
        container.setClipChildren(false);
        container.setClipToPadding(false);
        container.addView(badge3DView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 190, Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        preDrawListener = () -> {
            syncBadge3DPosition();
            if (!flyStarted && badge3DView.getWidth() > 0 && headerSpacer.isAttachedToWindow()) {
                flyStarted = true;
                startFlyInAnimation();
            }
            return true;
        };
        container.getViewTreeObserver().addOnPreDrawListener(preDrawListener);

        final int accentColor = getThemedColor(Theme.key_featuredStickers_addButton);
        final int textColor = getThemedColor(Theme.key_windowBackgroundWhiteBlackText);

        final String safeName = TextUtils.isEmpty(entityName)
                ? (isChat ? "Ресурс" : "Пользователь")
                : entityName.trim();
        sheetTitle = buildTitleSpannable(safeName, info, isChat, accentColor, textColor);
        updateTitle();

        views.clear();
        views.add(header);
        views.add(createNumberPill(context, buildPillLabel(info)));

        // Title
        TextView titleView = new TextView(context);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setTextColor(textColor);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        titleView.setText(Emoji.replaceEmoji(sheetTitle, titleView.getPaint().getFontMetricsInt(), false));
        titleView.setGravity(Gravity.CENTER_HORIZONTAL);
        titleView.setPadding(dp(22), 0, dp(22), 0);
        views.add(titleView);

        // Subtitle
        TextView subtitleView = new TextView(context);
        subtitleView.setText("Поддержавшие получают:");
        subtitleView.setTypeface(AndroidUtilities.regular());
        subtitleView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteGrayText));
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        subtitleView.setGravity(Gravity.CENTER_HORIZONTAL);
        subtitleView.setPadding(dp(22), dp(6), dp(22), dp(14));
        views.add(subtitleView);

        // Perks
        views.add(new FeatureCell(
                context,
                R.drawable.menu_feature_reactions,
                "Номерной значок",
                "Значок с вашим номером рядом с именем, его видят все в MoltenGram. Значок бесплатный — его можно заслужить за нематериальную помощь в разработке и развитии AltSquad.",
                resourcesProvider
        ));
        views.add(new FeatureCell(
                context,
                R.drawable.msg_reactions2,
                "Респект и уважение",
                "Наш клиент не донатная помойка — все фишки бесплатно. Значок просто показывает ваш вклад в развитие проекта.",
                resourcesProvider
        ));

        // How to get
        views.add(createSectionHeader(context, "Как получить"));
        views.add(new FeatureCell(
                context,
                R.drawable.msg_groups,
                "Помочь AltSquad",
                "Участвуйте в разработке, тестировании, поиске багов, переводах, дизайне или развитии сообщества AltSquad.",
                resourcesProvider
        ));
        views.add(new FeatureCell(
                context,
                R.drawable.msg_bot,
                "Написать в @" + BADGE_BOT_USERNAME,
                buildBotDescription(context),
                resourcesProvider
        ));

        // Bottom pinned CTA button with fade backdrop
        ButtonWithCounterView button = new ButtonWithCounterView(context, true, resourcesProvider);
        button.setRound();
        button.setText("Написать в @" + BADGE_BOT_USERNAME, false);
        button.setOnClickListener(v -> openBadgeBot());

        LinearLayout bottomContainer = new LinearLayout(context);
        bottomContainer.setOrientation(LinearLayout.VERTICAL);
        bottomContainer.setBackground(createBottomBackdrop(getThemedColor(Theme.key_dialogBackground)));
        bottomContainer.setPadding(backgroundPaddingLeft, 0, backgroundPaddingLeft, AndroidUtilities.navigationBarHeight);
        bottomContainer.addView(button, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 12, BOTTOM_FADE, 12, 12));
        bottomContainer.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            final int height = bottom - top;
            if (recyclerListView.getPaddingBottom() != height) {
                recyclerListView.setPadding(backgroundPaddingLeft, 0, backgroundPaddingLeft, height);
            }
        });
        containerView.addView(bottomContainer, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM));

        if (adapter != null) {
            adapter.update(false);
        }
        layoutManager.scrollToPositionWithOffset(0, 0);
    }

    private void startFlyInAnimation() {
        if (flyAnimator != null) {
            flyAnimator.cancel();
        }
        flyAnimating = true;
        flyProgress = 0f;
        flyAnimator = ValueAnimator.ofFloat(0f, 1f);
        flyAnimator.setDuration(FLY_DURATION_MS);
        flyAnimator.addUpdateListener(anim -> {
            flyProgress = (float) anim.getAnimatedValue();
            applyFlyTransform(flyProgress);
            syncBadge3DPosition();
        });
        flyAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                flyAnimating = false;
                flyProgress = 1f;
                badge3DView.iconView.setAlpha(1f);
                badge3DView.iconView.setScaleX(1f);
                badge3DView.iconView.setScaleY(1f);
                badge3DView.particlesView.setAlpha(1f);
                badge3DView.particlesView.setScaleX(1f);
                badge3DView.particlesView.setScaleY(1f);
                if (badge3DView.iconView.mRenderer != null) {
                    badge3DView.iconView.mRenderer.angleX = 0f;
                    badge3DView.iconView.mRenderer.angleY = 0f;
                }
                syncBadge3DPosition();
                badge3DView.iconView.scheduleIdleAnimation(1800);
            }
        });
        flyAnimator.start();
    }

    private void applyFlyTransform(float t) {
        // Quick fade-in right from the tapped badge
        float iconAlpha = Math.min(1f, t / 0.10f);
        badge3DView.iconView.setAlpha(iconAlpha);

        // Scale from tiny badge size (0.14x) -> spring overshoot (1.10x) -> settle (1.00x)
        float scale;
        if (t < 0.62f) {
            float u = CubicBezierInterpolator.EASE_OUT_QUINT.getInterpolation(t / 0.62f);
            scale = 0.14f + (1.10f - 0.14f) * u;
        } else {
            float u = (t - 0.62f) / 0.38f;
            float settle = 0.5f - 0.5f * (float) Math.cos(Math.PI * u);
            scale = 1.10f - 0.10f * settle;
        }
        badge3DView.iconView.setScaleX(scale);
        badge3DView.iconView.setScaleY(scale);

        // Star particles burst out around the flying icon and expand into the header
        float pAlpha = Math.min(1f, Math.max(0f, (t - 0.04f) / 0.32f));
        float pScale = 0.30f + 0.70f * CubicBezierInterpolator.EASE_OUT_QUINT.getInterpolation(Math.min(1f, t / 0.85f));
        badge3DView.particlesView.setAlpha(pAlpha);
        badge3DView.particlesView.setScaleX(pScale);
        badge3DView.particlesView.setScaleY(pScale);

        // Cinematic 3D spin in mid-air showing the curved lens profile, settling gently to front
        if (badge3DView.iconView.mRenderer != null) {
            float rotT = CubicBezierInterpolator.EASE_OUT_QUINT.getInterpolation(Math.min(1f, t / 0.90f));
            float overshoot = (float) Math.sin(Math.PI * Math.max(0f, (t - 0.55f) / 0.45f)) * 9f;
            badge3DView.iconView.mRenderer.angleX = -390f * (1f - rotT) + overshoot;
            badge3DView.iconView.mRenderer.angleY = -22f * (1f - rotT);
        }
    }

    private void syncBadge3DPosition() {
        if (landingStarted || badge3DView.getWidth() == 0 || badge3DView.getHeight() == 0) {
            return;
        }
        container.getLocationOnScreen(containerLoc);
        boolean spacerVisible = headerSpacer.isAttachedToWindow() && headerSpacer.getWidth() > 0;
        float targetCenterX;
        float targetCenterY;
        if (spacerVisible) {
            headerSpacer.getLocationOnScreen(spacerLoc);
            targetCenterX = (spacerLoc[0] - containerLoc[0]) + headerSpacer.getWidth() * 0.5f;
            targetCenterY = (spacerLoc[1] - containerLoc[1]) + headerSpacer.getHeight() * 0.5f;
        } else {
            targetCenterX = container.getWidth() * 0.5f;
            targetCenterY = containerView.getY() + containerView.getTranslationY() + dp(105);
        }

        if (flyAnimating) {
            float startX = !Float.isNaN(anchorScreenX) ? (anchorScreenX - containerLoc[0]) : targetCenterX;
            float startY = !Float.isNaN(anchorScreenY)
                    ? (anchorScreenY - containerLoc[1])
                    : Math.max(dp(72), targetCenterY - dp(150));
            float posT = CubicBezierInterpolator.EASE_OUT_QUINT.getInterpolation(flyProgress);
            float arcLift = -dp(30) * (float) Math.sin(Math.PI * posT);
            float curX = startX + (targetCenterX - startX) * posT;
            float curY = startY + (targetCenterY - startY) * posT + arcLift;
            badge3DView.setVisibility(View.VISIBLE);
            badge3DView.setAlpha(1f);
            badge3DView.setTranslationX(curX - badge3DView.getWidth() * 0.5f);
            badge3DView.setTranslationY(curY - badge3DView.getHeight() * 0.5f);
            return;
        }

        if (!spacerVisible) {
            badge3DView.setVisibility(View.INVISIBLE);
            return;
        }

        // Follow the header slot smoothly during scroll and sheet dismiss
        badge3DView.setTranslationX(targetCenterX - badge3DView.getWidth() * 0.5f);
        badge3DView.setTranslationY(targetCenterY - badge3DView.getHeight() * 0.5f);

        float sheetTop = containerView.getY() + containerView.getTranslationY();
        float badgeBottom = (targetCenterY + badge3DView.getHeight() * 0.5f);
        if (badgeBottom < sheetTop + dp(20)) {
            badge3DView.setVisibility(View.INVISIBLE);
        } else {
            float fadeDist = dp(70);
            float topDelta = (targetCenterY - badge3DView.getHeight() * 0.5f) - sheetTop;
            float alpha = topDelta < 0f ? Math.max(0f, 1f + topDelta / fadeDist) : 1f;
            badge3DView.setVisibility(alpha > 0.01f ? View.VISIBLE : View.INVISIBLE);
            badge3DView.setAlpha(alpha);
        }
    }

    private void restoreAnchorBadge() {
        if (hiddenAnchorBadgeRef != null) {
            SimpleTextView stv = hiddenAnchorBadgeRef.get();
            if (stv != null) {
                stv.setRightDrawable2Hidden(false);
            }
        }
    }

    @Override
    protected void onDismissAnimationStart() {
        super.onDismissAnimationStart();
        startReturnLanding();
    }

    private void startReturnLanding() {
        if (landingStarted || parentFragment == null) {
            return;
        }
        final Activity activity = parentFragment.getParentActivity();
        if (activity == null || activity.getWindow() == null || badge3DView == null
                || badge3DView.getVisibility() != View.VISIBLE
                || Float.isNaN(anchorScreenX) || Float.isNaN(anchorScreenY)) {
            return;
        }
        final View icon = badge3DView.iconView;
        if (icon == null || icon.getWidth() <= 0 || icon.getHeight() <= 0) {
            return;
        }
        Bitmap bitmap = icon instanceof TextureView ? ((TextureView) icon).getBitmap() : null;
        if (bitmap == null) {
            try {
                bitmap = Bitmap.createBitmap(icon.getWidth(), icon.getHeight(), Bitmap.Config.ARGB_8888);
                icon.draw(new Canvas(bitmap));
            } catch (Throwable ignored) {
                return;
            }
        }
        final int[] iconLoc = new int[2];
        icon.getLocationOnScreen(iconLoc);
        final float fromX = iconLoc[0] + icon.getWidth() * icon.getScaleX() * 0.5f;
        final float fromY = iconLoc[1] + icon.getHeight() * icon.getScaleY() * 0.5f;
        final float fromContentSize = icon.getHeight() * 0.80f;
        if (fromContentSize <= 0f) {
            bitmap.recycle();
            return;
        }

        landingStarted = true;
        if (flyAnimator != null) {
            flyAnimator.cancel();
            flyAnimator = null;
        }
        flyAnimating = false;
        badge3DView.setVisibility(View.INVISIBLE);

        final View decor = activity.getWindow().getDecorView();
        final Bitmap flightBitmap = bitmap;
        final WeakReference<SimpleTextView> anchorRef = hiddenAnchorBadgeRef;
        final float fallbackToX = anchorScreenX;
        final float fallbackToY = anchorScreenY;

        final ReturnFlightDrawable flight = new ReturnFlightDrawable(
                flightBitmap, fromX, fromY, fromContentSize, anchorRef, fallbackToX, fallbackToY
        );
        flight.attach(decor);

        final ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(LANDING_DURATION_MS);
        animator.setInterpolator(null);
        animator.addUpdateListener(a -> {
            flight.progress = (float) a.getAnimatedValue();
            flight.invalidateSelf();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                flight.detach();
                if (anchorRef != null) {
                    SimpleTextView stv = anchorRef.get();
                    if (stv != null) {
                        stv.setRightDrawable2Hidden(false);
                    }
                }
                if (!flightBitmap.isRecycled()) {
                    flightBitmap.recycle();
                }
                try {
                    decor.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                } catch (Exception ignored) {
                }
            }
        });
        animator.start();
    }

    private static final class ReturnFlightDrawable extends Drawable {
        private final Bitmap bitmap;
        private final float fromScreenX;
        private final float fromScreenY;
        private final float fromContentSize;
        private final WeakReference<SimpleTextView> anchorRef;
        private final float fallbackToX;
        private final float fallbackToY;
        private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final int[] hostLoc = new int[2];
        private final int[] anchorLoc = new int[2];
        private final RectF rect = new RectF();
        private final Rect savedBounds = new Rect();
        private View host;
        float progress;

        ReturnFlightDrawable(
                Bitmap bitmap,
                float fromScreenX,
                float fromScreenY,
                float fromContentSize,
                @Nullable WeakReference<SimpleTextView> anchorRef,
                float fallbackToX,
                float fallbackToY
        ) {
            this.bitmap = bitmap;
            this.fromScreenX = fromScreenX;
            this.fromScreenY = fromScreenY;
            this.fromContentSize = fromContentSize;
            this.anchorRef = anchorRef;
            this.fallbackToX = fallbackToX;
            this.fallbackToY = fallbackToY;
        }

        void attach(View newHost) {
            if (host == newHost) {
                return;
            }
            detach();
            host = newHost;
            if (host != null) {
                setBounds(0, 0, host.getWidth(), host.getHeight());
                host.getOverlay().add(this);
            }
        }

        void detach() {
            if (host != null) {
                host.getOverlay().remove(this);
                host = null;
            }
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            if (host == null || bitmap.isRecycled()) {
                return;
            }
            host.getLocationOnScreen(hostLoc);
            final float fromX = fromScreenX - hostLoc[0];
            final float fromY = fromScreenY - hostLoc[1];

            float toScreenX = fallbackToX;
            float toScreenY = fallbackToY;
            Drawable badge = null;
            float toSize = dp(20);

            SimpleTextView stv = anchorRef != null ? anchorRef.get() : null;
            if (stv != null && stv.isAttachedToWindow()) {
                stv.getLocationOnScreen(anchorLoc);
                if (stv.rightDrawable2X > 0 || stv.rightDrawable2Y > 0) {
                    toScreenX = anchorLoc[0] + stv.rightDrawable2X * stv.getScaleX();
                    toScreenY = anchorLoc[1] + stv.rightDrawable2Y * stv.getScaleY();
                } else {
                    toScreenX = anchorLoc[0] + stv.getWidth() * stv.getScaleX() * 0.5f;
                    toScreenY = anchorLoc[1] + stv.getHeight() * stv.getScaleY() * 0.5f;
                }
                badge = stv.getRightDrawable2();
                if (badge != null && badge.getIntrinsicWidth() > 0) {
                    toSize = badge.getIntrinsicWidth() * stv.getScaleX();
                }
            }

            final float toX = toScreenX - hostLoc[0];
            final float toY = toScreenY - hostLoc[1];

            final float eased = CubicBezierInterpolator.EASE_OUT_QUINT.getInterpolation(progress);
            final float x = AndroidUtilities.lerp(fromX, toX, CubicBezierInterpolator.EASE_BOTH.getInterpolation(progress));
            final float y = AndroidUtilities.lerp(fromY, toY, eased);
            final float size = AndroidUtilities.lerp(fromContentSize, toSize, eased);
            final float cross = Utilities.clamp((progress - 0.35f) / 0.45f, 1f, 0f);

            if (cross < 1f) {
                final float scale = size / fromContentSize;
                final float halfW = bitmap.getWidth() * scale * 0.5f;
                final float halfH = bitmap.getHeight() * scale * 0.5f;
                rect.set(x - halfW, y - halfH, x + halfW, y + halfH);
                bitmapPaint.setAlpha((int) (255 * (1f - cross)));
                canvas.drawBitmap(bitmap, null, rect, bitmapPaint);
            }
            if (badge != null && cross > 0f) {
                final int iw = badge.getIntrinsicWidth();
                final int ih = badge.getIntrinsicHeight();
                if (iw > 0 && ih > 0) {
                    canvas.save();
                    final float s = size / iw;
                    canvas.scale(s, s, x, y);
                    badge.copyBounds(savedBounds);
                    final int prevAlpha = badge.getAlpha();
                    badge.setBounds((int) x - iw / 2, (int) y - ih / 2, (int) x + iw / 2, (int) y + ih / 2);
                    badge.setAlpha((int) (255 * cross));
                    badge.draw(canvas);
                    badge.setAlpha(prevAlpha);
                    badge.setBounds(savedBounds);
                    canvas.restore();
                }
            }
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
        }

        @Override
        @SuppressWarnings("deprecation")
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    @Override
    public void dismissInternal() {
        if (!landingStarted) {
            restoreAnchorBadge();
        }
        if (flyAnimator != null) {
            flyAnimator.cancel();
            flyAnimator = null;
        }
        if (preDrawListener != null && container != null) {
            container.getViewTreeObserver().removeOnPreDrawListener(preDrawListener);
            preDrawListener = null;
        }
        super.dismissInternal();
    }

    private View createNumberPill(Context context, String text) {
        GradientDrawable background = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{badge3DView.color1, badge3DView.color2}
        );
        background.setCornerRadius(dp(12));

        int midColor = ColorUtils.blendARGB(badge3DView.color1, badge3DView.color2, 0.5f);
        int pillTextColor = ColorUtils.calculateLuminance(midColor) > 0.5 ? 0xFF1A1A1A : Color.WHITE;

        TextView pill = new TextView(context);
        pill.setBackground(background);
        pill.setTypeface(AndroidUtilities.bold());
        pill.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        pill.setTextColor(pillTextColor);
        pill.setText(text);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(dp(10), 0, dp(10), 0);

        FrameLayout container = new FrameLayout(context);
        container.addView(pill, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 24, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 12));
        return container;
    }

    private View createSectionHeader(Context context, CharSequence text) {
        TextView headerView = new TextView(context);
        headerView.setText(text);
        headerView.setTypeface(AndroidUtilities.bold());
        headerView.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        headerView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
        headerView.setGravity(Gravity.CENTER_HORIZONTAL);
        headerView.setPadding(dp(22), dp(20), dp(22), dp(6));
        return headerView;
    }

    private CharSequence buildBotDescription(Context context) {
        String handle = "@" + BADGE_BOT_USERNAME;
        String full = "Отправьте заявку боту " + handle + " и расскажите о своём вкладе — значок выдаётся бесплатно после проверки.";
        SpannableStringBuilder sb = new SpannableStringBuilder(full);
        int start = full.indexOf(handle);
        if (start >= 0) {
            sb.setSpan(new ClickableSpan() {
                @Override
                public void onClick(@NonNull View widget) {
                    openBadgeBot();
                }

                @Override
                public void updateDrawState(@NonNull android.text.TextPaint ds) {
                    ds.setColor(getThemedColor(Theme.key_chat_messageLinkIn));
                    ds.setUnderlineText(false);
                }
            }, start, start + handle.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sb;
    }

    private void openBadgeBot() {
        dismiss();
        if (parentFragment != null) {
            MessagesController.getInstance(currentAccount).openByUserName(BADGE_BOT_USERNAME, parentFragment, 1);
        }
    }

    private static Drawable createBottomBackdrop(int color) {
        GradientDrawable fade = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{ColorUtils.setAlphaComponent(color, 0), color}
        );
        LayerDrawable drawable = new LayerDrawable(new Drawable[]{fade, new ColorDrawable(color)});
        drawable.setLayerGravity(0, Gravity.TOP | Gravity.FILL_HORIZONTAL);
        drawable.setLayerHeight(0, dp(BOTTOM_FADE));
        drawable.setLayerInsetTop(1, dp(BOTTOM_FADE));
        return drawable;
    }

    private static CharSequence buildTitleSpannable(
            String name,
            @Nullable MoltenBadgesController.BadgeInfo info,
            boolean isChat,
            int accentColor,
            int textColor
    ) {
        String role = info != null && info.role != null ? info.role.toUpperCase(Locale.US) : "";
        String suffix;
        if ("OFFICIAL".equals(role) || isChat) {
            suffix = " — официальный ресурс AltSquad";
        } else if ("DEVELOPER".equals(role) || "DEV".equals(role)) {
            suffix = " разрабатывает MoltenGram";
        } else if ("DESIGNER".equals(role)) {
            suffix = " создаёт дизайн MoltenGram";
        } else if ("PLUGIN_DEV".equals(role)) {
            suffix = " создаёт плагины для MoltenGram";
        } else {
            suffix = " помогает развитию AltSquad";
        }
        SpannableStringBuilder sb = new SpannableStringBuilder(name);
        sb.setSpan(new ForegroundColorSpan(accentColor), 0, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new TypefaceSpan(AndroidUtilities.bold()), 0, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int start = sb.length();
        sb.append(suffix);
        sb.setSpan(new ForegroundColorSpan(textColor), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    private static String buildPillLabel(@Nullable MoltenBadgesController.BadgeInfo info) {
        String base = "Значок AltSquad";
        if (info != null && info.role != null) {
            switch (info.role.toUpperCase(Locale.US)) {
                case "OFFICIAL":
                    base = "Официальный";
                    break;
                case "DEVELOPER":
                case "DEV":
                    base = "Разработчик";
                    break;
                case "DESIGNER":
                    base = "Дизайнер";
                    break;
                case "PLUGIN_DEV":
                    base = "Автор плагинов";
                    break;
                case "SUPPORTER":
                    base = "Участник";
                    break;
                case "VERIFIED":
                    base = "Проверенный";
                    break;
                default:
                    break;
            }
        }
        if (info != null && info.number > 0) {
            return base + " #" + info.number;
        }
        return base;
    }

    @Override
    protected CharSequence getTitle() {
        return sheetTitle != null ? sheetTitle : "";
    }

    @Override
    protected RecyclerListView.SelectionAdapter createAdapter(RecyclerListView listView) {
        return adapter = new UniversalAdapter(listView, getContext(), currentAccount, 0, true, (items, a) -> {
            if (views == null) {
                return;
            }
            for (View view : views) {
                UItem item = UItem.asCustom(view);
                item.transparent = true;
                items.add(item);
            }
            items.add(UItem.asSpace(dp(8)));
        }, resourcesProvider);
    }

    @Override
    public void dismiss() {
        if (badge3DView != null && badge3DView.iconView != null) {
            badge3DView.iconView.setPaused(true);
        }
        super.dismiss();
    }

    private static final class FeatureCell extends FrameLayout {

        FeatureCell(
                Context context,
                int icon,
                CharSequence title,
                CharSequence subtitle,
                Theme.ResourcesProvider resourcesProvider
        ) {
            super(context);
            final boolean isRtl = LocaleController.isRTL;
            final int gravity = isRtl ? Gravity.RIGHT : Gravity.LEFT;

            ImageView iconView = new ImageView(context);
            iconView.setScaleType(ImageView.ScaleType.CENTER);
            iconView.setImageResource(icon);
            iconView.setColorFilter(new PorterDuffColorFilter(
                    Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider),
                    PorterDuff.Mode.SRC_IN
            ));
            addView(iconView, LayoutHelper.createFrame(24, 24, gravity | Gravity.TOP, isRtl ? 0 : 21, 10, isRtl ? 21 : 0, 0));

            LinearLayout textLayout = new LinearLayout(context);
            textLayout.setOrientation(LinearLayout.VERTICAL);

            TextView titleView = new TextView(context);
            titleView.setText(title);
            titleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
            titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            titleView.setTypeface(AndroidUtilities.bold());
            titleView.setGravity(gravity);
            textLayout.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            LinkSpanDrawable.LinksTextView subtitleView = new LinkSpanDrawable.LinksTextView(context, resourcesProvider);
            subtitleView.setText(subtitle);
            subtitleView.setTypeface(AndroidUtilities.regular());
            subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            subtitleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider));
            subtitleView.setLinkTextColor(Theme.getColor(Theme.key_chat_messageLinkIn, resourcesProvider));
            subtitleView.setLineSpacing(dp(2), 1f);
            subtitleView.setGravity(gravity);
            textLayout.addView(subtitleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 1, 0, 0));

            addView(textLayout, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, gravity | Gravity.TOP, isRtl ? 48 : 64, 8, isRtl ? 64 : 48, 9));
        }
    }
}

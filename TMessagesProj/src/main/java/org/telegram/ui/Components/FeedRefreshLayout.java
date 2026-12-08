package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Color;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

import androidx.core.view.ViewCompat;

import com.google.android.material.loadingindicator.LoadingIndicator;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;

/** Pull-to-refresh overlay that leaves horizontal feed paging to the parent. */
public class FeedRefreshLayout extends FrameLayout implements Theme.Colorable {
    private Theme.ResourcesProvider themeResourcesProvider;
    private int themedProgressColor;

    @Override
    public void updateColors() {
        try {
            if (loadingIndicator != null) {
                final int color = Theme.getColor(Theme.key_featuredStickers_addButton, themeResourcesProvider);
                if (color != themedProgressColor) {
                    loadingIndicator.setIndicatorColor(themedProgressColor = color);
                }
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    private final View scrollingChild;
    private final FrameLayout indicator;
    private final LoadingIndicator loadingIndicator;
    private final Runnable onRefresh;
    private final int touchSlop;
    private float downX, downY, pull;
    private boolean eligible, dragging, refreshing;
    private int pointerId = -1;

    public FeedRefreshLayout(Context context, View scrollingChild, Theme.ResourcesProvider resourcesProvider, Runnable onRefresh) {
        super(context);
        this.scrollingChild = scrollingChild;
        this.onRefresh = onRefresh;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        addView(scrollingChild, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        indicator = new FrameLayout(context);
        ThemeBind.fillBackground(indicator, Theme.createRoundRectDrawable(dp(24), Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider)), ThemeBind.of(Theme.key_windowBackgroundWhite), resourcesProvider);
        indicator.setElevation(dp(4));
        addView(indicator, LayoutHelper.createFrame(48, 48, Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        themeResourcesProvider = resourcesProvider;
        themedProgressColor = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider);

        // Use official Material 3 Expressive LoadingIndicator from com.google.android.material:material:1.14.0
        Context m3Context = new ContextThemeWrapper(context, com.google.android.material.R.style.Theme_Material3_DayNight);
        loadingIndicator = new LoadingIndicator(m3Context);
        loadingIndicator.setContainerColor(Color.TRANSPARENT);
        loadingIndicator.setContainerWidth(dp(48));
        loadingIndicator.setContainerHeight(dp(48));
        loadingIndicator.setIndicatorSize(dp(38));
        loadingIndicator.setIndicatorColor(themedProgressColor);
        indicator.addView(loadingIndicator, LayoutHelper.createFrame(48, 48, Gravity.CENTER));

        indicator.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        ViewCompat.addAccessibilityAction(scrollingChild, LocaleController.getString(R.string.Refresh), (view, arguments) -> {
            if (!refreshing) {
                setRefreshing(true);
                onRefresh.run();
            }
            return true;
        });
        resetIndicator();
    }

    /**
     * Puts the drop on glass of the given look instead of the white disc with the stock elevation shadow,
     * e.g. the tabs pill's, so the header islands and the drop read as one set.
     */
    public void setIndicatorGlass(org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory factory,
                                  org.telegram.ui.Components.blur3.drawable.color.BlurredBackgroundColorProvider colors) {
        indicator.setElevation(0);
        indicator.setBackground(factory.create(indicator).setColorProvider(colors).setRadius(dp(24)));
        // The glass's shadow and rim reach a few dp past the disc; let them draw instead of cutting them square.
        indicator.setClipToOutline(false);
        setClipChildren(false);
        setClipToPadding(false);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pointerId = event.getPointerId(0);
                downX = event.getX();
                downY = event.getY();
                eligible = !refreshing && !scrollingChild.canScrollVertically(-1);
                dragging = false;
                break;
            case MotionEvent.ACTION_MOVE:
                int index = event.findPointerIndex(pointerId);
                if (eligible && index >= 0) {
                    float dx = event.getX(index) - downX;
                    float dy = event.getY(index) - downY;
                    if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) || dy < -touchSlop) {
                        eligible = false;
                    } else if (dy > touchSlop && dy > Math.abs(dx) && !scrollingChild.canScrollVertically(-1)) {
                        dragging = true;
                        getParent().requestDisallowInterceptTouchEvent(true);
                        return true;
                    }
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                eligible = false;
                pointerId = -1;
                break;
        }
        return dragging;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!dragging) return super.onTouchEvent(event);
        int index = event.findPointerIndex(pointerId);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                if (index < 0) {
                    finishPull(false);
                    break;
                }
                pull = Math.min(dp(112), Math.max(0, (event.getY(index) - downY - touchSlop) * .5f));
                indicator.animate().cancel();
                indicator.setVisibility(VISIBLE);
                indicator.setAlpha(Math.min(1f, pull / dp(48)));
                indicator.setTranslationY((pull - dp(48)) / 2f);
                scrollingChild.animate().cancel();
                scrollingChild.setTranslationY(pull);
                float dragPercent = Math.min(1f, pull / dp(72));
                float overPull = Math.max(0f, pull - dp(72)) / dp(80);
                float scale = 0.65f + 0.35f * dragPercent + 0.08f * overPull;
                loadingIndicator.animate().cancel();
                loadingIndicator.setScaleX(scale);
                loadingIndicator.setScaleY(scale);
                loadingIndicator.setRotation(dragPercent * 120f + overPull * 60f);
                if (loadingIndicator.getDrawable() != null) {
                    loadingIndicator.getDrawable().setVisible(true, false, false);
                }
                break;
            case MotionEvent.ACTION_UP:
                finishPull(pull >= dp(72));
                break;
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_POINTER_UP:
                finishPull(false);
                break;
        }
        return true;
    }

    private void finishPull(boolean trigger) {
        dragging = eligible = false;
        pointerId = -1;
        getParent().requestDisallowInterceptTouchEvent(false);
        if (trigger) {
            setRefreshing(true);
            onRefresh.run();
        } else {
            setRefreshing(false);
        }
    }

    /** The drop comes out under a header that the list scrolls beneath. */
    public void setIndicatorTop(int top) {
        LayoutParams params = (LayoutParams) indicator.getLayoutParams();
        if (params.topMargin == top) return;
        params.topMargin = top;
        indicator.requestLayout();
    }

    public void setRefreshing(boolean refreshing) {
        boolean wasRefreshing = this.refreshing;
        this.refreshing = refreshing;
        indicator.animate().cancel();
        scrollingChild.animate().cancel();
        loadingIndicator.animate().cancel();
        if (refreshing) {
            indicator.setVisibility(VISIBLE);
            loadingIndicator.animate().scaleX(1f).scaleY(1f).rotation(0f).setDuration(180).start();
            if (loadingIndicator.getDrawable() != null) {
                loadingIndicator.getDrawable().setVisible(true, !wasRefreshing, true);
            }
            indicator.animate().translationY(dp(16)).alpha(1).setDuration(180).start();
            scrollingChild.animate().translationY(dp(72)).setDuration(180).start();
        } else {
            scrollingChild.animate().translationY(0).setDuration(180).start();
            indicator.animate().translationY(-dp(20)).alpha(0).setDuration(180)
                    .withEndAction(this::resetIndicator).start();
        }
    }

    private void resetIndicator() {
        indicator.setVisibility(INVISIBLE);
        indicator.setTranslationY(-dp(56));
        indicator.setAlpha(0);
        loadingIndicator.animate().cancel();
        loadingIndicator.setScaleX(1f);
        loadingIndicator.setScaleY(1f);
        loadingIndicator.setRotation(0f);
        if (loadingIndicator.getDrawable() != null) {
            loadingIndicator.getDrawable().setVisible(false, false, false);
        }
        pull = 0;
        scrollingChild.setTranslationY(0);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (refreshing && loadingIndicator.getDrawable() != null) {
            loadingIndicator.getDrawable().setVisible(true, false, true);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (loadingIndicator.getDrawable() != null) {
            loadingIndicator.getDrawable().setVisible(false, false, false);
        }
        indicator.animate().cancel();
        scrollingChild.animate().cancel();
        loadingIndicator.animate().cancel();
        dragging = eligible = false;
        pointerId = -1;
        if (!refreshing) resetIndicator();
        super.onDetachedFromWindow();
    }
}

package app.exteraless.appearance;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Reusable tab bar matching Telegram chat folders:
 * - Classic underline indicator tabs when MD3 Folder Chips are disabled.
 * - Full MD3 Folder Chips styling (colors, corner radii, spacing, press squish,
 *   and animated active pill via {@link Md3ChipTabHelper}) when MD3 Folder Chips are enabled.
 */
public class MoltenTabBar extends FrameLayout {

    public static class TabItem {
        public final int id;
        public final CharSequence title;
        public final int iconRes;
        public final boolean accentedWhenInactive;

        public TabItem(int id, CharSequence title) {
            this(id, title, 0, false);
        }

        public TabItem(int id, CharSequence title, int iconRes) {
            this(id, title, iconRes, false);
        }

        public TabItem(int id, CharSequence title, int iconRes, boolean accentedWhenInactive) {
            this.id = id;
            this.title = title;
            this.iconRes = iconRes;
            this.accentedWhenInactive = accentedWhenInactive;
        }
    }

    public interface OnTabSelectedListener {
        void onTabSelected(int index, TabItem item);
    }

    private final Theme.ResourcesProvider resourcesProvider;
    private final HorizontalScrollView scrollView;
    private final TabsStrip tabsStrip;
    private final ArrayList<TabItem> items = new ArrayList<>();
    private final ArrayList<TabItemView> tabViews = new ArrayList<>();

    private boolean equalWidth = false;
    private boolean showBottomDivider = true;
    private int selectedIndex = 0;
    private int fromIndex = 0;
    private float transitionProgress = 1f;
    private ValueAnimator transitionAnimator;
    private OnTabSelectedListener listener;

    private final Paint classicIndicatorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dividerPaint = new Paint();
    private final Path classicIndicatorPath = new Path();
    private final RectF classicIndicatorRect = new RectF();
    private final float[] classicIndicatorRadii = new float[]{
            dp(3), dp(3), dp(3), dp(3), 0f, 0f, 0f, 0f
    };

    private final GradientDrawable md3SelectorDrawable = new GradientDrawable();
    private final GradientDrawable md3InactiveDrawable = new GradientDrawable();
    private final float[] radiiFrom = new float[8];
    private final float[] radiiTo = new float[8];
    private final float[] radiiOut = new float[8];
    private final float[] radiiInactive = new float[8];

    public MoltenTabBar(@NonNull Context context) {
        this(context, null);
    }

    public MoltenTabBar(@NonNull Context context, @Nullable Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        setClipChildren(false);
        setClipToPadding(false);

        scrollView = new HorizontalScrollView(context) {
            private float startX;
            private float startY;

            @Override
            public boolean onInterceptTouchEvent(MotionEvent ev) {
                if (!equalWidth) {
                    int action = ev.getActionMasked();
                    if (action == MotionEvent.ACTION_DOWN) {
                        startX = ev.getX();
                        startY = ev.getY();
                        if (getParent() != null) {
                            getParent().requestDisallowInterceptTouchEvent(true);
                        }
                    } else if (action == MotionEvent.ACTION_MOVE) {
                        float dx = Math.abs(ev.getX() - startX);
                        float dy = Math.abs(ev.getY() - startY);
                        if (getParent() != null) {
                            getParent().requestDisallowInterceptTouchEvent(dx >= dy * 0.7f);
                        }
                    }
                }
                return super.onInterceptTouchEvent(ev);
            }
        };
        scrollView.setHorizontalScrollBarEnabled(false);
        scrollView.setOverScrollMode(OVER_SCROLL_NEVER);
        scrollView.setClipChildren(false);
        scrollView.setClipToPadding(false);

        tabsStrip = new TabsStrip(context);
        tabsStrip.setOrientation(LinearLayout.HORIZONTAL);
        tabsStrip.setGravity(Gravity.CENTER_VERTICAL);
        tabsStrip.setClipChildren(false);
        tabsStrip.setClipToPadding(false);
        tabsStrip.setWillNotDraw(false);

        scrollView.addView(tabsStrip, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.MATCH_PARENT
        ));
        addView(scrollView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        updateStylePadding();
    }

    public void setEqualWidth(boolean equalWidth) {
        if (this.equalWidth == equalWidth) {
            return;
        }
        this.equalWidth = equalWidth;
        scrollView.setFillViewport(equalWidth);
        updateStylePadding();
        rebuildViews();
    }

    public void setShowBottomDivider(boolean show) {
        this.showBottomDivider = show;
        tabsStrip.invalidate();
        invalidate();
    }

    public void setOnTabSelectedListener(@Nullable OnTabSelectedListener listener) {
        this.listener = listener;
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public int getRecommendedHeightDp() {
        return Md3ChipTabHelper.isEnabled() ? 48 : 44;
    }

    public void setTabs(@NonNull List<TabItem> newItems, int initialSelectedIndex) {
        items.clear();
        items.addAll(newItems);
        int clamped = items.isEmpty() ? 0 : Math.max(0, Math.min(initialSelectedIndex, items.size() - 1));
        selectedIndex = clamped;
        fromIndex = clamped;
        transitionProgress = 1f;
        if (transitionAnimator != null) {
            transitionAnimator.cancel();
            transitionAnimator = null;
        }
        updateStylePadding();
        rebuildViews();
        post(() -> scrollToTab(selectedIndex, false));
    }

    public void setSelectedIndex(int index, boolean animate) {
        if (items.isEmpty()) {
            return;
        }
        int clamped = Math.max(0, Math.min(index, items.size() - 1));
        if (clamped == selectedIndex && transitionProgress >= 1f) {
            updateTabColors();
            scrollToTab(clamped, animate);
            return;
        }
        if (transitionAnimator != null) {
            transitionAnimator.cancel();
            transitionAnimator = null;
        }
        fromIndex = selectedIndex;
        selectedIndex = clamped;

        boolean md3 = Md3ChipTabHelper.isEnabled();
        long duration = md3 ? Md3ChipTabHelper.getIndicatorDurationMs(320L) : 260L;
        if (!animate || duration <= 0L) {
            fromIndex = selectedIndex;
            transitionProgress = 1f;
            updateTabColors();
            tabsStrip.invalidate();
            scrollToTab(selectedIndex, false);
            return;
        }

        transitionProgress = 0f;
        transitionAnimator = ValueAnimator.ofFloat(0f, 1f);
        transitionAnimator.setDuration(duration);
        if (!md3) {
            transitionAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        }
        transitionAnimator.addUpdateListener(anim -> {
            transitionProgress = (float) anim.getAnimatedValue();
            updateTabColors();
            tabsStrip.invalidate();
        });
        transitionAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                fromIndex = selectedIndex;
                transitionProgress = 1f;
                transitionAnimator = null;
                updateTabColors();
                tabsStrip.invalidate();
            }
        });
        transitionAnimator.start();
        scrollToTab(selectedIndex, true);
    }

    public void refreshStyle() {
        updateStylePadding();
        for (int i = 0; i < tabViews.size(); i++) {
            applyTabItemLayoutAndRipple(tabViews.get(i), i);
        }
        updateTabColors();
        tabsStrip.requestLayout();
        tabsStrip.invalidate();
        invalidate();
    }

    private void updateStylePadding() {
        boolean md3 = Md3ChipTabHelper.isEnabled();
        if (md3) {
            int side = equalWidth ? dp(10) : dp(12);
            tabsStrip.setPadding(side, dp(6), side, dp(6));
        } else {
            int side = equalWidth ? dp(4) : dp(10);
            tabsStrip.setPadding(side, 0, side, 0);
        }
        scrollView.setFillViewport(equalWidth);
    }

    private void rebuildViews() {
        tabsStrip.removeAllViews();
        tabViews.clear();
        Context context = getContext();
        for (int i = 0; i < items.size(); i++) {
            final int index = i;
            TabItem item = items.get(i);
            TabItemView tabView = new TabItemView(context, item);
            tabView.setOnClickListener(v -> {
                if (index != selectedIndex) {
                    setSelectedIndex(index, true);
                    if (listener != null) {
                        listener.onTabSelected(index, item);
                    }
                }
            });
            tabViews.add(tabView);
            tabsStrip.addView(tabView);
            applyTabItemLayoutAndRipple(tabView, index);
        }
        updateTabColors();
        tabsStrip.invalidate();
    }

    private void applyTabItemLayoutAndRipple(TabItemView tabView, int index) {
        boolean md3 = Md3ChipTabHelper.isEnabled();
        int count = items.size();
        int activeColor = getActiveAccentColor();

        LinearLayout.LayoutParams lp;
        if (equalWidth) {
            lp = new LinearLayout.LayoutParams(0, md3 ? dp(36) : ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        } else {
            lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, md3 ? dp(36) : ViewGroup.LayoutParams.MATCH_PARENT);
        }

        if (md3) {
            int halfGap = Md3ChipTabHelper.getSpacingHalfPx();
            lp.leftMargin = index == 0 ? 0 : halfGap;
            lp.rightMargin = index == count - 1 ? 0 : halfGap;
            int padH = equalWidth ? dp(8) : dp(14);
            tabView.setPadding(padH, 0, padH, 0);
            tabView.setBackground(Md3ChipTabHelper.createTransparentChipRipple(
                    activeColor,
                    Md3ChipTabHelper.getCornerRadii(false, index, count),
                    0,
                    0
            ));
        } else {
            lp.leftMargin = 0;
            lp.rightMargin = 0;
            int padH = equalWidth ? dp(6) : dp(14);
            tabView.setPadding(padH, 0, padH, 0);
            tabView.setBackground(Theme.createSelectorDrawable(
                    Theme.multAlpha(activeColor, 0.12f),
                    Theme.RIPPLE_MASK_ALL
            ));
        }
        tabView.setLayoutParams(lp);
    }

    private int getActiveAccentColor() {
        int c = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText2, resourcesProvider);
        if (c == 0) {
            c = Theme.getColor(Theme.key_featuredStickers_addButton, resourcesProvider);
        }
        return c != 0 ? c : 0xFF3390EC;
    }

    private int getInactiveTextColor() {
        int c = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2, resourcesProvider);
        if (c == 0) {
            c = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider);
        }
        return c != 0 ? c : 0xFF888888;
    }

    private void updateTabColors() {
        boolean md3 = Md3ChipTabHelper.isEnabled();
        int activeTheme = getActiveAccentColor();
        int inactiveTheme = getInactiveTextColor();
        int activeTextColor = md3
                ? Md3ChipTabHelper.getTextColor(true, activeTheme, inactiveTheme)
                : activeTheme;
        int inactiveTextColor = md3
                ? Md3ChipTabHelper.getTextColor(false, activeTheme, inactiveTheme)
                : inactiveTheme;
        float textT = md3
                ? Md3ChipTabHelper.getTextTransitionProgress(transitionProgress, false)
                : transitionProgress;

        for (int i = 0; i < tabViews.size(); i++) {
            TabItemView tv = tabViews.get(i);
            TabItem item = items.get(i);
            int baseInactive = (!md3 && item.accentedWhenInactive) ? activeTheme : inactiveTextColor;
            int color;
            if (i == selectedIndex && i == fromIndex) {
                color = activeTextColor;
            } else if (i == selectedIndex) {
                color = ColorUtils.blendARGB(baseInactive, activeTextColor, textT);
            } else if (i == fromIndex) {
                color = ColorUtils.blendARGB(activeTextColor, baseInactive, textT);
            } else {
                color = baseInactive;
            }
            tv.setForegroundColor(color);
        }
    }

    private void scrollToTab(int index, boolean smooth) {
        if (equalWidth || index < 0 || index >= tabViews.size()) {
            return;
        }
        View target = tabViews.get(index);
        int scrollW = scrollView.getWidth();
        if (scrollW <= 0 || target.getWidth() <= 0) {
            return;
        }
        int targetX = target.getLeft() - (scrollW - target.getWidth()) / 2;
        int clampedX = Math.max(0, Math.min(targetX, Math.max(0, tabsStrip.getWidth() - scrollW)));
        if (smooth) {
            scrollView.smoothScrollTo(clampedX, 0);
        } else {
            scrollView.scrollTo(clampedX, 0);
        }
    }

    private class TabsStrip extends LinearLayout {
        TabsStrip(Context context) {
            super(context);
        }

        @Override
        protected void dispatchDraw(@NonNull Canvas canvas) {
            boolean md3 = Md3ChipTabHelper.isEnabled();
            int count = tabViews.size();
            if (count == 0) {
                super.dispatchDraw(canvas);
                return;
            }

            int activeTheme = getActiveAccentColor();
            int inactiveTheme = getInactiveTextColor();
            int safeFrom = Math.max(0, Math.min(fromIndex, count - 1));
            int safeTo = Math.max(0, Math.min(selectedIndex, count - 1));
            TabItemView fromView = tabViews.get(safeFrom);
            TabItemView toView = tabViews.get(safeTo);

            if (md3) {
                float rawT = transitionProgress;
                float travelT = Md3ChipTabHelper.getPillTravelProgress(rawT, false);
                float widthT = Md3ChipTabHelper.getPillWidthProgress(rawT, false);
                float cornerT = Md3ChipTabHelper.getStandardProgress(rawT, false);

                float fromCx = (fromView.getLeft() + fromView.getRight()) * 0.5f;
                float toCx = (toView.getLeft() + toView.getRight()) * 0.5f;
                float fromW = fromView.getWidth();
                float toW = toView.getWidth();
                float curCx = Md3ChipTabHelper.lerpUnclamped(fromCx, toCx, travelT);
                float curW = Md3ChipTabHelper.lerpUnclamped(fromW, toW, widthT);

                float pillTop = toView.getTop();
                float pillBottom = toView.getBottom();
                float pillLeft = curCx - curW * 0.5f;
                float pillRight = curCx + curW * 0.5f;

                float transScaleX = Md3ChipTabHelper.getPillTransitionScaleX(rawT, false);
                float transScaleY = Md3ChipTabHelper.getPillTransitionScaleY(rawT, false);
                float pressScaleX = rawT >= 1f ? Md3ChipTabHelper.getViewPressScaleX(toView) : 1f;
                float pressScaleY = rawT >= 1f ? Md3ChipTabHelper.getViewPressScaleY(toView) : 1f;
                float pillAlpha = Md3ChipTabHelper.getPillTransitionAlpha(rawT, false);

                for (int i = 0; i < count; i++) {
                    TabItemView child = tabViews.get(i);
                    float overlapAlpha = Md3ChipTabHelper.computeOverlapAlpha(
                            child.getLeft(), child.getRight(), pillLeft, pillRight
                    );
                    if (overlapAlpha > 0.01f) {
                        float csx = Md3ChipTabHelper.getViewPressScaleX(child);
                        float csy = Md3ChipTabHelper.getViewPressScaleY(child);
                        boolean scaled = Math.abs(csx - 1f) > 0.001f || Math.abs(csy - 1f) > 0.001f;
                        if (scaled) {
                            canvas.save();
                            canvas.scale(csx, csy, (child.getLeft() + child.getRight()) * 0.5f, (child.getTop() + child.getBottom()) * 0.5f);
                        }
                        Md3ChipTabHelper.drawInactiveChip(
                                canvas, md3InactiveDrawable,
                                child.getLeft(), child.getTop(), child.getRight(), child.getBottom(),
                                i, count, inactiveTheme, overlapAlpha, radiiInactive
                        );
                        if (scaled) {
                            canvas.restore();
                        }
                    }
                }

                Md3ChipTabHelper.drawActivePill(
                        canvas, md3SelectorDrawable,
                        pillLeft, pillTop, pillRight, pillBottom,
                        transScaleX * pressScaleX, transScaleY * pressScaleY,
                        curCx, (pillTop + pillBottom) * 0.5f,
                        activeTheme, pillAlpha,
                        safeFrom, safeTo, count, cornerT,
                        radiiFrom, radiiTo, radiiOut
                );

                super.dispatchDraw(canvas);
            } else {
                super.dispatchDraw(canvas);

                // Classic Telegram chat folder underline indicator
                float fromLeft = fromView.getIndicatorLeft();
                float fromRight = fromView.getIndicatorRight();
                float toLeft = toView.getIndicatorLeft();
                float toRight = toView.getIndicatorRight();

                float indLeft = fromLeft + (toLeft - fromLeft) * transitionProgress;
                float indRight = fromRight + (toRight - fromRight) * transitionProgress;
                float h = getHeight();
                float indH = dp(3);

                classicIndicatorPaint.setColor(activeTheme);
                classicIndicatorRect.set(indLeft, h - indH, indRight, h);
                classicIndicatorPath.rewind();
                classicIndicatorPath.addRoundRect(classicIndicatorRect, classicIndicatorRadii, Path.Direction.CW);
                canvas.drawPath(classicIndicatorPath, classicIndicatorPaint);

                if (showBottomDivider) {
                    int divColor = Theme.getColor(Theme.key_divider, resourcesProvider);
                    if (divColor == 0) {
                        divColor = ColorUtils.setAlphaComponent(
                                Theme.isCurrentThemeDark() ? Color.WHITE : Color.BLACK,
                                Theme.isCurrentThemeDark() ? 20 : 16
                        );
                    }
                    dividerPaint.setColor(divColor);
                    canvas.drawRect(0, h - Math.max(1, dp(0.66f)), getWidth(), h, dividerPaint);
                }
            }
        }
    }

    private class TabItemView extends LinearLayout implements Md3ChipTabHelper.ChipPressHost {
        private final ImageView iconView;
        private final TextView textView;
        private final Md3ChipTabHelper.PressState pressState = new Md3ChipTabHelper.PressState();

        TabItemView(Context context, TabItem item) {
            super(context);
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER);
            setClickable(true);
            setFocusable(true);
            setClipChildren(false);
            setClipToPadding(false);

            if (item.iconRes != 0) {
                iconView = new ImageView(context);
                iconView.setImageResource(item.iconRes);
                iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
                addView(iconView, LayoutHelper.createLinear(17, 17, Gravity.CENTER_VERTICAL, 0, 0, 6, 0));
            } else {
                iconView = null;
            }

            textView = new TextView(context);
            textView.setText(item.title);
            textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f);
            textView.setTypeface(AndroidUtilities.bold());
            textView.setSingleLine(true);
            textView.setEllipsize(TextUtils.TruncateAt.END);
            textView.setGravity(Gravity.CENTER);
            addView(textView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_VERTICAL));
        }

        void setForegroundColor(int color) {
            textView.setTextColor(color);
            if (iconView != null) {
                iconView.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
            }
        }

        float getIndicatorLeft() {
            int contentLeft = iconView != null ? iconView.getLeft() : textView.getLeft();
            return getLeft() + Math.max(dp(4), contentLeft - dp(4));
        }

        float getIndicatorRight() {
            int contentRight = textView.getRight();
            return getLeft() + Math.min(getWidth() - dp(4), contentRight + dp(4));
        }

        @Override
        public void setPressed(boolean pressed) {
            super.setPressed(pressed);
            pressState.onPressedChanged(this, tabsStrip);
        }

        @Override
        public float getMd3PressProgress() {
            return pressState.getProgress();
        }

        @Override
        protected void dispatchDraw(@NonNull Canvas canvas) {
            final float pressP = pressState.step(this, tabsStrip);
            if (Md3ChipTabHelper.isEnabled() && pressP > 0.001f) {
                float sx = Md3ChipTabHelper.getPressScaleX(pressP);
                float sy = Md3ChipTabHelper.getPressScaleY(pressP);
                canvas.save();
                canvas.scale(sx, sy, getWidth() * 0.5f, getHeight() * 0.5f);
                super.dispatchDraw(canvas);
                canvas.restore();
            } else {
                super.dispatchDraw(canvas);
            }
        }
    }
}

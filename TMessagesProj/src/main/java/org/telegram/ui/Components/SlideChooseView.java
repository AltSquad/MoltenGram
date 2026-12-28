package org.telegram.ui.Components;

import android.content.Context;
import android.os.Build;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;

import androidx.core.graphics.ColorUtils;
import androidx.core.math.MathUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;

import app.exteraless.glass.LiquidControls;
import app.exteraless.glass.LiquidGlassConfig;
import app.exteraless.glass.MaterialGlassSliderHost;
import xyz.nextalone.nagram.NaConfig;

public class SlideChooseView extends FrameLayout {

    private final SeekBarAccessibilityDelegate accessibilityDelegate;

    private Paint paint;
    private Paint linePaint;
    private TextPaint textPaint;
    private int lastDash;

    private int circleSize;
    private int gapSize;
    private int sideSide;
    private int lineSize;

    private int dashedFrom = -1;

    private boolean moving;
    private boolean startMoving;
    private float xTouchDown;
    private float yTouchDown;

    private int startMovingPreset;

    private String[] optionsStr;
    private int[] optionsSizes;
    private Drawable[] leftDrawables;

    private int selectedIndex;
    private int minIndex = Integer.MIN_VALUE;
    private float selectedIndexTouch;
    private AnimatedFloat selectedIndexAnimatedHolder = new AnimatedFloat(this, 120, CubicBezierInterpolator.DEFAULT);
    private AnimatedFloat movingAnimatedHolder = new AnimatedFloat(this, 150, CubicBezierInterpolator.DEFAULT);

    private Callback callback;
    private final Theme.ResourcesProvider resourcesProvider;

    private boolean touchWasClose = false;
    private boolean customHaptics = false;

    private Path materialPath;
    private RectF materialRect;
    private final FrameLayout sliderHost;
    private boolean lastMaterialGlassComposeEnabled;
    private LiquidControls.Lens liquidLens;
    private final AnimatedFloat liquidActiveHolder = new AnimatedFloat(this, 0, 320, CubicBezierInterpolator.EASE_OUT_BACK);
    private final RectF liquidTrackRect = new RectF();
    private final RectF liquidFillRect = new RectF();

    public SlideChooseView(Context context) {
        this(context, null);
    }

    public SlideChooseView(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);

        paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        linePaint.setStrokeWidth(AndroidUtilities.dp(2));
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        textPaint.setTextSize(AndroidUtilities.dp(13));

        sliderHost = new FrameLayout(context);
        sliderHost.setClipChildren(false);
        sliderHost.setClipToPadding(false);
        sliderHost.setVisibility(GONE);
        addView(sliderHost, new LayoutParams(LayoutParams.MATCH_PARENT, AndroidUtilities.dp(48), Gravity.TOP));

        accessibilityDelegate = new IntSeekBarAccessibilityDelegate() {
            @Override
            protected int getProgress() {
                return selectedIndex;
            }

            @Override
            protected void setProgress(int progress) {
                setOption(progress);
            }

            @Override
            protected int getMaxValue() {
                return optionsStr.length - 1;
            }

            @Override
            protected CharSequence getContentDescription(View host) {
                return selectedIndex < optionsStr.length ? optionsStr[selectedIndex] : null;
            }
        };
    }

    public void setCallback(Callback callback) {
        this.callback = callback;
    }

    public void setOptions(int selected, String... options) {
        setOptions(selected, null, options);
    }

    public void setOptions(int selected, Drawable[] leftDrawables, String... options) {
        this.optionsStr = options;
        this.leftDrawables = leftDrawables;
        selectedIndex = selected;
        optionsSizes = new int[optionsStr.length];
        for (int i = 0; i < optionsStr.length; i++) {
            optionsSizes[i] = (int) Math.ceil(textPaint.measureText(optionsStr[i]));
        }
        if (this.leftDrawables != null) {
            for (Drawable drawable : this.leftDrawables) {
                drawable.setBounds(0, 0, drawable.getIntrinsicWidth(), drawable.getIntrinsicHeight());
            }
        }
        syncMaterialGlassSlider();
        requestLayout();
    }

    public void setMinAllowedIndex(int index) {
        if (index != -1 && optionsStr != null) {
            index = Math.min(index, optionsStr.length - 1);
        }
        if (minIndex != index) {
            minIndex = index;
            if (selectedIndex < index) {
                selectedIndex = index;
            }
            syncMaterialGlassSlider();
            invalidate();
        }
    }

    public void setDashedFrom(int from) {
        dashedFrom = from;
        syncMaterialGlassSlider();
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        syncMaterialGlassSlider();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        syncMaterialGlassSlider();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (sliderHost != null && MaterialGlassSliderHost.isActive(sliderHost)) {
            return false;
        }
        return super.onInterceptTouchEvent(ev);
    }

    private boolean canUseMaterialGlassSlider() {
        return optionsStr != null
                && optionsStr.length > 1
                && dashedFrom < 0
                && minIndex <= 0;
    }

    private void syncMaterialGlassSlider() {
        if (sliderHost == null) {
            return;
        }
        lastMaterialGlassComposeEnabled = LiquidGlassConfig.isMaterialGlassComposeEnabled();
        final boolean allowed = canUseMaterialGlassSlider();
        if (!allowed || !lastMaterialGlassComposeEnabled) {
            sliderHost.setVisibility(GONE);
            MaterialGlassSliderHost.sync(sliderHost, 0f, 0, isEnabled(), false, null);
            return;
        }
        sliderHost.setVisibility(VISIBLE);
        final int maxIndex = optionsStr.length - 1;
        final float fraction = maxIndex > 0 ? MathUtils.clamp((float) selectedIndex / (float) maxIndex, 0f, 1f) : 0f;
        final int steps = Math.max(0, optionsStr.length - 2);
        MaterialGlassSliderHost.sync(
                sliderHost,
                fraction,
                steps,
                isEnabled(),
                allowed,
                (f, finished) -> {
                    if (optionsStr == null || optionsStr.length <= 1) {
                        return;
                    }
                    final int newIndex = MathUtils.clamp(Math.round(f * (optionsStr.length - 1)), 0, optionsStr.length - 1);
                    if (newIndex != selectedIndex) {
                        selectedIndex = newIndex;
                        if (!customHaptics) {
                            AndroidUtilities.vibrateCursor(this);
                        }
                        if (callback != null) {
                            callback.onOptionSelected(newIndex);
                        }
                        invalidate();
                    }
                    if (finished && callback != null) {
                        callback.onTouchEnd();
                    }
                }
        );
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (sliderHost != null && MaterialGlassSliderHost.isActive(sliderHost)) {
            return event.getAction() == MotionEvent.ACTION_DOWN && event.getY() < AndroidUtilities.dp(36);
        }
        if (optionsStr == null || optionsStr.length == 0) {
            return false;
        }
        float x = event.getX();
        float y = event.getY();
        float indexTouch = MathUtils.clamp((x - sideSide + circleSize / 2f) / (lineSize + gapSize * 2 + circleSize), 0, optionsStr.length - 1);
        boolean isClose = Math.abs(indexTouch - Math.round(indexTouch)) < .35f;
        if (isClose) {
            indexTouch = Math.round(indexTouch);
        }
        if (minIndex != Integer.MIN_VALUE) {
            indexTouch = Math.max(indexTouch, minIndex);
        }
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            xTouchDown = x;
            yTouchDown = y;
            selectedIndexTouch = indexTouch;
            startMovingPreset = selectedIndex;
            startMoving = true;
            invalidate();
        } else if (event.getAction() == MotionEvent.ACTION_MOVE) {
            if (!moving) {
                if (Math.abs(xTouchDown - x) > Math.abs(yTouchDown - y)) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
            }
            if (startMoving) {
                if (Math.abs(xTouchDown - x) >= AndroidUtilities.touchSlop) {
                    moving = true;
                    startMoving = false;
                }
            }
            if (moving) {
                selectedIndexTouch = indexTouch;
                invalidate();
                if (Math.round(selectedIndexTouch) != selectedIndex && isClose) {
                    setOption(Math.round(selectedIndexTouch));
                }
            }
            invalidate();
        } else if (event.getAction() == MotionEvent.ACTION_UP || event.getAction() == MotionEvent.ACTION_CANCEL) {
            if (!moving) {
                selectedIndexTouch = indexTouch;
                if (event.getAction() == MotionEvent.ACTION_UP && Math.round(selectedIndexTouch) != selectedIndex) {
                    setOption(Math.round(selectedIndexTouch));
                }
            } else {
                if (selectedIndex != startMovingPreset) {
                    setOption(selectedIndex);
                }
            }
            if (callback != null) {
                callback.onTouchEnd();
            }
            startMoving = false;
            moving = false;
            invalidate();
            getParent().requestDisallowInterceptTouchEvent(false);
        }
        return true;
    }

    public void setCustomHaptics(boolean customHaptics) {
        this.customHaptics = customHaptics;
    }

    private void setOption(int index) {
        if (selectedIndex != index && !customHaptics) {
            AndroidUtilities.vibrateCursor(this);
        }
        selectedIndex = index;
        if (callback != null) {
            callback.onOptionSelected(index);
        }
        if (sliderHost != null && optionsStr != null && optionsStr.length > 1) {
            MaterialGlassSliderHost.syncValue(
                    sliderHost,
                    MathUtils.clamp((float) selectedIndex / (float) (optionsStr.length - 1), 0f, 1f)
            );
        }
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        circleSize = AndroidUtilities.dp(6);
        gapSize = AndroidUtilities.dp(2);
        sideSide = AndroidUtilities.dp(22);
        final int targetHeight = AndroidUtilities.dp(92);
        final int cy = targetHeight / 2 + AndroidUtilities.dp(14);
        final int marginH = Math.max(0, sideSide - AndroidUtilities.dp(12));
        final int topMargin = cy - AndroidUtilities.dp(24);
        if (sliderHost != null) {
            LayoutParams lp = (LayoutParams) sliderHost.getLayoutParams();
            if (lp.leftMargin != marginH || lp.rightMargin != marginH || lp.topMargin != topMargin || lp.height != AndroidUtilities.dp(48)) {
                lp.leftMargin = marginH;
                lp.rightMargin = marginH;
                lp.topMargin = topMargin;
                lp.height = AndroidUtilities.dp(48);
                lp.width = LayoutParams.MATCH_PARENT;
                lp.gravity = Gravity.TOP;
            }
        }
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(targetHeight, MeasureSpec.EXACTLY));
        int count = optionsStr != null ? optionsStr.length : 1;
        lineSize = (getMeasuredWidth() - circleSize * count - gapSize * 2 * (count - 1) - sideSide * 2) / Math.max(1, count - 1);
        // См. SeekBarView.onMeasure: у краёв экрана системный жест «назад»
        // забирает касание себе, и ползунок вместо перетаскивания закрывает экран.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            gestureExclusionRects.clear();
            gestureExclusionRects.add(new Rect(0, 0, AndroidUtilities.dp(80), getMeasuredHeight()));
            gestureExclusionRects.add(new Rect(getMeasuredWidth() - AndroidUtilities.dp(80), 0, getMeasuredWidth(), getMeasuredHeight()));
            setSystemGestureExclusionRects(gestureExclusionRects);
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        syncMaterialGlassSlider();
    }

    private final java.util.ArrayList<android.graphics.Rect> gestureExclusionRects = new java.util.ArrayList<>();

    /**
     * Material-слайдер включается только для
     * непрерывной шкалы без пунктира и без ограничения снизу.
     * У NagramX вместо булева флага три стиля (NaConfig.sliderStyle), MD3 — второй.
     */
    private boolean canUseMaterialSlider() {
        int sliderStyle = NaConfig.INSTANCE.getSliderStyle().Int();
        boolean m3 = sliderStyle == SeekBarView.SLIDER_STYLE_MD3;
        return m3
                && optionsStr != null && optionsStr.length > 1
                && dashedFrom < 0 && minIndex <= 0;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (optionsStr == null || optionsSizes == null) {
            return;
        }
        final boolean composeNow = LiquidGlassConfig.isMaterialGlassComposeEnabled();
        if (composeNow != lastMaterialGlassComposeEnabled && canUseMaterialGlassSlider()) {
            lastMaterialGlassComposeEnabled = composeNow;
            post(this::syncMaterialGlassSlider);
        }
        final boolean suppressTrack = sliderHost != null && MaterialGlassSliderHost.shouldSuppressCanvas(sliderHost);
        final boolean liquid = !suppressTrack
                && !composeNow
                && LiquidControls.enabled()
                && canUseMaterialGlassSlider();
        final boolean material = !suppressTrack && !liquid && canUseMaterialSlider();
        float selectedIndexAnimated = selectedIndexAnimatedHolder.set(selectedIndex);
        float movingAnimated = movingAnimatedHolder.set(moving ? 1 : 0);
        int cy = getMeasuredHeight() / 2 + AndroidUtilities.dp(14);

        for (int a = 0; a < optionsStr.length; a++) {
            int cx = sideSide + (lineSize + gapSize * 2 + circleSize) * a + circleSize / 2;
            float t = Math.max(0, 1f - Math.abs(a - selectedIndexAnimated));
            float ut = MathUtils.clamp(selectedIndexAnimated - a + 1f, 0, 1);
            int color = ColorUtils.blendARGB(getThemedColor(Theme.key_switchTrack), Theme.multAlpha(getThemedColor(Theme.key_switchTrackChecked), minIndex != Integer.MIN_VALUE && a <= minIndex ? .50f : 1.0f), ut);
            paint.setColor(color);
            linePaint.setColor(color);
            if (!suppressTrack && !material && !liquid) {
                canvas.drawCircle(cx, cy, AndroidUtilities.lerp(circleSize / 2, AndroidUtilities.dp(6), t), paint);
                if (a != 0) {
                    int x = cx - circleSize / 2 - gapSize - lineSize;
                    int width = lineSize;
                    if (dashedFrom != -1 && a - 1 >= dashedFrom) {
                        x += AndroidUtilities.dp(3);
                        width -= AndroidUtilities.dp(3);
                        int dash = width / AndroidUtilities.dp(13);
                        if (lastDash != dash) {
                            float gap = (width - dash * AndroidUtilities.dp(8)) / (float) (dash - 1);
                            linePaint.setPathEffect(new DashPathEffect(new float[]{AndroidUtilities.dp(6), gap}, 0));
                            lastDash = dash;
                        }
                        canvas.drawLine(x + AndroidUtilities.dp(1), cy, x + width - AndroidUtilities.dp(1), cy, linePaint);
                    } else {
                        float nt = MathUtils.clamp(1f - Math.abs(a - selectedIndexAnimated - 1), 0, 1);
                        float nct = MathUtils.clamp(1f - Math.min(Math.abs(a - selectedIndexAnimated), Math.abs(a - selectedIndexAnimated - 1)), 0, 1);
                        width -= AndroidUtilities.dp(3) * nct;
                        x += AndroidUtilities.dp(3) * nt;
                        canvas.drawRect(x, cy - AndroidUtilities.dp(1), x + width, cy + AndroidUtilities.dp(1), paint);
                    }
                }
            }
            int size = optionsSizes[a];
            String text = optionsStr[a];
            textPaint.setColor(ColorUtils.blendARGB(getThemedColor(Theme.key_windowBackgroundWhiteGrayText), getThemedColor(Theme.key_windowBackgroundWhiteBlueText), t));

            if (leftDrawables != null) {
                canvas.save();
                if (a == 0) {
                    canvas.translate(AndroidUtilities.dp(12), AndroidUtilities.dp(7.5f));
                } else if (a == optionsStr.length - 1) {
                    canvas.translate(getMeasuredWidth() - size - AndroidUtilities.dp(22) - AndroidUtilities.dp(10), AndroidUtilities.dp(20) - AndroidUtilities.dp(12.5f));
                } else {
                    canvas.translate(cx - size / 2 - AndroidUtilities.dp(10), AndroidUtilities.dp(20) - AndroidUtilities.dp(12.5f));
                }
                leftDrawables[a].setColorFilter(textPaint.getColor(), PorterDuff.Mode.MULTIPLY);
                leftDrawables[a].draw(canvas);
                canvas.restore();
                canvas.save();
                canvas.translate((leftDrawables[a].getIntrinsicWidth() / 2f) - AndroidUtilities.dp(a == 0 ? 3 : 2), 0);
            }

            if (a == 0) {
                canvas.drawText(text, AndroidUtilities.dp(22), AndroidUtilities.dp(20), textPaint);
            } else if (a == optionsStr.length - 1) {
                canvas.drawText(text, getMeasuredWidth() - size - AndroidUtilities.dp(22), AndroidUtilities.dp(20), textPaint);
            } else {
                canvas.drawText(text, cx - size / 2, AndroidUtilities.dp(20), textPaint);
            }

            if (leftDrawables != null) {
                canvas.restore();
            }
        }

        if (suppressTrack) {
            return;
        }
        float cx = sideSide + (lineSize + gapSize * 2 + circleSize) * selectedIndexAnimated + circleSize / 2;
        if (liquid) {
            drawLiquidSlider(canvas, cx, cy);
            return;
        }
        if (material) {
            drawMaterialSlider(canvas, cx, cy);
            return;
        }
        paint.setColor(ColorUtils.setAlphaComponent(getThemedColor(Theme.key_switchTrackChecked), 80));
        canvas.drawCircle(cx, cy, AndroidUtilities.dp(12 * movingAnimated), paint);
        paint.setColor(getThemedColor(Theme.key_switchTrackChecked));
        canvas.drawCircle(cx, cy, AndroidUtilities.dp(6), paint);
    }

    private void drawLiquidSlider(Canvas canvas, float thumbCx, int cy) {
        final float left = sideSide + circleSize / 2f;
        final float right = getMeasuredWidth() - sideSide - circleSize / 2f;
        if (right <= left) {
            return;
        }
        final float barHalfH = AndroidUtilities.dpf2(3f);
        final float top = cy - barHalfH;
        final float bottom = cy + barHalfH;
        final float trackR = barHalfH;
        final float active = liquidActiveHolder.set((moving || startMoving) ? 1f : 0f);
        final float a = Math.max(0f, Math.min(1f, active));
        final float scale = LiquidControls.SLIDER_REST_SCALE
                + (LiquidControls.SLIDER_ACTIVE_SCALE - LiquidControls.SLIDER_REST_SCALE) * a;
        final float fullHeight = AndroidUtilities.dp(28);
        final float thumbH = fullHeight * scale;
        final float thumbW = thumbH * 1.45f;
        final float clampedCx = Math.max(thumbW / 2f + 1f, Math.min(getMeasuredWidth() - thumbW / 2f - 1f, thumbCx));
        final int inactiveColor = getThemedColor(Theme.key_switchTrack);
        final int activeColor = getThemedColor(Theme.key_switchTrackChecked);
        final int tickColor = getThemedColor(Theme.key_windowBackgroundWhite);

        canvas.save();
        LiquidControls.clipOutThumb(canvas, clampedCx, cy, thumbW, thumbH);
        drawLiquidTrack(canvas, left, top, right, bottom, trackR, thumbCx, cy, inactiveColor, activeColor, tickColor);
        canvas.restore();

        if (liquidLens == null) {
            liquidLens = new LiquidControls.Lens();
        }
        LiquidControls.drawSliderThumb(
                canvas,
                clampedCx,
                cy,
                thumbW,
                thumbH,
                active,
                c -> drawLiquidTrack(c, left, top, right, bottom, trackR, thumbCx, cy, inactiveColor, activeColor, tickColor),
                liquidLens,
                getMeasuredWidth(),
                getMeasuredHeight()
        );
    }

    private void drawLiquidTrack(
            Canvas canvas,
            float left,
            float top,
            float right,
            float bottom,
            float trackR,
            float fillRight,
            int cy,
            int inactiveColor,
            int activeColor,
            int tickColor
    ) {
        liquidTrackRect.set(left, top, right, bottom);
        paint.setColor(inactiveColor);
        canvas.drawRoundRect(liquidTrackRect, trackR, trackR, paint);
        final float clampedFill = Math.max(left, Math.min(right, fillRight));
        if (clampedFill > left) {
            liquidFillRect.set(left, top, clampedFill, bottom);
            paint.setColor(activeColor);
            canvas.drawRoundRect(liquidFillRect, trackR, trackR, paint);
        }
        final float tickR = AndroidUtilities.dpf2(1.5f);
        paint.setColor(ColorUtils.setAlphaComponent(tickColor, 180));
        final int count = optionsStr.length;
        for (int i = 0; i < count; i++) {
            float tickCx = left + (right - left) * i / (float) (count - 1);
            canvas.drawCircle(tickCx, cy, tickR, paint);
        }
    }

    /**
     * MD3-слайдер с засечками. exteraGram встраивает com.google.android.material.slider.Slider
     * (MaterialSliderUiHelper.java:45-69): trackHeight 8dp, thumb 3x24dp, засечки радиусом 2dp,
     * haloRadius 0; зазор 6dp и внутренний угол 2dp — из темы Widget.Material3.Slider
     * (res/values/styles.xml:8902). Зависимости material в дереве нет, рисуем теми же числами.
     * Цвета — SlideChooseView.java:168-171: активная дорожка key_switchTrackChecked,
     * неактивная key_switchTrack, засечки key_windowBackgroundWhite.
     * Метод drawContent exteraGram не декомпилирован (831 инструкция), поэтому подписи
     * оставлены на прежних местах.
     */
    private void drawMaterialSlider(Canvas canvas, float thumbCx, int cy) {
        int thicknessDp = app.exteraless.appearance.AppearanceConfig.sliderThickness();
        if (thicknessDp <= 0) {
            thicknessDp = 8;
        }
        final float trackHeight = AndroidUtilities.dp(thicknessDp);
        final float thumbWidth = AndroidUtilities.dp(Math.max(3, Math.round(thicknessDp * 0.25f)));
        final float maxThumbHeight = Math.max(trackHeight + AndroidUtilities.dp(8), getMeasuredHeight() - AndroidUtilities.dp(6));
        final float thumbHeight = Math.min(maxThumbHeight, Math.max(trackHeight + AndroidUtilities.dp(12), AndroidUtilities.dp(Math.max(20, thicknessDp + 16))));
        final float gap = AndroidUtilities.dp(Math.max(2, Math.round(thicknessDp * 0.25f)));
        final float radius = trackHeight / 2f;
        final float thumbRadius = thumbWidth / 2f;
        final float tickRadius = AndroidUtilities.dp(Math.max(1.5f, Math.min(2.5f, thicknessDp * 0.16f)));

        final float left = sideSide + circleSize / 2f;
        final float right = getMeasuredWidth() - sideSide - circleSize / 2f;
        final float top = cy - trackHeight / 2f;
        final float bottom = cy + trackHeight / 2f;
        final float activeRight = thumbCx - thumbWidth / 2f - gap;
        final float inactiveLeft = thumbCx + thumbWidth / 2f + gap;

        if (materialRect == null) {
            materialRect = new RectF();
        }

        int accent = getThemedColor(Theme.key_switchTrackChecked);
        boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : !Theme.isCurrentThemeDay();

        int activeColor, inactiveColor, thumbColor, activeDotColor, inactiveDotColor;
        if (app.exteraless.appearance.AppearanceConfig.switchExpressiveColors()) {
            boolean resolvedFromMonet = false;
            if (resourcesProvider == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    && Theme.getActiveTheme() != null && Theme.getActiveTheme().isMonet()) {
                String suffix = isDark ? "_dark" : "_light";
                Integer mPrimary = tw.nekomimi.nekogram.helpers.MonetHelper.getColorOrNull("primary" + suffix);
                Integer mOnPrimary = tw.nekomimi.nekogram.helpers.MonetHelper.getColorOrNull("on_primary" + suffix);
                Integer mSecContainer = tw.nekomimi.nekogram.helpers.MonetHelper.getColorOrNull("secondary_container" + suffix);
                Integer mOnSecContainer = tw.nekomimi.nekogram.helpers.MonetHelper.getColorOrNull("on_secondary_container" + suffix);
                if (mPrimary != null && mSecContainer != null) {
                    activeColor = mPrimary | 0xFF000000;
                    inactiveColor = mSecContainer | 0xFF000000;
                    thumbColor = activeColor;
                    activeDotColor = mOnPrimary != null ? (mOnPrimary | 0xFF000000) : inactiveColor;
                    inactiveDotColor = mOnSecContainer != null ? (mOnSecContainer | 0xFF000000) : activeColor;
                    resolvedFromMonet = true;
                } else {
                    activeColor = accent;
                    inactiveColor = getThemedColor(Theme.key_switchTrack);
                    thumbColor = accent;
                    activeDotColor = inactiveColor;
                    inactiveDotColor = activeColor;
                }
            } else {
                activeColor = accent;
                inactiveColor = getThemedColor(Theme.key_switchTrack);
                thumbColor = accent;
                activeDotColor = inactiveColor;
                inactiveDotColor = activeColor;
            }
            if (!resolvedFromMonet) {
                com.google.android.material.color.utilities.DynamicScheme scheme =
                        app.exteraless.appearance.AppearanceConfig.createDynamicScheme(
                                app.exteraless.appearance.AppearanceConfig.monetPaletteStyle(),
                                com.google.android.material.color.utilities.Hct.fromInt(accent | 0xFF000000),
                                isDark,
                                0.0
                        );
                activeColor = scheme.getPrimary() | 0xFF000000;
                inactiveColor = scheme.getSecondaryContainer() | 0xFF000000;
                thumbColor = activeColor;
                activeDotColor = scheme.getOnPrimary() | 0xFF000000;
                inactiveDotColor = scheme.getOnSecondaryContainer() | 0xFF000000;
            }
        } else {
            activeColor = accent;
            inactiveColor = getThemedColor(Theme.key_switchTrack);
            thumbColor = accent;
            activeDotColor = getThemedColor(Theme.key_windowBackgroundWhite);
            inactiveDotColor = getThemedColor(Theme.key_windowBackgroundWhite);
        }

        // Draw active track (left pill)
        if (activeRight > left) {
            paint.setColor(activeColor);
            materialRect.set(left, top, activeRight, bottom);
            canvas.drawRoundRect(materialRect, radius, radius, paint);
        }

        // Draw inactive track (right pill)
        if (inactiveLeft < right) {
            paint.setColor(inactiveColor);
            materialRect.set(inactiveLeft, top, right, bottom);
            canvas.drawRoundRect(materialRect, radius, radius, paint);
        }

        // Draw discrete step dots
        final float innerLeft = left + radius;
        final float innerRight = right - radius;
        final float hideDistance = thumbWidth / 2f + gap + tickRadius + AndroidUtilities.dp(3);
        for (int a = 0; a < optionsStr.length; a++) {
            final float tickCx = innerLeft + (innerRight - innerLeft) * a / (float) (optionsStr.length - 1);
            if (Math.abs(tickCx - thumbCx) <= hideDistance
                    || (tickCx >= activeRight - AndroidUtilities.dp(3) && tickCx <= inactiveLeft + AndroidUtilities.dp(3))
                    || (a == 0 && thumbCx <= innerLeft + AndroidUtilities.dp(4))
                    || (a == optionsStr.length - 1 && thumbCx >= innerRight - AndroidUtilities.dp(4))) {
                continue;
            }
            if (tickCx < thumbCx) {
                paint.setColor(activeDotColor);
            } else {
                paint.setColor(inactiveDotColor);
            }
            canvas.drawCircle(tickCx, cy, tickRadius, paint);
        }

        // Draw vertical thumb bar (handle)
        paint.setColor(thumbColor);
        materialRect.set(thumbCx - thumbWidth / 2f, cy - thumbHeight / 2f, thumbCx + thumbWidth / 2f, cy + thumbHeight / 2f);
        canvas.drawRoundRect(materialRect, thumbRadius, thumbRadius, paint);
    }

    private void updateMaterialPath(RectF rect, float radiusLeft, float radiusRight) {
        materialPath.reset();
        materialPath.moveTo(rect.left + radiusLeft, rect.top);
        materialPath.lineTo(rect.right - radiusRight, rect.top);
        materialPath.quadTo(rect.right, rect.top, rect.right, rect.top + radiusRight);
        materialPath.lineTo(rect.right, rect.bottom - radiusRight);
        materialPath.quadTo(rect.right, rect.bottom, rect.right - radiusRight, rect.bottom);
        materialPath.lineTo(rect.left + radiusLeft, rect.bottom);
        materialPath.quadTo(rect.left, rect.bottom, rect.left, rect.bottom - radiusLeft);
        materialPath.lineTo(rect.left, rect.top + radiusLeft);
        materialPath.quadTo(rect.left, rect.top, rect.left + radiusLeft, rect.top);
        materialPath.close();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        accessibilityDelegate.onInitializeAccessibilityNodeInfoInternal(this, info);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        return super.performAccessibilityAction(action, arguments) || accessibilityDelegate.performAccessibilityActionInternal(this, action, arguments);
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    private int getThemedColor(int key) {
        return Theme.getColor(key, resourcesProvider);
    }


    public interface Callback {
        void onOptionSelected(int index);

        default void onTouchEnd() {

        }
    }
}

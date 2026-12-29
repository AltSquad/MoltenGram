package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.transition.ChangeBounds;
import android.transition.Transition;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.transition.TransitionValues;
import android.transition.Visibility;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.AnimationNotificationsLocker;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Adapters.FiltersView;
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable;

import java.util.ArrayList;

import me.vkryl.android.AnimatorUtils;
import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.FactorAnimator;
import java.util.HashSet;

@SuppressLint("ViewConstructor")
public class FragmentSearchField extends FrameLayout implements FactorAnimator.Target, Theme.Colorable {
    private app.exteraless.pillstack.PillStackController pillStackController;

    public void setPillStackController(app.exteraless.pillstack.PillStackController controller) {
        pillStackController = controller;
        if (pillStackController != null) {
            boolean closeVisible = isCloseButtonVisible();
            pillStackController.setTouchEnabled(!closeVisible);
            pillStackController.setVisibilityFactor(closeVisible ? 0f : (1f - animatorCloseIconVisible.getFloatValue()));
        }
    }

    public void updatePillStack(boolean animated) {
        if (pillStackController != null) {
            pillStackController.rebuildContents();
            checkUi_editTextPaddings();
            final View stackView = pillStackController.getStackView();
            if (stackView != null) {
                stackView.post(this::checkUi_editTextPaddings);
            }
        }
    }

    private static final int ANIMATOR_ID_CLOSE_BUTTON_VISIBLE = 0;
    private static final int ANIMATOR_ID_SEARCH_ICON_VISIBLE = 1;
    private static final int ANIMATOR_ID_SEARCH_FILTERS_WIDTH = 2;

    private final BoolAnimator animatorCloseIconVisible = new BoolAnimator(ANIMATOR_ID_CLOSE_BUTTON_VISIBLE, this, CubicBezierInterpolator.EASE_OUT_QUINT, 380, false);
    private final BoolAnimator animatorSearchIconVisible = new BoolAnimator(ANIMATOR_ID_SEARCH_ICON_VISIBLE, this, CubicBezierInterpolator.EASE_OUT_QUINT, 380, true);
    private final FactorAnimator animatorSearchFiltersWidth = new FactorAnimator(ANIMATOR_ID_SEARCH_FILTERS_WIDTH, this, AnimatorUtils.DECELERATE_INTERPOLATOR, 280);

    private final Theme.ResourcesProvider resourcesProvider;

    private final ImageView searchIcon;
    private final ImageView closeIcon;
    private final LinearLayout additionalIconsLayout;
    private boolean closeButtonForcedVisible;
    public final EditTextBoldCursor editText;
    private BlurredBackgroundDrawable blurredBackgroundDrawable;
    private View glassBackdropRoot;
    private View glassSourceRoot;
    private org.telegram.utils.glass.source.GlassSourceRenderNode glassSource;
    private float blurredBackgroundVisibility = 1f;

    public FragmentSearchField(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;

        editText = new EditTextBoldCursor(context) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                setPivotX(getPaddingLeft());
                setPivotY(getMeasuredHeight() / 2.0f);
            }

            @Override
            public boolean onKeyDown(int keyCode, KeyEvent event) {
                if (keyCode == KeyEvent.KEYCODE_DEL && editText.length() == 0 && hasRemovableFilters()) {
                    if (hasRemovableFilters()) {
                        FiltersView.MediaFilterData filterToRemove = currentSearchFilters.get(currentSearchFilters.size() - 1);
                        if (searchFiltersListener != null) {
                            searchFiltersListener.onSearchFilterCleared(filterToRemove);
                        }
                        removeSearchFilter(filterToRemove);
                    }
                    return true;
                }
                return super.onKeyDown(keyCode, event);
            }
        };
        editText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        editText.setTypeface(AndroidUtilities.regular());
        editText.setCursorWidth(1.5f);
        editText.setInputType(editText.getInputType() | InputType.TYPE_TEXT_VARIATION_FILTER);
        editText.setSingleLine(true);
        editText.setBackground(null);
        editText.setVerticalScrollBarEnabled(false);
        editText.setHorizontalScrollBarEnabled(false);
        editText.setPadding(dp(48), 0, dp(48), 0);
        editText.setClipToPadding(true);
        editText.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        editText.setGravity((LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL);
        editText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (!currentSearchFilters.isEmpty()) {
                    if (s.length() > 0 && selectedFilterIndex >= 0) {
                        selectedFilterIndex = -1;
                        onFiltersChanged();
                    }
                }
                checkCloseButtonVisible();
                app.exteraless.glass.MaterialGlassSearchHost.syncText(FragmentSearchField.this, s);
            }
        });
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            editText.setLocalePreferredLineHeightForMinimumUsed(false);
        }
        addView(editText, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL, 0, 0, 0, 0));

        searchIcon = new ImageView(context);
        searchIcon.setScaleType(ImageView.ScaleType.CENTER);
        searchIcon.setImageResource(R.drawable.outline_search_1_24);
        addView(searchIcon, LayoutHelper.createFrame(24, 24, Gravity.CENTER_VERTICAL | (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT), 12, 0, 12, 0));

        additionalIconsLayout = new LinearLayout(context);
        additionalIconsLayout.setOrientation(LinearLayout.HORIZONTAL);
        addView(additionalIconsLayout, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER_VERTICAL | (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT), 32, 0, 32, 0));

        closeIcon = new ImageView(context);
        closeIcon.setScaleType(ImageView.ScaleType.CENTER);
        closeIcon.setImageResource(R.drawable.miniplayer_close);
        closeIcon.setVisibility(GONE);
        closeIcon.setOnClickListener(v -> {
            if (hasRemovableFilters()) {
                if (searchFiltersListener != null) {
                    searchFiltersListener.hideActionMode();
                }
                for (int i = 0; i < currentSearchFilters.size(); i++) {
                    if (searchFiltersListener != null && currentSearchFilters.get(i).removable) {
                        searchFiltersListener.onSearchFilterCleared(currentSearchFilters.get(i));
                    }
                }
                clearSearchFilters();
            } else if (onCloseSearch != null) {
                onCloseSearch.run();
            } else {
                editText.getText().clear();
            }
        });
        addView(closeIcon, LayoutHelper.createFrame(24, 24, Gravity.CENTER_VERTICAL | (LocaleController.isRTL ? Gravity.LEFT : Gravity.RIGHT), 12, 0, 12, 0));

        searchFilterLayout = new LinearLayout(getContext()) {
            @Override
            protected void onLayout(boolean changed, int l, int t, int r, int b) {
                animatorSearchFiltersWidth.animateTo(getMeasuredWidth());
                super.onLayout(changed, l, t, r, b);
            }
        };
        searchFilterLayout.setOrientation(LinearLayout.HORIZONTAL);
        searchFilterLayout.setVisibility(View.VISIBLE);
        addView(searchFilterLayout, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 32, (LocaleController.isRTL ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL, 4, 0, 4, 0));

        setWillNotDraw(false);
        checkUi_editTextPaddings();
        updateColors();
        syncMaterialGlassSearch();
    }

    public void setGlassBackdropRoot(View root) {
        if (glassBackdropRoot != root) {
            glassBackdropRoot = root;
            syncMaterialGlassSearch();
        }
    }

    public void setGlassSource(org.telegram.utils.glass.source.GlassSourceRenderNode source) {
        if (glassSource != source) {
            glassSource = source;
            app.exteraless.glass.MaterialGlassSearchHost.setGlassSource(this, glassSource, glassSourceRoot);
        }
    }

    public void setGlassSourceRoot(View root) {
        if (glassSourceRoot != root) {
            glassSourceRoot = root;
            app.exteraless.glass.MaterialGlassSearchHost.setGlassSource(this, glassSource, glassSourceRoot);
        }
    }

    public void invalidateGlassBackdrop() {
        app.exteraless.glass.MaterialGlassSearchHost.invalidateBackdrop(this);
    }

    private void syncMaterialGlassSearch() {
        final boolean allowed = app.exteraless.glass.LiquidGlassConfig.glassMainHeader
                && !app.exteraless.glass.LiquidGlassConfig.frostedHeaders;
        final boolean active = app.exteraless.glass.MaterialGlassSearchHost.sync(
                this,
                glassBackdropRoot,
                editText.getText(),
                editText.getHint(),
                allowed,
                null,
                null
        );
        if (glassSource != null || glassSourceRoot != null) {
            app.exteraless.glass.MaterialGlassSearchHost.setGlassSource(this, glassSource, glassSourceRoot);
        }
        app.exteraless.glass.MaterialGlassSearchHost.setBlurredBackgroundVisibility(this, blurredBackgroundVisibility);
        editText.setVisibility(View.VISIBLE);
        searchIcon.setVisibility(View.VISIBLE);
        if (!active) {
            closeIcon.setVisibility(isCloseButtonVisible() ? View.VISIBLE : View.GONE);
        }
    }

    public void setHintText(CharSequence text, boolean animated) {
        editText.setHintText(text, animated);
        syncMaterialGlassSearch();
    }

    public void addAdditionalIcon(View icon) {
        additionalIconsLayout.addView(icon);
        syncMaterialGlassSearch();
    }

    private Drawable bg;

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        final boolean composeActive = app.exteraless.glass.MaterialGlassSearchHost.isActive(this);
        canvas.save();
        if (bg != null && (!composeActive || (blurredBackgroundDrawable != null && bg.getAlpha() > 0))) {
            bg.setBounds(
                getPaddingLeft(),
                getPaddingTop(),
                getWidth() - getPaddingRight(),
                getHeight() - getPaddingBottom()
            );
            bg.draw(canvas);
        }
        if (!composeActive && blurredBackgroundDrawable != null) {
            blurredBackgroundDrawable.setBounds(
                    getPaddingLeft() - dp(4),
                    getPaddingTop() - dp(4),
                    getWidth() - getPaddingRight() + dp(4),
                    (getHeight() - getPaddingBottom()) + dp(4));
            blurredBackgroundDrawable.draw(canvas);
        }
        super.dispatchDraw(canvas);
        canvas.restore();
    }

    public void setupBlurredBackground(BlurredBackgroundDrawable drawable) {
        drawable.setRadius(dp(20));
        drawable.setPadding(dp(4));
        blurredBackgroundDrawable = drawable;
    }

    public void setBlurredBackgroundVisibility(float visibility) {
        final float clamped = Math.max(0f, Math.min(1f, visibility));
        blurredBackgroundVisibility = clamped;
        final int alpha = (int) (255 * clamped);
        boolean changed = false;
        if (blurredBackgroundDrawable != null) {
            if (blurredBackgroundDrawable.getAlpha() != alpha) {
                blurredBackgroundDrawable.setAlpha(alpha);
                changed = true;
            }
        }
        if (bg != null) {
            if (bg.getAlpha() != (255 - alpha)) {
                bg.setAlpha(255 - alpha);
                changed = true;
            }
        }
        app.exteraless.glass.MaterialGlassSearchHost.setBlurredBackgroundVisibility(this, clamped);
        if (changed) {
            invalidate();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        checkUi_editTextPaddings();
    }

    private void checkUi_editTextPaddings() {
        final int filtersWidth = (int) animatorSearchFiltersWidth.getFactor() + dp(6); //searchFilterLayout.getWidth();
        final int pStart = Math.max(filtersWidth, dp(48));

        final View stackView = pillStackController != null ? pillStackController.getStackView() : null;
        final int stackWidth = (stackView != null && stackView.getVisibility() == View.VISIBLE)
                ? stackView.getMeasuredWidth()
                : 0;
        final boolean hasVisibleStack = stackWidth > 0;
        final float stackFactor = hasVisibleStack ? (1f - animatorCloseIconVisible.getFloatValue()) : 0f;
        final int rawStackEnd = hasVisibleStack ? (dp(6) + stackWidth + dp(4)) : 0;
        final int rawIconsShift = hasVisibleStack ? Math.max(0, rawStackEnd - dp(32)) : 0;
        final float appliedIconsShift = rawIconsShift * stackFactor;
        final int additionalWidth = additionalIconsLayout.getMeasuredWidth();
        final boolean hasAdditionalIcons = additionalWidth > 0;
        if (hasAdditionalIcons) {
            additionalIconsLayout.setTranslationX(LocaleController.isRTL ? appliedIconsShift : -appliedIconsShift);
        } else if (additionalIconsLayout.getTranslationX() != 0f) {
            additionalIconsLayout.setTranslationX(0f);
        }
        final int iconsReserve = hasAdditionalIcons
                ? Math.max(dp(48) + additionalWidth, dp(32) + additionalWidth + Math.round(appliedIconsShift) + dp(8))
                : dp(48);
        final int stackReserve = hasVisibleStack
                ? dp(6) + Math.round(stackWidth * stackFactor) + dp(10)
                : dp(48);
        final int pEnd = Math.max(iconsReserve, stackReserve);

        final int pLeft = LocaleController.isRTL ? pEnd : pStart;
        final int pRight = LocaleController.isRTL ? pStart : pEnd;

        AndroidUtilities.rectTmp2.set(
            pLeft, 0,
            editText.getMeasuredWidth() - pRight,
            editText.getMeasuredHeight()
        );
        editText.setClipBounds(AndroidUtilities.rectTmp2);
        editText.setPadding(pLeft, 0, pRight, 0);
    }

    public boolean isSectionBackground;
    public void setSectionBackground() {
        isSectionBackground = true;
        setPadding(dp(3), dp(3), dp(3), dp(3));
        updateColors();
    }

    private boolean isWhiteBackground;

    public void setWhiteBackground() {
        isWhiteBackground = true;
        updateColors();
    }

    @Override
    public void updateColors() {
        final boolean isDark = resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
        bg = isSectionBackground ?
            Theme.createRoundRectDrawableShadowed(dp(20), getThemedColor(Theme.key_windowBackgroundWhite)) :
            Theme.createRoundRectDrawable(dp(20), isWhiteBackground ? getThemedColor(Theme.key_windowBackgroundWhite) : getThemedColor(Theme.key_windowBackgroundWhiteBlackText, isDark ? 0.07f : 0.05f));
        if (bg != null && blurredBackgroundDrawable != null) {
            bg.setAlpha(255 - (int) (255 * blurredBackgroundVisibility));
        }
        searchIcon.setColorFilter(getThemedColor(Theme.key_windowBackgroundWhiteBlackText, 0.6f), PorterDuff.Mode.MULTIPLY);
        closeIcon.setColorFilter(getThemedColor(Theme.key_windowBackgroundWhiteBlackText, 0.6f), PorterDuff.Mode.MULTIPLY);
        closeIcon.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), 1, dp(17)));
        editText.setHintTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText, 0.5f));
        editText.setTextColor(getThemedColor(Theme.key_windowBackgroundWhiteBlackText));
        editText.setCursorColor(getThemedColor(Theme.key_groupcreate_cursor));
        if (blurredBackgroundDrawable != null) {
            blurredBackgroundDrawable.updateColors();
        }

        for (int i = 0, N = additionalIconsLayout.getChildCount(); i < N; i++) {
            final View view = additionalIconsLayout.getChildAt(i);
            if (view instanceof ActionBarMenuItem) {
                final ActionBarMenuItem item = (ActionBarMenuItem) view;
                if (item.getIconView() != null) {
                    item.getIconView().setColorFilter(getThemedColor(Theme.key_windowBackgroundWhiteBlackText, 0.6f), PorterDuff.Mode.MULTIPLY);
                }
                view.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), 1, dp(17)));
            }
        }

        for (int i = 0, N = searchFilterLayout.getChildCount(); i < N; i++) {
            if (searchFilterLayout.getChildAt(i) instanceof ActionBarMenuItem.SearchFilterView) {
                ((ActionBarMenuItem.SearchFilterView) searchFilterLayout.getChildAt(i)).updateColors();
            }
        }

        if (pillStackController != null) {
            pillStackController.updateColors();
        }
        syncMaterialGlassSearch();

        invalidate();
    }
    @Override
    public void addColorKeys(HashSet<Integer> colors) {
        colors.add(Theme.key_windowBackgroundWhite);
        colors.add(Theme.key_windowBackgroundWhiteBlackText);
        colors.add(Theme.key_listSelector);
        colors.add(Theme.key_groupcreate_cursor);
    }

    private int getThemedColor(int key) {
        return Theme.getColor(key, resourcesProvider);
    }

    private int getThemedColor(int key, float alpha) {
        return Theme.multAlpha(getThemedColor(key), alpha);
    }

    private Runnable onCloseSearch;

    public void setCloseButtonOnClickListener(Runnable onCloseSearch) {
        this.onCloseSearch = onCloseSearch;
    }

    public void setCloseButtonVisible(boolean visible) {
        closeButtonForcedVisible = visible;
        checkCloseButtonVisible();
    }

    public boolean isCloseButtonVisible() {
        return closeButtonForcedVisible || (editText != null && editText.length() > 0) || !currentSearchFilters.isEmpty();
    }

    public float getCloseButtonVisibilityFactor() {
        return animatorCloseIconVisible.getFloatValue();
    }

    private long closeButtonHideDuration = -1;

    /** A quicker fade for the clear button when it hides (e.g. as search closes); showing keeps the usual timing. */
    public void setCloseButtonHideDuration(long duration) {
        closeButtonHideDuration = duration;
    }

    private void checkCloseButtonVisible() {
        final boolean visible = isCloseButtonVisible();
        if (closeButtonHideDuration > 0 && visible != animatorCloseIconVisible.getValue()) {
            animatorCloseIconVisible.setDuration(visible ? 380 : closeButtonHideDuration);
            animatorCloseIconVisible.setInterpolator(visible ? CubicBezierInterpolator.EASE_OUT_QUINT : CubicBezierInterpolator.EASE_OUT);
        }
        animatorCloseIconVisible.setValue(visible, true);
        if (pillStackController != null) {
            pillStackController.setTouchEnabled(!visible);
            if (!animatorCloseIconVisible.isAnimating()) {
                pillStackController.setVisibilityFactor(visible ? 0f : (1f - animatorCloseIconVisible.getFloatValue()));
            }
        }
    }

    @Override
    public void onFactorChanged(int id, float factor, float fraction, FactorAnimator callee) {
        if (id == ANIMATOR_ID_CLOSE_BUTTON_VISIBLE) {
            FragmentFloatingButton.setAnimatedVisibility(closeIcon, factor);
            closeIcon.setRotation((1 - factor) * 90);
            if (pillStackController != null) {
                pillStackController.setVisibilityFactor(1f - factor);
            }
            checkUi_editTextPaddings();
        } else if (id == ANIMATOR_ID_SEARCH_ICON_VISIBLE) {
            FragmentFloatingButton.setAnimatedVisibility(searchIcon, factor);
        } else if (id == ANIMATOR_ID_SEARCH_FILTERS_WIDTH) {
            checkUi_editTextPaddings();
        }
    }


    public interface SearchFiltersListener {
        void onSearchFilterCleared(FiltersView.MediaFilterData filterData);
        void hideActionMode();
    }

    private final AnimationNotificationsLocker notificationsLocker = new AnimationNotificationsLocker();
    private final ArrayList<FiltersView.MediaFilterData> currentSearchFilters = new ArrayList<>();
    private final LinearLayout searchFilterLayout;
    private SearchFiltersListener searchFiltersListener;
    private int selectedFilterIndex;

    private boolean hasRemovableFilters() {
        if (currentSearchFilters.isEmpty()) {
            return false;
        }
        for (int i = 0; i < currentSearchFilters.size(); i++) {
            if (currentSearchFilters.get(i).removable) {
                return true;
            }
        }
        return false;
    }

    public void setSearchFiltersListener(SearchFiltersListener searchFiltersListener) {
        this.searchFiltersListener = searchFiltersListener;
    }

    public void addSearchFilter(FiltersView.MediaFilterData filter) {
        currentSearchFilters.add(filter);
        if (true /*searchContainer.getTag() != null*/) {
            selectedFilterIndex = currentSearchFilters.size() - 1;
        }
        onFiltersChanged();
    }

    public void removeSearchFilter(FiltersView.MediaFilterData filter) {
        if (!filter.removable) {
            return;
        }
        currentSearchFilters.remove(filter);
        if (selectedFilterIndex < 0 || selectedFilterIndex > currentSearchFilters.size() - 1) {
            selectedFilterIndex = currentSearchFilters.size() - 1;
        }
        onFiltersChanged();
        if (searchFiltersListener != null) {
            searchFiltersListener.hideActionMode();
        }
    }

    public void clearSearchFiltersWithCallback() {
        if (!currentSearchFilters.isEmpty()) {
            if (searchFiltersListener != null) {
                for (int i = 0; i < currentSearchFilters.size(); i++) {
                    if ( currentSearchFilters.get(i).removable) {
                        searchFiltersListener.onSearchFilterCleared(currentSearchFilters.get(i));
                    }
                }
            }
//                clearSearchFilters();
        }
    }

    public void clearSearchFilters() {
        for (int i = 0; i < currentSearchFilters.size(); i++) {
            if (currentSearchFilters.get(i).removable) {
                currentSearchFilters.remove(i);
                i--;
            }
        }
        onFiltersChanged();
    }

    private void onFiltersChanged() {
        final boolean visible = !currentSearchFilters.isEmpty();

        animatorSearchIconVisible.setValue(!visible, true);


        ArrayList<FiltersView.MediaFilterData> localFilters = new ArrayList<>(currentSearchFilters);

        if (true /*searchContainer != null && searchContainer.getTag() != null*/) {
            TransitionSet transition = new TransitionSet();
            ChangeBounds changeBounds = new ChangeBounds();
            changeBounds.setDuration(150);
            transition.addTransition(new Visibility() {
                @Override
                public Animator onAppear(ViewGroup sceneRoot, View view, TransitionValues startValues, TransitionValues endValues) {
                    if (view instanceof ActionBarMenuItem.SearchFilterView) {
                        AnimatorSet set = new AnimatorSet();
                        set.playTogether(
                                ObjectAnimator.ofFloat(view, View.ALPHA, 0, 1f),
                                ObjectAnimator.ofFloat(view, View.SCALE_X, 0.5f, 1f),
                                ObjectAnimator.ofFloat(view, View.SCALE_Y, 0.5f, 1f)
                        );
                        set.setInterpolator(CubicBezierInterpolator.DEFAULT);
                        return set;
                    }
                    return ObjectAnimator.ofFloat(view, View.ALPHA, 0, 1f);
                }
                @Override
                public Animator onDisappear(ViewGroup sceneRoot, View view, TransitionValues startValues, TransitionValues endValues) {
                    if (view instanceof ActionBarMenuItem.SearchFilterView) {
                        AnimatorSet set = new AnimatorSet();
                        set.playTogether(
                                ObjectAnimator.ofFloat(view, View.ALPHA, view.getAlpha(), 0f),
                                ObjectAnimator.ofFloat(view, View.SCALE_X,  view.getScaleX(), 0.5f),
                                ObjectAnimator.ofFloat(view, View.SCALE_Y,  view.getScaleX(), 0.5f)
                        );
                        set.setInterpolator(CubicBezierInterpolator.DEFAULT);
                        return set;
                    }
                    return ObjectAnimator.ofFloat(view, View.ALPHA, 1f, 0);
                }
            }.setDuration(150)).addTransition(changeBounds);
            transition.setOrdering(TransitionSet.ORDERING_TOGETHER);
            transition.setInterpolator(CubicBezierInterpolator.EASE_OUT);
            transition.addListener(new Transition.TransitionListener() {
                @Override
                public void onTransitionStart(Transition transition) {
                    notificationsLocker.lock();
                }

                @Override
                public void onTransitionEnd(Transition transition) {
                    notificationsLocker.unlock();
                }

                @Override
                public void onTransitionCancel(Transition transition) {
                    notificationsLocker.unlock();
                }

                @Override
                public void onTransitionPause(Transition transition) {

                }

                @Override
                public void onTransitionResume(Transition transition) {

                }
            });
            TransitionManager.beginDelayedTransition(searchFilterLayout, transition);
        }


        for (int i = 0; i < searchFilterLayout.getChildCount(); i++) {
            boolean removed = localFilters.remove(((ActionBarMenuItem.SearchFilterView) searchFilterLayout.getChildAt(i)).getFilter());
            if (!removed) {
                searchFilterLayout.removeViewAt(i);
                i--;
            }
        }

        for (int i = 0; i < localFilters.size(); i++) {
            FiltersView.MediaFilterData filter = localFilters.get(i);
            ActionBarMenuItem.SearchFilterView searchFilterView;
            if (filter.reaction != null) {
                searchFilterView = new ActionBarMenuItem.ReactionFilterView(getContext(), resourcesProvider, false);
            } else {
                searchFilterView = new ActionBarMenuItem.SearchFilterView(getContext(), resourcesProvider, false);
            }

            searchFilterView.setGlass();
            searchFilterView.setData(filter);
            searchFilterView.setOnClickListener(view -> {
                int index = currentSearchFilters.indexOf(searchFilterView.getFilter());
                if (selectedFilterIndex != index) {
                    selectedFilterIndex = index;
                    onFiltersChanged();
                    return;
                }
                if (searchFilterView.getFilter().removable) {
                    if (!searchFilterView.isSelectedForDelete()) {
                        searchFilterView.setSelectedForDelete(true);
                    } else {
                        FiltersView.MediaFilterData filterToRemove = searchFilterView.getFilter();
                        removeSearchFilter(filterToRemove);


                        if (searchFiltersListener != null) {
                            searchFiltersListener.onSearchFilterCleared(filterToRemove);
                        }
                    }
                }
            });
            searchFilterLayout.addView(searchFilterView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.MATCH_PARENT, 0, LocaleController.isRTL ? 6 : 0, 0, LocaleController.isRTL ? 0 : 6, 0));
        }


        for (int i = 0; i < searchFilterLayout.getChildCount(); i++) {
            ((ActionBarMenuItem.SearchFilterView) searchFilterLayout.getChildAt(i)).setExpanded(i == selectedFilterIndex);
        }
        searchFilterLayout.setTag(visible ? 1 : null);
        checkCloseButtonVisible();
    }
}

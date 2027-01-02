/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.ui.predictiveback;

import android.view.View;
import android.view.ViewTreeObserver;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import androidx.annotation.RequiresApi;

import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarLayout;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.INavigationLayout;
import org.telegram.ui.DialogsActivity;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.MainTabsActivity;

import java.lang.ref.WeakReference;
import java.util.function.BooleanSupplier;

@RequiresApi(33)
public final class PredictiveBackNavigationHelper implements ViewTreeObserver.OnPreDrawListener,
        ViewTreeObserver.OnWindowFocusChangeListener {

    private static WeakReference<PredictiveBackNavigationHelper> activeInstance;

    private final LaunchActivity activity;
    private final View decorView;
    private final OnBackInvokedCallback callback;
    private final BooleanSupplier canUseSystemBack;
    private boolean registered;
    private boolean gestureInProgress;
    private boolean detached;

    public PredictiveBackNavigationHelper(LaunchActivity activity, OnBackInvokedCallback callback, BooleanSupplier isSwitchingAccount) {
        this.activity = activity;
        this.decorView = activity.getWindow().getDecorView();
        this.callback = callback;
        this.canUseSystemBack = () -> !isSwitchingAccount.getAsBoolean() && canUseSystemBack(activity);
        activeInstance = new WeakReference<>(this);
        decorView.getViewTreeObserver().addOnPreDrawListener(this);
        decorView.getViewTreeObserver().addOnWindowFocusChangeListener(this);
        update();
    }

    private static boolean canUseSystemBack(LaunchActivity activity) {
        INavigationLayout layout = activity.getActionBarLayout();
        if (!(layout instanceof ActionBarLayout)) {
            return false;
        }
        ActionBarLayout actionBarLayout = (ActionBarLayout) layout;
        if (actionBarLayout.getFragmentStack().size() != 1
                || actionBarLayout.isTransitionAnimationInProgress()
                || actionBarLayout.isInPreviewMode()
                || hasFragments(activity.getLayersActionBarLayout())
                || hasFragments(activity.getRightActionBarLayout())
                || !activity.onBackPressed(false)) {
            return false;
        }
        BaseFragment fragment = layout.getLastFragment();
        if (fragment == null || fragment.hasShownSheet()) {
            return false;
        }
        ActionBar actionBar = fragment.getActionBar();
        if (actionBar != null && (actionBar.isActionModeShowed() || actionBar.isSearchFieldVisible())) {
            return false;
        }
        if (fragment instanceof MainTabsActivity) {
            MainTabsActivity tabsActivity = (MainTabsActivity) fragment;
            BaseFragment visible = tabsActivity.getCurrentVisibleFragment();
            return visible instanceof DialogsActivity
                    && canDialogsUseSystemBack((DialogsActivity) visible)
                    && tabsActivity.onBackPressed(false);
        }
        return fragment instanceof DialogsActivity && canDialogsUseSystemBack((DialogsActivity) fragment);
    }

    private static boolean canDialogsUseSystemBack(DialogsActivity fragment) {
        if (fragment.fragmentView == null || fragment.hasShownSheet()) {
            return false;
        }
        ActionBar actionBar = fragment.getActionBar();
        if (actionBar != null && (actionBar.isActionModeShowed() || actionBar.isSearchFieldVisible())) {
            return false;
        }
        return fragment.onBackPressed(false);
    }

    private static boolean hasFragments(INavigationLayout layout) {
        return layout != null && !layout.getFragmentStack().isEmpty();
    }

    public static void invalidate() {
        WeakReference<PredictiveBackNavigationHelper> ref = activeInstance;
        PredictiveBackNavigationHelper helper = ref != null ? ref.get() : null;
        if (helper != null) {
            helper.update();
        }
    }

    public void setGestureInProgress(boolean inProgress) {
        gestureInProgress = inProgress;
        if (!inProgress) {
            decorView.post(this::update);
        }
    }

    private void update() {
        if (detached || gestureInProgress || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        boolean shouldRegister = !canUseSystemBack.getAsBoolean();
        if (registered == shouldRegister) {
            return;
        }
        if (shouldRegister) {
            activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
        } else {
            activity.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(callback);
        }
        registered = shouldRegister;
    }

    @Override
    public boolean onPreDraw() {
        update();
        return true;
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        if (hasFocus) update();
    }

    public void detach() {
        detached = true;
        if (activeInstance != null && activeInstance.get() == this) {
            activeInstance = null;
        }
        ViewTreeObserver observer = decorView.getViewTreeObserver();
        if (observer.isAlive()) {
            observer.removeOnPreDrawListener(this);
            observer.removeOnWindowFocusChangeListener(this);
        }
        if (registered) {
            activity.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(callback);
            registered = false;
        }
    }
}

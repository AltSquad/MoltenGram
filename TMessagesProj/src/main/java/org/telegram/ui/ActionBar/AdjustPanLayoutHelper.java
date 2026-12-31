package org.telegram.ui.ActionBar;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.graphics.Insets;
import android.os.CancellationSignal;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimation;
import android.view.WindowInsetsAnimationControlListener;
import android.view.WindowInsetsAnimationController;
import android.view.WindowInsetsController;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import androidx.core.view.WindowInsetsCompat;
import org.telegram.ui.recyclerview.ChatListItemAnimator;



import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.AnimationNotificationsLocker;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class AdjustPanLayoutHelper {

    public static boolean USE_ANDROID11_INSET_ANIMATOR = false;
    private boolean useInsetsAnimator;

    public final static Interpolator keyboardInterpolator = ChatListItemAnimator.DEFAULT_INTERPOLATOR;
    public final static long keyboardDuration = 250;

    private final View parent;
    private View resizableViewToSet;

    private ViewGroup contentView;
    private View resizableView;
    private boolean usingInsetAnimator = false;
    private boolean animationInProgress;
    private Object interactiveImeController;
    private CancellationSignal interactiveImeCancelSignal;
    private boolean interactiveImeRequested;
    private boolean interactiveImeActive;
    private int interactiveImeShownBottom;
    private int interactiveImeHiddenBottom;
    private int interactiveImeCurrentBottom;
    private static final long TRANSIENT_ZERO_IME_SUPPRESS_MS = 200L;
    private int interactiveImeLastDy;
    private int controlSessionId;
    private long suppressZeroImeUntilMs;
    private boolean needDelay;
    private Runnable delayedAnimationRunnable = new Runnable() {
        @Override
        public void run() {
            if (animator != null && !animator.isRunning()) {
                animator.start();
            }
        }
    };

    public View getAdjustingParent() {
        return parent;
    }

    public View getAdjustingContentView() {
        return contentView;
    }

    int previousHeight = -1;
    int previousContentHeight = -1;
    int previousStartOffset = -1;

    View parentForListener;
    ValueAnimator animator;

    AnimationNotificationsLocker notificationsLocker = new AnimationNotificationsLocker();

    ArrayList<View> viewsToHeightSet = new ArrayList<>();
    protected float keyboardSize;

    boolean checkHierarchyHeight;

    float from, to;
    boolean inverse;
    boolean isKeyboardVisible;
    long startAfter;

    ViewTreeObserver.OnPreDrawListener onPreDrawListener = new ViewTreeObserver.OnPreDrawListener() {
        @Override
        public boolean onPreDraw() {
            if (interactiveImeActive) {
                return true;
            }
            int contentHeight = parent.getHeight();
            if (contentHeight - startOffset() == previousHeight - previousStartOffset || contentHeight == previousHeight || animator != null) {
                if (animator == null) {
                    previousHeight = contentHeight;
                    previousContentHeight = contentView.getHeight();
                    previousStartOffset = startOffset();
                    usingInsetAnimator = false;
                }
                return true;
            }

            if (!heightAnimationEnabled() || Math.abs(previousHeight - contentHeight) < AndroidUtilities.dp(20)) {
                previousHeight = contentHeight;
                previousContentHeight = contentView.getHeight();
                previousStartOffset = startOffset();
                usingInsetAnimator = false;
                return true;
            }

            if (previousHeight != -1 && previousContentHeight == contentView.getHeight()) {
                isKeyboardVisible = contentHeight < contentView.getBottom();
                animateHeight(previousHeight, contentHeight, isKeyboardVisible);
                previousHeight = contentHeight;
                previousContentHeight = contentView.getHeight();
                previousStartOffset = startOffset();
                return false;
            }

            previousHeight = contentHeight;
            previousContentHeight = contentView.getHeight();
            previousStartOffset = startOffset();
            return false;
        }
    };

    private void animateHeight(int previousHeight, int contentHeight, boolean isKeyboardVisible) {
        if (ignoreOnce) {
            ignoreOnce = false;
            return;
        }
        if (!enabled) {
            return;
        }
        startTransition(previousHeight, contentHeight, isKeyboardVisible);
        animator.addUpdateListener(animation -> {
            if (!usingInsetAnimator) {
                updateTransition((float) animation.getAnimatedValue());
            }
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (!usingInsetAnimator) {
                    stopTransition();
                }
            }
        });
        animator.setDuration(keyboardDuration);
        animator.setInterpolator(keyboardInterpolator);

        notificationsLocker.lock();
        if (needDelay) {
            needDelay = false;
            startAfter = SystemClock.elapsedRealtime() + 100;
            AndroidUtilities.runOnUIThread(delayedAnimationRunnable, 100);
        } else {
            animator.start();
            startAfter = -1;
        }
    }

    public boolean showingKeyboard;
    public void startTransition(int previousHeight, int contentHeight, boolean isKeyboardVisible) {
        if (animator != null) {
            animator.cancel();
        }

        int startOffset = startOffset();
        getViewsToSetHeight(parent);
        int additionalContentHeight = 0;
        if (checkHierarchyHeight) {
            ViewParent viewParent = parent.getParent();
            if (viewParent instanceof View) {
                additionalContentHeight = ((View) viewParent).getHeight() - contentHeight;
            }
        }
        int bottomTabsHeight = 0;
        if (LaunchActivity.instance != null && LaunchActivity.instance.getBottomSheetTabs() != null) {
            bottomTabsHeight += LaunchActivity.instance.getBottomSheetTabs().getExpandedHeight();
        }
        if (applyTranslation()) setViewHeight(Math.max(previousHeight, contentHeight + additionalContentHeight + bottomTabsHeight));
        resizableView.requestLayout();

        onTransitionStart(isKeyboardVisible, previousHeight, contentHeight);

        float dy = contentHeight - previousHeight;
        keyboardSize = Math.abs(dy);

        animationInProgress = true;
        showingKeyboard = contentHeight <= previousHeight;
        if (contentHeight > previousHeight) {
            dy -= startOffset;
            if (applyTranslation()) parent.setTranslationY(-dy);
            onPanTranslationUpdate(dy, 1f, isKeyboardVisible);
            from = -dy;
            to = -bottomTabsHeight;
            inverse = true;
        } else {
            if (applyTranslation()) parent.setTranslationY(previousStartOffset);
            onPanTranslationUpdate(-previousStartOffset, 0f, isKeyboardVisible);
            to = -previousStartOffset;
            from = dy;
            inverse = false;
        }
        animator = ValueAnimator.ofFloat(0, 1);
        usingInsetAnimator = false;
    }

    public void updateTransition(float t) {
        if (inverse) {
            t = 1f - t;
        }
        float y = (int) (from * t + to * (1f - t));
        if (applyTranslation()) parent.setTranslationY(y);
        onPanTranslationUpdate(-y, t, isKeyboardVisible);
    }

    public void stopTransition() {
        if (animator != null) {
            animator.cancel();
        }
        animationInProgress = false;
        usingInsetAnimator = false;
        notificationsLocker.unlock();
        animator = null;
        setViewHeight(ViewGroup.LayoutParams.MATCH_PARENT);
        viewsToHeightSet.clear();
        resizableView.requestLayout();
        onPanTranslationUpdate(0, isKeyboardVisible ? 1f : 0f, isKeyboardVisible);
        if (applyTranslation()) parent.setTranslationY(0);
        onTransitionEnd();
    }
    public void stopTransition(float t, boolean isKeyboardVisible) {
        if (animator != null) {
            animator.cancel();
        }
        animationInProgress = false;
        notificationsLocker.unlock();
        animator = null;
        setViewHeight(ViewGroup.LayoutParams.MATCH_PARENT);
        viewsToHeightSet.clear();
        resizableView.requestLayout();
        onPanTranslationUpdate(0, t, this.isKeyboardVisible = isKeyboardVisible);
        if (applyTranslation()) parent.setTranslationY(0);
        onTransitionEnd();
    }

    public void setViewHeight(int height) {
        for (int i = 0; i < viewsToHeightSet.size(); i++) {
            viewsToHeightSet.get(i).getLayoutParams().height = height;
            viewsToHeightSet.get(i).requestLayout();
        }
    }

    protected int startOffset() {
        return 0;
    }

    public void getViewsToSetHeight(View parent) {
        viewsToHeightSet.clear();
        View v = parent;
        while (v != null) {
            viewsToHeightSet.add(v);
            if (v == resizableView) {
                return;
            }
            if (v.getParent() instanceof View) {
                v = (View) v.getParent();
            } else {
                v = null;
            }
        }
    }

    public AdjustPanLayoutHelper(View parent) {
        this(parent, USE_ANDROID11_INSET_ANIMATOR);
    }

    public AdjustPanLayoutHelper(View parent, boolean useInsetsAnimator) {
        this.useInsetsAnimator = useInsetsAnimator;
        this.parent = parent;
        AndroidUtilities.runOnUIThread(this::onAttach);
    }

    public void onAttach() {
        onDetach();
        Context context = parent.getContext();
        Activity activity = getActivity(context);
        if (activity != null) {
            ViewGroup decorView = (ViewGroup) activity.getWindow().getDecorView();
            contentView = decorView.findViewById(Window.ID_ANDROID_CONTENT);
        }
        resizableView = findResizableView(parent);
        if (resizableView != null) {
            parentForListener = resizableView;
            resizableView.getViewTreeObserver().addOnPreDrawListener(onPreDrawListener);
        }
        if (useInsetsAnimator && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            setupNewCallback();
        }
    }

    private Activity getActivity(Context context) {
        if (context instanceof Activity) {
            return (Activity) context;
        } else if (context instanceof ContextThemeWrapper) {
            return getActivity(((ContextThemeWrapper) context).getBaseContext());
        }
        return null;
    }

    private View findResizableView(View parent) {
        if (resizableViewToSet != null) {
            return resizableViewToSet;
        }
        View view = parent;
        while (view != null) {
            if (view.getParent() instanceof DrawerLayoutContainer) {
                return view;
            }
            if (view.getParent() instanceof View) {
                view = (View) view.getParent();
            } else {
                return null;
            }
        }
        return null;
    }

    public void onDetach() {
        cancelInteractiveImeDismiss();
        if (animator != null) {
            animator.cancel();
        }
        if (parentForListener != null) {
            parentForListener.getViewTreeObserver().removeOnPreDrawListener(onPreDrawListener);
            parentForListener = null;
        }
        if (parent != null && useInsetsAnimator && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            parent.setWindowInsetsAnimationCallback(null);
        }
    }

    private boolean enabled = true;
    public void setEnabled(boolean value) {
        this.enabled = value;
    }

    private boolean ignoreOnce;
    public void ignoreOnce() {
        ignoreOnce = true;
    }

    protected boolean heightAnimationEnabled() {
        return true;
    }
    protected boolean applyTranslation() {
        return true;
    }

    public void OnPanTranslationUpdate(float y, float progress, boolean keyboardVisible) {
        onPanTranslationUpdate(y, progress, keyboardVisible);
    }
    public void OnTransitionStart(boolean keyboardVisible, int contentHeight) {
        onTransitionStart(keyboardVisible, contentHeight);
    }
    public void OnTransitionEnd() {
        onTransitionEnd();
    }

    protected void onPanTranslationUpdate(float y, float progress, boolean keyboardVisible) {

    }

    protected void onTransitionStart(boolean keyboardVisible, int previousHeight, int contentHeight) {
        onTransitionStart(keyboardVisible, contentHeight);
    }

    protected void onTransitionStart(boolean keyboardVisible, int contentHeight) {

    }

    protected void onTransitionEnd() {

    }

    public void setResizableView(FrameLayout windowView) {
        resizableViewToSet = windowView;
    }

    public boolean animationInProgress() {
        return animationInProgress;
    }

    public void setCheckHierarchyHeight(boolean checkHierarchyHeight) {
        this.checkHierarchyHeight = checkHierarchyHeight;
    }

    public void delayAnimation() {
       needDelay = true;
    }

    public void runDelayedAnimation() {
        AndroidUtilities.cancelRunOnUIThread(delayedAnimationRunnable);
        delayedAnimationRunnable.run();
    }

    public boolean isInteractiveImeActive() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return false;
        }
        return interactiveImeActive && interactiveImeController instanceof WindowInsetsAnimationController;
    }

    public boolean isTransientZeroImeSuppressed() {
        return SystemClock.elapsedRealtime() < suppressZeroImeUntilMs;
    }

    public boolean startInteractiveImeDismiss(@NonNull View targetView) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !enabled || parent == null || !parent.isAttachedToWindow()) {
            return false;
        }
        if (interactiveImeRequested || isInteractiveImeActive()) {
            return true;
        }
        WindowInsets rootInsets = targetView.getRootWindowInsets();
        if (rootInsets == null) {
            rootInsets = parent.getRootWindowInsets();
        }
        if (rootInsets == null || !rootInsets.isVisible(WindowInsets.Type.ime())) {
            return false;
        }
        WindowInsetsController insetsController = targetView.getWindowInsetsController();
        if (insetsController == null) {
            insetsController = parent.getWindowInsetsController();
        }
        if (insetsController == null) {
            return false;
        }
        final int sessionId = ++controlSessionId;
        final CancellationSignal signal = new CancellationSignal();
        interactiveImeCancelSignal = signal;
        interactiveImeRequested = true;
        interactiveImeLastDy = 0;
        try {
            insetsController.controlWindowInsetsAnimation(
                WindowInsets.Type.ime(),
                -1L,
                new LinearInterpolator(),
                signal,
                new WindowInsetsAnimationControlListener() {
                    @Override
                    public void onReady(@NonNull WindowInsetsAnimationController controller, int types) {
                        if (sessionId != controlSessionId || signal.isCancelled() || interactiveImeCancelSignal != signal || !controller.isReady()) {
                            try {
                                controller.finish(true);
                            } catch (IllegalStateException ignored) {
                            }
                            return;
                        }
                        int shown = controller.getShownStateInsets().bottom;
                        int hidden = controller.getHiddenStateInsets().bottom;
                        if (shown <= hidden) {
                            clearInteractiveImeState();
                            try {
                                controller.finish(false);
                            } catch (IllegalStateException ignored) {
                            }
                            return;
                        }
                        interactiveImeController = controller;
                        interactiveImeShownBottom = shown;
                        interactiveImeHiddenBottom = hidden;
                        interactiveImeCurrentBottom = controller.getCurrentInsets().bottom;
                        interactiveImeActive = true;
                    }

                    @Override
                    public void onFinished(@NonNull WindowInsetsAnimationController controller) {
                        if (sessionId == controlSessionId && interactiveImeController == controller) {
                            clearInteractiveImeState();
                        }
                    }

                    @Override
                    public void onCancelled(WindowInsetsAnimationController controller) {
                        if (sessionId == controlSessionId && (controller == null || interactiveImeController == controller || interactiveImeCancelSignal == signal)) {
                            clearInteractiveImeState();
                        }
                    }
                }
            );
            return true;
        } catch (IllegalStateException | SecurityException ignored) {
            clearInteractiveImeState();
            return false;
        }
    }

    public boolean updateInteractiveImeDrag(int deltaDownPx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !isInteractiveImeActive()) {
            return false;
        }
        WindowInsetsAnimationController controller = (WindowInsetsAnimationController) interactiveImeController;
        if (!controller.isReady() || controller.isFinished() || controller.isCancelled()) {
            clearInteractiveImeState();
            return false;
        }
        int nextBottom = Math.max(interactiveImeHiddenBottom, Math.min(interactiveImeShownBottom, interactiveImeCurrentBottom - deltaDownPx));
        if (nextBottom == interactiveImeCurrentBottom) {
            return true;
        }
        int range = interactiveImeShownBottom - interactiveImeHiddenBottom;
        float visibleFraction = range > 0 ? (float) (nextBottom - interactiveImeHiddenBottom) / range : 0f;
        try {
            controller.setInsetsAndAlpha(Insets.of(0, 0, 0, nextBottom), 1f, visibleFraction);
            interactiveImeCurrentBottom = nextBottom;
            interactiveImeLastDy = deltaDownPx;
            return true;
        } catch (IllegalStateException ignored) {
            clearInteractiveImeState();
            return false;
        }
    }

    public boolean finishInteractiveImeByDragState(float dismissThresholdFraction) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            clearInteractiveImeState();
            return false;
        }
        if (!(interactiveImeController instanceof WindowInsetsAnimationController)) {
            cancelInteractiveImeDismiss();
            return false;
        }
        int range = interactiveImeShownBottom - interactiveImeHiddenBottom;
        float dismissedFraction = range > 0
            ? (float) (interactiveImeShownBottom - interactiveImeCurrentBottom) / range
            : 0f;
        boolean shouldDismiss = dismissedFraction >= dismissThresholdFraction || interactiveImeLastDy > AndroidUtilities.dp(6);
        finishInteractiveImeDismiss(shouldDismiss);
        return shouldDismiss;
    }

    public void finishInteractiveImeDismiss(boolean dismiss) {
        controlSessionId++;
        if (dismiss) {
            suppressZeroImeUntilMs = SystemClock.elapsedRealtime() + TRANSIENT_ZERO_IME_SUPPRESS_MS;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && interactiveImeController instanceof WindowInsetsAnimationController) {
            WindowInsetsAnimationController controller = (WindowInsetsAnimationController) interactiveImeController;
            try {
                if (controller.isReady() && !controller.isFinished() && !controller.isCancelled()) {
                    controller.finish(!dismiss);
                }
            } catch (IllegalStateException ignored) {
            }
        } else if (interactiveImeCancelSignal != null) {
            interactiveImeCancelSignal.cancel();
        }
        clearInteractiveImeState();
    }

    public void cancelInteractiveImeDismiss() {
        finishInteractiveImeDismiss(false);
    }

    private void clearInteractiveImeState() {
        interactiveImeController = null;
        interactiveImeCancelSignal = null;
        interactiveImeRequested = false;
        interactiveImeActive = false;
        interactiveImeShownBottom = 0;
        interactiveImeHiddenBottom = 0;
        interactiveImeCurrentBottom = 0;
        interactiveImeLastDy = 0;
    }

    @RequiresApi(api = Build.VERSION_CODES.R)
    private void setupNewCallback() {
        if (resizableView == null) {
            return;
        }
        resizableView.setWindowInsetsAnimationCallback(
            new WindowInsetsAnimation.Callback(WindowInsetsAnimation.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                @NonNull
                @Override
                public WindowInsets onProgress(@NonNull WindowInsets insets, @NonNull List<WindowInsetsAnimation> runningAnimations) {
                    if (!animationInProgress || AndroidUtilities.screenRefreshRate < 90) {
                        return insets;
                    }

                    WindowInsetsAnimation imeAnimation = null;
                    for (WindowInsetsAnimation animation : runningAnimations) {
                        if ((animation.getTypeMask() & WindowInsetsCompat.Type.ime()) != 0) {
                            imeAnimation = animation;
                            break;
                        }
                    }

                    if (imeAnimation != null && SystemClock.elapsedRealtime() >= startAfter) {
                        if (isTransientZeroImeSuppressed() && insets.getInsets(WindowInsetsCompat.Type.ime()).bottom == 0) {
                            return insets;
                        }
                        usingInsetAnimator = true;
                        updateTransition((float) imeAnimation.getInterpolatedFraction());
                    }
                    return insets;
                }

                @Override
                public void onEnd(@NonNull WindowInsetsAnimation animation) {
                    if (!animationInProgress || AndroidUtilities.screenRefreshRate < 90) {
                        return;
                    }
                    stopTransition();
                }
            }
        );
    }
}

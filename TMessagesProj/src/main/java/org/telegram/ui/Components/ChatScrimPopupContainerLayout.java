package org.telegram.ui.Components;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.util.Log;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.ActionBarPopupWindow;

import java.util.ArrayList;
import java.util.List;

public class ChatScrimPopupContainerLayout extends LinearLayout {

    private ReactionsContainerLayout reactionsLayout;
    private ActionBarPopupWindow.ActionBarPopupWindowLayout popupWindowLayout;
    private View topView;
    private final List<View> bottomViews = new ArrayList<>();
    private int maxHeight;
    private float popupLayoutLeftOffset;
    private float progressToSwipeBack;
    private float bottomViewYOffset;
    private float expandSize;
    private float bottomViewReactionsOffset;
    private float currentPopupAlpha = 1f;

    public ChatScrimPopupContainerLayout(Context context) {
        super(context);
        setOrientation(LinearLayout.VERTICAL);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        updateBottomViewPosition();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (maxHeight != 0) {
            heightMeasureSpec = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST);
        }
        // the popup window is first measured with a narrower preferred width and only widened when content reports it's too small
        boolean tooSmall = false;
        if (popupWindowLayout != null && MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.AT_MOST) {
            popupWindowLayout.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), heightMeasureSpec);
            final LayoutParams popupLayoutParams = (LayoutParams) popupWindowLayout.getLayoutParams();
            tooSmall = popupWindowLayout.getMeasuredWidth() + popupLayoutParams.leftMargin + popupLayoutParams.rightMargin > MeasureSpec.getSize(widthMeasureSpec);
        }
        if (reactionsLayout != null && popupWindowLayout != null) {
            reactionsLayout.getLayoutParams().width = LayoutHelper.WRAP_CONTENT;
            ((LayoutParams) reactionsLayout.getLayoutParams()).rightMargin = 0;
            popupLayoutLeftOffset = 0;
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);

            int maxWidth = reactionsLayout.getMeasuredWidth();
            if (popupWindowLayout.getSwipeBack() != null && popupWindowLayout.getSwipeBack().getMeasuredWidth() > maxWidth) {
                maxWidth = popupWindowLayout.getSwipeBack().getMeasuredWidth();
            }
            final LayoutParams popupLayoutParams = (LayoutParams) popupWindowLayout.getLayoutParams();
            final int popupWidth = popupWindowLayout.getMeasuredWidth() + popupLayoutParams.leftMargin + popupLayoutParams.rightMargin;
            if (popupWidth > maxWidth) {
                maxWidth = popupWidth;
            }
            if (reactionsLayout.showCustomEmojiReaction()) {
                widthMeasureSpec = MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.EXACTLY);
            }
            reactionsLayout.measureHint();

            int reactionsLayoutTotalWidth = reactionsLayout.getTotalWidth();
            View menuContainer = null;
            if (popupWindowLayout.getSwipeBack() != null) {
                menuContainer = popupWindowLayout.getSwipeBack().getChildAt(0);
            } else {
                for (int i = 0; i < popupWindowLayout.getChildCount(); i++) {
                    View ch = popupWindowLayout.getChildAt(i);
                    if (!(ch instanceof app.exteraless.glass.GlassGuardFrameLayout)) {
                        menuContainer = ch;
                        break;
                    }
                }
            }
            int menuMeasuredWidth = menuContainer != null && menuContainer.getMeasuredWidth() > 0
                    ? menuContainer.getMeasuredWidth()
                    : Math.max(0, popupWindowLayout.getMeasuredWidth() - popupWindowLayout.getPaddingLeft() - popupWindowLayout.getPaddingRight());
            int maxReactionsLayoutWidth = menuMeasuredWidth + dp(16) + dp(16) + dp(36);
            int hintTextWidth = reactionsLayout.getHintTextWidth();
            if (hintTextWidth > maxReactionsLayoutWidth) {
                maxReactionsLayoutWidth = hintTextWidth;
            } else if (maxReactionsLayoutWidth > maxWidth) {
                maxReactionsLayoutWidth = maxWidth;
            }
            reactionsLayout.bigCircleOffset = dp(36);
            if (reactionsLayout.showCustomEmojiReaction()) {
                reactionsLayout.getLayoutParams().width = reactionsLayoutTotalWidth;
                reactionsLayout.bigCircleOffset = Math.max(reactionsLayoutTotalWidth - menuMeasuredWidth - dp(36), dp(36));
            } else if (reactionsLayoutTotalWidth > maxReactionsLayoutWidth) {
                int maxFullCount = ((maxReactionsLayoutWidth - dp(16)) / dp(36)) + 1;
                int newWidth = maxFullCount * dp(36) + dp(8);
                if (hintTextWidth + dp(24) > newWidth) {
                    newWidth = hintTextWidth + dp(24);
                }
                if (newWidth > reactionsLayoutTotalWidth || maxFullCount == reactionsLayout.getItemsCount()) {
                    newWidth = reactionsLayoutTotalWidth;
                }
                reactionsLayout.getLayoutParams().width = newWidth;
            } else {
                reactionsLayout.getLayoutParams().width = LayoutHelper.WRAP_CONTENT;
            }
            int widthDiff = 0;
            if (reactionsLayout.getMeasuredWidth() != maxWidth || !reactionsLayout.showCustomEmojiReaction()) {
                if (popupWindowLayout.getSwipeBack() != null) {
                    widthDiff = popupWindowLayout.getSwipeBack().getMeasuredWidth() - popupWindowLayout.getSwipeBack().getChildAt(0).getMeasuredWidth();
                }
                if (reactionsLayout.getLayoutParams().width != LayoutHelper.WRAP_CONTENT && reactionsLayout.getLayoutParams().width + widthDiff > maxWidth) {
                    widthDiff = maxWidth - reactionsLayout.getLayoutParams().width + dp(8);
                }
                if (widthDiff < 0) {
                    widthDiff = 0;
                }
                ((LayoutParams) reactionsLayout.getLayoutParams()).rightMargin = widthDiff;
                popupLayoutLeftOffset = 0;
                updatePopupTranslation();
            } else {
                float maxAllowedOffset = Math.max(0f, maxWidth - popupWindowLayout.getMeasuredWidth() - popupLayoutParams.leftMargin);
                popupLayoutLeftOffset = Math.min((maxWidth - menuMeasuredWidth) * 0.25f, maxAllowedOffset);
                reactionsLayout.bigCircleOffset -= popupLayoutLeftOffset;
                if (reactionsLayout.bigCircleOffset < dp(36)) {
                    popupLayoutLeftOffset = 0;
                    reactionsLayout.bigCircleOffset = dp(36);
                }
                updatePopupTranslation();
            }
            if (topView != null) {
                if (reactionsLayout.showCustomEmojiReaction()) {
                    topView.getLayoutParams().width = menuMeasuredWidth + dp(16);
                    updatePopupTranslation();
                } else {
                    topView.getLayoutParams().width = LayoutHelper.MATCH_PARENT;
                }
                if (popupWindowLayout.getSwipeBack() != null) {
                    ((LayoutParams) topView.getLayoutParams()).rightMargin = widthDiff + dp(36);
                } else {
                    ((LayoutParams) topView.getLayoutParams()).rightMargin = dp(36);
                }
            }
            for (int i = 0; i < bottomViews.size(); i++) {
                View bottomView = bottomViews.get(i);
                if (bottomView != null) {
                    if (reactionsLayout.showCustomEmojiReaction()) {
                        bottomView.getLayoutParams().width = menuMeasuredWidth + dp(16);
                        updatePopupTranslation();
                    } else {
                        bottomView.getLayoutParams().width = LayoutHelper.MATCH_PARENT;
                    }
                    if (popupWindowLayout.getSwipeBack() != null) {
                        ((LayoutParams) bottomView.getLayoutParams()).rightMargin = widthDiff + dp(36);
                    } else {
                        ((LayoutParams) bottomView.getLayoutParams()).rightMargin = dp(36);
                    }
                }
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        } else {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
        if (tooSmall) {
            setMeasuredDimension(getMeasuredWidthAndState() | MEASURED_STATE_TOO_SMALL, getMeasuredHeightAndState());
        }
        maxHeight = getMeasuredHeight();
    }

    private void updatePopupTranslation() {
        float x = (1f - progressToSwipeBack) * popupLayoutLeftOffset;
        if (popupWindowLayout != null) {
            popupWindowLayout.setTranslationX(x);
        }
        if (topView != null) {
            topView.setTranslationX(x);
        }
        for (int i = 0; i < bottomViews.size(); i++) {
            View bottomView = bottomViews.get(i);
            if (bottomView != null) {
                bottomView.setTranslationX(x);
            }
        }
    }

    public void applyViewTop(FrameLayout topView) {
        this.topView = topView;
    }

    public void applyViewBottom(FrameLayout bottomView) {
        if (bottomView != null && !bottomViews.contains(bottomView)) {
            bottomViews.add(bottomView);
        }
    }

    public void setReactionsLayout(ReactionsContainerLayout reactionsLayout) {
        this.reactionsLayout = reactionsLayout;
        if (reactionsLayout != null) {
            reactionsLayout.setChatScrimView(this);
        }
    }

    public void setPopupWindowLayout(ActionBarPopupWindow.ActionBarPopupWindowLayout popupWindowLayout) {
        this.popupWindowLayout = popupWindowLayout;
        popupWindowLayout.setOnSizeChangedListener(() -> {
            if (!bottomViews.isEmpty() || topView != null) {
                bottomViewYOffset = popupWindowLayout.getVisibleHeight() - popupWindowLayout.getMeasuredHeight();
                updateBottomViewPosition();
            }
        });
        if (popupWindowLayout.getSwipeBack() != null) {
            popupWindowLayout.getSwipeBack().addOnSwipeBackProgressListener((layout, toProgress, progress) -> {
                progressToSwipeBack = progress;
                float attachedAlpha = (1f - progress) * currentPopupAlpha;
                if (topView != null) {
                    topView.setAlpha(attachedAlpha);
                    topView.setVisibility(progress < 0.99f ? VISIBLE : INVISIBLE);
                }
                for (int i = 0; i < bottomViews.size(); i++) {
                    View bottomView = bottomViews.get(i);
                    if (bottomView != null) {
                        bottomView.setAlpha(attachedAlpha);
                    }
                }
                updatePopupTranslation();
                updateBottomViewPosition();
            });
        }
    }

    private void updateBottomViewPosition() {
        float topSlotH = topView != null && topView.getMeasuredHeight() > 0
                ? Math.max(0, topView.getMeasuredHeight() - dp(8))
                : 0f;
        float topSwipeShiftY = topSlotH > 0f && progressToSwipeBack > 0f ? -topSlotH * progressToSwipeBack : 0f;
        float popupShiftY = expandSize + topSwipeShiftY;
        if (popupWindowLayout != null) {
            popupWindowLayout.setTranslationY(popupShiftY);
        }
        if (topView != null) {
            topView.setTranslationY(expandSize);
        }
        int hiddenSwipeBack = hiddenSwipeBackHeight();
        for (int i = 0; i < bottomViews.size(); i++) {
            View bottomView = bottomViews.get(i);
            if (bottomView != null) {
                bottomView.setTranslationY(bottomViewYOffset + popupShiftY + bottomViewReactionsOffset - hiddenSwipeBack);
            }
        }
    }

    private int hiddenSwipeBackHeight() {
        if (popupWindowLayout == null || popupWindowLayout.getSwipeBack() == null || popupWindowLayout.getSwipeBack().getChildCount() == 0) {
            return 0;
        }
        View main = popupWindowLayout.getSwipeBack().getChildAt(0);
        return Math.max(0, popupWindowLayout.getSwipeBack().getMeasuredHeight() - main.getMeasuredHeight());
    }

    public void setMaxHeight(int maxHeight) {
        this.maxHeight = maxHeight;
    }

    public void setExpandSize(float expandSize) {
        this.expandSize = expandSize;
        updateBottomViewPosition();
    }

    public void setPopupAlpha(float alpha) {
        this.currentPopupAlpha = alpha;
        if (popupWindowLayout != null) {
            popupWindowLayout.setAlpha(alpha);
        }
        float attachedAlpha = alpha * (1f - progressToSwipeBack);
        if (topView != null) {
            topView.setAlpha(attachedAlpha);
        }
        for (int i = 0; i < bottomViews.size(); i++) {
            View bottomView = bottomViews.get(i);
            if (bottomView != null) {
                bottomView.setAlpha(attachedAlpha);
            }
        }
    }

    public void setReactionsTransitionProgress(float v) {
        if (popupWindowLayout != null) {
            popupWindowLayout.setReactionsTransitionProgress(v);
        }
        float scale = 0.5f + v * 0.5f;
        if (topView != null) {
            if (progressToSwipeBack == 0) {
                topView.setAlpha(v);
            }
            topView.setPivotX(LocaleController.isRTL ? 0 : topView.getMeasuredWidth());
            topView.setPivotY(dp(8));
            topView.setScaleX(scale);
            topView.setScaleY(scale);
        }
        if (!bottomViews.isEmpty() && popupWindowLayout != null) {
            bottomViewReactionsOffset = -popupWindowLayout.getMeasuredHeight() * (1f - v);
            for (int i = 0; i < bottomViews.size(); i++) {
                View bottomView = bottomViews.get(i);
                if (bottomView != null) {
                    if (progressToSwipeBack == 0) {
                        bottomView.setAlpha(v);
                    }
                    bottomView.setPivotX(bottomView.getMeasuredWidth());
                    bottomView.setPivotY(0);
                    bottomView.setScaleX(scale);
                    bottomView.setScaleY(scale);
                }
            }
            updateBottomViewPosition();
        }
    }
}

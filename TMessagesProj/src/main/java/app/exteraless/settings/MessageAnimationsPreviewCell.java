package app.exteraless.settings;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import app.exteraless.player.MessageAnimConfig;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;

import app.exteraless.chats.ChatsConfig;

/**
 * Looped live preview of incoming, outgoing, and delete message animations.
 * Incoming message: "параллелограмм" -> Outgoing message: "параллелепипед" -> Both delete -> Loop.
 */
public class MessageAnimationsPreviewCell extends FrameLayout {

    private static final int ANIM_DEFAULT = 0;
    private static final int ANIM_NONE = 1;
    private static final int ANIM_FADE = 2;
    private static final int ANIM_SLIDE = 3;
    private static final int ANIM_SCALE = 4;
    private static final int ANIM_POP = 5;

    private final Theme.ResourcesProvider resourcesProvider;
    private final FrameLayout previewCard;
    private final LinearLayout incomingBubble;
    private final LinearLayout outgoingBubble;
    private final TextView incomingText;
    private final TextView incomingTime;
    private final TextView outgoingText;
    private final TextView outgoingTime;

    private AnimatorSet activeAnimator;
    private int loopGeneration = 0;
    private boolean attached = false;

    public MessageAnimationsPreviewCell(@NonNull Context context, @Nullable Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        setPadding(dp(16), dp(10), dp(16), dp(6));

        previewCard = new FrameLayout(context);
        previewCard.setClipChildren(true);
        previewCard.setClipToPadding(true);
        previewCard.setPadding(dp(14), dp(14), dp(14), dp(14));

        // Incoming bubble (left): "параллелограмм"
        incomingBubble = new LinearLayout(context);
        incomingBubble.setOrientation(LinearLayout.HORIZONTAL);
        incomingBubble.setGravity(Gravity.BOTTOM);
        incomingBubble.setPadding(dp(12), dp(8), dp(10), dp(8));

        incomingText = new TextView(context);
        incomingText.setText("параллелограмм");
        incomingText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        incomingText.setSingleLine(true);
        incomingBubble.addView(incomingText, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        incomingTime = new TextView(context);
        incomingTime.setText("12:04");
        incomingTime.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        incomingBubble.addView(incomingTime, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM, 8, 0, 0, 0));

        // Outgoing bubble (right): "параллелепипед"
        outgoingBubble = new LinearLayout(context);
        outgoingBubble.setOrientation(LinearLayout.HORIZONTAL);
        outgoingBubble.setGravity(Gravity.BOTTOM);
        outgoingBubble.setPadding(dp(12), dp(8), dp(10), dp(8));

        outgoingText = new TextView(context);
        outgoingText.setText("параллелепипед");
        outgoingText.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        outgoingText.setSingleLine(true);
        outgoingBubble.addView(outgoingText, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

        outgoingTime = new TextView(context);
        outgoingTime.setText("12:04");
        outgoingTime.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        outgoingBubble.addView(outgoingTime, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM, 8, 0, 0, 0));

        previewCard.addView(incomingBubble, LayoutHelper.createFrame(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.TOP | Gravity.START, 0, 4, 0, 0));
        previewCard.addView(outgoingBubble, LayoutHelper.createFrame(
                LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END, 0, 0, 0, 4));

        previewCard.setOnClickListener(v -> restartAnimation());

        addView(previewCard, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 128));
        applyThemeColors();
        resetBubblesHidden();
    }

    public void applyThemeColors() {
        boolean dark = Theme.isCurrentThemeDark();
        int surface = getThemedColor(Theme.key_windowBackgroundWhite);
        int bg = ColorUtils.blendARGB(surface, dark ? Color.BLACK : Color.BLACK, dark ? 0.30f : 0.05f);
        int stroke = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 20 : 14);

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(bg);
        cardBg.setCornerRadius(dp(16));
        cardBg.setStroke(Math.max(1, dp(0.66f)), stroke);
        previewCard.setBackground(cardBg);

        int inBubbleColor = getThemedColor(Theme.key_chat_inBubble);
        int outBubbleColor = getThemedColor(Theme.key_chat_outBubble);
        if (inBubbleColor == 0) inBubbleColor = dark ? 0xFF212B36 : 0xFFFFFFFF;
        if (outBubbleColor == 0) outBubbleColor = dark ? 0xFF2B5278 : 0xFFEFFEDD;

        GradientDrawable inBg = new GradientDrawable();
        inBg.setColor(inBubbleColor);
        inBg.setCornerRadii(new float[]{dp(16), dp(16), dp(16), dp(16), dp(16), dp(16), dp(5), dp(5)});
        incomingBubble.setBackground(inBg);

        GradientDrawable outBg = new GradientDrawable();
        outBg.setColor(outBubbleColor);
        outBg.setCornerRadii(new float[]{dp(16), dp(16), dp(16), dp(16), dp(5), dp(5), dp(16), dp(16)});
        outgoingBubble.setBackground(outBg);

        int inText = getThemedColor(Theme.key_chat_messageTextIn);
        int outText = getThemedColor(Theme.key_chat_messageTextOut);
        int inTime = getThemedColor(Theme.key_chat_inTimeText);
        int outTime = getThemedColor(Theme.key_chat_outTimeText);
        incomingText.setTextColor(inText != 0 ? inText : (dark ? Color.WHITE : Color.BLACK));
        outgoingText.setTextColor(outText != 0 ? outText : (dark ? Color.WHITE : Color.BLACK));
        incomingTime.setTextColor(inTime != 0 ? inTime : 0x99888888);
        outgoingTime.setTextColor(outTime != 0 ? outTime : 0x99888888);
    }

    private int getThemedColor(int key) {
        return Theme.getColor(key, resourcesProvider);
    }

    public void restartAnimation() {
        cancelCurrent();
        if (!attached) {
            return;
        }
        final int gen = ++loopGeneration;
        resetBubblesHidden();
        postDelayed(() -> runIncomingPhase(gen), 220L);
    }

    private void cancelCurrent() {
        loopGeneration++;
        if (activeAnimator != null) {
            activeAnimator.cancel();
            activeAnimator = null;
        }
    }

    private void resetBubblesHidden() {
        resetBubbleState(incomingBubble, true);
        resetBubbleState(outgoingBubble, true);
    }

    private static void resetBubbleState(View v, boolean hidden) {
        v.setAlpha(hidden ? 0f : 1f);
        v.setTranslationX(0f);
        v.setTranslationY(0f);
        v.setScaleX(1f);
        v.setScaleY(1f);
        v.setRotation(0f);
        v.setVisibility(hidden ? INVISIBLE : VISIBLE);
    }

    private void runIncomingPhase(int gen) {
        if (!attached || gen != loopGeneration) return;
        int style = ChatsConfig.incomingMessageAnimation();
        AnimatorSet set = buildEnterAnimator(incomingBubble, false, style);
        activeAnimator = set;
        set.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (!attached || gen != loopGeneration) return;
                postDelayed(() -> runOutgoingPhase(gen), 420L);
            }
        });
        set.start();
    }

    private void runOutgoingPhase(int gen) {
        if (!attached || gen != loopGeneration) return;
        int style = ChatsConfig.outgoingMessageAnimation();
        AnimatorSet set = buildEnterAnimator(outgoingBubble, true, style);
        activeAnimator = set;
        set.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (!attached || gen != loopGeneration) return;
                postDelayed(() -> runDeletePhase(gen), 1050L);
            }
        });
        set.start();
    }

    private void runDeletePhase(int gen) {
        if (!attached || gen != loopGeneration) return;
        int style = MessageAnimConfig.getDeleteAnimationStyle();
        AnimatorSet set = new AnimatorSet();
        AnimatorSet inDel = buildDeleteAnimator(incomingBubble, false, style);
        AnimatorSet outDel = buildDeleteAnimator(outgoingBubble, true, style);
        set.playTogether(inDel, outDel);
        activeAnimator = set;
        set.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (!attached || gen != loopGeneration) return;
                resetBubblesHidden();
                postDelayed(() -> {
                    if (!attached || gen != loopGeneration) return;
                    runIncomingPhase(gen);
                }, 520L);
            }
        });
        set.start();
    }

    private AnimatorSet buildEnterAnimator(View bubble, boolean isOut, int style) {
        resetBubbleState(bubble, false);
        bubble.setPivotX(isOut ? bubble.getWidth() : 0f);
        bubble.setPivotY(bubble.getHeight());
        AnimatorSet set = new AnimatorSet();

        switch (style) {
            case ANIM_NONE: {
                bubble.setAlpha(1f);
                ValueAnimator noop = ValueAnimator.ofFloat(0f, 1f);
                noop.setDuration(80L);
                set.play(noop);
                break;
            }
            case ANIM_FADE: {
                bubble.setAlpha(0f);
                set.play(ObjectAnimator.ofFloat(bubble, View.ALPHA, 0f, 1f));
                set.setDuration(260L);
                set.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
                break;
            }
            case ANIM_SLIDE: {
                float dx = isOut ? dp(56) : -dp(56);
                bubble.setAlpha(0f);
                bubble.setTranslationX(dx);
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 0f, 1f),
                        ObjectAnimator.ofFloat(bubble, View.TRANSLATION_X, dx, 0f)
                );
                set.setDuration(300L);
                set.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
                break;
            }
            case ANIM_SCALE: {
                bubble.setAlpha(0f);
                bubble.setScaleX(0.75f);
                bubble.setScaleY(0.75f);
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 0f, 1f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_X, 0.75f, 1f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_Y, 0.75f, 1f)
                );
                set.setDuration(280L);
                set.setInterpolator(new DecelerateInterpolator(1.8f));
                break;
            }
            case ANIM_POP: {
                bubble.setAlpha(0f);
                bubble.setScaleX(0.55f);
                bubble.setScaleY(0.55f);
                bubble.setTranslationY(dp(12));
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 0f, 1f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_X, 0.55f, 1f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_Y, 0.55f, 1f),
                        ObjectAnimator.ofFloat(bubble, View.TRANSLATION_Y, dp(12), 0f)
                );
                set.setDuration(340L);
                set.setInterpolator(new OvershootInterpolator(1.35f));
                break;
            }
            case ANIM_DEFAULT:
            default: {
                bubble.setAlpha(0f);
                bubble.setTranslationY(dp(20));
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 0f, 1f),
                        ObjectAnimator.ofFloat(bubble, View.TRANSLATION_Y, dp(20), 0f)
                );
                set.setDuration(260L);
                set.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
                break;
            }
        }
        return set;
    }

    private AnimatorSet buildDeleteAnimator(View bubble, boolean isOut, int style) {
        bubble.setPivotX(bubble.getWidth() * 0.5f);
        bubble.setPivotY(bubble.getHeight() * 0.5f);
        AnimatorSet set = new AnimatorSet();

        switch (style) {
            case MessageAnimConfig.DELETE_ANIM_OFF: {
                bubble.setAlpha(0f);
                ValueAnimator noop = ValueAnimator.ofFloat(0f, 1f);
                noop.setDuration(80L);
                set.play(noop);
                break;
            }
            case MessageAnimConfig.DELETE_ANIM_MD3_SPRING: {
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.SCALE_X, 1f, 1.05f, 0.72f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_Y, 1f, 1.05f, 0.72f),
                        ObjectAnimator.ofFloat(bubble, View.TRANSLATION_Y, 0f, -dp(8)),
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 1f, 1f, 0f)
                );
                set.setDuration(340L);
                set.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
                break;
            }
            case MessageAnimConfig.DELETE_ANIM_DISSOLVE: {
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 1f, 0.55f, 0f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_X, 1f, 1.08f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_Y, 1f, 0.94f),
                        ObjectAnimator.ofFloat(bubble, View.TRANSLATION_Y, 0f, -dp(6))
                );
                set.setDuration(360L);
                set.setInterpolator(new DecelerateInterpolator(1.5f));
                break;
            }
            case MessageAnimConfig.DELETE_ANIM_FADE: {
                set.play(ObjectAnimator.ofFloat(bubble, View.ALPHA, 1f, 0f));
                set.setDuration(260L);
                set.setInterpolator(new DecelerateInterpolator());
                break;
            }
            case MessageAnimConfig.DELETE_ANIM_SLIDE: {
                float dx = isOut ? dp(72) : -dp(72);
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.TRANSLATION_X, 0f, dx),
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 1f, 0f)
                );
                set.setDuration(280L);
                set.setInterpolator(new AccelerateInterpolator(1.4f));
                break;
            }
            case MessageAnimConfig.DELETE_ANIM_SHRINK: {
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.SCALE_X, 1f, 0.25f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_Y, 1f, 0.25f),
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 1f, 0f)
                );
                set.setDuration(280L);
                set.setInterpolator(new AccelerateInterpolator(1.3f));
                break;
            }
            case MessageAnimConfig.DELETE_ANIM_DROP: {
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.TRANSLATION_Y, 0f, dp(36)),
                        ObjectAnimator.ofFloat(bubble, View.ROTATION, 0f, isOut ? 5f : -5f),
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 1f, 0f)
                );
                set.setDuration(320L);
                set.setInterpolator(new AccelerateInterpolator(1.6f));
                break;
            }
            case MessageAnimConfig.DELETE_ANIM_POP_OUT:
            default: {
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.SCALE_X, 1f, 1.12f, 0.4f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_Y, 1f, 1.12f, 0.4f),
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 1f, 1f, 0f)
                );
                set.setDuration(320L);
                set.setInterpolator(CubicBezierInterpolator.EASE_IN_OUT_QUAD);
                break;
            }
        }
        return set;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        restartAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        attached = false;
        cancelCurrent();
    }
}

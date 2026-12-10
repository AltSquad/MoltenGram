package app.exteraless.settings;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import app.exteraless.chats.ChatsConfig;
import app.exteraless.player.MessageAnimConfig;

import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;
import java.util.Random;

/**
 * Looped live preview of incoming, outgoing, and delete message animations.
 * Uses the exact same transforms, pivots, durations, and interpolators as ChatListItemAnimator.
 */
public class MessageAnimationsPreviewCell extends FrameLayout {

    private final Theme.ResourcesProvider resourcesProvider;
    private final FrameLayout previewCard;
    private final LinearLayout incomingBubble;
    private final LinearLayout outgoingBubble;
    private final TextView incomingText;
    private final TextView incomingTime;
    private final TextView outgoingText;
    private final TextView outgoingTime;
    private final DissolveOverlayView dissolveOverlay;

    private int inBubbleColor;
    private int outBubbleColor;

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

        dissolveOverlay = new DissolveOverlayView(context);
        previewCard.addView(dissolveOverlay, LayoutHelper.createFrame(
                LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        previewCard.setOnClickListener(v -> restartAnimation());

        addView(previewCard, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 128));
        applyThemeColors();
        resetBubblesHidden();
    }

    public void applyThemeColors() {
        boolean dark = Theme.isCurrentThemeDark();
        int surface = getThemedColor(Theme.key_windowBackgroundWhite);
        int bg = ColorUtils.blendARGB(surface, Color.BLACK, dark ? 0.30f : 0.05f);
        int stroke = ColorUtils.setAlphaComponent(dark ? Color.WHITE : Color.BLACK, dark ? 20 : 14);

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(bg);
        cardBg.setCornerRadius(dp(16));
        cardBg.setStroke(Math.max(1, dp(0.66f)), stroke);
        previewCard.setBackground(cardBg);

        inBubbleColor = getThemedColor(Theme.key_chat_inBubble);
        outBubbleColor = getThemedColor(Theme.key_chat_outBubble);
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
        dissolveOverlay.clear();
    }

    private void resetBubblesHidden() {
        dissolveOverlay.clear();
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
        if (style == MessageAnimConfig.DELETE_ANIM_DISSOLVE) {
            dissolveOverlay.spawnFromBubbles(incomingBubble, inBubbleColor, outgoingBubble, outBubbleColor);
            incomingBubble.setVisibility(INVISIBLE);
            outgoingBubble.setVisibility(INVISIBLE);
            ValueAnimator dust = ValueAnimator.ofFloat(0f, 1f);
            dust.setDuration(460L);
            dust.setInterpolator(new LinearInterpolator());
            dust.addUpdateListener(a -> dissolveOverlay.setProgress((float) a.getAnimatedValue()));
            set.play(dust);
        } else {
            AnimatorSet inDel = buildDeleteAnimator(incomingBubble, false, style);
            AnimatorSet outDel = buildDeleteAnimator(outgoingBubble, true, style);
            set.playTogether(inDel, outDel);
        }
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
        float w = bubble.getWidth() > 0 ? bubble.getWidth() : dp(160);
        float h = bubble.getHeight() > 0 ? bubble.getHeight() : dp(38);
        bubble.setPivotX(isOut ? w : 0f);
        bubble.setPivotY(h);
        AnimatorSet set = new AnimatorSet();

        switch (style) {
            case ChatsConfig.MESSAGE_ANIM_NONE: {
                bubble.setAlpha(1f);
                ValueAnimator noop = ValueAnimator.ofFloat(0f, 1f);
                noop.setDuration(80L);
                set.play(noop);
                break;
            }
            case ChatsConfig.MESSAGE_ANIM_FADE: {
                // Exact match with ChatListItemAnimator: alpha 0 -> 1, 240ms, CubicBezierInterpolator.DEFAULT
                bubble.setAlpha(0f);
                set.play(ObjectAnimator.ofFloat(bubble, View.ALPHA, 0f, 1f));
                set.setDuration(240L);
                set.setInterpolator(CubicBezierInterpolator.DEFAULT);
                break;
            }
            case ChatsConfig.MESSAGE_ANIM_SLIDE: {
                // Exact match with ChatListItemAnimator: tx ±160dp -> 0, alpha 0 -> 1, 260ms, EASE_OUT_QUINT
                float dx = isOut ? dp(160) : -dp(160);
                bubble.setAlpha(0f);
                bubble.setTranslationX(dx);
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 0f, 1f),
                        ObjectAnimator.ofFloat(bubble, View.TRANSLATION_X, dx, 0f)
                );
                set.setDuration(260L);
                set.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
                break;
            }
            case ChatsConfig.MESSAGE_ANIM_SCALE: {
                // Exact match with ChatListItemAnimator: scale 0.55 -> 1, alpha 0 -> 1, 260ms, EASE_OUT
                bubble.setAlpha(0f);
                bubble.setScaleX(0.55f);
                bubble.setScaleY(0.55f);
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 0f, 1f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_X, 0.55f, 1f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_Y, 0.55f, 1f)
                );
                set.setDuration(260L);
                set.setInterpolator(CubicBezierInterpolator.EASE_OUT);
                break;
            }
            case ChatsConfig.MESSAGE_ANIM_POP: {
                // Exact match with ChatListItemAnimator: scale 0.35 -> 1, alpha 0 -> 1, 320ms, Overshoot(1.4f)
                bubble.setAlpha(0f);
                bubble.setScaleX(0.35f);
                bubble.setScaleY(0.35f);
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 0f, 1f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_X, 0.35f, 1f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_Y, 0.35f, 1f)
                );
                set.setDuration(320L);
                set.setInterpolator(new OvershootInterpolator(1.4f));
                break;
            }
            case ChatsConfig.MESSAGE_ANIM_DEFAULT:
            default: {
                // Exact match with ChatListItemAnimator default bottom enter:
                // slides up from below with alpha 1, 250ms, EASE_OUT_QUINT
                float enterY = h + dp(16);
                bubble.setAlpha(1f);
                bubble.setTranslationY(enterY);
                set.play(ObjectAnimator.ofFloat(bubble, View.TRANSLATION_Y, enterY, 0f));
                set.setDuration(250L);
                set.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
                break;
            }
        }
        return set;
    }

    private AnimatorSet buildDeleteAnimator(View bubble, boolean isOut, int style) {
        float w = bubble.getWidth() > 0 ? bubble.getWidth() : dp(160);
        float h = bubble.getHeight() > 0 ? bubble.getHeight() : dp(38);
        bubble.setPivotX(w * 0.5f);
        bubble.setPivotY(h * 0.5f);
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
                // Exact match with ChatListItemAnimator: pivot at bubble edge, scale -> 0.82, ty -> -6dp, alpha -> 0, 240ms EASE_OUT_QUINT
                bubble.setPivotX(isOut ? w : 0f);
                bubble.setPivotY(h * 0.5f);
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 1f, 0f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_X, 1f, 0.82f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_Y, 1f, 0.82f),
                        ObjectAnimator.ofFloat(bubble, View.TRANSLATION_Y, 0f, -dp(6))
                );
                set.setDuration(240L);
                set.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
                break;
            }
            case MessageAnimConfig.DELETE_ANIM_FADE: {
                // Exact match with ChatListItemAnimator: alpha -> 0, 180ms EASE_OUT
                set.play(ObjectAnimator.ofFloat(bubble, View.ALPHA, 1f, 0f));
                set.setDuration(180L);
                set.setInterpolator(CubicBezierInterpolator.EASE_OUT);
                break;
            }
            case MessageAnimConfig.DELETE_ANIM_SLIDE: {
                // Exact match with ChatListItemAnimator: tx -> ±180dp, alpha -> 0, 220ms EASE_OUT_QUINT
                float dx = isOut ? dp(180) : -dp(180);
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 1f, 0f),
                        ObjectAnimator.ofFloat(bubble, View.TRANSLATION_X, 0f, dx)
                );
                set.setDuration(220L);
                set.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
                break;
            }
            case MessageAnimConfig.DELETE_ANIM_SHRINK: {
                // Exact match with ChatListItemAnimator: scale -> 0.35, alpha -> 0, 220ms EASE_IN
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 1f, 0f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_X, 1f, 0.35f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_Y, 1f, 0.35f)
                );
                set.setDuration(220L);
                set.setInterpolator(CubicBezierInterpolator.EASE_IN);
                break;
            }
            case MessageAnimConfig.DELETE_ANIM_DROP: {
                // Exact match with ChatListItemAnimator: ty -> +48dp, rot -> ±4deg, alpha -> 0, 230ms EASE_IN
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 1f, 0f),
                        ObjectAnimator.ofFloat(bubble, View.TRANSLATION_Y, 0f, dp(48)),
                        ObjectAnimator.ofFloat(bubble, View.ROTATION, 0f, isOut ? 4f : -4f)
                );
                set.setDuration(230L);
                set.setInterpolator(CubicBezierInterpolator.EASE_IN);
                break;
            }
            case MessageAnimConfig.DELETE_ANIM_POP_OUT:
            default: {
                // Exact match with ChatListItemAnimator: scale -> 1.16, alpha -> 0, 200ms EASE_OUT_QUINT
                set.playTogether(
                        ObjectAnimator.ofFloat(bubble, View.ALPHA, 1f, 0f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_X, 1f, 1.16f),
                        ObjectAnimator.ofFloat(bubble, View.SCALE_Y, 1f, 1.16f)
                );
                set.setDuration(200L);
                set.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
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

    /**
     * Lightweight particle dissolve overlay matching Telegram's ThanosEffect visual for delete preview.
     */
    private static final class DissolveOverlayView extends View {
        private static final class Particle {
            float x, y, vx, vy, radius, delay;
            int color;
        }

        private final ArrayList<Particle> particles = new ArrayList<>();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Random random = new Random();
        private float progress = 0f;

        DissolveOverlayView(Context context) {
            super(context);
        }

        void clear() {
            particles.clear();
            progress = 0f;
            invalidate();
        }

        void spawnFromBubbles(View inView, int inColor, View outView, int outColor) {
            particles.clear();
            progress = 0f;
            addParticlesForView(inView, inColor, -1f);
            addParticlesForView(outView, outColor, 1f);
            invalidate();
        }

        private void addParticlesForView(View v, int baseColor, float dirBias) {
            int w = v.getWidth();
            int h = v.getHeight();
            if (w <= 0 || h <= 0) return;
            float left = v.getX();
            float top = v.getY();
            int cols = Math.max(10, w / dp(8));
            int rows = Math.max(4, h / dp(8));
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < cols; c++) {
                    Particle p = new Particle();
                    float nx = (c + 0.5f) / cols;
                    float ny = (r + 0.5f) / rows;
                    p.x = left + nx * w + (random.nextFloat() - 0.5f) * dp(3);
                    p.y = top + ny * h + (random.nextFloat() - 0.5f) * dp(3);
                    p.vx = (dirBias * (0.35f + random.nextFloat() * 0.9f) + (random.nextFloat() - 0.5f) * 0.7f) * dp(26);
                    p.vy = (-0.4f - random.nextFloat() * 0.9f) * dp(22);
                    p.radius = dp(1.5f) + random.nextFloat() * dp(1.8f);
                    p.delay = (dirBias > 0 ? nx : (1f - nx)) * 0.25f + random.nextFloat() * 0.15f;
                    p.color = baseColor;
                    particles.add(p);
                }
            }
        }

        void setProgress(float p) {
            progress = p;
            invalidate();
        }

        @Override
        protected void onDraw(@NonNull Canvas canvas) {
            if (particles.isEmpty()) return;
            for (int i = 0, n = particles.size(); i < n; i++) {
                Particle p = particles.get(i);
                float local = (progress - p.delay) / Math.max(0.01f, 1f - p.delay);
                if (local <= 0f) {
                    paint.setColor(p.color);
                    paint.setAlpha(255);
                    canvas.drawCircle(p.x, p.y, p.radius, paint);
                } else if (local < 1f) {
                    float ease = 1f - (1f - local) * (1f - local);
                    float cx = p.x + p.vx * ease;
                    float cy = p.y + p.vy * ease;
                    float r = p.radius * (1f - 0.45f * local);
                    paint.setColor(p.color);
                    paint.setAlpha((int) (255 * (1f - local)));
                    canvas.drawCircle(cx, cy, r, paint);
                }
            }
        }
    }
}

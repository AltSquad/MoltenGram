package app.exteraless.badges;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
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
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.BottomSheetWithRecyclerListView;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.LinkSpanDrawable;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.TypefaceSpan;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Stories.recorder.ButtonWithCounterView;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Interactive 3D badge preview sheet for MoltenGram / AltSquad contributors and official resources.
 */
public final class MoltenBadgeSheet extends BottomSheetWithRecyclerListView {

    private static final String BADGE_BOT_USERNAME = "Altbadgebot";
    private static final int BOTTOM_FADE = 16;

    private final BaseFragment parentFragment;
    private final MoltenBadge3DView badge3DView;
    private final ArrayList<View> views = new ArrayList<>();
    private final int[] location = new int[2];
    private EnterFrom enterFrom;
    private ValueAnimator enterAnimator;
    private float enterProgress = 1f;
    private UniversalAdapter adapter;
    private CharSequence sheetTitle;
    private boolean touched;

    private static final class EnterFrom {
        final View view;
        final Drawable drawable;
        final float screenX;
        final float screenY;
        final float scale;

        EnterFrom(View view, Drawable drawable, float x, float y) {
            this.view = view;
            this.drawable = drawable;
            int[] loc = new int[2];
            view.getLocationOnScreen(loc);
            this.scale = view.getScaleX();
            this.screenX = loc[0] + x * scale;
            this.screenY = loc[1] + y * view.getScaleY();
        }

        void invalidate() {
            view.invalidate();
        }

        @Nullable
        static EnterFrom of(@Nullable View anchorView) {
            if (!(anchorView instanceof SimpleTextView) || !anchorView.isAttachedToWindow()) {
                return null;
            }
            SimpleTextView stv = (SimpleTextView) anchorView;
            Drawable d = stv.getRightDrawable2();
            if (d != null && (stv.rightDrawable2X > 0 || stv.rightDrawable2Y > 0)) {
                return new EnterFrom(stv, d, stv.rightDrawable2X, stv.rightDrawable2Y);
            }
            Drawable d1 = stv.getRightDrawable();
            if (d1 != null && (stv.rightDrawableX > 0 || stv.rightDrawableY > 0)) {
                return new EnterFrom(stv, d1, stv.rightDrawableX, stv.rightDrawableY);
            }
            return null;
        }
    }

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
        MoltenBadgesController.BadgeInfo info = MoltenBadgesController.getBadge(rawEntityId);
        MoltenBadgeSheet sheet = new MoltenBadgeSheet(
                fragment,
                info,
                entityName,
                isChat,
                account >= 0 ? account : UserConfig.selectedAccount,
                resourcesProvider != null ? resourcesProvider : fragment.getResourceProvider()
        );
        sheet.enterFrom = EnterFrom.of(anchorView);
        fragment.showDialog(sheet);
    }

    private MoltenBadgeSheet(
            @NonNull BaseFragment fragment,
            @Nullable MoltenBadgesController.BadgeInfo info,
            @Nullable String entityName,
            boolean isChat,
            int account,
            @Nullable Theme.ResourcesProvider resourcesProvider
    ) {
        super(fragment.getParentActivity(), fragment, false, false, false, true, ActionBarType.FADING, resourcesProvider);
        this.parentFragment = fragment;
        this.currentAccount = account;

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

        // Header containing the 3D badge inside the sheet.
        FrameLayout header = new FrameLayout(context);
        header.setClipChildren(false);
        badge3DView = new MoltenBadge3DView(context, resourcesProvider);
        if (info != null && info.number > 0) {
            badge3DView.setEngravingText("#" + info.number);
        } else {
            badge3DView.setEngravingText("ALTSQUAD");
        }
        header.addView(badge3DView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 190, Gravity.TOP, 0, 10, 0, 0));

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

    @Override
    protected boolean onCustomOpenAnimation() {
        if (enterFrom == null) {
            badge3DView.iconView.startEnterAnimation(-360, 100);
            return false;
        }
        final EnterFrom from = enterFrom;
        enterProgress = 0f;
        badge3DView.setIconHidden(true);
        from.drawable.setAlpha(0);
        from.invalidate();
        badge3DView.iconView.startEnterAnimation(-360, 100);

        enterAnimator = ValueAnimator.ofFloat(0f, 1f);
        enterAnimator.addUpdateListener(animation -> {
            enterProgress = (float) animation.getAnimatedValue();
            container.invalidate();
        });
        enterAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                enterProgress = 1f;
                badge3DView.setIconHidden(false);
                container.postOnAnimation(() -> {
                    enterFrom = null;
                    container.invalidate();
                });
                ValueAnimator alphaBack = ValueAnimator.ofInt(0, 255);
                alphaBack.addUpdateListener(a -> {
                    from.drawable.setAlpha((Integer) a.getAnimatedValue());
                    from.invalidate();
                });
                alphaBack.start();
            }
        });
        enterAnimator.setDuration(600);
        enterAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
        enterAnimator.start();
        return super.onCustomOpenAnimation();
    }

    @Override
    protected void mainContainerDispatchDraw(Canvas canvas) {
        super.mainContainerDispatchDraw(canvas);
        final EnterFrom from = enterFrom;
        if (from == null) {
            return;
        }
        final View icon = badge3DView.getIconView();
        container.getLocationOnScreen(location);
        final float cxFrom = from.screenX - location[0];
        final float cyFrom = from.screenY - location[1];
        final int containerX = location[0];
        final int containerY = location[1];
        icon.getLocationOnScreen(location);
        final float cxTo = location[0] - containerX + icon.getWidth() / 2f;
        final float cyTo = location[1] - containerY + icon.getHeight() / 2f - containerView.getTranslationY();

        final Drawable drawable = from.drawable instanceof AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable
                && ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) from.drawable).getDrawable() != null
                ? ((AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable) from.drawable).getDrawable()
                : from.drawable;
        final ColorFilter colorFilter = drawable != from.drawable ? from.drawable.getColorFilter() : null;
        final float fromSize = from.scale * drawable.getIntrinsicWidth();
        final float toSize = icon.getHeight() * 0.8f;
        if (fromSize <= 0 || toSize <= 0) {
            return;
        }
        final float x = AndroidUtilities.lerp(cxFrom, cxTo, CubicBezierInterpolator.EASE_OUT_QUINT.getInterpolation(enterProgress));
        final float y = AndroidUtilities.lerp(cyFrom, cyTo, enterProgress);

        final float drawableFade = 1f - Utilities.clamp(enterProgress / 0.16f, 1f, 0f);
        if (drawableFade > 0.01f) {
            canvas.save();
            float s = AndroidUtilities.lerp(from.scale, toSize / fromSize * from.scale, enterProgress);
            canvas.scale(s, s, x, y);
            drawable.setBounds(
                    (int) x - drawable.getIntrinsicWidth() / 2,
                    (int) y - drawable.getIntrinsicHeight() / 2,
                    (int) x + drawable.getIntrinsicWidth() / 2,
                    (int) y + drawable.getIntrinsicHeight() / 2
            );
            drawable.setAlpha((int) (255 * drawableFade));
            if (colorFilter != null) {
                drawable.setColorFilter(colorFilter);
            }
            drawable.draw(canvas);
            if (colorFilter != null) {
                drawable.setColorFilter(null);
            }
            drawable.setAlpha(drawable == from.drawable ? 0 : 255);
            canvas.restore();
        }

        canvas.save();
        float s = AndroidUtilities.lerp(fromSize / toSize, 1f, enterProgress);
        canvas.scale(s, s, x, y);
        canvas.translate(x - icon.getWidth() / 2f, y - icon.getHeight() / 2f);
        icon.draw(canvas);
        canvas.restore();
    }

    @Override
    public void dismiss() {
        if (enterAnimator != null) {
            enterAnimator.cancel();
            enterAnimator = null;
        }
        super.dismiss();
    }

    private View createNumberPill(Context context, String text) {
        GradientDrawable background = new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{badge3DView.color1, badge3DView.color2}
        );
        background.setCornerRadius(dp(12));

        int midColor = ColorUtils.blendARGB(badge3DView.color1, badge3DView.color2, 0.5f);
        int pillTextColor = MoltenBadgeHint.resolveTextColor(midColor);

        TextView pill = new TextView(context);
        pill.setBackground(background);
        pill.setTypeface(AndroidUtilities.bold());
        pill.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        pill.setTextColor(pillTextColor);
        pill.setText(text);
        pill.setGravity(Gravity.CENTER);
        pill.setPadding(dp(10), 0, dp(10), 0);

        FrameLayout pillContainer = new FrameLayout(context);
        pillContainer.addView(pill, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, 24, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 12));
        return pillContainer;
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
        if (info != null && info.number > 0) {
            return "Бейдж #" + info.number;
        }
        return "Бейдж AltSquad";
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

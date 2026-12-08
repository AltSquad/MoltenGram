package app.exteraless.plugins.ui;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DocumentObject;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SvgHelper;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.LinkSpanDrawable;
import org.telegram.ui.Components.ScaleStateListAnimator;

final class PluginsEmptyCell extends FrameLayout implements NotificationCenter.NotificationCenterDelegate {

    private static final String EMPTY_CART_EMOJI = "\uD83D\uDED2";

    private final int currentAccount;
    private final LinearLayout content;
    private final BackupImageView iconView;
    private final TextView titleView;
    private final LinkSpanDrawable.LinksTextView hintView;
    private final TextView storeButton;

    private boolean initialized;
    private boolean contentVisible;
    private int animationGeneration;

    PluginsEmptyCell(Context context, int currentAccount) {
        super(context);
        this.currentAccount = currentAccount;
        setClipChildren(false);
        setClipToPadding(false);

        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        addView(content, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT, Gravity.CENTER));

        iconView = new BackupImageView(context);
        iconView.setAspectFit(true);
        iconView.getImageReceiver().setAutoRepeat(2);
        content.addView(iconView, LayoutHelper.createLinear(112, 112, Gravity.CENTER,
                0, 0, 0, 14));
        updateCartIcon();

        titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setGravity(Gravity.CENTER);
        titleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        content.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 28, 0, 28, 8));

        hintView = new LinkSpanDrawable.LinksTextView(context);
        hintView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        hintView.setGravity(Gravity.CENTER);
        hintView.setLineSpacing(dp(2), 1f);
        hintView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        hintView.setLinkTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText));
        content.addView(hintView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT,
                LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 32, 0, 32, 0));

        storeButton = new TextView(context);
        storeButton.setText(LocaleController.getString(R.string.PluginsEmptyOpenStore));
        storeButton.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        storeButton.setTypeface(AndroidUtilities.bold());
        storeButton.setGravity(Gravity.CENTER);
        storeButton.setTextColor(Theme.getColor(Theme.key_featuredStickers_buttonText));
        storeButton.setBackground(Theme.AdaptiveRipple.filledRect(
                Theme.getColor(Theme.key_featuredStickers_addButton), 24f));
        storeButton.setPadding(dp(28), 0, dp(28), 0);
        storeButton.setMinWidth(dp(220));
        ScaleStateListAnimator.apply(storeButton, 0.03f, 1.5f);
        content.addView(storeButton, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT,
                48, Gravity.CENTER, 24, 20, 24, 0));
    }

    void setOnStoreClick(Runnable onStoreClick) {
        storeButton.setOnClickListener(onStoreClick != null ? v -> onStoreClick.run() : null);
    }

    void setStoreButtonText(CharSequence text) {
        storeButton.setText(TextUtils.isEmpty(text)
                ? LocaleController.getString(R.string.PluginsEmptyOpenStore)
                : text);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.stickersDidLoad);
        updateCartIcon();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.stickersDidLoad);
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.stickersDidLoad
                && args.length > 0
                && args[0] instanceof Integer
                && (Integer) args[0] == MediaDataController.TYPE_EMOJI) {
            updateCartIcon();
        }
    }

    private void updateCartIcon() {
        MediaDataController controller = MediaDataController.getInstance(currentAccount);
        TLRPC.Document document = controller.getEmojiAnimatedSticker(EMPTY_CART_EMOJI);
        Drawable emojiDrawable = Emoji.getEmojiBigDrawable(EMPTY_CART_EMOJI);
        if (document != null) {
            SvgHelper.SvgDrawable svgThumb = DocumentObject.getSvgThumb(
                    document.thumbs, Theme.key_emptyListPlaceholder, 0.2f);
            if (svgThumb != null) {
                svgThumb.overrideWidthAndHeight(512, 512);
            }
            Drawable thumb = svgThumb != null ? svgThumb : emojiDrawable;
            iconView.setImage(ImageLocation.getForDocument(document), "112_112", "tgs", thumb, document);
        } else {
            controller.checkStickers(MediaDataController.TYPE_EMOJI);
            iconView.setImageDrawable(emojiDrawable);
        }
    }

    private void applyContent(CharSequence title, CharSequence text, boolean showStoreButton) {
        boolean hasTitle = !TextUtils.isEmpty(title);
        titleView.setText(title);
        titleView.setVisibility(hasTitle ? VISIBLE : GONE);
        hintView.setText(text);
        storeButton.setVisibility(showStoreButton ? VISIBLE : GONE);
    }

    void setState(boolean visible, CharSequence title, CharSequence text, boolean showStoreButton, boolean animated) {
        boolean textChanged = !TextUtils.equals(hintView.getText(), text)
                || !TextUtils.equals(titleView.getText(), title)
                || (storeButton.getVisibility() == VISIBLE) != showStoreButton;
        if (initialized && visible == contentVisible) {
            if (!textChanged) {
                return;
            }
            if (!visible) {
                applyContent(title, text, showStoreButton);
                return;
            }
        }
        int generation = ++animationGeneration;
        content.animate().setListener(null).cancel();

        if (!initialized || !animated || !isAttachedToWindow()) {
            applyContent(title, text, showStoreButton);
            contentVisible = visible;
            initialized = true;
            content.setAlpha(visible ? 1f : 0f);
            content.setVisibility(visible ? VISIBLE : INVISIBLE);
            content.setEnabled(visible);
            hintView.setEnabled(visible);
            storeButton.setEnabled(visible && showStoreButton);
            return;
        }

        initialized = true;
        content.setEnabled(visible);
        hintView.setEnabled(visible);
        storeButton.setEnabled(visible && showStoreButton);

        if (textChanged && visible && contentVisible) {
            content.animate()
                    .alpha(0f)
                    .setDuration(90)
                    .withEndAction(() -> {
                        if (generation != animationGeneration) {
                            return;
                        }
                        applyContent(title, text, showStoreButton);
                        content.animate()
                                .alpha(1f)
                                .setDuration(150)
                                .withEndAction(null)
                                .start();
                    })
                    .start();
        } else {
            if (textChanged) {
                applyContent(title, text, showStoreButton);
            }
            content.setVisibility(VISIBLE);
            content.animate()
                    .alpha(visible ? 1f : 0f)
                    .setDuration(180)
                    .withEndAction(() -> {
                        if (generation == animationGeneration && !visible) {
                            content.setVisibility(INVISIBLE);
                        }
                    })
                    .start();
        }
        contentVisible = visible;
    }

    void updateColors() {
        titleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        hintView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        hintView.setLinkTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText));
        storeButton.setTextColor(Theme.getColor(Theme.key_featuredStickers_buttonText));
        storeButton.setBackground(Theme.AdaptiveRipple.filledRect(
                Theme.getColor(Theme.key_featuredStickers_addButton), 24f));
    }
}

package org.telegram.ui.Components;

import android.graphics.drawable.Drawable;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLObject;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.Theme;
import com.exteragram.messenger.api.dto.BadgeDTO;
import com.exteragram.messenger.badges.BadgesController;

import org.telegram.ui.Components.Premium.PremiumGradient;

public class StatusBadgeComponent {

    private final AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable statusDrawable;
    private Drawable verifiedDrawable;

    public StatusBadgeComponent(View parentView) {
        this(parentView, 18);
    }

    public StatusBadgeComponent(View parentView, int sizeDp) {
        statusDrawable = new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(parentView, AndroidUtilities.dp(sizeDp));
    }

    public Drawable updateDrawable(TLObject object, int colorFilter, boolean animated) {
        if (object instanceof TLGen_User) {
            return updateDrawable((TLGen_User) object, null, colorFilter, animated);
        } else if (object instanceof TLGen_Chat) {
            return updateDrawable(null, (TLGen_Chat) object, colorFilter, animated);
        }
        return updateDrawable(null, null, colorFilter, animated);
    }

    public Drawable updateDrawable(TLGen_User user, TLGen_Chat chat, int colorFilter, boolean animated) {
        if (chat != null && chat.verified) {
            statusDrawable.set(verifiedDrawable = (verifiedDrawable == null ? new CombinedDrawable(Theme.dialogs_verifiedDrawable, Theme.dialogs_verifiedCheckDrawable) : verifiedDrawable), animated);
            statusDrawable.setParticles(false, animated);
            statusDrawable.setColor(null);
        } else if (chat != null && DialogObject.getEmojiStatusDocumentId(chat.emoji_status) != 0) {
            statusDrawable.set(DialogObject.getEmojiStatusDocumentId(chat.emoji_status), animated);
            statusDrawable.setParticles(DialogObject.isEmojiStatusCollectible(chat.emoji_status), animated);
            statusDrawable.setColor(colorFilter);
        } else if (user != null && user.verified) {
            statusDrawable.set(verifiedDrawable = (verifiedDrawable == null ? new CombinedDrawable(Theme.dialogs_verifiedDrawable, Theme.dialogs_verifiedCheckDrawable) : verifiedDrawable), animated);
            statusDrawable.setParticles(false, animated);
            statusDrawable.setColor(null);
        } else if (user != null && UserObject.getEmojiStatusDocumentId(user) != null) {
            statusDrawable.set(UserObject.getEmojiStatusDocumentId(user), animated);
            statusDrawable.setParticles(UserObject.isEmojiStatusCollectible(user), animated);
            statusDrawable.setColor(colorFilter);
        } else {
            BadgeDTO badge = BadgesController.INSTANCE.getBadge(user != null ? user : chat);
            if (badge != null && badge.getDocumentId() != 0) {
                statusDrawable.set(badge.getDocumentId(), animated);
                statusDrawable.setParticles(true, animated);
                statusDrawable.setColor(colorFilter);
            } else if (user != null && user.premium) {
                statusDrawable.set(PremiumGradient.getInstance().premiumStarDrawableMini, animated);
                statusDrawable.setParticles(false, animated);
                statusDrawable.setColor(colorFilter);
            } else {
                statusDrawable.set((Drawable) null, animated);
                statusDrawable.setParticles(false, animated);
                statusDrawable.setColor(null);
            }
        }
        return statusDrawable;
    }

    public Drawable getDrawable() {
        return statusDrawable;
    }

    public void onAttachedToWindow() {
        statusDrawable.attach();
    }

    public void onDetachedFromWindow() {
        statusDrawable.detach();
    }
}

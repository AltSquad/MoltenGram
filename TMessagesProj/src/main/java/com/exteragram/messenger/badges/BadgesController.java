package com.exteragram.messenger.badges;

import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;

import com.exteragram.messenger.api.dto.BadgeDTO;
import com.exteragram.messenger.badges.source.ApiBadgeSource;
import com.exteragram.messenger.utils.text.LocaleUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.*;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.Bulletin;
import org.telegram.ui.Components.BulletinFactory;

import java.util.function.Consumer;

/**
 * Локальный аналог {@code com.exteragram.messenger.badges.BadgesController}.
 *
 * У exteraGram значки приходят с их сервера; сюда это не переносится, поэтому
 * хранилище локальное — SharedPreferences. Плагины каталога подменяют
 * {@link #getBadge}, {@link #isExtera} и {@link #isDeveloper} через Xposed и
 * рисуют значки сами, им нужен именно этот набор имён.
 */
public final class BadgesController {

    public static final BadgesController INSTANCE = new BadgesController();

    private static final ApiBadgeSource apiBadgeSource = new ApiBadgeSource();

    private static final String PREFS_NAME = "exteraless_badges";
    private static final String KEY_DOCUMENT = "badge_document_";
    private static final String KEY_TEXT = "badge_text_";

    private BadgesController() {
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS_NAME, 0);
    }

    private static long selfId() {
        TLGen_User self = UserConfig.getInstance(UserConfig.selectedAccount).getCurrentUser();
        return self == null ? 0 : self.id;
    }

    public BadgeDTO getBadge() {
        return getBadgeFor(selfId());
    }

    public BadgeDTO getBadge(TLObject object) {
        if (object instanceof TLGen_User) {
            return getBadgeFor(((TLGen_User) object).id);
        }
        if (object instanceof TLGen_Chat) {
            return getBadgeFor(((TLGen_Chat) object).id);
        }
        return null;
    }

    public BadgeDTO getVerificationBadge(TLObject object) {
        long id = 0L;
        boolean isChat = false;
        if (object instanceof TLGen_User) {
            id = ((TLGen_User) object).id;
        } else if (object instanceof TLGen_Chat) {
            id = ((TLGen_Chat) object).id;
            isChat = true;
        }
        if (id == 0L) {
            return null;
        }
        long moltenDocId = app.exteraless.badges.MoltenBadgesController.getVerificationBadgeId(id);
        if (moltenDocId == 0L) {
            return null;
        }
        app.exteraless.badges.MoltenBadgesController.BadgeInfo info =
                app.exteraless.badges.MoltenBadgesController.getBadge(id);
        String desc = info != null
                ? app.exteraless.badges.MoltenBadgesController.formatDescription(info, "", isChat)
                : null;
        return new BadgeDTO(moltenDocId, desc);
    }

    public ApiBadgeSource getApiBadgeSource() {
        return apiBadgeSource;
    }

    private BadgeDTO getBadgeFor(long id) {
        if (id == 0) {
            return null;
        }
        long moltenDocId = app.exteraless.badges.MoltenBadgesController.getEmojiStatusBadgeId(id);
        if (moltenDocId != 0L) {
            app.exteraless.badges.MoltenBadgesController.BadgeInfo info =
                    app.exteraless.badges.MoltenBadgesController.getBadge(id);
            String desc = info != null
                    ? app.exteraless.badges.MoltenBadgesController.formatDescription(info, "", false)
                    : null;
            return new BadgeDTO(moltenDocId, desc);
        }
        BadgeDTO fromSource = apiBadgeSource.getBadge(id, id > 0);
        if (fromSource != null) {
            return fromSource;
        }
        SharedPreferences preferences = prefs();
        long documentId = preferences.getLong(KEY_DOCUMENT + id, 0);
        if (documentId == 0) {
            return null;
        }
        return new BadgeDTO(documentId, preferences.getString(KEY_TEXT + id, null));
    }

    public BadgeDTO getDefaultBadge() {
        return null;
    }

    public BadgeDTO getDefaultBadge(TLGen_User user) {
        return null;
    }

    public BadgeDTO getSecondaryBadge(TLGen_User user) {
        return null;
    }

    public boolean hasBadge() {
        return getBadge() != null;
    }

    public boolean hasBadge(TLObject object) {
        return getBadge(object) != null;
    }

    public boolean canChangeBadge() {
        return canChangeBadge(UserConfig.getInstance(UserConfig.selectedAccount).getCurrentUser());
    }

    public boolean canChangeBadge(TLGen_User user) {
        return user != null && (user.id == selfId() || apiBadgeSource.canChangeBadge(user.id));
    }

    public boolean isDeveloper() {
        return apiBadgeSource.isDeveloper(selfId());
    }

    public boolean isDeveloper(TLGen_User user) {
        if (user == null) return false;
        app.exteraless.badges.MoltenBadgesController.BadgeInfo info =
                app.exteraless.badges.MoltenBadgesController.getBadge(user.id);
        if (info != null && "DEVELOPER".equalsIgnoreCase(info.role)) {
            return true;
        }
        return apiBadgeSource.isDeveloper(user.id);
    }

    public boolean isExtera(long id) {
        return false;
    }

    public boolean isExtera(TLGen_Chat chat) {
        return false;
    }

    public boolean isTrusted(long id) {
        return false;
    }

    public boolean shouldUseSecondaryBadgeSlot(TLGen_User user, BadgeDTO badge) {
        return false;
    }

    public void updateBadge(BadgeDTO badge, Consumer<String> callback) {
        long id = selfId();
        if (id != 0) {
            SharedPreferences.Editor editor = prefs().edit();
            if (badge == null) {
                editor.remove(KEY_DOCUMENT + id).remove(KEY_TEXT + id);
            } else {
                editor.putLong(KEY_DOCUMENT + id, badge.getDocumentId())
                        .putString(KEY_TEXT + id, badge.getText());
            }
            editor.apply();
        }
        if (callback != null) {
            callback.accept("ok");
        }
    }

    public void showBadgeBulletin(BaseFragment fragment, BadgeDTO badge, TLGen_Chat chat,
                                  Theme.ResourcesProvider resourcesProvider, int account) {
        showBadgeBulletin(fragment, badge, chat, resourcesProvider, account, null, Boolean.FALSE, null);
    }

    public void showBadgeBulletin(BaseFragment fragment, BadgeDTO badge, TLGen_Chat chat,
                                  Theme.ResourcesProvider resourcesProvider, int account,
                                  View anchorView) {
        showBadgeBulletin(fragment, badge, chat, resourcesProvider, account, null, Boolean.FALSE, anchorView);
    }

    public void showBadgeBulletin(BaseFragment fragment, BadgeDTO badge, TLGen_Chat chat,
                                  Theme.ResourcesProvider resourcesProvider, int account,
                                  FrameLayout containerLayout, Boolean showButton) {
        showBadgeBulletin(fragment, badge, chat, resourcesProvider, account, containerLayout, showButton, null);
    }

    public void showBadgeBulletin(BaseFragment fragment, BadgeDTO badge, TLGen_Chat chat,
                                  Theme.ResourcesProvider resourcesProvider, int account,
                                  FrameLayout containerLayout, Boolean showButton, View anchorView) {
        if (chat == null || badge == null) {
            return;
        }
        if (app.exteraless.badges.MoltenBadgesController.getBadge(chat.id) != null) {
            showMoltenBadgeBulletin(fragment, badge, chat.id, chat.title, true, resourcesProvider, account, containerLayout, anchorView);
            return;
        }
        showBadgeBulletin(fragment, badge, formatBadgeText(badge, chat.title), resourcesProvider, account, containerLayout);
    }

    public void showBadgeBulletin(BaseFragment fragment, BadgeDTO badge, TLGen_User user,
                                  Theme.ResourcesProvider resourcesProvider, int account) {
        showBadgeBulletin(fragment, badge, user, resourcesProvider, account, null, Boolean.FALSE, null);
    }

    public void showBadgeBulletin(BaseFragment fragment, BadgeDTO badge, TLGen_User user,
                                  Theme.ResourcesProvider resourcesProvider, int account,
                                  View anchorView) {
        showBadgeBulletin(fragment, badge, user, resourcesProvider, account, null, Boolean.FALSE, anchorView);
    }

    public void showBadgeBulletin(BaseFragment fragment, BadgeDTO badge, TLGen_User user,
                                  Theme.ResourcesProvider resourcesProvider, int account,
                                  FrameLayout containerLayout, Boolean showButton) {
        showBadgeBulletin(fragment, badge, user, resourcesProvider, account, containerLayout, showButton, null);
    }

    public void showBadgeBulletin(BaseFragment fragment, BadgeDTO badge, TLGen_User user,
                                  Theme.ResourcesProvider resourcesProvider, int account,
                                  FrameLayout containerLayout, Boolean showButton, View anchorView) {
        if (user == null || badge == null) {
            return;
        }
        if (app.exteraless.badges.MoltenBadgesController.getBadge(user.id) != null) {
            showMoltenBadgeBulletin(fragment, badge, user.id, UserObject.getUserName(user), false, resourcesProvider, account, containerLayout, anchorView);
            return;
        }
        showBadgeBulletin(fragment, badge, formatBadgeText(badge, UserObject.getUserName(user)), resourcesProvider, account, containerLayout);
    }

    private void showMoltenBadgeBulletin(BaseFragment fragment, BadgeDTO badge, long id, String name, boolean isChat,
                                         Theme.ResourcesProvider resourcesProvider, int account,
                                         FrameLayout containerLayout, View anchorView) {
        app.exteraless.badges.MoltenBadgesController.BadgeInfo info =
                app.exteraless.badges.MoltenBadgesController.getBadge(id);
        if (app.exteraless.badges.MoltenBadgesController.isSupporterRole(info)
                && fragment != null && fragment.getParentActivity() != null) {
            app.exteraless.badges.MoltenBadgeSheet.show(
                    fragment, id, name, isChat,
                    badge != null ? badge.getDocumentId() : 0L,
                    resourcesProvider, account, anchorView
            );
            return;
        }
        CharSequence text = info != null
                ? app.exteraless.badges.MoltenBadgesController.formatDescriptionSpannable(info, name, isChat)
                : formatBadgeText(badge, name);
        BulletinFactory factory = containerLayout != null
                ? BulletinFactory.of(containerLayout, resourcesProvider)
                : BulletinFactory.of(fragment);
        if (factory == null) {
            return;
        }
        long docId = badge != null ? badge.getDocumentId() : 0L;
        if (docId == 0L && info != null) {
            docId = app.exteraless.badges.MoltenBadgesController.resolveDocumentId(info);
        }
        showCustomEmojiBadgeBulletin(factory, account, docId, text, resourcesProvider);
    }

    public void showBadgeBulletin(BaseFragment fragment, TLGen_User user,
                                  Theme.ResourcesProvider resourcesProvider, int account,
                                  FrameLayout containerLayout, Boolean showButton) {
        showBadgeBulletin(fragment, getBadge(user), user, resourcesProvider, account, containerLayout, showButton);
    }

    private void showBadgeBulletin(BaseFragment fragment, BadgeDTO badge, CharSequence text,
                                   Theme.ResourcesProvider resourcesProvider, int account,
                                   FrameLayout containerLayout) {
        BulletinFactory factory = containerLayout != null
                ? BulletinFactory.of(containerLayout, resourcesProvider)
                : BulletinFactory.of(fragment);
        if (factory == null || badge == null) {
            return;
        }
        showCustomEmojiBadgeBulletin(factory, account, badge.getDocumentId(), text, resourcesProvider);
    }

    private void showCustomEmojiBadgeBulletin(BulletinFactory factory, int account, long documentId,
                                              CharSequence text, Theme.ResourcesProvider resourcesProvider) {
        TLRPC.Document doc = documentId != 0L ? AnimatedEmojiDrawable.findDocument(account, documentId) : null;
        if (doc != null) {
            factory.createEmojiBulletin(doc, text)
                    .wrapContent()
                    .show();
            return;
        }
        if (documentId != 0L && factory.getContext() != null) {
            Bulletin.LottieLayout layout = new Bulletin.LottieLayout(factory.getContext(), resourcesProvider);
            AnimatedEmojiDrawable emojiDrawable = new AnimatedEmojiDrawable(
                    AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES_LARGE, account, documentId);
            layout.imageView.setImageDrawable(emojiDrawable);
            layout.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                    emojiDrawable.addView(layout.imageView);
                }

                @Override
                public void onViewDetachedFromWindow(View v) {
                    emojiDrawable.removeView(layout.imageView);
                }
            });
            layout.textView.setText(text);
            layout.textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            layout.textView.setSingleLine(false);
            layout.textView.setMaxLines(3);
            factory.create(layout, Bulletin.DURATION_LONG)
                    .wrapContent()
                    .show();
            return;
        }
        factory.createSimpleBulletin(org.telegram.messenger.R.raw.info, text)
                .wrapContent()
                .show();
    }

    private CharSequence formatBadgeText(BadgeDTO badge, CharSequence fallbackText) {
        String text = badge.getText();
        if (TextUtils.isEmpty(text)) {
            return fallbackText;
        }
        CharSequence formatted = LocaleUtils.formatWithUsernames(text);
        return formatted != null ? formatted : fallbackText;
    }
}

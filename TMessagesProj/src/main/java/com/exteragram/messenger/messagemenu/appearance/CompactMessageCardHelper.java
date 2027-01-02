/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.messagemenu.appearance;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.dpf2;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.ColorUtils;

import com.exteragram.messenger.utils.chats.StickerTime;

import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;

public final class CompactMessageCardHelper {

    public static final class CellMetrics {
        public int compactLeft;
        public float compactRight;
        public int compactContentWidth;
        public float groupOffsetX;
        public final RectF headerBounds = new RectF();
        public boolean hasRichExtras;
        public boolean hasBotButtons;
        public float nonPureRight;
        public final RectF reactionsBounds = new RectF();
        public final RectF commentBounds = new RectF();
        public final RectF roundExtrasBounds = new RectF();
        public final RectF sideButtonBounds = new RectF();
        public boolean isRunFollowUp;
        public boolean timeAfterText;
        public boolean hasNewLineForTime;
        public boolean hasEffect;
        public float timeX;
        public float timeY;

        public void reset() {
            compactLeft = 0;
            compactRight = 0f;
            compactContentWidth = 0;
            groupOffsetX = 0f;
            headerBounds.setEmpty();
            hasRichExtras = false;
            hasBotButtons = false;
            nonPureRight = 0f;
            reactionsBounds.setEmpty();
            commentBounds.setEmpty();
            roundExtrasBounds.setEmpty();
            sideButtonBounds.setEmpty();
            isRunFollowUp = false;
            timeAfterText = false;
            hasNewLineForTime = false;
            hasEffect = false;
            timeX = 0f;
            timeY = 0f;
        }
    }

    private static final int CARD_PAD_H_DP = 10;
    private static final int CARD_PAD_V_DP = 8;
    private static final int MIN_EDGE_MARGIN_DP = 6;
    private static final int MIN_RADIUS_DP = 12;
    private static final int MAX_RADIUS_DP = 20;
    private static final int DARK_SURFACE_LIFT_ALPHA = 0x12;
    private static final int LIGHT_STROKE_ALPHA = 0x12;
    private static final int DARK_STROKE_ALPHA = 0x1A;
    private static final float STROKE_WIDTH_DP = 0.66f;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF strokeRect = new RectF();

    public CompactMessageCardHelper() {
        strokePaint.setStyle(Paint.Style.STROKE);
    }

    public static boolean liftsSurface(@Nullable Theme.ResourcesProvider resourcesProvider) {
        return resourcesProvider != null ? resourcesProvider.isDark() : Theme.isCurrentThemeDark();
    }

    public int computeMenuBounds(@NonNull ChatMessageCell cell, @NonNull RectF out) {
        out.setEmpty();
        final MessageObject messageObject = cell.getMessageObject();
        if (messageObject == null || !cell.isCompactMode()) {
            return 0;
        }
        final float padTop = cell.getPaddingTop();
        final MessageObject.GroupedMessagePosition pos = cell.getCurrentPosition();
        boolean needsCard = false;

        final ImageReceiver photo = cell.getPhotoImage();
        final boolean hasPhoto = cell.drawPhotoImage && photo != null && photo.getImageWidth() > 0 && photo.getImageHeight() > 0;
        if (hasPhoto) {
            out.union(photo.getImageX(), photo.getImageY(), photo.getImageX2(), photo.getImageY2());
        }

        final int type = messageObject.type;
        final boolean isPureMedia = hasPhoto
                && cell.captionLayout == null
                && (type == MessageObject.TYPE_PHOTO || type == MessageObject.TYPE_VIDEO || type == MessageObject.TYPE_GIF
                        || type == MessageObject.TYPE_STICKER || type == MessageObject.TYPE_ANIMATED_STICKER
                        || messageObject.isDice()
                        || (type == MessageObject.TYPE_ROUND_VIDEO && !messageObject.isVoiceTranscriptionOpen()));

        if (!isPureMedia) {
            final int bgLeft = cell.getBackgroundDrawableLeft();
            final int bgRight = cell.getBackgroundDrawableRight();
            final float bl = bgRight > bgLeft ? bgLeft : cell.getBoundsLeft();
            final float br = bgRight > bgLeft ? bgRight : cell.getBoundsRight();
            final float bt = bgRight > bgLeft ? Math.max(dp(4), cell.getBackgroundDrawableTop()) : dp(4);
            final float bb = bgRight > bgLeft
                    ? Math.max(bt + dp(1), cell.getBackgroundDrawableBottom() + cell.transitionParams.deltaBottom)
                    : Math.max(bt + dp(1), cell.getMeasuredHeight() - padTop - cell.getPaddingBottom() - dp(4));
            if (br > bl) {
                out.union(bl, bt, br, bb);
            }
            if (type != MessageObject.TYPE_EMOJIS) {
                needsCard = true;
            }
        }

        final MessageObject.TextLayoutBlocks captionLayout = cell.captionLayout;
        if (captionLayout != null && (pos == null
                || ((pos.flags & cell.captionFlag()) != 0 && (pos.flags & MessageObject.POSITION_FLAG_LEFT) != 0))) {
            final float cx = cell.getBoundsLeft();
            final float cw = Math.max(0, captionLayout.textWidth);
            out.union(cx, cell.captionY, Math.min(cell.getBoundsRight(), cx + cw),
                    cell.captionY + captionLayout.textHeight(cell.transitionParams));
            needsCard = true;
        }

        if (cell.timeLayout != null && cell.timeWidth > 0
                && !StickerTime.isHidden(messageObject)
                && type != MessageObject.TYPE_JOINED_CHANNEL && type != MessageObject.TYPE_PHONE_CALL
                && !(messageObject.deleted && pos != null)
                && (pos == null || pos.last)) {
            needsCard = true;
        }

        if (out.isEmpty()) {
            return 0;
        }
        out.offset(0f, padTop);
        return needsCard ? 2 : 1;
    }

    public static boolean computeCardBounds(
            @NonNull RectF contentBounds,
            int stageWidth,
            int stageHeight,
            boolean clampVertical,
            @NonNull RectF out
    ) {
        out.setEmpty();
        if (contentBounds.isEmpty() || stageWidth <= 0 || stageHeight <= 0) {
            return false;
        }
        final float padH = dp(CARD_PAD_H_DP);
        final float padV = dp(CARD_PAD_V_DP);
        final float minEdge = dp(MIN_EDGE_MARGIN_DP);
        final float left = Math.max(minEdge, contentBounds.left - padH);
        final float right = Math.min(stageWidth - minEdge, contentBounds.right + padH);
        float top = contentBounds.top - padV;
        float bottom = contentBounds.bottom + padV;
        if (clampVertical) {
            top = Math.max(0f, top);
            bottom = Math.min(stageHeight, bottom);
        }
        if (right <= left || bottom <= top) {
            return false;
        }
        out.set(left, top, right, bottom);
        return true;
    }

    public void drawCard(
            @NonNull Canvas canvas,
            @NonNull RectF cardRect,
            @Nullable Theme.ResourcesProvider resourcesProvider,
            float alpha
    ) {
        final float clampedAlpha = Utilities.clamp01(alpha);
        if (clampedAlpha <= 0f || cardRect.isEmpty()) {
            return;
        }
        final boolean dark = liftsSurface(resourcesProvider);
        final int baseBg = Theme.getColor(Theme.key_chat_compact_background, resourcesProvider) | 0xFF000000;
        final int actionTint = Theme.getColor(Theme.key_chat_compact_actionBackground, resourcesProvider);
        final int tintBase = Color.alpha(actionTint) != 0 ? actionTint : (dark ? Color.WHITE : Color.BLACK);
        final int fillColor = dark
                ? ColorUtils.compositeColors(ColorUtils.setAlphaComponent(tintBase, DARK_SURFACE_LIFT_ALPHA), baseBg)
                : baseBg;
        final int strokeColor = ColorUtils.setAlphaComponent(tintBase, dark ? DARK_STROKE_ALPHA : LIGHT_STROKE_ALPHA);

        final float radius = Math.min(
                dp(Utilities.clamp(SharedConfig.bubbleRadius, MAX_RADIUS_DP, MIN_RADIUS_DP)),
                Math.min(cardRect.width(), cardRect.height()) * 0.5f
        );

        fillPaint.setColor(fillColor);
        fillPaint.setAlpha(Math.round(0xFF * clampedAlpha));
        canvas.drawRoundRect(cardRect, radius, radius, fillPaint);

        final float strokeWidth = dpf2(STROKE_WIDTH_DP);
        final float halfStroke = strokeWidth * 0.5f;
        strokeRect.set(
                cardRect.left + halfStroke,
                cardRect.top + halfStroke,
                cardRect.right - halfStroke,
                cardRect.bottom - halfStroke
        );
        if (strokeRect.width() > 0f && strokeRect.height() > 0f) {
            strokePaint.setStrokeWidth(strokeWidth);
            strokePaint.setColor(strokeColor);
            strokePaint.setAlpha(Math.round(Color.alpha(strokeColor) * clampedAlpha));
            final float strokeRadius = Math.max(0f, radius - halfStroke);
            canvas.drawRoundRect(strokeRect, strokeRadius, strokeRadius, strokePaint);
        }
    }
}

/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.fonts.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.widget.LinearLayout
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LocaleController
import org.telegram.messenger.MessageObject
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.TLRPC
import org.telegram.tlgen.TLGen_Peer_peerUser
import org.telegram.ui.ActionBar.INavigationLayout
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Cells.ChatMessageCell
import org.telegram.ui.Components.BackgroundGradientDrawable
import org.telegram.ui.Components.LayoutHelper
import org.telegram.utils.wallpaper.drawable.MotionBackgroundDrawable
import java.util.ArrayList

@SuppressLint("ViewConstructor")
internal class FontMessagesPreviewCell(
    context: Context,
    private val parentLayout: INavigationLayout?,
) : LinearLayout(context) {

    private val cells: Array<ChatMessageCell>
    private val messageObjects: Array<MessageObject>
    private var backgroundDrawable: Drawable? = null
    private var oldBackgroundDrawable: Drawable? = null
    private var backgroundGradientDisposable: BackgroundGradientDrawable.Disposable? = null
    private var oldBackgroundGradientDisposable: BackgroundGradientDrawable.Disposable? = null

    init {
        setWillNotDraw(false)
        orientation = VERTICAL
        setPadding(0, AndroidUtilities.dp(11f), 0, AndroidUtilities.dp(11f))

        val date = (System.currentTimeMillis() / 1000L).toInt() - 60 * 60
        messageObjects = arrayOf(
            createTextMessage(R.string.FontPreviewIncoming, date + 60, out = false),
            createTextMessage(R.string.FontPreviewOutgoing, date + 120, out = true),
        )
        cells = Array(messageObjects.size) { index ->
            ChatMessageCell(context, UserConfig.selectedAccount).apply {
                setDelegate(object : ChatMessageCell.ChatMessageCellDelegate {
                    override fun canPerformActions(): Boolean = false
                })
                isChat = false
                setFullyDraw(true)
                setMessageObject(messageObjects[index], null, false, false, false)
                addView(this, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
            }
        }
    }

    override fun invalidate() {
        super.invalidate()
        for (cell in cells) {
            cell.setMessageObject(cell.messageObject, null, false, false, false)
            cell.invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val newDrawable = Theme.getCachedWallpaperNonBlocking()
        if (newDrawable !== backgroundDrawable && newDrawable != null) {
            if (Theme.isAnimatingColor()) {
                oldBackgroundDrawable = backgroundDrawable
                oldBackgroundGradientDisposable = backgroundGradientDisposable
            } else {
                backgroundGradientDisposable?.dispose()
                backgroundGradientDisposable = null
            }
            backgroundDrawable = newDrawable
        }
        val themeAnimationValue = parentLayout?.themeAnimationValue ?: 1f
        for (a in 0 until 2) {
            val drawable = if (a == 0) oldBackgroundDrawable else backgroundDrawable
            if (drawable == null) continue
            val alpha = if (a == 1 && oldBackgroundDrawable != null && parentLayout != null) {
                (255 * themeAnimationValue).toInt()
            } else {
                255
            }
            if (alpha <= 0) continue
            drawable.alpha = alpha
            when (drawable) {
                is ColorDrawable, is GradientDrawable, is MotionBackgroundDrawable -> {
                    drawable.setBounds(0, 0, measuredWidth, measuredHeight)
                    if (drawable is BackgroundGradientDrawable) {
                        backgroundGradientDisposable = drawable.drawExactBoundsSize(canvas, this)
                    } else {
                        drawable.draw(canvas)
                    }
                }
                is BitmapDrawable -> {
                    if (drawable.tileModeX == Shader.TileMode.REPEAT) {
                        canvas.save()
                        val scale = 2.0f / AndroidUtilities.density
                        canvas.scale(scale, scale)
                        drawable.setBounds(0, 0, kotlin.math.ceil((measuredWidth / scale).toDouble()).toInt(), kotlin.math.ceil((measuredHeight / scale).toDouble()).toInt())
                        drawable.draw(canvas)
                        canvas.restore()
                    } else {
                        val viewHeight = measuredHeight
                        val scaleX = measuredWidth.toFloat() / drawable.intrinsicWidth.toFloat()
                        val scaleY = viewHeight.toFloat() / drawable.intrinsicHeight.toFloat()
                        val scale = maxOf(scaleX, scaleY)
                        val width = kotlin.math.ceil((drawable.intrinsicWidth * scale).toDouble()).toInt()
                        val height = kotlin.math.ceil((drawable.intrinsicHeight * scale).toDouble()).toInt()
                        val x = (measuredWidth - width) / 2
                        val y = (viewHeight - height) / 2
                        canvas.save()
                        canvas.clipRect(0, 0, width, measuredHeight)
                        drawable.setBounds(x, y, x + width, y + height)
                        drawable.draw(canvas)
                        canvas.restore()
                    }
                }
                else -> {
                    drawable.setBounds(0, 0, measuredWidth, measuredHeight)
                    drawable.draw(canvas)
                }
            }
            if (a == 0 && oldBackgroundDrawable != null && themeAnimationValue >= 1.0f) {
                oldBackgroundGradientDisposable?.dispose()
                oldBackgroundGradientDisposable = null
                oldBackgroundDrawable = null
                invalidate()
            }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        backgroundGradientDisposable?.dispose()
        backgroundGradientDisposable = null
        oldBackgroundGradientDisposable?.dispose()
        oldBackgroundGradientDisposable = null
    }

    override fun dispatchSetPressed(pressed: Boolean) {}

    override fun onInterceptTouchEvent(ev: android.view.MotionEvent?): Boolean = true

    override fun onTouchEvent(event: android.view.MotionEvent?): Boolean = false

    private companion object {
        const val FONT_PREVIEW_LINK = "telegram.org"

        fun createTextMessage(textRes: Int, date: Int, out: Boolean): MessageObject {
            val account = UserConfig.selectedAccount
            val message = TLRPC.TL_message()
            val plain = StringBuilder(LocaleController.getString(textRes))
            applyPreviewMarkup(plain, "**", bold = true, message.entities)
            applyPreviewMarkup(plain, "__", bold = false, message.entities)
            message.message = plain.toString()
            val link = message.message.indexOf(FONT_PREVIEW_LINK)
            if (link >= 0) {
                val url = TLRPC.TL_messageEntityUrl()
                url.offset = link
                url.length = FONT_PREVIEW_LINK.length
                message.entities.add(url)
            }
            message.date = date
            message.dialog_id = if (out) 1 else -1
            message.flags = 257
            message.id = if (out) 2 else 1
            message.media = TLRPC.TL_messageMediaEmpty()
            message.out = out
            message.from_id = TLGen_Peer_peerUser().apply {
                user_id = if (out) UserConfig.getInstance(account).clientUserId else 0
            }
            message.peer_id = TLGen_Peer_peerUser().apply {
                user_id = if (out) 0 else 1
            }
            return MessageObject(account, message, true, false).apply {
                resetLayout()
                eventId = 1
            }
        }

        fun applyPreviewMarkup(
            text: StringBuilder,
            marker: String,
            bold: Boolean,
            entities: ArrayList<TLRPC.MessageEntity>,
        ) {
            var from = 0
            while (true) {
                val start = text.indexOf(marker, from)
                if (start < 0) return
                val end = text.indexOf(marker, start + marker.length)
                if (end < 0) return
                text.delete(end, end + marker.length)
                text.delete(start, start + marker.length)
                val length = end - start - marker.length
                for (entity in entities) {
                    if (entity.offset > start) entity.offset -= marker.length
                    if (entity.offset > end - marker.length) entity.offset -= marker.length
                }
                val entity = if (bold) TLRPC.TL_messageEntityBold() else TLRPC.TL_messageEntityItalic()
                entity.offset = start
                entity.length = length
                entities.add(entity)
                from = start + length
            }
        }
    }
}

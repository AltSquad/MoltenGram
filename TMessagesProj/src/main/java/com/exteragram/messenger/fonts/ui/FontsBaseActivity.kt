/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.fonts.ui

import android.content.Context
import android.content.DialogInterface
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import com.exteragram.messenger.preferences.BasePreferencesActivity
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.AndroidUtilities.dp
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.Bulletin
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.blur3.BlurredBackgroundDrawableViewFactory
import org.telegram.utils.glass.BaseFragmentSimpleGlass

abstract class FontsBaseActivity : BasePreferencesActivity() {

    private var pinnedHeader: View? = null
    private var topInset: Int = AndroidUtilities.statusBarHeight
    protected var bottomInset: Int = 0
        private set

    internal val recyclerView: org.telegram.ui.Components.UniversalRecyclerView?
        get() = listView

    protected open val pinnedHeaderHeight: Float = 48f
    protected open val pinnedHeaderMargin: Float = 7f
    protected open val pinnedHeaderGap: Float = 4f
    protected open val pinnedHeaderInset: Float
        get() = pinnedHeaderHeight + pinnedHeaderGap + 4.5f

    protected open fun createPinnedHeader(
        context: Context,
        glassFactory: BlurredBackgroundDrawableViewFactory,
    ): View? = null

    protected open fun getBulletinBottomOffset(): Int = bottomInset

    override fun createView(context: Context): View {
        val contentView = super.createView(context) as FrameLayout
        val simpleGlass = baseSimpleGlass
        pinnedHeader = createPinnedHeader(context, simpleGlass.factory)
        pinnedHeader?.let { header ->
            contentView.addView(
                header,
                LayoutHelper.createFrame(
                    LayoutHelper.MATCH_PARENT,
                    pinnedHeaderHeight,
                    Gravity.TOP,
                    pinnedHeaderMargin,
                    0f,
                    pinnedHeaderMargin,
                    0f,
                )
            )
            updatePinnedHeaderPosition()
        }
        return contentView
    }

    override fun clearViews() {
        pinnedHeader = null
        super.clearViews()
    }

    override fun onInsets(left: Int, top: Int, right: Int, bottom: Int) {
        topInset = top
        bottomInset = bottom
        if (pinnedHeader != null) {
            updatePinnedHeaderPosition()
            if (listView != null) {
                BaseFragmentSimpleGlass.setListViewParams(
                    listView,
                    top,
                    bottom,
                    ActionBar.getCurrentActionBarHeight() + getPinnedHeaderOffset(),
                    0,
                )
                listView.setClipToPadding(false)
            }
        } else {
            super.onInsets(left, top, right, bottom)
        }
    }

    override fun onResume() {
        super.onResume()
        Bulletin.addDelegate(this, object : Bulletin.Delegate {
            override fun getTopOffset(tag: Int): Int =
                if (pinnedHeader != null) getPinnedHeaderOffset() else 0

            override fun getBottomOffset(tag: Int): Int = getBulletinBottomOffset()
        })
    }

    override fun onPause() {
        super.onPause()
        Bulletin.removeDelegate(this)
    }

    private fun getPinnedHeaderOffset(): Int =
        if (pinnedHeader == null) 0 else dp(pinnedHeaderInset)

    private fun updatePinnedHeaderPosition() {
        pinnedHeader?.translationY = (topInset + ActionBar.getCurrentActionBarHeight() + dp(pinnedHeaderGap)).toFloat()
    }

    protected fun uButton(
        id: Int,
        text: CharSequence,
        iconResId: Int = 0,
        red: Boolean = false,
    ): UItem {
        val item = if (iconResId != 0) {
            UItem.asButton(id, iconResId, text)
        } else {
            UItem.asButton(id, text)
        }
        if (red) item.red()
        return item
    }

    protected fun uCheck(
        id: Int,
        text: CharSequence,
        checked: Boolean,
        subtext: CharSequence? = null,
    ): UItem {
        val item = if (subtext != null) {
            UItem.asCheck(id, text, subtext, false)
        } else {
            UItem.asCheck(id, text)
        }
        item.setChecked(checked)
        return item
    }

    protected fun showConfirmResetDialog(
        title: String,
        message: CharSequence,
        onConfirm: () -> Unit,
    ) {
        val activity = parentActivity ?: return
        val dialog = AlertDialog.Builder(activity, resourceProvider)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(getString(R.string.Reset)) { _, _ -> onConfirm() }
            .setNegativeButton(getString(R.string.Cancel), null)
            .makeRed(DialogInterface.BUTTON_POSITIVE)
            .show()
        setVisibleDialog(dialog)
    }
}

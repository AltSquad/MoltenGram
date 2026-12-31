package app.exteraless.glass

import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.text.Spanned
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.recyclerview.widget.RecyclerView
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.exteraless.appearance.AppearanceConfig
import app.exteraless.appearance.Md3ChipTabHelper
import dev.supergooey.materialglass.components.GlassChipDefaults
import dev.supergooey.materialglass.components.GlassFilterChip
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.Emoji
import org.telegram.messenger.FileLog
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.AnimatedEmojiDrawable
import org.telegram.ui.Components.AnimatedEmojiSpan
import org.telegram.ui.Components.LayoutHelper
import org.telegram.utils.glass.source.GlassSourceRenderNode
import kotlin.math.roundToInt

/**
 * Attaches a horizontal row of real Compose `:materialglass` [GlassFilterChip]s inside
 * [InlineGlass] to `FilterTabsView` (folder bar in `DialogsActivity`) when MaterialGlass
 * (Compose) is enabled on Android 14+.
 */
object MaterialGlassFilterChipsHost {

    const val TAG = "MG_COMPOSE_CHIPS"

    data class ChipEntry @JvmOverloads constructor(
        val id: Int,
        val title: CharSequence,
        val counter: Int,
        @DrawableRes val iconRes: Int = 0,
        val localIconId: Long = 0L,
        val noanimate: Boolean = false,
        val account: Int = UserConfig.selectedAccount,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ChipEntry) return false
            if (id != other.id || counter != other.counter || iconRes != other.iconRes) return false
            if (localIconId != other.localIconId || noanimate != other.noanimate || account != other.account) return false
            if (title.toString() != other.title.toString()) return false
            return animatedEmojiSignature(title) == animatedEmojiSignature(other.title)
        }

        override fun hashCode(): Int {
            var result = id
            result = 31 * result + title.toString().hashCode()
            result = 31 * result + animatedEmojiSignature(title).hashCode()
            result = 31 * result + counter
            result = 31 * result + iconRes
            result = 31 * result + localIconId.hashCode()
            result = 31 * result + noanimate.hashCode()
            result = 31 * result + account
            return result
        }

        private companion object {
            fun animatedEmojiSignature(text: CharSequence): String {
                val spanned = text as? Spanned ?: return ""
                val sb = StringBuilder()
                val spans = spanned.getSpans(0, spanned.length, AnimatedEmojiSpan::class.java)
                if (!spans.isNullOrEmpty()) {
                    for (span in spans) {
                        val docId = span.getDocumentId().let { if (it != 0L) it else span.document?.id ?: 0L }
                        sb.append("a:")
                            .append(spanned.getSpanStart(span))
                            .append('-')
                            .append(spanned.getSpanEnd(span))
                            .append(':')
                            .append(docId)
                            .append(':')
                            .append(span.documentAbsolutePath.orEmpty())
                            .append(';')
                    }
                }
                val emojiSpans = spanned.getSpans(0, spanned.length, Emoji.EmojiSpan::class.java)
                if (!emojiSpans.isNullOrEmpty()) {
                    for (span in emojiSpans) {
                        sb.append("e:")
                            .append(spanned.getSpanStart(span))
                            .append('-')
                            .append(spanned.getSpanEnd(span))
                            .append(':')
                            .append(span.emoji.orEmpty())
                            .append(':')
                            .append(System.identityHashCode(span.drawable))
                            .append(';')
                    }
                }
                return sb.toString()
            }
        }
    }

    private data class TitleEmojiSpanRange(
        val start: Int,
        val end: Int,
        val animatedSpan: AnimatedEmojiSpan? = null,
        val emojiSpan: Emoji.EmojiSpan? = null,
    )

    private data class ChipConfigSnapshot(
        val style: Int,
        val shape: Int,
        val size: Int,
        val customHeight: Int,
        val spacing: Int,
        val customSpacing: Int,
        val barBottomPadding: Int,
        val md3Colors: Boolean,
        val colorActive: Int,
        val colorInactive: Int,
        val colorTextActive: Int,
        val colorTextInactive: Int,
        val anim: Int,
        val animSpeed: Int,
        val scrollDivider: Boolean,
        val radiusActive: Int,
        val radiusInactive: Int,
        val radiusCustomActive: Int,
        val radiusOuter: Int,
        val radiusInner: Int,
        val radiusAltActive: Int,
        val radiusAltOuter: Int,
    )

    private fun currentChipConfigSnapshot(): ChipConfigSnapshot = ChipConfigSnapshot(
        style = AppearanceConfig.chipFoldersStyle.Int(),
        shape = AppearanceConfig.chipFoldersShape.Int(),
        size = AppearanceConfig.chipFoldersSize.Int(),
        customHeight = AppearanceConfig.chipFoldersCustomHeight.Int(),
        spacing = AppearanceConfig.chipFoldersSpacing.Int(),
        customSpacing = AppearanceConfig.chipFoldersCustomSpacing.Int(),
        barBottomPadding = AppearanceConfig.chipFoldersBarBottomPadding.Int(),
        md3Colors = AppearanceConfig.chipFoldersMd3Colors.Bool(),
        colorActive = AppearanceConfig.chipFoldersColorActive.Int(),
        colorInactive = AppearanceConfig.chipFoldersColorInactive.Int(),
        colorTextActive = AppearanceConfig.chipFoldersColorTextActive.Int(),
        colorTextInactive = AppearanceConfig.chipFoldersColorTextInactive.Int(),
        anim = AppearanceConfig.chipFoldersAnim.Int(),
        animSpeed = AppearanceConfig.chipFoldersAnimSpeed.Int(),
        scrollDivider = AppearanceConfig.chipFoldersScrollDivider.Bool(),
        radiusActive = AppearanceConfig.chipFoldersRadiusActive.Int(),
        radiusInactive = AppearanceConfig.chipFoldersRadiusInactive.Int(),
        radiusCustomActive = AppearanceConfig.chipFoldersRadiusCustomActive.Int(),
        radiusOuter = AppearanceConfig.chipFoldersRadiusOuter.Int(),
        radiusInner = AppearanceConfig.chipFoldersRadiusInner.Int(),
        radiusAltActive = AppearanceConfig.chipFoldersRadiusAltActive.Int(),
        radiusAltOuter = AppearanceConfig.chipFoldersRadiusAltOuter.Int(),
    )

    private class StateHolder {
        val entries: MutableState<List<ChipEntry>> = mutableStateOf(emptyList())
        val selectedId: MutableIntState = mutableIntStateOf(-1)
        val backdropRoot: MutableState<View?> = mutableStateOf(null)
        val glassSource: MutableState<GlassSourceRenderNode?> = mutableStateOf(null)
        val glassSourceRoot: MutableState<View?> = mutableStateOf(null)
        val backdropScrolled: MutableState<Boolean> = mutableStateOf(false)
        val backdropTick: MutableIntState = mutableIntStateOf(0)
        val chipConfigTick: MutableIntState = mutableIntStateOf(0)
        var lastChipConfigSnapshot: ChipConfigSnapshot? = null
        var lastTickMs: Long = 0L
        var selectListener: ChipSelectListener? = null
        var longPressListener: ChipLongPressListener? = null
        var pendingSizeRunnable: Runnable? = null
    }

    private data class ChipCornersConfig(
        val selected: GlassCorners,
        val unselectedUniform: GlassCorners?,
        val unselectedOuter: Dp,
        val unselectedInner: Dp,
    ) {
        fun unselectedFor(index: Int, count: Int): GlassCorners {
            if (unselectedUniform != null) return unselectedUniform
            if (count <= 1) return GlassCorners(unselectedOuter)
            return when (index) {
                0 -> GlassCorners(
                    topStart = unselectedOuter,
                    topEnd = unselectedInner,
                    bottomEnd = unselectedInner,
                    bottomStart = unselectedOuter,
                )
                count - 1 -> GlassCorners(
                    topStart = unselectedInner,
                    topEnd = unselectedOuter,
                    bottomEnd = unselectedOuter,
                    bottomStart = unselectedInner,
                )
                else -> GlassCorners(unselectedInner)
            }
        }
    }

    private fun resolveChipCorners(shape: Int): ChipCornersConfig {
        return when (shape) {
            0 -> ChipCornersConfig(
                selected = GlassCorners(20.dp),
                unselectedUniform = GlassCorners(20.dp),
                unselectedOuter = 20.dp,
                unselectedInner = 20.dp,
            )
            1 -> ChipCornersConfig(
                selected = GlassCorners(12.dp),
                unselectedUniform = GlassCorners(12.dp),
                unselectedOuter = 12.dp,
                unselectedInner = 12.dp,
            )
            2 -> ChipCornersConfig(
                selected = GlassCorners(8.dp),
                unselectedUniform = GlassCorners(8.dp),
                unselectedOuter = 8.dp,
                unselectedInner = 8.dp,
            )
            3 -> ChipCornersConfig(
                selected = GlassCorners(4.dp),
                unselectedUniform = GlassCorners(4.dp),
                unselectedOuter = 4.dp,
                unselectedInner = 4.dp,
            )
            4 -> ChipCornersConfig(
                selected = GlassCorners(20.dp),
                unselectedUniform = GlassCorners(10.dp),
                unselectedOuter = 10.dp,
                unselectedInner = 10.dp,
            )
            5 -> ChipCornersConfig(
                selected = GlassCorners(AppearanceConfig.chipFoldersRadiusActive.Int().coerceIn(0, 32).dp),
                unselectedUniform = null,
                unselectedOuter = AppearanceConfig.chipFoldersRadiusOuter.Int().coerceIn(0, 32).dp,
                unselectedInner = AppearanceConfig.chipFoldersRadiusInner.Int().coerceIn(0, 32).dp,
            )
            6 -> ChipCornersConfig(
                selected = GlassCorners(AppearanceConfig.chipFoldersRadiusAltActive.Int().coerceIn(0, 32).dp),
                unselectedUniform = null,
                unselectedOuter = AppearanceConfig.chipFoldersRadiusAltOuter.Int().coerceIn(0, 32).dp,
                unselectedInner = AppearanceConfig.chipFoldersRadiusInner.Int().coerceIn(0, 32).dp,
            )
            else -> ChipCornersConfig(
                selected = GlassCorners(AppearanceConfig.chipFoldersRadiusCustomActive.Int().coerceIn(0, 32).dp),
                unselectedUniform = GlassCorners(AppearanceConfig.chipFoldersRadiusInactive.Int().coerceIn(0, 32).dp),
                unselectedOuter = AppearanceConfig.chipFoldersRadiusInactive.Int().coerceIn(0, 32).dp,
                unselectedInner = AppearanceConfig.chipFoldersRadiusInactive.Int().coerceIn(0, 32).dp,
            )
        }
    }

    private fun resolveChipAnimSpec(animMode: Int, speedPercent: Int): AnimationSpec<Float> {
        val speedScale = (speedPercent.coerceIn(25, 200)) / 100f
        return when (animMode) {
            Md3ChipTabHelper.ANIM_NONE -> snap()
            Md3ChipTabHelper.ANIM_JELLY -> spring(dampingRatio = 0.45f, stiffness = 320f * speedScale * speedScale)
            Md3ChipTabHelper.ANIM_SQUEEZE -> tween(
                durationMillis = (260f / speedScale).roundToInt().coerceAtLeast(40),
                easing = FastOutSlowInEasing,
            )
            Md3ChipTabHelper.ANIM_PRESS -> spring(dampingRatio = 0.85f, stiffness = 500f * speedScale * speedScale)
            Md3ChipTabHelper.ANIM_SPRING -> spring(dampingRatio = 0.58f, stiffness = 380f * speedScale * speedScale)
            else -> GlassChipDefaults.SelectedSpec
        }
    }

    private fun isBackdropScrolled(root: View?, depth: Int = 0): Boolean {
        if (root == null || depth > 4 || root.visibility != View.VISIBLE) return false
        if (root is RecyclerView && root.canScrollVertically(-1)) return true
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                if (isBackdropScrolled(root.getChildAt(i), depth + 1)) return true
            }
        }
        return false
    }

    fun interface ChipSelectListener {
        fun onSelect(position: Int, id: Int)
    }

    fun interface ChipLongPressListener {
        fun onLongPress(position: Int, id: Int, windowBounds: IntArray)
    }

    private fun isComposeChipsEnabled(): Boolean {
        return AppearanceConfig.chipFoldersEnabled.Bool()
            && LiquidGlassConfig.glassFolders
            && LiquidGlassConfig.isMaterialGlassComposeEnabled()
            && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    }

    private fun stateOf(wrapper: View): StateHolder? {
        val compose = (wrapper as? ViewGroup)?.getChildAt(0) ?: return null
        return compose.tag as? StateHolder
    }

    private fun isWrapperActive(host: FrameLayout, wrapper: View): Boolean {
        if (!isComposeChipsEnabled()) return false
        if (!host.isAttachedToWindow || host.visibility != View.VISIBLE || !host.isShown) return false
        if (wrapper.visibility != View.VISIBLE || !wrapper.isAttachedToWindow) return false
        if (wrapper.width <= 0 || wrapper.height <= 0) return false
        val state = stateOf(wrapper) ?: return false
        if (state.entries.value.isEmpty()) return false
        val compose = (wrapper as? ViewGroup)?.getChildAt(0) as? ComposeView ?: return false
        return compose.visibility == View.VISIBLE &&
            compose.isAttachedToWindow &&
            compose.width > 0 &&
            compose.height > 0
    }

    private fun updateNativeListVisibility(host: FrameLayout, wrapper: View, forceVisible: Boolean = false) {
        val hide = !forceVisible && isWrapperActive(host, wrapper)
        val target = if (hide) View.INVISIBLE else View.VISIBLE
        for (i in 0 until host.childCount) {
            val child = host.getChildAt(i)
            if (child !== wrapper && child is RecyclerView) {
                if (child.visibility != target) {
                    child.visibility = target
                }
                break
            }
        }
    }

    private fun cancelPendingSizeUpdate(wrapper: View, state: StateHolder) {
        state.pendingSizeRunnable?.let { wrapper.removeCallbacks(it) }
        state.pendingSizeRunnable = null
    }

    private fun postSizeUpdate(wrapper: View, state: StateHolder) {
        state.pendingSizeRunnable?.let { wrapper.removeCallbacks(it) }
        val runnable = object : Runnable {
            override fun run() {
                if (state.pendingSizeRunnable === this) {
                    state.pendingSizeRunnable = null
                }
                val parent = wrapper.parent as? FrameLayout ?: return
                if (wrapper.isAttachedToWindow && wrapper.visibility == View.VISIBLE) {
                    ensureSizedToParent(parent, wrapper)
                    updateNativeListVisibility(parent, wrapper)
                }
            }
        }
        state.pendingSizeRunnable = runnable
        wrapper.post(runnable)
    }

    private fun hideWrapper(host: FrameLayout, wrapper: View) {
        val state = stateOf(wrapper)
        if (state != null) {
            cancelPendingSizeUpdate(wrapper, state)
            state.selectListener = null
            state.longPressListener = null
            if (state.backdropRoot.value != null) {
                state.backdropRoot.value = null
            }
            if (state.glassSource.value != null) {
                state.glassSource.value = null
            }
            if (state.glassSourceRoot.value != null) {
                state.glassSourceRoot.value = null
            }
            if (state.backdropScrolled.value) {
                state.backdropScrolled.value = false
            }
            if (state.entries.value.isNotEmpty()) {
                state.entries.value = emptyList()
            }
            state.selectedId.intValue = -1
            state.lastTickMs = 0L
        }
        if (wrapper.visibility != View.GONE) {
            wrapper.visibility = View.GONE
        }
        updateNativeListVisibility(host, wrapper, forceVisible = true)
    }

    @JvmStatic
    fun isActive(host: FrameLayout): Boolean {
        if (!isComposeChipsEnabled()) return false
        if (!host.isAttachedToWindow || host.visibility != View.VISIBLE || !host.isShown) return false
        val child = findHost(host) ?: return false
        return isWrapperActive(host, child)
    }

    @JvmStatic
    @JvmOverloads
    fun sync(
        host: FrameLayout,
        entries: List<ChipEntry>?,
        selectedId: Int,
        allowed: Boolean,
        listener: ChipSelectListener?,
        longPressListener: ChipLongPressListener? = null,
        backdropRoot: View? = null,
    ): Boolean {
        val composeEnabled = isComposeChipsEnabled()
        val list = entries.orEmpty()
        val existing = findHost(host)
        if (!composeEnabled || !allowed || list.isEmpty()) {
            if (existing != null) {
                hideWrapper(host, existing)
            }
            return false
        }
        if (!host.isAttachedToWindow || host.windowToken == null) {
            if (existing != null) {
                hideWrapper(host, existing)
            }
            return false
        }
        val ownersReady = ensureComposeOwners(host)
        if (!ownersReady) {
            if (existing != null) {
                hideWrapper(host, existing)
            }
            return false
        }
        val wrapper = existing ?: run {
            try {
                createHost(host)
            } catch (t: Throwable) {
                FileLog.e(t)
                return false
            }
        }
        val state = stateOf(wrapper) ?: return false
        if (state.entries.value != list) {
            state.entries.value = list
        }
        state.selectedId.intValue = selectedId
        if (state.backdropRoot.value !== backdropRoot) {
            state.backdropRoot.value = backdropRoot
            if (state.backdropScrolled.value) {
                state.backdropScrolled.value = false
            }
        }
        val configSnapshot = currentChipConfigSnapshot()
        if (state.lastChipConfigSnapshot != configSnapshot) {
            state.lastChipConfigSnapshot = configSnapshot
            state.chipConfigTick.intValue = if (state.chipConfigTick.intValue == Int.MAX_VALUE) 0 else state.chipConfigTick.intValue + 1
        }
        state.selectListener = listener
        state.longPressListener = longPressListener
        if (wrapper.visibility != View.VISIBLE) {
            wrapper.visibility = View.VISIBLE
        }
        ensureSizedToParent(host, wrapper)
        updateNativeListVisibility(host, wrapper)
        if (wrapper.isAttachedToWindow) {
            postSizeUpdate(wrapper, state)
        }
        return isWrapperActive(host, wrapper)
    }

    @JvmStatic
    fun setGlassSource(host: FrameLayout, source: GlassSourceRenderNode?) {
        setGlassSource(host, source, null)
    }

    @JvmStatic
    fun setGlassSource(host: FrameLayout, source: GlassSourceRenderNode?, sourceRoot: View?) {
        val wrapper = findHost(host) ?: return
        val state = stateOf(wrapper) ?: return
        var changed = false
        if (state.glassSource.value !== source) {
            state.glassSource.value = source
            changed = true
        }
        if (state.glassSourceRoot.value !== sourceRoot) {
            state.glassSourceRoot.value = sourceRoot
            changed = true
        }
        val compose = (wrapper as? ViewGroup)?.getChildAt(0)
        if (changed) {
            state.backdropTick.intValue = if (state.backdropTick.intValue == Int.MAX_VALUE) 0 else state.backdropTick.intValue + 1
        }
        if (compose != null) {
            if (changed) {
                GlassBackdropCapture.invalidate(compose)
            }
            compose.invalidate()
        }
    }

    @JvmStatic
    fun invalidateBackdrop(host: FrameLayout) {
        val wrapper = findHost(host) ?: return
        if (wrapper.visibility != View.VISIBLE || !wrapper.isAttachedToWindow || !wrapper.isShown) return
        val state = stateOf(wrapper) ?: return
        val now = SystemClock.uptimeMillis()
        if (now >= state.lastTickMs && now - state.lastTickMs < 16L) return
        state.lastTickMs = now
        val root = state.backdropRoot.value
        val scrolled = root != null &&
            AppearanceConfig.chipFoldersScrollDivider.Bool() &&
            isBackdropScrolled(root)
        if (state.backdropScrolled.value != scrolled) {
            state.backdropScrolled.value = scrolled
        }
        state.backdropTick.intValue = if (state.backdropTick.intValue == Int.MAX_VALUE) 0 else state.backdropTick.intValue + 1
        val compose = (wrapper as? ViewGroup)?.getChildAt(0)
        if (compose != null) {
            GlassBackdropCapture.invalidate(compose)
            compose.invalidate()
        } else {
            wrapper.invalidate()
        }
    }

    private fun ensureSizedToParent(parent: ViewGroup, wrapper: View) {
        val left = parent.paddingLeft
        val pw = (parent.width - parent.paddingLeft - parent.paddingRight).coerceAtLeast(0)
        val availH = (parent.height - parent.paddingTop - parent.paddingBottom).coerceAtLeast(0)
        if (pw <= 0 || availH <= 0) {
            return
        }
        val ph = availH
        val top = parent.paddingTop.coerceAtLeast(0)
        if (wrapper.left != left
            || wrapper.top != top
            || wrapper.width != pw
            || wrapper.height != ph
            || wrapper.measuredWidth != pw
            || wrapper.measuredHeight != ph
            || wrapper.isLayoutRequested
        ) {
            val compose = (wrapper as? ViewGroup)?.getChildAt(0) as? ComposeView
            if (compose == null
                || !wrapper.isAttachedToWindow
                || !compose.isAttachedToWindow
                || compose.windowToken == null
                || compose.rootView?.isAttachedToWindow != true
                || (!ensureComposeOwners(compose) && compose.findViewTreeLifecycleOwner() == null)
            ) {
                if (!wrapper.isLayoutRequested) {
                    wrapper.requestLayout()
                }
                return
            }
            wrapper.measure(
                View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY),
            )
            wrapper.layout(left, top, left + pw, top + ph)
        }
    }

    @JvmStatic
    fun syncSelected(host: FrameLayout, selectedId: Int) {
        val wrapper = findHost(host) ?: return
        stateOf(wrapper)?.selectedId?.intValue = selectedId
    }

    private fun findHost(parent: FrameLayout): View? {
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (TAG == child.tag) {
                return child
            }
        }
        return null
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun createHost(parent: FrameLayout): View {
        val state = StateHolder()
        val leftEdgePx = AndroidUtilities.dp(40f).toFloat()
        val wrapper = TouchLockFrameLayout(parent.context, releaseVertical = true).apply {
            tag = TAG
            clipChildren = false
            clipToPadding = false
            elevation = 0f
        }
        val composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val items = state.entries.value
                if (items.isEmpty()) return@setContent
                val version = rememberGlassConfigVersion()
                val cfgTick = state.chipConfigTick.intValue
                MoltenMaterialGlassTheme(version = version) {
                    val dark = Theme.isCurrentThemeDark()
                    val scheme = MaterialTheme.colorScheme
                    val chipStyle = AppearanceConfig.chipFoldersStyle.Int()
                    val chipShape = AppearanceConfig.chipFoldersShape.Int()
                    val chipSize = AppearanceConfig.chipFoldersSize.Int()
                    val customHeight = AppearanceConfig.chipFoldersCustomHeight.Int()
                    val chipSpacing = AppearanceConfig.chipFoldersSpacing.Int()
                    val customSpacing = AppearanceConfig.chipFoldersCustomSpacing.Int()
                    val md3Colors = AppearanceConfig.chipFoldersMd3Colors.Bool()
                    val customActiveColor = AppearanceConfig.chipFoldersColorActive.Int()
                    val customInactiveColor = AppearanceConfig.chipFoldersColorInactive.Int()
                    val customTextActive = AppearanceConfig.chipFoldersColorTextActive.Int()
                    val customTextInactive = AppearanceConfig.chipFoldersColorTextInactive.Int()
                    val animMode = AppearanceConfig.chipFoldersAnim.Int()
                    val animSpeed = AppearanceConfig.chipFoldersAnimSpeed.Int()
                    val scrollDividerEnabled = AppearanceConfig.chipFoldersScrollDivider.Bool()
                    val chipHeightDp = remember(version, cfgTick, chipSize, customHeight) {
                        val barHeightDp = Md3ChipTabHelper.getBarHeightDp()
                        Md3ChipTabHelper.getChipHeightDp().coerceAtMost(barHeightDp).dp
                    }
                    val spacingDp = remember(version, cfgTick, chipSpacing, customSpacing) {
                        Md3ChipTabHelper.getSpacingDp().dp
                    }
                    val cornersConfig = remember(
                        version,
                        cfgTick,
                        chipShape,
                        AppearanceConfig.chipFoldersRadiusActive.Int(),
                        AppearanceConfig.chipFoldersRadiusInactive.Int(),
                        AppearanceConfig.chipFoldersRadiusCustomActive.Int(),
                        AppearanceConfig.chipFoldersRadiusOuter.Int(),
                        AppearanceConfig.chipFoldersRadiusInner.Int(),
                        AppearanceConfig.chipFoldersRadiusAltActive.Int(),
                        AppearanceConfig.chipFoldersRadiusAltOuter.Int(),
                    ) {
                        resolveChipCorners(chipShape)
                    }
                    val selectedSpec = remember(version, cfgTick, animMode, animSpeed) {
                        resolveChipAnimSpec(animMode, animSpeed)
                    }
                    val pressScaleEnabled = animMode != Md3ChipTabHelper.ANIM_NONE
                    val appearance = remember(version, chipHeightDp) {
                        currentGlassAppearance(chipHeightDp, isSwitch = false)
                    }
                    val effectiveTintAlpha = remember(version) {
                        currentGlassTintAlpha(GlassChipDefaults.TintAlpha)
                    }
                    val hasCustomTint = remember(version) {
                        SolegramGlass.tintColor(null) != 0 && LiquidGlassConfig.glassTintAmount > 0
                    }
                    val chipBackdrop = if (dark) Color(0xFF141416) else Color.White
                    val neutralContainer = remember(version, dark, scheme) {
                        applyGlassTint(scheme.surfaceContainerHigh)
                    }
                    val neutralContent = remember(version, dark, scheme, neutralContainer, effectiveTintAlpha, hasCustomTint, chipStyle, md3Colors, customInactiveColor) {
                        val isTransparentUnselected = chipStyle == 1 || (chipStyle == 2 && (md3Colors || customInactiveColor == 0))
                        if (hasCustomTint && !isTransparentUnselected) {
                            val blended = lerp(chipBackdrop, neutralContainer, effectiveTintAlpha.coerceIn(0f, 1f))
                            currentGlassNeutralContentColor(dark, scheme, blended)
                        } else if (isTransparentUnselected) {
                            scheme.onSurfaceVariant
                        } else {
                            currentGlassNeutralContentColor(dark, scheme, neutralContainer)
                        }
                    }
                    val selectedBase = when {
                        !md3Colors && customActiveColor != 0 -> Color(customActiveColor)
                        chipStyle == 1 || chipStyle == 2 -> applyGlassTint(scheme.primary)
                        md3Colors -> applyGlassTint(scheme.secondaryContainer)
                        else -> applyGlassTint(scheme.primary)
                    }
                    val safeTintAlpha = effectiveTintAlpha.coerceAtLeast(0.15f)
                    val style1TargetAlpha = if (!md3Colors && customActiveColor != 0) 0.30f else 0.26f
                    val style2TargetAlpha = 0.30f
                    val selectedContainer = when (chipStyle) {
                        1 -> selectedBase.copy(alpha = (style1TargetAlpha / safeTintAlpha).coerceIn(0f, 1f))
                        2 -> if (!md3Colors && customActiveColor != 0) selectedBase else selectedBase.copy(alpha = (style2TargetAlpha / safeTintAlpha).coerceIn(0f, 1f))
                        else -> selectedBase
                    }
                    val selectedContent = when (chipStyle) {
                        1, 2 -> when {
                            !md3Colors && customTextActive != 0 -> Color(customTextActive)
                            hasCustomTint -> {
                                val blended = lerp(
                                    chipBackdrop,
                                    selectedBase,
                                    (selectedContainer.alpha * effectiveTintAlpha).coerceIn(0f, 1f),
                                )
                                currentGlassSurfaceContentColor(scheme, blended)
                            }
                            !md3Colors && customActiveColor != 0 -> Color(customActiveColor)
                            else -> scheme.primary
                        }
                        else -> when {
                            !md3Colors && customTextActive != 0 -> Color(customTextActive)
                            hasCustomTint -> {
                                val blended = lerp(
                                    chipBackdrop,
                                    selectedBase,
                                    effectiveTintAlpha.coerceIn(0f, 1f),
                                )
                                currentGlassSurfaceContentColor(scheme, blended)
                            }
                            effectiveTintAlpha < 0.55f -> {
                                val blended = lerp(
                                    chipBackdrop,
                                    selectedBase,
                                    effectiveTintAlpha.coerceIn(0f, 1f),
                                )
                                if (blended.luminance() > 0.40f) Color(0xFF141416) else Color.White
                            }
                            !md3Colors && customActiveColor != 0 -> Color(AppearanceConfig.contrastOnAccent(customActiveColor))
                            md3Colors -> scheme.onSecondaryContainer
                            else -> scheme.onPrimary
                        }
                    }
                    val unselectedContainer = when (chipStyle) {
                        1 -> Color.Transparent
                        2 -> if (!md3Colors && customInactiveColor != 0) Color(customInactiveColor) else Color.Transparent
                        else -> if (!md3Colors && customInactiveColor != 0) Color(customInactiveColor) else neutralContainer
                    }
                    val unselectedContent = if (!md3Colors && customTextInactive != 0) {
                        Color(customTextInactive)
                    } else {
                        neutralContent
                    }
                    val activeBorderColor = if (chipStyle == 1) {
                        if (!md3Colors && customActiveColor != 0) Color(customActiveColor) else selectedBase
                    } else {
                        Color.Transparent
                    }
                    val inactiveBorderColor = if (chipStyle == 1) {
                        scheme.outline.copy(alpha = 0.5f)
                    } else {
                        Color.Transparent
                    }
                    val chipColors = GlassChipDefaults.colors(
                        containerColor = unselectedContainer,
                        contentColor = unselectedContent,
                        selectedContainerColor = selectedContainer,
                        selectedContentColor = selectedContent,
                    )
                    val activeId = state.selectedId.intValue
                    val activeBackdropRoot = state.backdropRoot.value
                    val activeGlassSource = state.glassSource.value
                    val activeGlassSourceRoot = state.glassSourceRoot.value
                    val backdropScrolled = state.backdropScrolled.value
                    val listState = rememberLazyListState()
                    val haptics = LocalHapticFeedback.current
                    LaunchedEffect(activeId, items) {
                        val idx = items.indexOfFirst { it.id == activeId }
                        if (idx >= 0) {
                            val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == idx }
                            if (!visible) {
                                listState.animateScrollToItem(idx)
                            }
                        }
                    }
                    val chipRow: @Composable GlassScope.() -> Unit = {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            LazyRow(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(spacingDp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                itemsIndexed(items, key = { _, e -> e.id }) { index, entry ->
                                    val isSelected = entry.id == activeId
                                    val hasIcon = entry.localIconId != 0L || entry.iconRes != 0
                                    val iconOnly = entry.title.isBlank() && hasIcon
                                    val badgeText = if (entry.counter > 0) entry.counter.toString() else null
                                    val chipBounds = remember { IntArray(4) }
                                    Box(
                                        modifier = Modifier
                                            .pointerInput(entry.id, index) {
                                                awaitEachGesture {
                                                    val down = awaitFirstDown(
                                                        requireUnconsumed = false,
                                                        pass = PointerEventPass.Initial,
                                                    )
                                                    if (chipBounds[0] + down.position.x < leftEdgePx) {
                                                        return@awaitEachGesture
                                                    }
                                                    val pointerId = down.id
                                                    val startPos = down.position
                                                    val finishedBeforeTimeout = withTimeoutOrNull(
                                                        viewConfiguration.longPressTimeoutMillis,
                                                    ) {
                                                        var done = false
                                                        while (!done) {
                                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                                            val change = event.changes.firstOrNull { it.id == pointerId }
                                                            if (change == null || change.changedToUpIgnoreConsumed() || !change.pressed) {
                                                                done = true
                                                            } else if ((change.position - startPos).getDistance() > viewConfiguration.touchSlop) {
                                                                done = true
                                                            }
                                                        }
                                                        true
                                                    }
                                                    if (finishedBeforeTimeout == null) {
                                                        val longSelect = state.longPressListener
                                                        if (longSelect != null) {
                                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            longSelect.onLongPress(index, entry.id, chipBounds.copyOf())
                                                            while (true) {
                                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                                                var anyPressed = false
                                                                for (c in event.changes) {
                                                                    c.consume()
                                                                    if (c.pressed) anyPressed = true
                                                                }
                                                                if (!anyPressed) break
                                                            }
                                                        }
                                                    }
                                                }
                                            },
                                    ) {
                                        GlassFilterChip(
                                            selected = isSelected,
                                            onSelectedChange = { _ ->
                                                state.selectListener?.onSelect(index, entry.id)
                                            },
                                            modifier = Modifier.onGloballyPositioned { coords ->
                                                val pos = coords.positionInWindow()
                                                chipBounds[0] = pos.x.roundToInt()
                                                chipBounds[1] = pos.y.roundToInt()
                                                chipBounds[2] = coords.size.width
                                                chipBounds[3] = coords.size.height
                                            },
                                            leadingIcon = if (hasIcon && !iconOnly) {
                                                {
                                                    if (entry.localIconId != 0L) {
                                                        AnimatedEmojiIcon(
                                                            documentId = entry.localIconId,
                                                            account = entry.account,
                                                            cacheType = if (entry.noanimate) {
                                                                AnimatedEmojiDrawable.CACHE_TYPE_NOANIMATE_FOLDER
                                                            } else {
                                                                AnimatedEmojiDrawable.CACHE_TYPE_TAB_STRIP
                                                            },
                                                            noanimate = entry.noanimate,
                                                            iconSize = 16.dp,
                                                            tintColor = LocalContentColor.current,
                                                            fallbackIconRes = entry.iconRes,
                                                            hostView = this@apply,
                                                        )
                                                    } else {
                                                        Icon(
                                                            painter = painterResource(entry.iconRes),
                                                            contentDescription = null,
                                                            modifier = Modifier.size(16.dp),
                                                        )
                                                    }
                                                }
                                            } else {
                                                null
                                            },
                                            colors = chipColors,
                                            appearance = appearance,
                                            tintAlpha = effectiveTintAlpha,
                                            height = chipHeightDp,
                                            unselectedCorners = cornersConfig.unselectedFor(index, items.size),
                                            selectedCorners = cornersConfig.selected,
                                            showCheckmark = false,
                                            borderColor = if (isSelected) activeBorderColor else inactiveBorderColor,
                                            borderWidth = if (chipStyle == 1) (if (isSelected) 1.5.dp else 1.dp) else 0.dp,
                                            selectedSpec = selectedSpec,
                                            pressScaleEnabled = pressScaleEnabled,
                                            trailingBadge = badgeText,
                                            iconOnly = iconOnly,
                                        ) {
                                            if (iconOnly) {
                                                if (entry.localIconId != 0L) {
                                                    AnimatedEmojiIcon(
                                                        documentId = entry.localIconId,
                                                        account = entry.account,
                                                        cacheType = if (entry.noanimate) {
                                                            AnimatedEmojiDrawable.CACHE_TYPE_NOANIMATE_FOLDER
                                                        } else {
                                                            AnimatedEmojiDrawable.CACHE_TYPE_TAB_STRIP
                                                        },
                                                        noanimate = entry.noanimate,
                                                        iconSize = 18.dp,
                                                        tintColor = LocalContentColor.current,
                                                        fallbackIconRes = entry.iconRes,
                                                        hostView = this@apply,
                                                    )
                                                } else {
                                                    Icon(
                                                        painter = painterResource(entry.iconRes),
                                                        contentDescription = null,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                }
                                            } else {
                                                ChipTitleText(
                                                    title = entry.title,
                                                    account = entry.account,
                                                    noanimate = entry.noanimate,
                                                    hostView = this@apply,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (scrollDividerEnabled && backdropScrolled) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(horizontal = 12.dp)
                                        .fillMaxWidth()
                                        .height(0.75.dp)
                                        .background(scheme.outlineVariant.copy(alpha = 0.55f)),
                                )
                            }
                        }
                    }
                    if (activeBackdropRoot == null) {
                        InlineGlass {
                            chipRow()
                        }
                    } else {
                        GlassScope(
                            modifier = Modifier.fillMaxSize(),
                            appearance = appearance,
                            drawBackdropToScreen = false,
                            clipToScope = true,
                        ) {
                            GlassCapturedBackdrop(
                                hostView = this@apply,
                                backdropRoot = activeBackdropRoot,
                                modifier = Modifier.drawBehind {
                                    @Suppress("UNUSED_EXPRESSION")
                                    state.backdropTick.intValue
                                },
                                glassSource = activeGlassSource,
                                glassSourceRoot = activeGlassSourceRoot,
                            )
                            chipRow()
                        }
                    }
                }
            }
        }
        wrapper.addView(composeView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        composeView.tag = state
        val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (wrapper.isAttachedToWindow && wrapper.visibility == View.VISIBLE) {
                postSizeUpdate(wrapper, state)
            }
        }
        composeView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                parent.removeOnLayoutChangeListener(layoutListener)
                parent.addOnLayoutChangeListener(layoutListener)
                wrapper.removeOnLayoutChangeListener(layoutListener)
                wrapper.addOnLayoutChangeListener(layoutListener)
                postSizeUpdate(wrapper, state)
            }

            override fun onViewDetachedFromWindow(v: View) {
                parent.removeOnLayoutChangeListener(layoutListener)
                wrapper.removeOnLayoutChangeListener(layoutListener)
                cancelPendingSizeUpdate(wrapper, state)
                // Keep the last backdrop root across detach/reattach: clearing it here made the
                // chips fall back to InlineGlass on reattach unless the parent happened to resync.
                if (state.backdropScrolled.value) {
                    state.backdropScrolled.value = false
                }
                updateNativeListVisibility(parent, wrapper, forceVisible = true)
            }
        })
        parent.addView(wrapper, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        return wrapper
    }

    @Composable
    private fun AnimatedEmojiIcon(
        documentId: Long,
        document: TLRPC.Document? = null,
        absolutePath: String? = null,
        account: Int,
        cacheType: Int,
        noanimate: Boolean,
        iconSize: Dp? = null,
        tintColor: Color,
        @DrawableRes fallbackIconRes: Int = 0,
        hostView: View,
        modifier: Modifier = Modifier,
    ) {
        val sizedModifier = if (iconSize != null) modifier.size(iconSize) else modifier
        if (documentId == 0L && document == null) {
            if (fallbackIconRes != 0) {
                Icon(
                    painter = painterResource(fallbackIconRes),
                    contentDescription = null,
                    tint = tintColor,
                    modifier = sizedModifier,
                )
            }
            return
        }
        val drawable = remember(account, cacheType, documentId, document?.id, absolutePath) {
            when {
                document != null -> AnimatedEmojiDrawable.make(account, cacheType, document)
                absolutePath != null -> AnimatedEmojiDrawable.make(account, cacheType, documentId, absolutePath)
                else -> AnimatedEmojiDrawable.make(account, cacheType, documentId)
            }
        }
        val colorFilter = remember(tintColor) {
            PorterDuffColorFilter(tintColor.toArgb(), PorterDuff.Mode.SRC_IN)
        }
        val frameTick = remember(drawable) { mutableLongStateOf(0L) }
        var isLoaded by remember(drawable) {
            mutableStateOf(drawable.imageReceiver?.hasImageLoaded() == true)
        }
        DisposableEffect(drawable, hostView) {
            var disposed = false
            val holder = AnimatedEmojiSpan.InvalidateHolder {
                if (disposed) return@InvalidateHolder
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    if (!isLoaded && drawable.imageReceiver?.hasImageLoaded() == true) {
                        isLoaded = true
                    }
                    frameTick.longValue = frameTick.longValue + 1L
                } else {
                    hostView.post {
                        if (disposed) return@post
                        if (!isLoaded && drawable.imageReceiver?.hasImageLoaded() == true) {
                            isLoaded = true
                        }
                        frameTick.longValue = frameTick.longValue + 1L
                    }
                }
            }
            drawable.addView(holder)
            val loadedNow = drawable.imageReceiver?.hasImageLoaded() == true
            if (loadedNow && !isLoaded) {
                isLoaded = true
                frameTick.longValue = frameTick.longValue + 1L
            }
            onDispose {
                disposed = true
                drawable.removeView(holder)
            }
        }
        val savedBounds = remember { Rect() }
        Box(modifier = sizedModifier, contentAlignment = Alignment.Center) {
            if (!isLoaded && fallbackIconRes != 0) {
                Icon(
                    painter = painterResource(fallbackIconRes),
                    contentDescription = null,
                    tint = tintColor,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                @Suppress("UNUSED_EXPRESSION")
                frameTick.longValue
                val w = this.size.width.roundToInt()
                val h = this.size.height.roundToInt()
                if (w <= 0 || h <= 0) return@Canvas
                val receiver = drawable.imageReceiver ?: return@Canvas
                if (fallbackIconRes != 0 && !receiver.hasImageLoaded()) return@Canvas
                val nc = drawContext.canvas.nativeCanvas
                savedBounds.set(drawable.bounds)
                val prevAlpha = drawable.alpha
                val prevColorFilter = drawable.colorFilter
                try {
                    drawable.setAlpha(255)
                    drawable.setColorFilter(colorFilter)
                    drawable.setBounds(0, 0, w, h)
                    drawable.draw(nc)
                } finally {
                    drawable.setBounds(savedBounds)
                    drawable.setAlpha(prevAlpha)
                    drawable.setColorFilter(prevColorFilter)
                }
            }
        }
    }

    @Composable
    private fun EmojiDrawableIcon(
        drawable: Drawable,
        modifier: Modifier = Modifier,
    ) {
        val savedBounds = remember { Rect() }
        Canvas(modifier = modifier) {
            val w = this.size.width.roundToInt()
            val h = this.size.height.roundToInt()
            if (w <= 0 || h <= 0) return@Canvas
            val nc = drawContext.canvas.nativeCanvas
            savedBounds.set(drawable.bounds)
            try {
                drawable.setBounds(0, 0, w, h)
                drawable.draw(nc)
            } finally {
                drawable.setBounds(savedBounds)
            }
        }
    }

    @Composable
    private fun ChipTitleText(
        title: CharSequence,
        account: Int,
        noanimate: Boolean,
        hostView: View,
    ) {
        val spanned = title as? Spanned
        val spanRanges = remember(title) {
            if (spanned == null || spanned.isEmpty()) {
                emptyList()
            } else {
                val raw = ArrayList<TitleEmojiSpanRange>()
                val animatedSpans = spanned.getSpans(0, spanned.length, AnimatedEmojiSpan::class.java)
                if (!animatedSpans.isNullOrEmpty()) {
                    for (span in animatedSpans) {
                        if (span.getDocumentId() == 0L && span.document == null) continue
                        val start = spanned.getSpanStart(span)
                        val end = spanned.getSpanEnd(span)
                        if (start in 0 until end && end <= spanned.length) {
                            raw.add(TitleEmojiSpanRange(start, end, animatedSpan = span))
                        }
                    }
                }
                val emojiSpans = spanned.getSpans(0, spanned.length, Emoji.EmojiSpan::class.java)
                if (!emojiSpans.isNullOrEmpty()) {
                    for (span in emojiSpans) {
                        if (span.drawable == null) continue
                        val start = spanned.getSpanStart(span)
                        val end = spanned.getSpanEnd(span)
                        if (start in 0 until end && end <= spanned.length) {
                            raw.add(TitleEmojiSpanRange(start, end, emojiSpan = span))
                        }
                    }
                }
                if (raw.isEmpty()) {
                    emptyList()
                } else {
                    raw.sortWith(
                        compareBy<TitleEmojiSpanRange> { it.start }
                            .thenBy { if (it.animatedSpan != null) 0 else 1 }
                            .thenByDescending { it.end },
                    )
                    val filtered = ArrayList<TitleEmojiSpanRange>(raw.size)
                    var lastEnd = 0
                    for (r in raw) {
                        if (r.start >= lastEnd) {
                            filtered.add(r)
                            lastEnd = r.end
                        }
                    }
                    filtered
                }
            }
        }
        if (spanned == null || spanRanges.isEmpty()) {
            Text(
                text = title.toString(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            return
        }
        val plain = title.toString()
        val annotated = remember(plain, spanRanges) {
            buildAnnotatedString {
                var cursor = 0
                spanRanges.forEachIndexed { idx, range ->
                    if (cursor < range.start) {
                        append(plain.substring(cursor, range.start))
                    }
                    appendInlineContent("emoji_$idx", plain.substring(range.start, range.end))
                    cursor = range.end
                }
                if (cursor < plain.length) {
                    append(plain.substring(cursor))
                }
            }
        }
        val inlineContent = remember(spanRanges, account, noanimate, hostView) {
            val map = HashMap<String, InlineTextContent>(spanRanges.size)
            spanRanges.forEachIndexed { idx, range ->
                val animated = range.animatedSpan
                val emoji = range.emojiSpan
                map["emoji_$idx"] = InlineTextContent(
                    placeholder = Placeholder(
                        width = 16.sp,
                        height = 16.sp,
                        placeholderVerticalAlign = PlaceholderVerticalAlign.Center,
                    ),
                ) {
                    if (animated != null) {
                        AnimatedEmojiIcon(
                            documentId = animated.getDocumentId(),
                            document = animated.document,
                            absolutePath = animated.documentAbsolutePath,
                            account = account,
                            cacheType = if (noanimate) {
                                AnimatedEmojiDrawable.CACHE_TYPE_NOANIMATE_FOLDER
                            } else {
                                AnimatedEmojiDrawable.CACHE_TYPE_MESSAGES
                            },
                            noanimate = noanimate,
                            iconSize = null,
                            tintColor = LocalContentColor.current,
                            fallbackIconRes = 0,
                            hostView = hostView,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        val drawable = emoji?.drawable
                        if (drawable != null) {
                            EmojiDrawableIcon(
                                drawable = drawable,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
            map
        }
        Text(
            text = annotated,
            inlineContent = inlineContent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

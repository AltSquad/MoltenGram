package app.exteraless.glass

import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.components.GlassChipDefaults
import dev.supergooey.materialglass.components.GlassFilterChip
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.messenger.AndroidUtilities
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper
import java.util.WeakHashMap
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
        val title: String,
        val counter: Int,
        @DrawableRes val iconRes: Int = 0,
    )

    private class StateHolder {
        val entries: MutableState<List<ChipEntry>> = mutableStateOf(emptyList())
        val selectedId: MutableIntState = mutableIntStateOf(-1)
        val backdropRoot: MutableState<View?> = mutableStateOf(null)
        val backdropTick: MutableIntState = mutableIntStateOf(0)
        var lastTickMs: Long = 0L
        var onSelect: ((Int, Int) -> Unit)? = null
        var onLongSelect: ((Int, Int, IntArray) -> Unit)? = null
    }

    private val states = WeakHashMap<View, StateHolder>()

    fun interface ChipSelectListener {
        fun onSelect(position: Int, id: Int)
    }

    fun interface ChipLongPressListener {
        fun onLongPress(position: Int, id: Int, windowBounds: IntArray)
    }

    @JvmStatic
    fun isActive(host: FrameLayout): Boolean {
        if (!LiquidGlassConfig.isMaterialGlassComposeEnabled() || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return false
        }
        val child = findHost(host) ?: return false
        if (child.visibility != View.VISIBLE || !child.isAttachedToWindow || child.width <= 0 || child.height <= 0) {
            return false
        }
        val compose = (child as? ViewGroup)?.getChildAt(0) as? ComposeView ?: return false
        return compose.isAttachedToWindow && compose.width > 0 && compose.height > 0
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
        val composeEnabled = LiquidGlassConfig.isMaterialGlassComposeEnabled()
            && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val list = entries.orEmpty()
        val existing = findHost(host)
        if (!composeEnabled || !allowed || list.isEmpty() || !ensureComposeOwners(host)) {
            existing?.visibility = View.GONE
            return false
        }
        val wrapper = existing ?: createHost(host)
        val state = states.getOrPut(wrapper) { StateHolder() }
        state.entries.value = list
        state.selectedId.intValue = selectedId
        state.backdropRoot.value = backdropRoot
        state.onSelect = if (listener != null) {
            { pos, id -> listener.onSelect(pos, id) }
        } else {
            null
        }
        state.onLongSelect = if (longPressListener != null) {
            { pos, id, bounds -> longPressListener.onLongPress(pos, id, bounds) }
        } else {
            null
        }
        wrapper.visibility = View.VISIBLE
        ensureSizedToParent(host, wrapper)
        return true
    }

    @JvmStatic
    fun invalidateBackdrop(host: FrameLayout) {
        val wrapper = findHost(host) ?: return
        val state = states[wrapper] ?: return
        val now = SystemClock.uptimeMillis()
        if (now - state.lastTickMs >= 16L) {
            state.lastTickMs = now
            state.backdropTick.intValue = if (state.backdropTick.intValue == Int.MAX_VALUE) 0 else state.backdropTick.intValue + 1
        }
        (wrapper as? ViewGroup)?.getChildAt(0)?.invalidate()
        wrapper.invalidate()
    }

    private fun ensureSizedToParent(parent: ViewGroup, wrapper: View) {
        val left = parent.paddingLeft
        val pw = (parent.width - parent.paddingLeft - parent.paddingRight).coerceAtLeast(0)
        val availH = (parent.height - parent.paddingTop - parent.paddingBottom).coerceAtLeast(0)
        if (pw <= 0 || parent.height <= 0) {
            return
        }
        val minTouchH = AndroidUtilities.dp(48f)
        val ph = maxOf(availH, minTouchH).coerceAtMost(parent.height)
        val top = (parent.paddingTop + (availH - ph) / 2).coerceIn(0, (parent.height - ph).coerceAtLeast(0))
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
                || !compose.rootView.isAttachedToWindow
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
        states[wrapper]?.selectedId?.intValue = selectedId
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
            states[this] = state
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
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val dark = remember(version) { Theme.isCurrentThemeDark() }
                    val scheme = MaterialTheme.colorScheme
                    val appearance = remember(version) {
                        currentGlassAppearance(GlassChipDefaults.Height, isSwitch = true)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha(GlassChipDefaults.TintAlpha)
                    }
                    val containerColor = remember(version, dark, scheme) {
                        currentGlassSurfaceTint(dark, scheme)
                    }
                    val contentColor = remember(version, scheme, containerColor) {
                        currentGlassSurfaceContentColor(scheme, containerColor)
                    }
                    val chipColors = GlassChipDefaults.colors(
                        containerColor = containerColor,
                        contentColor = contentColor,
                        selectedContainerColor = scheme.primary,
                        selectedContentColor = scheme.onPrimary,
                    )
                    val items = state.entries.value
                    val activeId = state.selectedId.intValue
                    val activeBackdropRoot = state.backdropRoot.value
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
                        LazyRow(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            itemsIndexed(items, key = { _, e -> e.id }) { index, entry ->
                                val iconOnly = entry.title.isBlank() && entry.iconRes != 0
                                val labelText = if (entry.counter > 0) {
                                    if (entry.title.isBlank()) "${entry.counter}" else "${entry.title} ${entry.counter}"
                                } else {
                                    entry.title
                                }
                                val chipBounds = remember { IntArray(4) }
                                Box(
                                    modifier = Modifier
                                        .onGloballyPositioned { coords ->
                                            val pos = coords.positionInWindow()
                                            chipBounds[0] = pos.x.roundToInt()
                                            chipBounds[1] = pos.y.roundToInt()
                                            chipBounds[2] = coords.size.width
                                            chipBounds[3] = coords.size.height
                                        }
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
                                                    val longSelect = state.onLongSelect
                                                    if (longSelect != null) {
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        longSelect.invoke(index, entry.id, chipBounds.copyOf())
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
                                        selected = entry.id == activeId,
                                        onSelectedChange = { _ ->
                                            state.onSelect?.invoke(index, entry.id)
                                        },
                                        leadingIcon = if (entry.iconRes != 0 && !iconOnly) {
                                            {
                                                Icon(
                                                    painter = painterResource(entry.iconRes),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        colors = chipColors,
                                        appearance = appearance,
                                        tintAlpha = tintAlpha,
                                    ) {
                                        if (iconOnly) {
                                            Icon(
                                                painter = painterResource(entry.iconRes),
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        } else {
                                            Text(
                                                text = labelText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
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
                        ) {
                            GlassCapturedBackdrop(
                                hostView = this@apply,
                                backdropRoot = activeBackdropRoot,
                                modifier = Modifier.drawBehind {
                                    @Suppress("UNUSED_EXPRESSION")
                                    state.backdropTick.intValue
                                },
                            )
                            chipRow()
                        }
                    }
                }
            }
        }
        wrapper.addView(composeView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        val parentLayoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (wrapper.isAttachedToWindow && wrapper.visibility == View.VISIBLE) {
                wrapper.post {
                    if (wrapper.isAttachedToWindow && wrapper.visibility == View.VISIBLE) {
                        ensureSizedToParent(parent, wrapper)
                    }
                }
            }
        }
        composeView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                parent.addOnLayoutChangeListener(parentLayoutListener)
                v.post {
                    if (v.isAttachedToWindow && wrapper.visibility == View.VISIBLE) {
                        ensureSizedToParent(parent, wrapper)
                    }
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                parent.removeOnLayoutChangeListener(parentLayoutListener)
            }
        })
        parent.addView(wrapper, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        return wrapper
    }
}

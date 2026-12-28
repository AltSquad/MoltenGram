package app.exteraless.glass

import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.components.GlassSegmentedControl
import dev.supergooey.materialglass.components.GlassSegmentedControlDefaults
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper
import java.util.WeakHashMap

/**
 * Attaches a real Compose `:materialglass` [GlassSegmentedControl] inside [InlineGlass] to
 * `MoltenTabBar` when MaterialGlass (Compose) is enabled on Android 14+.
 */
object MaterialGlassSegmentedHost {

    const val TAG = "MG_COMPOSE_SEGMENTED"

    private class StateHolder {
        val labels: MutableState<List<String>> = mutableStateOf(emptyList())
        val iconResIds: MutableState<List<Int>> = mutableStateOf(emptyList())
        val selectedIndex: MutableIntState = mutableIntStateOf(0)
        val edgePaddingDp: MutableIntState = mutableIntStateOf(-1)
        val backdropRoot: MutableState<View?> = mutableStateOf(null)
        val backdropTick: MutableIntState = mutableIntStateOf(0)
        var lastTickMs: Long = 0L
        var onSelect: ((Int) -> Unit)? = null
    }

    private val states = WeakHashMap<View, StateHolder>()

    fun interface SelectListener {
        fun onSelect(index: Int)
    }

    @JvmStatic
    fun isActive(host: FrameLayout): Boolean {
        if (!LiquidGlassConfig.isMaterialGlassComposeEnabled() || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return false
        }
        val wrapper = findHost(host) ?: return false
        if (wrapper.visibility != View.VISIBLE || !wrapper.isAttachedToWindow || wrapper.width <= 0 || wrapper.height <= 0) {
            return false
        }
        val compose = (wrapper as? ViewGroup)?.getChildAt(0) as? ComposeView ?: return false
        return compose.isAttachedToWindow && compose.width > 0 && compose.height > 0
    }

    @JvmStatic
    @JvmOverloads
    fun sync(
        host: FrameLayout,
        titles: List<CharSequence>?,
        selectedIndex: Int,
        equalWidth: Boolean,
        listener: SelectListener?,
        iconResIds: IntArray? = null,
        edgePaddingDp: Int = -1,
        backdropRoot: View? = null,
    ): Boolean {
        val composeEnabled = LiquidGlassConfig.isMaterialGlassComposeEnabled()
            && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val list = titles?.map { it.toString() }.orEmpty()
        val existing = findHost(host)
        if (!composeEnabled || !equalWidth || list.size !in 2..5) {
            existing?.visibility = View.GONE
            return false
        }
        if (!ensureComposeOwners(host)) {
            existing?.visibility = View.GONE
            return false
        }
        val icons = if (iconResIds != null && iconResIds.size == list.size) {
            iconResIds.toList()
        } else {
            List(list.size) { 0 }
        }
        val wrapper = existing ?: createHost(host)
        val state = states.getOrPut(wrapper) { StateHolder() }
        state.labels.value = list
        state.iconResIds.value = icons
        state.edgePaddingDp.intValue = edgePaddingDp
        state.backdropRoot.value = backdropRoot
        state.selectedIndex.intValue = if (selectedIndex in list.indices) selectedIndex else -1
        state.onSelect = if (listener != null) {
            { idx -> listener.onSelect(idx) }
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
        val pl = parent.paddingLeft
        val pt = parent.paddingTop
        val pw = (parent.width - pl - parent.paddingRight).coerceAtLeast(0)
        val ph = (parent.height - pt - parent.paddingBottom).coerceAtLeast(0)
        if (pw <= 0 || ph <= 0) {
            return
        }
        if (wrapper.left != pl
            || wrapper.top != pt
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
            wrapper.layout(pl, pt, pl + pw, pt + ph)
        }
    }

    @JvmStatic
    fun syncSelected(host: FrameLayout, selectedIndex: Int) {
        val wrapper = findHost(host) ?: return
        val state = states[wrapper] ?: return
        val size = state.labels.value.size
        if (selectedIndex < 0) {
            state.selectedIndex.intValue = -1
        } else if (size > 0 && selectedIndex in 0 until size) {
            state.selectedIndex.intValue = selectedIndex
        }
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
                        currentGlassAppearance(GlassSegmentedControlDefaults.Height, isSwitch = true)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha(GlassSegmentedControlDefaults.TintAlpha)
                    }
                    val containerColor = remember(version, dark, scheme) {
                        currentGlassNeutralSurfaceTint(dark, scheme)
                    }
                    val contentColor = remember(version, dark, scheme, containerColor, tintAlpha) {
                        val backdrop = if (dark) Color(0xFF141416) else Color.White
                        val blended = lerp(backdrop, containerColor, tintAlpha.coerceIn(0f, 1f))
                        currentGlassNeutralContentColor(dark, scheme, blended)
                    }
                    val selectedBase = remember(version, scheme) {
                        applyGlassTint(scheme.primary)
                    }
                    val selectedAlphaScale = (tintAlpha + 0.42f).coerceIn(0.55f, 1.0f)
                    val selectedContainer = remember(version, selectedBase, selectedAlphaScale) {
                        selectedBase.copy(alpha = selectedAlphaScale)
                    }
                    val selectedContent = remember(version, scheme, containerColor, selectedBase, selectedAlphaScale) {
                        val effectiveAlpha = (selectedAlphaScale * GlassSegmentedControlDefaults.PillAlpha).coerceIn(0f, 1f)
                        val blended = lerp(containerColor, selectedBase, effectiveAlpha)
                        if (SolegramGlass.tintColor(null) != 0 && LiquidGlassConfig.glassTintAmount > 0) {
                            currentGlassSurfaceContentColor(scheme, blended)
                        } else if (effectiveAlpha < 0.72f) {
                            if (blended.luminance() > 0.40f) Color(0xFF141416) else Color.White
                        } else {
                            scheme.onPrimary
                        }
                    }
                    val controlColors = GlassSegmentedControlDefaults.colors(
                        containerColor = containerColor,
                        contentColor = contentColor,
                        selectedContainerColor = selectedContainer,
                        selectedContentColor = selectedContent,
                    )
                    val labels = state.labels.value
                    val icons = state.iconResIds.value
                    val activeBackdropRoot = state.backdropRoot.value
                    val hasIcons = icons.any { it != 0 }
                    val hPad = if (state.edgePaddingDp.intValue >= 0) state.edgePaddingDp.intValue.dp else 12.dp
                    val segPad = if (hasIcons || labels.size >= 4) 8.dp else 12.dp
                    if (labels.size >= 2) {
                        val activeIdx = state.selectedIndex.intValue.let {
                            if (it in labels.indices) it else -1
                        }
                        val controlContent: @Composable GlassScope.() -> Unit = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = hPad),
                                contentAlignment = Alignment.Center,
                            ) {
                                GlassSegmentedControl(
                                    selectedIndex = activeIdx,
                                    onSelect = { idx ->
                                        state.selectedIndex.intValue = idx
                                        state.onSelect?.invoke(idx)
                                    },
                                    count = labels.size,
                                    colors = controlColors,
                                    appearance = appearance,
                                    tintAlpha = tintAlpha,
                                    segmentPadding = segPad,
                                    modifier = Modifier.fillMaxWidth(),
                                ) { idx ->
                                    val iconRes = icons.getOrNull(idx) ?: 0
                                    val label = labels[idx]
                                    if (iconRes != 0) {
                                        Icon(
                                            painter = painterResource(iconRes),
                                            contentDescription = label.ifEmpty { null },
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    if (label.isNotEmpty()) {
                                        Text(
                                            text = label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        if (activeBackdropRoot == null) {
                            InlineGlass {
                                controlContent()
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
                                controlContent()
                            }
                        }
                    }
                }
            }
        }
        wrapper.addView(composeView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        composeView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.post {
                    if (v.isAttachedToWindow && wrapper.visibility == View.VISIBLE) {
                        ensureSizedToParent(parent, wrapper)
                    }
                }
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        })
        parent.addView(wrapper, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        return wrapper
    }
}

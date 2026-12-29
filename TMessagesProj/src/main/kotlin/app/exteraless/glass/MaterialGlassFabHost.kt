package app.exteraless.glass

import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.exteraless.appearance.AppearanceConfig
import app.exteraless.appearance.Md3AvatarShapes
import dev.supergooey.materialglass.components.GlassFabMenu
import dev.supergooey.materialglass.components.GlassFabMenuColors
import dev.supergooey.materialglass.components.GlassFabMenuDefaults
import dev.supergooey.materialglass.components.GlassFabMenuItem
import dev.supergooey.materialglass.components.GlassFabSize
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.FileLog
import org.telegram.ui.ActionBar.Theme
import org.telegram.utils.glass.source.GlassSourceRenderNode
import kotlin.math.roundToInt

private const val SOFT_INVALIDATION_INTERVAL_MS = 16L

/**
 * Full-screen overlay hosting a real Compose `:materialglass` [GlassFabMenu] (blobbing morphing FAB
 * + staggered menu pills) for `DialogsActivity` when MaterialGlass (Compose) and `glassFab` are
 * enabled on API 34+.
 *
 * Uses padding (not negative offset) so the FAB stays strictly inside `scopeBounds`, captures the
 * live backdrop via offscreen Bitmap capture inside [GlassCapturedBackdrop], and clips collapsed
 * touch handling to the exact FAB corner while preserving the left-edge 40dp swipe-back guard.
 */
object MaterialGlassFabHost {

    data class ActionEntry(
        val key: String,
        val label: String,
        val iconRes: Int = 0,
    )

    internal class RenderState {
        var composedOnce = false
        var readyFired = false
        var disposed = false
        var compositionAlive = false
        var hostAttached = false
        var hostSized = false
        var pendingReady: Runnable? = null
        var pendingSoftTick: Runnable? = null
        var cleanup: (() -> Unit)? = null
    }

    private fun isBackdropReady(root: View?): Boolean =
        root != null && root.isAttachedToWindow && root.width > 0 && root.height > 0

    class Controller internal constructor(
        val view: View,
        private val composeView: View,
        private val renderState: RenderState,
        private val backdropReadyState: MutableState<Boolean>,
        private val actions: MutableState<List<ActionEntry>>,
        private val expanded: MutableState<Boolean>,
        private val bottomOffsetPx: MutableIntState,
        private val isLeft: MutableState<Boolean>,
        private val sizeDp: MutableIntState,
        private val activeSizeDp: MutableIntState,
        private val fabShapeInt: MutableIntState,
        private val fabActiveShapeInt: MutableIntState,
        private val fabColorInt: MutableIntState,
        private val fabActiveColorInt: MutableIntState,
        private val fabIconColorInt: MutableIntState,
        private val fabActiveIconColorInt: MutableIntState,
        private val itemStyleInt: MutableIntState,
        private val animStyleInt: MutableIntState,
        private val animSpeedPercentInt: MutableIntState,
        private val useMenu: MutableState<Boolean>,
        private val backdropRoot: MutableState<View?>,
        private val glassSourceState: MutableState<GlassSourceRenderNode?>,
        private val glassSourceRootState: MutableState<View?>,
        private val backdropTick: MutableIntState,
        onExpandedChanged: ExpandedListener?,
    ) {
        private var expandedListener: ExpandedListener? = onExpandedChanged
        private var lastSoftTickMs = 0L

        private fun notifyExpandedChanged(open: Boolean) {
            if (renderState.disposed) return
            val listener = expandedListener ?: return
            try {
                listener.onExpandedChanged(open)
            } catch (t: Throwable) {
                FileLog.e(t)
            }
        }

        fun isRendered(): Boolean =
            !renderState.disposed &&
                renderState.compositionAlive &&
                renderState.composedOnce &&
                renderState.hostAttached &&
                renderState.hostSized &&
                view.isAttachedToWindow &&
                composeView.isAttachedToWindow &&
                composeView.width > 0 &&
                composeView.height > 0

        fun dispose() {
            if (renderState.disposed) return
            renderState.disposed = true
            renderState.compositionAlive = false
            renderState.hostAttached = false
            renderState.hostSized = false
            renderState.cleanup?.invoke()
            renderState.cleanup = null
            renderState.pendingReady?.let { view.removeCallbacks(it) }
            renderState.pendingReady = null
            renderState.pendingSoftTick?.let { view.removeCallbacks(it) }
            renderState.pendingSoftTick = null
            expandedListener = null
            try {
                (composeView as? ComposeView)?.disposeComposition()
            } catch (t: Throwable) {
                FileLog.e(t)
            }
            (view.parent as? ViewGroup)?.removeView(view)
        }

        fun setGlassSource(source: GlassSourceRenderNode?) {
            setGlassSource(source, null)
        }

        fun setGlassSource(source: GlassSourceRenderNode?, sourceRoot: View?) {
            if (renderState.disposed) return
            if (glassSourceState.value !== source) {
                glassSourceState.value = source
            }
            if (glassSourceRootState.value !== sourceRoot) {
                glassSourceRootState.value = sourceRoot
            }
        }

        fun updateBackdropRoot(root: View?) {
            if (renderState.disposed) return
            if (backdropRoot.value !== root) {
                backdropRoot.value = root
                val ready = isBackdropReady(root)
                if (backdropReadyState.value != ready) {
                    backdropReadyState.value = ready
                }
                invalidateBackdropSoft()
            } else {
                val ready = isBackdropReady(root)
                if (backdropReadyState.value != ready) {
                    backdropReadyState.value = ready
                }
            }
        }

        fun updateActions(list: List<ActionEntry>) {
            if (renderState.disposed) return
            if (list.size <= 12 && actions.value == list) return
            val trimmed = if (list.size <= 12) list.toList() else list.take(12)
            if (actions.value != trimmed) {
                actions.value = trimmed
            }
        }

        fun updateBottomOffset(px: Int) {
            if (renderState.disposed) return
            val clamped = px.coerceAtLeast(0)
            if (bottomOffsetPx.intValue != clamped) {
                bottomOffsetPx.intValue = clamped
            }
        }

        fun updateConfig(left: Boolean, fabSizeDp: Int, menuEnabled: Boolean) {
            if (renderState.disposed) return
            updateFullConfig(
                left = left,
                fabSizeDp = fabSizeDp,
                fabActiveSizeDp = AppearanceConfig.fabActiveSize(),
                fabShape = AppearanceConfig.fabShape(),
                fabActiveShape = AppearanceConfig.fabActiveShape(),
                fabColor = AppearanceConfig.fabColor(),
                fabActiveColor = AppearanceConfig.fabActiveColor(),
                fabIconColor = AppearanceConfig.fabIconColor(),
                fabActiveIconColor = AppearanceConfig.fabActiveIconColor(),
                itemStyle = AppearanceConfig.md3FabItemStyle(),
                animStyle = AppearanceConfig.getFabAnimStyle(),
                animSpeedPercent = AppearanceConfig.getFabAnimSpeedPercent(),
                menuEnabled = menuEnabled,
            )
        }

        fun updateFullConfig(
            left: Boolean,
            fabSizeDp: Int,
            fabActiveSizeDp: Int,
            square: Boolean,
            fabColor: Int,
            fabActiveColor: Int,
            fabIconColor: Int,
            fabActiveIconColor: Int,
            itemStyle: Int,
            animStyle: Int,
            animSpeedPercent: Int,
            menuEnabled: Boolean,
        ) {
            val shape = if (square) 1 else 0
            updateFullConfig(
                left = left,
                fabSizeDp = fabSizeDp,
                fabActiveSizeDp = fabActiveSizeDp,
                fabShape = shape,
                fabActiveShape = shape,
                fabColor = fabColor,
                fabActiveColor = fabActiveColor,
                fabIconColor = fabIconColor,
                fabActiveIconColor = fabActiveIconColor,
                itemStyle = itemStyle,
                animStyle = animStyle,
                animSpeedPercent = animSpeedPercent,
                menuEnabled = menuEnabled,
            )
        }

        fun updateFullConfig(
            left: Boolean,
            fabSizeDp: Int,
            fabActiveSizeDp: Int,
            fabShape: Int,
            fabActiveShape: Int,
            fabColor: Int,
            fabActiveColor: Int,
            fabIconColor: Int,
            fabActiveIconColor: Int,
            itemStyle: Int,
            animStyle: Int,
            animSpeedPercent: Int,
            menuEnabled: Boolean,
        ) {
            if (renderState.disposed) return
            if (isLeft.value != left) isLeft.value = left
            val safeSize = fabSizeDp.coerceIn(36, 96)
            if (sizeDp.intValue != safeSize) sizeDp.intValue = safeSize
            val safeActive = fabActiveSizeDp.coerceIn(36, 96)
            if (activeSizeDp.intValue != safeActive) activeSizeDp.intValue = safeActive
            val safeShape = fabShape.coerceIn(0, Md3AvatarShapes.SHAPES_COUNT - 1)
            if (fabShapeInt.intValue != safeShape) fabShapeInt.intValue = safeShape
            val safeActiveShape = fabActiveShape.coerceIn(0, Md3AvatarShapes.SHAPES_COUNT - 1)
            if (fabActiveShapeInt.intValue != safeActiveShape) fabActiveShapeInt.intValue = safeActiveShape
            if (fabColorInt.intValue != fabColor) fabColorInt.intValue = fabColor
            if (fabActiveColorInt.intValue != fabActiveColor) fabActiveColorInt.intValue = fabActiveColor
            if (fabIconColorInt.intValue != fabIconColor) fabIconColorInt.intValue = fabIconColor
            if (fabActiveIconColorInt.intValue != fabActiveIconColor) fabActiveIconColorInt.intValue = fabActiveIconColor
            if (itemStyleInt.intValue != itemStyle) itemStyleInt.intValue = itemStyle
            if (animStyleInt.intValue != animStyle) animStyleInt.intValue = animStyle
            val safeSpeed = animSpeedPercent.coerceIn(50, 200)
            if (animSpeedPercentInt.intValue != safeSpeed) animSpeedPercentInt.intValue = safeSpeed
            if (useMenu.value != menuEnabled) {
                useMenu.value = menuEnabled
                if (!menuEnabled && expanded.value) {
                    expanded.value = false
                    notifyExpandedChanged(false)
                }
            }
        }

        fun isExpanded(): Boolean = !renderState.disposed && expanded.value

        fun setExpanded(open: Boolean) {
            if (renderState.disposed) return
            if (open && !isRendered()) return
            if (expanded.value != open) {
                expanded.value = open
                notifyExpandedChanged(open)
            }
        }

        private fun bumpBackdropTick() {
            GlassBackdropCapture.invalidate(composeView)
            backdropTick.intValue = if (backdropTick.intValue == Int.MAX_VALUE) 0 else backdropTick.intValue + 1
            composeView.invalidate()
            view.invalidate()
        }

        fun invalidateBackdrop() {
            if (renderState.disposed) return
            val ready = isBackdropReady(backdropRoot.value)
            if (backdropReadyState.value != ready) {
                backdropReadyState.value = ready
            }
            bumpBackdropTick()
        }

        fun invalidateBackdropSoft() {
            if (renderState.disposed) return
            val ready = isBackdropReady(backdropRoot.value)
            if (backdropReadyState.value != ready) {
                backdropReadyState.value = ready
            }
            val now = SystemClock.uptimeMillis()
            val elapsed = now - lastSoftTickMs
            if (elapsed >= SOFT_INVALIDATION_INTERVAL_MS) {
                val pending = renderState.pendingSoftTick
                if (pending != null) {
                    view.removeCallbacks(pending)
                    renderState.pendingSoftTick = null
                }
                lastSoftTickMs = now
                bumpBackdropTick()
                return
            }
            if (renderState.pendingSoftTick != null || !view.isAttachedToWindow) return
            val delayMs = (SOFT_INVALIDATION_INTERVAL_MS - elapsed).coerceAtLeast(1L)
            val runnable = object : Runnable {
                override fun run() {
                    if (renderState.pendingSoftTick !== this) return
                    renderState.pendingSoftTick = null
                    if (renderState.disposed || !view.isAttachedToWindow) return
                    lastSoftTickMs = SystemClock.uptimeMillis()
                    bumpBackdropTick()
                }
            }
            renderState.pendingSoftTick = runnable
            if (!view.postDelayed(runnable, delayMs)) {
                renderState.pendingSoftTick = null
            }
        }
    }

    fun interface ActionListener {
        fun onAction(key: String)
    }

    fun interface SimpleCallback {
        fun run()
    }

    fun interface ExpandedListener {
        fun onExpandedChanged(expanded: Boolean)
    }

    @JvmStatic
    fun create(
        parent: ViewGroup,
        backdropRoot: View?,
        onAction: ActionListener,
        onSimpleClick: SimpleCallback,
        useMenu: Boolean,
    ): Controller? = create(parent, backdropRoot, onAction, onSimpleClick, useMenu, null, null)

    @JvmStatic
    fun create(
        parent: ViewGroup,
        backdropRoot: View?,
        onAction: ActionListener,
        onSimpleClick: SimpleCallback,
        useMenu: Boolean,
        onExpandedChanged: ExpandedListener?,
    ): Controller? = create(parent, backdropRoot, onAction, onSimpleClick, useMenu, onExpandedChanged, null)

    @JvmStatic
    fun create(
        parent: ViewGroup,
        backdropRoot: View?,
        onAction: ActionListener,
        onSimpleClick: SimpleCallback,
        useMenu: Boolean,
        onExpandedChanged: ExpandedListener?,
        onReady: Runnable?,
    ): Controller? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return null
        }
        if (!parent.isAttachedToWindow || parent.windowToken == null) {
            return null
        }
        if (!ensureComposeOwners(parent)) {
            return null
        }
        val actionsState = mutableStateOf<List<ActionEntry>>(emptyList())
        val expandedState = mutableStateOf(false)
        val bottomOffsetState = mutableIntStateOf(0)
        val isLeftState = mutableStateOf(AppearanceConfig.fabAlignment() == AppearanceConfig.FAB_ALIGN_LEFT)
        val sizeDpState = mutableIntStateOf(AppearanceConfig.fabSize())
        val activeSizeDpState = mutableIntStateOf(AppearanceConfig.fabActiveSize())
        val fabShapeState = mutableIntStateOf(AppearanceConfig.fabShape().coerceIn(0, Md3AvatarShapes.SHAPES_COUNT - 1))
        val fabActiveShapeState = mutableIntStateOf(AppearanceConfig.fabActiveShape().coerceIn(0, Md3AvatarShapes.SHAPES_COUNT - 1))
        val fabColorState = mutableIntStateOf(AppearanceConfig.fabColor())
        val fabActiveColorState = mutableIntStateOf(AppearanceConfig.fabActiveColor())
        val fabIconColorState = mutableIntStateOf(AppearanceConfig.fabIconColor())
        val fabActiveIconColorState = mutableIntStateOf(AppearanceConfig.fabActiveIconColor())
        val itemStyleState = mutableIntStateOf(AppearanceConfig.md3FabItemStyle())
        val animStyleState = mutableIntStateOf(AppearanceConfig.getFabAnimStyle())
        val animSpeedPercentState = mutableIntStateOf(AppearanceConfig.getFabAnimSpeedPercent())
        val useMenuState = mutableStateOf(useMenu)
        val backdropRootState = mutableStateOf(backdropRoot)
        val glassSourceState = mutableStateOf<GlassSourceRenderNode?>(null)
        val glassSourceRootState = mutableStateOf<View?>(null)
        val backdropReadyState = mutableStateOf(isBackdropReady(backdropRoot))
        val backdropTick = mutableIntStateOf(0)
        val renderState = RenderState()

        fun canInteractNow(): Boolean =
            !renderState.disposed &&
                renderState.compositionAlive &&
                renderState.composedOnce &&
                renderState.hostAttached &&
                renderState.hostSized

        fun applyExpanded(open: Boolean) {
            if (renderState.disposed) return
            if (open && !canInteractNow()) return
            if (expandedState.value != open) {
                expandedState.value = open
                try {
                    onExpandedChanged?.onExpandedChanged(open)
                } catch (t: Throwable) {
                    FileLog.e(t)
                }
            }
        }

        val container = object : GlassGuardFrameLayout(parent.context) {
            private var trackingFabTouch = false

            override fun onDetachedFromWindow() {
                trackingFabTouch = false
                super.onDetachedFromWindow()
            }

            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                if (visibility != View.VISIBLE) {
                    trackingFabTouch = false
                    return false
                }
                if (expandedState.value) {
                    trackingFabTouch = false
                    return super.dispatchTouchEvent(ev)
                }
                val action = ev.actionMasked
                if (action == MotionEvent.ACTION_DOWN) {
                    val leftAligned = isLeftState.value
                    if (!leftAligned && ev.x < AndroidUtilities.dp(40f)) {
                        trackingFabTouch = false
                        return false
                    }
                    val hitPad = AndroidUtilities.dp(8f)
                    val fabSide = AndroidUtilities.dp(sizeDpState.intValue.coerceIn(36, 96).toFloat())
                    val fabBox = fabSide + hitPad * 2
                    val sideMargin = AndroidUtilities.dp(20f)
                    val bottomMargin = AndroidUtilities.dp(14f) + bottomOffsetState.intValue
                    val fabBottom = height - bottomMargin + hitPad
                    val fabTop = fabBottom - fabBox
                    val fabLeft: Int
                    val fabRight: Int
                    if (leftAligned) {
                        fabLeft = sideMargin - hitPad
                        fabRight = fabLeft + fabBox
                    } else {
                        fabRight = width - sideMargin + hitPad
                        fabLeft = fabRight - fabBox
                    }
                    trackingFabTouch = ev.x in fabLeft.toFloat()..fabRight.toFloat() &&
                        ev.y in fabTop.toFloat()..fabBottom.toFloat()
                    if (!trackingFabTouch) {
                        return false
                    }
                } else if (!trackingFabTouch) {
                    return false
                }
                val handled = super.dispatchTouchEvent(ev)
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    trackingFabTouch = false
                }
                return handled
            }
        }.apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
        }
        var loggedFirstLayout = false
        var loggedComposition = false
        lateinit var composeView: ComposeView

        fun maybeNotifyReady() {
            val readyCallback = onReady ?: return
            if (renderState.disposed || renderState.readyFired) return
            if (renderState.pendingReady != null) return
            if (!renderState.compositionAlive || !renderState.composedOnce) return
            if (!renderState.hostAttached || !renderState.hostSized) return
            if (!container.isAttachedToWindow || !composeView.isAttachedToWindow) return
            if (composeView.width <= 0 || composeView.height <= 0) return
            val runnable = object : Runnable {
                override fun run() {
                    if (renderState.pendingReady !== this) return
                    renderState.pendingReady = null
                    if (renderState.disposed || renderState.readyFired) return
                    if (!renderState.compositionAlive || !renderState.composedOnce) return
                    if (!renderState.hostAttached || !renderState.hostSized) return
                    if (!container.isAttachedToWindow || !composeView.isAttachedToWindow) return
                    if (composeView.width <= 0 || composeView.height <= 0) return
                    renderState.readyFired = true
                    try {
                        readyCallback.run()
                    } catch (t: Throwable) {
                        FileLog.e(t)
                    }
                }
            }
            renderState.pendingReady = runnable
            if (!container.post(runnable)) {
                renderState.pendingReady = null
            }
        }

        val containerLayoutListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (!loggedFirstLayout && v.width > 0 && v.height > 0) {
                loggedFirstLayout = true
                FileLog.d(
                    "MaterialGlassFabHost layout w=${v.width} h=${v.height} attached=${v.isAttachedToWindow} " +
                        "backdrop=${backdropReadyState.value} vis=${v.visibility} alpha=${v.alpha} " +
                        "actions=${actionsState.value.size} sizeDp=${sizeDpState.intValue} bottomOffset=${bottomOffsetState.intValue}"
                )
            }
            maybeNotifyReady()
        }

        val composeLayoutListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (v.isAttachedToWindow) {
                renderState.hostSized = v.width > 0 && v.height > 0
            }
            maybeNotifyReady()
        }

        val containerAttachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (renderState.disposed) return
                renderState.hostAttached = true
                renderState.hostSized = composeView.width > 0 && composeView.height > 0
                maybeNotifyReady()
            }

            override fun onViewDetachedFromWindow(v: View) {
                renderState.hostAttached = false
                renderState.hostSized = false
                val pendingReady = renderState.pendingReady
                if (pendingReady != null) {
                    container.removeCallbacks(pendingReady)
                    renderState.pendingReady = null
                }
                val pendingSoft = renderState.pendingSoftTick
                if (pendingSoft != null) {
                    container.removeCallbacks(pendingSoft)
                    renderState.pendingSoftTick = null
                }
                if (!renderState.disposed && expandedState.value) {
                    applyExpanded(false)
                }
            }
        }

        composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            addOnLayoutChangeListener(composeLayoutListener)
            setContent {
                DisposableEffect(Unit) {
                    renderState.compositionAlive = true
                    onDispose {
                        renderState.compositionAlive = false
                        val pendingReady = renderState.pendingReady
                        if (pendingReady != null) {
                            container.removeCallbacks(pendingReady)
                            renderState.pendingReady = null
                        }
                        val pendingSoft = renderState.pendingSoftTick
                        if (pendingSoft != null) {
                            container.removeCallbacks(pendingSoft)
                            renderState.pendingSoftTick = null
                        }
                    }
                }
                val version = rememberGlassConfigVersion()
                val activeBackdropRoot = backdropRootState.value
                DisposableEffect(activeBackdropRoot) {
                    val syncBackdropReady = {
                        val ready = isBackdropReady(activeBackdropRoot)
                        if (backdropReadyState.value != ready) {
                            backdropReadyState.value = ready
                        }
                    }
                    syncBackdropReady()
                    if (activeBackdropRoot == null) {
                        onDispose {}
                    } else {
                        val attachListener = object : View.OnAttachStateChangeListener {
                            override fun onViewAttachedToWindow(v: View) = syncBackdropReady()
                            override fun onViewDetachedFromWindow(v: View) = syncBackdropReady()
                        }
                        val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                            syncBackdropReady()
                        }
                        activeBackdropRoot.addOnAttachStateChangeListener(attachListener)
                        activeBackdropRoot.addOnLayoutChangeListener(layoutListener)
                        onDispose {
                            activeBackdropRoot.removeOnAttachStateChangeListener(attachListener)
                            activeBackdropRoot.removeOnLayoutChangeListener(layoutListener)
                        }
                    }
                }
                MoltenMaterialGlassTheme(version = version) {
                    val leftAligned = isLeftState.value
                    val restingDpInt = sizeDpState.intValue.coerceIn(36, 96)
                    val activeDpInt = activeSizeDpState.intValue.coerceIn(36, 96)
                    val fabContainerSize = restingDpInt.dp
                    val closeContainerSize = activeDpInt.dp
                    val fabCornerRadius = cornerRadiusFor(restingDpInt, fabShapeState.intValue).dp
                    val closeCornerRadius = cornerRadiusFor(activeDpInt, fabActiveShapeState.intValue).dp
                    val fabShapeVal = fabShapeState.intValue
                    val fabActiveShapeVal = fabActiveShapeState.intValue
                    val fabCustomPath: ((Float, Size) -> Path)? = remember(fabShapeVal, fabActiveShapeVal) {
                        if (fabShapeVal >= 2 || fabActiveShapeVal >= 2) {
                            { p, size ->
                                val cp = p.coerceIn(0f, 1f)
                                val androidPath = when {
                                    cp <= 0.001f -> Md3AvatarShapes.getShapePath(fabShapeVal, size.width, size.height)
                                    cp >= 0.999f -> Md3AvatarShapes.getShapePath(fabActiveShapeVal, size.width, size.height)
                                    else -> Md3AvatarShapes.getMorphPath(fabShapeVal, fabActiveShapeVal, cp, size.width, size.height)
                                }
                                androidPath.asComposePath()
                            }
                        } else {
                            null
                        }
                    }
                    val fabCustomPathKey: ((Float) -> String)? = remember(fabShapeVal, fabActiveShapeVal) {
                        if (fabShapeVal >= 2 || fabActiveShapeVal >= 2) {
                            { p -> "${fabShapeVal}_${fabActiveShapeVal}_${(p.coerceIn(0f, 1f) * 32f).roundToInt()}" }
                        } else {
                            null
                        }
                    }
                    val fabIconSize = (restingDpInt * 0.43f).coerceIn(18f, 40f).dp
                    val closeIconSize = (activeDpInt * 0.36f).coerceIn(18f, 36f).dp
                    val menuEnabled = useMenuState.value
                    val dark = Theme.isCurrentThemeDark()
                    val scheme = MaterialTheme.colorScheme
                    val itemStyle = itemStyleState.intValue
                    val animStyle = animStyleState.intValue
                    val animSpeedPct = animSpeedPercentState.intValue.coerceIn(50, 200)
                    val open = expandedState.value

                    val appearance = remember(version, fabContainerSize) {
                        currentGlassAppearance(fabContainerSize)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha(GlassFabMenuDefaults.TintAlpha)
                    }
                    val density = LocalDensity.current
                    val bottomOffsetDp = with(density) { bottomOffsetState.intValue.toDp() }
                    val items = actionsState.value

                    val fabColorRaw = fabColorState.intValue
                    val fabActiveColorRaw = fabActiveColorState.intValue
                    val fabIconColorRaw = fabIconColorState.intValue
                    val fabActiveIconColorRaw = fabActiveIconColorState.intValue
                    val hasGlassTint = SolegramGlass.tintColor(null) != 0 && LiquidGlassConfig.glassTintAmount > 0

                    val fabBg = if (fabColorRaw != 0) {
                        Color(fabColorRaw or 0xFF000000.toInt())
                    } else {
                        currentGlassSurfaceTint(dark, scheme)
                    }
                    val fabFg = when {
                        fabIconColorRaw != 0 -> Color(fabIconColorRaw or 0xFF000000.toInt())
                        fabColorRaw != 0 -> Color(AppearanceConfig.contrastOnAccent(fabColorRaw or 0xFF000000.toInt()))
                        else -> currentGlassSurfaceContentColor(scheme, fabBg)
                    }
                    val closeBg = if (fabActiveColorRaw != 0) {
                        Color(fabActiveColorRaw or 0xFF000000.toInt())
                    } else {
                        applyGlassTint(scheme.primary, 0.85f)
                    }
                    val closeFg = when {
                        fabActiveIconColorRaw != 0 -> Color(fabActiveIconColorRaw or 0xFF000000.toInt())
                        fabActiveColorRaw != 0 -> Color(AppearanceConfig.contrastOnAccent(fabActiveColorRaw or 0xFF000000.toInt()))
                        hasGlassTint -> if (closeBg.luminance() > 0.45f) Color(0xFF141416) else Color.White
                        else -> scheme.onPrimary
                    }

                    val itemCornerRadius = when (itemStyle) {
                        AppearanceConfig.FAB_ITEM_STYLE_CARD -> 12.dp
                        AppearanceConfig.FAB_ITEM_STYLE_FILLED_TONAL -> 16.dp
                        AppearanceConfig.FAB_ITEM_STYLE_OUTLINE -> 20.dp
                        else -> GlassFabMenuDefaults.ItemCorner
                    }
                    val itemBg = when (itemStyle) {
                        AppearanceConfig.FAB_ITEM_STYLE_CARD -> applyGlassTint(scheme.surfaceContainerHigh)
                        AppearanceConfig.FAB_ITEM_STYLE_FILLED_TONAL -> applyGlassTint(scheme.secondaryContainer, 0.9f)
                        AppearanceConfig.FAB_ITEM_STYLE_OUTLINE -> currentGlassNeutralSurfaceTint(dark, scheme).copy(alpha = 0.50f)
                        else -> currentGlassSurfaceTint(dark, scheme)
                    }
                    val itemFg = when (itemStyle) {
                        AppearanceConfig.FAB_ITEM_STYLE_CARD ->
                            if (hasGlassTint) {
                                if (itemBg.luminance() > 0.40f) Color(0xFF141416) else Color.White
                            } else {
                                scheme.onSurface
                            }
                        AppearanceConfig.FAB_ITEM_STYLE_FILLED_TONAL ->
                            if (hasGlassTint) {
                                if (itemBg.luminance() > 0.40f) Color(0xFF141416) else Color.White
                            } else {
                                scheme.onSecondaryContainer
                            }
                        AppearanceConfig.FAB_ITEM_STYLE_OUTLINE -> currentGlassNeutralContentColor(dark, scheme, itemBg)
                        else -> currentGlassSurfaceContentColor(scheme, itemBg)
                    }
                    val itemBorderColor = Color.Transparent
                    val itemBorderWidth = 0.dp

                    val menuColors = remember(fabBg, fabFg, closeBg, closeFg, itemBg, itemFg) {
                        GlassFabMenuColors(
                            fabContainerColor = fabBg,
                            fabContentColor = fabFg,
                            closeContainerColor = closeBg,
                            closeContentColor = closeFg,
                            itemContainerColor = itemBg,
                            itemContentColor = itemFg,
                        )
                    }

                    val durationMult = 100f / animSpeedPct
                    val speedScale = animSpeedPct / 100f
                    val expansionSpec: AnimationSpec<Float> = remember(animStyle, animSpeedPct) {
                        when (animStyle) {
                            AppearanceConfig.FAB_ANIM_STYLE_SMOOTH ->
                                tween(
                                    durationMillis = (230f * durationMult).roundToInt().coerceAtLeast(60),
                                    easing = FastOutSlowInEasing,
                                )
                            AppearanceConfig.FAB_ANIM_STYLE_CASCADE ->
                                spring(
                                    dampingRatio = 0.55f,
                                    stiffness = Spring.StiffnessLow * speedScale,
                                )
                            AppearanceConfig.FAB_ANIM_STYLE_SNAP ->
                                tween(
                                    durationMillis = (125f * durationMult).roundToInt().coerceAtLeast(40),
                                    easing = LinearOutSlowInEasing,
                                )
                            else ->
                                spring(
                                    dampingRatio = 0.65f,
                                    stiffness = Spring.StiffnessVeryLow * speedScale,
                                )
                        }
                    }
                    val staggerMs = remember(animStyle, animSpeedPct) {
                        when (animStyle) {
                            AppearanceConfig.FAB_ANIM_STYLE_SMOOTH -> (28f * durationMult).roundToInt().toLong()
                            AppearanceConfig.FAB_ANIM_STYLE_CASCADE -> (52f * durationMult).roundToInt().toLong()
                            AppearanceConfig.FAB_ANIM_STYLE_SNAP -> 0L
                            else -> (34f * durationMult).roundToInt().toLong()
                        }
                    }

                    val scrimDurationMs = remember(animSpeedPct) {
                        (220f * 100f / animSpeedPct).roundToInt().coerceAtLeast(80)
                    }

                    Box(modifier = Modifier.fillMaxSize()) {
                        FabScrimOverlay(
                            open = open,
                            durationMillis = scrimDurationMs,
                            onDismiss = { applyExpanded(false) },
                        )
                        SideEffect {
                            if (!renderState.composedOnce) {
                                renderState.composedOnce = true
                            }
                            maybeNotifyReady()
                        }
                        val fabContent: @Composable GlassScope.() -> Unit = {
                            if (!loggedComposition) {
                                loggedComposition = true
                                FileLog.d(
                                    "MaterialGlassFabHost composed actions=${items.size} sizeDp=$restingDpInt bottomOffsetDp=$bottomOffsetDp"
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(
                                        start = 20.dp,
                                        end = 20.dp,
                                        bottom = 14.dp + bottomOffsetDp,
                                    ),
                                contentAlignment = if (leftAligned) Alignment.BottomStart else Alignment.BottomEnd,
                            ) {
                                GlassFabMenu(
                                    expanded = open,
                                    onExpandedChange = { next ->
                                        if (!menuEnabled || items.isEmpty()) {
                                            if (!renderState.disposed) {
                                                try {
                                                    onSimpleClick.run()
                                                } catch (t: Throwable) {
                                                    FileLog.e(t)
                                                }
                                            }
                                        } else if (!next || canInteractNow()) {
                                            applyExpanded(next)
                                        }
                                    },
                                    colors = menuColors,
                                    fabSize = if (restingDpInt >= 72) GlassFabSize.Medium else GlassFabSize.Baseline,
                                    appearance = appearance,
                                    tintAlpha = tintAlpha,
                                    staggerDelayMillis = staggerMs,
                                    alignStart = leftAligned,
                                    fabContainerSize = fabContainerSize,
                                    fabCornerRadius = fabCornerRadius,
                                    fabIconSize = fabIconSize,
                                    closeContainerSize = closeContainerSize,
                                    closeCornerRadius = closeCornerRadius,
                                    closeIconSize = closeIconSize,
                                    itemCornerRadius = itemCornerRadius,
                                    itemBorderColor = itemBorderColor,
                                    itemBorderWidth = itemBorderWidth,
                                    expansionSpecOverride = expansionSpec,
                                    fabCustomPath = fabCustomPath,
                                    fabCustomPathKey = fabCustomPathKey,
                                ) {
                                    items.forEach { entry ->
                                        GlassFabMenuItem(
                                            onClick = {
                                                applyExpanded(false)
                                                if (!renderState.disposed) {
                                                    try {
                                                        onAction.onAction(entry.key)
                                                    } catch (t: Throwable) {
                                                        FileLog.e(t)
                                                    }
                                                }
                                            },
                                            text = {
                                                Text(
                                                    text = entry.label,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                )
                                            },
                                            icon = {
                                                if (entry.iconRes != 0) {
                                                    Icon(
                                                        painter = painterResource(entry.iconRes),
                                                        contentDescription = entry.label,
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = iconForKey(entry.key),
                                                        contentDescription = entry.label,
                                                    )
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        if (activeBackdropRoot != null && backdropReadyState.value) {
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
                                        backdropTick.intValue
                                    },
                                    fallbackColorProvider = windowBackgroundFallback,
                                    captureScale = 0.5f,
                                    maxDimensionPx = 1024,
                                    eraseColor = AndroidColor.TRANSPARENT,
                                    glassSource = glassSourceState.value,
                                    glassSourceRoot = glassSourceRootState.value,
                                )
                                fabContent()
                            }
                        } else {
                            InlineGlass {
                                fabContent()
                            }
                        }
                    }
                }
            }
        }
        container.addView(
            composeView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.FILL,
            ),
        )
        container.addOnLayoutChangeListener(containerLayoutListener)
        container.addOnAttachStateChangeListener(containerAttachListener)
        renderState.cleanup = {
            container.removeOnLayoutChangeListener(containerLayoutListener)
            composeView.removeOnLayoutChangeListener(composeLayoutListener)
            container.removeOnAttachStateChangeListener(containerAttachListener)
        }
        return Controller(
            container,
            composeView,
            renderState,
            backdropReadyState,
            actionsState,
            expandedState,
            bottomOffsetState,
            isLeftState,
            sizeDpState,
            activeSizeDpState,
            fabShapeState,
            fabActiveShapeState,
            fabColorState,
            fabActiveColorState,
            fabIconColorState,
            fabActiveIconColorState,
            itemStyleState,
            animStyleState,
            animSpeedPercentState,
            useMenuState,
            backdropRootState,
            glassSourceState,
            glassSourceRootState,
            backdropTick,
            onExpandedChanged,
        )
    }

    private val windowBackgroundFallback: () -> Int = {
        Theme.getColor(Theme.key_windowBackgroundWhite)
    }

    @Composable
    private fun FabScrimOverlay(
        open: Boolean,
        durationMillis: Int,
        onDismiss: () -> Unit,
    ) {
        val interaction = remember { MutableInteractionSource() }
        val scrimAlpha = animateFloatAsState(
            targetValue = if (open) 0.24f else 0f,
            animationSpec = remember(durationMillis) { tween(durationMillis = durationMillis) },
            label = "fab_scrim_alpha",
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val alpha = scrimAlpha.value
                    if (alpha > 0.001f) {
                        drawRect(Color.Black, alpha = alpha)
                    }
                }
                .then(
                    if (open) {
                        Modifier.clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = onDismiss,
                        )
                    } else {
                        Modifier
                    },
                ),
        )
    }

    private fun cornerRadiusFor(sizeDp: Int, shape: Int): Int {
        return if (shape == 0) {
            sizeDp / 2
        } else {
            Math.ceil((sizeDp * 16) / 56.0).toInt()
        }
    }

    private fun iconForKey(key: String): ImageVector = when (key) {
        "chat" -> Icons.Filled.Edit
        "group" -> MaterialGlassIcons.Group
        "channel" -> MaterialGlassIcons.Campaign
        "secret" -> Icons.Filled.Lock
        "story" -> MaterialGlassIcons.CameraAlt
        "qr" -> MaterialGlassIcons.QrCodeScanner
        "saved" -> MaterialGlassIcons.Bookmark
        else -> Icons.Filled.Star
    }
}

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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.exteraless.appearance.AppearanceConfig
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
import kotlin.math.roundToInt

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
        private val squareFab: MutableState<Boolean>,
        private val fabColorInt: MutableIntState,
        private val fabActiveColorInt: MutableIntState,
        private val fabIconColorInt: MutableIntState,
        private val fabActiveIconColorInt: MutableIntState,
        private val itemStyleInt: MutableIntState,
        private val animStyleInt: MutableIntState,
        private val animSpeedPercentInt: MutableIntState,
        private val useMenu: MutableState<Boolean>,
        private val backdropRoot: MutableState<View?>,
        private val backdropTick: MutableIntState,
        private val onExpandedChanged: ExpandedListener?,
    ) {
        private var lastSoftTickMs = 0L

        fun isRendered(): Boolean =
            !renderState.disposed &&
                renderState.composedOnce &&
                composeView.isAttachedToWindow &&
                composeView.width > 0 &&
                composeView.height > 0

        fun dispose() {
            if (renderState.disposed) return
            renderState.disposed = true
            (composeView as? ComposeView)?.disposeComposition()
        }

        fun updateBackdropRoot(root: View?) {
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
            val trimmed = list.take(12)
            if (actions.value != trimmed) {
                actions.value = trimmed
            }
        }

        fun updateBottomOffset(px: Int) {
            val clamped = px.coerceAtLeast(0)
            if (bottomOffsetPx.intValue != clamped) {
                bottomOffsetPx.intValue = clamped
            }
        }

        fun updateConfig(left: Boolean, fabSizeDp: Int, menuEnabled: Boolean) {
            updateFullConfig(
                left = left,
                fabSizeDp = fabSizeDp,
                fabActiveSizeDp = AppearanceConfig.fabActiveSize(),
                square = AppearanceConfig.squareFab(),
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
            if (isLeft.value != left) isLeft.value = left
            val safeSize = fabSizeDp.coerceIn(36, 96)
            if (sizeDp.intValue != safeSize) sizeDp.intValue = safeSize
            val safeActive = fabActiveSizeDp.coerceIn(36, 96)
            if (activeSizeDp.intValue != safeActive) activeSizeDp.intValue = safeActive
            if (squareFab.value != square) squareFab.value = square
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
                    onExpandedChanged?.onExpandedChanged(false)
                }
            }
        }

        fun isExpanded(): Boolean = expanded.value

        fun setExpanded(open: Boolean) {
            if (expanded.value != open) {
                expanded.value = open
                onExpandedChanged?.onExpandedChanged(open)
            }
        }

        fun invalidateBackdrop() {
            val ready = isBackdropReady(backdropRoot.value)
            if (backdropReadyState.value != ready) {
                backdropReadyState.value = ready
            }
            backdropTick.intValue = if (backdropTick.intValue == Int.MAX_VALUE) 0 else backdropTick.intValue + 1
            composeView.invalidate()
            view.invalidate()
        }

        fun invalidateBackdropSoft() {
            val ready = isBackdropReady(backdropRoot.value)
            if (backdropReadyState.value != ready) {
                backdropReadyState.value = ready
            }
            val now = SystemClock.uptimeMillis()
            if (now - lastSoftTickMs >= 16L) {
                lastSoftTickMs = now
                backdropTick.intValue = if (backdropTick.intValue == Int.MAX_VALUE) 0 else backdropTick.intValue + 1
            }
            composeView.invalidate()
            view.invalidate()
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
        if (!ensureComposeOwners(parent)) {
            return null
        }
        val actionsState = mutableStateOf<List<ActionEntry>>(emptyList())
        val expandedState = mutableStateOf(false)
        val bottomOffsetState = mutableIntStateOf(0)
        val isLeftState = mutableStateOf(AppearanceConfig.fabAlignment() == AppearanceConfig.FAB_ALIGN_LEFT)
        val sizeDpState = mutableIntStateOf(AppearanceConfig.fabSize())
        val activeSizeDpState = mutableIntStateOf(AppearanceConfig.fabActiveSize())
        val squareFabState = mutableStateOf(AppearanceConfig.squareFab())
        val fabColorState = mutableIntStateOf(AppearanceConfig.fabColor())
        val fabActiveColorState = mutableIntStateOf(AppearanceConfig.fabActiveColor())
        val fabIconColorState = mutableIntStateOf(AppearanceConfig.fabIconColor())
        val fabActiveIconColorState = mutableIntStateOf(AppearanceConfig.fabActiveIconColor())
        val itemStyleState = mutableIntStateOf(AppearanceConfig.md3FabItemStyle())
        val animStyleState = mutableIntStateOf(AppearanceConfig.getFabAnimStyle())
        val animSpeedPercentState = mutableIntStateOf(AppearanceConfig.getFabAnimSpeedPercent())
        val useMenuState = mutableStateOf(useMenu)
        val backdropRootState = mutableStateOf(backdropRoot)
        val backdropReadyState = mutableStateOf(isBackdropReady(backdropRoot))
        val backdropTick = mutableIntStateOf(0)
        val renderState = RenderState()

        fun applyExpanded(open: Boolean) {
            if (expandedState.value != open) {
                expandedState.value = open
                onExpandedChanged?.onExpandedChanged(open)
            }
        }

        val container = object : GlassGuardFrameLayout(parent.context) {
            private var trackingFabTouch = false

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
            if (renderState.disposed || renderState.readyFired || onReady == null) return
            if (!renderState.composedOnce ||
                !composeView.isAttachedToWindow ||
                composeView.width <= 0 ||
                composeView.height <= 0
            ) {
                return
            }
            renderState.readyFired = true
            container.post {
                if (!renderState.disposed) {
                    onReady.run()
                }
            }
        }

        container.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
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

        composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                maybeNotifyReady()
            }
            setContent {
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
                    val isSquare = squareFabState.value
                    val fabContainerSize = restingDpInt.dp
                    val closeContainerSize = activeDpInt.dp
                    val fabCornerRadius = cornerRadiusFor(restingDpInt, isSquare).dp
                    val closeCornerRadius = cornerRadiusFor(activeDpInt, isSquare).dp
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
                        AppearanceConfig.FAB_ITEM_STYLE_CARD -> currentGlassNeutralSurfaceTint(dark, scheme)
                        AppearanceConfig.FAB_ITEM_STYLE_FILLED_TONAL -> applyGlassTint(scheme.secondaryContainer, 0.9f)
                        AppearanceConfig.FAB_ITEM_STYLE_OUTLINE -> currentGlassNeutralSurfaceTint(dark, scheme).copy(alpha = 0.45f)
                        else -> currentGlassSurfaceTint(dark, scheme)
                    }
                    val itemFg = when (itemStyle) {
                        AppearanceConfig.FAB_ITEM_STYLE_CARD -> currentGlassNeutralContentColor(dark, scheme, itemBg)
                        AppearanceConfig.FAB_ITEM_STYLE_FILLED_TONAL ->
                            if (hasGlassTint) {
                                if (itemBg.luminance() > 0.40f) Color(0xFF141416) else Color.White
                            } else {
                                scheme.onSecondaryContainer
                            }
                        AppearanceConfig.FAB_ITEM_STYLE_OUTLINE -> currentGlassNeutralContentColor(dark, scheme, itemBg)
                        else -> currentGlassSurfaceContentColor(scheme, itemBg)
                    }
                    val itemBorderColor = if (itemStyle == AppearanceConfig.FAB_ITEM_STYLE_OUTLINE) {
                        scheme.outlineVariant
                    } else {
                        Color.Transparent
                    }
                    val itemBorderWidth = if (itemStyle == AppearanceConfig.FAB_ITEM_STYLE_OUTLINE) 1.dp else 0.dp

                    val menuColors = GlassFabMenuColors(
                        fabContainerColor = fabBg,
                        fabContentColor = fabFg,
                        closeContainerColor = closeBg,
                        closeContentColor = closeFg,
                        itemContainerColor = itemBg,
                        itemContentColor = itemFg,
                    )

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

                    val scrimInteraction = remember { MutableInteractionSource() }
                    val scrimAlpha by animateFloatAsState(
                        targetValue = if (open) 0.24f else 0f,
                        animationSpec = tween(durationMillis = (220f * durationMult).roundToInt().coerceAtLeast(80)),
                        label = "fab_scrim_alpha",
                    )

                    Box(modifier = Modifier.fillMaxSize()) {
                        if (open || scrimAlpha > 0.001f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = scrimAlpha))
                                    .then(
                                        if (open) {
                                            Modifier.clickable(
                                                interactionSource = scrimInteraction,
                                                indication = null,
                                                onClick = { applyExpanded(false) },
                                            )
                                        } else {
                                            Modifier
                                        },
                                    ),
                            )
                        }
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
                                            onSimpleClick.run()
                                        } else {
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
                                ) {
                                    items.forEach { entry ->
                                        GlassFabMenuItem(
                                            onClick = {
                                                applyExpanded(false)
                                                onAction.onAction(entry.key)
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
                                    fallbackColorProvider = { Theme.getColor(Theme.key_windowBackgroundWhite) },
                                    captureScale = 0.5f,
                                    maxDimensionPx = 720,
                                    eraseColor = AndroidColor.TRANSPARENT,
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
            squareFabState,
            fabColorState,
            fabActiveColorState,
            fabIconColorState,
            fabActiveIconColorState,
            itemStyleState,
            animStyleState,
            animSpeedPercentState,
            useMenuState,
            backdropRootState,
            backdropTick,
            onExpandedChanged,
        )
    }

    private fun cornerRadiusFor(sizeDp: Int, square: Boolean): Int {
        return if (square) {
            Math.ceil((sizeDp * 16) / 56.0).toInt()
        } else {
            sizeDp / 2
        }
    }

    private fun iconForKey(key: String): ImageVector = when (key) {
        "chat" -> Icons.Filled.Edit
        "group" -> Icons.Filled.Group
        "channel" -> Icons.Filled.Campaign
        "secret" -> Icons.Filled.Lock
        "story" -> Icons.Filled.CameraAlt
        "qr" -> Icons.Filled.QrCodeScanner
        "saved" -> Icons.Filled.Bookmark
        else -> Icons.Filled.Star
    }
}

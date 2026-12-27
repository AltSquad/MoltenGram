package app.exteraless.glass

import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material3.Text
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.components.GlassFabMenu
import dev.supergooey.materialglass.components.GlassFabMenuDefaults
import dev.supergooey.materialglass.components.GlassFabMenuItem
import dev.supergooey.materialglass.components.GlassFabSize
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.glassSampleReach
import org.telegram.messenger.AndroidUtilities
import org.telegram.ui.ActionBar.Theme

/**
 * Full-screen overlay hosting a real Compose `:materialglass` [GlassFabMenu] (blobbing morphing FAB
 * + staggered menu pills) for `DialogsActivity` when MaterialGlass (Compose) is enabled on API 34+.
 *
 * Renders with `drawBackdropToScreen = false` so areas outside the glass FAB/menu pills stay
 * 100% transparent with zero opaque rectangular box. When collapsed, touch handling stays strictly
 * clipped to the `dp(72)` FAB corner so chat list scrolling and left-edge swipe-back are unobstructed.
 */
object MaterialGlassFabHost {

    data class ActionEntry(
        val key: String,
        val label: String,
    )

    class Controller internal constructor(
        val view: View,
        private val composeView: View,
        private val actions: MutableState<List<ActionEntry>>,
        private val expanded: MutableState<Boolean>,
        private val bottomOffsetPx: MutableIntState,
        private val isLeft: MutableState<Boolean>,
        private val sizeDp: MutableIntState,
        private val useMenu: MutableState<Boolean>,
        private val backdropRoot: MutableState<View?>,
        private val backdropTick: MutableIntState,
    ) {
        private var lastSoftTickMs = 0L

        fun updateBackdropRoot(root: View?) {
            if (backdropRoot.value !== root) {
                backdropRoot.value = root
                invalidateBackdropSoft()
            }
        }

        fun updateActions(list: List<ActionEntry>) {
            val trimmed = list.take(6)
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
            if (isLeft.value != left) {
                isLeft.value = left
            }
            val safeSize = fabSizeDp.coerceIn(48, 96)
            if (sizeDp.intValue != safeSize) {
                sizeDp.intValue = safeSize
            }
            if (useMenu.value != menuEnabled) {
                useMenu.value = menuEnabled
                if (!menuEnabled) {
                    expanded.value = false
                }
            }
        }

        fun isExpanded(): Boolean = expanded.value

        fun setExpanded(open: Boolean) {
            expanded.value = open
        }

        fun invalidateBackdrop() {
            backdropTick.intValue = if (backdropTick.intValue == Int.MAX_VALUE) 0 else backdropTick.intValue + 1
            composeView.invalidate()
            view.invalidate()
        }

        fun invalidateBackdropSoft() {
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

    @JvmStatic
    fun create(
        parent: ViewGroup,
        backdropRoot: View?,
        onAction: ActionListener,
        onSimpleClick: SimpleCallback,
        useMenu: Boolean,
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
        val isLeftState = mutableStateOf(false)
        val sizeDpState = mutableIntStateOf(56)
        val useMenuState = mutableStateOf(useMenu)
        val backdropRootState = mutableStateOf(backdropRoot)
        val backdropTick = mutableIntStateOf(0)
        val locView = IntArray(2)
        val locRoot = IntArray(2)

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
                    val fabSide = AndroidUtilities.dp(if (sizeDpState.intValue >= 72) 80f else 56f)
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

        val composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val leftAligned = isLeftState.value
                    val fabSize = if (sizeDpState.intValue >= 72) GlassFabSize.Medium else GlassFabSize.Baseline
                    val menuEnabled = useMenuState.value
                    val appearance = remember(version, fabSize) {
                        currentGlassAppearance(fabSize.containerSize)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha(GlassFabMenuDefaults.TintAlpha)
                    }
                    val density = LocalDensity.current
                    val fabClipPx = with(density) {
                        val capPadPx = glassSampleReach(appearance, 0f, appearance.blurRadius.toPx())
                        (fabSize.containerSize.toPx() + 24.dp.toPx() + capPadPx)
                            .coerceAtLeast(104.dp.toPx())
                    }
                    val items = actionsState.value
                    val open = expandedState.value
                    val scrimInteraction = remember { MutableInteractionSource() }
                    val scrimAlpha by animateFloatAsState(
                        targetValue = if (open) 0.24f else 0f,
                        animationSpec = tween(durationMillis = 220),
                        label = "fab_scrim_alpha",
                    )

                    Box(modifier = Modifier.fillMaxSize()) {
                        // Scrim lives outside GlassScope so it renders visibly when drawBackdropToScreen = false.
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
                                                onClick = { expandedState.value = false },
                                            )
                                        } else {
                                            Modifier
                                        },
                                    ),
                            )
                        }
                        GlassScope(
                            modifier = Modifier.fillMaxSize(),
                            appearance = appearance,
                            drawBackdropToScreen = false,
                        ) {
                            Spacer(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .drawBehind {
                                        val tick = backdropTick.intValue
                                        if (tick < 0) return@drawBehind
                                        val bottomPx = bottomOffsetState.intValue
                                        val root = backdropRootState.value
                                        val nc = drawContext.canvas.nativeCanvas
                                        val capLeft = if (open || leftAligned) 0f else (size.width - fabClipPx).coerceAtLeast(0f)
                                        val capRight = if (open || !leftAligned) size.width else fabClipPx.coerceAtMost(size.width)
                                        val capBottom = if (open) size.height else (size.height - bottomPx).coerceAtLeast(0f)
                                        val capTop = if (open) 0f else (capBottom - fabClipPx).coerceAtLeast(0f)
                                        val capW = (capRight - capLeft).coerceAtLeast(0f)
                                        val capH = (capBottom - capTop).coerceAtLeast(0f)
                                        if (capW <= 0f || capH <= 0f) return@drawBehind
                                        val fallbackBg = Theme.getColor(Theme.key_windowBackgroundWhite)
                                        drawRect(
                                            color = Color(fallbackBg),
                                            topLeft = Offset(capLeft, capTop),
                                            size = Size(capW, capH),
                                        )
                                        if (root != null
                                            && !GlassCaptureGuard.isCapturing
                                            && nc.isHardwareAccelerated
                                            && root !== this@apply
                                            && root.visibility == View.VISIBLE
                                            && root.isAttachedToWindow
                                            && this@apply.isAttachedToWindow
                                            && this@apply.rootView.isAttachedToWindow
                                            && root.width > 0
                                            && root.height > 0
                                            && !root.hasWindowBoundContent()
                                        ) {
                                            this@apply.getLocationInWindow(locView)
                                            root.getLocationInWindow(locRoot)
                                            val dx = (locRoot[0] - locView[0]).toFloat()
                                            val dy = (locRoot[1] - locView[1]).toFloat()
                                            GlassCaptureGuard.enter()
                                            val saveCount = nc.save()
                                            try {
                                                nc.clipRect(capLeft, capTop, capLeft + capW, capTop + capH)
                                                nc.translate(dx, dy)
                                                root.draw(nc)
                                            } finally {
                                                nc.restoreToCount(saveCount)
                                                GlassCaptureGuard.exit()
                                            }
                                        }
                                    },
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .offset { IntOffset(0, -bottomOffsetState.intValue) }
                                    .padding(
                                        start = if (leftAligned) 20.dp else 0.dp,
                                        end = if (leftAligned) 0.dp else 20.dp,
                                        bottom = 14.dp,
                                    ),
                                contentAlignment = if (leftAligned) Alignment.BottomStart else Alignment.BottomEnd,
                            ) {
                                GlassFabMenu(
                                    expanded = open,
                                    onExpandedChange = { next ->
                                        if (!menuEnabled || items.isEmpty()) {
                                            onSimpleClick.run()
                                        } else {
                                            expandedState.value = next
                                        }
                                    },
                                    colors = GlassFabMenuDefaults.primaryColors(),
                                    fabSize = fabSize,
                                    appearance = appearance,
                                    tintAlpha = tintAlpha,
                                    alignStart = leftAligned,
                                ) {
                                    items.forEach { entry ->
                                        GlassFabMenuItem(
                                            onClick = {
                                                expandedState.value = false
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
                                                Icon(
                                                    imageVector = iconForKey(entry.key),
                                                    contentDescription = entry.label,
                                                )
                                            },
                                        )
                                    }
                                }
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
        return Controller(container, composeView, actionsState, expandedState, bottomOffsetState, isLeftState, sizeDpState, useMenuState, backdropRootState, backdropTick)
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

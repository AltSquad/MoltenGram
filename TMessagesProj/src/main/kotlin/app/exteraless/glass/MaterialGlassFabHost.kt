package app.exteraless.glass

import android.os.Build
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
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.components.GlassFabMenu
import dev.supergooey.materialglass.components.GlassFabMenuDefaults
import dev.supergooey.materialglass.components.GlassFabMenuItem
import dev.supergooey.materialglass.components.GlassFabSize
import dev.supergooey.materialglass.glass.GlassScope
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
        private val bottomOffsetPx: MutableState<Int>,
        private val backdropTick: MutableIntState,
    ) {
        fun updateActions(list: List<ActionEntry>) {
            actions.value = list.take(6)
        }

        fun updateBottomOffset(px: Int) {
            bottomOffsetPx.value = px.coerceAtLeast(0)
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
        val actionsState = mutableStateOf<List<ActionEntry>>(emptyList())
        val expandedState = mutableStateOf(false)
        val bottomOffsetState = mutableStateOf(0)
        val backdropTick = mutableIntStateOf(0)
        val locView = IntArray(2)
        val locRoot = IntArray(2)
        val guard = BooleanArray(1)

        val container = object : FrameLayout(parent.context) {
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
                    if (ev.x < AndroidUtilities.dp(40f)) {
                        trackingFabTouch = false
                        return false
                    }
                    val fabBox = AndroidUtilities.dp(72f)
                    val fabBottom = height - bottomOffsetState.value - AndroidUtilities.dp(8f)
                    val fabTop = fabBottom - fabBox
                    val fabRight = width - AndroidUtilities.dp(8f)
                    val fabLeft = fabRight - fabBox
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
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val appearance = remember(version) {
                        currentGlassAppearance(GlassFabSize.Baseline.containerSize)
                    }
                    val tintAlpha = remember(version) {
                        val cfgAlpha = currentGlassTintAlpha()
                        (0.58f + (cfgAlpha - 0.14f) * (0.20f / 0.64f))
                            .coerceIn(0.58f, GlassFabMenuDefaults.TintAlpha.coerceAtLeast(0.78f))
                    }
                    val density = LocalDensity.current
                    val bottomPx = bottomOffsetState.value
                    val bottomDp = with(density) { bottomPx.toDp() }
                    val fabClipPx = with(density) { 104.dp.toPx() }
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
                                        val root = backdropRoot
                                        val nc = drawContext.canvas.nativeCanvas
                                        val capLeft = if (open) 0f else (size.width - fabClipPx).coerceAtLeast(0f)
                                        val capBottom = if (open) size.height else (size.height - bottomPx).coerceAtLeast(0f)
                                        val capTop = if (open) 0f else (capBottom - fabClipPx).coerceAtLeast(0f)
                                        val capW = (size.width - capLeft).coerceAtLeast(0f)
                                        val capH = (capBottom - capTop).coerceAtLeast(0f)
                                        if (capW <= 0f || capH <= 0f) return@drawBehind
                                        val fallbackBg = Theme.getColor(Theme.key_windowBackgroundWhite)
                                        drawRect(
                                            color = Color(fallbackBg),
                                            topLeft = Offset(capLeft, capTop),
                                            size = Size(capW, capH),
                                        )
                                        if (root != null
                                            && !guard[0]
                                            && nc.isHardwareAccelerated
                                            && root !== this@apply
                                            && root.visibility == View.VISIBLE
                                            && root.isAttachedToWindow
                                            && this@apply.isAttachedToWindow
                                            && root.width > 0
                                            && root.height > 0
                                        ) {
                                            this@apply.getLocationInWindow(locView)
                                            root.getLocationInWindow(locRoot)
                                            val dx = (locRoot[0] - locView[0]).toFloat()
                                            val dy = (locRoot[1] - locView[1]).toFloat()
                                            guard[0] = true
                                            nc.save()
                                            try {
                                                nc.clipRect(capLeft, capTop, capLeft + capW, capTop + capH)
                                                nc.translate(dx, dy)
                                                root.draw(nc)
                                            } finally {
                                                nc.restore()
                                                guard[0] = false
                                            }
                                        }
                                    },
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(end = 16.dp, bottom = bottomDp + 16.dp),
                                contentAlignment = Alignment.BottomEnd,
                            ) {
                                GlassFabMenu(
                                    expanded = open,
                                    onExpandedChange = { next ->
                                        if (!useMenu || items.isEmpty()) {
                                            onSimpleClick.run()
                                        } else {
                                            expandedState.value = next
                                        }
                                    },
                                    colors = GlassFabMenuDefaults.primaryColors(),
                                    fabSize = GlassFabSize.Baseline,
                                    appearance = appearance,
                                    tintAlpha = tintAlpha,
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
        return Controller(container, composeView, actionsState, expandedState, bottomOffsetState, backdropTick)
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

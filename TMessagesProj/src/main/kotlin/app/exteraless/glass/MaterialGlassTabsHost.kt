package app.exteraless.glass

import android.os.Build
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.components.GlassBadge
import dev.supergooey.materialglass.components.GlassFloatingToolbarDefaults
import dev.supergooey.materialglass.components.GlassHorizontalFloatingToolbar
import dev.supergooey.materialglass.components.GlassToolbarItem
import dev.supergooey.materialglass.glass.GlassScope
import org.telegram.ui.ActionBar.Theme

/**
 * Live Compose `:materialglass` floating toolbar hosted inside `MainTabsActivity`'s bottom bar
 * wrapper when MaterialGlass (Compose) is enabled on Android 14+.
 *
 * Captures the live strip of `viewPager` directly into [GlassScope]'s content layer so refraction,
 * dispersion, and blur work whether legacy Liquid Glass is enabled or disabled and without nesting
 * `GlassSourceRenderNode` RenderEffects inside Compose's `GraphicsLayer`.
 */
object MaterialGlassTabsHost {

    data class TabEntry(
        val index: Int,
        val position: Int,
        val label: String,
        val badgeCount: Int,
    )

    class Controller internal constructor(
        val view: ComposeView,
        private val tabs: MutableState<List<TabEntry>>,
        private val selectedPosition: MutableIntState,
        private val extraBottomInsetPx: MutableIntState,
    ) {
        fun updateTabs(list: List<TabEntry>) {
            tabs.value = list
        }

        fun updateSelected(position: Int) {
            selectedPosition.intValue = position
        }

        fun updateBottomInset(extraPx: Int) {
            extraBottomInsetPx.intValue = extraPx.coerceAtLeast(0)
        }

        fun invalidateBackdrop() {
            view.invalidate()
        }
    }

    fun interface TabClickListener {
        fun onClick(index: Int, position: Int)
    }

    @JvmStatic
    fun create(
        parent: ViewGroup,
        backdropRoot: View,
        onTabClick: TabClickListener,
    ): Controller? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return null
        }
        val tabsState = mutableStateOf<List<TabEntry>>(emptyList())
        val selectedState = mutableIntStateOf(0)
        val extraInsetState = mutableIntStateOf(0)
        val locView = IntArray(2)
        val locRoot = IntArray(2)
        var drawingBackdrop = false

        val composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val appearance = remember(version) {
                        currentGlassAppearance(GlassFloatingToolbarDefaults.PillHeight)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha()
                    }
                    val dark = remember(version) { Theme.isCurrentThemeDark() }
                    val scheme = MaterialTheme.colorScheme
                    val extraBottomDp = with(LocalDensity.current) {
                        extraInsetState.intValue.toDp()
                    }
                    val pillColor = remember(version, dark, scheme) {
                        currentGlassSurfaceTint(dark, scheme)
                    }
                    val toolbarColors = GlassFloatingToolbarDefaults.colors(
                        toolbarContainerColor = pillColor,
                        toolbarContentColor = scheme.onSurface,
                        fabContainerColor = scheme.primary,
                        fabContentColor = scheme.onPrimary,
                    )
                    GlassScope(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(GlassFloatingToolbarDefaults.ContainerHeight + extraBottomDp),
                        appearance = appearance,
                    ) {
                        Spacer(
                            modifier = Modifier
                                .fillMaxSize()
                                .drawBehind {
                                    drawRect(Color(Theme.getColor(Theme.key_windowBackgroundWhite)))
                                    val nc = drawContext.canvas.nativeCanvas
                                    if (!drawingBackdrop
                                        && nc.isHardwareAccelerated
                                        && backdropRoot.visibility == View.VISIBLE
                                        && backdropRoot.width > 0
                                        && backdropRoot.height > 0
                                    ) {
                                        this@apply.getLocationInWindow(locView)
                                        backdropRoot.getLocationInWindow(locRoot)
                                        val dx = (locRoot[0] - locView[0]).toFloat()
                                        val dy = (locRoot[1] - locView[1]).toFloat()
                                        drawingBackdrop = true
                                        nc.save()
                                        try {
                                            nc.clipRect(0f, 0f, size.width, size.height)
                                            nc.translate(dx, dy)
                                            backdropRoot.draw(nc)
                                        } finally {
                                            nc.restore()
                                            drawingBackdrop = false
                                        }
                                    }
                                },
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = extraBottomDp),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            val entries = tabsState.value
                            if (entries.isNotEmpty()) {
                                GlassHorizontalFloatingToolbar(
                                    showFab = false,
                                    onFabClick = {},
                                    colors = toolbarColors,
                                    appearance = appearance,
                                    tintAlpha = tintAlpha,
                                ) {
                                    val activePos = selectedState.intValue
                                    entries.forEach { entry ->
                                        GlassToolbarItem(
                                            selected = entry.position == activePos,
                                            onClick = { onTabClick.onClick(entry.index, entry.position) },
                                        ) {
                                            ToolbarIcon(entry)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return Controller(composeView, tabsState, selectedState, extraInsetState)
    }

    @Composable
    private fun GlassScope.ToolbarIcon(entry: TabEntry) {
        val icon = iconForIndex(entry.index)
        if (entry.badgeCount > 0) {
            BadgedBox(badge = { GlassBadge(count = entry.badgeCount) }) {
                Icon(icon, contentDescription = entry.label)
            }
        } else {
            Icon(icon, contentDescription = entry.label)
        }
    }

    private fun iconForIndex(index: Int): ImageVector = when (index) {
        0 -> Icons.Filled.ChatBubble
        1 -> Icons.Filled.Newspaper
        2 -> Icons.Filled.People
        3 -> Icons.Filled.Settings
        4 -> Icons.Filled.Call
        5 -> Icons.Filled.Person
        6 -> Icons.Filled.RssFeed
        else -> Icons.Filled.ChatBubble
    }
}

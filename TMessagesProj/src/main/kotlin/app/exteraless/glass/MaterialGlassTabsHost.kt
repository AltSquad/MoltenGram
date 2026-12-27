package app.exteraless.glass

import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.components.GlassBadge
import dev.supergooey.materialglass.components.GlassBadgeDefaults
import dev.supergooey.materialglass.components.GlassFloatingToolbarDefaults
import dev.supergooey.materialglass.components.GlassHorizontalFloatingToolbar
import dev.supergooey.materialglass.components.GlassToolbarItem
import dev.supergooey.materialglass.glass.GlassAppearance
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
        val view: View,
        private val composeView: ComposeView,
        private val tabs: MutableState<List<TabEntry>>,
        private val selectedPosition: MutableIntState,
        private val extraBottomInsetPx: MutableIntState,
        private val themeVersion: MutableIntState,
        private val backdropTick: MutableIntState,
    ) {
        private var lastSoftTickMs = 0L

        fun updateTabs(list: List<TabEntry>) {
            if (tabs.value != list) {
                tabs.value = list
            }
        }

        fun updateSelected(position: Int) {
            if (selectedPosition.intValue != position) {
                selectedPosition.intValue = position
            }
        }

        fun updateBottomInset(extraPx: Int) {
            val clamped = extraPx.coerceAtLeast(0)
            if (extraBottomInsetPx.intValue != clamped) {
                extraBottomInsetPx.intValue = clamped
            }
        }

        fun refreshTheme() {
            themeVersion.intValue++
            invalidateBackdrop()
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
        if (!ensureComposeOwners(parent)) {
            return null
        }
        val tabsState = mutableStateOf<List<TabEntry>>(emptyList())
        val selectedState = mutableIntStateOf(0)
        val extraInsetState = mutableIntStateOf(0)
        val themeVersionState = mutableIntStateOf(0)
        val backdropTickState = mutableIntStateOf(0)

        val wrapper = GlassGuardFrameLayout(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            isClickable = false
            isFocusable = false
        }
        val composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            isClickable = false
            isFocusable = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val version = rememberGlassConfigVersion() + themeVersionState.intValue
                MoltenMaterialGlassTheme(version = version) {
                    val appearance = remember(version) {
                        currentGlassAppearance(GlassFloatingToolbarDefaults.PillHeight)
                    }
                    val badgeAppearance = remember(version) {
                        currentGlassAppearance(18.dp, isSwitch = true)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha(GlassFloatingToolbarDefaults.TintAlpha)
                    }
                    val dark = Theme.isCurrentThemeDark()
                    val scheme = MaterialTheme.colorScheme
                    val extraBottomDp = with(LocalDensity.current) {
                        extraInsetState.intValue.toDp()
                    }
                    val pillColor = remember(version, dark, scheme) {
                        currentGlassSurfaceTint(dark, scheme)
                    }
                    val unselectedContentColor = remember(version, scheme, pillColor) {
                        currentGlassSurfaceContentColor(scheme, pillColor)
                    }
                    val selectedPillColor = scheme.primary
                    val selectedIconColor = scheme.onPrimary
                    val toolbarColors = GlassFloatingToolbarDefaults.colors(
                        toolbarContainerColor = pillColor,
                        toolbarContentColor = unselectedContentColor,
                        fabContainerColor = scheme.primary,
                        fabContentColor = scheme.onPrimary,
                    )
                    GlassScope(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(GlassFloatingToolbarDefaults.ContainerHeight + extraBottomDp),
                        appearance = appearance,
                        drawBackdropToScreen = false,
                    ) {
                        GlassCapturedBackdrop(
                            hostView = this@apply,
                            backdropRoot = backdropRoot,
                            modifier = Modifier.drawBehind {
                                @Suppress("UNUSED_EXPRESSION")
                                backdropTickState.intValue
                            },
                            fallbackColorProvider = { Theme.getColor(Theme.key_windowBackgroundWhite) },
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
                                            selectedContainerColor = selectedPillColor,
                                            selectedContentColor = selectedIconColor,
                                            contentColor = unselectedContentColor,
                                        ) {
                                            ToolbarIcon(entry, badgeAppearance)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        wrapper.addView(
            composeView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )
        return Controller(wrapper, composeView, tabsState, selectedState, extraInsetState, themeVersionState, backdropTickState)
    }

    @Composable
    private fun GlassScope.ToolbarIcon(entry: TabEntry, badgeAppearance: GlassAppearance) {
        val icon = iconForIndex(entry.index)
        val scheme = MaterialTheme.colorScheme
        if (entry.badgeCount > 0) {
            BadgedBox(
                badge = {
                    GlassBadge(
                        count = entry.badgeCount,
                        modifier = Modifier.offset(x = 2.dp, y = (-2).dp),
                        colors = GlassBadgeDefaults.colors(
                            containerColor = scheme.primary,
                            contentColor = scheme.onPrimary,
                        ),
                        appearance = badgeAppearance,
                        tintAlpha = 0.96f,
                    )
                },
            ) {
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

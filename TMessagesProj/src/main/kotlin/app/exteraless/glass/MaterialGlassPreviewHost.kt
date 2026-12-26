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
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.components.GlassFloatingToolbarDefaults
import dev.supergooey.materialglass.components.GlassHorizontalFloatingToolbar
import dev.supergooey.materialglass.components.GlassToolbarItem
import dev.supergooey.materialglass.glass.GlassScope
import org.telegram.ui.ActionBar.Theme
import org.telegram.utils.glass.source.GlassSourceRenderNode

/**
 * Live Compose `:materialglass` floating toolbar inside `SolegramGlassPreview` when
 * MaterialGlass (Compose) is enabled, letting the Clear <-> Tinted slider show exact
 * real-time optical refraction over scrolling colorful chat rows.
 */
object MaterialGlassPreviewHost {

    @JvmStatic
    fun create(
        parent: ViewGroup,
        backdropRoot: View,
        backdropSource: MaterialGlassTabsHost.BackdropProvider,
    ): ComposeView? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return null
        }
        val locView = IntArray(2)
        val locRoot = IntArray(2)
        return ComposeView(parent.context).apply {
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
                    val pillColor = remember(version, dark, scheme) {
                        currentGlassSurfaceTint(dark, scheme)
                    }
                    val toolbarColors = GlassFloatingToolbarDefaults.colors(
                        toolbarContainerColor = pillColor,
                        toolbarContentColor = scheme.onSurface,
                        fabContainerColor = scheme.primary,
                        fabContentColor = scheme.onPrimary,
                    )
                    var active by remember { mutableIntStateOf(0) }
                    GlassScope(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(78.dp),
                        appearance = appearance,
                    ) {
                        Spacer(
                            modifier = Modifier
                                .fillMaxSize()
                                .drawBehind {
                                    val src = backdropSource.get()
                                    val nc = drawContext.canvas.nativeCanvas
                                    if (src != null && nc.isHardwareAccelerated && !src.inRecording()) {
                                        this@apply.getLocationInWindow(locView)
                                        backdropRoot.getLocationInWindow(locRoot)
                                        val dx = (locRoot[0] - locView[0]).toFloat()
                                        val dy = (locRoot[1] - locView[1]).toFloat()
                                        nc.save()
                                        nc.translate(dx, dy)
                                        src.draw(nc, -dx, -dy, -dx + size.width, -dy + size.height)
                                        nc.restore()
                                    } else {
                                        drawRect(Color(Theme.getColor(Theme.key_windowBackgroundWhite)))
                                    }
                                },
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = 8.dp),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            val items = remember {
                                listOf(
                                    Icons.Filled.ChatBubble to "Chats",
                                    Icons.Filled.People to "Contacts",
                                    Icons.Filled.Settings to "Settings",
                                    Icons.Filled.Person to "Profile",
                                )
                            }
                            GlassHorizontalFloatingToolbar(
                                showFab = false,
                                onFabClick = {},
                                colors = toolbarColors,
                                appearance = appearance,
                                tintAlpha = tintAlpha,
                            ) {
                                items.forEachIndexed { index, (icon, label) ->
                                    GlassToolbarItem(
                                        selected = index == active,
                                        onClick = { active = index },
                                    ) {
                                        Icon(icon, contentDescription = label)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

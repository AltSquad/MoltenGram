package app.exteraless.glass

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import app.exteraless.appearance.AppearanceConfig
import com.google.android.material.color.utilities.Hct
import dev.supergooey.materialglass.components.GlassAssistChip
import dev.supergooey.materialglass.components.GlassBadge
import dev.supergooey.materialglass.components.GlassButton
import dev.supergooey.materialglass.components.GlassButtonDefaults
import dev.supergooey.materialglass.components.GlassButtonGroup
import dev.supergooey.materialglass.components.GlassButtonSize
import dev.supergooey.materialglass.components.GlassCheckbox
import dev.supergooey.materialglass.components.GlassFabMenu
import dev.supergooey.materialglass.components.GlassFabMenuItem
import dev.supergooey.materialglass.components.GlassFabSize
import dev.supergooey.materialglass.components.GlassFilterChip
import dev.supergooey.materialglass.components.GlassFloatingToolbarDefaults
import dev.supergooey.materialglass.components.GlassHorizontalFloatingToolbar
import dev.supergooey.materialglass.components.GlassIconButton
import dev.supergooey.materialglass.components.GlassInputChip
import dev.supergooey.materialglass.components.GlassMediaControls
import dev.supergooey.materialglass.components.GlassMediaControlsDefaults
import dev.supergooey.materialglass.components.GlassMenu
import dev.supergooey.materialglass.components.GlassMenuItem
import dev.supergooey.materialglass.components.GlassRadioButton
import dev.supergooey.materialglass.components.GlassRadioGroup
import dev.supergooey.materialglass.components.GlassRangeSlider
import dev.supergooey.materialglass.components.GlassSearchBar
import dev.supergooey.materialglass.components.GlassSegmentedControl
import dev.supergooey.materialglass.components.GlassSlider
import dev.supergooey.materialglass.components.GlassSnackbar
import dev.supergooey.materialglass.components.GlassSplitButton
import dev.supergooey.materialglass.components.GlassSplitButtonDefaults
import dev.supergooey.materialglass.components.GlassStepper
import dev.supergooey.materialglass.components.GlassSwitch
import dev.supergooey.materialglass.components.GlassToolbarItem
import dev.supergooey.materialglass.glass.GlassScope
import org.telegram.ui.ActionBar.Theme

/**
 * Isolated Jetpack Compose showcase hosting the real vendored `:materialglass` components
 * (from dev-limucc/MaterialGlass, MIT License) without modifying existing Telegram Views or settings.
 */
class MaterialGlassShowcaseActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            finish()
            return
        }
        enableEdgeToEdge()
        val initialDark = Theme.isCurrentThemeDark()
        val accent = Theme.getColor(Theme.key_featuredStickers_addButton)
        val initialSeed = if (accent != 0) Color(accent or 0xFF000000.toInt()) else Color(0xFF4CAF50)
        setContent {
            MaterialGlassShowcaseScreen(
                initialDark = initialDark,
                initialSeed = initialSeed,
                onBack = { finish() },
            )
        }
    }
}

private val ShowcaseSeeds: List<Color?> = listOf(
    null, // wallpaper dynamic colors
    Color(0xFF3F6FD8),
    Color(0xFF009688),
    Color(0xFF4CAF50),
    Color(0xFFFFC107),
    Color(0xFFFF7043),
    Color(0xFFE91E63),
    Color(0xFF7E57C2),
)

private val LineupTabs = listOf("Pieces", "Controls")
private val GroupLabels = listOf("Day", "Week", "Month")

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MaterialGlassShowcaseScreen(
    initialDark: Boolean,
    initialSeed: Color,
    onBack: () -> Unit,
) {
    var dark by remember { mutableStateOf(initialDark) }
    var seedIndex by remember { mutableIntStateOf(-1) }
    val seedColor: Color? = if (seedIndex < 0) initialSeed else ShowcaseSeeds[seedIndex % ShowcaseSeeds.size]
    val nextSeed = {
        seedIndex = if (seedIndex < 0) 0 else (seedIndex + 1) % ShowcaseSeeds.size
    }

    val context = LocalContext.current
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? ComponentActivity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }

    val colorScheme = remember(seedColor, dark, context) {
        if (seedColor == null) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            buildColorSchemeFromSeed(seedColor, dark)
        }
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            ShowcaseContent(
                dark = dark,
                onToggleDark = { dark = !dark },
                onNextSeed = nextSeed,
                onBack = onBack,
            )
        }
    }
}

private fun buildColorSchemeFromSeed(seed: Color, dark: Boolean): ColorScheme {
    val s = AppearanceConfig.createDynamicScheme(
        AppearanceConfig.MONET_PALETTE_EXPRESSIVE,
        Hct.fromInt(seed.toArgb() or 0xFF000000.toInt()),
        dark,
        0.0,
    )
    return if (dark) {
        darkColorScheme(
            primary = Color(s.getPrimary()),
            onPrimary = Color(s.getOnPrimary()),
            primaryContainer = Color(s.getPrimaryContainer()),
            onPrimaryContainer = Color(s.getOnPrimaryContainer()),
            secondary = Color(s.getSecondary()),
            onSecondary = Color(s.getOnSecondary()),
            secondaryContainer = Color(s.getSecondaryContainer()),
            onSecondaryContainer = Color(s.getOnSecondaryContainer()),
            tertiary = Color(s.getTertiary()),
            onTertiary = Color(s.getOnTertiary()),
            tertiaryContainer = Color(s.getTertiaryContainer()),
            onTertiaryContainer = Color(s.getOnTertiaryContainer()),
            surface = Color(s.getSurface()),
            onSurface = Color(s.getOnSurface()),
            onSurfaceVariant = Color(s.getOnSurfaceVariant()),
            surfaceContainerLowest = Color(s.getSurfaceContainerLowest()),
            surfaceContainerLow = Color(s.getSurfaceContainerLow()),
            surfaceContainer = Color(s.getSurfaceContainer()),
            surfaceContainerHigh = Color(s.getSurfaceContainerHigh()),
            surfaceContainerHighest = Color(s.getSurfaceContainerHighest()),
            outline = Color(s.getOutline()),
            outlineVariant = Color(s.getOutlineVariant()),
        )
    } else {
        lightColorScheme(
            primary = Color(s.getPrimary()),
            onPrimary = Color(s.getOnPrimary()),
            primaryContainer = Color(s.getPrimaryContainer()),
            onPrimaryContainer = Color(s.getOnPrimaryContainer()),
            secondary = Color(s.getSecondary()),
            onSecondary = Color(s.getOnSecondary()),
            secondaryContainer = Color(s.getSecondaryContainer()),
            onSecondaryContainer = Color(s.getOnSecondaryContainer()),
            tertiary = Color(s.getTertiary()),
            onTertiary = Color(s.getOnTertiary()),
            tertiaryContainer = Color(s.getTertiaryContainer()),
            onTertiaryContainer = Color(s.getOnTertiaryContainer()),
            surface = Color(s.getSurface()),
            onSurface = Color(s.getOnSurface()),
            onSurfaceVariant = Color(s.getOnSurfaceVariant()),
            surfaceContainerLowest = Color(s.getSurfaceContainerLowest()),
            surfaceContainerLow = Color(s.getSurfaceContainerLow()),
            surfaceContainer = Color(s.getSurfaceContainer()),
            surfaceContainerHigh = Color(s.getSurfaceContainerHigh()),
            surfaceContainerHighest = Color(s.getSurfaceContainerHighest()),
            outline = Color(s.getOutline()),
            outlineVariant = Color(s.getOutlineVariant()),
        )
    }
}

@Composable
private fun ShowcaseContent(
    dark: Boolean,
    onToggleDark: () -> Unit,
    onNextSeed: () -> Unit,
    onBack: () -> Unit,
) {
    var tab by remember { mutableIntStateOf(0) }
    var out by remember { mutableStateOf(false) }
    val navBarHeight = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var contentSize by remember { mutableStateOf(IntSize.Zero) }

    val topGap = 72.dp
    val controlsSpacing = 32.dp
    val bottomGap = 48.dp

    GlassScope(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
                .onSizeChanged { contentSize = it },
        ) {
            ShowcaseDotGrid()

            GlassIconButton(
                onClick = onBack,
                size = GlassButtonSize.Small,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 16.dp, top = statusBarHeight + 8.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }

            GlassSegmentedControl(
                selectedIndex = tab,
                onSelect = { tab = it },
                count = LineupTabs.size,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = statusBarHeight + 8.dp),
            ) { Text(LineupTabs[it]) }

            GlassIconButton(
                onClick = onToggleDark,
                size = GlassButtonSize.Small,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 16.dp, top = statusBarHeight + 8.dp),
            ) {
                Icon(
                    if (dark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                    contentDescription = "Theme",
                )
            }

            if (tab == 1) {
                ShowcaseControlLineup(
                    onNextSeed = onNextSeed,
                    modifier = Modifier.padding(top = statusBarHeight + topGap, bottom = navBarHeight),
                )
                return@Box
            }

            GlassSplitButton(
                onLeadingClick = {},
                checked = out,
                onCheckedChange = { out = it },
                colors = GlassSplitButtonDefaults.primaryColors(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = statusBarHeight + topGap),
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                Text("Send")
            }

            var selected by remember { mutableIntStateOf(0) }
            GlassButtonGroup(
                checked = GroupLabels.indices.map { it == selected },
                onCheckedChange = { index, _ -> selected = index },
                role = Role.RadioButton,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = statusBarHeight + topGap + GlassButtonSize.Medium.height + controlsSpacing),
            ) { index ->
                Text(GroupLabels[index])
            }

            val fabSize = GlassFabSize.Baseline
            val controlsBottom = navBarHeight + bottomGap
            val fabEndMargin = with(LocalDensity.current) {
                ((contentSize.width.toDp() - fabSize.containerSize) / 2).coerceAtLeast(0.dp)
            }

            GlassFabMenu(
                expanded = out,
                fabSize = fabSize,
                onExpandedChange = { out = it },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = fabEndMargin,
                        bottom = controlsBottom + GlassFloatingToolbarDefaults.ContainerHeight +
                            controlsSpacing + GlassMediaControlsDefaults.Height + controlsSpacing,
                    ),
            ) {
                GlassFabMenuItem(
                    onClick = {},
                    icon = { Icon(Icons.Filled.Radio, contentDescription = null) },
                    text = { Text("New station") },
                )
                GlassFabMenuItem(
                    onClick = onNextSeed,
                    icon = { Icon(Icons.Filled.Palette, contentDescription = null) },
                    text = { Text("Theme color") },
                )
                GlassFabMenuItem(
                    onClick = {},
                    icon = { Icon(Icons.Filled.MusicNote, contentDescription = null) },
                    text = { Text("New playlist") },
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = controlsBottom),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(controlsSpacing),
            ) {
                GlassMediaControls(
                    playing = out,
                    onPlayingChange = { out = it },
                    onReplay = {},
                    onForward = {},
                )
                GlassHorizontalFloatingToolbar(
                    showFab = out,
                    onFabClick = {},
                ) {
                    var activeTab by remember { mutableIntStateOf(0) }
                    val items = listOf(
                        Icons.Filled.Home to "Home",
                        Icons.Filled.Person to "Profile",
                        Icons.Filled.Search to "Search",
                        Icons.Filled.ChatBubble to "Chat",
                    )
                    items.forEachIndexed { index, (icon, label) ->
                        GlassToolbarItem(
                            selected = index == activeTab,
                            onClick = {
                                activeTab = index
                                if (index == 0) out = !out
                            },
                        ) {
                            Icon(icon, contentDescription = label)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassScope.ShowcaseControlLineup(
    onNextSeed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var on by remember { mutableStateOf(false) }
    var view by remember { mutableIntStateOf(1) }
    var amount by remember { mutableFloatStateOf(0.4f) }
    var range by remember { mutableStateOf(0.25f..0.7f) }
    var guests by remember { mutableIntStateOf(2) }
    var searching by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val query = rememberTextFieldState()

    Box(modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            GlassSearchBar(
                expanded = searching,
                onExpandedChange = { searching = it },
                state = query,
                openDescription = "Search",
                closeDescription = "Close search",
                placeholder = "Search",
                anchor = Alignment.Start,
            ) { Icon(Icons.Filled.Search, contentDescription = null) }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassButton(onClick = {}, size = GlassButtonSize.Small) { Text("Button") }
                GlassButton(onClick = {}, size = GlassButtonSize.Small, colors = GlassButtonDefaults.accentColors()) {
                    Text("Accent")
                }
                BadgedBox(badge = { GlassBadge(count = guests) }) {
                    GlassIconButton(onClick = {}, size = GlassButtonSize.Small) {
                        Icon(Icons.Filled.Notifications, contentDescription = "Notifications")
                    }
                }
            }

            GlassSegmentedControl(selectedIndex = view, onSelect = { view = it }, count = GroupLabels.size) {
                Text(GroupLabels[it])
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassFilterChip(selected = on, onSelectedChange = { on = it }) { Text("Filter") }
                GlassAssistChip(onClick = {}, leadingIcon = { Icon(Icons.Filled.Event, contentDescription = null) }) {
                    Text("Assist")
                }
                GlassInputChip(selected = false, onClick = {}, onRemove = {}, removeDescription = "Remove") {
                    Text("Input")
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(32.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassRadioGroup(selectedIndex = view, onSelect = { view = it }, count = GroupLabels.size) {
                    Text(GroupLabels[it])
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    GlassSwitch(checked = on, onCheckedChange = { on = it })
                    GlassCheckbox(checked = on, onCheckedChange = { on = it })
                    GlassRadioButton(selected = on, onClick = { on = true })
                }
            }

            GlassSlider(value = amount, onValueChange = { amount = it })
            GlassRangeSlider(
                value = range,
                onValueChange = { range = it },
                steps = 9,
                startDescription = "From",
                endDescription = "To",
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassStepper(
                    value = guests,
                    onValueChange = { guests = it },
                    decreaseDescription = "Fewer",
                    increaseDescription = "More",
                    range = 0..120,
                )
                GlassMenu(
                    expanded = menu,
                    onExpandedChange = { menu = it },
                    items = listOf(
                        GlassMenuItem(if (on) "Turn off" else "Turn on", { on = !on }),
                        GlassMenuItem("Next color", onNextSeed),
                        GlassMenuItem("Not now", {}, enabled = false),
                    ),
                    contentDescription = "More",
                ) { Icon(Icons.Filled.MoreVert, contentDescription = null) }
            }
        }

        GlassSnackbar(
            visible = on,
            message = "It's on",
            onDismiss = { on = false },
            actionLabel = "Undo",
            onAction = { on = false },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
        )
    }
}

@Composable
private fun ShowcaseDotGrid(
    modifier: Modifier = Modifier,
    background: Color = MaterialTheme.colorScheme.surface,
    dotColor: Color = MaterialTheme.colorScheme.primary,
    spacing: Dp = 24.dp,
    dotRadius: Dp = 2.dp,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(background)
                val step = spacing.toPx()
                val radius = dotRadius.toPx()
                val startX = (size.width / 2f) % step
                val startY = (size.height / 2f) % step
                var y = startY
                while (y < size.height) {
                    var x = startX
                    while (x < size.width) {
                        drawCircle(dotColor, radius, Offset(x, y))
                        x += step
                    }
                    y += step
                }
            },
    )
}

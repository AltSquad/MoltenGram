package app.exteraless.glass

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Mood
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import dev.supergooey.materialglass.components.GlassChipDefaults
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
import dev.supergooey.materialglass.components.GlassMenuDefaults
import dev.supergooey.materialglass.components.GlassMenuItem
import dev.supergooey.materialglass.components.GlassRadioButton
import dev.supergooey.materialglass.components.GlassRadioGroup
import dev.supergooey.materialglass.components.GlassRangeSlider
import dev.supergooey.materialglass.components.GlassSearchBar
import dev.supergooey.materialglass.components.GlassSearchBarDefaults
import dev.supergooey.materialglass.components.GlassSegmentedControl
import dev.supergooey.materialglass.components.GlassSlider
import dev.supergooey.materialglass.components.GlassSnackbar
import dev.supergooey.materialglass.components.GlassSplitButton
import dev.supergooey.materialglass.components.GlassSplitButtonDefaults
import dev.supergooey.materialglass.components.GlassStepper
import dev.supergooey.materialglass.components.GlassSwitch
import dev.supergooey.materialglass.components.GlassToolbarItem
import dev.supergooey.materialglass.glass.GlassCorners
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

private val LineupTabs = listOf("Pieces", "Controls", "MoltenGram")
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

            if (tab == 2) {
                ShowcaseMoltenGramLineup(
                    dark = dark,
                    onNextSeed = onNextSeed,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = statusBarHeight + topGap, bottom = navBarHeight),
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
private fun ShowcaseMoltenGramLineup(
    dark: Boolean,
    onNextSeed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val version = rememberGlassConfigVersion()
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()

    val surfaceAppearance = remember(version) { currentGlassAppearance(56.dp) }
    val buttonAppearance = remember(version) { currentGlassAppearance(40.dp) }
    val chipAppearance = remember(version) { currentGlassAppearance(32.dp) }
    val mediaAppearance = remember(version) { currentGlassAppearance(GlassMediaControlsDefaults.Height) }
    val toolbarAppearance = remember(version) { currentGlassAppearance(GlassFloatingToolbarDefaults.PillHeight) }
    val tintAlpha = remember(version) { currentGlassTintAlpha(0.75f) }
    val surfaceTintAlpha = remember(version) { currentGlassTintAlpha(0.80f) }
    val neutralTint = currentGlassNeutralSurfaceTint(dark, scheme).copy(alpha = surfaceTintAlpha)
    val accentTint = currentGlassSurfaceTint(dark, scheme).copy(alpha = tintAlpha)

    var searching by remember { mutableStateOf(false) }
    val query = rememberTextFieldState()
    var selectedFolder by remember { mutableIntStateOf(0) }
    var miniPlaying by remember { mutableStateOf(true) }
    var playerPlaying by remember { mutableStateOf(false) }
    var seekPos by remember { mutableFloatStateOf(0.38f) }
    var playerLiked by remember { mutableStateOf(true) }
    var lyricsOn by remember { mutableStateOf(false) }
    var queueOn by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var activeNavTab by remember { mutableIntStateOf(0) }
    var fabExpanded by remember { mutableStateOf(false) }
    var switchOn by remember { mutableStateOf(true) }
    var checkboxOn by remember { mutableStateOf(true) }
    var radioOn by remember { mutableStateOf(true) }
    var sliderValue by remember { mutableFloatStateOf(0.55f) }
    var segIndex by remember { mutableIntStateOf(0) }
    var snackbarVisible by remember { mutableStateOf(false) }

    val folders = remember {
        listOf(
            "All" to 12,
            "Unread" to 5,
            "Work" to 3,
            "Music" to 0,
            "Channels" to 8,
        )
    }

    Box(modifier = modifier.clipToBounds()) {
        GlassScope(
            modifier = Modifier.fillMaxSize(),
            appearance = surfaceAppearance,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                ShowcaseDotGrid()
                ShowcaseDemoBackdropStrips(dark = dark)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    // 1. Header Action Buttons + Chat Search Bar
                    DemoSectionLabel("Header Actions & Search")
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassIconButton(
                                onClick = {},
                                size = GlassButtonSize.Small,
                                containerColor = currentGlassNeutralSurfaceTint(dark, scheme),
                                contentColor = currentGlassNeutralContentColor(dark, scheme, currentGlassNeutralSurfaceTint(dark, scheme)),
                                tintAlpha = tintAlpha,
                                appearance = buttonAppearance,
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                            Text(
                                text = "MoltenGram Chats",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                GlassIconButton(
                                    onClick = { searching = !searching },
                                    size = GlassButtonSize.Small,
                                    containerColor = currentGlassNeutralSurfaceTint(dark, scheme),
                                    contentColor = currentGlassNeutralContentColor(dark, scheme, currentGlassNeutralSurfaceTint(dark, scheme)),
                                    tintAlpha = tintAlpha,
                                    appearance = buttonAppearance,
                                ) {
                                    Icon(Icons.Filled.Search, contentDescription = "Search")
                                }
                                GlassIconButton(
                                    onClick = onNextSeed,
                                    size = GlassButtonSize.Small,
                                    containerColor = currentGlassNeutralSurfaceTint(dark, scheme),
                                    contentColor = currentGlassNeutralContentColor(dark, scheme, currentGlassNeutralSurfaceTint(dark, scheme)),
                                    tintAlpha = tintAlpha,
                                    appearance = buttonAppearance,
                                ) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = "More")
                                }
                            }
                        }
                        GlassSearchBar(
                            expanded = searching,
                            onExpandedChange = { searching = it },
                            state = query,
                            openDescription = "Search chats",
                            closeDescription = "Close search",
                            placeholder = "Search messages, channels...",
                            anchor = Alignment.Start,
                            colors = GlassSearchBarDefaults.colors(
                                containerColor = currentGlassNeutralSurfaceTint(dark, scheme),
                                contentColor = scheme.onSurface,
                                placeholderColor = scheme.onSurfaceVariant,
                                cursorColor = scheme.primary,
                                closeContainerColor = scheme.primary,
                                closeContentColor = scheme.onPrimary,
                            ),
                            appearance = surfaceAppearance,
                            tintAlpha = tintAlpha,
                        ) {
                            Icon(Icons.Filled.Search, contentDescription = null)
                        }
                    }

                    // 2. MD3 Folder Chips row with unread GlassBadge
                    DemoSectionLabel("MD3 Folder Chips")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        folders.forEachIndexed { index, (label, unread) ->
                            val chipBg = currentGlassNeutralSurfaceTint(dark, scheme)
                            val chipColors = GlassChipDefaults.colors(
                                containerColor = chipBg,
                                contentColor = scheme.onSurface,
                                selectedContainerColor = scheme.primary,
                                selectedContentColor = scheme.onPrimary,
                            )
                            if (unread > 0) {
                                BadgedBox(badge = { GlassBadge(count = unread) }) {
                                    GlassFilterChip(
                                        selected = selectedFolder == index,
                                        onSelectedChange = { selectedFolder = index },
                                        colors = chipColors,
                                        appearance = chipAppearance,
                                        tintAlpha = tintAlpha,
                                    ) {
                                        Text(label)
                                    }
                                }
                            } else {
                                GlassFilterChip(
                                    selected = selectedFolder == index,
                                    onSelectedChange = { selectedFolder = index },
                                    colors = chipColors,
                                    appearance = chipAppearance,
                                    tintAlpha = tintAlpha,
                                ) {
                                    Text(label)
                                }
                            }
                        }
                    }

                    // 3. Mini-Player glass pill
                    DemoSectionLabel("Mini-Player")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glass(
                                corners = GlassCorners(32.dp),
                                tint = neutralTint,
                                appearance = surfaceAppearance,
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(scheme.primary, scheme.tertiary, Color(0xFFFF7043)),
                                    ),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Midnight Refraction",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Molten Audio Session",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        GlassIconButton(
                            onClick = { miniPlaying = !miniPlaying },
                            size = GlassButtonSize.Small,
                            containerColor = scheme.primary,
                            contentColor = scheme.onPrimary,
                            tintAlpha = tintAlpha,
                            appearance = buttonAppearance,
                        ) {
                            Icon(
                                if (miniPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (miniPlaying) "Pause" else "Play",
                            )
                        }
                        GlassIconButton(
                            onClick = {},
                            size = GlassButtonSize.Small,
                            containerColor = currentGlassNeutralSurfaceTint(dark, scheme),
                            contentColor = scheme.onSurface,
                            tintAlpha = tintAlpha,
                            appearance = buttonAppearance,
                        ) {
                            Icon(Icons.Filled.SkipNext, contentDescription = "Next")
                        }
                        GlassIconButton(
                            onClick = { miniPlaying = false },
                            size = GlassButtonSize.Small,
                            containerColor = currentGlassNeutralSurfaceTint(dark, scheme),
                            contentColor = scheme.onSurface,
                            tintAlpha = tintAlpha,
                            appearance = buttonAppearance,
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Close")
                        }
                    }

                    // 4. Full Media Player over Cover Art
                    DemoSectionLabel("Full Media Player")
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(28.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xFF1A237E),
                                        Color(0xFF6A1B9A),
                                        Color(0xFFD81B60),
                                        Color(0xFFFF7043),
                                    ),
                                ),
                            )
                            .padding(16.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                GlassIconButton(
                                    onClick = {},
                                    size = GlassButtonSize.Small,
                                    containerColor = Color.White.copy(alpha = 0.28f),
                                    contentColor = Color.White,
                                    tintAlpha = tintAlpha,
                                    appearance = buttonAppearance,
                                ) {
                                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Collapse")
                                }
                                Text(
                                    text = "Now Playing",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                GlassIconButton(
                                    onClick = {},
                                    size = GlassButtonSize.Small,
                                    containerColor = Color.White.copy(alpha = 0.28f),
                                    contentColor = Color.White,
                                    tintAlpha = tintAlpha,
                                    appearance = buttonAppearance,
                                ) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = "Player menu")
                                }
                            }

                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Prismatic Waves",
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Liquid Glass Soundtrack",
                                    color = Color.White.copy(alpha = 0.80f),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }

                            GlassSlider(
                                value = seekPos,
                                onValueChange = { seekPos = it },
                                modifier = Modifier.fillMaxWidth(),
                            )

                            GlassMediaControls(
                                playing = playerPlaying,
                                onPlayingChange = { playerPlaying = it },
                                onReplay = { seekPos = (seekPos - 0.1f).coerceAtLeast(0f) },
                                onForward = { seekPos = (seekPos + 0.1f).coerceAtMost(1f) },
                                colors = GlassMediaControlsDefaults.colors(
                                    sideContainerColor = Color.White.copy(alpha = 0.28f),
                                    sideContentColor = Color.White,
                                    pausedContainerColor = Color.White.copy(alpha = 0.34f),
                                    pausedContentColor = Color.White,
                                    playingContainerColor = scheme.primary,
                                    playingContentColor = scheme.onPrimary,
                                ),
                                appearance = mediaAppearance,
                                tintAlpha = tintAlpha,
                                replayIcon = Icons.Filled.SkipPrevious,
                                forwardIcon = Icons.Filled.SkipNext,
                                alwaysShowSides = true,
                                scale = 0.82f,
                            )

                            val playerActionChecks = listOf(playerLiked, lyricsOn, queueOn, false)
                            GlassButtonGroup(
                                checked = playerActionChecks,
                                onCheckedChange = { index, _ ->
                                    when (index) {
                                        0 -> playerLiked = !playerLiked
                                        1 -> lyricsOn = !lyricsOn
                                        2 -> queueOn = !queueOn
                                    }
                                },
                                role = Role.Checkbox,
                                size = GlassButtonSize.Small,
                                tintAlpha = tintAlpha,
                                appearance = buttonAppearance,
                            ) { index ->
                                when (index) {
                                    0 -> Icon(Icons.Filled.Favorite, contentDescription = "Like")
                                    1 -> Icon(Icons.Filled.Subtitles, contentDescription = "Lyrics")
                                    2 -> Icon(Icons.Filled.QueueMusic, contentDescription = "Queue")
                                    else -> Icon(Icons.Filled.Share, contentDescription = "Share")
                                }
                            }
                        }
                    }

                    // 5. Chat Composer pill + Incoming/Outgoing Glass Message Bubbles
                    DemoSectionLabel("Glass Messages & Composer")
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Start)
                                .widthIn(max = 270.dp)
                                .glass(
                                    corners = GlassCorners(20.dp, 20.dp, 20.dp, 6.dp),
                                    tint = neutralTint,
                                    appearance = surfaceAppearance,
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Incoming bubble refracts live strips cleanly at 120 FPS.",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = "10:42",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.align(Alignment.End),
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .align(Alignment.End)
                                .widthIn(max = 270.dp)
                                .glass(
                                    corners = GlassCorners(20.dp, 20.dp, 6.dp, 20.dp),
                                    tint = accentTint,
                                    appearance = surfaceAppearance,
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Outgoing bubble matches MaterialGlass clarity and rim tokens.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = currentGlassSurfaceContentColor(scheme, accentTint),
                                )
                                Row(
                                    modifier = Modifier.align(Alignment.End),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = "10:43",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = currentGlassSurfaceContentColor(scheme, accentTint).copy(alpha = 0.78f),
                                    )
                                    Icon(
                                        Icons.Filled.DoneAll,
                                        contentDescription = null,
                                        tint = currentGlassSurfaceContentColor(scheme, accentTint).copy(alpha = 0.78f),
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .glass(
                                    corners = GlassCorners(26.dp),
                                    tint = neutralTint,
                                    appearance = surfaceAppearance,
                                )
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Filled.Mood, contentDescription = null, tint = scheme.onSurfaceVariant)
                            Text(
                                text = "Message",
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(Icons.Filled.AttachFile, contentDescription = null, tint = scheme.onSurfaceVariant)
                            Icon(Icons.Filled.Mic, contentDescription = null, tint = scheme.onSurfaceVariant)
                            GlassIconButton(
                                onClick = { snackbarVisible = true },
                                size = GlassButtonSize.Small,
                                containerColor = scheme.primary,
                                contentColor = scheme.onPrimary,
                                tintAlpha = tintAlpha,
                                appearance = buttonAppearance,
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
                            }
                        }
                    }

                    // 6. Popup Menu, Glass Dialog card & Glass Bottom Sheet preview
                    DemoSectionLabel("Menu, Dialog & Bottom Sheet")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .glass(
                                    corners = GlassCorners(20.dp),
                                    tint = neutralTint,
                                    appearance = surfaceAppearance,
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("Popup Menu (20dp)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            Text("Reply", style = MaterialTheme.typography.bodyMedium)
                            Text("Forward", style = MaterialTheme.typography.bodyMedium)
                            Text("Pin message", style = MaterialTheme.typography.bodyMedium)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        GlassMenu(
                            expanded = menuOpen,
                            onExpandedChange = { menuOpen = it },
                            items = listOf(
                                GlassMenuItem("Reply", {}),
                                GlassMenuItem("Theme color", onNextSeed),
                                GlassMenuItem("Show snackbar", { snackbarVisible = true }),
                            ),
                            contentDescription = "Open menu",
                            appearance = GlassMenuDefaults.Appearance,
                            buttonTintAlpha = tintAlpha,
                            panelTintAlpha = surfaceTintAlpha,
                        ) {
                            Icon(Icons.Filled.MoreVert, contentDescription = null)
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glass(
                                corners = GlassCorners(28.dp),
                                tint = neutralTint,
                                appearance = surfaceAppearance,
                            )
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Glass Dialog (28dp)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Apply MaterialGlass clarity, refraction, and rim styling across floating alerts.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassButton(
                                onClick = {},
                                size = GlassButtonSize.Small,
                                tintAlpha = tintAlpha,
                                appearance = buttonAppearance,
                            ) {
                                Text("Cancel")
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            GlassButton(
                                onClick = { snackbarVisible = true },
                                size = GlassButtonSize.Small,
                                colors = GlassButtonDefaults.accentColors(),
                                tintAlpha = tintAlpha,
                                appearance = buttonAppearance,
                            ) {
                                Text("OK")
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glass(
                                corners = GlassCorners(28.dp, 28.dp, 0.dp, 0.dp),
                                tint = neutralTint,
                                appearance = surfaceAppearance,
                            )
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .size(width = 36.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(scheme.onSurfaceVariant.copy(alpha = 0.4f)),
                        )
                        Text(
                            text = "Glass Bottom Sheet (28/28/0/0dp)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Bottom panels use top-rounded glass corners and keep PlayerSheet excluded.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }

                    // 7. Bottom Tab Bar + FAB Speed-Dial
                    DemoSectionLabel("Bottom Tab Bar & FAB Speed-Dial")
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(250.dp),
                    ) {
                        GlassHorizontalFloatingToolbar(
                            showFab = false,
                            onFabClick = {},
                            appearance = toolbarAppearance,
                            tintAlpha = tintAlpha,
                            modifier = Modifier.align(Alignment.BottomStart),
                        ) {
                            val navItems = listOf(
                                Triple(Icons.Filled.ChatBubble, "Chats", 4),
                                Triple(Icons.Filled.Contacts, "Contacts", 0),
                                Triple(Icons.Filled.Settings, "Settings", 0),
                                Triple(Icons.Filled.Person, "Profile", 1),
                            )
                            navItems.forEachIndexed { index, (icon, label, badgeCount) ->
                                GlassToolbarItem(
                                    selected = activeNavTab == index,
                                    onClick = { activeNavTab = index },
                                ) {
                                    if (badgeCount > 0) {
                                        BadgedBox(badge = { GlassBadge(count = badgeCount) }) {
                                            Icon(icon, contentDescription = label)
                                        }
                                    } else {
                                        Icon(icon, contentDescription = label)
                                    }
                                }
                            }
                        }

                        GlassFabMenu(
                            expanded = fabExpanded,
                            fabSize = GlassFabSize.Baseline,
                            onExpandedChange = { fabExpanded = it },
                            tintAlpha = tintAlpha,
                            appearance = surfaceAppearance,
                            modifier = Modifier.align(Alignment.BottomEnd),
                        ) {
                            GlassFabMenuItem(
                                onClick = { fabExpanded = false },
                                icon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                text = { Text("New Message") },
                            )
                            GlassFabMenuItem(
                                onClick = { fabExpanded = false },
                                icon = { Icon(Icons.Filled.Group, contentDescription = null) },
                                text = { Text("New Group") },
                            )
                            GlassFabMenuItem(
                                onClick = { fabExpanded = false },
                                icon = { Icon(Icons.Filled.Campaign, contentDescription = null) },
                                text = { Text("New Channel") },
                            )
                            GlassFabMenuItem(
                                onClick = { fabExpanded = false },
                                icon = { Icon(Icons.Filled.Bookmark, contentDescription = null) },
                                text = { Text("Saved") },
                            )
                        }
                    }

                    // 8. Inline Controls & Snackbar
                    DemoSectionLabel("Inline Controls & Snackbar")
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassSwitch(checked = switchOn, onCheckedChange = { switchOn = it })
                            GlassCheckbox(checked = checkboxOn, onCheckedChange = { checkboxOn = it })
                            GlassRadioButton(selected = radioOn, onClick = { radioOn = !radioOn })
                        }
                        GlassSlider(
                            value = sliderValue,
                            onValueChange = { sliderValue = it },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        GlassSegmentedControl(
                            selectedIndex = segIndex,
                            onSelect = { segIndex = it },
                            count = GroupLabels.size,
                        ) {
                            Text(GroupLabels[it])
                        }
                        GlassButton(
                            onClick = { snackbarVisible = !snackbarVisible },
                            size = GlassButtonSize.Small,
                            colors = GlassButtonDefaults.accentColors(),
                            tintAlpha = tintAlpha,
                            appearance = buttonAppearance,
                        ) {
                            Text(if (snackbarVisible) "Hide Snackbar" else "Trigger Snackbar")
                        }
                    }

                    Spacer(modifier = Modifier.height(72.dp))
                }

                GlassSnackbar(
                    visible = snackbarVisible,
                    message = "MaterialGlass preview updated",
                    onDismiss = { snackbarVisible = false },
                    actionLabel = "Done",
                    onAction = { snackbarVisible = false },
                    tintAlpha = surfaceTintAlpha,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                )
            }
        }
    }
}

@Composable
private fun DemoSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun ShowcaseDemoBackdropStrips(dark: Boolean) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val alpha = if (dark) 0.24f else 0.18f
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val stripH = size.height / 7f
                val colors = listOf(
                    primary.copy(alpha = alpha),
                    Color(0xFF00B8D4).copy(alpha = alpha),
                    tertiary.copy(alpha = alpha),
                    Color(0xFFFF7043).copy(alpha = alpha),
                    secondary.copy(alpha = alpha),
                    Color(0xFFE91E63).copy(alpha = alpha),
                    Color(0xFF7E57C2).copy(alpha = alpha),
                )
                colors.forEachIndexed { i, c ->
                    drawRect(
                        color = c,
                        topLeft = Offset(0f, i * stripH),
                        size = androidx.compose.ui.geometry.Size(size.width, stripH * 0.62f),
                    )
                }
            },
    )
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

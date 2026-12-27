package app.exteraless.glass

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.exteraless.appearance.MainTabsUiHelper
import dev.supergooey.materialglass.components.GlassBadge
import dev.supergooey.materialglass.components.GlassBadgeDefaults
import dev.supergooey.materialglass.components.GlassFloatingToolbarDefaults
import dev.supergooey.materialglass.components.GlassHorizontalFloatingToolbar
import dev.supergooey.materialglass.components.GlassToolbarItem
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.GlassScope
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.FileLog
import org.telegram.messenger.ImageReceiver
import org.telegram.messenger.MessagesController
import org.telegram.messenger.UserConfig
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.AvatarDrawable
import tw.nekomimi.nekogram.helpers.MainTabsHelper
import kotlin.math.roundToInt

/**
 * Live Compose `:materialglass` floating toolbar hosted inside `MainTabsActivity`'s bottom bar
 * wrapper when MaterialGlass (Compose) is enabled on Android 14+.
 *
 * Uses explicit pixel height on both wrapper and `ComposeView` matching
 * [MainTabsUiHelper.getTabsViewHeightDp] (+ extra bottom inset) and captures the live backdrop
 * via offscreen Bitmap capture inside [GlassCapturedBackdrop] (never `root.draw(nativeCanvas)` on
 * Compose's `RecordingCanvas`).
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
        private val hideTitles: MutableState<Boolean>,
        private val accountState: MutableIntState,
        private val avatarVersion: MutableIntState,
        private val themeVersion: MutableIntState,
        private val backdropTick: MutableIntState,
    ) {
        private var lastSoftTickMs = 0L

        fun getHeightPx(): Int = computeHeightPx(extraBottomInsetPx.intValue)

        fun updateTabs(list: List<TabEntry>) {
            if (tabs.value != list) {
                tabs.value = list
            }
            val hideNow = MainTabsHelper.isMainTabsHideTitleStyle()
            if (hideTitles.value != hideNow) {
                hideTitles.value = hideNow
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
            val desiredH = computeHeightPx(clamped)
            var changed = false
            composeView.layoutParams?.let { lp ->
                if (lp.height != desiredH) {
                    lp.height = desiredH
                    composeView.layoutParams = lp
                    changed = true
                }
            }
            view.layoutParams?.let { lp ->
                if (lp.height != desiredH) {
                    lp.height = desiredH
                    view.layoutParams = lp
                    changed = true
                }
            }
            if (changed) {
                view.requestLayout()
            }
        }

        fun refreshAvatar(account: Int) {
            if (accountState.intValue != account) {
                accountState.intValue = account
            }
            avatarVersion.intValue = if (avatarVersion.intValue == Int.MAX_VALUE) 0 else avatarVersion.intValue + 1
        }

        fun refreshTheme() {
            val hideNow = MainTabsHelper.isMainTabsHideTitleStyle()
            if (hideTitles.value != hideNow) {
                hideTitles.value = hideNow
            }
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

    fun interface TabLongClickListener {
        fun onLongClick(index: Int, position: Int, leftPx: Int, topPx: Int, widthPx: Int, heightPx: Int)
    }

    private fun computeHeightPx(extraInsetPx: Int): Int {
        return AndroidUtilities.dp(MainTabsUiHelper.getTabsViewHeightDp().toFloat()) + extraInsetPx.coerceAtLeast(0)
    }

    @JvmStatic
    fun create(
        parent: ViewGroup,
        backdropRoot: View,
        onTabClick: TabClickListener,
    ): Controller? = create(parent, backdropRoot, UserConfig.selectedAccount, onTabClick, null)

    @JvmStatic
    fun create(
        parent: ViewGroup,
        backdropRoot: View,
        account: Int,
        onTabClick: TabClickListener,
        onTabLongClick: TabLongClickListener?,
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
        val hideTitlesState = mutableStateOf(MainTabsHelper.isMainTabsHideTitleStyle())
        val accountState = mutableIntStateOf(account)
        val avatarVersionState = mutableIntStateOf(0)
        val avatarBitmapState = mutableStateOf<ImageBitmap?>(null)
        val themeVersionState = mutableIntStateOf(0)
        val backdropTickState = mutableIntStateOf(0)
        val initialHeightPx = computeHeightPx(0)

        val wrapper = GlassGuardFrameLayout(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            isClickable = false
            isFocusable = false
        }
        var loggedAttach = false
        var loggedFirstLayout = false
        var loggedPositiveLayout = false
        var loggedComposition = false
        wrapper.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (!loggedAttach) {
                    loggedAttach = true
                    FileLog.d(
                        "MaterialGlassTabsHost attached w=${v.width} h=${v.height} vis=${v.visibility} alpha=${v.alpha}"
                    )
                }
            }

            override fun onViewDetachedFromWindow(v: View) {}
        })
        wrapper.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (!loggedFirstLayout) {
                loggedFirstLayout = true
                FileLog.d(
                    "MaterialGlassTabsHost firstLayout w=${v.width} h=${v.height} attached=${v.isAttachedToWindow} " +
                        "backdrop=true vis=${v.visibility} alpha=${v.alpha}"
                )
            }
            if (!loggedPositiveLayout && v.width > 0 && v.height > 0) {
                loggedPositiveLayout = true
                FileLog.d(
                    "MaterialGlassTabsHost layout w=${v.width} h=${v.height} attached=${v.isAttachedToWindow} " +
                        "backdrop=true vis=${v.visibility} alpha=${v.alpha}"
                )
            }
        }
        val composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            isClickable = false
            isFocusable = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val version = rememberGlassConfigVersion() + themeVersionState.intValue
                val currentAccount = accountState.intValue
                val avatarVer = avatarVersionState.intValue
                DisposableEffect(this@apply, currentAccount, avatarVer) {
                    val user = try {
                        MessagesController.getInstance(currentAccount)
                            .getUser(UserConfig.getInstance(currentAccount).getClientUserId())
                    } catch (_: Throwable) {
                        null
                    }
                    if (user == null) {
                        avatarBitmapState.value = null
                        onDispose {}
                    } else {
                        val sizePx = AndroidUtilities.dp(24f).coerceAtLeast(24)
                        val avatarDrawable = AvatarDrawable(user)
                        val receiver = ImageReceiver(this@apply)
                        receiver.setCurrentAccount(currentAccount)
                        receiver.setRoundRadius(sizePx / 2)
                        receiver.setDelegate(object : ImageReceiver.ImageReceiverDelegate {
                            override fun didSetImage(
                                imageReceiver: ImageReceiver,
                                set: Boolean,
                                thumb: Boolean,
                                memCache: Boolean,
                            ) {
                                val bmp = if (set) imageReceiver.bitmap else null
                                avatarBitmapState.value = copySafeImageBitmap(bmp)
                                    ?: renderAvatarFallback(avatarDrawable, sizePx)
                            }
                        })
                        receiver.setForUserOrChat(user, avatarDrawable)
                        receiver.onAttachedToWindow()
                        val initial = copySafeImageBitmap(receiver.bitmap)
                            ?: renderAvatarFallback(avatarDrawable, sizePx)
                        if (initial != null) {
                            avatarBitmapState.value = initial
                        }
                        onDispose {
                            try {
                                receiver.onDetachedFromWindow()
                                receiver.clearImage()
                            } catch (_: Throwable) {
                            }
                        }
                    }
                }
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
                    val hideTitles = hideTitlesState.value
                    val screenWidthDp = LocalConfiguration.current.screenWidthDp
                    val entries = tabsState.value
                    val (itemWidth, selectedItemWidth) = remember(hideTitles, screenWidthDp, entries.size) {
                        computeItemWidths(hideTitles, screenWidthDp, entries.size)
                    }
                    val pillColor = remember(version, dark, scheme) {
                        currentGlassNeutralSurfaceTint(dark, scheme)
                    }
                    val unselectedContentColor = remember(version, dark, scheme, pillColor) {
                        currentGlassNeutralContentColor(dark, scheme, pillColor)
                    }
                    val selectedPillColor = scheme.primary
                    val selectedIconColor = scheme.onPrimary
                    val toolbarColors = GlassFloatingToolbarDefaults.colors(
                        toolbarContainerColor = pillColor,
                        toolbarContentColor = unselectedContentColor,
                        fabContainerColor = scheme.primary,
                        fabContentColor = scheme.onPrimary,
                    )
                    if (!loggedComposition) {
                        loggedComposition = true
                        FileLog.d(
                            "MaterialGlassTabsHost composed entries=${entries.size} hideTitles=$hideTitles extraBottomDp=$extraBottomDp"
                        )
                    }
                    GlassScope(
                        modifier = Modifier.fillMaxSize(),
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
                            captureScale = 0.5f,
                            maxDimensionPx = 720,
                            eraseColor = AndroidColor.TRANSPARENT,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = extraBottomDp),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            if (entries.isNotEmpty()) {
                                GlassHorizontalFloatingToolbar(
                                    showFab = false,
                                    onFabClick = {},
                                    colors = toolbarColors,
                                    appearance = appearance,
                                    tintAlpha = tintAlpha,
                                ) {
                                    val activePos = selectedState.intValue
                                    val avatarBmp = avatarBitmapState.value
                                    entries.forEach { entry ->
                                        val isSelected = entry.position == activePos
                                        val itemCoords = remember(entry.index) { arrayOfNulls<LayoutCoordinates>(1) }
                                        GlassToolbarItem(
                                            selected = isSelected,
                                            onClick = { onTabClick.onClick(entry.index, entry.position) },
                                            onLongClick = if (onTabLongClick != null) {
                                                {
                                                    val c = itemCoords[0]
                                                    if (c != null && c.isAttached) {
                                                        val pos = c.positionInWindow()
                                                        onTabLongClick.onLongClick(
                                                            entry.index,
                                                            entry.position,
                                                            pos.x.roundToInt(),
                                                            pos.y.roundToInt(),
                                                            c.size.width,
                                                            c.size.height,
                                                        )
                                                    } else {
                                                        onTabLongClick.onLongClick(entry.index, entry.position, 0, 0, 0, 0)
                                                    }
                                                }
                                            } else {
                                                null
                                            },
                                            modifier = Modifier.onGloballyPositioned { coords ->
                                                itemCoords[0] = coords
                                            },
                                            selectedContainerColor = selectedPillColor,
                                            selectedContentColor = selectedIconColor,
                                            contentColor = unselectedContentColor,
                                            itemWidth = itemWidth,
                                            selectedItemWidth = selectedItemWidth,
                                        ) {
                                            ToolbarIcon(
                                                entry = entry,
                                                selected = isSelected,
                                                showLabel = !hideTitles,
                                                avatarBitmap = if (entry.index == 5) avatarBmp else null,
                                                badgeAppearance = badgeAppearance,
                                            )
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
                initialHeightPx,
                Gravity.BOTTOM,
            ),
        )
        return Controller(
            wrapper,
            composeView,
            tabsState,
            selectedState,
            extraInsetState,
            hideTitlesState,
            accountState,
            avatarVersionState,
            themeVersionState,
            backdropTickState,
        )
    }

    private fun computeItemWidths(
        hideTitles: Boolean,
        screenWidthDp: Int,
        count: Int,
    ): Pair<Dp, Dp> {
        if (hideTitles || count <= 0) {
            return GlassFloatingToolbarDefaults.ItemWidth to GlassFloatingToolbarDefaults.SelectedItemWidth
        }
        val maxRowDp = (screenWidthDp - 28).coerceAtLeast(240)
        val extraSel = 12
        val baseW = ((maxRowDp - 8 - extraSel) / count).coerceIn(54, 74)
        val selW = (baseW + extraSel).coerceAtMost(88)
        return baseW.dp to selW.dp
    }

    private fun copySafeImageBitmap(source: Bitmap?): ImageBitmap? {
        if (source == null || source.isRecycled || source.width <= 0 || source.height <= 0) {
            return null
        }
        return try {
            val copied = source.copy(Bitmap.Config.ARGB_8888, false)
            copied?.asImageBitmap()
        } catch (_: Throwable) {
            null
        }
    }

    private fun renderAvatarFallback(drawable: AvatarDrawable, sizePx: Int): ImageBitmap? {
        return try {
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = AndroidCanvas(bmp)
            drawable.setBounds(0, 0, sizePx, sizePx)
            drawable.draw(canvas)
            bmp.asImageBitmap()
        } catch (_: Throwable) {
            null
        }
    }

    @Composable
    private fun GlassScope.ToolbarIcon(
        entry: TabEntry,
        selected: Boolean,
        showLabel: Boolean,
        avatarBitmap: ImageBitmap?,
        badgeAppearance: GlassAppearance,
    ) {
        val iconSize = if (showLabel) 22.dp else 24.dp
        val scheme = MaterialTheme.colorScheme
        val contentColor = LocalContentColor.current
        val iconVisual: @Composable () -> Unit = {
            if (avatarBitmap != null) {
                Image(
                    bitmap = avatarBitmap,
                    contentDescription = entry.label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(iconSize)
                        .clip(CircleShape)
                        .then(
                            if (selected) {
                                Modifier.border(1.5.dp, contentColor, CircleShape)
                            } else {
                                Modifier
                            },
                        ),
                )
            } else {
                Icon(
                    imageVector = iconForIndex(entry.index),
                    contentDescription = entry.label,
                    modifier = Modifier.size(iconSize),
                )
            }
        }
        val badgedIcon: @Composable () -> Unit = {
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
                    iconVisual()
                }
            } else {
                iconVisual()
            }
        }
        if (showLabel) {
            Column(
                modifier = Modifier.padding(horizontal = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                badgedIcon()
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = entry.label,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            badgedIcon()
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

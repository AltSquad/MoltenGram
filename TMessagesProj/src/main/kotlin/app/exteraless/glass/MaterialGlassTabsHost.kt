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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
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
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.FileLog
import org.telegram.messenger.ImageReceiver
import org.telegram.messenger.MessagesController
import org.telegram.messenger.UserConfig
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.AvatarDrawable
import org.telegram.utils.glass.source.GlassSourceRenderNode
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

    internal class RenderState {
        var composedOnce = false
        var readyFired = false
        var disposed = false
        var lastSyncedW = -1
        var lastSyncedH = -1
    }

    private fun isBackdropReady(root: View?): Boolean =
        root != null && root.isAttachedToWindow && root.width > 0 && root.height > 0

    class Controller internal constructor(
        val view: View,
        private val composeView: ComposeView,
        private val parentRef: ViewGroup,
        private val parentLayoutListener: View.OnLayoutChangeListener,
        private val backdropRoot: View,
        private val backdropReadyState: MutableState<Boolean>,
        private val renderState: RenderState,
        private val tabs: MutableState<List<TabEntry>>,
        private val selectedPosition: MutableIntState,
        private val extraBottomInsetPx: MutableIntState,
        private val hideTitles: MutableState<Boolean>,
        private val accountState: MutableIntState,
        private val avatarVersion: MutableIntState,
        private val themeVersion: MutableIntState,
        private val backdropTick: MutableIntState,
        private val expressiveLeftInsetPx: MutableFloatState,
        private val expressiveRightInsetPx: MutableFloatState,
        private val expressiveFabFactor: MutableFloatState,
        private val expressiveModeState: MutableState<Boolean>,
        private val speedDialDimState: MutableFloatState,
        private val speedDialScrimClickState: MutableState<Runnable?>,
        private val glassSourceState: MutableState<GlassSourceRenderNode?>,
        private val glassSourceRootState: MutableState<View?>,
        private val cleanup: () -> Unit,
    ) {
        private var lastSoftTickMs = 0L

        fun setGlassSource(source: GlassSourceRenderNode?) {
            setGlassSource(source, null)
        }

        fun setGlassSource(source: GlassSourceRenderNode?, sourceRoot: View?) {
            if (renderState.disposed) return
            var changed = false
            if (glassSourceState.value !== source) {
                glassSourceState.value = source
                changed = true
            }
            if (glassSourceRootState.value !== sourceRoot) {
                glassSourceRootState.value = sourceRoot
                changed = true
            }
            if (changed) {
                invalidateBackdrop()
            }
        }

        fun getHeightPx(): Int = computeHeightPx(extraBottomInsetPx.intValue)

        fun isRendered(): Boolean =
            !renderState.disposed &&
                renderState.composedOnce &&
                composeView.isAttachedToWindow &&
                composeView.width > 0 &&
                composeView.height > 0

        fun dispose() {
            if (renderState.disposed) return
            renderState.disposed = true
            renderState.readyFired = false
            renderState.composedOnce = false
            try {
                cleanup()
            } catch (_: Throwable) {
            }
            parentRef.removeOnLayoutChangeListener(parentLayoutListener)
            try {
                composeView.disposeComposition()
            } catch (_: Throwable) {
            }
            try {
                (view.parent as? ViewGroup)?.removeView(view)
            } catch (_: Throwable) {
            }
        }

        fun updateTabs(list: List<TabEntry>) {
            if (renderState.disposed) return
            if (tabs.value != list) {
                tabs.value = list
            }
            val hideNow = MainTabsHelper.isMainTabsHideTitleStyle()
            if (hideTitles.value != hideNow) {
                hideTitles.value = hideNow
            }
        }

        fun updateSelected(position: Int) {
            if (renderState.disposed) return
            if (selectedPosition.intValue != position) {
                selectedPosition.intValue = position
            }
        }

        fun updateBottomInset(extraPx: Int) {
            if (renderState.disposed) return
            val clamped = extraPx.coerceIn(0, AndroidUtilities.dp(160f))
            if (extraBottomInsetPx.intValue != clamped) {
                extraBottomInsetPx.intValue = clamped
            }
            val desiredH = computeHeightPx(clamped)
            if (desiredH <= 0) return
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
            if (renderState.disposed) return
            if (accountState.intValue != account) {
                accountState.intValue = account
            }
            avatarVersion.intValue = if (avatarVersion.intValue == Int.MAX_VALUE) 0 else avatarVersion.intValue + 1
        }

        fun refreshTheme() {
            if (renderState.disposed) return
            val hideNow = MainTabsHelper.isMainTabsHideTitleStyle()
            if (hideTitles.value != hideNow) {
                hideTitles.value = hideNow
            }
            val expressiveNow = MainTabsUiHelper.isExpressiveToolbar()
            if (expressiveModeState.value != expressiveNow) {
                expressiveModeState.value = expressiveNow
            }
            themeVersion.intValue = if (themeVersion.intValue == Int.MAX_VALUE) 0 else themeVersion.intValue + 1
            invalidateBackdrop()
        }

        fun updateExpressiveFabInsets(
            leftInsetPx: Float,
            rightInsetPx: Float,
            fabFactor: Float,
            expressiveMode: Boolean,
        ) {
            if (renderState.disposed) return
            val clampedLeft = leftInsetPx.coerceAtLeast(0f)
            val clampedRight = rightInsetPx.coerceAtLeast(0f)
            val clampedFactor = fabFactor.coerceIn(0f, 1f)
            if (kotlin.math.abs(expressiveLeftInsetPx.floatValue - clampedLeft) > 0.25f) {
                expressiveLeftInsetPx.floatValue = clampedLeft
            }
            if (kotlin.math.abs(expressiveRightInsetPx.floatValue - clampedRight) > 0.25f) {
                expressiveRightInsetPx.floatValue = clampedRight
            }
            if (kotlin.math.abs(expressiveFabFactor.floatValue - clampedFactor) > 0.002f) {
                expressiveFabFactor.floatValue = clampedFactor
            }
            if (expressiveModeState.value != expressiveMode) {
                expressiveModeState.value = expressiveMode
            }
        }

        fun updateSpeedDialDim(dimProgress: Float, onScrimClick: Runnable?) {
            if (renderState.disposed) return
            val clamped = dimProgress.coerceIn(0f, 1f)
            if (kotlin.math.abs(speedDialDimState.floatValue - clamped) > 0.002f) {
                speedDialDimState.floatValue = clamped
            }
            if (speedDialScrimClickState.value !== onScrimClick) {
                speedDialScrimClickState.value = onScrimClick
            }
        }

        fun invalidateBackdrop() {
            if (renderState.disposed || !view.isAttachedToWindow) return
            val ready = isBackdropReady(backdropRoot)
            if (backdropReadyState.value != ready) {
                backdropReadyState.value = ready
            }
            GlassBackdropCapture.invalidate(composeView)
            backdropTick.intValue = if (backdropTick.intValue == Int.MAX_VALUE) 0 else backdropTick.intValue + 1
            composeView.invalidate()
            view.invalidate()
        }

        fun invalidateBackdropSoft() {
            if (renderState.disposed || !view.isAttachedToWindow) return
            val ready = isBackdropReady(backdropRoot)
            var needsInvalidate = false
            if (backdropReadyState.value != ready) {
                backdropReadyState.value = ready
                needsInvalidate = true
            }
            val now = SystemClock.uptimeMillis()
            if (now - lastSoftTickMs >= 16L || now < lastSoftTickMs) {
                lastSoftTickMs = now
                backdropTick.intValue = if (backdropTick.intValue == Int.MAX_VALUE) 0 else backdropTick.intValue + 1
                needsInvalidate = true
            }
            if (needsInvalidate) {
                GlassBackdropCapture.invalidate(composeView)
                composeView.invalidate()
                view.invalidate()
            }
        }
    }

    fun interface TabClickListener {
        fun onClick(index: Int, position: Int)
    }

    fun interface TabLongClickListener {
        fun onLongClick(index: Int, position: Int, leftPx: Int, topPx: Int, widthPx: Int, heightPx: Int)
    }

    private fun computeHeightPx(extraInsetPx: Int): Int {
        val baseDp = MainTabsUiHelper.getTabsViewHeightDp().coerceIn(48, 160)
        val clampedExtraPx = extraInsetPx.coerceIn(0, AndroidUtilities.dp(160f))
        return AndroidUtilities.dp(baseDp.toFloat()) + clampedExtraPx
    }

    @JvmStatic
    fun create(
        parent: ViewGroup,
        backdropRoot: View,
        onTabClick: TabClickListener,
    ): Controller? = create(parent, backdropRoot, UserConfig.selectedAccount, onTabClick, null, null)

    @JvmStatic
    fun create(
        parent: ViewGroup,
        backdropRoot: View,
        account: Int,
        onTabClick: TabClickListener,
        onTabLongClick: TabLongClickListener?,
    ): Controller? = create(parent, backdropRoot, account, onTabClick, onTabLongClick, null)

    @JvmStatic
    fun create(
        parent: ViewGroup,
        backdropRoot: View,
        account: Int,
        onTabClick: TabClickListener,
        onTabLongClick: TabLongClickListener?,
        onReady: Runnable?,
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
        val backdropReadyState = mutableStateOf(isBackdropReady(backdropRoot))
        val expressiveLeftInsetState = mutableFloatStateOf(0f)
        val expressiveRightInsetState = mutableFloatStateOf(0f)
        val expressiveFabFactorState = mutableFloatStateOf(0f)
        val expressiveModeState = mutableStateOf(MainTabsUiHelper.isExpressiveToolbar())
        val speedDialDimState = mutableFloatStateOf(0f)
        val speedDialScrimClickState = mutableStateOf<Runnable?>(null)
        val glassSourceState = mutableStateOf<GlassSourceRenderNode?>(null)
        val glassSourceRootState = mutableStateOf<View?>(null)
        val renderState = RenderState()
        val initialHeightPx = computeHeightPx(0)

        val wrapper = GlassGuardFrameLayout(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            isClickable = false
            isFocusable = false
        }
        lateinit var composeView: ComposeView

        fun isReadyForCallback(): Boolean =
            !renderState.disposed &&
                renderState.composedOnce &&
                composeView.isAttachedToWindow &&
                composeView.width > 0 &&
                composeView.height > 0

        val readyRunnable = Runnable {
            if (renderState.disposed || !renderState.readyFired) return@Runnable
            if (!isReadyForCallback()) {
                renderState.readyFired = false
                return@Runnable
            }
            onReady?.run()
        }

        fun maybeNotifyReady() {
            if (renderState.disposed || renderState.readyFired || onReady == null) return
            if (!isReadyForCallback()) return
            renderState.readyFired = true
            wrapper.removeCallbacks(readyRunnable)
            wrapper.post(readyRunnable)
        }

        val relayoutRunnable = Runnable {
            if (renderState.disposed || wrapper.parent !== parent) return@Runnable
            if (!wrapper.isLayoutRequested) {
                wrapper.requestLayout()
            }
            if (!composeView.isLayoutRequested) {
                composeView.requestLayout()
            }
        }

        val parentLayoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (renderState.disposed || wrapper.parent !== parent) return@OnLayoutChangeListener
            val expectedW = (parent.width - parent.paddingLeft - parent.paddingRight).coerceAtLeast(0)
            val desiredH = computeHeightPx(extraInsetState.intValue)
            if (desiredH <= 0) return@OnLayoutChangeListener
            var lpChanged = false
            wrapper.layoutParams?.let { lp ->
                if (lp.width != ViewGroup.LayoutParams.MATCH_PARENT || lp.height != desiredH) {
                    lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                    lp.height = desiredH
                    wrapper.layoutParams = lp
                    lpChanged = true
                }
            }
            composeView.layoutParams?.let { lp ->
                if (lp.width != ViewGroup.LayoutParams.MATCH_PARENT || lp.height != desiredH) {
                    lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                    lp.height = desiredH
                    composeView.layoutParams = lp
                    lpChanged = true
                }
            }
            val sizeMismatch = expectedW > 0 && (
                wrapper.width != expectedW ||
                    composeView.width != expectedW ||
                    wrapper.height != desiredH ||
                    composeView.height != desiredH
                )
            if (lpChanged || (sizeMismatch && (renderState.lastSyncedW != expectedW || renderState.lastSyncedH != desiredH))) {
                renderState.lastSyncedW = expectedW
                renderState.lastSyncedH = desiredH
                wrapper.removeCallbacks(relayoutRunnable)
                wrapper.post(relayoutRunnable)
            }
        }

        val composeViewLayoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (renderState.disposed) return@OnLayoutChangeListener
            maybeNotifyReady()
        }

        var loggedAttach = false
        var loggedFirstLayout = false
        var loggedPositiveLayout = false
        var loggedComposition = false
        val wrapperAttachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (renderState.disposed) return
                parent.removeOnLayoutChangeListener(parentLayoutListener)
                parent.addOnLayoutChangeListener(parentLayoutListener)
                val ready = isBackdropReady(backdropRoot)
                if (backdropReadyState.value != ready) {
                    backdropReadyState.value = ready
                }
                if (!loggedAttach) {
                    loggedAttach = true
                    FileLog.d(
                        "MaterialGlassTabsHost attached w=${v.width} h=${v.height} vis=${v.visibility} alpha=${v.alpha}"
                    )
                }
                maybeNotifyReady()
            }

            override fun onViewDetachedFromWindow(v: View) {
                if (renderState.disposed) return
                parent.removeOnLayoutChangeListener(parentLayoutListener)
                wrapper.removeCallbacks(readyRunnable)
                renderState.readyFired = false
            }
        }
        wrapper.addOnAttachStateChangeListener(wrapperAttachListener)
        val wrapperLayoutListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (renderState.disposed) return@OnLayoutChangeListener
            if (!loggedFirstLayout) {
                loggedFirstLayout = true
                FileLog.d(
                    "MaterialGlassTabsHost firstLayout w=${v.width} h=${v.height} attached=${v.isAttachedToWindow} " +
                        "backdrop=${backdropReadyState.value} vis=${v.visibility} alpha=${v.alpha}"
                )
            }
            if (!loggedPositiveLayout && v.width > 0 && v.height > 0) {
                loggedPositiveLayout = true
                FileLog.d(
                    "MaterialGlassTabsHost layout w=${v.width} h=${v.height} attached=${v.isAttachedToWindow} " +
                        "backdrop=${backdropReadyState.value} vis=${v.visibility} alpha=${v.alpha}"
                )
            }
            maybeNotifyReady()
        }
        wrapper.addOnLayoutChangeListener(wrapperLayoutListener)
        composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            isClickable = false
            isFocusable = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            addOnLayoutChangeListener(composeViewLayoutListener)
            setContent {
                DisposableEffect(Unit) {
                    onDispose {
                        renderState.composedOnce = false
                        renderState.readyFired = false
                        wrapper.removeCallbacks(readyRunnable)
                    }
                }
                val version = rememberGlassConfigVersion() + themeVersionState.intValue
                val currentAccount = accountState.intValue
                val avatarVer = avatarVersionState.intValue
                DisposableEffect(backdropRoot) {
                    val syncBackdropReady = {
                        val ready = isBackdropReady(backdropRoot)
                        if (backdropReadyState.value != ready) {
                            backdropReadyState.value = ready
                        }
                    }
                    syncBackdropReady()
                    val attachListener = object : View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: View) = syncBackdropReady()
                        override fun onViewDetachedFromWindow(v: View) = syncBackdropReady()
                    }
                    val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                        syncBackdropReady()
                    }
                    backdropRoot.addOnAttachStateChangeListener(attachListener)
                    backdropRoot.addOnLayoutChangeListener(layoutListener)
                    onDispose {
                        backdropRoot.removeOnAttachStateChangeListener(attachListener)
                        backdropRoot.removeOnLayoutChangeListener(layoutListener)
                    }
                }
                DisposableEffect(this@apply, currentAccount, avatarVer) {
                    var active = true
                    val user = try {
                        MessagesController.getInstance(currentAccount)
                            .getUser(UserConfig.getInstance(currentAccount).getClientUserId())
                    } catch (_: Throwable) {
                        null
                    }
                    if (user == null) {
                        if (!renderState.disposed) {
                            avatarBitmapState.value = null
                        }
                        onDispose {
                            active = false
                        }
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
                                if (!active || renderState.disposed) return
                                val bmp = if (set) imageReceiver.bitmap else null
                                val next = copySafeImageBitmap(bmp)
                                    ?: renderAvatarFallback(avatarDrawable, sizePx)
                                if (active && !renderState.disposed) {
                                    avatarBitmapState.value = next
                                }
                            }
                        })
                        receiver.setForUserOrChat(user, avatarDrawable)
                        receiver.onAttachedToWindow()
                        val initial = copySafeImageBitmap(receiver.bitmap)
                            ?: renderAvatarFallback(avatarDrawable, sizePx)
                        if (active && !renderState.disposed && initial != null) {
                            avatarBitmapState.value = initial
                        }
                        onDispose {
                            active = false
                            try {
                                receiver.setDelegate(null)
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
                    val density = LocalDensity.current
                    val extraBottomDp = with(density) {
                        extraInsetState.intValue.toDp()
                    }
                    val expressiveMode = expressiveModeState.value
                    val fabFactor = if (expressiveMode) expressiveFabFactorState.floatValue.coerceIn(0f, 1f) else 0f
                    val startReserveDp = with(density) {
                        (expressiveLeftInsetState.floatValue * fabFactor).toDp()
                    }
                    val endReserveDp = with(density) {
                        (expressiveRightInsetState.floatValue * fabFactor).toDp()
                    }
                    val reservedHorizontalDp = (startReserveDp.value + endReserveDp.value)
                    val hideTitles = hideTitlesState.value
                    val boxWidthPx = remember { mutableIntStateOf(0) }
                    val screenWidthDp = LocalConfiguration.current.screenWidthDp
                    val availableWidthDp = if (boxWidthPx.intValue > 0) {
                        with(density) { boxWidthPx.intValue.toDp().value }
                    } else {
                        (screenWidthDp - 24f).coerceAtLeast(0f)
                    }
                    val entries = tabsState.value
                    val (itemWidth, selectedItemWidth) = remember(
                        hideTitles,
                        availableWidthDp.roundToInt(),
                        entries.size,
                        reservedHorizontalDp.roundToInt(),
                        expressiveMode,
                    ) {
                        computeItemWidths(hideTitles, availableWidthDp, entries.size, reservedHorizontalDp, expressiveMode)
                    }
                    val pillColor = remember(version, dark, scheme) {
                        currentGlassSurfaceTint(dark, scheme)
                    }
                    val unselectedContentColor = remember(version, dark, scheme, pillColor) {
                        currentGlassSurfaceContentColor(scheme, pillColor)
                    }
                    val selectedPillBase = remember(version, scheme) {
                        applyGlassTint(scheme.primary, 0.85f)
                    }
                    val selectedPillAlpha = (tintAlpha * 0.45f + 0.56f).coerceIn(0.68f, 0.96f)
                    val selectedPillColor = selectedPillBase.copy(alpha = selectedPillAlpha)
                    val selectedIconColor = remember(version, scheme, selectedPillBase) {
                        if (SolegramGlass.tintColor(null) != 0 && LiquidGlassConfig.glassTintAmount > 0) {
                            if (selectedPillBase.luminance() > 0.45f) Color(0xFF141416) else Color.White
                        } else {
                            scheme.onPrimary
                        }
                    }
                    val toolbarColors = GlassFloatingToolbarDefaults.colors(
                        toolbarContainerColor = pillColor,
                        toolbarContentColor = unselectedContentColor,
                        fabContainerColor = applyGlassTint(scheme.primary, 0.85f),
                        fabContentColor = selectedIconColor,
                    )
                    val dimProgress = speedDialDimState.floatValue.coerceIn(0f, 1f)
                    val scrimClick = speedDialScrimClickState.value
                    val scrimInteraction = remember { MutableInteractionSource() }
                    if (!loggedComposition) {
                        loggedComposition = true
                        FileLog.d(
                            "MaterialGlassTabsHost composed entries=${entries.size} hideTitles=$hideTitles extraBottomDp=$extraBottomDp expressive=$expressiveMode"
                        )
                    }
                    SideEffect {
                        if (!renderState.composedOnce) {
                            renderState.composedOnce = true
                        }
                        maybeNotifyReady()
                    }
                    val toolbarContent: @Composable GlassScope.() -> Unit = {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .onSizeChanged { size ->
                                    if (boxWidthPx.intValue != size.width) {
                                        boxWidthPx.intValue = size.width
                                    }
                                }
                                .padding(
                                    start = if (expressiveMode) startReserveDp else 0.dp,
                                    end = if (expressiveMode) endReserveDp else 0.dp,
                                    bottom = extraBottomDp,
                                ),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            if (entries.isNotEmpty()) {
                                Box(modifier = Modifier.wrapContentSize()) {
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
                                                onClick = {
                                                    if (!renderState.disposed) {
                                                        onTabClick.onClick(entry.index, entry.position)
                                                    }
                                                },
                                                onLongClick = if (onTabLongClick != null) {
                                                    {
                                                        if (!renderState.disposed) {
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
                                    if (dimProgress > 0.01f) {
                                        val pillVerticalPad = (GlassFloatingToolbarDefaults.ContainerHeight - GlassFloatingToolbarDefaults.PillHeight) / 2
                                        Box(
                                            modifier = Modifier
                                                .matchParentSize()
                                                .padding(vertical = pillVerticalPad)
                                                .clip(RoundedCornerShape(GlassFloatingToolbarDefaults.PillHeight / 2))
                                                .background(Color.Black.copy(alpha = (140f / 255f) * dimProgress))
                                                .clickable(
                                                    interactionSource = scrimInteraction,
                                                    indication = null,
                                                    onClick = {
                                                        if (!renderState.disposed) {
                                                            scrimClick?.run()
                                                        }
                                                    },
                                                ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (backdropReadyState.value) {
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
                                glassSource = glassSourceState.value,
                                glassSourceRoot = glassSourceRootState.value,
                            )
                            toolbarContent()
                        }
                    } else {
                        InlineGlass {
                            toolbarContent()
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
        val cleanup: () -> Unit = {
            wrapper.removeCallbacks(readyRunnable)
            wrapper.removeCallbacks(relayoutRunnable)
            wrapper.removeOnAttachStateChangeListener(wrapperAttachListener)
            wrapper.removeOnLayoutChangeListener(wrapperLayoutListener)
            composeView.removeOnLayoutChangeListener(composeViewLayoutListener)
        }
        return Controller(
            wrapper,
            composeView,
            parent,
            parentLayoutListener,
            backdropRoot,
            backdropReadyState,
            renderState,
            tabsState,
            selectedState,
            extraInsetState,
            hideTitlesState,
            accountState,
            avatarVersionState,
            themeVersionState,
            backdropTickState,
            expressiveLeftInsetState,
            expressiveRightInsetState,
            expressiveFabFactorState,
            expressiveModeState,
            speedDialDimState,
            speedDialScrimClickState,
            glassSourceState,
            glassSourceRootState,
            cleanup,
        )
    }

    private fun computeItemWidths(
        hideTitles: Boolean,
        availableWidthDp: Float,
        count: Int,
        reservedHorizontalDp: Float,
        expressiveMode: Boolean,
    ): Pair<Dp, Dp> {
        if (count <= 0) {
            return GlassFloatingToolbarDefaults.ItemWidth to GlassFloatingToolbarDefaults.SelectedItemWidth
        }
        val reservedDp = if (expressiveMode) reservedHorizontalDp.coerceAtLeast(0f) else 0f
        val maxRowDp = (availableWidthDp - reservedDp - 8f).coerceAtLeast(0f).toInt()
        val rowPaddingDp = 8 // PillContentPadding = 4.dp on each side
        val innerBudget = (maxRowDp - rowPaddingDp).coerceAtLeast(count)
        if (hideTitles) {
            val defaultBase = GlassFloatingToolbarDefaults.ItemWidth.value.roundToInt()
            val defaultSel = GlassFloatingToolbarDefaults.SelectedItemWidth.value.roundToInt()
            val defaultTotal = rowPaddingDp + (count - 1) * defaultBase + defaultSel
            if (defaultTotal <= maxRowDp) {
                return defaultBase.dp to defaultSel.dp
            }
            val desiredExtra = (defaultSel - defaultBase).coerceAtLeast(0)
            val maxExtra = (innerBudget / (count + 2)).coerceAtLeast(0).coerceAtMost((innerBudget - count * 24).coerceAtLeast(0))
            val extraSel = desiredExtra.coerceAtMost(maxExtra)
            val baseW = ((innerBudget - extraSel) / count).coerceIn(1, defaultBase)
            val selW = (baseW + extraSel).coerceAtMost(defaultSel)
            return baseW.dp to selW.dp
        }
        val desiredExtra = if (maxRowDp < 248) 6 else 12
        val maxExtra = (innerBudget / (count + 2)).coerceAtLeast(0).coerceAtMost((innerBudget - count * 24).coerceAtLeast(0))
        val extraSel = desiredExtra.coerceAtMost(maxExtra)
        val baseW = ((innerBudget - extraSel) / count).coerceIn(1, 74)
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
        0 -> MaterialGlassIcons.ChatBubble
        1 -> MaterialGlassIcons.Newspaper
        2 -> MaterialGlassIcons.People
        3 -> Icons.Filled.Settings
        4 -> Icons.Filled.Call
        5 -> Icons.Filled.Person
        6 -> MaterialGlassIcons.RssFeed
        else -> MaterialGlassIcons.ChatBubble
    }
}

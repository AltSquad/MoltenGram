package app.exteraless.glass

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.exteraless.appearance.AppearanceConfig
import com.google.android.material.color.utilities.Hct
import dev.supergooey.materialglass.components.GlassSplitButtonDefaults
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.sizedFor
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.NotificationCenter
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.LaunchActivity
import tw.nekomimi.nekogram.helpers.MonetHelper
import kotlin.math.abs
import kotlin.math.roundToInt

private inline fun <reified T> Context.findOwner(): T? {
    var ctx: Context? = this
    var depth = 0
    while (ctx != null && depth < 16) {
        if (ctx is T) return ctx
        ctx = (ctx as? ContextWrapper)?.baseContext
        depth++
    }
    return null
}

private inline fun <reified T> resolveComposeOwner(
    host: View,
    target: View,
    crossinline treeLookup: (View) -> T?,
): T? {
    treeLookup(target)?.let { return it }
    treeLookup(host)?.let { return it }
    host.context?.findOwner<T>()?.let { return it }
    target.context?.findOwner<T>()?.let { return it }
    AndroidUtilities.findActivity(host.context)?.let { if (it is T) return it }
    AndroidUtilities.findActivity(target.context)?.let { if (it is T) return it }
    val launch = LaunchActivity.instance
    if (launch != null && !launch.isDestroyed && launch is T) return launch
    return null
}

/**
 * Ensures [host]'s view tree AND its current window root (`host.rootView`) have a [LifecycleOwner]
 * (plus [SavedStateRegistryOwner] and [ViewModelStoreOwner] when available) before creating or
 * attaching a [androidx.compose.ui.platform.ComposeView]. Prevents crashes inside non-Activity
 * roots such as `StoryRecorder$WindowView`, `PhotoViewer`, `StoryViewer`, or plain
 * `Dialog`/`PopupWindow` trees even when [host] already had owners attached prior to reparenting.
 */
internal fun ensureComposeOwners(host: View): Boolean {
    val target = host.rootView ?: host
    val canAttachToTarget = target !== host || target is ViewGroup

    val lifecycleOwner = resolveComposeOwner<LifecycleOwner>(host, target) {
        it.findViewTreeLifecycleOwner()
    } ?: return false

    val savedStateOwner = resolveComposeOwner<SavedStateRegistryOwner>(host, target) {
        it.findViewTreeSavedStateRegistryOwner()
    }
    val viewModelStoreOwner = resolveComposeOwner<ViewModelStoreOwner>(host, target) {
        it.findViewTreeViewModelStoreOwner()
    }

    if (canAttachToTarget) {
        if (target.findViewTreeLifecycleOwner() == null) {
            target.setViewTreeLifecycleOwner(lifecycleOwner)
        }
        if (savedStateOwner != null && target.findViewTreeSavedStateRegistryOwner() == null) {
            target.setViewTreeSavedStateRegistryOwner(savedStateOwner)
        }
        if (viewModelStoreOwner != null && target.findViewTreeViewModelStoreOwner() == null) {
            target.setViewTreeViewModelStoreOwner(viewModelStoreOwner)
        }
    }

    return host.findViewTreeLifecycleOwner() != null && target.findViewTreeLifecycleOwner() != null
}

private fun measureDetachedAxis(spec: Int, lpSize: Int, suggestedMin: Int): Int {
    val mode = View.MeasureSpec.getMode(spec)
    val size = View.MeasureSpec.getSize(spec)
    return when (mode) {
        View.MeasureSpec.EXACTLY -> size
        View.MeasureSpec.AT_MOST -> {
            val desired = if (lpSize > 0) lpSize else suggestedMin
            minOf(desired, size)
        }
        else -> if (lpSize > 0) lpSize else suggestedMin
    }.coerceAtLeast(0)
}

internal fun measureDetachedSafely(
    view: View,
    widthMeasureSpec: Int,
    heightMeasureSpec: Int,
    suggestedMinW: Int,
    suggestedMinH: Int,
): Pair<Int, Int> {
    val lp = view.layoutParams
    val w = measureDetachedAxis(widthMeasureSpec, lp?.width ?: 0, suggestedMinW)
    val h = measureDetachedAxis(heightMeasureSpec, lp?.height ?: 0, suggestedMinH)
    return w to h
}

/**
 * Prevents `ActionBarLayout` swipe-back and `RecyclerListView` interception only during active
 * non-edge horizontal drags on an inline Compose control (both OFF -> ON and ON -> OFF), while
 * preserving left-edge back swipes, taps, and vertical list scrolling.
 */
internal class TouchLockFrameLayout(
    context: Context,
    private val releaseVertical: Boolean = true,
) : FrameLayout(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var isLeftEdgeDown = false
    private var lockedHorizontal = false
    private var releasedVertical = false

    val isLeftEdge: Boolean
        get() = isLeftEdgeDown

    private fun releaseParentLock() {
        lockedHorizontal = false
        releasedVertical = false
        isLeftEdgeDown = false
        parent?.requestDisallowInterceptTouchEvent(false)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                isLeftEdgeDown = ev.rawX < AndroidUtilities.dp(40f)
                lockedHorizontal = false
                releasedVertical = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isLeftEdgeDown) {
                    val dx = abs(ev.rawX - downX)
                    val dy = abs(ev.rawY - downY)
                    if (!lockedHorizontal && !releasedVertical) {
                        if (dx > touchSlop * 0.5f && dx >= dy) {
                            lockedHorizontal = true
                            parent?.requestDisallowInterceptTouchEvent(true)
                        } else if (releaseVertical && dy > touchSlop && dy > dx * 1.4f) {
                            releasedVertical = true
                            parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    } else if (lockedHorizontal) {
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                releaseParentLock()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (!isAttachedToWindow || windowToken == null || rootView?.isAttachedToWindow != true) {
            val (w, h) = measureDetachedSafely(
                this,
                widthMeasureSpec,
                heightMeasureSpec,
                suggestedMinimumWidth,
                suggestedMinimumHeight,
            )
            setMeasuredDimension(w, h)
            return
        }
        ensureComposeOwners(this)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onAttachedToWindow() {
        ensureComposeOwners(this)
        super.onAttachedToWindow()
        requestLayout()
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (GlassCaptureGuard.isCapturing) return
        super.dispatchDraw(canvas)
    }

    override fun onDetachedFromWindow() {
        releaseParentLock()
        super.onDetachedFromWindow()
    }
}

/**
 * Lightweight wrapper that skips drawing nested Compose glass hosts while a backdrop capture is
 * active on the current thread and ensures Compose view-tree owners on the window root before attach.
 */
internal open class GlassGuardFrameLayout(context: Context) : FrameLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (!isAttachedToWindow || windowToken == null || rootView?.isAttachedToWindow != true) {
            val (w, h) = measureDetachedSafely(
                this,
                widthMeasureSpec,
                heightMeasureSpec,
                suggestedMinimumWidth,
                suggestedMinimumHeight,
            )
            setMeasuredDimension(w, h)
            return
        }
        ensureComposeOwners(this)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onAttachedToWindow() {
        ensureComposeOwners(this)
        super.onAttachedToWindow()
        requestLayout()
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (GlassCaptureGuard.isCapturing) return
        super.dispatchDraw(canvas)
    }
}

/**
 * Thread-local depth counter re-entrancy guard shared by every [GlassCapturedBackdrop] and custom
 * overlay draw so capturing `viewPager` / `fragmentView` never recurses into nested Compose glass
 * hosts.
 */
object GlassCaptureGuard {
    private val depth = object : ThreadLocal<Int>() {
        override fun initialValue(): Int = 0
    }

    @JvmStatic
    @get:JvmName("isCapturing")
    val isCapturing: Boolean
        get() = (depth.get() ?: 0) > 0

    @JvmStatic
    fun enter() {
        depth.set((depth.get() ?: 0) + 1)
    }

    @JvmStatic
    fun exit() {
        val next = (depth.get() ?: 0) - 1
        depth.set(if (next > 0) next else 0)
    }
}

internal fun View.hasWindowBoundContent(maxDepth: Int = 6, maxNodes: Int = 96): Boolean {
    val visited = IntArray(1)
    fun scan(v: View, depth: Int): Boolean {
        if (visited[0]++ >= maxNodes || v.visibility != View.VISIBLE) return false
        if (v is WebView) return true
        if (depth >= maxDepth || v !is ViewGroup) return false
        for (i in 0 until v.childCount) {
            if (scan(v.getChildAt(i), depth + 1)) return true
        }
        return false
    }
    return scan(this, 0)
}

private class CapturedBitmapHolder {
    var bitmap: Bitmap? = null
    var imageBitmap: ImageBitmap? = null
    var offsetX: Float = 0f
    var offsetY: Float = 0f
}

/**
 * Captures the cropped region behind [hostView] (optionally offset by [offsetX]/[offsetY] in
 * [hostView]'s coordinates) from [backdropRoot] into a downscaled software [Bitmap] (`ARGB_8888`,
 * scaled by [scale] and capped to [maxDimensionPx] on the longest edge).
 *
 * Never draws [backdropRoot] directly into Compose's hardware `RecordingCanvas`; wraps allocation,
 * erasing, and drawing inside [GlassCaptureGuard] + `try/catch (Throwable)` for `HARDWARE` bitmap
 * and OOM safety. Returns `null` if capture is skipped or fails.
 */
@JvmOverloads
fun captureBackdropRegionBitmap(
    hostView: View,
    backdropRoot: View?,
    regionWidthPx: Int = hostView.width,
    regionHeightPx: Int = hostView.height,
    reuse: Bitmap? = null,
    scale: Float = 0.5f,
    maxDimensionPx: Int = 720,
    eraseColor: Int = AndroidColor.TRANSPARENT,
    offsetX: Float = 0f,
    offsetY: Float = 0f,
    locHost: IntArray = IntArray(2),
    locRoot: IntArray = IntArray(2),
): Bitmap? {
    val root = backdropRoot ?: return null
    if (GlassCaptureGuard.isCapturing
        || root === hostView
        || root.visibility != View.VISIBLE
        || !root.isAttachedToWindow
        || !hostView.isAttachedToWindow
        || hostView.rootView == null
        || !hostView.rootView.isAttachedToWindow
        || root.width <= 0
        || root.height <= 0
        || regionWidthPx <= 0
        || regionHeightPx <= 0
        || root.hasWindowBoundContent()
    ) {
        return null
    }
    val safeScale = scale.coerceIn(0.1f, 1.0f)
    val safeMax = maxDimensionPx.coerceIn(64, 1024)
    val rawW = (regionWidthPx * safeScale).roundToInt().coerceAtLeast(1)
    val rawH = (regionHeightPx * safeScale).roundToInt().coerceAtLeast(1)
    val maxRaw = maxOf(rawW, rawH)
    val fit = if (maxRaw > safeMax) safeMax.toFloat() / maxRaw.toFloat() else 1f
    val bw = (rawW * fit).roundToInt().coerceAtLeast(1)
    val bh = (rawH * fit).roundToInt().coerceAtLeast(1)
    val sx = bw.toFloat() / regionWidthPx.toFloat()
    val sy = bh.toFloat() / regionHeightPx.toFloat()

    var allocated = false
    val bitmap = if (reuse != null
        && !reuse.isRecycled
        && reuse.isMutable
        && reuse.config == Bitmap.Config.ARGB_8888
        && reuse.width == bw
        && reuse.height == bh
    ) {
        reuse
    } else {
        try {
            allocated = true
            Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        } catch (_: Throwable) {
            return null
        }
    }

    hostView.getLocationInWindow(locHost)
    root.getLocationInWindow(locRoot)
    val dx = (locRoot[0] - locHost[0]).toFloat() - offsetX
    val dy = (locRoot[1] - locHost[1]).toFloat() - offsetY

    GlassCaptureGuard.enter()
    val canvas = Canvas(bitmap)
    val saveCount = canvas.save()
    return try {
        bitmap.eraseColor(eraseColor)
        canvas.scale(sx, sy)
        canvas.translate(dx, dy)
        root.draw(canvas)
        bitmap
    } catch (_: Throwable) {
        if (allocated && !bitmap.isRecycled) {
            bitmap.recycle()
        }
        null
    } finally {
        canvas.restoreToCount(saveCount)
        GlassCaptureGuard.exit()
    }
}

/**
 * Draws the live clipped pixels of [backdropRoot] into a [GlassScope]'s content layer over a
 * live theme background using an offscreen downscaled software [Bitmap] via
 * [captureBackdropRegionBitmap], avoiding nested RenderEffects, recursion, and direct
 * `root.draw(nativeCanvas)` on Compose's `RecordingCanvas`.
 *
 * When neither [fallbackColorProvider] nor [fallbackColor] is specified, reads
 * `Theme.getColor(Theme.key_windowBackgroundWhite)` freshly inside `drawBehind` on every frame.
 */
@Composable
fun GlassScope.GlassCapturedBackdrop(
    hostView: View,
    backdropRoot: View?,
    modifier: Modifier = Modifier,
    fallbackColor: Int? = null,
    fallbackColorProvider: (() -> Int)? = null,
    captureScale: Float = 0.5f,
    maxDimensionPx: Int = 720,
    eraseColor: Int = AndroidColor.TRANSPARENT,
) {
    val locView = remember { IntArray(2) }
    val locRoot = remember { IntArray(2) }
    val holder = remember(hostView, backdropRoot) { CapturedBitmapHolder() }
    DisposableEffect(holder) {
        onDispose {
            holder.imageBitmap = null
            holder.bitmap = null
        }
    }
    Spacer(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                holder.offsetX = pos.x
                holder.offsetY = pos.y
            }
            .drawBehind {
                val bg = fallbackColorProvider?.invoke()
                    ?: fallbackColor
                    ?: Theme.getColor(Theme.key_windowBackgroundWhite)
                drawRect(Color(bg))
                val widthPx = size.width.roundToInt()
                val heightPx = size.height.roundToInt()
                if (widthPx <= 0 || heightPx <= 0) return@drawBehind
                val bmp = captureBackdropRegionBitmap(
                    hostView = hostView,
                    backdropRoot = backdropRoot,
                    regionWidthPx = widthPx,
                    regionHeightPx = heightPx,
                    reuse = holder.bitmap,
                    scale = captureScale,
                    maxDimensionPx = maxDimensionPx,
                    eraseColor = eraseColor,
                    offsetX = holder.offsetX,
                    offsetY = holder.offsetY,
                    locHost = locView,
                    locRoot = locRoot,
                ) ?: return@drawBehind
                if (bmp !== holder.bitmap || holder.imageBitmap == null) {
                    holder.bitmap = bmp
                    holder.imageBitmap = bmp.asImageBitmap()
                }
                val img = holder.imageBitmap ?: return@drawBehind
                drawImage(
                    image = img,
                    dstSize = IntSize(widthPx, heightPx),
                    filterQuality = FilterQuality.Low,
                )
            },
    )
}

@Composable
internal fun rememberGlassConfigVersion(): Int {
    var ver by remember { mutableIntStateOf(LiquidGlassConfig.version) }
    DisposableEffect(Unit) {
        val listener = LiquidGlassConfig.Listener {
            ver++
        }
        val themeDelegate = object : NotificationCenter.NotificationCenterDelegate {
            override fun didReceivedNotification(id: Int, account: Int, vararg args: Any?) {
                if (id == NotificationCenter.didSetNewTheme) {
                    ver++
                }
            }
        }
        LiquidGlassConfig.addListener(listener)
        NotificationCenter.getGlobalInstance().addObserver(themeDelegate, NotificationCenter.didSetNewTheme)
        onDispose {
            LiquidGlassConfig.removeListener(listener)
            NotificationCenter.getGlobalInstance().removeObserver(themeDelegate, NotificationCenter.didSetNewTheme)
        }
    }
    return ver
}

internal fun currentGlassAppearance(height: Dp, isSwitch: Boolean = false): GlassAppearance {
    val base = (if (isSwitch) GlassSplitButtonDefaults.Appearance else GlassAppearance()).sizedFor(height)
    val bevelScale = LiquidGlassConfig.materialGlassBevelScale().coerceIn(0.4f, 2.0f)
    val refractionScale = (LiquidGlassConfig.glassRefraction.coerceIn(0, 300) / 85f).coerceIn(0f, 3.0f)
    val dispersionScale = (LiquidGlassConfig.glassDispersion.coerceIn(0, 100) / 38f).coerceIn(0f, 2.65f)
    val blurDp = LiquidGlassConfig.materialGlassBlurDp().coerceIn(0f, 14f).dp
    val rimScale = LiquidGlassConfig.materialGlassRimScale().coerceIn(0f, 1.5f)
    val rimCap = rimScale.coerceAtMost(1.25f)
    val ior = (LiquidGlassConfig.glassIndex.coerceIn(101, 300) / 100f)
    val minBevel = minOf(base.bevelWidth, 2.dp)
    val maxBevel = maxOf(base.bevelWidth, height * 0.45f)
    val maxExtrusion = maxOf(base.extrusion, 12.dp)
    return base.copy(
        bevelWidth = (base.bevelWidth * bevelScale).coerceIn(minBevel, maxBevel),
        extrusion = (base.extrusion * bevelScale).coerceIn(1.dp, maxExtrusion),
        strength = (base.strength * refractionScale).coerceIn(0f, 240f),
        aberration = (base.aberration * dispersionScale).coerceIn(0f, 80f),
        blurRadius = blurDp,
        rimStrength = rimScale,
        rimFloor = if (rimScale > 0.001f) 0.15f * rimCap else 0f,
        shadeStrength = 0.45f * rimCap,
        ior = ior,
    )
}

internal fun currentGlassTintAlpha(showcaseDefault: Float = 0.75f): Float {
    val opacity = LiquidGlassConfig.glassOpacity.coerceIn(0, 100).toFloat()
    val baseAlpha = when {
        opacity <= 16f -> 0.10f + (opacity / 16f) * 0.08f
        opacity <= 38f -> 0.18f + ((opacity - 16f) / 22f) * 0.20f
        opacity <= 82f -> 0.38f + ((opacity - 38f) / 44f) * 0.38f
        else -> 0.76f + ((opacity - 82f) / 18f) * 0.12f
    }
    val scale = showcaseDefault.coerceAtLeast(0f) / 0.75f
    return (baseAlpha * scale).coerceIn(0.10f, 0.88f)
}

internal fun applyGlassTint(base: Color, amountScale: Float = 1f): Color {
    val tintColor = SolegramGlass.tintColor(null)
    val rawAmount = LiquidGlassConfig.glassTintAmount
    if (tintColor == 0 || rawAmount <= 0 || amountScale <= 0f) {
        return base
    }
    val norm = (rawAmount / 60f).coerceIn(0f, 1f)
    val amount = ((0.14f + 0.71f * norm) * amountScale).coerceIn(0f, 0.90f)
    return lerp(
        base.copy(alpha = 1f),
        Color(tintColor or 0xFF000000.toInt()),
        amount,
    ).copy(alpha = base.alpha)
}

internal fun currentGlassSurfaceTint(dark: Boolean, scheme: ColorScheme): Color =
    applyGlassTint(scheme.primaryContainer)

internal fun currentGlassSurfaceContentColor(scheme: ColorScheme, containerColor: Color): Color {
    val tintColor = SolegramGlass.tintColor(null)
    if (tintColor != 0 && LiquidGlassConfig.glassTintAmount > 0) {
        return if (containerColor.luminance() > 0.40f) Color(0xFF141416) else Color.White
    }
    return scheme.onPrimaryContainer
}

internal fun currentGlassNeutralSurfaceTint(dark: Boolean, scheme: ColorScheme): Color {
    val base = if (dark) scheme.surfaceContainerHigh else lerp(Color.White, scheme.surfaceContainerHighest, 0.35f)
    return applyGlassTint(base)
}

internal fun currentGlassNeutralContentColor(dark: Boolean, scheme: ColorScheme, containerColor: Color): Color {
    val tintColor = SolegramGlass.tintColor(null)
    if (tintColor != 0 && LiquidGlassConfig.glassTintAmount > 0) {
        return if (containerColor.luminance() > 0.40f) Color(0xFF141416) else Color.White
    }
    return if (dark) scheme.onSurface else scheme.onSurfaceVariant
}

private fun resolveTelegramAccentColor(): Int {
    var accent = Theme.getColor(Theme.key_featuredStickers_addButton)
    if (accent == 0) accent = Theme.getColor(Theme.key_chats_actionBackground)
    if (accent == 0) accent = Theme.getColor(Theme.key_switchTrackChecked)
    if (accent == 0) accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4)
    return accent
}

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MoltenMaterialGlassTheme(
    version: Int = rememberGlassConfigVersion(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val dark = Theme.isCurrentThemeDark()
    val activeTheme = Theme.getActiveTheme()
    val useMonet = activeTheme != null && activeTheme.isMonet()
    val monetPaletteStyle = if (useMonet) AppearanceConfig.monetPaletteStyle() else AppearanceConfig.MONET_PALETTE_FIDELITY
    val monetContrast = if (useMonet) AppearanceConfig.monetContrastLevel() else AppearanceConfig.MONET_CONTRAST_STANDARD
    val customMonetSeed = if (useMonet) MonetHelper.getCustomSeedColor() else 0
    val accentInt = resolveTelegramAccentColor()
    val colorScheme = remember(version, dark, useMonet, monetPaletteStyle, monetContrast, customMonetSeed, accentInt, context) {
        if (useMonet) {
            val useCustomScheme = monetPaletteStyle != AppearanceConfig.MONET_PALETTE_FOLLOW_THEME ||
                monetContrast != AppearanceConfig.MONET_CONTRAST_STANDARD ||
                (customMonetSeed and 0xFFFFFF) != 0
            if (useCustomScheme) {
                val effectiveStyle = if (monetPaletteStyle == AppearanceConfig.MONET_PALETTE_FOLLOW_THEME) {
                    AppearanceConfig.MONET_PALETTE_TONAL_SPOT
                } else {
                    monetPaletteStyle
                }
                val seed = Color(MonetHelper.getSystemMonetSeed() or 0xFF000000.toInt())
                buildMoltenColorScheme(
                    seed = seed,
                    dark = dark,
                    paletteStyle = effectiveStyle,
                    contrastLevel = AppearanceConfig.monetContrastLevelDouble(),
                )
            } else {
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
        } else {
            val seed = if (accentInt != 0) Color(accentInt or 0xFF000000.toInt()) else Color(0xFF4CAF50)
            buildMoltenColorScheme(
                seed = seed,
                dark = dark,
                paletteStyle = AppearanceConfig.MONET_PALETTE_FIDELITY,
                contrastLevel = 0.0,
            )
        }
    }
    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides MaterialTheme.colorScheme.onSurface,
            content = content,
        )
    }
}

private fun buildMoltenColorScheme(
    seed: Color,
    dark: Boolean,
    paletteStyle: Int = AppearanceConfig.MONET_PALETTE_FIDELITY,
    contrastLevel: Double = 0.0,
): ColorScheme {
    val s = AppearanceConfig.createDynamicScheme(
        paletteStyle,
        Hct.fromInt(seed.toArgb() or 0xFF000000.toInt()),
        dark,
        contrastLevel,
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

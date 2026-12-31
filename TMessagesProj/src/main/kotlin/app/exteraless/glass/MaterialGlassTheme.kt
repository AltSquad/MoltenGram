package app.exteraless.glass

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.TextureView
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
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
import org.telegram.utils.glass.source.GlassSourceRenderNode
import tw.nekomimi.nekogram.helpers.MonetHelper
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicLong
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

/**
 * Tuning and explicit invalidation hooks for [GlassCapturedBackdrop]'s throttled backdrop capture.
 *
 * Captures are coalesced behind a per-backdrop throttle, so frequent host invalidations (for
 * example `invalidateBackdropSoft()` called every 16 ms while scrolling) refresh the cached bitmap
 * at most about once per [throttleIntervalMs] instead of triggering a full software capture for
 * every drawn frame. Hosts that know the backdrop content changed can call [invalidate] to request
 * a refresh on the next draw; that request is still rate-limited by the same throttle window.
 */
object GlassBackdropCapture {
    /** Minimum time between two capture attempts for the same [GlassCapturedBackdrop]. */
    @Volatile
    @JvmField
    var throttleIntervalMs: Long = 32L

    /**
     * Maximum age of a cached capture before the next draw refreshes it even when no size, offset,
     * theme or explicit invalidation signal changed. Keeps live backdrop content (scrolling lists,
     * animated media) reasonably fresh while staying well below one capture per frame.
     */
    @Volatile
    @JvmField
    var cacheTtlMs: Long = 250L

    /**
     * How long [captureBackdropRegionBitmap] may reuse a [hasWindowBoundContent] scan result for
     * the same backdrop root. Set to `0` (or less) to rescan on every capture.
     */
    @Volatile
    @JvmField
    var contentScanTtlMs: Long = 300L

    private val globalEpochCounter = AtomicLong(0L)
    private val hostEpochCounters = WeakHashMap<View, Long>()

    /**
     * Requests a recapture for every [GlassCapturedBackdrop] on its next draw (throttled). Also
     * drops cached [hasWindowBoundContent] scan results.
     */
    @JvmStatic
    fun invalidateAll() {
        globalEpochCounter.incrementAndGet()
        WindowBoundContentScanCache.clear()
    }

    /**
     * Requests a recapture for the [GlassCapturedBackdrop] hosted by [hostView] on its next draw
     * (throttled). Passing `null` is equivalent to [invalidateAll]. Safe to call from any
     * host-side invalidation hook, including very frequent ones.
     */
    @JvmStatic
    fun invalidate(hostView: View?) {
        if (hostView == null) {
            invalidateAll()
            return
        }
        synchronized(hostEpochCounters) {
            hostEpochCounters[hostView] = (hostEpochCounters[hostView] ?: 0L) + 1L
        }
    }

    internal fun globalEpoch(): Long = globalEpochCounter.get()

    internal fun hostEpoch(hostView: View): Long = synchronized(hostEpochCounters) {
        hostEpochCounters[hostView] ?: 0L
    }
}

private val backdropTransformScratch = object : ThreadLocal<FloatArray>() {
    override fun initialValue(): FloatArray = FloatArray(4)
}

private val windowBoundContentScanScratch = object : ThreadLocal<IntArray>() {
    override fun initialValue(): IntArray = IntArray(1)
}

private fun scanWindowBoundContent(
    view: View,
    depth: Int,
    maxDepth: Int,
    maxNodes: Int,
    visited: IntArray,
): Boolean {
    if (visited[0]++ >= maxNodes || view.visibility != View.VISIBLE) return false
    if (view is WebView || view is SurfaceView || view is TextureView) return true
    if (depth >= maxDepth || view !is ViewGroup) return false
    val childCount = view.childCount
    for (i in 0 until childCount) {
        val child = view.getChildAt(i) ?: continue
        if (scanWindowBoundContent(child, depth + 1, maxDepth, maxNodes, visited)) return true
    }
    return false
}

internal fun View.hasWindowBoundContent(maxDepth: Int = 6, maxNodes: Int = 96): Boolean {
    val visited = windowBoundContentScanScratch.get() ?: IntArray(1)
    visited[0] = 0
    return scanWindowBoundContent(this, 0, maxDepth, maxNodes, visited)
}

/**
 * Short-lived cache for [hasWindowBoundContent] scans performed by [captureBackdropRegionBitmap].
 * Backdrop roots rarely change their WebView membership, so a brief TTL removes repeated
 * depth-limited tree walks from the capture path while keeping the safety guard effective.
 * Guarded by its own monitor because [GlassBackdropCapture.invalidateAll] may be called from any
 * thread.
 */
private object WindowBoundContentScanCache {
    private class Entry(val result: Boolean, val timestampMs: Long)

    private val entries = WeakHashMap<View, Entry>()

    fun hasWindowBoundContent(root: View): Boolean {
        val now = SystemClock.uptimeMillis()
        val ttlMs = GlassBackdropCapture.contentScanTtlMs
        if (ttlMs > 0L) {
            synchronized(entries) {
                val cached = entries[root]
                if (cached != null) {
                    val age = now - cached.timestampMs
                    if (age >= 0L && age < ttlMs) return cached.result
                }
            }
        }
        val result = root.hasWindowBoundContent()
        synchronized(entries) {
            entries[root] = Entry(result, now)
        }
        return result
    }

    fun clear() {
        synchronized(entries) {
            entries.clear()
        }
    }
}

private const val GLASS_CAPTURE_OFFSET_EPSILON_PX = 0.5f

private class CapturedBitmapHolder {
    var bitmap: Bitmap? = null
    var imageBitmap: ImageBitmap? = null

    /** Latest position of the glass region inside the Compose root, in pixels. */
    var offsetX: Float = 0f
    var offsetY: Float = 0f

    /** Region geometry, offset and capture parameters the cached bitmap was captured with. */
    var capturedOffsetX: Float = 0f
    var capturedOffsetY: Float = 0f
    var capturedWidth: Int = 0
    var capturedHeight: Int = 0
    var capturedScale: Float = Float.NaN
    var capturedMaxDimension: Int = -1
    var capturedEraseColor: Int = 0
    var capturedConfigVersion: Int = Int.MIN_VALUE
    var capturedGlobalEpoch: Long = Long.MIN_VALUE
    var capturedHostEpoch: Long = Long.MIN_VALUE

    /** Uptime of the last capture attempt (successful or not) and of the last successful one. */
    var lastAttemptMs: Long = 0L
    var lastSuccessMs: Long = 0L

    /** Draw-phase state read by `drawBehind` to turn a coalesced invalidation into a redraw. */
    val redrawState = mutableIntStateOf(0)

    /** Set when a throttled draw scheduled a trailing redraw, so that redraw always recaptures. */
    var pendingCaptureOnRedraw: Boolean = false

    private var pendingRedraw: Runnable? = null
    private var pendingRedrawHost: View? = null

    fun hasCachedImage(): Boolean =
        bitmap != null &&
            imageBitmap != null &&
            capturedWidth > 0 &&
            capturedHeight > 0

    fun scheduleRedraw(hostView: View, delayMs: Long) {
        if (pendingRedraw != null && pendingRedrawHost === hostView) return
        cancelPendingRedraw()
        val runnable = Runnable {
            pendingRedraw = null
            pendingRedrawHost = null
            if (hostView.isAttachedToWindow) {
                redrawState.intValue = redrawState.intValue + 1
            }
        }
        pendingRedraw = runnable
        pendingRedrawHost = hostView
        try {
            hostView.postDelayed(runnable, delayMs.coerceAtLeast(1L))
        } catch (_: Throwable) {
            pendingRedraw = null
            pendingRedrawHost = null
        }
    }

    fun cancelPendingRedraw() {
        val runnable = pendingRedraw
        val host = pendingRedrawHost
        pendingRedraw = null
        pendingRedrawHost = null
        if (runnable != null && host != null) {
            try {
                host.removeCallbacks(runnable)
            } catch (_: Throwable) {
            }
        }
    }

    fun release() {
        cancelPendingRedraw()
        pendingCaptureOnRedraw = false
        bitmap = null
        imageBitmap = null
        capturedOffsetX = 0f
        capturedOffsetY = 0f
        capturedWidth = 0
        capturedHeight = 0
        capturedScale = Float.NaN
        capturedMaxDimension = -1
        capturedEraseColor = 0
        capturedConfigVersion = Int.MIN_VALUE
        capturedGlobalEpoch = Long.MIN_VALUE
        capturedHostEpoch = Long.MIN_VALUE
        lastAttemptMs = 0L
        lastSuccessMs = 0L
    }
}

private fun computeBackdropTransform(
    hostView: View,
    root: View,
    offsetX: Float,
    offsetY: Float,
    locHost: IntArray,
    locRoot: IntArray,
    out: FloatArray,
) {
    hostView.getLocationInWindow(locHost)
    root.getLocationInWindow(locRoot)
    var rootScaleX = 1f
    var rootScaleY = 1f
    var cur: View? = root
    while (cur != null) {
        rootScaleX *= cur.scaleX
        rootScaleY *= cur.scaleY
        cur = cur.parent as? View
    }
    if (abs(rootScaleX) < 0.01f) rootScaleX = 1f
    if (abs(rootScaleY) < 0.01f) rootScaleY = 1f

    var hostScaleX = 1f
    var hostScaleY = 1f
    cur = hostView
    while (cur != null) {
        hostScaleX *= cur.scaleX
        hostScaleY *= cur.scaleY
        cur = cur.parent as? View
    }
    if (abs(hostScaleX) < 0.01f) hostScaleX = 1f
    if (abs(hostScaleY) < 0.01f) hostScaleY = 1f

    val relScaleX = hostScaleX / rootScaleX
    val relScaleY = hostScaleY / rootScaleY
    out[0] = relScaleX
    out[1] = relScaleY
    out[2] = (locRoot[0] - locHost[0]).toFloat() / rootScaleX - offsetX * relScaleX
    out[3] = (locRoot[1] - locHost[1]).toFloat() / rootScaleY - offsetY * relScaleY
}

/**
 * Captures the cropped region behind [hostView] (optionally offset by [offsetX]/[offsetY] in
 * [hostView]'s coordinates) from [backdropRoot] into a downscaled software [Bitmap] (`ARGB_8888`,
 * scaled by [scale] and capped to [maxDimensionPx] on the longest edge).
 *
 * Never draws [backdropRoot] directly into Compose's hardware `RecordingCanvas`; wraps allocation,
 * erasing, and drawing inside [GlassCaptureGuard] + `try/catch (Throwable)` for `HARDWARE` bitmap
 * and OOM safety. Returns `null` if capture is skipped or fails.
 *
 * Callers that draw per frame should cache the returned bitmap (see [GlassCapturedBackdrop], which
 * throttles captures via [GlassBackdropCapture]); this function itself always captures when its
 * preconditions hold. [hasWindowBoundContent] scans are cached briefly in
 * [WindowBoundContentScanCache] so repeated calls stay cheap while the WebView guard remains
 * effective.
 */
@JvmOverloads
fun captureBackdropRegionBitmap(
    hostView: View,
    backdropRoot: View?,
    regionWidthPx: Int = hostView.width,
    regionHeightPx: Int = hostView.height,
    reuse: Bitmap? = null,
    scale: Float = 0.65f,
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
        || !root.isAttachedToWindow
        || !hostView.isAttachedToWindow
        || !root.isShown
        || !hostView.isShown
        || root.windowVisibility != View.VISIBLE
        || hostView.windowVisibility != View.VISIBLE
        || hostView.rootView == null
        || hostView.rootView?.isAttachedToWindow != true
        || root.width <= 0
        || root.height <= 0
        || regionWidthPx <= 0
        || regionHeightPx <= 0
        || WindowBoundContentScanCache.hasWindowBoundContent(root)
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

    val hostLoc = if (locHost.size >= 2) locHost else IntArray(2)
    val rootLoc = if (locRoot.size >= 2) locRoot else IntArray(2)

    GlassCaptureGuard.enter()
    var canvas: Canvas? = null
    var saveCount = 0
    var saved = false
    return try {
        val transform = backdropTransformScratch.get() ?: FloatArray(4)
        computeBackdropTransform(
            hostView = hostView,
            root = root,
            offsetX = offsetX,
            offsetY = offsetY,
            locHost = hostLoc,
            locRoot = rootLoc,
            out = transform,
        )
        val relScaleX = transform[0]
        val relScaleY = transform[1]
        val dx = transform[2]
        val dy = transform[3]
        val effSx = sx / relScaleX
        val effSy = sy / relScaleY
        val target = Canvas(bitmap)
        canvas = target
        saveCount = target.save()
        saved = true
        bitmap.eraseColor(eraseColor)
        target.scale(effSx, effSy)
        target.translate(dx, dy)
        root.draw(target)
        bitmap
    } catch (_: Throwable) {
        if (allocated && !bitmap.isRecycled) {
            try {
                bitmap.recycle()
            } catch (_: Throwable) {
            }
        }
        null
    } finally {
        val target = canvas
        if (target != null && saved) {
            try {
                target.restoreToCount(saveCount)
            } catch (_: Throwable) {
            }
        }
        GlassCaptureGuard.exit()
    }
}

/**
 * Draws the live clipped pixels of [backdropRoot] into a [GlassScope]'s content layer over a
 * live theme background using an offscreen downscaled software [Bitmap] via
 * [captureBackdropRegionBitmap], avoiding nested RenderEffects, recursion, and direct
 * `root.draw(nativeCanvas)` on Compose's `RecordingCanvas`.
 *
 * The captured [ImageBitmap] is cached across draws and reused while the region size, region
 * offset, capture parameters and theme/config version stay unchanged. Captures are rate-limited
 * by [GlassBackdropCapture.throttleIntervalMs] and considered stale after
 * [GlassBackdropCapture.cacheTtlMs], so hosts that invalidate on every frame (for example
 * `invalidateBackdropSoft()` every 16 ms) refresh the backdrop at most about once per throttle
 * window instead of triggering a full software capture for every drawn frame. A throttled
 * invalidation (size/offset shift) is coalesced into one deferred redraw at the end of the
 * throttle window. Hosts can also request a (throttled) refresh through
 * [GlassBackdropCapture.invalidate].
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
    captureScale: Float = 0.65f,
    maxDimensionPx: Int = 720,
    eraseColor: Int = AndroidColor.TRANSPARENT,
    glassSource: GlassSourceRenderNode? = null,
    glassSourceRoot: View? = null,
) {
    val locView = remember { IntArray(2) }
    val locRoot = remember { IntArray(2) }
    val transformScratch = remember { FloatArray(4) }
    val holder = remember(hostView, backdropRoot) { CapturedBitmapHolder() }
    val sourceVersion = remember(glassSource) {
        mutableLongStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && glassSource != null) {
                glassSource.invalidationVersion
            } else {
                0L
            },
        )
    }
    val configVersion = rememberGlassConfigVersion()
    val configVersionState = rememberUpdatedState(configVersion)
    DisposableEffect(holder) {
        onDispose {
            holder.release()
        }
    }
    DisposableEffect(glassSource, hostView) {
        val source = glassSource
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || source == null) {
            onDispose {}
        } else {
            sourceVersion.longValue = source.invalidationVersion
            val listener = Runnable {
                val next = source.invalidationVersion
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    sourceVersion.longValue = next
                } else {
                    hostView.post {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            sourceVersion.longValue = source.invalidationVersion
                        }
                    }
                }
            }
            source.addInvalidationListener(listener)
            onDispose {
                source.removeInvalidationListener(listener)
            }
        }
    }
    Spacer(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                val moved = abs(holder.offsetX - pos.x) >= GLASS_CAPTURE_OFFSET_EPSILON_PX ||
                    abs(holder.offsetY - pos.y) >= GLASS_CAPTURE_OFFSET_EPSILON_PX
                holder.offsetX = pos.x
                holder.offsetY = pos.y
                // A pure move may not invalidate this draw node on its own; nudge one throttled
                // redraw so the cached region is recaptured for the new offset.
                if (moved && holder.hasCachedImage()) {
                    holder.scheduleRedraw(hostView, 0L)
                } else if (moved && glassSource != null) {
                    holder.redrawState.intValue = holder.redrawState.intValue + 1
                }
            }
            .drawBehind {
                // Draw-phase snapshot reads: theme/config changes and deferred redraw requests
                // invalidate only this draw node (no recomposition, no per-frame allocation).
                val version = configVersionState.value
                @Suppress("UNUSED_EXPRESSION")
                holder.redrawState.intValue
                @Suppress("UNUSED_EXPRESSION")
                sourceVersion.longValue
                val bg = fallbackColorProvider?.invoke()
                    ?: fallbackColor
                    ?: Theme.getColor(Theme.key_windowBackgroundWhite)
                drawRect(Color(bg))
                val widthPx = size.width.roundToInt()
                val heightPx = size.height.roundToInt()
                if (widthPx <= 0 || heightPx <= 0) return@drawBehind
                val root = backdropRoot ?: return@drawBehind

                // Fast GPU RenderNode path (API 34+): zero software Bitmap copies, zero 32ms throttle.
                val source = glassSource
                val sourceRoot = glassSourceRoot ?: root
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
                    && source != null
                    && !GlassCaptureGuard.isCapturing
                    && !source.inRecording()
                    && sourceRoot !== hostView
                    && sourceRoot.isAttachedToWindow
                    && hostView.isAttachedToWindow
                    && sourceRoot.width > 0
                    && sourceRoot.height > 0
                ) {
                    var drewGpu = false
                    drawIntoCanvas { canvas ->
                        val nc = canvas.nativeCanvas
                        if (!nc.isHardwareAccelerated) {
                            return@drawIntoCanvas
                        }
                        GlassCaptureGuard.enter()
                        val saveCount = nc.save()
                        try {
                            computeBackdropTransform(
                                hostView = hostView,
                                root = sourceRoot,
                                offsetX = holder.offsetX,
                                offsetY = holder.offsetY,
                                locHost = locView,
                                locRoot = locRoot,
                                out = transformScratch,
                            )
                            val relScaleX = transformScratch[0]
                            val relScaleY = transformScratch[1]
                            val dx = transformScratch[2]
                            val dy = transformScratch[3]
                            val srcLeft = (-dx).coerceIn(0f, sourceRoot.width.toFloat())
                            val srcTop = (-dy).coerceIn(0f, sourceRoot.height.toFloat())
                            val srcRight = (size.width * relScaleX - dx).coerceIn(0f, sourceRoot.width.toFloat())
                            val srcBottom = (size.height * relScaleY - dy).coerceIn(0f, sourceRoot.height.toFloat())
                            if (srcRight <= srcLeft || srcBottom <= srcTop) {
                                return@drawIntoCanvas
                            }
                            nc.clipRect(0f, 0f, size.width, size.height)
                            if (abs(relScaleX - 1f) > 0.001f || abs(relScaleY - 1f) > 0.001f) {
                                nc.scale(1f / relScaleX, 1f / relScaleY)
                            }
                            nc.translate(dx, dy)
                            drewGpu = source.drawSharp(nc, srcLeft, srcTop, srcRight, srcBottom)
                        } catch (_: Throwable) {
                            drewGpu = false
                        } finally {
                            try {
                                nc.restoreToCount(saveCount)
                            } catch (_: Throwable) {
                            }
                            GlassCaptureGuard.exit()
                        }
                    }
                    if (drewGpu) {
                        return@drawBehind
                    }
                }

                val now = SystemClock.uptimeMillis()
                val offX = holder.offsetX
                val offY = holder.offsetY
                val globalEpoch = GlassBackdropCapture.globalEpoch()
                val hostEpoch = GlassBackdropCapture.hostEpoch(hostView)
                val hasImage = holder.hasCachedImage()
                val paramsChanged = holder.capturedScale != captureScale ||
                    holder.capturedMaxDimension != maxDimensionPx ||
                    holder.capturedEraseColor != eraseColor
                val versionChanged = holder.capturedConfigVersion != version
                val epochChanged = holder.capturedGlobalEpoch != globalEpoch ||
                    holder.capturedHostEpoch != hostEpoch
                val sizeChanged = holder.capturedWidth != widthPx ||
                    holder.capturedHeight != heightPx
                val offsetChanged = abs(holder.capturedOffsetX - offX) >= GLASS_CAPTURE_OFFSET_EPSILON_PX ||
                    abs(holder.capturedOffsetY - offY) >= GLASS_CAPTURE_OFFSET_EPSILON_PX
                val dirty = epochChanged || sizeChanged || offsetChanged

                val throttleMs = GlassBackdropCapture.throttleIntervalMs.coerceAtLeast(0L)
                val ttlMs = GlassBackdropCapture.cacheTtlMs.coerceAtLeast(0L)
                val sinceAttempt = if (now >= holder.lastAttemptMs) {
                    now - holder.lastAttemptMs
                } else {
                    Long.MAX_VALUE
                }
                val cacheAge = if (now >= holder.lastSuccessMs) {
                    now - holder.lastSuccessMs
                } else {
                    Long.MAX_VALUE
                }
                val stale = !hasImage || cacheAge >= ttlMs
                // Missing cache, capture parameter changes and theme/config changes cannot wait
                // for the throttle window: the cached bitmap is missing or no longer valid.
                val critical = !hasImage || paramsChanged || versionChanged
                val shouldCapture = critical || dirty || stale || holder.pendingCaptureOnRedraw
                if (!critical && sinceAttempt < throttleMs) {
                    // Burst of invalidations (soft ticks every 16 ms, animated layouts, ...):
                    // coalesce into a single deferred redraw at the end of the throttle window.
                    // Schedule even when this particular draw looks clean: host invalidation ticks
                    // are consumed by the caller's outer drawBehind modifier and are not visible
                    // here, so the final frame after scrolling/animation would otherwise stay stale.
                    holder.pendingCaptureOnRedraw = true
                    holder.scheduleRedraw(hostView, throttleMs - sinceAttempt)
                } else if (shouldCapture) {
                    holder.pendingCaptureOnRedraw = false
                    val bmp = captureBackdropRegionBitmap(
                        hostView = hostView,
                        backdropRoot = root,
                        regionWidthPx = widthPx,
                        regionHeightPx = heightPx,
                        reuse = holder.bitmap,
                        scale = captureScale,
                        maxDimensionPx = maxDimensionPx,
                        eraseColor = eraseColor,
                        offsetX = offX,
                        offsetY = offY,
                        locHost = locView,
                        locRoot = locRoot,
                    )
                    holder.lastAttemptMs = now
                    if (bmp != null) {
                        if (bmp !== holder.bitmap) {
                            holder.bitmap = bmp
                            holder.imageBitmap = bmp.asImageBitmap()
                        } else if (holder.imageBitmap == null) {
                            holder.imageBitmap = bmp.asImageBitmap()
                        }
                        holder.capturedWidth = widthPx
                        holder.capturedHeight = heightPx
                        holder.capturedOffsetX = offX
                        holder.capturedOffsetY = offY
                        holder.capturedScale = captureScale
                        holder.capturedMaxDimension = maxDimensionPx
                        holder.capturedEraseColor = eraseColor
                        holder.capturedConfigVersion = version
                        holder.capturedGlobalEpoch = globalEpoch
                        holder.capturedHostEpoch = hostEpoch
                        holder.lastSuccessMs = now
                    }
                    // On failure (guard, detached/invisible, WebView present, OOM) keep drawing
                    // the previously cached image; the next invalidation/draw retries.
                }

                val img = holder.imageBitmap ?: return@drawBehind
                drawImage(
                    image = img,
                    dstSize = IntSize(widthPx, heightPx),
                    filterQuality = FilterQuality.Medium,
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
    val refractionScale = (LiquidGlassConfig.glassRefraction.coerceIn(0, 300) / 85f).coerceIn(0f, 2.0f)
    val dispersionScale = (LiquidGlassConfig.glassDispersion.coerceIn(0, 100) / 38f).coerceIn(0f, 2.0f)
    val blurDp = LiquidGlassConfig.materialGlassBlurDp().coerceIn(0f, 14f).dp
    val rimScale = (LiquidGlassConfig.materialGlassRimScale() * 0.60f).coerceIn(0f, 0.75f)
    val rimCap = rimScale.coerceAtMost(0.75f)
    val ior = (LiquidGlassConfig.glassIndex.coerceIn(101, 300) / 100f)
    val minBevel = minOf(base.bevelWidth, 2.dp)
    val maxBevel = maxOf(base.bevelWidth, height * 0.45f)
    val maxExtrusion = maxOf(base.extrusion, 12.dp)
    val baseStrength = if (isSwitch) 28f else 36f
    val baseAberration = if (isSwitch) 4f else 6f
    return base.copy(
        bevelWidth = (base.bevelWidth * bevelScale).coerceIn(minBevel, maxBevel),
        extrusion = (base.extrusion * bevelScale).coerceIn(1.dp, maxExtrusion),
        strength = (baseStrength * refractionScale).coerceIn(0f, 72f),
        aberration = (baseAberration * dispersionScale).coerceIn(0f, 16f),
        blurRadius = blurDp,
        rimStrength = rimScale,
        rimFloor = if (rimScale > 0.001f) (if (isSwitch) 0.14f else 0.12f) * rimCap else 0f,
        shadeStrength = if (isSwitch) (0.28f * rimCap).coerceAtMost(0.22f) else (0.36f * rimCap).coerceAtMost(0.32f),
        ior = ior,
    )
}

internal fun currentGlassTintAlpha(showcaseDefault: Float = 0.75f): Float {
    val opacity = LiquidGlassConfig.glassOpacity.coerceIn(0, 100).toFloat()
    val baseAlpha = when {
        opacity <= 16f -> 0.18f + (opacity / 16f) * 0.18f
        opacity <= 38f -> 0.36f + ((opacity - 16f) / 22f) * 0.30f
        opacity <= 82f -> 0.66f + ((opacity - 38f) / 44f) * 0.18f
        else -> 0.84f + ((opacity - 82f) / 18f) * 0.06f
    }
    val scale = showcaseDefault.coerceAtLeast(0f) / 0.75f
    return (baseAlpha * scale).coerceIn(0.15f, 0.94f)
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
    val monetPaletteStyle = if (useMonet) AppearanceConfig.monetPaletteStyle() else AppearanceConfig.MONET_PALETTE_EXPRESSIVE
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
                paletteStyle = AppearanceConfig.MONET_PALETTE_EXPRESSIVE,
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

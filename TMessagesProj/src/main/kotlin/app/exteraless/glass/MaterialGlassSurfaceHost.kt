package app.exteraless.glass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.messenger.FileLog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.LaunchActivity
import kotlin.math.roundToInt

/**
 * Crash-proof Compose `:materialglass` surface backdrop host for short-lived floating windows:
 * popup menus (`glassMenus`), alert dialogs (`glassDialogs`), and bottom sheets (`glassSheets`).
 *
 * - Never creates or attaches a [ComposeView] while the parent is detached, has a null window
 *   token, or cannot resolve Compose view-tree owners via [ensureComposeOwners].
 * - Uses [GlassScope] with `drawBackdropToScreen = false` and live bitmap backdrop capture
 *   (screen-space `getLocationOnScreen` for cross-window popups/dialogs/sheets, or
 *   [GlassCapturedBackdrop] when same-window), automatically falling back to [InlineGlass] when
 *   no live backdrop root is available or eligible.
 * - Never intercepts or consumes touches.
 */
object MaterialGlassSurfaceHost {

    private const val CROSS_WINDOW_CAPTURE_TTL_MS = 32L
    private const val BACKDROP_ELIGIBILITY_TTL_MS = 500L

    fun interface AttachListener {
        fun onAttachedChanged(attached: Boolean)
    }

    internal data class CornersSpec(
        val topStartDp: Float,
        val topEndDp: Float,
        val bottomEndDp: Float,
        val bottomStartDp: Float,
    )

    private class CrossWindowBitmapHolder {
        var bitmap: Bitmap? = null
        var imageBitmap: ImageBitmap? = null
        var offsetX: Float = 0f
        var offsetY: Float = 0f
        var hasAttempted: Boolean = false
        var hasCapture: Boolean = false
        var lastAttemptMs: Long = 0L
        var lastTick: Int = Int.MIN_VALUE
        var lastRegionW: Int = -1
        var lastRegionH: Int = -1
        var lastOffsetX: Float = Float.NaN
        var lastOffsetY: Float = Float.NaN
        var redrawScheduled: Boolean = false
    }

    /**
     * Short-lived cache for the relatively expensive [hasWindowBoundContent] tree walk
     * (WebView detection). The cheap attached/visible/size checks are still done every draw.
     */
    private class BackdropEligibilityCache {
        private var checkedRoot: View? = null
        private var checkedAtMs: Long = Long.MIN_VALUE
        private var windowBound: Boolean = true

        fun isEligible(root: View, nowMs: Long): Boolean {
            if (checkedRoot !== root ||
                nowMs < checkedAtMs ||
                nowMs - checkedAtMs >= BACKDROP_ELIGIBILITY_TTL_MS
            ) {
                checkedRoot = root
                checkedAtMs = nowMs
                windowBound = root.hasWindowBoundContent()
            }
            return !windowBound
        }
    }

    class SurfaceController internal constructor(
        private val parent: ViewGroup,
        initialBackdropRoot: View?,
        initialCorners: CornersSpec,
        private val tintDefault: Float,
        private val minTintAlpha: Float,
        private val autoSyncToParent: Boolean,
        listener: AttachListener?,
    ) {
        private val mainHandler = Handler(Looper.getMainLooper())
        private val backdropRootState: MutableState<View?> = mutableStateOf(initialBackdropRoot)
        private val cornersState: MutableState<CornersSpec> = mutableStateOf(initialCorners)
        private val backdropTick: MutableIntState = mutableIntStateOf(0)
        private val visibleState: MutableState<Boolean> = mutableStateOf(true)
        private val alphaState: MutableFloatState = mutableFloatStateOf(1f)

        private var listener: AttachListener? = listener
        private var guardContainer: NonInterceptingGlassGuard? = null
        private var composeView: ComposeView? = null
        private var attached = false
        private var disposed = false
        private var started = false
        private var listenerRegistered = false
        private var parentLayoutListenerRegistered = false
        private var reorderPosted = false
        private var manualBoundsOverride = false
        private var viewsCleanupPosted = false
        private var lastNotifiedAttached: Boolean? = null

        private val pendingMargins = IntArray(4)
        private var pendingScaleX = 1f
        private var pendingScaleY = 1f
        private var pendingPivotX = Float.NaN
        private var pendingPivotY = Float.NaN
        private var pendingTranslationX = 0f
        private var pendingTranslationY = 0f
        private var pendingAlpha = 1f
        private var pendingVisibility = View.VISIBLE
        private var pendingLayoutW = 0
        private var pendingLayoutH = 0
        private var pendingCustomSize = false

        private val parentLayoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (!disposed && autoSyncToParent && !manualBoundsOverride) {
                syncAutoParentBounds()
            }
        }

        private val attachRunnable = Runnable {
            if (!disposed && !attached) {
                tryAttachNow()
            }
        }

        private val cleanupViewsRunnable = Runnable {
            viewsCleanupPosted = false
            if (!disposed && !attached) {
                cleanupViewsOnly()
            }
        }

        private val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (disposed) return
                // Never mutate the parent's child list from inside its own attach dispatch.
                mainHandler.post(attachRunnable)
            }

            override fun onViewDetachedFromWindow(v: View) {
                if (disposed) return
                handleParentDetached()
            }
        }

        val view: View?
            get() = guardContainer

        fun isAttached(): Boolean = !disposed && attached && guardContainer?.isAttachedToWindow == true

        fun hasPositiveSize(): Boolean {
            val container = guardContainer ?: return false
            return !disposed && attached && container.isAttachedToWindow && container.width > 0 && container.height > 0
        }

        internal fun start() {
            if (disposed || started) return
            started = true
            if (!listenerRegistered) {
                listenerRegistered = true
                parent.addOnAttachStateChangeListener(attachListener)
            }
            if (parent.isAttachedToWindow) {
                if (!tryAttachNow()) {
                    mainHandler.post(attachRunnable)
                }
            } else {
                notifyAttached(false)
            }
        }

        private fun notifyAttached(next: Boolean, allowDisposed: Boolean = false) {
            if (disposed && !allowDisposed) return
            if (lastNotifiedAttached == next) return
            lastNotifiedAttached = next
            val callback = listener ?: return
            try {
                callback.onAttachedChanged(next)
            } catch (t: Throwable) {
                FileLog.e(t)
            }
        }

        private fun handleParentDetached() {
            if (disposed) return
            attached = false
            mainHandler.removeCallbacks(attachRunnable)
            mainHandler.removeCallbacks(reorderRunnable)
            reorderPosted = false
            disposeCompositionOnly()
            if (!viewsCleanupPosted) {
                viewsCleanupPosted = true
                mainHandler.post(cleanupViewsRunnable)
            }
            notifyAttached(false)
        }

        private fun tryAttachNow(): Boolean {
            if (disposed) return false
            if (attached) {
                val existing = guardContainer
                if (existing != null && existing.parent === parent && existing.isAttachedToWindow) {
                    return true
                }
                cleanupViewsOnly()
            }
            if (guardContainer != null || composeView != null) {
                cleanupViewsOnly()
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                notifyAttached(false)
                return false
            }
            if (!LiquidGlassConfig.isMaterialGlassComposeEnabled()) {
                notifyAttached(false)
                return false
            }
            if (!parent.isAttachedToWindow || parent.windowToken == null) {
                notifyAttached(false)
                return false
            }
            val root = parent.rootView
            if (root == null || !root.isAttachedToWindow) {
                notifyAttached(false)
                return false
            }
            if (!ensureComposeOwners(parent)) {
                notifyAttached(false)
                return false
            }

            var createdContainer: NonInterceptingGlassGuard? = null
            var createdCompose: ComposeView? = null
            return try {
                val container = NonInterceptingGlassGuard(parent.context, autoSyncToParent).apply {
                    isClickable = false
                    isFocusable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    clipChildren = false
                    clipToPadding = false
                    elevation = 0f
                    visibility = pendingVisibility
                    alpha = pendingAlpha
                    scaleX = pendingScaleX
                    scaleY = pendingScaleY
                    translationX = pendingTranslationX
                    translationY = pendingTranslationY
                    if (!pendingPivotX.isNaN()) pivotX = pendingPivotX
                    if (!pendingPivotY.isNaN()) pivotY = pendingPivotY
                    usesExactBounds = !autoSyncToParent && pendingCustomSize
                }
                createdContainer = container
                val cv = ComposeView(parent.context).apply {
                    isClickable = false
                    isFocusable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    clipChildren = false
                    clipToPadding = false
                    elevation = 0f
                    // Reordering moves the guard view inside the parent; do not tear down the
                    // composition on detach. Explicit disposal is done in cleanup paths and when
                    // the host lifecycle is destroyed.
                    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                    setContent {
                        SurfaceGlassContent(
                            hostView = container,
                            backdropRoot = backdropRootState.value,
                            cornersSpec = cornersState.value,
                            tintDefault = tintDefault,
                            minTintAlpha = minTintAlpha,
                            backdropTickState = backdropTick,
                            visible = visibleState.value,
                            contentAlpha = alphaState.floatValue,
                        )
                    }
                }
                createdCompose = cv
                container.addView(
                    cv,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
                val lp = if (autoSyncToParent) {
                    FrameLayout.LayoutParams(0, 0)
                } else {
                    FrameLayout.LayoutParams(pendingLayoutW, pendingLayoutH).apply {
                        setMargins(pendingMargins[0], pendingMargins[1], pendingMargins[2], pendingMargins[3])
                    }
                }
                parent.addView(container, 0, lp)
                guardContainer = container
                composeView = cv
                attached = true
                if (autoSyncToParent && !parentLayoutListenerRegistered) {
                    parentLayoutListenerRegistered = true
                    parent.addOnLayoutChangeListener(parentLayoutListener)
                }
                if (autoSyncToParent) {
                    if (manualBoundsOverride && pendingCustomSize) {
                        applyExactFrame(pendingMargins[0], pendingMargins[1], pendingLayoutW, pendingLayoutH)
                    } else if (parent.width > 0 && parent.height > 0) {
                        syncAutoParentBounds()
                    }
                }
                notifyAttached(true)
                true
            } catch (t: Throwable) {
                FileLog.e(t)
                guardContainer = null
                composeView = null
                attached = false
                val c = createdContainer
                val v = createdCompose
                if (c != null) {
                    try {
                        (c.parent as? ViewGroup)?.removeView(c)
                    } catch (_: Throwable) {
                    }
                }
                if (v != null) {
                    try {
                        v.disposeComposition()
                    } catch (_: Throwable) {
                    }
                }
                notifyAttached(false)
                false
            }
        }

        private fun disposeCompositionOnly() {
            val cv = composeView
            composeView = null
            if (cv != null) {
                try {
                    cv.disposeComposition()
                } catch (_: Throwable) {
                }
            }
        }

        private fun cleanupViewsOnly() {
            attached = false
            val container = guardContainer
            val cv = composeView
            guardContainer = null
            composeView = null
            if (cv != null) {
                try {
                    cv.disposeComposition()
                } catch (_: Throwable) {
                }
            }
            if (container != null) {
                try {
                    (container.parent as? ViewGroup)?.removeView(container)
                } catch (_: Throwable) {
                }
            }
        }

        fun setBackdropRoot(root: View?) {
            if (disposed) return
            if (backdropRootState.value !== root) {
                backdropRootState.value = root
                invalidateBackdrop()
            }
        }

        fun setCornerRadii(topStartDp: Float, topEndDp: Float, bottomEndDp: Float, bottomStartDp: Float) {
            if (disposed) return
            val next = CornersSpec(
                topStartDp.coerceAtLeast(0f),
                topEndDp.coerceAtLeast(0f),
                bottomEndDp.coerceAtLeast(0f),
                bottomStartDp.coerceAtLeast(0f),
            )
            if (cornersState.value != next) {
                cornersState.value = next
            }
        }

        private fun applyExactFrame(left: Int, top: Int, width: Int, height: Int) {
            val container = guardContainer ?: return
            val safeW = width.coerceAtLeast(0)
            val safeH = height.coerceAtLeast(0)
            val hadPositive = container.width > 0 && container.height > 0
            val changed = container.left != left ||
                container.top != top ||
                container.width != safeW ||
                container.height != safeH
            container.usesExactBounds = safeW > 0 && safeH > 0
            if (safeW == 0 || safeH == 0) {
                if (changed) {
                    container.layout(left, top, left, top)
                }
                return
            }
            if (!changed && !container.isLayoutRequested) {
                return
            }
            container.syncingAutoBounds = true
            try {
                container.measure(
                    View.MeasureSpec.makeMeasureSpec(safeW, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(safeH, View.MeasureSpec.EXACTLY),
                )
                container.layout(left, top, left + safeW, top + safeH)
            } finally {
                container.syncingAutoBounds = false
            }
            if (changed || !hadPositive) {
                invalidateBackdrop()
                if (!hadPositive) {
                    parent.invalidate()
                }
            }
        }

        private fun syncAutoParentBounds() {
            if (disposed || !autoSyncToParent || manualBoundsOverride) return
            val pw = parent.width
            val ph = parent.height
            if (pw <= 0 || ph <= 0) return
            val l = pendingMargins[0]
            val t = pendingMargins[1]
            val r = pendingMargins[2]
            val b = pendingMargins[3]
            val w = (pw - l - r).coerceAtLeast(0)
            val h = (ph - t - b).coerceAtLeast(0)
            pendingCustomSize = true
            pendingLayoutW = w
            pendingLayoutH = h
            applyExactFrame(l, t, w, h)
        }

        fun syncToParentBounds() {
            if (disposed || !autoSyncToParent) return
            if (manualBoundsOverride && pendingCustomSize) {
                applyExactFrame(pendingMargins[0], pendingMargins[1], pendingLayoutW, pendingLayoutH)
            } else {
                syncAutoParentBounds()
            }
        }

        fun setInsets(left: Int, top: Int, right: Int, bottom: Int) {
            if (disposed) return
            val l = left.coerceAtLeast(0)
            val t = top.coerceAtLeast(0)
            val r = right.coerceAtLeast(0)
            val b = bottom.coerceAtLeast(0)
            val changed = pendingMargins[0] != l || pendingMargins[1] != t || pendingMargins[2] != r || pendingMargins[3] != b
            if (!changed && !autoSyncToParent) {
                return
            }
            pendingMargins[0] = l
            pendingMargins[1] = t
            pendingMargins[2] = r
            pendingMargins[3] = b
            if (autoSyncToParent) {
                manualBoundsOverride = false
                if (parent.width > 0 && parent.height > 0) {
                    syncAutoParentBounds()
                }
                return
            }
            val container = guardContainer ?: return
            val lp = container.layoutParams as? ViewGroup.MarginLayoutParams ?: return
            if (lp.leftMargin != l || lp.topMargin != t || lp.rightMargin != r || lp.bottomMargin != b) {
                lp.setMargins(l, t, r, b)
                container.layoutParams = lp
            }
        }

        fun setBounds(left: Int, top: Int, width: Int, height: Int) {
            if (disposed) return
            val safeW = width.coerceAtLeast(0)
            val safeH = height.coerceAtLeast(0)
            pendingCustomSize = true
            pendingLayoutW = safeW
            pendingLayoutH = safeH
            pendingMargins[0] = left
            pendingMargins[1] = top
            pendingMargins[2] = 0
            pendingMargins[3] = 0
            if (autoSyncToParent) {
                manualBoundsOverride = true
                applyExactFrame(left, top, safeW, safeH)
                return
            }
            val container = guardContainer ?: return
            container.usesExactBounds = safeW > 0 && safeH > 0
            val lp = container.layoutParams as? ViewGroup.MarginLayoutParams ?: return
            if (lp.width != safeW ||
                lp.height != safeH ||
                lp.leftMargin != left ||
                lp.topMargin != top ||
                lp.rightMargin != 0 ||
                lp.bottomMargin != 0
            ) {
                lp.width = safeW
                lp.height = safeH
                lp.setMargins(left, top, 0, 0)
                container.layoutParams = lp
            }
        }

        fun setVisualTransform(
            alpha: Float,
            scaleX: Float,
            scaleY: Float,
            pivotX: Float,
            pivotY: Float,
        ) {
            if (disposed) return
            val safeAlpha = alpha.coerceIn(0f, 1f)
            pendingAlpha = safeAlpha
            pendingScaleX = scaleX
            pendingScaleY = scaleY
            pendingPivotX = pivotX
            pendingPivotY = pivotY
            alphaState.floatValue = safeAlpha
            val container = guardContainer ?: return
            if (container.alpha != safeAlpha) container.alpha = safeAlpha
            if (container.scaleX != scaleX) container.scaleX = scaleX
            if (container.scaleY != scaleY) container.scaleY = scaleY
            if (!pivotX.isNaN() && container.pivotX != pivotX) container.pivotX = pivotX
            if (!pivotY.isNaN() && container.pivotY != pivotY) container.pivotY = pivotY
        }

        fun setTranslation(tx: Float, ty: Float) {
            if (disposed) return
            pendingTranslationX = tx
            pendingTranslationY = ty
            val container = guardContainer ?: return
            if (container.translationX != tx) container.translationX = tx
            if (container.translationY != ty) container.translationY = ty
        }

        fun setVisible(visible: Boolean) {
            if (disposed) return
            val nextVis = if (visible) View.VISIBLE else View.GONE
            pendingVisibility = nextVis
            if (visibleState.value != visible) {
                visibleState.value = visible
            }
            val container = guardContainer ?: return
            if (container.visibility != nextVis) {
                container.visibility = nextVis
            }
        }

        private val reorderRunnable = Runnable {
            reorderPosted = false
            if (disposed) return@Runnable
            val container = guardContainer ?: return@Runnable
            if (!parent.isAttachedToWindow || !container.isAttachedToWindow) return@Runnable
            if (container.parent === parent && parent.childCount > 1 && parent.getChildAt(0) !== container) {
                try {
                    val lp = container.layoutParams
                    parent.removeView(container)
                    if (lp != null) {
                        parent.addView(container, 0, lp)
                    } else {
                        parent.addView(container, 0)
                    }
                    if (autoSyncToParent && parent.width > 0 && parent.height > 0) {
                        syncToParentBounds()
                    }
                } catch (_: Throwable) {
                }
            }
        }

        fun ensureAtBack() {
            if (disposed) return
            val container = guardContainer ?: return
            if (container.parent !== parent) return
            if (parent.childCount > 1 && parent.getChildAt(0) !== container && !reorderPosted) {
                reorderPosted = true
                if (!mainHandler.post(reorderRunnable)) {
                    reorderPosted = false
                }
            }
        }

        fun syncPositionToView(target: View, padLeft: Int, padTop: Int, padRight: Int, padBottom: Int) {
            if (disposed) return
            val w = target.width - padLeft - padRight
            val h = target.height - padTop - padBottom
            if (!target.isAttachedToWindow || w <= 0 || h <= 0) {
                setVisible(false)
                return
            }
            val nextLeft = target.left + padLeft
            val nextTop = target.top + padTop
            val moved = pendingMargins[0] != nextLeft ||
                pendingMargins[1] != nextTop ||
                pendingLayoutW != w ||
                pendingLayoutH != h ||
                pendingTranslationX != target.translationX ||
                pendingTranslationY != target.translationY
            setVisible(target.visibility == View.VISIBLE)
            setBounds(nextLeft, nextTop, w, h)
            setTranslation(target.translationX, target.translationY)
            setVisualTransform(
                alpha = target.alpha,
                scaleX = target.scaleX,
                scaleY = target.scaleY,
                pivotX = (target.pivotX - padLeft).coerceAtLeast(0f),
                pivotY = (target.pivotY - padTop).coerceAtLeast(0f),
            )
            if (moved) {
                invalidateBackdrop()
            }
        }

        fun syncToView(target: View, padLeft: Int, padTop: Int, padRight: Int, padBottom: Int) {
            if (disposed) return
            syncPositionToView(target, padLeft, padTop, padRight, padBottom)
            invalidateBackdrop()
        }

        fun invalidateBackdrop() {
            if (disposed) return
            GlassBackdropCapture.invalidate(guardContainer)
            backdropTick.intValue = if (backdropTick.intValue == Int.MAX_VALUE) 0 else backdropTick.intValue + 1
            composeView?.invalidate()
            guardContainer?.invalidate()
        }

        fun detach() {
            if (disposed) return
            val wasNotifiedAttached = lastNotifiedAttached == true
            disposed = true
            attached = false
            mainHandler.removeCallbacks(attachRunnable)
            mainHandler.removeCallbacks(reorderRunnable)
            mainHandler.removeCallbacks(cleanupViewsRunnable)
            reorderPosted = false
            if (parentLayoutListenerRegistered) {
                parentLayoutListenerRegistered = false
                parent.removeOnLayoutChangeListener(parentLayoutListener)
            }
            viewsCleanupPosted = false
            if (listenerRegistered) {
                listenerRegistered = false
                parent.removeOnAttachStateChangeListener(attachListener)
            }
            cleanupViewsOnly()
            backdropRootState.value = null
            if (wasNotifiedAttached) {
                notifyAttached(false, allowDisposed = true)
            }
            listener = null
        }
    }

    private class NonInterceptingGlassGuard(
        context: android.content.Context,
        private val autoSyncToParent: Boolean,
    ) : GlassGuardFrameLayout(context) {
        @Volatile
        var usesExactBounds: Boolean = false

        @Volatile
        var syncingAutoBounds: Boolean = false

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean = false
        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = false
        override fun onTouchEvent(event: MotionEvent): Boolean = false

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val wMode = MeasureSpec.getMode(widthMeasureSpec)
            val hMode = MeasureSpec.getMode(heightMeasureSpec)
            if ((!usesExactBounds || autoSyncToParent) && !syncingAutoBounds &&
                (wMode != MeasureSpec.EXACTLY || hMode != MeasureSpec.EXACTLY)
            ) {
                setMeasuredDimension(0, 0)
                return
            }
            if (autoSyncToParent && !syncingAutoBounds &&
                wMode == MeasureSpec.EXACTLY && hMode == MeasureSpec.EXACTLY &&
                MeasureSpec.getSize(widthMeasureSpec) == 0 && MeasureSpec.getSize(heightMeasureSpec) == 0
            ) {
                setMeasuredDimension(0, 0)
                return
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }

        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            if (autoSyncToParent && !syncingAutoBounds) {
                return
            }
            super.onLayout(changed, left, top, right, bottom)
        }
    }

    private fun isBackdropRootCandidateForComposition(root: View): Boolean {
        if (!root.isAttachedToWindow) return false
        if (root.visibility != View.VISIBLE) return false
        if (root.width <= 0 || root.height <= 0) return false
        val rootView = root.rootView
        return rootView != null && rootView.isAttachedToWindow
    }

    private fun isHostDrawableForCapture(hostView: View): Boolean {
        if (!hostView.isAttachedToWindow) return false
        if (hostView.visibility != View.VISIBLE) return false
        if (hostView.windowVisibility != View.VISIBLE) return false
        if (!hostView.isShown) return false
        if (hostView.width <= 0 || hostView.height <= 0) return false
        val rootView = hostView.rootView
        return rootView != null && rootView.isAttachedToWindow
    }

    private fun isViewDrawableForCapture(view: View): Boolean {
        if (!view.isAttachedToWindow) return false
        if (view.visibility != View.VISIBLE) return false
        if (view.windowVisibility != View.VISIBLE) return false
        if (!view.isShown) return false
        if (view.width <= 0 || view.height <= 0) return false
        val rootView = view.rootView
        return rootView != null && rootView.isAttachedToWindow
    }

    @JvmStatic
    fun resolveActivityBackdropRoot(): View? {
        val activity = LaunchActivity.instance ?: return null
        if (activity.isDestroyed || activity.isFinishing) return null
        val window = activity.window ?: return null
        val actionLayout: View? = activity.actionBarLayout
        if (actionLayout != null &&
            actionLayout.isAttachedToWindow &&
            actionLayout.windowVisibility == View.VISIBLE &&
            actionLayout.visibility == View.VISIBLE &&
            actionLayout.width > 0 &&
            actionLayout.height > 0
        ) {
            return actionLayout
        }
        val decor = window.decorView ?: return null
        return if (decor.isAttachedToWindow &&
            decor.windowVisibility == View.VISIBLE &&
            decor.visibility == View.VISIBLE &&
            decor.width > 0 &&
            decor.height > 0
        ) {
            decor
        } else {
            null
        }
    }

    @JvmStatic
    @JvmOverloads
    fun attachMenu(
        parent: ViewGroup,
        backdropRoot: View? = resolveActivityBackdropRoot(),
        listener: AttachListener? = null,
    ): SurfaceController? = attachInternal(
        parent = parent,
        backdropRoot = backdropRoot,
        corners = CornersSpec(20f, 20f, 20f, 20f),
        tintDefault = 0.80f,
        minTintAlpha = 0.72f,
        autoSyncToParent = true,
        listener = listener,
    )

    @JvmStatic
    @JvmOverloads
    fun attachDialog(
        parent: ViewGroup,
        backdropRoot: View? = resolveActivityBackdropRoot(),
        cornerDp: Float = 28f,
        listener: AttachListener? = null,
    ): SurfaceController? = attachInternal(
        parent = parent,
        backdropRoot = backdropRoot,
        corners = CornersSpec(cornerDp, cornerDp, cornerDp, cornerDp),
        tintDefault = 0.84f,
        minTintAlpha = 0.80f,
        autoSyncToParent = true,
        listener = listener,
    )

    @JvmStatic
    @JvmOverloads
    fun attachSheet(
        parent: ViewGroup,
        backdropRoot: View? = resolveActivityBackdropRoot(),
        listener: AttachListener? = null,
    ): SurfaceController? = attachInternal(
        parent = parent,
        backdropRoot = backdropRoot,
        corners = CornersSpec(28f, 28f, 0f, 0f),
        tintDefault = 0.86f,
        minTintAlpha = 0.84f,
        autoSyncToParent = false,
        listener = listener,
    )

    private fun attachInternal(
        parent: ViewGroup,
        backdropRoot: View?,
        corners: CornersSpec,
        tintDefault: Float,
        minTintAlpha: Float,
        autoSyncToParent: Boolean,
        listener: AttachListener?,
    ): SurfaceController? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        if (!LiquidGlassConfig.isMaterialGlassComposeEnabled()) return null
        val controller = SurfaceController(parent, backdropRoot, corners, tintDefault, minTintAlpha, autoSyncToParent, listener)
        controller.start()
        return controller
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Composable
    private fun SurfaceGlassContent(
        hostView: View,
        backdropRoot: View?,
        cornersSpec: CornersSpec,
        tintDefault: Float,
        minTintAlpha: Float,
        backdropTickState: MutableIntState,
        visible: Boolean,
        contentAlpha: Float,
    ) {
        if (!visible || contentAlpha <= 0.001f) return
        val version = rememberGlassConfigVersion()
        MoltenMaterialGlassTheme(version = version) {
            val scheme = MaterialTheme.colorScheme
            val dark = Theme.isCurrentThemeDark()
            val corners = GlassCorners(
                topStart = cornersSpec.topStartDp.dp,
                topEnd = cornersSpec.topEndDp.dp,
                bottomEnd = cornersSpec.bottomEndDp.dp,
                bottomStart = cornersSpec.bottomStartDp.dp,
            )
            val appearance = remember(version) {
                val base = currentGlassAppearance(56.dp)
                base.copy(
                    rimStrength = (base.rimStrength * 0.60f).coerceAtMost(0.45f),
                    rimFloor = (base.rimFloor * 0.55f).coerceAtMost(0.08f),
                    shadeStrength = (base.shadeStrength * 0.70f).coerceAtMost(0.22f),
                    blurRadius = base.blurRadius.coerceAtLeast(10.dp),
                )
            }
            val tintAlpha = remember(version, tintDefault, minTintAlpha) {
                maxOf(currentGlassTintAlpha(tintDefault), minTintAlpha).coerceIn(0f, 0.94f)
            }
            val surfaceTint = applyGlassTint(
                if (dark) scheme.surfaceContainerHigh else scheme.primaryContainer,
            ).copy(alpha = tintAlpha)
            val fallbackColor = Theme.getColor(Theme.key_windowBackgroundWhite)
            val eligibilityCache = remember(backdropRoot) { BackdropEligibilityCache() }
            val canCapture = backdropRoot != null &&
                backdropRoot !== hostView &&
                isBackdropRootCandidateForComposition(backdropRoot) &&
                eligibilityCache.isEligible(backdropRoot, SystemClock.uptimeMillis())

            if (canCapture) {
                val sameWindow = hostView.rootView === backdropRoot.rootView
                GlassScope(
                    modifier = Modifier.fillMaxSize(),
                    appearance = appearance,
                    drawBackdropToScreen = false,
                ) {
                    if (sameWindow) {
                        GlassCapturedBackdrop(
                            hostView = hostView,
                            backdropRoot = backdropRoot,
                            modifier = Modifier.drawBehind {
                                @Suppress("UNUSED_EXPRESSION")
                                backdropTickState.intValue
                            },
                            fallbackColor = fallbackColor,
                        )
                    } else {
                        CrossWindowCapturedBackdrop(
                            hostView = hostView,
                            backdropRoot = backdropRoot,
                            backdropTickState = backdropTickState,
                            eligibilityCache = eligibilityCache,
                            fallbackColor = fallbackColor,
                        )
                    }
                    Box(modifier = Modifier.fillMaxSize()) {
                        Spacer(
                            modifier = Modifier
                                .fillMaxSize()
                                .glass(
                                    corners = corners,
                                    tint = surfaceTint,
                                    appearance = appearance,
                                ),
                        )
                    }
                }
            } else {
                // While on the fallback path, observe backdrop invalidations so a root that becomes
                // attached/sized/eligible later can switch this surface over to captured glass.
                // Only read in this branch: the captured path must not recompose on every tick.
                @Suppress("UNUSED_EXPRESSION")
                backdropTickState.intValue
                InlineGlass {
                    Spacer(
                        modifier = Modifier
                            .fillMaxSize()
                            .glass(
                                corners = corners,
                                tint = surfaceTint,
                                appearance = appearance,
                            ),
                    )
                }
            }
        }
    }

    @Composable
    private fun GlassScope.CrossWindowCapturedBackdrop(
        hostView: View,
        backdropRoot: View,
        backdropTickState: MutableIntState,
        eligibilityCache: BackdropEligibilityCache,
        fallbackColor: Int,
    ) {
        val locHost = remember { IntArray(2) }
        val locRoot = remember { IntArray(2) }
        val holder = remember(hostView, backdropRoot) { CrossWindowBitmapHolder() }
        val redrawState = remember { mutableIntStateOf(0) }
        val scheduleRedraw = remember(hostView, holder) {
            Runnable {
                holder.redrawScheduled = false
                redrawState.intValue = if (redrawState.intValue == Int.MAX_VALUE) 0 else redrawState.intValue + 1
            }
        }
        DisposableEffect(holder, scheduleRedraw) {
            onDispose {
                hostView.removeCallbacks(scheduleRedraw)
                holder.redrawScheduled = false
                holder.hasCapture = false
                holder.imageBitmap = null
                holder.bitmap = null
            }
        }
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInRoot()
                    holder.offsetX = pos.x
                    holder.offsetY = pos.y
                }
                .drawBehind {
                    val backdropTick = backdropTickState.intValue
                    @Suppress("UNUSED_EXPRESSION")
                    redrawState.intValue
                    drawRect(Color(fallbackColor))
                    val widthPx = size.width.roundToInt()
                    val heightPx = size.height.roundToInt()
                    if (widthPx <= 0 || heightPx <= 0) return@drawBehind
                    if (!isHostDrawableForCapture(hostView)) {
                        holder.hasCapture = false
                        return@drawBehind
                    }
                    val now = SystemClock.uptimeMillis()
                    val elapsed = if (holder.hasAttempted) now - holder.lastAttemptMs else Long.MAX_VALUE
                    val changed = holder.lastTick != backdropTick ||
                        holder.lastRegionW != widthPx ||
                        holder.lastRegionH != heightPx ||
                        holder.lastOffsetX != holder.offsetX ||
                        holder.lastOffsetY != holder.offsetY
                    val shouldCapture = !holder.hasAttempted || elapsed >= CROSS_WINDOW_CAPTURE_TTL_MS
                    if (shouldCapture) {
                        holder.lastAttemptMs = now
                        holder.hasAttempted = true
                        holder.lastTick = backdropTick
                        holder.lastRegionW = widthPx
                        holder.lastRegionH = heightPx
                        holder.lastOffsetX = holder.offsetX
                        holder.lastOffsetY = holder.offsetY
                        val bmp = captureCrossWindowRegion(
                            hostView = hostView,
                            backdropRoot = backdropRoot,
                            regionWidthPx = widthPx,
                            regionHeightPx = heightPx,
                            reuse = holder.bitmap,
                            offsetX = holder.offsetX,
                            offsetY = holder.offsetY,
                            locHost = locHost,
                            locRoot = locRoot,
                            nowMs = now,
                            eligibilityCache = eligibilityCache,
                        )
                        if (bmp != null) {
                            if (bmp !== holder.bitmap || holder.imageBitmap == null) {
                                holder.bitmap = bmp
                                holder.imageBitmap = bmp.asImageBitmap()
                            }
                            holder.hasCapture = true
                        } else {
                            holder.hasCapture = false
                        }
                    } else if (changed && !holder.redrawScheduled) {
                        // Geometry/tick changed while inside the TTL window: make sure one more
                        // draw happens after the window so the final geometry is captured even if
                        // the source animation stops emitting frames before then.
                        holder.redrawScheduled = true
                        val delayMs = (CROSS_WINDOW_CAPTURE_TTL_MS - elapsed).coerceAtLeast(1L)
                        if (!hostView.postDelayed(scheduleRedraw, delayMs)) {
                            holder.redrawScheduled = false
                        }
                    }
                    if (!holder.hasCapture) return@drawBehind
                    val img = holder.imageBitmap ?: return@drawBehind
                    drawImage(
                        image = img,
                        dstSize = IntSize(widthPx, heightPx),
                        filterQuality = FilterQuality.Medium,
                    )
                },
        )
    }

    private fun captureCrossWindowRegion(
        hostView: View,
        backdropRoot: View,
        regionWidthPx: Int,
        regionHeightPx: Int,
        reuse: Bitmap?,
        offsetX: Float,
        offsetY: Float,
        locHost: IntArray,
        locRoot: IntArray,
        nowMs: Long,
        eligibilityCache: BackdropEligibilityCache,
    ): Bitmap? {
        if (GlassCaptureGuard.isCapturing ||
            backdropRoot === hostView ||
            !isHostDrawableForCapture(hostView) ||
            !isViewDrawableForCapture(backdropRoot) ||
            regionWidthPx <= 0 ||
            regionHeightPx <= 0 ||
            !eligibilityCache.isEligible(backdropRoot, nowMs)
        ) {
            return null
        }
        val scale = 0.65f
        val maxDim = 720
        val rawW = (regionWidthPx * scale).roundToInt().coerceAtLeast(1)
        val rawH = (regionHeightPx * scale).roundToInt().coerceAtLeast(1)
        val maxRaw = maxOf(rawW, rawH)
        val fit = if (maxRaw > maxDim) maxDim.toFloat() / maxRaw.toFloat() else 1f
        val bw = (rawW * fit).roundToInt().coerceAtLeast(1)
        val bh = (rawH * fit).roundToInt().coerceAtLeast(1)
        val sx = bw.toFloat() / regionWidthPx.toFloat()
        val sy = bh.toFloat() / regionHeightPx.toFloat()

        var allocated = false
        val bitmap = if (reuse != null &&
            !reuse.isRecycled &&
            reuse.isMutable &&
            reuse.config == Bitmap.Config.ARGB_8888 &&
            reuse.width == bw &&
            reuse.height == bh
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

        hostView.getLocationOnScreen(locHost)
        backdropRoot.getLocationOnScreen(locRoot)
        val dx = (locRoot[0] - locHost[0]).toFloat() - offsetX
        val dy = (locRoot[1] - locHost[1]).toFloat() - offsetY

        GlassCaptureGuard.enter()
        var canvas: Canvas? = null
        var saveCount = -1
        return try {
            val c = Canvas(bitmap)
            canvas = c
            saveCount = c.save()
            bitmap.eraseColor(AndroidColor.TRANSPARENT)
            c.scale(sx, sy)
            c.translate(dx, dy)
            backdropRoot.draw(c)
            bitmap
        } catch (_: Throwable) {
            if (allocated && !bitmap.isRecycled) {
                bitmap.recycle()
            }
            null
        } finally {
            if (saveCount >= 0) {
                try {
                    canvas?.restoreToCount(saveCount)
                } catch (_: Throwable) {
                }
            }
            GlassCaptureGuard.exit()
        }
    }
}

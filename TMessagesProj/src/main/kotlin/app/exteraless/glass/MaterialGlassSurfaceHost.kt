package app.exteraless.glass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.os.Build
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
 * - Never intercepts or consumes touch events.
 */
object MaterialGlassSurfaceHost {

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
    }

    class SurfaceController internal constructor(
        private val parent: ViewGroup,
        initialBackdropRoot: View?,
        initialCorners: CornersSpec,
        private val tintDefault: Float,
        private val autoSyncToParent: Boolean,
        private val listener: AttachListener?,
    ) {
        private val backdropRootState: MutableState<View?> = mutableStateOf(initialBackdropRoot)
        private val cornersState: MutableState<CornersSpec> = mutableStateOf(initialCorners)
        private val backdropTick: MutableIntState = mutableIntStateOf(0)
        private val insetLeftState: MutableIntState = mutableIntStateOf(0)
        private val insetTopState: MutableIntState = mutableIntStateOf(0)
        private val insetRightState: MutableIntState = mutableIntStateOf(0)
        private val insetBottomState: MutableIntState = mutableIntStateOf(0)
        private val visibleState: MutableState<Boolean> = mutableStateOf(true)
        private val alphaState: MutableFloatState = mutableFloatStateOf(1f)

        private var guardContainer: NonInterceptingGlassGuard? = null
        private var composeView: ComposeView? = null
        private var attached = false
        private var disposed = false
        private var listenerRegistered = false
        private var parentLayoutListenerRegistered = false
        private var reorderPosted = false
        private var manualBoundsOverride = false

        private var pendingMargins = IntArray(4)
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

        private val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (disposed) return
                if (!tryAttachNow()) {
                    v.post(attachRunnable)
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                if (attached) {
                    notifyAttached(false)
                }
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
            if (disposed) return
            if (!tryAttachNow()) {
                if (!listenerRegistered) {
                    listenerRegistered = true
                    parent.addOnAttachStateChangeListener(attachListener)
                }
                parent.post(attachRunnable)
            }
        }

        private fun notifyAttached(next: Boolean) {
            try {
                listener?.onAttachedChanged(next)
            } catch (t: Throwable) {
                FileLog.e(t)
            }
        }

        private fun tryAttachNow(): Boolean {
            if (disposed || attached) return attached
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
            if (!LiquidGlassConfig.isMaterialGlassComposeEnabled()) return false
            if (!parent.isAttachedToWindow || parent.windowToken == null) return false
            val root = parent.rootView ?: return false
            if (!root.isAttachedToWindow) return false
            if (!ensureComposeOwners(parent)) return false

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
                val cv = ComposeView(parent.context).apply {
                    isClickable = false
                    isFocusable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    clipChildren = false
                    clipToPadding = false
                    elevation = 0f
                    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
                    setContent {
                        SurfaceGlassContent(
                            hostView = container,
                            backdropRoot = backdropRootState.value,
                            cornersSpec = cornersState.value,
                            tintDefault = tintDefault,
                            backdropTick = backdropTick.intValue,
                            visible = visibleState.value,
                            contentAlpha = alphaState.floatValue,
                        )
                    }
                }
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
                cleanupViewsOnly()
                attached = false
                notifyAttached(false)
                false
            }
        }

        private fun cleanupViewsOnly() {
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
            if (backdropRootState.value !== root) {
                backdropRootState.value = root
                invalidateBackdrop()
            }
        }

        fun setCornerRadii(topStartDp: Float, topEndDp: Float, bottomEndDp: Float, bottomStartDp: Float) {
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
            insetLeftState.intValue = l
            insetTopState.intValue = t
            insetRightState.intValue = r
            insetBottomState.intValue = b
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
            val lp = container.layoutParams as? FrameLayout.LayoutParams ?: return
            if (lp.width != safeW || lp.height != safeH || lp.leftMargin != left || lp.topMargin != top) {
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
            pendingTranslationX = tx
            pendingTranslationY = ty
            val container = guardContainer ?: return
            if (container.translationX != tx) container.translationX = tx
            if (container.translationY != ty) container.translationY = ty
        }

        fun setVisible(visible: Boolean) {
            val nextVis = if (visible) View.VISIBLE else View.GONE
            pendingVisibility = nextVis
            visibleState.value = visible
            val container = guardContainer ?: return
            if (container.visibility != nextVis) {
                container.visibility = nextVis
            }
        }

        private val reorderRunnable = Runnable {
            reorderPosted = false
            val container = guardContainer ?: return@Runnable
            if (!disposed && container.parent === parent && parent.childCount > 1 && parent.getChildAt(0) !== container) {
                try {
                    parent.removeView(container)
                    parent.addView(container, 0)
                    if (autoSyncToParent && parent.width > 0 && parent.height > 0) {
                        syncToParentBounds()
                    }
                } catch (_: Throwable) {
                }
            }
        }

        fun ensureAtBack() {
            val container = guardContainer ?: return
            if (container.parent === parent && parent.childCount > 1 && parent.getChildAt(0) !== container) {
                if (!reorderPosted) {
                    reorderPosted = true
                    parent.post(reorderRunnable)
                }
            }
        }

        fun syncPositionToView(target: View, padLeft: Int, padTop: Int, padRight: Int, padBottom: Int) {
            val w = target.width - padLeft - padRight
            val h = target.height - padTop - padBottom
            if (w <= 0 || h <= 0) {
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
            syncPositionToView(target, padLeft, padTop, padRight, padBottom)
            invalidateBackdrop()
        }

        fun invalidateBackdrop() {
            backdropTick.intValue = if (backdropTick.intValue == Int.MAX_VALUE) 0 else backdropTick.intValue + 1
            composeView?.invalidate()
            guardContainer?.invalidate()
        }

        fun detach() {
            if (disposed) return
            disposed = true
            attached = false
            parent.removeCallbacks(attachRunnable)
            parent.removeCallbacks(reorderRunnable)
            reorderPosted = false
            if (parentLayoutListenerRegistered) {
                parentLayoutListenerRegistered = false
                parent.removeOnLayoutChangeListener(parentLayoutListener)
            }
            if (listenerRegistered) {
                listenerRegistered = false
                parent.removeOnAttachStateChangeListener(attachListener)
            }
            cleanupViewsOnly()
            notifyAttached(false)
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

    @JvmStatic
    fun resolveActivityBackdropRoot(): View? {
        val activity = LaunchActivity.instance ?: return null
        if (activity.isDestroyed) return null
        val actionLayout: View? = activity.actionBarLayout
        if (actionLayout != null &&
            actionLayout.isAttachedToWindow &&
            actionLayout.visibility == View.VISIBLE &&
            actionLayout.width > 0 &&
            actionLayout.height > 0
        ) {
            return actionLayout
        }
        val decor = activity.window?.decorView ?: return null
        return if (decor.isAttachedToWindow && decor.visibility == View.VISIBLE && decor.width > 0 && decor.height > 0) {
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
        tintDefault = 0.82f,
        autoSyncToParent = false,
        listener = listener,
    )

    private fun attachInternal(
        parent: ViewGroup,
        backdropRoot: View?,
        corners: CornersSpec,
        tintDefault: Float,
        autoSyncToParent: Boolean,
        listener: AttachListener?,
    ): SurfaceController? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        if (!LiquidGlassConfig.isMaterialGlassComposeEnabled()) return null
        val controller = SurfaceController(parent, backdropRoot, corners, tintDefault, autoSyncToParent, listener)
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
        backdropTick: Int,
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
            val appearance = remember(version, cornersSpec.topStartDp) {
                currentGlassAppearance(56.dp)
            }
            val tintAlpha = remember(version, tintDefault) {
                currentGlassTintAlpha(tintDefault)
            }
            val surfaceTint = currentGlassNeutralSurfaceTint(dark, scheme).copy(alpha = tintAlpha)
            val canCapture = backdropRoot != null &&
                backdropRoot !== hostView &&
                backdropRoot.isAttachedToWindow &&
                backdropRoot.visibility == View.VISIBLE &&
                backdropRoot.width > 0 &&
                backdropRoot.height > 0 &&
                !backdropRoot.hasWindowBoundContent()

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
                                backdropTick
                            },
                            fallbackColorProvider = { Theme.getColor(Theme.key_windowBackgroundWhite) },
                        )
                    } else {
                        CrossWindowCapturedBackdrop(
                            hostView = hostView,
                            backdropRoot = backdropRoot,
                            backdropTick = backdropTick,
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
        backdropTick: Int,
    ) {
        val locHost = remember { IntArray(2) }
        val locRoot = remember { IntArray(2) }
        val holder = remember(hostView, backdropRoot) { CrossWindowBitmapHolder() }
        DisposableEffect(holder) {
            onDispose {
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
                    @Suppress("UNUSED_EXPRESSION")
                    backdropTick
                    val bg = Theme.getColor(Theme.key_windowBackgroundWhite)
                    drawRect(Color(bg))
                    val widthPx = size.width.roundToInt()
                    val heightPx = size.height.roundToInt()
                    if (widthPx <= 0 || heightPx <= 0) return@drawBehind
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
    ): Bitmap? {
        if (GlassCaptureGuard.isCapturing ||
            backdropRoot === hostView ||
            backdropRoot.visibility != View.VISIBLE ||
            !backdropRoot.isAttachedToWindow ||
            !hostView.isAttachedToWindow ||
            hostView.rootView == null ||
            !hostView.rootView.isAttachedToWindow ||
            backdropRoot.width <= 0 ||
            backdropRoot.height <= 0 ||
            regionWidthPx <= 0 ||
            regionHeightPx <= 0 ||
            backdropRoot.hasWindowBoundContent()
        ) {
            return null
        }
        val scale = 0.5f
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
        val canvas = Canvas(bitmap)
        val saveCount = canvas.save()
        return try {
            bitmap.eraseColor(AndroidColor.TRANSPARENT)
            canvas.scale(sx, sy)
            canvas.translate(dx, dy)
            backdropRoot.draw(canvas)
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
}

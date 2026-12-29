package app.exteraless.glass

import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.FileLog
import org.telegram.ui.ActionBar.ActionBarMenuItem
import org.telegram.ui.ActionBar.Theme
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Lightweight, non-intercepting circular `InlineGlass` pill backdrop host attached behind
 * `ActionBar`'s `backButtonImageView` and visible `ActionBarMenuItem` children when API 34+,
 * `LiquidGlassConfig.isMaterialGlassComposeEnabled()`, and `LiquidGlassConfig.glassHeaderButtons`
 * are all enabled.
 *
 * Renders all pills inside a single deferred [ComposeView] wrapped in [GlassGuardFrameLayout]
 * with zero per-button `ComposeView` allocations and zero touch interception.
 */
object MaterialGlassHeaderButtonHost {

    internal data class PillSpec(
        val leftPx: Int,
        val topPx: Int,
        val widthPx: Int,
        val heightPx: Int,
        val alpha: Float,
    )

    private class NonInterceptingGuard(context: android.content.Context) : GlassGuardFrameLayout(context) {
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean = false
        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = false
        override fun onTouchEvent(event: MotionEvent): Boolean = false

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val wMode = MeasureSpec.getMode(widthMeasureSpec)
            val hMode = MeasureSpec.getMode(heightMeasureSpec)
            if (wMode != MeasureSpec.EXACTLY || hMode != MeasureSpec.EXACTLY) {
                setMeasuredDimension(0, 0)
                return
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    class Controller internal constructor(
        private val actionBar: ViewGroup,
    ) {
        private val pillsState: MutableState<List<PillSpec>> = mutableStateOf(emptyList())
        private var guardContainer: GlassGuardFrameLayout? = null
        private var composeView: ComposeView? = null
        private var attached = false
        private var disposed = false
        private var listenerRegistered = false
        private var reorderPosted = false
        private var attachPosted = false

        private var lastBackButton: View? = null
        private var lastMenu: ViewGroup? = null
        private val scratchPills = ArrayList<PillSpec>(4)

        private val attachRunnable = Runnable {
            attachPosted = false
            if (!disposed && !attached) {
                tryAttachNow()
            }
        }

        private val reorderRunnable = Runnable {
            reorderPosted = false
            val container = guardContainer ?: return@Runnable
            if (!disposed && container.parent === actionBar && actionBar.childCount > 1 && actionBar.getChildAt(0) !== container) {
                try {
                    actionBar.removeView(container)
                    actionBar.addView(container, 0)
                    layoutGuardToActionBar(container)
                } catch (_: Throwable) {
                }
            }
        }

        private val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (disposed) return
                if (!tryAttachNow()) {
                    postAttachIfNeeded()
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                if (disposed) return
                attachPosted = false
                reorderPosted = false
                actionBar.removeCallbacks(attachRunnable)
                actionBar.removeCallbacks(reorderRunnable)
            }
        }

        fun getContainerView(): View? = guardContainer

        fun isAttached(): Boolean {
            if (disposed || !attached || !isEnabledNow()) return false
            val container = guardContainer ?: return false
            val cv = composeView ?: return false
            return container.parent === actionBar &&
                container.isAttachedToWindow &&
                container.width > 0 &&
                container.height > 0 &&
                cv.isAttachedToWindow &&
                cv.width > 0 &&
                cv.height > 0 &&
                pillsState.value.isNotEmpty()
        }

        fun sync(backButton: View?, menu: ViewGroup?, allowMutateHierarchy: Boolean = true) {
            if (disposed) return
            lastBackButton = backButton
            lastMenu = menu
            if (!isEnabledNow()) {
                lastBackButton = null
                lastMenu = null
                if (allowMutateHierarchy) {
                    detach()
                } else {
                    pillsState.value = emptyList()
                }
                return
            }
            updatePills(backButton, menu)
            if (!attached) {
                if (allowMutateHierarchy) {
                    if (!tryAttachNow()) {
                        registerAttachListenerIfNeeded()
                        postAttachIfNeeded()
                    }
                } else {
                    registerAttachListenerIfNeeded()
                    postAttachIfNeeded()
                }
            } else {
                // Never reorder ActionBar children synchronously from inside onLayout(); post it.
                ensureAtBack(allowImmediate = false)
            }
        }

        private fun registerAttachListenerIfNeeded() {
            if (!listenerRegistered) {
                listenerRegistered = true
                actionBar.addOnAttachStateChangeListener(attachListener)
            }
        }

        private fun postAttachIfNeeded() {
            if (disposed || attachPosted) return
            attachPosted = true
            actionBar.post(attachRunnable)
        }

        fun ensureAtBack() {
            ensureAtBack(allowImmediate = true)
        }

        private fun ensureAtBack(allowImmediate: Boolean) {
            if (disposed) return
            val container = guardContainer ?: return
            if (container.parent === actionBar && actionBar.childCount > 1 && actionBar.getChildAt(0) !== container) {
                if (allowImmediate) {
                    try {
                        actionBar.removeView(container)
                        actionBar.addView(container, 0)
                        layoutGuardToActionBar(container)
                    } catch (t: Throwable) {
                        FileLog.e(t)
                    }
                } else if (!reorderPosted) {
                    reorderPosted = true
                    actionBar.post(reorderRunnable)
                }
            }
        }

        private fun layoutGuardToActionBar(container: View) {
            val w = actionBar.width
            val h = actionBar.height
            if (w > 0 && h > 0) {
                container.measure(
                    View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
                )
                container.layout(0, 0, w, h)
            }
        }

        private fun tryAttachNow(): Boolean {
            if (disposed || attached) return attached
            if (!isEnabledNow()) return false
            if (!actionBar.isAttachedToWindow || actionBar.windowToken == null) return false
            val root = actionBar.rootView ?: return false
            if (!root.isAttachedToWindow) return false
            if (!ensureComposeOwners(actionBar)) return false

            return try {
                val container = NonInterceptingGuard(actionBar.context).apply {
                    isClickable = false
                    isFocusable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    clipChildren = false
                    clipToPadding = false
                    elevation = 0f
                }
                val cv = ComposeView(actionBar.context).apply {
                    isClickable = false
                    isFocusable = false
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    clipChildren = false
                    clipToPadding = false
                    elevation = 0f
                    setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                    setContent {
                        HeaderButtonsContent(pills = pillsState.value)
                    }
                }
                container.addView(
                    cv,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
                actionBar.addView(
                    container,
                    0,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
                guardContainer = container
                composeView = cv
                attached = true
                layoutGuardToActionBar(container)
                updatePills(lastBackButton, lastMenu)
                true
            } catch (t: Throwable) {
                FileLog.e(t)
                cleanupViewsOnly()
                attached = false
                false
            }
        }

        private fun updatePills(backButton: View?, menu: ViewGroup?) {
            if (disposed) return
            val next = scratchPills
            next.clear()
            val defaultPill = AndroidUtilities.dp(42f)
            val maxCircleSide = AndroidUtilities.dp(52f)
            val padSide = AndroidUtilities.dp(8f)

            if (backButton != null &&
                backButton.visibility == View.VISIBLE &&
                backButton.alpha > 0.01f &&
                backButton.width > 0 &&
                backButton.height > 0
            ) {
                val side = min(defaultPill, min(backButton.width, backButton.height) - AndroidUtilities.dp(2f))
                    .coerceAtLeast(AndroidUtilities.dp(28f))
                val padOffsetX = (backButton.paddingLeft - backButton.paddingRight) * 0.5f
                val padOffsetY = (backButton.paddingTop - backButton.paddingBottom) * 0.5f
                val cx = backButton.left + backButton.translationX + backButton.width * 0.5f + padOffsetX
                val cy = backButton.top + backButton.translationY + backButton.height * 0.5f + padOffsetY
                next.add(
                    PillSpec(
                        leftPx = (cx - side * 0.5f).roundToInt(),
                        topPx = (cy - side * 0.5f).roundToInt(),
                        widthPx = side,
                        heightPx = side,
                        alpha = backButton.alpha.coerceIn(0f, 1f),
                    ),
                )
            }

            if (menu != null &&
                menu.visibility == View.VISIBLE &&
                menu.alpha > 0.01f &&
                menu.width > 0 &&
                menu.height > 0
            ) {
                val menuLeft = menu.left + menu.translationX
                val menuTop = menu.top + menu.translationY
                val menuAlpha = menu.alpha
                for (i in 0 until menu.childCount) {
                    val child = menu.getChildAt(i)
                    if (child !is ActionBarMenuItem) continue
                    if (child.visibility != View.VISIBLE) continue
                    if (child.isSearchFieldVisible) continue
                    val alpha = (menuAlpha * child.alpha).coerceIn(0f, 1f)
                    if (alpha <= 0.01f || child.width <= 0 || child.height <= 0) continue
                    val h = min(defaultPill, child.height - AndroidUtilities.dp(2f))
                        .coerceAtLeast(AndroidUtilities.dp(28f))
                    val w = if (child.width > maxCircleSide) {
                        (child.width - padSide).coerceAtLeast(h)
                    } else {
                        min(h, child.width.coerceAtLeast(AndroidUtilities.dp(28f)))
                    }
                    val isCircular = child.width <= maxCircleSide
                    val padOffsetX = if (isCircular) (child.paddingLeft - child.paddingRight) * 0.5f else 0f
                    val padOffsetY = if (isCircular) (child.paddingTop - child.paddingBottom) * 0.5f else 0f
                    val cx = menuLeft + child.left + child.translationX + child.width * 0.5f + padOffsetX
                    val cy = menuTop + child.top + child.translationY + child.height * 0.5f + padOffsetY
                    next.add(
                        PillSpec(
                            leftPx = (cx - w * 0.5f).roundToInt(),
                            topPx = (cy - h * 0.5f).roundToInt(),
                            widthPx = w,
                            heightPx = h,
                            alpha = alpha,
                        ),
                    )
                }
            }

            if (pillsState.value != next) {
                pillsState.value = ArrayList(next)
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
                    container.removeAllViews()
                } catch (_: Throwable) {
                }
                try {
                    (container.parent as? ViewGroup)?.removeView(container)
                } catch (_: Throwable) {
                }
            }
        }

        fun detach() {
            if (disposed) return
            disposed = true
            attached = false
            actionBar.removeCallbacks(attachRunnable)
            actionBar.removeCallbacks(reorderRunnable)
            attachPosted = false
            reorderPosted = false
            if (listenerRegistered) {
                listenerRegistered = false
                actionBar.removeOnAttachStateChangeListener(attachListener)
            }
            lastBackButton = null
            lastMenu = null
            scratchPills.clear()
            pillsState.value = emptyList()
            cleanupViewsOnly()
        }
    }

    @JvmStatic
    fun isEnabledNow(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            LiquidGlassConfig.isMaterialGlassComposeEnabled() &&
            LiquidGlassConfig.glassHeaderButtons
    }

    @JvmStatic
    fun create(actionBar: ViewGroup): Controller? {
        if (!isEnabledNow()) return null
        return Controller(actionBar)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @Composable
    private fun HeaderButtonsContent(pills: List<PillSpec>) {
        if (pills.isEmpty()) return
        val version = rememberGlassConfigVersion()
        MoltenMaterialGlassTheme(version = version) {
            val scheme = MaterialTheme.colorScheme
            val dark = Theme.isCurrentThemeDark()
            val density = LocalDensity.current
            val baseAppearance = remember(version) {
                val tuned = currentGlassAppearance(42.dp)
                tuned.copy(
                    rimStrength = (tuned.rimStrength * 0.65f).coerceAtMost(0.85f),
                    rimFloor = (tuned.rimFloor * 0.55f).coerceAtMost(0.10f),
                    shadeStrength = (tuned.shadeStrength * 0.70f).coerceAtMost(0.28f),
                )
            }
            val tintAlpha = remember(version) {
                currentGlassTintAlpha(0.75f)
            }
            val surfaceTint = remember(version, dark, scheme, tintAlpha) {
                applyGlassTint(
                    if (dark) scheme.surfaceContainerHigh else scheme.primaryContainer,
                ).copy(alpha = tintAlpha)
            }

            InlineGlass {
                Box(modifier = Modifier.fillMaxSize()) {
                    pills.forEach { pill ->
                        val widthDp = with(density) { pill.widthPx.toDp() }
                        val heightDp = with(density) { pill.heightPx.toDp() }
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(pill.leftPx, pill.topPx) }
                                .size(widthDp, heightDp)
                                .graphicsLayer { alpha = pill.alpha }
                                .glass(
                                    corners = GlassCorners(heightDp / 2f),
                                    tint = surfaceTint,
                                    appearance = baseAppearance,
                                ),
                        )
                    }
                }
            }
        }
    }
}

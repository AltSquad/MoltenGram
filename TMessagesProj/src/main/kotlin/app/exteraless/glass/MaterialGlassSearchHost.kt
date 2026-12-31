package app.exteraless.glass

import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper
import org.telegram.utils.glass.source.GlassSourceRenderNode

/**
 * Attaches a real Compose `:materialglass` stadium glass pill inside [GlassScope]
 * (`drawBackdropToScreen = false`) behind `FragmentSearchField`'s native `editText`,
 * icons, `additionalIconsLayout`, and `PillStackController` ping pill so search stays
 * true refractive glass without hiding trailing badges or intercepting touches/back-swipes.
 */
object MaterialGlassSearchHost {

    const val TAG = "MG_COMPOSE_SEARCH"

    private class StateHolder(initialBackdropRoot: View?) {
        val backdropTick: MutableIntState = mutableIntStateOf(0)
        val backdropRoot: MutableState<View?> = mutableStateOf(initialBackdropRoot)
        val glassSource: MutableState<GlassSourceRenderNode?> = mutableStateOf(null)
        val glassSourceRoot: MutableState<View?> = mutableStateOf(null)
        var lastTickMs: Long = 0L
        var wanted: Boolean = false
        var composed: Boolean = false
        var hostDetached: Boolean = false
    }

    /** Stored in the wrapper's tag; avoids WeakHashMap values pinning legacy parent views. */
    private class HostTag(val state: StateHolder)

    private fun stateOf(view: View): StateHolder? = (view.tag as? HostTag)?.state

    fun interface TextCallback {
        fun onText(text: String)
    }

    fun interface CloseCallback {
        fun onClose()
    }

    private fun isRendered(host: View): Boolean {
        if (host.visibility != View.VISIBLE || !host.isAttachedToWindow) return false
        if (host.width <= 0 || host.height <= 0) return false
        val state = stateOf(host) ?: return false
        if (!state.wanted || !state.composed) return false
        val compose = (host as? ViewGroup)?.getChildAt(0) as? ComposeView ?: return false
        return compose.visibility == View.VISIBLE &&
            compose.isAttachedToWindow &&
            compose.width > 0 &&
            compose.height > 0
    }

    @JvmStatic
    fun isActive(field: FrameLayout): Boolean {
        if (!LiquidGlassConfig.isMaterialGlassComposeEnabled()
            || !LiquidGlassConfig.glassMainHeader
            || LiquidGlassConfig.frostedHeaders
            || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        ) {
            return false
        }
        val child = findHost(field) ?: return false
        return isRendered(child)
    }

    @JvmStatic
    fun sync(
        field: FrameLayout,
        backdropRoot: View?,
        @Suppress("UNUSED_PARAMETER") legacyText: CharSequence?,
        @Suppress("UNUSED_PARAMETER") hintText: CharSequence?,
        allowed: Boolean,
        @Suppress("UNUSED_PARAMETER") onTextChanged: TextCallback?,
        @Suppress("UNUSED_PARAMETER") onClose: CloseCallback?,
    ): Boolean {
        val composeEnabled = LiquidGlassConfig.isMaterialGlassComposeEnabled()
            && LiquidGlassConfig.glassMainHeader
            && !LiquidGlassConfig.frostedHeaders
            && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val existing = findHost(field)
        if (!composeEnabled || !allowed) {
            existing?.let { host ->
                val state = stateOf(host)
                if (state != null) {
                    state.wanted = false
                }
                host.visibility = View.GONE
            }
            return false
        }
        val host = existing ?: createHost(field, backdropRoot)
        val state = stateOf(host) ?: return false
        state.wanted = true
        if (state.backdropRoot.value !== backdropRoot) {
            state.backdropRoot.value = backdropRoot
        }
        if (!field.isAttachedToWindow || field.windowToken == null || state.hostDetached) {
            host.visibility = View.GONE
            return false
        }
        if (!ensureComposeOwners(field)) {
            host.visibility = View.GONE
            return false
        }
        attachComposeIfNeeded(field, host, state)
        (host.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
            if (lp.width != LayoutHelper.MATCH_PARENT || lp.height != LayoutHelper.MATCH_PARENT ||
                lp.leftMargin != 0 || lp.topMargin != 0 || lp.rightMargin != 0 || lp.bottomMargin != 0
            ) {
                lp.width = LayoutHelper.MATCH_PARENT
                lp.height = LayoutHelper.MATCH_PARENT
                lp.setMargins(0, 0, 0, 0)
                host.layoutParams = lp
            }
        }
        host.visibility = View.VISIBLE
        invalidateBackdrop(field)
        return isRendered(host)
    }

    @JvmStatic
    fun setGlassSource(host: View, source: GlassSourceRenderNode?) {
        val target = (host as? FrameLayout)?.let { findHost(it) } ?: host
        val state = stateOf(target) ?: return
        setGlassSource(target, source, state.glassSourceRoot.value)
    }

    @JvmStatic
    fun setGlassSource(host: View, source: GlassSourceRenderNode?, sourceRoot: View?) {
        val target = (host as? FrameLayout)?.let { findHost(it) } ?: host
        val state = stateOf(target) ?: return
        var changed = false
        if (state.glassSource.value !== source) {
            state.glassSource.value = source
            changed = true
        }
        if (state.glassSourceRoot.value !== sourceRoot) {
            state.glassSourceRoot.value = sourceRoot
            changed = true
        }
        if (changed) {
            state.backdropTick.intValue = if (state.backdropTick.intValue == Int.MAX_VALUE) 0 else state.backdropTick.intValue + 1
            val compose = (target as? ViewGroup)?.getChildAt(0)
            if (compose != null) {
                GlassBackdropCapture.invalidate(compose)
                compose.invalidate()
            }
            target.invalidate()
        }
    }

    @JvmStatic
    fun setBlurredBackgroundVisibility(field: FrameLayout, visibility: Float) {
        val host = findHost(field) ?: return
        val clamped = visibility.coerceIn(0f, 1f)
        val wasHidden = host.alpha <= 0.001f
        if (kotlin.math.abs(host.alpha - clamped) > 0.001f) {
            host.alpha = clamped
            host.invalidate()
            if (wasHidden && clamped > 0.001f) {
                invalidateBackdrop(field)
            }
        }
    }

    @JvmStatic
    fun invalidateBackdrop(field: FrameLayout) {
        val host = findHost(field) ?: return
        if (host.visibility != View.VISIBLE || !host.isAttachedToWindow || host.alpha <= 0.001f) return
        val state = stateOf(host) ?: return
        val now = SystemClock.uptimeMillis()
        if (now >= state.lastTickMs && now - state.lastTickMs < 16L) return
        state.lastTickMs = now
        state.backdropTick.intValue = if (state.backdropTick.intValue == Int.MAX_VALUE) 0 else state.backdropTick.intValue + 1
        val compose = (host as? ViewGroup)?.getChildAt(0)
        if (compose != null) {
            GlassBackdropCapture.invalidate(compose)
            compose.invalidate()
        }
        host.invalidate()
    }

    @JvmStatic
    fun syncText(
        @Suppress("UNUSED_PARAMETER") field: FrameLayout,
        @Suppress("UNUSED_PARAMETER") legacyText: CharSequence?,
    ) {
        // Native EditText remains the single source of truth on top of the glass backdrop pill.
    }

    private fun findHost(parent: FrameLayout): View? {
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (child.tag is HostTag) {
                return child
            }
        }
        return null
    }

    private fun attachComposeIfNeeded(field: FrameLayout, wrapper: View, state: StateHolder) {
        if (wrapper !is ViewGroup || wrapper.childCount > 0) return
        if (!wrapper.isAttachedToWindow || !ensureComposeOwners(wrapper)) return
        val composeView = ComposeView(field.context).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                DisposableEffect(Unit) {
                    state.composed = true
                    onDispose {
                        state.composed = false
                    }
                }
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val dark = remember(version) { Theme.isCurrentThemeDark() }
                    val scheme = MaterialTheme.colorScheme
                    val appearance = remember(version) {
                        currentGlassAppearance(40.dp)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha(0.80f)
                    }
                    val surfaceTint = remember(version, dark, scheme) {
                        applyGlassTint(if (dark) scheme.surfaceContainerHigh else scheme.primaryContainer)
                    }
                    val activeBackdropRoot = state.backdropRoot.value
                    if (activeBackdropRoot == null) {
                        InlineGlass {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .glass(appearance = appearance) {
                                        corners = GlassCorners((size.height / 2f).coerceAtLeast(0f).toDp())
                                        tint = surfaceTint.copy(alpha = tintAlpha)
                                    },
                            )
                        }
                    } else {
                        GlassScope(
                            modifier = Modifier.fillMaxSize(),
                            appearance = appearance,
                            drawBackdropToScreen = false,
                        ) {
                            GlassCapturedBackdrop(
                                hostView = this@apply,
                                backdropRoot = activeBackdropRoot,
                                modifier = Modifier.drawBehind {
                                    @Suppress("UNUSED_EXPRESSION")
                                    state.backdropTick.intValue
                                },
                                glassSource = state.glassSource.value,
                                glassSourceRoot = state.glassSourceRoot.value,
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .glass(appearance = appearance) {
                                        corners = GlassCorners((size.height / 2f).coerceAtLeast(0f).toDp())
                                        tint = surfaceTint.copy(alpha = tintAlpha)
                                    },
                            )
                        }
                    }
                }
            }
        }
        wrapper.addView(composeView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun createHost(field: FrameLayout, backdropRoot: View?): View {
        val state = StateHolder(backdropRoot)
        val wrapper = GlassGuardFrameLayout(field.context).apply {
            tag = HostTag(state)
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            visibility = View.GONE
        }
        wrapper.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                state.hostDetached = false
                if (!state.wanted) {
                    wrapper.visibility = View.GONE
                    return
                }
                if (!ensureComposeOwners(field)) {
                    wrapper.visibility = View.GONE
                    return
                }
                attachComposeIfNeeded(field, wrapper, state)
                wrapper.visibility = View.VISIBLE
            }

            override fun onViewDetachedFromWindow(v: View) {
                state.hostDetached = true
                state.composed = false
                wrapper.visibility = View.GONE
            }
        })
        field.clipChildren = false
        field.addView(wrapper, 0, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        return wrapper
    }
}

package app.exteraless.glass

import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.components.GlassButton
import dev.supergooey.materialglass.components.GlassButtonDefaults
import dev.supergooey.materialglass.components.GlassButtonSize
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.messenger.AndroidUtilities
import org.telegram.ui.ActionBar.Theme

/**
 * Attaches a real Compose `:materialglass` [GlassButton] inside [InlineGlass] to
 * `ButtonWithCounterView` when MaterialGlass (Compose) is enabled on Android 14+.
 * Falls back transparently to legacy drawing until the Compose host is actually attached,
 * composed and laid out (or whenever Compose is disabled / detached).
 */
object MaterialGlassButtonHost {

    const val TAG = "MG_COMPOSE_BUTTON"

    private class StateHolder {
        val label: MutableState<String> = mutableStateOf("")
        val subLabel: MutableState<String> = mutableStateOf("")
        val filled: MutableState<Boolean> = mutableStateOf(true)
        val neutral: MutableState<Boolean> = mutableStateOf(false)
        val enabled: MutableState<Boolean> = mutableStateOf(true)
        val compact: MutableState<Boolean> = mutableStateOf(false)
        var wanted: Boolean = false
        var composed: Boolean = false
        var hostDetached: Boolean = false
        var reportedReady: Boolean = false
        var notifyReadyCheck: (() -> Unit)? = null
    }

    /** Stored in the wrapper's tag so no global WeakHashMap value can pin a legacy parent view. */
    private class HostTag(val state: StateHolder)

    private fun stateOf(view: View): StateHolder? = (view.tag as? HostTag)?.state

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
    fun isActive(button: FrameLayout): Boolean {
        if (!LiquidGlassConfig.isMaterialGlassComposeEnabled() || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return false
        }
        val host = findHost(button) ?: return false
        return isRendered(host)
    }

    @JvmStatic
    fun sync(
        button: FrameLayout,
        label: CharSequence?,
        subLabel: CharSequence?,
        filled: Boolean,
        neutral: Boolean,
        enabled: Boolean,
        visible: Boolean,
    ): Boolean {
        val composeEnabled = LiquidGlassConfig.isMaterialGlassComposeEnabled()
            && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val textStr = label?.toString()?.trim().orEmpty()
        val existing = findHost(button)
        if (!composeEnabled || !visible || textStr.isEmpty()) {
            existing?.let { host ->
                stateOf(host)?.let { state ->
                    state.wanted = false
                    state.reportedReady = false
                }
                host.visibility = View.GONE
            }
            return false
        }
        val host = existing ?: createHost(button)
        val state = stateOf(host) ?: return false
        state.wanted = true
        state.label.value = textStr
        state.subLabel.value = subLabel?.toString()?.trim().orEmpty()
        state.filled.value = filled
        state.neutral.value = neutral
        state.enabled.value = enabled
        val buttonHeight = if (button.height > 0) button.height else button.measuredHeight
        state.compact.value = buttonHeight in 1..AndroidUtilities.dp(36f)

        if (!button.isAttachedToWindow || button.windowToken == null || state.hostDetached) {
            state.reportedReady = false
            host.visibility = View.GONE
            return false
        }
        if (!ensureComposeOwners(button)) {
            host.visibility = View.GONE
            return false
        }
        attachComposeIfNeeded(button, host, state)
        host.visibility = View.VISIBLE
        ensureSizedToParent(button, host)
        val ready = isRendered(host)
        if (ready) {
            state.reportedReady = true
        }
        return ready
    }

    private fun resyncButtonCaller(button: FrameLayout) {
        // ButtonWithCounterView.setEnabled always calls syncMaterialGlassButton(), even when the
        // value is unchanged, and starts no animator in that case. This lets the host hand legacy
        // drawing back to the caller when it becomes ready or detaches without changing its API.
        val enabled = button.isEnabled
        button.isEnabled = enabled
    }

    private fun attachComposeIfNeeded(button: FrameLayout, wrapper: View, state: StateHolder) {
        if (wrapper !is ViewGroup || wrapper.childCount > 0) return
        if (!wrapper.isAttachedToWindow || !ensureComposeOwners(wrapper)) return
        val composeView = ComposeView(button.context).apply {
            isClickable = false
            isFocusable = false
            clipChildren = false
            clipToPadding = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                DisposableEffect(Unit) {
                    state.composed = true
                    state.notifyReadyCheck?.invoke()
                    onDispose {
                        state.composed = false
                        state.reportedReady = false
                    }
                }
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val buttonSize = if (state.compact.value) GlassButtonSize.ExtraSmall else GlassButtonSize.Small
                    val appearance = remember(version, buttonSize) {
                        currentGlassAppearance(buttonSize.height, isSwitch = true)
                    }
                    val isNeutral = state.neutral.value
                    val isAccent = state.filled.value && !isNeutral
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha(GlassButtonDefaults.TintAlpha)
                    }
                    val dark = remember(version) { Theme.isCurrentThemeDark() }
                    val scheme = MaterialTheme.colorScheme
                    val containerColor = remember(version, dark, scheme, isAccent, isNeutral) {
                        when {
                            isAccent -> applyGlassTint(scheme.primary).copy(alpha = 1f)
                            isNeutral -> applyGlassTint(if (dark) scheme.surfaceContainerHigh else scheme.primaryContainer).copy(alpha = 1f)
                            else -> applyGlassTint(scheme.primaryContainer).copy(alpha = 1f)
                        }
                    }
                    val contentColor = remember(version, dark, scheme, containerColor, tintAlpha, isAccent, isNeutral) {
                        val hasCustomTint = SolegramGlass.tintColor(null) != 0 && LiquidGlassConfig.glassTintAmount > 0
                        val backdrop = if (dark) Color(0xFF141416) else Color.White
                        val effectiveBg = lerp(backdrop, containerColor, tintAlpha.coerceIn(0f, 1f))
                        when {
                            hasCustomTint || tintAlpha < 0.50f -> {
                                if (effectiveBg.luminance() > 0.40f) Color(0xFF141416) else Color.White
                            }
                            isAccent -> scheme.onPrimary
                            isNeutral -> if (dark) scheme.onSurface else scheme.onPrimaryContainer
                            else -> scheme.onPrimaryContainer
                        }
                    }
                    val colors = GlassButtonDefaults.colors(
                        containerColor = containerColor,
                        contentColor = contentColor,
                    )
                    val contentPadding = if (state.compact.value) {
                        PaddingValues(horizontal = 12.dp)
                    } else {
                        GlassButtonDefaults.contentPadding(buttonSize)
                    }
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        InlineGlass {
                            GlassButton(
                                onClick = { button.performClick() },
                                size = buttonSize,
                                enabled = state.enabled.value,
                                colors = colors,
                                tintAlpha = tintAlpha,
                                appearance = appearance,
                                contentPadding = contentPadding,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = state.label.value,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val sub = state.subLabel.value
                                    if (sub.isNotEmpty()) {
                                        Text(
                                            text = sub,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> state.notifyReadyCheck?.invoke() }
        }
        wrapper.addView(
            composeView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER,
            ),
        )
    }

    private fun ensureSizedToParent(button: ViewGroup, host: View) {
        val pw = button.width
        val ph = button.height
        if (pw <= 0 || ph <= 0) {
            return
        }
        if (host.width != pw
            || host.height != ph
            || host.measuredWidth != pw
            || host.measuredHeight != ph
            || host.isLayoutRequested
        ) {
            val compose = (host as? ViewGroup)?.getChildAt(0) as? ComposeView
            if (compose == null
                || !host.isAttachedToWindow
                || !compose.isAttachedToWindow
                || compose.windowToken == null
                || compose.rootView?.isAttachedToWindow != true
                || !ensureComposeOwners(compose)
            ) {
                if (!host.isLayoutRequested) {
                    host.requestLayout()
                }
                return
            }
            host.measure(
                View.MeasureSpec.makeMeasureSpec(pw, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(ph, View.MeasureSpec.EXACTLY),
            )
            host.layout(0, 0, pw, ph)
        }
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

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun createHost(button: FrameLayout): View {
        val state = StateHolder()
        val wrapper = GlassGuardFrameLayout(button.context).apply {
            tag = HostTag(state)
            isClickable = false
            isFocusable = false
            clipChildren = false
            clipToPadding = false
            visibility = View.GONE
        }
        var pendingWork: Runnable? = null
        var pendingNotify: Runnable? = null
        fun cancelPending() {
            pendingWork?.let { wrapper.removeCallbacks(it) }
            pendingNotify?.let { wrapper.removeCallbacks(it) }
            pendingWork = null
            pendingNotify = null
        }
        fun scheduleReadyNotify() {
            if (!state.wanted || state.reportedReady || !state.composed) return
            if (!wrapper.isAttachedToWindow || !button.isAttachedToWindow) return
            if (pendingNotify != null) return
            val r = Runnable {
                pendingNotify = null
                if (!state.wanted || !state.composed || state.reportedReady) return@Runnable
                if (!wrapper.isAttachedToWindow || !button.isAttachedToWindow) return@Runnable
                if (isRendered(wrapper)) {
                    state.reportedReady = true
                    resyncButtonCaller(button)
                }
            }
            pendingNotify = r
            wrapper.post(r)
        }
        state.notifyReadyCheck = {
            if (isRendered(wrapper)) {
                scheduleReadyNotify()
            } else if (!state.wanted || !wrapper.isAttachedToWindow) {
                state.reportedReady = false
            }
        }
        wrapper.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            state.notifyReadyCheck?.invoke()
        }
        wrapper.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                state.hostDetached = false
                if (!state.wanted) {
                    wrapper.visibility = View.GONE
                    return
                }
                if (!ensureComposeOwners(button)) {
                    wrapper.visibility = View.GONE
                    return
                }
                attachComposeIfNeeded(button, wrapper, state)
                wrapper.visibility = View.VISIBLE
                pendingWork?.let { wrapper.removeCallbacks(it) }
                val r = Runnable {
                    pendingWork = null
                    if (!state.wanted || !wrapper.isAttachedToWindow || wrapper.visibility != View.VISIBLE) {
                        return@Runnable
                    }
                    val h = button.height
                    state.compact.value = h in 1..AndroidUtilities.dp(36f)
                    ensureSizedToParent(button, wrapper)
                    state.notifyReadyCheck?.invoke()
                }
                pendingWork = r
                wrapper.post(r)
            }

            override fun onViewDetachedFromWindow(v: View) {
                cancelPending()
                state.hostDetached = true
                state.composed = false
                state.reportedReady = false
                wrapper.visibility = View.GONE
                resyncButtonCaller(button)
            }
        })
        button.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (wrapper.visibility == View.VISIBLE) {
                val h = button.height
                state.compact.value = h in 1..AndroidUtilities.dp(36f)
                ensureSizedToParent(button, wrapper)
            }
            state.notifyReadyCheck?.invoke()
        }
        button.clipChildren = false
        button.addView(
            wrapper,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER,
            ),
        )
        return wrapper
    }
}

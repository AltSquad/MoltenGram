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
import java.util.WeakHashMap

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
        var lastTickMs: Long = 0L
    }

    private val states = WeakHashMap<View, StateHolder>()

    fun interface TextCallback {
        fun onText(text: String)
    }

    fun interface CloseCallback {
        fun onClose()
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
        if (child.visibility != View.VISIBLE || !child.isAttachedToWindow) {
            return false
        }
        val compose = (child as? ViewGroup)?.getChildAt(0) as? ComposeView ?: return false
        return compose.isAttachedToWindow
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
        if (!composeEnabled || !allowed || !ensureComposeOwners(field)) {
            existing?.visibility = View.GONE
            return false
        }
        val host = existing ?: createHost(field, backdropRoot)
        val state = states.getOrPut(host) { StateHolder(backdropRoot) }
        state.backdropRoot.value = backdropRoot
        host.visibility = View.VISIBLE
        invalidateBackdrop(field)
        return true
    }

    @JvmStatic
    fun invalidateBackdrop(field: FrameLayout) {
        val host = findHost(field) ?: return
        val state = states[host] ?: return
        val now = SystemClock.uptimeMillis()
        if (now - state.lastTickMs >= 16L) {
            state.lastTickMs = now
            state.backdropTick.intValue = if (state.backdropTick.intValue == Int.MAX_VALUE) 0 else state.backdropTick.intValue + 1
        }
        (host as? ViewGroup)?.getChildAt(0)?.invalidate()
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
            if (TAG == child.tag) {
                return child
            }
        }
        return null
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun createHost(field: FrameLayout, backdropRoot: View?): View {
        val state = StateHolder(backdropRoot)
        val wrapper = GlassGuardFrameLayout(field.context).apply {
            tag = TAG
            states[this] = state
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        val composeView = ComposeView(field.context).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 0f
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val dark = remember(version) { Theme.isCurrentThemeDark() }
                    val scheme = MaterialTheme.colorScheme
                    val appearance = remember(version) {
                        currentGlassAppearance(40.dp, isSwitch = true)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha(0.80f)
                    }
                    val surfaceTint = remember(version, dark, scheme) {
                        currentGlassNeutralSurfaceTint(dark, scheme)
                    }
                    val activeBackdropRoot = state.backdropRoot.value
                    if (activeBackdropRoot == null) {
                        InlineGlass {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .glass(appearance = appearance) {
                                        corners = GlassCorners((size.height / 2f).coerceAtLeast(0f).toDp())
                                        tint = surfaceTint.copy(alpha = surfaceTint.alpha * tintAlpha)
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
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .glass(appearance = appearance) {
                                        corners = GlassCorners((size.height / 2f).coerceAtLeast(0f).toDp())
                                        tint = surfaceTint.copy(alpha = surfaceTint.alpha * tintAlpha)
                                    },
                            )
                        }
                    }
                }
            }
        }
        wrapper.addView(composeView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        field.clipChildren = false
        field.addView(wrapper, 0, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        return wrapper
    }
}

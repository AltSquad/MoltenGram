package app.exteraless.glass

import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import dev.supergooey.materialglass.components.GlassSearchBar
import dev.supergooey.materialglass.components.GlassSearchBarDefaults
import dev.supergooey.materialglass.glass.GlassScope
import org.telegram.messenger.LocaleController
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper
import java.util.WeakHashMap

/**
 * Attaches a real Compose `:materialglass` [GlassSearchBar] inside [GlassScope] to
 * `FragmentSearchField` when MaterialGlass (Compose) is enabled on Android 14+ (and no
 * filter chips or pill-stack overlay occupy the field).
 */
object MaterialGlassSearchHost {

    const val TAG = "MG_COMPOSE_SEARCH"

    private class StateHolder {
        val textState = TextFieldState()
        val hint: MutableState<String> = mutableStateOf("")
        val expanded: MutableState<Boolean> = mutableStateOf(true)
        var onTextChanged: ((String) -> Unit)? = null
        var onClose: (() -> Unit)? = null
        var syncingFromLegacy = false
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
        if (!LiquidGlassConfig.isMaterialGlassComposeEnabled() || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return false
        }
        val child = findHost(field) ?: return false
        return child.visibility == View.VISIBLE
    }

    @JvmStatic
    fun sync(
        field: FrameLayout,
        backdropRoot: View?,
        legacyText: CharSequence?,
        hintText: CharSequence?,
        allowed: Boolean,
        onTextChanged: TextCallback?,
        onClose: CloseCallback?,
    ): Boolean {
        val composeEnabled = LiquidGlassConfig.isMaterialGlassComposeEnabled()
            && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val existing = findHost(field)
        if (!composeEnabled || !allowed) {
            existing?.visibility = View.GONE
            return false
        }
        val host = existing ?: createHost(field, backdropRoot)
        val state = states.getOrPut(host) { StateHolder() }
        state.onTextChanged = if (onTextChanged != null) {
            { s -> onTextChanged.onText(s) }
        } else {
            null
        }
        state.onClose = if (onClose != null) {
            { onClose.onClose() }
        } else {
            null
        }
        state.hint.value = hintText?.toString().orEmpty()
        val target = legacyText?.toString().orEmpty()
        if (state.textState.text.toString() != target) {
            state.syncingFromLegacy = true
            try {
                state.textState.setTextAndPlaceCursorAtEnd(target)
            } finally {
                state.syncingFromLegacy = false
            }
        }
        state.expanded.value = true
        host.visibility = View.VISIBLE
        return true
    }

    @JvmStatic
    fun syncText(field: FrameLayout, legacyText: CharSequence?) {
        val host = findHost(field) ?: return
        val state = states[host] ?: return
        val target = legacyText?.toString().orEmpty()
        if (state.textState.text.toString() != target) {
            state.syncingFromLegacy = true
            try {
                state.textState.setTextAndPlaceCursorAtEnd(target)
            } finally {
                state.syncingFromLegacy = false
            }
        }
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
        val state = StateHolder()
        return ComposeView(field.context).apply {
            tag = TAG
            states[this] = state
            clipChildren = false
            clipToPadding = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val appearance = remember(version) {
                        currentGlassAppearance(GlassSearchBarDefaults.Height)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha()
                    }
                    val fallbackBg = remember(version) {
                        Theme.getColor(Theme.key_windowBackgroundWhite)
                    }
                    LaunchedEffect(state.textState) {
                        snapshotFlow { state.textState.text.toString() }.collect { text ->
                            if (!state.syncingFromLegacy) {
                                state.onTextChanged?.invoke(text)
                            }
                        }
                    }
                    GlassScope(
                        modifier = Modifier.fillMaxSize(),
                        appearance = appearance,
                    ) {
                        GlassCapturedBackdrop(
                            hostView = this@apply,
                            backdropRoot = backdropRoot,
                            fallbackColor = fallbackBg,
                        )
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) {
                            GlassSearchBar(
                                expanded = state.expanded.value,
                                onExpandedChange = { exp ->
                                    if (!exp) {
                                        if (state.textState.text.isNotEmpty()) {
                                            state.textState.clearText()
                                        }
                                        state.onClose?.invoke()
                                    } else {
                                        state.expanded.value = true
                                    }
                                },
                                state = state.textState,
                                openDescription = LocaleController.getString(R.string.Search),
                                closeDescription = LocaleController.getString(R.string.Close),
                                placeholder = state.hint.value,
                                appearance = appearance,
                                tintAlpha = tintAlpha,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Filled.Search, contentDescription = null)
                            }
                        }
                    }
                }
            }
            field.clipChildren = false
            field.addView(this, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        }
    }
}

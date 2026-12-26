package app.exteraless.glass

import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.components.GlassChipDefaults
import dev.supergooey.materialglass.components.GlassFilterChip
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.ui.Components.LayoutHelper
import java.util.WeakHashMap

/**
 * Attaches a horizontal row of real Compose `:materialglass` [GlassFilterChip]s inside
 * [InlineGlass] to `FilterTabsView` (folder bar in `DialogsActivity`) when MaterialGlass
 * (Compose) is enabled on Android 14+.
 */
object MaterialGlassFilterChipsHost {

    const val TAG = "MG_COMPOSE_CHIPS"

    data class ChipEntry(
        val id: Int,
        val title: String,
        val counter: Int,
    )

    private class StateHolder {
        val entries: MutableState<List<ChipEntry>> = mutableStateOf(emptyList())
        val selectedId: MutableIntState = mutableIntStateOf(-1)
        var onSelect: ((Int, Int) -> Unit)? = null
    }

    private val states = WeakHashMap<View, StateHolder>()

    fun interface ChipSelectListener {
        fun onSelect(position: Int, id: Int)
    }

    @JvmStatic
    fun isActive(host: FrameLayout): Boolean {
        if (!LiquidGlassConfig.isMaterialGlassComposeEnabled() || Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return false
        }
        val child = findHost(host) ?: return false
        return child.visibility == View.VISIBLE
    }

    @JvmStatic
    fun sync(
        host: FrameLayout,
        entries: List<ChipEntry>?,
        selectedId: Int,
        allowed: Boolean,
        listener: ChipSelectListener?,
    ): Boolean {
        val composeEnabled = LiquidGlassConfig.isMaterialGlassComposeEnabled()
            && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val list = entries.orEmpty()
        val existing = findHost(host)
        if (!composeEnabled || !allowed || list.isEmpty()) {
            existing?.visibility = View.GONE
            return false
        }
        val wrapper = existing ?: createHost(host)
        val state = states.getOrPut(wrapper) { StateHolder() }
        state.entries.value = list
        state.selectedId.intValue = selectedId
        state.onSelect = if (listener != null) {
            { pos, id -> listener.onSelect(pos, id) }
        } else {
            null
        }
        wrapper.visibility = View.VISIBLE
        return true
    }

    @JvmStatic
    fun syncSelected(host: FrameLayout, selectedId: Int) {
        val wrapper = findHost(host) ?: return
        states[wrapper]?.selectedId?.intValue = selectedId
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
    private fun createHost(parent: FrameLayout): View {
        val state = StateHolder()
        val wrapper = TouchLockFrameLayout(parent.context, releaseVertical = false).apply {
            tag = TAG
            states[this] = state
            clipChildren = false
            clipToPadding = false
        }
        val composeView = ComposeView(parent.context).apply {
            clipChildren = false
            clipToPadding = false
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                val version = rememberGlassConfigVersion()
                MoltenMaterialGlassTheme(version = version) {
                    val appearance = remember(version) {
                        currentGlassAppearance(GlassChipDefaults.Height, isSwitch = true)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha()
                    }
                    val items = state.entries.value
                    val activeId = state.selectedId.intValue
                    InlineGlass {
                        LazyRow(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            itemsIndexed(items, key = { _, e -> e.id }) { index, entry ->
                                val labelText = if (entry.counter > 0) "${entry.title} ${entry.counter}" else entry.title
                                GlassFilterChip(
                                    selected = entry.id == activeId,
                                    onSelectedChange = { _ ->
                                        state.selectedId.intValue = entry.id
                                        state.onSelect?.invoke(index, entry.id)
                                    },
                                    appearance = appearance,
                                    tintAlpha = tintAlpha,
                                ) {
                                    Text(
                                        text = labelText,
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
        wrapper.addView(composeView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        parent.addView(wrapper, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        return wrapper
    }
}

package app.exteraless.glass

import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.glass.GlassCorners
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.InlineGlass
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper

/**
 * Attaches a real Compose `:materialglass` stadium glass pill inside [GlassScope]
 * (`drawBackdropToScreen = false`) behind `FragmentSearchField`'s native `editText`,
 * icons, `additionalIconsLayout`, and `PillStackController` ping pill so search stays
 * true refractive glass without hiding trailing badges or intercepting touches/back-swipes.
 */
object MaterialGlassSearchHost {

    const val TAG = "MG_COMPOSE_SEARCH"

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
        @Suppress("UNUSED_PARAMETER") legacyText: CharSequence?,
        @Suppress("UNUSED_PARAMETER") hintText: CharSequence?,
        allowed: Boolean,
        @Suppress("UNUSED_PARAMETER") onTextChanged: TextCallback?,
        @Suppress("UNUSED_PARAMETER") onClose: CloseCallback?,
    ): Boolean {
        val composeEnabled = LiquidGlassConfig.isMaterialGlassComposeEnabled()
            && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val existing = findHost(field)
        if (!composeEnabled || !allowed || !ensureComposeOwners(field)) {
            existing?.visibility = View.GONE
            return false
        }
        val host = existing ?: createHost(field, backdropRoot)
        host.visibility = View.VISIBLE
        return true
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
        return ComposeView(field.context).apply {
            tag = TAG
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
                        currentGlassAppearance(40.dp)
                    }
                    val tintAlpha = remember(version) {
                        currentGlassTintAlpha()
                    }
                    val surfaceTint = remember(version, dark, scheme) {
                        val raw = currentGlassSurfaceTint(dark, scheme)
                        if (dark) {
                            raw
                        } else if (SolegramGlass.tintColor(null) != 0 && LiquidGlassConfig.glassTintAmount > 0) {
                            raw
                        } else {
                            lerp(Color.White, scheme.surfaceContainerHighest, 0.30f)
                        }
                    }
                    if (backdropRoot == null) {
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
                                backdropRoot = backdropRoot,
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
            field.clipChildren = false
            field.addView(this, 0, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.CENTER))
        }
    }
}

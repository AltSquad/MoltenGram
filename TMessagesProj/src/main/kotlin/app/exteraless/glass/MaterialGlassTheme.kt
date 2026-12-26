package app.exteraless.glass

import android.content.Context
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.exteraless.appearance.AppearanceConfig
import com.google.android.material.color.utilities.Hct
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.GlassScope
import dev.supergooey.materialglass.glass.sizedFor
import org.telegram.ui.ActionBar.Theme
import tw.nekomimi.nekogram.helpers.MonetHelper
import kotlin.math.abs

/**
 * Prevents `ActionBarLayout` swipe-back and `RecyclerListView` interception while pressing or
 * horizontally dragging an inline Compose control (both OFF -> ON and ON -> OFF), while still
 * releasing clearly vertical drags back to the scrolling list.
 */
internal class TouchLockFrameLayout(
    context: Context,
    private val releaseVertical: Boolean = true,
) : FrameLayout(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lockedHorizontal = false
    private var releasedVertical = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                lockedHorizontal = false
                releasedVertical = false
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(ev.rawX - downX)
                val dy = abs(ev.rawY - downY)
                if (!lockedHorizontal && !releasedVertical) {
                    if (dx > touchSlop * 0.4f && dx >= dy) {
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
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                lockedHorizontal = false
                releasedVertical = false
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return super.dispatchTouchEvent(ev)
    }
}

/**
 * Draws the live clipped pixels of [backdropRoot] into a [GlassScope]'s content layer over a
 * solid theme background, avoiding nested `GlassSourceRenderNode` RenderEffects and recursion.
 */
@Composable
internal fun GlassScope.GlassCapturedBackdrop(
    hostView: View,
    backdropRoot: View?,
    modifier: Modifier = Modifier,
    fallbackColor: Int = Theme.getColor(Theme.key_windowBackgroundWhite),
) {
    val locView = remember { IntArray(2) }
    val locRoot = remember { IntArray(2) }
    val guard = remember { BooleanArray(1) }
    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(Color(fallbackColor))
                val root = backdropRoot ?: return@drawBehind
                val nc = drawContext.canvas.nativeCanvas
                if (!guard[0]
                    && nc.isHardwareAccelerated
                    && root !== hostView
                    && root.visibility == View.VISIBLE
                    && root.width > 0
                    && root.height > 0
                ) {
                    hostView.getLocationInWindow(locView)
                    root.getLocationInWindow(locRoot)
                    val dx = (locRoot[0] - locView[0]).toFloat()
                    val dy = (locRoot[1] - locView[1]).toFloat()
                    guard[0] = true
                    nc.save()
                    try {
                        nc.clipRect(0f, 0f, size.width, size.height)
                        nc.translate(dx, dy)
                        root.draw(nc)
                    } finally {
                        nc.restore()
                        guard[0] = false
                    }
                }
            },
    )
}

@Composable
internal fun rememberGlassConfigVersion(): Int {
    var ver by remember { mutableIntStateOf(LiquidGlassConfig.version) }
    DisposableEffect(Unit) {
        val listener = LiquidGlassConfig.Listener {
            ver = LiquidGlassConfig.version
        }
        LiquidGlassConfig.addListener(listener)
        onDispose { LiquidGlassConfig.removeListener(listener) }
    }
    return ver
}

internal fun currentGlassAppearance(height: Dp, isSwitch: Boolean = false): GlassAppearance {
    val base = GlassAppearance().sizedFor(height)
    val bevelScale = LiquidGlassConfig.materialGlassBevelScale()
    val strength = LiquidGlassConfig.materialGlassStrength()
    val aberration = LiquidGlassConfig.materialGlassAberration()
    val blurDp = LiquidGlassConfig.materialGlassBlurDp().dp
    return base.copy(
        bevelWidth = (base.bevelWidth * bevelScale).coerceIn(3.dp, height * 0.45f),
        extrusion = (base.extrusion * bevelScale).coerceIn(1.5.dp, 12.dp),
        strength = if (isSwitch) (strength * 0.55f).coerceIn(10f, 120f) else strength,
        aberration = if (isSwitch) (aberration * 0.35f).coerceIn(0f, 24f) else aberration,
        blurRadius = if (isSwitch) (blurDp * 0.5f) else blurDp,
    )
}

internal fun currentGlassTintAlpha(): Float = LiquidGlassConfig.materialGlassTintAlpha()

internal fun currentGlassSurfaceTint(dark: Boolean, scheme: ColorScheme): Color {
    val tintColor = SolegramGlass.tintColor(null)
    if (tintColor != 0 && LiquidGlassConfig.glassTintAmount > 0) {
        return Color(tintColor or 0xFF000000.toInt())
    }
    return if (dark) {
        scheme.surfaceContainerHigh
    } else {
        Color.White
    }
}

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MoltenMaterialGlassTheme(
    version: Int = rememberGlassConfigVersion(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val dark = remember(version) { Theme.isCurrentThemeDark() }
    val useMonet = remember(version) { MonetHelper.useMonetMd3Colors() }
    val accentInt = remember(version) { Theme.getColor(Theme.key_featuredStickers_addButton) }
    val colorScheme = remember(version, dark, useMonet, accentInt, context) {
        if (useMonet) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            val seed = if (accentInt != 0) Color(accentInt or 0xFF000000.toInt()) else Color(0xFF4CAF50)
            buildMoltenColorScheme(seed, dark)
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

private fun buildMoltenColorScheme(seed: Color, dark: Boolean): ColorScheme {
    val s = AppearanceConfig.createDynamicScheme(
        AppearanceConfig.MONET_PALETTE_EXPRESSIVE,
        Hct.fromInt(seed.toArgb() or 0xFF000000.toInt()),
        dark,
        0.0,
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

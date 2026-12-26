package app.exteraless.glass

import android.os.Build
import androidx.annotation.RequiresApi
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.exteraless.appearance.AppearanceConfig
import com.google.android.material.color.utilities.Hct
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.sizedFor
import org.telegram.ui.ActionBar.Theme
import tw.nekomimi.nekogram.helpers.MonetHelper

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

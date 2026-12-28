package app.exteraless.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight Material 24x24 [ImageVector] definitions for icons that live outside
 * `androidx.compose.material:material-icons-core`, letting MoltenGram drop the multi-megabyte
 * `material-icons-extended` dependency.
 */
object MaterialGlassIcons {

    private inline fun materialIcon(
        name: String,
        pathFillType: PathFillType = PathFillType.NonZero,
        block: PathBuilder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = "MaterialGlass.$name",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).path(
        fill = SolidColor(Color.Black),
        fillAlpha = 1f,
        stroke = null,
        strokeAlpha = 1f,
        strokeLineWidth = 1f,
        strokeLineCap = StrokeCap.Butt,
        strokeLineJoin = StrokeJoin.Bevel,
        strokeLineMiter = 1f,
        pathFillType = pathFillType,
        pathBuilder = block,
    ).build()

    private inline fun materialIconMulti(
        name: String,
        block: ImageVector.Builder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = "MaterialGlass.$name",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(block).build()

    private fun ImageVector.Builder.fillPath(
        pathFillType: PathFillType = PathFillType.NonZero,
        block: PathBuilder.() -> Unit,
    ) {
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = pathFillType,
            pathBuilder = block,
        )
    }

    val AttachFile: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("AttachFile") {
            moveTo(16.5f, 6.0f)
            verticalLineToRelative(11.5f)
            curveToRelative(0.0f, 2.21f, -1.79f, 4.0f, -4.0f, 4.0f)
            reflectiveCurveToRelative(-4.0f, -1.79f, -4.0f, -4.0f)
            verticalLineTo(5.0f)
            curveToRelative(0.0f, -1.38f, 1.12f, -2.5f, 2.5f, -2.5f)
            reflectiveCurveToRelative(2.5f, 1.12f, 2.5f, 2.5f)
            verticalLineToRelative(10.5f)
            curveToRelative(0.0f, 0.55f, -0.45f, 1.0f, -1.0f, 1.0f)
            reflectiveCurveToRelative(-1.0f, -0.45f, -1.0f, -1.0f)
            verticalLineTo(6.0f)
            horizontalLineTo(10.0f)
            verticalLineToRelative(9.5f)
            curveToRelative(0.0f, 1.38f, 1.12f, 2.5f, 2.5f, 2.5f)
            reflectiveCurveToRelative(2.5f, -1.12f, 2.5f, -2.5f)
            verticalLineTo(5.0f)
            curveToRelative(0.0f, -2.21f, -1.79f, -4.0f, -4.0f, -4.0f)
            reflectiveCurveTo(7.0f, 2.79f, 7.0f, 5.0f)
            verticalLineToRelative(12.5f)
            curveToRelative(0.0f, 3.04f, 2.46f, 5.5f, 5.5f, 5.5f)
            reflectiveCurveToRelative(5.5f, -2.46f, 5.5f, -5.5f)
            verticalLineTo(6.0f)
            horizontalLineTo(16.5f)
            close()
        }
    }

    val Bedtime: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("Bedtime") {
            moveTo(12.34f, 2.02f)
            curveTo(6.59f, 1.82f, 2.0f, 6.42f, 2.0f, 12.0f)
            curveToRelative(0.0f, 5.52f, 4.48f, 10.0f, 10.0f, 10.0f)
            curveToRelative(3.71f, 0.0f, 6.93f, -2.02f, 8.66f, -5.02f)
            curveToRelative(-7.51f, -0.25f, -12.09f, -8.43f, -8.32f, -14.96f)
            close()
        }
    }

    val Bookmark: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("Bookmark") {
            moveTo(17.0f, 3.0f)
            horizontalLineTo(7.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(16.0f)
            lineToRelative(7.0f, -3.0f)
            lineToRelative(7.0f, 3.0f)
            verticalLineTo(5.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            close()
        }
    }

    val Campaign: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIconMulti("Campaign") {
            fillPath {
                moveTo(18.0f, 11.0f)
                verticalLineToRelative(2.0f)
                horizontalLineToRelative(4.0f)
                verticalLineToRelative(-2.0f)
                horizontalLineToRelative(-4.0f)
                close()
            }
            fillPath {
                moveTo(16.0f, 17.61f)
                curveToRelative(0.96f, 0.71f, 2.21f, 1.65f, 3.2f, 2.39f)
                curveToRelative(0.4f, -0.53f, 0.8f, -1.07f, 1.2f, -1.6f)
                curveToRelative(-0.99f, -0.74f, -2.24f, -1.68f, -3.2f, -2.4f)
                curveToRelative(-0.4f, 0.54f, -0.8f, 1.08f, -1.2f, 1.61f)
                close()
            }
            fillPath {
                moveTo(20.4f, 5.6f)
                curveTo(20.0f, 5.07f, 19.6f, 4.53f, 19.2f, 4.0f)
                curveToRelative(-0.99f, 0.74f, -2.24f, 1.68f, -3.2f, 2.4f)
                curveToRelative(0.4f, 0.53f, 0.8f, 1.07f, 1.2f, 1.6f)
                curveToRelative(0.96f, -0.72f, 2.21f, -1.65f, 3.2f, -2.4f)
                close()
            }
            fillPath {
                moveTo(4.0f, 9.0f)
                curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                verticalLineToRelative(2.0f)
                curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                horizontalLineToRelative(1.0f)
                verticalLineToRelative(4.0f)
                horizontalLineToRelative(2.0f)
                verticalLineToRelative(-4.0f)
                horizontalLineToRelative(1.0f)
                lineToRelative(5.0f, 3.0f)
                verticalLineTo(6.0f)
                lineTo(8.0f, 9.0f)
                horizontalLineTo(4.0f)
                close()
            }
            fillPath {
                moveTo(15.5f, 12.0f)
                curveToRelative(0.0f, -1.33f, -0.58f, -2.53f, -1.5f, -3.35f)
                verticalLineToRelative(6.69f)
                curveToRelative(0.92f, -0.81f, 1.5f, -2.01f, 1.5f, -3.34f)
                close()
            }
        }
    }

    val CameraAlt: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIconMulti("CameraAlt") {
            fillPath {
                moveTo(12.0f, 12.0f)
                moveToRelative(-3.2f, 0.0f)
                arcToRelative(3.2f, 3.2f, 0.0f, true, true, 6.4f, 0.0f)
                arcToRelative(3.2f, 3.2f, 0.0f, true, true, -6.4f, 0.0f)
            }
            fillPath {
                moveTo(9.0f, 2.0f)
                lineTo(7.17f, 4.0f)
                horizontalLineTo(4.0f)
                curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
                verticalLineToRelative(12.0f)
                curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
                horizontalLineToRelative(16.0f)
                curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                verticalLineTo(6.0f)
                curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
                horizontalLineToRelative(-3.17f)
                lineTo(15.0f, 2.0f)
                horizontalLineTo(9.0f)
                close()
                moveTo(12.0f, 17.0f)
                curveToRelative(-2.76f, 0.0f, -5.0f, -2.24f, -5.0f, -5.0f)
                reflectiveCurveToRelative(2.24f, -5.0f, 5.0f, -5.0f)
                reflectiveCurveToRelative(5.0f, 2.24f, 5.0f, 5.0f)
                reflectiveCurveToRelative(-2.24f, 5.0f, -5.0f, 5.0f)
                close()
            }
        }
    }

    val ChatBubble: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("ChatBubble") {
            moveTo(20.0f, 2.0f)
            horizontalLineTo(4.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(18.0f)
            lineToRelative(4.0f, -4.0f)
            horizontalLineToRelative(14.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineTo(4.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            close()
        }
    }

    val Contacts: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("Contacts") {
            moveTo(20.0f, 0.0f)
            horizontalLineTo(4.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(16.0f)
            verticalLineTo(0.0f)
            close()
            moveTo(4.0f, 24.0f)
            horizontalLineToRelative(16.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineTo(4.0f)
            verticalLineToRelative(2.0f)
            close()
            moveTo(20.0f, 4.0f)
            horizontalLineTo(4.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(12.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(16.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineTo(6.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            close()
            moveTo(12.0f, 6.75f)
            curveToRelative(1.24f, 0.0f, 2.25f, 1.01f, 2.25f, 2.25f)
            reflectiveCurveToRelative(-1.01f, 2.25f, -2.25f, 2.25f)
            reflectiveCurveTo(9.75f, 10.24f, 9.75f, 9.0f)
            reflectiveCurveTo(10.76f, 6.75f, 12.0f, 6.75f)
            close()
            moveTo(17.0f, 17.0f)
            horizontalLineTo(7.0f)
            verticalLineToRelative(-1.5f)
            curveToRelative(0.0f, -1.67f, 3.33f, -2.5f, 5.0f, -2.5f)
            reflectiveCurveToRelative(5.0f, 0.83f, 5.0f, 2.5f)
            verticalLineTo(17.0f)
            close()
        }
    }

    val DarkMode: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("DarkMode") {
            moveTo(12.0f, 3.0f)
            curveToRelative(-4.97f, 0.0f, -9.0f, 4.03f, -9.0f, 9.0f)
            reflectiveCurveToRelative(4.03f, 9.0f, 9.0f, 9.0f)
            reflectiveCurveToRelative(9.0f, -4.03f, 9.0f, -9.0f)
            curveToRelative(0.0f, -0.46f, -0.04f, -0.92f, -0.1f, -1.36f)
            curveToRelative(-0.98f, 1.37f, -2.58f, 2.26f, -4.4f, 2.26f)
            curveToRelative(-2.98f, 0.0f, -5.4f, -2.42f, -5.4f, -5.4f)
            curveToRelative(0.0f, -1.81f, 0.89f, -3.42f, 2.26f, -4.4f)
            curveTo(12.92f, 3.04f, 12.46f, 3.0f, 12.0f, 3.0f)
            close()
        }
    }

    val DoneAll: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("DoneAll") {
            moveTo(18.0f, 7.0f)
            lineToRelative(-1.41f, -1.41f)
            lineToRelative(-6.34f, 6.34f)
            lineToRelative(1.41f, 1.41f)
            lineTo(18.0f, 7.0f)
            close()
            moveTo(22.24f, 5.59f)
            lineTo(11.66f, 16.17f)
            lineTo(7.48f, 12.0f)
            lineToRelative(-1.41f, 1.41f)
            lineTo(11.66f, 19.0f)
            lineToRelative(12.0f, -12.0f)
            lineToRelative(-1.42f, -1.41f)
            close()
            moveTo(0.41f, 13.41f)
            lineTo(6.0f, 19.0f)
            lineToRelative(1.41f, -1.41f)
            lineTo(1.83f, 12.0f)
            lineTo(0.41f, 13.41f)
            close()
        }
    }

    val Event: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("Event") {
            moveTo(17.0f, 12.0f)
            horizontalLineToRelative(-5.0f)
            verticalLineToRelative(5.0f)
            horizontalLineToRelative(5.0f)
            verticalLineToRelative(-5.0f)
            close()
            moveTo(16.0f, 1.0f)
            verticalLineToRelative(2.0f)
            horizontalLineTo(8.0f)
            verticalLineTo(1.0f)
            horizontalLineTo(6.0f)
            verticalLineToRelative(2.0f)
            horizontalLineTo(5.0f)
            curveToRelative(-1.11f, 0.0f, -1.99f, 0.9f, -1.99f, 2.0f)
            lineTo(3.0f, 19.0f)
            curveToRelative(0.0f, 1.1f, 0.89f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(14.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineTo(5.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            horizontalLineToRelative(-1.0f)
            verticalLineTo(1.0f)
            horizontalLineToRelative(-2.0f)
            close()
            moveTo(19.0f, 19.0f)
            horizontalLineTo(5.0f)
            verticalLineTo(8.0f)
            horizontalLineToRelative(14.0f)
            verticalLineToRelative(11.0f)
            close()
        }
    }

    val Forward10: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIconMulti("Forward10") {
            fillPath {
                moveTo(18.0f, 13.0f)
                curveToRelative(0.0f, 3.31f, -2.69f, 6.0f, -6.0f, 6.0f)
                reflectiveCurveToRelative(-6.0f, -2.69f, -6.0f, -6.0f)
                reflectiveCurveToRelative(2.69f, -6.0f, 6.0f, -6.0f)
                verticalLineToRelative(4.0f)
                lineToRelative(5.0f, -5.0f)
                lineToRelative(-5.0f, -5.0f)
                verticalLineToRelative(4.0f)
                curveToRelative(-4.42f, 0.0f, -8.0f, 3.58f, -8.0f, 8.0f)
                curveToRelative(0.0f, 4.42f, 3.58f, 8.0f, 8.0f, 8.0f)
                reflectiveCurveToRelative(8.0f, -3.58f, 8.0f, -8.0f)
                horizontalLineToRelative(-2.0f)
                close()
            }
            fillPath {
                moveTo(10.9f, 16.0f)
                horizontalLineTo(10.0f)
                verticalLineToRelative(-3.27f)
                lineToRelative(-1.01f, 0.31f)
                verticalLineToRelative(-0.69f)
                lineToRelative(1.82f, -0.65f)
                horizontalLineToRelative(0.09f)
                verticalLineTo(16.0f)
                close()
            }
            fillPath {
                moveTo(15.17f, 14.24f)
                curveToRelative(0.0f, 0.32f, -0.03f, 0.6f, -0.1f, 0.82f)
                reflectiveCurveToRelative(-0.17f, 0.42f, -0.29f, 0.57f)
                reflectiveCurveToRelative(-0.28f, 0.26f, -0.45f, 0.33f)
                reflectiveCurveToRelative(-0.37f, 0.1f, -0.59f, 0.1f)
                reflectiveCurveToRelative(-0.41f, -0.03f, -0.59f, -0.1f)
                reflectiveCurveToRelative(-0.33f, -0.18f, -0.46f, -0.33f)
                reflectiveCurveToRelative(-0.23f, -0.34f, -0.3f, -0.57f)
                reflectiveCurveToRelative(-0.11f, -0.5f, -0.11f, -0.82f)
                verticalLineToRelative(-0.74f)
                curveToRelative(0.0f, -0.32f, 0.03f, -0.6f, 0.1f, -0.82f)
                reflectiveCurveToRelative(0.17f, -0.42f, 0.29f, -0.57f)
                reflectiveCurveToRelative(0.28f, -0.26f, 0.45f, -0.33f)
                reflectiveCurveToRelative(0.37f, -0.1f, 0.59f, -0.1f)
                reflectiveCurveToRelative(0.41f, 0.03f, 0.59f, 0.1f)
                reflectiveCurveToRelative(0.33f, 0.18f, 0.46f, 0.33f)
                reflectiveCurveToRelative(0.23f, 0.34f, 0.3f, 0.57f)
                reflectiveCurveToRelative(0.11f, 0.5f, 0.11f, 0.82f)
                verticalLineTo(14.24f)
                close()
                moveTo(14.32f, 13.38f)
                curveToRelative(0.0f, -0.19f, -0.01f, -0.35f, -0.04f, -0.48f)
                reflectiveCurveToRelative(-0.06f, -0.24f, -0.11f, -0.32f)
                reflectiveCurveToRelative(-0.11f, -0.14f, -0.19f, -0.17f)
                reflectiveCurveToRelative(-0.16f, -0.05f, -0.25f, -0.05f)
                reflectiveCurveToRelative(-0.18f, 0.02f, -0.25f, 0.05f)
                reflectiveCurveToRelative(-0.14f, 0.09f, -0.19f, 0.17f)
                reflectiveCurveToRelative(-0.09f, 0.19f, -0.11f, 0.32f)
                reflectiveCurveToRelative(-0.04f, 0.29f, -0.04f, 0.48f)
                verticalLineToRelative(0.97f)
                curveToRelative(0.0f, 0.19f, 0.01f, 0.35f, 0.04f, 0.48f)
                reflectiveCurveToRelative(0.06f, 0.24f, 0.11f, 0.32f)
                reflectiveCurveToRelative(0.11f, 0.14f, 0.19f, 0.17f)
                reflectiveCurveToRelative(0.16f, 0.05f, 0.25f, 0.05f)
                reflectiveCurveToRelative(0.18f, -0.02f, 0.25f, -0.05f)
                reflectiveCurveToRelative(0.14f, -0.09f, 0.19f, -0.17f)
                reflectiveCurveToRelative(0.09f, -0.19f, 0.11f, -0.32f)
                reflectiveCurveToRelative(0.04f, -0.29f, 0.04f, -0.48f)
                verticalLineTo(13.38f)
                close()
            }
        }
    }

    val Group: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("Group") {
            moveTo(16.0f, 11.0f)
            curveToRelative(1.66f, 0.0f, 2.99f, -1.34f, 2.99f, -3.0f)
            reflectiveCurveTo(17.66f, 5.0f, 16.0f, 5.0f)
            curveToRelative(-1.66f, 0.0f, -3.0f, 1.34f, -3.0f, 3.0f)
            reflectiveCurveToRelative(1.34f, 3.0f, 3.0f, 3.0f)
            close()
            moveTo(8.0f, 11.0f)
            curveToRelative(1.66f, 0.0f, 2.99f, -1.34f, 2.99f, -3.0f)
            reflectiveCurveTo(9.66f, 5.0f, 8.0f, 5.0f)
            curveTo(6.34f, 5.0f, 5.0f, 6.34f, 5.0f, 8.0f)
            reflectiveCurveToRelative(1.34f, 3.0f, 3.0f, 3.0f)
            close()
            moveTo(8.0f, 13.0f)
            curveToRelative(-2.33f, 0.0f, -7.0f, 1.17f, -7.0f, 3.5f)
            verticalLineTo(19.0f)
            horizontalLineToRelative(14.0f)
            verticalLineToRelative(-2.5f)
            curveToRelative(0.0f, -2.33f, -4.67f, -3.5f, -7.0f, -3.5f)
            close()
            moveTo(16.0f, 13.0f)
            curveToRelative(-0.29f, 0.0f, -0.62f, 0.02f, -0.97f, 0.05f)
            curveToRelative(1.16f, 0.84f, 1.97f, 1.97f, 1.97f, 3.45f)
            verticalLineTo(19.0f)
            horizontalLineToRelative(6.0f)
            verticalLineToRelative(-2.5f)
            curveToRelative(0.0f, -2.33f, -4.67f, -3.5f, -7.0f, -3.5f)
            close()
        }
    }

    val LightMode: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("LightMode") {
            moveTo(12.0f, 7.0f)
            curveToRelative(-2.76f, 0.0f, -5.0f, 2.24f, -5.0f, 5.0f)
            reflectiveCurveToRelative(2.24f, 5.0f, 5.0f, 5.0f)
            reflectiveCurveToRelative(5.0f, -2.24f, 5.0f, -5.0f)
            reflectiveCurveToRelative(-2.24f, -5.0f, -5.0f, -5.0f)
            close()
            moveTo(2.0f, 13.0f)
            horizontalLineToRelative(2.0f)
            curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
            reflectiveCurveToRelative(-0.45f, -1.0f, -1.0f, -1.0f)
            horizontalLineTo(2.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
            reflectiveCurveToRelative(0.45f, 1.0f, 1.0f, 1.0f)
            close()
            moveTo(20.0f, 13.0f)
            horizontalLineToRelative(2.0f)
            curveToRelative(0.55f, 0.0f, 1.0f, -0.45f, 1.0f, -1.0f)
            reflectiveCurveToRelative(-0.45f, -1.0f, -1.0f, -1.0f)
            horizontalLineToRelative(-2.0f)
            curveToRelative(-0.55f, 0.0f, -1.0f, 0.45f, -1.0f, 1.0f)
            reflectiveCurveToRelative(0.45f, 1.0f, 1.0f, 1.0f)
            close()
            moveTo(11.0f, 2.0f)
            verticalLineToRelative(2.0f)
            curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
            reflectiveCurveToRelative(1.0f, -0.45f, 1.0f, -1.0f)
            verticalLineTo(2.0f)
            curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
            reflectiveCurveToRelative(-1.0f, 0.45f, -1.0f, 1.0f)
            close()
            moveTo(11.0f, 20.0f)
            verticalLineToRelative(2.0f)
            curveToRelative(0.0f, 0.55f, 0.45f, 1.0f, 1.0f, 1.0f)
            reflectiveCurveToRelative(1.0f, -0.45f, 1.0f, -1.0f)
            verticalLineToRelative(-2.0f)
            curveToRelative(0.0f, -0.55f, -0.45f, -1.0f, -1.0f, -1.0f)
            reflectiveCurveToRelative(-1.0f, 0.45f, -1.0f, 1.0f)
            close()
            moveTo(5.99f, 4.58f)
            curveToRelative(-0.39f, -0.39f, -1.03f, -0.39f, -1.41f, 0.0f)
            curveToRelative(-0.39f, 0.39f, -0.39f, 1.03f, 0.0f, 1.41f)
            lineToRelative(1.06f, 1.06f)
            curveToRelative(0.39f, 0.39f, 1.03f, 0.39f, 1.41f, 0.0f)
            reflectiveCurveToRelative(0.39f, -1.03f, 0.0f, -1.41f)
            lineTo(5.99f, 4.58f)
            close()
            moveTo(18.36f, 16.95f)
            curveToRelative(-0.39f, -0.39f, -1.03f, -0.39f, -1.41f, 0.0f)
            curveToRelative(-0.39f, 0.39f, -0.39f, 1.03f, 0.0f, 1.41f)
            lineToRelative(1.06f, 1.06f)
            curveToRelative(0.39f, 0.39f, 1.03f, 0.39f, 1.41f, 0.0f)
            curveToRelative(0.39f, -0.39f, 0.39f, -1.03f, 0.0f, -1.41f)
            lineToRelative(-1.06f, -1.06f)
            close()
            moveTo(7.05f, 18.36f)
            curveToRelative(0.39f, -0.39f, 0.39f, -1.03f, 0.0f, -1.41f)
            curveToRelative(-0.39f, -0.39f, -1.03f, -0.39f, -1.41f, 0.0f)
            lineToRelative(-1.06f, 1.06f)
            curveToRelative(-0.39f, 0.39f, -0.39f, 1.03f, 0.0f, 1.41f)
            reflectiveCurveToRelative(1.03f, 0.39f, 1.41f, 0.0f)
            lineToRelative(1.06f, -1.06f)
            close()
            moveTo(19.42f, 5.99f)
            curveToRelative(0.39f, -0.39f, 0.39f, -1.03f, 0.0f, -1.41f)
            curveToRelative(-0.39f, -0.39f, -1.03f, -0.39f, -1.41f, 0.0f)
            lineToRelative(-1.06f, 1.06f)
            curveToRelative(-0.39f, 0.39f, -0.39f, 1.03f, 0.0f, 1.41f)
            reflectiveCurveToRelative(1.03f, 0.39f, 1.41f, 0.0f)
            lineToRelative(1.06f, -1.06f)
            close()
        }
    }

    val Lyrics: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIconMulti("Lyrics") {
            fillPath {
                moveTo(14.0f, 9.0f)
                curveToRelative(0.0f, -2.04f, 1.24f, -3.79f, 3.0f, -4.57f)
                verticalLineTo(4.0f)
                curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
                horizontalLineTo(4.0f)
                curveTo(2.9f, 2.0f, 2.0f, 2.9f, 2.0f, 4.0f)
                verticalLineToRelative(18.0f)
                lineToRelative(4.0f, -4.0f)
                horizontalLineToRelative(9.0f)
                curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
                verticalLineToRelative(-2.42f)
                curveTo(15.24f, 12.8f, 14.0f, 11.05f, 14.0f, 9.0f)
                close()
                moveTo(10.0f, 14.0f)
                horizontalLineTo(6.0f)
                verticalLineToRelative(-2.0f)
                horizontalLineToRelative(4.0f)
                verticalLineTo(14.0f)
                close()
                moveTo(13.0f, 11.0f)
                horizontalLineTo(6.0f)
                verticalLineTo(9.0f)
                horizontalLineToRelative(7.0f)
                verticalLineTo(11.0f)
                close()
                moveTo(13.0f, 8.0f)
                horizontalLineTo(6.0f)
                verticalLineTo(6.0f)
                horizontalLineToRelative(7.0f)
                verticalLineTo(8.0f)
                close()
            }
            fillPath {
                moveTo(20.0f, 6.18f)
                curveTo(19.69f, 6.07f, 19.35f, 6.0f, 19.0f, 6.0f)
                curveToRelative(-1.66f, 0.0f, -3.0f, 1.34f, -3.0f, 3.0f)
                curveToRelative(0.0f, 1.66f, 1.34f, 3.0f, 3.0f, 3.0f)
                reflectiveCurveToRelative(3.0f, -1.34f, 3.0f, -3.0f)
                verticalLineTo(3.0f)
                horizontalLineToRelative(2.0f)
                verticalLineTo(1.0f)
                horizontalLineToRelative(-4.0f)
                verticalLineTo(6.18f)
                close()
            }
        }
    }

    val Mic: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("Mic") {
            moveTo(12.0f, 14.0f)
            curveToRelative(1.66f, 0.0f, 2.99f, -1.34f, 2.99f, -3.0f)
            lineTo(15.0f, 5.0f)
            curveToRelative(0.0f, -1.66f, -1.34f, -3.0f, -3.0f, -3.0f)
            reflectiveCurveTo(9.0f, 3.34f, 9.0f, 5.0f)
            verticalLineToRelative(6.0f)
            curveToRelative(0.0f, 1.66f, 1.34f, 3.0f, 3.0f, 3.0f)
            close()
            moveTo(17.3f, 11.0f)
            curveToRelative(0.0f, 3.0f, -2.54f, 5.1f, -5.3f, 5.1f)
            reflectiveCurveTo(6.7f, 14.0f, 6.7f, 11.0f)
            horizontalLineTo(5.0f)
            curveToRelative(0.0f, 3.41f, 2.72f, 6.23f, 6.0f, 6.72f)
            verticalLineTo(21.0f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(-3.28f)
            curveToRelative(3.28f, -0.48f, 6.0f, -3.3f, 6.0f, -6.72f)
            horizontalLineToRelative(-1.7f)
            close()
        }
    }

    val Mood: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("Mood") {
            moveTo(11.99f, 2.0f)
            curveTo(6.47f, 2.0f, 2.0f, 6.48f, 2.0f, 12.0f)
            reflectiveCurveToRelative(4.47f, 10.0f, 9.99f, 10.0f)
            curveTo(17.52f, 22.0f, 22.0f, 17.52f, 22.0f, 12.0f)
            reflectiveCurveTo(17.52f, 2.0f, 11.99f, 2.0f)
            close()
            moveTo(12.0f, 20.0f)
            curveToRelative(-4.42f, 0.0f, -8.0f, -3.58f, -8.0f, -8.0f)
            reflectiveCurveToRelative(3.58f, -8.0f, 8.0f, -8.0f)
            reflectiveCurveToRelative(8.0f, 3.58f, 8.0f, 8.0f)
            reflectiveCurveToRelative(-3.58f, 8.0f, -8.0f, 8.0f)
            close()
            moveTo(15.5f, 11.0f)
            curveToRelative(0.83f, 0.0f, 1.5f, -0.67f, 1.5f, -1.5f)
            reflectiveCurveTo(16.33f, 8.0f, 15.5f, 8.0f)
            reflectiveCurveTo(14.0f, 8.67f, 14.0f, 9.5f)
            reflectiveCurveToRelative(0.67f, 1.5f, 1.5f, 1.5f)
            close()
            moveTo(8.5f, 11.0f)
            curveToRelative(0.83f, 0.0f, 1.5f, -0.67f, 1.5f, -1.5f)
            reflectiveCurveTo(9.33f, 8.0f, 8.5f, 8.0f)
            reflectiveCurveTo(7.0f, 8.67f, 7.0f, 9.5f)
            reflectiveCurveTo(7.67f, 11.0f, 8.5f, 11.0f)
            close()
            moveTo(12.0f, 17.5f)
            curveToRelative(2.33f, 0.0f, 4.31f, -1.46f, 5.11f, -3.5f)
            horizontalLineTo(6.89f)
            curveToRelative(0.8f, 2.04f, 2.78f, 3.5f, 5.11f, 3.5f)
            close()
        }
    }

    val MusicNote: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("MusicNote") {
            moveTo(12.0f, 3.0f)
            verticalLineToRelative(10.55f)
            curveToRelative(-0.59f, -0.34f, -1.27f, -0.55f, -2.0f, -0.55f)
            curveToRelative(-2.21f, 0.0f, -4.0f, 1.79f, -4.0f, 4.0f)
            reflectiveCurveToRelative(1.79f, 4.0f, 4.0f, 4.0f)
            reflectiveCurveToRelative(4.0f, -1.79f, 4.0f, -4.0f)
            verticalLineTo(7.0f)
            horizontalLineToRelative(4.0f)
            verticalLineTo(3.0f)
            horizontalLineToRelative(-6.0f)
            close()
        }
    }

    val Newspaper: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("Newspaper") {
            moveTo(22.0f, 3.0f)
            lineToRelative(-1.67f, 1.67f)
            lineTo(18.67f, 3.0f)
            lineTo(17.0f, 4.67f)
            lineTo(15.33f, 3.0f)
            lineToRelative(-1.66f, 1.67f)
            lineTo(12.0f, 3.0f)
            lineToRelative(-1.67f, 1.67f)
            lineTo(8.67f, 3.0f)
            lineTo(7.0f, 4.67f)
            lineTo(5.33f, 3.0f)
            lineTo(3.67f, 4.67f)
            lineTo(2.0f, 3.0f)
            verticalLineToRelative(16.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            lineToRelative(16.0f, 0.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineTo(3.0f)
            close()
            moveTo(11.0f, 19.0f)
            horizontalLineTo(4.0f)
            verticalLineToRelative(-6.0f)
            horizontalLineToRelative(7.0f)
            verticalLineTo(19.0f)
            close()
            moveTo(20.0f, 19.0f)
            horizontalLineToRelative(-7.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(7.0f)
            verticalLineTo(19.0f)
            close()
            moveTo(20.0f, 15.0f)
            horizontalLineToRelative(-7.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(7.0f)
            verticalLineTo(15.0f)
            close()
            moveTo(20.0f, 11.0f)
            horizontalLineTo(4.0f)
            verticalLineTo(8.0f)
            horizontalLineToRelative(16.0f)
            verticalLineTo(11.0f)
            close()
        }
    }

    val Palette: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("Palette") {
            moveTo(12.0f, 2.0f)
            curveTo(6.49f, 2.0f, 2.0f, 6.49f, 2.0f, 12.0f)
            reflectiveCurveToRelative(4.49f, 10.0f, 10.0f, 10.0f)
            curveToRelative(1.38f, 0.0f, 2.5f, -1.12f, 2.5f, -2.5f)
            curveToRelative(0.0f, -0.61f, -0.23f, -1.2f, -0.64f, -1.67f)
            curveToRelative(-0.08f, -0.1f, -0.13f, -0.21f, -0.13f, -0.33f)
            curveToRelative(0.0f, -0.28f, 0.22f, -0.5f, 0.5f, -0.5f)
            horizontalLineTo(16.0f)
            curveToRelative(3.31f, 0.0f, 6.0f, -2.69f, 6.0f, -6.0f)
            curveTo(22.0f, 6.04f, 17.51f, 2.0f, 12.0f, 2.0f)
            close()
            moveTo(6.5f, 13.0f)
            curveToRelative(-0.83f, 0.0f, -1.5f, -0.67f, -1.5f, -1.5f)
            reflectiveCurveTo(5.67f, 10.0f, 6.5f, 10.0f)
            reflectiveCurveTo(8.0f, 10.67f, 8.0f, 11.5f)
            reflectiveCurveTo(7.33f, 13.0f, 6.5f, 13.0f)
            close()
            moveTo(9.5f, 9.0f)
            curveTo(8.67f, 9.0f, 8.0f, 8.33f, 8.0f, 7.5f)
            reflectiveCurveTo(8.67f, 6.0f, 9.5f, 6.0f)
            reflectiveCurveTo(11.0f, 6.67f, 11.0f, 7.5f)
            reflectiveCurveTo(10.33f, 9.0f, 9.5f, 9.0f)
            close()
            moveTo(14.5f, 9.0f)
            curveToRelative(-0.83f, 0.0f, -1.5f, -0.67f, -1.5f, -1.5f)
            reflectiveCurveTo(13.67f, 6.0f, 14.5f, 6.0f)
            reflectiveCurveTo(16.0f, 6.67f, 16.0f, 7.5f)
            reflectiveCurveTo(15.33f, 9.0f, 14.5f, 9.0f)
            close()
            moveTo(17.5f, 13.0f)
            curveToRelative(-0.83f, 0.0f, -1.5f, -0.67f, -1.5f, -1.5f)
            reflectiveCurveToRelative(0.67f, -1.5f, 1.5f, -1.5f)
            reflectiveCurveToRelative(1.5f, 0.67f, 1.5f, 1.5f)
            reflectiveCurveToRelative(-0.67f, 1.5f, -1.5f, 1.5f)
            close()
        }
    }

    val Pause: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("Pause") {
            moveTo(6.0f, 19.0f)
            horizontalLineToRelative(4.0f)
            verticalLineTo(5.0f)
            horizontalLineTo(6.0f)
            verticalLineToRelative(14.0f)
            close()
            moveTo(14.0f, 5.0f)
            verticalLineToRelative(14.0f)
            horizontalLineToRelative(4.0f)
            verticalLineTo(5.0f)
            horizontalLineToRelative(-4.0f)
            close()
        }
    }

    val People: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("People") {
            moveTo(16.0f, 11.0f)
            curveToRelative(1.66f, 0.0f, 2.99f, -1.34f, 2.99f, -3.0f)
            reflectiveCurveTo(17.66f, 5.0f, 16.0f, 5.0f)
            curveToRelative(-1.66f, 0.0f, -3.0f, 1.34f, -3.0f, 3.0f)
            reflectiveCurveToRelative(1.34f, 3.0f, 3.0f, 3.0f)
            close()
            moveTo(8.0f, 11.0f)
            curveToRelative(1.66f, 0.0f, 2.99f, -1.34f, 2.99f, -3.0f)
            reflectiveCurveTo(9.66f, 5.0f, 8.0f, 5.0f)
            curveTo(6.34f, 5.0f, 5.0f, 6.34f, 5.0f, 8.0f)
            reflectiveCurveToRelative(1.34f, 3.0f, 3.0f, 3.0f)
            close()
            moveTo(8.0f, 13.0f)
            curveToRelative(-2.33f, 0.0f, -7.0f, 1.17f, -7.0f, 3.5f)
            verticalLineTo(19.0f)
            horizontalLineToRelative(14.0f)
            verticalLineToRelative(-2.5f)
            curveToRelative(0.0f, -2.33f, -4.67f, -3.5f, -7.0f, -3.5f)
            close()
            moveTo(16.0f, 13.0f)
            curveToRelative(-0.29f, 0.0f, -0.62f, 0.02f, -0.97f, 0.05f)
            curveToRelative(1.16f, 0.84f, 1.97f, 1.97f, 1.97f, 3.45f)
            verticalLineTo(19.0f)
            horizontalLineToRelative(6.0f)
            verticalLineToRelative(-2.5f)
            curveToRelative(0.0f, -2.33f, -4.67f, -3.5f, -7.0f, -3.5f)
            close()
        }
    }

    val PlaylistAdd: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("PlaylistAdd") {
            moveTo(14.0f, 10.0f)
            horizontalLineTo(3.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(11.0f)
            verticalLineTo(10.0f)
            close()
            moveTo(14.0f, 6.0f)
            horizontalLineTo(3.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(11.0f)
            verticalLineTo(6.0f)
            close()
            moveTo(18.0f, 14.0f)
            verticalLineToRelative(-4.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(4.0f)
            horizontalLineToRelative(-4.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(4.0f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(-4.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineTo(18.0f)
            close()
            moveTo(3.0f, 16.0f)
            horizontalLineToRelative(7.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineTo(3.0f)
            verticalLineTo(16.0f)
            close()
        }
    }

    val QrCodeScanner: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("QrCodeScanner") {
            moveTo(9.5f, 6.5f)
            verticalLineToRelative(3.0f)
            horizontalLineToRelative(-3.0f)
            verticalLineToRelative(-3.0f)
            horizontalLineTo(9.5f)
            moveTo(11.0f, 5.0f)
            horizontalLineTo(5.0f)
            verticalLineToRelative(6.0f)
            horizontalLineToRelative(6.0f)
            verticalLineTo(5.0f)
            lineTo(11.0f, 5.0f)
            close()
            moveTo(9.5f, 14.5f)
            verticalLineToRelative(3.0f)
            horizontalLineToRelative(-3.0f)
            verticalLineToRelative(-3.0f)
            horizontalLineTo(9.5f)
            moveTo(11.0f, 13.0f)
            horizontalLineTo(5.0f)
            verticalLineToRelative(6.0f)
            horizontalLineToRelative(6.0f)
            verticalLineTo(13.0f)
            lineTo(11.0f, 13.0f)
            close()
            moveTo(17.5f, 6.5f)
            verticalLineToRelative(3.0f)
            horizontalLineToRelative(-3.0f)
            verticalLineToRelative(-3.0f)
            horizontalLineTo(17.5f)
            moveTo(19.0f, 5.0f)
            horizontalLineToRelative(-6.0f)
            verticalLineToRelative(6.0f)
            horizontalLineToRelative(6.0f)
            verticalLineTo(5.0f)
            lineTo(19.0f, 5.0f)
            close()
            moveTo(13.0f, 13.0f)
            horizontalLineToRelative(1.5f)
            verticalLineToRelative(1.5f)
            horizontalLineTo(13.0f)
            verticalLineTo(13.0f)
            close()
            moveTo(14.5f, 14.5f)
            horizontalLineTo(16.0f)
            verticalLineTo(16.0f)
            horizontalLineToRelative(-1.5f)
            verticalLineTo(14.5f)
            close()
            moveTo(16.0f, 13.0f)
            horizontalLineToRelative(1.5f)
            verticalLineToRelative(1.5f)
            horizontalLineTo(16.0f)
            verticalLineTo(13.0f)
            close()
            moveTo(13.0f, 16.0f)
            horizontalLineToRelative(1.5f)
            verticalLineToRelative(1.5f)
            horizontalLineTo(13.0f)
            verticalLineTo(16.0f)
            close()
            moveTo(14.5f, 17.5f)
            horizontalLineTo(16.0f)
            verticalLineTo(19.0f)
            horizontalLineToRelative(-1.5f)
            verticalLineTo(17.5f)
            close()
            moveTo(16.0f, 16.0f)
            horizontalLineToRelative(1.5f)
            verticalLineToRelative(1.5f)
            horizontalLineTo(16.0f)
            verticalLineTo(16.0f)
            close()
            moveTo(17.5f, 14.5f)
            horizontalLineTo(19.0f)
            verticalLineTo(16.0f)
            horizontalLineToRelative(-1.5f)
            verticalLineTo(14.5f)
            close()
            moveTo(17.5f, 17.5f)
            horizontalLineTo(19.0f)
            verticalLineTo(19.0f)
            horizontalLineToRelative(-1.5f)
            verticalLineTo(17.5f)
            close()
            moveTo(22.0f, 7.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineTo(4.0f)
            horizontalLineToRelative(-3.0f)
            verticalLineTo(2.0f)
            horizontalLineToRelative(5.0f)
            verticalLineTo(7.0f)
            close()
            moveTo(22.0f, 22.0f)
            verticalLineToRelative(-5.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(3.0f)
            horizontalLineToRelative(-3.0f)
            verticalLineToRelative(2.0f)
            horizontalLineTo(22.0f)
            close()
            moveTo(2.0f, 22.0f)
            horizontalLineToRelative(5.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineTo(4.0f)
            verticalLineToRelative(-3.0f)
            horizontalLineTo(2.0f)
            verticalLineTo(22.0f)
            close()
            moveTo(2.0f, 2.0f)
            verticalLineToRelative(5.0f)
            horizontalLineToRelative(2.0f)
            verticalLineTo(4.0f)
            horizontalLineToRelative(3.0f)
            verticalLineTo(2.0f)
            horizontalLineTo(2.0f)
            close()
        }
    }

    val QueueMusic: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("QueueMusic") {
            moveTo(15.0f, 6.0f)
            horizontalLineTo(3.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(12.0f)
            verticalLineTo(6.0f)
            close()
            moveTo(15.0f, 10.0f)
            horizontalLineTo(3.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(12.0f)
            verticalLineTo(10.0f)
            close()
            moveTo(3.0f, 16.0f)
            horizontalLineToRelative(8.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineTo(3.0f)
            verticalLineTo(16.0f)
            close()
            moveTo(17.0f, 6.0f)
            verticalLineToRelative(8.18f)
            curveTo(16.69f, 14.07f, 16.35f, 14.0f, 16.0f, 14.0f)
            curveToRelative(-1.66f, 0.0f, -3.0f, 1.34f, -3.0f, 3.0f)
            reflectiveCurveToRelative(1.34f, 3.0f, 3.0f, 3.0f)
            reflectiveCurveToRelative(3.0f, -1.34f, 3.0f, -3.0f)
            verticalLineTo(8.0f)
            horizontalLineToRelative(3.0f)
            verticalLineTo(6.0f)
            horizontalLineTo(17.0f)
            close()
        }
    }

    val Radio: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("Radio") {
            moveTo(3.24f, 6.15f)
            curveTo(2.51f, 6.43f, 2.0f, 7.17f, 2.0f, 8.0f)
            verticalLineToRelative(12.0f)
            curveToRelative(0.0f, 1.1f, 0.89f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(16.0f)
            curveToRelative(1.11f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineTo(8.0f)
            curveToRelative(0.0f, -1.11f, -0.89f, -2.0f, -2.0f, -2.0f)
            horizontalLineTo(8.3f)
            lineToRelative(8.26f, -3.34f)
            lineTo(15.88f, 1.0f)
            lineTo(3.24f, 6.15f)
            close()
            moveTo(7.0f, 20.0f)
            curveToRelative(-1.66f, 0.0f, -3.0f, -1.34f, -3.0f, -3.0f)
            reflectiveCurveToRelative(1.34f, -3.0f, 3.0f, -3.0f)
            reflectiveCurveToRelative(3.0f, 1.34f, 3.0f, 3.0f)
            reflectiveCurveToRelative(-1.34f, 3.0f, -3.0f, 3.0f)
            close()
            moveTo(20.0f, 12.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(2.0f)
            horizontalLineTo(4.0f)
            verticalLineTo(8.0f)
            horizontalLineToRelative(16.0f)
            verticalLineToRelative(4.0f)
            close()
        }
    }

    val Repeat: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("Repeat") {
            moveTo(7.0f, 7.0f)
            horizontalLineToRelative(10.0f)
            verticalLineToRelative(3.0f)
            lineToRelative(4.0f, -4.0f)
            lineToRelative(-4.0f, -4.0f)
            verticalLineToRelative(3.0f)
            horizontalLineTo(5.0f)
            verticalLineToRelative(6.0f)
            horizontalLineToRelative(2.0f)
            verticalLineTo(7.0f)
            close()
            moveTo(17.0f, 17.0f)
            horizontalLineTo(7.0f)
            verticalLineToRelative(-3.0f)
            lineToRelative(-4.0f, 4.0f)
            lineToRelative(4.0f, 4.0f)
            verticalLineToRelative(-3.0f)
            horizontalLineToRelative(12.0f)
            verticalLineToRelative(-6.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(4.0f)
            close()
        }
    }

    val RepeatOne: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("RepeatOne") {
            moveTo(7.0f, 7.0f)
            horizontalLineToRelative(10.0f)
            verticalLineToRelative(3.0f)
            lineToRelative(4.0f, -4.0f)
            lineToRelative(-4.0f, -4.0f)
            verticalLineToRelative(3.0f)
            horizontalLineTo(5.0f)
            verticalLineToRelative(6.0f)
            horizontalLineToRelative(2.0f)
            verticalLineTo(7.0f)
            close()
            moveTo(17.0f, 17.0f)
            horizontalLineTo(7.0f)
            verticalLineToRelative(-3.0f)
            lineToRelative(-4.0f, 4.0f)
            lineToRelative(4.0f, 4.0f)
            verticalLineToRelative(-3.0f)
            horizontalLineToRelative(12.0f)
            verticalLineToRelative(-6.0f)
            horizontalLineToRelative(-2.0f)
            verticalLineToRelative(4.0f)
            close()
            moveTo(13.0f, 15.0f)
            verticalLineTo(9.0f)
            horizontalLineToRelative(-1.0f)
            lineToRelative(-2.0f, 1.0f)
            verticalLineToRelative(1.0f)
            horizontalLineToRelative(1.5f)
            verticalLineToRelative(4.0f)
            horizontalLineTo(13.0f)
            close()
        }
    }

    val Replay10: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIconMulti("Replay10") {
            fillPath {
                moveTo(12.0f, 5.0f)
                verticalLineTo(1.0f)
                lineTo(7.0f, 6.0f)
                lineToRelative(5.0f, 5.0f)
                verticalLineTo(7.0f)
                curveToRelative(3.31f, 0.0f, 6.0f, 2.69f, 6.0f, 6.0f)
                reflectiveCurveToRelative(-2.69f, 6.0f, -6.0f, 6.0f)
                reflectiveCurveToRelative(-6.0f, -2.69f, -6.0f, -6.0f)
                horizontalLineTo(4.0f)
                curveToRelative(0.0f, 4.42f, 3.58f, 8.0f, 8.0f, 8.0f)
                reflectiveCurveToRelative(8.0f, -3.58f, 8.0f, -8.0f)
                curveToRelative(0.0f, -4.42f, -3.58f, -8.0f, -8.0f, -8.0f)
                close()
            }
            fillPath {
                moveTo(10.89f, 16.0f)
                horizontalLineTo(10.0f)
                verticalLineToRelative(-3.27f)
                lineToRelative(-1.01f, 0.31f)
                verticalLineToRelative(-0.69f)
                lineToRelative(1.82f, -0.65f)
                horizontalLineToRelative(0.09f)
                verticalLineTo(16.0f)
                close()
            }
            fillPath {
                moveTo(15.17f, 14.24f)
                curveToRelative(0.0f, 0.32f, -0.03f, 0.6f, -0.1f, 0.82f)
                reflectiveCurveToRelative(-0.17f, 0.42f, -0.29f, 0.57f)
                reflectiveCurveToRelative(-0.28f, 0.26f, -0.45f, 0.33f)
                reflectiveCurveToRelative(-0.37f, 0.1f, -0.59f, 0.1f)
                reflectiveCurveToRelative(-0.41f, -0.03f, -0.59f, -0.1f)
                reflectiveCurveToRelative(-0.33f, -0.18f, -0.46f, -0.33f)
                reflectiveCurveToRelative(-0.23f, -0.34f, -0.3f, -0.57f)
                reflectiveCurveToRelative(-0.11f, -0.5f, -0.11f, -0.82f)
                verticalLineToRelative(-0.74f)
                curveToRelative(0.0f, -0.32f, 0.03f, -0.6f, 0.1f, -0.82f)
                reflectiveCurveToRelative(0.17f, -0.42f, 0.29f, -0.57f)
                reflectiveCurveToRelative(0.28f, -0.26f, 0.45f, -0.33f)
                reflectiveCurveToRelative(0.37f, -0.1f, 0.59f, -0.1f)
                reflectiveCurveToRelative(0.41f, 0.03f, 0.59f, 0.1f)
                reflectiveCurveToRelative(0.33f, 0.18f, 0.46f, 0.33f)
                reflectiveCurveToRelative(0.23f, 0.34f, 0.3f, 0.57f)
                reflectiveCurveToRelative(0.11f, 0.5f, 0.11f, 0.82f)
                verticalLineTo(14.24f)
                close()
                moveTo(14.32f, 13.38f)
                curveToRelative(0.0f, -0.19f, -0.01f, -0.35f, -0.04f, -0.48f)
                reflectiveCurveToRelative(-0.06f, -0.24f, -0.11f, -0.32f)
                reflectiveCurveToRelative(-0.11f, -0.14f, -0.19f, -0.17f)
                reflectiveCurveToRelative(-0.16f, -0.05f, -0.25f, -0.05f)
                reflectiveCurveToRelative(-0.18f, 0.02f, -0.25f, 0.05f)
                reflectiveCurveToRelative(-0.14f, 0.09f, -0.19f, 0.17f)
                reflectiveCurveToRelative(-0.09f, 0.19f, -0.11f, 0.32f)
                reflectiveCurveToRelative(-0.04f, 0.29f, -0.04f, 0.48f)
                verticalLineToRelative(0.97f)
                curveToRelative(0.0f, 0.19f, 0.01f, 0.35f, 0.04f, 0.48f)
                reflectiveCurveToRelative(0.06f, 0.24f, 0.11f, 0.32f)
                reflectiveCurveToRelative(0.11f, 0.14f, 0.19f, 0.17f)
                reflectiveCurveToRelative(0.16f, 0.05f, 0.25f, 0.05f)
                reflectiveCurveToRelative(0.18f, -0.02f, 0.25f, -0.05f)
                reflectiveCurveToRelative(0.14f, -0.09f, 0.19f, -0.17f)
                reflectiveCurveToRelative(0.09f, -0.19f, 0.11f, -0.32f)
                reflectiveCurveToRelative(0.04f, -0.29f, 0.04f, -0.48f)
                verticalLineTo(13.38f)
                close()
            }
        }
    }

    val RssFeed: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIconMulti("RssFeed") {
            fillPath {
                moveTo(6.18f, 17.82f)
                moveToRelative(-2.18f, 0.0f)
                arcToRelative(2.18f, 2.18f, 0.0f, true, true, 4.36f, 0.0f)
                arcToRelative(2.18f, 2.18f, 0.0f, true, true, -4.36f, 0.0f)
            }
            fillPath {
                moveTo(4.0f, 4.44f)
                verticalLineToRelative(2.83f)
                curveToRelative(7.03f, 0.0f, 12.73f, 5.7f, 12.73f, 12.73f)
                horizontalLineToRelative(2.83f)
                curveToRelative(0.0f, -8.59f, -6.97f, -15.56f, -15.56f, -15.56f)
                close()
                moveTo(4.0f, 10.1f)
                verticalLineToRelative(2.83f)
                curveToRelative(3.9f, 0.0f, 7.07f, 3.17f, 7.07f, 7.07f)
                horizontalLineToRelative(2.83f)
                curveToRelative(0.0f, -5.47f, -4.43f, -9.9f, -9.9f, -9.9f)
                close()
            }
        }
    }

    val Shuffle: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("Shuffle") {
            moveTo(10.59f, 9.17f)
            lineTo(5.41f, 4.0f)
            lineTo(4.0f, 5.41f)
            lineToRelative(5.17f, 5.17f)
            lineToRelative(1.42f, -1.41f)
            close()
            moveTo(14.5f, 4.0f)
            lineToRelative(2.04f, 2.04f)
            lineTo(4.0f, 18.59f)
            lineTo(5.41f, 20.0f)
            lineTo(17.96f, 7.46f)
            lineTo(20.0f, 9.5f)
            verticalLineTo(4.0f)
            horizontalLineToRelative(-5.5f)
            close()
            moveTo(14.83f, 13.41f)
            lineToRelative(-1.41f, 1.41f)
            lineToRelative(3.13f, 3.13f)
            lineTo(14.5f, 20.0f)
            horizontalLineTo(20.0f)
            verticalLineToRelative(-5.5f)
            lineToRelative(-2.04f, 2.04f)
            lineToRelative(-3.13f, -3.13f)
            close()
        }
    }

    val SkipNext: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("SkipNext") {
            moveTo(6.0f, 18.0f)
            lineToRelative(8.5f, -6.0f)
            lineTo(6.0f, 6.0f)
            verticalLineToRelative(12.0f)
            close()
            moveTo(16.0f, 6.0f)
            verticalLineToRelative(12.0f)
            horizontalLineToRelative(2.0f)
            verticalLineTo(6.0f)
            horizontalLineToRelative(-2.0f)
            close()
        }
    }

    val SkipPrevious: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("SkipPrevious") {
            moveTo(6.0f, 6.0f)
            horizontalLineToRelative(2.0f)
            verticalLineToRelative(12.0f)
            horizontalLineTo(6.0f)
            verticalLineTo(6.0f)
            close()
            moveTo(9.5f, 12.0f)
            lineToRelative(8.5f, 6.0f)
            verticalLineTo(6.0f)
            lineToRelative(-8.5f, 6.0f)
            close()
        }
    }

    val Speed: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIconMulti("Speed") {
            fillPath {
                moveTo(20.38f, 8.57f)
                lineToRelative(-1.23f, 1.85f)
                arcTo(8.0f, 8.0f, 0.0f, false, true, 18.4f, 18.0f)
                horizontalLineTo(5.6f)
                arcTo(8.0f, 8.0f, 0.0f, false, true, 13.57f, 6.17f)
                lineToRelative(1.85f, -1.23f)
                arcTo(10.0f, 10.0f, 0.0f, false, false, 3.35f, 19.0f)
                arcTo(2.0f, 2.0f, 0.0f, false, false, 5.0f, 20.0f)
                horizontalLineToRelative(14.0f)
                arcToRelative(2.0f, 2.0f, 0.0f, false, false, 1.74f, -1.0f)
                arcToRelative(10.0f, 10.0f, 0.0f, false, false, -0.36f, -10.43f)
                close()
            }
            fillPath {
                moveTo(10.59f, 15.41f)
                arcToRelative(2.0f, 2.0f, 0.0f, false, false, 2.83f, 0.0f)
                lineToRelative(5.66f, -8.49f)
                lineToRelative(-8.49f, 5.66f)
                arcToRelative(2.0f, 2.0f, 0.0f, false, false, 0.0f, 2.83f)
                close()
            }
        }
    }

    val Subtitles: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("Subtitles") {
            moveTo(20.0f, 4.0f)
            horizontalLineTo(4.0f)
            curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
            verticalLineToRelative(12.0f)
            curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
            horizontalLineToRelative(16.0f)
            curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
            verticalLineTo(6.0f)
            curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
            close()
            moveTo(4.0f, 12.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(2.0f)
            horizontalLineTo(4.0f)
            verticalLineToRelative(-2.0f)
            close()
            moveTo(14.0f, 18.0f)
            horizontalLineTo(4.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(10.0f)
            verticalLineToRelative(2.0f)
            close()
            moveTo(20.0f, 18.0f)
            horizontalLineToRelative(-4.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(4.0f)
            verticalLineToRelative(2.0f)
            close()
            moveTo(20.0f, 14.0f)
            horizontalLineTo(10.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineToRelative(10.0f)
            verticalLineToRelative(2.0f)
            close()
        }
    }

    val SwapHoriz: ImageVector by lazy(LazyThreadSafetyMode.NONE) {
        materialIcon("SwapHoriz") {
            moveTo(6.99f, 11.0f)
            lineTo(3.0f, 15.0f)
            lineToRelative(3.99f, 4.0f)
            verticalLineToRelative(-3.0f)
            horizontalLineTo(14.0f)
            verticalLineToRelative(-2.0f)
            horizontalLineTo(6.99f)
            verticalLineToRelative(-3.0f)
            close()
            moveTo(21.0f, 9.0f)
            lineToRelative(-3.99f, -4.0f)
            verticalLineToRelative(3.0f)
            horizontalLineTo(10.0f)
            verticalLineToRelative(2.0f)
            horizontalLineToRelative(7.01f)
            verticalLineToRelative(3.0f)
            lineTo(21.0f, 9.0f)
            close()
        }
    }
}

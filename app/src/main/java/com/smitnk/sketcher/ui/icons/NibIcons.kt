package com.smitnk.sketcher.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom outlined tool icons (24dp, 1.75 stroke, round caps). Stroke is black; `Icon(tint = ...)` recolours it.
 */
object NibIcons {
    val FountainNib: ImageVector by lazy {
        icon("FountainNib") {
            // Nib body, collar, slit and breather hole.
            moveTo(12f, 22f); lineTo(6.5f, 12.5f)
            curveTo(5.8f, 11.2f, 5.9f, 9.6f, 6.8f, 8.5f)
            lineTo(9f, 5.5f); lineTo(15f, 5.5f); lineTo(17.2f, 8.5f)
            curveTo(18.1f, 9.6f, 18.2f, 11.2f, 17.5f, 12.5f); close()
            moveTo(9f, 5.5f); lineTo(9f, 2.5f); lineTo(15f, 2.5f); lineTo(15f, 5.5f)
            moveTo(12f, 22f); lineTo(12f, 13f)
            moveTo(10.5f, 10.5f); arcToRelative(1.5f, 1.5f, 0f, true, true, 3f, 0f)
            arcToRelative(1.5f, 1.5f, 0f, true, true, -3f, 0f)
        }
    }

    val Pencil2B: ImageVector by lazy {
        icon("Pencil2B") {
            moveTo(3.5f, 20.5f); lineTo(5.2f, 15.8f); lineTo(16.2f, 4.8f)
            lineTo(19.2f, 7.8f); lineTo(8.2f, 18.8f); close()
            moveTo(5.2f, 15.8f); lineTo(8.2f, 18.8f)
            moveTo(13.7f, 7.3f); lineTo(16.7f, 10.3f)
        }
    }

    val ChiselMarker: ImageVector by lazy {
        icon("ChiselMarker") {
            moveTo(8f, 11f); lineTo(9f, 6f); lineTo(15f, 3f); lineTo(16f, 11f); close()
            moveTo(8f, 11f); lineTo(8f, 20.5f); lineTo(16f, 20.5f); lineTo(16f, 11f)
            moveTo(8f, 15f); lineTo(16f, 15f)
        }
    }

    val SoftStump: ImageVector by lazy {
        icon("SoftStump") {
            moveTo(12f, 3f)
            curveTo(10.8f, 6f, 9.2f, 9f, 9.2f, 12f); lineTo(9.2f, 19f)
            curveTo(9.2f, 20.4f, 10.4f, 21.5f, 12f, 21.5f)
            curveTo(13.6f, 21.5f, 14.8f, 20.4f, 14.8f, 19f); lineTo(14.8f, 12f)
            curveTo(14.8f, 9f, 13.2f, 6f, 12f, 3f); close()
            moveTo(9.2f, 15.5f); lineTo(14.8f, 15.5f)
            // Smudge marks.
            moveTo(5.5f, 9f); lineTo(6.8f, 9f)
            moveTo(17.2f, 7f); lineTo(18.5f, 7f)
            moveTo(17f, 11.5f); lineTo(19f, 11.5f)
        }
    }

    val RubberEraser: ImageVector by lazy {
        icon("RubberEraser") {
            moveTo(3.8f, 15.2f); lineTo(12.2f, 6.8f); lineTo(18.2f, 12.8f)
            lineTo(9.8f, 21.2f); close()
            moveTo(7.6f, 11.4f); lineTo(13.6f, 17.4f)
        }
    }

    private fun icon(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = block,
            )
        }.build()
}

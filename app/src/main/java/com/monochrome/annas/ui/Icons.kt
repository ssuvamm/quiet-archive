package com.monochrome.annas.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object MonoIcons {
    private fun stroke(name: String, block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = block)
        }.build()

    val Search: ImageVector = stroke("Search") {
        moveTo(10.5f, 4f)
        curveTo(14.1f, 4f, 17f, 6.9f, 17f, 10.5f); curveTo(17f, 14.1f, 14.1f, 17f, 10.5f, 17f)
        curveTo(6.9f, 17f, 4f, 14.1f, 4f, 10.5f); curveTo(4f, 6.9f, 6.9f, 4f, 10.5f, 4f); close()
        moveTo(15.2f, 15.2f); lineTo(20f, 20f)
    }
    val Back: ImageVector = stroke("Back") {
        moveTo(20f, 12f); lineTo(4.5f, 12f)
        moveTo(10.5f, 6f); lineTo(4.5f, 12f); lineTo(10.5f, 18f)
    }
    val Close: ImageVector = stroke("Close") {
        moveTo(6f, 6f); lineTo(18f, 18f)
        moveTo(18f, 6f); lineTo(6f, 18f)
    }
    val Add: ImageVector = stroke("Add") {
        moveTo(12f, 5f); lineTo(12f, 19f)
        moveTo(5f, 12f); lineTo(19f, 12f)
    }
    val ChevronDown: ImageVector = stroke("ChevronDown") {
        moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f)
    }
    val Contents: ImageVector = stroke("Contents") {
        moveTo(8f, 6f); lineTo(20f, 6f)
        moveTo(8f, 12f); lineTo(20f, 12f)
        moveTo(8f, 18f); lineTo(20f, 18f)
        moveTo(4f, 6f); lineTo(4.01f, 6f)
        moveTo(4f, 12f); lineTo(4.01f, 12f)
        moveTo(4f, 18f); lineTo(4.01f, 18f)
    }
    /** Settings as tuning sliders — simpler and crisper than a gear at 22dp. */
    val Settings: ImageVector = stroke("Settings") {
        moveTo(4f, 7f); lineTo(20f, 7f)
        moveTo(4f, 17f); lineTo(20f, 17f)
        moveTo(9f, 4.5f); lineTo(9f, 9.5f)
        moveTo(15f, 14.5f); lineTo(15f, 19.5f)
    }
    val More: ImageVector = ImageVector.Builder("More", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            listOf(5.5f, 12f, 18.5f).forEach { y ->
                moveTo(12f, y - 1.6f)
                curveTo(12.9f, y - 1.6f, 13.6f, y - 0.9f, 13.6f, y); curveTo(13.6f, y + 0.9f, 12.9f, y + 1.6f, 12f, y + 1.6f)
                curveTo(11.1f, y + 1.6f, 10.4f, y + 0.9f, 10.4f, y); curveTo(10.4f, y - 0.9f, 11.1f, y - 1.6f, 12f, y - 1.6f); close()
            }
        }
    }.build()

    val Download: ImageVector = ImageVector.Builder("Download", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(12f, 3f); lineTo(12f, 15f)
            moveTo(7f, 10f); lineTo(12f, 15f); lineTo(17f, 10f)
            moveTo(5f, 21f); lineTo(19f, 21f)
        }
    }.build()

    val Library: ImageVector = ImageVector.Builder("Library", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(4f, 5f); lineTo(4f, 19f)
            moveTo(8f, 5f); lineTo(8f, 19f)
            moveTo(12f, 6f); lineTo(20f, 4f); lineTo(20f, 18f); lineTo(12f, 20f); close()
        }
    }.build()

    val Open: ImageVector = ImageVector.Builder("Open", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f)
            moveTo(20f, 4f); lineTo(10f, 14f)
            moveTo(9f, 5f); lineTo(5f, 5f); lineTo(5f, 19f); lineTo(19f, 19f); lineTo(19f, 15f)
        }
    }.build()

    val Folder: ImageVector = ImageVector.Builder("Folder", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(3f, 6f); lineTo(9f, 6f); lineTo(11f, 8f); lineTo(21f, 8f); lineTo(21f, 19f); lineTo(3f, 19f); close()
        }
    }.build()

    val Trash: ImageVector = ImageVector.Builder("Trash", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(4f, 7f); lineTo(20f, 7f)
            moveTo(9f, 7f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 7f)
            moveTo(6f, 7f); lineTo(7f, 20f); lineTo(17f, 20f); lineTo(18f, 7f)
        }
    }.build()

    val Sort: ImageVector = ImageVector.Builder("Sort", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round) {
            moveTo(4f, 7f); lineTo(20f, 7f)
            moveTo(7f, 12f); lineTo(17f, 12f)
            moveTo(10f, 17f); lineTo(14f, 17f)
        }
    }.build()

    val Check: ImageVector = ImageVector.Builder("Check", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(5f, 12f); lineTo(10f, 17f); lineTo(20f, 7f)
        }
    }.build()

    val Bookmark: ImageVector = ImageVector.Builder("Bookmark", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black), stroke = null) {
            moveTo(6f, 3f); lineTo(18f, 3f); lineTo(18f, 21f); lineTo(12f, 17f); lineTo(6f, 21f); close()
        }
    }.build()

    val BookmarkOutline: ImageVector = ImageVector.Builder("BookmarkOutline", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(6f, 3f); lineTo(18f, 3f); lineTo(18f, 21f); lineTo(12f, 17f); lineTo(6f, 21f); close()
        }
    }.build()

    val Book: ImageVector = ImageVector.Builder("Book", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(12f, 6f); lineTo(12f, 20f)
            moveTo(5f, 5f); lineTo(11f, 5f); lineTo(11f, 21f); lineTo(5f, 19f); close()
            moveTo(13f, 5f); lineTo(19f, 5f); lineTo(19f, 19f); lineTo(13f, 21f); close()
        }
    }.build()

    val Headphones: ImageVector = ImageVector.Builder("Headphones", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            // Headband arc.
            moveTo(4f, 15f); lineTo(4f, 12f)
            curveTo(4f, 7.5f, 7.6f, 4f, 12f, 4f)
            curveTo(16.4f, 4f, 20f, 7.5f, 20f, 12f)
            lineTo(20f, 15f)
        }
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            // Ear cups: stroked like the rest of the set.
            moveTo(4f, 14f); lineTo(7f, 14f); lineTo(7f, 20f); lineTo(5.5f, 20f)
            curveTo(4.7f, 20f, 4f, 19.3f, 4f, 18.5f); close()
            moveTo(20f, 14f); lineTo(17f, 14f); lineTo(17f, 20f); lineTo(18.5f, 20f)
            curveTo(19.3f, 20f, 20f, 19.3f, 20f, 18.5f); close()
        }
    }.build()

    val Play: ImageVector = ImageVector.Builder("Play", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(7f, 4.5f); lineTo(19f, 12f); lineTo(7f, 19.5f); close()
        }
    }.build()

    val Pause: ImageVector = ImageVector.Builder("Pause", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(6.5f, 4.5f); lineTo(10f, 4.5f); lineTo(10f, 19.5f); lineTo(6.5f, 19.5f); close()
            moveTo(14f, 4.5f); lineTo(17.5f, 4.5f); lineTo(17.5f, 19.5f); lineTo(14f, 19.5f); close()
        }
    }.build()

    /** Push-pin: pinned recent searches (kept apart from bookmarks). */
    val Pin: ImageVector = ImageVector.Builder("Pin", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(9f, 3.5f); lineTo(15f, 3.5f); lineTo(14f, 9f); lineTo(17f, 13f); lineTo(7f, 13f); lineTo(10f, 9f); close()
            moveTo(12f, 13f); lineTo(12f, 20.5f)
        }
    }.build()

    val PinFilled: ImageVector = ImageVector.Builder("PinFilled", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black), stroke = null) {
            moveTo(9f, 3.5f); lineTo(15f, 3.5f); lineTo(14f, 9f); lineTo(17f, 13f); lineTo(7f, 13f); lineTo(10f, 9f); close()
        }
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round) {
            moveTo(12f, 13f); lineTo(12f, 20.5f)
        }
    }.build()
}

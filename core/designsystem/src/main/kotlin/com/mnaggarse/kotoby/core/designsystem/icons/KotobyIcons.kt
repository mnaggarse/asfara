package com.mnaggarse.kotoby.core.designsystem.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object KotobyIcons {
    private fun vec(name: String, autoMirror: Boolean = false, builder: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
            autoMirror = autoMirror,
        ).apply(builder).build()

    private fun ImageVector.Builder.filled(pathData: String, block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit) {
        path(fill = SolidColor(Color.Black), pathBuilder = block)
    }

    private fun ImageVector.Builder.stroked(
        strokeWidth: Float = 2f,
        block: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ) {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block,
        )
    }

    val Add: ImageVector by lazy {
        vec("Add") { stroked { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) } }
    }

    val Close: ImageVector by lazy {
        vec("Close") { stroked { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) } }
    }

    val Back: ImageVector by lazy {
        vec("Back", autoMirror = true) {
            stroked { moveTo(19f, 12f); lineTo(5f, 12f); moveTo(12f, 19f); lineTo(5f, 12f); lineTo(12f, 5f) }
        }
    }

    val Search: ImageVector by lazy {
        vec("Search") {
            stroked {
                moveTo(11f, 4f)
                arcToRelative(7f, 7f, 0f, true, false, 0f, 14f)
                arcToRelative(7f, 7f, 0f, true, false, 0f, -14f)
                moveTo(20f, 20f)
                lineTo(16.2f, 16.2f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        vec("Settings") {
            stroked(1.8f) {
                moveTo(12f, 9f)
                arcToRelative(3f, 3f, 0f, true, false, 0f, 6f)
                arcToRelative(3f, 3f, 0f, true, false, 0f, -6f)
                moveTo(19.4f, 15f)
                arcToRelative(1.65f, 1.65f, 0f, false, false, 0.33f, 1.82f)
                lineToRelative(0.06f, 0.06f)
                arcToRelative(2f, 2f, 0f, true, true, -2.83f, 2.83f)
                lineToRelative(-0.06f, -0.06f)
                arcToRelative(1.65f, 1.65f, 0f, false, false, -1.82f, -0.33f)
                arcToRelative(1.65f, 1.65f, 0f, false, false, -1f, 1.51f)
                verticalLineTo(21f)
                arcToRelative(2f, 2f, 0f, true, true, -4f, 0f)
                verticalLineToRelative(-0.09f)
                arcToRelative(1.65f, 1.65f, 0f, false, false, -1f, -1.51f)
                arcToRelative(1.65f, 1.65f, 0f, false, false, -1.82f, 0.33f)
                lineToRelative(-0.06f, 0.06f)
                arcToRelative(2f, 2f, 0f, true, true, -2.83f, -2.83f)
                lineToRelative(0.06f, -0.06f)
                arcToRelative(1.65f, 1.65f, 0f, false, false, 0.33f, -1.82f)
                arcToRelative(1.65f, 1.65f, 0f, false, false, -1.51f, -1f)
                horizontalLineTo(3f)
                arcToRelative(2f, 2f, 0f, true, true, 0f, -4f)
                horizontalLineToRelative(0.09f)
                arcToRelative(1.65f, 1.65f, 0f, false, false, 1.51f, -1f)
                arcToRelative(1.65f, 1.65f, 0f, false, false, -0.33f, -1.82f)
                lineToRelative(-0.06f, -0.06f)
                arcToRelative(2f, 2f, 0f, true, true, 2.83f, -2.83f)
                lineToRelative(0.06f, 0.06f)
                arcToRelative(1.65f, 1.65f, 0f, false, false, 1.82f, 0.33f)
                horizontalLineTo(9f)
                arcToRelative(1.65f, 1.65f, 0f, false, false, 1f, -1.51f)
                verticalLineTo(3f)
                arcToRelative(2f, 2f, 0f, true, true, 4f, 0f)
                verticalLineToRelative(0.09f)
                arcToRelative(1.65f, 1.65f, 0f, false, false, 1f, 1.51f)
                arcToRelative(1.65f, 1.65f, 0f, false, false, 1.82f, -0.33f)
                lineToRelative(0.06f, -0.06f)
                arcToRelative(2f, 2f, 0f, true, true, 2.83f, 2.83f)
                lineToRelative(-0.06f, 0.06f)
                arcToRelative(1.65f, 1.65f, 0f, false, false, -0.33f, 1.82f)
                verticalLineTo(9f)
                arcToRelative(1.65f, 1.65f, 0f, false, false, 1.51f, 1f)
                horizontalLineTo(21f)
                arcToRelative(2f, 2f, 0f, true, true, 0f, 4f)
                horizontalLineToRelative(-0.09f)
                arcToRelative(1.65f, 1.65f, 0f, false, false, -1.51f, 1f)
                close()
            }
        }
    }

    val Book: ImageVector by lazy {
        vec("Book") {
            stroked(1.9f) {
                moveTo(4f, 19.5f)
                arcToRelative(2.5f, 2.5f, 0f, false, true, 2.5f, -2.5f)
                horizontalLineTo(20f)
                moveTo(6.5f, 2f)
                horizontalLineTo(20f)
                verticalLineTo(22f)
                horizontalLineTo(6.5f)
                arcTo(2.5f, 2.5f, 0f, false, true, 4f, 19.5f)
                verticalLineTo(4.5f)
                arcTo(2.5f, 2.5f, 0f, false, true, 6.5f, 2f)
                close()
            }
        }
    }

    val GridView: ImageVector by lazy {
        vec("GridView") {
            stroked(1.9f) {
                moveTo(3f, 3f); lineTo(10f, 3f); lineTo(10f, 10f); lineTo(3f, 10f); close()
                moveTo(14f, 3f); lineTo(21f, 3f); lineTo(21f, 10f); lineTo(14f, 10f); close()
                moveTo(3f, 14f); lineTo(10f, 14f); lineTo(10f, 21f); lineTo(3f, 21f); close()
                moveTo(14f, 14f); lineTo(21f, 14f); lineTo(21f, 21f); lineTo(14f, 21f); close()
            }
        }
    }

    val ListView: ImageVector by lazy {
        vec("ListView") {
            stroked(2f) {
                moveTo(8f, 6f); lineTo(21f, 6f)
                moveTo(8f, 12f); lineTo(21f, 12f)
                moveTo(8f, 18f); lineTo(21f, 18f)
                moveTo(3f, 6f); lineTo(4f, 6f)
                moveTo(3f, 12f); lineTo(4f, 12f)
                moveTo(3f, 18f); lineTo(4f, 18f)
            }
        }
    }

    val Sort: ImageVector by lazy {
        vec("Sort") {
            stroked(2f) {
                moveTo(3f, 6f); lineTo(21f, 6f)
                moveTo(6f, 12f); lineTo(18f, 12f)
                moveTo(10f, 18f); lineTo(14f, 18f)
            }
        }
    }

    val Heart: ImageVector by lazy {
        vec("Heart") {
            stroked(1.9f) {
                moveTo(20.84f, 4.61f)
                arcToRelative(5.5f, 5.5f, 0f, false, false, -7.78f, 0f)
                lineTo(12f, 5.67f)
                lineToRelative(-1.06f, -1.06f)
                arcToRelative(5.5f, 5.5f, 0f, false, false, -7.78f, 7.78f)
                lineToRelative(1.06f, 1.06f)
                lineTo(12f, 21.23f)
                lineToRelative(7.78f, -7.78f)
                lineToRelative(1.06f, -1.06f)
                arcToRelative(5.5f, 5.5f, 0f, false, false, 0f, -7.78f)
                close()
            }
        }
    }

    val HeartFilled: ImageVector by lazy {
        vec("HeartFilled") {
            filled("heart") {
                moveTo(12f, 21.23f)
                lineToRelative(-7.78f, -7.78f)
                arcToRelative(5.5f, 5.5f, 0f, false, true, 7.78f, -7.78f)
                lineTo(12f, 5.67f)
                arcToRelative(5.5f, 5.5f, 0f, false, true, 7.78f, 7.78f)
                close()
            }
        }
    }

    val Folder: ImageVector by lazy {
        vec("Folder") {
            stroked(1.9f) {
                moveTo(22f, 19f)
                arcToRelative(2f, 2f, 0f, false, true, -2f, 2f)
                horizontalLineTo(4f)
                arcToRelative(2f, 2f, 0f, false, true, -2f, -2f)
                verticalLineTo(5f)
                arcToRelative(2f, 2f, 0f, false, true, 2f, -2f)
                horizontalLineToRelative(5f)
                lineToRelative(2f, 3f)
                horizontalLineToRelative(9f)
                arcToRelative(2f, 2f, 0f, false, true, 2f, 2f)
                close()
            }
        }
    }

    val Delete: ImageVector by lazy {
        vec("Delete") {
            stroked(1.9f) {
                moveTo(3f, 6f); lineTo(21f, 6f)
                moveTo(8f, 6f); verticalLineTo(4f); horizontalLineTo(16f); verticalLineTo(6f)
                moveTo(19f, 6f); lineTo(18f, 20f); arcToRelative(2f, 2f, 0f, false, true, -2f, 2f)
                horizontalLineTo(8f); arcToRelative(2f, 2f, 0f, false, true, -2f, -2f); lineTo(5f, 6f)
                moveTo(10f, 11f); lineTo(10f, 17f)
                moveTo(14f, 11f); lineTo(14f, 17f)
            }
        }
    }

    val MoreVert: ImageVector by lazy {
        vec("MoreVert") {
            filled("m1") { moveTo(12f, 5f); arcToRelative(1.6f, 1.6f, 0f, true, false, 0f, 3.2f); arcToRelative(1.6f, 1.6f, 0f, true, false, 0f, -3.2f) }
            filled("m2") { moveTo(12f, 10.4f); arcToRelative(1.6f, 1.6f, 0f, true, false, 0f, 3.2f); arcToRelative(1.6f, 1.6f, 0f, true, false, 0f, -3.2f) }
            filled("m3") { moveTo(12f, 15.8f); arcToRelative(1.6f, 1.6f, 0f, true, false, 0f, 3.2f); arcToRelative(1.6f, 1.6f, 0f, true, false, 0f, -3.2f) }
        }
    }

    val Play: ImageVector by lazy {
        vec("Play", autoMirror = true) {
            filled("play") { moveTo(7f, 5f); lineTo(19f, 12f); lineTo(7f, 19f); close() }
        }
    }

    val Crop: ImageVector by lazy {
        vec("Crop") {
            stroked(2f) {
                moveTo(6f, 2f); verticalLineTo(16f); arcToRelative(2f, 2f, 0f, false, false, 2f, 2f); horizontalLineTo(22f)
                moveTo(18f, 22f); verticalLineTo(8f); arcToRelative(2f, 2f, 0f, false, false, -2f, -2f); horizontalLineTo(2f)
            }
        }
    }

    val Palette: ImageVector by lazy {
        vec("Palette") {
            stroked(1.9f) {
                moveTo(12f, 22f)
                arcToRelative(10f, 10f, 0f, true, true, 10f, -10f)
                curveToRelative(0f, 2.76f, -2.24f, 4f, -4f, 4f)
                horizontalLineToRelative(-2f)
                arcToRelative(2f, 2f, 0f, false, false, -2f, 2f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 0.9f, 2f)
                curveToRelative(0f, 1.1f, -1.2f, 2f, -2.9f, 2f)
                close()
            }
            filled("d1") { moveTo(7.5f, 11.5f); arcToRelative(1.1f, 1.1f, 0f, true, false, 0f, 2.2f); arcToRelative(1.1f, 1.1f, 0f, true, false, 0f, -2.2f) }
            filled("d2") { moveTo(10.5f, 7f); arcToRelative(1.1f, 1.1f, 0f, true, false, 0f, 2.2f); arcToRelative(1.1f, 1.1f, 0f, true, false, 0f, -2.2f) }
            filled("d3") { moveTo(15f, 7.5f); arcToRelative(1.1f, 1.1f, 0f, true, false, 0f, 2.2f); arcToRelative(1.1f, 1.1f, 0f, true, false, 0f, -2.2f) }
        }
    }

    val Highlight: ImageVector by lazy {
        vec("Highlight") {
            stroked(1.9f) {
                moveTo(15f, 4f); lineTo(20f, 9f); lineTo(10f, 19f); lineTo(4f, 20f); lineTo(5f, 14f); close()
                moveTo(12f, 7f); lineTo(17f, 12f)
                moveTo(4f, 22f); lineTo(20f, 22f)
            }
        }
    }

    val Underline: ImageVector by lazy {
        vec("Underline") {
            stroked(2f) {
                moveTo(6f, 4f); verticalLineTo(11f); arcToRelative(6f, 6f, 0f, false, false, 12f, 0f); verticalLineTo(4f)
                moveTo(4f, 20f); lineTo(20f, 20f)
            }
        }
    }

    val StrikeOut: ImageVector by lazy {
        vec("StrikeOut") {
            stroked(2f) {
                moveTo(4f, 12f); lineTo(20f, 12f)
                moveTo(16f, 7f); curveTo(16f, 5f, 14f, 4f, 12f, 4f); curveTo(9.5f, 4f, 8f, 5.2f, 8f, 7f)
                moveTo(8f, 17f); curveTo(8f, 19f, 9.8f, 20f, 12f, 20f); curveTo(14.5f, 20f, 16f, 18.8f, 16f, 17f)
            }
        }
    }

    val DrawInk: ImageVector by lazy {
        vec("DrawInk") {
            stroked(2f) {
                moveTo(3f, 17f); curveTo(6f, 11f, 9f, 20f, 13f, 13f); curveTo(16f, 8f, 19f, 11f, 21f, 6f)
            }
        }
    }

    val HighlighterPen: ImageVector by lazy {
        vec("HighlighterPen") {
            stroked(2f) {
                moveTo(9f, 11f); lineTo(14f, 16f); lineTo(20f, 10f); lineTo(15f, 5f); close()
                moveTo(9f, 11f); lineTo(5f, 17f); lineTo(8f, 20f); lineTo(14f, 16f)
                moveTo(3f, 21f); lineTo(12f, 21f)
            }
        }
    }

    val StickyNote: ImageVector by lazy {
        vec("StickyNote") {
            stroked(1.9f) {
                moveTo(4f, 4f); horizontalLineTo(20f); verticalLineTo(15f); lineTo(15f, 20f); horizontalLineTo(4f); close()
                moveTo(15f, 20f); verticalLineTo(15f); horizontalLineTo(20f)
                moveTo(8f, 9f); lineTo(16f, 9f)
                moveTo(8f, 13f); lineTo(12f, 13f)
            }
        }
    }

    val FreeText: ImageVector by lazy {
        vec("FreeText") {
            stroked(2f) {
                moveTo(4f, 6f); lineTo(20f, 6f)
                moveTo(12f, 6f); lineTo(12f, 20f)
                moveTo(9f, 20f); lineTo(15f, 20f)
            }
        }
    }

    val Eraser: ImageVector by lazy {
        vec("Eraser") {
            stroked(1.9f) {
                moveTo(7f, 21f); lineTo(3f, 17f); lineTo(14f, 6f); lineTo(20f, 12f); lineTo(11f, 21f); close()
                moveTo(7f, 21f); lineTo(21f, 21f)
            }
        }
    }

    val Undo: ImageVector by lazy {
        vec("Undo", autoMirror = true) {
            stroked(2f) {
                moveTo(9f, 14f); lineTo(4f, 9f); lineTo(9f, 4f)
                moveTo(20f, 20f); verticalLineTo(13f); arcToRelative(4f, 4f, 0f, false, false, -4f, -4f); horizontalLineTo(4f)
            }
        }
    }

    val Redo: ImageVector by lazy {
        vec("Redo", autoMirror = true) {
            stroked(2f) {
                moveTo(15f, 14f); lineTo(20f, 9f); lineTo(15f, 4f)
                moveTo(4f, 20f); verticalLineTo(13f); arcToRelative(4f, 4f, 0f, false, true, 4f, -4f); horizontalLineTo(20f)
            }
        }
    }

    val Bookmark: ImageVector by lazy {
        vec("Bookmark") {
            stroked(1.9f) {
                moveTo(6f, 3f); horizontalLineTo(18f); verticalLineTo(21f); lineTo(12f, 17f); lineTo(6f, 21f); close()
            }
        }
    }

    val BookmarkFilled: ImageVector by lazy {
        vec("BookmarkFilled") {
            filled("bm") {
                moveTo(6f, 3f); horizontalLineTo(18f); verticalLineTo(21f); lineTo(12f, 17f); lineTo(6f, 21f); close()
            }
        }
    }

    val Toc: ImageVector by lazy {
        vec("Toc") {
            stroked(2f) {
                moveTo(9f, 6f); lineTo(20f, 6f)
                moveTo(9f, 12f); lineTo(20f, 12f)
                moveTo(9f, 18f); lineTo(20f, 18f)
                moveTo(4f, 6f); lineTo(5f, 6f)
                moveTo(4f, 12f); lineTo(5f, 12f)
                moveTo(4f, 18f); lineTo(5f, 18f)
            }
        }
    }

    val Reflow: ImageVector by lazy {
        vec("Reflow") {
            stroked(2f) {
                moveTo(4f, 6f); lineTo(20f, 6f)
                moveTo(4f, 11f); lineTo(16f, 11f)
                moveTo(4f, 16f); lineTo(20f, 16f)
                moveTo(4f, 20f); lineTo(12f, 20f)
            }
        }
    }

    val Copy: ImageVector by lazy {
        vec("Copy") {
            stroked(1.9f) {
                moveTo(9f, 9f); horizontalLineTo(20f); verticalLineTo(20f); horizontalLineTo(9f); close()
                moveTo(5f, 15f); horizontalLineTo(4f); verticalLineTo(4f); horizontalLineTo(15f); verticalLineTo(5f)
            }
        }
    }

    val Share: ImageVector by lazy {
        vec("Share") {
            stroked(1.9f) {
                moveTo(18f, 5f); arcToRelative(2.5f, 2.5f, 0f, true, false, 0f, 0.01f)
                moveTo(6f, 12f); arcToRelative(2.5f, 2.5f, 0f, true, false, 0f, 0.01f)
                moveTo(18f, 19f); arcToRelative(2.5f, 2.5f, 0f, true, false, 0f, 0.01f)
                moveTo(8.3f, 13.3f); lineTo(15.7f, 17.7f)
                moveTo(15.7f, 6.3f); lineTo(8.3f, 10.7f)
            }
        }
    }

    val Save: ImageVector by lazy {
        vec("Save") {
            stroked(1.9f) {
                moveTo(19f, 21f); horizontalLineTo(5f); arcToRelative(2f, 2f, 0f, false, true, -2f, -2f)
                verticalLineTo(5f); arcToRelative(2f, 2f, 0f, false, true, 2f, -2f)
                horizontalLineTo(16f); lineTo(21f, 8f); verticalLineTo(19f)
                arcToRelative(2f, 2f, 0f, false, true, -2f, 2f); close()
                moveTo(17f, 21f); verticalLineTo(13f); horizontalLineTo(7f); verticalLineTo(21f)
                moveTo(7f, 3f); verticalLineTo(8f); horizontalLineTo(15f)
            }
        }
    }

    val Check: ImageVector by lazy {
        vec("Check") {
            stroked(2.2f) { moveTo(5f, 12f); lineTo(10f, 17f); lineTo(19f, 7f) }
        }
    }

    val Brightness: ImageVector by lazy {
        vec("Brightness") {
            stroked(1.9f) {
                moveTo(12f, 8f); arcToRelative(4f, 4f, 0f, true, false, 0f, 8f); arcToRelative(4f, 4f, 0f, true, false, 0f, -8f)
                moveTo(12f, 2f); lineTo(12f, 4f)
                moveTo(12f, 20f); lineTo(12f, 22f)
                moveTo(4.9f, 4.9f); lineTo(6.3f, 6.3f)
                moveTo(17.7f, 17.7f); lineTo(19.1f, 19.1f)
                moveTo(2f, 12f); lineTo(4f, 12f)
                moveTo(20f, 12f); lineTo(22f, 12f)
                moveTo(4.9f, 19.1f); lineTo(6.3f, 17.7f)
                moveTo(17.7f, 6.3f); lineTo(19.1f, 4.9f)
            }
        }
    }

    val SelectText: ImageVector by lazy {
        vec("SelectText") {
            stroked(1.9f) {
                moveTo(4f, 7f); lineTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 7f)
                moveTo(9f, 19f); lineTo(15f, 19f)
                moveTo(12f, 5f); lineTo(12f, 19f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        vec("ChevronRight", autoMirror = true) {
            stroked(2f) { moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f) }
        }
    }

    val ChevronDown: ImageVector by lazy {
        vec("ChevronDown") {
            stroked(2f) { moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f) }
        }
    }

    val Tune: ImageVector by lazy {
        vec("Tune") {
            stroked(1.9f) {
                moveTo(4f, 7f); lineTo(13f, 7f)
                moveTo(17f, 7f); lineTo(20f, 7f)
                moveTo(13f, 7f); arcToRelative(2f, 2f, 0f, true, false, 4f, 0f); arcToRelative(2f, 2f, 0f, true, false, -4f, 0f)
                moveTo(4f, 17f); lineTo(7f, 17f)
                moveTo(11f, 17f); lineTo(20f, 17f)
                moveTo(7f, 17f); arcToRelative(2f, 2f, 0f, true, false, 4f, 0f); arcToRelative(2f, 2f, 0f, true, false, -4f, 0f)
            }
        }
    }

    val Globe: ImageVector by lazy {
        vec("Globe") {
            stroked(1.8f) {
                moveTo(12f, 3f)
                arcToRelative(9f, 9f, 0f, true, false, 0f, 18f)
                arcToRelative(9f, 9f, 0f, true, false, 0f, -18f)
                moveTo(3.5f, 9f); lineTo(20.5f, 9f)
                moveTo(3.5f, 15f); lineTo(20.5f, 15f)
                moveTo(12f, 3f)
                curveTo(14.8f, 6f, 15.5f, 9f, 15.5f, 12f)
                curveTo(15.5f, 15f, 14.8f, 18f, 12f, 21f)
                curveTo(9.2f, 18f, 8.5f, 15f, 8.5f, 12f)
                curveTo(8.5f, 9f, 9.2f, 6f, 12f, 3f)
                close()
            }
        }
    }

    val Squiggly: ImageVector by lazy {
        vec("Squiggly") {
            stroked(2f) {
                moveTo(7f, 4f); verticalLineTo(10f); arcToRelative(5f, 5f, 0f, false, false, 10f, 0f); verticalLineTo(4f)
                moveTo(3f, 20f); lineTo(6f, 18f); lineTo(9f, 20f); lineTo(12f, 18f); lineTo(15f, 20f); lineTo(18f, 18f); lineTo(21f, 20f)
            }
        }
    }

    val SquareShape: ImageVector by lazy {
        vec("SquareShape") {
            stroked(2f) {
                moveTo(4f, 5f); horizontalLineTo(20f); verticalLineTo(19f); horizontalLineTo(4f); close()
            }
        }
    }

    val CircleShape: ImageVector by lazy {
        vec("CircleShape") {
            stroked(2f) {
                moveTo(12f, 4f)
                arcToRelative(8f, 8f, 0f, true, false, 0f, 16f)
                arcToRelative(8f, 8f, 0f, true, false, 0f, -16f)
            }
        }
    }

    val LineShape: ImageVector by lazy {
        vec("LineShape") {
            stroked(2.1f) { moveTo(5f, 19f); lineTo(19f, 5f) }
        }
    }

    val ArrowShape: ImageVector by lazy {
        vec("ArrowShape") {
            stroked(2f) {
                moveTo(5f, 19f); lineTo(19f, 5f)
                moveTo(11f, 5f); horizontalLineTo(19f); verticalLineTo(13f)
            }
        }
    }

    val Reply: ImageVector by lazy {
        vec("Reply") {
            stroked(1.9f) {
                moveTo(21f, 15f)
                arcToRelative(2f, 2f, 0f, false, true, -2f, 2f)
                horizontalLineTo(7f)
                lineTo(3f, 21f)
                verticalLineTo(5f)
                arcToRelative(2f, 2f, 0f, false, true, 2f, -2f)
                horizontalLineTo(19f)
                arcToRelative(2f, 2f, 0f, false, true, 2f, 2f)
                close()
                moveTo(8f, 8f); lineTo(16f, 8f)
                moveTo(8f, 12f); lineTo(13f, 12f)
            }
        }
    }

    val AlignLeft: ImageVector by lazy {
        vec("AlignLeft") {
            stroked(2f) {
                moveTo(4f, 6f); lineTo(20f, 6f)
                moveTo(4f, 10f); lineTo(14f, 10f)
                moveTo(4f, 14f); lineTo(20f, 14f)
                moveTo(4f, 18f); lineTo(12f, 18f)
            }
        }
    }

    val AlignCenter: ImageVector by lazy {
        vec("AlignCenter") {
            stroked(2f) {
                moveTo(4f, 6f); lineTo(20f, 6f)
                moveTo(7f, 10f); lineTo(17f, 10f)
                moveTo(4f, 14f); lineTo(20f, 14f)
                moveTo(8f, 18f); lineTo(16f, 18f)
            }
        }
    }

    val AlignRight: ImageVector by lazy {
        vec("AlignRight") {
            stroked(2f) {
                moveTo(4f, 6f); lineTo(20f, 6f)
                moveTo(10f, 10f); lineTo(20f, 10f)
                moveTo(4f, 14f); lineTo(20f, 14f)
                moveTo(12f, 18f); lineTo(20f, 18f)
            }
        }
    }
}

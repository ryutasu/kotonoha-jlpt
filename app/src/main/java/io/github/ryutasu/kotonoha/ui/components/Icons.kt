package io.github.ryutasu.kotonoha.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Stroke icons from the design canvas (24×24 viewBox), drawn with the current tint. */
object Icons {
    private fun icon(name: String, vararg paths: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            for (d in paths) {
                addPath(
                    pathData = PathParser().parsePathString(d).toNodes(),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 2f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    val Leaf = icon("leaf", "M11 20A7 7 0 0 1 9.8 6.1C15.5 5 17 4.5 19 2c1 2 2 4.2 2 8 0 5.5-4.8 10-10 10Z", "M2 21c0-3 1.9-5.4 5.1-6")
    val Books = icon("books", "m16 6 4 14", "M12 6v14", "M8 8v12", "M4 4v16")
    val Person = icon("person", "M12 4a4 4 0 1 0 0 8a4 4 0 1 0 0-8Z", "M4 21a8 8 0 0 1 16 0")
    val Close = icon("close", "M18 6 6 18", "M6 6l12 12")
    val Back = icon("back", "m15 18-6-6 6-6")
    val Play = icon("play", "m6 3 14 9-14 9V3z")
    val Speaker = icon("speaker", "M11 5 6 9H2v6h4l5 4V5z", "M15.5 8.5a5 5 0 0 1 0 7", "M19 5a10 10 0 0 1 0 14")
    val Check = icon("check", "M20 6 9 17l-5-5")
    val Book = icon("book", "M4 19.5v-15A2.5 2.5 0 0 1 6.5 2H20v20H6.5a2.5 2.5 0 0 1 0-5H20")
}

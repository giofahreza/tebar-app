package us.qif.contentai.tebar.ui

import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The thin line icons of the mockup, drawn on a 24 by 24 grid. [Icon] tints them. */
internal object LineIcons {
    private fun icon(name: String, vararg strokes: String, fill: String? = null): ImageVector {
        val builder = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        fill?.let { builder.addPath(addPathNodes(it), fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) }
        strokes.forEach {
            builder.addPath(
                addPathNodes(it),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return builder.build()
    }

    private fun circle(x: Float, y: Float, r: Float) =
        "M ${x - r} $y a $r $r 0 1 0 ${r * 2} 0 a $r $r 0 1 0 ${-r * 2} 0 Z"

    private const val HOUSE = "M3.5 10 L12 3 L20.5 10 V19 Q20.5 21 18.5 21 H5.5 Q3.5 21 3.5 19 Z"
    private const val BUBBLE = "M5 4 H19 Q21 4 21 6 V15 Q21 17 19 17 H8 L3 21 V6 Q3 4 5 4 Z"
    private const val GEAR = "M10.3 3 H13.7 L14.2 5.6 L16 6.6 L18.5 5.8 L20.2 8.7 L18.2 10.5 V13.5 L20.2 15.3 " +
        "L18.5 18.2 L16 17.4 L14.2 18.4 L13.7 21 H10.3 L9.8 18.4 L8 17.4 L5.5 18.2 L3.8 15.3 L5.8 13.5 " +
        "V10.5 L3.8 8.7 L5.5 5.8 L8 6.6 L9.8 5.6 Z"

    val Home = icon("home", HOUSE, "M9.5 21 V14 H14.5 V21")
    val HomeFilled = icon("homeFilled", HOUSE, fill = HOUSE)
    val Calendar = icon(
        "calendar",
        "M5 5 H19 Q21 5 21 7 V19 Q21 21 19 21 H5 Q3 21 3 19 V7 Q3 5 5 5 Z",
        "M3 10 H21", "M8 3 V7", "M16 3 V7",
    )
    val List = icon("list", "M8 6 H21", "M8 12 H21", "M8 18 H21", "M3.5 6 H3.6", "M3.5 12 H3.6", "M3.5 18 H3.6")
    val Comment = icon("comment", BUBBLE)
    val CommentFilled = icon("commentFilled", BUBBLE, fill = BUBBLE)
    val Settings = icon("settings", GEAR, circle(12f, 12f, 3f))
    val SettingsFilled = icon(
        "settingsFilled", GEAR,
        fill = "$GEAR M9 12 a 3 3 0 1 0 6 0 a 3 3 0 1 0 -6 0 Z",
    )
    val Search = icon("search", circle(11f, 11f, 7.5f), "M16.5 16.5 L21 21")
    val Bell = icon(
        "bell",
        "M6 9 Q6 3 12 3 Q18 3 18 9 Q18 15 21 17 H3 Q6 15 6 9 Z",
        "M10 21 Q12 22.5 14 21",
    )
    val Sliders = icon(
        "sliders",
        "M3 8 H6", circle(9f, 8f, 2.6f), "M12 8 H21", "M3 16 H12", circle(15f, 16f, 2.6f), "M18 16 H21",
    )
    val Bolt = icon("bolt", "M13 2.5 L4 14 H11.5 L11 21.5 L20 10 H12.5 Z")
    val Capsule = icon(
        "capsule",
        "M10 7 H7 Q2 7 2 12 Q2 17 7 17 H10", "M14 7 H17 Q22 7 22 12 Q22 17 17 17 H14", "M8 12 H16",
    )
    val Trash = icon(
        "trash",
        "M3.5 6 H20.5", "M9 6 V3.5 H15 V6", "M5.5 6 L6.5 21 H17.5 L18.5 6", "M10 10.5 V17", "M14 10.5 V17",
    )
    val SignOut = icon("signOut", "M10 3.5 H5 V20.5 H10", "M15 7.5 L20 12 L15 16.5", "M20 12 H9")
    val Clock = icon("clock", circle(12f, 12f, 9f), "M12 7 V12 L15 14")
    val File = icon(
        "file",
        "M6 2.5 H14.5 L19 7 V21.5 H6 Z", "M14 2.5 V7.5 H19", "M9 12 H16", "M9 16 H16",
    )
    val Refresh = icon("refresh", "M20 12 A8 8 0 1 1 17 5.8", "M17.5 2.5 V6.5 H13.5")
}

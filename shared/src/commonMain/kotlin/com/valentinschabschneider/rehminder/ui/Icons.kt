package com.valentinschabschneider.rehminder.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

internal object AppIcons {
    val Back = icon("Back", "M19 12H5M11 6l-6 6 6 6", mirrored = true)
    val Bell = icon("Bell", "M6 16v-5a6 6 0 0 1 12 0v5l2 2H4zM10 21h4")
    val ChevronDown = icon("ChevronDown", "M6 9l6 6 6-6")
    val Calendar = icon("Calendar", "M4 6h16v14H4zM4 10h16M8 3v4M16 3v4")
    val Check = icon("Check", "M5 12.5l4.5 4.5L19 7.5")
    val Clock = icon("Clock", "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0M12 7v5l3.5 2")
    val Close = icon("Close", "M6 6l12 12M18 6L6 18")
    val Delete = icon("Delete", "M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13M10 11v5M14 11v5")
    val Mic = icon("Mic", "M9 6a3 3 0 0 1 6 0v5a3 3 0 0 1 -6 0zM5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21")
    val Send = icon("Send", "M5 12h14M13 6l6 6-6 6", mirrored = true)
    val Map = icon("Map", "M3 6l6-2 6 2 6-2v14l-6 2-6-2-6 2zM9 4v14M15 6v14")
    val Person = icon("Person", "M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0M4.5 20c0-3.6 3.4-6 7.5-6s7.5 2.4 7.5 6")
    val Pin = icon(
        "Pin",
        "M12 21s7-6.5 7-12a7 7 0 0 0-14 0c0 5.5 7 12 7 12zM9.5 9a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0 -5 0",
    )
    val Plus = icon("Plus", "M12 5v14M5 12h14")
    val Search = icon("Search", "M4 11a7 7 0 1 0 14 0a7 7 0 1 0 -14 0M20 20l-4-4")

    /** The app icon: a bell with antlers, because "Reh" is German for roe deer. */
    val Logo = ImageVector.Builder("Logo", 24.dp, 24.dp, 24f, 24f)
        .addPath(
            addPathNodes(
                "M12,8.2C8.9,8.2 6.9,10.4 6.9,13.4V16.6L5.2,18.6V19.4H18.8V18.6L17.1,16.6V13.4C17.1,10.4 15.1,8.2 12,8.2Z" +
                    "M10.1,20.4H13.9C13.9,21.5 13.1,22.3 12,22.3C10.9,22.3 10.1,21.5 10.1,20.4Z",
            ),
            fill = SolidColor(Color.Black),
        )
        .addPath(
            addPathNodes("M9.7,8.6L8.4,2.2M8.9,5.2L5.9,3.6M14.3,8.6L15.6,2.2M15.1,5.2L18.1,3.6"),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.5f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        .build()

    private fun icon(name: String, path: String, mirrored: Boolean = false) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirrored)
            .addPath(
                addPathNodes(path),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            .build()
}

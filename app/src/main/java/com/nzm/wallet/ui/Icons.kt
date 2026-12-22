package com.nzm.wallet.ui

import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

private fun icon(name: String, block: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).path(
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = block
    ).build()

/** Icon from an SVG path string (24×24, stroked like the rest). */
private fun svgIcon(name: String, d: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = PathParser().parsePathString(d).toNodes(),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round
    ).build()

private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
    moveTo(cx + r, cy)
    arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = cx - r, y1 = cy)
    arcTo(r, r, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = cx + r, y1 = cy)
    close()
}

object Ic {
    val Wallet = svgIcon("wallet", "M4 7h14v12H4zM4 7l11-3v3M14 13h.01")
    val Bolt = svgIcon("bolt", "M13 3L5 14h6l-1 7 8-11h-6z")
    val Layers = svgIcon("chain", "M12 4l8 4-8 4-8-4zM4 12l8 4 8-4M4 16l8 4 8-4")
    val Coin = svgIcon("coin", "M20 12a8 8 0 1 1-16 0 8 8 0 0 1 16 0M12 8v8M9.5 10h5")
    val User = svgIcon("user", "M15.5 8a3.5 3.5 0 1 1-7 0 3.5 3.5 0 0 1 7 0M5 20a7 7 0 0 1 14 0")
    val Link = svgIcon("link", "M10 14l4-4M9 8l2-2a4 4 0 0 1 6 6l-2 2M15 16l-2 2a4 4 0 0 1-6-6l2-2")
    val Warn = svgIcon("warn", "M12 4l9 16H3zM12 10v4M12 17v.01")
    val Play = svgIcon("play", "M7 5l11 7-11 7z")
    val Download = svgIcon("download", "M12 4v11M7 11l5 5 5-5M5 20h14")

    // filled, unlike the others: the ridges are drawn as shapes
    val Fingerprint = ImageVector.Builder("fingerprint", 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = PathParser().parsePathString(
            "M17.81 4.47c-.08 0-.16-.02-.23-.06C15.66 3.42 14 3 12.01 3c-1.98 0-3.86.47-5.57 1.41-.24.13-.54.04-." +
            "68-.2-.13-.24-.04-.55.2-.68C7.82 2.52 9.86 2 12.01 2c2.13 0 3.99.47 6.03 1.52.25.13.34.43.21.67-.09." +
            "18-.26.28-.44.28zM3.5 9.72c-.1 0-.2-.03-.29-.09-.23-.16-.28-.47-.12-.7.99-1.4 2.25-2.5 3.750-3.27C9." +
            "98 4.04 14 4.03 17.15 5.65c1.5.77 2.76 1.86 3.75 3.25.16.22.11.54-.12.7-.23.16-.54.11-.7-.12-.9-1.26" +
            "-2.04-2.25-3.39-2.94-2.87-1.47-6.54-1.47-9.4.01-1.36.7-2.5 1.7-3.4 2.96-.08.14-.23.21-.39.21zm6.25 1" +
            "2.07c-.13 0-.26-.05-.35-.15-.87-.87-1.34-1.43-2.01-2.64-.69-1.23-1.05-2.73-1.05-4.34 0-2.97 2.54-5.3" +
            "9 5.66-5.39s5.66 2.42 5.66 5.39c0 .28-.22.5-.5.5s-.5-.22-.5-.5c0-2.42-2.09-4.39-4.66-4.39-2.57 0-4.6" +
            "6 1.97-4.66 4.39 0 1.44.32 2.77.93 3.85.64 1.15 1.08 1.64 1.85 2.42.19.2.19.51 0 .71-.11.1-.24.15-.3" +
            "7.15zm7.17-1.85c-1.19 0-2.24-.3-3.1-.89-1.49-1.01-2.38-2.65-2.38-4.39 0-.28.22-.5.5-.5s.5.22.5.5c0 1" +
            ".41.72 2.74 1.94 3.56.71.48 1.54.71 2.54.71.24 0 .64-.03 1.04-.1.27-.05.53.13.58.41.05.27-.13.53-.41" +
            ".58-.57.11-1.07.12-1.21.12zM14.91 22c-.04 0-.09-.01-.13-.02-1.59-.44-2.63-1.03-3.72-2.1-1.4-1.39-2.1" +
            "7-3.24-2.17-5.22 0-1.62 1.38-2.94 3.08-2.94 1.7 0 3.08 1.32 3.08 2.94 0 1.07.93 1.94 2.08 1.94s2.080" +
            "-.87 2.08-1.94c0-3.77-3.25-6.83-7.25-6.83-2.84 0-5.44 1.58-6.61 4.03-.39.81-.59 1.76-.59 2.8 0 .78.0" +
            "7 2.01.67 3.61.1.26-.03.55-.29.64-.26.1-.55-.04-.64-.29-.49-1.31-.73-2.61-.73-3.96 0-1.2.23-2.29.68-" +
            "3.24 1.33-2.79 4.28-4.6 7.51-4.6 4.55 0 8.250 3.51 8.25 7.83 0 1.62-1.38 2.94-3.08 2.94s-3.08-1.32-3" +
            ".08-2.94c0-1.07-.93-1.94-2.08-1.940s-2.08.87-2.08 1.94c0 1.71.66 3.31 1.87 4.51.95.94 1.86 1.46 3.27" +
            " 1.85.27.07.42.35.35.61-.05.23-.26.38-.47.38z"
        ).toNodes(),
        fill = SolidColor(Color.Black)
    ).build()
    val Key = svgIcon("key", "M11 15a4 4 0 1 1-8 0 4 4 0 0 1 8 0M10 12l9-9M15 7l3 3")
    val Lock = icon("lock") {
        moveTo(5f, 11f); horizontalLineTo(19f); verticalLineTo(20f); horizontalLineTo(5f); close()
        moveTo(8f, 11f); verticalLineTo(8f); arcTo(
        4f, 4f, 0f,
        isMoreThanHalf = false,
        isPositiveArc = true,
        x1 = 16f,
        y1 = 8f
    ); verticalLineTo(11f)
    }
    val Copy = icon("copy") {
        moveTo(9f, 9f); horizontalLineTo(20f); verticalLineTo(20f); horizontalLineTo(9f); close()
        moveTo(5f, 15f); verticalLineTo(4f); horizontalLineTo(16f)
    }
    val ChevronDown = icon("chevronDown") {
        moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f)
    }
    val ChevronRight = icon("chevronRight") {
        moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f)
    }
    val ChevronLeft = icon("chevronLeft") {
        moveTo(15f, 6f); lineTo(9f, 12f); lineTo(15f, 18f)
    }
    val Send = icon("send") {
        moveTo(7f, 17f); lineTo(17f, 7f)
        moveTo(9f, 7f); lineTo(17f, 7f); lineTo(17f, 15f)
    }
    val Plus = icon("plus") {
        moveTo(12f, 5f); lineTo(12f, 19f)
        moveTo(5f, 12f); lineTo(19f, 12f)
    }
    val Check = icon("check") {
        moveTo(5f, 12.5f); lineTo(9.5f, 17f); lineTo(19f, 7.5f)
    }
    val Code = icon("code") {
        moveTo(9f, 8f); lineTo(5f, 12f); lineTo(9f, 16f)
        moveTo(15f, 8f); lineTo(19f, 12f); lineTo(15f, 16f)
    }
    val Rows = icon("rows") {
        moveTo(4f, 7f); lineTo(20f, 7f)
        moveTo(4f, 12f); lineTo(20f, 12f)
        moveTo(4f, 17f); lineTo(14f, 17f)
    }
    val Clock = icon("clock") {
        circle(12f, 12f, 8f)
        moveTo(12f, 8f); lineTo(12f, 12f); lineTo(15f, 14f)
    }
    val Sliders = icon("sliders") {
        moveTo(5f, 8f); horizontalLineTo(14f)
        moveTo(18f, 8f); horizontalLineTo(19f)
        moveTo(5f, 16f); horizontalLineTo(6f)
        moveTo(10f, 16f); horizontalLineTo(19f)
        circle(16f, 8f, 2f)
        circle(8f, 16f, 2f)
    }
    val Trash = icon("trash") {
        moveTo(5f, 7f); lineTo(19f, 7f)
        moveTo(10f, 7f); lineTo(10f, 4f); lineTo(14f, 4f); lineTo(14f, 7f)
        moveTo(7f, 7f); lineTo(8f, 20f); lineTo(16f, 20f); lineTo(17f, 7f)
    }
    val Refresh = icon("refresh") {
        moveTo(21f, 12f)
        arcTo(9f, 9f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 12f, y1 = 3f)
        curveToRelative(2.52f, 0f, 4.93f, 1f, 6.74f, 2.74f)
        lineTo(21f, 8f)
        moveTo(21f, 3f); verticalLineToRelative(5f); horizontalLineToRelative(-5f)
    }
    val Scan = icon("scan") {
        moveTo(4f, 9f); verticalLineTo(5f); horizontalLineTo(8f)
        moveTo(16f, 5f); horizontalLineTo(20f); verticalLineTo(9f)
        moveTo(20f, 15f); verticalLineTo(19f); horizontalLineTo(16f)
        moveTo(8f, 19f); horizontalLineTo(4f); verticalLineTo(15f)
        moveTo(8f, 12f); horizontalLineTo(16f)
    }
    val Close = icon("close") {
        moveTo(6f, 6f); lineTo(18f, 18f)
        moveTo(18f, 6f); lineTo(6f, 18f)
    }
    val Paste = icon("paste") {
        moveTo(6f, 6f); horizontalLineTo(18f); verticalLineTo(20f); horizontalLineTo(6f); close()
        moveTo(9f, 4f); horizontalLineTo(15f); verticalLineTo(7f); horizontalLineTo(9f); close()
    }
    val UserPlus = icon("userPlus") {
        circle(10f, 8f, 3.5f)
        moveTo(4f, 19f); arcTo(
        6f, 6f, 0f,
        isMoreThanHalf = false,
        isPositiveArc = true,
        x1 = 16f,
        y1 = 19f
    )
        moveTo(19f, 7f); lineTo(19f, 13f)
        moveTo(16f, 10f); lineTo(22f, 10f)
    }
    val Edit = icon("edit") {
        moveTo(4f, 20f)
        lineTo(5.5f, 15.5f)
        lineTo(17f, 4f)
        lineTo(20f, 7f)
        lineTo(8.5f, 18.5f)
        close()
        moveTo(15f, 6f)
        lineTo(18f, 9f)
        moveTo(4f, 22f)
        horizontalLineTo(20f)
    }
    val Qr = icon("qr") {
        moveTo(
            4f,
            4f
        ); horizontalLineToRelative(5f); verticalLineToRelative(5f); horizontalLineToRelative(-5f); close()
        moveTo(
            15f,
            4f
        ); horizontalLineToRelative(5f); verticalLineToRelative(5f); horizontalLineToRelative(-5f); close()
        moveTo(
            4f,
            15f
        ); horizontalLineToRelative(5f); verticalLineToRelative(5f); horizontalLineToRelative(-5f); close()
        moveTo(15f, 15f); horizontalLineToRelative(2f); verticalLineToRelative(2f)
        moveTo(20f, 15f); verticalLineToRelative(0.01f)
        moveTo(15f, 20f); horizontalLineToRelative(0.01f)
        moveTo(20f, 20f); horizontalLineToRelative(0.01f)
        moveTo(12f, 4f); horizontalLineToRelative(0.01f)
        moveTo(12f, 12f); horizontalLineToRelative(0.01f)
        moveTo(4f, 12f); horizontalLineToRelative(0.01f)
        moveTo(20f, 12f); horizontalLineToRelative(0.01f)
    }
    val Eye = icon("eye") {
        moveTo(2f, 12f)
        curveTo(5f, 6.5f, 8.5f, 5f, 12f, 5f)
        curveTo(15.5f, 5f, 19f, 6.5f, 22f, 12f)
        curveTo(19f, 17.5f, 15.5f, 19f, 12f, 19f)
        curveTo(8.5f, 19f, 5f, 17.5f, 2f, 12f)
        close()
        moveTo(15f, 12f)
        arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 9f, y1 = 12f)
        arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 15f, y1 = 12f)
        close()
    }
    val EyeOff = icon("eyeOff") {
        moveTo(2f, 12f)
        curveTo(5f, 6.5f, 8.5f, 5f, 12f, 5f)
        curveTo(15.5f, 5f, 19f, 6.5f, 22f, 12f)
        curveTo(19f, 17.5f, 15.5f, 19f, 12f, 19f)
        curveTo(8.5f, 19f, 5f, 17.5f, 2f, 12f)
        close()
        moveTo(15f, 12f)
        arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 9f, y1 = 12f)
        arcTo(3f, 3f, 0f, isMoreThanHalf = true, isPositiveArc = true, x1 = 15f, y1 = 12f)
        close()
        moveTo(4f, 4f)
        lineTo(20f, 20f)
    }
}
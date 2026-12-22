package com.nzm.wallet.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import com.nzm.wallet.ui.theme.Dim
import org.web3j.utils.Numeric
import java.security.MessageDigest

/*
 * Port of Jdenticon 3.3.0 (https://github.com/dmester/jdenticon), MIT License.
 *
 * Copyright (c) 2014-2024 Daniel Mester Pirttijärvi
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

internal sealed interface IconShape {
    /** Corners in drawing order; a hole runs the other way round. */
    class Polygon(val points: List<Pair<Double, Double>>) : IconShape
    class Circle(val x: Double, val y: Double, val d: Double, val hole: Boolean) : IconShape
}

/** Jdenticon settings: the padding, and lightness from dark to light. The defaults are the official ones. */
internal class IconStyle(
    val padding: Double = 0.08,
    val color: ClosedFloatingPointRange<Double> = 0.4..0.8,
    val gray: ClosedFloatingPointRange<Double> = 0.3..0.9
)

// the padding keeps the corners inside the circle; the lightness is raised for the dark theme
private val AVATAR = IconStyle(0.14, 0.55..0.85, 0.6..0.95)

/** Round picture of an address, the same in any letter case. */
@Composable
fun AddressIcon(address: String, size: Dp) {
    val box = Modifier.size(size).clip(CircleShape).background(Dim.Avatar)
    // the address of a wallet that was never unlocked is not known yet
    if (address.isBlank()) return Box(box, contentAlignment = Alignment.Center) {
        Icon(Ic.User, null, Modifier.size(size * 0.55f), tint = Dim.Mid)
    }
    Spacer(box.drawWithCache {
        val paths = jdenticon(jdenticonHash(address.lowercase()), this.size.width.toInt(), AVATAR).map { (rgb, shapes) ->
            Color(0xFF000000 or rgb.toLong()) to Path().apply { shapes.forEach(::add) }
        }
        onDrawBehind { paths.forEach { (c, p) -> drawPath(p, c) } }
    })
}

private fun Path.add(s: IconShape) {
    when (s) {
        is IconShape.Polygon -> {
            s.points.forEachIndexed { i, (x, y) ->
                if (i == 0) moveTo(x.toFloat(), y.toFloat()) else lineTo(x.toFloat(), y.toFloat())
            }
            close()
        }

        is IconShape.Circle -> addOval(
            Rect(Offset(s.x.toFloat(), s.y.toFloat()), Size(s.d.toFloat(), s.d.toFloat())),
            if (s.hole) Path.Direction.CounterClockwise else Path.Direction.Clockwise
        )
    }
}

internal fun jdenticonHash(value: String): String =
    Numeric.toHexStringNoPrefix(MessageDigest.getInstance("SHA-1").digest(value.toByteArray()))

/** The shapes of the icon for [hash] on a square of [iconSize] pixels, by colour (0xRRGGBB). */
internal fun jdenticon(hash: String, iconSize: Int, style: IconStyle = IconStyle()): Map<Int, List<IconShape>> {
    fun hex(i: Int) = hash[i].digitToInt(16)

    val padding = (0.5 + iconSize * style.padding).toInt()
    val size = iconSize - padding * 2
    val cell = size / 4
    val origin = (padding + size / 2.0 - cell * 2).toInt()

    val hue = hash.takeLast(7).toInt(16) / 0xfffffff.toDouble()
    val colors = listOf(
        correctedHsl(hue, 0.0, style.gray.start),
        correctedHsl(hue, 0.5, (style.color.start + style.color.endInclusive) / 2),
        correctedHsl(hue, 0.0, style.gray.endInclusive),
        correctedHsl(hue, 0.5, style.color.endInclusive),
        correctedHsl(hue, 0.5, style.color.start)
    )
    val picked = mutableListOf<Int>()
    for (i in 8..10) {
        val c = hex(i) % colors.size
        // no two darks and no two lights together
        val clash = listOf(setOf(0, 4), setOf(2, 3)).any { pair -> c in pair && picked.any { it in pair } }
        picked += if (clash) 1 else c
    }

    val out = linkedMapOf<Int, MutableList<IconShape>>()
    fun draw(color: Int, turn: Int, cells: List<Pair<Int, Int>>, shape: Pen.(Int) -> Unit) {
        val into = out.getOrPut(colors[picked[color]]) { mutableListOf() }
        cells.forEachIndexed { i, (cx, cy) ->
            Pen(into, (origin + cx * cell).toDouble(), (origin + cy * cell).toDouble(), cell, (turn + i) % 4).shape(i)
        }
    }
    draw(0, hex(3), listOf(1 to 0, 2 to 0, 2 to 3, 1 to 3, 0 to 1, 3 to 1, 3 to 2, 0 to 2)) { outer(hex(2) % 4) }
    draw(1, hex(5), listOf(0 to 0, 3 to 0, 3 to 3, 0 to 3)) { outer(hex(4) % 4) }
    draw(2, 0, listOf(1 to 1, 2 to 1, 2 to 2, 1 to 2)) { center(hex(1) % 14, it) }
    return out
}

/** Draws into one cell, turned [turn] quarters clockwise. */
private class Pen(val out: MutableList<IconShape>, val x0: Double, val y0: Double, val cell: Int, val turn: Int) {
    private fun at(x: Double, y: Double, d: Double = 0.0) = when (turn) {
        1 -> x0 + cell - y - d to y0 + x
        2 -> x0 + cell - x - d to y0 + cell - y - d
        3 -> x0 + y to y0 + cell - x - d
        else -> x0 + x to y0 + y
    }

    fun polygon(vararg xy: Double, hole: Boolean = false) {
        val p = xy.toList().chunked(2) { (x, y) -> at(x, y) }
        out += IconShape.Polygon(if (hole) p.reversed() else p)
    }

    fun circle(x: Double, y: Double, d: Double, hole: Boolean = false) {
        val (px, py) = at(x, y, d)
        out += IconShape.Circle(px, py, d, hole)
    }

    fun rect(x: Double, y: Double, w: Double, h: Double, hole: Boolean = false) =
        polygon(x, y, x + w, y, x + w, y + h, x, y + h, hole = hole)

    /** Half of a rectangle: without its corner [skip], counted clockwise from the top right. */
    fun triangle(x: Double, y: Double, w: Double, h: Double, skip: Int) {
        val p = listOf(x + w, y, x + w, y + h, x, y + h, x, y)
        polygon(*(p.take(skip * 2) + p.drop(skip * 2 + 2)).toDoubleArray())
    }

    fun rhombus(x: Double, y: Double, w: Double, h: Double, hole: Boolean = false) =
        polygon(x + w / 2, y, x + w, y + h / 2, x + w / 2, y + h, x, y + h / 2, hole = hole)

    fun outer(index: Int) {
        val c = cell.toDouble()
        when (index) {
            0 -> triangle(0.0, 0.0, c, c, 0)
            1 -> triangle(0.0, c / 2, c, c / 2, 0)
            2 -> rhombus(0.0, 0.0, c, c)
            else -> circle(c / 6, c / 6, c - 2 * (c / 6))
        }
    }

    fun center(index: Int, position: Int) {
        val c = cell.toDouble()
        fun whole(v: Double) = v.toInt().toDouble()
        when (index) {
            0 -> (c * 0.42).let { k -> polygon(0.0, 0.0, c, 0.0, c, c - k * 2, c - k, c, 0.0, c) }
            1 -> whole(c * 0.5).let { w -> triangle(c - w, 0.0, w, whole(c * 0.8), 2) }
            2 -> whole(c / 3).let { w -> rect(w, w, c - w, c - w) }
            3 -> {
                val o = if (cell < 6) 1.0 else if (cell < 8) 2.0 else whole(c * 0.25)
                val i = (c * 0.1).let { if (it > 1) whole(it) else if (it > 0.5) 1.0 else it }
                rect(o, o, c - i - o, c - i - o)
            }

            4 -> {
                val w = whole(c * 0.5)
                val at = c - w - whole(c * 0.15)
                circle(at, at, w)
            }

            5 -> {
                val i = c * 0.1
                val o = (i * 4).let { if (it > 3) whole(it) else it }
                rect(0.0, 0.0, c, c)
                polygon(o, o, c - i, o, o + (c - o - i) / 2, c - i, hole = true)
            }

            6 -> polygon(0.0, 0.0, c, 0.0, c, c * 0.7, c * 0.4, c * 0.4, c * 0.7, c, 0.0, c)
            7, 11 -> triangle(c / 2, c / 2, c / 2, c / 2, 3)
            8 -> {
                rect(0.0, 0.0, c, c / 2)
                rect(0.0, c / 2, c / 2, c / 2)
                triangle(c / 2, c / 2, c / 2, c / 2, 1)
            }

            9 -> {
                val o = if (cell < 4) 1.0 else if (cell < 6) 2.0 else whole(c * 0.35)
                val i = (c * 0.14).let { if (cell < 8) it else whole(it) }
                rect(0.0, 0.0, c, c)
                rect(o, o, c - o - i, c - o - i, hole = true)
            }

            10 -> {
                val i = c * 0.12
                val o = i * 3
                rect(0.0, 0.0, c, c)
                circle(o, o, c - i - o, hole = true)
            }

            12 -> {
                rect(0.0, 0.0, c, c)
                rhombus(c * 0.25, c * 0.25, c - c * 0.25, c - c * 0.25, hole = true)
            }

            else -> if (position == 0) circle(c * 0.4, c * 0.4, c * 1.2)
        }
    }
}

/** HSL to 0xRRGGBB, with the lightness corrected for hues that look darker than others. */
private fun correctedHsl(hue: Double, saturation: Double, lightness: Double): Int {
    val mid = doubleArrayOf(0.55, 0.5, 0.5, 0.46, 0.6, 0.55, 0.55)[(hue * 6 + 0.5).toInt()]
    val l = if (lightness < 0.5) lightness * mid * 2 else mid + (lightness - 0.5) * (1 - mid) * 2
    val m2 = if (l <= 0.5) l * (saturation + 1) else l + saturation - l * saturation
    val m1 = l * 2 - m2
    fun channel(turn: Double): Int {
        val h = if (turn < 0) turn + 6 else if (turn > 6) turn - 6 else turn
        return (255 * when {
            h < 1 -> m1 + (m2 - m1) * h
            h < 3 -> m2
            h < 4 -> m1 + (m2 - m1) * (4 - h)
            else -> m1
        }).toInt()
    }
    return (channel(hue * 6 + 2) shl 16) or (channel(hue * 6) shl 8) or channel(hue * 6 - 2)
}

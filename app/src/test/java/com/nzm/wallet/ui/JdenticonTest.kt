package com.nzm.wallet.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Expected output comes from jdenticon.toSvg of the official library, version 3.3.0. */
class JdenticonTest {
    /** Same number format and path syntax as the official SVG renderer. */
    private fun svg(hash: String, size: Int, style: IconStyle = IconStyle()): String {
        fun n(v: Double): String = ((v * 10 + 0.5).toInt() / 10.0).toString().removeSuffix(".0")
        return jdenticon(hash, size, style).entries.joinToString("") { (rgb, shapes) ->
            val d = shapes.joinToString("") { s ->
                when (s) {
                    is IconShape.Polygon -> s.points.withIndex().joinToString("", postfix = "Z") { (i, p) ->
                        (if (i == 0) "M" else "L") + n(p.first) + " " + n(p.second)
                    }

                    is IconShape.Circle -> {
                        val arc = "a${n(s.d / 2)},${n(s.d / 2)} 0 1,${if (s.hole) 0 else 1} "
                        "M${n(s.x)} ${n(s.y + s.d / 2)}$arc${n(s.d)},0$arc-${n(s.d)},0"
                    }
                }
            }
            "<path fill=\"#%06x\" d=\"%s\"/>".format(rgb, d)
        }
    }

    // test/e2e/node/expected/50.svg in the Jdenticon repo
    @Test
    fun matchesTheOfficialFixture() = assertEquals(
        """<path fill="#e3e3e3" d="M15 5L25 5L25 15ZM35 5L35 15L25 15ZM35 45L25 45L25 35ZM15 45L15 35L25 35ZM5 15L15 15L15 25ZM45 15L45 25L35 25ZM45 35L35 35L35 25ZM5 35L5 25L15 25Z"/><path fill="#464646" d="M15 10L10 15L5 10L10 5ZM40 15L35 10L40 5L45 10ZM35 40L40 35L45 40L40 45ZM10 35L15 40L10 45L5 40Z"/><path fill="#59c7bf" d="M25 15L25 23L20 15ZM35 25L27 25L35 20ZM25 35L25 27L30 35ZM15 25L23 25L15 30Z"/>""",
        svg(jdenticonHash("50"), 50)
    )

    // every centre shape with every side, corner, turn and colour, at a small, a medium and a large size
    @Test
    fun matchesTheOfficialLibraryForEveryShape() {
        val all = StringBuilder()
        for (size in listOf(20, 42, 121)) for (i in 0 until 240) all.append(svg(jdenticonHash("wallto $i"), size))
        assertEquals("663ff0c5ea47414d62e85715adb9bb326321dcd8", jdenticonHash(all.toString()))
    }
}

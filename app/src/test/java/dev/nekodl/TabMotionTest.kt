package dev.nekodl

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.roundToInt

class TabMotionTest {
    @Test fun selectedPillMatchesItsTarget() {
        for (i in 0..2) {
            val frame = TabMotion(284f, 144f, if (i == 0) 1f else 0f, if (i == 2) 1f else 0f)
            assertEquals(frame.edge(i), frame.left, .001f)
            assertEquals(frame.edge(i + 1), frame.right, .001f)
            val x = frame.iconCenter(i, 88f)
            assertEquals(frame.left + 28f, x, .001f)
            assertEquals(1f, frame.reveal(i, x + 100f, 5f), .001f)
        }
    }

    @Test fun springReversalsKeepTouchTargetsAndLabelsInsideTheBar() {
        for ((width, expanded) in listOf(240f to 144f, 284f to 145f, 347f to 228f)) {
            for (a in -4..54) for (b in -4..54) {
                val frame = TabMotion(width, expanded, a / 50f, b / 50f)
                assertEquals(0f, frame.edge(0), 0f)
                assertEquals(width, frame.edge(3), 0f)
                assertTrue(frame.left >= 0 && frame.right <= width)
                var visible = 0
                for (i in 0..2) {
                    val start = frame.edge(i)
                    val end = frame.edge(i + 1)
                    assertTrue(end.roundToInt() - start.roundToInt() >= 48)
                    val icon = frame.iconCenter(i, expanded - 46f)
                    assertTrue(icon in (start + 12f)..(end - 12f))
                    val textEnd = icon + 20f + expanded - 54f
                    if (frame.reveal(i, textEnd, 5f) > 0f) {
                        visible++
                        assertTrue(textEnd <= frame.right - 5f)
                    }
                }
                assertTrue(visible <= 1)
            }
        }
    }
}

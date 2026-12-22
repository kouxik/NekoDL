package dev.nekodl

import org.junit.Assert.assertEquals
import org.junit.Test

class SwipeTest {
    private fun step(distance: Int, speed: Int = 0) =
        swipeStep(distance.toFloat(), speed.toFloat(), 60f, 650f)

    @Test fun deliberateSwipesMoveOnlyOneScreen() {
        assertEquals(1, step(-60))
        assertEquals(-1, step(450))
    }

    @Test fun shortFlickRequiresDirectionalIntent() {
        assertEquals(0, step(8, 900))
        assertEquals(0, step(20, -900))
        assertEquals(0, step(20))
        assertEquals(1, step(-20, -750))
    }
}

package dev.nekodl

import kotlin.math.abs

/** Distance and velocity are already normalized for reading direction. */
fun swipeStep(distance: Float, velocity: Float, threshold: Float, fling: Float): Int {
    val intent = when {
        abs(distance) >= threshold -> distance
        abs(distance) >= threshold / 5 && abs(velocity) >= fling && velocity * distance > 0 -> velocity
        else -> return 0
    }
    return if (intent < 0f) 1 else -1
}

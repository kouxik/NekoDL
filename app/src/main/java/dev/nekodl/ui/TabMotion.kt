package dev.nekodl

/**
 * All distances are measured from the logical start of the bar. Only the selected
 * item needs extra width. Its share transfers to the next item during a switch.
 */
internal class TabMotion(private val width: Float, expanded: Float, home: Float, settings: Float) {
    // Project spring overshoot back into the available space, including on reversal.
    private val sum = (home.coerceAtLeast(0f) + settings.coerceAtLeast(0f)).coerceAtLeast(1f)
    private val first = home.coerceAtLeast(0f) / sum
    private val last = settings.coerceAtLeast(0f) / sum
    private val middle = (1f - first - last).coerceAtLeast(0f)
    private val small = (width - expanded) / 2f
    private val extra = expanded - small

    fun edge(index: Int): Float = when (index) {
        0 -> 0f
        1 -> small + extra * first
        // Guard against opposite rounding at a half pixel during a direct jump.
        2 -> maxOf(edge(1) + small, 2f * small + extra * (1f - last))
        else -> width
    }

    fun weight(index: Int): Float = when (index) {
        0 -> first
        1 -> middle
        else -> last
    }

    // The highlight lengthens slightly between stops and settles with the label.
    private val start = small * (middle + 2f * last)
    private val stretch = small * .24f * (1f - first * first - middle * middle - last * last)
    val left = (start - stretch).coerceAtLeast(0f)
    val right = (start + expanded + stretch).coerceAtMost(width)

    // Make room before revealing a label. Keep the entire word inside the pill
    // on an end-to-end jump, including at large font sizes.
    fun iconCenter(index: Int, span: Float): Float {
        val t = weight(index)
        return (edge(index) + edge(index + 1) - span * t) / 2f
    }

    fun reveal(index: Int, textEnd: Float, padding: Float): Float {
        val t = ((weight(index) - .5f) * 2f).coerceIn(0f, 1f)
        val room = ((minOf(right, edge(index + 1)) - textEnd - padding) / padding).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t) * room
    }
}

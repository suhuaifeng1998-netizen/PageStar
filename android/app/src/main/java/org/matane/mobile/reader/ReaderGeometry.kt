package org.matane.mobile.reader

import java.util.NavigableSet
import kotlin.math.max

/** Pair from the first page after the previous landscape image, independently of RTL. */
internal fun spreadFor(index: Int, size: Int, wide: NavigableSet<Int>?): IntRange {
    val previous = wide?.floor(index) ?: -1
    if (previous == index) return index..index
    val start = index - (index - previous - 1) % 2
    return if (start + 1 >= size || wide?.contains(start + 1) == true) start..start else start..start + 1
}

/** A null direction opens the toolbar. Each edge has its own equal share of the viewport. */
internal fun tapDirection(x: Float, edgePercent: Int, rtl: Boolean, enabled: Boolean): Boolean? {
    val edge = edgePercent.coerceIn(10, 40) / 100f
    if (!enabled || x in edge..(1f - edge)) return null
    return (x > .5f) != rtl
}

/** A point on the strip, independent of the device width and the decoded resolution. */
internal data class StripPoint(val page: Int, val fraction: Float = 0f)

/**
 * Track a local page and distance instead of a global pixel offset. This preserves precision on
 * very long strips, and inserting a previous chapter or resolving an earlier size cannot move text.
 */
internal class StripGeometry(private val height: (Int) -> Float) {
    var last: Int = 0

    fun move(from: StripPoint, dy: Float): StripPoint {
        var i = from.page.coerceIn(0, last)
        var pixels = from.fraction * height(i) + dy
        while (pixels < 0 && i > 0) pixels += height(--i)
        while (i < last && pixels >= height(i)) pixels -= height(i++)
        return StripPoint(i, (pixels / height(i)).coerceIn(0f, 1f))
    }

    fun clamp(top: StripPoint, screen: Float, hasMore: Boolean = false): StripPoint {
        // The next chapter can be shorter than one screen. Let its first page reach the
        // top to advance the chapter window and trigger the following chapter request.
        if (hasMore) {
            return if (top.page == last && top.fraction >= 1f) StripPoint(last) else top
        }
        val end = move(top, screen)
        return if (end.page == last && end.fraction >= 1f) move(end, -screen) else top
    }
}

/** Returns the offset from the screen centre after scaling about the pinch focus. */
internal fun scaledPan(
    pan: Float,
    focusFromCenter: Float,
    factor: Float,
    contentSize: Float,
    viewportSize: Float,
): Float {
    val limit = max(0f, (contentSize - viewportSize) / 2)
    return (focusFromCenter + (pan - focusFromCenter) * factor).coerceIn(-limit, limit)
}

internal fun decodeSample(displayScale: Float): Int {
    var sample = 1
    while (sample < 1.shl(16) && displayScale * sample <= 0.5f) sample *= 2
    return sample
}

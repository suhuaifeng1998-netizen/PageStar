package org.matane.mobile.ui

/** All distances are dp, measured from the safe content area's top-left corner. */
internal data class Hinge(val vertical: Boolean, val start: Float, val end: Float)

internal data class PaneLayout(
    val rail: Boolean,
    val verticalStack: Boolean = false,
    val primaryExtent: Float = 0f,
    val gap: Float = 0f,
) {
    val split get() = primaryExtent > 0f
}

internal const val RailWidth = 80

internal fun paneLayout(width: Float, height: Float, hinge: Hinge? = null): PaneLayout {
    if (hinge != null && hinge.start <= hinge.end) {
        val gutter = (hinge.end - hinge.start).coerceAtLeast(1f)
        if (hinge.vertical && hinge.start >= 270 && width - hinge.end >= 270) {
            val rail = hinge.start >= RailWidth + 280
            return PaneLayout(rail, false, hinge.start - if (rail) RailWidth else 0, gutter)
        }
        if (!hinge.vertical && hinge.start >= 220 && height - hinge.end >= 260) {
            return PaneLayout(false, true, hinge.start, gutter)
        }
    }
    val rail = width >= 600 || (width >= 480 && width > 1.4f * height)
    val available = width - if (rail) RailWidth else 0
    // A tall inner display can fit two independently scrollable panes even below 840dp.
    if (available < 640 || height < 420) return PaneLayout(rail)
    val secondary = (available * 0.44f).coerceIn(320f, 520f)
    return PaneLayout(rail, false, available - secondary - 1, 1f)
}

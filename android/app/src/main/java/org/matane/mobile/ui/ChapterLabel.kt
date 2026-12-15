package org.matane.mobile.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val breakSpace = Regex("[\\s\\p{Z}\\u200B]+")
private val latest = Regex("(?:[\\s\\p{Z}]+)(?:最新|NEW)$",RegexOption.IGNORE_CASE)
private val repeated = Regex("""^(第\s*(\d+(?:\.\d+)?)\s*[章集话話回卷])\s+\2\s+""")

internal fun chapterLabel(raw:String):String {
    val flat=breakSpace.replace(raw," ").trim()
    return repeated.replaceFirst(latest.replace(flat,""),"$1 ")
}

@Composable
internal fun chapterBackground(index:Int,active:Boolean):Color {
    val colors=MaterialTheme.colorScheme
    return when {
        active -> colors.secondaryContainer
        index%2==0 -> colors.surfaceContainer
        else -> colors.surface
    }
}

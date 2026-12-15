package org.matane.mobile.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import java.io.ByteArrayOutputStream
import okhttp3.HttpUrl.Companion.toHttpUrl

internal fun jmRows(id: Int, filename: String, previous: Boolean = false): Int {
    if (id < 220980) return 1
    if (id < 268850) return 10
    val last = (id.toString() + filename).toByteArray().hash("MD5").last().code
    val modulus = if ((id >= 421926) != previous) 8 else 10
    return 2 * (1 + last % modulus)
}

/** Reassemble public JM page strips in display order. Animated GIFs and covers are unsliced. */
internal fun restoreRows(url: String, bytes: ByteArray): ByteArray {
    val segments = url.toHttpUrl().pathSegments
    val id = segments.getOrNull(segments.lastIndex - 1)?.toIntOrNull() ?: return bytes
    if (id < 220980 || !segments.contains("photos") || "_3x4." in segments.last() ||
        bytes.take(3) == listOf<Byte>(71,73,70)) return bytes
    val filename = segments.last().substringBefore('.')
    return rearrange(bytes, jmRows(id,filename))
}

// 1.3/1.4 stored the wrong permutation as lossless PNG. Undo that exact transform
// before applying the corrected one. No network is needed for old offline chapters.
internal fun repairOldRows(chapter: String, index: Int, bytes: ByteArray): ByteArray {
    val id = chapter.substringBefore('?').trimEnd('/').substringAfterLast('/').toIntOrNull() ?: return bytes
    if (id < 268850 || bytes.size < 8 || bytes[0] != 0x89.toByte() || bytes[1] != 80.toByte()) return bytes
    val filename = (index + 1).toString().padStart(5, '0')
    val old = jmRows(id, filename, true)
    val rows = jmRows(id, filename)
    return if (rows == old) bytes else rearrange(bytes, rows, old)
}

private fun copyRows(source: Bitmap, target: Bitmap, rows: Int, undo: Boolean) {
    val w = source.width
    val h = source.height
    val canvas = Canvas(target)
    var top = 0
    repeat(rows) { i ->
        val next = top + h / rows + if (i == 0) h % rows else 0
        val raw = Rect(0,h-next,w,h-top)
        val page = Rect(0,top,w,next)
        if (undo) canvas.drawBitmap(source,page,raw,null) else canvas.drawBitmap(source,raw,page,null)
        top = next
    }
}

private fun rearrange(bytes: ByteArray, rows: Int, undo: Int? = null): ByteArray {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
    require(bounds.outWidth.toLong() * bounds.outHeight in 1L..12000000L && bounds.outHeight >= rows)
    val original = checkNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size,
        BitmapFactory.Options().apply { inMutable = undo != null }))
    try {
        val w = original.width
        val h = original.height
        val output = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        try {
            if (undo != null) {
                copyRows(original, output, undo, true)
                original.eraseColor(0)
                copyRows(output, original, rows, false)
            } else copyRows(original, output, rows, false)
            val page = if (undo == null) output else original
            return ByteArrayOutputStream().also { check(page.compress(Bitmap.CompressFormat.PNG,100,it)) }.toByteArray()
        } finally {
            output.recycle()
        }
    } finally {
        original.recycle()
    }
}

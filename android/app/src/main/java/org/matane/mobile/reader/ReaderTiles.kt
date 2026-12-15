package org.matane.mobile.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.LruCache
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.util.TreeSet
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.matane.mobile.Chapter
import org.matane.mobile.Page
import org.matane.mobile.ReaderActions
import org.matane.mobile.previewOptions

internal data class Leaf(val chapter: Chapter, val index: Int, val image: Page)

internal enum class TileState { LOADING, PREVIEW, VISIBLE, BROKEN }

/**
 * One request per page at a time. Bounds and file reads run off the UI thread. A decoder lives
 * for a single batch, so a long reading session cannot retain file descriptors across chapters.
 */
internal class ReaderTiles(
    private val scope: CoroutineScope,
    private val actions: ReaderActions,
    private val loadChapter: (Chapter) -> Unit,
    private val redraw: () -> Unit,
) {
    private data class Source(val file: File, val width: Int, val height: Int)
    private data class Tile(val leaf: Leaf, val sample: Int, val x: Int, val y: Int)

    private val budget = (Runtime.getRuntime().maxMemory() / 6).coerceIn(12L shl 20, 72L shl 20)
    private val previewBudget=(budget/4).coerceAtMost(10L shl 20).toInt()
    private val previews=object:LruCache<Leaf,Bitmap>(previewBudget) {
        override fun sizeOf(key:Leaf,value:Bitmap)=value.allocationByteCount
    }
    private val cache = object : LruCache<Tile, Bitmap>(budget.toInt()-previewBudget) {
        override fun sizeOf(key: Tile, value: Bitmap) = value.allocationByteCount
    }
    private val jobs = mutableMapOf<Leaf, Job>()
    private val sources = mutableMapOf<Leaf, Source>()
    private val wide = mutableMapOf<Chapter, TreeSet<Int>>()
    private val failed = mutableSetOf<Leaf>()
    private val requested = linkedSetOf<Leaf>()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val parallelism=actions.warmSlots.coerceIn(1,2)
    private val workers = Semaphore(parallelism+1)
    var onBounds: ((Leaf,Int,Int)->Unit)?=null
    fun preview(leaf:Leaf):Bitmap? = previews.get(leaf)
    fun paintPreview(canvas:Canvas, bitmap:Bitmap, box:RectF) {
        canvas.drawBitmap(bitmap,null,box,paint)
    }
    fun prepare(leaf:Leaf):Boolean {
        requested.add(leaf)
        if(leaf in failed) return true
        if(previews.get(leaf)!=null || cache.get(Tile(leaf,0,0,0))!=null) return true
        if(leaf !in jobs) fetch(leaf)
        return false
    }
    private var pageWidth=0
    fun setWidth(value:Int) {
        if(pageWidth==value) return
        pageWidth=value
        for (leaf in jobs.keys.toList()) cancel(leaf)
        cache.evictAll()
        failed.clear()
    }
    private var ahead = ReaderPrefetch()
    private val warming = mutableSetOf<Leaf>()
    private val skipped = mutableSetOf<Leaf>()
    var allowWarming = true
        private set

    fun prefetchEnabled(enabled: Boolean) {
        if (enabled == allowWarming) return
        allowWarming = enabled
        if (enabled) {
            // A missing page may have become reachable while the reader was in the background.
            failed.clear()
            skipped.clear()
        } else warming.filterNot { it in requested }.forEach(::cancel)
    }

    fun setDisplayFilter(filter: ColorFilter?) {
        paint.colorFilter = filter
    }

    fun ratio(leaf: Leaf) = sources[leaf]?.let { it.height.toFloat() / it.width } ?: 1.45f
    fun waitingForBounds(leaf: Leaf) = leaf !in sources && leaf !in failed

    fun spread(leaf: Leaf, size: Int, smart: Boolean) =
        spreadFor(leaf.index, size, if (smart) wide[leaf.chapter] else null)

    private fun rememberSource(leaf: Leaf, source: Source) {
        sources[leaf] = source
        if (source.width > source.height) wide.getOrPut(leaf.chapter) { TreeSet() }.add(leaf.index)
        else wide[leaf.chapter]?.remove(leaf.index)
        onBounds?.invoke(leaf,source.width,source.height)
    }

    fun startFrame() = requested.clear()

    fun finishFrame(window: ReaderPrefetch) {
        if (window !== ahead) {
            ahead = window
            skipped.retainAll(window.pages)
        }
        // Keep failures stable during redraws, but retry once when the user returns to a page.
        for (leaf in failed) if (leaf !in requested && leaf in ahead.pages) skipped.add(leaf)
        failed.retainAll(requested)
        for (leaf in jobs.keys.toList()) {
            if (leaf !in requested && (leaf !in warming || leaf !in ahead.pages)) cancel(leaf)
        }
        warmNext()
    }

    // Start only when the viewport has no work left. Keep a worker free for a turn,
    // and share an in-flight file request when its page becomes visible.
    private fun warmNext() {
        if (!allowWarming || requested.isEmpty() || jobs.keys.any { it in requested }) return
        for (leaf in ahead.pages) {
            if (warming.size >= parallelism) return
            if (leaf in sources || leaf in failed || leaf in skipped || leaf in jobs) continue
            warming.add(leaf)
            fetch(leaf)
        }
        if (warming.isEmpty()) ahead.missingChapter?.let(loadChapter)
    }

    private fun cancel(leaf: Leaf) {
        warming.remove(leaf)
        jobs.remove(leaf)?.cancel()
    }

    fun jump(chapter: Chapter, index: Int) {
        requested.clear()
        for (leaf in jobs.keys.toList()) {
            if (leaf.chapter == chapter && leaf.index == index) requested.add(leaf)
            else cancel(leaf)
        }
        ahead = ReaderPrefetch()
        failed.clear()
        skipped.clear()
    }

    fun retain(chapters: Set<Chapter>) {
        sources.keys.removeAll { it.chapter !in chapters }
        wide.keys.retainAll(chapters)
        failed.removeAll { it.chapter !in chapters }
    }

    fun clear() {
        for (leaf in jobs.keys.toList()) cancel(leaf)
        requested.clear()
        sources.clear()
        wide.clear()
        failed.clear()
        skipped.clear()
        ahead = ReaderPrefetch()
        cache.evictAll()
        previews.evictAll()
    }

    fun retry(leaf: Leaf) {
        cancel(leaf)
        sources.remove(leaf)
        failed.remove(leaf)
        skipped.remove(leaf)
        discardTiles(leaf)
        previews.remove(leaf)
        redraw()
    }

    private fun discardTiles(leaf: Leaf) {
        for (key in cache.snapshot().keys) if (key.leaf == leaf) cache.remove(key)
    }

    private fun request(leaf: Leaf, work: suspend () -> Unit) {
        if (leaf in jobs || leaf in failed) return
        jobs[leaf] = scope.launch(Dispatchers.Main) {
            try {
                workers.withPermit { work() }
            } catch (_: Exception) {
                ensureActive()
                // A speculative miss gets another chance when the user reaches that page.
                if (leaf in warming && leaf !in requested) skipped.add(leaf) else failed.add(leaf)
            } catch (_: OutOfMemoryError) {
                ensureActive()
                if (leaf in warming) skipped.addAll(ahead.pages)
                else {
                    cache.evictAll()
                    failed.add(leaf)
                }
            } finally {
                if (jobs[leaf] == coroutineContext[Job]) {
                    jobs.remove(leaf)
                    warming.remove(leaf)
                    if (leaf in requested) redraw() else warmNext()
                }
            }
        }
    }

    private fun fetch(leaf: Leaf) = request(leaf) {
        val source=readSource(leaf)
        val preview=withContext(Dispatchers.IO) {
            // Fit the lookahead and a few recent pages inside a separate byte budget.
            var sample=1
            while ((source.width.toLong()/sample)*(source.height/sample)*4 > previewBudget/28L ||
                max(source.width,source.height)/sample>2048) sample*=2
            checkNotNull(BitmapFactory.decodeFile(source.file.path,BitmapFactory.Options().apply{inSampleSize=sample})) {
                "图片预览无法解码"
            }
        }
        previews.put(leaf,preview)
        rememberSource(leaf,source)
    }

    private suspend fun readSource(leaf: Leaf) = withContext(Dispatchers.IO) {
        val file = actions.pageFile(leaf.chapter, leaf.index, leaf.image)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        file.inputStream().use { BitmapFactory.decodeFileDescriptor(it.fd, null, bounds) }
        check(bounds.outWidth > 0 && bounds.outHeight > 0)
        Source(file, bounds.outWidth, bounds.outHeight)
    }

    fun draw(canvas: Canvas, leaf: Leaf, box: RectF): TileState {
        requested.add(leaf)
        if (leaf in failed) return TileState.BROKEN
        val source = sources[leaf] ?: run {
            fetch(leaf)
            return TileState.LOADING
        }
        cache.get(Tile(leaf, 0, 0, 0))?.let { fallback ->
            canvas.drawBitmap(fallback, null, box, paint)
            return TileState.VISIBLE
        }
        val scale = box.width() / source.width
        // Keep room for partial edge tiles, otherwise the LRU can evict the start of the
        // same viewport while the end is being decoded on high-resolution devices.
        val minimumScale = sqrt(8f * canvas.width * canvas.height / budget)
        var sample = decodeSample(scale)
        if (pageWidth > 0 && source.width > pageWidth)
            sample = max(sample,Integer.highestOneBit(source.width / pageWidth))
        while (sample < 1.shl(16) && sample * scale < minimumScale) sample *= 2
        val step = TILE_SIZE * sample
        val size = step * scale
        val missing = ArrayList<Tile>()
        var visible = false
        val preview = previews.get(leaf)
        val left = max(0, (-box.left / size).toInt())
        val right = min(ceil(source.width.toDouble() / step).toInt(), ceil((canvas.width - box.left) / size).toInt())
        val top = max(0, (-box.top / size).toInt())
        val bottom = min(ceil(source.height.toDouble() / step).toInt(), ceil((canvas.height - box.top) / size).toInt())
        // Draw the preview behind missing tiles, including newly exposed regions
        // of a very tall page. Never show a black rectangle during a decode.
        if (preview!=null && (top until bottom).any { y -> (left until right).any { x ->
            cache.get(Tile(leaf,sample,x*step,y*step))==null
        }}) paintPreview(canvas,preview,box)
        for (y in top until bottom) for (x in left until right) {
            val tile = Tile(leaf, sample, x * step, y * step)
            val bitmap = cache.get(tile)
            if (bitmap == null) {
                missing.add(tile)
            } else {
                val region = tile.bounds(source)
                // Snap adjacent edges to the same pixel to avoid hairlines at fractional zoom.
                val destination = Rect(
                    (box.left + region.left * scale).roundToInt(),
                    (box.top + region.top * scale).roundToInt(),
                    (box.left + region.right * scale).roundToInt(),
                    (box.top + region.bottom * scale).roundToInt(),
                )
                canvas.drawBitmap(bitmap, null, destination, paint)
                visible = true
            }
        }
        if (missing.isNotEmpty()) request(leaf) { decode(source, missing) }
        return when {
            visible -> TileState.VISIBLE
            preview!=null -> TileState.PREVIEW
            else -> TileState.LOADING
        }
    }

    private fun Tile.bounds(source: Source): Rect {
        val edge = sample * TILE_SIZE
        return Rect(x, y, min(x + edge, source.width), min(y + edge, source.height))
    }

    private suspend fun decode(source: Source, tiles: List<Tile>) {
        val leaf = tiles.first().leaf
        // Hold one descriptor for the batch, even if cache cleanup unlinks the path mid-read.
        val decoded = withContext(Dispatchers.IO) {
            val file = try {
                source.file.inputStream()
            } catch (_: FileNotFoundException) {
                return@withContext false
            }
            file.use { decodeTiles(it, source, tiles, pageWidth) }
            true
        }
        if (!decoded) {
            // A replacement can be an offline copy with different dimensions. Rebuild the
            // layout before computing regions, instead of decoding with the old page size.
            val replacement = readSource(leaf)
            discardTiles(leaf)
            previews.remove(leaf)
            rememberSource(leaf, replacement)
        }
    }

    @Suppress("DEPRECATION")
    private fun CoroutineScope.decodeTiles(file: FileInputStream, source: Source, tiles: List<Tile>, widthLimit:Int) {
        val leaf = tiles.first().leaf
        val scaledHeight=source.height.toLong()*widthLimit/source.width
        // Decode one display-sized image for regular pages. Extra-tall strips stay region based.
        if (widthLimit in 1 until source.width && scaledHeight in 1..4096 &&
            scaledHeight*widthLimit*4 <= budget/3) {
            val frame=BitmapFactory.decodeFileDescriptor(file.fd,null,previewOptions(source.width,widthLimit))
            if (frame!=null) {
                ensureActive()
                cache.put(Tile(leaf,0,0,0),frame)
                return
            }
            file.channel.position(0)
        }
        val decoder = try {
            BitmapRegionDecoder.newInstance(file.fd, false)
        } catch (_: java.io.IOException) {
            null
        }
        if (decoder == null) {
            // Some formats expose a first frame through BitmapFactory only. Bound the bitmap
            // before decoding it, including on devices with a small canvas texture limit.
            var factor = 1
            while (max(source.width, source.height) / factor > 4096 ||
                (source.width / factor).toLong() * (source.height / factor) * 4 > budget / 4) factor *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = factor }
            file.channel.position(0)
            val frame = checkNotNull(BitmapFactory.decodeFileDescriptor(file.fd, null, options))
            ensureActive()
            cache.put(Tile(leaf, 0, 0, 0), frame)
            return
        }
        try {
            for (tile in tiles) {
                ensureActive()
                val options = BitmapFactory.Options().apply { inSampleSize = tile.sample }
                val bitmap = checkNotNull(decoder.decodeRegion(tile.bounds(source), options))
                ensureActive()
                cache.put(tile, bitmap)
            }
        } finally {
            decoder.recycle()
        }
    }

    private companion object {
        const val TILE_SIZE = 512
    }
}

package org.matane.mobile.reader

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.animation.ValueAnimator
import android.view.animation.DecelerateInterpolator
import android.widget.OverScroller
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.matane.mobile.Chapter
import org.matane.mobile.Position
import org.matane.mobile.ReaderActions
import org.matane.mobile.ReaderPrefs
import org.matane.mobile.PageFit
import org.matane.mobile.ReaderSession
import org.matane.mobile.ReadingMode

internal data class ReaderStatus(
    val chapter: Chapter,
    val page: Int,
    val count: Int = 0,
    val failed: Boolean = false,
)

/** A single viewport owns all gestures, including a pinch that straddles two pages. */
internal class ReaderView(
    context: Context,
    private val scope: CoroutineScope,
    private val session: ReaderSession,
    private val actions: ReaderActions,
    private val status: (ReaderStatus) -> Unit,
    private val progress: (Position) -> Unit,
    private val toggle: () -> Unit,
    private val longPress: (Position, Leaf) -> Unit,
    private val hideToolbar: () -> Unit = {},
    private val imageFailure: (Boolean) -> Unit = {},
) : View(context) {
    private val chapters = session.chapters.asReversed()
    private val loaded = mutableMapOf<Chapter, List<Leaf>>()
    private val loading = mutableMapOf<Chapter, Job>()
    private val errors = mutableSetOf<Chapter>()
    private val tiles = ReaderTiles(scope, actions, ::load) { postInvalidateOnAnimation() }
    private var ahead = ReaderPrefetch()
    private var aheadAnchor: Leaf? = null
    private var aheadCount = session.prefetchPages.coerceIn(0, ReaderPrefetch.COUNT)
    private var brokenImage = false
    private val scroller = OverScroller(context)
    private val density = resources.displayMetrics.density
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 14 * density
        textAlign = Paint.Align.CENTER
        color = 0xFFB8BAC3.toInt()
    }
    private var items = emptyList<Leaf>()
    private var point = StripPoint(0)
    private var target = session.start
    private var lastStatus: ReaderStatus? = null
    private var lastSaved: Position? = null
    private val saveLater = Runnable { save() }
    private val hits = mutableListOf<Pair<RectF, Leaf>>()
    private var prefs = session.prefs
    private val layout = AutoLayout(session.book,session.start.offset>0f)
    internal val activeMode get() = layout.effective(prefs.mode)
    private val strip get() = activeMode==ReadingMode.WEBTOON
    private var zoom = 1f
    private var panX = 0f
    private var panY = 0f
    private var baseHeight = 0f
    private var baseWidth = 0f
    private var alignTop = true
    private val allowSwipe get() = zoom <= 1f && (strip || baseWidth <= width + 1f)
    private var lastScroll = 0
    private var pinched = false
    private val geometry = StripGeometry { max(1f, width * zoom * tiles.ratio(items[it])) }

    init {
        tiles.onBounds = { leaf,w,h ->
            val before=strip
            layout.observe(leaf.chapter.url,leaf.index,w,h)
            if (!before && strip) {
                stop()
                resetZoom()
                aheadAnchor=null
                if(items.isNotEmpty()) arrange()
                invalidate()
            }
        }
        isFocusableInTouchMode = true
        isClickable = true
        tiles.setDisplayFilter(prefs.displayFilter())
        tiles.setWidth(prefs.pageWidth)
        contentDescription = "漫画阅读区，轻点中间打开工具栏"
    }

    fun appearance(paper: Int, text: Int) {
        setBackgroundColor(paper)
        label.color = text
        invalidate()
    }

    fun open(position: Position) {
        stop()
        save()
        val chapter = chapters.find { it.url == position.chapterUrl } ?: chapters.first()
        target = position.copy(chapterUrl = chapter.url)
        tiles.jump(chapter, target.page)
        aheadAnchor = null
        if (chapter !in loaded) ahead = ReaderPrefetch()
        resetZoom()
        items = emptyList()
        errors.remove(chapter)
        trim(chapter)
        if (chapter in loaded) {
            arrange()
        } else {
            report(ReaderStatus(chapter, 0))
            load(chapter)
        }
    }

    fun preferences(value: ReaderPrefs) {
        if (value == prefs) return
        stop()
        val modeChanged = prefs.mode != value.mode
        if (value.fit != prefs.fit || value.rtl != prefs.rtl || value.smartSpread != prefs.smartSpread) resetZoom()
        prefs = value
        tiles.setWidth(value.pageWidth)
        tiles.setDisplayFilter(value.displayFilter())
        if (!modeChanged) {
            invalidate()
            return
        }
        resetZoom()
        if (items.isNotEmpty()) {
            point = point.copy(fraction = 0f)
            updatePosition()
            if (strip) arrange()
        }
    }

    private fun trim(chapter: Chapter) {
        val i = chapters.indexOf(chapter)
        val keep = chapters.subList(max(0, i - 1), min(i + 2, chapters.size)).toMutableSet()
        ahead.pages.mapTo(keep) { it.chapter }
        ahead.missingChapter?.let(keep::add)
        loaded.keys.retainAll(keep)
        errors.retainAll(keep)
        for (c in loading.keys.toList()) if (c !in keep) loading.remove(c)?.cancel()
        tiles.retain(keep)
    }

    private fun preloadAfter(last: Leaf) {
        if (last == aheadAnchor) return
        aheadAnchor = last
        ahead = ReaderPrefetch.after(last, chapters, loaded, aheadCount)
        trim(items[point.page].chapter)
    }

    private fun load(chapter: Chapter) {
        if (chapter in loaded || chapter in loading || chapter in errors) return
        loading[chapter] = scope.launch(Dispatchers.Main) {
            try {
                loaded[chapter] = withContext(Dispatchers.IO) {
                    actions.pages(chapter).also { check(it.isNotEmpty()) }
                        .mapIndexed { i, page -> Leaf(chapter, i, page) }
                }
                aheadAnchor = null
                // Future short chapters extend the cache without moving the current page.
                if (chapter.url == target.chapterUrl || chapter == neighbour(true) || chapter == neighbour(false)) {
                    arrange()
                } else invalidate()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                errors.add(chapter)
                if (chapter.url == target.chapterUrl) report(ReaderStatus(chapter, 0, failed = true))
                invalidate()
            } finally {
                if (loading[chapter] == coroutineContext[Job]) loading.remove(chapter)
            }
        }
    }

    /** Rebuild at most three chapters around the same logical page. */
    private fun arrange() {
        val chapter = loaded.keys.find { it.url == target.chapterUrl } ?: return
        trim(chapter)
        val i = chapters.indexOf(chapter)
        val before = loaded[chapters.getOrNull(i - 1)].orEmpty()
        val pages = loaded.getValue(chapter)
        val index = target.page.coerceIn(pages.indices)
        items = before + pages + loaded[chapters.getOrNull(i + 1)].orEmpty()
        geometry.last = items.lastIndex
        point = StripPoint(before.size + index, if (strip) target.offset.coerceIn(0f, 1f) else 0f)
        updatePosition()
        invalidate()
    }

    private fun report(next: ReaderStatus) {
        if (lastStatus != next) {
            lastStatus = next
            status(next)
        }
    }

    private fun updatePosition() {
        val leaf = items.getOrNull(point.page) ?: return
        val changed = target.chapterUrl != leaf.chapter.url
        target = Position(leaf.chapter.url, leaf.index, point.fraction)
        progress(target)
        report(ReaderStatus(leaf.chapter, leaf.index, loaded.getValue(leaf.chapter).size))
        removeCallbacks(saveLater)
        postDelayed(saveLater, 350L)
        if (changed) arrange()
        invalidate()
    }

    fun save() {
        removeCallbacks(saveLater)
        if (!session.incognito && items.isNotEmpty() && target != lastSaved) {
            lastSaved = target
            actions.save(target)
        }
    }

    fun release() {
        save()
        stop()
        loading.values.toList().forEach { it.cancel() }
        loading.clear()
        lastFrame=emptyList()
        painted.clear()
        tiles.clear()
    }

    fun position() = target

    /** A network change must also cancel an in-flight speculative file or chapter request. */
    fun prefetchPages(count: Int) {
        val limit = count.coerceIn(0, ReaderPrefetch.COUNT)
        if (aheadCount == limit) return
        aheadCount = limit
        errors.removeAll { it.url != target.chapterUrl }
        // Preserve work still within the new budget instead of restarting the same download.
        ahead = aheadAnchor?.let { ReaderPrefetch.after(it, chapters, loaded, limit) } ?: ReaderPrefetch()
        cancelPendingChapters(keep = ahead.missingChapter)
        items.getOrNull(point.page)?.let { trim(it.chapter) }
        tiles.finishFrame(ahead)
        invalidate()
    }

    private fun cancelPendingChapters(keep: Chapter? = null) {
        for (chapter in loading.keys.toList()) {
            if (chapter.url != target.chapterUrl && chapter != keep) loading.remove(chapter)?.cancel()
        }
    }

    fun prefetchEnabled(enabled: Boolean) {
        if (enabled == tiles.allowWarming) return
        tiles.prefetchEnabled(enabled)
        if (!enabled) {
            cancelPendingChapters()
            return
        }
        errors.removeAll { it.url != target.chapterUrl }
        invalidate()
    }

    fun retry(leaf: Leaf) = tiles.retry(leaf)

    private fun neighbour(next: Boolean): Chapter? {
        val current = lastStatus?.chapter ?: return null
        return chapters.getOrNull(chapters.indexOf(current) + if (next) 1 else -1)
    }

    private fun spread(leaf: Leaf): IntRange {
        if (prefs.mode != ReadingMode.DOUBLE ||
            (prefs.smartSpread && aheadCount == 0 && tiles.waitingForBounds(leaf))) return leaf.index..leaf.index
        return tiles.spread(leaf, loaded.getValue(leaf.chapter).size, prefs.smartSpread)
    }

    // Signed fractions of the viewport. The gesture moves both pages; a completed
    // turn updates the logical page once, while the old preview slides off-screen.
    private data class Piece(val image: android.graphics.Bitmap, val bounds: RectF)
    private val painted = ArrayList<Piece>()
    private var lastFrame: List<Piece> = emptyList()
    private var outgoing: List<Piece> = emptyList()
    private var moving = 0f
    private var incoming = 0f
    private var settle: ValueAnimator? = null
    private var currentPixels = false
    private var horizontal = false
    private var verticalDrag = false
    private var releaseVelocity = 0f
    private val ease = DecelerateInterpolator(1.35f)
    private val canAnimate get() = prefs.animateTurns && ValueAnimator.areAnimatorsEnabled() &&
        width>0 && isAttachedToWindow && !strip
    private val slop=android.view.ViewConfiguration.get(context).scaledTouchSlop

    private fun resetMotion() {
        settle?.cancel()
        settle=null
        outgoing=emptyList()
        moving=0f
        incoming=0f
    }

    private fun settleToRest(from:Float, forward:Boolean) {
        settle?.cancel()
        settle=ValueAnimator.ofFloat(from,0f).apply {
            duration=(75+110*abs(from)).toLong()
            interpolator=ease
            addUpdateListener {
                val value=it.animatedValue as Float
                if(forward) incoming=value else moving=value
                if(value==0f) outgoing=emptyList()
                invalidate()
            }
            start()
        }
    }

    private fun nextLeaf(next:Boolean):Leaf? {
        val here=items.getOrNull(point.page) ?: return null
        val range=spread(here)
        val index=if(next) range.last+1 else range.first-1
        loaded[here.chapter]?.getOrNull(index)?.let {return it}
        val chapter=neighbour(next) ?: return null
        val pages=loaded[chapter]
        if(pages==null) { load(chapter);return null }
        return if(next) pages.firstOrNull() else pages.lastOrNull()
    }

    private fun prepareSpread(leaf:Leaf):Boolean {
        val pages=loaded.getValue(leaf.chapter)
        var ready=true
        for (i in spread(leaf)) if(!tiles.prepare(pages[i])) ready=false
        return ready
    }

    private fun paintFrame(canvas:Canvas, frame:List<Piece>, shift:Float=0f) {
        val save=canvas.save()
        canvas.translate(shift*width,0f)
        canvas.clipRect(0,0,width,height)
        for(piece in frame) tiles.paintPreview(canvas,piece.image,piece.bounds)
        canvas.restoreToCount(save)
    }

    private fun paintSpread(canvas:Canvas, leaf:Leaf, shift:Float, primary:Boolean) {
        val save=canvas.save()
        canvas.translate(shift*width,0f)
        canvas.clipRect(0,0,width,height)
        drawSpread(canvas,leaf,primary)
        canvas.restoreToCount(save)
    }

    private fun drawPager(canvas:Canvas) {
        val here=items[point.page]
        if(incoming!=0f && outgoing.isNotEmpty()) {
            if(!prepareSpread(here)) return
            if(settle==null) settleToRest(incoming,true)
            paintFrame(canvas,outgoing,incoming - kotlin.math.sign(incoming))
            paintSpread(canvas,here,incoming,true)
        } else if (moving!=0f) {
            val beside=nextLeaf((moving<0f)!=prefs.rtl)
            val ready=beside!=null && prepareSpread(beside)
            val shift=if(ready) moving else moving*.10f
            paintSpread(canvas,here,shift,true)
            if(ready) paintSpread(canvas,beside!!,shift-kotlin.math.sign(shift),false)
        } else drawSpread(canvas,here,true)
    }

    private fun releaseSwipe(event:MotionEvent) {
        val dx=event.x-downX
        val dy=event.y-downY
        val fast=abs(releaseVelocity)>550*density && dx*releaseVelocity>0f
        val enough=abs(dx)>=max(2f*slop,width*.19f) || (fast && abs(dx)>slop)
        if(allowSwipe && !pinched && !verticalDrag && enough && abs(dx)>abs(dy)) {
            val next=(dx<0f)!=prefs.rtl
            if (strip || nextLeaf(next)!=null || neighbour(next)!=null) {
                turn(next)
                return
            }
            boundary(next)
        }
        if(moving!=0f) settleToRest(moving,false)
    }

    fun turn(next: Boolean) {
        if (items.isEmpty()) return
        val drag=moving
        val from=lastFrame
        stop()
        val dir = if (next) 1 else -1
        if (strip) {
            if (scrollTo(dir * height * .86f) == point) {
                boundary(next)
                return
            }
            scroller.startScroll(0, 0, 0, (dir * height * .86f).roundToInt(), 280)
            postInvalidateOnAnimation()
            return
        }
        val leaf = items[point.page]
        val visible = spread(leaf)
        val page = if (next) visible.last + 1 else visible.first - 1
        val pages = loaded.getValue(leaf.chapter)
        if (page in pages.indices) {
            resetZoom()
            // Anchor to the nearest page on a backward turn. If its bounds arrive late and
            // split the old pair, the landscape page still gets its own turn.
            point = StripPoint(point.page - leaf.index + page)
            updatePosition()
        } else {
            val chapter = neighbour(next)
            if (chapter == null) {boundary(next);return}
            else {
                open(Position(chapter.url, if (next) 0 else Int.MAX_VALUE))
            }
        }
        if(canAnimate && from.isNotEmpty()) {
            outgoing=from
            val side=if (next!=prefs.rtl) 1f else -1f
            incoming=side*(1f-abs(drag)).coerceIn(.001f,1f)
            invalidate()
        }
    }

    private fun boundary(next: Boolean) {
        val chapter = neighbour(next)
        val message = when {
            chapter == null -> if (next) "已到最后一页" else "已到第一页"
            chapter in errors -> {
                errors.remove(chapter)
                load(chapter)
                "正在重新加载 ${chapter.name}"
            }
            else -> {
                load(chapter)
                "正在加载 ${chapter.name}"
            }
        }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        hits.clear()
        tiles.startFrame()
        brokenImage = false
        currentPixels=false
        painted.clear()
        if (items.isNotEmpty()) {
            if (strip) drawStrip(canvas) else drawPager(canvas)
        }
        if(currentPixels) {
            if(painted.isNotEmpty()) lastFrame=painted.toList()
        } else if(!brokenImage && lastFrame.isNotEmpty() && lastStatus?.failed!=true) {
            paintFrame(canvas,lastFrame)
            hits.clear()
            canvas.drawText("正在加载…",width*.5f,height-24*density,label)
        }
        imageFailure(brokenImage)
        tiles.finishFrame(ahead)
    }

    private fun drawStrip(canvas: Canvas) {
        val w = width * zoom
        val x = (width - w) / 2 + panX
        var i = point.page
        var y = -point.fraction * max(1f, w * tiles.ratio(items[i]))
        while (y < height && i < items.size) {
            val leaf = items[i++]
            val bottom = y + max(1f, w * tiles.ratio(leaf))
            drawPage(canvas, leaf, RectF(x, y, x + w, bottom))
            // A placeholder is shorter than many strips. With prefetch off, wait for the
            // actual height before deciding whether another image or chapter is visible.
            if (bottom > 0f && aheadCount == 0 && tiles.waitingForBounds(leaf)) return
            y = bottom
        }
        if (i > point.page) preloadAfter(items[i - 1])
        // At zero prefetch only fetch the next chapter once it actually enters the viewport.
        if (y < height && i == items.size && tiles.allowWarming) neighbour(true)?.let(::load)
        if (i == items.size && neighbour(true) in errors) {
            val edge = if (prefs.rtl) "左" else "右"
            canvas.drawText("下一章加载失败，轻点${edge}侧重试", width / 2f, min(height - 24 * density, y + 28 * density), label)
        }
        if (point == StripPoint(0) && neighbour(false) in errors) {
            val edge = if (prefs.rtl) "右" else "左"
            canvas.drawText("上一章加载失败，轻点${edge}侧重试", width / 2f, 32 * density, label)
        }
    }

    private fun drawSpread(canvas: Canvas, current: Leaf, primary:Boolean) {
        val range = spread(current)
        val pages = loaded.getValue(current.chapter).subList(range.first, range.last + 1)
        val slot = width.toFloat() / pages.size
        fun fitWidth(leaf: Leaf): Float = when (prefs.fit) {
            PageFit.SCREEN -> min(slot, height / tiles.ratio(leaf))
            PageFit.WIDTH -> slot
            PageFit.HEIGHT -> height / tiles.ratio(leaf)
        }
        val sheetWidth=pages.sumOf { fitWidth(it).toDouble() }.toFloat()
        if (primary) {
            baseWidth=sheetWidth
            baseHeight=pages.maxOf { fitWidth(it) * tiles.ratio(it) }
            val limitX=max(0f,(baseWidth*zoom-width)/2)
            val limitY=max(0f,(baseHeight*zoom-height)/2)
            panX=panX.coerceIn(-limitX,limitX)
            panY=if (alignTop) limitY else panY.coerceIn(-limitY,limitY)
        }
        var left=(width-sheetWidth*zoom)/2 + if(primary) panX else 0f
        for (leaf in if (prefs.rtl) pages.asReversed() else pages) {
            val w = fitWidth(leaf) * zoom
            val h = tiles.ratio(leaf) * w
            val x = left
            left += w
            val y = (height - h) / 2 + (if(primary) panY else max(0f,(h-height)/2)).coerceIn(-max(0f, (h-height)/2), max(0f, (h-height)/2))
            drawPage(canvas, leaf, RectF(x, y, x + w, y + h),primary)
        }
        if(primary) preloadAfter(pages.last())
    }

    private fun drawPage(canvas: Canvas, leaf: Leaf, box: RectF, primary:Boolean=true) {
        if (box.right <= 0 || box.left >= width || box.bottom <= 0 || box.top >= height) return
        if(primary) hits.add(box to leaf)
        val state = tiles.draw(canvas, leaf, box)
        if (state==TileState.VISIBLE || state==TileState.PREVIEW) {
            if(primary) {
                currentPixels=true
                tiles.preview(leaf)?.let {painted.add(Piece(it,box))}
            }
            return
        }
        if(!primary) return
        val text = if (state == TileState.BROKEN) {
            brokenImage = true
            "图片加载失败 · 长按重试"
        } else "正在加载第 ${leaf.index + 1} 页"
        val x = (max(0f, box.left) + min(width.toFloat(), box.right)) / 2
        val y = (max(0f, box.top) + min(height.toFloat(), box.bottom)) / 2
        canvas.drawText(text, x, y, label)
    }

    private fun clampStrip(destination: StripPoint): StripPoint {
        val more = items.last().chapter != chapters.last() && items.last().chapter != items[point.page].chapter
        val limit = geometry.clamp(destination, height.toFloat(), more)
        // When the last chapter is shorter than the viewport, filling the bottom edge would
        // leave the previous chapter at the top forever, including in the saved progress.
        if (limit != destination && items.last().chapter == chapters.last() &&
            items[limit.page].chapter != chapters.last()) {
            val firstFinalPage = items.lastIndex - items.last().index
            return if (destination.page < firstFinalPage) destination else StripPoint(firstFinalPage)
        }
        return limit
    }

    private fun scrollTo(dy: Float): StripPoint {
        val next = clampStrip(geometry.move(point, dy))
        // A direct jump to the final image can leave less than a viewport below the anchor.
        // Advancing must never scroll backwards to fill that space.
        return if (dy > 0 && (next.page < point.page || next.page == point.page && next.fraction < point.fraction))
            point else next
    }

    private fun moveStrip(dy: Float) {
        // OverScroller may be sampled in its start frame, or twice in the same frame.
        // A rounded zero-pixel delta says nothing about whether we reached the boundary.
        if (dy == 0f) return
        val next = scrollTo(dy)
        if (dy < 0f && next == StripPoint(0) && tiles.allowWarming) neighbour(false)?.let(::load)
        if (dy > 0f && next == point && tiles.allowWarming) neighbour(true)?.let(::load)
        if (point == next) scroller.forceFinished(true)
        else {
            point = next
            updatePosition()
        }
    }

    fun stop() {
        resetMotion()
        invalidate()
        scroller.forceFinished(true)
        lastScroll = 0
    }

    override fun computeScroll() {
        if (strip && items.isNotEmpty() && scroller.computeScrollOffset()) {
            moveStrip((scroller.currY - lastScroll).toFloat())
            lastScroll = scroller.currY
            postInvalidateOnAnimation()
        }
    }

    private fun resetZoom() {
        alignTop = true
        zoom = 1f
        panX = 0f
        panY = 0f
        invalidate()
    }

    private fun scaleTo(value: Float, x: Float, y: Float) {
        if (items.isEmpty()) return
        val anchor = if (strip) geometry.move(point, y) else point
        val old = zoom
        zoom = value.coerceIn(if (strip) .35f else 1f, 5f)
        val contentW = if (strip) width.toFloat() else baseWidth
        panX = scaledPan(panX, x - width / 2f, zoom / old, contentW * zoom, width.toFloat())
        if (strip) {
            point = clampStrip(geometry.move(anchor, -y))
            updatePosition()
        } else {
            alignTop = false
            panY = scaledPan(panY, y - height / 2f, zoom / old, baseHeight * zoom, height.toFloat())
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        stop()
        if (oldw > 0 && oldh > 0) {
            panX *= w.toFloat() / oldw
            panY *= h.toFloat() / oldh
        }
    }

    private val scaling = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            scaleTo(zoom * detector.scaleFactor, detector.focusX, detector.focusY)
            return true
        }
    }).apply { isQuickScaleEnabled = false }

    private fun hit(x: Float, y: Float) = hits.firstOrNull { it.first.contains(x, y) }?.second

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true

        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (strip) scaleTo(1f, e.x, e.y) else { resetZoom(); invalidate() }
            return true
        }

        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            val next = tapDirection(e.x / width, prefs.tapZone, prefs.rtl, prefs.tapToTurn)
            if (next == null) performClick() else turn(next)
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            val leaf = hit(e.x, e.y) ?: return
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            val position = if (leaf.chapter.url == target.chapterUrl && leaf.index == target.page) target
                else Position(leaf.chapter.url, leaf.index)
            longPress(position, leaf)
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (pinched || items.isEmpty()) return true
            val dx=e2.x-downX
            val dy=e2.y-downY
            if(!horizontal && !verticalDrag && max(abs(dx),abs(dy))>slop) {
                horizontal=allowSwipe && abs(dx)>abs(dy)
                verticalDrag=!horizontal
            }
            if(horizontal && !strip) {
                if(canAnimate) moving=(dx/width).coerceIn(-.999f,.999f)
                invalidate()
                return true
            }
            if (abs(dy)>abs(dx)) hideToolbar()
            if (!strip) alignTop = false
            panX = scaledPan(panX - distanceX, 0f, 1f, (if (strip) width.toFloat() else baseWidth) * zoom, width.toFloat())
            if (strip) moveStrip(distanceY)
            else panY = scaledPan(panY - distanceY, 0f, 1f, baseHeight * zoom, height.toFloat())
            invalidate()
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (pinched || items.isEmpty()) return false
            if (strip && abs(velocityY) >= abs(velocityX)) {
                scroller.fling(0, 0, 0, -velocityY.toInt(), 0, 0, -height * 12, height * 12)
                postInvalidateOnAnimation()
            } else if (allowSwipe && abs(velocityX) > abs(velocityY) && abs(velocityX) > 240 * density) {
                releaseVelocity=velocityX
            }
            return true
        }
    })

    private var downX = 0f
    private var downY = 0f

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            stop()
            requestFocus()
            downX = event.x
            downY = event.y
            horizontal=false
            verticalDrag=false
            releaseVelocity=0f
            pinched = false
        }
        if (event.pointerCount > 1 && !pinched) {
            pinched=true
            resetMotion()
            invalidate()
        }
        scaling.onTouchEvent(event)
        gestures.onTouchEvent(event)
        when(event.actionMasked) {
            MotionEvent.ACTION_UP -> releaseSwipe(event)
            MotionEvent.ACTION_CANCEL -> { if(moving!=0f) settleToRest(moving,false) }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        toggle()
        return true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val next = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_DOWN -> if (prefs.volumeOverride ?: session.volumeKeys) true else null
            KeyEvent.KEYCODE_VOLUME_UP -> if (prefs.volumeOverride ?: session.volumeKeys) false else null
            KeyEvent.KEYCODE_DPAD_RIGHT -> !prefs.rtl
            KeyEvent.KEYCODE_DPAD_LEFT -> prefs.rtl
            KeyEvent.KEYCODE_PAGE_DOWN -> true
            KeyEvent.KEYCODE_PAGE_UP -> false
            else -> null
        } ?: return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) turn(next)
        return true
    }
}

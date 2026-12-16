package org.matane.mobile.reader

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Build
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import org.matane.mobile.ui.chapterLabel
import org.matane.mobile.ui.chapterBackground
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.matane.mobile.*

private enum class Panel { CHAPTERS, BOOKMARKS, MODE, IMAGE }

private class Restore(var point: Position, previous: Position? = null) {
    var beforeJump by mutableStateOf(previous)
}

private val restoreSaver = listSaver<Restore, Any>(
    save = { state ->
        listOfNotNull(state.point, state.beforeJump).flatMap { listOf(it.chapterUrl, it.page, it.offset) }
    },
    restore = { values ->
        val points = values.chunked(3).map { Position(it[0] as String, it[1] as Int, it[2] as Float) }
        Restore(points.first(), points.getOrNull(1))
    },
)

private fun List<Position>.containsPage(position: Position) =
    any { it.chapterUrl == position.chapterUrl && it.page == position.page }

@Composable
fun ReaderScreen(session: ReaderSession, actions: ReaderActions, onSourcePicker: (Position) -> Unit = {}) {
    // Keep all reading surfaces, including loading and empty states, independent of the shelf theme.
    MaterialTheme(colorScheme = darkColorScheme(background = Color.Black, surface = Color(0xFF18171E))) {
        key(session.book.id) {
            if (session.chapters.isEmpty()) {
                Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        TextButton(onClick = actions::close) { Text("暂无可读章节，返回") }
                        FilledTonalButton(onClick = { onSourcePicker(session.start) }) { Text("手动换源") }
                    }
                }
            } else {
                ReaderContent(session, actions, onSourcePicker)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderContent(session: ReaderSession, actions: ReaderActions, onSourcePicker: (Position) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val restore = rememberSaveable(saver = restoreSaver) { Restore(session.start) }
    var status by remember {
        mutableStateOf(ReaderStatus(session.chapters.find { it.url == restore.point.chapterUrl }
            ?: session.chapters.last(), restore.point.page))
    }
    var toolbar by rememberSaveable { mutableStateOf(false) }
    var newestFirst by rememberSaveable { mutableStateOf(false) }
    var brokenImage by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    var selected by remember { mutableStateOf<Pair<Position, Leaf>?>(null) }
    var prefs by remember { mutableStateOf(session.prefs) }
    val view = remember(context) {
        ReaderView(context, scope, session, actions, { status = it }, { restore.point = it },
            { toolbar = !toolbar }, { position, leaf ->
                selected = position to leaf
                panel = Panel.IMAGE
            }, hideToolbar = { toolbar = false }, imageFailure = { brokenImage = it })
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val window = LocalActivity.current?.window
    val controlsVisible = toolbar || panel != null || status.failed
    val showChrome by rememberUpdatedState(controlsVisible)
    val lightHeader = MaterialTheme.colorScheme.surface.luminance() > .5f
    LaunchedEffect(window,controlsVisible,lightHeader) {
        window?.let {
            val bars = WindowCompat.getInsetsController(it,it.decorView)
            bars.isAppearanceLightStatusBars = controlsVisible && lightHeader
            bars.isAppearanceLightNavigationBars = controlsVisible && lightHeader
            if(controlsVisible) bars.show(WindowInsetsCompat.Type.systemBars())
            else bars.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(window, view, lifecycle) {
        val type = WindowInsetsCompat.Type.systemBars()
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val previous = bars?.systemBarsBehavior
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                view.prefetchEnabled(false)
                view.save()
            }
            if (event == Lifecycle.Event.ON_RESUME) {
                view.prefetchEnabled(true)
                if(showChrome) bars?.show(type) else bars?.hide(type)
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            view.release()
            if (previous != null) bars.systemBarsBehavior = previous
            bars?.show(type)
        }
    }
    LaunchedEffect(view) { view.open(restore.point) }
    var previousChapter by remember { mutableStateOf(status.chapter.url) }
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(status.chapter, status.count, prefs.chapterNotice) {
        notice = null
        if (status.count > 0 && previousChapter != status.chapter.url) {
            previousChapter = status.chapter.url
            if (prefs.chapterNotice) {
                notice = status.chapter.name
                delay(1800)
                notice = null
            }
        }
    }
    LaunchedEffect(toolbar, panel) {
        if (panel != Panel.MODE) view.preferences(prefs)
        if (panel == null && !toolbar) view.requestFocus()
    }
    val close = {
        view.save()
        actions.close()
    }
    fun pickSource() {
        view.stop()
        view.save()
        toolbar = false
        panel = null
        onSourcePicker(view.position())
    }
    fun jump(to: Position) {
        val from = view.position()
        if (from == to) return
        if (status.count > 0) restore.beforeJump = from
        view.open(to)
    }
    fun change(value: ReaderPrefs) {
        prefs = value
        view.preferences(value)
        actions.preferences(value)
    }
    BackHandler { when { panel != null -> panel = null; toolbar -> toolbar = false; else -> close() } }
    val export = rememberExport(session, actions)
    val colors = MaterialTheme.colorScheme
    val paper = Color.Black
    CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
        Box(Modifier.fillMaxSize().background(paper)) {
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize(),
                update = {
                    it.appearance(paper.toArgb(), colors.onSurfaceVariant.toArgb())
                    it.prefetchPages(session.prefetchPages)
                })
            if (!toolbar && status.count > 0) {
                notice?.let { chapter ->
                    Surface(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp),
                        shape = RoundedCornerShape(20.dp), color = colors.surfaceContainerHigh.copy(alpha = .94f)) {
                        Text("已进入 $chapter", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (brokenImage) {
                    FilledTonalButton(onClick = ::pickSource,
                        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp)) {
                        Text("手动换源")
                    }
                }
            }
            if (status.count == 0) {
                Column(
                    Modifier.align(Alignment.Center).padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (status.failed) {
                        Text("章节加载失败", color = colors.onSurface, style = MaterialTheme.typography.titleMedium)
                        Text("请检查网络或切换章节", color = colors.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilledTonalButton(onClick = { view.open(view.position()) }) { Text("重新加载") }
                            OutlinedButton(onClick = ::pickSource) { Text("手动换源") }
                        }
                    } else {
                        CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp)
                        Text(status.chapter.name, color = colors.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
            if (toolbar || status.failed) {
                val active = Position(status.chapter.url, status.page)
                val marked = session.bookmarks.containsPage(active)
                Surface(Modifier.align(Alignment.TopCenter).fillMaxWidth(), color = colors.surface.copy(alpha = .97f)) {
                    Row(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = close) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "退出阅读") }
                        Column(Modifier.weight(1f)) {
                            Text(session.book.title, style = MaterialTheme.typography.titleMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(status.chapter.name, style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (session.incognito) Icon(Icons.Rounded.VisibilityOff, "无痕阅读", Modifier.size(20.dp))
                        IconButton(onClick = ::pickSource) { Icon(Icons.Rounded.SwapHoriz, "手动换源") }
                        IconButton(onClick = { panel = Panel.MODE }) {
                            Icon(Icons.Rounded.Tune, "本书阅读设置")
                        }
                        IconButton(onClick = { actions.bookmark(view.position()) }, enabled = status.count > 0) {
                            Icon(if (marked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                if (marked) "移除书签" else "添加书签", tint = if (marked) colors.primary else colors.onSurface)
                        }
                    }
                }
                ReaderControls(Modifier.align(Alignment.BottomCenter), session, status, view, prefs,
                    change = ::change,
                    jump = ::jump,
                    beforeJump = restore.beforeJump,
                    goBack = {
                        restore.beforeJump?.let(view::open)
                        restore.beforeJump = null
                    },
                    show = { panel = it })
            }
        }
        val shown = panel
        if (shown != null) {
            ModalBottomSheet(
                onDismissRequest = { panel = null },
                scrimColor = Color.Black.copy(alpha = if (shown == Panel.MODE) .12f else .5f),
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            ) {
                val navigate: (Position) -> Unit = {
                    panel = null
                    toolbar = false
                    jump(it)
                }
                when (shown) {
                    Panel.CHAPTERS -> ChapterList(session, status, newestFirst, { newestFirst = it }, navigate)
                    Panel.BOOKMARKS -> BookmarkList(session, navigate, actions::bookmark)
                    Panel.MODE -> BookSettings(session, prefs, ::change, preview = view::preferences, reset = {
                        prefs = session.defaults
                        view.preferences(prefs)
                        actions.resetPreferences()
                    }, dismiss = { panel = null }, effectiveMode = view.activeMode)
                    Panel.IMAGE -> selected?.let { (position, leaf) ->
                        val marked = session.bookmarks.containsPage(position)
                        SheetTitle("${leaf.chapter.name} · 第 ${position.page + 1} 页")
                        LazyColumn {
                            item {
                                ListItem(
                                    headlineContent = { Text(if (marked) "移除书签" else "添加书签") },
                                    leadingContent = { Icon(Icons.Rounded.Bookmark, null) },
                                    modifier = Modifier.clickable { panel = null; actions.bookmark(position) },
                                )
                            }
                            item {
                                ListItem(
                                    headlineContent = { Text("保存原图") },
                                    leadingContent = { Icon(Icons.Rounded.SaveAlt, null) },
                                    modifier = Modifier.clickable { panel = null; export(leaf) },
                                )
                            }
                            item {
                                ListItem(
                                    headlineContent = { Text("重新加载图片") },
                                    leadingContent = { Icon(Icons.Rounded.Refresh, null) },
                                    modifier = Modifier.clickable { panel = null; view.retry(leaf) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderControls(
    modifier: Modifier,
    session: ReaderSession,
    status: ReaderStatus,
    view: ReaderView,
    prefs: ReaderPrefs,
    change: (ReaderPrefs) -> Unit,
    jump: (Position) -> Unit,
    beforeJump: Position?,
    goBack: () -> Unit,
    show: (Panel) -> Unit,
) {
    val index = session.chapters.indexOf(status.chapter)
    var preview by remember(status.chapter) { mutableStateOf<Float?>(null) }
    var enterPage by remember(status.chapter) { mutableStateOf(false) }
    val selected = preview ?: status.page.toFloat()
    val last = (status.count - 1).coerceAtLeast(1)
    if (enterPage) {
        PageDialog(status, dismiss = { enterPage = false }) { page ->
            enterPage = false
            jump(Position(status.chapter.url, page))
        }
    }
    Surface(modifier.widthIn(max=680.dp).fillMaxWidth(), color = MaterialTheme.colorScheme.surface.copy(alpha = .97f),
        shape=RoundedCornerShape(topStart=18.dp,topEnd=18.dp)) {
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .widthIn(max = 680.dp).padding(horizontal = 8.dp, vertical = 4.dp)) {
            if (beforeJump != null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = goBack) { Text("返回原位置") }
                    val chapter = session.chapters.find { it.url == beforeJump.chapterUrl }
                    Text("${chapter?.name.orEmpty()} · 第 ${beforeJump.page + 1} 页", Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                fun changeChapter(delta: Int) {
                    view.open(Position(session.chapters[index + delta].url))
                }
                IconButton(onClick = { changeChapter(1) }, enabled = index < session.chapters.lastIndex) {
                    Icon(Icons.Rounded.SkipPrevious, "上一章")
                }
                Slider(
                    value = selected.coerceIn(0f, last.toFloat()),
                    onValueChange = { preview = it },
                    onValueChangeFinished = {
                        preview?.let { jump(Position(status.chapter.url, it.roundToInt())) }
                        preview = null
                    },
                    valueRange = 0f..last.toFloat(),
                    enabled = status.count > 1,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { view.stop(); enterPage = true }, enabled = status.count > 1) {
                    Text(if (status.count > 0) "${selected.roundToInt() + 1} / ${status.count}" else "—",
                        style = MaterialTheme.typography.labelLarge)
                }
                IconButton(onClick = { changeChapter(-1) }, enabled = index > 0) { Icon(Icons.Rounded.SkipNext, "下一章") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { show(Panel.CHAPTERS) }) { Icon(Icons.AutoMirrored.Rounded.List, "目录") }
                IconButton(onClick = { show(Panel.BOOKMARKS) }) { Icon(Icons.Rounded.Bookmarks, "本书书签") }
                ReadingModes(prefs, change, Modifier.weight(1f))
                IconButton(onClick = { show(Panel.MODE) }) { Icon(Icons.Rounded.Settings, "阅读设置") }
            }
        }
    }
}

@Composable
private fun PageDialog(status: ReaderStatus, dismiss: () -> Unit, go: (Int) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    val page = input.toIntOrNull()?.takeIf { it in 1..status.count }
    val focus = remember { FocusRequester() }
    fun confirm() { if (page != null) go(page - 1) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("跳转到指定页") },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { if (it.all(Char::isDigit)) input = it },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                label = { Text("页码") },
                supportingText = { Text("请输入 1 至 ${status.count} 之间的页码") },
                isError = input.isNotEmpty() && page == null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { confirm() }),
            )
            LaunchedEffect(focus) { focus.requestFocus() }
        },
        confirmButton = { TextButton(onClick = ::confirm, enabled = page != null) { Text("跳转") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } },
    )
}

@Composable
private fun SheetTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp))
}

@Composable
private fun ChapterList(session: ReaderSession, status: ReaderStatus, newestFirst: Boolean,
                        order: (Boolean) -> Unit, go: (Position) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("目录 · ${session.chapters.size} 章", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        FilterChip(selected = !newestFirst, onClick = { order(false) }, label = { Text("正序") })
        FilterChip(selected = newestFirst, onClick = { order(true) }, label = { Text("倒序") })
    }
    val chapters = if (newestFirst) session.chapters else session.chapters.asReversed()
    val state = key(newestFirst) {
        rememberLazyListState(initialFirstVisibleItemIndex = maxOf(0, chapters.indexOf(status.chapter) - 2))
    }
    LazyColumn(state = state) {
        itemsIndexed(chapters, key={ _,it -> it.url }) { index,chapter ->
            val current = chapter == status.chapter
            ListItem(
                headlineContent = {
                    Text(chapterLabel(chapter.name), maxLines=1, overflow=TextOverflow.Ellipsis, color = if (current) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface)
                },
                trailingContent = { if (current) Icon(Icons.Rounded.Check, "当前章节") },
                colors = ListItemDefaults.colors(containerColor=chapterBackground(index,current)),
                modifier = Modifier.clickable { go(Position(chapter.url)) },
            )
        }
    }
}

@Composable
private fun BookmarkList(session: ReaderSession, go: (Position) -> Unit, remove: (Position) -> Unit) {
    SheetTitle("本书书签")
    if (session.bookmarks.isEmpty()) {
        Text("长按图片可为这一页添加书签。", Modifier.padding(20.dp))
    } else LazyColumn {
        items(session.bookmarks) { position ->
            val chapter = session.chapters.find { it.url == position.chapterUrl }
            ListItem(
                headlineContent = { Text(chapter?.name ?: "章节已失效") },
                supportingContent = { Text("第 ${position.page + 1} 页") },
                trailingContent = {
                    IconButton(onClick = { remove(position) }) { Icon(Icons.Rounded.DeleteOutline, "移除书签") }
                },
                modifier = Modifier.clickable(enabled = chapter != null) { go(position) },
            )
        }
    }
}

@Composable
private fun rememberExport(session: ReaderSession, actions: ReaderActions): (Leaf) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    fun notifyResult(ok: Boolean) = Toast.makeText(context, if (ok) "原图已保存" else "保存失败，请重试", Toast.LENGTH_SHORT).show()
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/*")) { uri ->
        val path = pending
        pending = null
        if (uri != null && path != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openOutputStream(uri)).use { output ->
                        File(path).inputStream().use { it.copyTo(output) }
                    }
                }
                notifyResult(true)
            } catch (c: CancellationException) { throw c }
            catch (_: Exception) { notifyResult(false) }
        }
    }
    return { leaf ->
        scope.launch {
            try {
                val name = "${session.book.title}_${leaf.chapter.name}".replace(Regex("""[\\/:*?"<>|]"""), "_").take(60)
                val (file, title) = withContext(Dispatchers.IO) {
                    val file = actions.pageFile(leaf.chapter, leaf.index, leaf.image)
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.path, options)
                    val mime = checkNotNull(options.outMimeType)
                    val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "img"
                    val title = "${name}_${leaf.index + 1}.$ext"
                    if (Build.VERSION.SDK_INT >= 29) savePicture(context, file, title, mime)
                    file to title
                }
                if (Build.VERSION.SDK_INT < 29) {
                    pending = file.path
                    legacy.launch(title)
                } else notifyResult(true)
            } catch (c: CancellationException) { throw c }
            catch (_: Exception) { notifyResult(false) }
        }
    }
}

@androidx.annotation.RequiresApi(29)
private fun savePicture(context: Context, file: File, title: String, mime: String) {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, title)
        put(MediaStore.Images.Media.MIME_TYPE, mime)
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Matane")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
    try {
        checkNotNull(resolver.openOutputStream(uri)).use { output -> file.inputStream().use { it.copyTo(output) } }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        check(resolver.update(uri, values, null, null) == 1)
    } catch (error: Exception) {
        resolver.delete(uri, null, null)
        throw error
    }
}

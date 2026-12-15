package org.matane.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import org.matane.mobile.*

@Composable
internal fun CategoryPicker(
    data: AppState,
    actions: AppActions,
    close: () -> Unit,
    choose: (String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    fun apply(category: String) {
        if (category.isNotBlank() && category !in data.categories) actions.addCategory(category)
        choose(category)
        close()
    }
    AlertDialog(
        onDismissRequest = close, title = { Text("选择分类") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    name, { name = it.take(30) }, label = { Text("新建分类") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                (listOf("") + data.categories).forEach { title ->
                    Text(
                        title.ifEmpty { "未分类" }, Modifier.fillMaxWidth().clickable { apply(title) }
                            .padding(vertical = 14.dp, horizontal = 4.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton({ apply(name.trim()) }, enabled = name.isNotBlank()) { Text("确定") }
        },
        dismissButton = { TextButton(close) { Text("取消") } },
    )
}

@Composable
internal fun DetailsPage(initial: Book, data: AppState, actions: AppActions, back: () -> Unit, select: (Book) -> Unit) {
    var reload by remember { mutableIntStateOf(0) }
    var details by remember { mutableStateOf<Details?>(null) }
    var failed by remember { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var remove by rememberSaveable { mutableStateOf(false) }
    var reversed by rememberSaveable { mutableStateOf(false) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val matches = remember(initial, data.results) {
        val title = editionKey(initial.title)
        (listOf(initial) + data.results.filter { editionKey(it.title) == title }).distinctBy(Book::id)
    }
    val result = details
    val book = result?.book ?: initial
    val chapters = remember(result) { result?.chapters.orEmpty().readingOrder() }
    val entry = data.shelf.find { it.book.id == book.id }
    val progress = entry?.position?.takeIf { pos -> chapters.any { it.url == pos.chapterUrl } }
    val tasks = remember(data.downloads, book.id) {
        data.downloads.filter { it.book.id == book.id }.associateBy { it.chapter.url }
    }
    val eligible = remember(chapters, tasks) {
        chapters.filter { tasks[it.url]?.status in listOf(null, TaskStatus.FAILED) }
    }
    LaunchedEffect(initial.id, reload, data.prefs.selectedRoutes[initial.sourceId]) {
        failed = false
        try {
            details = actions.details(initial)
            if ((entry?.newChapters ?: 0) > 0) actions.markSeen(book)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    fun cancelSelection() {
        selecting = false
        selected = arrayListOf()
    }
    fun toggle(url: String) {
        selected = ArrayList(if (url in selected) selected - url else selected + url)
    }
    BackHandler(LocalHomeActive.current) { if (selecting) cancelSelection() else back() }
    Column(Modifier.fillMaxSize()) {
        if (selecting) {
            Heading("已选 ${selected.size}", back = ::cancelSelection) {
                TextButton({ selected = ArrayList(eligible.map(Chapter::url)) }) { Text("全选") }
                FilledTonalButton({
                    if (result != null) actions.download(result, eligible.filter { it.url in selected })
                    cancelSelection()
                }, enabled = result != null && selected.isNotEmpty()) { Text("下载") }
            }
        } else Heading("作品详情", back = back) {
            IconButton({ actions.privacy(book, entry?.privateShelf != true) }) {
                if(entry?.privateShelf==true) Icon(Icons.Rounded.LockOpen, "移回书架")
                else Icon(Icons.Rounded.Lock, "移入隐私分组")
            }
            if (entry?.favorite == true) {
                IconButton({ picking = true }) { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, "修改分类") }
                IconButton({ remove = true }) { Icon(Icons.Rounded.BookmarkRemove, "移出书架") }
            } else FilledTonalButton({ actions.favorite(book, true) }) { Text("加入书架") }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 20.dp)) {
            if (!selecting) {
                item {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        // Cap the thumbnail's reference width on a wide pane so the
                        // chapter list is still visible below the cover.
                        Cover(book, actions, Modifier.widthIn(max=520.dp).fillMaxWidth(.34f))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(book.title, style = MaterialTheme.typography.titleLarge)
                            if (book.author.isNotBlank()) Caption(book.author, lines = 2)
                            Text(data.sourceName(book), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            if (book.sourceId==JM_ID) Caption("JM"+book.url.substringAfterLast('/'))
                            book.category?.takeIf{it.isNotBlank()}?.let{Caption(it,lines=2)}
                            if (data.sources.any { it.id == book.sourceId && it.adult }) Tag("18+", warning = true)
                            if (entry?.favorite == true) Tag(entry.category.ifEmpty { "未分类" })
                            OutlinedButton({ actions.openSourcePicker(book, entry?.position) }) {
                                Icon(Icons.Rounded.SwapHoriz, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("手动换源")
                            }
                        }
                    }
                }
                if (matches.size > 1) item {
                    Caption("搜索中的同名作品", Modifier.padding(horizontal = 16.dp))
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(matches, key = Book::id) { other ->
                            FilterChip(other.id == initial.id, { select(other) }, { Text(data.sourceName(other)) })
                        }
                    }
                }
                if (book.description.isNotBlank()) item {
                    Text(
                        book.description, Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (result != null && chapters.isNotEmpty()) item {
                    Button(
                        { actions.read(result, progress ?: Position(chapters.first().url)) },
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        val resume = chapters.find { it.url == progress?.chapterUrl }
                        Text(if (resume == null) "开始阅读" else "继续 · ${chapterLabel(resume.name)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            when {
                failed -> item { Notice(Icons.Rounded.CloudOff, "无法加载目录", "请检查网络连接或切换来源。", "重试") { reload++ } }
                result == null -> item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp)) }
                chapters.isEmpty() -> item { Notice(Icons.AutoMirrored.Rounded.MenuBook, "此来源暂无章节", label = "重试") { reload++ } }
                else -> {
                    item {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("目录 · ${chapters.size} 话", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            TextButton({ reversed = !reversed }) { Text(if (reversed) "最新在前" else "最早在前") }
                            if (!selecting) IconButton({ selecting = true }, enabled = eligible.isNotEmpty()) {
                                Icon(Icons.Rounded.Download, "选择下载章节")
                            }
                        }
                    }
                    itemsIndexed(if (reversed) chapters.asReversed() else chapters, key={ _,it -> it.url }) { index,chapter ->
                        val task = tasks[chapter.url]
                        val current = progress?.chapterUrl == chapter.url
                        val downloadable = task == null || task.status == TaskStatus.FAILED
                        val label = remember(chapter.name) { chapterLabel(chapter.name) }
                        Row(
                            Modifier.fillMaxWidth().background(chapterBackground(index,current || chapter.url in selected))
                                .clickable(enabled = !selecting || downloadable) {
                                if (selecting) toggle(chapter.url)
                                else actions.read(result, if (current) progress!! else Position(chapter.url))
                            }.heightIn(min = 52.dp).padding(start = 16.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (entry?.bookmarks?.any { it.chapterUrl == chapter.url } == true) {
                                Icon(Icons.Rounded.Bookmark, "有书签", Modifier.size(18.dp), MaterialTheme.colorScheme.primary)
                            }
                            Text(label, Modifier.weight(1f), maxLines=1, overflow=TextOverflow.Ellipsis,
                                style=MaterialTheme.typography.bodyMedium,
                                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            if (current) Caption("第 ${progress!!.page + 1} 页")
                            when {
                                !downloadable -> Caption(task!!.label())
                                selecting -> Checkbox(chapter.url in selected, { toggle(chapter.url) })
                                else -> IconButton({ actions.download(result, listOf(chapter)) }) {
                                    Icon(Icons.Rounded.Download, "下载$label")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (picking) CategoryPicker(data, actions, { picking = false }) { actions.favorite(book, true, it) }
    if (remove) Confirm("移出书架？", book.title, "移出", { remove = false }) { actions.favorite(book, false) }
}

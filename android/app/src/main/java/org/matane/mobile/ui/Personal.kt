package org.matane.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.matane.mobile.*

private fun Long.date(): String =
    if (this == 0L) "" else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(this))

internal fun Download.label(): String = when (status) {
    TaskStatus.QUEUED -> "排队中"
    TaskStatus.RUNNING -> if (total > 0) "下载中 · $done / $total" else "下载中"
    TaskStatus.PAUSED -> "已暂停"
    TaskStatus.FAILED -> "下载失败"
    TaskStatus.DONE -> "已下载"
}

@Composable
internal fun Profile(data: AppState, actions: AppActions, active: Section?, open: (Section) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            PageStarProfile(data.shelf.count { it.favorite })
            Entry(
                "无痕阅读", "暂停记录阅读进度和搜索历史",
                { actions.settings(data.prefs.copy(incognito = !data.prefs.incognito)) },
                { Icon(Icons.Rounded.VisibilityOff, null) },
            ) { Switch(data.prefs.incognito, null) }
            HorizontalDivider(Modifier.padding(horizontal=16.dp,vertical=5.dp))
        }
        items(Section.entries) { item ->
            val summary = when (item) {
                Section.History -> "${data.shelf.count { it.position != null }} 部"
                Section.Bookmarks -> "${data.shelf.sumOf { it.bookmarks.size }} 个书签"
                Section.Downloads -> "${data.downloads.count { it.status == TaskStatus.DONE }} 话已下载"
                Section.Categories -> "${data.categories.size} 个分类"
                Section.Private -> "仅在此处查看隐藏的收藏"
                Section.Settings -> "外观、阅读、来源与缓存"
            }
            Entry(item.label, summary, { open(item) }, { Icon(item.icon, null, tint = MaterialTheme.colorScheme.primary) },compact=true) {
                Icon(if (active == item) Icons.Rounded.Check else Icons.Rounded.ChevronRight, null)
            }
        }
    }
}

@Composable
private fun rememberOpenPosition(actions: AppActions, select: (Book) -> Unit): (Book, Position) -> Unit {
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf(false) }
    if (pending) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    return { book, pos ->
        if (!pending) scope.launch {
            pending = true
            try {
                val details = actions.details(book)
                if (details.chapters.any { it.url == pos.chapterUrl }) actions.read(details, pos) else select(book)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { select(book) }
            finally { pending = false }
        }
    }
}

@Composable
internal fun QuickAccess(data: AppState, actions: AppActions, select: (Book) -> Unit, open: (Section) -> Unit) {
    val recent = data.shelf.filter { it.position != null }.sortedByDescending { it.lastRead }.take(4)
    Column(Modifier.fillMaxSize()) {
        val read = rememberOpenPosition(actions, select)
        LazyColumn {
            item { Heading("继续阅读") }
            if (recent.isEmpty() || data.prefs.incognito) item {
                Notice(Icons.AutoMirrored.Rounded.MenuBook, if (data.prefs.incognito) "无痕阅读已开启" else "选一本漫画", "在左侧选择作品，即可在这里查看简介和目录。")
            } else items(recent) { entry ->
                val pos = entry.position!!
                Entry(
                    entry.book.title, "${entry.chapterNames[pos.chapterUrl] ?: data.sourceName(entry.book)} · 第 ${pos.page + 1} 页",
                    { read(entry.book, pos) }, { Cover(entry.book, actions, Modifier.width(54.dp)) },
                ) { Icon(Icons.Rounded.PlayArrow, "继续阅读") }
            }
            item { HorizontalDivider(Modifier.padding(16.dp)) }
            items(listOf(Section.Bookmarks, Section.Downloads, Section.History)) { target ->
                Entry(target.label, "", { open(target) }, { Icon(target.icon, null) })
            }
        }
    }
}

@Composable
internal fun PersonalPage(
    section: Section, data: AppState, actions: AppActions, back: () -> Unit, select: (Book) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        var clear by rememberSaveable { mutableStateOf(false) }
        Heading(section.label, back = back) {
            if (section == Section.History && data.shelf.any { it.position != null }) {
                TextButton({ clear = true }) { Text("清空") }
            }
        }
        when (section) {
            Section.Private -> {
                val hidden=data.shelf.filter { it.favorite && it.privateShelf }.sortedByDescending { it.lastRead }
                LazyColumn {
                    if(hidden.isEmpty()) item { Notice(Icons.Rounded.Lock,"尚无隐私收藏","长按书架作品，点锁形按钮移入。此分组仅隐藏展示，不加密文件。") }
                    items(hidden,key={it.book.id}) { entry ->
                        Entry(entry.book.title,data.sourceName(entry.book),{select(entry.book)},
                            {Cover(entry.book,actions,Modifier.width(58.dp))}) {
                            TextButton({actions.privacy(entry.book,false)}) { Text("移回书架") }
                        }
                    }
                }
            }
            Section.Settings -> Settings(data, actions)
            Section.Categories -> Categories(data, actions)
            Section.Downloads -> Downloads(data, actions, select)
            Section.History, Section.Bookmarks -> {
                val read = rememberOpenPosition(actions, select)
                val history = section == Section.History
                val rows = data.shelf.sortedByDescending(ShelfEntry::lastRead).flatMap { e ->
                    val positions = if (history) listOfNotNull(e.position) else e.bookmarks
                    positions.map { e to it }
                }
                LazyColumn {
                    if (rows.isEmpty()) item { Notice(section.icon, if (history) "还没有阅读记录" else "还没有书签") }
                    items(rows) { (entry, pos) ->
                        val book = entry.book
                        val date = entry.lastRead.date()
                        val chapter = entry.chapterNames[pos.chapterUrl]
                            ?: data.downloads.find { it.book.id == book.id && it.chapter.url == pos.chapterUrl }?.chapter?.name
                        val label = listOfNotNull(chapter, "第 ${pos.page + 1} 页", if (history) date else data.sourceName(book)).joinToString(" · ")
                        Entry(book.title, label, { read(book, pos) }, { Cover(book, actions, Modifier.width(48.dp)) }) {
                            IconButton({ select(book) }) { Icon(Icons.AutoMirrored.Rounded.List, "查看目录") }
                            IconButton({
                                if (history) actions.removeHistory(book) else actions.removeBookmark(book, pos)
                            }) { Icon(Icons.Rounded.Close, if (history) "删除此记录" else "删除此书签") }
                        }
                    }
                }
            }
        }
        if (clear) Confirm("清空阅读历史？", "将删除所有作品的阅读记录和续读位置。", "清空", { clear = false }, actions::clearHistory)
    }
}

@Composable
private fun Categories(data: AppState, actions: AppActions) {
    var name by rememberSaveable { mutableStateOf("") }
    var remove by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn {
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    name, { name = it.take(30) }, Modifier.weight(1f), label = { Text("分类名称") }, singleLine = true,
                    isError = name.trim() in data.categories,
                )
                TextButton({
                    actions.addCategory(name.trim()); name = ""
                }, enabled = name.isNotBlank() && name.trim() !in data.categories) { Text("新增") }
            }
            Caption("长按书架中的作品，可批量移动到分类。", Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        items(data.categories) { title ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f))
                Caption("${data.shelf.count { it.favorite && it.category == title }} 部")
                IconButton({ remove = title }) { Icon(Icons.Rounded.DeleteOutline, "删除分类") }
            }
        }
    }
    remove?.let { title ->
        Confirm("删除「$title」？", "分类中的作品将移至「未分类」。", "删除", { remove = null }) { actions.deleteCategory(title) }
    }
}

@Composable
private fun Downloads(data: AppState, actions: AppActions, select: (Book) -> Unit) {
    var remove by remember { mutableStateOf<Download?>(null) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val entries = data.downloads.filter {
        when (filter) {
            1 -> it.status != TaskStatus.DONE
            2 -> it.status == TaskStatus.DONE
            else -> true
        }
    }
    val read = rememberOpenPosition(actions, select)
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(listOf("全部", "未完成", "已下载")) { index, title ->
            FilterChip(filter == index, { filter = index }, { Text(title) })
        }
    }
    LazyColumn {
        if (entries.isEmpty()) item { Notice(Icons.Rounded.Download, "暂无下载任务", "打开漫画目录，点击下载按钮选择章节。") }
        items(entries) { task ->
            val done = task.status == TaskStatus.DONE
            val canPause = task.status in listOf(TaskStatus.RUNNING, TaskStatus.QUEUED)
            Entry(
                task.book.title, "${task.chapter.name} · ${task.label()}",
                { if (done) read(task.book, Position(task.chapter.url)) else select(task.book) },
                { Cover(task.book, actions, Modifier.width(38.dp)) },
            ) {
                if (!done) IconButton({ if (canPause) actions.pause(task) else actions.resume(task) }) {
                    if (canPause) Icon(Icons.Rounded.Pause, "暂停") else Icon(Icons.Rounded.PlayArrow, "继续下载")
                }
                IconButton({ remove = task }) { Icon(Icons.Rounded.DeleteOutline, "删除下载") }
            }
            if (task.status == TaskStatus.RUNNING && task.total > 0) LinearProgressIndicator(
                progress = { task.done.toFloat() / task.total }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            if (task.status == TaskStatus.FAILED && task.error.isNotBlank()) Caption(task.error, Modifier.padding(horizontal = 16.dp), 2)
        }
    }
    remove?.let { item ->
        Confirm("删除下载？", "将删除《${item.book.title}》${item.chapter.name} 的下载任务和本地文件。", "删除", { remove = null }) {
            actions.remove(item)
        }
    }
}

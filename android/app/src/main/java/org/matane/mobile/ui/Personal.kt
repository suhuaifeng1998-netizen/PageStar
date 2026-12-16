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
                Section.Downloads -> "${data.downloads.count { it.status == TaskStatus.DONE }} 话已下载"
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
            Section.Settings -> Settings(data, actions)
            Section.Downloads -> Downloads(data, actions, select)
            Section.History -> {
                val read = rememberOpenPosition(actions, select)
                val rows = data.shelf.sortedByDescending(ShelfEntry::lastRead).flatMap { e ->
                    val positions = listOfNotNull(e.position)
                    positions.map { e to it }
                }
                LazyColumn {
                    if (rows.isEmpty()) item { Notice(section.icon, "还没有阅读记录") }
                    items(rows) { (entry, pos) ->
                        val book = entry.book
                        val date = entry.lastRead.date()
                        val chapter = entry.chapterNames[pos.chapterUrl]
                            ?: data.downloads.find { it.book.id == book.id && it.chapter.url == pos.chapterUrl }?.chapter?.name
                        val label = listOfNotNull(chapter, "第 ${pos.page + 1} 页", date).joinToString(" · ")
                        Entry(book.title, label, { read(book, pos) }, { Cover(book, actions, Modifier.width(48.dp)) }) {
                            IconButton({ select(book) }) { Icon(Icons.AutoMirrored.Rounded.List, "查看目录") }
                            IconButton({
                                actions.removeHistory(book)
                            }) { Icon(Icons.Rounded.Close, "删除此记录") }
                        }
                    }
                }
            }
        }
        if (clear) Confirm("清空阅读历史？", "将删除所有作品的阅读记录和续读位置。", "清空", { clear = false }, actions::clearHistory)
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

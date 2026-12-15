package org.matane.mobile.switching

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.matane.mobile.*
import org.matane.mobile.ui.*

@Composable
fun SourcePicker(
    book: Book,
    position: Position?,
    chapterName: String?,
    sources: List<Source>,
    engine: CatalogEngine,
    onSelect: (Details, Position) -> Unit,
    onDismiss: () -> Unit,
) = key(book.id, sources, engine) {
    val available = remember { otherSources(book, sources) }
    val current = sources.firstOrNull { it.id == book.sourceId }?.name ?: book.sourceId
    val location = listOfNotNull(current, chapterName, position?.let { "第 ${it.page + 1} 页" }).joinToString(" · ")
    var draft by rememberSaveable { mutableStateOf(book.title) }
    var query by rememberSaveable { mutableStateOf(book.title.trim()) }
    var refresh by remember { mutableIntStateOf(0) }
    var chosen by remember { mutableStateOf<Candidate?>(null) }
    val candidate = chosen
    fun back() {
        if (chosen != null) chosen = null else onDismiss()
    }
    val batches = remember(query, refresh) { mutableStateListOf<SourceResult>() }
    LaunchedEffect(query, refresh) {
        alternatives(available, query, engine).collect { batches.add(it) }
    }
    Dialog(onDismissRequest = ::back, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.padding(horizontal = 12.dp).widthIn(max = 560.dp).fillMaxWidth()
                .heightIn(max = 740.dp).fillMaxHeight(.9f),
            shape = MaterialTheme.shapes.extraLarge,
        ) {
            Column(Modifier.imePadding()) {
                Heading(
                    if (candidate == null) "手动换源" else "选择章节",
                    if (candidate == null) "当前 · $location" else "${candidate.source.name} · ${candidate.book.title}",
                    back = if (candidate == null) null else ::back,
                ) {
                    IconButton(onDismiss) { Icon(Icons.Rounded.Close, "取消换源") }
                }
                when {
                    available.isEmpty() -> Notice(Icons.Rounded.SearchOff, "没有其他已启用的来源")
                    candidate != null -> ChapterPreview(candidate.book, chapterName, engine, onSelect)
                    else -> {
                        QueryField(draft, "输入作品名或别名", { draft = it }) {
                            if (it.isNotBlank()) {
                                query = it
                                refresh++
                            }
                        }
                        CandidateList(batches, available.size, { chosen = it }, { refresh++ })
                    }
                }
            }
        }
    }
}

@Composable
private fun CandidateList(
    batches: List<SourceResult>,
    total: Int,
    choose: (Candidate) -> Unit,
    retry: () -> Unit,
) {
    val matches = remember(batches.size) { batches.flatMap { it.candidates }.sortedByDescending { it.exact } }
    val pending = batches.size < total
    val errors = batches.count { it.failed }
    val status = if (pending) "已查 ${batches.size} / $total 个来源"
        else if (errors > 0) "$errors 个来源未响应" else "已查 $total 个来源"
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp).heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Caption("$status · ${matches.size} 部作品", Modifier.weight(1f))
        if (pending) CircularProgressIndicator(Modifier.padding(end = 12.dp).size(18.dp), strokeWidth = 2.dp)
        else IconButton(retry) { Icon(Icons.Rounded.Refresh, "重新查找来源") }
    }
    LazyColumn {
        if (!pending && matches.isEmpty()) item {
            if (errors == total) Notice(Icons.Rounded.CloudOff, "来源暂时无法访问", "请检查网络连接。", "重试", retry)
            else Notice(Icons.Rounded.SearchOff, "没找到其他版本", "试试更短的书名或别名。")
        }
        items(matches, key = { it.book.id }) { hit ->
            Entry(
                hit.book.title, listOf(hit.source.name, hit.book.author).filter(String::isNotBlank).joinToString(" · "),
                { choose(hit) },
                {
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
                        Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) { Text(hit.source.name.take(1)) }
                    }
                },
            ) {
                if (hit.source.adult) Tag("18+", warning = true)
                Icon(Icons.Rounded.ChevronRight, "查看目录")
            }
        }
    }
}

@Composable
private fun ChapterPreview(
    book: Book,
    chapterName: String?,
    engine: CatalogEngine,
    onSelect: (Details, Position) -> Unit,
) {
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember(attempt) { mutableStateOf<Result<Details>?>(null) }
    LaunchedEffect(attempt) {
        result = try {
            val info = withContext(Dispatchers.IO) {
                withTimeoutOrNull(40_000) { engine.details(book) }
            }
            check(info != null && info.book.id == book.id)
            Result.success(info)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
    val data = result?.getOrNull()
    when {
        result == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(20.dp))
        data == null || data.chapters.none { it.canSelect() } -> Column(Modifier.verticalScroll(rememberScrollState())) {
            if (data == null) Notice(Icons.Rounded.CloudOff, "无法加载目录", "可返回选择其他来源。", "重试") { attempt++ }
            else Notice(Icons.Rounded.Lock, "暂无可选章节", "可返回选择其他来源。", "重试") { attempt++ }
        }
        else -> {
            val suggestion = remember(data, chapterName) { suggestedChapter(chapterName, data.chapters) }
            var filter by rememberSaveable { mutableStateOf("") }
            val visible = remember(data, filter) {
                val term = normalizedTitle(filter)
                val ordered = data.chapters.readingOrder()
                if (term.isEmpty()) ordered else ordered.filter { term in normalizedTitle(it.name) }
            }
            val initial = if (filter.isBlank() && suggestion != null) visible.indexOf(suggestion).coerceAtLeast(0) else 0
            Caption(
                "点选章节后切换，从该章第一页开始。", Modifier.padding(horizontal = 20.dp, vertical = 4.dp), lines = 2,
            )
            if (!chapterName.isNullOrBlank()) {
                Caption("原章节 · $chapterName", Modifier.padding(horizontal = 20.dp), lines = 2)
            }
            QueryField(filter, "查找章节", { filter = it })
            key(filter) {
                LazyColumn(state = rememberLazyListState(initialFirstVisibleItemIndex = initial)) {
                    if (visible.isEmpty()) item { Notice(Icons.Rounded.SearchOff, "没有匹配的章节") }
                    itemsIndexed(visible, key = { _,it->it.url }) { index,chapter ->
                        val enabled = chapter.canSelect()
                        Row(
                            Modifier.fillMaxWidth().background(chapterBackground(index,chapter==suggestion)).clickable(enabled) {
                                onSelect(data, Position(chapter.url))
                            }.heightIn(min = 54.dp).padding(horizontal = 20.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(chapterLabel(chapter.name), Modifier.weight(1f), maxLines=1,overflow=TextOverflow.Ellipsis, color = if (enabled) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant)
                            if (chapter == suggestion) Tag("建议")
                            if (enabled) Icon(Icons.Rounded.PlayArrow, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

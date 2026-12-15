package org.matane.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import org.matane.mobile.*

internal fun Book.hasPaidChapters()=sourceId=="tencent-zh-local/zh" || sourceId=="bilibili-zh-local/zh"

internal fun normalizedTitle(title: String) =
    Normalizer.normalize(title, Normalizer.Form.NFKC).lowercase(Locale.ROOT).filterNot(Char::isWhitespace)

internal fun groupSearchResults(results: List<Book>): List<List<Book>> =
    results.distinctBy(Book::id).groupBy { editionKey(it.title).ifBlank { it.id } }.values.toList()

internal fun coverColumns(width: Float, coverWidth: Int): Int =
    ((width - 20f) / (coverWidth.coerceIn(72, 200) + 12)).roundToInt().coerceAtLeast(1)

internal fun AppState.sourceName(book: Book) = sources.find { it.id == book.sourceId }?.name ?: book.sourceId

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookGrid(
    groups: List<List<Book>>,
    data: AppState,
    actions: AppActions,
    select: (Book) -> Unit,
    selected: List<String> = emptyList(),
    onLongClick: ((Book) -> Unit)? = null,
    grid: LazyGridState = rememberLazyGridState(),
    footer: @Composable () -> Unit = {},
) {
    val sources = remember(data.sources) { data.sources.associateBy(Source::id) }
    val shelf = remember(data.shelf) { data.shelf.filter(ShelfEntry::favorite).associateBy { it.book.id } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = coverColumns(maxWidth.value, data.prefs.coverWidth)
        LazyVerticalGrid(
            GridCells.Fixed(columns), state = grid, contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(groups, key = { it.first().id }) { group ->
                val book = group.first()
                val source = sources[book.sourceId]
                val entry = shelf[book.id]
                val checked = book.id in selected
                val badge = when {
                    selected.isNotEmpty() -> null
                    group.size > 1 -> "${group.size} 个来源"
                    entry != null && entry.newChapters > 0 -> "更新 ${entry.newChapters} 话"
                    entry != null && onLongClick == null -> "已收藏"
                    else -> null
                }
                Column(
                    Modifier.clip(RoundedCornerShape(12.dp)).combinedClickable(
                        onClick = { select(book) },
                        onLongClick = onLongClick?.let { { it(book) } },
                        onLongClickLabel = if (onLongClick != null) "多选作品" else null,
                    ),
                ) {
                    Box {
                        Cover(book, actions, Modifier.fillMaxWidth(),paid=group.any { it.hasPaidChapters() })
                        if (badge != null) Tag(badge, Modifier.padding(6.dp))
                        if (source?.adult == true) Tag("18+", Modifier.align(Alignment.BottomEnd).padding(6.dp), true)
                        if (selected.isNotEmpty()) {
                            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = if (checked) .38f else .12f)))
                            Icon(
                                if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                if (checked) "已选中" else "未选中", Modifier.padding(6.dp), Color.White,
                            )
                        }
                    }
                    Text(
                        book.title, Modifier.padding(top = 7.dp), style = MaterialTheme.typography.titleSmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Caption(group.joinToString(" · ") { sources[it.sourceId]?.name ?: it.sourceId })
                    if (entry != null && onLongClick != null && entry.latest.isNotBlank())
                        Caption("最新 · ${chapterLabel(entry.latest)}")
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) { footer() }
        }
    }
}

@Composable
internal fun Shelf(
    data: AppState,
    actions: AppActions,
    select: (Book) -> Unit,
    search: () -> Unit,
    categories: () -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf("") }
    var showFilter by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var move by rememberSaveable { mutableStateOf(false) }
    var remove by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var updatesOnly by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val entries = remember(data.shelf) { data.shelf.filter(ShelfEntry::favorite) }
    val current = category?.takeIf { it.isEmpty() || it in data.categories }
    val updates = entries.count { it.newChapters > 0 }
    LaunchedEffect(updates) { if (updates == 0) updatesOnly = false }
    val shown = remember(entries, current, filter, sort, updatesOnly) {
        val filtered = entries.filter {
            (!updatesOnly || it.newChapters > 0) && (current == null || it.category == current) && it.book.title.contains(filter.trim(), true)
        }
        when (sort) {
            1 -> filtered.sortedBy { it.book.title }
            2 -> filtered.sortedByDescending { it.updatedAt }
            else -> filtered.sortedByDescending { it.lastRead }
        }
    }
    val bulk = selected.isNotEmpty()
    fun toggle(book: Book) {
        selected = ArrayList(if (book.id in selected) selected - book.id else selected + book.id)
    }
    fun edit(favorite: Boolean, name: String = "") {
        entries.filter { it.book.id in selected }.forEach { actions.favorite(it.book, favorite, name) }
        selected = arrayListOf()
    }
    BackHandler(LocalHomeActive.current && (bulk || showFilter)) {
        if (bulk) selected = arrayListOf() else { filter = ""; showFilter = false }
    }
    Box(Modifier.fillMaxSize()) {
      if (entries.isNotEmpty()) ShelfBackdrop(Modifier.matchParentSize())
      Column(Modifier.fillMaxSize()) {
        if (bulk) Heading("已选 ${selected.size}", back = { selected = arrayListOf() }) {
            IconButton({ selected = ArrayList(shown.map { it.book.id }) }) { Icon(Icons.Rounded.SelectAll, "全选当前列表") }
            IconButton({
                entries.filter { it.book.id in selected }.forEach { actions.privacy(it.book,true) }
                selected=arrayListOf()
            }) { Icon(Icons.Rounded.Lock, "移入隐私分组") }
            IconButton({ move = true }) { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, "移动到分类") }
            IconButton({ remove = true }) { Icon(Icons.Rounded.DeleteOutline, "移出书架") }
        } else ShelfBrand(entries.size) {
            IconButton(actions::refresh,enabled=entries.isNotEmpty() && !data.refreshing) {
                if (data.refreshing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth=2.dp)
                else Icon(Icons.Rounded.Refresh, "检查更新")
            }
            IconButton({ showFilter = !showFilter; filter = "" }) { Icon(Icons.Rounded.Search, "查找收藏") }
            Box {
                IconButton({ menu = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "排序与多选") }
                DropdownMenu(menu, { menu = false }) {
                    listOf("最近阅读", "作品名称", "最近更新").forEachIndexed { index, label ->
                        DropdownMenuItem(
                            { Text(label) }, { sort = index; menu = false },
                            trailingIcon = { if (sort == index) Icon(Icons.Rounded.Check, null) },
                        )
                    }
                    DropdownMenuItem({ Text("全选当前列表") }, {
                        selected = ArrayList(shown.map { it.book.id }); menu = false
                    }, enabled = shown.isNotEmpty())
                }
            }
            IconButton(categories) { Icon(Icons.Rounded.CreateNewFolder, "分类管理") }
        }
        if (showFilter && !bulk) QueryField(filter, "查找书架中的作品", { filter = it })
        if (!bulk && (updates > 0 || data.categories.isNotEmpty())) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (updates > 0) item {
                    FilterChip(updatesOnly, { updatesOnly = !updatesOnly; category = null },
                        { Text("有更新 · $updates 部") }, leadingIcon={ Icon(Icons.Rounded.NewReleases,null,Modifier.size(17.dp)) })
                }
                items(listOf(null, "") + data.categories) { name ->
                    FilterChip(!updatesOnly && current == name, { category = name; updatesOnly=false }, {
                        Text(name?.ifEmpty { "未分类" } ?: "全部", maxLines = 1)
                    })
                }
            }
        }
        when {
            entries.isEmpty() -> PageStarShelf(search)
            shown.isEmpty() -> Notice(Icons.Rounded.SearchOff, "没有符合条件的作品", label = "查看全部") {
                category = null; filter = ""; updatesOnly=false
            }
            else -> BookGrid(
                remember(shown) { shown.map { listOf(it.book) } }, data, actions,
                if (bulk) ::toggle else select, selected, ::toggle,
            )
        }
      }
    }
    if (move) CategoryPicker(data, actions, { move = false }) { edit(true, it) }
    if (remove) Confirm("移出书架？", "将移除 ${selected.size} 部作品的收藏。", "移出", { remove = false }) { edit(false) }
}

@Composable
internal fun Search(data: AppState, actions: AppActions, select: (Book) -> Unit) {
    var query by rememberSaveable { mutableStateOf(data.query) }
    var submitted by rememberSaveable { mutableStateOf(data.query) }
    LaunchedEffect(data.query) {
        if (submitted != data.query) {
            submitted = data.query
            query = data.query
        }
    }
    val source = data.sources.find { it.id == data.searchSourceId }
    val groups = remember(data.results) { groupSearchResults(data.results) }
    var automaticallyPagedAt by remember(data.query,data.searchSourceId) { mutableIntStateOf(-1) }
    fun submit(value: String) {
        if (value.isNotBlank()) { query = value; actions.search(value, source) }
    }
    Column(Modifier.fillMaxSize()) {
        Heading(
            "搜索",
            if (source != null) "${source.name} · ${groups.size} 部"
            else if (data.searchTotal > 0 && data.query.isNotEmpty()) "${groups.size} 部 · 已查 ${data.searched} / ${data.searchTotal} 个来源"
            else "跨 ${data.sources.count(data::searchable)} 个来源查找作品",
        ) {
            if (data.searching) TextButton(actions::stopSearch) { Text("停止") }
        }
        QueryField(query, if (source?.id == JM_ID) "输入漫画名或数字编号" else "输入漫画名", { query = it }, ::submit)
        if (source != null) {
            InputChip(
                true, { if (query.isNotBlank()) actions.search(query.trim()) else actions.search(data.query) },
                { Text("仅查 ${source.name}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                Modifier.padding(horizontal = 16.dp),
                trailingIcon = { Icon(Icons.Rounded.Close, "改为全局搜索") },
            )
        }
        if (data.searching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp))
        if (!data.searching && data.searchFailed>0) {
            Caption("${data.searchFailed} 个来源未能验证可读结果", Modifier.padding(horizontal=18.dp,vertical=4.dp))
        }
        when {
            groups.isNotEmpty() -> key(data.query, data.searchSourceId) {
                BookGrid(groups, data, actions, select) {
                    if (data.canLoadMore && !data.searching) {
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center){
                            OutlinedButton(actions::moreSearch){Text("加载更多可读结果")}
                        }
                        LaunchedEffect(data.results.size) {
                            if(automaticallyPagedAt!=data.results.size) {
                                automaticallyPagedAt=data.results.size
                                actions.moreSearch()
                            }
                        }
                    }
                }
            }
            data.searching -> Caption("正在查找「${data.query}」…", Modifier.padding(20.dp))
            data.canLoadMore -> Notice(Icons.Rounded.Search,"本批暂无可读作品","可以继续检查下一批。","继续搜索",actions::moreSearch)
            data.query.isNotBlank() -> Notice(Icons.Rounded.SearchOff, "没有找到作品", "试试更短的关键词，或换个来源。", "重新搜索") { submit(data.query) }
            data.recentQueries.isNotEmpty() && !data.prefs.incognito -> LazyColumn {
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("最近搜索", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        TextButton(actions::clearQueries) { Text("清空") }
                    }
                }
                items(data.recentQueries) { term ->
                    Entry(term, "", { submit(term) }, { Icon(Icons.Rounded.History, null) })
                }
            }
            source != null -> Notice(Icons.Rounded.Search, "搜索${source.name}", "输入漫画名，或移除上方的来源限制，搜索全部来源。")
            else -> Notice(Icons.Rounded.TravelExplore, "搜索所有来源", "同名作品会合并显示，打开详情即可切换来源。")
        }
    }
}

@Composable
internal fun Sources(data: AppState, actions: AppActions, active: String?, open: (Source) -> Unit, search: (Source) -> Unit) {
    var filter by rememberSaveable { mutableStateOf("") }
    val pinned=data.prefs.pinnedSources
    val sources = remember(data.sources, filter,pinned) {
        data.sources.filter { it.name.contains(filter.trim(), true) }
            .sortedBy { pinned.indexOf(it.id).takeIf { rank -> rank>=0 } ?: Int.MAX_VALUE }
    }
    // Pinning changes the sort order. Keep scrolling across rotation for that
    // order, but do not anchor a different order to the previously visible row.
    val listState=key(pinned,filter) { rememberLazyListState() }
    Column(Modifier.fillMaxSize()) {
        Heading("浏览", "${sources.size} 个来源 · 点击来源查看站内热门") {
            var menu by remember { mutableStateOf(false) }
            val reader=data.prefs.reader
            Box {
                TextButton({menu=true}) {
                    Text("画质 · " + pageWidths.firstOrNull{it.first==reader.pageWidth}?.second.orEmpty())
                }
                DropdownMenu(menu,{menu=false}) {
                    Text("默认阅读画质",Modifier.padding(horizontal=16.dp,vertical=8.dp),
                        style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                    pageWidths.forEach { (width,label) ->
                        DropdownMenuItem(text={Text(label)},onClick={
                            actions.settings(data.prefs.copy(reader=reader.copy(pageWidth=width)))
                            menu=false
                        },trailingIcon={if(reader.pageWidth==width) Icon(Icons.Rounded.Check,"已选择")})
                    }
                }
            }
        }
        QueryField(filter, "查找来源", { filter = it })
        LazyColumn(state=listState) {
            if (sources.isEmpty()) item { Notice(Icons.Rounded.SearchOff, "没有匹配的来源") }
            items(sources, key = Source::id) { source ->
                val isPinned = source.id in pinned
                Entry(
                    source.name, if (source.id in data.routes)
                        data.prefs.chosenRoute(source.id, data.routes) ?: "${data.routes.getValue(source.id).size} 条测试线路"
                    else if (source.lang.startsWith("zh")) "中文" else source.lang,
                    { open(source) }, {
                        Surface(shape = RoundedCornerShape(14.dp), color = if (source.id==active)
                            MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer) {
                            Text(source.name.take(1), Modifier.padding(horizontal = 13.dp, vertical = 10.dp))
                        }
                    },
                ) {
                    if (source.adult) Tag("18+", warning = true)
                    RouteButton(source, data, actions)
                    if (data.searchable(source)) IconButton({ search(source) }) { Icon(Icons.Rounded.Search, "搜索${source.name}") }
                    IconButton({
                        val ordered = if (isPinned) pinned - source.id else listOf(source.id) + pinned
                        actions.settings(data.prefs.copy(pinnedSources=ordered))
                    }) {
                        Icon(if (isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                            (if (isPinned) "取消置顶" else "置顶")+source.name,
                            tint=if(isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

internal class CatalogPages {
    var section by mutableStateOf("")
    var books by mutableStateOf(emptyList<Book>())
    var page by mutableIntStateOf(0)
    var ended by mutableStateOf(false)
}

// Keep the open source across activity recreation without writing its book list into a Bundle.
internal class CatalogSession : ViewModel() {
    private var key: String? = null
    private var pages = CatalogPages()

    fun open(sourceAndRoute: String): CatalogPages {
        if (key != sourceAndRoute) {
            key = sourceAndRoute
            pages = CatalogPages()
        }
        return pages
    }
}

@Composable
internal fun SourceBooks(
    source: Source,
    data: AppState,
    actions: AppActions,
    back: () -> Unit,
    select: (Book) -> Unit,
    pages: CatalogPages,
    search: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var request by remember { mutableIntStateOf(if (pages.page == 0) 1 else 0) }
    var failedPage by remember { mutableIntStateOf(0) }
    val grid = rememberLazyGridState()
    val route = data.prefs.chosenRoute(source.id, data.routes)
    if (source.id in data.routes && route == null) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Heading(source.name, "${data.routes.getValue(source.id).size} 条测试线路", back)
            val info=when(source.id) {
                MANWA_ID -> "主站和防走失共用一个书库。选线后可搜索，推荐输入两个字以上。"
                "manwatw-zh-local/zh","manwamh5-zh-local/zh" -> "实验入口，部分网络下可能无法访问列表或正文。"
                else -> "可先一键检测，选定线路后再加载作品。"
            }
            Notice(Icons.Rounded.NetworkCheck, "请先选择线路", info)
            RouteButton(source, data, actions)
        }
        return
    }
    val choices=actions.sections(source)
    val section=pages.section.ifBlank { choices.firstOrNull()?.key.orEmpty() }
    LaunchedEffect(request,section) {
        if (request == 0) return@LaunchedEffect
        failedPage = 0
        try {
            val chunk = if (section.isBlank()) actions.browse(source,request) else actions.browseSection(source,section,request)
            val previous = if (request == 1) emptyList() else pages.books
            val merged = (previous + chunk).distinctBy(Book::id)
            pages.ended = merged.size == previous.size
            pages.books = merged
            pages.page = request
            if (request == 1) grid.scrollToItem(0)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failedPage = request }
        request = 0
    }
    Column(Modifier.fillMaxSize()) {
        Heading(source.name, route ?: "站内热门", back) {
            if (source.adult && route == null) Tag("18+", warning = true)
            RouteButton(source, data, actions)
            IconButton({ request = 1 }, enabled = request == 0) { Icon(Icons.Rounded.Refresh, "刷新站内热门") }
        }
        QueryField(query, if (source.id == JM_ID) "输入漫画名或数字编号" else "在此来源搜索", { query = it }) { if (it.isNotBlank()) search(it) }
        if(choices.isNotEmpty()) LazyRow(contentPadding=PaddingValues(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            items(choices,key=ShelfLink::key){ item->
                FilterChip(section==item.key,{
                    pages.books=emptyList();pages.page=0;pages.ended=false
                    pages.section=item.key; request=1
                },{Text(item.label)})
            }
        }
        if (request == 1 && pages.books.isNotEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (failedPage == 1 && pages.books.isNotEmpty()) {
            TextButton({ request = 1 }) { Text("刷新失败，点击重试") }
        }
        BookGrid(remember(pages.books) { pages.books.map { listOf(it) } }, data, actions, select, grid = grid) {
            Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                when {
                    request != 0 -> CircularProgressIndicator()
                    failedPage > 1 || (failedPage == 1 && pages.books.isEmpty()) ->
                        Notice(Icons.Rounded.CloudOff, "列表加载失败", "也可以直接在此来源搜索。", "重试") { request = failedPage }
                    pages.books.isEmpty() -> Notice(Icons.Rounded.Explore, "暂无热门作品", "试试直接搜索漫画名。", "重试") { request = 1 }
                    pages.ended -> Caption("已显示全部作品")
                    else -> OutlinedButton({ request = pages.page + 1 }) { Text("加载更多") }
                }
            }
        }
    }
}

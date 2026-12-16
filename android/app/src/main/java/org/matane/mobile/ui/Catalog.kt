package org.matane.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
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
internal fun BookGrid(
    groups: List<List<Book>>,
    data: AppState,
    actions: AppActions,
    select: (Book) -> Unit,
    selected: List<String> = emptyList(),
    onLongClick: ((Book) -> Unit)? = null,
    grid: LazyGridState = rememberLazyGridState(),
    ranked:Boolean=false,
    footer: @Composable () -> Unit = {},
) {
    val sources = remember(data.sources) { data.sources.associateBy(Source::id) }
    val shelf = remember(data.shelf) { data.shelf.filter(ShelfEntry::favorite).associateBy { it.book.id } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide=maxWidth>=600.dp
        val fold=LocalBookHinge.current?.takeIf{it.vertical && kotlin.math.abs(it.start+it.end-maxWidth.value)<48}
        val gutter=if(fold!=null)(fold.end-fold.start+14f).coerceAtLeast(20f).dp else if(wide)20.dp else 12.dp
        val ideal=coverColumns(maxWidth.value, data.prefs.coverWidth+(if(wide)20 else 0))
        val columns=if(fold==null)ideal else (ideal/2).coerceAtLeast(1)*2
        LazyVerticalGrid(
            GridCells.Fixed(columns), state = grid, contentPadding = PaddingValues(if(wide)24.dp else 16.dp),
            horizontalArrangement = Arrangement.spacedBy(gutter), verticalArrangement = Arrangement.spacedBy(if(wide)24.dp else 16.dp),
        ) {
            itemsIndexed(groups, key = { _,it -> it.first().id }) { index,group ->
                val book = group.first()
                val entry = shelf[book.id]
                val checked = book.id in selected
                val badge = when {
                    selected.isNotEmpty() -> null
                    group.size > 1 -> "${group.size} 个来源"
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
                        if (ranked) RankBadge(index) else if (badge != null) Tag(badge, Modifier.padding(6.dp))
                        if (onLongClick!=null && entry!=null && entry.newChapters>0 && selected.isEmpty()){
                            Surface(Modifier.align(Alignment.BottomEnd).padding(5.dp),shape=RoundedCornerShape(8.dp),
                                color=MaterialTheme.colorScheme.primary,contentColor=MaterialTheme.colorScheme.onPrimary){
                                Text("更新 ${entry.newChapters} 话",Modifier.padding(horizontal=6.dp,vertical=3.dp),style=MaterialTheme.typography.labelSmall,maxLines=1)
                            }
                        }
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
                    if(book.author.isNotBlank()) Caption(book.author)
                    Caption(group.joinToString(" · ") { sources[it.sourceId]?.name ?: it.sourceId })
                    if (onLongClick!=null && entry?.trackingPaused==true) Caption("已暂停追踪")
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
    privateOpen:Boolean,
    togglePrivate:()->Unit,
) {
    var filter by rememberSaveable { mutableStateOf("") }
    var showFilter by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var remove by remember { mutableStateOf(false) }
    var updatesOnly by rememberSaveable { mutableStateOf(false) }
    val entries=remember(data.shelf){data.shelf.filter(ShelfEntry::favorite).sortedByDescending{it.lastRead}}
    val updates=entries.count{it.newChapters>0}
    val shown=remember(entries,filter,updatesOnly){
        entries.filter{(!updatesOnly || it.newChapters>0) &&
            (it.book.title.contains(filter.trim(),true) || it.book.author.contains(filter.trim(),true))}
    }
    LaunchedEffect(updates){if(updates==0)updatesOnly=false}
    val bulk=selected.isNotEmpty()
    val chosen=entries.filter{it.book.id in selected}
    fun toggle(b:Book){selected=if(b.id in selected)selected-b.id else selected+b.id}
    BackHandler(LocalHomeActive.current && (bulk || showFilter)){
        if(bulk)selected=emptySet() else {filter="";showFilter=false}
    }
    val wide=androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp>=840
    val button=Modifier.size(if(wide)54.dp else 48.dp)
    val icon=Modifier.size(if(wide)27.dp else 24.dp)
    Box(Modifier.fillMaxSize()){
        if(entries.isNotEmpty())ShelfBackdrop(Modifier.matchParentSize())
        Column(Modifier.fillMaxSize()){
            if(bulk) Heading("已选 ${selected.size}",back={selected=emptySet()}){
                IconButton({selected=shown.mapTo(hashSetOf()){it.book.id}}){Icon(Icons.Rounded.SelectAll,"全选当前列表")}
                val resume=chosen.any{it.trackingPaused}
                IconButton({chosen.forEach{actions.track(it.book,resume)};selected=emptySet()}){
                    if(resume)Icon(Icons.Rounded.NotificationsActive,"恢复追踪") else Icon(Icons.Rounded.NotificationsOff,"暂停追踪")
                }
                IconButton({chosen.forEach{actions.privacy(it.book,!privateOpen)};selected=emptySet()}){
                    if(privateOpen)Icon(Icons.Rounded.LockOpen,"移回书架") else Icon(Icons.Rounded.Lock,"移入隐私分组")
                }
                IconButton({remove=true}){Icon(Icons.Rounded.DeleteOutline,"移出书架")}
            }else ShelfBrand(entries.size,privateOpen){
                IconButton({if(privateOpen)actions.refreshPrivate() else actions.refresh()},button,
                    enabled=entries.any{!it.trackingPaused} && !data.refreshing){
                    if(data.refreshing)CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp)
                    else Icon(Icons.Rounded.Refresh,"检查更新",icon)
                }
                IconButton({showFilter=!showFilter;filter=""},button){Icon(Icons.Rounded.Search,"查找收藏",icon)}
                IconButton(togglePrivate,button){
                    if(privateOpen)Icon(Icons.Rounded.LockOpen,"收起隐私分组",icon)
                    else Icon(Icons.Rounded.Lock,"隐私分组",icon)
                }
            }
            if(showFilter && !bulk)QueryField(filter,"查找书名或作者",{filter=it})
            if(!bulk && updates>0)Row(Modifier.padding(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                FilterChip(!updatesOnly,{updatesOnly=false},{Text("全部")})
                FilterChip(updatesOnly,{updatesOnly=!updatesOnly},{Text("有更新 · $updates 部")})
            }
            when{
                entries.isEmpty() && privateOpen->Notice(Icons.Rounded.Lock,"尚无隐私收藏","长按书架作品，点锁形按钮移入。此分组仅隐藏展示，不加密文件。")
                entries.isEmpty()->PageStarShelf(search)
                shown.isEmpty()->Notice(Icons.Rounded.SearchOff,"没有符合条件的作品",label="查看全部"){filter="";updatesOnly=false}
                else->BookGrid(remember(shown){shown.map{listOf(it.book)}},data,actions,
                    if(bulk)::toggle else select,selected.toList(),::toggle)
            }
        }
    }
    if(remove)Confirm("移出书架？","移出后将停止追踪，未下载缓存按 48 小时规则清理。","移出",{remove=false}){
        chosen.forEach{actions.favorite(it.book,false)}
        selected=emptySet()
    }
}

@Composable
internal fun SearchEntry(hint:String,open:()->Unit){
    Surface(onClick=open,modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=6.dp).testTag("open-search"),
        color=MaterialTheme.colorScheme.surfaceContainerHigh,shape=RoundedCornerShape(26.dp)){
        Row(Modifier.heightIn(min=52.dp).padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Icon(Icons.Rounded.Search,null,tint=MaterialTheme.colorScheme.primary)
            Text(hint,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SourceSelection(data:AppState,dismiss:()->Unit,apply:(Set<String>?)->Unit){
    val available=data.searchTargets(null).sortedBy { data.prefs.pinnedSources.indexOf(it.id).takeIf { pos->pos>=0 } ?: Int.MAX_VALUE }
    val all=available.mapTo(linkedSetOf()){it.id}
    var checked by remember(all){mutableStateOf(data.searchScope?.intersect(all) ?: all.toSet())}
    AlertDialog(onDismissRequest=dismiss,title={Text("筛选搜索来源")},text={
        Column{
            Row(verticalAlignment=Alignment.CenterVertically){
                TextButton({checked=all}){Text("全选")}
                TextButton({checked=emptySet()}){Text("清空")}
                Caption("已选 ${checked.size} / ${all.size}")
            }
            LazyColumn(Modifier.weight(1f,fill=false)){
                items(available,key=Source::id){source->
                    val on=source.id in checked
                    Row(Modifier.fillMaxWidth().clickable{checked=if(on)checked-source.id else checked+source.id}
                        .heightIn(min=50.dp),verticalAlignment=Alignment.CenterVertically){
                        Checkbox(on,null,Modifier.padding(end=12.dp))
                        Text(source.name,style=MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            if(available.size<data.sources.size)Caption("未选线路的来源可在漫画源列表中先选线。",lines=2)
        }
    },confirmButton={TextButton({apply(checked.takeUnless{it==all})},enabled=checked.isNotEmpty()){Text("应用")}},
        dismissButton={TextButton(dismiss){Text("取消")}})
}

@Composable
internal fun Search(data: AppState, actions: AppActions, select: (Book) -> Unit,back:()->Unit) {
    var query by rememberSaveable { mutableStateOf(data.query) }
    val source = data.sources.find { it.id == data.searchSourceId }
    val groups = remember(data.results) { groupSearchResults(data.results) }
    var automaticallyPagedAt by remember(data.query,data.searchScope,data.authorOnly) { mutableIntStateOf(-1) }
    var dialog by rememberSaveable{mutableStateOf(false)}
    val focus=LocalFocusManager.current
    val requester=remember{FocusRequester()}
    LaunchedEffect(Unit){if(data.query.isBlank() && !dialog) requester.requestFocus()}
    fun submit(value: String) {
        if(value.isBlank())return
        focus.clearFocus()
        query=value
        actions.searchScoped(value,data.searchScope,data.authorOnly)
    }
    fun apply(ids:Set<String>?,authorOnly:Boolean){
        dialog=false
        actions.searchScoped(if(data.query.isBlank())"" else query,ids,authorOnly)
    }
    if(dialog)SourceSelection(data,{dialog=false}){apply(it,data.authorOnly)}
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start=4.dp),verticalAlignment=Alignment.CenterVertically){
            IconButton(back){Icon(Icons.Rounded.Close,"关闭搜索")}
            Box(Modifier.weight(1f)){
                QueryField(query,if(data.authorOnly)"输入作者名" else "搜索漫画名、作者或编号",{
                    query=it
                    if(it.isEmpty() && data.query.isNotEmpty())actions.searchScoped("",data.searchScope,data.authorOnly)
                },Modifier.focusRequester(requester),::submit)
            }
            if(data.searching)TextButton(actions::stopSearch){Text("停止")}
        }
        LazyRow(contentPadding=PaddingValues(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            item{FilterChip(!data.authorOnly,{apply(data.searchScope,false)},{Text("综合")})}
            item{FilterChip(data.authorOnly,{apply(data.searchScope,true)},{Text("作者")})}
            item{
                FilterChip(data.searchScope!=null,{focus.clearFocus();dialog=true},
                    {Text(source?.name ?: data.searchScope?.let{"已选 ${it.size} 个来源"} ?: "筛选来源",maxLines=1)},
                    leadingIcon={Icon(Icons.Rounded.Tune,"筛选搜索来源",Modifier.size(18.dp))})
            }
            if(data.searchScope!=null)item{TextButton({apply(null,data.authorOnly)}){Text("全部来源")}}
        }
        if(data.query.isNotBlank()) Caption("${groups.size} 部 · 已查 ${data.searched} / ${data.searchTotal} 个来源",Modifier.padding(horizontal=18.dp,vertical=4.dp))
        if (data.searching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp))
        if (!data.searching && data.searchFailed>0) {
            Caption("${data.searchFailed} 个来源未能验证可读结果", Modifier.padding(horizontal=18.dp,vertical=4.dp))
        }
        when {
            groups.isNotEmpty() -> key(data.query, data.searchScope, data.authorOnly) {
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
            data.query.isNotBlank() -> Notice(Icons.Rounded.SearchOff, "没有找到作品", "试试其他关键词或来源，部分来源不支持按作者查找。", "重新搜索") { submit(data.query) }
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
            source != null -> Notice(Icons.Rounded.Search, "搜索${source.name}", "输入漫画名或作者。部分来源仅支持按书名查找。")
            else -> Notice(Icons.Rounded.TravelExplore, "搜索所有来源", "同名作品会合并显示，打开详情即可切换来源。")
        }
    }
}

@Composable
internal fun Sources(data: AppState, actions: AppActions, active: String?, open: (Source) -> Unit, search: (Source) -> Unit) {
    val pinned=data.prefs.pinnedSources
    val sources=remember(data.sources,pinned){data.sources.sortedBy{pinned.indexOf(it.id).takeIf{rank->rank>=0} ?: Int.MAX_VALUE}}
    val listState=key(pinned){rememberLazyGridState()}
    Column(Modifier.fillMaxSize()) {
        Heading("浏览", "${sources.size} 个来源 · 点击来源浏览作品") {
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
        BoxWithConstraints(Modifier.fillMaxSize()){
            val columns=(maxWidth.value/382f).toInt().coerceIn(1,3)
            val wide=columns>1
            val button=Modifier.size(if(wide)52.dp else 48.dp)
            LazyVerticalGrid(GridCells.Fixed(columns),Modifier.testTag("source-list"),state=listState,
                contentPadding=if(wide)PaddingValues(18.dp,8.dp,18.dp,20.dp) else PaddingValues(bottom=14.dp),
                horizontalArrangement=Arrangement.spacedBy(14.dp),
                verticalArrangement=Arrangement.spacedBy(if(wide)12.dp else 0.dp)){

                if (sources.isEmpty()) item { Notice(Icons.Rounded.Explore,"暂无可用来源") }
                items(sources, key = Source::id) { source ->
                    val isPinned = source.id in pinned
                    Surface(shape=if(wide)RoundedCornerShape(18.dp) else androidx.compose.ui.graphics.RectangleShape,
                        color=if(wide)MaterialTheme.colorScheme.surfaceContainerLow else Color.Transparent){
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
                            RouteButton(source, data, actions)
                            if (data.searchable(source)) IconButton({ search(source) },button) { Icon(Icons.Rounded.Search, "搜索${source.name}") }
                            IconButton({
                                val ordered = if (isPinned) pinned - source.id else listOf(source.id) + pinned
                                actions.settings(data.prefs.copy(pinnedSources=ordered))
                            },button) {
                                Icon(if (isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                                    (if (isPinned) "取消置顶" else "置顶")+source.name,
                                    tint=if(isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

internal class FeedState {
    var books by mutableStateOf(emptyList<Book>())
    var page by mutableIntStateOf(0)
    var ended by mutableStateOf(false)
    val scroll=LazyGridState()
}

internal class CatalogPages {
    var section by mutableStateOf("")
    var filters by mutableStateOf(emptyMap<String,String>())
    var expanded by mutableStateOf(true)
    val home=LazyListState()
    private val grids=LinkedHashMap<Pair<String,Map<String,String>>,FeedState>()
    fun grid(key:String,filters:Map<String,String>):FeedState{
        if(grids.size>=8 && (key to filters) !in grids)grids.remove(grids.keys.first())
        return grids.getOrPut(key to filters){FeedState()}
    }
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
    canBack:Boolean=true,
    search: (String) -> Unit,
) {
    val route = data.prefs.chosenRoute(source.id, data.routes)
    if (source.id in data.routes && route == null) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Heading(source.name, "${data.routes.getValue(source.id).size} 条测试线路", back)
            val info=when(source.id) {
                MANWA_ID -> "主站和防走失共用一个书库。选线后可搜索，推荐输入两个字以上。"
                "manwatw-zh-local/zh","manwamh5-zh-local/zh" -> "实验入口，部分网络下可能无法访问列表或正文。"
                JM_ID -> if(data.prefs.jmManual)"点击线路选择可用节点。" else "已启用自动优选。可点击线路查看检测结果或手动选择。"
                else -> "可先一键检测，选定线路后再加载作品。"
            }
            Notice(Icons.Rounded.NetworkCheck, "请先选择线路", info)
            RouteButton(source, data, actions)
        }
        return
    }
    SourceHomePage(source,data,actions,pages,select,back,search,route,canBack)
}

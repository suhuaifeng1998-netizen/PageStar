package org.matane.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import kotlinx.coroutines.*
import org.matane.mobile.*

@Composable
private fun ChipStrip(items:Map<String,String>,chosen:String,choose:(String)->Unit) {
    LazyRow(contentPadding=PaddingValues(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        items(items.keys.toList(),key={it}){ k->
            FilterChip(chosen==k,{choose(k)},{Text(items.getValue(k))})
        }
    }
}

@Composable
private fun Strip(title:String,groups:List<List<Book>>,data:AppState,actions:AppActions,rank:Boolean,
                  select:(Book)->Unit,more:()->Unit) {
    var offset by rememberSaveable(title){mutableIntStateOf(0)}
    val shown=if(rank)groups else groups.drop(offset)+groups.take(offset)
    Row(Modifier.padding(start=16.dp,end=6.dp),verticalAlignment=Alignment.CenterVertically){
        Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,maxLines=1,overflow=TextOverflow.Ellipsis)
        if(!rank && groups.size>4) TextButton({offset=(offset+3)%groups.size}){Text("换一批")}
        TextButton(more){ Text("更多 ›") }
    }
    BoxWithConstraints {
        val columns=coverColumns(maxWidth.value,data.prefs.coverWidth).coerceAtLeast(if(maxWidth<320.dp)2 else 3)
        val width=((maxWidth-20.dp)/columns-12.dp).coerceAtLeast(68.dp)
        key(offset) {
            LazyRow(contentPadding=PaddingValues(horizontal=16.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                itemsIndexed(shown,key={_,group->group.first().id}){ index,group->
                    val book=group.first()
                    Column(Modifier.width(width).clip(RoundedCornerShape(12.dp)).clickable{select(book)}){
                        Box {
                            Cover(book,actions,Modifier.fillMaxWidth(),paid=group.any{it.hasPaidChapters()})
                            if(rank) RankBadge(index)
                        }
                        Text(book.title,Modifier.padding(top=6.dp),style=MaterialTheme.typography.titleSmall,maxLines=2,overflow=TextOverflow.Ellipsis)
                        Caption(if(group.size>1)"${data.sourceName(book)} · ${group.size} 个来源" else data.sourceName(book))
                    }
                }
            }
        }
    }
}

@Composable
internal fun RankBadge(index:Int){
    val color=when(index){0->Color(0xFF99630B);1->Color(0xFF536175);2->Color(0xFF965230);else->Color(0xCC25212E)}
    Text((index+1).toString().padStart(2,'0'),Modifier.background(color,RoundedCornerShape(bottomEnd=10.dp))
        .padding(horizontal=8.dp,vertical=4.dp),color=Color.White,style=MaterialTheme.typography.labelLarge)
}

@Composable
private fun Placeholder(){
    Row(Modifier.fillMaxWidth().padding(16.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)){
        repeat(3){Box(Modifier.weight(1f).height(142.dp).background(MaterialTheme.colorScheme.surfaceVariant,RoundedCornerShape(12.dp)))}
    }
}

@Composable
private fun FeedRow(source:Source,link:ShelfLink,data:AppState,actions:AppActions,refresh:Int,select:(Book)->Unit,more:()->Unit){
    var books by remember{mutableStateOf<List<Book>?>(null)}
    var failed by remember {mutableStateOf(false)}
    var retry by remember{mutableIntStateOf(0)}
    LaunchedEffect(refresh,retry){
        failed=false
        try{books=actions.feed(source,link,1,emptyMap(),refresh>0||retry>0).items}
        catch(e:CancellationException){throw e}
        catch(_:Exception){failed=true}
    }
    if(failed)TextButton({retry++},Modifier.padding(start=10.dp)){Text("${link.label}加载失败 · 重试")}
    else if(books==null)Placeholder()
    val list=books.orEmpty()
    if(list.isNotEmpty())Strip(link.label,list.take(link.limit).map{listOf(it)},data,actions,link.kind=="rank",select,more)
    else if(books!=null && !failed && actions.sections(source).size==1)
        Notice(Icons.Rounded.Search,"暂时没有作品","可以直接在此来源搜索。","刷新"){retry++}
}

@Composable
internal fun SourceHomePage(source:Source,data:AppState,actions:AppActions,pages:CatalogPages,select:(Book)->Unit,
                            back:()->Unit,search:(String)->Unit,route:String?,canBack:Boolean){
    val links=actions.sections(source)
    val facets=actions.facets(source)
    val tabs=linkedMapOf("" to "推荐","latest" to "更新","rank" to "排行","category" to "分类")
        .filterKeys{kind->kind.isEmpty() || links.any{it.kind==kind}}
    val active=links.find{it.key==pages.section}
    var refresh by remember{mutableIntStateOf(0)}
    fun up(){if(active==null)back() else pages.section=""}
    BackHandler(LocalHomeActive.current && canBack && active!=null){up()}
    Column(Modifier.fillMaxSize()){
        Heading(source.name,route,::up){
            RouteButton(source,data,actions)
            if(links.isNotEmpty())IconButton({ refresh++ }){Icon(Icons.Rounded.Refresh,"刷新当前栏目")}
        }
        SearchEntry("在此来源搜索书名或作者"){search("")}
        if(links.isEmpty()){
            Notice(Icons.Rounded.Search,"站内搜索","该来源暂未提供可用的浏览栏目。")
            return@Column
        }
        if(tabs.size>1)Row(Modifier.fillMaxWidth().padding(horizontal=12.dp)){
            tabs.forEach{(kind,label)->
                val selected=(active?.kind?.takeUnless{it=="home"}?:"")==kind
                Tab(selected,{pages.section=if(kind=="")"" else links.first{it.kind==kind}.key},Modifier.weight(1f)){
                    Text(label,Modifier.padding(vertical=11.dp),color=if(selected)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    Box(Modifier.width(24.dp).height(3.dp).background(if(selected)MaterialTheme.colorScheme.primary else Color.Transparent,RoundedCornerShape(4.dp)))
                }
            }
        }
        if(active==null){
            LazyColumn(state=pages.home,contentPadding=PaddingValues(bottom=20.dp)){
                items(links,key=ShelfLink::key){link->
                    FeedRow(source,link,data,actions,refresh,select){pages.section=link.key}
                }
            }
        }else{
            val peers=links.filter{it.kind==active.kind}
            if(peers.size>1)ChipStrip(peers.associate{it.key to it.label},active.key){pages.section=it}
            else if(active.kind=="home" || active.kind=="rank" || tabs.size==1) Caption(active.label,Modifier.padding(16.dp))
            if(active.kind=="category" && facets.isNotEmpty()){
                Row(Modifier.fillMaxWidth().clickable{pages.expanded=!pages.expanded}.padding(start=16.dp),verticalAlignment=Alignment.CenterVertically){
                    val summary=facets.mapNotNull{it.values[pages.filters[it.key]]}.joinToString(" · ")
                    Text((if(pages.expanded)"收起筛选" else "筛选")+"  "+summary,Modifier.weight(1f),maxLines=1,overflow=TextOverflow.Ellipsis)
                    TextButton({pages.filters=emptyMap()}){Text("重置")}
                }
                if(pages.expanded)Column(Modifier.heightIn(max=158.dp).verticalScroll(rememberScrollState())){
                    facets.forEach{facet->
                        ChipStrip(mapOf("" to "全部${facet.title}")+facet.values,pages.filters[facet.key].orEmpty()){
                            pages.filters=if(it.isEmpty())pages.filters-facet.key else pages.filters+(facet.key to it)
                        }
                    }
                }
            }
            val filters=if(active.kind=="category")pages.filters else emptyMap()
            key(active.key,filters){
                val state=pages.grid(active.key,filters)
                FeedGrid(source,active,filters,state,data,actions,refresh,select)
            }
        }
    }
}

@Composable
private fun FeedGrid(source:Source,link:ShelfLink,filters:Map<String,String>,state:FeedState,data:AppState,actions:AppActions,refresh:Int,select:(Book)->Unit){
    var request by remember{mutableIntStateOf(if(state.books.isEmpty())1 else 0)}
    var failure by remember{mutableIntStateOf(0)}
    LaunchedEffect(refresh){if(refresh>0)request=1}
    LaunchedEffect(request,refresh){
        if(request==0)return@LaunchedEffect
        val number=request
        try{
            val batch=actions.feed(source,link,number,filters,refresh>0 && number==1 || failure!=0)
            val previous=if(number==1)emptyList() else state.books
            val merged=(previous+batch.items).distinctBy(Book::id)
            state.ended=!batch.more || merged.size==previous.size
            state.books=merged
            state.page=number
            failure=0
            if(number==1)state.scroll.scrollToItem(0)
        }catch(e:CancellationException){throw e}
        catch(_:Exception){failure=number}
        request=0
    }
    BookGrid(state.books.map{listOf(it)},data,actions,select,grid=state.scroll,ranked=link.kind=="rank"){
        Box(Modifier.fillMaxWidth().padding(12.dp),contentAlignment=Alignment.Center){
            when{
                request>0->CircularProgressIndicator()
                failure>0->TextButton({request=failure}){Text("加载失败，重试")}
                state.books.isEmpty()->Caption("暂无作品，试试其他条件")
                state.ended->Caption("已显示全部作品")
                else->{
                    OutlinedButton({request=state.page+1}){Text("加载更多")}
                    LaunchedEffect(state.page){request=state.page+1}
                }
            }
        }
    }
}

@Composable
internal fun BrowseRoot(data:AppState,actions:AppActions,active:String?,select:(Book)->Unit,open:(Source)->Unit,search:(Source)->Unit,global:()->Unit={}) {
    val prefs=data.prefs
    var discovery by remember(prefs.discoverFirst){mutableStateOf(prefs.discoverFirst)}
    Column(Modifier.fillMaxSize()){
        @Composable fun navigation(){
            ChipStrip(mapOf("sources" to "漫画源","discover" to "发现"),if(discovery)"discover" else "sources"){
                discovery=it=="discover"
                actions.settings(prefs.copy(discoverFirst=discovery))
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()){
            if(maxWidth>=640.dp)Row(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
                Box(Modifier.width(236.dp)){navigation()}
                Box(Modifier.weight(1f)){SearchEntry("搜索漫画名、作者或编号",global)}
            }else Column{
                navigation()
                SearchEntry("搜索漫画名、作者或编号",global)
            }
        }
        if(!discovery)Sources(data,actions,active,open,search)
        else key(data.sources,prefs.discoveryExcluded,prefs.selectedRoutes){ Discover(data,actions,select) }
    }
}

@Composable
private fun Discover(data:AppState,actions:AppActions,select:(Book)->Unit){
    val prefs=data.prefs
    val available=data.sources.filter{data.searchable(it) && actions.sections(it).isNotEmpty()}
        .sortedBy{prefs.pinnedSources.indexOf(it.id).takeIf{n->n>=0}?:Int.MAX_VALUE}
    val sources=available.filterNot{it.id in prefs.discoveryExcluded}
    var dialog by rememberSaveable{mutableStateOf(false)}
    if(dialog)AlertDialog(onDismissRequest={dialog=false},title={Text("参与推荐的来源")},text={
        LazyColumn{
            items(available,key=Source::id){ source->
                val enabled=source in sources
                Row(Modifier.fillMaxWidth().clickable{
                    val ids=prefs.discoveryExcluded
                    actions.settings(prefs.copy(discoveryExcluded=if(enabled)ids+source.id else ids-source.id))
                },verticalAlignment=Alignment.CenterVertically){
                    Checkbox(enabled,null,Modifier.padding(12.dp))
                    Text(source.name,Modifier.weight(1f))
                }
            }
        }
    },confirmButton={TextButton({dialog=false}){Text("完成")}})
    var refresh by remember{mutableIntStateOf(0)}
    var more by rememberSaveable{mutableStateOf("")}
    var choices by remember(sources){mutableStateOf(emptyList<Book>())}
    val list=rememberLazyListState()
    val key=sources.map{it.id to prefs.selectedRoutes[it.id]}
    val results=remember(key,refresh){mutableStateMapOf<String,List<Book>>()}
    var done by remember(key,refresh){mutableIntStateOf(0)}
    var failed by remember(key,refresh){mutableIntStateOf(0)}
    val tasks=sources.flatMap { s->
        val links=actions.sections(s)
        listOfNotNull(links.firstOrNull(),links.firstOrNull{it.kind=="latest"},links.firstOrNull{it.kind=="rank"})
            .distinctBy{it.key}.map{s to it}
    }
    LaunchedEffect(key,refresh){
        tasks.map{(source,link)->launch{
            val name=source.id+"|"+link.key
            try{
                val batch=actions.feed(source,link,1,emptyMap(),refresh>0)
                results[name]=batch.items.take(link.limit)
            }catch(e:CancellationException){throw e}
            catch(_:Exception){failed++}
            done++
        }}.joinAll()
    }
    val groups by produceState<Map<String,List<List<Book>>>>(emptyMap(),key,done,refresh) {
        val snapshot=results.toMap()
        if(done<tasks.size)delay(25)
        value=withContext(Dispatchers.Default){
            groupedFeeds(tasks,snapshot)
        }
    }
    fun choose(b:Book){
        val group=groups.values.asSequence().flatten().flatten().filter{editionKey(it.title)==editionKey(b.title)}.distinctBy{it.sourceId}.toList()
        if(group.size<2)select(b) else choices=group
    }
    if(choices.isNotEmpty())AlertDialog(onDismissRequest={choices=emptyList()},title={Text("选择来源")},text={
        LazyColumn{items(choices){b->TextButton({choices=emptyList();select(b)}){Text(data.sourceName(b)+if(b.hasPaidChapters())" · 含付费" else "")}}}
    },confirmButton={TextButton({choices=emptyList()}){Text("取消")}})
    BackHandler(LocalHomeActive.current && more.isNotEmpty()){more=""}
    Column(Modifier.fillMaxSize()){
        Heading(more.ifEmpty{"发现"},if(tasks.isEmpty())null else if(done<tasks.size)"已加载 $done / ${tasks.size}" else "${sources.size} 个来源"+if(failed>0)" · $failed 栏加载失败" else "",
            if(more.isEmpty())null else {{more=""}}){
            IconButton({dialog=true}){Icon(Icons.Rounded.Tune,"选择推荐来源")}
            IconButton({refresh++}){Icon(Icons.Rounded.Refresh,"刷新推荐")}
        }
        if(more.isNotEmpty()) BookGrid(groups[more].orEmpty(),data,actions,::choose)
        else if(groups.isEmpty() && done==tasks.size && results.values.all{it.isEmpty()}) Notice(Icons.Rounded.Explore,"暂无推荐","检查参与推荐的来源和已选线路。","选择来源"){dialog=true}
        else LazyColumn(state=list,contentPadding=PaddingValues(bottom=24.dp)){
            if(groups.isEmpty()) item{Placeholder()}
            items(groups.keys.toList(),key={it}){label->
                Strip(label,groups.getValue(label).take(18),data,actions,false,::choose){more=label}
            }
        }
    }
}


internal fun groupedFeeds(tasks:List<Pair<Source,ShelfLink>>,results:Map<String,List<Book>>):Map<String,List<List<Book>>> {
        val output=linkedMapOf<String,List<List<Book>>>()
        fun collect(label:String,filter:(ShelfLink,Book)->Boolean){
            val sets=tasks.map{(s,link)->results[s.id+"|"+link.key].orEmpty().filter{filter(link,it)}}
            val books=(0 until (sets.maxOfOrNull{it.size}?:0)).flatMap{index->sets.mapNotNull{it.getOrNull(index)}}
            if(books.isNotEmpty())output[label]=groupSearchResults(books).map{group->group.distinctBy{it.sourceId}}
        }
        collect("精选推荐"){_,_->true}
        collect("最近更新"){link,_->link.kind=="latest"}
        collect("各站人气"){link,_->link.kind=="rank"}
        for(tag in listOf("韩漫","日漫","国漫","条漫","恋爱","冒险","奇幻","校园","悬疑")){
            collect(tag){_,book->book.category?.contains(tag)==true}
        }
        return output
    }

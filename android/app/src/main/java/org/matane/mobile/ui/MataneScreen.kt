package org.matane.mobile.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.lifecycle.viewmodel.compose.viewModel
import org.matane.mobile.*
import org.matane.mobile.engine.hash

private enum class Tab(val label: String, val icon: ImageVector) {
    Shelf("书架", Icons.AutoMirrored.Rounded.MenuBook),
    Browse("浏览", Icons.Rounded.Explore),
    Mine("我的", Icons.Rounded.Person),
}

internal enum class Section(val label: String, val icon: ImageVector) {
    History("阅读历史", Icons.Rounded.History),
    Downloads("下载管理", Icons.Rounded.Download),
    Settings("设置", Icons.Rounded.Settings),
}

private val selectedBookSaver = listSaver<Book?, String>(
    save = { b -> if (b == null) emptyList() else listOf(b.sourceId, b.url, b.title, b.cover, b.author) },
    restore = { Book(it[0], it[1], it[2], it[3], it[4]) },
)

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

@Composable
private fun currentHinge(insets: WindowInsets): Hinge? {
    val activity = LocalContext.current.activity() ?: return null
    val density = LocalDensity.current
    val fold by produceState<FoldingFeature?>(null, activity) {
        WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).collect { info ->
            value = info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull { it.isSeparating }
        }
    }
    val feature = fold ?: return null
    val rect = feature.bounds
    return if (feature.orientation == FoldingFeature.Orientation.VERTICAL) {
        val left = insets.getLeft(density, LayoutDirection.Ltr)
        Hinge(true, (rect.left - left) / density.density, (rect.right - left) / density.density)
    } else {
        val top = insets.getTop(density)
        Hinge(false, (rect.top - top) / density.density, (rect.bottom - top) / density.density)
    }
}

internal val LocalBookHinge=compositionLocalOf<Hinge?>{null}
internal val LocalHomeActive = compositionLocalOf { true }

@Composable
fun MataneScreen(state: AppState, actions: AppActions, active: Boolean = true) {
    CompositionLocalProvider(LocalHomeActive provides active) { Home(state, actions) }
}

@Composable
private fun Home(state: AppState, actions: AppActions) {
    var tab by rememberSaveable { mutableStateOf(Tab.Shelf) }
    var privateOpen by remember { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var section by rememberSaveable { mutableStateOf<Section?>(null) }
    var selected by rememberSaveable(stateSaver = selectedBookSaver) { mutableStateOf<Book?>(null) }
    var sourceId by rememberSaveable { mutableStateOf<String?>(null) }
    val holder = rememberSaveableStateHolder()
    val visible = remember(state.sources, state.prefs.adult) {
        state.sources.filter { state.prefs.adult || !it.adult }
    }
    val hidden = remember(state.sources, state.prefs.adult) {
        if (state.prefs.adult) emptySet() else state.sources.filter(Source::adult).map(Source::id).toSet()
    }
    val shelf = remember(state.shelf, hidden) { state.shelf.filterNot { it.book.sourceId in hidden } }
    val downloads = remember(state.downloads, hidden) { state.downloads.filterNot { it.book.sourceId in hidden } }
    val results = remember(state.results, hidden) { state.results.filterNot { it.sourceId in hidden } }
    val privateIds = remember(shelf) { shelf.filter { it.privateShelf }.mapTo(hashSetOf()) { it.book.id } }
    val privateKeys = remember(privateIds) { privateIds.mapTo(hashSetOf()) { it.toByteArray().hash() } }
    val data = state.copy(sources = visible, shelf = shelf.filterNot { it.privateShelf },
        downloads = downloads.filterNot { it.book.id in privateIds }, results = results,
        bookCaches = state.bookCaches.map { if(it.key in privateKeys) it.copy(title="",sourceId="") else it })
    val chosen = selected?.takeUnless { it.sourceId in hidden || it.id in privateIds && !privateOpen && tab==Tab.Shelf }
    val source = visible.find { it.id == sourceId }
    if (LocalHomeActive.current && source?.id==JM_ID && !searchOpen && chosen==null && tab==Tab.Browse)
        AutoRoutes(data,actions)
    val catalog = viewModel<CatalogSession>()
    fun switch(target: Tab) {
        if(searchOpen) actions.stopSearch()
        privateOpen=false
        searchOpen=false
        selected = null
        section = null
        sourceId = null
        tab = target
    }
    fun back() {
        when {
            selected != null -> selected = null
            searchOpen -> { actions.stopSearch(); searchOpen=false }
            privateOpen -> privateOpen=false
            section != null -> section = null
            sourceId != null -> sourceId = null
            else -> switch(Tab.Shelf)
        }
    }
    fun personal(target: Section) {
        switch(Tab.Mine)
        section = target
    }
    fun startSearch(target:Source?=null){
        if(tab!=Tab.Browse)switch(Tab.Browse)
        selected=null
        searchOpen=true
        actions.search("",target)
    }
    fun select(book: Book) { selected = book }
    BackHandler(LocalHomeActive.current && (chosen != null || privateOpen || searchOpen || section != null || source != null || tab != Tab.Shelf), ::back)
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.error) {
        state.error?.let {
            snackbar.showSnackbar(it, "知道了", duration = SnackbarDuration.Short)
            actions.dismissError()
        }
    }
    val shelfData=if(privateOpen)data.copy(shelf=shelf.filter{it.privateShelf}) else data
    val safe = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val hinge = currentHinge(safe)
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            if(tab==Tab.Shelf && chosen==null && shelfData.shelf.any { it.favorite }) {
                Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(safe).background(shelfTint()))
            }
        }
        BoxWithConstraints(Modifier.windowInsetsPadding(safe)) {
            val layout = paneLayout(maxWidth.value, maxHeight.value, hinge)
            val personalSection = section?.takeIf { tab == Tab.Mine }
            val catalogSource = source?.takeIf { tab == Tab.Browse && !searchOpen }
            val nested = personalSection != null || catalogSource != null
            val split = layout.split && (nested || chosen!=null)
            @Composable fun personalPage(target: Section) {
                holder.SaveableStateProvider("personal-${target.name}") {
                    PersonalPage(target, data, actions, ::back, ::select)
                }
            }
            @Composable fun sourcePage(target: Source) {
                val catalogKey = "catalog-${target.id}-${data.prefs.selectedRoutes[target.id]}"
                holder.SaveableStateProvider(catalogKey) {
                    val pages = remember(catalogKey) { catalog.open(catalogKey) }
                    SourceBooks(target, data, actions, ::back, ::select, pages,chosen==null) { _ ->
                        startSearch(target)
                    }
                }
            }
            @Composable fun destination() {
                holder.SaveableStateProvider(tab.name) {
                    when (tab) {
                        Tab.Shelf -> key(privateOpen) {
                            Shelf(shelfData,actions,::select,{startSearch()},privateOpen){
                                selected=null
                                privateOpen=!privateOpen
                            }
                        }
                        Tab.Browse -> if(searchOpen) Search(data,actions,::select,::back)
                            else BrowseRoot(data,actions,sourceId,::select,open={sourceId=it.id},search={startSearch(it)},global={startSearch()})
                        Tab.Mine -> Profile(data, actions, section, ::personal)
                    }
                }
            }
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.weight(1f)) {
                    if (layout.rail) MainRail(tab, state.prefs.incognito, ::switch)
                    Box(Modifier.weight(1f).fillMaxHeight().imePadding()) {
                        // Give every live page a stable composition slot. Reparenting it into a
                        // Row/Column on resize would create a new registry before the old one saves.
                        val extent = if(split && nested && chosen==null && hinge==null)
                            layout.primaryExtent.coerceAtMost(416f).dp else layout.primaryExtent.dp
                        val gap = layout.gap.dp
                        val primary = when {
                            !split -> Modifier.fillMaxSize()
                            layout.verticalStack -> Modifier.fillMaxWidth().height(extent)
                            else -> Modifier.fillMaxHeight().width(extent)
                        }
                        val secondary = Modifier.fillMaxSize().then(
                            if (layout.verticalStack) Modifier.padding(top = extent + gap)
                            else Modifier.padding(start = extent + gap),
                        )
                        if (split) {
                            val divider = if (layout.verticalStack) {
                                Modifier.offset(y = extent).fillMaxWidth().height(gap)
                            } else {
                                Modifier.offset(x = extent).fillMaxHeight().width(gap)
                            }
                            Spacer(divider.background(MaterialTheme.colorScheme.outlineVariant))
                        }
                        val showRoot = if (split) !nested || chosen == null else !nested && chosen == null
                        if(showRoot)Box(primary){
                            val inset=if(layout.rail)RailWidth.toFloat() else 0f
                            val fold=hinge?.takeIf{it.vertical && !split}?.let{it.copy(start=it.start-inset,end=it.end-inset)}
                            CompositionLocalProvider(LocalBookHinge provides fold){destination()}
                        }
                        if (nested && (split || chosen == null)) {
                            Box(if (chosen == null) secondary else primary) {
                                if (personalSection != null) personalPage(personalSection)
                                if (catalogSource != null) sourcePage(catalogSource)
                            }
                        }
                        if (chosen != null) Box(secondary) {
                            key(chosen.id) { DetailsPage(chosen, data.copy(shelf=shelf,downloads=downloads), actions, ::back, ::select) }
                        }
                    }
                }
                if (!layout.rail && (split || (chosen == null && section == null && source == null))) {
                    NavigationBar(windowInsets = WindowInsets(0)) {
                        Tab.entries.forEach { item ->
                            NavigationBarItem(
                                tab == item, { switch(item) },
                                icon = { TabIcon(item, state.prefs.incognito, true) },
                                label = { Text(item.label, maxLines = 1) },
                            )
                        }
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).imePadding())
        }
    }
}

@Composable
private fun TabIcon(item: Tab, privateMode: Boolean, labelled: Boolean) {
    if (item == Tab.Mine && privateMode) {
        Icon(Icons.Rounded.VisibilityOff, "无痕阅读已开启")
    } else Icon(item.icon, if (labelled) null else item.label,Modifier.size(if(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp>=600)28.dp else 24.dp))
}

@Composable
private fun MainRail(tab: Tab, privateMode: Boolean, switch: (Tab) -> Unit) {
    BoxWithConstraints(Modifier.width(RailWidth.dp).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        val labels = maxHeight >= 400.dp
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if(labels)20.dp else 4.dp,Alignment.CenterVertically),
        ) {
            Tab.entries.forEach { item ->
                NavigationRailItem(
                    tab == item, { switch(item) }, icon = { TabIcon(item, privateMode, labels) },
                    label = if (labels) ({ Text(item.label) }) else null,
                )
            }
        }
    }
}

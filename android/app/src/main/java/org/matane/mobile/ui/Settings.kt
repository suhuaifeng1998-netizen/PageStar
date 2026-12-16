package org.matane.mobile.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.matane.mobile.*

@Composable
private fun Label(title: String) {
    Text(
        title, Modifier.padding(start = 18.dp, top = 18.dp, bottom = 6.dp),
        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(
    title: String, active: T, options: List<Pair<T, String>>, enabled: Boolean = true,
    tag: String? = null, set: (T) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, label) ->
                FilterChip(
                    active == value, { set(value) }, { Text(label) }, enabled = enabled,
                    modifier = if (tag != null) Modifier.testTag("$tag-$value") else Modifier,
                )
            }
        }
    }
}

private val preloadOptions = listOf(0 to "关闭", 5 to "5 页", 10 to "10 页", 20 to "20 页")

@Composable
private fun BookCacheRow(book: BookCache, source: String?, enabled: Boolean, clear: () -> Unit) {
    val size = Formatter.formatShortFileSize(LocalContext.current, book.bytes)
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(book.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!source.isNullOrBlank()) Caption(source)
            Caption("$size · ${book.pages} 页 · ${book.covers} 张封面", lines = 2)
        }
        IconButton(
            onClick = clear, enabled = enabled, modifier = Modifier.testTag("clear-cache-${book.key}"),
        ) {
            Icon(Icons.Rounded.DeleteOutline, "清理${book.title}的缓存", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun CacheOverview(data: AppState, size: String) {
    val limit = data.prefs.cacheMb * 1024L * 1024L
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("已用 $size", style = MaterialTheme.typography.titleLarge)
            if (limit > 0) {
                LinearProgressIndicator(
                    progress = { (data.cacheBytes.toFloat() / limit).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text("漫画 ${data.cachedPages} 页 · 封面 ${data.cachedCovers} 张", style = MaterialTheme.typography.bodyMedium)
            Text(
                "已缓存的页面可以离线重看。未缓存的页面仍需联网加载。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CacheDirectory(path: String) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("缓存目录", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            TextButton(
                enabled = path.isNotBlank(),
                onClick = {
                    val copied = runCatching {
                        val clipboard = checkNotNull(context.getSystemService(ClipboardManager::class.java))
                        clipboard.setPrimaryClip(ClipData.newPlainText("漫画缓存目录", path))
                    }.isSuccess
                    if (!copied || Build.VERSION.SDK_INT < 33) {
                        val message = if (copied) "已复制缓存路径" else "无法复制路径"
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    }
                },
            ) {
                Icon(Icons.Rounded.ContentCopy, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("复制路径")
            }
        }
        Text(path.ifBlank { "正在读取目录…" }, style = MaterialTheme.typography.bodyMedium)
        Text(
            "这是应用私有目录，普通文件管理器通常无法访问。",
            Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Toggle(title: String, hint: String, checked: Boolean, set: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { set(!checked) }.padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Caption(hint, lines = 3)
        }
        Switch(checked, null)
    }
}

@Composable
internal fun Settings(data: AppState, actions: AppActions) {
    var showSources by rememberSaveable { mutableStateOf(false) }
    if(showSources) SourceCenter(data,actions){showSources=false}
    val prefs = data.prefs
    val reader = prefs.reader
    val context = LocalContext.current
    val cacheSize = Formatter.formatShortFileSize(context, data.cacheBytes)
    val document = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) actions.installUpdates(uri)
    }
    val canClear = !data.cacheBusy && (data.cacheBytes > 0 || data.cachedPages > 0 || data.cachedCovers > 0)
    var clear by rememberSaveable(canClear) { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable(canClear) { mutableStateOf<String?>(null) }
    var query by remember(prefs.incognito, prefs.adult) { mutableStateOf("") }
    val sourceNames = remember(data.sources) { data.sources.associate { it.id to it.name } }
    // Redact before filtering so a hidden title cannot be recovered through search or confirmation.
    val caches = remember(data.bookCaches, sourceNames, prefs.incognito, expanded) {
        if (!expanded) emptyList() else data.bookCaches.map { book ->
            if (book.key == "legacy" || (!prefs.incognito && book.title.isNotBlank() &&
                    (book.sourceId.isBlank() || book.sourceId in sourceNames))) book
            else book.copy(title = "未标记漫画 · ${book.key.take(6)}", sourceId = "")
        }
    }
    val matches = remember(caches, query) { caches.filter { it.title.contains(query.trim(), ignoreCase = true) } }
    val sources = data.sources.filter { it.id in data.routes }
    LazyColumn(Modifier.testTag("settings-list"), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { org.matane.mobile.update.UpdateEntry() }
        item { Label("外观") }
        item {
            Choice("主题", prefs.theme, listOf(
                ThemeChoice.SYSTEM to "跟随系统", ThemeChoice.LIGHT to "浅色", ThemeChoice.DARK to "深色",
            )) { actions.settings(prefs.copy(theme = it)) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Toggle("动态配色", "使用系统从壁纸中提取的颜色", prefs.dynamicColor) {
                    actions.settings(prefs.copy(dynamicColor = it))
                }
            }
            Choice("封面大小", prefs.coverWidth, listOf(84 to "小", 116 to "中", 156 to "大")) {
                actions.settings(prefs.copy(coverWidth = it))
            }
            if (LocalConfiguration.current.smallestScreenWidthDp >= 600) {
                Choice("大屏方向", prefs.tabletOrientation, listOf(
                    TabletOrientation.SYSTEM to "自动", TabletOrientation.PORTRAIT to "竖屏",
                    TabletOrientation.LANDSCAPE to "横屏",
                )) { actions.settings(prefs.copy(tabletOrientation = it)) }
            }
        }
        item { Label("阅读") }
        item {
            Choice("默认阅读模式", reader.mode, listOf(
                ReadingMode.AUTO to "自动", ReadingMode.SINGLE to "单页", ReadingMode.DOUBLE to "双页", ReadingMode.WEBTOON to "条漫",
            )) { actions.settings(prefs.copy(reader = reader.copy(mode = it))) }
            Choice("翻页方向", reader.rtl, listOf(false to "从左到右", true to "从右到左")) {
                actions.settings(prefs.copy(reader = reader.copy(rtl = it)))
            }
            Choice("默认阅读画质", reader.pageWidth, pageWidths) {
                actions.settings(prefs.copy(reader=reader.copy(pageWidth=it)))
            }
            Toggle("横向翻页动画","左右滑动时跟随手指移动，松手后翻页或回弹",reader.animateTurns) {
                actions.settings(prefs.copy(reader=reader.copy(animateTurns=it)))
            }
            Toggle("音量键翻页", "阅读时使用音量键切换页面", prefs.volumeKeys) {
                actions.settings(prefs.copy(volumeKeys = it))
            }
            Toggle("无痕阅读", "暂停记录阅读进度和搜索历史。图片仍会缓存，缓存列表会隐藏书名。", prefs.incognito) {
                actions.settings(prefs.copy(incognito = it))
            }
        }
        item {
            Choice("Wi-Fi 预加载", prefs.wifiPreload, preloadOptions, tag = "preload-wifi") {
                actions.settings(prefs.copy(wifiPreload = it))
            }
        }
        item {
            Choice("移动网络预加载", prefs.mobilePreload, preloadOptions, tag = "preload-mobile") {
                actions.settings(prefs.copy(mobilePreload = it))
            }
            Text(
                "优先加载当前页，再提前缓存后续页面。关闭预加载可以节省流量。",
                Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            Label("来源")
            Entry("漫画源管理","快速检测、深度试读、JSON 与订阅",{showSources=true},{Icon(Icons.Rounded.Tune,null)})
            Entry(
                "从文件更新漫画源", "仅接受由作者签名且通过安卓实测的漫画源更新包。",
                {
                    try {
                        document.launch(arrayOf("*/*"))
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(context, "设备没有可用的文件选择器", Toast.LENGTH_SHORT).show()
                    }
                },
                { Icon(Icons.Rounded.FolderOpen, null) },
            )
        }
        items(sources, key = Source::id) { source ->
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(source.name, style = MaterialTheme.typography.titleSmall)
                    Caption(prefs.chosenRoute(source.id, data.routes) ?: "${data.routes[source.id]?.size} 条测试线路 · 点击选线")
                }
                RouteButton(source, data, actions)
            }
        }
        item {
            var cleared by remember { mutableStateOf(false) }
            TextButton({actions.clearDiscovery();cleared=true},Modifier.padding(horizontal=12.dp)){
                Text(if(cleared)"首页列表缓存已清理" else "清理首页列表缓存")
            }
        }
        item {
            Toggle("自动追踪书架更新","每天联网检查一次。无痕阅读时暂停，隐私分组只在组内手动检查。",prefs.trackUpdates) {
                actions.settings(prefs.copy(trackUpdates=it))
            }
        }
        item { Label("漫画缓存") }
        item { CacheOverview(data, cacheSize) }
        item {
            Choice(
                "缓存容量上限", prefs.cacheMb,
                listOf(0 to "不限容量", 256 to "256 MB", 512 to "512 MB", 1024 to "1 GB"),
                enabled = !data.cacheBusy,
            ) { actions.settings(prefs.copy(cacheMb = it)) }
            Text(
                "书架和隐私分组的缓存自动保留。其他漫画页和封面从最后访问起保留 48 小时，达到容量上限时可能提前清理。下载文件单独保存。",
                Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item { CacheDirectory(data.cachePath) }
        item {
            FilledTonalButton(
                onClick = { clear = true }, enabled = canClear,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Icon(Icons.Rounded.CleaningServices, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (data.cacheBusy) "正在清理…" else "清理缓存")
            }
        }
        if (data.bookCaches.isNotEmpty()) {
            item {
                Entry(
                    "按漫画管理缓存", "共 ${data.bookCaches.size} 组，按占用空间从大到小排列",
                    { expanded = !expanded; query = "" }, { Icon(Icons.Rounded.FolderOpen, null) },
                    trailing = { Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null) },
                )
            }
            if (expanded) {
                if (caches.size > 8 || query.isNotEmpty()) {
                    item { QueryField(query, "筛选漫画名称", { query = it }) }
                }
                if (matches.isEmpty()) item { Caption("没有匹配的漫画", Modifier.padding(16.dp)) }
                items(matches, key = { "cache-${it.key}" }) { book ->
                    BookCacheRow(book, sourceNames[book.sourceId], canClear) { pending = book.key }
                }
            }
        }
    }
    if(clear && canClear){
        var keep by rememberSaveable{mutableStateOf(true)}
        AlertDialog(onDismissRequest={clear=false},title={Text("清理漫画缓存？")},text={
            Column{
                Text("当前缓存 $cacheSize。阅读进度和已下载的章节不受影响。")
                Row(Modifier.fillMaxWidth().clickable{keep=!keep},verticalAlignment=Alignment.CenterVertically){
                    Checkbox(keep,{keep=it})
                    Text("保留书架和隐私分组缓存")
                }
                if(!keep)Text("将同时清理收藏作品的缓存。",color=MaterialTheme.colorScheme.error)
            }
        },confirmButton={TextButton({clear=false;actions.clearCache(keep)}){Text("清理")}},
          dismissButton={TextButton({clear=false}){Text("取消")}})
    }
    if (canClear && pending != null) caches.firstOrNull { it.key == pending }?.let { book ->
        val size = Formatter.formatShortFileSize(context, book.bytes)
        Confirm(
            "清理此项缓存？",
            "将清理“${book.title}”约 $size 的缓存。其他漫画、书架、阅读进度和已下载的章节会保留。",
            "清理", { pending = null }, { actions.clearBookCache(book.key) },
        )
    }
}


package org.matane.mobile.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.matane.mobile.*
import org.matane.mobile.routes.*
import org.matane.mobile.providers.*
import org.matane.mobile.engine.SourceEngine
import kotlinx.coroutines.*

private fun routeLabel(host: String) = when (host) {
    "18comic.vip" -> "国际"
    "jmcomic-zzz.one" -> "东南亚 1"
    "jmcomic-zzz.org" -> "东南亚 2"
    "manwauc.cc" -> "主站"
    "manwaue.cc" -> "防走失"
    "manwa.me" -> "漫蛙 AI"
    "www.manwatw.cc" -> "TW"
    "www.manwamh5.com" -> "漫画"
    else -> if (host in JmConfig.hosts) "API" else "线路"
}

private fun applyBest(scan:Scan, prefs:Preferences, actions:AppActions) {
    if(prefs.jmManual)return
    val current=prefs.selectedRoutes[JM_ID]
    val winner=scan.preferred(current) ?: return
    if(winner!=current)actions.useAutoRoute(winner)
}

// Re-probe only while browsing this catalog. A reader or detail screen keeps its route.
@Composable
internal fun AutoRoutes(data:AppState,actions:AppActions){
    val hosts=data.routes[JM_ID].orEmpty()
    if(hosts.isEmpty() || data.prefs.jmManual)return
    val monitor=viewModel<RouteMonitor>(key="monitor-$JM_ID")
    val latest by rememberUpdatedState(data.prefs)
    val manager=requireNotNull(LocalContext.current.getSystemService(ConnectivityManager::class.java))
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    DisposableEffect(manager,lifecycle,hosts){
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
        var pending:Job?=null
        var resumed=false
        var last:String?=null
        fun schedule(force:Boolean=false){
            if(!resumed)return
            val n=manager.activeNetwork
            val caps=n?.let(manager::getNetworkCapabilities)
            val signature="$n/${caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN)}/${n?.let(manager::getLinkProperties)?.dnsServers}"
            if(!force && last==signature)return
            last=signature
            monitor.invalidate()
            pending?.cancel()
            if(n==null)return
            pending=scope.launch{
                delay(350)
                if(!latest.jmManual && !monitor.state.value.running){
                    monitor.start(hosts,finished={scan->
                        if(manager.activeNetwork==n && resumed)applyBest(scan,latest,actions)
                    })
                }
            }
        }
        val callback=object:ConnectivityManager.NetworkCallback(){
            override fun onAvailable(network:Network){scope.launch{schedule()}}
            override fun onLost(network:Network){scope.launch{schedule()}}
            override fun onCapabilitiesChanged(network:Network, caps:NetworkCapabilities){scope.launch{schedule()}}
            override fun onLinkPropertiesChanged(network:Network, links:android.net.LinkProperties){scope.launch{schedule()}}
        }
        val observer=LifecycleEventObserver{_,event->
            when(event){
                Lifecycle.Event.ON_RESUME->{resumed=true;schedule(true)}
                Lifecycle.Event.ON_PAUSE->{resumed=false;pending?.cancel();monitor.stop()}
                else->Unit
            }
        }
        manager.registerDefaultNetworkCallback(callback)
        lifecycle.addObserver(observer)
        onDispose{
            resumed=false
            lifecycle.removeObserver(observer)
            manager.unregisterNetworkCallback(callback)
            scope.cancel()
            monitor.stop()
        }
    }
}

@Composable
internal fun RouteButton(source: Source, data: AppState, actions: AppActions) {
    val hosts = data.routes[source.id].orEmpty()
    if (hosts.isEmpty()) return
    var open by rememberSaveable(source.id) { mutableStateOf(false) }
    TextButton({ open = true }, modifier = Modifier.testTag("routes-${source.id}")) { Text("线路") }
    if (open) {
        val monitor = viewModel<RouteMonitor>(key = "monitor-${source.id}")
        val scan by monitor.state.collectAsStateWithLifecycle()
        val context = LocalContext.current.applicationContext
        val latest by rememberUpdatedState(data.prefs)
        DisposableEffect(monitor){
            onDispose { if(monitor.state.value.running)monitor.stop() }
        }
        val manager=requireNotNull(context.getSystemService(ConnectivityManager::class.java))
        fun runCheck(){
            val network=manager.activeNetwork
            monitor.start(hosts,finished={ scan->
                if(network!=manager.activeNetwork)monitor.invalidate()
                else if(source.id==JM_ID)applyBest(scan,latest,actions)
            })
        }
        RouteDialog(source.name, hosts, data.prefs.chosenRoute(source.id, data.routes), scan,
            deep = { monitor.start(hosts,true) { host ->
                val isolated=ManualRoutes(SourceEngine(context))
                isolated.apply(data.prefs.copy(selectedRoutes=data.prefs.selectedRoutes+(source.id to host)))
                isolated.verify(source,if(source.id==JM_ID)"office" else "恋爱")
            } },
            settings = if(source.id==JM_ID) data.prefs else null, save=actions::settings,
            automatic=if(source.id==JM_ID)({ enabled->
                monitor.stop()
                actions.settings(latest.copy(jmManual=!enabled))
                if(enabled)runCheck()
            }) else null,
            check = { runCheck() }, stop = monitor::stop, close = { open = false },
            choose = { host ->
                if (host in hosts) {
                    monitor.stop()
                    actions.settings(latest.copy(jmManual=source.id==JM_ID || latest.jmManual,
                        selectedRoutes=latest.selectedRoutes+(source.id to host)))
                    open = false
                }
            })
    }
}

@Composable
internal fun RouteDialog(
    name: String, hosts: List<String>, current: String?, scan: Scan,
    check: () -> Unit, stop: () -> Unit, close: () -> Unit, choose: (String) -> Unit,
    automatic:((Boolean)->Unit)?=null,deep:(()->Unit)?=null,settings:Preferences?=null,save:(Preferences)->Unit={},
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val count = scan.results.size
    var pictures by rememberSaveable { mutableStateOf(false) }
    var isDeep by rememberSaveable { mutableStateOf(false) }
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.padding(horizontal = 12.dp).widthIn(max = 480.dp).fillMaxWidth()
                .heightIn(max = 720.dp).fillMaxHeight(.93f),
            shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer,
        ) {
            Column(Modifier.padding(top = 6.dp)) {
                Row(Modifier.padding(start = 20.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (pictures) "图片线路" else "$name · 线路", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    if(settings!=null) TextButton({pictures=!pictures}){ Text(if(pictures)"内容线路" else "图片线路") }
                    IconButton(close) { Icon(Icons.Rounded.Close, "关闭线路面板") }
                }
                if (pictures && settings!=null) ImageOptions(settings,save) else {
                if(settings!=null && automatic!=null) Row(Modifier.padding(horizontal=22.dp),verticalAlignment=Alignment.CenterVertically){
                    Text(if(settings.jmManual)"手动锁定" else "自动优选",Modifier.weight(1f))
                    Switch(!settings.jmManual,automatic,Modifier.testTag("auto-route"))
                }
                if(deep!=null) Row(Modifier.padding(horizontal=18.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    FilterChip(!isDeep,{isDeep=false},{Text("快速检测")},enabled=!scan.running)
                    FilterChip(isDeep,{isDeep=true},{Text("深度检测")},enabled=!scan.running)
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
                    Text(
                        if(isDeep) "将逐条搜索并试读公开章节，消耗少量流量。不会改变当前线路。"
                        else if(settings?.jmManual==false) "按当前网络并行检测热门列表，速度接近时优先 API。点选线路可手动锁定。"
                        else "检测热门列表，保留手动选择。切换网络后可重新检测。",
                        Modifier.padding(horizontal = 6.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val summary = when {
                            scan.running -> "正在检测  $count / ${hosts.size}"
                            scan.stopped -> "已停止 · 完成 $count 条"
                            scan.time.isBlank() -> "共 ${hosts.size} 条测试线路"
                            else -> (if(scan.deep) "试读通过" else "列表可用")+"  ${scan.passed} / ${hosts.size}"
                        }
                        Text(summary, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = colors.primary)
                        if (scan.time.isNotEmpty()) Caption(scan.time)
                    }
                    if (scan.running) LinearProgressIndicator(progress = { count.toFloat() / hosts.size }, modifier = Modifier.fillMaxWidth())
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        hosts.sortedBy { host -> when {
                            scan.running -> 0L
                            scan.results[host]?.usable==true -> scan.results.getValue(host).elapsedMs
                            else -> Long.MAX_VALUE
                        } }.forEach { host ->
                            val selected = host == current
                            val status = scan.results[host]
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = if (selected) colors.secondaryContainer else colors.surface,
                            ) {
                                Row(
                                    Modifier.fillMaxWidth().testTag("host-$host")
                                        .selectable(selected, role = Role.RadioButton) { choose(host) }
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    RadioButton(selected, onClick = null)
                                    Column(Modifier.weight(1f)) {
                                        Text(host, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                        if (host == "18comic.vip") {
                                            Text("不支持日本、韩国节点", style = MaterialTheme.typography.bodySmall,
                                                color = colors.onSecondaryContainer)
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Caption(routeLabel(host)+if(host==scan.preferred(current))" · 推荐" else "")
                                            Text(scan.status(host), style = MaterialTheme.typography.bodySmall,
                                                color = when (status?.usable) {
                                                    true -> colors.primary
                                                    false -> colors.error
                                                    null -> colors.onSurfaceVariant
                                                })
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if(!scan.running && !scan.stopped && count>0 && scan.passed==0)
                        Caption("当前网络暂无可用线路，已保留原选择。",Modifier.padding(6.dp),lines=2)
                }
                HorizontalDivider()
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        val ok = runCatching {
                            context.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText("线路检测", scan.report(hosts,name)))
                        }.isSuccess
                        if (!ok || Build.VERSION.SDK_INT < 33) Toast.makeText(context,
                            if (ok) "已复制检测结果" else "复制失败",Toast.LENGTH_SHORT).show()
                    }, enabled = count > 0 && !scan.running) {
                        Icon(Icons.Rounded.ContentCopy, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("复制结果")
                    }
                    Button(if (scan.running) stop else if(isDeep && deep!=null) deep else check, Modifier.weight(1f).testTag("run-route-check"),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)) {
                        Icon(Icons.Rounded.NetworkCheck, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (scan.running) "停止检测" else if (scan.time.isBlank()) "一键检测" else "重新检测")
                    }
                }
                }
            }
        }
    }
}

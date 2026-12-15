package org.matane.mobile.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.*
import org.matane.mobile.*
import org.matane.mobile.providers.*
import org.matane.mobile.routes.*

@Composable
internal fun SourceCenter(data:AppState,actions:AppActions,close:()->Unit) {
    val app=LocalContext.current.applicationContext as MataneApp
    val monitor=viewModel<RouteMonitor>(key="manual-source-health")
    val scan by monitor.state.collectAsStateWithLifecycle()
    var imports by remember { mutableStateOf(false) }
    val active=data.sources.filter(data::searchable)
    var keyword by remember { mutableStateOf("龙") }
    fun run(deep:Boolean){
        val q=keyword.trim()
        monitor.start(active.map{it.id},deep){id->
            val src=active.single{it.id==id}
            val start=System.nanoTime()
            if(deep)app.engine.verify(src,q,true)
            else withContext(Dispatchers.IO) {
                val hits=withTimeoutOrNull(24000){app.engine.search(src,q,1)}
                RouteCheck(!hits.isNullOrEmpty(),when{hits==null->"超时";hits.isEmpty()->"无匹配";else->"命中 ${hits.size} 部"},
                    (System.nanoTime()-start)/1_000_000)
            }
        }
    }
    AlertDialog(
        onDismissRequest={monitor.stop();close()},
        title={Text(if(imports)"导入漫画源" else "漫画源管理")},
        text={
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)){
                if(imports) ImportPanel(data,actions) else {
                    OutlinedButton({imports=true},enabled=!scan.running){Text("导入 JSON 或订阅")}
                    Text("仅检查已启用的来源。快速检测搜索，深度检测还会加载封面并试读公开章节。未匹配不代表站点失效。",style=MaterialTheme.typography.bodySmall)
                    OutlinedTextField(keyword,{keyword=it.take(80)},label={Text("测试关键词")},enabled=!scan.running,singleLine=true)
                    if(scan.running){
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        TextButton(monitor::stop){Text("停止检测")}
                    }else Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                        FilledTonalButton({run(false)},enabled=keyword.isNotBlank()){Text("快速检测")}
                        FilledTonalButton({run(true)},enabled=keyword.isNotBlank()){Text("深度检测")}
                    }
                    if(scan.time.isNotBlank()) Caption("${scan.time} · 通过 ${scan.passed} / ${scan.results.size}")
                    for(s in data.sources){
                        HorizontalDivider()
                        Text(s.name,style=MaterialTheme.typography.titleSmall)
                        Caption(if(s !in active)"请先手动选线" else scan.status(s.id),lines=4)
                        if(s.id.startsWith("import/")){
                            TextButton(onClick={app.imports.install(null,s.id);actions.reloadSources()},enabled=!scan.running){Text("移除自定义规则")}
                        }
                    }
                }
            }
        },
        confirmButton={TextButton({if(imports) imports=false else {monitor.stop();close()}}){Text(if(imports)"返回" else "完成")}}
    )
}

@Composable
private fun ImportPanel(data:AppState,actions:AppActions) {
    val app=LocalContext.current.applicationContext as MataneApp
    val scope=rememberCoroutineScope()
    var link by remember { mutableStateOf(data.prefs.subscription) }
    var query by remember { mutableStateOf("龙") }
    var preview by remember {mutableStateOf<ImportPreview?>(null)}
    var busy by remember { mutableStateOf(false) }
    var notice by remember {mutableStateOf("")}
    fun inspect(read:()->String) {
        busy=true;preview=null;notice=""
        scope.launch {
            try{preview=withContext(Dispatchers.IO){RuleImport.parse(read(),data.sources)}}
            catch(c:CancellationException){throw c}
            catch(_:Exception){notice="读取失败，请检查网络和 JSON 格式（最多 10 MB）。"}
            finally{busy=false}
        }
    }
    val pick=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        uri?.let{inspect{RuleImport.file(app,it)}}
    }
    Text("支持简单 HTTPS 网页规则，自动识别已适配来源。不执行第三方脚本。自定义源按成人来源管理，核对关键词、封面、目录、完整首章和另一章首页后才保存。会使用网络流量。",style=MaterialTheme.typography.bodySmall)
    OutlinedButton({pick.launch(arrayOf("*/*"))},enabled=!busy){Text("选择 JSON 文件")}
    OutlinedTextField(link,{link=it.trim()},label={Text("HTTPS 订阅地址")},singleLine=true,enabled=!busy)
    Row {
        TextButton({val url=link;inspect{RuleImport.download(url)}},enabled=link.startsWith("https://")&&!busy){Text("读取订阅")}
        TextButton({actions.settings(data.prefs.copy(subscription=link));notice=if(link.isEmpty())"已清除地址" else "已保存，下次点读取订阅更新"},enabled=!busy&&(link.isBlank()||link.startsWith("https://"))){Text("保存地址")}
    }
    if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if(notice.isNotBlank()) Text(notice,style=MaterialTheme.typography.bodySmall)
    preview?.let { result->
        Text("可验证 ${result.ready.size} 条 · 已内置 ${result.existing.size} 个 · 不兼容 ${result.skipped} 条")
        if(result.existing.isNotEmpty())Caption("已内置："+result.existing.joinToString("、"),lines=10)
        if(result.ready.isNotEmpty()) {
            OutlinedTextField(query,{query=it.take(80)},label={Text("已知可搜索的书名")},singleLine=true)
            for(source in result.ready.take(32)){
                Text(source.source.name)
                Caption(source.domain)
                Button(onClick={
                    busy=true
                    scope.launch{
                        try{
                            val v=source.verify(query.trim())
                            if(v.usable){
                                withContext(Dispatchers.IO){app.imports.install(source,source.id)}
                                actions.reloadSources()
                            }
                            notice=(if(v.usable)"已导入 " else "未导入 ")+source.source.name+" · "+v.message
                        } catch(c:CancellationException){throw c}
                        catch(_:Exception){notice="导入失败，原有规则未更改"}
                        finally{busy=false}
                    }
                },enabled=!busy && query.isNotBlank()){Text("整章验证并导入")}
            }
        }
    }
}

package org.matane.mobile.update

import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.matane.mobile.BuildConfig
import kotlinx.coroutines.*
import java.io.File

@Composable fun AutoCheck(available:Boolean){
    if(BuildConfig.DEBUG)return
    val c=LocalContext.current
    val p=PageUpdates.prefs(c)
    var feed by remember{mutableStateOf<PageUpdates.Feed?>(null)}
    LaunchedEffect(Unit){
        delay(4500)
        if(System.currentTimeMillis()-p.getLong("last",0)<86400000L)return@LaunchedEffect
        if(!p.getBoolean("check",true)&&!p.getBoolean("resources",true))return@LaunchedEffect
        runCatching{
            val next=PageUpdates.feed(c)
            if(p.getBoolean("resources",true))runCatching{PageUpdates.refresh(c,next)}
            val app=PageUpdates.app(next,c)
            if(p.getBoolean("check",true) && app.getInt("versionCode")>maxOf(BuildConfig.VERSION_CODE,p.getInt("skip",0))){
                if(p.getBoolean("wifi",false) && !c.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered)
                    runCatching{PageUpdates.apk(c,app){}}
                feed=next
            }
        }
    }
    if(available && feed!=null) Panel(feed){feed=null}
}

@Composable fun UpdateEntry(){
    var open by remember{mutableStateOf(false)}
    TextButton({open=true},Modifier.fillMaxWidth().padding(horizontal=8.dp)){
        Text("软件更新",Modifier.weight(1f));Text("v"+BuildConfig.VERSION_NAME+"   ›")
    }
    if(open)Panel(null){open=false}
}

@Composable private fun Panel(initial:PageUpdates.Feed?,close:()->Unit){
    val c=LocalContext.current
    val p=PageUpdates.prefs(c)
    val scope=rememberCoroutineScope()
    var feed by remember{mutableStateOf(initial)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var progress by remember{mutableIntStateOf(-1)}
    var beta by remember{mutableStateOf(p.getBoolean("beta",false))}
    val next=feed?.let{PageUpdates.app(it,c)}?.takeIf{it.getInt("versionCode")>BuildConfig.VERSION_CODE}
    fun run(job:suspend ()->String){
        busy=true;message="";progress=-1
        scope.launch{
            try{message=job()}catch(e:CancellationException){throw e}
            catch(e:Exception){message=e.message?.take(110)?:"更新失败，请重试"}
            finally{busy=false;progress=-1}
        }
    }
    AlertDialog(onDismissRequest=close,title={Text("软件更新")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Text("翻星 · PageStar   v"+BuildConfig.VERSION_NAME)
            Text("资源版本  "+PageUpdates.revision(c),style=MaterialTheme.typography.bodySmall)
            if(next!=null){
                Text("发现新版本  "+next.getString("version"),color=MaterialTheme.colorScheme.primary)
                Text(next.optString("notes"))
            }else if(feed!=null) Text("当前已是最新版")
            if(busy) { if(progress<0)LinearProgressIndicator() else Text("下载中  $progress%") }
            if(message.isNotEmpty())Text(message)
            if(next!=null) Button({
                run{
                    val f=PageUpdates.apk(c,next){progress=it}
                    PageUpdates.install(c,f)
                    "如需授权，请允许安装后再次点击安装"
                }
            },enabled=!busy){Text("下载并安装")}
            if(next!=null) TextButton({p.edit().putInt("skip",next.getInt("versionCode")).apply();close()},enabled=!busy){Text("忽略此版本")}
            HorizontalDivider()
            for((key,text) in listOf("check" to "启动时检查更新","wifi" to "非计费网络自动下载","beta" to "接收测试版","resources" to "自动更新兼容资源")){
                var on by remember(key){mutableStateOf(p.getBoolean(key,key=="check"||key=="resources"))}
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(text,Modifier.weight(1f))
                    Switch(if(key=="beta")beta else on,{
                        p.edit().putBoolean(key,it).apply();on=it
                        if(key=="beta")beta=it
                    },enabled=!busy)
                }
            }
            TextButton({run{val n=PageUpdates.feed(c);feed=n;PageUpdates.refresh(c,n)}},enabled=!busy){Text("更新资源")}
            TextButton({run{withContext(Dispatchers.IO){
                File(c.cacheDir,"updates").listFiles()?.filter{it.isFile}?.forEach{it.delete()}
            };"已清理安装包缓存"}},enabled=!busy){Text("清理安装包缓存")}
            TextButton({c.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse("https://github.com/"+PageUpdates.repo+"/releases")))}){Text("更新记录")}
        }
    },confirmButton={TextButton({run{feed=PageUpdates.feed(c);""}},enabled=!busy){Text("检查更新")}},
        dismissButton={TextButton(close){Text("关闭")}})
}

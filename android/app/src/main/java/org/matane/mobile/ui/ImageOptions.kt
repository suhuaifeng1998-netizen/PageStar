package org.matane.mobile.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.matane.mobile.*
import org.matane.mobile.providers.*
import org.matane.mobile.routes.*

@Composable
internal fun ColumnScope.ImageOptions(p:Preferences,save:(Preferences)->Unit) {
    val monitor=viewModel<RouteMonitor>(key="jm-images")
    val scan by monitor.state.collectAsStateWithLifecycle()
    val best=scan.results.filterValues{it.usable}.minByOrNull{it.value.elapsedMs}?.key
    fun measure(){
        ImageServers.resetSpeeds()
        monitor.start(JmConfig.images){host->
            val t=ImageServers.speed(host)
            RouteCheck(true,"图片正常",t)
        }
    }
    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=18.dp)){
        Text("内容线路和图床可分别选择。测速会下载一张小图并验证能否解码，切换网络后请重新测速。",
            style=MaterialTheme.typography.bodySmall)
        Text("API 图片分流",style=MaterialTheme.typography.titleSmall,modifier=Modifier.padding(top=12.dp))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)){
            for(i in 0..4)FilterChip(p.imageChannel==i,{ save(p.copy(imageChannel=i)) },
                {Text(if(i==0)"默认" else i.toString())},modifier=Modifier.weight(if(i==0)1.6f else 1f))
        }
        Caption("分流只对 API 生效。手动图床优先，已缓存的图片不会重复下载。",lines=3)
        Row(verticalAlignment=Alignment.CenterVertically){
            Text("自动选用测速最快的图床",Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
            Switch(p.autoImage,{
                save(p.copy(autoImage=it))
                if(it && best==null && !scan.running)measure()
            })
        }
        if(p.autoImage)Caption(best ?: "尚无测速结果，先用原站图床")
        val list=listOf("")+JmConfig.images
        for(server in list) {
            val selected=!p.autoImage && p.imageServer==server
            Row(Modifier.fillMaxWidth().selectable(selected,role=Role.RadioButton) {
                save(p.copy(imageServer=server,autoImage=false))
            }.padding(vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
                RadioButton(selected,null)
                Column(Modifier.padding(start=10.dp)){
                    Text(server.ifBlank{"跟随原站"},style=MaterialTheme.typography.titleSmall)
                    if(server.isNotEmpty()) Caption(scan.status(server))
                }
            }
        }
    }
    Button(onClick={
        if(scan.running) monitor.stop() else measure()
    },modifier=Modifier.fillMaxWidth().padding(12.dp)){ Text(if(scan.running) "停止测速" else "图片测速") }
}

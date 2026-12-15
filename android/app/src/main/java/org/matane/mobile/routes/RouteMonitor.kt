package org.matane.mobile.routes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal data class Scan(
    val time: String = "",
    val running: Boolean = false,
    val stopped: Boolean = false,
    val deep: Boolean = false,
    val pending: Set<String> = emptySet(),
    val results: Map<String,RouteCheck> = emptyMap(),
) {
    val passed get() = results.values.count { it.usable }
    fun status(host: String): String {
        val value = results[host]
        return when {
            value != null -> "${value.message} · ${value.elapsedMs} ms"
            stopped -> "已停止"
            host in pending -> "检测中…"
            running -> "等待检测"
            else -> "未检测"
        }
    }

    fun report(hosts: List<String>,name:String="禁漫天堂") = buildString {
        append(name).append(if(deep) " · 深度检测  " else " · 热门列表检测  ").append(time).append('\n')
        hosts.forEach {
            append(it).append("  ").append(status(it))
            if (it == "18comic.vip") append("（不支持日本、韩国节点）")
            append('\n')
        }
    }.trimEnd()
}

// The last run is kept only for the lifetime of this activity's ViewModel, across rotations.
internal class RouteMonitor : ViewModel() {
    private val mutable = MutableStateFlow(Scan())
    val state = mutable.asStateFlow()
    private var job: Job? = null
    fun start(hosts: List<String>, deep:Boolean=false, probe: suspend (String) -> RouteCheck = ::probeRoute) {
        job?.cancel()
        val now = LocalDateTime.now().format(DateTimeFormatter.ofPattern("MM-dd HH:mm:ss"))
        mutable.value = Scan(time = now, running = true, deep=deep)
        job = viewModelScope.launch {
            val slots = Semaphore(3)
            coroutineScope {
                for (host in hosts.distinct()) launch {
                    slots.withPermit {
                        mutable.update { it.copy(pending = it.pending + host) }
                        val result = try { probe(host) }
                            catch (e: CancellationException) { throw e }
                            catch (_: Exception) { RouteCheck(false, "检测失败", 0) }
                        ensureActive()
                        mutable.update { it.copy(pending = it.pending - host, results = it.results + (host to result)) }
                    }
                }
            }
            ensureActive()
            mutable.update { it.copy(running = false) }
        }
    }

    fun stop() {
        job?.cancel()
        if (mutable.value.running) mutable.update { it.copy(stopped = true, running = false, pending = emptySet()) }
    }
}

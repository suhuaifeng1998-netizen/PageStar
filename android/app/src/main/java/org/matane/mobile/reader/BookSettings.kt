package org.matane.mobile.reader

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.matane.mobile.*

/** Display only. The original file, cached pixels and exported images never receive this filter. */
internal fun ReaderPrefs.displayFilter(): ColorMatrixColorFilter? {
    if (brightness == 100 && warmth == 0 && !grayscale && !inverted) return null
    val gain = brightness.coerceIn(30, 150) * .01f
    val temperature = warmth.coerceIn(0, 100) * .01f
    val matrix = ColorMatrix()
    if (grayscale) matrix.setSaturation(0f)
    if (inverted) matrix.postConcat(ColorMatrix(floatArrayOf(
        -1f,0f,0f,0f,255f, 0f,-1f,0f,0f,255f, 0f,0f,-1f,0f,255f, 0f,0f,0f,1f,0f
    )))
    matrix.postConcat(ColorMatrix().apply {
        setScale(gain, gain * (1f - .14f * temperature), gain * (1f - .40f * temperature), 1f)
    })
    return ColorMatrixColorFilter(matrix)
}

@Composable
private fun <T> Options(values: List<Pair<T,String>>, current: T, modifier: Modifier, pick: (T) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.selectableGroup().clip(RoundedCornerShape(15.dp)).background(colors.surfaceContainerHigh).padding(3.dp)) {
        for ((value, title) in values) {
            val active = current == value
            Box(Modifier.weight(1f).heightIn(min = if(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp>=600)48.dp else 42.dp).clip(RoundedCornerShape(12.dp))
                .then(if (active) Modifier.background(colors.primaryContainer) else Modifier)
                .selectable(active, role = Role.RadioButton) { if (!active) pick(value) }.padding(vertical = 5.dp),
                contentAlignment = Alignment.Center) {
                Text(title, color = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2)
            }
        }
    }
}

@Composable
internal fun ReadingModes(prefs: ReaderPrefs, change: (ReaderPrefs) -> Unit, modifier: Modifier) {
    Options(listOf(ReadingMode.AUTO to "自动", ReadingMode.SINGLE to "单页", ReadingMode.DOUBLE to "双页", ReadingMode.WEBTOON to "条漫"),
        prefs.mode, modifier) { change(prefs.copy(mode = it)) }
}

@Composable
private fun ToggleRow(title:String, enabled:Boolean, onChange:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=52.dp).toggleable(enabled, role=Role.Switch, onValueChange=onChange),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style=MaterialTheme.typography.bodyLarge)
        Switch(enabled, null)
    }
}

@Composable
private fun DisplaySlider(title:String, value:Int, range:IntRange, preview:(Int)->Unit, save:(Int)->Unit) {
    var editing by remember { mutableStateOf<Int?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier=Modifier.fillMaxWidth()) {
        Text(title, style=MaterialTheme.typography.bodyMedium)
        Slider(value=(editing ?: value).toFloat(), onValueChange={
            editing=it.roundToInt()
            preview(it.roundToInt())
        }, onValueChangeFinished={editing?.let(save); editing=null},
            modifier=Modifier.weight(1f).padding(horizontal=12.dp), valueRange=range.first.toFloat()..range.last.toFloat())
        Text("${editing ?: value}%", Modifier.width(50.dp), textAlign=TextAlign.End, style=MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun BookSettings(session:ReaderSession, prefs:ReaderPrefs, change:(ReaderPrefs)->Unit,
                          preview:(ReaderPrefs)->Unit, reset:()->Unit, dismiss:()->Unit,
                          effectiveMode:ReadingMode=prefs.mode) {
    val colors=MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().heightIn(max=androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * .74f)
        .padding(horizontal=20.dp).navigationBarsPadding()) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("本书阅读设置",style=MaterialTheme.typography.titleLarge)
                Text("仅应用于《${session.book.title}》", maxLines=1,overflow=TextOverflow.Ellipsis,
                    style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
            }
            IconButton(onClick=dismiss) { Icon(Icons.Rounded.Close,"关闭设置") }
        }
        Column(Modifier.weight(1f, fill=false).verticalScroll(rememberScrollState()).padding(vertical=12.dp)) {
            ReadingModes(prefs,change,Modifier.fillMaxWidth())
            if (prefs.mode==ReadingMode.AUTO) Text(
                if(effectiveMode==ReadingMode.WEBTOON) "当前使用条漫模式，上下滑动连续阅读。"
                else "当前使用单页模式，识别到长图后自动切换为条漫。",
                style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant,modifier=Modifier.padding(top=8.dp))
            Spacer(Modifier.height(12.dp))
            Options(listOf(false to "从左到右",true to "从右到左"),prefs.rtl,Modifier.fillMaxWidth()) { change(prefs.copy(rtl=it)) }
            if (effectiveMode!=ReadingMode.WEBTOON) {
                Spacer(Modifier.height(12.dp))
                Options(listOf(PageFit.SCREEN to "适应屏幕", PageFit.WIDTH to "适应宽度",PageFit.HEIGHT to "适应高度"),
                    prefs.fit,Modifier.fillMaxWidth()) { change(prefs.copy(fit=it)) }
            } else {
                Text("条漫默认满宽，双指缩放，双击复位。",color=colors.onSurfaceVariant,
                    style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(top=10.dp))
            }
            Spacer(Modifier.height(8.dp))
            if (prefs.mode == ReadingMode.DOUBLE) {
                ToggleRow("宽图独占双页", prefs.smartSpread) { change(prefs.copy(smartSpread = it)) }
            }
            ToggleRow("点击两侧翻页",prefs.tapToTurn) { change(prefs.copy(tapToTurn=it)) }
            if (effectiveMode != ReadingMode.WEBTOON) {
                ToggleRow("横向翻页动画",prefs.animateTurns) { change(prefs.copy(animateTurns=it)) }
            }
            if (prefs.tapToTurn) {
                var zone by remember(prefs.tapZone) { mutableIntStateOf(prefs.tapZone) }
                DisplaySlider("每侧翻页区", prefs.tapZone, 10..40,
                    { zone = it }, { change(prefs.copy(tapZone = it)) })
                val edge = zone.coerceIn(10, 40) / 100f
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colors.surfaceContainerHigh),
                    verticalAlignment = Alignment.CenterVertically) {
                    val textStyle = MaterialTheme.typography.labelMedium
                    Text(if (prefs.rtl) "后" else "前", Modifier.weight(edge),
                        textAlign = TextAlign.Center, style = textStyle)
                    Text("菜单", Modifier.weight(1f - 2 * edge).background(colors.primaryContainer).padding(vertical = 6.dp),
                        color = colors.onPrimaryContainer, textAlign = TextAlign.Center, style = textStyle)
                    Text(if (prefs.rtl) "前" else "后", Modifier.weight(edge),
                        textAlign = TextAlign.Center, style = textStyle)
                }
            }
            ToggleRow("音量键翻页",prefs.volumeOverride ?: session.volumeKeys) { change(prefs.copy(volumeOverride=it)) }
            ToggleRow("切换章节时显示提示", prefs.chapterNotice) { change(prefs.copy(chapterNotice = it)) }
            Text("阅读画质",style=MaterialTheme.typography.titleSmall,modifier=Modifier.padding(vertical=8.dp))
            Options(pageWidths,prefs.pageWidth,Modifier.fillMaxWidth()) { change(prefs.copy(pageWidth=it)) }
            Text("按页面宽度降低解码开销，下载和保存仍使用原图。",style=MaterialTheme.typography.bodySmall,
                color=colors.onSurfaceVariant,modifier=Modifier.padding(vertical=6.dp))
            HorizontalDivider(Modifier.padding(vertical=8.dp))
            DisplaySlider("亮度",prefs.brightness,30..150,{preview(prefs.copy(brightness=it))},{change(prefs.copy(brightness=it))})
            DisplaySlider("暖色",prefs.warmth,0..100,{preview(prefs.copy(warmth=it))},{change(prefs.copy(warmth=it))})
            ToggleRow("灰度显示",prefs.grayscale) {change(prefs.copy(grayscale=it))}
            ToggleRow("反转颜色",prefs.inverted) {change(prefs.copy(inverted=it))}
            Text("仅调整阅读画面，不影响系统亮度和保存的原图。",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth().padding(vertical=8.dp),horizontalArrangement=Arrangement.SpaceBetween) {
            TextButton(onClick=reset,enabled=session.customized || prefs!=session.defaults) {Text("恢复全局默认")}
            FilledTonalButton(onClick=dismiss) {Text("完成")}
        }
    }
}

package com.olbyine.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownloadDone
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import com.olbyine.music.data.YinDownloads
import com.olbyine.music.data.YinTracks
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.olbyine.music.MainViewModel
import com.olbyine.music.data.DownloadRecord
import com.olbyine.music.data.NeteaseClient
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun DownloadManagerPage(viewModel: MainViewModel) {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var history by remember { mutableStateOf<List<YinDownloads.History>>(emptyList()) }
    var active by remember { mutableStateOf<List<YinDownloads.Task>>(emptyList()) }
    var historyError by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<YinDownloads.History?>(null) }
    var deleteTarget by remember { mutableStateOf<YinDownloads.History?>(null) }
    val haptics=rememberHaptics()
    suspend fun refresh(){
        try { history=YinDownloads.records(context);historyError=false }
        catch(e:CancellationException){throw e}
        catch(_:Exception){historyError=true}
    }
    LaunchedEffect(Unit){
        refresh()
        var ticks=0
        var previous=""
        while(true){
            active=YinDownloads.tasks()
            val signature=active.joinToString("|"){it.state.songId.toString()+":"+it.status}
            if(signature!=previous||ticks%5==0){refresh();previous=signature}
            ticks++;delay(400)
        }
    }
    val tasks=active.filter { it.status!="done"&&it.status!="cancelled" }
    val running=tasks.filter { it.status=="queued"||it.status=="running" }
    val paused=tasks.filter { it.status=="paused"||it.status=="failed" }
    val total=history.sumOf{it.record.bytes}
    Column(Modifier.fillMaxWidth().padding(start=12.dp,end=12.dp,top=4.dp)){
        Row(Modifier.fillMaxWidth().padding(horizontal=4.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){
                Text(if(historyError)"无法读取下载目录" else "已下载 ${history.size} 个文件 · ${formatDownloadSize(total)}",style=MaterialTheme.typography.titleSmall)
                Text("Download/TT-Music · 暂停后从头恢复",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            GlassTextButton(onClick={scope.launch{refresh()}}){Text("刷新")}
        }
        if(tasks.isNotEmpty()){
            Row(Modifier.fillMaxWidth().padding(horizontal=4.dp,vertical=2.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                GlassTextButton(enabled=running.isNotEmpty(),onClick={YinDownloads.pauseAll()}){Text("全部暂停")}
                GlassTextButton(enabled=paused.isNotEmpty(),onClick={YinDownloads.resumeAll()}){Text("全部继续")}
            }
            tasks.forEach { t ->
                DownloadProgressRow(t.state,
                    onPause=if(t.status=="running"||t.status=="queued") {{ YinDownloads.pause(t.state.songId);Unit }} else null,
                    onResume=if(t.status=="paused"||t.status=="failed") {{ YinDownloads.resume(t.state.songId);Unit }} else null,
                    onCancel=if(t.status=="stopping") null else {{YinDownloads.cancel(t.state.songId);Unit}},
                    status=t.status)
            }
            Spacer(Modifier.height(6.dp))
        }
        if(history.isEmpty()&&tasks.isEmpty()&&!historyError){
            Box(Modifier.fillMaxWidth().padding(top=48.dp),contentAlignment=Alignment.Center){
                Text("从 YinMusic 歌曲或播放菜单选下载，已保存文件会显示在这里。",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        history.forEach { item ->
            DownloadRecordRow(item.record,kind=item.kind){haptics.tick(com.olbyine.music.data.HapticArea.MENUS);target=item}
        }
    }
    target?.let { entry ->
        val record=entry.record
        OlbyineDialog(onDismissRequest={target=null},title=record.title,confirmButton={
            GlassTextButton(enabled=entry.kind=="audio",onClick={
                target=null
                scope.launch {
                    val local=runCatching{YinTracks.localLibrary(context)}.getOrNull()
                    val track=local?.firstOrNull{YinTracks.native(it)?.id=="download_"+record.songId}
                    if(track==null)viewModel.showMessage("该下载文件已不存在或无访问权限")
                    else viewModel.playTracks(listOf(track),0)
                }
            }){Text("播放")}
        },dismissButton={GlassTextButton(onClick={target=null}){Text("关闭")}}){
            Column {
                Text(record.fileName,style=MaterialTheme.typography.bodyMedium)
                Text("${formatDownloadSize(record.bytes)} · "+SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.CHINA).format(Date(record.at)),style=MaterialTheme.typography.bodySmall)
                if(entry.kind=="lyrics")Text("歌词文件，不能作为音频播放",style=MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    GlassTextButton(onClick={YinDownloads.hide(context,record);target=null;scope.launch{refresh()}}){Text("隐藏记录")}
                    GlassTextButton(destructive=true,enabled=entry.deletable,onClick={target=null;deleteTarget=entry}){Text("删除文件")}
                }
                if(!entry.deletable)Text("只允许删除本应用拥有的文件",style=MaterialTheme.typography.bodySmall)
            }
        }
    }
    deleteTarget?.let { entry ->
        OlbyineDialog(onDismissRequest={deleteTarget=null},title="删除此文件？",confirmButton={
            GlassTextButton(destructive=true,onClick={
                deleteTarget=null
                scope.launch {
                    val ok=runCatching{YinDownloads.delete(context,entry.record)}.getOrDefault(false)
                    viewModel.showMessage(if(ok)"已删除选定文件" else "未删除：文件已变更或没有权限")
                    refresh()
                }
            }){Text("删除")}
        },dismissButton={GlassTextButton(onClick={deleteTarget=null}){Text("取消")}}){
            Text(entry.record.fileName+"。只删除此文件，不会删除其它音频或歌词。")
        }
    }
}
@Composable
private fun DownloadProgressRow(
    state: com.olbyine.music.NeteaseDownloadState,
    onPause: (() -> Unit)?,
    onResume: (() -> Unit)?,
    onCancel: (() -> Unit)?,
    status: String,
) {
    Column(
        Modifier.fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = .07f))
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = .12f)),
                contentAlignment = Alignment.Center,
            ) {
                StyledIcon(
                    Icons.Rounded.FileDownloadDone,
                    null,
                    Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(state.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    buildString {
                        append(when(status){"paused"->"已暂停 · ";"failed"->"失败（可重新尝试） · ";"stopping"->"正在停止 · ";"queued"->"等待中 · ";else->""})
                        append(state.level)
                        append(" · ")
                        if (state.totalBytes > 0L) {
                            append("${(state.progress * 100).toInt()}% · ")
                            append(formatDownloadSize(state.bytes))
                            append(" / ")
                            append(formatDownloadSize(state.totalBytes))
                        } else {
                            append("下载中 · ")
                            append(formatDownloadSize(state.bytes))
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onPause != null) {
                GhostIconButton(Icons.Rounded.Pause, "暂停", onPause, size = 36.dp, iconSize = 18.dp)
            } else if (onResume != null) {
                GhostIconButton(Icons.Rounded.PlayArrow, "继续", onResume, size = 36.dp, iconSize = 18.dp)
            }
            onCancel?.let { GhostIconButton(Icons.Rounded.Close, "取消", it, size = 36.dp, iconSize = 18.dp) }
        }
        Spacer(Modifier.height(8.dp))
        if(state.totalBytes<=0&&status=="running") androidx.compose.material3.LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
        else androidx.compose.material3.LinearProgressIndicator(progress={state.progress},modifier=Modifier.fillMaxWidth())
    }
}

@Composable
private fun DownloadRecordRow(record: DownloadRecord, kind: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = .12f)),
            contentAlignment = Alignment.Center,
        ) {
            StyledIcon(Icons.Rounded.FileDownloadDone, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(record.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(
                    record.artist,
                    if(kind=="lyrics") "歌词" else "音频",
                    formatDownloadSize(record.bytes),
                ).filter(String::isNotBlank).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        StyledIcon(
            Icons.Rounded.DeleteOutline,
            null,
            Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .7f),
        )
    }
}

internal fun formatDownloadSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = listOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return if (unit == 0) "${bytes} B" else String.format(Locale.US, "%.1f %s", value, units[unit])
}

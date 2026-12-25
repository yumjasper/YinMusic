package com.olbyine.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.olbyine.music.data.Track
import com.olbyine.music.data.YinDownloads
import com.ttmusic.app.Prefs

@Composable
internal fun YinDownloadRequestDialog(track:Track,onDismiss:()->Unit,onMessage:(String)->Unit) {
    val context=LocalContext.current
    val qualities=listOf("128k","320k","flac","flac24bit")
    val names=listOf("标准 128k","高品 320k","无损 FLAC","Hi-Res 24bit")
    var quality by remember(track.id){mutableStateOf(Prefs.quality().takeIf{it in qualities}?:"320k")}
    var mode by remember(track.id){mutableStateOf("audio")}
    val eligible=YinDownloads.available(context,track)
    GlassDialog(onDismissRequest=onDismiss,title="下载 · ${track.title}",confirmButton={
        GlassTextButton(enabled=eligible,onClick={
            if(runCatching{YinDownloads.start(context,track,quality,mode)}.isSuccess){onMessage("已提交真实下载任务");onDismiss()}
            else onMessage("下载任务未提交，请检查权限或网络。")
        }){Text("确认下载")}
    },dismissButton={GlassTextButton(onClick=onDismiss){Text("取消")}},text={
        Column(verticalArrangement=Arrangement.spacedBy(6.dp)){
            if(!eligible)Text("暂不可下载：本机歌曲、未接入后端或离线审核版。")
            Text("仅下载你有权使用的内容，保存到 Download/TT-Music。")
            listOf("audio" to "歌曲","lyrics" to "歌词","both" to "歌曲和歌词").forEach{(key,label)->
                Row(Modifier.fillMaxWidth().selectable(selected=mode==key,onClick={mode=key},role=Role.RadioButton).heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically){RadioButton(selected=mode==key,onClick=null);Text(label,Modifier.padding(start=12.dp))}
            }
            if(mode!="lyrics")qualities.zip(names).forEach{(key,label)->
                Row(Modifier.fillMaxWidth().selectable(selected=quality==key,onClick={quality=key},role=Role.RadioButton).heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically){RadioButton(selected=quality==key,onClick=null);Text(label,Modifier.padding(start=12.dp))}
            }
            Text("不会覆盖同名文件。暂停将停止未完成下载，恢复时从头开始。",style=MaterialTheme.typography.bodySmall)
        }
    })
}

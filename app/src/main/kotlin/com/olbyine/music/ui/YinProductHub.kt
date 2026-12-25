package com.olbyine.music.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.olbyine.music.KuwoUiState
import com.ttmusic.app.YinAccountBridge
import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Local-only account snapshot. Never initiates login, never returns any token/password. */
@Composable
private fun rememberYinHubAccount(revision:Int):YinAccountState? {
    val app=LocalContext.current.applicationContext
    var account by remember(app){mutableStateOf<YinAccountState?>(null)}
    LaunchedEffect(app,revision){
        try{account=withContext(Dispatchers.IO){YinAccountState.from(YinAccountBridge.state(app))}}
        catch(e:CancellationException){throw e}
        catch(_:Exception){account=null}
    }
    return account
}

private fun hubServerLabel(server:String):String=try{
    val uri=URI(server);val host=uri.host.orEmpty()
    if(host.isBlank())"未配置有效服务地址"
    else (uri.scheme?.lowercase()?.takeIf{it=="http"||it=="https"}?.plus("://")?:"")+host+
        if(uri.port>=0)":"+uri.port else ""
}catch(_:Exception){"未配置有效服务地址"}

private fun accountLabel(account:YinAccountState?):String=when{
    account==null->"本机账号状态尚未读取"
    !account.network->"离线审核模式"
    account.loggedIn->"已登录"
    else->"未登录 · 登录后可同步云歌单"
}
private fun sourceLabel(state:KuwoUiState)=when(state.yinEnabledSources){
    null->"音源状态尚未确认"
    0->"没有启用的音源"
    else->"已启用 "+state.yinEnabledSources+" 个音源"
}

/** Direct recommendation root: geometry is locked to approved reference screen 1. */
@Composable
internal fun YinRecommendationHome(
    state:KuwoUiState,bottomPadding:Dp,actions:YinBrowseActions,
    onLoadHot:()->Unit,onSearch:(String)->Unit,onCharts:()->Unit,onPlaylists:()->Unit,
    onAccountSources:()->Unit,accountRevision:Int=0,
){
    val account=rememberYinHubAccount(accountRevision)
    LaunchedEffect(accountRevision,account?.network){
        if(account?.network==true){actions.refreshHome();onLoadHot()}
    }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(start=16.dp,end=16.dp,top=10.dp,bottom=bottomPadding+24.dp),
        verticalArrangement=Arrangement.spacedBy(16.dp)){
        item(key="home-random"){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Text("随心听",Modifier.weight(1f),style=MaterialTheme.typography.headlineMedium,
                    color=MaterialTheme.colorScheme.onSurface,maxLines=1,overflow=TextOverflow.Ellipsis)
                YinGlassAction(if(state.yinRandomBusy)"加载中" else "立即播放",actions.random,
                    icon=Icons.Rounded.PlayArrow,height=44.dp,enabled=!state.yinRandomBusy)
            }
        }
        item(key="home-shortcuts"){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                YinGlassAction("排行榜",onCharts,Modifier.weight(1f),icon=Icons.Rounded.BarChart,height=48.dp)
                YinGlassAction("歌单广场",onPlaylists,Modifier.weight(1f),icon=Icons.Rounded.QueueMusic,height=48.dp)
            }
        }
        item(key="home-hot"){
            val hot=state.hot.map{it.trim()}.filter{it.isNotBlank()}.distinct()
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Text("大家都在搜",style=MaterialTheme.typography.titleLarge,color=MaterialTheme.colorScheme.onSurface)
                YinProductGlassPanel(Modifier.fillMaxWidth(),corner=22.dp){
                    if(hot.isEmpty()){
                        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                            Text(if(account?.network==false)"离线模式下暂无热搜" else "暂无已确认的热搜",
                                style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            if(account?.network==true)YinGlassAction("加载热搜",onLoadHot,height=40.dp)
                        }
                    }else{
                        hot.forEachIndexed{index,word->
                            if(index>0)YinProductDivider()
                            Row(Modifier.fillMaxWidth().heightIn(min=52.dp).clickable{onSearch(word)}.padding(horizontal=16.dp,vertical=8.dp),
                                verticalAlignment=Alignment.CenterVertically){
                                Text((index+1).toString().padStart(2,'0'),Modifier.width(34.dp),
                                    style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(word,Modifier.weight(1f),style=MaterialTheme.typography.bodyLarge,
                                    color=MaterialTheme.colorScheme.onSurface,maxLines=2,overflow=TextOverflow.Ellipsis)
                                StyledIcon(Icons.Rounded.ChevronRight,null,Modifier.size(16.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        // The old native media statistics and account/source state remain real and reachable.
        // They cannot visually displace the primary recommendation and hot-list composition.
        item(key="home-state"){
            Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Text("媒体库",style=MaterialTheme.typography.titleLarge)
                YinProductGlassPanel(Modifier.fillMaxWidth(),corner=22.dp){
                    Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=14.dp)){
                        listOf("歌手","专辑","歌曲").forEachIndexed{index,label->
                            Column(Modifier.weight(1f)){
                                Text(state.yinHomeStats.getOrNull(index)?:"—",style=MaterialTheme.typography.titleMedium)
                                Text(label,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    YinProductDivider()
                    YinGlassRow("账户与资料库",subtitle=accountLabel(account),onClick=onAccountSources,icon=Icons.Rounded.Person)
                    YinProductDivider()
                    YinGlassRow("服务器与音源",subtitle=(account?.server?.let(::hubServerLabel)?:"服务地址未确认")+" · "+sourceLabel(state),
                        onClick=onAccountSources,icon=Icons.Rounded.Dns)
                    YinProductDivider()
                    val refreshLabel=if(state.yinHomeBusy)"正在读取媒体统计" else "刷新媒体统计"
                    YinGlassRow(refreshLabel,onClick={if(!state.yinHomeBusy)actions.refreshHome()},icon=Icons.Rounded.Refresh)
                }
            }
        }
    }
}

private val hubQualities=listOf("128k" to "标准 128k","320k" to "高品 320k","flac" to "无损 FLAC","flac24bit" to "Hi-Res 24bit")
@Composable
private fun HubSwitch(value:Boolean,onChange:(Boolean)->Unit){
    // The approved 49dp YinGlassRow still owns the full touch target.
    YinLiquidSwitch(value,onChange,Modifier.height(32.dp))
}

/** Header inserted as a full-span item above original native-backed cloud/history cards. */
@Composable
internal fun YinMineHeader(
    state:KuwoUiState,
    onAccountSources:()->Unit,onSync:()->Unit,onImportAudio:()->Unit,onImportLyrics:()->Unit,
    onLocalMusic:()->Unit,onPlayLocal:()->Unit,onDownloads:()->Unit,onCar:()->Unit,onSettings:()->Unit,
    liquidGlass:Boolean,appearance:String,motionEnabled:Boolean,notificationLyrics:Boolean,quality:String,
    onLiquidGlass:(Boolean)->Unit,onAppearance:(String)->Unit,onMotion:(Boolean)->Unit,
    onNotificationLyrics:(Boolean)->Unit,onQuality:(String)->Unit,
    accountRevision:Int=0,
){
    val account=rememberYinHubAccount(accountRevision)
    val cloudLoaded=account?.loggedIn==true&&state.mine.any{it.id.startsWith("yin-list:")}
    var qualityOpen by remember{mutableStateOf(false)}
    var importOpen by remember{mutableStateOf(false)}
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(14.dp)){
        // Approved screen 3 starts with a light, single account row, not boxed buttons.
        YinGlassRow("账户与资料库",subtitle=accountLabel(account)+(if(cloudLoaded)" · 云歌单已加载" else ""),
            onClick=onAccountSources,icon=Icons.Rounded.Person)
        YinProductGlassPanel(Modifier.fillMaxWidth(),corner=22.dp){
            Column(Modifier.fillMaxWidth().padding(start=16.dp,end=16.dp,top=16.dp,bottom=8.dp),
                verticalArrangement=Arrangement.spacedBy(7.dp)){
                Text("外观与动效",style=MaterialTheme.typography.titleLarge)
                Text("界面风格",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                YinProductSegmented(listOf(true to "液态玻璃",false to "经典"),liquidGlass,onLiquidGlass,modifier=Modifier.fillMaxWidth())
                Text("昼夜外观",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                YinProductSegmented(listOf("system" to "跟随系统","light" to "亮色","dark" to "暗色"),
                    appearance,onAppearance,modifier=Modifier.fillMaxWidth())
            }
            YinGlassRow("播放动效",onClick={onMotion(!motionEnabled)},trailing={HubSwitch(motionEnabled,onMotion)})
            YinProductDivider()
            YinGlassRow("通知栏歌词",onClick={onNotificationLyrics(!notificationLyrics)},trailing={HubSwitch(notificationLyrics,onNotificationLyrics)})
            YinProductDivider()
            YinGlassRow("默认音质",onClick={qualityOpen=true},trailing={
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(quality.takeIf{it in hubQualities.map{q->q.first}}?:"未确认",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    StyledIcon(Icons.Rounded.ChevronRight,null,Modifier.size(16.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            })
            YinProductDivider()
            YinGlassRow("导入本地音乐与歌词",onClick={importOpen=true})
            YinProductDivider()
            YinGlassRow("服务器与音源",onClick=onAccountSources)
        }
        YinProductGlassPanel(Modifier.fillMaxWidth(),corner=22.dp){
            Text("资料库与管理",Modifier.padding(start=16.dp,top=14.dp,bottom=6.dp),style=MaterialTheme.typography.titleLarge)
            YinGlassRow("播放已下载与导入歌曲",onClick=onPlayLocal,icon=Icons.Rounded.PlayArrow)
            YinProductDivider()
            YinGlassRow("本地音乐",onClick=onLocalMusic,icon=Icons.Rounded.LibraryMusic)
            YinProductDivider()
            YinGlassRow("下载管理",onClick=onDownloads,icon=Icons.Rounded.FileDownload)
            YinProductDivider()
            YinGlassRow("同步云歌单",subtitle=if(cloudLoaded)"云歌单已加载" else accountLabel(account),
                onClick={if(account?.loggedIn==true&&account.network)onSync() else onAccountSources()},icon=Icons.Rounded.Refresh)
            YinProductDivider()
            YinGlassRow("车机模式",onClick=onCar,icon=Icons.Rounded.DirectionsCar)
            YinProductDivider()
            YinGlassRow("设置",onClick=onSettings,icon=Icons.Rounded.Settings)
        }
        Text("歌单与播放记录",Modifier.padding(start=4.dp,top=4.dp),style=MaterialTheme.typography.titleLarge)
    }
    if(qualityOpen){
        GlassDialog(onDismissRequest={qualityOpen=false},title="默认音质",
            confirmButton={GlassTextButton(onClick={qualityOpen=false}){Text("关闭")}},
            text={
                Column(verticalArrangement=Arrangement.spacedBy(2.dp)){
                    hubQualities.forEach{(code,label)->
                        YinGlassRow(label,onClick={qualityOpen=false;onQuality(code)},trailing={
                            if(code==quality)StyledIcon(Icons.Rounded.Check,null,Modifier.size(20.dp),tint=MaterialTheme.colorScheme.onSurface)
                        })
                    }
                }
            })
    }
    if(importOpen){
        GlassDialog(onDismissRequest={importOpen=false},title="导入本地文件",
            confirmButton={GlassTextButton(onClick={importOpen=false}){Text("取消")}},
            text={
                Column{
                    YinGlassRow("选择音频文件",onClick={importOpen=false;onImportAudio()},icon=Icons.Rounded.AudioFile)
                    YinProductDivider()
                    YinGlassRow("选择歌词文件",onClick={importOpen=false;onImportLyrics()},icon=Icons.Rounded.Lyrics)
                }
            })
    }
}

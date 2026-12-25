package com.olbyine.music.ui
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.olbyine.music.KuwoUiState
internal data class YinBrowseActions(
    val refreshHome:()->Unit,val random:()->Unit,val selectTag:(String)->Unit,
    val moreRecommend:()->Unit,val moreSongs:()->Unit,val morePlaylistSearch:()->Unit,val moreCollection:()->Unit,
    val retryRecommend:()->Unit,val retryPlaylistSearch:()->Unit,val retryCollection:()->Unit
)
internal val LocalYinBrowseActions=staticCompositionLocalOf<YinBrowseActions?>{null}
@Composable internal fun YinHomeCard(state:KuwoUiState,actions:YinBrowseActions){
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(cardColor()).padding(14.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        Row(verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){
                Text("随心听",style=MaterialTheme.typography.titleMedium)
                Text("收藏、播放记录和真实热搜",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PillButton(if(state.yinRandomBusy)"加载中" else "立即播放",actions.random,icon=Icons.Rounded.PlayArrow,style=PillStyle.OUTLINED,enabled=!state.yinRandomBusy)
        }
        if(state.yinHomeStats.size==3){
            Row(Modifier.fillMaxWidth()){
                listOf("歌手","专辑","歌曲").zip(state.yinHomeStats).forEach{(label,value)->
                    Column(Modifier.weight(1f)){Text(value,style=MaterialTheme.typography.titleMedium);Text(label,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
                }
            }
        }
        state.yinEnabledSources?.let{count->
            Text(if(count==0)"当前没有启用的自定义音源，请前往设置" else "已启用 "+count+" 个音源 / "+(state.yinSourceCount?:count),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        GlassTextButton(enabled=!state.yinHomeBusy,onClick=actions.refreshHome){Text(if(state.yinHomeBusy)"读取中" else "刷新媒体统计")}
    }
}
@Composable internal fun YinFilterRow(title:String,options:List<Pair<String,String>>,selected:String,onPick:(String)->Unit){
    if(options.isEmpty())return
    Column(Modifier.fillMaxWidth().padding(vertical=4.dp)){
        Text(title,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            items(options.distinctBy{it.first},key={it.first}){(key,label)->
                val active=selected==key
                Box(Modifier.clip(RoundedCornerShape(16.dp)).background(if(active)MaterialTheme.colorScheme.primary.copy(alpha=.14f)else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable{onPick(key)}.padding(horizontal=14.dp,vertical=8.dp)){
                    Text(label,style=MaterialTheme.typography.labelLarge,color=if(active)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
@Composable internal fun YinMore(loading:Boolean,onMore:()->Unit){
    Box(Modifier.fillMaxWidth().padding(vertical=12.dp),contentAlignment=Alignment.Center){
        GlassTextButton(enabled=!loading,onClick=onMore){Text(if(loading)"加载中" else "加载更多")}
    }
}

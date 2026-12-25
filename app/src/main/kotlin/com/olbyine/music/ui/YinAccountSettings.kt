package com.olbyine.music.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ttmusic.app.YinAccountBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

internal data class YinAccountState(
    val server:String="", val user:String="", val loggedIn:Boolean=false,
    val admin:Boolean=false, val network:Boolean=false,
    val scope:String="default"
) {
    companion object {
        fun from(o:JSONObject)=YinAccountState(o.optString("server"),o.optString("username"),
            o.optBoolean("loggedIn"),o.optBoolean("adminVerified"),
            o.optBoolean("networkAllowed"),o.optString("scope","default"))
    }
}
private enum class YinDialog { Server, Login, Admin, Logout, Url, File, Delete, Toggle }

@Composable
internal fun YinAccountSettings(onMessage:(String)->Unit,onCloudChanged:()->Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(YinAccountState()) }
    var sources by remember { mutableStateOf<JSONArray?>(null) }
    var busy by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<YinDialog?>(null) }
    var first by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<YinAccountBridge.SelectedScript?>(null) }
    var item by remember { mutableStateOf<JSONObject?>(null) }
    fun close(){ dialog=null;first="";secret="";selected=null;item=null }
    fun open(d:YinDialog){ close(); if(!busy){dialog=d;if(d==YinDialog.Server)first=state.server; if(d==YinDialog.Login)first=state.user} }
    suspend fun reloadState(){state=withContext(Dispatchers.IO){YinAccountState.from(YinAccountBridge.state(context))}}
    suspend fun reloadSources(){sources=withContext(Dispatchers.IO){YinAccountBridge.sources(context)}}
    fun runAction(success:String,task:suspend ()->Unit){
        if(busy)return
        busy=true
        scope.launch {
            try { task();onMessage(success) }
            catch(e:CancellationException){throw e}
            catch(e:Exception){onMessage("操作未完成，请检查网络、权限或输入。")}
            finally { try{reloadState()}catch(_:Exception){};busy=false }
        }
    }
    LaunchedEffect(Unit){reloadState()} // no auto login, refresh or source initialization.
    val pick=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){ uri ->
        if(uri!=null)runAction("已选文件，确认后才提交至当前服务"){
            val s=withContext(Dispatchers.IO){YinAccountBridge.readSelected(context,uri)}
            selected=s;dialog=YinDialog.File
        }
    }
    SettingsGroup("TT-Music 账号"){
        LinkRow(Icons.Rounded.Dns,"服务器",state.server.ifBlank{"未配置，点击设置"}){open(YinDialog.Server)}
        GroupDivider()
        LinkRow(Icons.Rounded.Person,if(state.loggedIn)state.user else "登录",if(state.loggedIn)"已登录" else "使用自己的账号，密码不会预填"){
            if(!state.loggedIn && state.network)open(if(state.server.isBlank())YinDialog.Server else YinDialog.Login)
        }
        GroupDivider()
        if(state.loggedIn){
            LinkRow(Icons.Rounded.Refresh,"同步云歌单","获取实际收藏、播放记录和自建歌单"){
                if(state.network)runAction("云歌单已同步"){
                    withContext(Dispatchers.IO){YinAccountBridge.refreshLists(context)};onCloudChanged()
                }
            }
            GroupDivider()
            LinkRow(Icons.Rounded.Logout,"退出登录","保留本机音乐，不删除云歌单"){open(YinDialog.Logout)}
        }
        if(!state.network) Text("离线审核包未启用网络",Modifier.padding(16.dp),style=MaterialTheme.typography.bodySmall)
    }
    SettingsGroup("LX 自定义音源"){
        LinkRow(Icons.Rounded.Security,"管理员权限",if(state.admin)"已验证" else "管理服务器音源需要管理员验证"){
            if(state.network)open(if(state.server.isBlank())YinDialog.Server else YinDialog.Admin)
        }
        GroupDivider()
        if(state.admin){
            LinkRow(Icons.Rounded.Lock,"清除管理员权限","移除本机保存的权限凭据"){
                runAction("已清除管理员权限"){withContext(Dispatchers.IO){YinAccountBridge.clearAdmin()}}
            }
            GroupDivider()
        }
        LinkRow(Icons.Rounded.Refresh,"刷新音源","当前范围：${if(state.scope=="default")"公共" else state.scope}"){
            if(state.network){ if(state.server.isBlank())open(YinDialog.Server) else runAction("已读取真实音源列表"){reloadSources()} }
        }
        GroupDivider()
        LinkRow(Icons.Rounded.Add,"从文件导入自定义源 (.js/.json)","选定文件后确认上传或验证"){
            if(state.network&&state.admin&&!busy)pick.launch(arrayOf("*/*"))
        }
        GroupDivider()
        LinkRow(Icons.Rounded.Link,"从链接导入","仅使用已授权的 http(s) 脚本地址"){
            if(state.network&&state.admin)open(YinDialog.Url)
        }
        if(busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal=16.dp))
        val rows=sources
        if(rows!=null && rows.length()==0) Text("当前范围没有音源",Modifier.padding(16.dp))
        rows?.let { arr ->
            for(i in 0 until arr.length()){
                val o=arr.optJSONObject(i)?:continue
                val id=o.optString("id");if(id.isBlank())continue
                val name=o.optString("name",id)
                GroupDivider()
                LinkRow(Icons.Rounded.Code,name,listOf(if(o.optBoolean("enabled"))"已启用" else "已禁用",o.optString("version"),o.optString("author"),o.optString("status")).filter{it.isNotBlank()}.joinToString(" · ")){
                    if(state.network&&state.admin&&!busy){open(YinDialog.Toggle);item=o}
                }
                LinkRow(Icons.Rounded.DeleteOutline,"删除 $name","删除服务器上的这一个源"){
                    if(state.network&&state.admin&&!busy){open(YinDialog.Delete);item=o}
                }
            }
        }
    }
    val d=dialog ?: return
    val title=when(d){
        YinDialog.Server->"服务器地址";YinDialog.Login->"账号登录";YinDialog.Admin->"管理员验证"
        YinDialog.Logout->"退出登录";YinDialog.Url->"从链接导入";YinDialog.File->"提交选定音源"
        YinDialog.Delete->"删除音源";YinDialog.Toggle->"切换音源状态"
    }
    fun safeResult(o:JSONObject){
        if(o.optBoolean("requireUnsafe"))throw IllegalStateException("Unsafe VM required; not enabled")
        if(o.has("success")&&!o.optBoolean("success"))throw IllegalStateException("Rejected")
    }
    GlassDialog(onDismissRequest={if(!busy)close()},title=title,confirmButton={
        TextButton(enabled=!busy,onClick={
            val f=first;val p=secret;val script=selected;val row=item
            close()
            runAction(when(d){YinDialog.Server->"服务器已保存";YinDialog.Login->"登录成功";YinDialog.Admin->"管理员验证成功";YinDialog.Logout->"已退出登录";else->"已完成请求并刷新实际列表"}){
                when(d){
                    YinDialog.Server->{withContext(Dispatchers.IO){YinAccountBridge.saveServer(f)};sources=null;onCloudChanged()}
                    YinDialog.Login->{withContext(Dispatchers.IO){YinAccountBridge.login(context,f,p)};sources=null;onCloudChanged()}
                    YinDialog.Admin->withContext(Dispatchers.IO){YinAccountBridge.verifyAdmin(context,p)}
                    YinDialog.Logout->{withContext(Dispatchers.IO){YinAccountBridge.logout()};sources=null;onCloudChanged()}
                    YinDialog.Url->{safeResult(withContext(Dispatchers.IO){YinAccountBridge.importUrl(context,f)});reloadSources()}
                    YinDialog.File->{safeResult(withContext(Dispatchers.IO){YinAccountBridge.upload(context,script)});reloadSources()}
                    YinDialog.Delete->{withContext(Dispatchers.IO){YinAccountBridge.delete(context,row?.optString("id"))};reloadSources()}
                    YinDialog.Toggle->{safeResult(withContext(Dispatchers.IO){YinAccountBridge.toggle(context,row?.optString("id"),!(row?.optBoolean("enabled")?:false))});reloadSources()}
                }
            }
        }){Text(if(d==YinDialog.File)"上传" else "确认")}
    },dismissButton={
        TextButton(enabled=!busy,onClick={close()}){Text("取消")}
    },text={
        Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
            when(d){
                YinDialog.Server->{GlassTextField(first,{first=it},"HTTP(S) URL");Text("服务器地址保存后升级依然保留。保存同一地址不影响登录，仅切换不同地址才清除旧服务凭据。HTTP 不提供加密。")}
                YinDialog.Login->{GlassTextField(first,{first=it},"用户名");GlassTextField(secret,{secret=it},"密码",password=true)
                    if(state.server.startsWith("http://",true))Text("当前服务器使用 HTTP，凭据不经 TLS 加密。")
                    Text("令牌过期时请重新登录，应用不包含默认账号或密码。")}
                YinDialog.Admin->{GlassTextField(secret,{secret=it},"管理员密码",password=true);if(state.server.startsWith("http://",true))Text("当前服务器使用 HTTP，凭据不经 TLS 加密。")}
                YinDialog.Logout->Text("清除当前设备账号和权限凭据，不删除已导入音乐。")
                YinDialog.Url->{GlassTextField(first,{first=it},"已授权脚本地址");Text("服务器会获取并处理该地址。仅提交你有权使用且信任的脚本。")}
                YinDialog.File->{Text("选定文件：${selected?.filename.orEmpty()}。上传或验证会将脚本文本发送到当前服务器。")
                    TextButton(onClick={
                        val file=selected;close()
                        runAction("服务器已返回验证结果"){
                            val result=withContext(Dispatchers.IO){YinAccountBridge.validate(context,file)}
                            safeResult(result)
                            if(!result.optBoolean("success",result.optBoolean("valid",false)))throw IllegalStateException("Validation unconfirmed")
                        }
                    }){Text("仅验证，不上传")}}
                YinDialog.Delete->Text("删除 ${item?.optString("name").orEmpty()}？")
                YinDialog.Toggle->Text("${if(item?.optBoolean("enabled")==true)"禁用" else "启用"} ${item?.optString("name").orEmpty()}？")
            }
        }
    })
}

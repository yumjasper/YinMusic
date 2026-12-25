package com.ttmusic.app;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import org.json.JSONObject;
import java.util.List;

/** Existing authenticated Yin server and exact cloud-list transactions. No
 * upstream provider account or automatic login introduced by the Compose UI. */
public final class YinCloudBridge {
    private YinCloudBridge(){}
    public static boolean ready(Context context){return context.checkSelfPermission(Manifest.permission.INTERNET)==PackageManager.PERMISSION_GRANTED&&Prefs.loggedIn();}
    public static JSONObject snapshot(){JSONObject d=ListStore.data;try{return d==null?null:new JSONObject(d.toString());}catch(Exception bad){return null;}}
    private static boolean allow(Context c,ListStore.Cb callback){if(ready(c))return true;if(callback!=null)App.ui(()->callback.done(false,"请登录 YinMusic 已授权服务后同步歌单"));return false;}
    public static void refresh(Context c,ListStore.Cb cb){if(allow(c,cb))ListStore.refresh(cb);}
    public static void add(Context c,String id,List<Song> songs,ListStore.Cb cb){if(allow(c,cb))ListStore.addSongs(id,songs,cb);}
    public static void remove(Context c,String id,List<String> keys,ListStore.Cb cb){if(allow(c,cb))ListStore.removeSongs(id,keys,cb);}
    public static void rename(Context c,String id,String name,ListStore.Cb cb){if(allow(c,cb))ListStore.renameUserList(id,name,cb);}
    public static void delete(Context c,String id,ListStore.Cb cb){if(allow(c,cb))ListStore.deleteList(id,cb);}
    public static void toggle(Context c,Song song,ListStore.Cb cb){if(allow(c,cb))ListStore.toggleLove(song,cb);}
    public static void reorder(Context c,String id,List<String> keys,ListStore.Cb cb){if(allow(c,cb))ListStore.reorderSongs(id,keys,cb);}
    public static void reorderLists(Context c,List<String> ids,ListStore.Cb cb){if(allow(c,cb))ListStore.reorderUserLists(ids,cb);}
    public static void create(Context c,String name,ListStore.ListCb cb){if(!ready(c)){if(cb!=null)App.ui(()->cb.done(false,"请先登录 YinMusic 已授权服务",null));return;}ListStore.createList(name,cb);}
    public static void createWithSong(Context c,String name,Song song,ListStore.ListCb cb){if(!ready(c)){if(cb!=null)App.ui(()->cb.done(false,"请先登录 YinMusic 已授权服务",null));return;}ListStore.createListAndAdd(name,song,cb);}
}
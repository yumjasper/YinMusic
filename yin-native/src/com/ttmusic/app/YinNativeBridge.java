package com.ttmusic.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Integration boundary only: real existing YinMusic backend, not a replacement
 * for Olbyine Compose pages, gesture host, timing, metadata or visual components.
 * UI transport and snapshots live on the Android main thread; explicit I/O calls
 * run on an IO dispatcher. No initialization performs account or audio requests.
 */
public final class YinNativeBridge {
    public static final String ACTION_STATE=PlayerService.ACTION_STATE;
    private YinNativeBridge() {}
    private static void main(){if(Looper.myLooper()!=Looper.getMainLooper())throw new IllegalStateException("Player service state belongs to main thread");}
    public static final class Snapshot {
        public final List<Song> tracks;
        public final int index,positionMs,durationMs;
        public final boolean playing,preparing,seekPending,enginePrepared,serviceAlive;
        public final long sampledAtElapsedMs;
        public final String quality,mode;
        public final float speed;
        Snapshot(List<Song> tracks,int index,int positionMs,int durationMs,boolean playing,boolean preparing,boolean seekPending,boolean enginePrepared,boolean serviceAlive,String quality,String mode,float speed){
            this.tracks=Collections.unmodifiableList(new ArrayList<>(tracks));this.index=index;this.positionMs=Math.max(0,positionMs);this.durationMs=Math.max(0,durationMs);this.playing=playing;this.preparing=preparing;this.seekPending=seekPending;this.enginePrepared=enginePrepared;this.serviceAlive=serviceAlive;this.quality=quality;this.mode=mode;this.speed=speed;sampledAtElapsedMs=SystemClock.elapsedRealtime();
        }
        public Song current(){return index>=0&&index<tracks.size()?tracks.get(index):null;}
    }
    public static Snapshot snapshot(){
        main(); PlayerService s=PlayerService.get();if(s!=null)return new Snapshot(s.queue,s.currentIndex,s.position,s.duration,s.isPlaying,s.isPreparing,s.isSeekPending(),s.bridgePrepared(),true,s.currentQuality,s.playMode,s.bridgeSpeed());
        List<Song> saved=new ArrayList<>();int index=PlaybackSnapshot.restore(saved);Song cur=index>=0&&index<saved.size()?saved.get(index):null;
        return new Snapshot(saved,index,PlaybackSnapshot.position(cur),cur==null?0:cur.durationSec()*1000,false,false,false,false,false,Prefs.quality(),Prefs.playMode(),PlayerService.bridgeStoredSpeed());
    }
    private static void command(Context c,String action){
        Intent i=new Intent(c,PlayerService.class).setAction(action);
        try{if(Build.VERSION.SDK_INT>=26)c.startForegroundService(i); else c.startService(i);}catch(RuntimeException e){App.toast(App.errMsg(e));}
    }
    public static void playQueue(Context c,List<Song> tracks,int index){main();if(tracks!=null&&!tracks.isEmpty())PlayerService.playQueue(c,tracks,index);}
    public static void playQueueAt(Context c,List<Song> tracks,int index,long positionMs){main();if(tracks!=null&&!tracks.isEmpty())PlayerService.playQueue(c,tracks,index,(int)Math.max(0,Math.min(Integer.MAX_VALUE,positionMs)));}
    public static void restorePaused(List<Song> tracks,int index,long ms){main();if(PlayerService.get()!=null||snapshot().current()!=null||tracks==null||tracks.isEmpty()||index<0||index>=tracks.size())return;persistPaused(tracks,index,(int)Math.max(0,Math.min(Integer.MAX_VALUE,ms)));}
    private static void persistPaused(List<Song> tracks,int index,int position){
        if(tracks.isEmpty())PlaybackSnapshot.clear();else{PlaybackSnapshot.save(tracks,index);PlaybackSnapshot.checkpoint(tracks.get(index),position);}
        try{App.ctx().sendBroadcast(new Intent(ACTION_STATE).setPackage(App.ctx().getPackageName()));}catch(RuntimeException ignored){}
    }
    public static void play(Context c){main();PlayerService s=PlayerService.get();if(s!=null)s.bridgePlay();else if(snapshot().current()!=null)command(c,PlayerService.ACTION_RESUME);}
    public static void pause(Context c){main();PlayerService s=PlayerService.get();if(s!=null)s.bridgePause();}
    public static void toggle(Context c){main();PlayerService s=PlayerService.get();if(s!=null)s.togglePlayPause();else play(c);}
    public static void next(Context c){main();PlayerService s=PlayerService.get();if(s!=null)s.nextUser();else if(snapshot().current()!=null)command(c,PlayerService.ACTION_NEXT);}
    public static void previous(Context c){main();PlayerService s=PlayerService.get();if(s!=null)s.prev();else if(snapshot().current()!=null)command(c,PlayerService.ACTION_PREV);}
    public static void playIndex(Context c,int index){main();PlayerService s=PlayerService.get();if(s!=null)s.playAt(index);else{Snapshot state=snapshot();if(index>=0&&index<state.tracks.size())playQueue(c,state.tracks,index);}}
    public static void seek(long ms){main();PlayerService s=PlayerService.get();if(s!=null&&s.bridgePrepared()&&s.duration>0)s.seekTo((int)Math.max(0,Math.min(ms,s.duration)));}
    public static void playMode(String mode){main();PlayerService s=PlayerService.get();if(s!=null)s.bridgeSetMode(mode);else if(PlayerService.bridgeValidMode(mode))Prefs.put("playMode",mode);}
    public static void playbackSpeed(float speed){main();PlayerService s=PlayerService.get();if(s!=null)s.bridgeSetSpeed(speed);else PlayerService.bridgeStoreSpeed(speed);}
    public static void quality(String quality){main();if(!"128k".equals(quality)&&!"320k".equals(quality)&&!"flac".equals(quality)&&!"flac24bit".equals(quality))return;PlayerService s=PlayerService.get();if(s!=null)s.switchQuality(quality);}
    public static void refreshCarMode(){main();PlayerService s=PlayerService.get();if(s!=null)s.bridgeRefreshCarMode();}
    public static void insertNext(List<Song> tracks){main();PlayerService s=PlayerService.get();if(s!=null)s.bridgeAdd(tracks,true);else addPaused(tracks,true);}
    public static void enqueue(List<Song> tracks){main();PlayerService s=PlayerService.get();if(s!=null)s.bridgeAdd(tracks,false);else addPaused(tracks,false);}
    public static void moveQueue(int from,int to){main();PlayerService s=PlayerService.get();if(s!=null){s.bridgeMove(from,to);return;}Snapshot state=snapshot();if(from<0||to<0||from>=state.tracks.size()||to>=state.tracks.size()||from==to)return;List<Song> rows=new ArrayList<>(state.tracks);rows.add(to,rows.remove(from));int index=state.index;if(index==from)index=to;else if(from<index&&index<=to)index--;else if(to<=index&&index<from)index++;persistPaused(rows,index,state.positionMs);}
    public static void removeQueue(int index){main();PlayerService s=PlayerService.get();if(s!=null){s.bridgeRemove(index);return;}Snapshot state=snapshot();if(index<0||index>=state.tracks.size())return;List<Song> rows=new ArrayList<>(state.tracks);rows.remove(index);int current=state.index;if(index==current){current=Math.min(index,rows.size()-1);persistPaused(rows,current,0);}else{if(index<current)current--;persistPaused(rows,current,state.positionMs);}}
    private static void addPaused(List<Song> tracks,boolean next){if(tracks==null||tracks.isEmpty())return;Snapshot state=snapshot();List<Song> rows=new ArrayList<>(state.tracks);List<Song> valid=new ArrayList<>();for(Song song:tracks)if(song!=null)valid.add(song);if(valid.isEmpty())return;rows.addAll(next?Math.min(rows.size(),state.index+1):rows.size(),valid);persistPaused(rows,Math.max(0,state.index),state.positionMs);}

    // Explicit standard SAF and actual local files only; no permission bypass.
    public static void chooseLocal(Activity a){LocalImport.choose(a);}
    public static boolean handleLocalResult(Activity a,int request,int result,Intent data){return LocalImport.handle(a,request,result,data);}
    public static List<Song> localLibrary(Context c)throws Exception{return DownloadedMusic.scan(c.getApplicationContext());}
    public static File localArtwork(Context c,Song s)throws Exception{return GrantedAudio.isSong(s)?GrantedAudio.artwork(c,s):s!=null&&LocalImport.isImported(s)&&LocalImport.coverMatches(s.img,s.id)?LocalImport.coverFile(c,s.img,s.id):null;}
    public static Song importGrantedAudio(Context c, android.net.Uri uri)throws Exception{return LocalImport.importSelectedAudio(c,uri);}
    public static List<android.content.UriPermission> persistedAudioGrants(Context c){
        return Collections.unmodifiableList(new ArrayList<>(c.getContentResolver().getPersistedUriPermissions()));
    }
    public static Song registerGrantedAudio(Context c,android.net.Uri uri,String id,String name,String title,String artist,String album,long durationMs,String cover,List<android.content.UriPermission> permissions)throws Exception{
        return GrantedAudio.register(c,uri,id,name,title,artist,album,durationMs,cover,permissions);
    }
    public static boolean isGrantedAudio(Song song){return GrantedAudio.isSong(song);}
    /** App installs the original local library's exact-row resolver before creating playback. */
    public interface GrantedMediaSource {
        GrantedMediaData lookup(String originalTrackId,String exactDocumentUri,boolean includeLyrics)throws Exception;
    }
    public static void setGrantedMediaSource(GrantedMediaSource source){GrantedAudio.setOriginalSource(source);}
    public static long grantedMediaRevision(Song song){return GrantedAudio.revision(song);}
    public static void grantedMediaChanged(String originalTrackId){
        GrantedAudio.changed(originalTrackId);
        App.ui(()->{
            PlayerService service=PlayerService.get();
            if(service!=null)service.bridgeGrantedMediaChanged(originalTrackId);
        });
    }
    public static void cacheGrantedLyrics(Context c,Song song,Map<String,String> documents)throws Exception{
        if(!GrantedAudio.isSong(song)||documents.isEmpty())return;
        GrantedAudio.storeLyrics(c,song,documents);
    }
    public static void refreshNotificationLyrics(){main();PlayerService s=PlayerService.get();if(s!=null)s.refreshNotificationLyrics();}
    public static boolean notificationLyrics(){return "on".equals(Prefs.get("notificationLyrics","off"));}
    public static void notificationLyrics(boolean enabled){main();Prefs.put("notificationLyrics",enabled?"on":"off");refreshNotificationLyrics();}
    public static boolean resumeAfterSwitch(){return "on".equals(Prefs.get("resumeAfterSwitch","off"));}
    public static void resumeAfterSwitch(boolean enabled){main();Prefs.put("resumeAfterSwitch",enabled?"on":"off");}
    public static String carMode(){return Prefs.get("carUiMode","auto");}
    public static void carMode(String mode){main();if("auto".equals(mode)||"on".equals(mode)||"off".equals(mode)){Prefs.put("carUiMode",mode);refreshCarMode();}}
    public static String preferredQuality(){return Prefs.quality();}
    public static void preferredQuality(String quality){main();if("128k".equals(quality)||"320k".equals(quality)||"flac".equals(quality)||"flac24bit".equals(quality))Prefs.put("quality",quality);}

    public static Map<String,String> localLyricDocuments(Context c,Song s)throws Exception{return DownloadedMusic.lyricDocuments(c,s);}
    public static NativeLyricOverlay.Attachment readSelectedLyric(Context c,android.net.Uri uri)throws Exception{
        return NativeLyricOverlay.readSelected(c,uri);
    }
    public static String localLyricAudioStem(Context c,Song song)throws Exception{return NativeLyricOverlay.audioStem(c,song);}
    public static boolean hasManualLocalLyrics(Context c,Song song){return NativeLyricOverlay.hasManual(c,song);}
    public static void attachLocalLyrics(Context c,Song song,List<NativeLyricOverlay.Attachment> selected)throws Exception{
        NativeLyricOverlay.attach(c,song,selected);
    }
    public static TimedLyrics.Document actualLyrics(Context c,Song s)throws Exception{return LyricsRepository.load(c,s);}
    public static void downloadSong(Context c,Song s,String quality){Downloader.downloadSong(c,s,quality);}
    public static void downloadLyrics(Context c,Song s){Downloader.downloadLyric(c,s);}

    public static JSONObject lists(){JSONObject raw=ListStore.data;return raw==null?null:ListStore.normalize(raw);}
    public static List<Song> listSongs(String id){JSONObject raw=ListStore.data;return raw==null?Collections.emptyList():ListStore.songs(raw,id);}
    public static boolean favorite(Song s){return ListStore.isLoved(s);}
    public static void refreshLists(ListStore.Cb callback){ListStore.refresh(callback);}
    public static void toggleFavorite(Song s,ListStore.Cb callback){ListStore.toggleLove(s,callback);}
    public static void addToList(String id,Song s,ListStore.Cb callback){ListStore.addSong(id,s,callback);}
    public static void removeFromList(String id,String key,ListStore.Cb callback){ListStore.removeSong(id,key,callback);}
    public static void createList(String name,ListStore.ListCb callback){ListStore.createList(name,callback);}
    public static void deleteList(String id,ListStore.Cb callback){ListStore.deleteList(id,callback);}

    // These call the already-existing YinMusic API only after an explicit UI user
    // action. No upstream Olbyine account/service initialization, no new source.
    public static void onUiForeground(Context context){
        main();
        if(!CarUi.isEnabled(context))return;
        VoiceRegistrar.forceRegister(context);
        PlayerService service=PlayerService.get();
        if(service!=null)service.resumeIfPausedByFocusLoss();
    }
    public static boolean carEnabled(Context context){return CarUi.isEnabled(context);}
    public static String appearance(){return Prefs.get("uiAppearance","system");}
    public static boolean glassPreference(){return !"classic".equals(Prefs.get("systemSkin","glass"));}
    public static void appearance(String value){if("system".equals(value)||"light".equals(value)||"dark".equals(value))Prefs.put("uiAppearance",value);}
    public static void glassPreference(boolean enabled){Prefs.put("systemSkin",enabled?"glass":"classic");}
    public static boolean loggedIn(){return Prefs.loggedIn();}
    public static JSONObject stats()throws Exception{return Api.homeStats();}
    public static JSONArray search(String query,String source,int page)throws Exception{return source==null||source.isEmpty()||"all".equals(source)?Api.aggregateSearch(query,page):Api.searchOne(query,source,page);}
    public static JSONArray hotSearch(String source){return Api.hotSearch(source);}
    public static JSONArray tipSearch(String query,String source){return Api.tipSearch(query,source);}
    public static JSONObject charts(String source)throws Exception{return Api.leaderboardBoards(source);}
    public static JSONObject chartSongs(String source,String id,int page)throws Exception{return Api.leaderboardList(source,id,page);}
    public static JSONObject songListTags(String source)throws Exception{return Api.songListTags(source);}
    public static JSONObject songLists(String source,String tag,String sort,int page)throws Exception{return Api.songListList(source,tag,sort,page);}
    public static JSONObject songListDetails(String source,String id,int page)throws Exception{return Api.songListDetail(source,id,page);}
    public static JSONObject searchSongLists(String source,String query,int page)throws Exception{return Api.songListSearch(source,query,page);}
}
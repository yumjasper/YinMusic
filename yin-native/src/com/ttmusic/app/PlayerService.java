package com.ttmusic.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.MediaDescription;
import android.media.browse.MediaBrowser;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.Bundle;
import android.service.media.MediaBrowserService;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

public class PlayerService extends MediaBrowserService implements MediaPlayer.OnPreparedListener,
        MediaPlayer.OnCompletionListener, MediaPlayer.OnErrorListener, AudioManager.OnAudioFocusChangeListener {

    public static final String ACTION_STATE = "com.ttmusic.app.PLAYER_STATE";
    public static final String ACTION_TOGGLE = "com.ttmusic.app.PLAYER_TOGGLE";
    private static final String ACTION_PAUSE = "com.ttmusic.app.PLAYER_PAUSE";
    public static final String ACTION_NEXT = "com.ttmusic.app.PLAYER_NEXT";
    static final String ACTION_RESUME = "com.ttmusic.app.PLAYER_RESUME";
    public static final String ACTION_PREV = "com.ttmusic.app.PLAYER_PREV";
    public static final String ACTION_STOP = "com.ttmusic.app.PLAYER_STOP";
    public static final String ACTION_PLAY_PENDING = "com.ttmusic.app.PLAYER_PLAY_PENDING";

    private static final String ACTION_KEEP_PLAYBACK = "com.ttmusic.app.PLAYER_KEEP_PLAYBACK";
    private static final String BROWSE_ROOT = "ttmusic";
    private static final String BROWSE_PLAY = "ttmusic:play";
    private static final String CHANNEL_ID = "ttm_playback";
    private static final int NOTIF_ID = 1001;

    public static PlayerService instance;
    private static List<Song> pendingQueue;
    private static int pendingIndex;
    private static int pendingQueueStartMs;

    public final List<Song> queue = new ArrayList<>();
    public int currentIndex = -1;
    public String playMode = "list";
    public boolean isPreparing = false;
    public boolean isPlaying = false;
    public int position = 0;
    public int duration = 0;
    public String currentQuality = "";
    public String resolvedUrl = "";
    public volatile int playToken = 0;

    private int errorStreak = 0;
    private int pendingSeek = 0;
    private MediaPlayer mp;
    private final SeekFence seekFence=new SeekFence();
    private boolean restartAfterSeek;
    private boolean prepared = false;
    private boolean startedForeground = false;
    private boolean notificationPublished;
    private boolean focusRegistered;
    private boolean playbackFailed;
    private Song notificationLyricSong;
    private List<LrcParser.Line> notificationLyricLines = Collections.emptyList();
    private TimedLyrics.Document notificationLyricDocument;
    private int notificationLyricGeneration;
    private String notificationLyric = "";
    // A paused session may remain available in SystemUI, but is not a
    // permanently-running media foreground service on phones.
    private final Runnable releaseIdleForeground = () -> {
        if (CarUi.isEnabled(this) || isPlaying || isPreparing) return;
        resumeOnFocus = false;
        abandonFocus();
        if (startedForeground) {
            stopForeground(STOP_FOREGROUND_DETACH);
            startedForeground = false;
        }
        sendState();
        if (notificationPublished) {
            try {
                NotificationManager nm = getSystemService(NotificationManager.class);
                if (nm != null) nm.notify(NOTIF_ID, buildNotification());
            } catch (RuntimeException ignored) {}
        }
    };
    private boolean stoppedByRequest = false;
    private String qualityOverride = null;
    private boolean resumeOnFocus = false;
    private boolean hasFocus = false;
    /** 是否因其他音乐应用（如 QQ音乐）抢占音频焦点而暂停，回到本应用时自动恢复播放。 */
    public boolean pausedByFocusLoss = false;

    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    private MediaSession mediaSession;
    private final Handler ticker = new Handler(Looper.getMainLooper());
    // A slow streaming seek is not reported as finished. A warning preserves the user's control.
    private final Runnable seekWarning=()->{if(seekFence.pending())App.toast("定位尚未完成，请稍候或切换歌曲");};
    private final Handler focusHandler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final Runnable tickRun = new Runnable() {
        @Override
        public void run() {
            if (mp != null && prepared) {
                try {
                    position=seekFence.position(mp.getCurrentPosition(),position);
                    int d = mp.getDuration();
                    if (d > 0) duration = d;
                } catch (Throwable ignored) {
                }
                sendState();
            }
            if (isPlaying && Math.abs(position-checkpointMs)>=10000) {
                PlaybackSnapshot.checkpoint(currentSong(),position);
                checkpointMs=position;
            }
            if (isPlaying) ticker.postDelayed(this, 350);
        }
    };

    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) {
                if (isPlaying || isPreparing || resumeOnFocus) pauseByRequest();
            }
        }
    };

    // ------------------------------------------------------------------ 静态入口

    public static void playQueue(Context c, List<Song> songs, int index) { playQueue(c,songs,index,0); }
    public static void playQueue(Context c,List<Song> songs,int index,int startMs){
        if(c==null||songs==null||songs.isEmpty())return;
        pendingQueue=new ArrayList<>(songs);pendingIndex=Math.max(0,Math.min(index,songs.size()-1));pendingQueueStartMs=Math.max(0,startMs);
        Intent i = new Intent(c, PlayerService.class).setAction(ACTION_PLAY_PENDING);
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Throwable t) {
            try {
                c.startService(i);
            } catch (Throwable t2) {
                App.toast("无法启动播放服务：" + App.errMsg(t2));
            }
        }
    }

    public static PlayerService get() {
        return instance;
    }

    // ------------------------------------------------------------------ 生命周期

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        playMode = Prefs.playMode();
        olbyineSpeed=bridgeStoredSpeed();
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        createChannel();
        IntentFilter noisyFilter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(noisyReceiver, noisyFilter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(noisyReceiver, noisyFilter);
        }
        currentIndex = PlaybackSnapshot.restore(queue);
        position=pendingSeek=PlaybackSnapshot.position(currentSong());
        // A cold visible car binding only publishes standard media identity/state.
        // Do not fetch remote artwork solely because the launcher opened the Activity.
        Song restored=currentSong();
        if (!CarUi.isEnabled(this) || restored != null && (restored.img.isEmpty()
                || GrantedAudio.isSong(restored) || LocalImport.coverMatches(restored.img,restored.key())))
            loadArtwork(restored);
        initMediaSession();
        updateMediaSessionState();
        if (CarUi.isEnabled(this)) VoiceRegistrar.forceRegister(this);
    }

    private void createChannel() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "音乐播放", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Yin-Music 后台播放控制");
        ch.setShowBadge(false);
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        // These service PendingIntents do not request playback and must not
        // promote/recreate a media foreground service merely to pause/stop it.
        if (ACTION_STOP.equals(action)) {
            stopByRequest();
            return START_NOT_STICKY;
        }
        if (ACTION_PAUSE.equals(action)) {
            pauseByRequest();
            if (!startedForeground && !notificationPublished) stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (action == null && !isPlaying && !isPreparing) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        // Every startForegroundService delivery must promote before attempting
        // audio focus, including Android 15+ background media resume.
        if (!startForegroundCompat()) {
            if (!isPlaying && !isPreparing) stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (CarUi.isEnabled(this) && !Intent.ACTION_MEDIA_BUTTON.equals(action)) VoiceRegistrar.register(this);
        if (ACTION_KEEP_PLAYBACK.equals(action)) {
            scheduleIdleForeground();
            return START_NOT_STICKY;
        }
        if (currentSong() == null && !ACTION_PLAY_PENDING.equals(action)) {
            stopAll();
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        if (Intent.ACTION_MEDIA_BUTTON.equals(action)) {
            handleMediaKey(mediaKeyEvent(intent), "service");
        } else if (ACTION_PLAY_PENDING.equals(action)) {
            List<Song> q = pendingQueue;
            int idx=pendingIndex, startMs=pendingQueueStartMs;
            pendingQueue=null;pendingQueueStartMs=0;
            if(q!=null&&!q.isEmpty()){
                playQueue(q,idx,startMs);
            } else if (!isPlaying && !isPreparing) {
                stopAll();
                stopSelf(startId);
            }
        } else if (ACTION_RESUME.equals(action)) {
            playFromController();
        } else if (ACTION_TOGGLE.equals(action)) {
            togglePlayPause();
        } else if (ACTION_NEXT.equals(action)) {
            nextUser();
        } else if (ACTION_PREV.equals(action)) {
            prev();
        }
        return START_NOT_STICKY;
    }

    @Override
    public BrowserRoot onGetRoot(String clientPackageName, int clientUid, Bundle rootHints) {
        // Mobile media resumption is not a general-purpose private-library
        // browser. Preserve existing explicitly selected automotive behavior.
        CarControllerPolicy.Caller caller = CarControllerTrust.browserCaller(this, clientPackageName, clientUid);
        boolean allowed=allowsBrowser(caller);
        if (CarUi.isEnabled(this)) Log.i("YinVehicleMedia", "Browser root caller="+caller.name()+" accepted="+allowed);
        if (!allowed) return null;
        return new BrowserRoot(BROWSE_ROOT, null);
    }

    private boolean allowsBrowser(CarControllerPolicy.Caller caller) {
        return CarControllerPolicy.trustedBrowser(caller, CarUi.isBydVehicle(this), CarUi.isEnabled(this));
    }

    private CarControllerPolicy.Caller currentController() {
        if (mediaSession == null || Build.VERSION.SDK_INT < 28) return CarControllerPolicy.Caller.UNKNOWN;
        try { return CarControllerTrust.mediaCaller(this, mediaSession.getCurrentControllerInfo()); }
        catch (RuntimeException unavailable) { return CarControllerPolicy.Caller.UNKNOWN; }
    }

    private boolean allowsController(CarControllerPolicy.Operation action) {
        return CarControllerPolicy.allows(action, currentController(), CarUi.isBydVehicle(this),
                CarUi.isEnabled(this));
    }

    private boolean allowsCurrentBrowser() {
        if (Build.VERSION.SDK_INT < 28) return false;
        try { return allowsBrowser(CarControllerTrust.mediaCaller(this, getCurrentBrowserInfo())); }
        catch (RuntimeException unavailable) { return false; }
    }

    @Override
    public void onLoadChildren(String parentId, Result<List<MediaBrowser.MediaItem>> result) {
        if (!BROWSE_ROOT.equals(parentId) || !allowsCurrentBrowser()) {
            result.sendResult(Collections.emptyList());
            return;
        }
        List<MediaBrowser.MediaItem> items=new ArrayList<>();
        String[] labels={"继续播放","随心听","我的收藏","最近播放","已下载歌曲"};
        int browserCount = CarUi.isEnabled(this) ? BROWSE_IDS.length : 1;
        if (!CarUi.isEnabled(this) && currentSong() == null) browserCount = 0;
        for (int i=0;i<browserCount;i++) {
            MediaDescription item=new MediaDescription.Builder()
                    .setMediaId(BROWSE_IDS[i]).setTitle(labels[i]).build();
            items.add(new MediaBrowser.MediaItem(item,MediaBrowser.MediaItem.FLAG_PLAYABLE));
        }
        result.sendResult(items);
    }

    private static final String[] BROWSE_IDS={BROWSE_PLAY,"ttmusic:mix","ttmusic:favorites",
            "ttmusic:recent","ttmusic:downloads"};
    private android.graphics.Bitmap artwork;
    private Song artSong, publishedSong;
    private long artMediaRevision=-1;
    private long artRequestGeneration;
    private long publishedDuration=-1;
    private int queueStart=-1, queueEnd=-1;
    private int checkpointMs;
    private long queueBase;

    private void publishQueue() {
        if (mediaSession==null || currentSong()==null) return;
        if (!CarUi.isEnabled(this)) {
            // Only now-playing metadata goes to the phone media surface.
            if (queueStart != -2) {
                mediaSession.setQueue(null);
                mediaSession.setQueueTitle(null);
                queueStart = queueEnd = -2;
            }
            return;
        }
        if (currentIndex>=queueStart && currentIndex<queueEnd) return;
        // Bound Binder traffic even for very large imported lists.
        int start=Math.min(Math.max(0,currentIndex-20),Math.max(0,queue.size()-40));
        int end=Math.min(queue.size(),start+40);
        List<MediaSession.QueueItem> window=new ArrayList<>();
        for(int i=start;i<end;i++) {
            Song song=queue.get(i);
            MediaDescription desc=new MediaDescription.Builder().setMediaId(song.key())
                    .setTitle(Ui.trim(song.name,150)).setSubtitle(Ui.trim(song.singer,120)).build();
            window.add(new MediaSession.QueueItem(desc,queueBase+i));
        }
        mediaSession.setQueueTitle("播放队列 · "+queue.size());
        mediaSession.setQueue(window);
        queueStart=start;
        queueEnd=end;
    }

    android.graphics.Bitmap artworkForUi() {
        return artSong==null || (artSong.img.isEmpty()&&!GrantedAudio.isSong(artSong))?null:artwork;
    }

    private void loadArtwork(Song song) {
        final long revision=GrantedAudio.revision(song);
        if (artSong==song&&artMediaRevision==revision) return;
        artSong=song;artMediaRevision=revision;
        final long artworkRequest=++artRequestGeneration;
        artwork=null;
        if (song==null) return;
        if(GrantedAudio.isSong(song))AlbumTheme.set(null);
        if (song.img.isEmpty()&&!GrantedAudio.isSong(song)) {
            AlbumTheme.set(null);
            artwork=android.graphics.Bitmap.createScaledBitmap(ImageLoader.defaultCover(this),240,240,true);
            return;
        }
        ImageLoader.sessionArt(song, bitmap -> {
            if(instance!=this||artworkRequest!=artRequestGeneration||artSong!=song||song!=currentSong()||revision!=GrantedAudio.revision(song))return;
            AlbumTheme.set(bitmap);
            artwork=bitmap;
            publishedSong=null;
            sendState();
            updateNotification();
        });
    }

    void bridgeGrantedMediaChanged(String trackId){
        Song current=currentSong();
        if(!GrantedAudio.isSong(current)||!trackId.equals(current.raw.optString("olbyTrackId","")))return;
        loadArtwork(current);
        refreshNotificationLyrics();
        sendState();updateNotification();
    }

    private boolean ensureStartedForPlayback() {
        ticker.removeCallbacks(releaseIdleForeground);
        if (startedForeground) return true;
        try {
            startForegroundService(new Intent(this, PlayerService.class).setAction(ACTION_KEEP_PLAYBACK));
            // For a session callback on an already bound service, onStartCommand
            // is asynchronous. Promote now before any requestAudioFocus.
            return startForegroundCompat();
        } catch (RuntimeException e) {
            android.util.Log.w("TTMusicPlayer", "System did not allow starting media playback", e);
            return false;
        }
    }

    private void playFromController() {
        if (isPlaying || isPreparing || currentSong() == null) return;
        if (prepared) resumeInternal();
        else startCurrent();
    }

    /** Only a verified in-callback media controller may select a new private library item. */
    private void playFromSessionController() {
        if (currentSong() != null) {
            playFromController();
        } else if (!isPlaying && !isPreparing
                && allowsController(CarControllerPolicy.Operation.CAR_LIBRARY)) {
            VoiceSearch.playRandomFallback(this);
        }
    }

    @Override
    public void onDestroy() {
        PlaybackSnapshot.checkpoint(currentSong(), position);
        clearNotificationLyrics();
        playToken++;
        ticker.removeCallbacksAndMessages(null);
        focusHandler.removeCallbacksAndMessages(null);
        try {
            unregisterReceiver(noisyReceiver);
        } catch (Throwable ignored) {
        }
        releasePlayer();
        abandonFocus();
        if (mediaSession != null) {
            try {
                mediaSession.setActive(false);
                mediaSession.release();
            } catch (Throwable ignored) {
            }
            mediaSession = null;
        }
        VoiceStateReporter.reset();
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Throwable ignored) {
        }
        startedForeground = false;
        cancelPlaybackNotification();
        isPlaying = false;
        isPreparing = false;
        if (instance == this) instance = null;
        sendState();
        super.onDestroy();
    }

    private void stopAll() {
        clearNotificationLyrics();
        PlaybackSnapshot.checkpoint(currentSong(), position);
        playToken++;
        ticker.removeCallbacksAndMessages(null);
        releasePlayer();
        isPlaying = false;
        isPreparing = false;
        resumeOnFocus = false;
        pausedByFocusLoss = false;
        pendingSeek = 0;
        abandonFocus();
        stopForeground(STOP_FOREGROUND_REMOVE);
        startedForeground = false;
        cancelPlaybackNotification();
        sendState();
    }

    public Song currentSong() {
        if (currentIndex < 0 || currentIndex >= queue.size()) return null;
        return queue.get(currentIndex);
    }

    // ------------------------------------------------------------------ 播放控制

    public void playQueue(List<Song> songs, int index) { playQueue(songs,index,0); }
    private void playQueue(List<Song> songs,int index,int startMs){
        if (songs == null || songs.isEmpty()) return;
        queueBase+=queue.size()+1L;
        queueStart=queueEnd=-1;
        queue.clear();
        queue.addAll(songs);
        currentIndex = Math.max(0, Math.min(index, queue.size() - 1));
        pendingSeek = Math.max(0,startMs);
        errorStreak = 0;
        startCurrent();
    }

    public void playAt(int idx) {
        if (idx < 0 || idx >= queue.size()) return;
        currentIndex = idx;
        pendingSeek = 0;
        errorStreak = 0;
        startCurrent();
    }

    private void playOffset(int delta) {
        if (queue.isEmpty()) return;
        int n = (currentIndex + delta) % queue.size();
        if (n < 0) n += queue.size();
        currentIndex = n;
        pendingSeek = 0;
        startCurrent();
    }

    public void nextUser() {
        playOffset(1);
    }

    public void prev() {
        if (queue.isEmpty()) return;
        if (prepared && position > 3000) {
            seekTo(0);
            return;
        }
        playOffset(-1);
    }

    public void togglePlayPause() {
        if (queue.isEmpty()) return;
        if (isPlaying || isPreparing || resumeOnFocus) pauseByRequest();
        else playFromController();
    }

    static KeyEvent mediaKeyEvent(Intent intent) {
        if (intent == null || !Intent.ACTION_MEDIA_BUTTON.equals(intent.getAction())) return null;
        try {
            return intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
        } catch (RuntimeException e) {
            Log.w("TTMusicPlayer", "Invalid media-button event", e);
            return null;
        }
    }

    boolean handleMediaKey(KeyEvent event, String source) {
        if (event == null) return false;
        int key = event.getKeyCode();
        switch (key) {
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_MEDIA_STOP:
                break;
            case KeyEvent.KEYCODE_HEADSETHOOK:
                if (CarUi.isEnabled(this)) break;
                return false;
            default:
                return false;
        }
        // Android media-button delivery can include both press and release.
        if (event.getAction() != KeyEvent.ACTION_DOWN || event.getRepeatCount() != 0) return true;
        Log.d("TTMusicPlayer", "Media key source=" + source + " key=" + KeyEvent.keyCodeToString(key));
        switch (key) {
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                if (currentSong() != null) playFromController();
                break;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                pauseByRequest();
                break;
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                nextUser();
                break;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                prev();
                break;
            case KeyEvent.KEYCODE_MEDIA_STOP:
                stopByRequest();
                break;
            default:
                togglePlayPause();
                break;
        }
        return true;
    }

    private void pauseByRequest() {
        // Cancel already-scheduled error retries as well as active buffering;
        // a user pause must never auto-advance later.
        playToken++;
        ticker.removeCallbacksAndMessages(null);
        pausedByFocusLoss = false;
        resumeOnFocus = false;
        // A resumable car pause is silent and keeps only focus we already hold.
        boolean keepFocus = hasFocus && prepared && mp != null && !isPreparing && CarUi.isEnabled(this);
        try {
            if (isPreparing) cancelPreparation();
            else pauseInternal();
        } finally {
            if (!keepFocus) abandonFocus();
            scheduleIdleForeground();
        }
        Log.d("TTMusicPlayer", "Pause published; sessionActive="
                + (mediaSession != null && mediaSession.isActive()) + "; focusHeld=" + hasFocus);
    }

    private void stopByRequest() {
        Log.d("TTMusicPlayer", "Stop requested");
        stoppedByRequest = true;
        stopAll();
        stopSelf();
    }

    private void cancelPreparation() {
        playToken++;
        releasePlayer();
        isPreparing = false;
        isPlaying = false;
        pendingSeek = Math.max(0,position);
        sendState();
        updateNotification();
    }

    private void pauseInternal() {
        try {
            if (mp != null && prepared) {
                if (mp.isPlaying()) mp.pause();
                position=seekFence.position(mp.getCurrentPosition(),position);
            }
        } catch (Throwable ignored) {
        }
        isPlaying = false;
        PlaybackSnapshot.checkpoint(currentSong(),position);
        ticker.removeCallbacks(tickRun);
        sendState();
        updateNotification();
    }

    private void resumeInternal() {
        if (mp == null || !prepared || !ensureStartedForPlayback()) return;
        if (!requestFocus()) {
            sendState();
            updateNotification();
            if (!resumeOnFocus) scheduleIdleForeground();
            return;
        }
        try {
            resumeOnFocus = false;
            pausedByFocusLoss = false;
            mp.start();
            applyBridgeSpeed(mp);
            playbackFailed = false;
            isPlaying = true;
            startTicker();
            sendState();
            updateNotification();
        } catch (Throwable t) {
            playbackFailed = true;
            isPlaying = false;
            abandonFocus();
            sendState();
            updateNotification();
            scheduleIdleForeground();
            App.toast("恢复播放失败：" + App.errMsg(t));
        }
    }

    // Native backend adapter for the original Olbyine Compose player.
    // No duplicate player or independent UI clock is created.
    private float olbyineSpeed = 1f;
    boolean bridgePrepared(){return prepared&&!isPreparing;}
    float bridgeSpeed(){return olbyineSpeed;}
    static boolean bridgeValidMode(String mode){return "list".equals(mode)||"single".equals(mode)||"random".equals(mode)||"order".equals(mode);}
    static float bridgeStoredSpeed(){try{float v=Float.parseFloat(Prefs.get("playbackSpeed","1.0"));return Float.isFinite(v)&&v>=.5f&&v<=2f?v:1f;}catch(RuntimeException invalid){return 1f;}}
    static void bridgeStoreSpeed(float speed){if(Float.isFinite(speed)&&speed>=.5f&&speed<=2f)Prefs.put("playbackSpeed",Float.toString(speed));}
    void bridgePlay(){if(currentSong()!=null)playFromController();}
    void bridgePause(){if(currentSong()!=null&&(isPlaying||isPreparing||resumeOnFocus))pauseByRequest();}
    void bridgeSetMode(String mode){if(!bridgeValidMode(mode))return;playMode=mode;Prefs.put("playMode",mode);sendState();}
    private void applyBridgeSpeed(MediaPlayer playing){
        if(playing==null||playing!=mp||!prepared)return;
        try{playing.setPlaybackParams(playing.getPlaybackParams().setSpeed(olbyineSpeed));}
        catch(RuntimeException unsupported){
            try{olbyineSpeed=playing.getPlaybackParams().getSpeed();}catch(RuntimeException absent){olbyineSpeed=1f;}
            if(!Float.isFinite(olbyineSpeed)||olbyineSpeed<.5f||olbyineSpeed>2f)olbyineSpeed=1f;
            bridgeStoreSpeed(olbyineSpeed);App.toast("当前音频不支持该播放速度");
        }
    }
    void bridgeSetSpeed(float speed){
        if(!Float.isFinite(speed)||speed<.5f||speed>2f)return;
        olbyineSpeed=speed;bridgeStoreSpeed(speed);
        // MediaPlayer.setPlaybackParams on a paused player can restart it;
        // defer until the genuine next resume or prepared callback instead.
        if(isPlaying&&!isPreparing&&mp!=null&&prepared)applyBridgeSpeed(mp);
        sendState();updateNotification();
    }
    private void bridgeQueueChanged(){queueBase+=queue.size()+1L;queueStart=queueEnd=-1;if(currentSong()!=null)PlaybackSnapshot.save(queue,currentIndex);else PlaybackSnapshot.clear();sendState();updateNotification();}
    void bridgeRefreshCarMode(){
        queueStart=queueEnd=-1;publishedSong=null;sendState();updateNotification();
        if(CarUi.isEnabled(this)&&CarUi.isBydVehicle(this))VoiceRegistrar.forceRegister(this);
    }
    void bridgeAdd(List<Song> tracks,boolean next){
        if(tracks==null||tracks.isEmpty())return;ArrayList<Song> valid=new ArrayList<>();for(Song song:tracks)if(song!=null)valid.add(song);if(valid.isEmpty())return;
        if(queue.isEmpty()){queue.addAll(valid);currentIndex=0;position=pendingSeek=0;duration=queue.get(0).durationSec()*1000;loadArtwork(currentSong());}
        else queue.addAll(next?Math.min(queue.size(),Math.max(0,currentIndex+1)):queue.size(),valid);
        bridgeQueueChanged();
    }
    void bridgeMove(int from,int to){
        if(from<0||to<0||from>=queue.size()||to>=queue.size()||from==to)return;
        int old=currentIndex;Song moved=queue.remove(from);queue.add(to,moved);
        if(old==from)currentIndex=to;else if(from<old&&old<=to)currentIndex=old-1;else if(to<=old&&old<from)currentIndex=old+1;
        bridgeQueueChanged();
    }
    void bridgeRemove(int index){
        if(index<0||index>=queue.size())return;
        boolean current=index==currentIndex,wasActive=isPlaying||isPreparing;
        queue.remove(index);
        if(queue.isEmpty()){
            currentIndex=-1;position=duration=0;PlaybackSnapshot.clear();stopByRequest();return;
        }
        if(!current){if(index<currentIndex)currentIndex--;bridgeQueueChanged();return;}
        currentIndex=Math.min(index,queue.size()-1);queueBase+=queue.size()+1L;queueStart=queueEnd=-1;
        if(wasActive){playAt(currentIndex);return;}
        // Removing a paused current selection must not start another song.
        playToken++;ticker.removeCallbacksAndMessages(null);releasePlayer();clearNotificationLyrics();abandonFocus();
        isPreparing=isPlaying=resumeOnFocus=false;pausedByFocusLoss=false;stoppedByRequest=false;playbackFailed=false;
        position=pendingSeek=0;duration=currentSong().durationSec()*1000;currentQuality="";resolvedUrl="";
        publishedSong=null;publishedDuration=-1;loadArtwork(currentSong());PlaybackSnapshot.checkpoint(currentSong(),0);
        bridgeQueueChanged();
    }
    public boolean isSeekPending(){return seekFence.pending();}
    private void issueSeek(MediaPlayer player,int target){
        // Android's int overload uses previous sync. API26+ closest seek is preferable for exact lyric alignment.
        player.seekTo((long)target,MediaPlayer.SEEK_CLOSEST);
        ticker.removeCallbacks(seekWarning);ticker.postDelayed(seekWarning,8000);
    }
    private void requestEngineSeek(MediaPlayer player,int target){
        position=target;int issue=seekFence.request(target);
        if(issue>=0)issueSeek(player,issue);
    }
    private void seekFailed(MediaPlayer player){
        boolean needsRestart=restartAfterSeek;
        seekFence.reset();ticker.removeCallbacks(seekWarning);restartAfterSeek=false;
        try{int actual=player.getCurrentPosition();if(actual>=0)position=actual;}catch(RuntimeException ignored){}
        if(needsRestart&&isPlaying){
            try{if(!player.isPlaying()){isPlaying=false;playbackFailed=true;abandonFocus();scheduleIdleForeground();}}
            catch(RuntimeException ignored){isPlaying=false;playbackFailed=true;abandonFocus();scheduleIdleForeground();}
        }
        if(isPlaying)startTicker();
        sendState();updateNotification();
    }
    public void seekTo(int ms){
        if(mp==null||!prepared)return;
        int target=Math.max(0,ms);if(duration>0)target=Math.min(duration,target);
        try{
            requestEngineSeek(mp,target);
            PlaybackSnapshot.checkpoint(currentSong(),position);
            sendState();
        }catch(RuntimeException failure){seekFailed(mp);}
    }
    private void onSeekCompleted(MediaPlayer player){
        if(player!=mp||!prepared||!seekFence.pending())return;
        ticker.removeCallbacks(seekWarning);
        int next=seekFence.complete();
        try{
            if(next>=0){position=next;issueSeek(player,next);} // Do not publish intermediate seek A over last request B.
            else{
                int actual=player.getCurrentPosition();if(actual>=0)position=actual;
                if(restartAfterSeek&&isPlaying&&hasFocus&&!player.isPlaying())player.start();
                restartAfterSeek=false;
                if(isPlaying)startTicker();
            }
            PlaybackSnapshot.checkpoint(currentSong(),position);
            sendState();updateNotification();
        }catch(RuntimeException failure){seekFailed(player);}
    }

    public void cyclePlayMode() {
        if ("list".equals(playMode)) playMode = "single";
        else if ("single".equals(playMode)) playMode = "random";
        else if ("random".equals(playMode)) playMode = "order";
        else playMode = "list";
        Prefs.put("playMode", playMode);
        sendState();
    }

    public String playModeLabel() {
        if ("single".equals(playMode)) return "单曲循环";
        if ("random".equals(playMode)) return "随机播放";
        if ("order".equals(playMode)) return "顺序播放";
        return "列表循环";
    }

    public void switchQuality(String q) {
        if (currentSong() == null) return;
        if ("download".equals(currentSong().source)) { App.toast("已下载歌曲使用文件原音质"); return; }
        qualityOverride = q;
        pendingSeek = Math.max(0, position);
        startCurrent();
    }

    // ------------------------------------------------------------------ 解析 & 播放

    private static String[] qualityChain(String pref) {
        if ("flac24bit".equals(pref)) return new String[]{"flac24bit", "flac", "320k", "128k"};
        if ("flac".equals(pref)) return new String[]{"flac", "320k", "128k"};
        if ("128k".equals(pref)) return new String[]{"128k"};
        return new String[]{"320k", "128k"};
    }

    private static boolean isFatalSourceError(String msg) {
        if (msg == null) return false;
        return msg.contains("未找到支持") || msg.contains("未配置") || msg.contains("没有可用")
                || msg.contains("未启用") || msg.contains("not supported") || msg.contains("权限");
    }

    private void startCurrent() {
        final Song s = currentSong();
        if (s == null || !ensureStartedForPlayback()) return;
        stoppedByRequest = false;
        playbackFailed = false;
        resumeOnFocus = false;
        pausedByFocusLoss = false;
        PlaybackSnapshot.save(queue, currentIndex);
        checkpointMs=pendingSeek;
        PlaybackSnapshot.checkpoint(s,pendingSeek);
        loadArtwork(s);
        final int token = ++playToken;
        ticker.removeCallbacks(tickRun);
        releasePlayer();
        isPreparing = true;
        isPlaying = false;
        position = Math.max(0, pendingSeek);
        duration = 0;
        currentQuality = "";
        resolvedUrl = "";
        refreshNotificationLyrics();
        // Keep the current audio focus across track resolution and buffering.
        sendState();
        updateNotification();

        final String pref = qualityOverride != null ? qualityOverride : Prefs.quality();
        final String[] qs = qualityChain(pref);

        App.bg(() -> {
            String okUrl = null;
            String okQ = null;
            String lastErr = null;
            if ("download".equals(s.source)) {
                try {
                    String local=DownloadedMusic.resolve(this,s);
                    App.ui(() -> startUrl(local,"download",token));
                } catch (Exception e) {
                    App.ui(() -> { if (token==playToken) handleResolveError("下载文件不存在或无权限",token); });
                }
                return;
            }
            if ("local".equals(s.source)) {
                String rp = s.get("relativePath");
                if (!rp.isEmpty()) {
                    try {
                        okUrl = Api.resolveLocalUrl(rp);
                        okQ = "local";
                    } catch (Exception e) {
                        lastErr = App.errMsg(e);
                    }
                }
            }
            if (okUrl == null) {
                for (String q : qs) {
                    if (token != playToken) return;
                    try {
                        okUrl = Api.resolveUrl(s.raw, q);
                        okQ = q;
                        break;
                    } catch (Exception e) {
                        lastErr = App.errMsg(e);
                        if (isFatalSourceError(lastErr)) break;
                    }
                }
            }
            final String url = okUrl;
            final String q = okQ;
            final String err = lastErr;
            App.ui(() -> {
                if (token != playToken) return;
                if (url == null) {
                    handleResolveError(err, token);
                } else {
                    startUrl(url, q, token);
                }
            });
        });
    }

    private void handleResolveError(String err, final int token) {
        releasePlayer();
        playbackFailed = true;
        isPreparing = false;
        isPlaying = false;
        errorStreak++;
        if (errorStreak >= 2 || queue.size() <= 1 || isFatalSourceError(err)) abandonFocus();
        String msg = err == null || err.isEmpty() ? "播放地址解析失败" : err;
        App.toast("播放失败：" + msg);
        sendState();
        updateNotification();
        scheduleIdleForeground();
        if (!isFatalSourceError(msg) && errorStreak < 2 && queue.size() > 1) {
            ticker.postDelayed(() -> {
                if (token == playToken && !isPlaying && !isPreparing && currentSong() != null) {
                    playOffset(1);
                }
            }, 1200);
        }
    }

    private void startUrl(String url, String q, final int token) {
        if (token != playToken) return;
        try {
            releasePlayer();
            MediaPlayer p = new MediaPlayer();
            mp = p;
            // MediaPlayer holds a partial wake lock only during active playback;
            // no perpetual keep-awake, battery exemption, or hidden OEM API.
            p.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
            p.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            p.setOnPreparedListener(this);
            p.setOnCompletionListener(this);
            p.setOnSeekCompleteListener(this::onSeekCompleted);
            p.setOnErrorListener(this);
            if ("download".equals(q) && url.startsWith("content:"))
                p.setDataSource(this,android.net.Uri.parse(url));
            else p.setDataSource(url);
            resolvedUrl = url;
            currentQuality = q;
            p.prepareAsync();
        } catch (Throwable t) {
            handleResolveError(App.errMsg(t), token);
        }
    }

    @Override
    public void onPrepared(MediaPlayer player) {
        if (player != mp) return;
        prepared = true;
        isPreparing = false;
        errorStreak = 0;
        try {
            duration = Math.max(0, player.getDuration());
            if (pendingSeek > 0) {
                position=Math.min(pendingSeek,duration>0?duration:pendingSeek);
                requestEngineSeek(player,position);
            } else {
                position = 0;
            }
            pendingSeek = 0;
            if (requestFocus()) {
                player.start();
                applyBridgeSpeed(player);
                playbackFailed = false;
                isPlaying = true;
                startTicker();
            } else {
                isPlaying = false;
                if (!resumeOnFocus) scheduleIdleForeground();
            }
        } catch(Throwable t){
            seekFence.reset();ticker.removeCallbacks(seekWarning);restartAfterSeek=false;
            playbackFailed=true;isPlaying=false;
            App.toast("播放失败："+App.errMsg(t));
        }
        sendState();
        updateNotification();
        Song cur = currentSong();
        if (isPlaying && cur != null && !"download".equals(cur.source)) ListStore.recordPlay(cur);
        if (!isPlaying && !resumeOnFocus) {
            abandonFocus();
            scheduleIdleForeground();
        }
    }

    @Override
    public void onCompletion(MediaPlayer player) {
        if(player!=mp)return;
        // A prior playback position may reach the end while a user's backward seek is still in flight.
        if(seekFence.pending()&&isPlaying&&hasFocus&&duration>0&&seekFence.desired()<duration-250){
            restartAfterSeek=true;ticker.removeCallbacks(tickRun);sendState();return;
        }
        seekFence.reset();ticker.removeCallbacks(seekWarning);restartAfterSeek=false;
        prepared = false;
        isPlaying = false;
        ticker.removeCallbacks(tickRun);
        if (!hasFocus) {
            position = Math.max(0, duration);
            PlaybackSnapshot.checkpoint(currentSong(), position);
            sendState();
            updateNotification();
            scheduleIdleForeground();
            return;
        }
        if (queue.isEmpty()) {
            abandonFocus();
            sendState();
            updateNotification();
            scheduleIdleForeground();
            return;
        }
        if ("single".equals(playMode)) {
            try {
                prepared=true;requestEngineSeek(player,0);
                player.start();
                isPlaying = true;
                position = 0;
                startTicker();
                sendState();
                updateNotification();
                return;
            } catch (Throwable ignored) {
            }
            startCurrent();
            return;
        }
        if ("order".equals(playMode)) {
            if (currentIndex + 1 < queue.size()) {
                playAt(currentIndex + 1);
            } else {
                position = duration;
                PlaybackSnapshot.checkpoint(currentSong(), position);
                abandonFocus();
                sendState();
                updateNotification();
                scheduleIdleForeground();
            }
            return;
        }
        if ("random".equals(playMode) && queue.size() > 1) {
            int n = currentIndex;
            for (int i = 0; i < 8 && n == currentIndex; i++) n = random.nextInt(queue.size());
            if (n == currentIndex) n = (currentIndex + 1) % queue.size();
            playAt(n);
            return;
        }
        playOffset(1);
    }

    @Override
    public boolean onError(MediaPlayer player, int what, int extra) {
        if (player != mp) return true;
        final int token = playToken;
        playbackFailed = true;
        releasePlayer();
        isPreparing = false;
        isPlaying = false;
        errorStreak++;
        if (errorStreak >= 2 || queue.size() <= 1) abandonFocus();
        App.toast("播放出错" + (queue.size() > 1 ? "，自动尝试下一首…" : ""));
        sendState();
        updateNotification();
        scheduleIdleForeground();
        if (errorStreak < 2 && queue.size() > 1) {
            ticker.postDelayed(() -> {
                if (token == playToken && !isPlaying && !isPreparing && currentSong() != null) {
                    playOffset(1);
                }
            }, 900);
        }
        return true;
    }

    private void releasePlayer() {
        seekFence.reset();ticker.removeCallbacks(seekWarning);restartAfterSeek=false;
        prepared = false;
        if (mp != null) {
            try {
                mp.reset();
            } catch (Throwable ignored) {
            }
            try {
                mp.release();
            } catch (Throwable ignored) {
            }
            mp = null;
        }
    }

    private void startTicker() {
        ticker.removeCallbacks(releaseIdleForeground);
        ticker.removeCallbacks(tickRun);
        ticker.postDelayed(tickRun, 350);
    }

    // ------------------------------------------------------------------ 音频焦点

    private boolean requestFocus() {
        if (hasFocus) return true;
        if (audioManager == null || !startedForeground) return false;
        if (focusRegistered) {
            resumeOnFocus = true;
            return false;
        }
        try {
            if (focusRequest == null) {
                AudioAttributes attrs = new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build();
                focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(attrs)
                        .setOnAudioFocusChangeListener(this, focusHandler)
                        .setAcceptsDelayedFocusGain(true)
                        .setWillPauseWhenDucked(!CarUi.isEnabled(this))
                        .build();
            }
            int result = audioManager.requestAudioFocus(focusRequest);
            hasFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            focusRegistered = hasFocus || result == AudioManager.AUDIOFOCUS_REQUEST_DELAYED;
            if (result == AudioManager.AUDIOFOCUS_REQUEST_DELAYED) resumeOnFocus = true;
        } catch (Throwable ignored) {
            hasFocus = false;
            focusRegistered = false;
        }
        return hasFocus;
    }

    private void abandonFocus() {
        hasFocus = false;
        focusRegistered = false;
        if (audioManager == null || focusRequest == null) return;
        try {
            audioManager.abandonAudioFocusRequest(focusRequest);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onAudioFocusChange(int focusChange) {
        if (instance != this || !focusRegistered) return;
        Log.d("TTMusicPlayer", "Audio focus change=" + focusChange + "; playing=" + isPlaying);
        if (focusChange == AudioManager.AUDIOFOCUS_LOSS) {
            boolean wasActive = isPlaying || isPreparing || resumeOnFocus;
            pausedByFocusLoss = CarUi.isEnabled(this) && (pausedByFocusLoss || wasActive);
            resumeOnFocus = false;
            abandonFocus();
            ticker.removeCallbacksAndMessages(null);
            if (isPreparing) cancelPreparation();
            else if (isPlaying) pauseInternal();
            // 车机切换到其他音乐应用后会刷新音源列表，稍后重新注册保证本应用不被移除
            if (CarUi.isEnabled(this)) {
                VoiceStateReporter.reset();
                VoiceRegistrar.forceRegisterDelayed(this, 800L);
                VoiceRegistrar.forceRegisterDelayed(this, 3000L);
            }
            sendState();
            updateNotification();
            scheduleIdleForeground();
        } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            hasFocus = false;
            pausedByFocusLoss = false;
            resumeOnFocus = resumeOnFocus || isPlaying || isPreparing;
            ticker.removeCallbacksAndMessages(null);
            if (isPreparing) cancelPreparation();
            else if (isPlaying) pauseInternal();
            scheduleIdleForeground();
        } else if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
            hasFocus = true;
            if (resumeOnFocus) {
                resumeOnFocus = false;
                pausedByFocusLoss = false;
                if (currentSong() != null) playFromController();
            }
        }
    }

    /** 立即向小迪刷新当前播放状态。 */
    public void reportVoiceStateNow() {
        try {
            updateMediaSessionState();
        } catch (Throwable ignored) {
        }
    }

    /** 从车机或其他应用切回本应用时，如之前是被其他音乐应用抢占焦点而暂停，则自动恢复播放。 */
    public void resumeIfPausedByFocusLoss() {
        if (!CarUi.isEnabled(this) || !pausedByFocusLoss) return;
        // In a multi-window cockpit, a resize is not an explicit request to take audio back.
        if (CarUi.isEnabled(this) && !"on".equals(Prefs.get("resumeAfterSwitch","off"))) return;
        if (isPlaying || isPreparing) {
            pausedByFocusLoss = false;
            return;
        }
        if (currentSong() == null) return;
        pausedByFocusLoss = false;
        playFromController();
    }

    // ------------------------------------------------------------------ 通知 & 状态广播

    private void scheduleIdleForeground() {
        ticker.removeCallbacks(releaseIdleForeground);
        if (startedForeground && !CarUi.isEnabled(this) && !isPlaying && !isPreparing) {
            ticker.postDelayed(releaseIdleForeground, resumeOnFocus ? 120000L : 30000L);
        }
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // A swipe of the task is not a stop command during playback.
        // Do not restart a service if the OS explicitly terminates it.
        if (!CarUi.isEnabled(this) && !isPlaying && !isPreparing) {
            stopByRequest();
        }
        super.onTaskRemoved(rootIntent);
    }

    private void cancelPlaybackNotification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(NOTIF_ID);
        notificationPublished = false;
    }

    private PendingIntent transportIntent(int request, String action, boolean startsPlayback) {
        Intent intent = new Intent(this, PlayerService.class).setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        return startsPlayback ? PendingIntent.getForegroundService(this, request, intent, flags)
                : PendingIntent.getService(this, request, intent, flags);
    }

    private boolean lyricsOptedIn() {
        return "on".equals(Prefs.get("notificationLyrics", "off"));
    }

    private void clearNotificationLyrics() {
        notificationLyricGeneration++;
        notificationLyricSong = null;
        notificationLyricDocument = null;
        notificationLyricLines = Collections.emptyList();
        notificationLyric = "";
    }

    /**
     * Called after an existing user-triggered player lyric load succeeds.
     * No additional remote lyric request is triggered by the media service.
     */
    public void setNotificationLyrics(Song song, List<LrcParser.Line> lines) {
        if (instance != this || stoppedByRequest || song == null || song != currentSong() || !lyricsOptedIn()) return;
        notificationLyricGeneration++;
        notificationLyricSong = song;
        notificationLyricDocument = null;
        notificationLyricLines = lines == null ? Collections.emptyList() : new ArrayList<>(lines);
        updateCurrentNotificationLyric();
        updateNotification();
    }

    /** Use genuine line end times to clear the notification in known instrumental gaps. */
    public void setNotificationLyricDocument(Song song,TimedLyrics.Document document) {
        if(instance!=this||stoppedByRequest||song==null||song!=currentSong()||!lyricsOptedIn())return;
        notificationLyricGeneration++;
        notificationLyricSong=song;
        notificationLyricDocument=document;
        notificationLyricLines=Collections.emptyList();
        updateCurrentNotificationLyric();
        updateNotification();
    }

    public void refreshNotificationLyrics() {
        clearNotificationLyrics();
        final Song song = currentSong();
        // DownloadedMusic is the existing selected local track reader.
        // Streaming lyrics are only supplied by the already-authorized
        // PlayerActivity callback; never query a server automatically here.
        if (lyricsOptedIn() && song != null && "download".equals(song.source)
                && (isPlaying || isPreparing || prepared)) {
            final int generation = notificationLyricGeneration;
            final long revision=GrantedAudio.revision(song);
            App.bg(() -> {
                TimedLyrics.Document parsed=null;
                try { parsed=LyricsRepository.fromDocuments(DownloadedMusic.lyricDocuments(this,song)); }
                catch(Exception ignored){}
                final TimedLyrics.Document result=parsed;
                App.ui(() -> {
                    if (instance != this || generation != notificationLyricGeneration
                            || song != currentSong() || revision!=GrantedAudio.revision(song) || !lyricsOptedIn()) return;
                    setNotificationLyricDocument(song,result);
                });
            });
        }
        updateNotification();
    }

    private void updateCurrentNotificationLyric() {
        String line = "";
        if (lyricsOptedIn() && isPlaying && notificationLyricSong == currentSong()) {
            if(notificationLyricDocument!=null){
                int active=notificationLyricDocument.activeLineIndex(position);
                if(active>=0)line=Ui.trim(notificationLyricDocument.lines.get(active).text,160);
            }else{
                int lo=0,hi=notificationLyricLines.size()-1,found=-1;
                while(lo<=hi){int mid=lo+(hi-lo)/2;
                    if(notificationLyricLines.get(mid).timeMs<=position){found=mid;lo=mid+1;}else hi=mid-1;
                }
                if(found>=0)line=Ui.trim(notificationLyricLines.get(found).text,160);
            }
        }
        if (!line.equals(notificationLyric)) {
            notificationLyric = line;
            updateNotification();
        }
    }

    private Notification buildNotification() {
        Song s = currentSong();
        Intent open=new Intent().setClassName(getPackageName(),"com.olbyine.music.MainActivity").setAction("com.olbyine.music.OPEN_PLAYER");
        open.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Bundle splitOpts = WindowMode.splitOptionsBundle(this);
        PendingIntent pi = splitOpts != null
                ? PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE, splitOpts)
                : PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String title = s != null ? s.name : "Yin-Music";
        String text;
        if (s == null) text = "准备就绪";
        else if (isPreparing) text = "正在解析播放地址…";
        else if (playbackFailed) text = "播放未完成，点击重试";
        else text = s.singer.isEmpty() ? (isPlaying ? "正在播放" : "已暂停") : s.singer;

        Notification.Builder b = new Notification.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.yin_music_symbol)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(pi)
                .setDeleteIntent(transportIntent(5, ACTION_STOP, false))
                .setOngoing(isPlaying || isPreparing || resumeOnFocus)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC);
        if (Build.VERSION.SDK_INT >= 31) {
            b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        if (s != null && lyricsOptedIn() && !notificationLyric.isEmpty()
                && notificationLyricSong == s && isPlaying) {
            // Actual title/artist/album in MediaMetadata never become lyrics.
            // Android 13+ or an OEM SystemUI can choose to ignore this text.
            b.setContentText(notificationLyric);
            if (!s.singer.isEmpty()) b.setSubText(Ui.trim(s.singer, 80));
        } else if (s != null && !s.albumName.isEmpty()) b.setSubText(Ui.trim(s.albumName, 80));
        if (s != null) {
            if (artwork != null && artSong == s && (!s.img.isEmpty()||GrantedAudio.isSong(s))) {
                b.setLargeIcon(artwork);
            } else {
                b.setLargeIcon(android.graphics.drawable.Icon.createWithResource(this, R.drawable.yin_music_symbol));
            }
            PendingIntent prev = transportIntent(3, ACTION_PREV, true);
            b.addAction(new Notification.Action.Builder(android.R.drawable.ic_media_previous,"上一首",prev).build());
            boolean active = isPlaying || isPreparing || resumeOnFocus;
            PendingIntent tog = transportIntent(active ? 4 : 1, active ? ACTION_PAUSE : ACTION_RESUME, !active);
            b.addAction(new Notification.Action.Builder(active ?
                    android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                    active ? "暂停" : "播放", tog).build());
            PendingIntent nxt = transportIntent(2, ACTION_NEXT, true);
            b.addAction(new Notification.Action.Builder(android.R.drawable.ic_media_next, "下一首", nxt).build());
        }
        try {
            if (mediaSession != null) {
                b.setStyle(new Notification.MediaStyle()
                        .setMediaSession(mediaSession.getSessionToken())
                        .setShowActionsInCompactView(s==null ? new int[0] : new int[]{0,1,2}));
            }
        } catch (Throwable ignored) {
        }
        return b.build();
    }

    private boolean startForegroundCompat() {
        try {
            Notification n = buildNotification();
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIF_ID, n);
            }
            startedForeground = true;
            notificationPublished = true;
            return true;
        } catch (RuntimeException e) {
            Log.w("TTMusicPlayer", "Foreground media playback not permitted", e);
            return false;
        }
    }

    private void updateNotification() {
        if (!notificationPublished || stoppedByRequest) return;
        scheduleIdleForeground();
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NOTIF_ID, buildNotification());
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ MediaSession / 小迪语音

    @SuppressWarnings("deprecation")
    private void initMediaSession() {
        try {
            if (mediaSession != null) return;
            mediaSession = new MediaSession(this, "YinMusicPlayer");
            mediaSession.setPlaybackToLocal(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            mediaSession.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                    | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
            mediaSession.setCallback(new MediaSession.Callback() {
                @Override
                public boolean onMediaButtonEvent(Intent intent) {
                    if (handleMediaKey(mediaKeyEvent(intent), "session")) return true;
                    return super.onMediaButtonEvent(intent);
                }

                @Override
                public void onPlay() {
                    Log.d("TTMusicPlayer", "Transport play source=session");
                    playFromSessionController();
                }

                @Override
                public void onPlayFromMediaId(String mediaId, Bundle extras) {
                    if (BROWSE_PLAY.equals(mediaId)) {
                        playFromSessionController();
                        return;
                    }
                    if (!allowsController(CarControllerPolicy.Operation.CAR_LIBRARY)) return;
                    if (BROWSE_IDS[1].equals(mediaId)) VoiceSearch.playRandomFallback(PlayerService.this);
                    else if (BROWSE_IDS[2].equals(mediaId)) VoiceSearch.playFavorite(PlayerService.this);
                    else if (BROWSE_IDS[3].equals(mediaId)) VoiceSearch.playLately(PlayerService.this);
                    else if (BROWSE_IDS[4].equals(mediaId)) DownloadedMusic.play(PlayerService.this);
                    else for (int i=0;i<queue.size();i++) {
                        if (queue.get(i).key().equals(mediaId)) { playAt(i); break; }
                    }
                }

                @Override public void onSkipToQueueItem(long id) {
                    if (!allowsController(CarControllerPolicy.Operation.CAR_LIBRARY)) return;
                    long index=id-queueBase;
                    if (index>=0 && index<queue.size()) playAt((int)index);
                }

                @Override
                public void onPause() {
                    Log.d("TTMusicPlayer", "Transport pause source=session");
                    pauseByRequest();
                }

                @Override
                public void onSkipToNext() {
                    nextUser();
                }

                @Override
                public void onSkipToPrevious() {
                    prev();
                }

                @Override
                public void onSeekTo(long pos) {
                    seekTo((int) Math.min(Integer.MAX_VALUE, Math.max(0L,pos)));
                }

                @Override
                public void onStop() {
                    stopByRequest();
                }

                @Override
                public void onPlayFromSearch(String query, android.os.Bundle extras) {
                    boolean allowed=allowsController(CarControllerPolicy.Operation.SEARCH);
                    if (CarUi.isEnabled(PlayerService.this)) Log.i("YinVehicleMedia", "MediaSession search accepted="+allowed);
                    if (!allowed) return;
                    String q = query == null ? "" : query;
                    String artist = extras == null ? "" : extras.getString("android.intent.extra.artist", "");
                    String title = extras == null ? "" : extras.getString("android.intent.extra.title", "");
                    String keywords = extraKeywords(extras);
                    // Structured Android media extras take precedence over a spoken sentence.
                    String album = extras == null ? "" : extras.getString("android.intent.extra.album", "");
                    String word = !title.trim().isEmpty() ? title : !keywords.trim().isEmpty() ? keywords :
                            !album.trim().isEmpty() ? album : artist.trim().isEmpty() ? q : "";
                    if (word.trim().isEmpty() && artist.trim().isEmpty() && currentSong() != null) {
                        playFromController();
                        return;
                    }
                    VoiceSearch.handleSearch(PlayerService.this, word, artist, "");
                }
            });
            ComponentName receiver = new ComponentName(this, VoiceReceiver.class);
            if (Build.VERSION.SDK_INT >= 31) {
                mediaSession.setMediaButtonBroadcastReceiver(receiver);
            } else {
                Intent mediaButtonIntent = new Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(receiver);
                // Android fills in Intent.EXTRA_KEY_EVENT when dispatching this pending intent.
                mediaSession.setMediaButtonReceiver(PendingIntent.getBroadcast(this, 10,
                        mediaButtonIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE));
            }
            Intent sessionOpen = new Intent().setClassName(getPackageName(),"com.olbyine.music.MainActivity").setAction("com.olbyine.music.OPEN_PLAYER").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            Bundle sessionSplit = WindowMode.splitOptionsBundle(this);
            PendingIntent sessionPi = sessionSplit != null
                    ? PendingIntent.getActivity(this, 11, sessionOpen,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE, sessionSplit)
                    : PendingIntent.getActivity(this, 11, sessionOpen,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            mediaSession.setSessionActivity(sessionPi);
            setSessionToken(mediaSession.getSessionToken());
            mediaSession.setActive(CarUi.isEnabled(this) || currentSong() != null);
        } catch (Throwable e) {
            Log.w("TTMusicPlayer", "Unable to establish Android media session", e);
        }
    }

    private static String extraKeywords(android.os.Bundle extras) {
        if (extras == null) return "";
        String v = extras.getString("EXTRA_KEYWORDS_SEARCH", "");
        if (v == null) v = "";
        if (v.trim().isEmpty()) {
            String q = extras.getString("query", "");
            v = q == null ? "" : q;
        }
        return v.trim();
    }

    private void updateMediaSessionState() {
        if (mediaSession == null) return;
        Song s = currentSong();
        final boolean car = CarUi.isEnabled(this);
        if (s == null || stoppedByRequest) {
            try {
                mediaSession.setMetadata(null);
                mediaSession.setQueue(null);
                mediaSession.setQueueTitle(null);
                publishedSong = null;
                publishedDuration = -1;
                mediaSession.setPlaybackState(new PlaybackState.Builder()
                        .setActions(car ? PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID
                                | PlaybackState.ACTION_PLAY_FROM_SEARCH : 0)
                        .setState(stoppedByRequest ? PlaybackState.STATE_STOPPED : PlaybackState.STATE_NONE,
                                0, 0f, SystemClock.elapsedRealtime())
                        .build());
                // An existing idle bound service can enter car mode without creating a second session.
                mediaSession.setActive(car && !stoppedByRequest);
            } catch (Throwable ignored) {}
            return;
        }
        try {
            if (!mediaSession.isActive()) mediaSession.setActive(true);
            publishQueue();
            int state = isPlaying ? PlaybackState.STATE_PLAYING
                    : isPreparing || resumeOnFocus ? PlaybackState.STATE_BUFFERING
                    : playbackFailed ? PlaybackState.STATE_ERROR : PlaybackState.STATE_PAUSED;
            long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                    | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT
                    | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_STOP
                    | PlaybackState.ACTION_PLAY_FROM_MEDIA_ID | PlaybackState.ACTION_PLAY_FROM_SEARCH;
            if (prepared && duration > 0) actions |= PlaybackState.ACTION_SEEK_TO;
            if (car) actions |= PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM;
            PlaybackState.Builder stateBuilder = new PlaybackState.Builder()
                    .setActions(actions)
                    .setState(state,Math.max(0,position),isPlaying&&!seekFence.pending()?olbyineSpeed:0f,SystemClock.elapsedRealtime());
            if (car) stateBuilder.setActiveQueueItemId(queueBase + currentIndex);
            if (state == PlaybackState.STATE_ERROR) stateBuilder.setErrorMessage("播放未完成");
            mediaSession.setPlaybackState(stateBuilder.build());
            if (CarUi.isBydVehicle(this)) VoiceStateReporter.report(this, isPlaying, s);
            if (publishedSong==s && publishedDuration==duration) return;
            MediaMetadata.Builder mb = new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, car ? s.key() : BROWSE_PLAY)
                    .putString(MediaMetadata.METADATA_KEY_TITLE, s.name)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, s.singer)
                    .putString(MediaMetadata.METADATA_KEY_ALBUM, s.albumName)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, duration > 0 ? duration : s.durationSec() * 1000L);
            if (artwork!=null) {
                mb.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART,artwork);
                mb.putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON,artwork);
            }
            mb.putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, s.name)
                    .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, s.singer)
                    .putString(MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION, s.albumName);
            mediaSession.setMetadata(mb.build());
            publishedSong=s;
            publishedDuration=duration;
        } catch (Throwable ignored) {
        }
    }

    private void sendState() {
        updateMediaSessionState();
        updateCurrentNotificationLyric();
        try {
            Intent i = new Intent(ACTION_STATE).setPackage(getPackageName());
            sendBroadcast(i);
        } catch (Throwable ignored) {
        }
    }
}

package com.ttmusic.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class PlayerActivity extends Activity {
    private Turntable cover;
    private TextView nameView;
    private TextView singerView;
    private LinearLayout times;
    private TextView btnPlay;
    private TextView btnMode,btnPrev,btnNext;
    private TextView btnFav;
    private TextView btnDownload;
    private TextView btnQuality;
    private TextView queueBtn;
    private TextView curTime;
    private TextView durTime;
    private SeekBar seekBar;
    private LyricsView lyricsView;
    private FrameLayout stage;
    private LinearLayout body;
    private View deckContainer;
    private LinearLayout wideLeft;
    private LinearLayout.LayoutParams normalStage, normalDeck;
    private FrameLayout lyricPane;
    private LinearLayout portraitLyricHeader,playerTrack,playerDeck;
    private FrameLayout miniCoverSlot;
    private boolean miniLyric;
    private boolean split;
    private boolean wideLyrics;
    private LinearLayout canvasRoot;
    private TextView lyricsToggle;
    private boolean showLyrics;
    private boolean parkedLyricsConfirmed;
    private android.app.AlertDialog parkedLyricsDialog;
    private boolean compact;
    private boolean car;
    private boolean night;
    private int ink;
    private int secondary;
    private int accent;
    private int touchSize;
    private TextView followButton;
    private TextView playerHeading;
    private final ArrayList<TextView> adaptiveActions=new ArrayList<>();
    private int previousSeekInk,previousBars=-1;
    private final Runnable sceneInkTick=new Runnable(){
        @Override public void run(){
            if(!visible||canvasRoot==null||!SystemSkin.glass())return;
            refreshSceneInk();
            // Covers can continue changing while playback is paused; do not extrapolate media time.
            canvasRoot.postDelayed(this,250L);
        }
    };
    private boolean renderedPlaying;

    private boolean userSeeking = false;
    private boolean favBusy = false;
    private String lastSongKey = "";
    private String lastCoverUrl;
    private String lastCoverKey;
    private int artGeneration;
    private int lyricGen = 0;

    private static final String[] QUALITY_CODES = {"128k", "320k", "flac", "flac24bit"};
    private static final String[] QUALITY_LABELS = {"标准 128k", "高品质 320k", "无损 FLAC", "Hi-Res 24bit"};

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refresh();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState==null && Aura.motion()) overridePendingTransition(R.anim.player_in,R.anim.library_out);
        if (WindowMode.tryRelaunchInSplit(this)) return;
        Ui.palette(this);
        SystemSkin.glassWindow(this); // common edge-to-edge content geometry, both materials

        if (PlayerService.instance == null) {
            App.toast("播放服务未运行");
            finish();
            return;
        }

        android.content.res.Configuration config = getResources().getConfiguration();
        car = CarUi.isEnabled(this);
        // No OEM speed / parked signal is available. Never restore a vehicle
        // reading session across process recreation or rotation.
        showLyrics = !car && savedInstanceState != null && savedInstanceState.getBoolean("lyrics");
        night = Ui.dark;
        ink=Ui.TEXT;secondary=Ui.MUTED;accent=Ui.PRIMARY;
        touchSize = Ui.dp(this,Ui.target(this));
        compact = config.screenHeightDp < 540 || config.screenWidthDp < 600;
        split = car ? config.screenWidthDp >= 720 && config.screenWidthDp > config.screenHeightDp
                : config.screenWidthDp >= 570 && (compact || config.screenWidthDp > config.screenHeightDp);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        canvasRoot = root;
        if(!car)allowVisualOverflow(root);
        setArtworkWash(null);
        int side=car?Ui.dp(this,config.screenWidthDp<360?12:24):Ui.dp(this,16);
        SystemSkin.glassInsets(this,root,side,Ui.dp(this,4),side,Ui.dp(this,8),false);

        // 顶栏
        LinearLayout top = Ui.actionBar(this);
        if(!car) {
            // Cover overflow may extend above its stage, but the action bar remains
            // visually and interactively above it without adding a native shadow.
            top.setOutlineProvider(null);top.setTranslationZ(Ui.dp(this,1));
        }
        TextView back = Ui.navBack(this,"返回资料库",ink,playerBackdrop());
        adaptive(back);
        back.setGravity(Gravity.CENTER);
        back.setLayoutParams(new LinearLayout.LayoutParams(touchSize, touchSize));
        back.setFocusable(true);
        back.setOnClickListener(v -> finish());
        top.addView(back);
        TextView title = Ui.typed(this,car && config.screenWidthDp >= 490 ? "Yin-Music  ·  正在播放" : "正在播放",
                ink,OlbyTypography.Role.TITLE_SMALL,24);
        playerHeading=title;
        meter=new Aura.Meter(this,Ui.PRIMARY);
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout heading=Ui.row(this);
        heading.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams meterLp=Ui.lp(Ui.dp(this,config.screenWidthDp>670?110:24),Ui.dp(this,car?26:20));
        meterLp.rightMargin=Ui.dp(this,9);
        heading.addView(meter,meterLp);
        heading.addView(title,Ui.lp(-2,-2));
        if (config.screenWidthDp>670) {
            echo=new Aura.Meter(this,Ui.PRIMARY);
            echo.setScaleX(-1);
            heading.addView(echo,Ui.lp(Ui.dp(this,110),Ui.dp(this,car?26:20)));
            title.setPadding(0,0,Ui.dp(this,9),0);
        }
        top.addView(heading,Ui.lp(0,-2,1));
        btnDownload = Ui.smallBtn(this, "下载", Ui.BLUE);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.rightMargin = Ui.dp(this, 6);
        btnDownload.setOnClickListener(v -> {
            PlayerService svc = PlayerService.instance;
            Song s = svc == null ? null : svc.currentSong();
            if (s == null) {
                App.toast("当前没有正在播放的歌曲");
                return;
            }
            String q = svc.currentQuality == null || svc.currentQuality.isEmpty() ? Prefs.quality() : svc.currentQuality;
            Downloader.showDialog(this, s, q);
        });
        top.addView(btnDownload, dlp);
        btnQuality = Ui.smallBtn(this, "音质", Ui.PRIMARY);
        btnQuality.setSingleLine(true);
        btnQuality.setOnClickListener(v -> showQualityDialog());
        top.addView(btnQuality);
        {
            btnDownload.setVisibility(View.GONE);
            btnQuality.setVisibility(View.GONE);
            TextView more = Ui.fixedActionIcon(this,"more","更多播放操作",0,ink,playerBackdrop(),car?32:24);
            adaptive(more);
            more.setFocusable(true);
            more.setOnClickListener(v -> showCarActions());
            top.addView(more, Ui.lp(touchSize, touchSize));
        }
        root.addView(top);

        body = split ? Ui.row(this) : Ui.col(this);
        if(!car)allowVisualOverflow(body);
        root.addView(body,Ui.matchWeight(1));
        stage = new FrameLayout(this);
        stage.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        LinearLayout.LayoutParams stageLp = split ? Ui.lp(0, -1, 1) : Ui.matchWeight(1);
        stageLp.topMargin = Ui.dp(this, 8);
        if (split) stageLp.rightMargin = Ui.dp(this, 22);
        body.addView(stage, stageLp);
        normalStage = stageLp;
        cover = new Turntable(this);
        allowVisualOverflow(stage);
        cover.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        stage.addView(cover, new FrameLayout.LayoutParams(1, 1, Gravity.CENTER));
        cover.setOnClickListener(v->lyricsToggle.performClick());
        cover.setContentDescription(car ? "驻车时查看歌词" : "查看歌词");
        cover.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        stage.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->resizeCoverToStage());
        lyricsView = new LyricsView(this);
        lyricsView.configure(car, night);
        int lyricPad = Ui.dp(this, split?14:8);
        lyricsView.setPadding(lyricPad,Ui.dp(this,12),lyricPad,Ui.dp(this,Ui.target(this)+10));
        lyricsView.onSeek=ms->{
            PlayerService svc=PlayerService.instance;
            if(!car && svc!=null && svc.currentSong()!=null && svc.duration>0)
                svc.seekTo(Math.min(ms,svc.duration));
        };
        lyricPane = new FrameLayout(this);
        LinearLayout lyricColumn=Ui.col(this);
        portraitLyricHeader=Ui.row(this);portraitLyricHeader.setGravity(Gravity.CENTER_VERTICAL);
        portraitLyricHeader.setVisibility(View.GONE);
        miniCoverSlot=new FrameLayout(this);allowVisualOverflow(miniCoverSlot);
        int miniSize=Ui.dp(this,config.screenWidthDp<=350?56:64);
        LinearLayout.LayoutParams miniLp=Ui.lp(miniSize,miniSize);miniLp.rightMargin=Ui.dp(this,10);
        portraitLyricHeader.addView(miniCoverSlot,miniLp);
        lyricColumn.addView(portraitLyricHeader,Ui.match());
        lyricColumn.addView(lyricsView,Ui.matchWeight(1));
        lyricPane.addView(lyricColumn,new FrameLayout.LayoutParams(-1,-1));
        stage.addView(lyricPane, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout deck=Ui.col(this);playerDeck=deck;
        deck.setGravity(Gravity.CENTER_VERTICAL);
        Ui.panel(deck,32,.08f,true);flatOptical(deck);allowVisualOverflow(deck);
        deck.setPadding(Ui.dp(this,16),Ui.dp(this,8),Ui.dp(this,16),Ui.dp(this,8));
        if ((car && config.screenHeightDp < 550) || config.screenHeightDp < 430) {
            android.widget.ScrollView deckScroll = new android.widget.ScrollView(this);
            deckScroll.setFillViewport(true);
            allowVisualOverflow(deckScroll);
            deckScroll.addView(deck, new android.widget.ScrollView.LayoutParams(-1, -2));
            deckContainer = deckScroll;
            normalDeck = split ? Ui.lp(0, -1, 1) : Ui.lp(-1,
                    Ui.dp(this, Math.max(112, Math.min(306, config.screenHeightDp - 158))));
        } else {
            deckContainer = deck;
            normalDeck = split ? Ui.lp(0, -1, 1) : Ui.match();
        }
        body.addView(deckContainer, normalDeck);
        if(split) {wideLeft=Ui.col(this);if(!car)allowVisualOverflow(wideLeft);}

        // 歌名歌手
        LinearLayout track = Ui.row(this);playerTrack=track;
        allowVisualOverflow(track);
        LinearLayout meta = Ui.col(this);
        track.addView(meta, Ui.lp(0, -2, 1));
        deck.addView(track, Ui.match());
        nameView=Ui.typed(this,"",ink,OlbyTypography.Role.HEADLINE_SMALL,28);
        nameView.setGravity(Gravity.START);
        nameView.setSingleLine(true);
        metadataOverflow(nameView);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin=0;
        meta.addView(nameView, nlp);

        singerView=Ui.typed(this,"",secondary,OlbyTypography.Role.BODY_LARGE,21);
        singerView.setGravity(Gravity.START);
        singerView.setSingleLine(true);
        metadataOverflow(singerView);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin=Ui.dp(this,8);
        meta.addView(singerView, slp);

        // 进度条
        seekBar = new SeekBar(this);
        seekBar.setMax(1000);
        int progressInk=ActionColors.on(playerBackdrop(),accent,3.0);
        int trackInk=ActionColors.on(playerBackdrop(),Ui.STROKE,3.0);
        seekBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(trackInk));
        seekBar.setSecondaryProgressTintList(android.content.res.ColorStateList.valueOf(progressInk));
        seekBar.setProgressTintList(android.content.res.ColorStateList.valueOf(progressInk));
        seekBar.setThumbTintList(android.content.res.ColorStateList.valueOf(progressInk));
        seekBar.setMinimumHeight(touchSize);
        seekBar.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                touchSize);
        seekLp.topMargin=Ui.dp(this,8);
        seekBar.setContentDescription("播放进度");
        deck.addView(seekBar, seekLp);
        LinearLayout timeRow = Ui.row(this);
        times=timeRow;
        curTime=Ui.typed(this,"00:00",secondary,OlbyTypography.Role.LABEL_MEDIUM,20);
        timeRow.addView(curTime, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        durTime=Ui.typed(this,"00:00",secondary,OlbyTypography.Role.LABEL_MEDIUM,20);
        durTime.setGravity(Gravity.END);
        timeRow.addView(durTime);
        deck.addView(timeRow);

        // 控制按钮
        LinearLayout controls = Ui.row(this);
        controls.setGravity(Gravity.CENTER);
        allowVisualOverflow(controls);
        LinearLayout.LayoutParams ctlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ctlp.topMargin = Ui.dp(this, 8);
        btnMode = Ui.fixedActionIcon(this,"repeat","列表循环",0,ink,playerBackdrop(),car?32:24);
        btnMode.setGravity(Gravity.CENTER);
        // The local player surface, not global day/night chrome, determines control ink.
        btnMode.setPadding(0, 0, 0, 0);
        btnMode.setMaxLines(2);
        btnMode.setOnClickListener(v -> {
            PlayerService svc = PlayerService.instance;
            if (svc != null) { svc.cyclePlayMode(); App.toast(svc.playModeLabel()); }
            refresh();
        });
        boolean expanded = car ? CarUi.expandedPlayerControls(config.screenWidthDp,split)
                : config.screenWidthDp >= (split ? 750 : 320);
        if(car)controls.setMinimumWidth(touchSize*(expanded?5:3));
        if(expanded){
            if(referenceGlassControls()||car){Ui.styleTransportGlassAction(btnMode,car?38:24);addMaterialAction(controls,btnMode);}
            else controls.addView(btnMode,Ui.lp(0,touchSize,1));
        }
        adaptive(btnMode);

        btnPrev=Ui.fixedActionIcon(this,"prev","上一首",0,ink,playerBackdrop(),car?32:28);
        btnPrev.setGravity(Gravity.CENTER);
        btnPrev.setLayoutParams(Ui.lp(0, touchSize, 1));
        btnPrev.setFocusable(true);
        btnPrev.setOnClickListener(v -> {
            PlayerService svc = PlayerService.instance;
            if (svc != null) svc.prev();
        });
        if(referenceGlassControls()||car){Ui.styleTransportGlassAction(btnPrev,car?38:24);addMaterialAction(controls,btnPrev);}
        else addSecondaryAction(controls,btnPrev);
        adaptive(btnPrev);

        btnPlay=Ui.fixedActionIcon(this,"play","播放",0,ink,playerBackdrop(),car?40:34);
        btnPlay.setGravity(Gravity.CENTER);
        int playSize=car?touchSize:Ui.dp(this,config.screenWidthDp<345?54:60);
        LinearLayout.LayoutParams pplp = Ui.lp(playSize, playSize);
        btnPlay.setFocusable(true);
        Ui.setIcon(btnPlay,"play","播放",ink,car?42:34);
        btnPlay.setLayoutParams(pplp);
        // Same profile as the auxiliary controls in the mobile glass layout, even after artwork rebinding.
        if(referenceGlassControls()||car)Ui.styleTransportGlassAction(btnPlay,car?38:40);
        else Ui.styleNeutralLensAction(btnPlay,40);
        adaptive(btnPlay);
        btnPlay.setOnClickListener(v -> {
            PlayerService svc = PlayerService.instance;
            if (svc != null) svc.togglePlayPause();
        });
        LinearLayout playSlot=Ui.row(this);
        playSlot.setGravity(Gravity.CENTER);
        allowVisualOverflow(playSlot);
        playSlot.addView(btnPlay);
        controls.addView(playSlot,Ui.lp(playSize,playSize));

        btnNext=Ui.fixedActionIcon(this,"next","下一首",0,ink,playerBackdrop(),car?32:28);
        btnNext.setGravity(Gravity.CENTER);
        btnNext.setLayoutParams(Ui.lp(0, touchSize, 1));
        btnNext.setFocusable(true);
        btnNext.setOnClickListener(v -> {
            PlayerService svc = PlayerService.instance;
            if (svc != null) svc.nextUser();
        });
        if(referenceGlassControls()||car){Ui.styleTransportGlassAction(btnNext,car?38:24);addMaterialAction(controls,btnNext);}
        else addSecondaryAction(controls,btnNext);
        adaptive(btnNext);

        queueBtn = Ui.fixedActionIcon(this,"queue","播放队列",0,ink,playerBackdrop(),car?32:24);
        queueBtn.setOnClickListener(v -> showQueue());
        if(expanded){
            if(referenceGlassControls()||car){Ui.styleTransportGlassAction(queueBtn,car?38:24);addMaterialAction(controls,queueBtn);}
            else addSecondaryAction(controls,queueBtn);
        }
        adaptive(queueBtn);
        if(car){
            // Actual control widths are fixed at 76dp. In a rare window
            // narrower than three targets, scroll instead of shrinking.
            android.widget.HorizontalScrollView transportScroll=new android.widget.HorizontalScrollView(this);
            transportScroll.setFillViewport(true);transportScroll.setHorizontalScrollBarEnabled(false);
            allowVisualOverflow(transportScroll);
            transportScroll.addView(controls,new android.widget.FrameLayout.LayoutParams(-2,-2));
            // Short deck may scroll vertically; keep its critical transport
            // visible before metadata/secondary actions.
            if(config.screenHeightDp<550)deck.addView(transportScroll,0,ctlp);
            else deck.addView(transportScroll,ctlp);
        }else deck.addView(controls,ctlp);

        btnFav = Ui.fixedActionIcon(this,"heart","收藏歌曲",0,ink,playerBackdrop(),car?32:24);
        Ui.styleFixedAction(btnFav,0,ink,playerBackdrop());
        adaptive(btnFav);
        btnFav.setOnClickListener(v -> toggleFavorite());
        if(!car||CarUi.playerContentDp(config.screenWidthDp,split)>=340)track.addView(btnFav, Ui.lp(touchSize,touchSize));
        lyricsToggle = Ui.fixedActionIcon(this,"lyrics","查看歌词",0,ink,playerBackdrop(),car?32:24);
        adaptive(lyricsToggle);
        if(!car||CarUi.playerContentDp(config.screenWidthDp,split)>=220)track.addView(lyricsToggle, Ui.lp(touchSize,touchSize));
        lyricsToggle.setOnClickListener(v -> toggleLyrics());
        lyricsView.parkedFollow(false);
        followButton=Ui.fixedActionIcon(this,"locate","回到当前",0,ink,playerBackdrop(),car?30:22);
        if(referenceGlassControls())Ui.styleSideGlassAction(followButton,24);
        adaptive(followButton);
        followButton.setVisibility(View.INVISIBLE);
        followButton.setOnClickListener(v -> lyricsView.recenter());
        FrameLayout.LayoutParams followLp = new FrameLayout.LayoutParams(touchSize,touchSize,Gravity.BOTTOM|Gravity.END);
        followLp.bottomMargin=Ui.dp(this,8);
        lyricPane.addView(followButton, followLp);
        lyricsView.onBrowse = show -> {
            followButton.animate().cancel();
            if (!Aura.motion() || !lyricPane.isShown()) {
                followButton.setAlpha(show?1:0);
                followButton.setVisibility(show?View.VISIBLE:View.INVISIBLE);
                return;
            }
            if (show) {
                if (!followButton.isShown()) followButton.setAlpha(0);
                followButton.setVisibility(View.VISIBLE);
            }
            followButton.animate().alpha(show?1:0).setInterpolator(Motion.EASE).setDuration(500)
                .withEndAction(()->{if(!show) followButton.setVisibility(View.INVISIBLE);}).start();
        };
        updateStage();
        if(!SystemSkin.glass())Ui.setClassicTransportSurface(playerBackdrop(),btnMode,btnPrev,btnPlay,btnNext,queueBtn);
        setContentView(root);
        if (savedInstanceState==null && getIntent().getBooleanExtra("queue",false))
            root.post(() -> { if (!isFinishing()) showQueue(); });

        SystemSkin.bars(this,SystemSkin.light());
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) {
                    userSeeking = true;
                    PlayerService svc = PlayerService.instance;
                    if (svc != null && svc.duration > 0) {
                        int position=(int)((long)svc.duration*progress/1000);
                        curTime.setText(Ui.time(position));
                        if(referenceGlassControls())durTime.setText(remaining(svc.duration,position));
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
                userSeeking = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                PlayerService svc = PlayerService.instance;
                if (svc != null && svc.duration > 0) {
                    svc.seekTo((int) ((long) svc.duration * sb.getProgress() / 1000));
                }
                userSeeking = false;
            }
        });
    }

    @Override public void finish() {
        super.finish();
        if (Aura.motion()) overridePendingTransition(R.anim.library_in,R.anim.player_out);
    }

    private void showCarActions() {
        new MusicDialog(this).setTitle("更多播放操作")
                .setItems(car?new String[]{"播放队列", "播放模式 · " + btnMode.getContentDescription(),
                        btnFav.getContentDescription().toString(), "音质", "下载", showLyrics?"返回封面":"停驻时查看歌词"}:new String[]{"播放队列", "播放模式 · " + btnMode.getContentDescription(),
                        btnFav.getContentDescription().toString(), "音质", "下载"}, (d, which) -> {
                    switch (which) {
                        case 0: showQueue(); break;
                        case 1: btnMode.performClick(); break;
                        case 2: toggleFavorite(); break;
                        case 3: showQualityDialog(); break;
                        case 4: btnDownload.performClick(); break;
                        case 5: toggleLyrics(); break;
                    }
                }).setNegativeButton("关闭", null).show();
    }

    private static void allowVisualOverflow(ViewGroup v) {
        v.setClipChildren(false);v.setClipToPadding(false);v.setClipToOutline(false);
    }

    private static void flatOptical(View v) {
        // Rounded sampled glass draws its own optical rim. A native RenderNode
        // shadow is otherwise cropped to the intermediate layout's rectangular bounds.
        v.setStateListAnimator(null);v.setElevation(0f);v.setTranslationZ(0f);
        v.setClipToOutline(false);
    }

    private boolean referenceGlassControls(){return !car&&!split;}
    private String remaining(int duration,int position){return "- "+Ui.time(Math.max(0,duration-position));}
    private void metadataOverflow(TextView text){
        boolean marquee=referenceGlassControls()&&Aura.motion();
        text.setEllipsize(marquee?TextUtils.TruncateAt.MARQUEE:TextUtils.TruncateAt.END);
        text.setMarqueeRepeatLimit(-1);text.setSelected(marquee);
    }
    private void addMaterialAction(LinearLayout row,TextView button){
        // A round 48dp material belongs to the actual centered touch target, not its weighted slot.
        LinearLayout slot=Ui.row(this);slot.setGravity(Gravity.CENTER);allowVisualOverflow(slot);
        slot.addView(button,Ui.lp(touchSize,touchSize));row.addView(slot,car?Ui.lp(touchSize,touchSize):Ui.lp(0,touchSize,1));
    }
    private void addSecondaryAction(LinearLayout row,TextView button) {
        // Compact/split/vehicle layout retains its existing accessible sizing.
        Ui.styleFixedAction(button,0,ink,playerBackdrop());addMaterialAction(row,button);
    }
    private void adaptive(TextView t){
        if(t!=null&&!adaptiveActions.contains(t))adaptiveActions.add(t);
        Ui.sceneAdaptiveAction(t);
    }
    private void adaptiveText(TextView t){
        if(t==null||!t.isShown())return;
        int c=GlassVisuals.foregroundInk(t);
        if(t.getCurrentTextColor()!=c){
            t.setTextColor(c);
            t.setShadowLayer(Ui.dp(this,1.4f),0,Ui.dp(this,.6f),c==0xff000000?0x77ffffff:0x77000000);
        }
    }
    private void refreshSceneInk(){
        if(!SystemSkin.glass()||canvasRoot==null||canvasRoot.getHeight()==0)return;
        adaptiveText(playerHeading);adaptiveText(nameView);adaptiveText(singerView);adaptiveText(curTime);adaptiveText(durTime);
        for(TextView action:adaptiveActions)if(action!=null&&action.isShown())Ui.refreshSceneAction(action);
        if(lyricsView!=null&&showLyrics)lyricsView.updateSceneInk();
        if(seekBar!=null&&seekBar.isShown()){
            int c=GlassVisuals.foregroundInk(seekBar);
            if(c!=previousSeekInk){
                previousSeekInk=c;
                android.content.res.ColorStateList tint=android.content.res.ColorStateList.valueOf(c);
                seekBar.setSecondaryProgressTintList(tint);seekBar.setProgressTintList(tint);seekBar.setThumbTintList(tint);
                seekBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf((c&0xffffff)|0x55000000));
            }
        }
        if(playerHeading!=null&&meter!=null){
            int c=playerHeading.getCurrentTextColor();meter.tint(c);if(echo!=null)echo.tint(c);
        }
        // Only this Activity's decor is adjusted, never phone-global bar settings.
        float bandTop=Math.max(.025f,Math.min(.09f,canvasRoot.getPaddingTop()/(float)canvasRoot.getHeight()));
        float bandBottom=Math.max(.025f,Math.min(.09f,canvasRoot.getPaddingBottom()/(float)canvasRoot.getHeight()));
        boolean darkStatus=GlassVisuals.foregroundInk(canvasRoot,0,0,1,bandTop)==0xff000000;
        boolean darkNav=GlassVisuals.foregroundInk(canvasRoot,0,1-bandBottom,1,1)==0xff000000;
        int bits=(darkStatus?1:0)|(darkNav?2:0);
        if(bits!=previousBars){
            previousBars=bits;
            View decor=getWindow().getDecorView();
            if(Build.VERSION.SDK_INT>=30&&decor.getWindowInsetsController()!=null){
                android.view.WindowInsetsController ctrl=decor.getWindowInsetsController();
                int status=android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
                int navigation=android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                ctrl.setSystemBarsAppearance((darkStatus?status:0)|(darkNav?navigation:0),status|navigation);
            }else {
                int status=View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR,navigation=View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                decor.setSystemUiVisibility((decor.getSystemUiVisibility()&~(status|navigation))|
                    (darkStatus?status:0)|(darkNav?navigation:0));
            }
        }
    }
    private void toggleLyrics() {
        if(car&&!showLyrics&&!parkedLyricsConfirmed){
            if(parkedLyricsDialog!=null&&parkedLyricsDialog.isShowing())return;
            parkedLyricsDialog=new MusicDialog(this)
                .setTitle("停驻时查看歌词")
                .setMessage("本应用无法读取真实车速或驻车状态。请仅在车辆已安全停驻时查看及滚动歌词，不要在驾驶中操作。")
                .setNegativeButton("取消",null)
                .setPositiveButton("已安全停驻",(dialog,which)->{
                    if(isFinishing()||isDestroyed()||!visible)return;
                    parkedLyricsConfirmed=true;changeLyricsVisibility(true);
                }).create();
            parkedLyricsDialog.setOnDismissListener(dialog->parkedLyricsDialog=null);
            parkedLyricsDialog.show();
            return;
        }
        changeLyricsVisibility(!showLyrics);
    }
    private void changeLyricsVisibility(boolean next) {
        if(car&&next&&!parkedLyricsConfirmed)return;
        if (Aura.motion() && body.isLaidOut()) {
            android.transition.TransitionSet transition=new android.transition.TransitionSet();
            transition.addTransition(new android.transition.Fade(android.transition.Fade.OUT));
            transition.addTransition(new android.transition.ChangeBounds());
            transition.addTransition(new android.transition.Fade(android.transition.Fade.IN));
            transition.setOrdering(android.transition.TransitionSet.ORDERING_TOGETHER);
            transition.setDuration(500);transition.setInterpolator(Motion.EASE);
            android.transition.TransitionManager.beginDelayedTransition(body,transition);
        }
        showLyrics=next;
        if(car&&!next)parkedLyricsConfirmed=false;
        lyricsView.parkedFollow(car&&showLyrics&&parkedLyricsConfirmed);
        updateStage();
    }

    private boolean glassSceneInstalled;
    private int classicBackdrop;
    private Aura.Meter meter,echo;
    private boolean motionPlaying;
    private boolean visible;

    private int playerBackdrop(){return SystemSkin.glass()||classicBackdrop==0?Ui.BG:classicBackdrop;}

    private void setArtworkWash(android.graphics.Bitmap bitmap) {
        // Use only the actual current artwork. Reference hues are merely the no-art fallback.
        int[] palette=bitmap!=null&&!bitmap.isRecycled()?AlbumTheme.extract(bitmap):null;
        int lyricKey=palette==null?Ui.PRIMARY:palette[1];
        int lyricSecond=palette==null?lyricKey:palette[2];
        if(SystemSkin.glass()) {
            if(!glassSceneInstalled) {GlassVisuals.playerScene(canvasRoot);glassSceneInstalled=true;}
            GlassVisuals.setPlayerArtwork(canvasRoot,bitmap);
            int selectedAccent=Ui.PRIMARY; // Moonlight interface ink; only the primary CTA uses gold.
            if(seekBar!=null) {
                previousSeekInk=0;
                int progressInk=ActionColors.on(Ui.glassWorst(),selectedAccent,4.5);
                android.content.res.ColorStateList tint=android.content.res.ColorStateList.valueOf(progressInk);
                seekBar.setSecondaryProgressTintList(tint);seekBar.setProgressTintList(tint);seekBar.setThumbTintList(tint);
            }
            if(btnPlay!=null){
                if(referenceGlassControls()||car)Ui.styleTransportGlassAction(btnPlay,car?38:40);
                else Ui.styleNeutralLensAction(btnPlay,40);
            }
            if(btnFav!=null)updateFav();
            if(lyricsView!=null) {
                lyricsView.color(lyricKey,lyricSecond);
                if(followButton!=null){if(referenceGlassControls())Ui.styleSideGlassAction(followButton,24);
                    else Ui.styleFixedAction(followButton,0,Ui.TEXT,Ui.SURFACE);adaptive(followButton);}
            }
            if(canvasRoot!=null)canvasRoot.post(this::refreshSceneInk);
            return;
        }
        // Same album geometry and interaction. Classic only substitutes solid,
        // day/night-aware artwork-derived color; no backdrop or old vinyl/aura path.
        classicBackdrop=SystemSkin.classicPlayerBackground(bitmap);
        canvasRoot.setBackgroundColor(classicBackdrop);
        if(lyricsView!=null){lyricsView.classicBackdrop(classicBackdrop);lyricsView.color(lyricKey,lyricSecond);}
        if(btnPlay!=null){
            if(referenceGlassControls()||car)Ui.styleTransportGlassAction(btnPlay,car?38:40);
            else Ui.styleNeutralLensAction(btnPlay,40);
        }
        if(!SystemSkin.glass())Ui.setClassicTransportSurface(classicBackdrop,btnMode,btnPrev,btnPlay,btnNext,queueBtn);
        if(btnFav!=null)updateFav();
        SystemSkin.bars(this,SystemSkin.light());
    }

    private void animatePlayback(boolean playing) {
        boolean active=playing && visible;
        cover.play(active);
        meter.play(active);
        if (echo!=null) echo.play(active);
        PlayerService timing=PlayerService.instance;
        lyricsView.play(active && timing!=null && !timing.isSeekPending());
        if (motionPlaying==active) return;
        motionPlaying=active;
        // Plain square album: click-to-lyrics remains, no tilt/orbit effect.
    }

    private void resizeCoverToStage() {
        if(stage==null||cover==null||cover.getParent()!=stage)return;
        // Exact original 2.0.7/2.0.9 no-lyric size; no new orbit margin.
        int size=Math.max(1,Math.min(Ui.dp(this,car?448:392),
            Math.min(stage.getWidth(),stage.getHeight())-Ui.dp(this,compact?16:30)));
        ViewGroup.LayoutParams lp=cover.getLayoutParams();
        if(lp.width!=size||lp.height!=size){lp.width=size;lp.height=size;cover.setLayoutParams(lp);}
    }

    private void updatePortraitLyricHeader(boolean small) {
        if(miniLyric==small)return;
        miniLyric=small;
        if(!car){
            OlbyTypography.apply(nameView,small?OlbyTypography.Role.TITLE_MEDIUM:OlbyTypography.Role.HEADLINE_SMALL);
            OlbyTypography.apply(singerView,small?OlbyTypography.Role.BODY_MEDIUM:OlbyTypography.Role.BODY_LARGE);
            metadataOverflow(nameView);metadataOverflow(singerView);
        }
        if(small){
            // Existing real artwork and metadata move together above the reading area;
            // the same playback controls stay below. No extra artwork request.
            stage.removeView(cover);
            miniCoverSlot.addView(cover,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
            playerDeck.removeView(playerTrack);
            portraitLyricHeader.addView(playerTrack,Ui.lp(0,-2,1));
            portraitLyricHeader.setVisibility(View.VISIBLE);
        }else{
            miniCoverSlot.removeView(cover);
            stage.addView(cover,0,new FrameLayout.LayoutParams(1,1,Gravity.CENTER));
            portraitLyricHeader.removeView(playerTrack);
            playerDeck.addView(playerTrack,0,Ui.match());
            portraitLyricHeader.setVisibility(View.GONE);
            resizeCoverToStage();stage.post(this::resizeCoverToStage);
        }
    }
    private void updateStage() {
        if(SystemSkin.glass())GlassVisuals.setPlayerLyricsVisible(canvasRoot,showLyrics);
        if (split && wideLyrics != showLyrics) {
            wideLyrics = showLyrics;
            if (wideLyrics) {
                stage.removeView(lyricPane);
                body.removeView(stage);
                body.removeView(deckContainer);
                wideLeft.addView(stage, Ui.matchWeight(1));
                int deckHeight = deckContainer instanceof android.widget.ScrollView
                        ? Math.max(Ui.dp(this, 180), Ui.dp(this,getResources().getConfiguration().screenHeightDp-190)) : -2;
                wideLeft.addView(deckContainer, Ui.lp(-1, deckHeight));
                body.addView(wideLeft, Ui.lp(0, -1, 1));
                LinearLayout.LayoutParams lyricsLp = Ui.lp(0, -1, 1.22f);
                lyricsLp.leftMargin = Ui.dp(this, 16);
                body.addView(lyricPane, lyricsLp);
            } else {
                body.removeView(lyricPane);
                body.removeView(wideLeft);
                wideLeft.removeAllViews();
                stage.addView(lyricPane, new FrameLayout.LayoutParams(-1, -1));
                body.addView(stage, normalStage);
                body.addView(deckContainer, normalDeck);
            }
        }
        updatePortraitLyricHeader(showLyrics&&!split&&!car);
        cover.setVisibility(showLyrics&&!split&&car?View.INVISIBLE:View.VISIBLE);
        lyricPane.setVisibility(showLyrics ? View.VISIBLE : View.GONE);
        if (car && !split) {
            Ui.setVisible(seekBar,!showLyrics);
            Ui.setVisible(times,!showLyrics);
            if (deckContainer instanceof android.widget.ScrollView)
                deckContainer.setLayoutParams(showLyrics ? Ui.match() : normalDeck);
        }
        Ui.setIcon(lyricsToggle,showLyrics?"disc":"lyrics",showLyrics?"返回封面":"查看歌词",ink,car?32:24);
        if (showLyrics) lyricsView.recenter();
        if(SystemSkin.glass()&&canvasRoot!=null)canvasRoot.post(this::refreshSceneInk);
    }

    private float touchDownX;
    private float touchDownY;
    private boolean swipeHandled;
    private boolean touchOnCover;
    private final int[] coverLocation=new int[2];

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        // In car mode the LyricsView owns vertical gestures. Only the on-screen
        // control switches pages, so swipes cannot bypass its parked-use prompt.
        if (!car && !showLyrics && ev != null) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                touchDownX = ev.getX();
                touchDownY = ev.getY();
                swipeHandled = false;
                // Visual tilt can overflow the stage; do not turn an adjacent
                // button or a shadow in the safe margin into a cover gesture.
                stage.getLocationInWindow(coverLocation);
                int nominalLeft=coverLocation[0]+cover.getLeft();
                int nominalTop=coverLocation[1]+cover.getTop();
                touchOnCover=touchDownX>=nominalLeft && touchDownX<nominalLeft+cover.getWidth()
                        && touchDownY>=nominalTop && touchDownY<nominalTop+cover.getHeight()
                        && touchDownX>=coverLocation[0] && touchDownX<coverLocation[0]+stage.getWidth()
                        && touchDownY>=coverLocation[1] && touchDownY<coverLocation[1]+stage.getHeight();
            } else if (action == MotionEvent.ACTION_MOVE && !swipeHandled) {
                float dx = ev.getX() - touchDownX;
                float dy = ev.getY() - touchDownY;
                float threshold = Ui.dp(this, 48);
                if (touchOnCover && Math.abs(dx)>threshold*1.6f && Math.abs(dx)>Math.abs(dy)*1.5f) {
                    swipeHandled=true;
                    MotionEvent cancel=MotionEvent.obtain(ev);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    PlayerService svc=PlayerService.instance;
                    if (svc!=null) {
                        if (dx<0) svc.nextUser();
                        else if (!svc.queue.isEmpty()) svc.playAt((svc.currentIndex+svc.queue.size()-1)%svc.queue.size());
                    }
                    return true;
                }
                if (touchOnCover && Math.abs(dy) > threshold && Math.abs(dy) > Math.abs(dx) * 1.5f) {
                    swipeHandled = true;
                    boolean wantLyrics = dy < 0;
                    if (wantLyrics != showLyrics) {
                        MotionEvent cancel=MotionEvent.obtain(ev);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                        toggleLyrics();
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("lyrics", !car&&showLyrics);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible=true;
        if(SystemSkin.glass()&&canvasRoot!=null){previousBars=-1;canvasRoot.removeCallbacks(sceneInkTick);canvasRoot.post(sceneInkTick);}
        IntentFilter f = new IntentFilter(PlayerService.ACTION_STATE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(stateReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(stateReceiver, f);
    }

    private void revokeCarLyrics(){
        if(!car)return;
        parkedLyricsConfirmed=false;
        if(parkedLyricsDialog!=null){parkedLyricsDialog.dismiss();parkedLyricsDialog=null;}
        if(lyricsView!=null)lyricsView.parkedFollow(false);
        if(showLyrics&&body!=null){showLyrics=false;updateStage();}
    }
    @Override protected void onPause() {
        revokeCarLyrics();
        super.onPause();
    }

    @Override
    protected void onStop() {
        visible=false;
        revokeCarLyrics();
        if(canvasRoot!=null)canvasRoot.removeCallbacks(sceneInkTick);
        if (lyricsView!=null) animatePlayback(false);
        try {
            unregisterReceiver(stateReceiver);
        } catch (Throwable ignored) {
        }
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (PlayerService.instance == null) {
            finish();
            return;
        }
        VoiceRegistrar.forceRegister(this);
        PlayerService.instance.resumeIfPausedByFocusLoss();
        refresh();
        if (Prefs.loggedIn() && ListStore.data == null) {
            ListStore.refresh((ok, msg) -> updateFav());
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null) setIntent(intent);
        PlayerService svc = PlayerService.instance;
        if (svc != null) svc.resumeIfPausedByFocusLoss();
        refresh();
    }

    private void refresh() {
        PlayerService svc = PlayerService.instance;
        if (svc == null) return;
        Song s = svc.currentSong();
        if (s == null) {
            singerView.setText("暂无正在播放的歌曲");
            if(lastCoverKey!=null) {
                artGeneration++;lastCoverKey=null;lastCoverUrl=null;
                lyricGen++;lastSongKey="";lyricsView.setHint("暂无歌词");
                ImageLoader.load(cover,"",Ui.dp(this,340));
                setArtworkWash(null);
            }
            return;
        }
        if(!s.name.contentEquals(nameView.getText())) nameView.setText(s.name);
        String sub = s.singer;
        if (!s.albumName.isEmpty()) sub = sub.isEmpty() ? s.albumName : sub + " · " + s.albumName;
        if (svc.isPreparing) sub = (sub.isEmpty() ? "" : sub + "  ·  ") + "解析中…";
        else if (!svc.isPlaying && svc.queue.size() > 0 && !svc.isPreparing && svc.duration == 0 && svc.resolvedUrl.isEmpty()) {
            // 解析失败无地址时保持原样
        }
        if(!sub.contentEquals(singerView.getText())) singerView.setText(sub);
        animatePlayback(svc.isPlaying);
        boolean busyOrPlaying = svc.isPlaying || svc.isPreparing;
        if (renderedPlaying != busyOrPlaying) {
            renderedPlaying = busyOrPlaying;
            Ui.setIcon(btnPlay,busyOrPlaying?"pause":"play",busyOrPlaying?"暂停":"播放",ink,car?42:34);
        }
        if (!svc.playModeLabel().contentEquals(btnMode.getContentDescription())) {
            Ui.setIcon(btnMode,svc.playMode,svc.playModeLabel(),ink,car?32:24);
        }
        String q = svc.currentQuality.isEmpty() ? Prefs.quality() : svc.currentQuality;
        btnQuality.setText(compact ? Ui.qualityName(q) : "音质：" + Ui.qualityName(q) + " ▾");

        if (!s.img.equals(lastCoverUrl) || !s.key().equals(lastCoverKey)) {
            if (Aura.motion()) {
                nameView.setAlpha(.25f);
                nameView.animate().alpha(1f).setInterpolator(Motion.EASE).setDuration(500).start();
            }
            lastCoverUrl = s.img;
            lastCoverKey = s.key();
            final String requestedKey=lastCoverKey,requestedUrl=lastCoverUrl;
            final int generation=++artGeneration;
            // ImageLoader preserves the visible old Cover while an asynchronous request
            // completes. Keep its matching color, then crossfade straight to the new
            // verified artwork. Empty URLs are the only synchronous no-art result.
            if(requestedUrl.trim().isEmpty()||cover.getDrawable()==null) setArtworkWash(null);
            ImageLoader.loadArtwork(cover,s.img,Ui.dp(this,340),requestedKey,()->{
                Song current=svc.currentSong();
                return !isFinishing()&&!isDestroyed()&&PlayerService.instance==svc&&
                    generation==artGeneration&&current!=null&&requestedKey.equals(current.key())&&requestedUrl.equals(current.img);
            },bitmap->setArtworkWash(bitmap));
        }

        if (!userSeeking) {
            if (svc.duration > 0) {
                seekBar.setProgress((int) ((long) svc.position * 1000 / svc.duration));
                curTime.setText(Ui.time(svc.position));
                durTime.setText(referenceGlassControls()?remaining(svc.duration,svc.position):Ui.time(svc.duration));
            } else {
                seekBar.setProgress(0);
                curTime.setText("00:00");
                durTime.setText(s.interval.isEmpty() ? "00:00" : s.interval);
            }
        }
        String queueLabel = "播放队列 · " + svc.queue.size();
        if (!queueLabel.equals(queueBtn.getContentDescription())) queueBtn.setContentDescription(queueLabel);
        lyricsView.setPlaybackDuration(svc.duration);
        lyricsView.setPosition(svc.position);
        if(queueSongs!=null) queueSongs.setQueueIndex(svc.currentIndex);

        if (!s.key().equals(lastSongKey)) {
            lastSongKey = s.key();
            loadLyric(s);
            updateFav();
        }
    }

    private void loadLyric(final Song s) {
        final int gen=++lyricGen;
        lyricsView.setHint("歌词加载中…");
        App.bg(() -> {
            TimedLyrics.Document parsed=null;
            String error=null;
            try {parsed=LyricsRepository.load(this,s);}
            catch(Exception failure){error=App.errMsg(failure);}
            final TimedLyrics.Document doc=parsed;
            final String ferr=error;
            App.ui(()->{
                PlayerService svc=PlayerService.instance;
                if(gen!=lyricGen||isFinishing()||isDestroyed()||svc==null||svc.currentSong()!=s)return;
                svc.setNotificationLyricDocument(s,doc);
                if(doc!=null&&!doc.lines.isEmpty()){
                    lyricsView.setDocument(doc);lyricsView.setPlaybackDuration(svc.duration);
                    lyricsView.setPosition(svc.position);
                    if(showLyrics)lyricsView.recenter();
                }else lyricsView.setHint(ferr!=null?"歌词加载失败":"暂无歌词");
            });
        });
    }
    private void updateFav() {
        PlayerService svc = PlayerService.instance;
        Song s = svc == null ? null : svc.currentSong();
        if (s == null) return;
        boolean loved = ListStore.isLoved(s);
        Ui.styleFixedAction(btnFav,0,loved?Ui.PRIMARY:ink,playerBackdrop());adaptive(btnFav);
        Ui.setIcon(btnFav,loved?"heart-fill":"heart",loved?"取消收藏":"收藏歌曲",ink,car?32:24);
    }

    private void toggleFavorite() {
        PlayerService svc = PlayerService.instance;
        final Song s = svc == null ? null : svc.currentSong();
        if (s == null) return;
        if (!Prefs.loggedIn()) {
            if (AutoLogin.canAutoLogin()) {
                App.toast("正在自动登录内置账号…");
                App.bg(() -> {
                    try {
                        AutoLogin.ensureTokenBlocking();
                        App.ui(this::toggleFavorite);
                    } catch (Exception e) {
                        App.ui(() -> App.toast("自动登录失败：" + App.errMsg(e)));
                    }
                });
                return;
            }
            App.toast("请先登录 Yin-Music 账号后再收藏");
            return;
        }
        if (favBusy) return;
        favBusy = true;
        ListStore.toggleLove(s, (ok, msg) -> {
            favBusy = false;
            if (ok) App.toast(ListStore.isLoved(s) ? "已收藏到「我的收藏」" : "已取消收藏");
            else App.toast("收藏失败：" + msg);
            updateFav();
        });
    }

    private void showQualityDialog() {
        PlayerService svc = PlayerService.instance;
        String cur = svc == null ? Prefs.quality() : (svc.currentQuality.isEmpty() ? Prefs.quality() : svc.currentQuality);
        int checked = 1;
        for (int i = 0; i < QUALITY_CODES.length; i++) {
            if (QUALITY_CODES[i].equals(cur)) {
                checked = i;
                break;
            }
        }
        new MusicDialog(this)
                .setTitle("选择播放音质")
                .setSingleChoiceItems(QUALITY_LABELS, checked, (d, which) -> {
                    String code = QUALITY_CODES[which];
                    Prefs.put("quality", code);
                    PlayerService s = PlayerService.instance;
                    if (s != null && s.currentSong() != null) {
                        s.switchQuality(code);
                        App.toast("正在切换音质：" + Ui.qualityName(code));
                    }
                    d.dismiss();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showQueue() {
        final PlayerService svc = PlayerService.instance;
        if (svc == null || svc.queue.isEmpty()) {
            App.toast("播放队列为空");
            return;
        }
        if (queueWindow!=null) return;
        android.app.Dialog sheet=new android.app.Dialog(this);
        queueWindow=sheet;
        sheet.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout surface=Ui.col(this);
        int pad=Ui.dp(this,14);
        surface.setPadding(pad,pad/2,pad,pad);
        Ui.floating(surface,32,.08f);flatOptical(surface);allowVisualOverflow(surface);
        LinearLayout header=Ui.actionBar(this);
        TextView heading=Ui.tv(this,"播放队列",21,Ui.TEXT,true);
        heading.setPadding(pad/2,0,0,0);
        header.addView(heading);
        TextView count=Ui.tv(this,"  "+svc.queue.size(),15,Ui.MUTED,false);
        header.addView(count,Ui.lp(0,-2,1));
        TextView close=Ui.actionIcon(this,"down","收起队列",ActionColors.Role.ICON,car?30:24);
        close.setOnClickListener(v->sheet.dismiss());
        header.addView(close,Ui.lp(touchSize,touchSize));
        surface.addView(header,Ui.match());
        android.widget.ListView list=new android.widget.ListView(this);
        Ui.styleList(list,false);
        queueSongs=new SongAdapter(this,new SongAdapter.Callback(){
            @Override public void onPlay(int pos,Song song) {
                PlayerService cur=PlayerService.instance;
                if(cur!=null && pos<cur.queue.size() && cur.queue.get(pos)==song) cur.playAt(pos);
                sheet.dismiss();
            }
            @Override public void onAdd(int pos,Song song) {}
            @Override public void onLongPress(int pos,Song song) {}
        });
        queueSongs.setShowAdd(false);
        queueSongs.setQueueIndex(svc.currentIndex);
        queueSongs.setItems(svc.queue);
        list.setAdapter(queueSongs);
        surface.addView(list,Ui.matchWeight(1));
        sheet.setContentView(surface);
        sheet.setCanceledOnTouchOutside(true);
        sheet.setOnDismissListener(d->{queueWindow=null;queueSongs=null;});
        android.view.Window window=sheet.getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setDimAmount(.38f);
        if(Aura.motion()) window.setWindowAnimations(R.style.QueueMotion);
        android.content.res.Configuration config=getResources().getConfiguration();
        window.setLayout(Ui.dp(this,Math.min(550,config.screenWidthDp-24)),Ui.dp(this,config.screenHeightDp*.75f));
        if(!split) {
            window.setGravity(Gravity.BOTTOM);
            android.view.WindowManager.LayoutParams lp=window.getAttributes();
            lp.y=pad;
            window.setAttributes(lp);
        }
        sheet.show();
        list.setSelectionFromTop(Math.max(0,svc.currentIndex-1),0);
    }

    private android.app.Dialog queueWindow;
    private SongAdapter queueSongs;

    @Override protected void onDestroy(){
        artGeneration++;
        if(queueWindow!=null) queueWindow.dismiss();
        super.onDestroy();
    }
}

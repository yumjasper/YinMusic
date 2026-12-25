package com.ttmusic.app;

import android.Manifest;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends android.app.Activity {
    private FrameLayout content, windowRoot;
    private NowPlayingSheet playerSheet;
    private LinearLayout shell, column, nav, chromeDock, brandHeader;
    private android.widget.ScrollView rail;
    private android.widget.HorizontalScrollView navScroll;
    private int arrangedWidth=-1,arrangedHeight=-1;
    private View miniPrev;
    private boolean car;
    private boolean landscapeNav;
    private boolean roomPrev,roomQueue,roomNext=true,roomMeter=true;
    private LinearLayout miniMetadata;
    private Song savedSong;
    private String savedServer;
    private boolean showingSaved;
    private boolean imeOpen;
    private boolean shortWindow;
    private TextView miniQueue;
    private int miniSize;
    private Aura.Meter meter;
    private LinearLayout miniBar;
    private ImageView miniCover;
    private String miniArtKey,miniArtUrl;
    private int miniArtGeneration;
    private TextView miniName;
    private TextView miniSub;
    private TextView miniPlay;
    private TextView miniNext;
    private final List<BottomNavIcon> navIcons = new ArrayList<>();
    private final List<TextView> navLabels = new ArrayList<>();

    private final List<Tab> tabs = new ArrayList<>();
    private int currentTab = 0;
    private HomeTab homeTab;
    private SearchTab searchTab;
    private ChartsTab chartsTab;
    private PlaylistsTab playlistsTab;
    private MineTab mineTab;

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refreshPlayerUi();
            if(currentTab==1) searchTab.refreshPlaying();
            if(currentTab==2) chartsTab.refreshPlaying();
            if(currentTab==3) playlistsTab.refreshPlaying();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (WindowMode.tryRelaunchInSplit(this)) return;
        Ui.palette(this);
        SystemSkin.glassWindow(this);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        car = CarUi.isEnabled(this);
        shell = Ui.row(this);
        Ui.scene(shell);
        SystemSkin.glassInsets(this,shell,0,0,0,0,true);
        column = Ui.col(this);
        rail = new android.widget.ScrollView(this);
        rail.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        rail.setVerticalScrollBarEnabled(false);
        shell.addView(rail, Ui.lp(Ui.dp(this, car ? 100 : 84), -1));
        shell.addView(column, Ui.lp(0, -1, 1));
        brandHeader=Ui.actionBar(this);brandHeader.setGravity(Gravity.CENTER_VERTICAL);
        brandHeader.setPadding(Ui.dp(this,16),0,Ui.dp(this,12),0);
        ImageView emblem=new ImageView(this);emblem.setImageResource(R.drawable.yin_music_symbol);
        emblem.setScaleType(ImageView.ScaleType.FIT_CENTER);emblem.setContentDescription("Yin Music");
        brandHeader.addView(emblem,Ui.lp(Ui.dp(this,28),Ui.dp(this,28)));
        TextView brand=Ui.typed(this,"YinMusic",Ui.TEXT,OlbyTypography.Role.TITLE_MEDIUM,22);
        brand.setPadding(Ui.dp(this,8),0,0,0);brandHeader.addView(brand,Ui.lp(0,-2,1));
        int hit=Ui.dp(this,Ui.target(this));
        TextView appearance=Ui.actionIcon(this,"appearance","昼夜外观",ActionColors.Role.ICON,car?32:22);
        appearance.setOnClickListener(v->SystemSkin.chooseAppearance(this,this::recreate));
        brandHeader.addView(appearance,Ui.lp(hit,hit));
        if(car){
            TextView vehicle=Ui.actionIcon(this,"settings","车机模式设置",ActionColors.Role.ICON,32);
            vehicle.setOnClickListener(v->CarUi.choose(this,()->{
                if(CarUi.isEnabled(this)){recreate();return;}
                startActivity(new Intent().setClassName(getPackageName(),"com.olbyine.music.MainActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP));
                finish();
            }));
            brandHeader.addView(vehicle,Ui.lp(hit,hit));
        }
        TextView find=Ui.actionIcon(this,"search","搜索",ActionColors.Role.ICON,car?32:22);
        find.setOnClickListener(v->switchTab(1));brandHeader.addView(find,Ui.lp(hit,hit));
        column.addView(brandHeader,Ui.match());
        content = new FrameLayout(this);
        content.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,oright,ob)->{if(r-l!=oright-ol && r-l>0 && !tabs.isEmpty())resizeTabs();});
        column.addView(content, Ui.matchWeight(1));
        chromeDock=Ui.col(this);
        chromeDock.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        chromeDock.setClipChildren(false);chromeDock.setClipToPadding(false);
        column.addView(chromeDock,Ui.match());

        miniBar = Ui.row(this);
        Ui.floating(miniBar,32,.08f);
        miniBar.setFocusable(true);miniBar.setGravity(Gravity.CENTER_VERTICAL);
        miniBar.setOnClickListener(v -> {
            if (showingSaved) resumeSaved();
            else openPlayer();
        });
        miniCover = new ImageView(this);
        miniCover.setTag(R.drawable.ic_note,Boolean.TRUE);
        int art=Ui.dp(this,car?54:42);
        miniBar.addView(miniCover, Ui.lp(art, art));
        LinearLayout mid = Ui.col(this); miniMetadata=mid;
        miniName=Ui.tv(this,"",16,Ui.TEXT,true);
        miniSub=Ui.tv(this,"",14,Ui.MUTED,false);
        Ui.oneLine(miniName);
        Ui.oneLine(miniSub);
        mid.addView(miniName);
        mid.addView(miniSub);
        miniSub.setPadding(0, Ui.dp(this, 3), 0, 0);
        LinearLayout.LayoutParams mlp = Ui.lp(0, -2, 1);
        mlp.leftMargin = Ui.dp(this,car?12:10);
        miniBar.addView(mid, mlp);
        meter=new Aura.Meter(this,Ui.PRIMARY);
        miniBar.addView(meter, Ui.lp(Ui.dp(this,21),Ui.dp(this,24)));
        miniPrev = miniControl("prev", "上一首", v -> {
            if (PlayerService.instance != null) PlayerService.instance.prev();
        });
        miniPlay = miniControl("play", "播放", v -> {
            if (showingSaved) resumeSaved();
            else if (PlayerService.instance != null) PlayerService.instance.togglePlayPause();
        });
        Ui.styleAction(miniPlay,ActionColors.Role.ACCENT_TEXT);
        miniNext = miniControl("next", "下一首", v -> {
            if (PlayerService.instance != null) PlayerService.instance.nextUser();
        });
        miniQueue = miniControl("queue", "播放队列", v -> {
            if(PlayerService.instance!=null){if(playerSheet!=null&&!car){playerSheet.open();playerSheet.openQueue();}else WindowMode.startSplit(this,new Intent(this,PlayerActivity.class).putExtra("queue",true));}
        });
        miniBar.setPadding(Ui.dp(this,car?16:10),Ui.dp(this,car?8:5),Ui.dp(this,car?8:5),Ui.dp(this,car?8:5));
        LinearLayout.LayoutParams miniLp = Ui.match();
        int margin=Ui.dp(this,car?16:12);
        miniLp.setMargins(margin,Ui.dp(this,8),margin,Ui.dp(this,8));
        chromeDock.addView(miniBar,miniLp);
        nav = Ui.row(this);
        navScroll=new android.widget.HorizontalScrollView(this);navScroll.setFillViewport(true);navScroll.setHorizontalScrollBarEnabled(car);navScroll.setSmoothScrollingEnabled(Aura.motion());
        
        nav.setGravity(Gravity.CENTER);
        String[] icons = {"home","search","charts","playlists","mine"};
        String[] labels = {"推荐", "搜索", "排行榜", "歌单", "我的"};
        for (int i = 0; i < icons.length; i++) {
            final int idx = i;
            LinearLayout item = Ui.col(this);
            item.setGravity(Gravity.CENTER);
            item.setFocusable(true);
            item.setContentDescription(labels[i]);
            // The tab itself and its glyph both remain transparent in every state.
            item.setBackground(null);
            BottomNavIcon ic=new BottomNavIcon(this,icons[i],car?32:24);
            ic.setBackground(null);
            ic.setDuplicateParentStateEnabled(true);
            ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            ic.setColors(Ui.actionInk(Ui.SURFACE,Ui.MUTED),Ui.actionInk(Ui.SURFACE,Ui.PRIMARY));
            TextView lb=Ui.typed(this,labels[i],Ui.MUTED,OlbyTypography.Role.LABEL_SMALL,15);
            lb.setGravity(Gravity.CENTER);
            lb.setTag("bottom-nav-label");
            lb.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            lb.setPadding(0,Ui.dp(this,2),0,0);
            item.addView(ic,Ui.lp(-1,Ui.dp(this,car?34:30)));
            item.addView(lb);
            Motion.press(item).setOnClickListener(v -> switchTab(idx));
            nav.addView(item);
            navIcons.add(ic);
            navLabels.add(lb);
        }
        arrange(getResources().getConfiguration());
        windowRoot=new FrameLayout(this);
        windowRoot.addView(shell,new FrameLayout.LayoutParams(-1,-1));
        if(!car){playerSheet=new NowPlayingSheet(this,miniBar,()->refreshPlayerUi());windowRoot.addView(playerSheet,new FrameLayout.LayoutParams(-1,-1));}
        setContentView(windowRoot);
        AlbumTheme.attach(this,shell);
        shell.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            android.graphics.Rect visible=new android.graphics.Rect();
            shell.getWindowVisibleDisplayFrame(visible);
            android.view.WindowInsets windowInsets=android.os.Build.VERSION.SDK_INT>=30?shell.getRootWindowInsets():null;
            boolean open=android.os.Build.VERSION.SDK_INT>=30&&windowInsets!=null?windowInsets.isVisible(android.view.WindowInsets.Type.ime()):shell.getRootView().getHeight()-visible.height()>Ui.dp(this,145);
            if(!open && !tabs.isEmpty()) reflowMeasured();
            if (open==imeOpen || tabs.isEmpty()) return;
            imeOpen=open;
            if (!landscapeNav) Ui.setVisible(car?navScroll:nav,!open);
            adjustChrome();
        });
        refreshPlayerUi();

        homeTab = new HomeTab(this);
        searchTab = new SearchTab(this);
        chartsTab = new ChartsTab(this);
        playlistsTab = new PlaylistsTab(this);
        mineTab = new MineTab(this);
        tabs.add(homeTab);
        tabs.add(searchTab);
        tabs.add(chartsTab);
        tabs.add(playlistsTab);
        tabs.add(mineTab);
        for (Tab t : tabs) {
            View v = t.getView();
            v.setVisibility(View.GONE);
            content.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        boolean fromCarSettings = getIntent().getBooleanExtra("ttmusic_open_mine", false);
        getIntent().removeExtra("ttmusic_open_mine");
        switchTab(fromCarSettings ? 4 : savedInstanceState == null ? 0 : savedInstanceState.getInt("tab"));
        if (savedInstanceState != null) searchTab.restore(savedInstanceState);
        openSheetFromIntent();

        if (!Prefs.loggedIn() && AutoLogin.canAutoLogin()) {
            AutoLogin.ensureAsync(() -> {
                if (isFinishing()) return;
                if (homeTab != null) homeTab.onShow();
                if (mineTab != null) mineTab.refreshListsIfStale();
            });
        }

        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                try {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private TextView miniControl(String icon, String label, View.OnClickListener click) {
        TextView t = Ui.actionIcon(this,icon,label,ActionColors.Role.ICON,car?32:24);
        t.setFocusable(true);
        t.setOnClickListener(click);
        miniBar.addView(t);
        return t;
    }

    int contentWidthDp() {
        if(content!=null&&content.getWidth()>0)return Math.round(content.getWidth()/getResources().getDisplayMetrics().density);
        int width=getResources().getConfiguration().screenWidthDp;
        return Math.max(1,width-(landscapeNav?(car?100:84):0));
    }
    private void reflowMeasured() {
        if(shell==null||shell.getWidth()<=0||shell.getHeight()<=0)return;
        float d=getResources().getDisplayMetrics().density;
        int width=Math.round((shell.getWidth()-shell.getPaddingLeft()-shell.getPaddingRight())/d);
        int height=Math.round((shell.getHeight()-shell.getPaddingTop()-shell.getPaddingBottom())/d);
        if(width<=0||height<=0||(width==arrangedWidth&&height==arrangedHeight))return;
        arrangeWindow(width,height);
        resizeTabs();
        adjustChrome();
    }
    private void arrange(android.content.res.Configuration config) {
        arrangeWindow(config.screenWidthDp,config.screenHeightDp);
    }
    private void arrangeWindow(int width,int height) {
        arrangedWidth=width;arrangedHeight=height;
        shortWindow=height<(car?540:465);
        if(brandHeader!=null)brandHeader.setVisibility(car&&height<410?View.GONE:View.VISIBLE);
        landscapeNav=ResponsiveCarLayout.rail(width,height,car);
        if(nav.getParent()!=null)((ViewGroup)nav.getParent()).removeView(nav);
        if(navScroll.getParent()!=null)((ViewGroup)navScroll.getParent()).removeView(navScroll);
        nav.setVisibility(View.VISIBLE);
        rail.setVisibility(landscapeNav?View.VISIBLE:View.GONE);
        nav.setOrientation(landscapeNav?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        int pad=Ui.dp(this,landscapeNav?8:5);nav.setPadding(pad,pad,pad,pad);
        Ui.floating(nav,32,.08f);
        for(int i=0;i<nav.getChildCount();i++) {
            View v=nav.getChildAt(i);
            int target=car?ResponsiveCarLayout.TARGET:Ui.target(this);
            v.setMinimumHeight(Ui.dp(this,car?target:landscapeNav?68:48));
            LinearLayout.LayoutParams lp;
            if(landscapeNav){lp=Ui.match();lp.bottomMargin=Ui.dp(this,4);v.setMinimumWidth(Ui.dp(this,target));}
            else if(car){
                // Scroll rather than shrink: keep actual label width at larger font scales.
                TextView label=navLabels.get(i);
                int required=Math.max(Ui.dp(this,target),(int)Math.ceil(label.getPaint().measureText(label.getText().toString()))+Ui.dp(this,16));
                v.setMinimumWidth(required);
                lp=Ui.lp(required,-2,1);
            } else {v.setMinimumWidth(0);lp=Ui.lp(0,-2,1);}
            v.setLayoutParams(lp);
        }
        if(landscapeNav)rail.addView(nav);
        else {
            LinearLayout.LayoutParams navLp=Ui.match();navLp.setMargins(Ui.dp(this,car?16:12),0,Ui.dp(this,car?16:12),Ui.dp(this,4));
            if(car){
                navScroll.addView(nav,new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,ViewGroup.LayoutParams.WRAP_CONTENT));
                navScroll.setVisibility(imeOpen?View.GONE:View.VISIBLE);
                chromeDock.addView(navScroll,navLp);
            }else{nav.setVisibility(imeOpen?View.GONE:View.VISIBLE);chromeDock.addView(nav,navLp);}
        }
        int space=Math.max(1,width-(landscapeNav?(car?100:84):0));
        ResponsiveCarLayout.Mini mini=ResponsiveCarLayout.mini(space,car);
        int button=car?ResponsiveCarLayout.TARGET:Ui.target(this);
        miniSize=car?34:21;
        for(int i=3;i<miniBar.getChildCount();i++)miniBar.getChildAt(i).setLayoutParams(Ui.lp(Ui.dp(this,button),Ui.dp(this,button)));
        if(car){
            miniCover.setVisibility(mini.artwork?View.VISIBLE:View.GONE);
            LinearLayout.LayoutParams mid=(LinearLayout.LayoutParams)miniMetadata.getLayoutParams();
            mid.leftMargin=Ui.dp(this,mini.artwork?12:0);miniMetadata.setLayoutParams(mid);
            roomNext=mini.next;roomPrev=mini.previous;roomQueue=mini.queue;roomMeter=mini.meter;
        }else{
            miniCover.setVisibility(View.VISIBLE);
            roomNext=true;roomPrev=space>=430;roomQueue=space>=510;roomMeter=roomPrev;
        }
        revealCurrentTab();
    }
    private void revealCurrentTab() {
        if(currentTab<0||currentTab>=nav.getChildCount())return;
        View selected=nav.getChildAt(currentTab);
        if(landscapeNav)rail.post(()->selected.requestRectangleOnScreen(new android.graphics.Rect(0,0,selected.getWidth(),selected.getHeight()),!Aura.motion()));
        else if(car)navScroll.post(()->{
            int x=selected.getLeft(),r=selected.getRight();
            if(x<navScroll.getScrollX())navScroll.scrollTo(x,0);
            else if(r>navScroll.getScrollX()+navScroll.getWidth())navScroll.scrollTo(r-navScroll.getWidth(),0);
        });
    }
    private void resizeTabs(){
        if(homeTab!=null)homeTab.arrange();
        if(searchTab!=null)searchTab.resize();
        if(chartsTab!=null)chartsTab.resize();
        if(playlistsTab!=null)playlistsTab.resize();
        if(mineTab!=null)mineTab.resize();
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        {SystemSkin.glassWindow(this);if(shell!=null)shell.requestApplyInsets();}
        if (nav == null) return;
        arrange(config);
        resizeTabs();
        adjustChrome();
    }

    private void adjustChrome() {
        boolean compact = imeOpen || shortWindow || (car && getResources().getConfiguration().screenHeightDp < 640);
        for (Tab tab : tabs) {
            View title = tab.getView().findViewWithTag("page-heading");
            if (title != null) Ui.setVisible(title, !compact);
        }
        refreshPlayerUi();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("tab", currentTab);
        if (searchTab != null) searchTab.save(state);
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter f = new IntentFilter(PlayerService.ACTION_STATE);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(stateReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(stateReceiver, f);
        }
    }

    @Override
    protected void onStop() {
        if(homeTab!=null) homeTab.stopHero();
        try {
            unregisterReceiver(stateReceiver);
        } catch (Throwable ignored) {
        }
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        VoiceRegistrar.forceRegister(this);
        PlayerService svc = PlayerService.instance;
        if (svc != null) svc.resumeIfPausedByFocusLoss();
        refreshPlayerUi();
        if (currentTab == 4 && mineTab != null) {
            // 从歌单详情等页面返回时刷新列表数量
            mineTab.refreshListsIfStale();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent != null) setIntent(intent);
        openSheetFromIntent();
        VoiceRegistrar.forceRegister(this);
        PlayerService svc = PlayerService.instance;
        if (svc != null) svc.resumeIfPausedByFocusLoss();
        refreshPlayerUi();
    }

    @Override
    protected void onDestroy() {
        if(playerSheet!=null)playerSheet.release();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if(playerSheet!=null&&playerSheet.isOpen()){playerSheet.close();return;}
        if (currentTab >= 0 && currentTab < tabs.size() && tabs.get(currentTab).onBack()) {
            return;
        }
        if (currentTab != 0) {
            switchTab(0);
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (LocalImport.handle(this, requestCode, resultCode, data)) return;
        if (mineTab != null) mineTab.onActivityResult(requestCode, resultCode, data);
    }

    boolean homeSurfaceActive() {return currentTab==0 && hasWindowFocus() && !isFinishing();}

    public void switchTab(int idx) {
        if (idx < 0 || idx >= tabs.size()) return;
        boolean animate=currentTab!=idx && Aura.motion();
        int direction=idx>currentTab?1:-1;
        currentTab = idx;
        if(idx!=0 && homeTab!=null) homeTab.stopHero();
        for (int i = 0; i < tabs.size(); i++) {
            Motion.page(tabs.get(i).getView(),i==idx,animate,direction);
        }
        for (int i = 0; i < navIcons.size(); i++) {
            boolean on = i == idx;
            BottomNavIcon icon=navIcons.get(i);
            View item=(View)icon.getParent();
            item.setSelected(on);
            // No normal/selected/pressed background or ripple on any individual tab.
            icon.setColors(Ui.actionInk(Ui.SURFACE,Ui.MUTED),Ui.actionInk(Ui.SURFACE,Ui.PRIMARY));
            icon.setSelected(on,animate);
            // Identical font metrics and width in both states, avoiding navigation remeasure.
            navLabels.get(i).setTextColor(Ui.actionInk(Ui.SURFACE,on?Ui.PRIMARY:Ui.MUTED));
        }
        revealCurrentTab();
        if (animate) tabs.get(idx).getView().bringToFront();
        hideKeyboard();
        adjustChrome();
        tabs.get(idx).onShow();
    }

    public void hideKeyboard() {
        try {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            View focused = getCurrentFocus();
            if (imm != null && focused != null) {
                imm.hideSoftInputFromWindow(focused.getWindowToken(), 0);
            }
            if (focused != null) focused.clearFocus();
        } catch (Throwable ignored) {
        }
    }

    void suggest(List<String> words) {
        if (searchTab!=null) searchTab.suggest(words);
    }

    void showLibraryStats(){if(homeTab!=null)homeTab.showLibraryStats();}
    public void openSearch(String query) {
        switchTab(1);
        searchTab.searchFor(query);
    }

    private void openSheetFromIntent(){
        if(getIntent()==null||!getIntent().getBooleanExtra("openPlayerSheet",false))return;
        getIntent().removeExtra("openPlayerSheet");
        if(windowRoot!=null)windowRoot.post(this::openPlayer);
    }
    public void openPlayer() {
        PlayerService svc = PlayerService.instance;
        if (svc == null || svc.currentSong() == null) {
            App.toast("当前没有正在播放的歌曲");
            return;
        }
        if(playerSheet!=null&&!car){hideKeyboard();playerSheet.open();}else WindowMode.startSplit(this, new Intent(this, PlayerActivity.class));
    }

    public void playSongs(List<Song> songs, int index) {
        if (songs == null || songs.isEmpty()) return;
        PlayerService.playQueue(this, songs, Math.max(0, Math.min(index, songs.size() - 1)));
    }

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event){
        if(!car&&playerSheet!=null&&!showingSaved&&playerSheet.handleMiniGesture(event)){
            if(playerSheet.justCapturedMiniGesture()){
                android.view.MotionEvent cancel=android.view.MotionEvent.obtain(event);
                cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);cancel.recycle();
            }
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (homeTab!=null) {
            PlayerService svc=PlayerService.instance;
            homeTab.playback(focused && currentTab==0 && svc!=null && svc.isPlaying);
        }
    }

    private void resumeSaved() {
        if (PlayerService.instance!=null) {
            refreshPlayerUi();
            return;
        }
        try {
            startForegroundService(new Intent(this,PlayerService.class).setAction(PlayerService.ACTION_RESUME));
        } catch (RuntimeException e) { App.toast("无法恢复播放，请重新选歌"); }
    }

    public void refreshPlayerUi() {
        PlayerService svc = PlayerService.instance;
        Song s = svc == null ? null : svc.currentSong();
        showingSaved=svc==null;
        if (showingSaved) {
            if (!Prefs.server().equals(savedServer)) {
                savedServer=Prefs.server();
                List<Song> songs=new ArrayList<>();
                int i=PlaybackSnapshot.restore(songs);
                savedSong=i<0?null:songs.get(i);
            }
            s=savedSong;
        } else savedServer=null;
        boolean playing=svc!=null && svc.isPlaying;
        if(playerSheet!=null&&playerSheet.isOpen())playerSheet.refresh();
        if(homeTab!=null) homeTab.playback(playing && currentTab==0);
        Ui.setVisible(meter,playing && roomMeter);
        meter.play(playing);
        if (s == null || imeOpen) {
            if(s==null){miniArtGeneration++;miniArtKey=null;miniArtUrl=null;}
            miniBar.setVisibility(View.GONE);
            return;
        }
        miniBar.setVisibility(View.VISIBLE);
        Ui.setVisible(miniPrev,!showingSaved && roomPrev);
        Ui.setVisible(miniNext,!showingSaved && roomNext);
        Ui.setVisible(miniQueue,!showingSaved && roomQueue);
        miniBar.setContentDescription((showingSaved?"继续播放，":"打开正在播放，")+s.name+"，"+s.singer);
        if (!s.name.contentEquals(miniName.getText())) miniName.setText(s.name);
        String sub = showingSaved ? "继续播放 · "+Ui.time(PlaybackSnapshot.position(s)) : svc.isPreparing ? "正在缓冲…" : Ui.safe(s.singer);
        if (!sub.contentEquals(miniSub.getText())) miniSub.setText(sub);
        Ui.setVisible(miniSub, !sub.isEmpty());
        boolean active = !showingSaved && (svc.isPlaying || svc.isPreparing);
        if (!Boolean.valueOf(active).equals(miniPlay.getTag())) {
            miniPlay.setTag(active);
            Ui.setIcon(miniPlay, active ? "pause" : "play", active ? "暂停" : "播放", Ui.PRIMARY, miniSize);
        }
        if(!s.key().equals(miniArtKey)||!s.img.equals(miniArtUrl)){
            miniArtKey=s.key();miniArtUrl=s.img;
            final String key=miniArtKey,url=miniArtUrl;
            final int generation=++miniArtGeneration;
            ImageLoader.loadArtwork(miniCover,s.img,Ui.dp(this,84),key,()->{
                PlayerService live=PlayerService.instance;
                Song current=live==null?savedSong:live.currentSong();
                return !isFinishing()&&!isDestroyed()&&generation==miniArtGeneration&&current!=null&&
                    key.equals(current.key())&&url.equals(current.img);
            },null);
        }
    }

    public void showError(String title, String msg) {
        if (isFinishing()) return;
        MusicDialog.neutral(this)
                .setTitle(title)
                .setMessage(msg == null ? "" : msg)
                .setPositiveButton("知道了", null)
                .show();
    }

    public void addSongDialog(final Song song) {
        if (song == null) return;
        if (!Prefs.loggedIn() && AutoLogin.canAutoLogin()) {
            App.toast("正在自动登录内置账号…");
            App.bg(() -> {
                try {
                    AutoLogin.ensureTokenBlocking();
                    App.ui(() -> addSongDialogInternal(song));
                } catch (Exception e) {
                    App.ui(() -> showGuestSongDialog(song));
                }
            });
            return;
        }
        addSongDialogInternal(song);
    }

    private void addSongDialogInternal(final Song song) {
        if (!Prefs.loggedIn()) {
            showGuestSongDialog(song);
            return;
        }
        App.ui(() -> App.toast("正在读取歌单…"));
        App.bg(() -> {
            try {
                JSONObject d = ListStore.normalize(Api.getLists());
                ListStore.data = d;
            } catch (Throwable ignored) {
            }
            App.ui(() -> showAddDialogWith(song));
        });
    }

    private void showGuestSongDialog(final Song song) {
        if (isFinishing()) return;
        new MusicDialog(this)
                .setTitle(song.name + (song.singer.isEmpty() ? "" : " - " + song.singer))
                .setItems(new String[]{"⬇ 下载歌曲 / 歌词…", "登录后添加到歌单…"}, (d, which) -> {
                    if (which == 0) Downloader.showDialog(this, song, Prefs.quality());
                    else switchTab(4);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showAddDialogWith(final Song song) {
        if (isFinishing()) return;
        JSONObject d = ListStore.normalize(ListStore.data);
        List<String> names = new ArrayList<>();
        final List<String> ids = new ArrayList<>();
        names.add("⬇ 下载歌曲 / 歌词…");
        ids.add("__download__");
        names.add("我的收藏 ♥");
        ids.add("love");
        names.add("播放记录");
        ids.add("default");
        JSONArray ul = d.optJSONArray("userList");
        if (ul != null) {
            for (int i = 0; i < ul.length(); i++) {
                JSONObject o = ul.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                if (id.isEmpty()) continue;
                JSONArray list = o.optJSONArray("list");
                names.add(o.optString("name", "歌单") + " (" + (list == null ? 0 : list.length()) + ")");
                ids.add(id);
            }
        }
        names.add("＋ 新建歌单…");
        ids.add("__new__");
        final String[] arr = names.toArray(new String[0]);
        new MusicDialog(this)
                .setTitle("歌曲操作 · " + song.name)
                .setItems(arr, (dialog, which) -> {
                    String id = ids.get(which);
                    if ("__download__".equals(id)) {
                        Downloader.showDialog(this, song, Prefs.quality());
                    } else if ("__new__".equals(id)) {
                        promptNewList(song);
                    } else {
                        ListStore.addSong(id, song, (ok, msg) -> {
                            if (ok) App.toast("已添加到「" + ListStore.listName(ListStore.data, id) + "」");
                            else App.toast(msg);
                        });
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    private void promptNewList(final Song song) {
        final EditText et = Ui.edit(this, "请输入歌单名称");
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        FrameLayout wrap = new FrameLayout(this);
        int p = Ui.dp(this, 20);
        wrap.setPadding(p, Ui.dp(this, 8), p, 0);
        wrap.addView(et);
        new MusicDialog(this)
                .setTitle("新建歌单")
                .setView(wrap)
                .setPositiveButton("创建并添加", (d, w) -> {
                    String name = et.getText().toString().trim();
                    ListStore.createListAndAdd(name, song, (ok, msg, listId) -> {
                        if (ok) App.toast("已创建「" + name + "」并添加歌曲");
                        else App.toast(msg.isEmpty() ? "创建失败" : msg);
                    });
                })
                .setNegativeButton("取消", null)
                .show();
    }
}

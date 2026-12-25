package com.ttmusic.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class ListDetailActivity extends Activity {
    private String listId;
    private String listName;
    private final List<Song> songs = new ArrayList<>();
    private SongAdapter adapter;
    private TextView status;
    private TextView titleView;
    private TextView playAll;
    private android.widget.ImageView headerArt;
    private LinearLayout rootLayout;
    private ListView visibleList;
    private String headerArtUrl;
    private boolean loading = false;

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            updatePlaying();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.palette(this);
        SystemSkin.glassWindow(this);
        listId = getIntent().getStringExtra("listId");
        listName = getIntent().getStringExtra("listName");
        if (listId == null) listId = "love";
        if (listName == null) listName = "歌单";

        LinearLayout root = new LinearLayout(this);rootLayout=root;
        root.setOrientation(LinearLayout.VERTICAL);
        Ui.scene(root);
        SystemSkin.glassInsets(this,root,Ui.pageGutter(this),Ui.pageTop(this),Ui.pageGutter(this),0,false);

        LinearLayout top = Ui.actionBar(this);
        TextView back = Ui.navBack(this,"返回上一页");
        back.setOnClickListener(v -> finish());
        top.addView(back);
        playAll = Ui.button(this, "\u64ad\u653e\u5168\u90e8", true);
        playAll.setOnClickListener(v -> {
            if (songs.isEmpty()) {
                App.toast("\u5217\u8868\u4e3a\u7a7a");
                return;
            }
            PlayerService.playQueue(this, new ArrayList<>(songs), 0);
        });
        {
            // A quiet back action followed by a content-led playlist header.
            root.addView(top);
            LinearLayout hero=Ui.row(this);hero.setGravity(Gravity.CENTER_VERTICAL);
            hero.setPadding(0,Ui.dp(this,16),0,Ui.dp(this,16));
            headerArt=LibraryChrome.art(this,getResources().getConfiguration().screenWidthDp<340?86:108);
            hero.addView(headerArt);
            LinearLayout words=Ui.col(this);LinearLayout.LayoutParams textLp=Ui.lp(0,-2,1);textLp.leftMargin=Ui.dp(this,16);
            hero.addView(words,textLp);
            titleView=Ui.tv(this,listName,24,Ui.TEXT,true);titleView.setMaxLines(2);
            titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);if(Build.VERSION.SDK_INT>=28)titleView.setAccessibilityHeading(true);
            words.addView(titleView,Ui.match());
            Ui.actionGlyph(playAll,"play",false);
            playAll.setEnabled(false);
            LinearLayout.LayoutParams actionLp=Ui.lp(-2,-2);actionLp.topMargin=Ui.dp(this,8);
            words.addView(playAll,actionLp);
            root.addView(hero,Ui.match());
            updateHeader();
        }

        status = Ui.tv(this, "正在加载…", 14, Ui.MUTED, false);
        status.setPadding(0, Ui.dp(this,8), 0, Ui.dp(this,8));
        root.addView(status);

        ListView listView = new ListView(this);visibleList=listView;
        LibraryChrome.list(listView);
        listView.setPadding(0,Ui.dp(this,8),0,Ui.dp(this,24));
        listView.setClipToPadding(false);
        adapter = new SongAdapter(this, new SongAdapter.Callback() {
            @Override
            public void onPlay(int position, Song song) {
                PlayerService.playQueue(ListDetailActivity.this, new ArrayList<>(adapter.getItems()), position);
            }

            @Override
            public void onAdd(int position, Song song) {
            }

            @Override
            public void onLongPress(int position, Song song) {
                confirmRemove(song);
            }
        });
        adapter.setShowAdd(false);
        listView.setAdapter(adapter);
        root.addView(listView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,oright,ob)->{
            if(r-l!=oright-ol && r-l>0)reflowHeader();
        });
        setContentView(root);
        AlbumTheme.attach(this,root);
        load();
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        SystemSkin.glassWindow(this);
        if(rootLayout!=null) {
            SystemSkin.glassInsets(this,rootLayout,Ui.pageGutter(this),Ui.pageTop(this),Ui.pageGutter(this),0,false);
            rootLayout.requestApplyInsets();
            rootLayout.post(this::reflowHeader);
        }
    }
    private void reflowHeader() {
        if(rootLayout==null||headerArt==null)return;
        int width=rootLayout.getWidth()>0?Math.round((rootLayout.getWidth()-rootLayout.getPaddingLeft()-rootLayout.getPaddingRight())/getResources().getDisplayMetrics().density):getResources().getConfiguration().screenWidthDp;
        int size=Ui.dp(this,width<340?86:108);
        ViewGroup.LayoutParams lp=headerArt.getLayoutParams();if(lp.width!=size||lp.height!=size){lp.width=size;lp.height=size;headerArt.setLayoutParams(lp);}
        headerArt.setVisibility(CarUi.isEnabled(this)&&width<300?android.view.View.GONE:android.view.View.VISIBLE);
        if(adapter!=null)adapter.notifyDataSetChanged();
    }

    private void load() {
        if (loading) return;
        loading = true;
        if (Prefs.loggedIn() && ListStore.data != null) {
            // 先用缓存立即渲染，再后台刷新
            applyData(ListStore.data);
        }
        if (!Prefs.loggedIn()) {
            loading = false;
            status.setText("请先在「我的」页面登录 Yin-Music 账号");
            return;
        }
        final String id = listId;
        App.bg(() -> {
            List<Song> list = null;
            String name = null;
            String err = null;
            try {
                JSONObject d = ListStore.normalize(Api.getLists());
                ListStore.data = d;
                name = ListStore.listName(d, id);
                JSONArray arr = ListStore.arr(d, id);
                list = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null) list.add(new Song(o));
                }
            } catch (Exception e) {
                err = App.errMsg(e);
            }
            final List<Song> flist = list;
            final String fname = name;
            final String ferr = err;
            App.ui(() -> {
                loading = false;
                if (isFinishing()) return;
                if (flist == null) {
                    status.setText("加载失败：" + ferr);
                    return;
                }
                if (fname != null && !fname.isEmpty()) {
                    listName = fname;
                    titleView.setText(fname);
                }
                songs.clear();
                songs.addAll(flist);
                adapter.setItems(songs);
                updateHeader();
                updatePlaying();
                status.setText(songs.isEmpty() ? "列表为空 · 去搜索歌曲，点歌曲菜单添加" : "共 " + songs.size() + " 首 · 点击播放，长按可移除");
            });
        });
    }

    private void applyData(JSONObject d) {
        JSONArray arr = ListStore.arr(d, listId);
        List<Song> tmp = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) tmp.add(new Song(o));
        }
        songs.clear();
        songs.addAll(tmp);
        adapter.setItems(songs);
        updateHeader();
        status.setText(songs.isEmpty() ? "列表为空 · 去搜索歌曲，点歌曲菜单添加" : "共 " + songs.size() + " 首 · 点击播放，长按可移除");
    }

    private void updateHeader() {
        if(headerArt==null)return;
        playAll.setEnabled(!songs.isEmpty());
        Song coverSong=null;String image="";
        for(Song song:songs)if(!song.img.isEmpty()){coverSong=song;image=song.img;break;}
        String artKey=listName+"|"+image;
        if(!artKey.equals(headerArtUrl)){
            headerArtUrl=artKey;
            headerArt.setTag(R.drawable.ic_note,listName);
            ImageLoader.loadSong(headerArt,coverSong,Ui.dp(this,216));
        }
    }
    private void updatePlaying() {
        PlayerService svc = PlayerService.instance;
        Song cur = svc == null ? null : svc.currentSong();
        adapter.setPlayingKey(cur == null ? "" : cur.key());
    }

    private void confirmRemove(final Song song) {
        final String id = listId;
        MusicDialog.danger(this)
                .setTitle("移出列表")
                .setMessage("将「" + song.name + "」从「" + listName + "」中移除？")
                .setPositiveButton("移除", (d, w) -> ListStore.removeSong(id, song.key(), (ok, msg) -> {
                    if (ok) {
                        App.toast("已移除");
                        songs.remove(song);
                        adapter.setItems(songs);
                updateHeader();
                        status.setText(songs.isEmpty() ? "列表为空 · 去搜索歌曲，点歌曲菜单添加" : "共 " + songs.size() + " 首 · 点击播放，长按可移除");
                    } else {
                        App.toast("移除失败：" + msg);
                    }
                }))
                .setNegativeButton("取消", null)
                .show();
    }

    @Override
    protected void onStart() {
        super.onStart();
        IntentFilter f = new IntentFilter(PlayerService.ACTION_STATE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(stateReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(stateReceiver, f);
    }

    @Override
    protected void onStop() {
        try {
            unregisterReceiver(stateReceiver);
        } catch (Throwable ignored) {
        }
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updatePlaying();
    }
}




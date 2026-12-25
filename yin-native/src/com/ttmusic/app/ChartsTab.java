package com.ttmusic.app;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class ChartsTab extends Tab {
    private final List<TextView> sourceChips = new ArrayList<>();
    private final LinearLayout boardBox;
    private final HorizontalScrollView srcScroll;
    private final ScrollView boardScroll;
    private final TextView backToCharts;
    private final LinearLayout chartHeader;
    private final TextView chartTitle,playPage;
    private final List<String[]> boards = new ArrayList<>();
    private final TextView status;
    private final TextView footer;
    private final ListView listView;
    private final SongAdapter adapter;

    private String source = "tx";
    private String currentBangId = null;
    private String currentBoardName = "";
    private int page = 1;
    private int total = 0;
    private boolean loadingBoards = false;
    private boolean loadingSongs = false;
    private boolean hasMore = false;
    private int boardGen = 0;
    private int songGen = 0;

    public ChartsTab(MainActivity a) {
        super(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        Ui.pageClear(box);
        box.setPadding(Ui.pageGutter(a),Ui.pageTop(a),Ui.pageGutter(a),0);

        LibraryChrome.title(box, "YIN-MUSIC / CHARTS", "排行榜");

        // 平台选择
        srcScroll = new HorizontalScrollView(a);
        srcScroll.setHorizontalScrollBarEnabled(CarUi.isEnabled(a));
        srcScroll.setFillViewport(!CarUi.isEnabled(a) && a.contentWidthDp()<600);
        LinearLayout srcRow = new PlatformTabs(a);
        srcRow.setPadding(0,0,0,Ui.dp(a,6));
        for (int i = 0; i < Api.SOURCE_CODES.length; i++) {
            final String code = Api.SOURCE_CODES[i];
            TextView chip = PlatformTabs.label(a, Api.SOURCE_LABELS[i], code.equals(source));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.weight = 1;
            chip.setOnClickListener(v -> {
                if (code.equals(source)) return;
                source = code;
                styleSourceChips();
                loadBoards();
            });
            srcRow.addView(chip, lp);
            sourceChips.add(chip);
        }
        srcScroll.addView(srcRow);
        box.addView(srcScroll);

        backToCharts = Ui.navBackText(a,"返回榜单");
        backToCharts.setOnClickListener(v -> showGrid());
        box.addView(backToCharts, Ui.lp(-2, -2));
        chartHeader=Ui.row(a);chartHeader.setGravity(Gravity.CENTER_VERTICAL);
        chartHeader.setPadding(0,Ui.dp(a,4),0,Ui.dp(a,8));
        chartTitle=Ui.tv(a,"",24,Ui.TEXT,true);chartTitle.setMaxLines(2);
        chartTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        chartHeader.addView(chartTitle,Ui.lp(0,-2,1));
        playPage=Ui.button(a,"\u64ad\u653e\u5df2\u52a0\u8f7d",true);Ui.actionGlyph(playPage,"play",false);
        playPage.setOnClickListener(v->{if(adapterRef().getCount()>0)a.playSongs(new ArrayList<>(adapterRef().getItems()),0);});
        playPage.setEnabled(false);
        chartHeader.addView(playPage,Ui.lp(-2,-2));chartHeader.setVisibility(View.GONE);
        box.addView(chartHeader,Ui.match());
        boardScroll = new ScrollView(a);
        LibraryChrome.group(boardScroll);
        boardScroll.setFillViewport(true);
        boardScroll.setVerticalScrollBarEnabled(false);
        boardBox = Ui.col(a);
        boardBox.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 12));
        boardScroll.addView(boardBox);

        status = Ui.tv(a, "选择平台查看热门榜单", 14, Ui.MUTED, false);
        status.setPadding(0, Ui.dp(a,8), 0, Ui.dp(a,8));
        box.addView(status);

        listView = new ListView(a);
        LibraryChrome.list(listView);
        footer = Ui.action(a,"加载更多",ActionColors.Role.TERTIARY,true);
        footer.setGravity(Gravity.CENTER);
        AlbumTheme.trackListExtra(footer);
        footer.setPadding(0, Ui.dp(a, 16), 0, Ui.dp(a, 20));
        footer.setVisibility(View.GONE);
        footer.setOnClickListener(v -> {
            if (!loadingSongs && hasMore && currentBangId != null) {
                page++;
                loadSongs(false);
            }
        });
        listView.addFooterView(footer, null, false);
        adapter = new SongAdapter(a, new SongAdapter.Callback() {
            @Override
            public void onPlay(int position, Song song) {
                a.playSongs(new ArrayList<>(adapter.getItems()), position);
            }

            @Override
            public void onAdd(int position, Song song) {
                a.addSongDialog(song);
            }

            @Override
            public void onLongPress(int position, Song song) {
                a.addSongDialog(song);
            }
        });
        adapter.setRanked(true);
        listView.setAdapter(adapter);
        box.addView(listView, Ui.matchWeight(1));
        box.addView(boardScroll, Ui.matchWeight(1));
        showGrid();

        root = box;
    }

    private void styleSourceChips() {
        for (int i = 0; i < sourceChips.size(); i++) {
            PlatformTabs.select(sourceChips.get(i), Api.SOURCE_CODES[i].equals(source));
        }
    }

    @Override
    public void onShow() {
        adapter.setPlayingKey(currentKey());
        if (boards.isEmpty() && !loadingBoards) loadBoards();
    }

    private SongAdapter adapterRef(){return adapter;}
    void refreshPlaying() { adapter.setPlayingKey(currentKey()); }

    private String currentKey() {
        PlayerService svc = PlayerService.instance;
        Song cur = svc == null ? null : svc.currentSong();
        return cur == null ? "" : cur.key();
    }

    private void loadBoards() {
        final int myGen = ++boardGen;
        songGen++;
        loadingBoards = true;
        loadingSongs = false;
        currentBangId = null;
        boards.clear();
        boardBox.removeAllViews();
        showGrid();
        adapter.setItems(new ArrayList<>());
        footer.setVisibility(View.GONE);
        status.setText("正在加载榜单…");
        final String src = source;
        App.bg(() -> {
            List<String[]> list = new ArrayList<>();
            String err = null;
            try {
                JSONObject o = Api.leaderboardBoards(src);
                JSONArray arr = o.optJSONArray("list");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject b = arr.optJSONObject(i);
                        if (b == null) continue;
                        String id = b.optString("bangid", b.optString("id", ""));
                        if (id.isEmpty()) continue;
                        list.add(new String[]{id, b.optString("name", "榜单")});
                    }
                }
            } catch (Exception e) {
                err = App.errMsg(e);
            }
            final List<String[]> flist = list;
            final String ferr = err;
            App.ui(() -> {
                if (myGen != boardGen || a.isFinishing()) return;
                loadingBoards = false;
                boards.clear();
                boards.addAll(flist);
                boardBox.removeAllViews();
                if (boards.isEmpty()) {
                    boardBox.addView(LibraryChrome.state(a,"\u6682\u65f6\u6ca1\u6709\u699c\u5355",ferr!=null?"\u52a0\u8f7d\u5931\u8d25\uff0c\u53ef\u91cd\u8bd5\u6216\u5207\u6362\u97f3\u6e90\u3002":"\u5f53\u524d\u97f3\u6e90\u6682\u672a\u63d0\u4f9b\u699c\u5355\u3002",ferr!=null?"\u91cd\u8bd5":null,this::loadBoards),Ui.match());
                    status.setText(ferr != null ? "加载榜单失败：" + ferr : "该平台暂无榜单");
                    return;
                }
                status.setVisibility(View.GONE);
                renderGrid();
            });
        });
    }

    private void showGrid() {
        ++songGen;
        currentBangId = null;
        loadingSongs = false;
        listView.setVisibility(View.GONE);
        backToCharts.setVisibility(View.GONE);
        chartHeader.setVisibility(View.GONE);
        srcScroll.setVisibility(View.VISIBLE);
        boardScroll.setVisibility(View.VISIBLE);
        status.setVisibility(boards.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @Override public boolean onBack() {
        if (currentBangId==null) return false;
        showGrid();
        return true;
    }

    void resize() {
        srcScroll.setFillViewport(!CarUi.isEnabled(a)&&a.contentWidthDp()<600);srcScroll.requestLayout();
        if (!boards.isEmpty()) boardBox.post(this::renderGrid);
    }
    private void renderGrid() {
        boardBox.removeAllViews();


            boardBox.setPadding(0,Ui.dp(a,8),0,Ui.dp(a,8));
            for(int i=0;i<boards.size();i++) {
                String[] board=boards.get(i);
                LinearLayout row=Ui.row(a);row.setPadding(Ui.dp(a,16),Ui.dp(a,8),Ui.dp(a,8),Ui.dp(a,8));
                row.setMinimumHeight(Ui.dp(a,Math.max(56,Ui.target(a))));Ui.preparePillRow(row,0);
                TextView index=Ui.tv(a,String.format(java.util.Locale.ROOT,"%02d",i+1),12,Ui.MUTED,false);
                row.addView(index,Ui.lp(Ui.dp(a,36),-2));
                TextView label=Ui.tv(a,board[1],16,Ui.TEXT,true);label.setMaxLines(2);label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                row.addView(label,Ui.lp(0,-2,1));
                TextView go=Ui.icon(a,"go",null,Ui.MUTED,18);go.setBackground(null);go.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.addView(go,Ui.lp(Ui.dp(a,24),Ui.dp(a,24)));
                row.setContentDescription(board[1]);row.setOnClickListener(v->selectBoard(board[0],board[1]));
                if(i>0) boardBox.addView(LibraryChrome.divider(a));
                boardBox.addView(row,Ui.match());
            }
    }

    private void selectBoard(String bangid, String name) {
        currentBangId = bangid;
        currentBoardName = name;
        boardScroll.setVisibility(View.GONE);
        srcScroll.setVisibility(View.GONE);
        listView.setVisibility(View.VISIBLE);
        backToCharts.setVisibility(View.VISIBLE);
        chartTitle.setText(name);
        chartHeader.setVisibility(View.VISIBLE);
        status.setVisibility(View.VISIBLE);
        loadSongs(true);
        listView.setSelection(0);
    }

    private void loadSongs(final boolean reset) {
        if (currentBangId == null) return;
        if (loadingSongs) return;
        if (reset) {
            page = 1;
            hasMore = false;
            adapter.setItems(new ArrayList<>());
        }
        final int myGen = ++songGen;
        final String src = source;
        final String bang = currentBangId;
        final int pg = page;
        loadingSongs = true;
        playPage.setEnabled(adapter.getCount()>0);
        status.setText("正在加载「" + currentBoardName + "」…");
        updateFooter();
        App.bg(() -> {
            JSONArray arr = null;
            int tot = 0;
            String err = null;
            try {
                JSONObject o = Api.leaderboardList(src, bang, pg);
                arr = o.optJSONArray("list");
                tot = o.optInt("total", 0);
            } catch (Exception e) {
                err = App.errMsg(e);
            }
            final JSONArray farr = arr;
            final int ftot = tot;
            final String ferr = err;
            App.ui(() -> {
                if (myGen != songGen || a.isFinishing()) return;
                loadingSongs = false;
                List<Song> songs = new ArrayList<>();
                if (farr != null) {
                    for (int i = 0; i < farr.length(); i++) {
                        JSONObject o = farr.optJSONObject(i);
                        if (o != null) songs.add(new Song(o));
                    }
                }
                total = ftot;
                if (reset) adapter.setItems(songs);
                else adapter.append(songs);
                int count = adapter.getCount();
                playPage.setEnabled(count>0);
                hasMore = farr != null && farr.length() >= 20 && (total <= 0 || count < total);
                if (count == 0) {
                    status.setText(ferr != null ? "加载失败：" + ferr : "该榜单暂无歌曲");
                } else {
                    status.setText(currentBoardName + " · 共 " + (total > 0 ? total : count) + " 首"
                            + (ferr != null ? " · " + ferr : ""));
                }
                adapter.setPlayingKey(currentKey());
                updateFooter();
            });
        });
    }

    private void updateFooter() {
        footer.setVisibility(hasMore ? View.VISIBLE : View.GONE);
        footer.setText(loadingSongs ? "加载中…" : "加载更多");
    }
}






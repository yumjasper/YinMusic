package com.ttmusic.app;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class PlaylistsTab extends Tab {
    private final List<TextView> sourceChips = new ArrayList<>();
    private final TextView sortMenu,tagMenu;
    private final LinearLayout filterLine, searchLine, compactLine;

    private void choose(boolean category) {
        List<String[]> entries=category ? tags : sorts;
        if(entries.isEmpty()) return;
        int active=0;
        String[] labels=new String[entries.size()];
        for(int i=0;i<labels.length;i++) {
            labels[i]=entries.get(i)[1];
            if(entries.get(i)[0].equals(category?currentTagId:currentSortId)) active=i;
        }
        final int generation=tagGen;
        new MusicDialog(a).setTitle(category?"歌单分类":"排序方式")
            .setSingleChoiceItems(labels,active,(dialog,which)->{
                dialog.dismiss();
                if(generation!=tagGen) return;
                if(category) currentTagId=tags.get(which)[0];
                else currentSortId=sorts.get(which)[0];
                searchMode=false;
                searchText="";
                searchInput.setText("");
                setFilters();
                loadLists(true);
            }).setNegativeButton("取消",null).show();
    }
    private final LinearLayout filtersBox;
    private HorizontalScrollView sourceScroll;

    void resize() {
        int available=a.contentWidthDp(); boolean alongside=available>=700;
        if(sourceScroll!=null){sourceScroll.setFillViewport(!CarUi.isEnabled(a)&&available<600);sourceScroll.requestLayout();}
        if(detailCover!=null){int size=Ui.dp(a,available<340?86:108);detailCover.setLayoutParams(Ui.lp(size,size));detailCover.setVisibility(CarUi.isEnabled(a)&&available<320?View.GONE:View.VISIBLE);}
        compactLine.setOrientation(alongside?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        searchLine.setLayoutParams(alongside?Ui.lp(0,-2,1):Ui.match());
        LinearLayout.LayoutParams lp=alongside?Ui.lp(0,-2,1):Ui.match();
        if (alongside) lp.leftMargin=Ui.dp(a,10);
        filterLine.setLayoutParams(lp);
        filterLine.setPadding(0,alongside?0:Ui.dp(a,8),0,0);
        Ui.setVisible(filterLine,!tags.isEmpty());
    }
    private EditText searchInput;
    private final FrameLayout contentBox;

    private final LinearLayout listMode;
    private final TextView listStatus;
    private final TextView listFooter;
    private final ListView playlistView;
    private final PlaylistAdapter playlistAdapter;

    private final LinearLayout detailMode;
    private final TextView detailTitle;
    private final android.widget.ImageView detailCover;
    private final LinearLayout detailEmpty;
    private final TextView detailMeta;
    private final TextView detailDesc;
    private final TextView detailStatus;
    private final TextView detailPlayAll;
    private final ListView detailListView;
    private SongAdapter detailAdapter;

    private final List<String[]> tags = new ArrayList<>();
    private final List<String[]> sorts = new ArrayList<>();

    private String source = "tx";
    private String currentTagId = "";
    private String currentSortId = "5";
    private boolean searchMode = false;
    private String searchText = "";
    private int page = 1;
    private int total = 0;
    private boolean loadingList = false;
    private boolean loadingTags = false;
    private boolean hasMore = false;
    private boolean listFailed = false;
    private int tagGen = 0;
    private int listGen = 0;
    private int detailGen = 0;

    public PlaylistsTab(MainActivity a) {
        super(a);
        LinearLayout rootBox = new LinearLayout(a);
        rootBox.setOrientation(LinearLayout.VERTICAL);
        Ui.pageClear(rootBox);
        rootBox.setPadding(Ui.pageGutter(a),Ui.pageTop(a),Ui.pageGutter(a),0);

        filtersBox = new LinearLayout(a);
        filtersBox.setOrientation(LinearLayout.VERTICAL);
        filtersBox.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LibraryChrome.title(filtersBox, "YIN-MUSIC / PLAYLISTS", "歌单广场");

        // 平台
        HorizontalScrollView srcScroll = new HorizontalScrollView(a); sourceScroll=srcScroll;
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
                searchMode = false;
                searchText = "";
                searchInput.setText("");
                loadTags();
            });
            srcRow.addView(chip, lp);
            sourceChips.add(chip);
        }
        srcScroll.addView(srcRow);
        filtersBox.addView(srcScroll);

        // 搜索歌单
        compactLine=Ui.row(a);
        LinearLayout searchRow = searchLine = Ui.row(a);
        searchInput = Ui.edit(a, "搜索歌单");
        searchInput.setSingleLine(true);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        TextView searchBtn=Ui.searchBar(searchRow,searchInput);
        filtersBox.addView(compactLine);
        compactLine.addView(searchRow);
        searchBtn.setOnClickListener(v -> {
            String q = searchInput.getText().toString().trim();
            if (q.isEmpty()) {
                App.toast("请输入歌单关键词");
                return;
            }
            searchMode = true;
            searchText = q;
            a.hideKeyboard();
            loadLists(true);
        });
        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                String q = searchInput.getText().toString().trim();
                if (!q.isEmpty()) {
                    searchMode = true;
                    searchText = q;
                    a.hideKeyboard();
                    loadLists(true);
                }
                return true;
            }
            return false;
        });

        filterLine=Ui.row(a);
        tagMenu=filterButton("分类","down",true);
        sortMenu=filterButton("排序","sort",false);
        tagMenu.setOnClickListener(v->choose(true));
        sortMenu.setOnClickListener(v->choose(false));
        filterLine.addView(tagMenu,Ui.lp(-2,-2));
        filterLine.addView(new View(a),Ui.lp(0,1,1));
        filterLine.addView(sortMenu,Ui.lp(-2,-2));
        compactLine.addView(filterLine);
        rootBox.addView(filtersBox,Ui.match());
        resize();

        contentBox = new FrameLayout(a);
        rootBox.addView(contentBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---------------- 列表模式 ----------------
        listMode = new LinearLayout(a);
        listMode.setOrientation(LinearLayout.VERTICAL);
        listStatus = Ui.tv(a, "选择分类浏览精选歌单", 14, Ui.MUTED, false);
        listStatus.setPadding(0, Ui.dp(a,8), 0, Ui.dp(a,8));
        listMode.addView(listStatus);
        listStatus.setOnClickListener(v -> { if (!loadingList && listFailed) loadLists(page == 1); });

        playlistView = new ListView(a);
        LibraryChrome.list(playlistView);
        listFooter = Ui.action(a,"加载更多",ActionColors.Role.TERTIARY,true);
        listFooter.setGravity(Gravity.CENTER);
        AlbumTheme.trackListExtra(listFooter);
        listFooter.setPadding(0, Ui.dp(a, 16), 0, Ui.dp(a, 20));
        listFooter.setVisibility(View.GONE);
        listFooter.setOnClickListener(v -> {
            if (loadingList) return;
            if (listFailed) { loadLists(page == 1); return; }
            if (hasMore) { page++; loadLists(false); }
        });
        playlistView.addFooterView(listFooter, null, false);
        playlistAdapter = new PlaylistAdapter(a, this::openDetail);
        playlistView.setAdapter(playlistAdapter);
        listMode.addView(playlistView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---------------- 详情模式 ----------------
        detailMode = new LinearLayout(a);
        detailMode.setOrientation(LinearLayout.VERTICAL);
        detailMode.setVisibility(View.GONE);

        TextView backBtn = Ui.navBackText(a,"返回歌单列表");
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        backLp.topMargin = Ui.dp(a, 2);
        detailMode.addView(backBtn, backLp);
        backBtn.setOnClickListener(v -> closeDetail());

        LinearLayout detailHeader = Ui.col(a);
        detailHeader.setPadding(Ui.dp(a,16),Ui.dp(a,16),Ui.dp(a,16),Ui.dp(a,16));
        detailCover=LibraryChrome.art(a,a.getResources().getConfiguration().screenWidthDp<340?86:108);
        LinearLayout heroText=Ui.col(a);
        {
            LinearLayout hero=Ui.row(a);hero.setGravity(Gravity.CENTER_VERTICAL);
            hero.addView(detailCover);
            LinearLayout.LayoutParams wordsLp=Ui.lp(0,-2,1);wordsLp.leftMargin=Ui.dp(a,16);
            hero.addView(heroText,wordsLp);
            detailHeader.addView(hero,Ui.match());
        }
        detailTitle = Ui.tv(a, "", 24, Ui.TEXT, true);
        detailTitle.setPadding(0, Ui.dp(a,0), 0, 0);
        detailTitle.setMaxLines(2);
        detailTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heroText.addView(detailTitle);
        detailMeta = Ui.tv(a, "", 13, Ui.MUTED, false);
        detailMeta.setPadding(0, Ui.dp(a,8), 0, 0);
        detailMeta.setMaxLines(2);
        heroText.addView(detailMeta);
        detailDesc = Ui.tv(a, "", 13, Ui.MUTED, false);
        detailDesc.setPadding(0, Ui.dp(a,8), 0, 0);
        detailDesc.setMaxLines(3);
        detailDesc.setEllipsize(android.text.TextUtils.TruncateAt.END);
        detailHeader.addView(detailDesc);

        LinearLayout actionRow = Ui.row(a);
        actionRow.setPadding(0, Ui.dp(a,16), 0, Ui.dp(a,8));
        detailPlayAll = Ui.button(a, "播放全部", true);
        Ui.actionGlyph(detailPlayAll,"play",false);
        actionRow.addView(detailPlayAll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        detailStatus = Ui.tv(a, "", 14, Ui.MUTED, false);
        LinearLayout.LayoutParams dslp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        dslp.leftMargin = Ui.dp(a,16);
        actionRow.addView(detailStatus, dslp);
        detailHeader.addView(actionRow);
        detailEmpty=Ui.col(a);detailEmpty.setVisibility(View.GONE);detailHeader.addView(detailEmpty,Ui.match());
        detailPlayAll.setOnClickListener(v -> {
            List<Song> songs = new ArrayList<>(detailAdapter.getItems());
            if (songs.isEmpty()) {
                App.toast("歌单暂时没有可播放的歌曲");
                return;
            }
            a.playSongs(songs, 0);
        });

        detailListView = new ListView(a);
        LibraryChrome.list(detailListView);
        detailAdapter = new SongAdapter(a, new SongAdapter.Callback() {
            @Override
            public void onPlay(int position, Song song) {
                a.playSongs(new ArrayList<>(detailAdapter.getItems()), position);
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
        AlbumTheme.trackListExtra(detailHeader);
        detailListView.addHeaderView(detailHeader,null,false);
        detailListView.setAdapter(detailAdapter);
        detailMode.addView(detailListView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        contentBox.addView(listMode, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        contentBox.addView(detailMode, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root = rootBox;
    }

    public boolean isInDetail() {
        return detailMode != null && detailMode.getVisibility() == View.VISIBLE;
    }

    @Override
    public boolean onBack() {
        if (isInDetail()) {
            closeDetail();
            return true;
        }
        return false;
    }

    private void closeDetail() {
        detailGen++;
        detailMode.setVisibility(View.GONE);
        listMode.setVisibility(View.VISIBLE);
        filtersBox.setVisibility(View.VISIBLE);
    }

    private void styleSourceChips() {
        for (int i = 0; i < sourceChips.size(); i++) {
            PlatformTabs.select(sourceChips.get(i), Api.SOURCE_CODES[i].equals(source));
        }
    }

    @Override
    public void onShow() {
        detailAdapter.setPlayingKey(currentKey());
        if (tags.isEmpty() && !loadingTags) loadTags();
    }

    void refreshPlaying() { detailAdapter.setPlayingKey(currentKey()); }

    private String currentKey() {
        PlayerService svc = PlayerService.instance;
        Song cur = svc == null ? null : svc.currentSong();
        return cur == null ? "" : cur.key();
    }

    private void loadTags() {
        final int myGen = ++tagGen;
        listGen++;
        loadingList = false;
        loadingTags = true;
        tags.clear();
        filterLine.setVisibility(View.GONE);
        sorts.clear();
        playlistAdapter.clear();
        hasMore = false;
        listFailed = false;
        listFooter.setVisibility(View.GONE);
        listStatus.setVisibility(View.VISIBLE);
        listStatus.setText("正在加载分类…");
        final String src = source;
        App.bg(() -> {
            List<String[]> ftags = new ArrayList<>();
            List<String[]> fsorts = new ArrayList<>();
            String err = null;
            try {
                JSONObject o = Api.songListTags(src);
                JSONArray arr = o.optJSONArray("tags");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject g = arr.optJSONObject(i);
                        if (g == null) continue;
                        JSONArray list = g.optJSONArray("list");
                        if (list == null) continue;
                        for (int j = 0; j < list.length(); j++) {
                            JSONObject t = list.optJSONObject(j);
                            if (t == null) continue;
                            String id = t.optString("id", "");
                            String name = t.optString("name", "");
                            if (!id.isEmpty() && !name.isEmpty()) ftags.add(new String[]{id, name});
                        }
                    }
                }
                JSONArray sarr = o.optJSONArray("sortList");
                if (sarr != null) {
                    for (int i = 0; i < sarr.length(); i++) {
                        JSONObject s = sarr.optJSONObject(i);
                        if (s == null) continue;
                        String id = s.optString("id", "");
                        String name = s.optString("name", "");
                        if (!id.isEmpty()) fsorts.add(new String[]{id, name});
                    }
                }
            } catch (Exception e) {
                err = App.errMsg(e);
            }
            final List<String[]> fTags = ftags;
            final List<String[]> fSorts = fsorts;
            final String ferr = err;
            App.ui(() -> {
                if (myGen != tagGen || a.isFinishing()) return;
                loadingTags = false;
                tags.clear();
                tags.addAll(fTags);
                sorts.clear();
                sorts.addAll(fSorts);
                if (sorts.isEmpty()) {
                    sorts.add(new String[]{"5", "最热"});
                    sorts.add(new String[]{"2", "最新"});
                }
                if (tags.isEmpty()) {
                    listStatus.setText(ferr != null ? "加载失败：" + ferr : "该平台暂不支持歌单分类，可尝试切换其他平台");
                    return;
                }
                resize();
                currentSortId = sorts.get(0)[0];
                currentTagId = tags.get(0)[0];
                setFilters();
                loadLists(true);
            });
        });
    }

    private TextView filterButton(String label,String icon,boolean category) {
        TextView t=Ui.tv(a,label,category?19:15,category?Ui.TEXT:Ui.MUTED,category);
        Ui.oneLine(t);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(Ui.dp(a,Ui.target(a)));
        t.setMaxWidth(Ui.dp(a,category?174:104));
        Ui.styleAction(t,category?ActionColors.Role.TERTIARY:ActionColors.Role.SUBTLE);
        t.setFocusable(true);
        if(!category){
            Ui.actionGlyph(t,icon,false);
        }
        return Motion.press(t);
    }

    private void setFilters() {
        for(String[] sort:sorts) if(currentSortId.equals(sort[0])) {
            sortMenu.setText(sort[1]);
            sortMenu.setContentDescription("排序方式，"+sort[1]);
        }
        for(String[] tag:tags) if(currentTagId.equals(tag[0])) {
            tagMenu.setText(tag[1]+"歌单");
            tagMenu.setContentDescription("分类，"+tag[1]);
            Ui.actionGlyph(tagMenu,"down",true);
        }
    }

    private void loadLists(final boolean reset) {
        if (loadingList && !reset) return;
        if (reset) {
            page = 1;
            hasMore = false;
            playlistAdapter.clear();
        }
        final int myGen = ++listGen;
        final int pg = page;
        final String src = source;
        final boolean bySearch = searchMode;
        final String kw = searchText;
        final String tagId = currentTagId;
        final String sortId = currentSortId;
        loadingList = true;
        listFailed = false;
        listStatus.setVisibility(View.VISIBLE);
        listStatus.setText(bySearch ? "正在搜索歌单「" + kw + "」…" : "正在加载歌单…");
        updateListFooter();
        App.bg(() -> {
            List<PlaylistAdapter.Item> items = new ArrayList<>();
            int tot = 0;
            String err = null;
            try {
                JSONObject o = bySearch ? Api.songListSearch(src, kw, pg) : Api.songListList(src, tagId, sortId, pg);
                JSONArray arr = o.optJSONArray("list");
                tot = o.optInt("total", 0);
                if (arr != null) items = PlaylistAdapter.parseList(arr);
            } catch (Exception e) {
                err = App.errMsg(e);
            }
            final List<PlaylistAdapter.Item> fitems = items;
            final int ftot = tot;
            final String ferr = err;
            App.ui(() -> {
                if (myGen != listGen || a.isFinishing()) return;
                loadingList = false;
                if (ferr != null) {
                    listFailed = true;
                    hasMore = false;
                    listStatus.setVisibility(View.VISIBLE);
                    listStatus.setText("音源歌单加载失败：" + ferr + "\n点击重试");
                    listFooter.setText("重试");
                    listFooter.setVisibility(View.VISIBLE);
                    return;
                }
                listFailed = false;
                total = ftot;
                if (reset) playlistAdapter.setItems(fitems);
                else playlistAdapter.append(fitems);
                int count = playlistAdapter.getCount();
                hasMore = fitems.size() >= 20 && (total <= 0 || count < total);
                if (count == 0) {
                    listStatus.setText(ferr != null ? "加载失败：" + ferr : (bySearch ? "没有找到相关歌单" : "该分类下暂无歌单"));
                } else {
                    listStatus.setVisibility(bySearch?View.VISIBLE:View.GONE);
                    if (bySearch) listStatus.setText("「"+kw+"」相关歌单 "+(total>0?total:count)+" 个");
                }
                listFooter.setVisibility(hasMore ? View.VISIBLE : View.GONE);
                listFooter.setText("加载更多");
            });
        });
    }

    private void updateListFooter() {
        listFooter.setText(loadingList ? "加载中…" : "加载更多");
    }

    private void openDetail(final PlaylistAdapter.Item item) {
        if (item == null || item.id.isEmpty()) return;
        final int myGen = ++detailGen;
        filtersBox.setVisibility(View.GONE);
        listMode.setVisibility(View.GONE);
        detailMode.setVisibility(View.VISIBLE);
        detailTitle.setText(item.name);
        {detailCover.setTag(R.drawable.ic_note,item.name);ImageLoader.load(detailCover,item.img,Ui.dp(a,216));}
        detailEmpty.removeAllViews();detailEmpty.setVisibility(View.GONE);
        StringBuilder meta = new StringBuilder();
        if (!item.author.isEmpty()) meta.append(item.author);
        if (!item.playCount.isEmpty()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append("播放 ").append(item.playCount);
        }
        String srcName = Ui.sourceName(item.source.isEmpty() ? source : item.source);
        if (!srcName.isEmpty()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append(srcName);
        }
        detailMeta.setText(meta.toString());
        detailDesc.setText(item.desc.replace("\n", " "));
        detailDesc.setVisibility(item.desc.isEmpty() ? View.GONE : View.VISIBLE);
        detailStatus.setText("正在加载歌曲…");
        detailAdapter.setItems(new ArrayList<>());
        detailPlayAll.setEnabled(false);
        final String src = item.source.isEmpty() ? source : item.source;
        final String id = item.id;
        App.bg(() -> {
            List<Song> all = new ArrayList<>();
            JSONObject loadedHead = null;
            String err = null;
            try {
                int pg = 1;
                int expected = -1;
                while (pg <= 10) {
                    JSONObject o = Api.songListDetail(src, id, pg);
                    if (pg == 1) loadedHead = o;
                    JSONArray arr = o.getJSONArray("list");
                    int declared = o.optInt("total", -1);
                    if (declared >= 0) expected = Math.max(expected, declared); // later empty pages cannot erase a previously reported total
                    if (arr.length() == 0) {
                        if (expected > all.size()) throw new PlaylistResponse.Unavailable(PlaylistResponse.DETAIL_UNAVAILABLE);
                        break;
                    }
                    for (int i = 0; i < arr.length(); i++) all.add(new Song(arr.getJSONObject(i)));
                    if (expected >= 0 && all.size() >= expected) break;
                    int limit = o.optInt("limit", -1);
                    if (expected < 0 && arr.length() < (limit > 0 ? limit : 20)) break;
                    pg++;
                }
                if (expected > all.size()) throw new PlaylistResponse.Unavailable("歌单曲目未全部返回，请重试。");
            } catch (Exception e) {
                err = App.errMsg(e);
            }
            final JSONObject safeHead = loadedHead;
            final List<Song> fall = all;
            final String ferr = err;
            App.ui(() -> {
                if (myGen != detailGen || a.isFinishing()) return;
                if (safeHead != null) {
                    String name=PlaylistResponse.humanText(safeHead,"name","title");
                    String cover=ImageLoader.artworkUrl(safeHead);
                    String desc=PlaylistResponse.humanText(safeHead,"desc","description");
                    String author=PlaylistResponse.humanText(safeHead,"author");
                    String playCount=PlaylistResponse.humanText(safeHead,"play_count","playCount");
                    if (!name.isEmpty()) detailTitle.setText(name);
                    if (!cover.isEmpty()) { detailCover.setTag(R.drawable.ic_note,detailTitle.getText().toString()); ImageLoader.load(detailCover,cover,Ui.dp(a,216)); }
                    if (!desc.isEmpty()) { detailDesc.setText(desc.replace("\n"," ")); detailDesc.setVisibility(View.VISIBLE); }
                    if (!author.isEmpty()||!playCount.isEmpty()) {
                        if (author.isEmpty()) author=item.author;
                        if (playCount.isEmpty()) playCount=item.playCount;
                        StringBuilder confirmed=new StringBuilder(author);
                        if(!playCount.isEmpty()) { if(confirmed.length()>0)confirmed.append(" · "); confirmed.append("播放 ").append(playCount); }
                        String platform=Ui.sourceName(src);
                        if(!platform.isEmpty()){ if(confirmed.length()>0)confirmed.append(" · ");confirmed.append(platform); }
                        detailMeta.setText(confirmed.toString());
                    }
                }
                detailAdapter.setItems(fall);
                detailAdapter.setPlayingKey(currentKey());
                detailPlayAll.setEnabled(!fall.isEmpty());
                detailEmpty.removeAllViews();
                detailEmpty.setVisibility((ferr != null || fall.isEmpty()) ? View.VISIBLE : View.GONE);
                if (ferr != null) {
                    detailEmpty.addView(LibraryChrome.state(a,"音源歌单详情暂不可用",
                        "未能完成加载，请重试。","重试",()->openDetail(item)),Ui.match());
                } else if (fall.isEmpty()) {
                    detailEmpty.addView(LibraryChrome.state(a,"此歌单暂无曲目",
                        "可返回列表选择其他歌单。",null,null),Ui.match());
                }
                if (fall.isEmpty()) {
                    detailStatus.setText(ferr != null ? "加载失败：" + ferr : "该歌单暂无歌曲");
                } else {
                    detailStatus.setText("共 " + fall.size() + " 首" + (ferr != null ? "（部分加载失败）" : ""));
                }
            });
        });
    }
}




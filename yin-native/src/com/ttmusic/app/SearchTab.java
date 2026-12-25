package com.ttmusic.app;

import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class SearchTab extends Tab {
    private final EditText input;
    private final android.widget.ScrollView suggestions;
    private final ViewGroup words;
    private final LinearLayout emptyShelf;
    private final HorizontalScrollView sourceScroll;

    void suggest(List<String> targets) {
        words.removeAllViews();
        int rank=0;
        for (String term:targets) {
            if(term==null||term.trim().isEmpty())continue;
            final String value=term;
            {
                LinearLayout row=Ui.row(a);
                row.setPadding(Ui.dp(a,16),Ui.dp(a,8),Ui.dp(a,8),Ui.dp(a,8));
                row.setMinimumHeight(Ui.dp(a,Ui.target(a)));
                Ui.preparePillRow(row,0);
                TextView number=Ui.tv(a,String.format(java.util.Locale.ROOT,"%02d",rank+1),13,rank<3?Ui.TEXT:Ui.MUTED,true);
                row.addView(number,Ui.lp(Ui.dp(a,36),-2));
                TextView name=Ui.tv(a,value,16,Ui.TEXT,true);
                name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(name,Ui.lp(0,-2,1));
                TextView arrow=Ui.icon(a,"go",null,Ui.MUTED,17);
                arrow.setBackground(null);arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.addView(arrow,Ui.lp(Ui.dp(a,30),Ui.dp(a,36)));
                row.setContentDescription(value);
                row.setOnClickListener(v -> {a.hideKeyboard();searchFor(value);});
                if(rank>0)words.addView(LibraryChrome.divider(a));
                words.addView(row,new ViewGroup.LayoutParams(-1,-2));
            }
            if(++rank>=16)break;
        }
        if(rank==0&&lastQuery.isEmpty())words.addView(LibraryChrome.state(a,"\u641c\u7d22\u97f3\u4e50","\u8f93\u5165\u4f60\u8981\u627e\u7684\u6b4c\u66f2\u3001\u6b4c\u624b\u6216\u4e13\u8f91\u3002",null,null),Ui.match());
        if (lastQuery.isEmpty() && !targets.isEmpty()) status.setText("热门搜索");
    }

    private final TextView status,resultHeading;
    private final ListView listView;
    private final SongAdapter adapter;
    private final TextView footer;
    private final List<TextView> sourceChips = new ArrayList<>();
    private final List<String> sourceCodes = new ArrayList<>();

    private String source = "all";
    private String lastQuery = "";
    private int page = 0;
    private boolean loading = false;
    private boolean hasMore = false;
    private int gen = 0;
    private static final int PAGE_SIZE = 20;

    public SearchTab(MainActivity a) {
        super(a);
        LinearLayout rootBox = new LinearLayout(a);
        rootBox.setOrientation(LinearLayout.VERTICAL);
        Ui.pageClear(rootBox);
        rootBox.setPadding(Ui.pageGutter(a),Ui.pageTop(a),Ui.pageGutter(a),0);

        // 搜索输入行

        // The search control is the heading in Glass mode; do not spend a
        // second visual row on the same label. Keep native pane accessibility.
        if(android.os.Build.VERSION.SDK_INT>=28)rootBox.setAccessibilityPaneTitle("\u641c\u7d22");
        LinearLayout searchRow = Ui.row(a);
        input = Ui.edit(a, "歌曲、歌手或专辑");
        input.setMinimumHeight(Ui.dp(a,Ui.target(a)));
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        input.setSingleLine(true);
        TextView btn=Ui.searchBar(searchRow,input);
        searchRow.removeView(btn);searchRow.addView(btn,0,Ui.lp(Ui.dp(a,Ui.target(a)),Ui.dp(a,Ui.target(a))));input.setPadding(0,0,Ui.dp(a,8),0);
        rootBox.addView(searchRow);
        btn.setOnClickListener(v -> {
            a.hideKeyboard();
            doSearch(input.getText().toString().trim(), true);
        });
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE) {
                doSearch(input.getText().toString().trim(), true);
                a.hideKeyboard();
                return true;
            }
            return false;
        });

        // 音源选择
        HorizontalScrollView hsv = new HorizontalScrollView(a); sourceScroll=hsv;
        hsv.setHorizontalScrollBarEnabled(CarUi.isEnabled(a));
        hsv.setFillViewport(!CarUi.isEnabled(a) && a.contentWidthDp()<600);
        LinearLayout chips=Ui.row(a);chips.setBackground(Ui.roundStroke(android.graphics.Color.TRANSPARENT,Ui.dp(a,16),Ui.STROKE,Ui.dp(a,1)));
        chips.setPadding(Ui.dp(a,4),Ui.dp(a,4),Ui.dp(a,4),Ui.dp(a,4));
        addChip(chips, "综合", "all");
        for (int i = 0; i < Api.SOURCE_CODES.length; i++) {
            addChip(chips, Api.SOURCE_LABELS[i], Api.SOURCE_CODES[i]);
        }
        hsv.addView(chips);
        LinearLayout.LayoutParams filters=Ui.match();filters.topMargin=Ui.dp(a,8);rootBox.addView(hsv,filters);
        resultHeading=Ui.typed(a,"搜索结果",Ui.TEXT,OlbyTypography.Role.HEADLINE_SMALL,24);resultHeading.setPadding(0,Ui.dp(a,16),0,Ui.dp(a,8));resultHeading.setVisibility(View.GONE);rootBox.addView(resultHeading,Ui.match());

        status = Ui.tv(a, "输入歌名开始搜索，支持五大平台聚合搜索", 14, Ui.MUTED, false);
        status.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
        rootBox.addView(status);

        suggestions=new android.widget.ScrollView(a);
        {
            LinearLayout ranked=Ui.col(a);
            ranked.setPadding(0,Ui.dp(a,8),0,Ui.dp(a,8));
            ranked.addView(LibraryChrome.state(a,"\u641c\u7d22\u97f3\u4e50","\u8f93\u5165\u5173\u952e\u8bcd\u67e5\u627e\u66f2\u76ee\u3002",null,null),Ui.match());
            words=ranked;
        }
        suggestions.setVerticalScrollBarEnabled(false);
        LibraryChrome.group(suggestions);
        suggestions.addView(words);
        rootBox.addView(suggestions,Ui.matchWeight(1));
        emptyShelf=Ui.col(a);
        emptyShelf.setGravity(Gravity.CENTER);
        LibraryChrome.group(emptyShelf);
        emptyShelf.setVisibility(View.GONE);
        rootBox.addView(emptyShelf,Ui.matchWeight(1));
        listView = new ListView(a);
        listView.setVisibility(View.GONE);
        LibraryChrome.list(listView);
        footer = Ui.action(a,"加载更多",ActionColors.Role.TERTIARY,true);
        footer.setGravity(Gravity.CENTER);
        AlbumTheme.trackListExtra(footer);
        footer.setPadding(0, Ui.dp(a, 16), 0, Ui.dp(a, 20));
        footer.setVisibility(View.GONE);
        footer.setOnClickListener(v -> {
            if (!loading && hasMore && !lastQuery.isEmpty()) {
                page++;
                doSearch(lastQuery, false);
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
        listView.setAdapter(adapter);
        rootBox.addView(listView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        root = rootBox;
        styleSourceChips();
    }

    void resize() {
        sourceScroll.setFillViewport(!CarUi.isEnabled(a)&&a.contentWidthDp()<600);
        sourceScroll.requestLayout();
        adapter.notifyDataSetChanged();
    }
    void save(android.os.Bundle state) {
        state.putString("input",input.getText().toString());
        state.putString("query",lastQuery);
        state.putString("source",source);
    }

    void restore(android.os.Bundle state) {
        source=state.getString("source","all");
        styleSourceChips();
        String q=state.getString("query","");
        if (!q.isEmpty()) doSearch(q,true);
        input.setText(state.getString("input",""));
    }

    private void addChip(LinearLayout parent, String label, final String code) {
        TextView chip=Ui.typed(a,label,Ui.TEXT,OlbyTypography.Role.LABEL_LARGE,19);chip.setGravity(Gravity.CENTER);chip.setMinWidth(Ui.dp(a,Ui.target(a)));chip.setMinHeight(Ui.dp(a,Ui.target(a)));chip.setPadding(Ui.dp(a,8),0,Ui.dp(a,8),0);Motion.press(chip);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.weight = 1;
        chip.setOnClickListener(v -> {
            if (code.equals(source)) return;
            source = code;
            styleSourceChips();
            if (!lastQuery.isEmpty()) doSearch(lastQuery, true);
        });
        parent.addView(chip, lp);
        sourceChips.add(chip);
        sourceCodes.add(code);
    }

    private void styleSourceChips() {
        for (int i = 0; i < sourceChips.size(); i++) {
            {TextView t=sourceChips.get(i);boolean selected= sourceCodes.get(i).equals(source);t.setSelected(selected);Ui.styleAction(t,selected?ActionColors.Role.SELECTED:ActionColors.Role.ICON);}
        }
    }

    public void searchFor(String query) {
        if (query == null) return;
        String q = query.trim();
        input.setText(q);
        input.setSelection(input.getText().length());
        if (!q.isEmpty()) doSearch(q, true);
    }

    private void doSearch(final String q, final boolean reset) {
        if (q.isEmpty()) {
            App.toast("请输入搜索内容");
            return;
        }
        if (loading && !reset) return;
        suggestions.setVisibility(View.GONE);
        emptyShelf.setVisibility(View.GONE);
        listView.setVisibility(View.VISIBLE);
        lastQuery = q;resultHeading.setVisibility(View.VISIBLE);status.setVisibility(View.VISIBLE);
        loading = true;
        final int myGen = ++gen;
        if (reset) {
            page = 1;
            hasMore = false;
            adapter.setItems(new ArrayList<>());
        }
        status.setText("正在搜索「" + q + "」…");
        updateFooter();
        final String src = source;
        final int pg = page;
        App.bg(() -> {
            JSONArray arr = null;
            String err = null;
            try {
                arr = "all".equals(src) ? Api.aggregateSearch(q, pg) : Api.searchOne(q, src, pg);
            } catch (Exception e) {
                err = App.errMsg(e);
            }
            final JSONArray farr = arr;
            final String ferr = err;
            App.ui(() -> {
                if (myGen != gen || a.isFinishing()) return;
                loading = false;
                List<Song> songs = new ArrayList<>();
                if (farr != null) {
                    for (int i = 0; i < farr.length(); i++) {
                        JSONObject o = farr.optJSONObject(i);
                        if (o != null) songs.add(new Song(o));
                    }
                }
                String originalArtist;
                if (reset) {
                    originalArtist = OriginalDetector.annotate(q, songs);
                    adapter.setItems(songs);
                } else {
                    adapter.append(songs);
                    originalArtist = OriginalDetector.annotate(lastQuery, adapter.getItems());
                    adapter.notifyDataSetChanged();
                }
                hasMore = farr != null && farr.length() >= PAGE_SIZE;
                if (adapter.getCount() == 0) {
                    status.setText(ferr != null ? "搜索失败：" + ferr : "未找到「" + q + "」相关歌曲，换个关键词试试");
                } else {
                    String srcName = "all".equals(src) ? "综合" : Ui.sourceName(src);
                    status.setText(srcName + " · 已加载 " + adapter.getCount() + " 首"
                            + (originalArtist.isEmpty() ? "" : " · 原唱：" + originalArtist)
                            + (hasMore ? " · 点底部可加载更多" : "")
                            + (ferr != null ? "（部分平台失败）" : ""));
                }
                {
                    emptyShelf.removeAllViews();
                    if(adapter.getCount()==0) {
                        listView.setVisibility(View.GONE);
                        emptyShelf.setVisibility(View.VISIBLE);
                        String heading=ferr!=null?"\u641c\u7d22\u6682\u65f6\u4e0d\u53ef\u7528":"\u6ca1\u6709\u627e\u5230\u76f8\u5173\u6b4c\u66f2";
                        String explanation=ferr!=null?"\u8bf7\u68c0\u67e5\u8fde\u63a5\u6216\u5207\u6362\u5df2\u542f\u7528\u97f3\u6e90\u3002":"\u6362\u4e00\u4e2a\u5173\u952e\u8bcd\u6216\u8bd5\u8bd5\u5176\u4ed6\u5df2\u542f\u7528\u97f3\u6e90\u3002";
                        emptyShelf.addView(LibraryChrome.state(a,heading,explanation,ferr!=null?"\u91cd\u8bd5":null,()->doSearch(lastQuery,true)),Ui.match());
                    } else {
                        listView.setVisibility(View.VISIBLE);
                        emptyShelf.setVisibility(View.GONE);
                    }
                }
                if(adapter.getCount()>0&&ferr==null){resultHeading.setContentDescription("搜索结果 · "+status.getText());status.setVisibility(View.GONE);}else status.setVisibility(View.VISIBLE);
                adapter.setPlayingKey(currentKey());
                updateFooter();
            });
        });
    }

    void refreshPlaying() { adapter.setPlayingKey(currentKey()); }

    private String currentKey() {
        PlayerService svc = PlayerService.instance;
        Song cur = svc == null ? null : svc.currentSong();
        return cur == null ? "" : cur.key();
    }

    private void updateFooter() {
        footer.setVisibility(hasMore ? View.VISIBLE : View.GONE);
        footer.setText(loading ? "加载中…" : "加载更多");
    }

    @Override
    public void onShow() {
        adapter.setPlayingKey(currentKey());
    }
}




